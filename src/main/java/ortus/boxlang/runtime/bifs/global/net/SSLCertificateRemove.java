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
package ortus.boxlang.runtime.bifs.global.net;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.bifs.BIF;
import ortus.boxlang.runtime.bifs.BoxBIF;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.HttpService;
import ortus.boxlang.runtime.types.Argument;

@BoxBIF( description = "Removes a certificate from the trust store BoxLang manages, or from a trust store named by path" )
public class SSLCertificateRemove extends BIF {

	private static final HttpService httpService = BoxRuntime.getInstance().getHttpService();

	/**
	 * Constructor
	 */
	public SSLCertificateRemove() {
		super();
		declaredArguments = new Argument[] {
		    new Argument( true, Argument.STRING, Key.alias ),
		    new Argument( false, Argument.STRING, Key.path ),
		    new Argument( false, Argument.STRING, Key.password )
		};
	}

	/**
	 * Removes a certificate from the store BoxLang manages, or from the store the caller names.
	 * <p>
	 * The certificate is named by its alias or by any of its fingerprints. The alias is whatever the
	 * listing reports; for a certificate BoxLang installed that is the SHA-256 fingerprint, so the
	 * fingerprint itself works too. SHA-256 and SHA-1 fingerprints are both accepted, in any case, with or
	 * without the spaces or colons they are usually displayed with.
	 * <p>
	 * Removing from the store BoxLang manages takes effect immediately: the running trust manager is
	 * refreshed and cached HTTP clients are cleared, so the very next HTTP call builds a fresh client
	 * that no longer trusts the certificate. No JVM restart is needed.
	 *
	 * <pre>
	 * // Remove a certificate BoxLang installed, by its alias or fingerprint
	 * sslCertificateRemove( "a3f1...9c" )
	 *
	 * // Accepts the fingerprint exactly as sslCertificateList reports it
	 * sslCertificateRemove( "A3 F1 ... 9C" )
	 *
	 * // Remove from a store other than the managed one
	 * sslCertificateRemove( "a3f1...9c", "/etc/boxlang/other.p12", "changeit" )
	 * </pre>
	 *
	 * @param context   The context in which the BIF is being invoked
	 * @param arguments The arguments to the BIF
	 *
	 * @argument.alias The alias of the certificate to remove, or any of its fingerprints: SHA-256 or SHA-1,
	 *                 in any case, with or without separators. Case is ignored for fingerprints.
	 *
	 * @argument.path The trust store to remove from. The default is the store BoxLang manages. Naming that
	 *                store is the same as omitting this argument. The store supplied as externalStore is
	 *                refused, since it is read-only. Any other file is read and written, but is not part of
	 *                the lookup chain unless it is supplied as externalStore.
	 *
	 * @argument.password The password of the trust store named by path. Only used for a file other than the
	 *                    store BoxLang manages, which always uses security.ssl.trust.storePassword.
	 *
	 * @return True when a certificate was removed, false when the store does not exist or nothing matched.
	 */
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		return httpService.getTrustStoreManager().remove(
		    arguments.getAsString( Key.alias ),
		    arguments.getAsString( Key.path ),
		    arguments.getAsString( Key.password )
		);
	}
}
