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
package ortus.boxlang.runtime.net.ssl;

import static com.google.common.truth.Truth.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests the record of hosts whose certificates have already been imported, which is what makes
 * {@code importCertsFromHosts} a one-time action rather than something repeated on every start.
 */
public class ImportedHostsTest {

	/**
	 * Verifies that the marker file name is the documented one, so the state is where an operator would
	 * look for it in the runtime security directory.
	 */
	@Test
	@DisplayName( "The marker uses the documented file name" )
	public void testDefaultFileName( @TempDir Path tempDir ) {
		Path marker = tempDir.resolve( ImportedHosts.DEFAULT_FILE_NAME );

		assertThat( new ImportedHosts( marker ).getFile() ).isEqualTo( marker );
		assertThat( ImportedHosts.DEFAULT_FILE_NAME ).isEqualTo( "imported-hosts.txt" );
	}

	/**
	 * Verifies that a marker which does not exist reports nothing imported, so the first run does the
	 * import.
	 */
	@Test
	@DisplayName( "A missing marker reports nothing imported" )
	public void testNothingImportedYet( @TempDir Path tempDir ) {
		ImportedHosts tracker = new ImportedHosts( tempDir.resolve( ImportedHosts.DEFAULT_FILE_NAME ) );

		assertThat( Files.notExists( tracker.getFile() ) ).isTrue();
		assertThat( tracker.load() ).isEmpty();
	}

	/**
	 * Verifies a save then load round trip, and that the recorded hosts survive a new tracker instance
	 * over the same file, which is what carries the one-time state across a restart.
	 */
	@Test
	@DisplayName( "Recorded hosts survive a new tracker instance" )
	public void testRoundTrip( @TempDir Path tempDir ) {
		Path		marker	= tempDir.resolve( ImportedHosts.DEFAULT_FILE_NAME );
		Set<String>	hosts	= Set.of( "internal.corp", "other.corp:8443" );

		new ImportedHosts( marker ).save( hosts );

		assertThat( new ImportedHosts( marker ).load() ).containsExactlyElementsIn( hosts );
	}

	/**
	 * Verifies that blank lines and surrounding whitespace are tolerated, so a hand-edited marker does
	 * not cause a host to be treated as unimported.
	 */
	@Test
	@DisplayName( "Blank lines and whitespace are ignored" )
	public void testTolerantParsing( @TempDir Path tempDir ) throws Exception {
		Path marker = tempDir.resolve( ImportedHosts.DEFAULT_FILE_NAME );

		Files.write( marker, java.util.List.of( "", "  ", "internal.corp", "  other.corp  ", "" ) );

		assertThat( new ImportedHosts( marker ).load() ).containsExactly( "internal.corp", "other.corp" );
	}

	/**
	 * Verifies that a missing parent directory is created, so recording cannot fail on a first run in a
	 * fresh runtime home.
	 */
	@Test
	@DisplayName( "The marker directory is created when missing" )
	public void testCreatesDirectory( @TempDir Path tempDir ) {
		Path marker = tempDir.resolve( "security" ).resolve( ImportedHosts.DEFAULT_FILE_NAME );

		new ImportedHosts( marker ).save( Set.of( "internal.corp" ) );

		assertThat( new ImportedHosts( marker ).load() ).containsExactly( "internal.corp" );
	}

	/**
	 * Verifies that saving an empty set records nothing rather than failing, which is the state when
	 * every configured import failed and none should be remembered.
	 */
	@Test
	@DisplayName( "Saving an empty set records nothing" )
	public void testSaveEmpty( @TempDir Path tempDir ) {
		ImportedHosts tracker = new ImportedHosts( tempDir.resolve( ImportedHosts.DEFAULT_FILE_NAME ) );

		tracker.save( Set.of() );

		assertThat( tracker.load() ).isEmpty();
	}

	/**
	 * Verifies that the recorded list is one host per line, so the file is readable and hand-editable.
	 */
	@Test
	@DisplayName( "The file holds one host per line" )
	public void testFileFormat( @TempDir Path tempDir ) throws Exception {
		Path		marker	= tempDir.resolve( ImportedHosts.DEFAULT_FILE_NAME );
		Set<String>	hosts	= java.util.LinkedHashSet.newLinkedHashSet( 2 );
		hosts.add( "internal.corp" );
		hosts.add( "other.corp" );

		new ImportedHosts( marker ).save( hosts );

		assertThat( Files.readAllLines( marker ) ).containsExactly( "internal.corp", "other.corp" ).inOrder();
	}

	/**
	 * Verifies that a byte order mark at the start of the record is ignored. An editor writing UTF-8 with a
	 * BOM would otherwise leave the first host unmatched, so it would be imported again on every start.
	 */
	@Test
	@DisplayName( "A byte order mark at the start of the record is ignored" )
	public void testByteOrderMarkIgnored( @TempDir Path tempDir ) throws Exception {
		Path marker = tempDir.resolve( ImportedHosts.DEFAULT_FILE_NAME );

		Files.writeString( marker, "\uFEFFinternal.corp\nother.corp\n", java.nio.charset.StandardCharsets.UTF_8 );

		Set<String> loaded = new ImportedHosts( marker ).load();

		// The first host matches the configured entry, which is the whole point of stripping the mark.
		assertThat( loaded ).containsExactly( "internal.corp", "other.corp" ).inOrder();
		assertThat( loaded.contains( "internal.corp" ) ).isTrue();
	}

	/**
	 * Verifies that a record containing invalid UTF-8 is treated as unreadable rather than throwing.
	 * Files.lines() reports a decoding failure as an UncheckedIOException during traversal, which must
	 * not escape and break the trust manager build.
	 *
	 * @param tempDir The directory to write the record into.
	 *
	 * @throws Exception If the file cannot be written.
	 */
	@Test
	@DisplayName( "A record with invalid UTF-8 is treated as unreadable" )
	public void testInvalidUtf8IsUnreadable( @TempDir Path tempDir ) throws Exception {
		Path marker = tempDir.resolve( ImportedHosts.DEFAULT_FILE_NAME );
		// A lone continuation lead byte: not valid UTF-8, so decoding fails part way through the file.
		Files.write( marker, new byte[] { ( byte ) 0xC3, ( byte ) 0x28, '\n' } );

		Set<String> loaded = new ImportedHosts( marker ).load();

		// Nothing is treated as done, so every host is attempted again rather than silently skipped.
		assertThat( loaded ).isEmpty();
	}
}
