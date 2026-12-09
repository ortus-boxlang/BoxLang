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

	@BeforeAll
	public static void setUp() {
		BoxRuntime.getInstance( true );
	}

	private Optional<String> verify( BoxSourceType type, boolean classOrInterface, String original, String formatted, boolean compareAst ) throws IOException {
		ParsingResult parsed = new Parser().parse( original, type, classOrInterface, false );
		assertThat( parsed.isCorrect() ).isTrue();
		return FormatVerifier.verify( parsed, formatted, type, compareAst );
	}

	private Optional<String> script( String original, String formatted ) throws IOException {
		return verify( BoxSourceType.BOXSCRIPT, false, original, formatted, true );
	}

	@Test
	@DisplayName( "the same code with a different layout is accepted" )
	public void testSameCodeDifferentLayout() throws IOException {
		assertThat( script( "x=1;y=2;", "x = 1\ny = 2\n" ) ).isEmpty();
		assertThat( script( "foo(1,2,3)", "foo(\n\t1,\n\t2,\n\t3\n)" ) ).isEmpty();
	}

	@Test
	@DisplayName( "adding or removing the braces around a single statement is accepted" )
	public void testBracesAroundSingleStatement() throws IOException {
		assertThat( script( "if(a) b();", "if ( a ) {\n\tb()\n}" ) ).isEmpty();
		assertThat( script( "if(a){ b(); }", "if ( a ) b()" ) ).isEmpty();
	}

	@Test
	@DisplayName( "comments and string quote style do not count as a change" )
	public void testCommentsAndQuotesAreIgnored() throws IOException {
		assertThat( script( "x = 'a' // note", "x = \"a\"" ) ).isEmpty();
	}

	@Test
	@DisplayName( "output that does not parse is rejected" )
	public void testInvalidOutputIsRejected() throws IOException {
		Optional<String> problem = script( "x = 1", "x = ( 1" );

		assertThat( problem ).isPresent();
		assertThat( problem.get() ).contains( "invalid code" );
	}

	@Test
	@DisplayName( "a changed value is rejected and the message points at the difference" )
	public void testChangedValueIsRejected() throws IOException {
		Optional<String> problem = script( "x = 1", "x = 2" );

		assertThat( problem ).isPresent();
		assertThat( problem.get() ).contains( "changed the meaning of the code" );
		assertThat( problem.get() ).contains( "/" );
	}

	@Test
	@DisplayName( "a dropped statement is rejected" )
	public void testDroppedStatementIsRejected() throws IOException {
		assertThat( script( "x = 1; y = 2;", "x = 1" ) ).isPresent();
	}

	@Test
	@DisplayName( "an added statement is rejected" )
	public void testAddedStatementIsRejected() throws IOException {
		assertThat( script( "x = 1", "x = 1\ny = 2" ) ).isPresent();
	}

	@Test
	@DisplayName( "a changed operator is rejected" )
	public void testChangedOperatorIsRejected() throws IOException {
		assertThat( script( "x = a + b", "x = a - b" ) ).isPresent();
	}

	@Test
	@DisplayName( "a changed identifier is rejected" )
	public void testChangedIdentifierIsRejected() throws IOException {
		assertThat( script( "foo( a )", "foo( b )" ) ).isPresent();
	}

	@Test
	@DisplayName( "a statement moved out of its block is rejected" )
	public void testMovedStatementIsRejected() throws IOException {
		assertThat( script( "if ( a ) { b(); c(); }", "if ( a ) {\n\tb()\n}\nc()" ) ).isPresent();
	}

	@Test
	@DisplayName( "without the AST comparison only the parse is required" )
	public void testAstComparisonCanBeSkipped() throws IOException {
		assertThat( verify( BoxSourceType.BOXSCRIPT, false, "x = 1", "x = 2", false ) ).isEmpty();
		assertThat( verify( BoxSourceType.BOXSCRIPT, false, "x = 1", "x = ( 1", false ) ).isPresent();
	}

	@Test
	@DisplayName( "classes are verified as classes" )
	public void testClasses() throws IOException {
		String original = "class{function foo(){return 1}}";

		assertThat( verify( BoxSourceType.BOXSCRIPT, true, original, "class {\n\n\tfunction foo() {\n\t\treturn 1\n\t}\n\n}", true ) ).isEmpty();
		assertThat( verify( BoxSourceType.BOXSCRIPT, true, original, "class {\n\n\tfunction bar() {\n\t\treturn 1\n\t}\n\n}", true ) ).isPresent();
		assertThat( verify( BoxSourceType.BOXSCRIPT, true, original, "class {\n\tfunction foo() {\n\t\treturn 1\n\t}\n\tfunction g() {}\n}", true ) )
		    .isPresent();
	}

	@Test
	@DisplayName( "CFML components are verified" )
	public void testCfml() throws IOException {
		String original = "component{function foo(){return 1;}}";

		assertThat( verify( BoxSourceType.CFSCRIPT, true, original, "component {\n\tfunction foo() {\n\t\treturn 1;\n\t}\n}", true ) ).isEmpty();
		assertThat( verify( BoxSourceType.CFSCRIPT, true, original, "component {\n\tfunction foo() {\n\t\treturn 2;\n\t}\n}", true ) ).isPresent();
	}

	@Test
	@DisplayName( "templates can be re-indented but not have their text changed" )
	public void testTemplates() throws IOException {
		String original = "<bx:output><p>hello #name#</p></bx:output>";

		assertThat( verify( BoxSourceType.BOXTEMPLATE, false, original, "<bx:output>\n\t<p>hello #name#</p>\n</bx:output>\n", true ) ).isEmpty();
		assertThat( verify( BoxSourceType.BOXTEMPLATE, false, original, "<bx:output><p>goodbye #name#</p></bx:output>", true ) ).isPresent();
		assertThat( verify( BoxSourceType.BOXTEMPLATE, false, original, "<bx:output><p>hello #other#</p></bx:output>", true ) ).isPresent();
	}
}
