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
import ortus.boxlang.runtime.net.ssl.CertImportTarget;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.HttpService;
import ortus.boxlang.runtime.types.Argument;

@BoxBIF( description = "Installs the certificate chain a host presents into the trust store BoxLang manages" )
public class SSLCertificateInstall extends BIF {

	private static final HttpService httpService = BoxRuntime.getInstance().getHttpService();

	/**
	 * Constructor
	 */
	public SSLCertificateInstall() {
		super();
		declaredArguments = new Argument[] {
		    new Argument( true, Argument.STRING, Key.host ),
		    new Argument( false, Argument.INTEGER, Key.port, CertImportTarget.DEFAULT_PORT ),
		    new Argument( false, Argument.STRING, Key.path ),
		    new Argument( false, Argument.STRING, Key.password )
		};
	}

	/**
	 * Connects to the host, reads the certificate chain it presents, and writes the whole chain into the
	 * store BoxLang manages. A store you supply is read, never written.
	 * <p>
	 * An install into the managed store takes effect immediately: the running trust manager is refreshed
	 * and cached HTTP clients are cleared, so the very next HTTP call builds a fresh client that trusts
	 * the new certificate. No JVM restart is needed. A repeat install of the same certificate overwrites
	 * its own entry, since the alias is the certificate fingerprint.
	 *
	 * <pre>
	 * // Trust the chain an intranet host presents
	 * sslCertificateInstall( "myintranetsite.com" )
	 *
	 * // A non-standard port, either as an argument or in the host
	 * sslCertificateInstall( "myintranetsite.com", 8443 )
	 * sslCertificateInstall( "https://myintranetsite.com:8443/" )
	 *
	 * // Install into a store other than the managed one, which does not change trust
	 * sslCertificateInstall( "myintranetsite.com", 443, "/etc/boxlang/corp-ca.p12", "changeit" )
	 * </pre>
	 *
	 * @param context   The context in which the BIF is being invoked
	 * @param arguments The arguments to the BIF
	 *
	 * @argument.host The host to read the certificate chain from. A scheme, a path and an explicit
	 *                port are accepted and reduced to the endpoint, so a URL may be pasted directly.
	 *
	 * @argument.port The TLS port. Ignored when the host names one. The default is 443.
	 *
	 * @argument.path The trust store to install into. The default is the store BoxLang manages. Naming that
	 *                store is the same as omitting this argument, so the certificate still takes effect
	 *                without a restart. The store supplied as externalStore is refused, since it is
	 *                read-only. Any other file is written but not trusted, because it is not part of the
	 *                lookup chain until it is supplied as externalStore.
	 *
	 * @argument.password The password of the trust store named by path. Only used for a file other than the
	 *                    store BoxLang manages, which always uses security.ssl.trust.storePassword.
	 *
	 * @return A query with one row per certificate that was stored, with the same columns the listing BIF
	 *         returns: alias, type, path, subject, issuer, serialNumber, notBefore, notAfter, sigAlgName,
	 *         version, isCA, keyUsage, extendedKeyUsage, subjectAltNames, publicKeyAlgorithm,
	 *         fingerprintSHA256, fingerprintSHA1 and certificate. {@code type} is {@code managed} for
	 *         the managed store and empty for a per-call file, and {@code path} is the file it was stored
	 *         in.
	 */
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		CertImportTarget target = CertImportTarget.parse(
		    arguments.getAsString( Key.host ),
		    arguments.getAsInteger( Key.port )
		);

		// The manager stores the chain; this BIF turns the stored certificates into the returned query.
		return httpService.getTrustStoreManager().describe(
		    httpService.getTrustStoreManager().install(
		        target,
		        arguments.getAsString( Key.path ),
		        arguments.getAsString( Key.password )
		    )
		);
	}
}
