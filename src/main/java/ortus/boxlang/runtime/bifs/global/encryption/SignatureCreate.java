/**
 * [BoxLang]
 *
 * Copyright [2023] [Ortus Solutions, Corp]
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the
 * License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS"
 * BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the specific language
 * governing permissions and limitations under the License.
 */
package ortus.boxlang.runtime.bifs.global.encryption;

import ortus.boxlang.runtime.bifs.BIF;
import ortus.boxlang.runtime.bifs.BoxBIF;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.dynamic.casters.StringCaster;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Argument;
import ortus.boxlang.runtime.util.EncryptionUtil;

/**
 * Signs data with a private key, the signing half of signatureCreate() and signatureVerify().
 */
@BoxBIF( description = "Sign data with a private key (Ed25519, Ed448)" )
public class SignatureCreate extends BIF {

	/**
	 * Declares the arguments: data, privateKey, and the optional algorithm and encoding.
	 */
	public SignatureCreate() {
		super();
		declaredArguments = new Argument[] {
		    new Argument( true, Argument.ANY, Key.data ),
		    new Argument( true, Argument.STRING, Key.privateKey ),
		    new Argument( false, Argument.STRING, Key.algorithm, EncryptionUtil.DEFAULT_SIGNATURE_ALGORITHM ),
		    new Argument( false, Argument.STRING, Key.encoding, "binary" )
		};
	}

	/**
	 * Signs data with a private key and returns the signature. Ed25519 and Ed448 signatures are deterministic, so the same data and key
	 * always give the same signature, and they match what OpenSSL's {@code pkeyutl -sign -rawin} produces. Check a signature with
	 * signatureVerify().
	 *
	 * <pre>
	 * keys = generateKeyPair( "Ed25519" );
	 * sig = signatureCreate( "hello", keys.privatePem );
	 * signatureVerify( "hello", sig, keys.publicPem ); // true
	 * </pre>
	 *
	 * @argument.data The data to sign: a string, signed as its UTF-8 bytes, or a binary value.
	 *
	 * @argument.privateKey The private key as PEM or Base64 PKCS8 DER: the privatePem or privateKey value from generateKeyPair().
	 *
	 * @argument.algorithm Optional. The signature algorithm: Ed25519 (default) or Ed448, case insensitive.
	 *
	 * @argument.encoding Optional. How the signature is returned: binary (default), base64 or hex.
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param arguments Argument scope for the BIF.
	 *
	 * @return The signature: 64 bytes for Ed25519 or 114 for Ed448 when binary, otherwise a Base64 or lowercase hex string.
	 */
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		byte[] signature = EncryptionUtil.signatureCreate(
		    dataBytes( arguments.get( Key.data ) ),
		    arguments.getAsString( Key.privateKey ),
		    arguments.getAsString( Key.algorithm )
		);
		return EncryptionUtil.encodeSignature( signature, arguments.getAsString( Key.encoding ) );
	}

	/**
	 * Turns the data argument into the bytes that are signed: binary as is, anything else as the UTF-8 bytes of its string value.
	 *
	 * @param data The data argument.
	 *
	 * @return The bytes to sign or verify.
	 */
	static byte[] dataBytes( Object data ) {
		if ( data instanceof byte[] bytes ) {
			return bytes;
		}
		return StringCaster.cast( data ).getBytes( java.nio.charset.StandardCharsets.UTF_8 );
	}

}
