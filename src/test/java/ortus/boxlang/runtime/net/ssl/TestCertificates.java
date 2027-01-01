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

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.concurrent.TimeUnit;

/**
 * Mints throwaway certificates for tests, using the JDK's own {@code keytool} so no certificate
 * fixtures are needed. Everything it creates is written to a temporary directory and deleted when the
 * JVM exits, so a test run leaves nothing behind.
 * <p>
 * The subject carries a loud marker, so anything that shows up in a platform dialog is unmistakably a
 * temporary test certificate. Nothing this class produces is ever installed into a real trust store.
 */
public class TestCertificates {

	/**
	 * The marker every generated subject carries.
	 */
	public static final String	MARKER			= "TEMPORARY TEST CERTIFICATE - SAFE TO DELETE";

	/**
	 * How long keytool is given before it is killed, so a blocked process cannot hang the suite.
	 */
	private static final int	KEYTOOL_TIMEOUT	= 60;

	/**
	 * Utility class; not instantiable.
	 */
	private TestCertificates() {
		// Static helpers only
	}

	/**
	 * Generates a self-signed certificate that nothing trusts. Useful for proving a trust chain is
	 * actually being validated rather than waved through.
	 *
	 * @param commonName The subject common name.
	 *
	 * @return The generated certificate.
	 *
	 * @throws AssertionError If keytool is unavailable or fails, since the test cannot proceed without it.
	 */
	public static X509Certificate selfSigned( String commonName ) {
		Path directory = null;
		try {
			String	suffix	= System.getProperty( "os.name", "" ).toLowerCase().contains( "win" ) ? ".exe" : "";
			Path	keytool	= Path.of( System.getProperty( "java.home" ), "bin", "keytool" + suffix );
			if ( !Files.isExecutable( keytool ) ) {
				throw new AssertionError( "keytool is unavailable, so no certificate can be minted" );
			}

			directory = Files.createTempDirectory( "boxlang-temporary-test-cert-" );
			Path	keyStore	= directory.resolve( "test.p12" );
			Path	pem			= directory.resolve( "test.pem" );

			run( keytool,
			    "-genkeypair",
			    "-alias", "boxlang-temporary-test-cert",
			    "-keyalg", "RSA",
			    "-keysize", "2048",
			    "-dname", "CN=" + commonName + ", OU=BoxLang automated test, O=" + MARKER,
			    "-validity", "1",
			    "-storetype", "PKCS12",
			    "-keystore", keyStore.toString(),
			    "-storepass", "changeit",
			    "-keypass", "changeit"
			);
			run( keytool,
			    "-exportcert",
			    "-alias", "boxlang-temporary-test-cert",
			    "-keystore", keyStore.toString(),
			    "-storepass", "changeit",
			    "-rfc",
			    "-file", pem.toString()
			);

			try ( InputStream input = Files.newInputStream( pem ) ) {
				return ( X509Certificate ) CertificateFactory.getInstance( "X.509" ).generateCertificate( input );
			}
		} catch ( AssertionError e ) {
			throw e;
		} catch ( Exception e ) {
			throw new AssertionError( "Unable to mint a test certificate", e );
		} finally {
			// The certificate is in memory now, so the files are no longer needed. Deleting them here
			// rather than at JVM exit means a run leaves nothing behind in the temp directory.
			deleteQuietly( directory );
		}
	}

	/**
	 * Deletes a directory and everything in it, reporting rather than throwing when it cannot.
	 *
	 * @param directory The directory to delete, which may be null.
	 */
	private static void deleteQuietly( Path directory ) {
		if ( directory == null ) {
			return;
		}
		try ( java.util.stream.Stream<Path> entries = Files.walk( directory ) ) {
			for ( Path entry : entries.sorted( java.util.Comparator.reverseOrder() ).toList() ) {
				Files.deleteIfExists( entry );
			}
		} catch ( Exception e ) {
			// Cleanup is best effort, but a leftover temp file is worth knowing about.
			System.err.println( "Could not remove the temporary test certificate directory [" + directory + "]: " + e.getMessage() );
		}
	}

	/**
	 * Generates a self-signed key pair and returns the keystore holding it, for tests that need the server
	 * half of a TLS handshake.
	 *
	 * @param commonName The subject common name.
	 *
	 * @return The keystore, holding the private key and its certificate under the test alias.
	 *
	 * @throws AssertionError If keytool is unavailable or fails.
	 */
	public static KeyStore selfSignedKeyStore( String commonName ) {
		Path directory = null;
		try {
			String	suffix	= System.getProperty( "os.name", "" ).toLowerCase().contains( "win" ) ? ".exe" : "";
			Path	keytool	= Path.of( System.getProperty( "java.home" ), "bin", "keytool" + suffix );
			if ( !Files.isExecutable( keytool ) ) {
				throw new AssertionError( "keytool is unavailable, so no certificate can be minted" );
			}

			directory = Files.createTempDirectory( "boxlang-temporary-test-cert-" );
			Path keyStorePath = directory.resolve( "test.p12" );
			run( keytool,
			    "-genkeypair",
			    "-alias", "boxlang-temporary-test-cert",
			    "-keyalg", "RSA",
			    "-keysize", "2048",
			    "-dname", "CN=" + commonName + ", OU=BoxLang automated test, O=" + MARKER,
			    "-validity", "1",
			    "-storetype", "PKCS12",
			    "-keystore", keyStorePath.toString(),
			    "-storepass", "changeit",
			    "-keypass", "changeit"
			);

			KeyStore keyStore = KeyStore.getInstance( "PKCS12" );
			try ( InputStream input = Files.newInputStream( keyStorePath ) ) {
				keyStore.load( input, "changeit".toCharArray() );
			}
			return keyStore;
		} catch ( AssertionError e ) {
			throw e;
		} catch ( Exception e ) {
			throw new AssertionError( "Unable to mint a test certificate", e );
		} finally {
			deleteQuietly( directory );
		}
	}

	/**
	 * Generates a self-signed certificate and exports it as a PEM file at the given path. Used for tests
	 * that need a certificate file rather than a keystore.
	 *
	 * @param target     The file to write the certificate to.
	 * @param commonName The subject common name.
	 *
	 * @return The target path, so the call can be used inline.
	 *
	 * @throws AssertionError If keytool is unavailable or fails.
	 */
	public static Path exportPem( Path target, String commonName ) {
		Path directory = null;
		try {
			String	suffix	= System.getProperty( "os.name", "" ).toLowerCase().contains( "win" ) ? ".exe" : "";
			Path	keytool	= Path.of( System.getProperty( "java.home" ), "bin", "keytool" + suffix );
			if ( !Files.isExecutable( keytool ) ) {
				throw new AssertionError( "keytool is unavailable, so no certificate can be minted" );
			}

			directory = Files.createTempDirectory( "boxlang-temporary-test-cert-" );
			Path keyStore = directory.resolve( "test.p12" );

			run( keytool,
			    "-genkeypair",
			    "-alias", "boxlang-temporary-test-cert",
			    "-keyalg", "RSA",
			    "-keysize", "2048",
			    "-dname", "CN=" + commonName + ", OU=BoxLang automated test, O=" + MARKER,
			    "-validity", "1",
			    "-storetype", "PKCS12",
			    "-keystore", keyStore.toString(),
			    "-storepass", "changeit",
			    "-keypass", "changeit"
			);
			run( keytool,
			    "-exportcert",
			    "-alias", "boxlang-temporary-test-cert",
			    "-keystore", keyStore.toString(),
			    "-storepass", "changeit",
			    "-rfc",
			    "-file", target.toString()
			);
			return target;
		} catch ( AssertionError e ) {
			throw e;
		} catch ( Exception e ) {
			throw new AssertionError( "Unable to mint a test certificate", e );
		} finally {
			deleteQuietly( directory );
		}
	}

	/**
	 * Loads a PKCS12 keystore, for tests that need the server half of a pair.
	 *
	 * @param path     The keystore file.
	 * @param password The keystore password.
	 *
	 * @return The loaded keystore.
	 *
	 * @throws AssertionError If the keystore cannot be read.
	 */
	public static KeyStore loadKeyStore( Path path, String password ) {
		try ( InputStream input = Files.newInputStream( path ) ) {
			KeyStore keyStore = KeyStore.getInstance( "PKCS12" );
			keyStore.load( input, password.toCharArray() );
			return keyStore;
		} catch ( Exception e ) {
			throw new AssertionError( "Unable to load a test keystore", e );
		}
	}

	/**
	 * Runs keytool, killing it if it does not finish in time. Output is drained on a separate thread,
	 * because reading it inline would block until the process exits and make the timeout unreachable.
	 *
	 * @param keytool   The keytool executable.
	 * @param arguments The arguments, without the executable itself.
	 */
	private static void run( Path keytool, String... arguments ) throws Exception {
		java.util.List<String> command = new java.util.ArrayList<>();
		command.add( keytool.toString() );
		command.addAll( java.util.List.of( arguments ) );

		ProcessBuilder builder = new ProcessBuilder( command );
		builder.redirectErrorStream( true );
		Process	process	= builder.start();

		Thread	drainer	= new Thread( () -> {
							try ( InputStream output = process.getInputStream() ) {
								output.transferTo( OutputStream.nullOutputStream() );
							} catch ( Exception e ) {
								// The exit code decides the outcome.
							}
						}, "bx-test-cert-keytool" );
		drainer.setDaemon( true );
		drainer.start();

		if ( !process.waitFor( KEYTOOL_TIMEOUT, TimeUnit.SECONDS ) ) {
			process.destroyForcibly();
			throw new AssertionError( "keytool did not finish within " + KEYTOOL_TIMEOUT + " seconds" );
		}
		if ( process.exitValue() != 0 ) {
			throw new AssertionError( "keytool failed with exit code " + process.exitValue() );
		}
	}
}
