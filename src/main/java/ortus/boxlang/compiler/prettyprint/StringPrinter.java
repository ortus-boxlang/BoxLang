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

import ortus.boxlang.compiler.ast.BoxExpression;
import ortus.boxlang.compiler.ast.expression.BoxAssignment;
import ortus.boxlang.compiler.ast.expression.BoxFQN;
import ortus.boxlang.compiler.ast.expression.BoxIdentifier;
import ortus.boxlang.compiler.ast.expression.BoxStringConcat;
import ortus.boxlang.compiler.ast.expression.BoxStringInterpolation;
import ortus.boxlang.compiler.ast.expression.BoxStringLiteral;
import ortus.boxlang.compiler.ast.statement.component.BoxComponent;

public class StringPrinter {

	private Visitor visitor;

	public StringPrinter( Visitor visitor ) {
		this.visitor = visitor;
	}

	public void printStringLiteral( BoxStringLiteral node ) {
		var quote = resolveQuote( node );

		visitor.printPreComments( node );
		visitor.print( quote + escapeString( node.getValue(), quote ) + quote );
		visitor.printPostComments( node );
	}

	public void printStringConcat( BoxStringConcat node ) {
		visitor.printPreComments( node );
		// TODO: Need to track more about original source
		int size = node.getValues().size();
		for ( int i = 0; i < size; i++ ) {
			var expr = node.getValues().get( i );
			expr.accept( visitor );
			if ( i < size - 1 ) {
				visitor.print( " & " );
			}
		}
		visitor.printPostComments( node );
	}

	public void printStringInterpolation( BoxStringInterpolation node ) {
		var quote = resolveQuote( node );

		visitor.printPreComments( node );
		visitor.print( quote );
		processStringInterp( node, quote );
		visitor.print( quote );
		visitor.printPostComments( node );
	}

	public void printQuotedExpression( BoxExpression node ) {
		printQuotedExpression( node, "\"" );
	}

	public void printQuotedExpression( BoxExpression node, String quote ) {
		if ( node instanceof BoxStringLiteral str ) {
			visitor.print( escapeString( str.getValue(), quote ) );
		} else if ( node instanceof BoxStringInterpolation interp ) {
			processStringInterp( interp, quote );
		} else if ( node instanceof BoxFQN fqn ) {
			visitor.print( fqn.getValue() );
		} else if ( node instanceof BoxIdentifier identifier ) {
			visitor.print( identifier.getName() );
		} else if ( node instanceof BoxAssignment assignment ) {
			// Handles `include template="#expr#"` where the parser produces a BoxAssignment
			// for the whole `template = expr` expression. Struct keys may also use a
			// key-only assignment node, whose right-hand side is null.
			printQuotedExpression( assignment.getRight() == null ? assignment.getLeft() : assignment.getRight(), quote );
		} else {
			printInterpolatedExpression( node );
		}
	}

	public void processStringInterp( BoxStringInterpolation node, String quote ) {
		for ( var expr : node.getValues() ) {
			if ( expr instanceof BoxStringLiteral str ) {
				var value = str.getValue();
				if ( quote != null ) {
					visitor.print( escapeString( value, quote ) );
				} else {
					// If we're in an output component, we need to escape pound signs
					if ( node.getFirstAncestorOfType( BoxComponent.class, comp -> comp.getName().equalsIgnoreCase( "output" ) ) != null ) {
						value = value.replace( "#", "##" );
					}
					visitor.print( value );
				}
			} else {
				printInterpolatedExpression( expr );
			}
		}
	}

	/**
	 * Print an expression inside {@code #...#} on one line. Breaking it across lines (a long chain or ternary) would put
	 * line breaks inside the string.
	 *
	 * @param expr the interpolated expression
	 */
	public void printInterpolatedExpression( BoxExpression expr ) {
		visitor.print( "#" );
		visitor.interpolationDepth++;
		Doc exprDoc = visitor.pushDoc( DocType.ARRAY );
		try {
			expr.accept( visitor );
		} finally {
			visitor.popDoc();
			visitor.interpolationDepth--;
		}
		visitor.getCurrentDoc().append( exprDoc.flatten() );
		visitor.print( "#" );
	}

	private String escapeString( String value, String quote ) {
		return value
		    .replace( quote, quote + quote )
		    .replace( "#", "##" );

	}

	public void printStringBuilderLiteral( ortus.boxlang.compiler.ast.expression.BoxStringBuilderLiteral node ) {
		visitor.printPreComments( node );
		visitor.print( "sb{" );
		node.getInitialValue().accept( visitor );
		visitor.print( "}" );
		visitor.printPostComments( node );
	}

	private String resolveQuote( ortus.boxlang.compiler.ast.BoxNode node ) {
		// Inside #...# a string keeps the quote it was written with: `"#expandPath( '/root' )#"` stays as is rather than
		// switching to the quote that delimits the outer string
		if ( visitor.config.getPreserveStringQuotes() || visitor.interpolationDepth > 0 ) {
			String source = node.getSourceText();
			if ( source != null && source.length() > 0 ) {
				char first = source.charAt( 0 );
				if ( first == '\'' ) {
					return "'";
				}
				if ( first == '"' ) {
					return "\"";
				}
			}
		}
		return visitor.config.getSingleQuote() ? "'" : "\"";
	}
}
