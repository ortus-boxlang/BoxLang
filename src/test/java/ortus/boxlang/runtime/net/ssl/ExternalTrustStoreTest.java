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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * Tests the file-backed external trust store: type detection, writing, reading back, idempotent
 * aliasing and password handling.
 */
public class ExternalTrustStoreTest {

	/**
	 * Certificates borrowed from the JVM's own trust store, so the tests do not have to mint any.
	 */
	private static X509Certificate[] realCertificates;

	/**
	 * Reads certificates from the JVM default trust store for use as test material.
	 */
	@BeforeAll
	public static void setUp() {
		try {
			TrustManagerFactory factory = TrustManagerFactory.getInstance( TrustManagerFactory.getDefaultAlgorithm() );
			factory.init( ( KeyStore ) null );
			for ( TrustManager manager : factory.getTrustManagers() ) {
				if ( manager instanceof X509TrustManager x509 ) {
					realCertificates = x509.getAcceptedIssuers();
					break;
				}
			}
		} catch ( Exception e ) {
			realCertificates = new X509Certificate[ 0 ];
		}
		if ( realCertificates == null ) {
			realCertificates = new X509Certificate[ 0 ];
		}
	}

	/**
	 * Verifies that a store that does not exist yet is reported as absent and comes back empty,
	 * which is what lets the trust manager treat "no store" as "nothing extra to trust".
	 */
	@Test
	@DisplayName( "A missing store loads empty and is reported as absent" )
	public void testMissingStore( @TempDir Path tempDir ) {
		ExternalTrustStore.Loaded loaded = ExternalTrustStore.load( tempDir.resolve( "missing.p12" ), "changeit" );
		assertThat( loaded.existed() ).isFalse();
		assertThat( loaded.type() ).isEqualTo( "PKCS12" );
		assertThat( ExternalTrustStore.list( tempDir.resolve( "missing.p12" ), "changeit" ) ).isEmpty();
	}

	/**
	 * Verifies a write then read round trip, including that the parent directory is created and
	 * that the certificate comes back under the alias it was stored with.
	 */
	@Test
	@DisplayName( "Adding a certificate writes the store and it reads back" )
	public void testAddAndReload( @TempDir Path tempDir ) {
		assumeCertificates();

		Path	path	= tempDir.resolve( "nested" ).resolve( "store.p12" );
		String	alias	= CertificateUtil.alias( realCertificates[ 0 ] );

		ExternalTrustStore.add( path, "changeit", Map.of( alias, realCertificates[ 0 ] ) );

		ExternalTrustStore.Loaded loaded = ExternalTrustStore.load( path, "changeit" );
		assertThat( loaded.existed() ).isTrue();
		assertThat( loaded.type() ).isEqualTo( "PKCS12" );

		var entries = ExternalTrustStore.list( path, "changeit" );
		assertThat( entries ).hasSize( 1 );
		assertThat( entries.get( 0 ).alias() ).ignoringCase().isEqualTo( alias );
		assertThat( entries.get( 0 ).certificate() ).isEqualTo( realCertificates[ 0 ] );
	}

	/**
	 * Verifies that adding the same certificate twice leaves one entry rather than two, which is
	 * what makes a repeated install idempotent.
	 */
	@Test
	@DisplayName( "Adding the same certificate twice keeps one entry" )
	public void testAddIsIdempotent( @TempDir Path tempDir ) {
		assumeCertificates();

		Path							path	= tempDir.resolve( "store.p12" );
		Map<String, X509Certificate>	entries	= Map.of( CertificateUtil.alias( realCertificates[ 0 ] ), realCertificates[ 0 ] );

		ExternalTrustStore.add( path, "changeit", entries );
		ExternalTrustStore.add( path, "changeit", entries );

		assertThat( ExternalTrustStore.list( path, "changeit" ) ).hasSize( 1 );
	}

	/**
	 * Verifies that a JKS store is recognised from its magic number, and that adding through the
	 * store keeps it a JKS file. Rewriting it as PKCS12 would silently convert a store the operator
	 * owns, because the JVM default keystore type is PKCS12.
	 */
	@Test
	@DisplayName( "A JKS store is detected and written back as JKS" )
	public void testJksTypeDetection( @TempDir Path tempDir ) throws Exception {
		assumeCertificates();

		Path		path	= tempDir.resolve( "store.jks" );
		KeyStore	jks		= KeyStore.getInstance( "JKS" );
		jks.load( null, null );
		jks.setCertificateEntry( "probe", realCertificates[ 0 ] );
		try ( OutputStream output = Files.newOutputStream( path ) ) {
			jks.store( output, "changeit".toCharArray() );
		}

		assertThat( ExternalTrustStore.load( path, "changeit" ).type() ).isEqualTo( "JKS" );

		ExternalTrustStore.add( path, "changeit", Map.of( "second", realCertificates[ realCertificates.length - 1 ] ) );

		assertThat( ExternalTrustStore.load( path, "changeit" ).type() ).isEqualTo( "JKS" );
		assertThat( ExternalTrustStore.list( path, "changeit" ) ).hasSize( 2 );
	}

	/**
	 * Verifies that the wrong password is reported rather than swallowed, so a misconfigured store
	 * says so instead of appearing empty.
	 */
	@Test
	@DisplayName( "A wrong password is reported" )
	public void testWrongPassword( @TempDir Path tempDir ) {
		assumeCertificates();

		Path path = tempDir.resolve( "store.p12" );
		ExternalTrustStore.add( path, "changeit", Map.of( CertificateUtil.alias( realCertificates[ 0 ] ), realCertificates[ 0 ] ) );

		assertThrows( BoxRuntimeException.class, () -> ExternalTrustStore.load( path, "notthepassword" ) );
	}

	/**
	 * Verifies that a store written by the install flow produces a trust manager that accepts the
	 * certificate it holds, which is the contract the composite relies on.
	 */
	@Test
	@DisplayName( "A populated store yields a usable trust manager" )
	public void testStoreYieldsTrustManager( @TempDir Path tempDir ) throws Exception {
		assumeCertificates();

		Path			path	= tempDir.resolve( "store.p12" );
		X509Certificate	cert	= realCertificates[ 0 ];
		ExternalTrustStore.add( path, "changeit", Map.of( CertificateUtil.alias( cert ), cert ) );

		List<X509TrustManager>	managers	= new ArrayList<>();
		TrustManagerFactory		factory		= TrustManagerFactory.getInstance( TrustManagerFactory.getDefaultAlgorithm() );
		factory.init( ExternalTrustStore.load( path, "changeit" ).keyStore() );
		for ( TrustManager candidate : factory.getTrustManagers() ) {
			if ( candidate instanceof X509TrustManager x509 ) {
				managers.add( x509 );
			}
		}

		assertThat( managers ).hasSize( 1 );
		List<X509Certificate> issuers = Arrays.asList( managers.get( 0 ).getAcceptedIssuers() );
		assertThat( issuers ).isNotEmpty();
		// The stored certificate is one of the accepted issuers.
		assertThat( issuers ).contains( cert );
	}

	/**
	 * Verifies that the empty in-memory store used before anything is installed reports no entries
	 * rather than failing.
	 */
	@Test
	@DisplayName( "An absent store yields an empty keystore" )
	public void testEmptyKeystore( @TempDir Path tempDir ) throws Exception {
		ExternalTrustStore.Loaded loaded = ExternalTrustStore.load( tempDir.resolve( "absent.p12" ), null );
		assertThat( loaded.keyStore() ).isNotNull();
		assertThat( loaded.keyStore().aliases().hasMoreElements() ).isFalse();
	}

	/**
	 * Verifies that a certificate file given as the store is read into memory and trusted, rather than
	 * being rejected. A user handed a single .cer should not have to convert it first.
	 */
	@Test
	@DisplayName( "A certificate file is accepted as the store" )
	public void testCertificateFileAccepted( @TempDir Path tempDir ) {
		Path						pem		= TestCertificates.exportPem( tempDir.resolve( "corp-ca.cer" ), "cert-file-probe" );

		ExternalTrustStore.Loaded	loaded	= ExternalTrustStore.load( pem, "changeit" );

		assertThat( loaded.existed() ).isTrue();
		assertThat( loaded.certificateFile() ).isTrue();
		assertThat( ExternalTrustStore.list( pem, "changeit" ) ).hasSize( 1 );
		assertThat( ExternalTrustStore.list( pem, "changeit" ).get( 0 ).certificate().getSubjectX500Principal().getName() )
		    .contains( "cert-file-probe" );
	}

	/**
	 * Verifies that a certificate file costs nothing to read, so the password is irrelevant to it.
	 */
	@Test
	@DisplayName( "A certificate file needs no password" )
	public void testCertificateFileNeedsNoPassword( @TempDir Path tempDir ) {
		Path pem = TestCertificates.exportPem( tempDir.resolve( "corp-ca.cer" ), "cert-file-probe" );

		assertThat( ExternalTrustStore.load( pem, null ).certificateFile() ).isTrue();
		assertThat( ExternalTrustStore.load( pem, "anything" ).certificateFile() ).isTrue();
	}

	/**
	 * Verifies that adding to a certificate file is refused, and that the file is left exactly as it was.
	 * A certificate is not a store, so writing one there would replace the operator's certificate with a
	 * keystore they did not ask for.
	 *
	 * @throws Exception If the file cannot be read back.
	 */
	@Test
	@DisplayName( "Adding to a certificate file is refused and leaves it untouched" )
	public void testAddToCertificateFileRefused( @TempDir Path tempDir ) throws Exception {
		Path				pem			= TestCertificates.exportPem( tempDir.resolve( "corp-ca.cer" ), "add-refused-probe" );
		String				original	= Files.readString( pem );

		BoxRuntimeException	thrown		= assertThrows(
		    BoxRuntimeException.class,
		    () -> ExternalTrustStore.add( pem, "changeit", Map.of( "extra", jvmDefaultCertificate() ) )
		);

		assertThat( thrown.getMessage() ).contains( "holds a certificate rather than a trust store" );
		// Unchanged, so the certificate the operator supplied is still there in the form they supplied it.
		assertThat( Files.readString( pem ) ).isEqualTo( original );
		assertThat( ExternalTrustStore.list( pem, "changeit" ) ).hasSize( 1 );
	}

	/**
	 * Verifies that a file which is neither a keystore nor a certificate reports both possibilities and
	 * the underlying cause, instead of only blaming the password.
	 */
	@Test
	@DisplayName( "An unusable file reports both possibilities" )
	public void testUnusableFileMessage( @TempDir Path tempDir ) throws Exception {
		Path junk = tempDir.resolve( "not-a-store.bin" );
		Files.writeString( junk, "this is neither a keystore nor a certificate" );

		BoxRuntimeException thrown = assertThrows(
		    BoxRuntimeException.class,
		    () -> ExternalTrustStore.load( junk, "changeit" )
		);

		assertThat( thrown.getMessage() ).contains( "neither a keystore" );
		assertThat( thrown.getMessage() ).contains( "nor a certificate" );
		assertThat( thrown.getMessage() ).contains( "check the configured password" );
	}

	/**
	 * Verifies that a JKS store given as a certificate would not be mistaken for one, and still loads as a
	 * keystore. Guards the detection order: a keystore must win over the certificate fallback.
	 */
	@Test
	@DisplayName( "A keystore is not mistaken for a certificate file" )
	public void testKeystoreNotTreatedAsCertificate( @TempDir Path tempDir ) throws Exception {
		Path store = tempDir.resolve( "real.p12" );
		ExternalTrustStore.add( store, "changeit", Map.of( "probe", jvmDefaultCertificate() ) );

		ExternalTrustStore.Loaded loaded = ExternalTrustStore.load( store, "changeit" );

		assertThat( loaded.certificateFile() ).isFalse();
		assertThat( loaded.existed() ).isTrue();
	}

	/**
	 * Verifies that a certificate can be removed by the alias it is stored under, that the certificate is
	 * returned, and that the store is written back without it yet remains a readable store.
	 *
	 * @param tempDir The directory for the store.
	 *
	 * @throws Exception If the store cannot be read back.
	 */
	@Test
	@DisplayName( "Removing by alias deletes the certificate and returns it" )
	public void testRemoveByAlias( @TempDir Path tempDir ) throws Exception {
		assumeCertificates();

		Path	path	= tempDir.resolve( "remove-alias.p12" );
		String	alias	= CertificateUtil.alias( realCertificates[ 0 ] );
		ExternalTrustStore.add( path, "changeit", Map.of( alias, realCertificates[ 0 ] ) );

		ExternalTrustStore.Entry removed = ExternalTrustStore.remove( path, "changeit", alias );

		assertThat( removed ).isNotNull();
		assertThat( removed.alias() ).ignoringCase().isEqualTo( alias );
		assertThat( removed.certificate() ).isEqualTo( realCertificates[ 0 ] );
		assertThat( ExternalTrustStore.list( path, "changeit" ) ).isEmpty();
		// An emptied store is still a store, not a missing file.
		assertThat( ExternalTrustStore.load( path, "changeit" ).existed() ).isTrue();
	}

	/**
	 * Verifies that a certificate can be removed by any of its fingerprints: SHA-256 or SHA-1, in upper or
	 * lower case, with the spaces or colons fingerprints are usually displayed with, or with none. This is
	 * what lets a caller remove a certificate using whatever the listing reported.
	 *
	 * @param tempDir The directory for the stores.
	 */
	@Test
	@DisplayName( "Removing by fingerprint accepts SHA-256 or SHA-1 in any case and separator style" )
	public void testRemoveByFingerprint( @TempDir Path tempDir ) {
		assumeCertificates();

		X509Certificate	certificate	= realCertificates[ 0 ];
		String			alias		= CertificateUtil.alias( certificate );
		String			sha256		= CertificateUtil.fingerprintSha256( certificate );
		String			sha256Bare	= sha256.replace( " ", "" );
		String			sha1Bare	= CertificateUtil.fingerprintSha1( certificate ).replace( " ", "" ).toLowerCase();

		// The SHA-1 fingerprint in a mixed-case, colon-separated style, as other tools display it.
		StringBuilder	sha1Colons	= new StringBuilder();
		for ( int i = 0; i < sha1Bare.length(); i += 2 ) {
			if ( sha1Colons.length() > 0 ) {
				sha1Colons.append( ':' );
			}
			String pair = sha1Bare.substring( i, i + 2 );
			sha1Colons.append( ( i / 2 ) % 2 == 0 ? pair.toUpperCase() : pair );
		}

		List<String> variants = List.of(
		    alias,
		    alias.toUpperCase(),
		    sha256,
		    sha256Bare.toLowerCase(),
		    sha1Bare,
		    sha1Bare.toUpperCase(),
		    sha1Colons.toString()
		);

		for ( int i = 0; i < variants.size(); i++ ) {
			Path	path	= tempDir.resolve( "fingerprint-" + i + ".p12" );
			String	variant	= variants.get( i );
			ExternalTrustStore.add( path, "changeit", Map.of( alias, certificate ) );

			ExternalTrustStore.Entry removed = ExternalTrustStore.remove( path, "changeit", variant );

			assertThat( removed ).isNotNull();
			assertThat( removed.certificate() ).isEqualTo( certificate );
			assertThat( ExternalTrustStore.list( path, "changeit" ) ).isEmpty();
		}
	}

	/**
	 * Verifies that removing something the store does not hold reports nothing removed and leaves the
	 * store exactly as it was. Also covers a store that does not exist.
	 *
	 * @param tempDir The directory for the store.
	 */
	@Test
	@DisplayName( "Removing an unknown alias returns null and leaves the store untouched" )
	public void testRemoveUnknownAlias( @TempDir Path tempDir ) {
		assumeCertificates();

		// A store that does not exist: nothing to remove, nothing created.
		Path missing = tempDir.resolve( "missing.p12" );
		assertThat( ExternalTrustStore.remove( missing, "changeit", "anything" ) ).isNull();
		assertThat( Files.notExists( missing ) ).isTrue();

		Path	path	= tempDir.resolve( "untouched.p12" );
		String	alias	= CertificateUtil.alias( realCertificates[ 0 ] );
		byte[]	before	= null;
		ExternalTrustStore.add( path, "changeit", Map.of( alias, realCertificates[ 0 ] ) );
		try {
			before = Files.readAllBytes( path );
		} catch ( Exception e ) {
			throw new AssertionError( "Unable to read the store back", e );
		}

		assertThat( ExternalTrustStore.remove( path, "changeit", "no-such-alias" ) ).isNull();

		try {
			assertThat( Files.readAllBytes( path ) ).isEqualTo( before );
		} catch ( Exception e ) {
			throw new AssertionError( "Unable to read the store back", e );
		}
		assertThat( ExternalTrustStore.list( path, "changeit" ) ).hasSize( 1 );
	}

	/**
	 * Verifies that removing from a certificate file is refused and the file is untouched, for the same
	 * reason adding to one is: writing a keystore over it would replace the operator's certificate.
	 *
	 * @param tempDir The directory for the certificate file.
	 *
	 * @throws Exception If the file cannot be read back.
	 */
	@Test
	@DisplayName( "Removing from a certificate file is refused and leaves it untouched" )
	public void testRemoveFromCertificateFileRefused( @TempDir Path tempDir ) throws Exception {
		Path				pem			= TestCertificates.exportPem( tempDir.resolve( "corp-ca.cer" ), "remove-refused-probe" );
		String				original	= Files.readString( pem );

		BoxRuntimeException	thrown		= assertThrows(
		    BoxRuntimeException.class,
		    () -> ExternalTrustStore.remove( pem, "changeit", CertificateUtil.alias( jvmDefaultCertificate() ) )
		);

		assertThat( thrown.getMessage() ).contains( "holds a certificate rather than a trust store" );
		assertThat( Files.readString( pem ) ).isEqualTo( original );
	}

	/**
	 * Skips a test when the JVM default trust store yielded no certificates to work with.
	 */
	private static void assumeCertificates() {
		Assumptions.assumeTrue( realCertificates.length > 0, "The JVM default trust store is empty" );
	}

	/**
	 * Reads a certificate the JVM default store trusts.
	 *
	 * @return A certificate from the JVM default trust store.
	 */
	private static X509Certificate jvmDefaultCertificate() {
		try {
			javax.net.ssl.TrustManagerFactory factory = javax.net.ssl.TrustManagerFactory.getInstance(
			    javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm() );
			factory.init( ( KeyStore ) null );
			for ( javax.net.ssl.TrustManager manager : factory.getTrustManagers() ) {
				if ( manager instanceof javax.net.ssl.X509TrustManager x509 ) {
					X509Certificate[] issuers = x509.getAcceptedIssuers();
					Assumptions.assumeTrue( issuers.length > 0, "The JVM default trust store is empty" );
					return issuers[ 0 ];
				}
			}
		} catch ( Exception e ) {
			throw new AssertionError( "Unable to read the JVM default trust store", e );
		}
		throw new AssertionError( "The JVM default trust store supplied no X509 trust manager" );
	}
}
