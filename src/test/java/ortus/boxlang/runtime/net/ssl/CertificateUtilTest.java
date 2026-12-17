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

import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.Locale;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests certificate formatting helpers against real certificates borrowed from the JVM default
 * trust store.
 */
public class CertificateUtilTest {

	/**
	 * Certificates taken from the JVM default trust store, so the formatting helpers are exercised
	 * against real encoded certificates.
	 */
	private static X509Certificate[] realCertificates;

	/**
	 * Reads certificates from the JVM default trust store.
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
	 * Verifies the byte rendering: uppercase hexadecimal pairs, single space separated, empty for
	 * no input.
	 *
	 * @param expected The expected rendering.
	 * @param hexBytes The input bytes in hexadecimal.
	 */
	@ParameterizedTest
	@DisplayName( "Bytes render as uppercase space separated hexadecimal" )
	@CsvSource( {
	    "'00 AB 0F', '00AB0F'",
	    "'FF', 'FF'",
	    "'0A 0A', '0A0A'",
	    "'', ''"
	} )
	public void testToSpacedHex( String expected, String hexBytes ) {
		assertThat( CertificateUtil.toSpacedHex( fromHex( hexBytes ) ) ).isEqualTo( expected );
	}

	/**
	 * Verifies that the SHA-256 fingerprint is the digest of the encoded certificate, rendered as
	 * uppercase space separated pairs. This is the form a certificate viewer shows.
	 */
	@Test
	@DisplayName( "The SHA-256 fingerprint matches an independent digest" )
	public void testFingerprintSha256() throws Exception {
		assumeCertificates();

		X509Certificate	certificate	= realCertificates[ 0 ];
		String			expected	= CertificateUtil.toSpacedHex( MessageDigest.getInstance( "SHA-256" ).digest( certificate.getEncoded() ) );

		assertThat( CertificateUtil.fingerprintSha256( certificate ) ).isEqualTo( expected );
		// 32 bytes, three characters each, one separator fewer.
		assertThat( CertificateUtil.fingerprintSha256( certificate ) ).hasLength( 95 );
	}

	/**
	 * Verifies that the SHA-1 fingerprint is the digest of the encoded certificate and is rendered
	 * the same way, since that is the thumbprint certificate dialogs show.
	 */
	@Test
	@DisplayName( "The SHA-1 fingerprint matches an independent digest" )
	public void testFingerprintSha1() throws Exception {
		assumeCertificates();

		X509Certificate	certificate	= realCertificates[ 0 ];
		String			expected	= CertificateUtil.toSpacedHex( MessageDigest.getInstance( "SHA-1" ).digest( certificate.getEncoded() ) );

		assertThat( CertificateUtil.fingerprintSha1( certificate ) ).isEqualTo( expected );
		// 20 bytes, three characters each, one separator fewer.
		assertThat( CertificateUtil.fingerprintSha1( certificate ) ).hasLength( 59 );
	}

	/**
	 * Verifies that the alias is the SHA-256 fingerprint with the separators removed and lowercased,
	 * so an alias is stable and usable as a keystore key.
	 */
	@Test
	@DisplayName( "The alias is the unseparated lowercase fingerprint" )
	public void testAlias() {
		assumeCertificates();

		X509Certificate	certificate	= realCertificates[ 0 ];
		String			fingerprint	= CertificateUtil.fingerprintSha256( certificate );

		assertThat( CertificateUtil.alias( certificate ) ).isEqualTo( fingerprint.replace( " ", "" ).toLowerCase( Locale.ROOT ) );
		assertThat( CertificateUtil.alias( certificate ) ).hasLength( 64 );
	}

	/**
	 * Verifies that a serial number is rendered as unsigned hexadecimal. A signed rendering would
	 * show a leading minus or an extra zero byte, neither of which matches a certificate viewer.
	 */
	@Test
	@DisplayName( "A serial number renders as unsigned hexadecimal" )
	public void testSerialNumber() {
		assumeCertificates();

		for ( X509Certificate certificate : realCertificates ) {
			String serial = CertificateUtil.serialNumber( certificate );
			assertThat( serial ).doesNotContain( "-" );
			assertThat( serial ).matches( "[0-9A-F ]+" );
			assertThat( serial ).isEqualTo( CertificateUtil.toSpacedHex( certificate.getSerialNumber().toByteArray() ) );
		}
	}

	/**
	 * Verifies that the self-signed test agrees with a direct comparison of the subject and issuer
	 * principals across every certificate in the store, so the helper cannot be inverted.
	 */
	@Test
	@DisplayName( "The self-signed test agrees with a principal comparison" )
	public void testIsSelfSigned() {
		assumeCertificates();

		long expected = 0;
		for ( X509Certificate certificate : realCertificates ) {
			if ( certificate.getSubjectX500Principal().equals( certificate.getIssuerX500Principal() ) ) {
				expected++;
			}
		}

		long actual = 0;
		for ( X509Certificate certificate : realCertificates ) {
			if ( CertificateUtil.isSelfSigned( certificate ) ) {
				actual++;
			}
		}

		assertThat( actual ).isEqualTo( expected );
	}

	/**
	 * Skips a test when the JVM default trust store yielded no certificates to work with.
	 */
	private static void assumeCertificates() {
		Assumptions.assumeTrue( realCertificates.length > 0, "The JVM default trust store is empty" );
	}

	/**
	 * Parses a hexadecimal string into bytes, for the rendering tests.
	 *
	 * @param hex The hexadecimal text, without separators.
	 *
	 * @return The decoded bytes.
	 */
	private static byte[] fromHex( String hex ) {
		if ( hex == null || hex.isEmpty() ) {
			return new byte[ 0 ];
		}
		byte[] bytes = new byte[ hex.length() / 2 ];
		for ( int i = 0; i < bytes.length; i++ ) {
			bytes[ i ] = ( byte ) Integer.parseInt( hex.substring( i * 2, i * 2 + 2 ), 16 );
		}
		return bytes;
	}
}
