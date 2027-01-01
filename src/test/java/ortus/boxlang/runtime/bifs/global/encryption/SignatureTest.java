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
package ortus.boxlang.runtime.bifs.global.encryption;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.scopes.IScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.scopes.VariablesScope;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * Tests signatureCreate() and signatureVerify(), against keys and signatures made by OpenSSL as well as keys from generateKeyPair().
 */
public class SignatureTest {

	/** The shared runtime for every test. */
	static BoxRuntime	instance;

	/** A fresh request context for each test. */
	IBoxContext			context;

	/** The variables scope of the context, used to pass values in and read results out. */
	IScope				variables;

	/** The variable each test stores its result in. */
	static Key			result					= new Key( "result" );

	/** The message the OpenSSL fixtures signed. */
	static final String	MESSAGE					= "BoxLang signs this";

	/** An Ed25519 private key made with {@code openssl genpkey -algorithm ed25519}. A test key only, never used for anything else. */
	static final String	OPENSSL_ED25519_PRIVATE	= "-----BEGIN PRIVATE KEY-----\n"
	    + "MC4CAQAwBQYDK2VwBCIEIC0qjDhLTJ5XOXIzMdRVYVLy/S35zzB68h6Vz09jEz/C\n"
	    + "-----END PRIVATE KEY-----\n";

	/** The public key of {@link #OPENSSL_ED25519_PRIVATE}, from {@code openssl pkey -pubout}. */
	static final String	OPENSSL_ED25519_PUBLIC	= "-----BEGIN PUBLIC KEY-----\n"
	    + "MCowBQYDK2VwAyEAUCNk1XCpPirImruft4S81XVA8RFeAszZ0NHD41LFFjs=\n"
	    + "-----END PUBLIC KEY-----\n";

	/** The signature of {@link #MESSAGE} from {@code openssl pkeyutl -sign -rawin}, as hex. */
	static final String	OPENSSL_ED25519_SIG_HEX	= "fa62f02f36f10ff80ede95048aad30a478e7beb733f1bae3cdd3aace2284e247"
	    + "a4db6afbba020d645b5aa196cd396ce642973d94e355a8d6e06e62c56ac20c0a";

	/** The same signature as {@link #OPENSSL_ED25519_SIG_HEX}, as Base64. */
	static final String	OPENSSL_ED25519_SIG_B64	= "+mLwLzbxD/gO3pUEiq0wpHjnvrcz8brjzdOqziKE4kek22r7ugINZFtaoZbNOWzmQpc9lONVqNbgbmLFasIMCg==";

	/** The public key of an Ed448 key made with {@code openssl genpkey -algorithm ed448}. */
	static final String	OPENSSL_ED448_PUBLIC	= "-----BEGIN PUBLIC KEY-----\n"
	    + "MEMwBQYDK2VxAzoAKDNzlcAKBWl93T+AxMKXWFX+CboB2cYfgyhscqMzehi/LOcS\n"
	    + "mhFUcYXLqCmNIrUe7pHO9008qRMA\n"
	    + "-----END PUBLIC KEY-----\n";

	/** The Ed448 signature of {@link #MESSAGE} from {@code openssl pkeyutl -sign -rawin}, as Base64. */
	static final String	OPENSSL_ED448_SIG_B64	= "LrvjLcHT1ideWf1oG6I2opfppXF3mYsYJKLSHK48PHGQD1fDbsFythdN7eITrbM6H1vTck3PUVKAHEXSbG1fFjI6+g9L"
	    + "ephJz9727jq6ZIFGFv1IrswIPmQOzjeAlZa/Y1JNhr6oYBEoraw2huwslSIA";

	/**
	 * Starts the runtime once for the class.
	 */
	@BeforeAll
	public static void setUp() {
		instance = BoxRuntime.getInstance( true );
	}

	/**
	 * Gives each test a new context and puts the OpenSSL fixtures in its variables scope.
	 */
	@BeforeEach
	public void setupEach() {
		context		= new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		variables	= context.getScopeNearby( VariablesScope.name );
		variables.put( Key.of( "message" ), MESSAGE );
		variables.put( Key.of( "edPrivate" ), OPENSSL_ED25519_PRIVATE );
		variables.put( Key.of( "edPublic" ), OPENSSL_ED25519_PUBLIC );
		variables.put( Key.of( "edSigHex" ), OPENSSL_ED25519_SIG_HEX );
		variables.put( Key.of( "edSigB64" ), OPENSSL_ED25519_SIG_B64 );
		variables.put( Key.of( "ed448Public" ), OPENSSL_ED448_PUBLIC );
		variables.put( Key.of( "ed448Sig" ), OPENSSL_ED448_SIG_B64 );
	}

	/**
	 * Runs a BoxLang expression and returns its value.
	 *
	 * @param expression The expression to evaluate.
	 *
	 * @return The value the expression stored in {@code result}.
	 */
	private Object run( String expression ) {
		instance.executeSource( "result = " + expression + ";", context );
		return variables.get( result );
	}

	/**
	 * Runs a BoxLang expression that must throw, and returns the exception.
	 *
	 * @param expression The expression to evaluate.
	 *
	 * @return The BoxRuntimeException it threw.
	 */
	private BoxRuntimeException fails( String expression ) {
		return assertThrows( BoxRuntimeException.class, () -> run( expression ) );
	}

	/**
	 * Verifies that signing with an OpenSSL key gives the exact bytes OpenSSL gave, since Ed25519 is deterministic.
	 */
	@DisplayName( "signatureCreate matches OpenSSL byte for byte" )
	@Test
	public void testCreateMatchesOpenSSL() {
		assertThat( run( "signatureCreate( message, edPrivate, 'Ed25519', 'hex' )" ) ).isEqualTo( OPENSSL_ED25519_SIG_HEX );
		assertThat( run( "signatureCreate( message, edPrivate, 'ed25519', 'base64' )" ) ).isEqualTo( OPENSSL_ED25519_SIG_B64 );
		Object binary = run( "signatureCreate( message, edPrivate )" );
		assertThat( binary ).isInstanceOf( byte[].class );
		assertThat( ( ( byte[] ) binary ).length ).isEqualTo( 64 );
	}

	/**
	 * Verifies that an OpenSSL signature checks out whether it is given as hex, Base64 or binary.
	 */
	@DisplayName( "signatureVerify accepts OpenSSL signatures as hex, Base64 or binary" )
	@Test
	public void testVerifyOpenSSLSignature() {
		assertThat( run( "signatureVerify( message, edSigHex, edPublic )" ) ).isEqualTo( true );
		assertThat( run( "signatureVerify( message, edSigB64, edPublic )" ) ).isEqualTo( true );
		assertThat( run( "signatureVerify( message, binaryDecode( edSigHex, 'hex' ), edPublic )" ) ).isEqualTo( true );
	}

	/**
	 * Verifies that changed data, a signature from another key, and the wrong public key are all rejected with false.
	 */
	@DisplayName( "signatureVerify returns false for changed data or the wrong key" )
	@Test
	public void testVerifyRejects() {
		assertThat( run( "signatureVerify( message & '!', edSigHex, edPublic )" ) ).isEqualTo( false );
		assertThat( run( "signatureVerify( message, signatureCreate( message, generateKeyPair( 'Ed25519' ).privatePem ), edPublic )" ) )
		    .isEqualTo( false );
		assertThat( run( "signatureVerify( message, edSigHex, generateKeyPair( 'Ed25519' ).publicPem )" ) ).isEqualTo( false );
	}

	/**
	 * Verifies that malformed signatures are treated as invalid, not as errors.
	 */
	@DisplayName( "signatureVerify returns false for malformed signatures" )
	@Test
	public void testVerifyMalformed() {
		assertThat( run( "signatureVerify( message, 'abcd', edPublic )" ) ).isEqualTo( false );
		assertThat( run( "signatureVerify( message, 'not a signature!', edPublic )" ) ).isEqualTo( false );
		assertThat( run( "signatureVerify( message, '', edPublic )" ) ).isEqualTo( false );
	}

	/**
	 * Verifies a round trip with generateKeyPair() keys in both PEM and Base64 DER form, for Ed25519 and Ed448.
	 */
	@DisplayName( "Round trip with generateKeyPair keys, PEM and DER, Ed25519 and Ed448" )
	@Test
	public void testRoundTrip() {
		instance.executeSource( """
		                        ed  = generateKeyPair( "Ed25519" );
		                        ed4 = generateKeyPair( "Ed448" );
		                        pemOk = signatureVerify( "data", signatureCreate( "data", ed.privatePem ), ed.publicPem );
		                        derOk = signatureVerify( "data", signatureCreate( "data", ed.privateKey ), ed.publicKey );
		                        mixOk = signatureVerify( "data", signatureCreate( "data", ed.privatePem ), ed.publicKey );
		                        ed448Sig = signatureCreate( "data", ed4.privatePem, "Ed448" );
		                        ed448Ok = signatureVerify( "data", ed448Sig, ed4.publicPem, "Ed448" );
		                        """, context );
		assertThat( variables.get( Key.of( "pemOk" ) ) ).isEqualTo( true );
		assertThat( variables.get( Key.of( "derOk" ) ) ).isEqualTo( true );
		assertThat( variables.get( Key.of( "mixOk" ) ) ).isEqualTo( true );
		assertThat( ( ( byte[] ) variables.get( Key.of( "ed448Sig" ) ) ).length ).isEqualTo( 114 );
		assertThat( variables.get( Key.of( "ed448Ok" ) ) ).isEqualTo( true );
	}

	/**
	 * Verifies that an Ed448 signature made by OpenSSL checks out.
	 */
	@DisplayName( "signatureVerify accepts an OpenSSL Ed448 signature" )
	@Test
	public void testVerifyOpenSSLEd448() {
		assertThat( run( "signatureVerify( message, ed448Sig, ed448Public, 'Ed448' )" ) ).isEqualTo( true );
		assertThat( run( "signatureVerify( message & '!', ed448Sig, ed448Public, 'Ed448' )" ) ).isEqualTo( false );
	}

	/**
	 * Verifies that binary data is signed as its raw bytes, the same as the string with those UTF-8 bytes.
	 */
	@DisplayName( "Binary data is signed as its bytes" )
	@Test
	public void testBinaryData() {
		variables.put( Key.of( "bytes" ), MESSAGE.getBytes( StandardCharsets.UTF_8 ) );
		assertThat( run( "signatureCreate( bytes, edPrivate, 'Ed25519', 'hex' )" ) ).isEqualTo( OPENSSL_ED25519_SIG_HEX );
		assertThat( run( "signatureVerify( bytes, edSigHex, edPublic )" ) ).isEqualTo( true );
	}

	/**
	 * Verifies that unsupported algorithms, including key pair algorithms that cannot sign, throw UnsupportedAlgorithm.
	 */
	@DisplayName( "Unsupported algorithms throw UnsupportedAlgorithm" )
	@Test
	public void testUnsupportedAlgorithm() {
		assertThat( fails( "signatureCreate( message, edPrivate, 'RSA' )" ).getType() ).isEqualTo( "UnsupportedAlgorithm" );
		assertThat( fails( "signatureVerify( message, edSigHex, edPublic, 'X25519' )" ).getType() ).isEqualTo( "UnsupportedAlgorithm" );
	}

	/**
	 * Verifies that unreadable keys, keys of the wrong type, and a public key given for signing throw InvalidKey.
	 */
	@DisplayName( "Bad keys throw InvalidKey" )
	@Test
	public void testInvalidKey() {
		assertThat( fails( "signatureCreate( message, 'not a key' )" ).getType() ).isEqualTo( "InvalidKey" );
		assertThat( fails( "signatureCreate( message, edPublic )" ).getType() ).isEqualTo( "InvalidKey" );
		assertThat( fails( "signatureVerify( message, edSigHex, edPrivate )" ).getType() ).isEqualTo( "InvalidKey" );
		assertThat( fails( "signatureVerify( message, edSigHex, ed448Public )" ).getType() ).isEqualTo( "InvalidKey" );
		assertThat( fails( "signatureVerify( message, edSigHex, generateKeyPair( 'RSA' ).publicPem )" ).getType() ).isEqualTo( "InvalidKey" );
	}

	/**
	 * Verifies that an unknown output encoding throws InvalidArgument.
	 */
	@DisplayName( "An unknown encoding throws InvalidArgument" )
	@Test
	public void testInvalidEncoding() {
		assertThat( fails( "signatureCreate( message, edPrivate, 'Ed25519', 'uu' )" ).getType() ).isEqualTo( "InvalidArgument" );
	}

}
