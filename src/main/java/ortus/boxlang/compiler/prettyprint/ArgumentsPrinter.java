/**
 * [BoxLang]
 *
 * Copyright [2023] [Ortus Solutions, Corp]
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ortus.boxlang.compiler.prettyprint;

import java.util.List;
import java.util.regex.Pattern;

import ortus.boxlang.compiler.ast.BoxNode;
import ortus.boxlang.compiler.ast.expression.BoxArgument;
import ortus.boxlang.compiler.ast.expression.BoxArrayLiteral;
import ortus.boxlang.compiler.ast.expression.BoxClosure;
import ortus.boxlang.compiler.ast.expression.BoxLambda;
import ortus.boxlang.compiler.ast.expression.BoxMethodInvocation;
import ortus.boxlang.compiler.ast.expression.BoxStringLiteral;
import ortus.boxlang.compiler.ast.expression.BoxStructLiteral;

public class ArgumentsPrinter {

	private Visitor					visitor;

	private static final Pattern	IDENTIFIER	= Pattern.compile( "^[A-Za-z_$][A-Za-z0-9_$]*$" );

	public ArgumentsPrinter( Visitor visitor ) {
		this.visitor = visitor;
	}

	/**
	 * The text of a quoted named-argument key. A key that is a valid identifier ({@code "mapping" = x}) is printed bare;
	 * any other key ({@code "strategy-outputDir" = x}) keeps its quotes, since unquoted it would parse as an expression.
	 */
	private String namedArgumentKeyText( BoxStringLiteral str ) {
		String value = str.getValue();
		if ( IDENTIFIER.matcher( value ).matches() ) {
			return value;
		}
		String quote = this.visitor.config.getSingleQuote() ? "'" : "\"";
		return quote + value.replace( quote, quote + quote ).replace( "#", "##" ) + quote;
	}

	/**
	 * Calculate the approximate length of the argument list if printed on a single line.
	 * Used to determine if the arguments should be printed multiline based on length threshold.
	 */
	private int calculateArgumentListLength( List<BoxArgument> arguments ) {
		int		length		= 2; // for "(" and ")"
		String	separator	= visitor.config.getArguments().getSeparator().getSymbol();

		for ( int i = 0; i < arguments.size(); i++ ) {
			var		arg			= arguments.get( i );

			// Measure the whole argument as written (`name = value` or `value`). The value node's own source text can be
			// partial: a dotted path such as `arguments.entityName` only records `.entityName`.
			String	argSource	= arg.getSourceText();
			if ( argSource != null && !argSource.isBlank() ) {
				length += calculateSingleLineSourceLength( argSource );
				if ( i < arguments.size() - 1 ) {
					length += 2; // ", "
				}
				continue;
			}

			// Named argument: name = value
			if ( arg.getName() != null ) {
				if ( arg.getName() instanceof BoxStringLiteral str ) {
					length += namedArgumentKeyText( str ).length();
				} else {
					String nameSource = arg.getName().getSourceText();
					if ( nameSource != null ) {
						length += calculateSingleLineSourceLength( nameSource );
					}
				}
				length += separator.length();
			}

			// Argument value
			String valueSource = arg.getValue().getSourceText();
			if ( valueSource != null ) {
				length += calculateSingleLineSourceLength( valueSource );
			}

			if ( i < arguments.size() - 1 ) {
				length += 2; // ", "
			}
		}

		return length;
	}

	/**
	 * Determine whether an argument list would become multiline solely because of
	 * the configured length threshold.
	 */
	boolean wouldBreakByLength( List<BoxArgument> arguments ) {
		return !visitor.config.getCFFormatCompatibility()
		    && calculateArgumentListLength( arguments ) >= visitor.config.getArguments().getMultilineLength();
	}

	/**
	 * Normalize source whitespace before measuring it so multiline decisions do not
	 * depend on how the input was previously formatted.
	 */
	private int calculateSingleLineSourceLength( String source ) {
		return source.replaceAll( "\\s+", " " ).trim().length();
	}

	/**
	 * Whether an array or struct literal prints one element per line by its own rules.
	 */
	private boolean willPrintMultiline( BoxNode literal ) {
		if ( literal instanceof BoxStructLiteral struct ) {
			return this.visitor.structLiteralPrinter.shouldBeMultiline( struct );
		}
		return literal instanceof BoxArrayLiteral array && this.visitor.arrayLiteralPrinter.isMultiline( array );
	}

	/**
	 * Whether the last argument should hug the parentheses: a closure or lambda as the last argument (when no other
	 * argument is one), or a multiline array or struct as the only argument, with no comments to place between the
	 * arguments.
	 */
	private boolean shouldHugLastArgument( BoxNode parentNode, List<BoxArgument> arguments ) {
		if ( arguments.isEmpty() ) {
			return false;
		}
		var last = arguments.getLast().getValue();
		if ( last instanceof BoxArrayLiteral || last instanceof BoxStructLiteral ) {
			// Only a sole positional array or struct that prints one element per line anyway; a short one could otherwise
			// be broken by width (and printed differently on the next pass). A named one (`properties = {`) is not hugged.
			if ( arguments.size() != 1 || arguments.getFirst().getName() != null || !willPrintMultiline( last ) ) {
				return false;
			}
		} else if ( ! ( last instanceof BoxClosure || last instanceof BoxLambda ) ) {
			return false;
		}
		for ( int i = 0; i < arguments.size() - 1; i++ ) {
			var value = arguments.get( i ).getValue();
			if ( value instanceof BoxClosure || value instanceof BoxLambda ) {
				return false;
			}
		}
		if ( parentNode.getComments().stream().anyMatch( comment -> comment.isInside( parentNode ) ) ) {
			return false;
		}
		return arguments.stream().allMatch( arg -> arg.getComments().isEmpty() );
	}

	/**
	 * cfformat's rule for a call's arguments: one per line when there are at least {@code multiline_count} of them and,
	 * printed inline with their padding, they take more than {@code multiline_length} columns ("No matter how many
	 * arguments a function call has, if they can be printed inline in this many columns or less, keep them on one line").
	 *
	 * @param arguments the arguments
	 *
	 * @return true when the arguments print one per line
	 */
	boolean isCFFormatMultiline( List<BoxArgument> arguments ) {
		var config = this.visitor.config;
		return arguments.size() >= config.getArguments().getMultilineCount() && inlineLength( arguments ) > config.getArguments().getMultilineLength();
	}

	/**
	 * In cfformat compatibility, whether a call that is not multiline by its rule may still be split because the line is
	 * too long. cfformat only does that for the outermost call of a statement (`x = foo( ... )`, `expect( a ).toBe( ... )`)
	 * when its arguments are themselves long (over multiline_length) and none is a closure.
	 */
	private boolean mayBreakByWidth( BoxNode call, List<BoxArgument> arguments ) {
		for ( var arg : arguments ) {
			if ( arg.getValue() instanceof BoxClosure || arg.getValue() instanceof BoxLambda ) {
				return false;
			}
		}
		return isStatementLevel( call ) && inlineLength( arguments ) > this.visitor.config.getArguments().getMultilineLength();
	}

	/**
	 * Whether the statement holding a call is too long for one line, judged from its source with whitespace collapsed and
	 * its nesting depth, so the decision is the same on every pass however the statement was laid out
	 */
	private boolean statementTooLong( BoxNode call ) {
		BoxNode statement = call;
		while ( statement != null && ! ( statement instanceof ortus.boxlang.compiler.ast.BoxStatement ) ) {
			statement = statement.getParent();
		}
		if ( statement == null || statement.getSourceText() == null ) {
			return false;
		}
		int width = this.visitor.helperPrinter.blockDepth( statement ) * this.visitor.config.getIndentSize()
		    + calculateSingleLineSourceLength( statement.getSourceText() );
		return width > this.visitor.config.getMaxLineLength();
	}

	/**
	 * Whether an expression is the outermost expression of its statement: the statement itself, the value assigned, or
	 * the value returned (and not, for example, the receiver of a further method call or an argument)
	 */
	private boolean isStatementLevel( BoxNode node ) {
		BoxNode parent = node.getParent();
		if ( parent instanceof ortus.boxlang.compiler.ast.expression.BoxAssignment assignment && assignment.getRight() == node ) {
			parent = assignment.getParent();
		}
		return parent instanceof ortus.boxlang.compiler.ast.statement.BoxExpressionStatement
		    || parent instanceof ortus.boxlang.compiler.ast.statement.BoxReturn;
	}

	/**
	 * The width of an argument list printed inline, with its parentheses and padding
	 */
	private int inlineLength( List<BoxArgument> arguments ) {
		var		config	= this.visitor.config;
		boolean	padded	= config.getArguments().getPadding() || config.getParensPadding();
		return calculateArgumentListLength( arguments ) + ( padded && !arguments.isEmpty() ? 2 : 0 );
	}

	/**
	 * Whether a call prints on several lines because of what it contains: arguments one per line, or an argument that is
	 * a closure with a body, or a multiline array or struct. Used to break a method chain at its dots.
	 *
	 * @param arguments the arguments
	 *
	 * @return true when the call takes several lines
	 */
	boolean printsMultiline( List<BoxArgument> arguments ) {
		if ( ( this.visitor.config.getCFFormatCompatibility() && isCFFormatMultiline( arguments ) ) || hasLineComment( arguments ) ) {
			return true;
		}
		for ( var arg : arguments ) {
			var value = arg.getValue();
			if ( value instanceof BoxClosure closure && closure.getBody() instanceof ortus.boxlang.compiler.ast.statement.BoxStatementBlock ) {
				return true;
			}
			if ( value instanceof BoxLambda lambda && lambda.getBody() instanceof ortus.boxlang.compiler.ast.statement.BoxStatementBlock ) {
				return true;
			}
			if ( ( value instanceof BoxArrayLiteral || value instanceof BoxStructLiteral ) && willPrintMultiline( value ) ) {
				return true;
			}
		}
		return false;
	}

	private boolean hasLineComment( List<BoxArgument> arguments ) {
		return arguments.stream()
		    .anyMatch( arg -> arg.getComments().stream().anyMatch( comment -> comment instanceof ortus.boxlang.compiler.ast.comment.BoxSingleLineComment ) );
	}

	private boolean hasNoArgumentComments( BoxNode parentNode, List<BoxArgument> arguments ) {
		return parentNode.getComments().stream().noneMatch( comment -> comment.isInside( parentNode ) )
		    && arguments.stream().allMatch( arg -> arg.getComments().isEmpty() );
	}

	public void print( BoxNode parentNode, List<BoxArgument> arguments ) {
		print( parentNode, arguments, false );
	}

	public void print( BoxNode parentNode, List<BoxArgument> arguments, boolean suppressMultilineByLength ) {
		var		currentDoc			= visitor.getCurrentDoc();
		var		argumentsDoc		= visitor.pushDoc( DocType.GROUP );

		var		size				= arguments.size();
		var		assignmentOperator	= visitor.config.getArguments().getSeparator().getSymbol();
		var		padding				= visitor.config.getArguments().getPadding() || visitor.config.getParensPadding();
		boolean	multilineByCount;
		boolean	multilineByLength;
		if ( visitor.config.getCFFormatCompatibility() ) {
			// cfformat also puts an argument on its own line when it is a method chain that is split across lines
			multilineByCount	= isCFFormatMultiline( arguments )
			    || arguments.stream().anyMatch( arg -> arg.getValue() instanceof BoxMethodInvocation chain && visitor.chainBreaks( chain ) )
			    || ( hasNoArgumentComments( parentNode, arguments ) && mayBreakByWidth( parentNode, arguments ) && statementTooLong( parentNode ) );
			multilineByLength	= false;
		} else {
			multilineByCount	= size > ( visitor.config.getArguments().getMultilineCount() - 1 );
			multilineByLength	= !suppressMultilineByLength && wouldBreakByLength( arguments );
		}
		// A line comment between the arguments breaks the list anyway: print it one argument per line, aligned
		var	multiline				= multilineByCount || multilineByLength || hasLineComment( arguments );

		int	maxArgumentNameLength	= 0;
		if ( multiline && visitor.config.getAlignConsecutiveAssignments() ) {
			for ( var arg : arguments ) {
				if ( arg.getName() == null ) {
					continue;
				}
				int nameLength;
				if ( arg.getName() instanceof BoxStringLiteral str ) {
					nameLength = namedArgumentKeyText( str ).length();
				} else {
					String nameSource = arg.getName().getSourceText();
					nameLength = nameSource != null ? nameSource.length() : 0;
				}
				maxArgumentNameLength = Math.max( maxArgumentNameLength, nameLength );
			}
		}

		argumentsDoc.append( "(" );

		// A closure, array or struct as the last argument hugs the parentheses: `.each( function( item ){` ... `} )`.
		// Otherwise the line breaks inside its body would break the argument list too. In cfformat compatibility a short
		// argument list (no longer than multiline_length) also stays inline however long the line is, as cfformat only
		// splits a long line at an argument list that is itself long.
		boolean hug = !multiline && ( shouldHugLastArgument( parentNode, arguments )
		    || ( visitor.config.getCFFormatCompatibility() && hasNoArgumentComments( parentNode, arguments ) ) );

		if ( size > 0 ) {
			var contentsDoc = visitor.pushDoc( hug ? DocType.ARRAY : DocType.INDENT );
			if ( hug ) {
				contentsDoc.append( padding ? " " : "" );
			} else if ( multiline ) {
				contentsDoc.append( Line.LINE );
			} else if ( padding ) {
				contentsDoc.append( Line.LINE );
			} else {
				contentsDoc.append( Line.SOFT );
			}

			// Note: handling BoxArgument here, so that eventually we can
			// align named arguments if they print on multiple lines.
			for ( int i = 0; i < size; i++ ) {
				var arg = arguments.get( i );

				visitor.printPreComments( arg );
				if ( arg.getName() != null ) {
					int currentNameLength = 0;
					if ( arg.getName() instanceof BoxStringLiteral str ) {
						String value = namedArgumentKeyText( str );
						contentsDoc.append( value );
						currentNameLength = value.length();
					} else {
						String nameSource = arg.getName().getSourceText();
						currentNameLength = nameSource != null ? nameSource.length() : 0;
						arg.getName().accept( visitor );
					}
					if ( multiline && visitor.config.getAlignConsecutiveAssignments() && maxArgumentNameLength > 0 ) {
						for ( int j = 0; j < ( maxArgumentNameLength - currentNameLength ); j++ ) {
							contentsDoc.append( " " );
						}
					}
					contentsDoc.append( assignmentOperator );
				}

				arg.getValue().accept( visitor );
				visitor.printPostComments( arg );

				if ( i < size - 1 ) {
					contentsDoc.append( "," );
					if ( hug ) {
						contentsDoc.append( " " );
					} else {
						contentsDoc.append( Line.LINE );
					}
				} else if ( multiline && visitor.config.getArguments().getCommaDangle() ) {
					// Add trailing comma for last argument when multiline and comma_dangle is enabled
					contentsDoc.append( "," );
				}
			}

			if ( multiline ) {
				contentsDoc.append( Line.BREAK_PARENT );
			}

			visitor.printInsideComments( parentNode, false );

			argumentsDoc.append( visitor.popDoc() );
			if ( hug ) {
				argumentsDoc.append( padding ? " " : "" );
			} else if ( multiline ) {
				argumentsDoc.append( Line.LINE );
			} else if ( padding ) {
				argumentsDoc.append( Line.LINE );
			} else {
				argumentsDoc.append( Line.SOFT );
			}
		} else {
			// Check if there are inside comments — if so, force multiline to avoid collapsing
			boolean hasInsideComments = false;
			for ( var comment : parentNode.getComments() ) {
				if ( comment.isInside( parentNode ) ) {
					hasInsideComments = true;
					break;
				}
			}

			if ( hasInsideComments ) {
				var contentsDoc = visitor.pushDoc( DocType.INDENT );
				contentsDoc.append( Line.HARD );
				visitor.printInsideComments( parentNode, false );
				argumentsDoc.append( visitor.popDoc() ).append( Line.HARD );
			} else {
				visitor.printInsideComments( parentNode, false );
				if ( visitor.config.getArguments().getEmptyPadding() ) {
					argumentsDoc.append( " " );
				}
			}
		}

		argumentsDoc.append( ")" );
		currentDoc.append( visitor.popDoc() );

	}

}
