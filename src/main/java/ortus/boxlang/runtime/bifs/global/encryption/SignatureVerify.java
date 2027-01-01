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
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Argument;
import ortus.boxlang.runtime.util.EncryptionUtil;

/**
 * Checks a signature with a public key, the checking half of signatureCreate() and signatureVerify().
 */
@BoxBIF( description = "Verify a signature with a public key (Ed25519, Ed448)" )
public class SignatureVerify extends BIF {

	/**
	 * Declares the arguments: data, signature, publicKey, and the optional algorithm.
	 */
	public SignatureVerify() {
		super();
		declaredArguments = new Argument[] {
		    new Argument( true, Argument.ANY, Key.data ),
		    new Argument( true, Argument.ANY, Key.signature ),
		    new Argument( true, Argument.STRING, Key.publicKey ),
		    new Argument( false, Argument.STRING, Key.algorithm, EncryptionUtil.DEFAULT_SIGNATURE_ALGORITHM )
		};
	}

	/**
	 * Checks that a signature was made over the data by the private key that matches the public key. A wrong, changed or malformed
	 * signature returns false; only a key that cannot be read or an unsupported algorithm throws.
	 *
	 * <pre>
	 * publicKey = fileRead( "release.pub" );
	 * if ( !signatureVerify( fileReadBinary( "catalog.json" ), fileReadBinary( "catalog.json.sig" ), publicKey ) ) {
	 *     throw( type = "SignatureInvalid", message = "The catalog signature does not match" );
	 * }
	 * </pre>
	 *
	 * @argument.data The exact data that was signed: a string, read as its UTF-8 bytes, or a binary value.
	 *
	 * @argument.signature The signature: a binary value, or a hex or Base64 string.
	 *
	 * @argument.publicKey The public key as PEM or Base64 X.509 SPKI DER: the publicPem or publicKey value from generateKeyPair(), or an
	 *                     OpenSSL public key file.
	 *
	 * @argument.algorithm Optional. The signature algorithm: Ed25519 (default) or Ed448, case insensitive.
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param arguments Argument scope for the BIF.
	 *
	 * @return True when the signature is valid, false otherwise.
	 */
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		return EncryptionUtil.signatureVerify(
		    SignatureCreate.dataBytes( arguments.get( Key.data ) ),
		    EncryptionUtil.decodeSignature( arguments.get( Key.signature ) ),
		    arguments.getAsString( Key.publicKey ),
		    arguments.getAsString( Key.algorithm )
		);
	}

}
