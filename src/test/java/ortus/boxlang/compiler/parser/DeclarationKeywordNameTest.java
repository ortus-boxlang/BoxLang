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
package ortus.boxlang.compiler.parser;

import static com.google.common.truth.Truth.assertWithMessage;

import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import ortus.boxlang.compiler.ast.BoxNode;
import ortus.boxlang.compiler.ast.expression.BoxAssignment;
import ortus.boxlang.compiler.ast.expression.BoxIdentifier;
import ortus.boxlang.compiler.ast.statement.BoxForIn;

/**
 * An operator word (<code>gt</code>, <code>eq</code>, <code>is</code>...) is a fine variable name: in <code>var gt = 1</code> the lexer used to read
 * <code>var gt</code> as a comparison of a variable called <code>var</code>, so the declaration became the statement <code>var</code> followed by the
 * assignment <code>gt = 1</code>, which printed back as <code>var;</code>.
 */
@DisplayName( "Declarations whose variable is named like an operator" )
public class DeclarationKeywordNameTest {

	/**
	 * Operator words that are also valid variable names. The lexer used to read the declaration modifier and one of these words as a comparison.
	 */
	private static final List<String>	OPERATOR_WORDS	= List.of( "gt", "gte", "ge", "lt", "lte", "le", "eq", "neq", "equal", "is", "and", "or", "mod",
	    "xor", "eqv", "imp", "contains", "does", "less", "greater", "instanceof" );
	/**
	 * Initializer expressions assigned in the declarations: a number, a call with a {@code >} inside a string, a dotted access and a string.
	 */
	private static final List<String>	INITIALIZERS	= List.of( "1", "find( \">\", arguments.text, pos )", "foo.bar", "\"x\"" );

	/**
	 * Builds every declaration case: each operator word with each initializer in a BoxLang class, a BoxLang script, a BoxLang {@code final}, a
	 * CFScript component and a CFScript script.
	 *
	 * @return arguments of label, source type, whether the source is a class, the source text and the declared variable name
	 */
	static Stream<Arguments> declarations() {
		return OPERATOR_WORDS.stream().flatMap( word -> INITIALIZERS.stream().flatMap( value -> Stream.of(
		    Arguments.of( "BoxLang class", BoxSourceType.BOXSCRIPT, true, "class {\n\tfunction f() {\n\t\tvar " + word + " = " + value + "\n\t}\n}\n", word ),
		    Arguments.of( "BoxLang script", BoxSourceType.BOXSCRIPT, false, "var " + word + " = " + value + "\nx = 2\n", word ),
		    Arguments.of( "BoxLang final", BoxSourceType.BOXSCRIPT, false, "final " + word + " = " + value + "\nx = 2\n", word ),
		    Arguments.of( "CFScript component", BoxSourceType.CFSCRIPT, true, "component {\n\tfunction f() {\n\t\tvar " + word + " = " + value + "\n\t}\n}\n",
		        word ),
		    Arguments.of( "CFScript script", BoxSourceType.CFSCRIPT, false, "var " + word + " = " + value + "\nx = 2\n", word ) ) ) );
	}

	/**
	 * Checks that a declaration with an operator-named variable parses as one assignment that carries its {@code var} or {@code final} modifier, and
	 * that no modifier is read as a variable of its own (BL-2859).
	 *
	 * @param label   the description of the source kind, used in the test name
	 * @param type    the source type to parse
	 * @param isClass whether the source is a class
	 * @param code    the source text containing the declaration
	 * @param word    the operator word used as the variable name
	 *
	 * @throws IOException if the parser cannot read the source
	 */
	@ParameterizedTest( name = "{0}: {4} = {3}" )
	@MethodSource( "declarations" )
	@DisplayName( "a declaration keeps its modifier on the assignment and no statement is a bare modifier" )
	public void testDeclarationIsOneAssignment( String label, BoxSourceType type, boolean isClass, String code, String word ) throws IOException {
		ParsingResult result = new Parser().parse( code, type, isClass, false );
		assertWithMessage( code + " " + result.getIssues() ).that( result.isCorrect() ).isTrue();
		BoxNode				root		= result.getRoot();

		List<BoxAssignment>	declared	= root.getDescendantsOfType( BoxAssignment.class, assignment -> !assignment.getModifiers().isEmpty() );
		assertWithMessage( "declarations in:\n" + code ).that( declared ).hasSize( 1 );
		assertWithMessage( "declared name" ).that( ( ( BoxIdentifier ) declared.get( 0 ).getLeft() ).getName() ).isEqualTo( word );

		List<BoxIdentifier> modifierAsIdentifier = root.getDescendantsOfType( BoxIdentifier.class,
		    identifier -> identifier.getName().equalsIgnoreCase( "var" ) || identifier.getName().equalsIgnoreCase( "final" ) );
		assertWithMessage( "a modifier read as a variable in:\n" + code ).that( modifierAsIdentifier ).isEmpty();
	}

	/**
	 * Builds the {@code for ( var word in data )} cases: each operator word in BoxLang and in CFScript.
	 *
	 * @return arguments of source type, source text and loop variable name
	 */
	static Stream<Arguments> forInHeaders() {
		return OPERATOR_WORDS.stream().flatMap( word -> Stream.of(
		    Arguments.of( BoxSourceType.BOXSCRIPT, "for ( var " + word + " in data ) {\n\tx = 1\n}\n", word ),
		    Arguments.of( BoxSourceType.CFSCRIPT, "for ( var " + word + " in data ) {\n\tx = 1\n}\n", word ) ) );
	}

	/**
	 * Checks that a for-in loop can name its loop variable like an operator and that the parsed loop variable is exactly that name (BL-2859).
	 *
	 * @param type the source type to parse
	 * @param code the source text containing the loop
	 * @param word the operator word used as the loop variable name
	 *
	 * @throws IOException if the parser cannot read the source
	 */
	@ParameterizedTest( name = "{0}: for ( var {2} in data )" )
	@MethodSource( "forInHeaders" )
	@DisplayName( "a for in loop can name its variable like an operator" )
	public void testForInVariable( BoxSourceType type, String code, String word ) throws IOException {
		ParsingResult result = new Parser().parse( code, type, false, false );
		assertWithMessage( code + " " + result.getIssues() ).that( result.isCorrect() ).isTrue();
		List<BoxForIn> loops = result.getRoot().getDescendantsOfType( BoxForIn.class );
		assertWithMessage( "for in loops in:\n" + code ).that( loops ).hasSize( 1 );
		assertWithMessage( "loop variable" ).that( ( ( BoxIdentifier ) loops.get( 0 ).getVariable() ).getName() ).isEqualTo( word );
	}
}
