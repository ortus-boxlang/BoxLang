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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ortus.boxlang.runtime.BoxRuntime;

/**
 * Behaviour of the formatter command line: argument handling, one bad file never stopping the run, syntax errors never being rewritten, safe
 * writes and the exit code.
 */
@DisplayName( "Formatter CLI tests" )
public class PrettyPrintCliTest {

	/**
	 * A class on one line without spaces, so the formatter always changes it.
	 */
	private static final String	UNFORMATTED_CLASS	= "class{function foo(){return 1}}";
	/**
	 * A class with a syntax error in the middle: formatting its partial AST would produce different code, so the CLI must never write it.
	 */
	private static final String	BROKEN_CLASS		= "class {\n\tfunction f() {\n\t\tvar x = 1\n\t\tif ( x == ) {\n\t\t\tfoo(\n\t}\n\n\tfunction g() {\n\t\treturn 2\n\t}\n}\n";

	/**
	 * Scratch folder JUnit creates per test and deletes afterwards; holds every source, target and config file of the test.
	 */
	@TempDir
	Path						tempDir;

	/**
	 * Boots the BoxLang runtime once, which the parser and formatter need before they can run.
	 */
	@BeforeAll
	public static void setUp() {
		BoxRuntime.getInstance( true );
	}

	/**
	 * The result of one CLI run.
	 *
	 * @param exitCode the exit code {@code PrettyPrint.run} returned
	 * @param out      everything the run printed to its standard output
	 * @param err      everything the run printed to its standard error
	 */
	private record CliResult( int exitCode, String out, String err ) {
	}

	/**
	 * Runs the formatter CLI in process and captures its exit code and both output streams.
	 *
	 * @param args the command line arguments, as they would follow {@code boxlang format}
	 *
	 * @return the exit code and the captured output
	 */
	private CliResult cli( String... args ) {
		ByteArrayOutputStream	stdout	= new ByteArrayOutputStream();
		ByteArrayOutputStream	stderr	= new ByteArrayOutputStream();
		int						code	= PrettyPrint.run( args, new PrintStream( stdout ), new PrintStream( stderr ) );
		return new CliResult( code, stdout.toString( StandardCharsets.UTF_8 ), stderr.toString( StandardCharsets.UTF_8 ) );
	}

	/**
	 * Writes, once per test, a config file that does not depend on the machine: unix newlines, no semicolons, templates on.
	 *
	 * @return the path of the config file
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	private Path config() throws IOException {
		Path configFile = this.tempDir.resolve( "test-config.json" );
		if ( !Files.exists( configFile ) ) {
			Files.writeString( configFile, "{ \"newLine\": \"\\n\", \"semicolons\": false, \"template\": { \"enabled\": true } }" );
		}
		return configFile;
	}

	/**
	 * Writes a UTF-8 file below the temp folder, creating missing parent folders.
	 *
	 * @param relativePath the path of the file relative to the temp folder
	 * @param content      the text to write
	 *
	 * @return the path of the written file
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	private Path write( String relativePath, String content ) throws IOException {
		Path file = this.tempDir.resolve( relativePath );
		Files.createDirectories( file.getParent() );
		Files.writeString( file, content, StandardCharsets.UTF_8 );
		return file;
	}

	/**
	 * Reads a file as UTF-8 text.
	 *
	 * @param file the file to read
	 *
	 * @return the content of the file
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	private String read( Path file ) throws IOException {
		return Files.readString( file, StandardCharsets.UTF_8 );
	}

	/**
	 * Formats the source with the CLI, so a file with the returned content is already formatted for the test config.
	 *
	 * @param source the code to format, written to a scratch {@code .bx} file
	 *
	 * @return the text the formatter prints for the source
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	private String formatted( String source ) throws IOException {
		Path	scratch	= this.tempDir.resolve( "scratch-" + System.nanoTime() );
		Path	file	= scratch.resolve( "scratch.bx" );
		Files.createDirectories( scratch );
		Files.writeString( file, source );
		assertThat( cli( "--source", file.toString(), "--config", config().toString() ).exitCode() ).isEqualTo( 0 );
		return read( file );
	}

	// ---- syntax errors are never written -------------------------------------------------------------------------------------------

	/**
	 * Verifies that a file with syntax errors is left byte for byte unchanged, reported on stderr, counted as failed and that the other files are still formatted.
	 * Guards against writing the output of a partial AST (BL-2859).
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "a file with syntax errors is left byte for byte unchanged and the other files are still formatted" )
	public void testBrokenFileIsNeverWritten() throws IOException {
		Path		broken	= write( "src/broken.bx", BROKEN_CLASS );
		Path		ok		= write( "src/ok.bx", UNFORMATTED_CLASS );

		CliResult	result	= cli( "--source", this.tempDir.resolve( "src" ).toString(), "--config", config().toString() );

		assertThat( read( broken ) ).isEqualTo( BROKEN_CLASS );
		assertThat( read( ok ) ).isNotEqualTo( UNFORMATTED_CLASS );
		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( result.err() ).contains( broken.toString() );
		assertThat( result.err() ).contains( "syntax error" );
		assertThat( result.err() ).doesNotContain( ok.toString() );
		assertThat( result.out() ).contains( "1 formatted" );
		assertThat( result.out() ).contains( "1 failed" );
	}

	/**
	 * Verifies that the syntax error report names the line of the problem, so the user can find it.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "the syntax error report names the line of the problem" )
	public void testSyntaxErrorReportHasLineNumber() throws IOException {
		Path		broken	= write( "broken.bx", BROKEN_CLASS );

		CliResult	result	= cli( "--source", broken.toString(), "--config", config().toString() );

		assertThat( result.err() ).containsMatch( "Line: \\d+" );
	}

	/**
	 * Verifies that {@code --check} reports a file with syntax errors as a failure and not as a file that merely needs formatting, and does not touch it.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "check mode reports a file with syntax errors as a failure, not as a file that needs formatting" )
	public void testBrokenFileInCheckMode() throws IOException {
		Path		broken	= write( "broken.bx", BROKEN_CLASS );

		CliResult	result	= cli( "--check", "--source", broken.toString(), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( result.out() ).doesNotContain( "File needs formatting" );
		assertThat( result.err() ).contains( "syntax error" );
		assertThat( result.out() ).contains( "1 failed" );
		assertThat( read( broken ) ).isEqualTo( BROKEN_CLASS );
	}

	/**
	 * Verifies that printing to stdout with {@code --overwrite false} prints no code for a file with syntax errors.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "printing to stdout never prints code for a file with syntax errors" )
	public void testBrokenFileInStdoutMode() throws IOException {
		Path		broken	= write( "broken.bx", BROKEN_CLASS );

		CliResult	result	= cli( "--overwrite", "false", "--source", broken.toString(), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( result.out() ).doesNotContain( "===" );
		assertThat( result.out() ).doesNotContain( "function" );
		assertThat( result.err() ).contains( "syntax error" );
	}

	/**
	 * Verifies that a broken file given with {@code --target} creates no output file.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "a broken file given with --target does not create an output file" )
	public void testBrokenFileWithTarget() throws IOException {
		Path	broken	= write( "broken.bx", BROKEN_CLASS );
		Path	target	= this.tempDir.resolve( "out" );
		Files.createDirectories( target );

		CliResult result = cli( "--source", broken.toString(), "--target", target.toString(), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( target.toFile().list() ).isEmpty();
	}

	// ---- one failing file does not stop the run ------------------------------------------------------------------------------------

	/**
	 * Verifies that every file is processed when several of them fail, including files in sub folders, and that the summary counts them.
	 * Guards against one bad file stopping the run (BL-2859).
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "every file is processed even when several of them fail" )
	public void testFailuresDoNotAbortTheRun() throws IOException {
		write( "src/a_broken.bx", BROKEN_CLASS );
		write( "src/b_broken.bx", BROKEN_CLASS );
		Path		okOne	= write( "src/c_ok.bx", UNFORMATTED_CLASS );
		Path		okTwo	= write( "src/sub/d_ok.bx", UNFORMATTED_CLASS );

		CliResult	result	= cli( "--source", this.tempDir.resolve( "src" ).toString(), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( read( okOne ) ).isNotEqualTo( UNFORMATTED_CLASS );
		assertThat( read( okTwo ) ).isNotEqualTo( UNFORMATTED_CLASS );
		assertThat( result.out() ).contains( "Processed 4 file(s): 2 formatted, 0 unchanged, 2 failed" );
	}

	/**
	 * Verifies that the summary line counts formatted, unchanged and failed files separately.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "the summary counts formatted, unchanged and failed files" )
	public void testSummaryCounts() throws IOException {
		write( "src/needs.bx", UNFORMATTED_CLASS );
		write( "src/done.bx", formatted( UNFORMATTED_CLASS ) );
		write( "src/broken.bx", BROKEN_CLASS );

		CliResult result = cli( "--source", this.tempDir.resolve( "src" ).toString(), "--config", config().toString() );

		assertThat( result.out() ).contains( "Processed 3 file(s): 1 formatted, 1 unchanged, 1 failed" );
		assertThat( result.exitCode() ).isEqualTo( 1 );
	}

	/**
	 * Verifies that an already formatted file is reported as unchanged and is not rewritten: its modification time stays the same.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "only files that changed are reported as formatted, and an already formatted file is not rewritten" )
	public void testUnchangedFileIsNotRewritten() throws IOException {
		String	content	= formatted( UNFORMATTED_CLASS );
		Path	file	= write( "done.bx", content );
		Files.setLastModifiedTime( file, java.nio.file.attribute.FileTime.fromMillis( 1_000_000_000L ) );

		CliResult result = cli( "--source", file.toString(), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 0 );
		assertThat( result.out() ).doesNotContain( "Formatted file:" );
		assertThat( result.out() ).contains( "1 unchanged" );
		assertThat( Files.getLastModifiedTime( file ).toMillis() ).isEqualTo( 1_000_000_000L );
		assertThat( read( file ) ).isEqualTo( content );
	}

	/**
	 * Verifies that a successful run exits 0, announces the formatted file on stdout and writes nothing to stderr.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "a successful run exits 0 and writes nothing to stderr" )
	public void testSuccessfulRunIsQuiet() throws IOException {
		Path		file	= write( "ok.bx", UNFORMATTED_CLASS );

		CliResult	result	= cli( "--source", file.toString(), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 0 );
		assertThat( result.err() ).isEmpty();
		assertThat( result.out() ).contains( "Formatted file: " + file );
	}

	// ---- option handling -----------------------------------------------------------------------------------------------------------

	/**
	 * Verifies that the {@code --overwrite=false} form prints the formatted code to stdout and leaves the file unchanged.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "--overwrite=false (equals form) prints and does not modify the file" )
	public void testOverwriteEqualsFalse() throws IOException {
		Path		file	= write( "ok.bx", UNFORMATTED_CLASS );

		CliResult	result	= cli( "--overwrite=false", "--source", file.toString(), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 0 );
		assertThat( read( file ) ).isEqualTo( UNFORMATTED_CLASS );
		assertThat( result.out() ).contains( "=== " + file + " ===" );
		assertThat( result.out() ).contains( "function foo()" );
	}

	/**
	 * Verifies that {@code --overwrite} accepts only {@code true} or {@code false}, and that a bad value touches no file.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "--overwrite only accepts true or false" )
	public void testOverwriteRejectsOtherValues() throws IOException {
		Path		file	= write( "ok.bx", UNFORMATTED_CLASS );

		CliResult	result	= cli( "--overwrite=nope", "--source", file.toString() );

		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( result.err() ).contains( "--overwrite must be true or false" );
		assertThat( read( file ) ).isEqualTo( UNFORMATTED_CLASS );
	}

	/**
	 * Verifies that an unknown option is an error that points to {@code --help} and that no file is touched.
	 * Guards against typos being silently ignored (BL-2859).
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "an unknown option is an error and no file is touched" )
	public void testUnknownOptionIsRejected() throws IOException {
		Path		file	= write( "ok.bx", UNFORMATTED_CLASS );

		CliResult	result	= cli( "--bogus", "--source", file.toString(), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( result.err() ).contains( "unknown option [--bogus]" );
		assertThat( result.err() ).contains( "--help" );
		assertThat( read( file ) ).isEqualTo( UNFORMATTED_CLASS );
	}

	/**
	 * Verifies that a misspelled option is rejected even when it is the last argument, so {@code --overwite=false} cannot cause an overwrite.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "a misspelled option is not silently ignored, even when it comes last" )
	public void testMisspelledOptionIsRejected() throws IOException {
		Path		file	= write( "ok.bx", UNFORMATTED_CLASS );

		CliResult	result	= cli( "--source", file.toString(), "--config", config().toString(), "--overwite=false" );

		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( result.err() ).contains( "unknown option [--overwite]" );
		assertThat( read( file ) ).isEqualTo( UNFORMATTED_CLASS );
	}

	/**
	 * Verifies that every value option reports {@code requires a value} when its value is missing, including when the next argument is another option.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "an option without its value is an error" )
	public void testOptionWithoutValueIsRejected() throws IOException {
		Path file = write( "ok.bx", UNFORMATTED_CLASS );

		for ( String[] args : List.of(
		    new String[] { "--source", file.toString(), "--config" },
		    new String[] { "--source", file.toString(), "--overwrite" },
		    new String[] { "--source", file.toString(), "--target" },
		    new String[] { "--source", file.toString(), "--excludes" },
		    new String[] { "--source" },
		    new String[] { "--source", "--check" } ) ) {
			CliResult result = cli( args );
			assertThat( result.exitCode() ).isEqualTo( 1 );
			assertThat( result.err() ).contains( "requires a value" );
		}
		assertThat( read( file ) ).isEqualTo( UNFORMATTED_CLASS );
	}

	/**
	 * Verifies that a bare path argument is an error that points to {@code --source}.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "a positional argument is an error that points to --source" )
	public void testPositionalArgumentIsRejected() throws IOException {
		Path		file	= write( "ok.bx", UNFORMATTED_CLASS );

		CliResult	result	= cli( file.toString() );

		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( result.err() ).contains( "--source" );
		assertThat( read( file ) ).isEqualTo( UNFORMATTED_CLASS );
	}

	/**
	 * Verifies that {@code --source}, {@code --excludes}, {@code --config} and {@code --target} all accept the {@code --name=value} form.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "every value option accepts the --name=value form" )
	public void testEqualsFormForEveryValueOption() throws IOException {
		write( "src/keep.bx", UNFORMATTED_CLASS );
		write( "src/skip/skipped.bx", UNFORMATTED_CLASS );
		Path target = this.tempDir.resolve( "out" );
		Files.createDirectories( target );

		CliResult result = cli(
		    "--source=" + this.tempDir.resolve( "src" ),
		    "--excludes=" + this.tempDir.resolve( "src/skip" ),
		    "--config=" + config(),
		    "--target=" + target );

		assertThat( result.exitCode() ).isEqualTo( 0 );
		assertThat( target.resolve( "keep.bx" ).toFile().exists() ).isTrue();
		assertThat( target.resolve( "skipped.bx" ).toFile().exists() ).isFalse();
		assertThat( read( this.tempDir.resolve( "src/keep.bx" ) ) ).isEqualTo( UNFORMATTED_CLASS );
	}

	/**
	 * Verifies that {@code -c} accepts both {@code -c value} and {@code -c=value} and that the config is applied.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "-c accepts both '-c value' and '-c=value'" )
	public void testShortConfigOption() throws IOException {
		Path	file	= write( "ok.bx", UNFORMATTED_CLASS );
		Path	other	= this.tempDir.resolve( "other.json" );
		Files.writeString( other, "{ \"newLine\": \"\\n\", \"indentSize\": 2, \"tabIndent\": false }" );

		CliResult result = cli( "--overwrite", "false", "--source", file.toString(), "-c", other.toString() );
		assertThat( result.exitCode() ).isEqualTo( 0 );
		assertThat( result.out() ).contains( "\n  function foo()" );

		result = cli( "--overwrite", "false", "--source", file.toString(), "-c=" + other );
		assertThat( result.exitCode() ).isEqualTo( 0 );
		assertThat( result.out() ).contains( "\n  function foo()" );
	}

	/**
	 * Verifies that option names are case insensitive, that boolean flags accept {@code true} or {@code false} and that other values are rejected.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "option names are case insensitive and boolean flags accept true or false" )
	public void testCaseInsensitiveOptionsAndBooleanFlagValues() throws IOException {
		Path		file	= write( "ok.bx", UNFORMATTED_CLASS );

		CliResult	result	= cli( "--SOURCE", file.toString(), "--Config", config().toString(), "--Check" );
		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( result.out() ).contains( "File needs formatting" );
		assertThat( read( file ) ).isEqualTo( UNFORMATTED_CLASS );

		result = cli( "--source", file.toString(), "--config", config().toString(), "--check=false" );
		assertThat( result.exitCode() ).isEqualTo( 0 );
		assertThat( read( file ) ).isNotEqualTo( UNFORMATTED_CLASS );

		result = cli( "--source", file.toString(), "--check=maybe" );
		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( result.err() ).contains( "accepts true or false" );
	}

	/**
	 * Verifies that {@code --no-verify} is accepted and files are still formatted.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "--no-verify is accepted and files are still formatted" )
	public void testNoVerifyIsAccepted() throws IOException {
		Path		file	= write( "ok.bx", UNFORMATTED_CLASS );

		CliResult	result	= cli( "--no-verify", "--source", file.toString(), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 0 );
		assertThat( read( file ) ).isNotEqualTo( UNFORMATTED_CLASS );
	}

	/**
	 * Verifies that {@code --help} and {@code -h} exit 0 and that the help text documents {@code --no-verify} and the {@code --name=value} form.
	 */
	@Test
	@DisplayName( "--help still works and exits 0" )
	public void testHelp() {
		CliResult result = cli( "--help" );

		assertThat( result.exitCode() ).isEqualTo( 0 );
		assertThat( result.out() ).contains( "--no-verify" );
		assertThat( result.out() ).contains( "--name=value" );
		assertThat( cli( "-h" ).exitCode() ).isEqualTo( 0 );
	}

	/**
	 * Verifies that a source path that does not exist is an error and that nothing is formatted, not even the existing file next to it.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "a source path that does not exist is an error and nothing is formatted" )
	public void testMissingSourceIsRejected() throws IOException {
		Path		file	= write( "ok.bx", UNFORMATTED_CLASS );

		CliResult	result	= cli( "--source", file + "," + this.tempDir.resolve( "nope" ), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( result.err() ).contains( "source path does not exist" );
		assertThat( read( file ) ).isEqualTo( UNFORMATTED_CLASS );
	}

	/**
	 * Verifies that a folder without source files prints {@code No files to format} and exits 0.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "a folder without source files says so and exits 0" )
	public void testNoFilesMessage() throws IOException {
		Files.createDirectories( this.tempDir.resolve( "empty" ) );

		CliResult result = cli( "--source", this.tempDir.resolve( "empty" ).toString(), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 0 );
		assertThat( result.out() ).contains( "No files to format" );
	}

	/**
	 * Verifies that a file listed twice in {@code --source} is formatted only once.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "a file listed twice is formatted once" )
	public void testDuplicateSourcesAreProcessedOnce() throws IOException {
		Path		file	= write( "ok.bx", UNFORMATTED_CLASS );

		CliResult	result	= cli( "--source", file + "," + file, "--config", config().toString() );

		assertThat( result.out() ).contains( "Processed 1 file(s): 1 formatted" );
	}

	/**
	 * Verifies that a file that is not valid UTF-8 is reported as a failure, left byte for byte unchanged, and does not stop the run.
	 * Guards against the CLI crashing or corrupting such a file (BL-2859).
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "a file that cannot be read reports an error, is left unchanged and the run continues" )
	public void testUnreadableFileIsAFailureNotACrash() throws IOException {
		// 0xE9 on its own is not valid UTF-8
		Path	unreadable	= this.tempDir.resolve( "latin1.bxs" );
		byte[]	bytes		= { 'x', ' ', '=', ' ', '"', ( byte ) 0xE9, '"' };
		Files.write( unreadable, bytes );
		Path		ok		= write( "ok.bx", UNFORMATTED_CLASS );

		CliResult	result	= cli( "--source", unreadable + "," + ok, "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( result.err() ).contains( unreadable.toString() );
		assertThat( Files.readAllBytes( unreadable ) ).isEqualTo( bytes );
		assertThat( read( ok ) ).isNotEqualTo( UNFORMATTED_CLASS );
	}

	// ---- check mode ----------------------------------------------------------------------------------------------------------------

	/**
	 * Verifies that {@code --check} exits 0 when every file is formatted and reports the counts.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "check mode exits 0 when every file is formatted and does not modify anything" )
	public void testCheckModePassing() throws IOException {
		Path		file	= write( "done.bx", formatted( UNFORMATTED_CLASS ) );

		CliResult	result	= cli( "--check", "--source", file.toString(), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 0 );
		assertThat( result.out() ).contains( "Checked 1 file(s): 0 need formatting, 1 already formatted, 0 failed" );
	}

	/**
	 * Verifies that {@code --check} exits 1, names each file that needs formatting and modifies none of them.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "check mode exits 1 and names each file that needs formatting, without modifying them" )
	public void testCheckModeFailing() throws IOException {
		Path		needs		= write( "src/needs.bx", UNFORMATTED_CLASS );
		Path		done		= write( "src/done.bx", formatted( UNFORMATTED_CLASS ) );
		String		doneContent	= read( done );

		CliResult	result		= cli( "--check", "--source", this.tempDir.resolve( "src" ).toString(), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 1 );
		assertThat( result.out() ).contains( "File needs formatting: " + needs );
		assertThat( result.out() ).doesNotContain( "File needs formatting: " + done );
		assertThat( result.out() ).contains( "1 need formatting, 1 already formatted, 0 failed" );
		assertThat( read( needs ) ).isEqualTo( UNFORMATTED_CLASS );
		assertThat( read( done ) ).isEqualTo( doneContent );
	}

	/**
	 * Verifies that check mode agrees with format mode: a file fails the check, passes it after the format run, and still passes on the next check.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "check mode agrees with format mode: a file the formatter just wrote passes the check" )
	public void testCheckPassesAfterFormat() throws IOException {
		Path file = write( "ok.bx", UNFORMATTED_CLASS );

		assertThat( cli( "--check", "--source", file.toString(), "--config", config().toString() ).exitCode() ).isEqualTo( 1 );
		assertThat( cli( "--source", file.toString(), "--config", config().toString() ).exitCode() ).isEqualTo( 0 );
		assertThat( cli( "--check", "--source", file.toString(), "--config", config().toString() ).exitCode() ).isEqualTo( 0 );
	}

	// ---- writing -------------------------------------------------------------------------------------------------------------------

	/**
	 * Verifies that writing files leaves no temporary files behind, also when another file in the run failed.
	 * Guards against the atomic write leaking its temp file (BL-2859).
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "writing a file leaves no temporary files behind" )
	public void testNoTemporaryFilesRemain() throws IOException {
		write( "src/one.bx", UNFORMATTED_CLASS );
		write( "src/sub/two.bx", UNFORMATTED_CLASS );
		write( "src/broken.bx", BROKEN_CLASS );

		cli( "--source", this.tempDir.resolve( "src" ).toString(), "--config", config().toString() );

		try ( Stream<Path> files = Files.walk( this.tempDir.resolve( "src" ) ) ) {
			List<String> names = files.filter( Files::isRegularFile ).map( p -> p.getFileName().toString() ).sorted().toList();
			assertThat( names ).containsExactly( "broken.bx", "one.bx", "two.bx" );
		}
	}

	/**
	 * Verifies that rewriting a file keeps its POSIX permissions. Skipped on file systems without POSIX attributes.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "writing a file keeps its permissions" )
	public void testPermissionsAreKept() throws IOException {
		assumeTrue( Files.getFileStore( this.tempDir ).supportsFileAttributeView( "posix" ) );
		Path file = write( "script.bx", UNFORMATTED_CLASS );
		Files.setPosixFilePermissions( file, PosixFilePermissions.fromString( "rwxr-x---" ) );

		cli( "--source", file.toString(), "--config", config().toString() );

		assertThat( PosixFilePermissions.toString( Files.getPosixFilePermissions( file ) ) ).isEqualTo( "rwxr-x---" );
		assertThat( read( file ) ).isNotEqualTo( UNFORMATTED_CLASS );
	}

	/**
	 * Verifies that writing through a symbolic link updates the real file and keeps the link. Skipped where links cannot be created.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "writing through a symbolic link updates the real file and keeps the link" )
	public void testSymlinkIsKept() throws IOException {
		Path	real	= write( "real/real.bx", UNFORMATTED_CLASS );
		Path	link	= this.tempDir.resolve( "link.bx" );
		try {
			Files.createSymbolicLink( link, real );
		} catch ( UnsupportedOperationException | IOException e ) {
			assumeTrue( false, "symbolic links are not available" );
		}

		cli( "--source", link.toString(), "--config", config().toString() );

		assertThat( Files.isSymbolicLink( link ) ).isTrue();
		assertThat( read( real ) ).isNotEqualTo( UNFORMATTED_CLASS );
		assertThat( read( link ) ).isEqualTo( read( real ) );
	}

	/**
	 * Verifies that {@code --target} receives the formatted file and the source stays as it was.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "--target gets the formatted file and the source stays as it was" )
	public void testTargetDirectory() throws IOException {
		Path	source	= write( "src/ok.bx", UNFORMATTED_CLASS );
		Path	target	= this.tempDir.resolve( "out" );
		Files.createDirectories( target );

		CliResult result = cli( "--source", source.toString(), "--target", target.toString(), "--config", config().toString() );

		assertThat( result.exitCode() ).isEqualTo( 0 );
		assertThat( read( source ) ).isEqualTo( UNFORMATTED_CLASS );
		assertThat( read( target.resolve( "ok.bx" ) ) ).contains( "function foo()" );
	}

	/**
	 * Verifies that {@code .bx}, {@code .bxs}, {@code .bxm} and {@code .cfc} files are formatted in one run without errors.
	 *
	 * @throws IOException if a temporary file cannot be written or read.
	 */
	@Test
	@DisplayName( "formatting a mix of file types works in one run" )
	public void testMixedFileTypes() throws IOException {
		Path		bx		= write( "src/a.bx", UNFORMATTED_CLASS );
		Path		bxs		= write( "src/b.bxs", "x=1;y=2;" );
		Path		bxm		= write( "src/c.bxm", "<bx:output><p>hi</p>#x#</bx:output>" );
		Path		cfc		= write( "src/d.cfc", "component{function foo(){return 1;}}" );

		CliResult	result	= cli( "--source", this.tempDir.resolve( "src" ).toString(), "--config", config().toString() );

		assertThat( result.err() ).isEmpty();
		assertThat( result.exitCode() ).isEqualTo( 0 );
		assertThat( result.out() ).contains( "Processed 4 file(s)" );
		assertThat( read( bxs ) ).isEqualTo( "x = 1\ny = 2\n" );
		assertThat( read( bx ) ).contains( "function foo()" );
		assertThat( read( bxm ) ).contains( "<p>hi</p>" );
		assertThat( read( cfc ) ).contains( "function foo()" );
	}
}
