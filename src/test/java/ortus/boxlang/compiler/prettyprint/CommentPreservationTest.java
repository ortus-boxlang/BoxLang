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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.parser.ParsingResult;
import ortus.boxlang.compiler.prettyprint.config.Config;

/**
 * A comment must never be dropped, duplicated or left to change on a second pass, wherever it is written. Each fixture
 * in {@code comment_positions/} holds one comment position (after an operand, at the end of a switch, inside an arrow
 * function passed as a named argument...) in BoxLang or CFScript, and every comment in it carries a {@code KEEPnn}
 * marker. For each fixture and each config the test checks that the formatted code:
 * <ul>
 * <li>still contains every marker, once</li>
 * <li>parses, and means the same as the source (same AST, ignoring positions and comments)</li>
 * <li>formats to itself</li>
 * </ul>
 */
@DisplayName( "Comments are kept wherever they are written" )
public class CommentPreservationTest extends PrettyPrintTest {

	private static final Path		FIXTURES	= Paths.get( TEST_RESOURCES_PATH, "comment_positions" );
	private static final Pattern	MARKER		= Pattern.compile( "KEEP\\d+" );

	static Stream<Arguments> fixtures() throws IOException {
		List<Arguments> arguments = new ArrayList<>();
		try ( Stream<Path> files = Files.list( FIXTURES ) ) {
			files.map( path -> path.getFileName().toString() ).sorted().forEach( name -> {
				arguments.add( Arguments.of( name, "default" ) );
				arguments.add( Arguments.of( name, "no semicolons" ) );
			} );
		}
		return arguments.stream();
	}

	@ParameterizedTest( name = "{0} ({1})" )
	@MethodSource( "fixtures" )
	public void commentsSurviveFormatting( String fixture, String configName ) throws IOException {
		String			source	= Files.readString( FIXTURES.resolve( fixture ) );
		Config			config	= new Config().setSemicolons( configName.equals( "default" ) );
		boolean			bx		= fixture.endsWith( ".bx" ) || fixture.endsWith( ".bxs" );
		BoxSourceType	type	= bx ? BoxSourceType.BOXSCRIPT : BoxSourceType.CFSCRIPT;
		boolean			isClass	= !fixture.endsWith( ".bxs" );

		ParsingResult	parsed	= parser.parse( source, type, isClass, false );
		assertWithMessage( "fixture parses: " + parsed.getIssues() ).that( parsed.isCorrect() ).isTrue();
		List<String> markers = markers( source );
		assertWithMessage( "fixture has comment markers" ).that( markers ).isNotEmpty();

		String once = PrettyPrint.prettyPrint( parsed.getRoot(), config );
		assertWithMessage( "markers in the formatted code:\n" + once ).that( markers( once ) ).containsExactlyElementsIn( markers );

		ParsingResult reparsed = parser.parse( once, type, isClass, false );
		assertWithMessage( "formatted code parses: " + reparsed.getIssues() + "\n" + once ).that( reparsed.isCorrect() ).isTrue();
		assertWithMessage( "formatting changed the code:\n" + once )
		    .that( FormattedAst.normalize( reparsed.getRoot().toMap(), false ) )
		    .isEqualTo( FormattedAst.normalize( parsed.getRoot().toMap(), false ) );

		assertWithMessage( "the formatter's own check rejects the output" ).that( FormatVerifier.verify( parsed, once, type, true ) ).isEmpty();

		String twice = PrettyPrint.prettyPrint( reparsed.getRoot(), config );
		assertWithMessage( "formatting is not idempotent" ).that( normalizeLineEndings( twice ) ).isEqualTo( normalizeLineEndings( once ) );
	}

	private static List<String> markers( String text ) {
		List<String>	found	= new ArrayList<>();
		Matcher			matcher	= MARKER.matcher( text );
		while ( matcher.find() ) {
			found.add( matcher.group() );
		}
		return found;
	}

	@org.junit.jupiter.api.Test
	@DisplayName( "there are comment position fixtures for both languages" )
	public void fixturesExist() throws IOException {
		try ( Stream<Path> files = Files.list( FIXTURES ) ) {
			List<String> names = files.map( path -> path.getFileName().toString() ).toList();
			assertThat( names.stream().filter( n -> n.endsWith( ".bx" ) || n.endsWith( ".bxs" ) ).count() ).isAtLeast( 100L );
			assertThat( names.stream().filter( n -> n.endsWith( ".cfc" ) ).count() ).isAtLeast( 100L );
		}
	}
}
