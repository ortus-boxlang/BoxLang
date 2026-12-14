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

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.config.segments.SecurityConfig;

/**
 * Checks the operating system trust store against the real store of the platform the tests run on.
 * <p>
 * The important test here injects a genuine, temporary certificate into the real platform trust store,
 * confirms the OS provider reads it back and that BoxLang trusts a chain because of it, then removes
 * it. That is the only way to prove the OS layer works, since a certificate the JVM store already
 * holds would never reach the OS layer at all.
 * <p>
 * Platform gating is deliberate. Writing to the store needs an elevated process, and only Windows
 * exposes a store keytool can write to: the Linux CA bundle and the macOS keychain cannot be written
 * this way. Those platforms get the read-only checks.
 */
public class OSTrustStoreTest {

	/**
	 * The bundle locations the Linux implementation looks for, repeated here so the test can report
	 * when the environment has none at all rather than blaming the loader.
	 */
	private static final List<Path>	LINUX_BUNDLES			= List.of(
	    Path.of( "/etc/ssl/certs/ca-certificates.crt" ),
	    Path.of( "/etc/pki/tls/certs/ca-bundle.crt" )
	);

	/**
	 * The directory of individual certificates used as the Linux fallback.
	 */
	private static final Path		LINUX_CERT_DIR			= Path.of( "/etc/ssl/certs" );

	/**
	 * The alias this class uses in the platform store. Loud on purpose, so anything showing it up in a
	 * platform dialog is unmistakably a temporary test certificate.
	 */
	private static final String		TEST_CERT_ALIAS			= "boxlang-temporary-test-cert-do-not-trust-safe-to-delete";

	/**
	 * Text every generated certificate carries in its subject, used to identify it in a store.
	 */
	private static final String		TEST_CERT_MARKER		= "TEMPORARY TEST CERTIFICATE - SAFE TO DELETE";

	/**
	 * How long keytool is given before it is killed. A store write can block on a platform prompt, and
	 * that must never hang the suite.
	 */
	private static final int		KEYTOOL_TIMEOUT_SECONDS	= 60;

	/**
	 * The directory holding the generated certificate, deleted after the class runs.
	 */
	private static Path				testCertDirectory;

	/**
	 * The generated certificate, or null when keytool could not be run.
	 */
	private static X509Certificate	testCertificate;

	/**
	 * Generates the temporary certificate that is injected into the platform store.
	 */
	@BeforeAll
	public static void setUpAll() {
		testCertificate = generateTestCertificate();
	}

	/**
	 * Removes the certificate from the platform store and deletes the generated files. This runs
	 * whatever happened in the tests, because leaving a trusted certificate behind would be worse than
	 * any test failure.
	 */
	@AfterAll
	public static void tearDownAll() {
		removeTestCertificateFromOsStore();
		deleteDirectoryQuietly( testCertDirectory );
	}

	/**
	 * Verifies that on Windows the OS store is read through the provider rather than falling back to
	 * anything else, and that it holds certificates.
	 */
	@Test
	@EnabledOnOs( OS.WINDOWS )
	@DisplayName( "Windows reads its own root store" )
	public void testWindowsStore() {
		KeyStore loaded = OSTrustStore.load();
		Assumptions.assumeTrue( loaded != null, "No Windows root store was readable" );

		KeyStore store = Objects.requireNonNull( loaded );
		assertThat( store.getType() ).isEqualTo( "Windows-ROOT" );
		assertThat( countCertificates( store ) ).isGreaterThan( 0 );
	}

	/**
	 * Verifies that on Linux the OS store is built from a system CA bundle, and that at least one of
	 * the documented bundle locations is present, so a failure here means the loader is wrong rather
	 * than the image being minimal.
	 */
	@Test
	@EnabledOnOs( OS.LINUX )
	@DisplayName( "Linux reads a system CA bundle" )
	public void testLinuxStore() {
		boolean bundlePresent = LINUX_BUNDLES.stream().anyMatch( Files::isRegularFile )
		    || Files.isDirectory( LINUX_CERT_DIR );
		Assumptions.assumeTrue( bundlePresent, "This image ships no system CA bundle" );

		KeyStore store = OSTrustStore.load();
		Assumptions.assumeTrue( store != null, "No Linux CA bundle was readable" );

		assertThat( countCertificates( store ) ).isGreaterThan( 0 );
	}

	/**
	 * Verifies that on macOS the OS store is readable. Written to skip rather than fail, because a
	 * headless process may have no keychain access at all.
	 */
	@Test
	@EnabledOnOs( OS.MAC )
	@DisplayName( "macOS reads its keychain" )
	public void testMacStore() {
		KeyStore store = OSTrustStore.load();
		Assumptions.assumeTrue( store != null, "No macOS keychain was readable, which is expected when headless" );

		assertThat( countCertificates( store ) ).isGreaterThan( 0 );
	}

	/**
	 * Verifies that the real platform store yields a usable trust manager with a non-empty issuer
	 * set, which is the contract the composite depends on.
	 */
	@Test
	@EnabledOnOs( { OS.WINDOWS, OS.LINUX, OS.MAC } )
	@DisplayName( "The platform store yields a usable trust manager" )
	public void testPlatformStoreYieldsTrustManager() throws Exception {
		X509TrustManager resolved = platformTrustManager();
		Assumptions.assumeTrue( resolved != null, "This platform yielded no OS trust manager" );

		X509TrustManager		manager	= Objects.requireNonNull( resolved );
		List<X509Certificate>	issuers	= List.of( manager.getAcceptedIssuers() );
		assertThat( issuers ).isNotEmpty();
		for ( X509Certificate issuer : issuers ) {
			assertThat( issuer.getSubjectX500Principal().getName() ).isNotEmpty();
		}
	}

	/**
	 * Proves the OS layer works by injecting a real certificate into the real platform trust store.
	 * The OS provider must read it back, the JVM default must refuse it, and BoxLang must trust a chain
	 * because of the OS layer alone. The certificate is removed again by {@link #tearDownAll()}.
	 * <p>
	 * Windows only, because it is the only platform whose trust store keytool can write to.
	 */
	@Test
	@EnabledOnOs( OS.WINDOWS )
	@DisplayName( "A temporary certificate injected into the OS store is trusted through BoxLang" )
	public void testTemporaryCertificateInOsStoreIsTrusted( @TempDir Path tempDir ) {
		// A missing keytool is a hard failure, not a skip: a skipped test looks like a passing suite.
		if ( testCertificate == null ) {
			throw new AssertionError(
			    "keytool is unavailable, or the test certificate could not be generated, so this test cannot run. "
			        + "It fails rather than skips, so that it is never skipped silently."
			);
		}
		Assumptions.assumeTrue(
		    addTestCertificateToOsStore(),
		    "Could not add the certificate to the platform store, which needs an elevated process" );

		X509TrustManager osResolved = platformTrustManager();
		Assumptions.assumeTrue( osResolved != null, "The platform store yielded no trust manager" );
		X509TrustManager	osManager	= Objects.requireNonNull( osResolved );

		X509Certificate		injected	= findInjectedCertificate( osManager.getAcceptedIssuers() );
		assertThat( injected ).isNotNull();

		// The certificate exists only in the OS store, so the JVM default must refuse it.
		X509Certificate[]	chain		= new X509Certificate[] { injected };
		X509TrustManager	jreDefault	= jreDefaultTrustManager();
		assertThrows( CertificateException.class, () -> jreDefault.checkServerTrusted( chain, "RSA" ) );

		BoxRuntime		instance		= BoxRuntime.getInstance( true );
		SecurityConfig	security		= instance.getConfiguration().security;
		String			originalPath	= security.externalStorePath;
		boolean			originalOsLayer	= security.includeOSStore;

		try {
			// No supplied store exists, so only the OS layer can be the reason this passes.
			security.externalStorePath	= tempDir.resolve( "absent.p12" ).toString();
			security.includeOSStore		= true;
			instance.getHttpService().getTrustStoreManager().invalidate();

			CompositeX509TrustManager withOs = instance.getHttpService().getTrustStoreManager().getTrustManager();
			assertDoesNotThrow( () -> withOs.checkServerTrusted( chain, "RSA" ) );

			// With the OS layer off the same chain must be refused, which isolates the OS layer as the
			// cause rather than something else in the composite.
			security.includeOSStore = false;
			instance.getHttpService().getTrustStoreManager().invalidate();
			CompositeX509TrustManager withoutOs = instance.getHttpService().getTrustStoreManager().getTrustManager();
			assertThrows( CertificateException.class, () -> withoutOs.checkServerTrusted( chain, "RSA" ) );
		} finally {
			security.externalStorePath	= originalPath;
			security.includeOSStore		= originalOsLayer;
			instance.getHttpService().getTrustStoreManager().invalidate();
		}
	}

	/**
	 * Verifies that every certificate in a directory of PEM files is loaded, not just the last file's.
	 * Each certificate is keyed by its own fingerprint, so one file's entries cannot overwrite another's.
	 * /**
	 * Verifies that every certificate in a directory is loaded, including one named the way OpenSSL's
	 * {@code c_rehash} names its symlinks (a hash and a number, with no file extension). This is the
	 * fallback for distributions that ship a rehashed certificate directory rather than a bundle, and it
	 * is exercised through the loader directly so it runs on any platform.
	 *
	 * @param tempDir The directory to write the PEM files into.
	 *
	 * @throws Exception If the store cannot be created or the files cannot be written.
	 */
	@Test
	@DisplayName( "Every certificate in a directory of PEM files is loaded" )
	public void testCertificateDirectoryKeepsEveryFile( @TempDir Path tempDir ) throws Exception {
		TestCertificates.exportPem( tempDir.resolve( "first.pem" ), "dir-probe-first" );
		TestCertificates.exportPem( tempDir.resolve( "second.pem" ), "dir-probe-second" );
		// The name c_rehash gives a certificate: eight hex digits and a numeric suffix, no extension.
		TestCertificates.exportPem( tempDir.resolve( "9a5ba575.0" ), "dir-probe-hashed" );

		KeyStore store = KeyStore.getInstance( "PKCS12" );
		store.load( null, null );

		assertThat( OSTrustStore.loadCertificateDirectory( store, tempDir ) ).isTrue();

		List<String> subjects = certificates( store ).stream()
		    .map( certificate -> certificate.getSubjectX500Principal().getName() )
		    .toList();

		assertThat( subjects ).hasSize( 3 );
		assertThat( String.join( ",", subjects ) ).contains( "dir-probe-first" );
		assertThat( String.join( ",", subjects ) ).contains( "dir-probe-second" );
		assertThat( String.join( ",", subjects ) ).contains( "dir-probe-hashed" );
	}

	/**
	 * Finds this class's injected certificate among a set of issuers, identified by the loud marker in
	 * its subject.
	 *
	 * @param issuers The issuers to search.
	 *
	 * @return The injected certificate, or null when it is not present.
	 */
	private static X509Certificate findInjectedCertificate( X509Certificate[] issuers ) {
		if ( issuers == null ) {
			return null;
		}
		for ( X509Certificate certificate : issuers ) {
			if ( certificate.getSubjectX500Principal().getName().contains( TEST_CERT_MARKER ) ) {
				return certificate;
			}
		}
		return null;
	}

	/**
	 * Generates the temporary certificate this class injects, and exports it as PEM so keytool can
	 * import it into the platform store.
	 *
	 * @return The generated certificate, or null when keytool could not be run.
	 */
	private static X509Certificate generateTestCertificate() {
		try {
			if ( keytoolPath() == null ) {
				return null;
			}

			Path directory = Files.createTempDirectory( "boxlang-temporary-os-store-test-" );
			testCertDirectory = directory;
			Path	keyStore	= directory.resolve( "test.p12" );
			Path	pem			= directory.resolve( "test.pem" );

			if ( !runKeytool(
			    "-genkeypair",
			    "-alias", TEST_CERT_ALIAS,
			    "-keyalg", "RSA",
			    "-keysize", "2048",
			    "-dname", "CN=localhost, OU=BoxLang automated test, O=" + TEST_CERT_MARKER,
			    "-validity", "1",
			    "-storetype", "PKCS12",
			    "-keystore", keyStore.toString(),
			    "-storepass", "changeit",
			    "-keypass", "changeit"
			) ) {
				return null;
			}

			if ( !runKeytool(
			    "-exportcert",
			    "-alias", TEST_CERT_ALIAS,
			    "-keystore", keyStore.toString(),
			    "-storepass", "changeit",
			    "-rfc",
			    "-file", pem.toString()
			) ) {
				return null;
			}

			try ( InputStream input = Files.newInputStream( pem ) ) {
				return ( X509Certificate ) CertificateFactory.getInstance( "X.509" ).generateCertificate( input );
			}
		} catch ( Exception e ) {
			return null;
		}
	}

	/**
	 * Adds the generated certificate to the platform store, and confirms it is really there rather than
	 * trusting keytool's exit code.
	 *
	 * @return True when the certificate is in the store afterwards.
	 */
	private static boolean addTestCertificateToOsStore() {
		if ( testCertDirectory == null ) {
			return false;
		}
		runKeytool(
		    "-importcert",
		    "-noprompt",
		    "-alias", TEST_CERT_ALIAS,
		    "-file", testCertDirectory.resolve( "test.pem" ).toString(),
		    "-keystore", "NONE",
		    "-storetype", "Windows-ROOT"
		);
		return isTestCertificateInOsStore();
	}

	/**
	 * Removes the certificate from the platform store. Does nothing when it is not there, so it is safe
	 * to run on the way out whether or not the injection ever happened.
	 */
	private static void removeTestCertificateFromOsStore() {
		if ( !isWindows() || !isTestCertificateInOsStore() ) {
			return;
		}
		runKeytool( "-delete", "-alias", TEST_CERT_ALIAS, "-keystore", "NONE", "-storetype", "Windows-ROOT" );

		if ( isTestCertificateInOsStore() ) {
			// A trusted certificate left behind is more serious than a failing test, so it is shouted
			// about rather than swallowed.
			System.err.println(
			    "The temporary test certificate is still in the platform store. Remove alias ["
			        + TEST_CERT_ALIAS + "] manually with keytool." );
		}
	}

	/**
	 * Reports whether this class's certificate is present in the platform store.
	 *
	 * @return True when the injected certificate is in the store.
	 */
	private static boolean isTestCertificateInOsStore() {
		KeyStore store = OSTrustStore.load();
		if ( store == null ) {
			return false;
		}
		return findInjectedCertificate( certificates( store ).toArray( new X509Certificate[ 0 ] ) ) != null;
	}

	/**
	 * Resolves the keytool shipped with the JDK running the tests.
	 *
	 * @return The keytool path, or null when it is not present.
	 */
	private static Path keytoolPath() {
		String	suffix	= isWindows() ? ".exe" : "";
		Path	keytool	= Path.of( System.getProperty( "java.home" ), "bin", "keytool" + suffix );
		return Files.isExecutable( keytool ) ? keytool : null;
	}

	/**
	 * Reports whether the tests are running on Windows.
	 *
	 * @return True on Windows.
	 */
	private static boolean isWindows() {
		return System.getProperty( "os.name", "" ).toLowerCase().contains( "win" );
	}

	/**
	 * Runs keytool, killing it if it does not finish in time. A store write can block on a platform
	 * prompt, and that must never hang the suite.
	 *
	 * @param arguments The keytool arguments, without the executable itself.
	 *
	 * @return True when keytool exited successfully within the timeout.
	 */
	private static boolean runKeytool( String... arguments ) {
		Path keytool = keytoolPath();
		if ( keytool == null ) {
			return false;
		}
		try {
			List<String> command = new ArrayList<>();
			command.add( keytool.toString() );
			command.addAll( List.of( arguments ) );

			ProcessBuilder builder = new ProcessBuilder( command );
			builder.redirectErrorStream( true );
			Process	process	= builder.start();

			// Drain on a separate thread. Reading inline would block until the process exits, which makes
			// the timeout below unreachable.
			Thread	drainer	= new Thread( () -> {
								try ( InputStream output = process.getInputStream() ) {
									output.transferTo( OutputStream.nullOutputStream() );
								} catch ( IOException e ) {
									// The exit code decides the outcome.
								}
							}, "bx-os-store-keytool" );
			drainer.setDaemon( true );
			drainer.start();

			if ( !process.waitFor( KEYTOOL_TIMEOUT_SECONDS, TimeUnit.SECONDS ) ) {
				process.destroyForcibly();
				return false;
			}
			return process.exitValue() == 0;
		} catch ( Exception e ) {
			return false;
		}
	}

	/**
	 * Deletes a directory and everything in it, reporting rather than throwing when it cannot.
	 *
	 * @param directory The directory to delete, which may be null.
	 */
	private static void deleteDirectoryQuietly( Path directory ) {
		if ( directory == null ) {
			return;
		}
		try ( Stream<Path> entries = Files.walk( directory ) ) {
			for ( Path entry : entries.sorted( Comparator.reverseOrder() ).toList() ) {
				Files.deleteIfExists( entry );
			}
		} catch ( IOException e ) {
			System.err.println( "Could not remove the temporary certificate directory [" + directory + "]: " + e.getMessage() );
		}
	}

	/**
	 * Builds the trust manager for the JVM's own default store, the same way the runtime does.
	 *
	 * @return The trust manager, or null when it cannot be built.
	 */
	private static X509TrustManager jreDefaultTrustManager() {
		return trustManagerFor( null );
	}

	/**
	 * Wraps a keystore in a trust manager.
	 *
	 * @param store The keystore to wrap, or null for the JVM default store.
	 *
	 * @return The trust manager, or null when the store yields none.
	 */
	private static X509TrustManager trustManagerFor( KeyStore store ) {
		try {
			TrustManagerFactory factory = TrustManagerFactory.getInstance( TrustManagerFactory.getDefaultAlgorithm() );
			factory.init( store );
			for ( TrustManager manager : factory.getTrustManagers() ) {
				if ( manager instanceof X509TrustManager x509 ) {
					return x509;
				}
			}
		} catch ( Exception e ) {
			return null;
		}
		return null;
	}

	/**
	 * Builds a trust manager over the real platform store.
	 *
	 * @return The trust manager, or null when the platform has no usable store.
	 */
	private static X509TrustManager platformTrustManager() {
		KeyStore store = OSTrustStore.load();
		return store == null ? null : trustManagerFor( store );
	}

	/**
	 * Counts the certificate entries in a keystore.
	 *
	 * @param store The keystore to count.
	 *
	 * @return The number of entries that are certificates.
	 */
	private static int countCertificates( KeyStore store ) {
		return certificates( store ).size();
	}

	/**
	 * Collects the certificate entries in a keystore.
	 *
	 * @param store The keystore to read.
	 *
	 * @return The certificates held in the store.
	 */
	private static List<X509Certificate> certificates( KeyStore store ) {
		List<String>			aliases	= new ArrayList<>();
		List<X509Certificate>	result	= new ArrayList<>();
		try {
			store.aliases().asIterator().forEachRemaining( aliases::add );
		} catch ( Exception e ) {
			return result;
		}
		for ( String alias : aliases ) {
			try {
				if ( store.getCertificate( alias ) instanceof X509Certificate x509 ) {
					result.add( x509 );
				}
			} catch ( Exception e ) {
				// An unreadable entry is skipped rather than failing the whole store.
			}
		}
		return result;
	}
}
