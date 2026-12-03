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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ortus.boxlang.compiler.parser.ParsingResult;
import ortus.boxlang.compiler.prettyprint.config.Config;

/**
 * Formatter bugs found by formatting a real module (cborm) with its cfformat rules converted to {@code .bxformat.json}.
 * <p>
 * Every case formats {@code regression/<name>_input.<ext>} with {@code regression/cfformat_compat.json}, compares the
 * result with {@code <name>_output.<ext>}, then formats that output again and expects no change: a formatter that is not
 * idempotent keeps rewriting files, and several of these bugs only broke code on the second pass.
 */
@DisplayName( "Formatter regressions" )
public class FormatterRegressionTest extends PrettyPrintTest {

	private static final String	FOLDER	= "regression";

	@TempDir
	Path						tempDir;

	private Config config() {
		return new Config().loadFromConfigFile( TEST_RESOURCES_PATH + FOLDER + "/cfformat_compat.json" );
	}

	/**
	 * Format the input, compare with the expected output, and check a second pass changes nothing.
	 */
	private void assertFormatsStably( String name, String ext ) throws IOException {
		Config			config	= config();
		ParsingResult	first	= parser.parse( new File( TEST_RESOURCES_PATH + FOLDER + "/" + name + "_input." + ext ), false );
		assertThat( first.isCorrect() ).isTrue();
		String formatted = PrettyPrint.prettyPrint( first.getRoot(), config );
		assertEqualsIgnoringLineEndings( readFile( TEST_RESOURCES_PATH + FOLDER + "/" + name + "_output." + ext ), formatted );

		// Parse the output as a file of the same type, so the CF or BoxLang parser is used as for the input
		Path again = this.tempDir.resolve( name + "_again." + ext );
		Files.writeString( again, formatted );
		ParsingResult second = parser.parse( again.toFile(), false );
		assertThat( second.isCorrect() ).isTrue();
		assertEqualsIgnoringLineEndings( formatted, PrettyPrint.prettyPrint( second.getRoot(), config ) );
	}

	@Test
	@DisplayName( "A variable as a script component attribute stays a variable, not the string of its name" )
	public void testComponentAttributeExpression() throws IOException {
		// `transaction datasource=dsn` was written as `datasource="dsn"`
		assertFormatsStably( "component_attribute_expression", "cfc" );
		assertFormatsStably( "component_attribute_expression", "bx" );
	}

	@Test
	@DisplayName( "A named argument key that is not an identifier keeps its quotes" )
	public void testQuotedArgumentKeys() throws IOException {
		// `"strategy-outputDir" = x` was written as `strategy-outputDir = x`, then `strategy - outputDir = x`
		assertFormatsStably( "quoted_argument_keys", "cfc" );
	}

	@Test
	@DisplayName( "A comment before else stays before else" )
	public void testCommentBeforeElse() throws IOException {
		// was moved between `else` and `{`, which the next pass read as `else;` (an empty else)
		assertFormatsStably( "else_comment", "bx" );
	}

	@Test
	@DisplayName( "A trailing comment in a block does not gain a blank line on every pass" )
	public void testTrailingBlockComment() throws IOException {
		assertFormatsStably( "trailing_block_comment", "cfc" );
	}

	@Test
	@DisplayName( "A template comment does not gain a trailing space on every pass" )
	public void testTemplateComment() throws IOException {
		assertFormatsStably( "template_comment", "cfm" );
	}

	@Test
	@DisplayName( "A CF script component keeps its unprefixed name" )
	public void testCFScriptSetting() throws IOException {
		// `setting requestTimeout=...` was written as `cfsetting requestTimeout=...`, then `cfsetting; requestTimeout = ...`
		assertFormatsStably( "cfscript_setting", "cfc" );
	}

	@Test
	@DisplayName( "cfformat min_length keeps short structs, arguments and parameters on one line" )
	public void testCFFormatMinLength() throws IOException {
		assertFormatsStably( "cfformat_min_length", "cfc" );
	}

	@Test
	@DisplayName( "Comments inside call arguments, closures and chained calls are kept in place" )
	public void testCallArgumentComments() throws IOException {
		// these comments were dropped, or moved after the call
		assertFormatsStably( "call_argument_comments", "cfc" );
	}

	@Test
	@DisplayName( "An expression inside #...# in a string is not broken across lines" )
	public void testInterpolationStaysOnOneLine() throws IOException {
		assertFormatsStably( "interpolation", "bx" );
	}

	@Test
	@DisplayName( "A banner block comment does not become a doc comment" )
	public void testBannerComment() throws IOException {
		// `/* ***` was written as `/****`, which starts a doc comment
		assertFormatsStably( "banner_comment", "bx" );
	}

	@Test
	@DisplayName( "comparison_style preserve keeps operators as written (eq, AND, NOT, &&)" )
	public void testOperatorsPreserved() throws IOException {
		assertFormatsStably( "operators_preserve", "cfc" );
	}

	@Test
	@DisplayName( "A concatenation with an interpolated string stays a concatenation" )
	public void testConcatenationKept() throws IOException {
		// `a & "/#b#"` was written as `"#a#/#b#"`
		assertFormatsStably( "concatenation", "bx" );
	}

	@Test
	@DisplayName( "Block, doc and template comments keep their text and inner indentation" )
	public void testCommentsAsWritten() throws IOException {
		assertFormatsStably( "comments_as_written", "bx" );
		assertFormatsStably( "template_comments_as_written", "cfm" );
	}

	@Test
	@DisplayName( "A class body has one blank line after {, after the properties and before }, in .cfc and .bx alike" )
	public void testClassBodySpacing() throws IOException {
		assertFormatsStably( "class_body", "cfc" );
		assertFormatsStably( "class_body", "bx" );
	}

	@Test
	@DisplayName( "Component attributes go one per line only by the metadata.multiline rule" )
	public void testComponentHeader() throws IOException {
		assertFormatsStably( "component_header", "cfc" );
		assertFormatsStably( "class_body", "cfc" );
	}

	@Test
	@DisplayName( "Arrays and structs follow cfformat's element_count and min_length rule, measured as printed" )
	public void testLiterals() throws IOException {
		assertFormatsStably( "literals", "cfc" );
	}

	@Test
	@DisplayName( "Consecutive assignments are aligned; a comment keeps the run, a blank line or multi-line value ends it" )
	public void testAssignmentAlignment() throws IOException {
		assertFormatsStably( "assignment_alignment", "cfc" );
	}

	@Test
	@DisplayName( "Method chains split by cfformat's rules, closures hug their call" )
	public void testChains() throws IOException {
		assertFormatsStably( "chains", "cfc" );
	}

	@Test
	@DisplayName( "Call arguments are measured as written, including dotted paths and padding" )
	public void testCallArguments() throws IOException {
		assertFormatsStably( "call_arguments", "cfc" );
	}

	@Test
	@DisplayName( "cfFormatCompatibility in a .bxformat.json file is read" )
	public void testCFFormatCompatibilityIsLoaded() {
		assertThat( new Config().loadFromConfig( Map.of( "cfFormatCompatibility", true ) ).getCFFormatCompatibility() ).isTrue();
		assertThat( new Config().loadFromConfig( Map.of( "cfFormatCompatibility", false ) ).getCFFormatCompatibility() ).isFalse();
		assertThat( config().getCFFormatCompatibility() ).isTrue();
	}

}
