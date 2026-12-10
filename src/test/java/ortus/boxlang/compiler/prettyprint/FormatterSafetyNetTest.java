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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ortus.boxlang.runtime.BoxRuntime;

/**
 * The safety net: every comment fixture goes through the real command line (<code>--check</code>, which formats in memory and verifies the output
 * against the original: it must parse and have the same AST) and no file may fail. A formatter bug that corrupts code is reported by the CLI as a
 * failed file, so this test fails for any new kind of corruption in any of the fixtures, with the default config and with semicolons off.
 */
@DisplayName( "Formatter safety net: no fixture fails the CLI's own verification" )
public class FormatterSafetyNetTest {

	/**
	 * Directory holding the comment position fixtures that are copied into a temporary directory and checked.
	 */
	private static final Path	FIXTURES	= Paths.get( "src/test/resources/prettyprint/comment_positions" );

	/**
	 * Temporary directory that holds the copied fixtures and the config file for one run.
	 */
	@TempDir
	Path						tempDir;

	/**
	 * Starts the BoxLang runtime, which the command line needs to load the formatter.
	 */
	@BeforeAll
	public static void setUp() {
		BoxRuntime.getInstance( true );
	}

	/**
	 * Runs the command line {@code --check} over a copy of every comment fixture and asserts that no file fails the formatter's own verification:
	 * the output of each file must parse and have the same AST as the source. The check runs with the default config and with semicolons off (BL-2859).
	 *
	 * @param configName {@code default config} or {@code semicolons off}, the config file written for the run
	 *
	 * @throws IOException if the fixtures or the config file cannot be read or written
	 */
	@ParameterizedTest( name = "{0}" )
	@ValueSource( strings = { "default config", "semicolons off" } )
	public void noFixtureFailsVerification( String configName ) throws IOException {
		Path sources = this.tempDir.resolve( "sources" );
		Files.createDirectories( sources );
		int copied = 0;
		try ( Stream<Path> files = Files.list( FIXTURES ) ) {
			for ( Path file : files.toList() ) {
				Files.copy( file, sources.resolve( file.getFileName() ), StandardCopyOption.REPLACE_EXISTING );
				copied++;
			}
		}
		assertThat( copied ).isAtLeast( 400 );

		Path config = this.tempDir.resolve( "config.json" );
		Files.writeString( config, configName.equals( "default config" ) ? "{ \"newLine\": \"\\n\" }" : "{ \"newLine\": \"\\n\", \"semicolons\": false }" );

		ByteArrayOutputStream	out	= new ByteArrayOutputStream();
		ByteArrayOutputStream	err	= new ByteArrayOutputStream();
		PrettyPrint.run( new String[] { "--check", "--source", sources.toString(), "--config", config.toString() }, new PrintStream( out ),
		    new PrintStream( err ) );
		String	stdout	= out.toString( StandardCharsets.UTF_8 );
		String	stderr	= err.toString( StandardCharsets.UTF_8 );

		assertWithMessage( "a fixture failed verification:\n" + stderr ).that( stderr ).doesNotContain( "formatter produced" );
		assertWithMessage( "a fixture failed verification:\n" + stderr ).that( stderr ).doesNotContain( "changed the meaning" );
		assertThat( stdout ).contains( "Checked " + copied + " file(s)" );
		assertWithMessage( "files failed:\n" + stderr + stdout ).that( stdout ).contains( " 0 failed" );
	}
}
