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
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.parser.Parser;
import ortus.boxlang.compiler.parser.ParsingResult;
import ortus.boxlang.compiler.prettyprint.config.Config;

/**
 * Whitespace between a {@code #expression#} and a tag, or at the edge of a body, is output: formatting a body of any kind
 * (then, else, elseif, loop, try, catch, finally, case, output, savecontent, silent, function) must keep it, and the
 * CLI's {@link FormatVerifier} must accept the result. Every case is synthetic.
 */
public class TemplateInlineWhitespaceTest {

	/** Wrappers per body kind, as a name and a template where {@code %s} is the body content. */
	private static final List<String[]>	WRAPPERS	= List.of(
	    new String[] { "then body", "<IF x>\n\t%s\n</IF>\n" },
	    new String[] { "else body", "<IF x>\n\tfirst\n<ELSE>\n\t\t%s\n</IF>\n" },
	    new String[] { "elseif body", "<IF x>\n\tfirst\n<ELSEIF y>\n\t\t%s\n</IF>\n" },
	    new String[] { "loop body", "<LOOP array=\"#a#\" item=\"i\">\n\t%s\n</LOOP>\n" },
	    new String[] { "try body", "<TRY>\n\t%s\n<CATCH type=\"any\">\n\tfirst\n</CATCH>\n</TRY>\n" },
	    new String[] { "catch body", "<TRY>\n\tfirst\n<CATCH type=\"any\">\n\t%s\n</CATCH>\n</TRY>\n" },
	    new String[] { "finally body", "<TRY>\n\tfirst\n<CATCH type=\"any\">\n\tsecond\n</CATCH>\n<FINALLY>\n\t%s\n</FINALLY>\n</TRY>\n" },
	    new String[] { "switch case body", "<SWITCH expression=\"#x#\">\n\t<CASE value=\"1\">\n\t\t%s\n\t</CASE>\n</SWITCH>\n" },
	    new String[] { "output body", "<OUTPUT>\n\t%s\n</OUTPUT>\n" },
	    new String[] { "savecontent body", "<SAVECONTENT variable=\"v\">\n\t%s\n</SAVECONTENT>\n" },
	    new String[] { "silent body", "<SILENT>\n\t%s\n</SILENT>\n" },
	    new String[] { "nested body",
	        "<IF x>\n\t<LOOP array=\"#a#\" item=\"i\">\n\t\t<IF y>\n\t\t\tfirst\n\t\t<ELSE>\n\t\t\t%s\n\t\t</IF>\n\t</LOOP>\n</IF>\n" } );

	/** Body contents, each as a name, the source and a regex the formatted output must match (null when only the shared checks apply). */
	private static final List<String[]>	CONTENTS	= List.of(
	    new String[] { "expression then tag", "#a# <DUMP var=\"#b#\">", "#a# <(?:cf|bx:)dump" },
	    new String[] { "tag then expression", "<DUMP var=\"#b#\"> #a#", "dump[^>]*> #a#" },
	    new String[] { "expression, tag, expression", "#a# <DUMP var=\"#b#\"> #c#", "#a# <(?:cf|bx:)dump[^>]*> #c#" },
	    new String[] { "two expressions", "#a# #b#", "#a# #b#" },
	    new String[] { "two tags", "<SET x = 1> <SET y = 2>", "<(?:cf|bx:)set x = 1> <(?:cf|bx:)set y = 2>" },
	    new String[] { "wide gap", "#a#   <DUMP var=\"#b#\">", "#a#   <(?:cf|bx:)dump" },
	    new String[] { "text then tag", "label: <DUMP var=\"#b#\">", "label:\\s*<(?:cf|bx:)dump" },
	    new String[] { "text only", "just text", "just text" },
	    new String[] { "text and expression", "total: #a# items", "total: #a# items" },
	    new String[] { "leading space", " <DUMP var=\"#b#\">", null },
	    new String[] { "trailing space", "<DUMP var=\"#b#\"> ", null } );

	/**
	 * Crosses every body wrapper with every body content in a BoxLang and a CFML variant.
	 *
	 * @return the cases as {@code name, source type, source, expected output regex}
	 */
	static Stream<Arguments> cases() {
		Stream.Builder<Arguments> cases = Stream.builder();
		for ( String[] wrapper : WRAPPERS ) {
			for ( String[] content : CONTENTS ) {
				for ( String dialect : new String[] { "bx", "cf" } ) {
					cases.add( Arguments.of( wrapper[ 0 ] + " / " + content[ 0 ] + " / " + dialect,
					    dialect.equals( "bx" ) ? BoxSourceType.BOXTEMPLATE : BoxSourceType.CFTEMPLATE,
					    source( dialect, wrapper[ 1 ], content[ 1 ] ), content[ 2 ] ) );
				}
			}
		}
		return cases.build();
	}

	/**
	 * Builds a template source from a wrapper and a body: the neutral upper case tags (such as {@code <IF>}) are renamed to the
	 * {@code bx:} or {@code cf} form of the dialect.
	 *
	 * @param dialect {@code bx} or {@code cf}
	 * @param wrapper the wrapper template, with {@code %s} where the body goes
	 * @param content the body content
	 *
	 * @return the template source
	 */
	private static String source( String dialect, String wrapper, String content ) {
		String	text	= "<OUTPUT>\n" + wrapper.replace( "%s", content ) + "</OUTPUT>\n";
		boolean	bx		= dialect.equals( "bx" );
		for ( String tag : List.of( "IF", "ELSEIF", "ELSE", "LOOP", "TRY", "CATCH", "FINALLY", "SWITCH", "CASE", "OUTPUT", "SAVECONTENT", "SILENT", "DUMP",
		    "SET" ) ) {
			String name = bx ? "bx:" + tag.toLowerCase() : "cf" + tag.toLowerCase();
			text = text.replace( "<" + tag + " ", "<" + name + " " ).replace( "<" + tag + ">", "<" + name + ">" ).replace( "</" + tag + ">",
			    "</" + name + ">" );
		}
		return text;
	}

	/**
	 * Verifies the whitespace between inline content in a body survives the default config (BL-2859).
	 *
	 * @param name     the case name, shown in the test report
	 * @param type     the source type
	 * @param source   the template source
	 * @param expected a regex the output must match, or null when only the shared checks apply
	 *
	 * @throws IOException if the formatter fails
	 */
	@ParameterizedTest( name = "{0} (default config)" )
	@MethodSource( "cases" )
	void defaultConfig( String name, BoxSourceType type, String source, String expected ) throws IOException {
		assertKept( type, source, expected, new Config() );
	}

	/**
	 * Verifies the whitespace between inline content in a body survives {@code indent_content} (BL-2859).
	 *
	 * @param name     the case name, shown in the test report
	 * @param type     the source type
	 * @param source   the template source
	 * @param expected a regex the output must match, or null when only the shared checks apply
	 *
	 * @throws IOException if the formatter fails
	 */
	@ParameterizedTest( name = "{0} (indent_content)" )
	@MethodSource( "cases" )
	void indentContent( String name, BoxSourceType type, String source, String expected ) throws IOException {
		assertKept( type, source, expected, FormatterRoundTrip.indentContentConfig() );
	}

	/**
	 * Formats the source with the shared checks and asserts the output matches the expected pattern, when there is one.
	 *
	 * @param type     the source type
	 * @param source   the template source
	 * @param expected a regex the output must match, or null when only the shared checks apply
	 * @param config   the formatter config
	 *
	 * @throws IOException if the formatter fails
	 */
	private static void assertKept( BoxSourceType type, String source, String expected, Config config ) throws IOException {
		String output = FormatterRoundTrip.check( type, false, source, config );
		if ( expected != null ) {
			assertWithMessage( "the whitespace was dropped:\n" + output ).that( Pattern.compile( expected ).matcher( output ).find() ).isTrue();
		}
		// the CLI's safety check must accept the output as well
		ParsingResult original = new Parser().parse( source, type, false, false );
		assertThat( FormatVerifier.verify( original, output, type, true ).orElse( "" ) ).isEmpty();
	}
}
