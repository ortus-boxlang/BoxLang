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
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.parser.Parser;
import ortus.boxlang.compiler.prettyprint.config.Config;
import ortus.boxlang.runtime.BoxRuntime;

/**
 * The {@code insertFinalNewline} option: the output ends with exactly one line separator, formatting stays idempotent and format mode and
 * check mode agree.
 */
@DisplayName( "Final newline tests" )
public class FinalNewlineTest {

	/**
	 * Scratch folder JUnit creates per test and deletes afterwards; holds the config files and sources the CLI tests format.
	 */
	@TempDir
	Path tempDir;

	/**
	 * Boots the BoxLang runtime once, which the parser and formatter need before they can run.
	 */
	@BeforeAll
	public static void setUp() {
		BoxRuntime.getInstance( true );
	}

	/**
	 * Builds a formatter config that does not depend on the machine: unix line separators and template formatting on.
	 *
	 * @param insertFinalNewline the value for the {@code insertFinalNewline} option
	 * 
	 * @return a fresh config with the given option
	 */
	private Config config( boolean insertFinalNewline ) {
		Config config = new Config().setInsertFinalNewline( insertFinalNewline );
		config.setNewLine( "\n" );
		config.getTemplate().setEnabled( true );
		return config;
	}

	/**
	 * Parses the source and prints it with the formatter, the way the CLI does minus file handling.
	 *
	 * @param type             the source flavour to parse the text as
	 * @param classOrInterface {@code true} to parse the text as a class or component, {@code false} as a script or template
	 * @param source           the code to format
	 * @param config           the formatter config to print with
	 *
	 * @return the formatted text
	 *
	 * @throws IOException if the parser cannot read the source
	 */
	private String format( BoxSourceType type, boolean classOrInterface, String source, Config config ) throws IOException {
		return PrettyPrint.prettyPrint( new Parser().parse( source, type, classOrInterface, false ).getRoot(), config );
	}

	/**
	 * One sample per language flavour, written without any trailing newline so the tests can append their own endings.
	 *
	 * @param name             label used in assertion messages
	 * @param type             the source flavour of the sample
	 * @param classOrInterface whether the sample is a class or component rather than a script or template
	 * @param source           the sample code without a trailing newline
	 */
	private record Sample( String name, BoxSourceType type, boolean classOrInterface, String source ) {
	}

	/**
	 * The samples every cross-flavour test loops over: BoxLang class, BoxLang script, BoxLang template, CFML component and CFML template. Read-only.
	 */
	private static final Sample[] SAMPLES = {
	    new Sample( "bx class", BoxSourceType.BOXSCRIPT, true, "class{function foo(){return 1}}" ),
	    new Sample( "bxs script", BoxSourceType.BOXSCRIPT, false, "x=1;y=foo( 2 );" ),
	    new Sample( "bxm template", BoxSourceType.BOXTEMPLATE, false, "<bx:output><p>hi</p>#x#</bx:output>" ),
	    new Sample( "cfc component", BoxSourceType.CFSCRIPT, true, "component{function foo(){return 1;}}" ),
	    new Sample( "cfm template", BoxSourceType.CFTEMPLATE, false, "<cfoutput><p>hi</p>#x#</cfoutput>" ),
	};

	/**
	 * Verifies that with the option on, every flavour ends with exactly one newline whatever the input ended with (none, blank lines, whitespace only).
	 * Guards against output with zero or several trailing line breaks (BL-2859).
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "with the option on, the output ends with exactly one newline for every file type, whatever the input ends with" )
	public void testExactlyOneFinalNewline() throws IOException {
		for ( Sample sample : SAMPLES ) {
			for ( String ending : new String[] { "", "\n", "\n\n", "\n\n\n\n", "\n   \n\t\n", "   " } ) {
				String out = format( sample.type(), sample.classOrInterface(), sample.source() + ending, config( true ) );

				assertWithMessage( sample.name() + " with input ending " + ending.replace( "\n", "\\n" ) ).that( out ).endsWith( "\n" );
				assertWithMessage( sample.name() + " with input ending " + ending.replace( "\n", "\\n" ) ).that( out.endsWith( "\n\n" ) ).isFalse();
				assertWithMessage( sample.name() ).that( out.stripTrailing() + "\n" ).isEqualTo( out );
			}
		}
	}

	/**
	 * Verifies that formatting the already formatted output changes nothing for every flavour when the option is on.
	 * Guards against the final newline growing on each run (BL-2859).
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "with the option on, formatting is idempotent for every file type" )
	public void testIdempotent() throws IOException {
		for ( Sample sample : SAMPLES ) {
			Config	config	= config( true );
			String	once	= format( sample.type(), sample.classOrInterface(), sample.source(), config );
			String	twice	= format( sample.type(), sample.classOrInterface(), once, config );

			assertWithMessage( sample.name() ).that( twice ).isEqualTo( once );
		}
	}

	/**
	 * Verifies that the option is opt-in: with it off the output is the same as with it on minus the final newline, and a new config defaults to off.
	 * Guards against changing the output of existing users (BL-2859).
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "with the option off, the output is exactly what it was before: a final newline is never added" )
	public void testOptionOffKeepsThePreviousBehaviour() throws IOException {
		for ( Sample sample : SAMPLES ) {
			Config	off		= config( false );
			String	plain	= format( sample.type(), sample.classOrInterface(), sample.source(), off );
			String	on		= format( sample.type(), sample.classOrInterface(), sample.source(), config( true ) );

			assertWithMessage( sample.name() ).that( on ).isEqualTo( plain.stripTrailing() + "\n" );
		}
		assertThat( new Config().getInsertFinalNewline() ).isFalse();
	}

	/**
	 * Verifies that empty and whitespace-only input formats to an empty string rather than a lone newline.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "empty and whitespace-only source stays empty instead of becoming a lone newline" )
	public void testEmptyStaysEmpty() throws IOException {
		assertThat( format( BoxSourceType.BOXSCRIPT, false, "", config( true ) ) ).isEmpty();
		assertThat( format( BoxSourceType.BOXSCRIPT, false, "  \n\n  ", config( true ) ) ).isEmpty();
	}

	/**
	 * Verifies that the final newline is the configured line separator ({@code \r\n} here) and not a hard coded {@code \n}.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "the final newline uses the configured line separator" )
	public void testConfiguredLineSeparator() throws IOException {
		Config config = config( true );
		config.setNewLine( "\r\n" );

		String out = format( BoxSourceType.BOXSCRIPT, false, "x=1;\n\n\n", config );

		assertThat( out ).endsWith( "\r\n" );
		assertThat( out ).doesNotContain( "\r\n\r\n" );
		assertThat( out.endsWith( "\n\n" ) ).isFalse();
	}

	/**
	 * Verifies that the cfformat compatibility mode still ends its output with a newline when the option is off, so the option does not change that mode.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "the cfformat compatibility mode keeps adding a final newline on its own" )
	public void testCfFormatCompatibilityUnchanged() throws IOException {
		Config config = config( false );
		config.setCFFormatCompatibility( true );

		assertThat( format( BoxSourceType.CFSCRIPT, true, "component{function foo(){return 1;}}", config ) ).endsWith( "\n" );
	}

	/**
	 * Verifies that the option is read from a config file, defaults to false when absent or of the wrong type, and survives {@code clone()} and {@code toMap()}.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "the option is read from a config file, defaults to false and is kept by clone and toMap" )
	public void testConfigFile() throws IOException {
		Path on = this.tempDir.resolve( "on.json" );
		Files.writeString( on, "{ \"insertFinalNewline\": true }" );
		Path off = this.tempDir.resolve( "off.json" );
		Files.writeString( off, "{ \"insertFinalNewline\": false, \"indentSize\": 2 }" );
		Path wrongType = this.tempDir.resolve( "wrong.json" );
		Files.writeString( wrongType, "{ \"insertFinalNewline\": \"yes\" }" );
		Path absent = this.tempDir.resolve( "absent.json" );
		Files.writeString( absent, "{ \"indentSize\": 2 }" );

		assertThat( Config.loadConfig( on.toString() ).getInsertFinalNewline() ).isTrue();
		assertThat( Config.loadConfig( off.toString() ).getInsertFinalNewline() ).isFalse();
		assertThat( Config.loadConfig( wrongType.toString() ).getInsertFinalNewline() ).isFalse();
		assertThat( Config.loadConfig( absent.toString() ).getInsertFinalNewline() ).isFalse();

		Config				enabled	= Config.loadConfig( on.toString() );
		Map<String, Object>	map		= enabled.toMap();
		assertThat( map ).containsEntry( "insertFinalNewline", true );
		assertThat( enabled.clone().getInsertFinalNewline() ).isTrue();
		assertThat( new Config().toMap() ).containsEntry( "insertFinalNewline", false );
	}

	/**
	 * Verifies through the CLI, over every file type, that formatted files end with one newline and that a second format run and {@code --check} both report no change.
	 * Guards against format mode and check mode disagreeing (BL-2859).
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "the CLI with the option on: files end with one newline, and a second run and --check agree" )
	public void testCliFormatAndCheckAgree() throws IOException {
		Path configFile = this.tempDir.resolve( "config.json" );
		Files.writeString( configFile, "{ \"newLine\": \"\\n\", \"semicolons\": false, \"insertFinalNewline\": true, \"template\": { \"enabled\": true } }" );
		String[][] files = {
		    { "a.bx", "class{function foo(){return 1}}" },
		    { "b.bx", "class{function foo(){return 1}}\n\n\n\n" },
		    { "c.bxs", "x=1;y=2;" },
		    { "d.bxm", "<bx:output><p>hi</p>#x#</bx:output>\n\n" },
		    { "e.cfc", "component{function foo(){return 1;}}" },
		    { "f.cfm", "<cfoutput><p>hi</p>#x#</cfoutput>" } };
		for ( String[] file : files ) {
			Files.writeString( this.tempDir.resolve( file[ 0 ] ), file[ 1 ] );
		}

		assertThat( PrettyPrint.run( new String[] { "--source", this.tempDir.toString(), "--config", configFile.toString() }, quiet(), quiet() ) )
		    .isEqualTo( 0 );
		for ( String[] file : files ) {
			String content = Files.readString( this.tempDir.resolve( file[ 0 ] ) );
			assertWithMessage( file[ 0 ] ).that( content ).endsWith( "\n" );
			assertWithMessage( file[ 0 ] ).that( content.endsWith( "\n\n" ) ).isFalse();
			assertWithMessage( file[ 0 ] ).that( content.stripTrailing() + "\n" ).isEqualTo( content );
		}

		assertThat( PrettyPrint.run( new String[] { "--check", "--source", this.tempDir.toString(), "--config", configFile.toString() }, quiet(), quiet() ) )
		    .isEqualTo( 0 );
		// a second format changes nothing
		assertThat( PrettyPrint.run( new String[] { "--source", this.tempDir.toString(), "--config", configFile.toString() }, quiet(), quiet() ) )
		    .isEqualTo( 0 );
		assertThat( PrettyPrint.run( new String[] { "--check", "--source", this.tempDir.toString(), "--config", configFile.toString() }, quiet(), quiet() ) )
		    .isEqualTo( 0 );
	}

	/**
	 * Verifies that {@code --check} flags a file without a final newline only when the option is on, and that formatting then fixes it.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "the CLI check reports a file without a final newline when the option is on, and not when it is off" )
	public void testCliCheckRespectsTheOption() throws IOException {
		Path	file	= this.tempDir.resolve( "a.bx" );
		Path	on		= this.tempDir.resolve( "on.json" );
		Path	off		= this.tempDir.resolve( "off.json" );
		Files.writeString( on, "{ \"newLine\": \"\\n\", \"semicolons\": false, \"insertFinalNewline\": true }" );
		Files.writeString( off, "{ \"newLine\": \"\\n\", \"semicolons\": false, \"insertFinalNewline\": false }" );
		Files.writeString( file, "class{function foo(){return 1}}" );

		// formatted with the option off: a class ends right after its closing brace
		assertThat( PrettyPrint.run( new String[] { "--source", file.toString(), "--config", off.toString() }, quiet(), quiet() ) ).isEqualTo( 0 );
		assertThat( Files.readString( file ) ).endsWith( "}" );
		assertThat( PrettyPrint.run( new String[] { "--check", "--source", file.toString(), "--config", off.toString() }, quiet(), quiet() ) ).isEqualTo( 0 );

		// the same file does not pass once the option is on
		assertThat( PrettyPrint.run( new String[] { "--check", "--source", file.toString(), "--config", on.toString() }, quiet(), quiet() ) ).isEqualTo( 1 );
		assertThat( PrettyPrint.run( new String[] { "--source", file.toString(), "--config", on.toString() }, quiet(), quiet() ) ).isEqualTo( 0 );
		assertThat( Files.readString( file ) ).endsWith( "}\n" );
		assertThat( PrettyPrint.run( new String[] { "--check", "--source", file.toString(), "--config", on.toString() }, quiet(), quiet() ) ).isEqualTo( 0 );
	}

	/**
	 * Creates a stream that discards everything written to it, for CLI runs whose output the test does not inspect.
	 *
	 * @return a print stream backed by a null output stream
	 */
	private java.io.PrintStream quiet() {
		return new java.io.PrintStream( java.io.OutputStream.nullOutputStream() );
	}
}
