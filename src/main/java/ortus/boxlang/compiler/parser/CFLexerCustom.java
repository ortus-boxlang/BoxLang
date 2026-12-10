/**
 * [BoxLang]
 * <p>
 * Copyright [2023] [Ortus Solutions, Corp]
 * <p>
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the
 * License. You may obtain a copy of the License at
 * <p>
 * http://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS"
 * BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the specific language
 * governing permissions and limitations under the License.
 */
package ortus.boxlang.compiler.parser;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.CommonToken;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.TokenSource;
import org.antlr.v4.runtime.misc.Pair;

import ortus.boxlang.parser.antlr.CFLexer;
import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.dynamic.casters.BooleanCaster;
import ortus.boxlang.runtime.services.ComponentService;

/**
 * I extend the generated ANTLR lexer to add some custom methods for getting unpopped modes
 * so we can perform better validation after parsing.
 */
@SuppressWarnings( "unchecked" )
public class CFLexerCustom extends CFLexer {

	public static boolean						debug					= false;

	/**
	 * If the last token was an elseif
	 */
	Boolean										inElseIf				= false;

	/**
	 * Track the special token COMPONENT_CLOSE_EQUAL that happens when we have >= ending a component like cfif and need to break this into two tokens.
	 */
	Boolean										inComponentCloseEqual	= false;

	/**
	 * A reference to the last component close equal token
	 */
	Token										lastComponentCloseEqual	= null;

	/**
	 * Are we in the body of a switch statement
	 */
	Boolean										inSwitchBody			= false;

	/**
	 * Curly brace count in switch body
	 */
	int											switchCurlyCount		= 0;

	/**
	 * Are we inside of the parens of a for statement
	 */
	Boolean										inForParen				= false;

	/**
	 * Count of parenthesis after a for
	 */
	int											forParenCount			= 0;

	/**
	 * A reference to the last elseif token
	 */
	Token										lastElseIf				= null;

	/**
	 * A reference to the last token
	 */
	Token										lastToken				= null;

	/**
	 * Does the parser expect a class or interface in this code?
	 */
	boolean										classIsExpected			= false;

	/**
	 * Have we reached the class token yet?
	 */
	boolean										classTokenReached		= false;

	/**
	 * Have we started the class body yet?
	 */
	boolean										classBodyStarted		= false;

	/**
	 * Tracks if we just closed a #var# (IDENTIFIER followed by ICHAR).
	 * This prevents incorrect parsing of expressions like #foo# EQ #bar#
	 * where EQ appears to be encased in pound signs but is not.
	 */
	boolean										justClosedPoundVar		= false;

	/**
	 * Are we inside an opening function tag's attributes?
	 */
	boolean										inFunctionOpeningTag	= false;

	/**
	 * Are we inside an opening component tag's attributes?
	 */
	boolean										inComponentOpeningTag	= false;

	/**
	 * Has the component's output attribute been determined to be true?
	 */
	boolean										componentOutputIsTrue	= false;

	/**
	 * Did we just see ATTRIBUTE_NAME "output" and are looking for the equals sign?
	 */
	boolean										lookingForOutputEquals	= false;

	/**
	 * Are we currently capturing the output attribute value?
	 */
	boolean										capturingOutputValue	= false;

	/**
	 * The captured output attribute value text
	 */
	StringBuilder								outputValueCapture		= new StringBuilder();

	/**
	 * Has the output attribute been determined to be true for this function?
	 */
	boolean										functionOutputIsTrue	= false;

	/**
	 * Stack tracking whether each nested function level has output=true
	 * Each lexer instance is only used in one thread, so not using ConcurrentLinkedDeque here.
	 */
	Deque<Boolean>								functionOutputStack		= new ArrayDeque<>();

	/**
	 * Are we inside the opening tag of a <cfimport>?
	 */
	boolean										inImportTag				= false;

	/**
	 * The import attribute (prefix or taglib) whose value we expect after the next equals sign, or null
	 */
	String										importAttributeName		= null;

	/**
	 * Are we currently capturing the value of the import attribute named in importAttributeName?
	 */
	boolean										capturingImportValue	= false;

	/**
	 * Did the captured import attribute value contain an expression? Only literal values can be resolved while lexing.
	 */
	boolean										importValueIsDynamic	= false;

	/**
	 * The captured import attribute value text
	 */
	StringBuilder								importValueCapture		= new StringBuilder();

	/**
	 * The literal prefix and taglib values of the current <cfimport> tag
	 */
	String										importPrefix			= null;
	String										importTaglib			= null;

	/**
	 * Tokens that end an operator. Instead of having "less than" or "less than or equal to" as a single token sequence,
	 * we'll just check for the ending token ("than", or "to")
	 */
	private static final Set<Integer>			operatorEndingTokens	= Set.of( AND, AMPAMP, EQ, EQUAL, EQEQ, GT, GTSIGN, GTE, GE, GTESIGN, LT, LTSIGN,
	    LTE,
	    LE, LTESIGN, NEQ, BANGEQUAL, LESSTHANGREATERTHAN, OR, PIPEPIPE, AMPERSAND, ELVIS, EQUALSIGN, ARROW_RIGHT, MINUS, PERCENT, POWER, QM, SLASH, STAR,
	    CONCATEQUAL, PLUSEQUAL, MINUSEQUAL, STAREQUAL, SLASHEQUAL, MODEQUAL, PLUS, /* PLUSPLUS, */TEQ, TENQ, BITWISE_OR, BITWISE_AND, BITWISE_XOR,
	    BITWISE_COMPLEMENT, BITWISE_SIGNED_LEFT_SHIFT, BITWISE_SIGNED_RIGHT_SHIFT, BITWISE_UNSIGNED_RIGHT_SHIFT, NOT, THAN, TO, INSTANCEOF, IN, CONTAINS, IS );

	/**
	 * Tokens that can be used as labeled loops
	 */
	private static final Set<Integer>			labeledLoopTokens		= Set.of( WHILE, FOR );

	private static final Map<Integer, Object>	operatorStartingChars	= new HashMap<>();

	static {
		List<String> operators = Arrays.asList(
		    "AND", "&&", "EQ", "EQUAL", "==", "GT", ">", "GTE", "GE", ">=", "LT", "<", "LTE", "LE", "<=",
		    "NEQ", "!=", "<>", "OR", "||", "&", "=", "?:", "=>", "-", "%", "^", "?", "/", "*", "&=", "+=", "-=", "*=", "/=", "%=", "+",
		    "++", "===", "!==", "b|", "b&", "b^", "b~", "b<<", "b>>", "b>>>", "IS", "LESS", "GREATER", "DOES", "INSTANCEOF", "CONTAINS"
		);

		for ( String op : operators ) {
			Map<Integer, Object> current = operatorStartingChars;
			for ( int i = 0; i < op.length(); i++ ) {
				int c = ( int ) op.charAt( i );
				if ( !current.containsKey( c ) ) {
					current.put( c, new HashMap<Integer, Object>() );
				}
				current = ( Map<Integer, Object> ) current.get( c );
				if ( i == op.length() - 1 ) {
					current.put( -99, null );
				}
			}
		}
	}

	/**
	 * Try and track what tokens can't preceed operators. This prolly won't be an exhaustive list, but trying to cover as may bases as we can.
	 * operator words above, when followed by a `(` will be treated as an identifier ONLY if they are preceeded by a token in this list, or there is no previous token
	 */
	private static final Set<Integer>	tokensThatDoNoPreceedeOperators	= Set.of( LPAREN, LBRACE, RBRACE, LBRACKET, SEMICOLON, RETURN, COLON, DOT, COMMA, AND,
	    EQ, EQUAL, EQV, GE, GT, GTE, IMP, IS, LE, LT, LTE, MOD, NEQ, NOT, OR, THAN, XOR, AMPAMP, EQEQ, GTSIGN, GTESIGN, LTSIGN, LTESIGN, BANGEQUAL,
	    LESSTHANGREATERTHAN, BANG, PIPEPIPE, AMPERSAND, ARROW, BACKSLASH, COLONCOLON, ELVIS, EQUALSIGN, ARROW_RIGHT, MINUS, MINUSMINUS, PIPE, PERCENT, POWER,
	    QM, SLASH, STAR, CONCATEQUAL, PLUSEQUAL, MINUSEQUAL, STAREQUAL, SLASHEQUAL, MODEQUAL, PLUS, PLUSPLUS, TEQ, TENQ, TEMPLATE_IF, TEMPLATE_ELSEIF,
	    TEMPLATE_SET, TEMPLATE_RETURN, SWITCH );

	/**
	 * These are tokens which can be the end of an operator, or maybe a function call!
	 */
	private static final Set<Integer>	endingOperatorWords				= Set.of( AND, EQ, EQUAL, EQV, GE, GT, GTE, IMP, IS, LE, LT, LTE, MOD, NEQ, NOT, OR,
	    THAN, XOR );

	/**
	 * Keywords that may be identifiers
	 */
	private static final Set<Integer>	keywordsThatMayBeIdentifiers	= Set.of( ABSTRACT, AS, BREAK, CASE, CASTAS, CATCH, COMPONENT,
	    CONTAIN, CONTAINS, CONTINUE, DEFAULT, DO, DOES, ELSE, FINAL, FINALLY, FOR, FUNCTION, IF, IMPORT, IN, INCLUDE, INSTANCEOF, INTERFACE, JAVA,
	    NEW, NULL, PACKAGE, PARAM, PRIVATE, PROPERTY, PUBLIC, REMOTE, REQUIRED, RETHROW, RETURN, STATIC,
	    THROW, TO, TRY, VAR, WHEN, WHILE, TRUE, FALSE, SWITCH, PREFIXEDIDENTIFIER,
	    // operator words
	    AND, EQ, EQUAL, EQV, GE, GREATER, GT, GTE, IMP, IS, LE, LESS, LT, LTE, MOD, NEQ, NOT, OR, THAN, XOR );

	/**
	 * Keywords that represent a value
	 */
	private static final Set<Integer>	keywordsThatAreValues			= Set.of( NULL, TRUE, FALSE );

	/**
	 * Keywords that legtimatley have trailing (
	 */
	private static final Set<Integer>	keywordsThatComeBeforeLParen	= Set.of( CATCH, FOR, FUNCTION, IF, WHILE, SWITCH, NOT, AND, EQ, EQUAL, EQV, GE, GT,
	    GTE, IMP, IS, LE, LT, LTE, MOD, NEQ, OR, THAN, XOR, IN ); // , ASSERT -without assert here, you can't use an expression wrapped in parens

	/**
	 * The mode for the lexer to start in
	 */
	private int							defaultMode;

	/**
	 * The error listener
	 */
	ErrorListener						errorListener;

	/**
	 * The parser
	 */
	CFParser							parser;

	private final ComponentService		componentService				= BoxRuntime.getInstance().getComponentService();

	/**
	 * Constructor
	 *
	 * @param input input stream
	 */
	public CFLexerCustom( CharStream input, int defaultMode, ErrorListener errorListener, CFParser parser ) {
		super( input );
		this.defaultMode	= defaultMode;
		this.errorListener	= errorListener;
		this.parser			= parser;
		reset();
	}

	/**
	 * Check if there are unpopped modes on the Lexer's mode stack
	 *
	 * @return true if there are unpopped modes
	 */
	public boolean hasUnpoppedModes() {
		return !_modeStack.isEmpty()
		    && ! ( _modeStack.peek() == DEFAULT_MODE && _mode == DEFAULT_SCRIPT_MODE )
		    && ! ( _modeStack.peek() == DEFAULT_MODE && _mode == DEFAULT_TEMPLATE_MODE );
	}

	/**
	 * Get the unpopped modes on the Lexer's mode stack
	 *
	 * @return list of unpopped modes
	 */
	public List<Integer> getUnpoppedModesInts() {
		List<Integer> results = new ArrayList<Integer>();
		for ( int mode : _modeStack.toArray() ) {
			results.add( 0, mode );
		}
		results.add( 0, _mode );
		return results;
	}

	/**
	 * Get the unpopped modes on the Lexer's mode stack
	 *
	 * @return list of unpopped modes
	 */
	public List<String> getUnpoppedModes() {
		return getUnpoppedModesInts().stream().map( mode -> modeNames[ mode ] ).toList();
	}

	/**
	 * Check if the last mode was a specific mode
	 *
	 * @param mode mode to check
	 *
	 * @return true if the last mode was the specified mode
	 */
	public boolean lastModeWas( int mode ) {
		if ( !hasUnpoppedModes() ) {
			return false;
		}
		return getUnpoppedModesInts().get( 0 ) == mode;
	}

	/**
	 * Get the last token of a specific type
	 *
	 * @param type type of token to find
	 *
	 * @return the last token of the specified type
	 */
	public Token findPreviousToken( int type ) {
		reset();
		var tokens = getAllTokens();
		for ( int i = tokens.size() - 1; i >= 0; i-- ) {
			Token t = tokens.get( i );
			if ( t.getType() == type ) {
				return t;
			}
		}
		return null;
	}

	/**
	 * Supporting silly behavior of
	 * if( condition ) {
	 * } elseif( condition ) {
	 * }
	 * but it totally messed with the grammar to return a single elseif token
	 * so we're changing any elseif tokens to be two tokens.
	 */
	public Token nextToken() {
		// If we're in the middle of an elseif workaround, then return an else token
		if ( inElseIf ) {
			inElseIf = false;
			CommonToken ifToken = new CommonToken( new Pair<TokenSource, CharStream>( this, this._input ), CFLexer.IF, DEFAULT_TOKEN_CHANNEL,
			    lastElseIf.getStartIndex() + 4, lastElseIf.getStopIndex() );
			ifToken.setText( "if" );
			lastToken = ifToken;
			return setLastToken( ifToken );
		}
		if ( inComponentCloseEqual ) {
			inComponentCloseEqual = false;
			CommonToken equalToken = new CommonToken( new Pair<TokenSource, CharStream>( this, this._input ), CFLexer.CONTENT_TEXT, DEFAULT_TOKEN_CHANNEL,
			    lastComponentCloseEqual.getStartIndex() + 1, lastComponentCloseEqual.getStopIndex() );
			equalToken.setText( "=" );
			return setLastToken( equalToken );
		}
		Token	nextToken		= super.nextToken();
		int		nextTokenType	= nextToken.getType();

		switch ( nextTokenType ) {

			case CFLexer.ELSEIF :
				// If this is actually in the context of if(){} elseif(){} then we need to return an else token
				if ( lastTokenWas( RBRACE ) && nextNonWhiteSpaceCharIs( '(' ) ) {
					// if the next token is elseif, then return if instead of elseif and set a flag that tells us on the next
					// call to nextToken(), we need to return an else token.
					inElseIf	= true;
					lastElseIf	= nextToken;
					CommonToken elseToken = new CommonToken( new Pair<TokenSource, CharStream>( this, this._input ), CFLexer.ELSE, DEFAULT_TOKEN_CHANNEL,
					    nextToken.getStartIndex(), nextToken.getStopIndex() - 2 );
					elseToken.setText( "else" );
					return setLastToken( elseToken );
				} else {
					// If this was just elseif = "brad" etc then just make it an identifer
					( ( CommonToken ) nextToken ).setType( IDENTIFIER );
					return setLastToken( nextToken );
				}

			case CFLexer.UNEXPECTED_EXPRESSION_END :
				errorListener.semanticError( "Unexpected end of expression", parser.getPosition( nextToken ) );
				( ( CommonToken ) nextToken ).setType( COMPONENT_OPEN );
				return setLastToken( nextToken );

			case CFLexer.COMPONENT_CLOSE_EQUAL :
				inComponentCloseEqual = true;
				lastComponentCloseEqual = nextToken;
				CommonToken componentCloseToken = new CommonToken( new Pair<TokenSource, CharStream>( this, this._input ), CFLexer.COMPONENT_CLOSE,
				    DEFAULT_TOKEN_CHANNEL,
				    nextToken.getStartIndex(), nextToken.getStopIndex() - 1 );
				componentCloseToken.setText( ">" );
				return setLastToken( componentCloseToken );

			default :

				// --- Function output=true tracking ---
				handleFunctionOutputTracking( nextToken, nextTokenType );

				// --- <cfimport taglib="..." prefix="..."> tracking ---
				handleTaglibImportTracking( nextToken, nextTokenType );

				if ( keywordsThatMayBeIdentifiers.contains( nextTokenType ) ) {
					// Let's run a series of tests to determine if this keyword is being used as an identifier (variable, function name) and is NOT a keyword
					boolean isIdentifier = false;

					if ( nextTokenType == NULL && !nextNonWhiteSpaceCharIs( '(' )
					    && !nextNonWhiteSpaceCharIs( '.' )
					    && !nextNonWhiteSpaceCharIs( '=' )
					    && !lastTokenWas( DOT )
					    && ( !nextNonWhiteSpaceCharIs( ':' ) || lastTokenOneOf( new int[] { CASE, QM } ) ) ) {
						// any null but foo.null, null.foo, and null() and null = foo and null : (unless it's in a case statement or ternary operator)
						isIdentifier = false;
					} else if ( ( nextTokenType == FALSE || nextTokenType == TRUE ) && !nextNonWhiteSpaceCharIs( '(' )
					    && !lastTokenWas( DOT )
					    && ( !nextNonWhiteSpaceCharIs( ':' ) || lastTokenOneOf( new int[] { CASE, QM } ) ) ) {
						// any true is the keyword except foo.true, and true() and true : (unless it's in a case statement or ternary operator)
						// any false is the keyword except foo.false, and false() and false : (unless it's in a case statement or ternary operator)
						isIdentifier = false;
					} else if ( endingOperatorWords.contains( nextTokenType ) && nextTokenType != NOT && nextNonWhiteSpaceCharIs( '(' )
					    && lastToken != null && tokensThatDoNoPreceedeOperators.contains( lastToken.getType() ) ) {
						// <bx:if and( param ) >
						// but ignore <bx:if not( param ) >
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText()
							    + "] token to identifer because it is a binary operator name which appears to be a function call" );
						isIdentifier = true;
					} else if ( inForParen && nextCharsAreWord( "IN" ) ) {
						// for( param in foo )
						isIdentifier = true;
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because it's before the IN a for in statement" );
					} else if ( ( nextTokenType == BREAK || nextTokenType == CASE ) && inSwitchBody ) {
						// switch( foo ) { case 1: break; }
						isIdentifier = false;
					} else if ( nextTokenType == RETURN && !lastTokenWas( DOT ) && !wrappedInPounds( nextToken ) &&
					    ( nextNonWhiteSpaceCharIsOneOf( new int[] { '(', '{', '[', ';', '}', '\'', '"', '-', '+', '_', '$' } ) || nextNonWhiteSpaceIsAnyChar()
					        || nextNonWhiteSpaceIsAnyDigit() ) ) {
						// return foo;
						// return 42
						// return (foo)
						// return []
						// return {}
						// return -4
						// return +"4"
						// return _foo;
						// return $foo;
						// { return }
						// ignore foo.return
						// ignore #return#
						isIdentifier = false;
					} else if ( nextTokenType == PARAM && ( ( lastTokenWas( DOT ) || lastTokenWas( LPAREN ) || nextNonWhiteSpaceCharIs( ')' ) )
					    || ! ( nextNonWhiteSpaceCharIsOneOf( new int[] { '\'', '"' } ) || nextNonWhiteSpaceIsAnyChar() ) ) ) {
						// param foo="bar"
						// return 'foo'="bar"
						// return "foo"="bar"
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because it's not an actual param statement" );
						isIdentifier = true;
					} else if ( nextTokenType == FUNCTION && !lastTokenWas( DOT ) && nextNonWhiteSpaceCharIs( '(' ) && !lastTokenWas( FUNCTION ) ) {
						// foo = function() {}
						// foo( value, function(){} )
						isIdentifier = false;
					} else if ( nextTokenType == REQUIRED && !lastTokenWas( DOT ) && getParenCount() > 0
					    && ( nextNonWhiteSpaceIsAnyChar() || nextNonWhiteSpaceCharIs( '_' ) || nextNonWhiteSpaceCharIs( '$' ) ) ) {
						// function foo( required string bar )
						isIdentifier = false;
					} else if ( ( nextTokenType == VAR || nextTokenType == FINAL || nextTokenType == STATIC ) && !lastTokenWas( DOT )
					    && ( nextNonWhiteSpaceIsAnyChar() || nextNonWhiteSpaceCharIs( '\'' ) || nextNonWhiteSpaceCharIs( '"'
					    ) || nextNonWhiteSpaceCharIs( '{' ) )
					    && ( !nextNonWhiteSpaceCharsAre( operatorStartingChars ) || nextWordIsDeclaredName() )
					    && ( lastToken == null || !operatorEndingTokens.contains( lastToken.getType() ) ) ) {
						// var foo = "bar"
						// final foo = "bar"
						// static foo = "bar"
						// var { foo } = data
						isIdentifier = false;
					} else if ( nextTokenType == STATIC && !lastTokenWas( DOT ) && nextNonWhiteSpaceCharIs( '[' ) && !isStaticArrayDestructuring() ) {
						// static[ name ] = value is bracket access into the static scope (BL-2750)
						// static [ a, b ] = data stays a destructuring declaration
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because it is static scope bracket access" );
						isIdentifier = true;
					} else if ( ( nextTokenType == VAR || nextTokenType == FINAL || nextTokenType == STATIC ) && !lastTokenWas( DOT )
					    && nextNonWhiteSpaceCharIs( '[' )
					    && ( lastToken == null || lastTokenWas( SEMICOLON ) || lastTokenWas( LBRACE ) || lastTokenWas( RBRACE )
					        || lastTokenWas( RPAREN ) || ( inForParen && lastTokenWas( LPAREN ) ) ) ) {
						// var [ first, second ] = data
						// final [ first, ...rest ] = data
						isIdentifier = false;
					} else if ( nextTokenType == NEW && !lastTokenWas( DOT )
					    && ( nextNonWhiteSpaceIsAnyChar() || nextNonWhiteSpaceCharIs( '\'' ) || nextNonWhiteSpaceCharIs( '"' )
					        || nextNonWhiteSpaceCharIs( '_' ) )
					    && !nextNonWhiteSpaceCharsAre( operatorStartingChars ) ) {
						// foo = new Bar() is fine
						// new "Bar"() is fine
						// new 'Bar'() is fine
						// new _Bar() is fine
						// but ignore "new is 1" because there is an operator after new
						isIdentifier = false;
					} else if ( nextTokenType == FUNCTION && !isFunctionDeclaration( nextToken ) ) {
						// function function foo();
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because it is not a function declaration" );
						isIdentifier = true;
					} else if ( nextNonWhiteSpaceCharIs( ':' ) && ! ( nextTokenType == DEFAULT && inSwitchBody ) && ! ( lastTokenWas( EQUALSIGN ) ) ) {
						// left side of a : which is usually { foo : bar }
						// however, ignore default: in a switch body.
						// also ignore condition ? foo = true : bar = false
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because next char is a colon" );
						isIdentifier = true;
					} else if ( lastToken != null && operatorEndingTokens.contains( lastToken.getType() )
					    && ! ( nextTokenType == CONTAIN && lastTokenWas( NOT ) )
					    && ! ( nextTokenType == EQUAL && lastTokenWas( NOT ) )
					    && ! ( nextTokenType == TO && lastTokenWas( EQUAL ) )
					    && ! ( nextTokenType == OR && lastTokenWas( THAN ) )
					    && ! ( nextTokenType == EQUAL && lastTokenWas( OR ) )
					    && nextTokenType != NOT
					    && !keywordsThatAreValues.contains( nextTokenType ) ) {
						// right side of an operator token like foo == switch
						// but NOT CONTAINS and EQUAL TO are fine
						// also leave 5 AND NOT false alone
						// also leave greater than or equal to alone
						// Ignore foo = true
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because last token was the end of an operator" );

						isIdentifier = true;
					} else if ( lastTokenWas( FUNCTION ) ) {
						// function in() {}
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because last token was function" );
						isIdentifier = true;
					} else if ( nextTokenType == IN && !lastTokenWas( IDENTIFIER ) ) {
						// in() is a function call
						// but for( item in ( [] ) ) is not
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because it is not preceded by an identifier" );
						isIdentifier = true;
					} else if ( nextNonWhiteSpaceCharIs( ',' ) ) {
						// followed by a ,
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because next char is a comma" );
						isIdentifier = true;
					} else if ( lastTokenWas( COMMA )
					    && ! ( nextTokenType == NOT && ( nextNonWhiteSpaceCharIs( '(' ) || nextNonWhiteSpaceIsAnyChar() || nextNonWhiteSpaceIsAnyDigit() ) ) ) {
						// preceeded by a ,
						// ignore func( arg, NOT arg2 )
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because last token was a comma" );
						isIdentifier = true;
					} else if ( lastTokenWas( COLON ) && nextTokenType != DO
					    && ! ( nextTokenType == NOT
					        && ! ( nextNonWhiteSpaceCharIs( ',' ) || nextNonWhiteSpaceCharsAre( operatorStartingChars ) || nextNonWhiteSpaceCharIs( '}' ) ) )
					    && ! ( labeledLoopTokens.contains( nextTokenType ) && nextNonWhiteSpaceCharIs( '(' ) )
					    && ! ( inSwitchBody
					        && ( ( ( nextTokenType == IF || nextTokenType == PREFIXEDIDENTIFIER || nextTokenType == SWITCH ) && nextNonWhiteSpaceCharIs( '(' ) )
					            || ( nextTokenType == TRY && nextNonWhiteSpaceCharIs( '{' ) )
					            || ( nextTokenType == INCLUDE || nextTokenType == THROW || nextTokenType == VAR || nextTokenType == DEFAULT
					                || nextTokenType == CONTINUE || nextTokenType == RETHROW ) ) ) ) {
						// preceeded by a :
						// but myLabel : for() is fine
						// and myLabel : while()
						// and myLabel : do {}
						// and { key : not }
						// and { key : not, key2 : val }
						// and { key : not && value } // any operator after not
						// and not case: if()
						// but not case: try {} catch(){}
						// and not case: include "foo"
						// and not case: continue
						// and not case: rethrow
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because last token was a colon" );
						isIdentifier = true;
					} else if ( nextNonWhiteSpaceCharIs( '(' )
					    && ( ( !keywordsThatComeBeforeLParen.contains( nextTokenType ) || ( nextTokenType == CATCH && !lastTokenWas( RBRACE ) ) ) )
					    && ! ( nextTokenType == PREFIXEDIDENTIFIER
					        && ( nextToken.getText().toLowerCase().startsWith( "cf_" ) || isComponent( nextToken.getText().substring( 2 ) ) ) ) ) {
						// next char is a (
						// but some tokens like function() or if() are exceptions
						// catch() is allowed only if the previous token wasn't } which implies it's not actually part of a try/catch block
						// ignore cfhttp() and other component calls, as well as cf_customTag() calls
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because next char is a left parenthesis" );
						isIdentifier = true;
					} else if ( nextNonWhiteSpaceCharIs( '[' ) && nextTokenType != IN ) {
						// var[ 'foo' ]
						// but ignore for( item in [ 1, 2, 3 ] )
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because next char is a right bracket" );
						isIdentifier = true;
					} else if ( lastTokenWas( DOT ) ) {
						// last token was a period (.)
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because last token was a period" );
						isIdentifier = true;
					} else if ( nextNonWhiteSpaceCharIsDotButNotNumeric() && nextTokenType != RETURN ) {
						// next char is a period (.)
						// but allow return .functionMemberWrapper();
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because next char is a period" );
						isIdentifier = true;
					} else if ( ! ( nextTokenType == THAN && lastTokenOneOf( new int[] { LESS, GREATER } ) )
					    && ! ( nextTokenType == OR && lastTokenWas( THAN ) )
					    && nextNonWhiteSpaceCharsAre( operatorStartingChars )
					    && !isFunctionDeclaration( nextToken )
					    && ! ( operatorEndingTokens.contains( nextTokenType ) && nextNonWhiteSpaceCharIsOneOf( new int[] { '-', '+' } ) )
					    && ! ( nextTokenType == NOT && nextCharsAreWord( "EQUAL" ) ) ) {
						// The next chars are the start of an operator
						// ignore THAN if it's GREATER THAN or LESS THAN
						// ignore OR if it's GREATER|LESS THAN OR ...
						// Ignore operators that are followed by a - or + (e.g. 5 EQ -3)
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because next chars are the start of an operator" );
						isIdentifier = true;
					} else if ( lastTokenWas( ICHAR ) && nextNonWhiteSpaceCharIs( '#' ) && ( hasMode( hashMode ) || lastModeWas( DEFAULT_SCRIPT_MODE ) )
					    && !justClosedPoundVar ) {
						// The token is encased in #hash# signs
						// Skip this check if we just closed a #var# to handle #foo# EQ #bar# correctly
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because it is encased in #hash# signs" );
						isIdentifier = true;
					} else if ( lastTokenWas( LBRACKET ) && nextNonWhiteSpaceCharIs( ']' ) ) {
						// The token is encased in brackets
						// foo[ package ]
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because it is encased in brackets" );
						isIdentifier = true;
					} else if ( nextNonWhiteSpaceCharIs( ')' ) ) {
						// The token is enclosed in parens or just at the end of parens
						// ( var )
						// ( foo, bar, property )
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because it is up against an ending )" );
						isIdentifier = true;
					} else if ( lastTokenWas( RETURN ) && nextTokenType != NEW && nextTokenType != NOT ) {
						// The token is a varible being returned
						// return package;
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because it is a variable being returned" );
						isIdentifier = true;
					} else if ( nextTokenType == PREFIXEDIDENTIFIER
					    && ( !nextNonWhiteSpaceCharIs( '(' )
					        || ! ( nextToken.getText().toLowerCase().startsWith( "cf_" ) || isComponent( nextToken.getText().substring( 2 ) ) ) ) ) {
						// The token is not an a CF component call
						// cfsomething function() {}
						// real compenent calls are cfhttp() or cf_custom()
						if ( debug )
							System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because it is not a CF component call" );
						isIdentifier = true;
					} else if ( nextTokenType == ABSTRACT || nextTokenType == COMPONENT || nextTokenType == INTERFACE ) {
						if ( !classIsExpected ) {
							if ( debug )
								System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because the file is not a class" );
							isIdentifier = true;
						} else if ( classTokenReached && !classBodyStarted ) {
							if ( debug )
								System.out.println( "Switching [" + nextToken.getText() + "] token to identifer because we are in the class annotations" );
							isIdentifier = true;
						}
					}

					if ( isIdentifier ) {
						( ( CommonToken ) nextToken ).setType( IDENTIFIER );
						return setLastToken( nextToken );
					} else {

						if ( debug )
							System.out.println( "%%%%%%%%%%%% Not switching [" + nextToken.getText() + "] token to identifer" );
					}
				}
				// Track if we just closed a #var# (IDENTIFIER followed by ICHAR) or just closed a function call #foo()# (RPAREN followed by ICHAR) or just closed array access #foo[1]# (RBRACKET folowed by an ICHAR)
				if ( nextToken.getType() == ICHAR && lastToken != null
				    && ( lastToken.getType() == IDENTIFIER || lastToken.getType() == RPAREN || lastToken.getType() == RBRACKET ) ) {
					justClosedPoundVar = true;
				} else if ( nextToken.getChannel() != HIDDEN ) {
					justClosedPoundVar = false;
				}
				return setLastToken( nextToken );
		}
	}

	/**
	 * Handle tracking of function output=true attribute to push TEMPLATE_OUTPUT_MODE
	 * when the function's opening tag closes, and set thisComponentIsOutputting=true
	 * for the closing tag so extra modes are popped.
	 *
	 * @param nextToken     the current token
	 * @param nextTokenType the token type
	 */
	private void handleFunctionOutputTracking( Token nextToken, int nextTokenType ) {
		// Detect opening vs closing component tags
		if ( nextTokenType == TEMPLATE_COMPONENT ) {
			if ( lastTokenWas( SLASH_PREFIX ) ) {
				// Closing component tag - set outputting flag so grammar pops extra modes
				if ( this.componentOutputIsTrue ) {
					this.thisComponentIsOutputting = true;
				}
			} else {
				// Opening component tag - start tracking attributes
				this.inComponentOpeningTag	= true;
				this.componentOutputIsTrue	= false;
				this.lookingForOutputEquals	= false;
				this.capturingOutputValue	= false;
				this.outputValueCapture.setLength( 0 );
			}
		}

		// Detect opening vs closing function tags
		if ( nextTokenType == TEMPLATE_FUNCTION ) {
			if ( lastTokenWas( SLASH_PREFIX ) ) {
				// Closing function tag - pop stack and set outputting flag if needed
				if ( !this.functionOutputStack.isEmpty() && this.functionOutputStack.pop() ) {
					this.thisComponentIsOutputting = true;
				}
			} else {
				// Opening function tag - start tracking attributes
				this.functionOutputStack.push( false );
				this.inFunctionOpeningTag	= true;
				this.functionOutputIsTrue	= false;
				this.lookingForOutputEquals	= false;
				this.capturingOutputValue	= false;
				this.outputValueCapture.setLength( 0 );
			}
		}

		// Handle component opening tag attribute tracking
		if ( this.inComponentOpeningTag ) {
			handleOutputAttributeCapture( nextToken, nextTokenType );

			if ( nextTokenType == COMPONENT_CLOSE ) {
				if ( this.componentOutputIsTrue ) {
					// Grammar already popped us back to DEFAULT_TEMPLATE_MODE.
					// Push output mode on top so # expressions are interpolated in the component body.
					pushMode( TEMPLATE_OUTPUT_MODE );
					pushMode( DEFAULT_TEMPLATE_MODE );
				}
				this.inComponentOpeningTag	= false;
				this.lookingForOutputEquals	= false;
				this.capturingOutputValue	= false;
			} else if ( nextTokenType == COMPONENT_SLASH_CLOSE ) {
				this.inComponentOpeningTag	= false;
				this.lookingForOutputEquals	= false;
				this.capturingOutputValue	= false;
				this.componentOutputIsTrue	= false;
			}
		}

		// Handle function opening tag attribute tracking
		if ( this.inFunctionOpeningTag ) {
			handleOutputAttributeCapture( nextToken, nextTokenType );

			if ( nextTokenType == COMPONENT_CLOSE ) {
				if ( this.functionOutputIsTrue ) {
					// Grammar already popped us back to DEFAULT_TEMPLATE_MODE.
					// Push output mode on top so # expressions are interpolated in the function body.
					pushMode( TEMPLATE_OUTPUT_MODE );
					pushMode( DEFAULT_TEMPLATE_MODE );
					this.functionOutputStack.pop();
					this.functionOutputStack.push( true );
				}
				this.inFunctionOpeningTag	= false;
				this.lookingForOutputEquals	= false;
				this.capturingOutputValue	= false;
				this.functionOutputIsTrue	= false;
			} else if ( nextTokenType == COMPONENT_SLASH_CLOSE ) {
				// Self-closing function tag - no body
				this.functionOutputStack.pop();
				this.inFunctionOpeningTag	= false;
				this.lookingForOutputEquals	= false;
				this.capturingOutputValue	= false;
				this.functionOutputIsTrue	= false;
			}
		}
	}

	/**
	 * Shared logic for capturing the output attribute value from an opening tag.
	 * Sets functionOutputIsTrue or componentOutputIsTrue depending on which tag we're in.
	 */
	private void handleOutputAttributeCapture( Token nextToken, int nextTokenType ) {
		// Handle value capture
		if ( this.capturingOutputValue ) {
			if ( nextTokenType == COMPONENT_CLOSE || nextTokenType == COMPONENT_SLASH_CLOSE
			    || nextTokenType == ATTRIBUTE_NAME ) {
				// End of the value - evaluate what we captured
				evaluateOutputValue();
			} else if ( nextToken.getChannel() == DEFAULT_TOKEN_CHANNEL
			    && nextTokenType != COMPONENT_EQUALS
			    && nextTokenType != OPEN_QUOTE && nextTokenType != CLOSE_QUOTE
			    && nextTokenType != ICHAR ) {
				this.outputValueCapture.append( nextToken.getText() );
			}
		}

		// Detect output attribute and its equals sign
		if ( !this.capturingOutputValue ) {
			if ( this.lookingForOutputEquals && nextTokenType == COMPONENT_EQUALS ) {
				this.lookingForOutputEquals	= false;
				this.capturingOutputValue	= true;
				this.outputValueCapture.setLength( 0 );
			} else if ( nextTokenType == ATTRIBUTE_NAME && nextToken.getText().equalsIgnoreCase( "output" ) ) {
				this.lookingForOutputEquals = true;
			} else if ( nextTokenType == ATTRIBUTE_NAME ) {
				this.lookingForOutputEquals = false;
			}
		}
	}

	/**
	 * Track the attributes of a <cfimport> tag. When a tag with a literal taglib and prefix closes, the prefix is added to the
	 * imported prefixes, which gates the lexer rule for <prefix:name>, and the parser is told which directory the prefix maps to.
	 * Like in Lucee and Adobe ColdFusion, the import applies to the tags after it in the same file.
	 *
	 * @param nextToken     the current token
	 * @param nextTokenType the token type
	 */
	private void handleTaglibImportTracking( Token nextToken, int nextTokenType ) {
		if ( nextTokenType == TEMPLATE_IMPORT && lastTokenWas( PREFIX ) ) {
			resetImportTracking();
			this.inImportTag = true;
			return;
		}
		if ( !this.inImportTag || nextToken.getChannel() != DEFAULT_TOKEN_CHANNEL ) {
			return;
		}

		boolean tagEnds = nextTokenType == COMPONENT_CLOSE || nextTokenType == COMPONENT_SLASH_CLOSE;
		if ( this.capturingImportValue ) {
			if ( tagEnds || nextTokenType == ATTRIBUTE_NAME ) {
				storeImportValue();
			} else if ( nextTokenType == ICHAR ) {
				this.importValueIsDynamic = true;
			} else if ( nextTokenType == HASHHASH ) {
				this.importValueCapture.append( '#' );
			} else if ( nextTokenType == STRING_LITERAL || nextTokenType == UNQUOTED_VALUE_PART ) {
				this.importValueCapture.append( nextToken.getText() );
			}
		}

		if ( !this.capturingImportValue ) {
			if ( nextTokenType == ATTRIBUTE_NAME ) {
				String attributeName = nextToken.getText().toLowerCase();
				this.importAttributeName = attributeName.equals( "prefix" ) || attributeName.equals( "taglib" ) ? attributeName : null;
			} else if ( nextTokenType == COMPONENT_EQUALS && this.importAttributeName != null ) {
				this.capturingImportValue	= true;
				this.importValueIsDynamic	= false;
				this.importValueCapture.setLength( 0 );
			}
		}

		if ( tagEnds ) {
			if ( this.importPrefix != null && !this.importPrefix.isEmpty() && this.importTaglib != null && !this.importTaglib.isEmpty() ) {
				this.taglibPrefixes.add( this.importPrefix.toLowerCase() );
				this.parser.registerTaglibImport( this.importPrefix, this.importTaglib );
			}
			resetImportTracking();
		}
	}

	/**
	 * Store the captured value of a prefix or taglib attribute, unless it contained an expression
	 */
	private void storeImportValue() {
		this.capturingImportValue = false;
		if ( !this.importValueIsDynamic ) {
			String value = this.importValueCapture.toString().trim();
			if ( this.importAttributeName.equals( "prefix" ) ) {
				this.importPrefix = value;
			} else {
				this.importTaglib = value;
			}
		}
		this.importAttributeName = null;
	}

	/**
	 * Clear the state of the <cfimport> tag tracking
	 */
	private void resetImportTracking() {
		this.inImportTag			= false;
		this.importAttributeName	= null;
		this.capturingImportValue	= false;
		this.importValueIsDynamic	= false;
		this.importValueCapture.setLength( 0 );
		this.importPrefix	= null;
		this.importTaglib	= null;
	}

	/**
	 * Evaluate the captured output attribute value and set functionOutputIsTrue if it's truthy.
	 */
	private void evaluateOutputValue() {
		this.capturingOutputValue = false;
		String value = this.outputValueCapture.toString().trim();
		if ( !value.isEmpty() ) {
			var attempt = BooleanCaster.attempt( value );
			if ( attempt.wasSuccessful() && attempt.get() ) {
				if ( this.inComponentOpeningTag ) {
					this.componentOutputIsTrue = true;
				}
				if ( this.inFunctionOpeningTag ) {
					this.functionOutputIsTrue = true;
				}
			}
		}
	}

	/**
	 * Store the last non-hidden token and update lexer state flags for class tracking,
	 * switch body tracking, and for-loop paren tracking.
	 *
	 * @param token the token to set as the last token
	 *
	 * @return the token passed in
	 */
	private Token setLastToken( Token token ) {
		if ( token.getChannel() != HIDDEN ) {
			lastToken = token;
		}
		if ( token.getType() == COMPONENT ) {
			classTokenReached = true;
		}
		if ( classTokenReached && token.getType() == LBRACE ) {
			classBodyStarted = true;
		}
		if ( token.getType() == SWITCH ) {
			inSwitchBody = true;
		}
		if ( token.getType() == FOR ) {
			inForParen = true;
		}
		if ( inSwitchBody && token.getType() == LBRACE ) {
			switchCurlyCount++;
		}
		if ( inSwitchBody && token.getType() == RBRACE ) {
			switchCurlyCount--;
			if ( switchCurlyCount == 0 ) {
				inSwitchBody = false;
			}
		}
		if ( inForParen ) {
			if ( token.getType() == LPAREN ) {
				forParenCount++;
			}
			if ( token.getType() == RPAREN ) {
				forParenCount--;
				if ( forParenCount == 0 ) {
					inForParen = false;
				}
			}
		}
		return token;
	}

	/**
	 * Back up to the closest unclosed brace
	 * Return null if none found
	 * *
	 *
	 * @return the unmatched opening brace
	 */
	public Token findUnclosedToken( int start, int end ) {
		int count = 0;
		reset();
		var tokens = getAllTokens();
		for ( int i = tokens.size() - 1; i >= 0; i-- ) {
			Token t = tokens.get( i );
			if ( t.getType() == start ) {
				count--;
			} else if ( t.getType() == end ) {
				count++;
			}
			if ( count < 0 ) {
				return t;
			}
		}
		return null;
	}

	/**
	 * Reset the lexer state, pushing the default mode and clearing all tracking flags.
	 */
	public void reset() {
		super.reset();
		pushMode( defaultMode );

		inElseIf				= false;
		inComponentCloseEqual	= false;
		lastComponentCloseEqual	= null;
		inSwitchBody			= false;
		switchCurlyCount		= 0;
		inForParen				= false;
		forParenCount			= 0;
		lastElseIf				= null;
		lastToken				= null;
		classBodyStarted		= false;
		classTokenReached		= false;
		justClosedPoundVar		= false;
		inFunctionOpeningTag	= false;
		inComponentOpeningTag	= false;
		lookingForOutputEquals	= false;
		capturingOutputValue	= false;
		outputValueCapture.setLength( 0 );
		functionOutputIsTrue	= false;
		componentOutputIsTrue	= false;
		functionOutputStack.clear();
		resetImportTracking();
	}

	/**
	 * Check if a specific mode is on the stack
	 *
	 * @param mode mode to check
	 *
	 * @return true if the mode is on the stack
	 */
	public boolean hasMode( int mode ) {
		if ( !hasUnpoppedModes() ) {
			return false;
		}
		return getUnpoppedModesInts().contains( mode );
	}

	/**
	 * Get the last token of a specific type and the next x siblings
	 * Returns empty list if not found
	 * 
	 * @param type  type of token to find
	 * @param count number of siblings to find
	 * 
	 * @return the list of tokens starting from the specified type
	 */
	public List<Token> findPreviousTokenAndXSiblings( int type, int count ) {
		reset();
		List<Token>	results	= new ArrayList<Token>();
		var			tokens	= getAllTokens();
		for ( int i = tokens.size() - 1; i >= 0; i-- ) {
			Token t = tokens.get( i );
			if ( t.getType() == type ) {
				results.add( t );
				for ( int j = 1; j <= count; j++ ) {
					results.add( tokens.get( i + j ) );
				}
				return results;
			}
		}
		return results;
	}

	/**
	 * Check if the next non-whitespace character in the input stream matches the given character code.
	 *
	 * @param charCode the character code to check against
	 *
	 * @return true if the next non-whitespace character matches the given character code
	 */
	private boolean nextNonWhiteSpaceCharIs( int charCode ) {
		int nextChar = getInputStream().LA( skipWhiteSpace( 1 ) );
		return nextChar == charCode;
	}

	/**
	 * Check if the next non-whitespace character is a dot (period) that is NOT followed by a digit.
	 * This distinguishes property access (e.g. {@code foo.bar}) from numeric literals (e.g. {@code .5}).
	 *
	 * @return true if the next non-whitespace character is a dot not followed by a digit
	 */
	private boolean nextNonWhiteSpaceCharIsDotButNotNumeric() {
		int	pos			= skipWhiteSpace( 1 );
		int	nextChar	= getInputStream().LA( pos );
		return nextChar == '.' && !Character.isDigit( getInputStream().LA( pos + 1 ) );
	}

	/**
	 * Check if the next non-whitespace character in the input stream matches any of the given character codes.
	 *
	 * @param charCodes an array of character codes to check against
	 *
	 * @return true if the next non-whitespace character matches any of the given character codes
	 */
	private boolean nextNonWhiteSpaceCharIsOneOf( int[] charCodes ) {
		int nextChar = getInputStream().LA( skipWhiteSpace( 1 ) );

		for ( int c : charCodes ) {
			if ( nextChar == c ) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Check if the next non-whitespace character in the input stream is any alphabetic character.
	 *
	 * @return true if the next non-whitespace character is alphabetic
	 */
	private boolean nextNonWhiteSpaceIsAnyChar() {
		int nextChar = getInputStream().LA( skipWhiteSpace( 1 ) );
		return Character.isAlphabetic( nextChar );
	}

	/**
	 * Check if the next non-whitespace character in the input stream is any digit character.
	 *
	 * @return true if the next non-whitespace character is a digit
	 */
	private boolean nextNonWhiteSpaceIsAnyDigit() {
		int nextChar = getInputStream().LA( skipWhiteSpace( 1 ) );
		return Character.isDigit( nextChar );
	}

	/**
	 * Is the next word a name being declared? In <code>var gt = 1</code> the word operator <code>gt</code> is the name of the variable, not a
	 * comparison of a variable called <code>var</code>: a comparison needs a right operand, so the word can not be followed by a single
	 * <code>=</code>. In a <code>for</code> header the word can also be followed by <code>in</code>.
	 *
	 * @return true if the next token is a word followed by an assignment or, in a for header, by <code>in</code>
	 */
	private boolean nextWordIsDeclaredName() {
		int	pos			= skipWhiteSpace( 1 );
		int	nextChar	= getInputStream().LA( pos );
		if ( !Character.isLetter( nextChar ) ) {
			return false;
		}
		while ( Character.isLetterOrDigit( nextChar ) || nextChar == '_' || nextChar == '$' ) {
			nextChar = getInputStream().LA( ++pos );
		}
		pos			= skipWhiteSpace( pos );
		nextChar	= getInputStream().LA( pos );
		int following = getInputStream().LA( pos + 1 );
		// for ( var gt in data )
		if ( this.inForParen && Character.toUpperCase( nextChar ) == 'I' && Character.toUpperCase( following ) == 'N'
		    && Character.isWhitespace( getInputStream().LA( pos + 2 ) ) ) {
			return true;
		}
		return nextChar == '=' && following != '=' && following != '>';
	}

	/**
	 * Check if the next non-whitespace characters in the input stream match any operator
	 * sequence defined in the given character map (a trie structure).
	 *
	 * @param charMap the operator trie map to match against
	 *
	 * @return true if the next non-whitespace characters match an operator in the map
	 */
	private boolean nextNonWhiteSpaceCharsAre( Map<Integer, Object> charMap ) {
		int	pos			= skipWhiteSpace( 1 );
		int	nextChar	= Character.toUpperCase( getInputStream().LA( pos++ ) );
		// A comment is not an operator: "continue // note" must keep continue a keyword
		if ( nextChar == '/' && ( getInputStream().LA( pos ) == '/' || getInputStream().LA( pos ) == '*' ) ) {
			return false;
		}

		// Start matching from the first non-whitespace character
		return matchOperator( getInputStream(), pos, charMap, nextChar, false );
	}

	/**
	 * Recursively match characters from the input stream against an operator trie.
	 * Walks the tree character-by-character until a complete operator is matched or matching fails.
	 *
	 * @param input          the character stream to read from
	 * @param pos            the current position in the input stream
	 * @param current        the current node in the operator trie
	 * @param nextChar       the next character to match (already uppercased)
	 * @param isTextOperator true if the operator being matched consists of alphabetic characters
	 *
	 * @return true if a valid operator match is found
	 */
	private boolean matchOperator( CharStream input, int pos, Map<Integer, Object> current, int nextChar, boolean isTextOperator ) {
		if ( current == null || current.containsKey( -99 ) && isValidNextChar( nextChar, isTextOperator ) ) {
			// We've reached a leaf node, so we need to verify the next character
			return true;
		}

		if ( !current.containsKey( nextChar ) ) {
			return false;
		}

		// Determine if we're dealing with a text-based operator (letters only)
		boolean					nextIsText	= isTextOperator || Character.isLetter( nextChar );

		// Fetch the next part of the operator
		Map<Integer, Object>	nextMap		= ( Map<Integer, Object> ) current.get( nextChar );
		nextChar = Character.toUpperCase( input.LA( pos ) );

		return matchOperator( input, pos + 1, nextMap, nextChar, nextIsText );
	}

	/**
	 * Determine if the character following a matched operator is valid, confirming the operator
	 * is complete. For text-based operators (e.g. AND, OR), the next character must be whitespace
	 * or an opening bracket. For symbol-based operators, any character is valid.
	 *
	 * @param nextChar       the character immediately after the matched operator
	 * @param isTextOperator true if the matched operator consists of alphabetic characters
	 *
	 * @return true if the next character is valid for ending the operator
	 */
	private boolean isValidNextChar( int nextChar, boolean isTextOperator ) {
		if ( Character.isWhitespace( nextChar ) ) {
			return true;
		}

		if ( isTextOperator ) {
			return nextChar == '(' || nextChar == '[' || nextChar == '{';
		} else {
			return true;// nextChar == '(' || nextChar == '[' || nextChar == '{' || !isPunctuation( nextChar );
		}
	}

	/**
	 * Check if the given character is a punctuation character used in operator or expression contexts.
	 *
	 * @param c the character code to check
	 *
	 * @return true if the character is a recognized punctuation character
	 */
	private boolean isPunctuation( int c ) {
		return "&*()-_=+[]{};:'<>?/".indexOf( c ) != -1;
	}

	/**
	 * Check if the last non-hidden token was of the specified type.
	 *
	 * @param type the token type to check against
	 *
	 * @return true if the last token matches the given type
	 */
	private boolean lastTokenWas( int type ) {
		return lastToken != null && lastToken.getType() == type;
	}

	/**
	 * Check if the last non-hidden token was one of the specified types.
	 *
	 * @param type an array of token types to check against
	 *
	 * @return true if the last token matches any of the given types
	 */
	private boolean lastTokenOneOf( int[] type ) {
		if ( lastToken == null ) {
			return false;
		}
		for ( int t : type ) {
			if ( lastToken.getType() == t ) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Check if the next characters are the start of a function declaration
	 * That means the function token is followed by a valid function name and then a left parenthesis
	 * 
	 * @param nextToken the function token
	 * 
	 * @return true if the next characters are a function declaration
	 */
	private boolean isFunctionDeclaration( Token nextToken ) {
		if ( nextToken.getType() != FUNCTION ) {
			return false;
		}

		int	pos			= skipWhiteSpace( 1 );
		int	nextChar	= getInputStream().LA( pos++ );
		if ( ! ( Character.isAlphabetic( nextChar ) || nextChar == '_' || nextChar == '$' ) ) {
			return false;
		}
		while ( Character.isAlphabetic( nextChar ) || Character.isDigit( nextChar ) || nextChar == '_' || nextChar == '$' ) {
			nextChar = getInputStream().LA( pos++ );
		}
		nextChar = getInputStream().LA( skipWhiteSpace( pos - 1 ) );
		return nextChar == '(';
	}

	/**
	 * Check if the next sequence of characters matches a specific word
	 * 
	 * @param word the word to match. Pass as upper case
	 * 
	 * @return true if the next sequence of characters matches the word
	 */
	private boolean nextCharsAreWord( String word ) {
		int pos = skipWhiteSpace( 1 );
		for ( int i = 0; i < word.length(); i++ ) {
			int nextChar = Character.toUpperCase( getInputStream().LA( pos++ ) );
			if ( nextChar != word.charAt( i ) ) {
				return false;
			}
		}
		// now that we've matched the word, the next char must be a non-character or the EOF
		int nextChar = getInputStream().LA( pos );
		return !Character.isAlphabetic( nextChar ) && !Character.isDigit( nextChar );
	}

	/**
	 * Decide if the {@code [} after a STATIC keyword starts a static array destructuring declaration (BL-2750).
	 *
	 * It is a declaration only when the matching {@code ]} is followed by {@code =} and the brackets hold something that
	 * cannot be a single key expression: a top-level comma, a rest binding ({@code ...}), a default value ({@code =}),
	 * a nested pattern, or nothing at all. Anything else, such as {@code static[ name ] = value}, is bracket access into
	 * the static scope.
	 *
	 * @return true if the brackets after STATIC are an array destructuring pattern
	 */
	private boolean isStaticArrayDestructuring() {
		CharStream	input		= getInputStream();
		int			pos			= skipWhiteSpace( 1 );
		int			depth		= 0;
		boolean		isPattern	= false;
		boolean		seenContent	= false;
		while ( true ) {
			int c = input.LA( pos );
			if ( c == CharStream.EOF ) {
				return false;
			}
			if ( depth == 1 && !seenContent && !Character.isWhitespace( c ) ) {
				seenContent = true;
				// nested pattern, empty pattern or leading rest binding
				if ( c == '[' || c == ']' || ( c == '.' && input.LA( pos + 1 ) == '.' && input.LA( pos + 2 ) == '.' ) ) {
					isPattern = true;
				}
			}
			if ( c == '"' || c == '\'' ) {
				pos = skipQuotedString( pos, c );
				continue;
			}
			if ( c == '[' || c == '(' || c == '{' ) {
				depth++;
			} else if ( c == ']' || c == ')' || c == '}' ) {
				depth--;
				if ( depth == 0 ) {
					int next = skipWhiteSpace( pos + 1 );
					return isPattern && input.LA( next ) == '=' && input.LA( next + 1 ) != '=';
				}
			} else if ( depth == 1 ) {
				if ( c == ',' ) {
					isPattern = true;
				} else if ( c == '.' && input.LA( pos + 1 ) == '.' && input.LA( pos + 2 ) == '.' ) {
					isPattern = true;
				} else if ( c == '=' && input.LA( pos + 1 ) != '=' && "=!<>".indexOf( input.LA( pos - 1 ) ) < 0 ) {
					isPattern = true;
				}
			}
			pos++;
		}
	}

	/**
	 * Skip a quoted string starting at the given lookahead position, honoring doubled quotes and #expression# blocks.
	 *
	 * @param pos   lookahead position of the opening quote
	 * @param quote the quote character
	 *
	 * @return the lookahead position just after the closing quote, or of EOF
	 */
	private int skipQuotedString( int pos, int quote ) {
		CharStream input = getInputStream();
		pos++;
		while ( true ) {
			int c = input.LA( pos );
			if ( c == CharStream.EOF ) {
				return pos;
			}
			if ( c == quote ) {
				if ( input.LA( pos + 1 ) != quote ) {
					return pos + 1;
				}
				pos += 2;
				continue;
			}
			if ( c == '#' ) {
				if ( input.LA( pos + 1 ) == '#' ) {
					pos += 2;
					continue;
				}
				pos++;
				while ( input.LA( pos ) != '#' && input.LA( pos ) != CharStream.EOF ) {
					pos++;
				}
			}
			pos++;
		}
	}

	/**
	 * Given a position in the input stream, skip over any whitespace characters
	 * and return the position of the next non-whitespace character.
	 * 
	 * @param pos the position in the input stream
	 * 
	 * @return the position of the next non-whitespace character
	 */
	private int skipWhiteSpace( int pos ) {
		int nextChar = getInputStream().LA( pos );

		// skip whitespace
		while ( Character.isWhitespace( nextChar ) ) {
			nextChar = getInputStream().LA( ++pos );
		}

		// skip single line comments
		if ( nextChar == '/' && getInputStream().LA( pos + 1 ) == '/' ) {
			pos++;
			while ( nextChar != '\n' && nextChar != '\r' && nextChar != CharStream.EOF ) {
				nextChar = getInputStream().LA( ++pos );
			}
			return skipWhiteSpace( pos );
		}

		// skip multi-line comments
		if ( nextChar == '/' && getInputStream().LA( pos + 1 ) == '*' ) {
			pos++;
			nextChar = getInputStream().LA( ++pos );
			while ( nextChar != CharStream.EOF ) {
				nextChar = getInputStream().LA( ++pos );
				if ( nextChar == '*' && getInputStream().LA( pos + 1 ) == '/' ) {
					return skipWhiteSpace( pos + 2 );
				}
			}
		}

		// CF only. Skip multi-line <!--- tag comments --->
		if ( nextChar == '<' && getInputStream().LA( pos + 1 ) == '!' && getInputStream().LA( pos + 2 ) == '-' && getInputStream().LA( pos + 3 ) == '-' ) {
			pos			+= 3;
			nextChar	= getInputStream().LA( pos );
			while ( nextChar != CharStream.EOF ) {
				nextChar = getInputStream().LA( ++pos );
				if ( nextChar == '-' && getInputStream().LA( pos + 1 ) == '-' && getInputStream().LA( pos + 2 ) == '>' ) {
					return skipWhiteSpace( pos + 3 );
				}
			}
		}

		return pos;
	}

	/**
	 * Check if the next characters are the start of a component call
	 * 
	 * @param text the text to check
	 * 
	 * @return true if the next characters are a component call
	 */
	private boolean isComponent( String text ) {
		return componentService.hasComponent( text ) || text.equalsIgnoreCase( "module" );
	}

	/**
	 * Set the classIsExpected flag
	 * 
	 * @param classIsExpected true if a class is expected
	 * 
	 * @return this
	 */
	public CFLexerCustom setClassIsExpected( boolean classIsExpected ) {
		this.classIsExpected = classIsExpected;
		return this;
	}

	/**
	 * Decide if a token is wrapped in #pound# signs.
	 * 
	 * @param token the token to check
	 * 
	 * @return true if the token is wrapped in #pound# signs
	 */
	private boolean wrappedInPounds( Token token ) {
		int length = token.getText().length();
		if ( getInputStream().LA( -length - 1 ) == '#' && getInputStream().LA( 1 ) == '#' ) {
			return true;
		}
		return false;
	}

}
