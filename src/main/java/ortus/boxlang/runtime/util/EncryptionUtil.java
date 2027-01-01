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
package ortus.boxlang.runtime.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectOutputStream;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.InvalidAlgorithmParameterException;
import java.security.InvalidKeyException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.AlgorithmParameterSpec;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.NamedParameterSpec;
import java.security.spec.InvalidKeySpecException;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.regex.Pattern;

import javax.crypto.BadPaddingException;
import javax.crypto.Cipher;
import javax.crypto.IllegalBlockSizeException;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.NoSuchPaddingException;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.ShortBufferException;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.PBEParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.dynamic.casters.StringCaster;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.exceptions.BoxIOException;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.util.conversion.ObjectMarshaller;

/**
 * A utility class for encryption and encoding
 */
public final class EncryptionUtil {

	/**
	 * The default secure random number instance
	 */
	private final static SecureRandom									secureRandom					= new SecureRandom();

	/**
	 * The default algorithm to use
	 */
	public static final String											DEFAULT_HASH_ALGORITHM			= "MD5";

	/**
	 * The number of bytes read at a time when hashing a file, so a file of any size is hashed in constant memory.
	 */
	public static final int												FILE_HASH_BUFFER_SIZE			= 65536;

	/**
	 * Default encryption algorithm
	 */
	public static final String											DEFAULT_ENCRYPTION_ALGORITHM	= "AES";

	/**
	 * Default encryption algorithm
	 */
	public static final String											DEFAULT_ENCRYPTION_ENCODING		= "UU";

	/**
	 * Default key size
	 */
	public static final int												DEFAULT_ENCRYPTION_KEY_SIZE		= 256;

	/**
	 * The default encoding to use
	 */
	public static final String											DEFAULT_CHARSET					= StandardCharsets.UTF_8.name();

	/**
	 * Default iterations to perform during encryption - the minimum recomended by NIST
	 */
	public final static int												DEFAULT_ENCRYPTION_ITERATIONS	= 1000;

	/**
	 * The IV size required by FBMA algorithms
	 */
	public static final int												FBMA_IV_SIZE					= 16;

	/**
	 * Base64 validation methods
	 */
	private static final String											BASE_64_REGEX_PATTERN			= "^([A-Za-z0-9+/]{4})*([A-Za-z0-9+/]{3}=|[A-Za-z0-9+/]{2}==)?$";
	private static final Pattern										BASE_64_PATTERN					= Pattern.compile( BASE_64_REGEX_PATTERN );

	/**
	 * Threadsafe instances of Random and Secure random instances which are used by the getRandom method
	 */
	private static ConcurrentHashMap<Key, Random>						randomStore						= new ConcurrentHashMap<Key, Random>();

	/**
	 * Quick 64 bit hash properties
	 */
	private static final long[]											byteTable						= generateHashLookupTable();
	private static final long											HSTART							= 0xBB40E64DA205B064L;
	private static final long											HMULT							= 7664345821815920749L;

	/**
	 * Supported key algorithms
	 * <a href="https://docs.oracle.com/en/java/javase/17/docs/specs/security/standard-names.html#keyfactory-algorithms">key factory algorithms</a>
	 */
	public static final IStruct											KEY_ALGORITHMS					= Struct.of(
	    Key.of( "AES" ), "AES",
	    Key.of( "ARCFOUR" ), "ARCFOUR",
	    Key.of( "Blowfish" ), "Blowfish",
	    Key.of( "ChaCha20" ), "ChaCha20",
	    Key.of( "DES" ), "DES",
	    Key.of( "DESede" ), "DESede",
	    Key.of( "HmacMD5" ), "HmacMD5",
	    Key.of( "HmacSHA1" ), "HmacSHA1",
	    Key.of( "HmacSHA224" ), "HmacSHA224",
	    Key.of( "HmacSHA256" ), "HmacSHA256",
	    Key.of( "HmacSHA384" ), "HmacSHA384",
	    Key.of( "HmacSHA512" ), "HmacSHA512",
	    Key.of( "HmacSHA3-224" ), "HmacSHA3-224",
	    Key.of( "HmacSHA3-256" ), "HmacSHA3-256",
	    Key.of( "HmacSHA3-384" ), "HmacSHA3-384",
	    Key.of( "HmacSHA3-512" ), "HmacSHA3-512"
	);

	/**
	 * Allowed key pair algorithms, mapped to the canonical JDK name. A Struct, so lookups are case-insensitive.
	 */
	public static final IStruct											KEY_PAIR_ALGORITHMS				= Struct.of(
	    Key.of( "Ed25519" ), "Ed25519",
	    Key.of( "Ed448" ), "Ed448",
	    Key.of( "X25519" ), "X25519",
	    Key.of( "X448" ), "X448",
	    Key.of( "RSA" ), "RSA",
	    Key.of( "EC" ), "EC"
	);

	/**
	 * Allowed EC curves, mapped to the canonical JDK name. A Struct, so lookups are case-insensitive.
	 */
	public static final IStruct											EC_CURVES						= Struct.of(
	    Key.of( "secp256r1" ), "secp256r1",
	    Key.of( "secp384r1" ), "secp384r1",
	    Key.of( "secp521r1" ), "secp521r1"
	);
	public static final List<Integer>									RSA_KEY_SIZES					= List.of( 2048, 3072, 4096 );
	public static final int												DEFAULT_RSA_KEY_SIZE			= 2048;
	public static final String											DEFAULT_EC_CURVE				= "secp256r1";

	private static final String											PEM_PRIVATE_HEADER				= "-----BEGIN PRIVATE KEY-----\n";
	private static final String											PEM_PRIVATE_FOOTER				= "\n-----END PRIVATE KEY-----\n";
	private static final String											PEM_PUBLIC_HEADER				= "-----BEGIN PUBLIC KEY-----\n";
	private static final String											PEM_PUBLIC_FOOTER				= "\n-----END PUBLIC KEY-----\n";
	private static final int											PEM_LINE_LENGTH					= 64;
	private static final byte[]											PEM_LINE_SEPARATOR				= { '\n' };
	private static final String											ERR_KEY_PAIR_ALGORITHM			= "The key pair algorithm [%s] is not supported. Valid algorithms are: %s.";
	private static final String											ERR_KEY_PAIR_KEYSIZE_ARG		= "The keySize argument only applies to RSA, not [%s].";
	private static final String											ERR_KEY_PAIR_CURVE_ARG			= "The curve argument only applies to EC, not [%s].";
	private static final String											ERR_KEY_PAIR_KEYSIZE			= "The RSA keySize [%d] is not supported. Valid sizes are: %s.";
	private static final String											ERR_KEY_PAIR_CURVE				= "The EC curve [%s] is not supported. Valid curves are: %s.";
	private static final String											ERR_KEY_PAIR_GENERATE			= "Could not generate a [%s] key pair.";

	/**
	 * Algorithms that signatureCreate() and signatureVerify() accept, mapped to the canonical JDK name. A Struct, so lookups are
	 * case-insensitive.
	 */
	public static final IStruct											SIGNATURE_ALGORITHMS			= Struct.of(
	    Key.of( "Ed25519" ), "Ed25519",
	    Key.of( "Ed448" ), "Ed448"
	);

	/**
	 * The signature algorithm used when none is given.
	 */
	public static final String											DEFAULT_SIGNATURE_ALGORITHM		= "Ed25519";

	/**
	 * The output encodings that signatureCreate() accepts: binary, base64 or hex.
	 */
	public static final List<String>									SIGNATURE_ENCODINGS				= List.of( "binary", "base64", "hex" );

	/**
	 * Matches a string made only of hexadecimal digits, used to tell a hex signature from a base64 one.
	 */
	private static final Pattern										HEX_STRING						= Pattern.compile( "^[0-9a-fA-F]+$" );

	/**
	 * Matches the PEM armor lines and all whitespace, removed to leave the Base64 DER body of a key.
	 */
	private static final Pattern										PEM_ARMOR						= Pattern.compile( "-----(BEGIN|END)[^-]*-----|\\s+" );

	/**
	 * The exception type thrown when a signature key cannot be read or does not fit the algorithm.
	 */
	public static final String											ERR_TYPE_INVALID_KEY			= "InvalidKey";

	/**
	 * The exception type thrown for a signature algorithm that is not supported.
	 */
	public static final String											ERR_TYPE_UNSUPPORTED_ALGORITHM	= "UnsupportedAlgorithm";

	/**
	 * The exception type thrown for an invalid argument, such as an unknown signature encoding.
	 */
	public static final String											ERR_TYPE_INVALID_ARGUMENT		= "InvalidArgument";

	/**
	 * Message for an unsupported signature algorithm: the name given, then the valid names.
	 */
	private static final String											ERR_SIGNATURE_ALGORITHM			= "The signature algorithm [%s] is not supported. Valid algorithms are: %s.";

	/**
	 * Message for an unsupported signature encoding: the name given, then the valid names.
	 */
	private static final String											ERR_SIGNATURE_ENCODING			= "The signature encoding [%s] is not supported. Valid encodings are: %s.";

	/**
	 * Message for a key that cannot be read: private or public, then the algorithm.
	 */
	private static final String											ERR_SIGNATURE_KEY				= "The %s key is not a valid [%s] key. Use the PEM or Base64 DER value from generateKeyPair().";

	/**
	 * Cache of initialized key pair generators, keyed by algorithm plus size or curve
	 */
	private static final ConcurrentHashMap<String, KeyPairGenerator>	keyPairGenerators				= new ConcurrentHashMap<>();

	/**
	 * URL Encoding properties
	 */
	public static final String											URL_SPACE						= "%20";
	public static final String											URL_PLUS_REGEX					= "\\+";

	/**
	 * Performs a hash of an object using the default algorithm
	 *
	 * @param object The object to be hashed
	 *
	 * @return returns the hashed string
	 */
	public static String hash( Object object ) {
		return hash( object, DEFAULT_HASH_ALGORITHM );
	}

	/**
	 * Performs a hash of an object using a supported algorithm
	 *
	 * @param object    The object to be hashed
	 * @param algorithm The supported {@link java.security.MessageDigest } algorithm (case-insensitive)
	 *
	 * @return returns the hashed string
	 */
	public static String hash( Object object, String algorithm ) {
		if ( object instanceof byte[] ) {
			return hash( ( byte[] ) object, algorithm, 1 );
		} else {
			return hash( object.toString().getBytes(), algorithm, 1 );
		}
	}

	/**
	 * Iterative hash of a byte array
	 *
	 * @param byteArray
	 * @param algorithm
	 * @param iterations
	 *
	 * @return
	 */
	public static String hash( byte[] byteArray, String algorithm, int iterations ) {
		String result = null;
		try {
			MessageDigest md = MessageDigest.getInstance( algorithm.toUpperCase() );
			for ( int i = 0; i < iterations; i++ ) {
				try {
					md.reset();
					MessageDigest mdc = ( MessageDigest ) md.clone();
					mdc.update( byteArray );
					byte[] digest = mdc.digest();
					byteArray	= digest;
					result		= digestToString( digest );
				} catch ( CloneNotSupportedException e ) {
					throw new BoxRuntimeException(
					    String.format(
					        "The clone operation is not supported using the algorithm [%s].",
					        algorithm.toUpperCase()
					    )
					);
				}
			}
		} catch ( NoSuchAlgorithmException e ) {
			throw new BoxRuntimeException(
			    String.format(
			        "The algorithm [%s] provided is not a valid digest algorithm.",
			        algorithm.toUpperCase()
			    )
			);
		}
		return result;
	}

	/**
	 * Stringifies a digest
	 *
	 * @param digest The digest
	 *
	 * @return the strigified result
	 */
	public static String digestToString( byte[] digest ) {
		StringBuilder result = new StringBuilder( digest.length * 2 );
		for ( byte b : digest ) {
			int v = b & 0xFF;
			if ( v < 16 ) {
				result.append( '0' );
			}
			result.append( Integer.toHexString( v ) );
		}
		return result.toString();
	}

	/**
	 * Peforms a checksum of a file path object using the MD5 algorithm
	 *
	 * @param filePath The {@link java.nio.file.Path} object
	 *
	 * @return returns the checksum string
	 */
	public static String checksum( Path filePath ) {
		return checksum( filePath, DEFAULT_HASH_ALGORITHM );
	}

	/**
	 * Peforms a checksum of a file path object using a supported algorithm
	 *
	 * @param filePath  The {@link java.nio.file.Path} object
	 * @param algorithm The supported {@link java.security.MessageDigest } algorithm (case-insensitive)
	 *
	 * @return returns the checksum string
	 */
	public static String checksum( Path filePath, String algorithm ) {
		return hash( filePath, algorithm, 1 );
	}

	/**
	 * Hashes the contents of a file, reading it in chunks of {@link #FILE_HASH_BUFFER_SIZE} bytes so memory use does not grow with the file.
	 * The first iteration digests the file; each further iteration digests the previous digest, the same as {@link #hash(byte[], String, int)}.
	 *
	 * @param filePath   The file to hash. It must exist and be a regular file.
	 * @param algorithm  The supported {@link java.security.MessageDigest} algorithm (case-insensitive), such as MD5 or SHA-256.
	 * @param iterations How many times the digest is applied; values below 1 are treated as 1.
	 *
	 * @return The digest as a lowercase hexadecimal string.
	 *
	 * @throws BoxIOException      When the path does not exist, is a folder, or cannot be read.
	 * @throws BoxRuntimeException When the algorithm is not a valid digest algorithm.
	 */
	public static String hash( Path filePath, String algorithm, int iterations ) {
		if ( !Files.isRegularFile( filePath ) ) {
			throw new BoxIOException( new java.nio.file.NoSuchFileException( filePath.toString(), null, "The file to hash does not exist or is not a file." ) );
		}
		MessageDigest messageDigest;
		try {
			messageDigest = MessageDigest.getInstance( algorithm.toUpperCase() );
		} catch ( NoSuchAlgorithmException e ) {
			throw new BoxRuntimeException(
			    String.format(
			        "The algorithm [%s] provided is not a valid digest algorithm.",
			        algorithm.toUpperCase()
			    )
			);
		}
		byte[] buffer = new byte[ FILE_HASH_BUFFER_SIZE ];
		try ( InputStream inputStream = Files.newInputStream( filePath ) ) {
			int bytesRead;
			while ( ( bytesRead = inputStream.read( buffer ) ) != -1 ) {
				messageDigest.update( buffer, 0, bytesRead );
			}
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
		byte[] digest = messageDigest.digest();
		if ( iterations > 1 ) {
			return hash( digest, algorithm, iterations - 1 );
		}
		return digestToString( digest );
	}

	/**
	 * HMAC encodes a byte array using the default encoding
	 *
	 * @param encryptItem The byte array to encode
	 * @param key         The key to use
	 * @param algorithm   The algorithm to use
	 * @param encoding    The encoding to use
	 *
	 * @return returns the HMAC encoded string
	 */
	public static String hmac( byte[] encryptItem, String key, String algorithm, String encoding ) {
		byte[] keyBytes = key.getBytes( Charset.forName( encoding ) );
		return hmac( encryptItem, keyBytes, algorithm );
	}

	/**
	 * HMAC encodes a byte array using the default encoding
	 *
	 * @param encryptItem The byte array to encode
	 * @param key         The key to use
	 * @param algorithm   The algorithm to use
	 *
	 * @return returns the HMAC encoded string
	 */
	public static String hmac( byte[] encryptItem, byte[] key, String algorithm ) {
		// Attempt to keep the correct casing on the key
		algorithm = ( String ) KEY_ALGORITHMS.getOrDefault( Key.of( algorithm ), algorithm );
		try {
			Mac				mac			= Mac.getInstance( algorithm );
			SecretKeySpec	secretKey	= new SecretKeySpec( key, algorithm );
			mac.init( secretKey );
			mac.reset();
			return digestToString( mac.doFinal( encryptItem ) );
		} catch ( NoSuchAlgorithmException e ) {
			throw new BoxRuntimeException(
			    String.format(
			        "The algorithm [%s] provided is not a valid digest algorithm.",
			        algorithm
			    ),
			    e
			);
		} catch ( InvalidKeyException e ) {
			throw new BoxRuntimeException(
			    String.format(
			        "The the key provided, [%s], is not a valid encryption key.",
			        key
			    ),
			    e
			);
		} catch ( IllegalStateException e ) {
			throw new BoxRuntimeException(
			    "An illegal state exception occurred",
			    e
			);
		}
	}

	/**
	 * HMAC encodes an object using the default encoding
	 *
	 * @param input     The object to encode
	 * @param key       The binary key to use
	 * @param algorithm The algorithm to use
	 * @param encoding  The encoding to use
	 *
	 * @return returns the HMAC encoded string
	 */
	public static String hmac( Object input, byte[] key, String algorithm, String encoding ) {
		byte[] encryptItem = convertToByteArray( input, encoding );
		return hmac( encryptItem, key, algorithm );

	}

	/**
	 * HMAC encodes an object using the default encoding
	 *
	 * @param input     The object to encode
	 * @param key       The key to use
	 * @param algorithm The algorithm to use
	 * @param encoding  The encoding to use
	 *
	 * @return returns the HMAC encoded string
	 */
	public static String hmac( Object input, String key, String algorithm, String encoding ) {
		Charset	charset		= Charset.forName( encoding );
		byte[]	encryptItem	= null;

		if ( input instanceof String inputString ) {
			encryptItem = inputString.getBytes( charset );
		} else if ( input instanceof byte[] inputBytes ) {
			encryptItem = inputBytes;
		} else {
			encryptItem = input.toString().getBytes( charset );
		}

		return hmac( encryptItem, key, algorithm, encoding );

	}

	/**
	 * Base64 encodes an object using the default encoding
	 *
	 * @param item    The object to encode
	 * @param charset The charset to use
	 *
	 * @return returns the base64 encoded string
	 */
	public static String base64Encode( Object item, Charset charset ) {
		byte[] encodeItem = null;
		if ( item instanceof byte[] byteArray ) {
			encodeItem = byteArray;
		} else if ( item instanceof IBoxBinaryRepresentable representable ) {
			encodeItem = representable.toByteArray();
		} else if ( item instanceof String strItem ) {
			encodeItem = strItem.getBytes( charset );
		} else {
			encodeItem = item.toString().getBytes( charset );
		}
		return Base64.getEncoder().encodeToString( encodeItem );
	}

	/**
	 * URL encodes a string. We use the default encoding
	 *
	 * @param target The string to encode
	 *
	 * @return returns the URL encoded string
	 */
	public static String urlEncode( String target ) {
		return urlEncode( target, DEFAULT_CHARSET );
	}

	/**
	 * URL encodes a string with the specified encoding string
	 *
	 * @param target   The string to encode
	 * @param encoding The encoding to use
	 *
	 * @return returns the URL encoded string
	 */
	public static String urlEncode( String target, String encoding ) {
		return urlEncode( target, Charset.forName( encoding ) );
	}

	/**
	 * URL encodes a string with the specified encoding Charset - replacing URLEncoder's '+' with '%20'
	 *
	 * @param target   The string to encode
	 * @param encoding The encoding to use
	 *
	 * @return returns the URL encoded string
	 */
	public static String urlEncode( String target, Charset encoding ) {
		return URLEncoder.encode( target, encoding ).replaceAll( URL_PLUS_REGEX, URL_SPACE );
	}

	/**
	 * URL decodes a string
	 * We use the default encoding
	 *
	 * @param target The string to decode
	 *
	 * @return returns the URL decoded string
	 */
	public static String urlDecode( String target ) {
		return urlDecode( target, DEFAULT_CHARSET );
	}

	/**
	 * URL decodes a string
	 *
	 * @param target   The string to decode
	 * @param encoding The encoding to use
	 *
	 * @return returns the URL decoded string
	 */
	public static String urlDecode( String target, String encoding ) {
		try {
			return URLDecoder.decode( target, encoding );
		} catch ( UnsupportedEncodingException e ) {
			throw new BoxRuntimeException( e.getMessage() );
		}
	}

	/**
	 * Generates a secret key
	 *
	 * @param algorithm The algorithm to use: AES, ARCFOUR, Blowfish, ChaCha20, DES, DESede, HmacMD5, HmacSHA1, HmacSHA224, HmacSHA256, HmacSHA384, HmacSHA512, HmacSHA3-224, HmacSHA3-256, HmacSHA3-384, HmacSHA3-512
	 * @param keySize   The key size
	 *
	 * @return returns the secret key
	 */
	public static SecretKey generateKey( String algorithm, Integer keySize ) {
		algorithm = ( String ) KEY_ALGORITHMS.getOrDefault( Key.of( algorithm ), algorithm );
		try {
			// 1. Obtain an instance of KeyGenerator for the specified algorithm.
			KeyGenerator keyGenerator = KeyGenerator.getInstance( algorithm );
			// 2. Initialize the key generator with a specific key size if provided - otherwise will use the default key size of the algorithm
			if ( keySize != null ) {
				keyGenerator.init( keySize );
			}
			// 3. Generate a secret key.
			return keyGenerator.generateKey();
		} catch ( NoSuchAlgorithmException e ) {
			throw new BoxRuntimeException(
			    String.format(
			        "The algorithm [%s] provided is not a valid key algorithm or it has not been loaded properly.",
			        algorithm
			    ),
			    e
			);
		}
	}

	public static SecretKey generatePBKDFKey( String algorithm, String passphrase, String salt, Integer iterations, Integer keySize ) {
		SecretKeyFactory encryptionKey = null;

		try {
			encryptionKey = SecretKeyFactory.getInstance( algorithm );
		} catch ( NoSuchAlgorithmException e ) {
			throw new BoxRuntimeException(
			    String.format(
			        "The algorithm [%s] provided is not a valid key algorithm or it has not been loaded properly.",
			        algorithm
			    ),
			    e
			);

		}

		try {
			PBEKeySpec keySpec = new PBEKeySpec(
			    passphrase.toCharArray(),
			    salt.getBytes( DEFAULT_CHARSET ),
			    iterations != null ? iterations : DEFAULT_ENCRYPTION_ITERATIONS,
			    keySize != null ? keySize : DEFAULT_ENCRYPTION_KEY_SIZE
			);
			return encryptionKey.generateSecret( keySpec );
		} catch ( InvalidKeySpecException e ) {
			throw new BoxRuntimeException(
			    String.format(
			        "The passphrase [%s] provided is not a valid passphrase for the algorithm [%s].",
			        passphrase,
			        algorithm
			    ),
			    e
			);
		} catch ( UnsupportedEncodingException e ) {
			throw new BoxRuntimeException( "The encoding used for the salt is not supported: " + e.getMessage(), e );
		}

	}

	/**
	 * Generate a SecretKey for the given algorithm and an optional key size
	 *
	 * @param algorithm The encryption algorithm
	 *
	 * @return
	 */
	public static SecretKey generateKey( String algorithm ) {
		return generateKey( algorithm, null );
	}

	/**
	 * Generates an asymmetric key pair. The JDK SecureRandom is supplemented with the runtime secret seed.
	 * The private key is never logged.
	 *
	 * @param algorithm Ed25519, Ed448, X25519, X448, RSA or EC (case insensitive)
	 * @param keySize   RSA only: 2048, 3072 or 4096. Null for the default.
	 * @param curve     EC only: secp256r1, secp384r1 or secp521r1. Null for the default.
	 *
	 * @return A struct with algorithm, privateKey (base64 PKCS8 DER), publicKey (base64 X.509 SPKI DER), privatePem and publicPem
	 */
	public static IStruct generateKeyPair( String algorithm, Integer keySize, String curve ) {
		Key		algorithmKey	= Key.of( algorithm == null ? "" : algorithm.trim() );
		String	canonical		= ( String ) KEY_PAIR_ALGORITHMS.get( algorithmKey );
		if ( canonical == null ) {
			throw new BoxRuntimeException( String.format( ERR_KEY_PAIR_ALGORITHM, algorithm, String.join( ", ", KEY_PAIR_ALGORITHMS.getKeysAsStrings() ) ) );
		}
		if ( keySize != null && !canonical.equals( "RSA" ) ) {
			throw new BoxRuntimeException( String.format( ERR_KEY_PAIR_KEYSIZE_ARG, canonical ) );
		}
		if ( curve != null && !canonical.equals( "EC" ) ) {
			throw new BoxRuntimeException( String.format( ERR_KEY_PAIR_CURVE_ARG, canonical ) );
		}
		if ( keySize != null && !RSA_KEY_SIZES.contains( keySize ) ) {
			throw new BoxRuntimeException( String.format( ERR_KEY_PAIR_KEYSIZE, keySize, RSA_KEY_SIZES ) );
		}
		String ecCurve = null;
		if ( canonical.equals( "EC" ) ) {
			ecCurve = ( String ) EC_CURVES.get( Key.of( curve == null ? DEFAULT_EC_CURVE : curve.trim() ) );
			if ( ecCurve == null ) {
				throw new BoxRuntimeException( String.format( ERR_KEY_PAIR_CURVE, curve, String.join( ", ", EC_CURVES.getKeysAsStrings() ) ) );
			}
		}

		// Mix the runtime secret seed into the shared SecureRandom. setSeed only supplements the JDK's own entropy.
		secureRandom.setSeed( BoxRuntime.getInstance().getConfiguration().security.getSecretSeed().getBytes( StandardCharsets.UTF_8 ) );

		int					rsaSize		= keySize == null ? DEFAULT_RSA_KEY_SIZE : keySize;
		String				cacheKey	= canonical + ( canonical.equals( "RSA" ) ? ":" + rsaSize : canonical.equals( "EC" ) ? ":" + ecCurve : "" );
		String				finalCurve	= ecCurve;
		KeyPairGenerator	generator	= keyPairGenerators.computeIfAbsent( cacheKey, k -> {
											try {
												KeyPairGenerator g = KeyPairGenerator.getInstance( canonical );
												switch ( canonical ) {
													case "RSA" :
														g.initialize( rsaSize, secureRandom );
														break;
													case "EC" :
														g.initialize( new ECGenParameterSpec( finalCurve ), secureRandom );
														break;
													default :
														g.initialize( new NamedParameterSpec( canonical ), secureRandom );
												}
												return g;
											} catch ( NoSuchAlgorithmException | InvalidAlgorithmParameterException e ) {
												throw new BoxRuntimeException( String.format( ERR_KEY_PAIR_GENERATE, canonical ), e );
											}
										} );
		KeyPair				pair;
		// KeyPairGenerator is not documented as thread-safe
		synchronized ( generator ) {
			pair = generator.generateKeyPair();
		}
		byte[]			privateDer	= pair.getPrivate().getEncoded();
		byte[]			publicDer	= pair.getPublic().getEncoded();
		Base64.Encoder	pemEncoder	= Base64.getMimeEncoder( PEM_LINE_LENGTH, PEM_LINE_SEPARATOR );
		return Struct.linkedOf(
		    Key.algorithm, canonical,
		    Key.privateKey, Base64.getEncoder().encodeToString( privateDer ),
		    Key.publicKey, Base64.getEncoder().encodeToString( publicDer ),
		    Key.privatePem, PEM_PRIVATE_HEADER + pemEncoder.encodeToString( privateDer ) + PEM_PRIVATE_FOOTER,
		    Key.publicPem, PEM_PUBLIC_HEADER + pemEncoder.encodeToString( publicDer ) + PEM_PUBLIC_FOOTER
		);
	}

	/**
	 * Signs data with a private key. Ed25519 and Ed448 are deterministic: the same data and key always give the same signature, and the
	 * bytes match what OpenSSL's {@code pkeyutl -sign -rawin} produces. The private key is never logged.
	 *
	 * @param data       The bytes to sign.
	 * @param privateKey The private key as PEM (PKCS8) or Base64 PKCS8 DER, as returned by generateKeyPair().
	 * @param algorithm  The signature algorithm, Ed25519 or Ed448 (case insensitive). Null for Ed25519.
	 *
	 * @return The raw signature bytes: 64 for Ed25519, 114 for Ed448.
	 *
	 * @throws BoxRuntimeException of type UnsupportedAlgorithm for an unknown algorithm, or InvalidKey for a key that cannot be read or
	 *                             does not fit the algorithm.
	 */
	public static byte[] signatureCreate( byte[] data, String privateKey, String algorithm ) {
		String		canonical	= signatureAlgorithm( algorithm );
		PrivateKey	key;
		try {
			key = KeyFactory.getInstance( canonical ).generatePrivate( new PKCS8EncodedKeySpec( decodeAsymmetricKey( privateKey ) ) );
		} catch ( NoSuchAlgorithmException | InvalidKeySpecException | IllegalArgumentException e ) {
			throw new BoxRuntimeException( String.format( ERR_SIGNATURE_KEY, "private", canonical ), ERR_TYPE_INVALID_KEY, e );
		}
		try {
			java.security.Signature signer = java.security.Signature.getInstance( canonical );
			signer.initSign( key );
			signer.update( data );
			return signer.sign();
		} catch ( InvalidKeyException e ) {
			throw new BoxRuntimeException( String.format( ERR_SIGNATURE_KEY, "private", canonical ), ERR_TYPE_INVALID_KEY, e );
		} catch ( NoSuchAlgorithmException | java.security.SignatureException e ) {
			throw new BoxRuntimeException( String.format( ERR_SIGNATURE_ALGORITHM, canonical, signatureAlgorithmList() ), ERR_TYPE_UNSUPPORTED_ALGORITHM, e );
		}
	}

	/**
	 * Checks a signature over data with a public key. A signature that does not match, has the wrong length or cannot be decoded is not
	 * an error: the method returns false. Only a key that cannot be read, or an unknown algorithm, throws.
	 *
	 * @param data      The exact bytes that were signed.
	 * @param signature The raw signature bytes.
	 * @param publicKey The public key as PEM (X.509 SPKI) or Base64 SPKI DER, as returned by generateKeyPair().
	 * @param algorithm The signature algorithm, Ed25519 or Ed448 (case insensitive). Null for Ed25519.
	 *
	 * @return True when the signature was made over these exact bytes by the private key that matches the public key.
	 *
	 * @throws BoxRuntimeException of type UnsupportedAlgorithm for an unknown algorithm, or InvalidKey for a key that cannot be read or
	 *                             does not fit the algorithm.
	 */
	public static boolean signatureVerify( byte[] data, byte[] signature, String publicKey, String algorithm ) {
		String		canonical	= signatureAlgorithm( algorithm );
		PublicKey	key;
		try {
			key = KeyFactory.getInstance( canonical ).generatePublic( new X509EncodedKeySpec( decodeAsymmetricKey( publicKey ) ) );
		} catch ( NoSuchAlgorithmException | InvalidKeySpecException | IllegalArgumentException e ) {
			throw new BoxRuntimeException( String.format( ERR_SIGNATURE_KEY, "public", canonical ), ERR_TYPE_INVALID_KEY, e );
		}
		if ( signature == null ) {
			return false;
		}
		java.security.Signature verifier;
		try {
			verifier = java.security.Signature.getInstance( canonical );
			verifier.initVerify( key );
		} catch ( InvalidKeyException e ) {
			throw new BoxRuntimeException( String.format( ERR_SIGNATURE_KEY, "public", canonical ), ERR_TYPE_INVALID_KEY, e );
		} catch ( NoSuchAlgorithmException e ) {
			throw new BoxRuntimeException( String.format( ERR_SIGNATURE_ALGORITHM, canonical, signatureAlgorithmList() ), ERR_TYPE_UNSUPPORTED_ALGORITHM, e );
		}
		try {
			verifier.update( data );
			return verifier.verify( signature );
		} catch ( java.security.SignatureException e ) {
			// A malformed signature (for example the wrong length) is simply not a valid signature
			return false;
		}
	}

	/**
	 * Encodes raw signature bytes for signatureCreate(): unchanged for binary, or as a Base64 or lowercase hex string.
	 *
	 * @param signature The raw signature bytes.
	 * @param encoding  binary, base64 or hex (case insensitive). Null for binary.
	 *
	 * @return The bytes for binary, otherwise a String.
	 *
	 * @throws BoxRuntimeException of type InvalidArgument for any other encoding.
	 */
	public static Object encodeSignature( byte[] signature, String encoding ) {
		String name = encoding == null ? "binary" : encoding.trim().toLowerCase();
		switch ( name ) {
			case "binary" :
				return signature;
			case "base64" :
				return Base64.getEncoder().encodeToString( signature );
			case "hex" :
				return HexFormat.of().formatHex( signature );
			default :
				throw new BoxRuntimeException( String.format( ERR_SIGNATURE_ENCODING, encoding, String.join( ", ", SIGNATURE_ENCODINGS ) ),
				    ERR_TYPE_INVALID_ARGUMENT,
				    null );
		}
	}

	/**
	 * Decodes a signature given to signatureVerify(). Binary is used as is. A string made only of hex digits is read as hex, any other
	 * string as Base64 (standard or URL-safe).
	 *
	 * @param signature The signature as binary, hex or Base64.
	 *
	 * @return The raw bytes, or null when the value cannot be decoded, which signatureVerify() treats as an invalid signature.
	 */
	public static byte[] decodeSignature( Object signature ) {
		if ( signature instanceof byte[] bytes ) {
			return bytes;
		}
		if ( signature == null ) {
			return null;
		}
		String text = StringCaster.cast( signature ).trim();
		try {
			if ( text.length() % 2 == 0 && HEX_STRING.matcher( text ).matches() ) {
				return HexFormat.of().parseHex( text );
			}
			if ( text.indexOf( '-' ) >= 0 || text.indexOf( '_' ) >= 0 ) {
				return Base64.getUrlDecoder().decode( text );
			}
			return Base64.getDecoder().decode( text );
		} catch ( IllegalArgumentException e ) {
			return null;
		}
	}

	/**
	 * Resolves a signature algorithm name to its canonical JDK name.
	 *
	 * @param algorithm The name given by the caller, case insensitive. Null or blank means Ed25519.
	 *
	 * @return The canonical name, Ed25519 or Ed448.
	 *
	 * @throws BoxRuntimeException of type UnsupportedAlgorithm for any other name.
	 */
	private static String signatureAlgorithm( String algorithm ) {
		String	name		= algorithm == null || algorithm.isBlank() ? DEFAULT_SIGNATURE_ALGORITHM : algorithm.trim();
		Object	canonical	= SIGNATURE_ALGORITHMS.get( Key.of( name ) );
		if ( canonical == null ) {
			throw new BoxRuntimeException( String.format( ERR_SIGNATURE_ALGORITHM, algorithm, signatureAlgorithmList() ), ERR_TYPE_UNSUPPORTED_ALGORITHM,
			    null );
		}
		return ( String ) canonical;
	}

	/**
	 * Lists the supported signature algorithms for error messages.
	 *
	 * @return The names joined with commas.
	 */
	private static String signatureAlgorithmList() {
		return String.join( ", ", SIGNATURE_ALGORITHMS.getKeysAsStrings() );
	}

	/**
	 * Turns a PEM or Base64 DER key into its DER bytes by removing the PEM armor lines and whitespace.
	 *
	 * @param key The key text.
	 *
	 * @return The DER bytes.
	 *
	 * @throws IllegalArgumentException when the key is null, empty, or not valid Base64.
	 */
	private static byte[] decodeAsymmetricKey( String key ) {
		if ( key == null ) {
			throw new IllegalArgumentException( "The key is null" );
		}
		String body = PEM_ARMOR.matcher( key ).replaceAll( "" );
		if ( body.isEmpty() ) {
			throw new IllegalArgumentException( "The key is empty" );
		}
		return Base64.getDecoder().decode( body );
	}

	/**
	 * Encode the SecretKey to a string
	 *
	 * @param key The SecretKey to encode
	 *
	 * @return
	 */
	public static String encodeKey( SecretKey key ) {
		return base64Encode( key.getEncoded(), Charset.forName( EncryptionUtil.DEFAULT_CHARSET ) );
	}

	/**
	 * Decodes a secret key from a string representation
	 *
	 * @param key       The string representation of the key
	 * @param algorithm The algorithm used to generate the key
	 *
	 * @return
	 */
	public static SecretKey decodeKey( String key, String algorithm ) {
		return new SecretKeySpec( decodeKeyBytes( key ), algorithm );
	}

	/**
	 * Decode the SecretKey from a string and return the byte array
	 *
	 * @param key
	 *
	 * @return
	 */
	public static byte[] decodeKeyBytes( String key ) {
		return Base64.getDecoder().decode( key );
	}

	/**
	 * Generates a secret key using the default algorithm and key size
	 *
	 * @param algorithm The algorithm to use: AES, ARCFOUR, Blowfish, ChaCha20, DES, DESede, HmacMD5, HmacSHA1, HmacSHA224, HmacSHA256, HmacSHA384, HmacSHA512, HmacSHA3-224, HmacSHA3-256, HmacSHA3-384, HmacSHA3-512
	 * @param keySize   The key size
	 *
	 * @return returns the secret key
	 */
	public static String generateKeyAsString( String algorithm, int keySize ) {
		return convertSecretKeyToString( generateKey( algorithm, keySize ) );
	}

	/**
	 * Generates a secret key using the default algorithm and key size
	 */
	public static SecretKey generateKey() {
		return generateKey( DEFAULT_ENCRYPTION_ALGORITHM, DEFAULT_ENCRYPTION_KEY_SIZE );
	}

	/**
	 * Generates a secret key using the default algorithm and key size
	 */
	public static String generateKeyAsString() {
		return convertSecretKeyToString( generateKey() );
	}

	/**
	 * Converts a secret key to a string
	 *
	 * @param secretKey The secret key
	 *
	 * @return returns the secret key as a string
	 */
	public static String convertSecretKeyToString( SecretKey secretKey ) {
		// Get the secret key bytes
		byte[] rawData = secretKey.getEncoded();
		// Encode the bytes to a Base64 string
		return Base64.getEncoder().encodeToString( rawData );
	}

	/**
	 * Processes the encryption or decryption of an object
	 * 
	 * <p>
	 * Security Note: This method includes CWE-502 mitigation for deserialization of untrusted data.
	 * When decrypting data that cannot be interpreted as a UTF-8 string, the method validates that
	 * the decrypted bytes represent a valid Java serialized object stream (0xACED magic bytes) before
	 * attempting deserialization. This helps prevent deserialization attacks.
	 * </p>
	 * 
	 * <p>
	 * The implementation uses Apache Commons Lang 3.20.0+ which includes built-in protections
	 * against CVE-2025-48924 and other known deserialization vulnerabilities.
	 * </p>
	 *
	 * @param cipherMode       The cipher mode to use
	 * @param obj              The object to encrypt
	 * @param algorithm        The string representation of the algorithm ( e.g. AES, DES, etc. )
	 * @param key              The secret key to use for encryption
	 * @param encoding         The encoding format to return the encrypted object in
	 * @param initVectorOrSalt The initialization vector or salt
	 * @param iterations       The number of iterations to use for the algorithm
	 *
	 * @return
	 */
	public static Object crypt( int cipherMode, Object obj, String algorithm, String key, String encoding, byte[] initVectorOrSalt, Integer iterations ) {
		byte[]	objectBytes	= cipherMode == Cipher.ENCRYPT_MODE
		    ? convertToByteArray( obj )
		    : decodeString( StringCaster.cast( obj ), encoding );

		int		ivsSize		= 0;

		try {
			Cipher cipher = Cipher.getInstance( algorithm );
			if ( initVectorOrSalt == null && ( isPBEAlgorithm( algorithm ) || isFBMAlgorithm( algorithm ) ) ) {
				ivsSize				= cipher.getBlockSize();
				initVectorOrSalt	= new byte[ ivsSize ];
				if ( cipherMode == Cipher.DECRYPT_MODE ) {
					System.arraycopy( objectBytes, 0, initVectorOrSalt, 0, ivsSize );
				} else {
					secureRandom.nextBytes( initVectorOrSalt );
				}
			}

			String					baseAlgorithm	= StringUtils.substringBefore( algorithm, "/" );
			AlgorithmParameterSpec	params			= null;
			java.security.Key		cipherKey		= null;

			if ( isRSAAlgorithm( algorithm ) ) {
				// For RSA, parse the key as a private or public key
				Exception	privateKeyException	= null;
				Exception	publicKeyException	= null;

				try {
					// Try to parse as private key first (for encryption with private key or decryption)
					cipherKey = parseRSAPrivateKey( key );
				} catch ( Exception e ) {
					privateKeyException = e;
				}

				if ( cipherKey == null ) {
					// If that fails, try to parse as public key (for encryption with public key)
					try {
						cipherKey = parseRSAPublicKey( key );
					} catch ( Exception ex ) {
						publicKeyException = ex;
					}
				}

				if ( cipherKey == null ) {
					throw new BoxRuntimeException(
					    "Failed to parse RSA key. Key must be a valid Base64-encoded RSA private key (PKCS8 format) or public key (X509 format). "
					        + "Private key error: " + ( privateKeyException != null ? privateKeyException.getMessage() : "N/A" )
					        + ". Public key error: " + ( publicKeyException != null ? publicKeyException.getMessage() : "N/A" ),
					    publicKeyException != null ? publicKeyException : privateKeyException );
				}
			} else if ( isPBEAlgorithm( algorithm ) ) {
				params		= new PBEParameterSpec( initVectorOrSalt, iterations != null ? iterations : DEFAULT_ENCRYPTION_ITERATIONS );
				cipherKey	= SecretKeyFactory.getInstance( algorithm ).generateSecret( new PBEKeySpec( key.toCharArray() ) );
			} else if ( isFBMAlgorithm( algorithm ) ) {
				params = new IvParameterSpec( initVectorOrSalt );
			}

			if ( cipherKey == null ) {
				cipherKey = new SecretKeySpec( decodeKeyBytes( key ), baseAlgorithm );
			}
			cipher.init( cipherMode, cipherKey, params );

			if ( cipherMode == Cipher.DECRYPT_MODE ) {
				byte[]	decryptedBytes		= cipher.doFinal( objectBytes, ivsSize, objectBytes.length - ivsSize );

				// CWE-502 Mitigation: Only deserialize if the data is actually a Java serialized object.
				// Check for Java serialization magic bytes (0xACED 0x0005) to identify serialized objects.
				// Strings and byte arrays are stored as raw bytes (UTF-8) during encryption, not as
				// Java-serialized objects, so they must be returned as strings rather than deserialized.
				boolean	isSerializedObject	= decryptedBytes.length >= 2
				    && ( decryptedBytes[ 0 ] & 0xFF ) == 0xAC
				    && ( decryptedBytes[ 1 ] & 0xFF ) == 0xED;

				if ( isSerializedObject ) {
					return ObjectMarshaller.deserialize( BoxRuntime.getInstance().getRuntimeContext(), decryptedBytes );
				} else {
					try {
						return new String( decryptedBytes, DEFAULT_CHARSET );
					} catch ( UnsupportedEncodingException e ) {
						// Fallback: return raw bytes if charset is not supported
						return decryptedBytes;
					}
				}
			} else {

				byte[] result = new byte[ ivsSize + cipher.getOutputSize( objectBytes.length ) ];

				if ( ivsSize > 0 ) {
					System.arraycopy( initVectorOrSalt, 0, result, 0, ivsSize );
				}

				cipher.doFinal( objectBytes, 0, objectBytes.length, result, ivsSize );

				return encodeObject( result, encoding );

			}

		} catch ( IllegalBlockSizeException e ) {
			throw new BoxRuntimeException( "An block size exception occurred while attempting to encrypt an object: " + e.getMessage(), e );
		} catch ( BadPaddingException e ) {
			if ( isECBMode( algorithm ) ) {
				throw new BoxRuntimeException(
				    "An padding exception occurred while attempting to encrypt an object. ECB modes require padding. The message received was:"
				        + e.getMessage(),
				    e );
			} else {
				throw new BoxRuntimeException( "An padding exception occurred while attempting to encrypt an object: " + e.getMessage(), e );
			}
		} catch ( InvalidKeySpecException | ShortBufferException | NoSuchAlgorithmException | NoSuchPaddingException | InvalidKeyException
		    | InvalidAlgorithmParameterException e ) {
			throw new BoxRuntimeException( "An error occurred while attempting to encrypt an object: " + e.getMessage(), e );
		}

	}

	/**
	 * Encrypts an object using the specified algorithm and key, with optional vector or salt and iterations
	 *
	 * @param obj              The object to encrypt
	 * @param algorithm        The string representation of the algorithm ( e.g. AES, DES, etc. )
	 * @param key              The secret key to use for encryption
	 * @param encoding         The encoding format to return the encrypted object in
	 * @param initVectorOrSalt The initialization vector or salt
	 * @param iterations       The number of iterations to use for the algorithm
	 *
	 * @return
	 */
	public static String encrypt( Object obj, String algorithm, String key, String encoding, byte[] initVectorOrSalt, Integer iterations ) {
		return StringCaster.cast( crypt( Cipher.ENCRYPT_MODE, obj, algorithm, key, encoding, initVectorOrSalt, iterations ) );
	}

	/**
	 * Decrypts an object using the specified algorithm and key, with optional vector or salt and iterations
	 *
	 * @param encrypted        The encrypted object
	 * @param algorithm        The string representation of the algorithm ( e.g. AES, DES, etc. )
	 * @param key              The secret key to use for decryption
	 * @param encoding         The encoding format of the encrypted object
	 * @param initVectorOrSalt The initialization vector or salt
	 * @param iterations       The number of iterations to use for the algorithm
	 *
	 * @return The decrypted object
	 */
	public static Object decrypt( String encrypted, String algorithm, String key, String encoding, byte[] initVectorOrSalt, Integer iterations ) {
		return crypt( Cipher.DECRYPT_MODE, encrypted, algorithm, key, encoding, initVectorOrSalt, iterations );
	}

	/**
	 * Encodes an object byte array to the specified string output
	 *
	 * @param obj      The object byte array
	 * @param encoding The encoding format to use
	 *
	 * @return The string representation of the encrypted object
	 */
	public static String encodeObject( byte[] obj, String encoding ) {
		Key encodingKey = Key.of( encoding );
		// HEX encoding
		if ( encodingKey.equals( Key.encodingHex ) ) {
			StringBuilder sb = new StringBuilder( obj.length * 2 );
			for ( byte b : obj )
				sb.append( String.format( "%02x", b ) );
			return sb.toString();
		}
		// UU encoding
		else if ( encodingKey.equals( Key.encodingUU ) ) {
			return uuEncode( obj );
		}
		// Base64 encoding
		else if ( encodingKey.equals( Key.encodingBase64 ) ) {
			return base64Encode( obj, Charset.forName( DEFAULT_CHARSET ) );
		}
		// Base64 URL encoding
		else if ( encodingKey.equals( Key.encodingBase64Url ) ) {
			return Base64.getUrlEncoder().encodeToString( obj );
		} else {
			throw new BoxRuntimeException(
			    String.format(
			        "The encoding argument [%s] is not a valid encoding type",
			        encodingKey.getName()
			    )
			);
		}
	}

	/**
	 * Decodes an encoded object string to a byte array
	 *
	 * @param encoded  The encoded object string
	 * @param encoding The encoding format to use
	 *
	 * @return The byte array representation of the encrypted object
	 */
	public static byte[] decodeString( String encoded, String encoding ) {
		Key encodingKey = Key.of( encoding );
		// HEX encoding
		if ( encodingKey.equals( Key.encodingHex ) ) {
			return HexFormat.of().parseHex( encoded );
		}
		// UU encoding
		else if ( encodingKey.equals( Key.encodingUU ) ) {
			return uuDecode( encoded );
		}
		// Base64 encoding
		else if ( encodingKey.equals( Key.encodingBase64 ) ) {
			return Base64.getDecoder().decode( encoded );
		}
		// Base64 URL encoding
		else if ( encodingKey.equals( Key.encodingBase64Url ) ) {
			return Base64.getUrlDecoder().decode( encoded );
		} else {
			throw new BoxRuntimeException(
			    String.format(
			        "The encoding argument [%s] is not a valid encoding type.",
			        encoding
			    )
			);
		}
	}

	/**
	 * Converts a generic object to a byte array using the default encoding
	 *
	 * @param obj The object to convert
	 *
	 * @return
	 */
	public static byte[] convertToByteArray( Object obj ) {
		return convertToByteArray( obj, DEFAULT_ENCRYPTION_ENCODING );
	}

	/**
	 * Converts a generic object to a byte array
	 *
	 * @param obj      The object to convert
	 * @param encoding The encoding to use
	 *
	 * @return
	 */
	public static byte[] convertToByteArray( Object obj, String encoding ) {
		if ( obj instanceof byte[] byteObj ) {
			return byteObj;
		}
		if ( obj instanceof String ) {
			try {
				return StringCaster.cast( obj ).getBytes( EncryptionUtil.DEFAULT_CHARSET );
			} catch ( UnsupportedEncodingException e ) {
				throw new BoxRuntimeException( "Provided object could not be encoded", e );
			}
		} else {
			try ( ByteArrayOutputStream b = new ByteArrayOutputStream() ) {
				try ( ObjectOutputStream o = new ObjectOutputStream( b ) ) {
					o.writeObject( obj );
				} catch ( IOException e ) {
					throw new BoxRuntimeException( "Error serializing object: " + e.getMessage(), e );
				}
				return b.toByteArray();
			} catch ( IOException e ) {
				throw new BoxRuntimeException( "Error serializing object: " + e.getMessage(), e );
			}
		}
	}

	/**
	 * Retrieves an instance of the specified random generator. If an agorithm is provided the method will return a SecureRandom instance
	 *
	 * @param algorithm
	 *
	 * @return
	 */
	public static Random getRandom( String algorithm ) {
		Key		algorithmKey	= algorithm == null ? Key._DEFAULT : Key.of( algorithm );

		Random	random			= randomStore.get( algorithmKey );
		if ( random == null ) {
			try {
				random = algorithmKey.equals( Key._DEFAULT ) ? new Random() : SecureRandom.getInstance( algorithm );
			} catch ( NoSuchAlgorithmException e ) {
				throw new BoxRuntimeException( "The algorithm: " + algorithm + " is not implemented in the current Java runtime", e );
			}
			randomStore.put( algorithmKey, random );
		}
		return random;
	}

	/**
	 * Returns true if the algorithm is a Password Based Encryption algorithm
	 *
	 * @param algorithm The string representation of the algorithm
	 *
	 * @return
	 */
	public static boolean isPBEAlgorithm( String algorithm ) {
		return Strings.CI.startsWith( algorithm, "PBE" );
	}

	/**
	 * Returns true if the algorithm is a Feedback Mode algorithm
	 *
	 * @param algorithm The string representation of the algorithm
	 *
	 * @return
	 */
	public static boolean isFBMAlgorithm( String algorithm ) {
		String[] algorithmParts = StringUtils.split( algorithm, "/" );
		return algorithm.indexOf( "/" ) > -1 && !Strings.CI.startsWith( algorithmParts[ 1 ], "ECB" );
	}

	/**
	 * Returns true if the algorithm is a Feedback Mode algorithm
	 *
	 * @param algorithm The string representation of the algorithm
	 *
	 * @return
	 */
	private static boolean isCBCMode( String algorithm ) {
		String[] algorithmParts = StringUtils.split( algorithm, "/" );
		return algorithmParts.length > 1 && Strings.CI.startsWith( algorithmParts[ 1 ], "CBC" );
	}

	/**
	 * Returns true if the algorithm is a Feedback Mode algorithm
	 *
	 * @param algorithm The string representation of the algorithm
	 *
	 * @return
	 */
	private static boolean isECBMode( String algorithm ) {
		String[] algorithmParts = StringUtils.split( algorithm, "/" );
		return algorithmParts.length > 1 && algorithmParts[ 1 ].equals( "ECB" );
	}

	/**
	 * Returns true if the algorithm is an RSA algorithm
	 *
	 * @param algorithm The string representation of the algorithm
	 *
	 * @return
	 */
	public static boolean isRSAAlgorithm( String algorithm ) {
		String baseAlgorithm = StringUtils.substringBefore( algorithm, "/" );
		return Strings.CI.equals( baseAlgorithm, "RSA" );
	}

	/**
	 * Parses an RSA private key from a Base64-encoded string or PEM format
	 *
	 * @param keyString The Base64-encoded key string (may include PEM headers)
	 *
	 * @return The parsed PrivateKey
	 */
	private static PrivateKey parseRSAPrivateKey( String keyString ) throws NoSuchAlgorithmException, InvalidKeySpecException {
		// Remove PEM headers/footers and whitespace if present
		String				cleanKey	= keyString
		    .replaceAll( "-----BEGIN.*?-----", "" )
		    .replaceAll( "-----END.*?-----", "" )
		    .replaceAll( "\\s+", "" );

		// Decode the Base64 key
		byte[]				keyBytes	= Base64.getDecoder().decode( cleanKey );

		// Create a PKCS8EncodedKeySpec from the decoded bytes
		PKCS8EncodedKeySpec	keySpec		= new PKCS8EncodedKeySpec( keyBytes );

		// Generate the PrivateKey
		KeyFactory			keyFactory	= KeyFactory.getInstance( "RSA" );
		return keyFactory.generatePrivate( keySpec );
	}

	/**
	 * Parses an RSA public key from a Base64-encoded string or PEM format
	 *
	 * @param keyString The Base64-encoded key string (may include PEM headers)
	 *
	 * @return The parsed PublicKey
	 */
	private static PublicKey parseRSAPublicKey( String keyString ) throws NoSuchAlgorithmException, InvalidKeySpecException {
		// Remove PEM headers/footers and whitespace if present
		String				cleanKey	= keyString
		    .replaceAll( "-----BEGIN.*?-----", "" )
		    .replaceAll( "-----END.*?-----", "" )
		    .replaceAll( "\\s+", "" );

		// Decode the Base64 key
		byte[]				keyBytes	= Base64.getDecoder().decode( cleanKey );

		// Create an X509EncodedKeySpec from the decoded bytes
		X509EncodedKeySpec	keySpec		= new X509EncodedKeySpec( keyBytes );

		// Generate the PublicKey
		KeyFactory			keyFactory	= KeyFactory.getInstance( "RSA" );
		return keyFactory.generatePublic( keySpec );
	}

	/**
	 * Creates an insecure but very fast 64 bit hash of a string
	 *
	 * @param hashItem the string to hash
	 */
	public static String generate64BitHash( CharSequence hashItem ) {
		return generate64BitHash( hashItem, Character.MAX_RADIX );
	}

	/**
	 * Tests whether a string is already Base64 encoded
	 *
	 * @param input
	 *
	 * @return
	 */
	public static boolean isBase64( String input ) {
		return BASE_64_PATTERN.matcher( input ).matches();
	}

	/**
	 * Creates an insecure but very fast 64 bit hash of a string
	 *
	 * @param hashItem the string to hash
	 * @param size     the radix to use for the final length of the hash
	 */
	public static String generate64BitHash( CharSequence hashItem, int size ) {
		long			h		= HSTART;
		final long		hmult	= HMULT;
		final long[]	ht		= byteTable;
		final int		len		= hashItem.length();
		for ( int i = 0; i < len; i++ ) {
			char ch = hashItem.charAt( i );
			h	= ( h * hmult ) ^ ht[ ch & 0xff ];
			h	= ( h * hmult ) ^ ht[ ( ch >>> 8 ) & 0xff ];
		}
		return Long.toString( h < 0 ? 0 - h : h, size );
	}

	/**
	 * Creates a lookup table for 64 bit hashes
	 */
	private static final long[] generateHashLookupTable() {
		long[]	_byteTable	= new long[ 256 ];
		long	h			= 0x544B2FBACAAF1684L;
		for ( int i = 0; i < 256; i++ ) {
			for ( int j = 0; j < 31; j++ ) {
				h	= ( h >>> 7 ) ^ h;
				h	= ( h << 11 ) ^ h;
				h	= ( h >>> 10 ) ^ h;
			}
			_byteTable[ i ] = h;
		}
		return _byteTable;
	}

	/**
	 * Extract client certificate information from a PKCS12 certificate file.
	 * Reads the certificate and returns the subject DN (Distinguished Name).
	 * This is commonly used for debugging or logging purposes.
	 *
	 * @param certPath     The path to the PKCS12 certificate file
	 * @param certPassword The password for the certificate (can be null if no password)
	 *
	 * @return The certificate subject DN (e.g., "CN=Test Certificate"), or null if extraction fails
	 */
	public static String extractCertificateSubject( String certPath, String certPassword ) {
		// Load the keystore using the shared utility method
		java.security.KeyStore keyStore = loadPKCS12KeyStore( certPath, certPassword );
		if ( keyStore == null ) {
			return null;
		}

		try {
			// Get the first certificate alias
			String alias = keyStore.aliases().nextElement();
			if ( alias != null ) {
				java.security.cert.Certificate cert = keyStore.getCertificate( alias );
				if ( cert instanceof java.security.cert.X509Certificate ) {
					java.security.cert.X509Certificate x509 = ( java.security.cert.X509Certificate ) cert;
					// Return the subject DN for the certificate
					return x509.getSubjectX500Principal().getName();
				}
			}
		} catch ( Exception e ) {
			// Return null on error - caller can decide how to handle
			return null;
		}

		return null;
	}

	/**
	 * Load a PKCS12 keystore from a file.
	 * This is a convenience method for loading certificate keystores commonly used in SSL/TLS.
	 *
	 * @param certPath     The path to the PKCS12 certificate file
	 * @param certPassword The password for the certificate (can be null if no password)
	 *
	 * @return The loaded KeyStore, or null if loading fails
	 */
	public static java.security.KeyStore loadPKCS12KeyStore( String certPath, String certPassword ) {
		if ( certPath == null ) {
			return null;
		}

		try {
			java.security.KeyStore keyStore = java.security.KeyStore.getInstance( "PKCS12" );
			try ( java.io.FileInputStream fis = new java.io.FileInputStream( certPath ) ) {
				keyStore.load( fis, certPassword != null ? certPassword.toCharArray() : null );
			}
			return keyStore;
		} catch ( Exception e ) {
			// Return null on error - caller can decide how to handle
			return null;
		}
	}

	/**
	 * Encodes a byte array into Unix UUencode format.
	 * <p>
	 * UUencode encodes binary data using a printable ASCII character set with values
	 * offset by 32 (space = 0, underscore = 63). Data is processed in 45-byte chunks.
	 * Each chunk is prefixed with a length character (ASCII 32 + byte count).
	 *
	 * @param src The byte array to encode
	 *
	 * @return The UUencoded string
	 */
	public static String uuEncode( byte[] src ) {
		if ( src == null || src.length == 0 ) {
			return "";
		}

		StringBuilder	sb	= new StringBuilder();
		int				i	= 0;

		while ( i < src.length ) {
			int chunkLen = Math.min( 45, src.length - i );
			// Write length character: (chunkLen + 32) as a printable char
			sb.append( ( char ) ( chunkLen + 32 ) );

			// Process 3-byte groups
			int j = i;
			while ( j + 3 <= i + chunkLen ) {
				int	a	= src[ j ] & 0xFF;
				int	b	= src[ j + 1 ] & 0xFF;
				int	c	= src[ j + 2 ] & 0xFF;

				sb.append( ( char ) ( ( ( a >>> 2 ) & 0x3F ) + 32 ) );
				sb.append( ( char ) ( ( ( ( a << 4 ) | ( b >>> 4 ) ) & 0x3F ) + 32 ) );
				sb.append( ( char ) ( ( ( ( b << 2 ) | ( c >>> 6 ) ) & 0x3F ) + 32 ) );
				sb.append( ( char ) ( ( c & 0x3F ) + 32 ) );

				j += 3;
			}

			// Handle remaining 1 or 2 bytes
			int remaining = i + chunkLen - j;
			if ( remaining == 1 ) {
				int a = src[ j ] & 0xFF;
				sb.append( ( char ) ( ( ( a >>> 2 ) & 0x3F ) + 32 ) );
				sb.append( ( char ) ( ( ( a << 4 ) & 0x3F ) + 32 ) );
			} else if ( remaining == 2 ) {
				int	a	= src[ j ] & 0xFF;
				int	b	= src[ j + 1 ] & 0xFF;
				sb.append( ( char ) ( ( ( a >>> 2 ) & 0x3F ) + 32 ) );
				sb.append( ( char ) ( ( ( ( a << 4 ) | ( b >>> 4 ) ) & 0x3F ) + 32 ) );
				sb.append( ( char ) ( ( ( b << 2 ) & 0x3F ) + 32 ) );
			}

			i += chunkLen;
		}

		return sb.toString();
	}

	/**
	 * Decodes a Unix UUencoded string back into a byte array.
	 * <p>
	 * This reverses the encoding performed by {@link #uuEncode(byte[])}.
	 * The input must be properly formatted UUencode data with length characters
	 * and terminated by a backtick character.
	 *
	 * @param encoded The UUencoded string
	 *
	 * @return The decoded byte array
	 */
	public static byte[] uuDecode( String encoded ) {
		if ( encoded == null || encoded.isEmpty() || encoded.equals( "`" ) ) {
			return new byte[ 0 ];
		}

		ByteArrayOutputStream	out	= new ByteArrayOutputStream();
		int						pos	= 0;

		while ( pos < encoded.length() ) {
			char	lengthChar	= encoded.charAt( pos++ );
			int		chunkLen	= lengthChar - 32;

			// Space (32) means zero length / end-of-data
			if ( chunkLen == 0 ) {
				break;
			}

			if ( chunkLen < 0 || chunkLen > 45 ) {
				throw new BoxRuntimeException( "Invalid UUencode length character: " + ( int ) lengthChar );
			}

			// Number of encoded characters for this chunk: ceil(bytes * 4 / 3)
			int	encodedLen	= ( chunkLen * 4 + 2 ) / 3;
			int	chunkEnd	= pos + encodedLen;
			int	decoded		= 0;

			while ( decoded < chunkLen ) {
				// Read 4 encoded chars, each offset by 32
				int	c1	= encoded.charAt( pos++ ) - 32;
				int	c2	= encoded.charAt( pos++ ) - 32;
				int	c3	= ( pos < chunkEnd ) ? encoded.charAt( pos++ ) - 32 : 0;
				int	c4	= ( pos < chunkEnd ) ? encoded.charAt( pos++ ) - 32 : 0;

				// Validate characters are in range
				if ( c1 < 0 || c1 > 63 || c2 < 0 || c2 > 63 ) {
					throw new BoxRuntimeException( "Invalid UUencoded character" );
				}

				out.write( ( ( c1 << 2 ) | ( c2 >>> 4 ) ) & 0xFF );
				decoded++;

				if ( decoded < chunkLen ) {
					if ( c3 < 0 || c3 > 63 ) {
						throw new BoxRuntimeException( "Invalid UUencoded character" );
					}
					out.write( ( ( c2 << 4 ) | ( c3 >>> 2 ) ) & 0xFF );
					decoded++;
				}

				if ( decoded < chunkLen ) {
					if ( c4 < 0 || c4 > 63 ) {
						throw new BoxRuntimeException( "Invalid UUencoded character" );
					}
					out.write( ( ( c3 << 6 ) | c4 ) & 0xFF );
					decoded++;
				}
			}
		}

		return out.toByteArray();
	}

}
