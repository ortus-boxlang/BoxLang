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
package ortus.boxlang.runtime.bifs.global.system;

import static com.google.common.truth.Truth.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.net.ssl.ImportedHosts;

/**
 * Tests the cache names of {@code systemCacheClear}, in particular that the SSL trust store is its own
 * cache and is not cleared as a side effect of clearing HTTP clients.
 * <p>
 * The record of imported hosts is the observable: clearing the trust store forgets it, so every
 * configured host is imported again, while clearing HTTP clients leaves it alone.
 */
public class SystemCacheClearTest {

	/**
	 * The shared runtime.
	 */
	static BoxRuntime	instance;

	/**
	 * The context the statements run in.
	 */
	private IBoxContext	context;

	/**
	 * Builds the runtime.
	 */
	@BeforeAll
	public static void setUpAll() {
		instance = BoxRuntime.getInstance( true );
	}

	/**
	 * Creates a fresh context per test, and puts a record of imported hosts in place to be cleared.
	 *
	 * @throws Exception If the record cannot be written.
	 */
	@BeforeEach
	public void setUp() throws Exception {
		this.context = new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		// The HTTP-client cache is shared with the rest of the suite, so start from a known empty cache
		// rather than depending on what earlier tests happened to leave behind.
		instance.getHttpService().clearAllClients();
		writeImportRecord();
	}

	/**
	 * Removes the record, so nothing this class writes outlives it.
	 */
	@AfterEach
	public void tearDown() {
		deleteImportRecord();
	}

	/**
	 * Writes a record of imported hosts, as though a previous run had imported one.
	 *
	 * @throws Exception If the file cannot be written.
	 */
	private void writeImportRecord() throws Exception {
		Path record = importRecordPath();
		Files.createDirectories( record.getParent() );
		Files.write( record, List.of( "already.imported.invalid:443" ) );
	}

	/**
	 * Deletes the record of imported hosts.
	 */
	private void deleteImportRecord() {
		try {
			Files.deleteIfExists( importRecordPath() );
		} catch ( Exception e ) {
			// Cleanup only.
		}
	}

	/**
	 * The record of imported hosts, in the runtime security directory.
	 *
	 * @return The record path.
	 */
	private static Path importRecordPath() {
		return instance.getRuntimeHome().resolve( "security" ).resolve( ImportedHosts.DEFAULT_FILE_NAME );
	}

	/**
	 * Builds and caches one HTTP client, so a cache clear has something to drop. Nothing is dialled:
	 * building a client does not open a connection.
	 */
	private void buildClient() {
		instance.getHttpService().getOrBuildClient( "HTTP/1.1", true, 30, null, null, null, null, null, null );
	}

	/**
	 * Verifies that the trust store has its own cache name, and that clearing it forgets which hosts were
	 * imported. Forgetting them is what makes the next import pull a rotated certificate.
	 */
	@Test
	@DisplayName( "ssltruststore forgets the imported hosts and re-reads the trust store" )
	public void testClearsTrustManager() {
		buildClient();
		assertThat( Files.exists( importRecordPath() ) ).isTrue();

		instance.executeStatement( "systemCacheClear( \"ssltruststore\" )", this.context );

		// Nothing is configured to import, so the record is simply gone rather than rewritten.
		assertThat( Files.notExists( importRecordPath() ) ).isTrue();
		// Clearing trust state does not drop HTTP clients: they are a separate concern.
		assertThat( instance.getHttpService().getClientCount() ).isEqualTo( 1 );
	}

	/**
	 * Verifies the decoupling: clearing the HTTP clients must leave trust state alone, since dropping
	 * clients and forgetting what was imported are unrelated concerns.
	 */
	@Test
	@DisplayName( "httpclients does not touch the trust store" )
	public void testHttpClientsLeavesTrustStoreAlone() {
		buildClient();

		instance.executeStatement( "systemCacheClear( \"httpclients\" )", this.context );

		assertThat( Files.exists( importRecordPath() ) ).isTrue();
		assertThat( instance.getHttpService().getClientCount() ).isEqualTo( 0 );
	}

	/**
	 * Verifies that the umbrella name still works and clears both the HTTP clients and trust state,
	 * which is the backwards-compatible single knob for anything HTTP related.
	 */
	@Test
	@DisplayName( "http clears both the clients and the trust store" )
	public void testHttpUmbrellaClearsBoth() {
		buildClient();

		instance.executeStatement( "systemCacheClear( \"http\" )", this.context );

		assertThat( Files.notExists( importRecordPath() ) ).isTrue();
		assertThat( instance.getHttpService().getClientCount() ).isEqualTo( 0 );
	}

	/**
	 * Verifies that the default cache name clears everything, including trust state, since no argument
	 * means every documented cache.
	 */
	@Test
	@DisplayName( "The default cache name clears the trust store too" )
	public void testDefaultClearsTrustStore() {
		instance.executeStatement( "systemCacheClear()", this.context );

		assertThat( Files.notExists( importRecordPath() ) ).isTrue();
	}

	/**
	 * Verifies that cache names match regardless of the case they are written in, which is what the
	 * lowercasing in the BIF provides.
	 */
	@Test
	@DisplayName( "Cache names match regardless of case" )
	public void testCaseInsensitive() {
		instance.executeStatement( "systemCacheClear( \"SSLTrustStore\" )", this.context );

		assertThat( Files.notExists( importRecordPath() ) ).isTrue();
	}
}
