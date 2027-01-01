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

import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;

import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * Formatting helpers for certificate material. Kept in one place so the textual forms the
 * certificate BIFs return are defined once.
 */
public class CertificateUtil {

	/**
	 * The digest algorithm used for the SHA-1 fingerprint.
	 */
	public static final String	SHA1	= "SHA-1";

	/**
	 * The digest algorithm used for the SHA-256 fingerprint.
	 */
	public static final String	SHA256	= "SHA-256";

	/**
	 * Uppercase hexadecimal digits, indexed by the low nibble of a byte. A table rather than
	 * {@code String.format} because hex rendering happens once per byte per certificate, and formatting
	 * parses the format string every time.
	 */
	private static final char[]	HEX		= "0123456789ABCDEF".toCharArray();

	/**
	 * Utility class; not instantiable.
	 */
	private CertificateUtil() {
		// Static helpers only
	}

	/**
	 * Computes the SHA-256 fingerprint of a certificate.
	 *
	 * @param certificate The certificate to fingerprint.
	 *
	 * @return Uppercase hexadecimal pairs separated by single spaces.
	 *
	 * @throws BoxRuntimeException If the certificate cannot be encoded or the digest is unavailable.
	 */
	public static String fingerprintSha256( X509Certificate certificate ) {
		return fingerprint( certificate, SHA256 );
	}

	/**
	 * Computes the SHA-1 fingerprint of a certificate.
	 *
	 * @param certificate The certificate to fingerprint.
	 *
	 * @return Uppercase hexadecimal pairs separated by single spaces.
	 *
	 * @throws BoxRuntimeException If the certificate cannot be encoded or the digest is unavailable.
	 */
	public static String fingerprintSha1( X509Certificate certificate ) {
		return fingerprint( certificate, SHA1 );
	}

	/**
	 * Computes a fingerprint using the requested digest algorithm.
	 *
	 * @param certificate The certificate to fingerprint.
	 * @param algorithm   The digest algorithm name, such as {@code SHA-256}.
	 *
	 * @return Uppercase hexadecimal pairs separated by single spaces.
	 *
	 * @throws BoxRuntimeException If the certificate cannot be encoded or the digest is unavailable.
	 */
	public static String fingerprint( X509Certificate certificate, String algorithm ) {
		return toSpacedHex( digest( certificate, algorithm ) );
	}

	/**
	 * Builds the keystore alias used for a certificate. Keying on the SHA-256 fingerprint makes a
	 * repeat install of the same certificate overwrite its own entry instead of adding a second.
	 *
	 * @param certificate The certificate to alias.
	 *
	 * @return The lowercase, unseparated SHA-256 fingerprint.
	 *
	 * @throws BoxRuntimeException If the certificate cannot be encoded or the digest is unavailable.
	 */
	public static String alias( X509Certificate certificate ) {
		return fingerprintSha256Compact( certificate );
	}

	/**
	 * Computes the SHA-256 fingerprint of a certificate in compact form: lowercase hexadecimal without
	 * separators, which is the form used for the keystore alias and for logs.
	 *
	 * @param certificate The certificate to fingerprint.
	 *
	 * @return The lowercase, unseparated SHA-256 fingerprint.
	 *
	 * @throws BoxRuntimeException If the certificate cannot be encoded or the digest is unavailable.
	 */
	public static String fingerprintSha256Compact( X509Certificate certificate ) {
		return toCompactHex( digest( certificate, SHA256 ) );
	}

	/**
	 * Computes a certificate's digest.
	 *
	 * @param certificate The certificate to digest.
	 * @param algorithm   The digest algorithm name.
	 *
	 * @return The raw digest bytes.
	 *
	 * @throws BoxRuntimeException If the certificate cannot be encoded or the digest is unavailable.
	 */
	private static byte[] digest( X509Certificate certificate, String algorithm ) {
		try {
			return MessageDigest.getInstance( algorithm ).digest( certificate.getEncoded() );
		} catch ( NoSuchAlgorithmException | CertificateEncodingException e ) {
			throw new BoxRuntimeException( "Unable to compute the " + algorithm + " fingerprint of the certificate", e );
		}
	}

	/**
	 * Renders a certificate serial number the way certificate viewers do: big-endian bytes as
	 * uppercase hexadecimal pairs separated by single spaces.
	 *
	 * @param certificate The certificate to read.
	 *
	 * @return The serial number in space-separated hexadecimal.
	 */
	public static String serialNumber( X509Certificate certificate ) {
		BigInteger serial = certificate.getSerialNumber();
		// toByteArray() already produces the big-endian, minimally encoded, signed form, which is
		// the DER INTEGER encoding of a positive serial number.
		return toSpacedHex( serial.toByteArray() );
	}

	/**
	 * Renders bytes as uppercase hexadecimal pairs separated by single spaces.
	 *
	 * @param bytes The bytes to render.
	 *
	 * @return The rendered hexadecimal, or an empty string when there are no bytes.
	 */
	public static String toSpacedHex( byte[] bytes ) {
		char[]	rendered	= new char[ bytes.length * 3 ];
		int		position	= 0;
		for ( int i = 0; i < bytes.length; i++ ) {
			if ( i > 0 ) {
				rendered[ position++ ] = ' ';
			}
			int value = bytes[ i ] & 0xFF;
			rendered[ position++ ]	= HEX[ value >>> 4 ];
			rendered[ position++ ]	= HEX[ value & 0x0F ];
		}
		// Sized for the widest case and cut to what was written: a single byte has no separator, so the
		// array is one character longer than the result.
		return new String( rendered, 0, position );
	}

	/**
	 * Renders bytes as lowercase hexadecimal with no separators, which is the form used for aliases.
	 *
	 * @param bytes The bytes to render.
	 *
	 * @return The compact lowercase hexadecimal.
	 */
	public static String toCompactHex( byte[] bytes ) {
		char[]	rendered	= new char[ bytes.length * 2 ];
		int		position	= 0;
		for ( int i = 0; i < bytes.length; i++ ) {
			int value = bytes[ i ] & 0xFF;
			rendered[ position++ ]	= Character.toLowerCase( HEX[ value >>> 4 ] );
			rendered[ position++ ]	= Character.toLowerCase( HEX[ value & 0x0F ] );
		}
		return new String( rendered );
	}

	/**
	 * Reports whether a certificate is self-signed, by comparing its subject and issuer. This is
	 * the practical test for a root: it avoids parsing the name constraints of a signature.
	 *
	 * @param certificate The certificate to test.
	 *
	 * @return True when the subject and issuer are the same principal.
	 */
	public static boolean isSelfSigned( X509Certificate certificate ) {
		return certificate.getSubjectX500Principal().equals( certificate.getIssuerX500Principal() );
	}
}
