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
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.parser.Parser;
import ortus.boxlang.compiler.parser.ParsingResult;
import ortus.boxlang.compiler.prettyprint.config.Config;

/**
 * The checks every formatted file must pass, shared by the formatter regression tests: the output parses, means the
 * same as the input (the AST is equal once positions, comments and structural template whitespace are ignored), no
 * comment is lost, formatting the output changes nothing, and no line ends in blanks outside the {@code pre} and
 * {@code textarea} elements.
 */
final class FormatterRoundTrip {

	/** A comment marker the tests put in their sources, which must survive formatting. */
	private static final Pattern	MARKER				= Pattern.compile( "KEEP\\w*" );
	/** Blanks before a line break. */
	private static final Pattern	TRAILING_BLANKS		= Pattern.compile( "[ \\t]+(?:\\r\\n|\\r|\\n)" );
	/** Elements whose whitespace is content, so trailing blanks inside them are allowed. */
	private static final Pattern	VERBATIM_ELEMENT	= Pattern.compile( "<(pre|textarea)\\b.*?</\\1\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL );

	/**
	 * Utility class, never instantiated.
	 */
	private FormatterRoundTrip() {
	}

	/**
	 * A config that formats template content structurally (the mode that re-indents text).
	 *
	 * @return the config
	 */
	static Config indentContentConfig() {
		Config config = new Config();
		config.getTemplate().setIndentContent( true );
		return config;
	}

	/**
	 * Formats a source and runs every check on the result: both passes parse, the AST is unchanged, no {@code KEEP} marker
	 * comment is lost, a second pass is idempotent and the output has no trailing blanks outside verbatim elements. This
	 * guards the BL-2859 formatter findings (https://ortussolutions.atlassian.net/browse/BL-2859).
	 *
	 * @param type             the source type
	 * @param classOrInterface whether the source is a class or an interface
	 * @param source           the source
	 * @param config           the formatter config
	 *
	 * @return the formatted source, with normalized line endings
	 *
	 * @throws IOException if the formatter fails to read or write its content
	 */
	static String check( BoxSourceType type, boolean classOrInterface, String source, Config config ) throws IOException {
		Parser			parser		= new Parser();
		ParsingResult	original	= parser.parse( source, type, classOrInterface, false );
		assertWithMessage( "input parses: " + original.getIssues() ).that( original.isCorrect() ).isTrue();
		Object	before	= normalize( original.getRoot().toMap() );

		String	once	= PrettyPrint.prettyPrint( original.getRoot(), config );
		for ( String marker : markers( source ) ) {
			assertWithMessage( "comment " + marker + " was lost:\n" + once ).that( once ).contains( marker );
		}
		ParsingResult reparsed = parser.parse( once, type, classOrInterface, false );
		assertWithMessage( "formatted output parses: " + reparsed.getIssues() + "\n" + once ).that( reparsed.isCorrect() ).isTrue();
		assertWithMessage( "formatting changed the code:\n" + once ).that( normalize( reparsed.getRoot().toMap() ) ).isEqualTo( before );

		String twice = PrettyPrint.prettyPrint( reparsed.getRoot(), config );
		for ( String marker : markers( source ) ) {
			assertWithMessage( "comment " + marker + " was lost on the second pass:\n" + twice ).that( twice ).contains( marker );
		}
		assertWithMessage( "formatting is not idempotent" ).that( lineEndings( twice ) ).isEqualTo( lineEndings( once ) );

		String outsideVerbatim = VERBATIM_ELEMENT.matcher( once ).replaceAll( "<verbatim/>" );
		assertWithMessage( "output has trailing whitespace:\n" + once.replace( "\t", "\\t" ).replace( " \n", "·\n" ) )
		    .that( TRAILING_BLANKS.matcher( outsideVerbatim ).find() ).isFalse();
		return lineEndings( once );
	}

	/**
	 * The text of a {@code pre} or {@code textarea} element, from its opening tag to its closing tag, as printed.
	 *
	 * @param output the formatted source
	 * @param tag    "pre" or "textarea"
	 *
	 * @return the element text
	 */
	static String element( String output, String tag ) {
		Matcher matcher = Pattern.compile( "<" + tag + "\\b.*?</" + tag + "\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL ).matcher( output );
		assertWithMessage( "<" + tag + "> is in the output:\n" + output ).that( matcher.find() ).isTrue();
		return matcher.group();
	}

	/**
	 * Collects the comment markers a source carries.
	 *
	 * @param source the source text
	 *
	 * @return every {@code KEEP} marker in the source, in order of appearance
	 */
	private static List<String> markers( String source ) {
		List<String>	markers	= new ArrayList<>();
		Matcher			matcher	= MARKER.matcher( source );
		while ( matcher.find() ) {
			markers.add( matcher.group() );
		}
		return markers;
	}

	/**
	 * Normalizes every line ending to {@code \n} so output compares independent of the platform.
	 *
	 * @param text the text to normalize
	 *
	 * @return the text with {@code \n} line endings only
	 */
	private static String lineEndings( String text ) {
		return text.replace( "\r\n", "\n" ).replace( "\r", "\n" );
	}

	/**
	 * Normalizes an AST map for comparison by delegating to the shared {@link FormatVerifier#normalize(Object)}.
	 *
	 * @param value the AST map, or a nested value of it
	 *
	 * @return the normalized value, with positions, comments and structural whitespace removed
	 */
	static Object normalize( Object value ) {
		return FormatVerifier.normalize( value );
	}

	/**
	 * Asserts two texts are equal, with a failure message that shows the visible whitespace.
	 *
	 * @param expected expected text
	 * @param actual   actual text
	 */
	static void assertSame( String expected, String actual ) {
		assertThat( actual.replace( "\t", "\\t" ) ).isEqualTo( expected.replace( "\t", "\\t" ) );
	}
}
