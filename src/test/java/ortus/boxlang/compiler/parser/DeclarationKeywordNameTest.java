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

	private static final List<String>	OPERATOR_WORDS	= List.of( "gt", "gte", "ge", "lt", "lte", "le", "eq", "neq", "equal", "is", "and", "or", "mod",
	    "xor", "eqv", "imp", "contains", "does", "less", "greater", "instanceof" );
	private static final List<String>	INITIALIZERS	= List.of( "1", "find( \">\", arguments.text, pos )", "foo.bar", "\"x\"" );

	static Stream<Arguments> declarations() {
		return OPERATOR_WORDS.stream().flatMap( word -> INITIALIZERS.stream().flatMap( value -> Stream.of(
		    Arguments.of( "BoxLang class", BoxSourceType.BOXSCRIPT, true, "class {\n\tfunction f() {\n\t\tvar " + word + " = " + value + "\n\t}\n}\n", word ),
		    Arguments.of( "BoxLang script", BoxSourceType.BOXSCRIPT, false, "var " + word + " = " + value + "\nx = 2\n", word ),
		    Arguments.of( "BoxLang final", BoxSourceType.BOXSCRIPT, false, "final " + word + " = " + value + "\nx = 2\n", word ),
		    Arguments.of( "CFScript component", BoxSourceType.CFSCRIPT, true, "component {\n\tfunction f() {\n\t\tvar " + word + " = " + value + "\n\t}\n}\n",
		        word ),
		    Arguments.of( "CFScript script", BoxSourceType.CFSCRIPT, false, "var " + word + " = " + value + "\nx = 2\n", word ) ) ) );
	}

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

	static Stream<Arguments> forInHeaders() {
		return OPERATOR_WORDS.stream().flatMap( word -> Stream.of(
		    Arguments.of( BoxSourceType.BOXSCRIPT, "for ( var " + word + " in data ) {\n\tx = 1\n}\n", word ),
		    Arguments.of( BoxSourceType.CFSCRIPT, "for ( var " + word + " in data ) {\n\tx = 1\n}\n", word ) ) );
	}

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
