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

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import java.io.IOException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.parser.ParsingResult;
import ortus.boxlang.compiler.prettyprint.config.Config;

/**
 * Declarations (<code>var</code>, <code>final</code>, <code>local.x</code>) with comments before, after and inside them, and with a variable
 * named like an operator, print exactly, parse back to the same code, pass the formatter's own check and are stable.
 */
@DisplayName( "Declarations with comments print exactly" )
public class DeclarationCommentOutputTest extends PrettyPrintTest {

	/**
	 * Declarations with comments before, after and inside them, and variables named like operators ({@code gt}, {@code lt}, {@code eq}, {@code is},
	 * {@code mod}, {@code and}), used by the BoxLang tests.
	 */
	private static final String SOURCE = String.join( "\n",
	    "class {",
	    "\tfunction f() {",
	    "\t\t// comment one",
	    "\t\tvar gt = find( \">\", arguments.text, pos )",
	    "\t\tif ( closing ) {",
	    "\t\t\t// c",
	    "\t\t\tvar lt = foo() // trailing",
	    "\t\t\tfinal eq = 1",
	    "\t\t}",
	    "\t\tvar /* between */ is = 2",
	    "\t\tvar mod = /* after eq */ 3",
	    "\t\tvar items",
	    "\t\tlocal.and = 4 // note",
	    "\t}",
	    "}" );

	/**
	 * Formats class source and asserts that the output parses, passes the formatter's own verification and formats to itself.
	 *
	 * @param source     the class source to format
	 * @param semicolons whether the formatter prints semicolons
	 * @param type       the source type of the source
	 *
	 * @return the formatted source without a trailing newline
	 *
	 * @throws IOException if the parser cannot read the source
	 */
	private String format( String source, boolean semicolons, BoxSourceType type ) throws IOException {
		Config			config	= new Config().setSemicolons( semicolons );
		ParsingResult	parsed	= parser.parse( source, type, true, false );
		assertWithMessage( "source parses: " + parsed.getIssues() ).that( parsed.isCorrect() ).isTrue();
		String once = normalizeLineEndings( PrettyPrint.prettyPrint( parsed.getRoot(), config ) );
		assertWithMessage( "the formatter's own check accepts the output:\n" + once ).that( FormatVerifier.verify( parsed, once, type, true ) ).isEmpty();
		ParsingResult again = parser.parse( once, type, true, false );
		assertThat( again.isCorrect() ).isTrue();
		assertThat( normalizeLineEndings( PrettyPrint.prettyPrint( again.getRoot(), config ) ) ).isEqualTo( once );
		return once.endsWith( "\n" ) ? once.substring( 0, once.length() - 1 ) : once;
	}

	/**
	 * Checks the exact output for {@link #SOURCE} with semicolons: operator-named variables keep their {@code var} and {@code final} modifiers and
	 * every comment stays where it was (BL-2859).
	 *
	 * @throws IOException if the parser cannot read the source
	 */
	@Test
	@DisplayName( "a variable named gt keeps its var modifier, with a comment above it (default config)" )
	public void testOperatorNamedVariableWithSemicolons() throws IOException {
		assertThat( format( SOURCE, true, BoxSourceType.BOXSCRIPT ) ).isEqualTo( String.join( "\n",
		    "class {",
		    "",
		    "\tfunction f() {",
		    "\t\t// comment one",
		    "\t\tvar gt = find(",
		    "\t\t\t\">\",",
		    "\t\t\targuments.text,",
		    "\t\t\tpos",
		    "\t\t);",
		    "\t\tif ( closing ) {",
		    "\t\t\t// c",
		    "\t\t\tvar lt = foo(); // trailing",
		    "\t\t\tfinal eq = 1;",
		    "\t\t}",
		    "\t\t/* between */ var is = 2;",
		    "\t\t/* after eq */",
		    "\t\tvar mod = 3;",
		    "\t\tvar items;",
		    "\t\tlocal.and = 4; // note",
		    "\t}",
		    "}" ) );
	}

	/**
	 * Checks the exact output for {@link #SOURCE} without semicolons. The comment after the equals sign used to vanish, because measuring the next
	 * statement consumed it (BL-2859).
	 *
	 * @throws IOException if the parser cannot read the source
	 */
	@Test
	@DisplayName( "the same declarations without semicolons (the comment after '=' used to vanish: measuring the next statement consumed it)" )
	public void testOperatorNamedVariableWithoutSemicolons() throws IOException {
		assertThat( format( SOURCE, false, BoxSourceType.BOXSCRIPT ) ).isEqualTo( String.join( "\n",
		    "class {",
		    "",
		    "\tfunction f() {",
		    "\t\t// comment one",
		    "\t\tvar gt = find(",
		    "\t\t\t\">\",",
		    "\t\t\targuments.text,",
		    "\t\t\tpos",
		    "\t\t)",
		    "\t\tif ( closing ) {",
		    "\t\t\t// c",
		    "\t\t\tvar lt = foo() // trailing",
		    "\t\t\tfinal eq = 1",
		    "\t\t}",
		    "\t\t/* between */ var is = 2",
		    "\t\t/* after eq */",
		    "\t\tvar mod = 3",
		    "\t\tvar items",
		    "\t\tlocal.and = 4 // note",
		    "\t}",
		    "}" ) );
	}

	/**
	 * Checks that in CFScript a declaration with a comment above it is printed as one declaration and is not split into {@code var;} followed by an
	 * assignment (BL-2859).
	 *
	 * @throws IOException if the parser cannot read the source
	 */
	@Test
	@DisplayName( "CFScript: the declaration with a comment above is not split into 'var;' and an assignment" )
	public void testOperatorNamedVariableCFScript() throws IOException {
		String	source				= String.join( "\n",
		    "component {",
		    "\tfunction f() {",
		    "\t\t// comment one",
		    "\t\tvar gt = find( \">\", arguments.text, pos )",
		    "\t}",
		    "}" );
		String	withSemicolons		= format( source, true, BoxSourceType.CFSCRIPT );
		String	withoutSemicolons	= format( source, false, BoxSourceType.CFSCRIPT );
		assertThat( withSemicolons ).contains( "// comment one\n\t\tvar gt = find(" );
		assertThat( withoutSemicolons ).contains( "// comment one\n\t\tvar gt = find(" );
		assertThat( withSemicolons ).doesNotContain( "var;" );
	}
}
