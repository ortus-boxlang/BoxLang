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

	@TempDir
	Path tempDir;

	@BeforeAll
	public static void setUp() {
		BoxRuntime.getInstance( true );
	}

	private Config config( boolean insertFinalNewline ) {
		Config config = new Config().setInsertFinalNewline( insertFinalNewline );
		config.setNewLine( "\n" );
		config.getTemplate().setEnabled( true );
		return config;
	}

	private String format( BoxSourceType type, boolean classOrInterface, String source, Config config ) throws IOException {
		return PrettyPrint.prettyPrint( new Parser().parse( source, type, classOrInterface, false ).getRoot(), config );
	}

	/** One sample per language flavour: [type, class or interface, source without any trailing newline] */
	private record Sample( String name, BoxSourceType type, boolean classOrInterface, String source ) {
	}

	private static final Sample[] SAMPLES = {
	    new Sample( "bx class", BoxSourceType.BOXSCRIPT, true, "class{function foo(){return 1}}" ),
	    new Sample( "bxs script", BoxSourceType.BOXSCRIPT, false, "x=1;y=foo( 2 );" ),
	    new Sample( "bxm template", BoxSourceType.BOXTEMPLATE, false, "<bx:output><p>hi</p>#x#</bx:output>" ),
	    new Sample( "cfc component", BoxSourceType.CFSCRIPT, true, "component{function foo(){return 1;}}" ),
	    new Sample( "cfm template", BoxSourceType.CFTEMPLATE, false, "<cfoutput><p>hi</p>#x#</cfoutput>" ),
	};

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

	@Test
	@DisplayName( "empty and whitespace-only source stays empty instead of becoming a lone newline" )
	public void testEmptyStaysEmpty() throws IOException {
		assertThat( format( BoxSourceType.BOXSCRIPT, false, "", config( true ) ) ).isEmpty();
		assertThat( format( BoxSourceType.BOXSCRIPT, false, "  \n\n  ", config( true ) ) ).isEmpty();
	}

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

	@Test
	@DisplayName( "the cfformat compatibility mode keeps adding a final newline on its own" )
	public void testCfFormatCompatibilityUnchanged() throws IOException {
		Config config = config( false );
		config.setCFFormatCompatibility( true );

		assertThat( format( BoxSourceType.CFSCRIPT, true, "component{function foo(){return 1;}}", config ) ).endsWith( "\n" );
	}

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

	private java.io.PrintStream quiet() {
		return new java.io.PrintStream( java.io.OutputStream.nullOutputStream() );
	}
}
