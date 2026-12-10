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

import java.io.IOException;
import java.util.Optional;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.parser.Parser;
import ortus.boxlang.compiler.parser.ParsingResult;
import ortus.boxlang.runtime.BoxRuntime;

/**
 * The safety check the formatter CLI runs before it writes a file: the formatted code must parse and must mean the same as the original.
 */
@DisplayName( "Format verifier tests" )
public class FormatVerifierTest {

	/**
	 * Boots the BoxLang runtime once, which the parser needs before it can run.
	 */
	@BeforeAll
	public static void setUp() {
		BoxRuntime.getInstance( true );
	}

	/**
	 * Parses the original and runs the verifier against the formatted text.
	 *
	 * @param type             the source flavour of both texts
	 * @param classOrInterface {@code true} when the code is a class or component, {@code false} for a script or template
	 * @param original         the code before formatting; must parse
	 * @param formatted        the code after formatting, as the verifier receives it
	 * @param compareAst       {@code true} to also compare the normalized ASTs, {@code false} to only require that the output parses
	 *
	 * @return empty when the formatted text is accepted, otherwise the problem message
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source
	 */
	private Optional<String> verify( BoxSourceType type, boolean classOrInterface, String original, String formatted, boolean compareAst ) throws IOException {
		ParsingResult parsed = new Parser().parse( original, type, classOrInterface, false );
		assertThat( parsed.isCorrect() ).isTrue();
		return FormatVerifier.verify( parsed, formatted, type, compareAst );
	}

	/**
	 * Verifies BoxLang script code with the AST comparison on.
	 *
	 * @param original  the script before formatting
	 * @param formatted the script after formatting
	 *
	 * @return empty when the formatted text is accepted, otherwise the problem message
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source
	 */
	private Optional<String> script( String original, String formatted ) throws IOException {
		return verify( BoxSourceType.BOXSCRIPT, false, original, formatted, true );
	}

	/**
	 * Verifies that a different layout of the same code (spacing, line breaks, semicolons) is accepted.
	 * Guards against the safety net rejecting ordinary formatting (BL-2859).
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "the same code with a different layout is accepted" )
	public void testSameCodeDifferentLayout() throws IOException {
		assertThat( script( "x=1;y=2;", "x = 1\ny = 2\n" ) ).isEmpty();
		assertThat( script( "foo(1,2,3)", "foo(\n\t1,\n\t2,\n\t3\n)" ) ).isEmpty();
	}

	/**
	 * Verifies that adding or removing the braces around a single statement is accepted, because the formatter's brace options legitimately do both.
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "adding or removing the braces around a single statement is accepted" )
	public void testBracesAroundSingleStatement() throws IOException {
		assertThat( script( "if(a) b();", "if ( a ) {\n\tb()\n}" ) ).isEmpty();
		assertThat( script( "if(a){ b(); }", "if ( a ) b()" ) ).isEmpty();
	}

	/**
	 * Verifies that comments and the quote style of strings are not part of the meaning, so changing them is accepted.
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "comments and string quote style do not count as a change" )
	public void testCommentsAndQuotesAreIgnored() throws IOException {
		assertThat( script( "x = 'a' // note", "x = \"a\"" ) ).isEmpty();
	}

	/**
	 * Verifies that formatted text that does not parse is rejected with an {@code invalid code} message.
	 * Guards against the CLI writing a file that no longer compiles (BL-2859).
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "output that does not parse is rejected" )
	public void testInvalidOutputIsRejected() throws IOException {
		Optional<String> problem = script( "x = 1", "x = ( 1" );

		assertThat( problem ).isPresent();
		assertThat( problem.get() ).contains( "invalid code" );
	}

	/**
	 * Verifies that a changed literal is rejected, with a message that says the meaning changed and gives the path of the difference.
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "a changed value is rejected and the message points at the difference" )
	public void testChangedValueIsRejected() throws IOException {
		Optional<String> problem = script( "x = 1", "x = 2" );

		assertThat( problem ).isPresent();
		assertThat( problem.get() ).contains( "changed the meaning of the code" );
		assertThat( problem.get() ).contains( "/" );
	}

	/**
	 * Verifies that output that lost a statement is rejected.
	 * Guards against the formatter silently removing code (BL-2859).
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "a dropped statement is rejected" )
	public void testDroppedStatementIsRejected() throws IOException {
		assertThat( script( "x = 1; y = 2;", "x = 1" ) ).isPresent();
	}

	/**
	 * Verifies that output with an extra statement is rejected.
	 * Guards against the formatter silently adding code (BL-2859).
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "an added statement is rejected" )
	public void testAddedStatementIsRejected() throws IOException {
		assertThat( script( "x = 1", "x = 1\ny = 2" ) ).isPresent();
	}

	/**
	 * Verifies that swapping one operator for another is rejected.
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "a changed operator is rejected" )
	public void testChangedOperatorIsRejected() throws IOException {
		assertThat( script( "x = a + b", "x = a - b" ) ).isPresent();
	}

	/**
	 * Verifies that renaming an identifier is rejected.
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "a changed identifier is rejected" )
	public void testChangedIdentifierIsRejected() throws IOException {
		assertThat( script( "foo( a )", "foo( b )" ) ).isPresent();
	}

	/**
	 * Verifies that a statement moved out of its block is rejected, even though the set of statements is the same.
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "a statement moved out of its block is rejected" )
	public void testMovedStatementIsRejected() throws IOException {
		assertThat( script( "if ( a ) { b(); c(); }", "if ( a ) {\n\tb()\n}\nc()" ) ).isPresent();
	}

	/**
	 * Verifies that with the AST comparison off a changed value is accepted and only output that does not parse is rejected.
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "without the AST comparison only the parse is required" )
	public void testAstComparisonCanBeSkipped() throws IOException {
		assertThat( verify( BoxSourceType.BOXSCRIPT, false, "x = 1", "x = 2", false ) ).isEmpty();
		assertThat( verify( BoxSourceType.BOXSCRIPT, false, "x = 1", "x = ( 1", false ) ).isPresent();
	}

	/**
	 * Verifies that classes are compared as classes: a reformatted class passes, a renamed function or an added function is rejected.
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "classes are verified as classes" )
	public void testClasses() throws IOException {
		String original = "class{function foo(){return 1}}";

		assertThat( verify( BoxSourceType.BOXSCRIPT, true, original, "class {\n\n\tfunction foo() {\n\t\treturn 1\n\t}\n\n}", true ) ).isEmpty();
		assertThat( verify( BoxSourceType.BOXSCRIPT, true, original, "class {\n\n\tfunction bar() {\n\t\treturn 1\n\t}\n\n}", true ) ).isPresent();
		assertThat( verify( BoxSourceType.BOXSCRIPT, true, original, "class {\n\tfunction foo() {\n\t\treturn 1\n\t}\n\tfunction g() {}\n}", true ) )
		    .isPresent();
	}

	/**
	 * Verifies that CFML components are verified: a reformatted component passes and a changed return value is rejected.
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "CFML components are verified" )
	public void testCfml() throws IOException {
		String original = "component{function foo(){return 1;}}";

		assertThat( verify( BoxSourceType.CFSCRIPT, true, original, "component {\n\tfunction foo() {\n\t\treturn 1;\n\t}\n}", true ) ).isEmpty();
		assertThat( verify( BoxSourceType.CFSCRIPT, true, original, "component {\n\tfunction foo() {\n\t\treturn 2;\n\t}\n}", true ) ).isPresent();
	}

	/**
	 * Verifies that a template may be re-indented but that changed text or a changed {@code #expression#} is rejected.
	 *
	 * @throws IOException declared by the parser; not expected for in-memory source.
	 */
	@Test
	@DisplayName( "templates can be re-indented but not have their text changed" )
	public void testTemplates() throws IOException {
		String original = "<bx:output><p>hello #name#</p></bx:output>";

		assertThat( verify( BoxSourceType.BOXTEMPLATE, false, original, "<bx:output>\n\t<p>hello #name#</p>\n</bx:output>\n", true ) ).isEmpty();
		assertThat( verify( BoxSourceType.BOXTEMPLATE, false, original, "<bx:output><p>goodbye #name#</p></bx:output>", true ) ).isPresent();
		assertThat( verify( BoxSourceType.BOXTEMPLATE, false, original, "<bx:output><p>hello #other#</p></bx:output>", true ) ).isPresent();
	}
}
