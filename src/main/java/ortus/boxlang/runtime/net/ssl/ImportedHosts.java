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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * Remembers which hosts have already had their certificates imported, so that
 * {@code importCertsFromHosts} runs once per host and never again.
 * <p>
 * The list lives in the runtime security directory, one host per line. It is not stored in the trust
 * store, which holds only certificates and may well have been supplied by an operator. It is also not
 * stored beside the store, which may point anywhere; a fixed location keeps the state findable.
 * <p>
 * A host is recorded only after its import succeeds, so a host that was unreachable is retried on
 * the next run. Writes go through a temporary file and a move, so an interrupted write cannot leave
 * a half-written list.
 */
public class ImportedHosts {

	/**
	 * The marker file name used in the runtime security directory.
	 */
	public static final String	DEFAULT_FILE_NAME	= "imported-hosts.txt";

	/**
	 * The byte order mark some editors put at the start of a UTF-8 file. Stripped when reading, so a
	 * hand-edited record still matches.
	 */
	private static final String	BOM					= "\uFEFF";

	/**
	 * The marker file.
	 */
	private final Path			file;

	/**
	 * Creates a tracker over the given marker file.
	 *
	 * @param file The marker file to read and write.
	 */
	public ImportedHosts( Path file ) {
		this.file = file;
	}

	/**
	 * The marker file being read and written.
	 *
	 * @return The marker file path.
	 */
	public Path getFile() {
		return this.file;
	}

	/**
	 * Reads the recorded hosts.
	 *
	 * @return The hosts already imported, in the order they were recorded. Empty when the marker does
	 *         not exist yet or cannot be read, which simply means nothing has been imported.
	 */
	public Set<String> load() {
		Set<String> hosts = new LinkedHashSet<>();
		if ( Files.notExists( this.file ) ) {
			return hosts;
		}
		try ( Stream<String> lines = Files.lines( this.file, StandardCharsets.UTF_8 ) ) {
			lines.forEach( line -> {
				// A byte order mark survives trim(), so it is stripped explicitly. Without this, an editor
				// that writes a BOM would make the first recorded host never match, and it would be imported
				// again on every start.
				String host = line.startsWith( BOM ) ? line.substring( BOM.length() ) : line;
				host = host.trim();
				if ( !host.isEmpty() ) {
					hosts.add( host );
				}
			} );
		} catch ( IOException | UncheckedIOException e ) {
			// An unreadable list means we cannot prove an import happened, so nothing is treated as done
			// and the imports are attempted again rather than silently skipped. Files.lines() reports a
			// read or decode failure during traversal as an UncheckedIOException, so a record with invalid
			// UTF-8 lands here rather than escaping and breaking the trust manager build.
			return new LinkedHashSet<>();
		}
		return hosts;
	}

	/**
	 * Writes the recorded hosts, replacing whatever was there.
	 * <p>
	 * The write goes through a temporary file in the same directory, which is removed again if the write
	 * or the move fails, so a failed save leaves nothing behind.
	 *
	 * @param hosts The hosts to record.
	 *
	 * @throws BoxRuntimeException If the list cannot be written, which would otherwise cause the imports
	 *                             to run again on the next start.
	 */
	public void save( Set<String> hosts ) {
		Path temp = null;
		try {
			Path parent = this.file.toAbsolutePath().getParent();
			if ( parent != null && Files.notExists( parent ) ) {
				Files.createDirectories( parent );
			}

			temp = Files.createTempFile( parent, "boxlang-imported-hosts", ".tmp" );
			Files.write( temp, List.copyOf( hosts ), StandardCharsets.UTF_8 );

			try {
				Files.move( temp, this.file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE );
			} catch ( AtomicMoveNotSupportedException e ) {
				Files.move( temp, this.file, StandardCopyOption.REPLACE_EXISTING );
			}
			// Moved into place, so there is no temporary file left to clean up.
			temp = null;
		} catch ( IOException e ) {
			throw new BoxRuntimeException( "Unable to record the imported certificate hosts in [" + this.file + "]", e );
		} finally {
			if ( temp != null ) {
				try {
					Files.deleteIfExists( temp );
				} catch ( IOException e ) {
					// Cleanup only.
				}
			}
		}
	}
}
