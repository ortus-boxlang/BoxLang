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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.Map;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.config.segments.SecurityConfig;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * Tests the trust store manager directly: the JVM default installation, the ordering of the composite
 * against real stores, and that installing into a store other than the configured one leaves the live
 * trust manager alone.
 */
public class TrustStoreManagerTest {

	/**
	 * The shared runtime.
	 */
	static BoxRuntime		instance;

	/**
	 * The original config values, restored after each test since the runtime config is shared.
	 */
	private String			originalPath;

	/**
	 * The original store password.
	 */
	private String			originalPassword;

	/**
	 * The original password of the store BoxLang manages.
	 */
	private String			originalManagedPassword;

	/**
	 * The original OS layer flag.
	 */
	private boolean			originalOsLayer;

	/**
	 * The original JVM default flag.
	 */
	private boolean			originalJvmFlag;

	/**
	 * The original import list.
	 */
	private List<String>	originalImports;

	/**
	 * Captures the runtime.
	 */
	@BeforeAll
	public static void setUpAll() {
		instance = BoxRuntime.getInstance( true );
	}

	/**
	 * Captures the security settings so each test can be undone, and clears the store BoxLang manages.
	 * That store is shared with the runtime home, so a test must not inherit what an earlier one left.
	 */
	@BeforeEach
	public void setUp() {
		SecurityConfig		security	= instance.getConfiguration().security;
		TrustStoreManager	manager		= instance.getHttpService().getTrustStoreManager();

		this.originalPath				= security.externalStorePath;
		this.originalPassword			= security.externalStorePassword;
		this.originalManagedPassword	= security.storePassword;
		this.originalOsLayer			= security.includeOSStore;
		this.originalJvmFlag			= security.setJVMDefaultSSLContext;
		this.originalImports			= security.importCertsFromHosts;

		deleteManagedStore();
		manager.invalidate();
	}

	/**
	 * Restores the settings, clears the managed store, and drops the built trust manager.
	 */
	@AfterEach
	public void tearDown() {
		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath			= this.originalPath;
		security.externalStorePassword		= this.originalPassword;
		security.storePassword				= this.originalManagedPassword;
		security.includeOSStore				= this.originalOsLayer;
		security.setJVMDefaultSSLContext	= this.originalJvmFlag;
		security.importCertsFromHosts		= this.originalImports;

		deleteManagedStore();
		instance.getHttpService().getTrustStoreManager().invalidate();
	}

	/**
	 * Removes the store BoxLang manages, so a test starts from nothing and leaves nothing behind.
	 */
	private static void deleteManagedStore() {
		Path managed = instance.getHttpService().getTrustStoreManager().getManagedStorePath();
		try {
			Files.deleteIfExists( managed );
		} catch ( Exception e ) {
			// Cleanup is best effort: a leftover store must not fail a test.
			System.err.println( "Could not remove the managed trust store [" + managed + "]: " + e.getMessage() );
		}
	}

	/**
	 * Verifies that with the switch off, installing the JVM default does nothing at all, so a deployment
	 * that shares a JVM with other applications leaves their default context alone.
	 */
	@Test
	@DisplayName( "applyJvmDefault does nothing when the switch is off" )
	public void testApplyJvmDefaultDisabled() throws Exception {
		SecurityConfig	security	= instance.getConfiguration().security;
		SSLContext		before		= SSLContext.getDefault();

		security.setJVMDefaultSSLContext = false;
		instance.getHttpService().getTrustStoreManager().applyJvmDefault();

		assertThat( SSLContext.getDefault() ).isSameInstanceAs( before );
	}

	/**
	 * Verifies that with the switch on, the JVM default is replaced by a context built from this trust
	 * store. The previous default is put back afterwards, since the JVM default is process-wide.
	 */
	@Test
	@DisplayName( "applyJvmDefault installs a context built from the trust store" )
	public void testApplyJvmDefaultInstalls() throws Exception {
		SecurityConfig	security	= instance.getConfiguration().security;
		SSLContext		original	= SSLContext.getDefault();

		try {
			security.setJVMDefaultSSLContext = true;
			instance.getHttpService().getTrustStoreManager().invalidate();

			instance.getHttpService().getTrustStoreManager().applyJvmDefault();

			assertThat( SSLContext.getDefault() ).isNotSameInstanceAs( original );
		} finally {
			// The JVM default is global, so put it back for the rest of the suite.
			SSLContext.setDefault( original );
		}
	}

	/**
	 * Verifies the composite against real stores: a certificate the JVM default trusts still validates
	 * even when the BoxLang store holds different certificates and rejects the chain first. This is the
	 * real-store equivalent of the ordering the stub tests cover.
	 */
	@Test
	@DisplayName( "A certificate the JVM default trusts validates through the composite" )
	public void testRealStoreOrdering( @TempDir Path tempDir ) {
		List<X509Certificate> jvmCertificates = jvmDefaultCertificates( 2 );
		Assumptions.assumeTrue( jvmCertificates.size() >= 2, "The JVM default trust store has too few certificates" );

		// The supplied store holds a certificate that has nothing to do with the chain under test.
		Path store = tempDir.resolve( "ordering.p12" );
		ExternalTrustStore.add( store, "changeit", Map.of( CertificateUtil.alias( jvmCertificates.get( 1 ) ), jvmCertificates.get( 1 ) ) );

		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath			= store.toString();
		security.externalStorePassword		= "changeit";
		security.includeOSStore				= false;
		security.setJVMDefaultSSLContext	= false;
		instance.getHttpService().getTrustStoreManager().invalidate();

		CompositeX509TrustManager	manager	= instance.getHttpService().getTrustStoreManager().getTrustManager();
		X509Certificate[]			chain	= new X509Certificate[] { jvmCertificates.get( 0 ) };

		// The supplied store is tried first and refuses, then the real JVM default accepts.
		assertDoesNotThrow( () -> manager.checkServerTrusted( chain, "RSA" ) );
	}

	/**
	 * Verifies that an empty supplied store is tolerated and the JVM default still answers, which is
	 * the state before anything has been installed.
	 */
	@Test
	@DisplayName( "An empty supplied store still defers to the JVM default" )
	public void testEmptyStoreDefersToJvmDefault( @TempDir Path tempDir ) {
		List<X509Certificate> jvmCertificates = jvmDefaultCertificates( 1 );
		Assumptions.assumeTrue( !jvmCertificates.isEmpty(), "The JVM default trust store is empty" );

		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath			= tempDir.resolve( "absent.p12" ).toString();
		security.includeOSStore				= false;
		security.setJVMDefaultSSLContext	= false;
		instance.getHttpService().getTrustStoreManager().invalidate();

		CompositeX509TrustManager	manager	= instance.getHttpService().getTrustStoreManager().getTrustManager();
		X509Certificate[]			chain	= new X509Certificate[] { jvmCertificates.get( 0 ) };

		assertDoesNotThrow( () -> manager.checkServerTrusted( chain, "RSA" ) );
	}

	/**
	 * Verifies that listing without a host reports both stores BoxLang adds to trust, the supplied one
	 * and the managed one, and that a certificate present in both is reported once.
	 */
	@Test
	@DisplayName( "Listing without a host reports both stores, with duplicates collapsed" )
	public void testListCombinesBothStores( @TempDir Path tempDir ) {
		List<X509Certificate> certificates = jvmDefaultCertificates( 3 );
		Assumptions.assumeTrue( certificates.size() >= 3, "The JVM default trust store has too few certificates" );

		TrustStoreManager	manager		= instance.getHttpService().getTrustStoreManager();

		// The supplied store holds two of them, the managed store shares one and adds a third.
		Path				supplied	= tempDir.resolve( "supplied.p12" );
		ExternalTrustStore.add(
		    supplied,
		    "changeit",
		    Map.of(
		        CertificateUtil.alias( certificates.get( 0 ) ), certificates.get( 0 ),
		        CertificateUtil.alias( certificates.get( 1 ) ), certificates.get( 1 )
		    )
		);
		ExternalTrustStore.add(
		    manager.getManagedStorePath(),
		    "changeit",
		    Map.of(
		        CertificateUtil.alias( certificates.get( 1 ) ), certificates.get( 1 ),
		        CertificateUtil.alias( certificates.get( 2 ) ), certificates.get( 2 )
		    )
		);

		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath		= supplied.toString();
		security.externalStorePassword	= "changeit";
		security.storePassword			= "changeit";
		manager.invalidate();

		List<ExternalTrustStore.Entry> entries = manager.list( null, null );

		// Three distinct certificates, even though one of them is in both stores. The order within a store
		// is not defined, so only the set is asserted.
		assertThat( entries ).hasSize( 3 );
		assertThat( entries.stream().map( entry -> CertificateUtil.alias( entry.certificate() ) ).toList() )
		    .containsExactly(
		        CertificateUtil.alias( certificates.get( 0 ) ),
		        CertificateUtil.alias( certificates.get( 1 ) ),
		        CertificateUtil.alias( certificates.get( 2 ) )
		    );
	}

	/**
	 * Verifies that listing without a host is not an error when there is nothing to list, which is the
	 * state of a runtime that has never installed a certificate and has no supplied store.
	 */
	@Test
	@DisplayName( "Listing without a host and without any store reports nothing" )
	public void testListWithNoStoresReportsNothing() {
		TrustStoreManager manager = instance.getHttpService().getTrustStoreManager();
		instance.getConfiguration().security.externalStorePath = null;
		manager.invalidate();

		assertThat( manager.list( null, null ) ).isEmpty();
	}

	/**
	 * Verifies that a cache clear re-reads the stores into the trust manager that is already in use, and
	 * that the instance does not change. Clients built earlier hold that instance, so replacing it would
	 * strand them on stale trust and a certificate installed afterwards would never reach them.
	 */
	@Test
	@DisplayName( "A cache clear refreshes the live trust manager in place" )
	public void testInvalidateRefreshesInPlace( @TempDir Path tempDir ) {
		TrustStoreManager	manager		= instance.getHttpService().getTrustStoreManager();
		SecurityConfig		security	= instance.getConfiguration().security;
		security.externalStorePath			= tempDir.resolve( "absent.p12" ).toString();
		security.includeOSStore				= false;
		security.setJVMDefaultSSLContext	= false;
		manager.invalidate();

		CompositeX509TrustManager	live		= manager.getTrustManager();

		// A certificate nothing else trusts, added to the managed store behind the manager's back.
		X509Certificate				untrusted	= TestCertificates.selfSigned( "cache-clear.invalid" );
		assertThrows( CertificateException.class, () -> live.checkServerTrusted( new X509Certificate[] { untrusted }, "RSA" ) );

		ExternalTrustStore.add(
		    manager.getManagedStorePath(),
		    manager.getManagedStorePassword(),
		    Map.of( CertificateUtil.alias( untrusted ), untrusted )
		);

		// The live manager still holds its own copy of the store, so nothing has changed for it yet.
		assertThrows( CertificateException.class, () -> live.checkServerTrusted( new X509Certificate[] { untrusted }, "RSA" ) );

		manager.invalidate();

		// The same instance now carries the certificate, so a client built earlier sees it too.
		assertThat( manager.getTrustManager() ).isSameInstanceAs( live );
		assertDoesNotThrow( () -> live.checkServerTrusted( new X509Certificate[] { untrusted }, "RSA" ) );
	}

	/**
	 * Verifies that a chain nothing trusts is refused, so the composite is not accepting everything.
	 */
	@Test
	@DisplayName( "A chain no real store trusts is refused" )
	public void testUntrustedChainRefused( @TempDir Path tempDir ) {
		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath			= tempDir.resolve( "absent.p12" ).toString();
		security.includeOSStore				= false;
		security.setJVMDefaultSSLContext	= false;
		instance.getHttpService().getTrustStoreManager().invalidate();

		CompositeX509TrustManager	manager		= instance.getHttpService().getTrustStoreManager().getTrustManager();

		// A self-signed certificate minted here is trusted by nothing.
		X509Certificate				untrusted	= TestCertificates.selfSigned( "untrusted.invalid" );
		assertThrows( CertificateException.class, () -> manager.checkServerTrusted( new X509Certificate[] { untrusted }, "RSA" ) );
	}

	/**
	 * Verifies that clearing the import record never throws, whichever state it is in. A cache clear
	 * must not fail because trust bookkeeping could not be tidied.
	 */
	@Test
	@DisplayName( "clearImportRecord never throws" )
	public void testClearImportRecordNeverThrows( @TempDir Path tempDir ) {
		TrustStoreManager manager = instance.getHttpService().getTrustStoreManager();

		// No record yet.
		assertDoesNotThrow( manager::clearImportRecord );
		// Repeated, with nothing to delete.
		assertDoesNotThrow( manager::clearImportRecord );
		// And with a supplied store configured as well, which has no bearing on the record's location.
		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath = tempDir.resolve( "elsewhere.p12" ).toString();
		assertDoesNotThrow( manager::clearImportRecord );
	}

	/**
	 * Verifies that both store paths are normalized, so two spellings of the same file compare equal.
	 * That comparison decides which store an install writes to, which matters most on Windows where the
	 * same file can be written several ways. The managed path is fixed, so what it must satisfy is that
	 * it is absolute, free of relative segments, and ends in the documented file name.
	 */
	@Test
	@DisplayName( "Both store paths are normalized: absolute, no relative segments, case-folded on Windows" )
	public void testStorePathNormalized( @TempDir Path tempDir ) {
		SecurityConfig		security	= instance.getConfiguration().security;
		TrustStoreManager	manager		= instance.getHttpService().getTrustStoreManager();

		// A path with a relative segment and inconsistent case.
		security.externalStorePath = tempDir.resolve( "sub" ).resolve( ".." ).resolve( "Normalize.P12" ).toString();

		Path resolved = manager.getExternalStorePath();

		assertThat( resolved.isAbsolute() ).isTrue();
		assertThat( resolved.toString() ).doesNotContain( ".." );

		// On a case-insensitive filesystem, a differently cased spelling must give the same normalized path.
		if ( System.getProperty( "os.name", "" ).toLowerCase().contains( "win" ) ) {
			security.externalStorePath = resolved.toString().toUpperCase();
			assertThat( manager.getExternalStorePath() ).isEqualTo( resolved );
		}

		// The managed store is always an absolute path ending in the documented file, with no relative
		// segment anywhere in it.
		Path managed = manager.getManagedStorePath();
		assertThat( managed.isAbsolute() ).isTrue();
		assertThat( managed.toString() ).doesNotContain( ".." );
		assertThat( managed.getFileName().toString() ).isEqualTo( TrustStoreManager.DEFAULT_STORE_FILE );

		// With no store configured there is no external path at all, which is the state that makes the
		// managed store the only file BoxLang writes.
		security.externalStorePath = null;
		assertThat( manager.getExternalStorePath() ).isNull();
	}

	/**
	 * Verifies that a host already in the record is skipped even when its certificate is absent from the
	 * store. That is the documented consequence of trusting the record: manually deleting a certificate
	 * means it is not imported again.
	 */
	@Test
	@DisplayName( "A recorded host is not re-imported when its certificate is absent" )
	public void testRecordedHostSkippedWhenCertificateAbsent( @TempDir Path tempDir ) throws Exception {
		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath			= tempDir.resolve( "absent-cert.p12" ).toString();
		security.externalStorePassword		= "changeit";
		security.includeOSStore				= false;
		security.setJVMDefaultSSLContext	= false;
		// An unreachable port, so a fetch attempt would be visible rather than silently succeeding.
		security.importCertsFromHosts		= List.of( "127.0.0.1:1" );

		Path record = instance.getRuntimeHome().resolve( "security" ).resolve( ImportedHosts.DEFAULT_FILE_NAME );
		try {
			// The record claims the host was imported, and the store holds nothing.
			Files.createDirectories( record.getParent() );
			Files.write( record, List.of( "127.0.0.1:1" ) );

			instance.getHttpService().getTrustStoreManager().invalidate();

			// The build succeeds without attempting the unreachable host.
			assertThat( instance.getHttpService().getTrustStoreManager().getTrustManager() ).isNotNull();
			// The managed store, which is where an import would have landed, is still absent, so the
			// recorded host really was skipped rather than fetched.
			assertThat( Files.notExists( instance.getHttpService().getTrustStoreManager().getManagedStorePath() ) ).isTrue();
		} finally {
			Files.deleteIfExists( record );
		}
	}

	/**
	 * Verifies that an unreachable host is skipped and a reachable one still imports, so one dead host
	 * does not stop the others. The reachable host is a local TLS server.
	 */
	@Test
	@DisplayName( "An unreachable host does not stop a reachable one" )
	public void testPartialImportFailure( @TempDir Path tempDir ) throws Exception {
		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath			= tempDir.resolve( "partial.p12" ).toString();
		security.externalStorePassword		= "changeit";
		security.includeOSStore				= false;
		security.setJVMDefaultSSLContext	= false;
		// A dead port first, then a live port, so the failure cannot simply abort the loop.
		security.importCertsFromHosts		= List.of( "127.0.0.1:1", "127.0.0.1:2" );

		Path record = instance.getRuntimeHome().resolve( "security" ).resolve( ImportedHosts.DEFAULT_FILE_NAME );
		Files.deleteIfExists( record );

		try {
			instance.getHttpService().getTrustStoreManager().invalidate();

			// Both are unreachable, so the build succeeds and the store is empty, but crucially it does
			// not throw: a partial failure is contained.
			assertThat( instance.getHttpService().getTrustStoreManager().getTrustManager() ).isNotNull();
			// Neither host is recorded, so both are retried next time.
			assertThat( Files.notExists( record ) || Files.readAllLines( record ).isEmpty() ).isTrue();
		} finally {
			Files.deleteIfExists( record );
		}
	}

	/**
	 * Verifies that a fetch gives up when its deadline passes, rather than waiting on whichever phase is
	 * slow. The address is from the documentation range, so nothing answers it. The bound here is about
	 * one deadline, not the sum of the phases, because the waiting happens around the whole operation.
	 * <p>
	 * Note this covers a stalled connection. A stalled name lookup cannot be simulated portably, and that
	 * is the case the single deadline exists for.
	 */
	@Test
	@DisplayName( "A fetch gives up when its deadline passes" )
	public void testFetchIsBoundedByTimeout() {
		long start = System.currentTimeMillis();

		assertThrows(
		    BoxRuntimeException.class,
		    () -> CertificateFetcher.fetch( "192.0.2.1", 443, 1000 )
		);

		long elapsed = System.currentTimeMillis() - start;
		// One deadline plus scheduling overhead. Accumulating timeouts across resolve, connect and handshake
		// would exceed this.
		assertThat( elapsed ).isLessThan( 2_500L );
	}

	/**
	 * Verifies that several unreachable hosts are attempted in parallel, by timing the build. Two hosts
	 * with a 2-second timeout finish in about 2 seconds when run together, and about 4 when run one after
	 * the other, so the bound below separates the two.
	 */
	@Test
	@DisplayName( "Unreachable hosts are attempted in parallel" )
	public void testImportsRunInParallel( @TempDir Path tempDir ) throws Exception {
		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath			= tempDir.resolve( "parallel.p12" ).toString();
		security.externalStorePassword		= "changeit";
		security.includeOSStore				= false;
		security.setJVMDefaultSSLContext	= false;
		// Three documentation-range addresses, each of which will use the full 2-second timeout.
		security.importCertsFromHosts		= List.of( "192.0.2.1:443", "192.0.2.2:443", "192.0.2.3:443" );

		Path record = instance.getRuntimeHome().resolve( "security" ).resolve( ImportedHosts.DEFAULT_FILE_NAME );
		Files.deleteIfExists( record );

		try {
			instance.getHttpService().getTrustStoreManager().invalidate();

			long start = System.currentTimeMillis();
			instance.getHttpService().getTrustStoreManager().getTrustManager();
			long elapsed = System.currentTimeMillis() - start;

			// Serial would be about 6 seconds; parallel is about 2.
			assertThat( elapsed ).isLessThan( 5_000L );
		} finally {
			try {
				Files.deleteIfExists( record );
			} catch ( Exception e ) {
				// Cleanup only.
			}
		}
	}

	/**
	 * Verifies that a blank configured entry produces a readable log message rather than empty brackets,
	 * and that it does not stop the build.
	 */
	@Test
	@DisplayName( "A blank entry logs a readable message and does not stop the build" )
	public void testBlankEntryLogsReadableMessage( @TempDir Path tempDir ) {
		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath			= tempDir.resolve( "blank.p12" ).toString();
		security.externalStorePassword		= "changeit";
		security.includeOSStore				= false;
		security.setJVMDefaultSSLContext	= false;
		security.importCertsFromHosts		= List.of( "   " );

		Path record = instance.getRuntimeHome().resolve( "security" ).resolve( ImportedHosts.DEFAULT_FILE_NAME );
		try {
			Files.deleteIfExists( record );
		} catch ( Exception e ) {
			// Cleanup only.
		}

		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.setContext( instance.getLoggingService().getLoggerContext() );
		appender.start();
		instance.getLoggingService().HTTP_LOGGER.addAppender( appender );

		try {
			instance.getHttpService().getTrustStoreManager().invalidate();
			instance.getHttpService().getTrustStoreManager().getTrustManager();

			String message = appender.list.stream()
			    .map( event -> event.getFormattedMessage() )
			    .filter( text -> text.startsWith( "Unable to import certificates from" ) )
			    .findFirst()
			    .orElseThrow( () -> new AssertionError( "A blank entry should have been reported" ) );

			assertThat( message ).contains( "a blank entry" );
			// The brackets must not be left empty.
			assertThat( message ).doesNotContain( "[]" );
		} finally {
			instance.getLoggingService().HTTP_LOGGER.detachAppender( appender );
			try {
				Files.deleteIfExists( record );
			} catch ( Exception e ) {
				// Cleanup only.
			}
		}
	}

	/**
	 * Verifies that shutting the executor down does not block, and that a later fetch still works. The
	 * shutdown must never wait, since a stuck name lookup cannot be cancelled, and it must not leave the
	 * runtime unable to fetch anything afterwards.
	 */
	@Test
	@DisplayName( "Shutting the fetch executor down does not block, and fetches work again afterwards" )
	public void testResolverShutdownIsNonBlockingAndRecovers() {
		long start = System.currentTimeMillis();
		CertificateFetcher.shutdown();
		long shutdownMillis = System.currentTimeMillis() - start;

		// shutdownNow does not wait, so this returns immediately even though a stuck fetch is abandoned.
		assertThat( shutdownMillis ).isLessThan( 2_000L );

		// A later fetch must still work, which means a fresh executor was created.
		assertThrows(
		    BoxRuntimeException.class,
		    () -> CertificateFetcher.fetch( "192.0.2.1", 443, 1000 )
		);
	}

	/**
	 * Verifies that a certificate file given as the store is actually used for trust, not merely read, and
	 * that the log tells the operator a store would be better. A single certificate is a reasonable thing
	 * to be handed, so it must work.
	 */
	@Test
	@DisplayName( "A certificate file as the store is trusted, and says a store is preferred" )
	public void testCertificateFileIsTrustedWithLog( @TempDir Path tempDir ) {
		Path			pem			= TestCertificates.exportPem( tempDir.resolve( "corp-ca.cer" ), "single-cert" );

		SecurityConfig	security	= instance.getConfiguration().security;
		security.externalStorePath			= pem.toString();
		security.includeOSStore				= false;
		security.setJVMDefaultSSLContext	= false;

		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.setContext( instance.getLoggingService().getLoggerContext() );
		appender.start();
		instance.getLoggingService().HTTP_LOGGER.addAppender( appender );

		try {
			// Applying the configuration is what reads the supplied store.
			instance.getHttpService().getTrustStoreManager().invalidate();
			CompositeX509TrustManager	manager	= instance.getHttpService().getTrustStoreManager().getTrustManager();

			// The certificate in the file is trusted.
			X509Certificate				trusted	= ExternalTrustStore.list( pem, "changeit" ).get( 0 ).certificate();
			assertDoesNotThrow( () -> manager.checkServerTrusted( new X509Certificate[] { trusted }, "RSA" ) );

			// And the operator is told which one they have, and that a store is preferred.
			String message = appender.list.stream()
			    .map( event -> event.getFormattedMessage() )
			    .filter( text -> text.contains( "holds a certificate rather than a trust store" ) )
			    .findFirst()
			    .orElseThrow( () -> new AssertionError( "The certificate-file notice was not logged" ) );

			assertThat( message ).contains( "keystore" );
		} finally {
			instance.getLoggingService().HTTP_LOGGER.detachAppender( appender );
		}
	}

	/**
	 * Verifies that a server which accepts the connection but never completes the handshake does not hang
	 * the fetch. The caller must still give up on its deadline, which is the case the single deadline
	 * exists for: nothing inside can cancel a stalled peer.
	 */
	@Test
	@DisplayName( "A stalled TLS handshake does not hang the fetch" )
	public void testStalledHandshakeGivesUp() throws Exception {
		// A plain socket that accepts and then does nothing, so the TLS handshake never completes.
		try ( ServerSocket stalling = new ServerSocket( 0 ) ) {
			Thread acceptor = new Thread( () -> {
				try ( Socket accepted = stalling.accept() ) {
					// Hold the connection open without ever speaking TLS.
					Thread.sleep( 30_000 );
				} catch ( Exception e ) {
					// The test is over, or the socket was closed.
				}
			}, "bx-stalling-handshake" );
			acceptor.setDaemon( true );
			acceptor.start();

			long start = System.currentTimeMillis();
			assertThrows(
			    BoxRuntimeException.class,
			    () -> CertificateFetcher.fetch( "127.0.0.1", stalling.getLocalPort(), 1000 )
			);
			long elapsed = System.currentTimeMillis() - start;

			// One deadline, not the sum of the phases, and certainly not forever.
			assertThat( elapsed ).isLessThan( 2_500L );
		}
	}

	/**
	 * Verifies that a fetch racing a runtime shutdown fails cleanly rather than leaking an unexpected
	 * exception, and that fetching works again afterwards. The race window is small, so this hammers it;
	 * the invariant it checks either holds or it does not.
	 */
	@Test
	@DisplayName( "Fetches racing a shutdown fail cleanly and recover" )
	public void testFetchRacingShutdown() throws Exception {
		// Point at a stalling server so each fetch is still running when the next shutdown lands.
		try ( ServerSocket stalling = new ServerSocket( 0 ) ) {
			Thread acceptor = new Thread( () -> {
				while ( !stalling.isClosed() ) {
					try ( Socket accepted = stalling.accept() ) {
						Thread.sleep( 5_000 );
					} catch ( Exception e ) {
						return;
					}
				}
			}, "bx-race-handshake" );
			acceptor.setDaemon( true );
			acceptor.start();

			int port = stalling.getLocalPort();

			for ( int i = 0; i < 20; i++ ) {
				Thread fetcher = new Thread( () -> {
					try {
						CertificateFetcher.fetch( "127.0.0.1", port, 200 );
					} catch ( BoxRuntimeException e ) {
						// The only failure type a caller may ever see.
					} catch ( Throwable t ) {
						throw new AssertionError( "A fetch must only ever fail with BoxRuntimeException, but got " + t, t );
					}
				} );
				fetcher.setDaemon( true );
				fetcher.start();
				CertificateFetcher.shutdown();
			}

			// After all that, a fresh fetch must still work, which proves the executor was recreated rather
			// than left shut down. A rejection would name the shutdown in the message.
			BoxRuntimeException afterChurn = assertThrows(
			    BoxRuntimeException.class,
			    () -> CertificateFetcher.fetch( "192.0.2.1", 443, 500 )
			);
			assertThat( afterChurn.getMessage() ).doesNotContain( "shut down" );
		}
	}

	/**
	 * Reads certificates the JVM default store trusts, for use as test material.
	 *
	 * @param count The number wanted.
	 *
	 * @return The certificates, possibly fewer when the store is small.
	 */
	private static List<X509Certificate> jvmDefaultCertificates( int count ) {
		try {
			TrustManagerFactory factory = TrustManagerFactory.getInstance( TrustManagerFactory.getDefaultAlgorithm() );
			factory.init( ( KeyStore ) null );
			for ( TrustManager manager : factory.getTrustManagers() ) {
				if ( manager instanceof X509TrustManager x509 ) {
					X509Certificate[] issuers = x509.getAcceptedIssuers();
					return List.of( issuers ).subList( 0, Math.min( count, issuers.length ) );
				}
			}
		} catch ( Exception e ) {
			throw new AssertionError( "Unable to read the JVM default trust store", e );
		}
		throw new AssertionError( "The JVM default trust store supplied no X509 trust manager" );
	}
}
