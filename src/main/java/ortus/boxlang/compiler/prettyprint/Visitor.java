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

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Stack;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import ortus.boxlang.compiler.ast.BoxClass;
import ortus.boxlang.compiler.ast.BoxInterface;
import ortus.boxlang.compiler.ast.BoxExpression;
import ortus.boxlang.compiler.ast.BoxNode;
import ortus.boxlang.compiler.ast.BoxScript;
import ortus.boxlang.compiler.ast.BoxStatement;
import ortus.boxlang.compiler.ast.BoxStaticInitializer;
import ortus.boxlang.compiler.ast.BoxTemplate;
import ortus.boxlang.compiler.ast.Source;
import ortus.boxlang.compiler.ast.comment.BoxComment;
import ortus.boxlang.compiler.ast.comment.BoxDocComment;
import ortus.boxlang.compiler.ast.comment.BoxMultiLineComment;
import ortus.boxlang.compiler.ast.comment.BoxSingleLineComment;
import ortus.boxlang.compiler.ast.expression.BoxArrayAccess;
import ortus.boxlang.compiler.ast.expression.BoxArrayLiteral;
import ortus.boxlang.compiler.ast.expression.BoxAssignment;
import ortus.boxlang.compiler.ast.expression.BoxAssignmentModifier;
import ortus.boxlang.compiler.ast.expression.BoxBinaryOperation;
import ortus.boxlang.compiler.ast.expression.BoxBooleanLiteral;
import ortus.boxlang.compiler.ast.expression.BoxArrayDestructuringBinding;
import ortus.boxlang.compiler.ast.expression.BoxArrayDestructuringPattern;
import ortus.boxlang.compiler.ast.expression.BoxBinaryOperator;
import ortus.boxlang.compiler.ast.expression.BoxClosure;
import ortus.boxlang.compiler.ast.expression.BoxObjectDestructuringBinding;
import ortus.boxlang.compiler.ast.expression.BoxObjectDestructuringPattern;
import ortus.boxlang.compiler.ast.expression.BoxComparisonOperation;
import ortus.boxlang.compiler.ast.expression.BoxComparisonOperator;
import ortus.boxlang.compiler.ast.expression.BoxDecimalLiteral;
import ortus.boxlang.compiler.ast.expression.BoxDotAccess;
import ortus.boxlang.compiler.ast.expression.BoxExpressionInvocation;
import ortus.boxlang.compiler.ast.expression.BoxFQN;
import ortus.boxlang.compiler.ast.expression.BoxFunctionInvocation;
import ortus.boxlang.compiler.ast.expression.BoxFunctionalBIFAccess;
import ortus.boxlang.compiler.ast.expression.BoxFunctionalMemberAccess;
import ortus.boxlang.compiler.ast.expression.BoxIdentifier;
import ortus.boxlang.compiler.ast.expression.BoxIntegerLiteral;
import ortus.boxlang.compiler.ast.expression.BoxLambda;
import ortus.boxlang.compiler.ast.expression.BoxMethodInvocation;
import ortus.boxlang.compiler.ast.expression.BoxNegateOperation;
import ortus.boxlang.compiler.ast.expression.BoxNew;
import ortus.boxlang.compiler.ast.expression.BoxNull;
import ortus.boxlang.compiler.ast.expression.BoxParenthesis;
import ortus.boxlang.compiler.ast.expression.BoxScope;
import ortus.boxlang.compiler.ast.expression.BoxSetLiteral;
import ortus.boxlang.compiler.ast.expression.BoxSpreadExpression;
import ortus.boxlang.compiler.ast.expression.BoxStaticAccess;
import ortus.boxlang.compiler.ast.expression.BoxStaticMethodInvocation;
import ortus.boxlang.compiler.ast.expression.BoxStringBuilderLiteral;
import ortus.boxlang.compiler.ast.expression.BoxStringConcat;
import ortus.boxlang.compiler.ast.expression.BoxStringInterpolation;
import ortus.boxlang.compiler.ast.expression.BoxStringLiteral;
import ortus.boxlang.compiler.ast.expression.BoxStructLiteral;
import ortus.boxlang.compiler.ast.expression.BoxTernaryOperation;
import ortus.boxlang.compiler.ast.expression.BoxUnaryOperation;
import ortus.boxlang.compiler.ast.sql.select.SQLTableVariable;
import ortus.boxlang.compiler.ast.sql.select.expression.SQLCase;
import ortus.boxlang.compiler.ast.sql.select.expression.SQLCaseWhenThen;
import ortus.boxlang.compiler.ast.sql.select.expression.SQLColumn;
import ortus.boxlang.compiler.ast.sql.select.expression.SQLCountFunction;
import ortus.boxlang.compiler.ast.sql.select.expression.SQLFunction;
import ortus.boxlang.compiler.ast.sql.select.expression.SQLOrderBy;
import ortus.boxlang.compiler.ast.sql.select.expression.SQLParam;
import ortus.boxlang.compiler.ast.sql.select.expression.SQLParenthesis;
import ortus.boxlang.compiler.ast.sql.select.expression.SQLStarExpression;
import ortus.boxlang.compiler.ast.sql.select.expression.literal.SQLBooleanLiteral;
import ortus.boxlang.compiler.ast.sql.select.expression.literal.SQLNullLiteral;
import ortus.boxlang.compiler.ast.sql.select.expression.literal.SQLNumberLiteral;
import ortus.boxlang.compiler.ast.sql.select.expression.literal.SQLStringLiteral;
import ortus.boxlang.compiler.ast.sql.select.expression.operation.SQLBetweenOperation;
import ortus.boxlang.compiler.ast.sql.select.expression.operation.SQLBinaryOperation;
import ortus.boxlang.compiler.ast.sql.select.expression.operation.SQLInOperation;
import ortus.boxlang.compiler.ast.sql.select.expression.operation.SQLInSubQueryOperation;
import ortus.boxlang.compiler.ast.sql.select.expression.operation.SQLUnaryOperation;
import ortus.boxlang.compiler.ast.statement.BoxAnnotation;
import ortus.boxlang.compiler.ast.statement.BoxAssert;
import ortus.boxlang.compiler.ast.statement.BoxBreak;
import ortus.boxlang.compiler.ast.statement.BoxBufferOutput;
import ortus.boxlang.compiler.ast.statement.BoxContinue;
import ortus.boxlang.compiler.ast.statement.BoxDo;
import ortus.boxlang.compiler.ast.statement.BoxDocumentationAnnotation;
import ortus.boxlang.compiler.ast.statement.BoxExpressionStatement;
import ortus.boxlang.compiler.ast.statement.BoxForIn;
import ortus.boxlang.compiler.ast.statement.BoxForIndex;
import ortus.boxlang.compiler.ast.statement.BoxFunctionDeclaration;
import ortus.boxlang.compiler.ast.statement.BoxIfElse;
import ortus.boxlang.compiler.ast.statement.BoxImport;
import ortus.boxlang.compiler.ast.statement.BoxLocalClass;
import ortus.boxlang.compiler.ast.statement.BoxParam;
import ortus.boxlang.compiler.ast.statement.BoxProperty;
import ortus.boxlang.compiler.ast.statement.BoxRethrow;
import ortus.boxlang.compiler.ast.statement.BoxReturn;
import ortus.boxlang.compiler.ast.statement.BoxReturnType;
import ortus.boxlang.compiler.ast.statement.BoxScriptIsland;
import ortus.boxlang.compiler.ast.statement.BoxStatementBlock;
import ortus.boxlang.compiler.ast.statement.BoxSwitch;
import ortus.boxlang.compiler.ast.statement.BoxSwitchBreakingCase;
import ortus.boxlang.compiler.ast.statement.BoxSwitchCase;
import ortus.boxlang.compiler.ast.statement.BoxThrow;
import ortus.boxlang.compiler.ast.statement.BoxTry;
import ortus.boxlang.compiler.ast.statement.BoxTryCatch;
import ortus.boxlang.compiler.ast.statement.BoxType;
import ortus.boxlang.compiler.ast.statement.BoxWhile;
import ortus.boxlang.compiler.ast.statement.component.BoxComponent;
import ortus.boxlang.compiler.ast.statement.component.BoxTemplateIsland;
import ortus.boxlang.compiler.ast.visitor.VoidBoxVisitor;
import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.prettyprint.config.Config;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * Pretty print BoxLang AST nodes.
 * Traverses the BoxLang AST and builds a Doc tree for formatting.
 */
public class Visitor extends VoidBoxVisitor {

	/** Spaces and tabs, a line break, and the indentation after it, at the start of template text */
	private static final Pattern					LEADING_LINE_BREAK				= Pattern.compile( "^[\\t ]*(?:\\r\\n|\\r|\\n)[\\t ]*" );
	/** Spaces and tabs before a line break */
	private static final Pattern					TRAILING_BLANKS					= Pattern.compile( "[\\t ]+(?=\\r\\n|\\r|\\n)" );

	/** A run of whitespace. */
	private static final java.util.regex.Pattern	WHITESPACE_RUN					= java.util.regex.Pattern.compile( "\\s+" );

	private Stack<BoxSourceType>					currentSourceType				= new Stack<>();
	private BoxSourceType							rootSourceType;
	private Stack<Doc>								docStack						= new Stack<>();

	Config											config;
	String											componentPrefix;
	boolean											stripBufferLeadingWhitespace	= false;
	/**
	 * True while printing the template statement that comes right after a line break the template printer added: leading
	 * blanks of its text are then redundant (the line break already separates it from what is before) and are dropped, so
	 * a second pass prints the same thing.
	 */
	boolean											afterTemplateLineBreak			= false;
	/** True for a printer used only to measure how wide a node prints on one line. */
	boolean											measuring						= false;
	/**
	 * Nodes already printed by a measuring printer, by source type: shared with every measuring printer made from this
	 * one, so nested literals and chains are each measured once instead of once per enclosing measurement
	 */
	private Map<BoxSourceType, Map<BoxNode, Doc>>	measuredDocs					= new IdentityHashMap<>();
	/**
	 * How many {@code #...#} string interpolations are being printed; method and property chains do not break inside one
	 */
	int												interpolationDepth				= 0;
	/**
	 * Extra spaces to print before the `=` of an assignment, to align a run of consecutive assignment statements
	 */
	final Map<BoxAssignment, Integer>				assignmentAlignment				= new IdentityHashMap<>();

	/** Binary operators the parser reads without spaces around them */
	private static final java.util.Set<String>		UNSPACED_OPERATORS				= java.util.Set.of( "+", "-", "*", "/", "%", "?:" );
	/**
	 * A plain number literal: digits, an optional decimal point and an optional exponent. It starts with a digit, so a
	 * key like the 1 in {@code args.1}, whose source text includes the dot, prints from its value.
	 */
	private static final Pattern					NUMBER_LITERAL					= Pattern.compile( "[0-9]+\\.?[0-9]*([eE][+-]?[0-9]+)?" );
	/**
	 * Comments that an outer property access ({@code chain.first().total}) claimed but that belong between the calls of
	 * the method chain it wraps; handed to that chain's printer, which removes the ones it places.
	 */
	List<BoxComment>								pendingChainComments			= null;

	/**
	 * Per-format-run cache of source files split into lines.
	 * <p>
	 * Keyed by identity so each underlying {@link Source} is read from disk at most once, no matter how many AST nodes
	 * reference it. The cache lives only as long as this visitor (a single format operation) and nothing is stored on
	 * the {@link Source} itself.
	 */
	private final Map<Source, String[]>				sourceLinesCache				= new IdentityHashMap<>();

	/**
	 * Comments printed so far, by identity. A printer that skips a node (template whitespace, for example) skips the comments
	 * attached to it too; the template printer prints whatever is still missing so no comment is ever dropped.
	 */
	final java.util.Set<BoxComment>					printedComments					= java.util.Collections.newSetFromMap( new IdentityHashMap<>() );
	/** The parts of the template whose whitespace is content (pre, textarea), computed once per run */
	private TemplateVerbatim						templateVerbatim;
	/** Whether {@link #templateVerbatim} has been computed yet; it is looked up lazily because most formats never need it */
	private boolean									templateVerbatimComputed		= false;

	CommentsPrinter									commentsPrinter;
	ClassPrinter									classPrinter;
	StringPrinter									stringPrinter;
	ComponentPrinter								componentPrinter;
	HelperPrinter									helperPrinter;
	ArgumentsPrinter								argumentsPrinter;
	ParametersPrinter								parametersPrinter;
	FunctionDeclarationPrinter						functionDeclaration;
	StructLiteralPrinter							structLiteralPrinter;
	ArrayLiteralPrinter								arrayLiteralPrinter;
	SetLiteralPrinter								setLiteralPrinter;

	/**
	 * Constructor
	 *
	 * @param sourceType The source type of the node being visited
	 * @param config     The configuration for printing
	 */
	public Visitor( BoxSourceType sourceType, Config config ) {
		this.rootSourceType	= sourceType;
		this.config			= config;
		currentSourceType.push( sourceType );
		pushDoc( DocType.ARRAY );

		this.componentPrefix		= switch ( sourceType ) {
										case BOXSCRIPT, BOXTEMPLATE -> "bx:";
										default -> "cf";
									};

		this.commentsPrinter		= new CommentsPrinter( this );
		this.classPrinter			= new ClassPrinter( this );
		this.stringPrinter			= new StringPrinter( this );
		this.componentPrinter		= new ComponentPrinter( this );
		this.helperPrinter			= new HelperPrinter( this );
		this.structLiteralPrinter	= new StructLiteralPrinter( this );
		this.arrayLiteralPrinter	= new ArrayLiteralPrinter( this );
		this.setLiteralPrinter		= new SetLiteralPrinter( this );
		this.functionDeclaration	= new FunctionDeclarationPrinter( this );
		this.parametersPrinter		= new ParametersPrinter( this );
		this.argumentsPrinter		= new ArgumentsPrinter( this );
	}

	/**
	 * A node printed by a measuring printer with the same settings, printed once per node and source type.
	 *
	 * @param node the node
	 *
	 * @return the printed doc
	 */
	private Doc measure( BoxNode node ) {
		BoxSourceType		type	= currentSourceType.peek();
		Map<BoxNode, Doc>	docs	= measuredDocs.computeIfAbsent( type, t -> new IdentityHashMap<>() );
		Doc					doc		= docs.get( node );
		if ( doc == null ) {
			Visitor measure = new Visitor( type, config );
			measure.measuring		= true;
			measure.measuredDocs	= measuredDocs;
			node.accept( measure );
			doc = measure.getRoot();
			docs.put( node, doc );
		}
		return doc;
	}

	/**
	 * The width a node prints at on a single line, measured by printing it with the same settings.
	 *
	 * @param node the node
	 *
	 * @return the width, or -1 when the node always prints on several lines
	 */
	int flatWidth( BoxNode node ) {
		String text = flatText( node );
		return text == null ? -1 : text.length();
	}

	/**
	 * The length of a node's printed text with its line breaks left out and runs of whitespace counted as one space, for
	 * measuring a node that cannot print on one line (a closure with a body) the same way on every pass.
	 *
	 * @param node the node
	 *
	 * @return the length
	 */
	int unbrokenWidth( BoxNode node ) {
		Doc measured = measure( node );
		return WHITESPACE_RUN.matcher( measured.textWithoutBreaks() ).replaceAll( " " ).strip().length();
	}

	/**
	 * A node printed on a single line with the same settings. The measuring printer does not measure again: its chains
	 * and argument lists take no length-based breaks, which keeps measuring linear and free of recursion.
	 *
	 * @param node the node
	 *
	 * @return the text, or null when the node always prints on several lines
	 */
	String flatText( BoxNode node ) {
		Doc measured = measure( node );
		return measured.flatText();
	}

	/**
	 * The script text of a template condition attribute's expression ("i < 3"), printed from the whole expression: a
	 * node's own source text can cover only part of it (".hasNext()" for "it.hasNext()").
	 *
	 * @param expression the condition expression
	 *
	 * @return the expression as script source
	 */
	String conditionText( BoxNode expression ) {
		BoxSourceType	scriptType	= switch ( rootSourceType ) {
										case CFSCRIPT, CFTEMPLATE -> BoxSourceType.CFSCRIPT;
										default -> BoxSourceType.BOXSCRIPT;
									};
		Visitor			script		= new Visitor( scriptType, config );
		script.measuring = true;
		expression.accept( script );
		String text = script.getRoot().flatText();
		if ( text != null ) {
			return text.strip();
		}
		return expression.getSourceText() != null ? expression.getSourceText() : expression.toString().trim();
	}

	public Doc getRoot() {
		return docStack.firstElement();
	}

	boolean isTemplate() {
		return switch ( currentSourceType.peek() ) {
			case BOXTEMPLATE, CFTEMPLATE -> true;
			default -> false;
		};
	}

	boolean isCF() {
		return rootSourceType.isCFType();
	}

	Doc getCurrentDoc() {
		return docStack.peek();
	}

	Doc pushDoc( DocType docType ) {
		var doc = new Doc( docType );
		docStack.push( doc );
		return doc;
	}

	Doc popDoc() {
		return docStack.pop();
	}

	public void newLine() {
		getCurrentDoc().append( Line.HARD );
	}

	public void print( String text ) {
		getCurrentDoc().append( text );
	}

	/**
	 * Print a semicolon if the semicolons config option is enabled.
	 * Only applies to BoxScript source type (not templates).
	 */
	public void printSemicolon() {
		if ( config.getSemicolons() ) {
			getCurrentDoc().append( ";" );
		}
	}

	/**
	 * Print a semicolon the statement needs whatever the semicolons option says, because without it the next line would
	 * be read as part of the statement: a bare return, break or continue, an import, a param, a function without a body.
	 */
	public void printRequiredSemicolon() {
		getCurrentDoc().append( ";" );
	}

	String extractRawSourceFromPosition( BoxNode node ) {
		if ( node == null || node.getPosition() == null || node.getPosition().getSource() == null ) {
			return null;
		}

		String[] lines = getCachedSourceLines( node.getPosition().getSource() );
		if ( lines.length == 0 ) {
			return null;
		}

		try {
			int	startLine	= node.getPosition().getStart().getLine() - 1;
			int	endLine		= node.getPosition().getEnd().getLine() - 1;

			if ( startLine < 0 || endLine < startLine || startLine >= lines.length ) {
				return null;
			}

			int	startCol	= Math.max( 0, node.getPosition().getStart().getColumn() - 1 );
			int	endCol		= Math.max( 0, node.getPosition().getEnd().getColumn() );

			if ( startLine == endLine ) {
				String	line		= lines[ startLine ];
				int		safeStart	= Math.min( Math.max( 0, startCol ), line.length() );
				int		safeEnd		= Math.min( Math.max( safeStart, endCol ), line.length() );
				if ( safeEnd < line.length() && line.charAt( safeEnd ) == ';' ) {
					safeEnd++;
				} else if ( safeEnd - 1 >= 0 && safeEnd - 1 < line.length() && line.charAt( safeEnd - 1 ) == ';' ) {
					// already includes semicolon
				}
				String snippet = line.substring( safeStart, safeEnd );
				return snippet.stripLeading();
			}

			StringBuilder	sb			= new StringBuilder();
			String			firstLine	= lines[ startLine ];
			int				safeStart	= Math.min( Math.max( 0, startCol ), firstLine.length() );
			sb.append( firstLine.substring( safeStart ) );

			for ( int i = startLine + 1; i < endLine && i < lines.length; i++ ) {
				sb.append( "\n" ).append( lines[ i ] );
			}

			if ( endLine < lines.length ) {
				String	lastLine	= lines[ endLine ];
				int		safeEnd		= Math.min( Math.max( 0, endCol ), lastLine.length() );
				if ( safeEnd < lastLine.length() && lastLine.charAt( safeEnd ) == ';' ) {
					safeEnd++;
				}
				sb.append( "\n" ).append( lastLine.substring( 0, safeEnd ) );
			}

			// The current indentation is printed before the first line, so only its own leading whitespace is dropped.
			// The other lines are kept exactly as written: they are inside an ignored region, and may be inside a
			// multi-line string, whose content must not change.
			String		snippet			= sb.toString();
			String[]	snippetLines	= snippet.split( "\n", -1 );
			if ( snippetLines.length > 0 ) {
				snippetLines[ 0 ] = snippetLines[ 0 ].stripLeading();
			}
			return String.join( "\n", snippetLines );
		} catch ( Exception e ) {
			return null;
		}
	}

	/**
	 * Returns the given source split into lines, caching the result for this format run.
	 * <p>
	 * A {@link Visitor} instance lives for a single format operation, so caching here guarantees each source file is
	 * read from disk at most once regardless of how many nodes share it. Failed reads are cached as an empty array to
	 * avoid repeated I/O attempts.
	 *
	 * @param source the source whose lines are required
	 *
	 * @return the source split on line boundaries, or an empty array when the source is unavailable
	 */
	private String[] getCachedSourceLines( Source source ) {
		return sourceLinesCache.computeIfAbsent( source, s -> {
			String code = s.getCode();
			return code == null ? new String[ 0 ] : code.split( "\\r?\\n", -1 );
		} );
	}

	private boolean printSourceForCFCompat( BoxNode node ) {
		return false;
	}

	/**
	 * Dedent a multi-line buffer string by stripping the common leading whitespace
	 * from all non-empty lines. This rebases the content to column 0 so the doc
	 * model's indentation controls the final indent level.
	 */
	private String dedentBuffer( String value ) {
		String[] lines = value.split( "\\r?\\n", -1 );
		if ( lines.length <= 1 ) {
			return value;
		}
		// Find minimum indentation across non-empty lines (skip the first line, it's already stripped)
		int minIndent = Integer.MAX_VALUE;
		for ( int i = 1; i < lines.length; i++ ) {
			String line = lines[ i ];
			if ( line.isBlank() ) {
				continue;
			}
			int indent = 0;
			while ( indent < line.length() && ( line.charAt( indent ) == '\t' || line.charAt( indent ) == ' ' ) ) {
				indent++;
			}
			minIndent = Math.min( minIndent, indent );
		}
		if ( minIndent == 0 || minIndent == Integer.MAX_VALUE ) {
			return value;
		}
		StringBuilder sb = new StringBuilder();
		sb.append( lines[ 0 ] );
		for ( int i = 1; i < lines.length; i++ ) {
			sb.append( '\n' );
			if ( lines[ i ].length() > minIndent ) {
				sb.append( lines[ i ].substring( minIndent ) );
			} else {
				sb.append( lines[ i ] );
			}
		}
		return sb.toString();
	}

	boolean printPreComments( BoxNode node ) {
		return commentsPrinter.printPreComments( node );
	}

	boolean printPostComments( BoxNode node ) {
		return commentsPrinter.printPostComments( node );
	}

	boolean printInsideComments( BoxNode node, boolean indent ) {
		return commentsPrinter.printInsideComments( node, indent );
	}

	boolean printInsideComments( BoxNode node, boolean indent, BoxNode previousNode ) {
		return commentsPrinter.printInsideComments( node, indent, previousNode );
	}

	@Override
	public void visit( BoxSingleLineComment node ) {
		markCommentPrinted( node );
		commentsPrinter.printSingleLineComment( node );

	}

	@Override
	public void visit( BoxMultiLineComment node ) {
		markCommentPrinted( node );
		commentsPrinter.printMultiLineComment( node );
	}

	@Override
	public void visit( BoxDocComment node ) {
		markCommentPrinted( node );
		commentsPrinter.printDocComment( node );
	}

	/**
	 * Removes the blanks at the end of the text printed just before, when the next text starts with a line break (the two
	 * text nodes of "a{@code <TAB>}" and "{@code <NEWLINE>}b" are one line break apart, so the tab is trailing whitespace).
	 */
	private void trimTrailingBlanksOfPreviousText() {
		var contents = getCurrentDoc().getContents();
		if ( !contents.isEmpty() && contents.get( contents.size() - 1 ) instanceof String last ) {
			int end = last.length();
			while ( end > 0 && ( last.charAt( end - 1 ) == ' ' || last.charAt( end - 1 ) == '\t' ) ) {
				end--;
			}
			if ( end != last.length() ) {
				contents.set( contents.size() - 1, last.substring( 0, end ) );
			}
		}
	}

	/**
	 * Records that a comment was printed. A measuring printer prints into a document that is thrown away, so it does not count.
	 *
	 * @param comment the comment
	 */
	private void markCommentPrinted( BoxComment comment ) {
		if ( !this.measuring ) {
			this.printedComments.add( comment );
		}
	}

	/**
	 * The parts of the template this node belongs to whose whitespace is content, or null when there are none.
	 *
	 * @param any any node of the template
	 *
	 * @return the analysis or null
	 */
	TemplateVerbatim templateVerbatim( BoxNode any ) {
		if ( !this.templateVerbatimComputed ) {
			this.templateVerbatim			= TemplateVerbatim.of( any );
			this.templateVerbatimComputed	= true;
		}
		return this.templateVerbatim;
	}

	@Override
	public void visit( BoxScript node ) {
		printPreComments( node );
		helperPrinter.printStatements( node.getStatements() );
		printPostComments( node );
		newLine();
	}

	@Override
	public void visit( BoxClass node ) {
		classPrinter.print( node, currentSourceType.peek() );
	}

	@Override
	public void visit( BoxLocalClass node ) {
		classPrinter.print( node, currentSourceType.peek() );
	}

	@Override
	public void visit( BoxInterface node ) {
		classPrinter.print( node, currentSourceType.peek() );
	}

	@Override
	public void visit( BoxScriptIsland node ) {
		printPreComments( node );
		boolean isTemplate = isTemplate();
		currentSourceType.push( BoxSourceType.BOXSCRIPT );
		if ( isTemplate ) {
			print( "<" + componentPrefix + "script>" );

			var indentDoc = pushDoc( DocType.INDENT );
			indentDoc.append( Line.HARD );
			helperPrinter.printStatements( node.getStatements() );
			var completedIndent = popDoc();
			getCurrentDoc().append( completedIndent );

			getCurrentDoc().append( Line.HARD ).append( "</" + componentPrefix + "script>" );
		} else {
			helperPrinter.printStatements( node.getStatements() );
		}
		currentSourceType.pop();
		printPostComments( node );
	}

	@Override
	public void visit( BoxTemplate node ) {
		currentSourceType.push( BoxSourceType.BOXTEMPLATE );
		printPreComments( node );
		for ( var statement : node.getStatements() ) {
			statement.accept( this );
		}
		printInsideComments( node, false );
		printPostComments( node );
		currentSourceType.pop();
	}

	@Override
	public void visit( BoxTemplateIsland node ) {
		printPreComments( node );
		print( "```" );
		currentSourceType.push( BoxSourceType.BOXTEMPLATE );
		for ( var statement : node.getStatements() ) {
			statement.accept( this );
		}
		currentSourceType.pop();
		print( "```" );
		printPostComments( node );
	}

	@Override
	public void visit( BoxBufferOutput node ) {
		boolean afterLineBreak = this.afterTemplateLineBreak;
		this.afterTemplateLineBreak = false;
		boolean printedPreComments = printPreComments( node );
		// printPreComments( node.getExpression() );
		// This node SHOULD only exist in templates
		if ( isTemplate() ) {
			if ( node.getExpression() instanceof BoxStringLiteral sLit ) {
				String value = sLit.getValue();
				// If we're in an output component, we need to escape pound signs
				if ( node.getFirstAncestorOfType( BoxComponent.class,
				    comp -> comp.getName().equalsIgnoreCase( "output" ) ) != null ) {
					value = value.replace( "#", "##" );
				}
				// When inside printTemplateBody, structural indentation is controlled
				// externally.
				// Strip leading and trailing newline+whitespace so we don't produce spurious
				// blank lines, and dedent the content so internal lines are rebased to column 0.
				if ( stripBufferLeadingWhitespace ) {
					// the line break after a comment is text that stripping removes: keep it as a line break
					if ( printedPreComments && LEADING_LINE_BREAK.matcher( value ).find() ) {
						getCurrentDoc().append( Line.HARD );
					}
					value = LEADING_LINE_BREAK.matcher( value ).replaceFirst( "" );
					if ( afterLineBreak || printedPreComments ) {
						value = value.replaceFirst( "^[\\t ]+", "" );
					}
					value	= value.replaceFirst( "[\\t ]*(?:\\r\\n|\\r|\\n)[\\t ]*$", "" );
					value	= dedentBuffer( value );
					// Emit each line as a separate doc element separated by Line.HARD so that
					// the INDENT doc can apply proper indentation to every inner line.
					if ( value.contains( "\n" ) ) {
						String[] lines = value.split( "\\r?\\n", -1 );
						for ( int i = 0; i < lines.length; i++ ) {
							if ( i > 0 ) {
								getCurrentDoc().append( Line.HARD );
							}
							print( lines[ i ] );
						}
						printPostComments( node.getExpression() );
						printPostComments( node );
						return;
					}
				}
				// Blanks at the end of a line are not content, except inside a pre or textarea
				TemplateVerbatim verbatim = templateVerbatim( node );
				if ( verbatim == null || !verbatim.isVerbatim( node ) ) {
					value = TRAILING_BLANKS.matcher( value ).replaceAll( "" );
					if ( LEADING_LINE_BREAK.matcher( value ).find() ) {
						trimTrailingBlanksOfPreviousText();
					}
				}
				print( value );
			} else if ( node.getExpression() instanceof BoxStringInterpolation sInt ) {
				stringPrinter.processStringInterp( sInt, null );
			} else {
				throw new BoxRuntimeException(
				    "Unexpected expression in buffer output: " + node.getExpression().getClass().getName() );
			}
		} else {
			print( "echo( \"" );
			stringPrinter.printQuotedExpression( node.getExpression() );
			print( "\" )" );
		}
		printPostComments( node.getExpression() );
		printPostComments( node );
	}

	@Override
	public void visit( BoxExpressionStatement node ) {
		printPreComments( node );
		if ( isTemplate() ) {
			print( "<" + componentPrefix + "set " );
			node.getExpression().accept( this );
			print( ">" );
		} else {
			if ( printSourceForCFCompat( node ) ) {
				// no-op
			} else {
				node.getExpression().accept( this );
				if ( !config.getSemicolons() && !measuring && ( nextStatementStartsWithParenOrBracket( node ) || endsWithOpenRange( node ) ) ) {
					// without it "f()" followed by "( a ) => b" or "[ 1 ].each()" reads as one expression, and so does
					// an open-ended range "x = 1.." followed by the next line
					printRequiredSemicolon();
				} else {
					printSemicolon();
				}
			}
		}
		printPostComments( node );
	}

	/**
	 * Whether a statement prints ending in an open-ended range ({@code 1..}).
	 *
	 * @param node the statement
	 *
	 * @return true when it ends with ".."
	 */
	private boolean endsWithOpenRange( BoxExpressionStatement node ) {
		Doc measured = measure( node.getExpression() );
		return measured.textWithoutBreaks().strip().endsWith( ".." );
	}

	/**
	 * Whether the statement after this one starts with "(" or "[", as written or as printed.
	 *
	 * @param node the statement
	 *
	 * @return true when the next statement would join this one without a semicolon
	 */
	private boolean nextStatementStartsWithParenOrBracket( BoxStatement node ) {
		BoxNode parent = node.getParent();
		if ( parent == null ) {
			return false;
		}
		boolean seen = false;
		for ( BoxNode sibling : parent.getChildren() ) {
			if ( sibling == node ) {
				seen = true;
			} else if ( seen && sibling instanceof BoxStatement next ) {
				String source = next.getSourceText() == null ? "" : next.getSourceText().strip();
				if ( source.startsWith( "(" ) || source.startsWith( "[" ) ) {
					return true;
				}
				// Only an expression statement can print starting with "(" or "["
				if ( ! ( next instanceof BoxExpressionStatement expressionStatement ) ) {
					return false;
				}
				String printed = measure( expressionStatement.getExpression() ).textWithoutBreaks().strip();
				return printed.startsWith( "(" ) || printed.startsWith( "[" );
			}
		}
		return false;
	}

	/**
	 * Prints an array destructuring pattern: {@code [ a, b = 1, [ c ], ...rest ]}.
	 */
	@Override
	public void visit( BoxArrayDestructuringPattern node ) {
		printPreComments( node );
		var bindings = node.getBindings();
		if ( bindings.isEmpty() ) {
			print( "[]" );
		} else {
			print( "[ " );
			for ( int i = 0; i < bindings.size(); i++ ) {
				if ( i > 0 ) {
					print( ", " );
				}
				bindings.get( i ).accept( this );
			}
			// A single binding keeps a trailing comma: "static [ a ]" would parse as an array access
			if ( bindings.size() == 1 && !bindings.get( 0 ).isRest() ) {
				print( "," );
			}
			print( " ]" );
		}
		printPostComments( node );
	}

	/**
	 * Prints one array destructuring binding: a target or nested pattern with an optional default, or a rest binding.
	 */
	@Override
	public void visit( BoxArrayDestructuringBinding node ) {
		printPreComments( node );
		printArrayDestructuringBinding( node );
		printPostComments( node );
	}

	/**
	 * Prints the body of an array destructuring binding: a rest binding as {@code ...target}, otherwise the nested pattern or the target,
	 * followed by {@code = default} when a default value is present. Comments are handled by the caller.
	 *
	 * @param node the binding to print
	 */
	private void printArrayDestructuringBinding( BoxArrayDestructuringBinding node ) {
		if ( node.isRest() ) {
			print( "..." );
			node.getTarget().accept( this );
			return;
		}
		if ( node.getPattern() != null ) {
			node.getPattern().accept( this );
		} else {
			node.getTarget().accept( this );
		}
		if ( node.getDefaultValue() != null ) {
			print( " = " );
			node.getDefaultValue().accept( this );
		}
	}

	/**
	 * Prints an object destructuring pattern: {@code { a, b: target, c: { d }, e = 1, ...rest }}.
	 */
	@Override
	public void visit( BoxObjectDestructuringPattern node ) {
		printPreComments( node );
		var bindings = node.getBindings();
		if ( bindings.isEmpty() ) {
			print( "{}" );
		} else {
			print( "{ " );
			for ( int i = 0; i < bindings.size(); i++ ) {
				if ( i > 0 ) {
					print( ", " );
				}
				bindings.get( i ).accept( this );
			}
			print( " }" );
		}
		printPostComments( node );
	}

	/**
	 * Prints one object destructuring binding. A key bound to a variable of the same name prints in shorthand ({@code a});
	 * otherwise the target or nested pattern follows a colon.
	 */
	@Override
	public void visit( BoxObjectDestructuringBinding node ) {
		printPreComments( node );
		printObjectDestructuringBinding( node );
		printPostComments( node );
	}

	/**
	 * Prints the body of an object destructuring binding: a rest binding as {@code ...target}; otherwise the key (bare when it is a
	 * plain identifier), then {@code : pattern} or {@code : target} unless the target repeats the key (the shorthand form), then
	 * {@code = default} when a default value is present. Comments are handled by the caller.
	 *
	 * @param node the binding to print
	 */
	private void printObjectDestructuringBinding( BoxObjectDestructuringBinding node ) {
		if ( node.isRest() ) {
			print( "..." );
			node.getTarget().accept( this );
			return;
		}
		String bareKey = bareDestructuringKey( node.getKey() );
		if ( bareKey != null ) {
			print( bareKey );
		} else {
			node.getKey().accept( this );
		}
		if ( node.getPattern() != null ) {
			print( ": " );
			node.getPattern().accept( this );
		} else if ( node.getTarget() != null && ! ( bareKey != null && node.getTarget() instanceof BoxIdentifier target
		    && bareKey.equalsIgnoreCase( target.getName() ) ) ) {
			print( ": " );
			node.getTarget().accept( this );
		}
		if ( node.getDefaultValue() != null ) {
			print( " = " );
			node.getDefaultValue().accept( this );
		}
	}

	/**
	 * The text of a destructuring key written as a bare name ({@code name}, not {@code "name"}), or null for any other key.
	 *
	 * @param key the key expression
	 *
	 * @return the bare key, or null
	 */
	private String bareDestructuringKey( BoxExpression key ) {
		if ( key instanceof BoxIdentifier id ) {
			return id.getName();
		}
		if ( key instanceof BoxStringLiteral str && str.getSourceText() != null && !str.getSourceText().startsWith( "\"" )
		    && !str.getSourceText().startsWith( "'" ) ) {
			return str.getValue();
		}
		return null;
	}

	@Override
	public void visit( BoxAssignment node ) {
		printPreComments( node );
		printAssignment( node );
		printPostComments( node );
	}

	/**
	 * Prints an assignment. Comments that sit between the operator and the value are moved above the assignment, because
	 * printed in place they would be re-read as trailing comments and the output would change on every pass.
	 *
	 * @param node the assignment to print
	 */
	private void printAssignment( BoxAssignment node ) {
		var currentDoc = getCurrentDoc();

		// A comment between the operator and the value ("x =\n// note\nfoo()") cannot stay there: printed after the
		// operator, the next pass reads it as a trailing comment of the statement and moves it to the end of the line,
		// so the output would change on every pass. It goes above the assignment, where it is stable.
		if ( node.getOp() != null && node.getRight() != null ) {
			// "before the value" means before its first token: the node that carries the comments (the outermost one of a
			// method chain) can start later than the comments in the middle of the chain
			var	right	= node.getRight();
			var	first	= leftmostNode( right );
			var	hoisted	= right.getComments().stream().filter( comment -> comment.isBefore( first ) ).toList();
			if ( !hoisted.isEmpty() ) {
				// the AST is shared: a node can be printed again (measured for a no semicolon check, printed twice for a
				// layout), so the comments only leave the value while it prints
				var originalComments = new ArrayList<>( right.getComments() );
				for ( var comment : hoisted ) {
					right.getComments().remove( comment );
					comment.accept( this );
					currentDoc.append( Line.HARD );
				}
				try {
					printAssignmentBody( node, currentDoc );
				} finally {
					right.setComments( originalComments );
				}
				return;
			}
		}
		printAssignmentBody( node, currentDoc );
	}

	/**
	 * Prints the assignment itself: its {@code var}, {@code final} and {@code static} modifiers, the target, then the aligned
	 * operator and the value. A declaration without an initializer ({@code var x}) prints no operator or value.
	 *
	 * @param node       the assignment to print
	 * @param currentDoc the document the output is appended to
	 */
	private void printAssignmentBody( BoxAssignment node, Doc currentDoc ) {
		if ( node.getModifiers().contains( BoxAssignmentModifier.VAR ) ) {
			currentDoc.append( "var " );
		}

		if ( node.getModifiers().contains( BoxAssignmentModifier.FINAL ) ) {
			currentDoc.append( "final " );
		}

		if ( node.getModifiers().contains( BoxAssignmentModifier.STATIC ) ) {
			currentDoc.append( "static " );
		}

		node.getLeft().accept( this );
		// for var Myvar; with no initializer.
		if ( node.getOp() != null ) {
			Integer alignPadding = this.assignmentAlignment.remove( node );
			if ( alignPadding != null && alignPadding > 0 ) {
				currentDoc.append( " ".repeat( alignPadding ) );
			}
			currentDoc.append( " " );
			currentDoc.append( node.getOp().getSymbol() );
			currentDoc.append( " " );
			node.getRight().accept( this );
		}
	}

	/**
	 * The node of a subtree that starts first in the source.
	 *
	 * @param root the subtree
	 *
	 * @return the node of the subtree (the root included) with the earliest start position
	 */
	private BoxNode leftmostNode( BoxNode root ) {
		BoxNode leftmost = root;
		for ( BoxNode candidate : root.getDescendantsOfType( BoxNode.class ) ) {
			if ( candidate.getPosition() == null || candidate instanceof BoxComment ) {
				continue;
			}
			if ( leftmost.getPosition() == null || startsBefore( candidate, leftmost ) ) {
				leftmost = candidate;
			}
		}
		return leftmost;
	}

	/**
	 * Whether a node starts strictly before another in the source, comparing line first and then column.
	 *
	 * @param a the node expected to come first; both nodes must have a position
	 * @param b the node to compare against
	 *
	 * @return true when {@code a} starts before {@code b}
	 */
	private boolean startsBefore( BoxNode a, BoxNode b ) {
		var	x	= a.getPosition().getStart();
		var	y	= b.getPosition().getStart();
		return x.getLine() < y.getLine() || ( x.getLine() == y.getLine() && x.getColumn() < y.getColumn() );
	}

	@Override
	public void visit( BoxBinaryOperation node ) {
		printPreComments( node );
		printBinaryOperation( node );
		printPostComments( node );
	}

	/**
	 * Prints a binary operation as a group that can break at the operator, using the configured operator position and padding.
	 * Keyword operators such as {@code AND} are always padded with spaces. Comments are handled by the caller.
	 *
	 * @param node the operation to print
	 */
	private void printBinaryOperation( BoxBinaryOperation node ) {
		var		currentDoc			= getCurrentDoc();

		String	operatorText		= binaryOperatorText( node );
		// A keyword operator (`AND`) always needs spaces around it
		var		needsPadding		= config.getBinaryOperatorsPadding() || Character.isLetter( operatorText.charAt( 0 ) );
		String	operatorPosition	= config.getOperators().getPosition();

		// Always create a GROUP for each binary operation
		// This allows each operation to decide independently whether to break
		var		binaryDoc			= pushDoc( DocType.GROUP );
		var		indentDoc			= pushDoc( DocType.INDENT );

		// An open-ended range has no left (..10) or no right (5..) operand: print the operator against the other side
		if ( node.getLeft() == null || node.getRight() == null ) {
			if ( node.getLeft() != null ) {
				node.getLeft().accept( this );
			}
			indentDoc.append( node.getOperator().getSymbol() );
			if ( node.getRight() != null ) {
				node.getRight().accept( this );
			}
			binaryDoc.append( popDoc() );
			currentDoc.append( popDoc() );
			return;
		}

		// Spaces are dropped only around operators the parser reads without them. A word operator (instanceOf, mod...)
		// would run into its operands, and the parser does not read "b&&c", "b&c", "b||c" or "b^c"; a sign before an
		// operand that starts with a sign keeps its space too (a - -b is not a--b).
		String symbol = node.getOperator().getSymbol();
		if ( !needsPadding && ( !UNSPACED_OPERATORS.contains( symbol ) || startsWithSign( symbol, node.getRight() ) ) ) {
			needsPadding = true;
		}

		node.getLeft().accept( this );

		if ( operatorPosition.equals( "start" ) ) {
			// Operator at start of next line: left \n op right
			indentDoc
			    .append( needsPadding ? Line.LINE : Line.SOFT )
			    .append( operatorText )
			    .append( needsPadding ? " " : "" );
		} else {
			// Operator at end of line (default "end"): left op \n right
			indentDoc
			    .append( needsPadding ? " " : "" )
			    .append( operatorText )
			    .append( needsPadding ? Line.LINE : Line.SOFT );
		}

		// "x castAs int" names the type bare; printing the parser's string literal ("int") would let a following
		// operator bind to it instead ("x castAs "int" - 1"), changing the expression
		if ( node.getOperator() == BoxBinaryOperator.CastAs && node.getRight() instanceof BoxStringLiteral type
		    && type.getSourceText() != null && !type.getSourceText().startsWith( "\"" ) && !type.getSourceText().startsWith( "'" ) ) {
			print( type.getSourceText() );
		} else {
			node.getRight().accept( this );
		}
		binaryDoc.append( popDoc() );

		currentDoc.append( popDoc() );
	}

	/**
	 * The operator of a binary operation: as written (`and`, `OR`, `&&`) when comparison_style is "preserve", else its
	 * symbol.
	 */
	private String binaryOperatorText( BoxBinaryOperation node ) {
		if ( "preserve".equals( config.getOperators().getComparisonStyle() ) && node.getOperatorText() != null ) {
			return node.getOperatorText();
		}
		return node.getOperator().getSymbol();
	}

	/**
	 * Whether an operator ends in a sign and the operand after it prints starting with one, so that without a space the
	 * two would read as a single operator.
	 *
	 * @param symbol  the operator
	 * @param operand the operand after it
	 *
	 * @return true when they must be kept apart
	 */
	private boolean startsWithSign( String symbol, BoxNode operand ) {
		char last = symbol.charAt( symbol.length() - 1 );
		if ( last != '-' && last != '+' ) {
			return false;
		}
		String text = flatText( operand );
		return text == null || text.startsWith( "-" ) || text.startsWith( "+" );
	}

	@Override
	public void visit( BoxComparisonOperation node ) {
		printPreComments( node );
		printComparisonOperation( node );
		printPostComments( node );
	}

	/**
	 * Prints a comparison as a group that can break at the operator. The operator spelling follows the {@code comparison_style}
	 * option (symbols, keywords, or the spelling used in the source); in templates {@code >} and {@code >=} always print as
	 * keywords so they cannot end the surrounding tag early. Comments are handled by the caller.
	 *
	 * @param node the comparison to print
	 */
	private void printComparisonOperation( BoxComparisonOperation node ) {
		var		currentDoc			= getCurrentDoc();
		String	operatorPosition	= config.getOperators().getPosition();
		String	comparisonStyle		= config.getOperators().getComparisonStyle();
		String	operatorStr			= switch ( comparisonStyle ) {
										case "keywords" -> node.getOperator().getKeyword();
										case "preserve" -> node.isWasKeyword()
										    ? ( node.getOperatorText() != null ? node.getOperatorText() : node.getOperator().getKeyword() )
										    : node.getOperator().getSymbol();
										default -> node.getOperator().getSymbol();
									};
		// In template mode a bare > or >= would end the surrounding tag early, e.g. <bx:if i > 1>, so always use the keyword form
		if ( isTemplate()
		    && ( node.getOperator() == BoxComparisonOperator.GreaterThan || node.getOperator() == BoxComparisonOperator.GreaterThanEquals ) ) {
			operatorStr = node.getOperator().getKeyword();
		}

		// Always create a GROUP for each comparison operation
		var	binaryDoc	= pushDoc( DocType.GROUP );
		var	indentDoc	= pushDoc( DocType.INDENT );

		node.getLeft().accept( this );

		if ( operatorPosition.equals( "start" ) ) {
			// Operator at start of next line
			indentDoc
			    .append( Line.LINE )
			    .append( operatorStr )
			    .append( " " );
		} else {
			// Operator at end of line (default "end")
			indentDoc
			    .append( " " )
			    .append( operatorStr )
			    .append( Line.LINE );
		}

		node.getRight().accept( this );
		binaryDoc.append( popDoc() );

		currentDoc.append( popDoc() );
	}

	@Override
	public void visit( BoxParenthesis node ) {
		printPreComments( node );
		printParenthesis( node );
		printPostComments( node );
	}

	/**
	 * Prints a parenthesized expression through the shared parentheses helper. Comments are handled by the caller.
	 *
	 * @param node the parenthesized expression to print
	 */
	private void printParenthesis( BoxParenthesis node ) {
		helperPrinter.printParensExpression( node.getExpression() );
	}

	/**
	 * A spread ({@code ...other}) in an array, struct or argument list. Printed without the dots, it would add the
	 * collection as one element instead of its elements.
	 */
	@Override
	public void visit( BoxSpreadExpression node ) {
		printPreComments( node );
		print( "..." );
		node.getExpression().accept( this );
		printPostComments( node );
	}

	@Override
	public void visit( BoxFunctionDeclaration node ) {
		printPreComments( node );
		functionDeclaration.print( node, currentSourceType.peek() );
		printPostComments( node );
	}

	@Override
	public void visit( BoxClosure node ) {
		printPreComments( node );
		// TODO: Make AST "remember" difference between original function(){} and ()=>{}
		// for now check the source text to see if it starts with "function"
		var isLambda = node.getSourceText() != null && !node.getSourceText().startsWith( "function" );
		if ( !isLambda ) {
			print( "function" );
		}
		parametersPrinter.print( node.getArgs() );
		// cfformat compatibility writes `function( item ){` with no space, as for function declarations
		print( isLambda ? " => " : config.getCFFormatCompatibility() ? "" : " " );

		// Closure bodies are always script, even when embedded in template attributes
		currentSourceType.push( BoxSourceType.BOXSCRIPT );
		// if the closure is a lambda, and the body is a single expression,
		// the AST has it as an expression statement, not just an expression
		// handle it here to avoid printing the semicolon
		if ( isLambda && node.getBody() instanceof BoxExpressionStatement exprStmt ) {
			printPreComments( exprStmt );
			exprStmt.getExpression().accept( this );
			printPostComments( exprStmt );
		} else {
			// otherwise, just visit the body
			node.getBody().accept( this );
		}
		currentSourceType.pop();
		printPostComments( node );
	}

	@Override
	public void visit( BoxLambda node ) {
		printPreComments( node );

		var		args			= node.getArgs();
		var		arrowParens		= config.getFunction().getArrow().getParens();

		// Check if we can omit parentheses: "avoid" mode, single param, no explicit
		// type, no default, not required, no annotations
		boolean	canOmitParens	= false;
		if ( arrowParens.equals( "avoid" ) && args.size() == 1 ) {
			var		arg				= args.get( 0 );
			// Check if type was explicitly specified (not just default "Any")
			boolean	hasExplicitType	= arg.getType() != null
			    && ( !arg.getType().equals( "Any" )
			        || ( arg.getSourceText() != null && arg.getSourceText().contains( "Any " ) ) );
			boolean	hasDefault		= arg.getValue() != null;
			boolean	isRequired		= arg.getRequired() != null && arg.getRequired();
			boolean	hasAnnotations	= arg.getAnnotations() != null && !arg.getAnnotations().isEmpty();

			canOmitParens = !hasExplicitType && !hasDefault && !isRequired && !hasAnnotations;
		}

		if ( canOmitParens ) {
			print( args.get( 0 ).getName() );
		} else {
			parametersPrinter.print( args );
		}

		print( " -> " );
		// Lambda bodies are always script, even when embedded in template attributes
		currentSourceType.push( BoxSourceType.BOXSCRIPT );
		// A single-expression body is an expression statement in the AST: print the bare expression, since a
		// trailing semicolon inside the argument list does not parse (same as an arrow closure)
		if ( node.getBody() instanceof BoxExpressionStatement exprStmt ) {
			printPreComments( exprStmt );
			exprStmt.getExpression().accept( this );
			printPostComments( exprStmt );
		} else {
			node.getBody().accept( this );
		}
		currentSourceType.pop();
		printPostComments( node );
	}

	@Override
	public void visit( BoxFunctionInvocation node ) {
		printPreComments( node );
		getCurrentDoc().append( node.getName() );
		argumentsPrinter.print( node, node.getArguments() );
		printPostComments( node );
	}

	@Override
	public void visit( BoxMethodInvocation node ) {
		var					currentDoc	= getCurrentDoc();
		List<ChainElement>	chain		= new ArrayList<>();
		BoxNode				currentNode	= node;

		// Collect the entire chain (method invocations and dot accesses)
		while ( currentNode instanceof BoxMethodInvocation methodNode ) {
			chain.add( new ChainElement( methodNode ) );
			currentNode = methodNode.getObj();
			// Also collect any dot accesses in between
			while ( currentNode instanceof BoxDotAccess dotAccess ) {
				if ( followsMethodInvocation( dotAccess ) ) {
					chain.add( new ChainElement( dotAccess ) );
					currentNode = dotAccess.getContext();
					continue;
				}

				// cfformat keeps the receiver together (`variables.mockEH` / `.$( ... )`)
				int receiverAccessesToBreak = config.getCFFormatCompatibility() ? 0
				    : Math.max(
				        0,
				        countDotAccesses( dotAccess ) - config.getChain().getKeepReceiverCount()
				    );
				for ( int i = 0; i < receiverAccessesToBreak; i++ ) {
					var receiverAccess = ( BoxDotAccess ) currentNode;
					chain.add( new ChainElement( receiverAccess ) );
					currentNode = receiverAccess.getContext();
				}
				break;
			}
		}

		// Get the root of the chain
		BoxNode root = currentNode;
		if ( !chain.isEmpty() && chain.getLast().isMethodInvocation() ) {
			root = chain.getLast().asMethodInvocation().getObj();
		} else if ( !chain.isEmpty() && chain.getLast().isDotAccess() ) {
			root = chain.getLast().asDotAccess().getContext();
		}

		// Each call's position starts at its own ".name", so the outermost call is "after" every comment written between
		// the calls and claims them all. Put each comment back before the call it precedes in the source, and print the
		// ones written before the whole chain ahead of its root.
		List<BoxComment> pending = this.pendingChainComments != null ? this.pendingChainComments : new ArrayList<>();
		this.pendingChainComments = null;
		List<BoxComment>	chainComments		= new ArrayList<>();
		List<Runnable>		restoreNameComments	= new ArrayList<>();
		for ( var element : chain ) {
			if ( element.isMethodInvocation() ) {
				var methodNode = element.asMethodInvocation();
				methodNode.getComments().stream().filter( comment -> comment.isBefore( methodNode ) ).forEach( chainComments::add );
				// A comment written before `.name(` can be attached to the name itself: printed there it would land
				// between the dot and the name, so it is printed before the call like the others
				var name = methodNode.getName();
				if ( name != null && name.getComments().stream().anyMatch( comment -> comment.isBefore( name ) ) ) {
					var nameComments = name.getComments();
					nameComments.stream().filter( comment -> comment.isBefore( name ) ).forEach( chainComments::add );
					// Hidden from the name only while this chain prints: the AST is put back as it was afterwards
					name.setComments( new ArrayList<>( nameComments.stream().filter( comment -> !comment.isBefore( name ) ).toList() ) );
					restoreNameComments.add( () -> name.setComments( nameComments ) );
				}
			}
		}
		chainComments.sort( ( a, b ) -> comparePositions( a, b ) );
		final BoxNode		chainRoot	= root;
		List<BoxComment>	leading		= new ArrayList<>( Stream.concat( chainComments.stream(), pending.stream() )
		    .filter( comment -> startsBefore( comment, chainRoot ) ).toList() );
		chainComments.removeAll( leading );
		pending.removeAll( leading );
		leading.sort( ( a, b ) -> comparePositions( a, b ) );
		for ( var comment : leading ) {
			comment.accept( this );
			getCurrentDoc().append( Line.HARD );
		}
		root.accept( this );

		int		chainSize					= chain.size();
		int		breakCount					= config.getChain().getBreakCount();
		int		breakLength					= config.getChain().getBreakLength();
		int		chainLength					= measuring ? 0 : printedChainLength( node, chain, root );
		long	methodCallCount				= chain.stream().filter( ChainElement::isMethodInvocation ).count();
		boolean	chainFirstLengthStrategy	= "chain-first".equals( config.getChain().getLengthStrategy() ) && methodCallCount > 1;
		boolean	argumentLengthRequiresBreak	= !measuring && chainFirstLengthStrategy && chain.stream()
		    .filter( ChainElement::isMethodInvocation )
		    .map( ChainElement::asMethodInvocation )
		    .anyMatch( method -> argumentsPrinter.wouldBreakByLength( method.getArguments() ) );
		boolean	multilineCallInChain		= config.getCFFormatCompatibility() && cfFormatChainBreaks( chain );
		// cfformat counts method calls ("When a method call chain has this many method calls"), not property accesses
		boolean	longChain					= config.getCFFormatCompatibility() ? methodCallCount >= breakCount : chainSize >= breakCount;
		// A comment written between the calls prints on its own line before the next call, so the chain breaks there
		boolean	commentInChain				= !chainComments.isEmpty() || !pending.isEmpty();
		boolean	shouldBreak					= commentInChain || interpolationDepth == 0
		    && ( longChain || ( !measuring && chainLength >= breakLength ) || argumentLengthRequiresBreak || multilineCallInChain );

		var		chainGroup					= pushDoc( DocType.GROUP );
		var		chainContents				= pushDoc( shouldBreak ? DocType.INDENT : DocType.ARRAY );

		// Force break if chain is long enough (by count or by length)
		if ( shouldBreak ) {
			chainContents.append( Line.BREAK_PARENT );
		}

		for ( int i = chain.size() - 1; i >= 0; i-- ) {
			var element = chain.get( i );

			if ( shouldBreak ) {
				chainContents.append( Line.HARD );
			}

			if ( element.isMethodInvocation() ) {
				var					methodNode	= element.asMethodInvocation();
				// the comments written before this call: on their own lines, ahead of it
				final boolean		last		= i == 0;
				List<BoxComment>	before		= new ArrayList<>(
				    chainComments.stream().filter( comment -> last || startsBefore( comment, methodNode ) ).toList() );
				chainComments.removeAll( before );
				var outer = pending.stream().filter( comment -> startsBefore( comment, methodNode ) ).toList();
				pending.removeAll( outer );
				before.addAll( outer );
				before.sort( ( a, b ) -> comparePositions( a, b ) );
				for ( var comment : before ) {
					comment.accept( this );
					getCurrentDoc().append( Line.HARD );
				}

				if ( methodNode.getUsedDotAccess() ) {
					if ( methodNode.isSafe() ) {
						print( "?" );
					}
					print( "." );
					methodNode.getName().accept( this );
				} else {
					print( "[ " );
					methodNode.getName().accept( this );
					print( " ]" );
				}
				argumentsPrinter.print( methodNode, methodNode.getArguments(), shouldBreak && chainFirstLengthStrategy );
				printPostComments( methodNode );
			} else if ( element.isDotAccess() ) {
				var dotAccess = element.asDotAccess();
				printPreComments( dotAccess );
				if ( dotAccess.isSafe() ) {
					print( "?" );
				}
				print( "." );
				dotAccess.getAccess().accept( this );
				printPostComments( dotAccess );
			}
		}
		chainGroup.append( popDoc() );
		currentDoc.append( popDoc() );
		restoreNameComments.forEach( Runnable::run );
	}

	/**
	 * cfformat compatibility: whether a method chain is split at its dots, because it has method_call.chain.multiline
	 * calls or more, or two or more calls one of which takes several lines (`getController()` /
	 * `.getInterceptorService()` / `.listen( function(){ ... } )`)
	 *
	 * @param node the outermost call of the chain
	 *
	 * @return true when the chain prints one call per line
	 */
	boolean chainBreaks( BoxMethodInvocation node ) {
		if ( !config.getCFFormatCompatibility() || interpolationDepth > 0 ) {
			return false;
		}
		List<ChainElement> chain = new ArrayList<>();
		for ( BoxNode current = node; current instanceof BoxMethodInvocation method; ) {
			chain.add( new ChainElement( method ) );
			current = method.getObj();
			while ( current instanceof BoxDotAccess dotAccess && followsMethodInvocation( dotAccess ) ) {
				current = dotAccess.getContext();
			}
		}
		return chain.size() >= config.getChain().getBreakCount() || cfFormatChainBreaks( chain );
	}

	private boolean cfFormatChainBreaks( List<ChainElement> chain ) {
		long calls = chain.stream().filter( ChainElement::isMethodInvocation ).count();
		return calls >= 2 && chain.stream()
		    .filter( ChainElement::isMethodInvocation )
		    .anyMatch( element -> argumentsPrinter.printsMultiline( element.asMethodInvocation().getArguments() ) );
	}

	@Override
	public void visit( BoxStaticMethodInvocation node ) {
		printPreComments( node );
		node.getObj().accept( this );
		print( "::" );
		node.getName().accept( this );
		argumentsPrinter.print( node, node.getArguments() );
		printPostComments( node );
	}

	@Override
	public void visit( BoxDotAccess node ) {
		// Check if this dot access is already being processed as part of a method chain
		// by checking if its parent is a method invocation
		if ( node.getParent() instanceof BoxMethodInvocation ) {
			// This will be handled by the method invocation visitor
			printPreComments( node );
			node.getContext().accept( this );
			if ( node.isSafe() ) {
				print( "?" );
			}
			print( "." );
			node.getAccess().accept( this );
			printPostComments( node );
			return;
		}

		var					currentDoc	= getCurrentDoc();
		List<ChainElement>	chain		= new ArrayList<>();
		BoxNode				currentNode	= node;

		// Collect the entire dot access chain
		while ( currentNode instanceof BoxDotAccess dotAccess ) {
			chain.add( new ChainElement( dotAccess ) );
			currentNode = dotAccess.getContext();
		}

		// Comments written before the property accesses, in source order. When the root is a method chain, the ones that
		// sit between its calls are handed to it (see pendingChainComments); the rest print before their access.
		List<BoxComment> dotComments = new ArrayList<>();
		for ( var element : chain ) {
			var access = element.asDotAccess();
			access.getComments().stream().filter( comment -> comment.isBefore( access ) ).forEach( dotComments::add );
		}
		dotComments.sort( ( a, b ) -> comparePositions( a, b ) );

		// A comment before the start of the whole expression ("// note" above "arguments.view") is not between the
		// accesses: printed there it would split the dotted name, and the next pass would splice it into the name.
		var	rootStart	= leftmostNode( currentNode );
		var	leading		= dotComments.stream().filter( comment -> comment.isBefore( rootStart ) ).toList();
		dotComments.removeAll( leading );
		for ( var comment : leading ) {
			comment.accept( this );
			currentDoc.append( Line.HARD );
		}

		// Get the root of the chain
		if ( currentNode instanceof BoxMethodInvocation && !dotComments.isEmpty() ) {
			this.pendingChainComments = dotComments;
		}
		currentNode.accept( this );
		this.pendingChainComments = null;

		int		chainSize	= chain.size();
		int		breakCount	= config.getChain().getBreakCount();
		int		breakLength	= config.getChain().getBreakLength();
		int		chainLength	= measuring ? 0 : printedChainLength( node, chain, currentNode );
		boolean	shouldBreak	= interpolationDepth == 0 && ( chainSize >= breakCount || ( !measuring && chainLength >= breakLength ) );

		var		chainGroup	= pushDoc( DocType.GROUP );
		var		indentGroup	= pushDoc( DocType.INDENT );

		// Force break if chain is long enough (by count or by length)
		if ( shouldBreak ) {
			indentGroup.append( Line.BREAK_PARENT );
		}

		for ( int i = chain.size() - 1; i >= 0; i-- ) {
			var element = chain.get( i );

			if ( shouldBreak ) {
				indentGroup.append( Line.HARD );
			}

			var				dotAccess	= element.asDotAccess();
			final boolean	last		= i == 0;
			var				before		= dotComments.stream().filter( comment -> last || startsBefore( comment, dotAccess ) ).toList();
			dotComments.removeAll( before );
			for ( var comment : before ) {
				// on its own line ahead of the access ("first()// note" would comment out nothing but read wrong)
				if ( !shouldBreak ) {
					indentGroup.append( Line.HARD );
				}
				comment.accept( this );
				indentGroup.append( Line.HARD );
			}
			if ( dotAccess.isSafe() ) {
				print( "?" );
			}
			print( "." );
			dotAccess.getAccess().accept( this );
			printPostComments( dotAccess );
		}
		chainGroup.append( popDoc() );
		currentDoc.append( popDoc() );
	}

	@Override
	public void visit( BoxStaticAccess node ) {
		printPreComments( node );
		node.getContext().accept( this );
		print( "::" );
		node.getAccess().accept( this );
		printPostComments( node );
	}

	@Override
	public void visit( BoxArrayAccess node ) {
		// chain.first()[ "key" ]: comments the access claimed from between the calls go back to the method chain
		List<BoxComment> leading = node.getComments().stream().filter( comment -> comment.isBefore( node ) ).toList();
		if ( node.getContext() instanceof BoxMethodInvocation && !leading.isEmpty() ) {
			List<BoxComment> handed = new ArrayList<>( leading );
			handed.sort( ( a, b ) -> comparePositions( a, b ) );
			this.pendingChainComments = handed;
			node.getContext().accept( this );
			this.pendingChainComments = null;
			// any the chain did not place come before the brackets
			for ( var comment : handed ) {
				getCurrentDoc().append( Line.HARD );
				comment.accept( this );
				getCurrentDoc().append( Line.HARD );
			}
		} else {
			printPreComments( node );
			node.getContext().accept( this );
		}
		print( "[ " );
		node.getAccess().accept( this );
		print( " ]" );
		printPostComments( node );
	}

	@Override
	public void visit( BoxFunctionalBIFAccess node ) {
		printPreComments( node );
		print( "::" );
		print( node.getName() );
		printPostComments( node );
	}

	@Override
	public void visit( BoxFunctionalMemberAccess node ) {
		printPreComments( node );
		print( "." );
		print( node.getName() );
		// A bare member reference (.getSchema) has no argument list
		if ( node.getArguments() != null ) {
			argumentsPrinter.print( node, node.getArguments() );
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxExpressionInvocation node ) {
		printPreComments( node );
		node.getExpr().accept( this );
		print( "(" );
		int size = node.getArguments().size();
		if ( size > 0 ) {
			print( " " );
		}
		for ( int i = 0; i < size; i++ ) {
			node.getArguments().get( i ).accept( this );
			if ( i < size - 1 ) {
				print( ", " );
			}
		}
		if ( size > 0 ) {
			print( " " );
		}
		print( ")" );
		printPostComments( node );
	}

	@Override
	public void visit( BoxIdentifier node ) {
		printPreComments( node );
		print( node.getName() );
		printPostComments( node );
		commentsPrinter.printLeafInsideComments( node );
	}

	@Override
	public void visit( BoxBooleanLiteral node ) {
		printPreComments( node );
		print( node.getValue() ? "true" : "false" );
		printPostComments( node );
	}

	/**
	 * A number literal as it was written. The parser stores some numbers normalized ({@code 0.95} as {@code .95}),
	 * which is the same value but not what the author wrote.
	 *
	 * @param node  the literal
	 * @param value the stored value
	 *
	 * @return the source text when it is a plain number, otherwise the stored value
	 */
	private String numberText( BoxNode node, String value ) {
		String source = node.getSourceText();
		if ( source != null ) {
			source = source.strip();
			if ( !source.isEmpty() && NUMBER_LITERAL.matcher( source ).matches() ) {
				return source;
			}
		}
		return value;
	}

	@Override
	public void visit( BoxIntegerLiteral node ) {
		printPreComments( node );
		print( numberText( node, node.getValue() ) );
		printPostComments( node );
	}

	@Override
	public void visit( BoxDecimalLiteral node ) {
		printPreComments( node );
		print( numberText( node, node.getValue() ) );
		printPostComments( node );
	}

	@Override
	public void visit( BoxNull node ) {
		printPreComments( node );
		print( "null" );
		printPostComments( node );
	}

	@Override
	public void visit( BoxScope node ) {
		printPreComments( node );
		print( node.getName() );
		printPostComments( node );
	}

	@Override
	public void visit( BoxFQN node ) {
		printPreComments( node );
		print( node.getValue() );
		printPostComments( node );
	}

	@Override
	public void visit( BoxStringLiteral node ) {
		stringPrinter.printStringLiteral( node );
	}

	@Override
	public void visit( BoxStringBuilderLiteral node ) {
		stringPrinter.printStringBuilderLiteral( node );
	}

	@Override
	public void visit( BoxStringConcat node ) {
		stringPrinter.printStringConcat( node );
	}

	@Override
	public void visit( BoxStringInterpolation node ) {
		stringPrinter.printStringInterpolation( node );
	}

	@Override
	public void visit( BoxArrayLiteral node ) {
		arrayLiteralPrinter.print( node );
	}

	@Override
	public void visit( BoxSetLiteral node ) {
		setLiteralPrinter.print( node );
	}

	@Override
	public void visit( BoxStructLiteral node ) {
		structLiteralPrinter.print( node );
	}

	@Override
	public void visit( BoxNegateOperation node ) {
		printPreComments( node );
		print( "not " );
		node.getExpr().accept( this );
		printPostComments( node );
	}

	@Override
	public void visit( BoxUnaryOperation node ) {
		printPreComments( node );
		String symbol = node.getOperator().getSymbol();
		// comparison_style "preserve" keeps `NOT x` as written (a keyword needs a space before its operand)
		if ( "preserve".equals( config.getOperators().getComparisonStyle() ) && node.getOperatorText() != null
		    && node.getOperatorText().chars().allMatch( Character::isLetter ) ) {
			symbol = node.getOperatorText() + " ";
		}
		if ( node.getOperator().isPre() ) {
			print( symbol );
			node.getExpr().accept( this );
		} else {
			node.getExpr().accept( this );
			print( symbol );
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxTernaryOperation node ) {
		printPreComments( node );

		String ternaryStyle = config.getOperators().getTernary().getStyle();

		switch ( ternaryStyle ) {
			case "always-multiline" :
				printTernaryMultiline( node );
				break;
			case "preserve" :
				// Check if original source spans multiple lines
				if ( isMultilineInSource( node ) ) {
					printTernaryMultiline( node );
				} else {
					printTernaryFlat( node );
				}
				break;
			case "flat" :
			default :
				// Use GROUP to let the printer decide based on line length
				printTernaryWithGroup( node );
				break;
		}

		printPostComments( node );
	}

	/**
	 * Print ternary on a single line (no line break opportunity)
	 */
	private void printTernaryFlat( BoxTernaryOperation node ) {
		node.getCondition().accept( this );
		print( " ? " );
		node.getWhenTrue().accept( this );
		print( " : " );
		node.getWhenFalse().accept( this );
	}

	/**
	 * Print ternary with GROUP allowing line breaks if needed
	 */
	private void printTernaryWithGroup( BoxTernaryOperation node ) {
		var		currentDoc			= getCurrentDoc();
		String	questionPosition	= config.getOperators().getTernary().getQuestionPosition();

		// Create a GROUP that can break if line is too long
		var		ternaryDoc			= pushDoc( DocType.GROUP );
		var		indentDoc			= pushDoc( DocType.INDENT );

		node.getCondition().accept( this );

		if ( questionPosition.equals( "end" ) ) {
			// Operators at end of line: condition ? \n valueIfTrue : \n valueIfFalse
			indentDoc.append( " ?" );
			indentDoc.append( Line.LINE );
			node.getWhenTrue().accept( this );
			indentDoc.append( " :" );
			indentDoc.append( Line.LINE );
			node.getWhenFalse().accept( this );
		} else {
			// Operators at start of line (default "start"): condition \n ? valueIfTrue \n :
			// valueIfFalse
			indentDoc.append( Line.LINE );
			indentDoc.append( "? " );
			node.getWhenTrue().accept( this );
			indentDoc.append( Line.LINE );
			indentDoc.append( ": " );
			node.getWhenFalse().accept( this );
		}

		ternaryDoc.append( popDoc() );
		currentDoc.append( popDoc() );
	}

	/**
	 * Print ternary always on multiple lines
	 */
	private void printTernaryMultiline( BoxTernaryOperation node ) {
		var		currentDoc			= getCurrentDoc();
		String	questionPosition	= config.getOperators().getTernary().getQuestionPosition();

		// Create a GROUP with BREAK_PARENT to force multiline
		var		ternaryDoc			= pushDoc( DocType.GROUP );
		var		indentDoc			= pushDoc( DocType.INDENT );

		node.getCondition().accept( this );

		// Force line breaks with BREAK_PARENT
		indentDoc.append( Line.BREAK_PARENT );

		if ( questionPosition.equals( "end" ) ) {
			// Operators at end of line: condition ? \n valueIfTrue : \n valueIfFalse
			indentDoc.append( " ?" );
			indentDoc.append( Line.HARD );
			node.getWhenTrue().accept( this );
			indentDoc.append( " :" );
			indentDoc.append( Line.HARD );
			node.getWhenFalse().accept( this );
		} else {
			// Operators at start of line (default "start"): condition \n ? valueIfTrue \n :
			// valueIfFalse
			indentDoc.append( Line.HARD );
			indentDoc.append( "? " );
			node.getWhenTrue().accept( this );
			indentDoc.append( Line.HARD );
			indentDoc.append( ": " );
			node.getWhenFalse().accept( this );
		}

		ternaryDoc.append( popDoc() );
		currentDoc.append( popDoc() );
	}

	/**
	 * Check if a ternary operation spans multiple lines in source
	 */
	private boolean isMultilineInSource( BoxTernaryOperation node ) {
		if ( node.getPosition() == null ) {
			return false;
		}
		int	startLine	= node.getPosition().getStart().getLine();
		int	endLine		= node.getPosition().getEnd().getLine();
		return startLine != endLine;
	}

	@Override
	public void visit( BoxNew node ) {
		printPreComments( node );
		print( "new " );
		if ( node.getPrefix() != null ) {
			node.getPrefix().accept( this );
			print( ":" );
		}
		node.getExpression().accept( this );
		argumentsPrinter.print( node, node.getArguments() );
		printPostComments( node );
	}

	// statement visitors

	@Override
	public void visit( BoxAssert node ) {
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		print( "assert " );
		node.getExpression().accept( this );
		printSemicolon();
		printPostComments( node );
	}

	@Override
	public void visit( BoxDocumentationAnnotation node ) {
		printPreComments( node );
		node.getKey().accept( this );
		if ( node.getValue() != null ) {
			print( " " );
			node.getValue().accept( this );
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxStatementBlock node ) {
		printPreComments( node );
		helperPrinter.printBlock( node, node.getBody() );
		printPostComments( node );
	}

	@Override
	public void visit( BoxStaticInitializer node ) {
		if ( !isTemplate() ) {
			printPreComments( node );
			print( "static " );
			helperPrinter.printBlock( node, node.getBody() );
			printPostComments( node );
		}
	}

	@Override
	public void visit( BoxBreak node ) {
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		if ( isTemplate() ) {
			print( "<" + componentPrefix + "break" );
			if ( node.getLabel() != null ) {
				print( " label=\"" );
				print( node.getLabel() );
				print( "\"" );
			}
			print( ">" );
		} else {
			print( "break" );
			if ( node.getLabel() != null ) {
				print( " " );
				print( node.getLabel() );
			}
			printRequiredSemicolon();
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxContinue node ) {
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		if ( isTemplate() ) {
			print( "<" + componentPrefix + "continue" );
			if ( node.getLabel() != null ) {
				print( " label=\"" );
				print( node.getLabel() );
				print( "\"" );
			}
			print( ">" );
		} else {
			print( "continue" );
			if ( node.getLabel() != null ) {
				print( " " );
				print( node.getLabel() );
			}
			printRequiredSemicolon();
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxForIn node ) {
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		if ( node.getLabel() != null ) {
			print( node.getLabel() );
			print( ": " );
		}
		print( "for (" );
		if ( config.getParensPadding() ) {
			print( " " );
		}
		if ( node.getHasVar() ) {
			print( "var " );
		}
		node.getVariable().accept( this );
		// for ( var item, index in collection ): the second (index/value) variable
		if ( node.getSecondVariable() != null ) {
			print( ", " );
			node.getSecondVariable().accept( this );
		}
		print( " in " );
		node.getExpression().accept( this );
		if ( config.getParensPadding() ) {
			print( " " );
		}
		print( ") " );
		helperPrinter.printStatementBody( node, node.getBody() );
		printPostComments( node );
	}

	@Override
	public void visit( BoxForIndex node ) {
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		if ( node.getLabel() != null ) {
			print( node.getLabel() );
			print( ": " );
		}
		print( "for (" );
		if ( config.getParensPadding() ) {
			print( " " );
		}
		if ( node.getInitializer() != null ) {
			node.getInitializer().accept( this );
		}

		print( ";" );
		if ( config.getForLoopSemicolons().getPadding() ) {
			print( " " );
		}

		if ( node.getCondition() != null ) {
			node.getCondition().accept( this );
		}

		print( ";" );
		if ( config.getForLoopSemicolons().getPadding() ) {
			print( " " );
		}

		if ( node.getStep() != null ) {
			node.getStep().accept( this );
		}
		if ( config.getParensPadding() ) {
			print( " " );
		}
		print( ") " );
		helperPrinter.printStatementBody( node, node.getBody() );
		printPostComments( node );
	}

	@Override
	public void visit( BoxImport node ) {
		printPreComments( node );
		if ( node.getTaglib() != null ) {
			print( "<" + this.componentPrefix + "import taglib=\"" + node.getTaglib() + "\" prefix=\"" + node.getTaglibPrefix() + "\">" );
			printPostComments( node );
			return;
		}
		// A taglib import (<cfimport prefix="x" taglib="/path">) has no expression in the AST: print it as written,
		// since dropping it breaks every custom tag that uses its prefix
		if ( node.getExpression() == null ) {
			if ( node.getSourceText() != null ) {
				print( node.getSourceText().strip() );
			}
			printPostComments( node );
			return;
		}
		if ( isTemplate() ) {
			// TODO: See about just changing the type of this
			BoxFQN	fqn			= ( BoxFQN ) node.getExpression();
			String	prefix		= null;
			String	className	= null;
			if ( fqn.getValue().contains( ":" ) ) {
				String[] parts = fqn.getValue().split( ":" );
				prefix		= parts[ 0 ];
				className	= parts[ 1 ];
			} else {
				className = fqn.getValue();
			}
			print( "<" + componentPrefix + "import" );
			if ( prefix != null ) {
				print( " prefix=\"" );
				print( prefix );
				print( "\"" );
			}

			print( " name=\"" );
			print( className );
			print( "\"" );

			if ( node.getAlias() != null ) {
				print( " alias=\"" );
				node.getAlias().accept( this );
				print( "\"" );
			}
			print( ">" );
		} else {
			print( "import " );
			node.getExpression().accept( this );
			if ( node.getAlias() != null ) {
				print( " as " );
				node.getAlias().accept( this );
			}
			printRequiredSemicolon();
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxComponent node ) {
		componentPrinter.print( node );
	}

	@Override
	public void visit( BoxParam node ) {
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		if ( isTemplate() ) {
			print( "<" + componentPrefix + "param" );
			if ( node.getType() != null ) {
				print( " type=\"" );
				node.getType().accept( this );
				print( "\"" );
			}
			print( " name=\"" );
			node.getVariable().accept( this );
			print( "\"" );
			if ( node.getDefaultValue() != null ) {
				print( " default=\"" );
				stringPrinter.printQuotedExpression( node.getDefaultValue() );
				print( "\"" );
			}
			print( ">" );
		} else {
			print( "param " );
			if ( node.getType() != null ) {
				if ( node.getType() instanceof BoxStringLiteral str ) {
					print( str.getValue() );
				} else {
					node.getType().accept( this );
				}
				print( " " );
			}
			if ( node.getVariable() instanceof BoxStringLiteral str ) {
				print( str.getValue().strip() );
			} else {
				node.getVariable().accept( this );
			}
			if ( node.getDefaultValue() != null ) {
				print( " = " );
				node.getDefaultValue().accept( this );
			}
			printRequiredSemicolon();
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxAnnotation node ) {
		printPreComments( node );
		if ( isTemplate() ) {
			print( " " );
			node.getKey().accept( this );
			if ( node.getValue() != null ) {
				print( "=\"" );
				stringPrinter.printQuotedExpression( node.getValue() );
				print( "\"" );
			}
		} else {
			print( "@" );
			node.getKey().accept( this );
			if ( node.getValue() != null ) {
				print( "( " );
				node.getValue().accept( this );
				print( " )" );
			}
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxProperty node ) {
		printPreComments( node );
		if ( isTemplate() ) {
			print( "<" + componentPrefix + "property" );
			helperPrinter.printKeyValueAnnotations( node.getAllAnnotations(), false );
			print( ">" );
		} else {
			if ( ( config.getAlignConsecutiveProperties() || !node.getAnnotations().isEmpty() ) && node.getSourceText() != null ) {
				print( node.getSourceText().trim() );
				printPostComments( node );
				return;
			}
			for ( var anno : node.getAnnotations() ) {
				anno.accept( this );
				newLine();
			}
			print( "property" );
			// TODO: Handle these accounting for shorcut syntax
			// also need to seperate pre and inline annotations
			var	size			= node.getPostAnnotations().size();
			var	multiline		= size >= config.getProperty().getMultiline().getElementCount();
			var	keyValuePadding	= config.getProperty().getKeyValue().getPadding();
			if ( node.getSourceText() == null ) {
				multiline = true;
			}
			if ( !multiline && node.getSourceText() != null ) {
				// The length is the width the property prints at on one line, not its source length: the source changes
				// with each pass (indentation, line breaks), and measuring it made the next pass decide differently
				int width = "property;".length();
				for ( var anno : node.getPostAnnotations() ) {
					int	keyWidth	= flatWidth( anno.getKey() );
					int	valueWidth	= anno.getValue() == null ? 0 : flatWidth( anno.getValue() );
					if ( keyWidth < 0 || valueWidth < 0 ) {
						width = Integer.MAX_VALUE;
						break;
					}
					width += 1 + keyWidth + ( anno.getValue() == null ? 0 : ( keyValuePadding ? 3 : 1 ) + valueWidth );
				}
				multiline = config.getProperty().getMultiline().getMinLength() < width;
			}

			Doc	currentDoc	= getCurrentDoc();
			Doc	propDoc		= currentDoc;

			if ( multiline ) {
				propDoc = pushDoc( DocType.INDENT );
			}

			for ( int i = 0; i < size; i++ ) {
				var anno = node.getPostAnnotations().get( i );

				if ( i < size ) {
					if ( multiline ) {
						propDoc.append( Line.HARD );
					} else {
						propDoc.append( " " );
					}
				}

				anno.getKey().accept( this );
				if ( anno.getValue() != null ) {
					propDoc.append( keyValuePadding ? " = " : "=" );
					anno.getValue().accept( this );
				}
			}
			propDoc.append( ";" );

			if ( multiline ) {
				popDoc();
				currentDoc.append( propDoc );
			}
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxRethrow node ) {
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		if ( isTemplate() ) {
			print( "<" + componentPrefix + "rethrow>" );
		} else {
			print( "rethrow" );
			printSemicolon();
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxReturn node ) {
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		if ( isTemplate() ) {
			print( "<" + componentPrefix + "return" );
			if ( node.getExpression() != null ) {
				print( " " );
				node.getExpression().accept( this );
			}
			print( ">" );
		} else {
			print( "return" );
			if ( node.getExpression() != null ) {
				print( " " );
				node.getExpression().accept( this );
				printSemicolon();
			} else {
				printRequiredSemicolon();
			}
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxReturnType node ) {
		printPreComments( node );
		if ( node.getType().equals( BoxType.Fqn ) ) {
			print( node.getFqn() );
		} else {
			print( node.getType().toString().toLowerCase() );
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxIfElse node ) {
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		doBoxIfElse( node, false );
		printPostComments( node );
	}

	private void doBoxIfElse( BoxIfElse node, boolean elseif ) {
		if ( isTemplate() ) {
			if ( elseif ) {
				print( "if " );
			} else {
				print( "<" + componentPrefix + "if " );
			}
			node.getCondition().accept( this );
			print( ">" );
			node.getThenBody().accept( this );

			if ( node.getElseBody() != null ) {
				if ( node.getElseBody() instanceof BoxStatementBlock elseBlock &&
				    elseBlock.getBody().size() == 1 &&
				    elseBlock.getBody().get( 0 ) instanceof BoxIfElse elseNode ) {
					print( "<" + componentPrefix + "else" );
					doBoxIfElse( elseNode, true );
				} else {
					print( "<" + componentPrefix + "else>" );
					node.getElseBody().accept( this );
					print( "</" + componentPrefix + "if>" );
				}
			} else {
				print( "</" + componentPrefix + "if>" );
			}
		} else {
			print( "if " );
			helperPrinter.printParensExpression( node.getCondition() );
			print( " " );

			boolean thenBodyIsBlock = node.getThenBody() instanceof BoxStatementBlock;
			helperPrinter.printStatementBody( node, node.getThenBody() );

			if ( node.getElseBody() != null ) {
				// Check for else-if pattern: else body is a block containing a single if
				// statement
				boolean isElseIf = false;
				if ( node.getElseBody() instanceof BoxStatementBlock elseBlock &&
				    elseBlock.getBody().size() == 1 &&
				    elseBlock.getBody().get( 0 ) instanceof BoxIfElse ) {
					isElseIf = true;
				}

				// Check if else body is a direct if statement (not in a block)
				boolean	isDirectElseIf		= node.getElseBody() instanceof BoxIfElse;

				// Determine spacing before "else" based on configuration
				String	elseStyle			= config.getBraces().getElseConfig().getStyle();

				// A comment written before the else branch ("}\n// note\nelse if ...") stays before the else, on its own
				// line: printed between "else" and "if" ("} else // note\nif") it changes how the else parses.
				BoxNode	elseTarget			= isElseIf ? ( ( BoxStatementBlock ) node.getElseBody() ).getBody().get( 0 ) : node.getElseBody();
				boolean	commentedElse		= hasPreComments( elseTarget ) || ( isElseIf && hasPreComments( node.getElseBody() ) );

				// A comment trailing the then block ("} // end if") stays on that line, so "else" starts the next one;
				// on the same line it would end up after "else {", attached to the else body on the next pass
				// (only for a braced then block: a single statement's trailing comment prints inside the braces added
				// around it, so it does not reach the else line)
				boolean	trailingThenComment	= node.getThenBody() instanceof BoxStatementBlock
				    && node.getThenBody().getComments().stream().anyMatch( comment -> comment.isAfter( node.getThenBody() ) );

				if ( commentedElse || trailingThenComment ) {
					newLine();
				}
				if ( commentedElse ) {
					if ( isElseIf ) {
						commentsPrinter.printPreComments( node.getElseBody(), true );
					}
					commentsPrinter.printPreComments( elseTarget, true );
				} else if ( trailingThenComment ) {
					// already on a new line
				} else if ( elseStyle.equals( "new-line" ) ) {
					// Always put else on a new line
					newLine();
				} else if ( elseStyle.equals( "same-line" ) ) {
					// Put else on same line if then body is a block, otherwise new line
					if ( thenBodyIsBlock || config.getBraces().getRequireForSingleStatement() ) {
						print( " " );
					} else {
						newLine();
					}
				} else {
					// Default to same-line behavior
					if ( thenBodyIsBlock || config.getBraces().getRequireForSingleStatement() ) {
						print( " " );
					} else {
						newLine();
					}
				}

				print( "else " );

				// For else-if, just visit the if statement directly
				if ( isElseIf ) {
					BoxStatementBlock	elseBlock	= ( BoxStatementBlock ) node.getElseBody();
					BoxIfElse			elseIfNode	= ( BoxIfElse ) elseBlock.getBody().get( 0 );
					doBoxIfElse( elseIfNode, false );
				} else if ( isDirectElseIf && commentedElse ) {
					// its leading comments were printed before "else"
					doBoxIfElse( ( BoxIfElse ) node.getElseBody(), false );
					printPostComments( node.getElseBody() );
				} else if ( isDirectElseIf ) {
					node.getElseBody().accept( this );
				} else if ( commentedElse ) {
					printStatementBodyWithoutPreComments( node, node.getElseBody() );
				} else {
					helperPrinter.printStatementBody( node, node.getElseBody() );
				}
			}
		}
	}

	/**
	 * Orders two nodes by where they start in the source.
	 *
	 * @param a a node
	 * @param b another node
	 *
	 * @return negative, zero or positive as a starts before, with or after b
	 */
	private static int comparePositions( BoxNode a, BoxNode b ) {
		if ( a.getPosition() == null || b.getPosition() == null ) {
			return 0;
		}
		var	sa	= a.getPosition().getStart();
		var	sb	= b.getPosition().getStart();
		return sa.getLine() != sb.getLine() ? sa.getLine() - sb.getLine() : sa.getColumn() - sb.getColumn();
	}

	/**
	 * Whether a comment starts before a node does.
	 *
	 * @param comment the comment
	 * @param node    the node
	 *
	 * @return true when the comment comes first
	 */
	private static boolean startsBefore( BoxComment comment, BoxNode node ) {
		return node.getPosition() == null || comparePositions( comment, node ) < 0;
	}

	/**
	 * Whether a node has comments that print before it.
	 *
	 * @param node the node
	 *
	 * @return true when at least one comment precedes it
	 */
	private boolean hasPreComments( BoxNode node ) {
		return node != null && node.getComments().stream().anyMatch( comment -> comment.isBefore( node ) );
	}

	/**
	 * Prints an else body whose leading comments were already printed before the {@code else} keyword.
	 *
	 * @param node the if/else node
	 * @param body the else body
	 */
	private void printStatementBodyWithoutPreComments( BoxIfElse node, BoxStatement body ) {
		var leading = body.getComments().stream().filter( comment -> comment.isBefore( body ) ).toList();
		body.getComments().removeAll( leading );
		try {
			helperPrinter.printStatementBody( node, body );
		} finally {
			body.getComments().addAll( 0, leading );
		}
	}

	@Override
	public void visit( BoxSwitch node ) {
		printPreComments( node );
		if ( isTemplate() ) {
			print( "<" + componentPrefix + "switch expression=\"" );
			stringPrinter.printQuotedExpression( node.getCondition() );
			print( "\">" );
			helperPrinter.printOpeningTagComments( node, node.getCases(), node.getCondition() );
			helperPrinter.printTemplateBody( node.getCases() );
			print( "</" + componentPrefix + "switch>" );
		} else {
			var currentDoc = getCurrentDoc();

			currentDoc.append( "switch " );
			helperPrinter.printParensExpression( node.getCondition() );
			currentDoc.append( " " ).append( "{" );

			var blockDoc = pushDoc( DocType.INDENT );
			blockDoc.append( Line.HARD );

			var cases = node.getCases();
			if ( cases != null && !cases.isEmpty() ) {
				var lastCase = cases.get( cases.size() - 1 );
				for ( var caseNode : cases ) {
					caseNode.accept( this );
					// if the statement is not the last one, append a hard line break
					if ( caseNode != lastCase ) {
						blockDoc.append( Line.HARD );
					}
				}
			}
			// a comment after the last case, before the closing brace, belongs to the switch itself
			printInsideComments( node, false, cases == null || cases.isEmpty() ? node : cases.get( cases.size() - 1 ) );

			currentDoc
			    .append( popDoc() )
			    .append( Line.HARD )
			    .append( "}" );
		}

		printPostComments( node );
	}

	@Override
	public void visit( BoxSwitchCase node ) {
		var currentDoc = getCurrentDoc();

		printPreComments( node );
		if ( isTemplate() ) {
			if ( node.getCondition() != null ) {
				print( "<" + componentPrefix + "case value=\"" );
				stringPrinter.printQuotedExpression( node.getCondition() );
				print( "\"" );
				if ( node.getDelimiter() != null && !node.isImplicitDelimiter() ) {
					print( " delimiters=\"" );
					stringPrinter.printQuotedExpression( node.getDelimiter() );
					print( "\"" );
				}
				print( ">" );
			} else if ( node.getBody() != null ) {
				print( "<" + componentPrefix + "defaultcase>" );
			} else {
				print( "<" + componentPrefix + "defaultcase/>" );
			}
			if ( node.getBody() != null ) {
				helperPrinter.printTemplateBody( node.getBody() );
			}
			if ( node.getCondition() != null ) {
				print( "</" + componentPrefix + "case>" );
			} else if ( node.getBody() != null ) {
				print( "</" + componentPrefix + "defaultcase>" );
			}
		} else {
			if ( node.getCondition() == null ) {
				currentDoc.append( "default:" );
			} else {
				currentDoc.append( "case " );
				node.getCondition().accept( this );
				currentDoc.append( ":" );
			}
			if ( node.getBody().size() == 1 && node.getBody().get( 0 ) instanceof BoxStatementBlock ) {
				currentDoc.append( " " );
				node.getBody().get( 0 ).accept( this );
			} else {
				var caseDoc = pushDoc( DocType.INDENT );
				caseDoc.append( Line.HARD );
				helperPrinter.printStatements( node.getBody() );
				currentDoc.append( popDoc() );
			}
		}

		printPostComments( node );
	}

	@Override
	public void visit( BoxSwitchBreakingCase node ) {
		visit( ( BoxSwitchCase ) node );
	}

	@Override
	public void visit( BoxThrow node ) {
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		print( "throw" );
		if ( node.getExpression() != null ) {
			print( " " );
			node.getExpression().accept( this );
		}
		printSemicolon();
		printPostComments( node );
	}

	@Override
	public void visit( BoxTry node ) {
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		if ( isTemplate() ) {
			print( "<" + componentPrefix + "try>" );
			// Combine try body, catches, and finally into one sequence so they all
			// print at the same indent level (one level inside <cftry>).
			var tryCombined = new ArrayList<BoxStatement>( node.getTryBody() );
			tryCombined.addAll( node.getCatches() );
			if ( node.getFinallyBody() != null && !node.getFinallyBody().isEmpty() ) {
				// Printed as a "finally" component: the component printer adds the prefix. The component adopts the
				// statements, so they are handed back to the try afterwards (printing must not change the AST).
				tryCombined.add( new ortus.boxlang.compiler.ast.statement.component.BoxComponent(
				    "finally",
				    List.of(),
				    new ArrayList<>( node.getFinallyBody() ),
				    node.getPosition(),
				    null ) );
			}
			try {
				helperPrinter.printTemplateBody( tryCombined );
			} finally {
				if ( node.getFinallyBody() != null ) {
					node.getFinallyBody().forEach( statement -> statement.setParent( node ) );
				}
			}
			print( "</" + componentPrefix + "try>" );
		} else {
			print( "try " );
			helperPrinter.printBlock( node, node.getTryBody() );
			if ( !node.getCatches().isEmpty() ) {
				for ( var catchNode : node.getCatches() ) {
					catchNode.accept( this );
				}
			}
			if ( node.getFinallyBody() != null && !node.getFinallyBody().isEmpty() ) {
				print( " finally " );
				helperPrinter.printBlock( node, node.getFinallyBody() );
			}
		}

		printPostComments( node );
	}

	@Override
	public void visit( BoxTryCatch node ) {
		// In script, a comment written before "catch" goes on its own line after the closing brace of the try, with
		// "catch" on the next line ("}\n// note\ncatch"); printed right after the brace it gave "}// note\n catch"
		boolean commentedCatch = !isTemplate() && hasPreComments( node );
		if ( commentedCatch ) {
			newLine();
		}
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		if ( isTemplate() ) {
			print( "<" + componentPrefix + "catch" );
			// a catch without a type gets a synthetic "any" (no position) from the parser, which must not be printed
			if ( !node.getCatchTypes().isEmpty() && node.getCatchTypes().get( 0 ).getPosition() != null ) {
				print( " type=\"" );
				// should only be one when in tags
				stringPrinter.printQuotedExpression( node.getCatchTypes().get( 0 ) );
				print( "\"" );
			}
			if ( node.getException() != null && node.getException() instanceof BoxIdentifier exceptionIdentifier
			    && !exceptionIdentifier.getName().equals( "bxcatch" ) ) {
				print( " name=\"" );
				node.getException().accept( this );
				print( "\"" );
			}
			print( ">" );
			helperPrinter.printTemplateBody( node.getCatchBody() );
			print( "</" + componentPrefix + "catch>" );
		} else {
			String parensPadding = config.getParensPadding() ? " " : "";
			print( ( commentedCatch ? "catch (" : " catch (" ) + parensPadding );
			int numCatchTypes = node.getCatchTypes().size();
			for ( int i = 0; i < numCatchTypes; i++ ) {
				var type = node.getCatchTypes().get( i );
				type.accept( this );
				if ( i < numCatchTypes - 1 ) {
					print( " | " );
				}
			}
			print( " " );
			node.getException().accept( this );
			print( parensPadding + ") " );
			helperPrinter.printBlock( node, node.getCatchBody() );
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxWhile node ) {
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		if ( isTemplate() ) {
			// The condition attribute holds the expression's source text as a plain string ("i < 3"); "#i < 3#" does
			// not parse there
			String condition = conditionText( node.getCondition() ).replace( "#", "##" );
			if ( condition.contains( "\"" ) && !condition.contains( "'" ) ) {
				print( "<" + componentPrefix + "while condition='" + condition + "'" );
			} else {
				print( "<" + componentPrefix + "while condition=\"" + condition.replace( "\"", "\"\"" ) + "\"" );
			}
			if ( node.getLabel() != null ) {
				print( " label=\"" );
				print( node.getLabel() );
				print( "\"" );
			}
			print( ">" );
			node.getBody().accept( this );
			print( "</" + componentPrefix + "while>" );
		} else {
			if ( node.getLabel() != null ) {
				print( node.getLabel() );
				print( ": " );
			}
			print( "while " );
			helperPrinter.printParensExpression( node.getCondition() );
			print( " " );
			helperPrinter.printStatementBody( node, node.getBody() );
		}
		printPostComments( node );
	}

	@Override
	public void visit( BoxDo node ) {
		printPreComments( node );
		if ( printSourceForCFCompat( node ) ) {
			printPostComments( node );
			return;
		}
		// No template version of this
		if ( node.getLabel() != null ) {
			print( node.getLabel() );
			print( ": " );
		}
		print( "do " );
		node.getBody().accept( this );
		print( " while " );
		helperPrinter.printParensExpression( node.getCondition() );
		printSemicolon();
		printPostComments( node );
	}

	// SQL AST Nodes

	@Override
	public void visit( SQLBooleanLiteral node ) {
		printPreComments( node );
		print( String.valueOf( node.getValue() ) );
		printPostComments( node );
	}

	@Override
	public void visit( SQLNullLiteral node ) {
		printPreComments( node );
		print( "null" );
		printPostComments( node );
	}

	@Override
	public void visit( SQLNumberLiteral node ) {
		printPreComments( node );
		print( String.valueOf( node.getValue() ) );
		printPostComments( node );
	}

	@Override
	public void visit( SQLStringLiteral node ) {
		printPreComments( node );
		print( "'" );
		print( node.getValue().replace( "'", "''" ) );
		print( "'" );
		printPostComments( node );
	}

	@Override
	public void visit( SQLBetweenOperation node ) {
		printPreComments( node );
		node.getExpression().accept( this );
		if ( node.isNot() ) {
			print( " not" );
		}
		print( " between " );
		node.getLeft().accept( this );
		print( " and " );
		node.getRight().accept( this );
		printPostComments( node );
	}

	@Override
	public void visit( SQLBinaryOperation node ) {
		printPreComments( node );
		node.getLeft().accept( this );
		print( " " );
		print( node.getOperator().getSymbol() );
		print( " " );
		node.getRight().accept( this );
		printPostComments( node );
	}

	@Override
	public void visit( SQLInOperation node ) {
		printPreComments( node );
		node.getExpression().accept( this );
		if ( node.isNot() ) {
			print( " not" );
		}
		print( " in (" );
		int size = node.getValues().size();
		if ( size > 0 ) {
			print( " " );
		}
		for ( int i = 0; i < size; i++ ) {
			node.getValues().get( i ).accept( this );
			if ( i < size - 1 ) {
				print( ", " );
			}
		}
		if ( size > 0 ) {
			print( " " );
		}
		print( ")" );
		printPostComments( node );
	}

	@Override
	public void visit( SQLInSubQueryOperation node ) {
		printPreComments( node );
		node.getExpression().accept( this );
		if ( node.isNot() ) {
			print( " not" );
		}
		print( " in (" );
		node.getSubQuery().accept( this );
		print( ")" );
		printPostComments( node );
	}

	@Override
	public void visit( SQLUnaryOperation node ) {
		printPreComments( node );
		print( node.getOperator().getSymbol() );
		node.getExpression().accept( this );
		printPostComments( node );
	}

	@Override
	public void visit( SQLCase node ) {
		printPreComments( node );
		print( "case" );
		if ( node.getInputExpression() != null ) {
			print( " " );
			node.getInputExpression().accept( this );
		}
		// increaseIndent();
		for ( var whenThen : node.getWhenThens() ) {
			whenThen.accept( this );
		}
		if ( node.getElseExpression() != null ) {
			print( " else " );
			node.getElseExpression().accept( this );
		}
		// decreaseIndent();
		print( " end" );
		printPostComments( node );
	}

	@Override
	public void visit( SQLCaseWhenThen node ) {
		printPreComments( node );
		print( " when " );
		node.getWhenExpression().accept( this );
		print( " then " );
		node.getThenExpression().accept( this );
		printPostComments( node );
	}

	@Override
	public void visit( SQLColumn node ) {
		printPreComments( node );
		// TODO, actually track in the SQLColumn node what we had for the original table
		// reference
		if ( node.getTable() != null && node.getTable() instanceof SQLTableVariable stv ) {
			print( stv.getAlias() != null ? stv.getAlias().getName() : stv.getName().getName() );
			print( "." );
		}
		print( node.getName().getName() );
		printPostComments( node );
	}

	@Override
	public void visit( SQLCountFunction node ) {
		printPreComments( node );
		print( "count( " );
		if ( node.isDistinct() ) {
			print( "distinct " );
		}
		node.getArguments().get( 0 ).accept( this );
		print( " )" );
		printPostComments( node );
	}

	@Override
	public void visit( SQLFunction node ) {
		printPreComments( node );
		print( node.getName().getName() );
		print( "(" );
		int size = node.getArguments().size();
		if ( size > 0 ) {
			print( " " );
		}
		for ( int i = 0; i < size; i++ ) {
			node.getArguments().get( i ).accept( this );
			if ( i < size - 1 ) {
				print( ", " );
			}
		}
		if ( size > 0 ) {
			print( " " );
		}
		print( ")" );
		printPostComments( node );
	}

	@Override
	public void visit( SQLOrderBy node ) {
		printPreComments( node );
		node.getExpression().accept( this );
		if ( !node.isAscending() ) {
			print( " desc" );
		}
		printPostComments( node );
	}

	@Override
	public void visit( SQLParam node ) {
		printPreComments( node );
		if ( node.getName() != null ) {
			print( ":" );
			print( node.getName() );
		} else {
			// I need this to be a unique for each ordered param
			print( "? /* position: " );
			print( String.valueOf( node.getPosition() ) );
			print( " */" );

		}
		printPostComments( node );
	}

	@Override
	public void visit( SQLParenthesis node ) {
		printPreComments( node );
		print( "( " );
		node.getExpression().accept( this );
		print( " )" );
		printPostComments( node );
	}

	@Override
	public void visit( SQLStarExpression node ) {
		printPreComments( node );
		// TODO, actually track in the SQLColumn node what we had for the original table
		// reference
		if ( node.getTable() != null && node.getTable() instanceof SQLTableVariable stv ) {
			print( stv.getAlias() != null ? stv.getAlias().getName() : stv.getName().getName() );
			print( "." );
		}
		print( "*" );
		printPostComments( node );
	}

	/**
	 * The length of a chain as it prints on one line, without whitespace (the measure the break length is set against).
	 * Measured from the printed form, so the decision does not change when the formatter has rewritten the chain's
	 * source; falls back to the source measure when part of the chain always prints on several lines.
	 *
	 * @param chainNode the outermost node of the chain
	 * @param chain     the chain elements
	 * @param root      the chain's receiver
	 *
	 * @return the length
	 */
	private int printedChainLength( BoxNode chainNode, List<ChainElement> chain, BoxNode root ) {
		// A chain that cannot print on one line (a closure with a body) is measured from its printed text without the line
		// breaks, not from its source: the source changes between passes (semicolons, comments, spacing)
		Doc measured = measure( chainNode );
		return WHITESPACE_RUN.matcher( measured.textWithoutBreaks() ).replaceAll( "" ).length();
	}

	/**
	 * Determines whether a dot access follows a method invocation and is therefore
	 * part of the fluent chain rather than part of its initial receiver path.
	 *
	 * @param dotAccess dot access to inspect
	 *
	 * @return true when the dot access is rooted in a method invocation
	 */
	private boolean followsMethodInvocation( BoxDotAccess dotAccess ) {
		BoxNode context = dotAccess.getContext();
		while ( context instanceof BoxDotAccess nestedDotAccess ) {
			context = nestedDotAccess.getContext();
		}
		return context instanceof BoxMethodInvocation;
	}

	/**
	 * Count consecutive dot accesses in a receiver path.
	 *
	 * @param node receiver path root
	 *
	 * @return the number of dot accesses
	 */
	private int countDotAccesses( BoxNode node ) {
		int count = 0;
		while ( node instanceof BoxDotAccess dotAccess ) {
			count++;
			node = dotAccess.getContext();
		}
		return count;
	}

	/**
	 * Helper class to represent an element in a chain (either method invocation or
	 * dot access)
	 */
	private static class ChainElement {

		private final BoxMethodInvocation	methodInvocation;
		private final BoxDotAccess			dotAccess;

		ChainElement( BoxMethodInvocation methodInvocation ) {
			this.methodInvocation	= methodInvocation;
			this.dotAccess			= null;
		}

		ChainElement( BoxDotAccess dotAccess ) {
			this.methodInvocation	= null;
			this.dotAccess			= dotAccess;
		}

		boolean isMethodInvocation() {
			return methodInvocation != null;
		}

		boolean isDotAccess() {
			return dotAccess != null;
		}

		BoxMethodInvocation asMethodInvocation() {
			return methodInvocation;
		}

		BoxDotAccess asDotAccess() {
			return dotAccess;
		}
	}

}
