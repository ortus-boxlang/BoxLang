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

@BoxBIF( description = "Lists the certificate chain a host presents, or every certificate in the trust stores BoxLang uses" )
public class SSLCertificateList extends BIF {

	private static final HttpService httpService = BoxRuntime.getInstance().getHttpService();

	/**
	 * Constructor
	 */
	public SSLCertificateList() {
		super();
		declaredArguments = new Argument[] {
		    new Argument( false, Argument.STRING, Key.host ),
		    new Argument( false, Argument.INTEGER, Key.port, CertImportTarget.DEFAULT_PORT )
		};
	}

	/**
	 * Returns one row per certificate. With a host, the rows describe the chain that host presents,
	 * whether or not it is trusted. Without a host, they describe every certificate in every trust store
	 * consulted: the store you supply (when configured), the store BoxLang manages, Java's default trust
	 * store, and the operating system trust store (when enabled). A certificate present in more than one
	 * store appears once per store; the {@code type} and {@code path} columns say where each row came
	 * from.
	 *
	 * <pre>
	 * // Every certificate BoxLang trusts beyond the JVM default
	 * certs = sslCertificateList()
	 *
	 * // What a host presents right now
	 * certs = sslCertificateList( "myintranetsite.com" )
	 * certs = sslCertificateList( "https://myintranetsite.com:8443/" )
	 * </pre>
	 *
	 * @param context   The context in which the BIF is being invoked
	 * @param arguments The arguments to the BIF
	 *
	 * @argument.host The host to read the certificate chain from. A scheme, a path and an explicit
	 *                port are accepted and reduced to the endpoint, so a URL may be pasted directly.
	 *                When omitted, the certificates in every trust store consulted are listed instead.
	 *
	 * @argument.port The TLS port. Ignored when the host names one. The default is 443.
	 *
	 * @return A query with one row per certificate, with the columns {@code alias}, {@code type},
	 *         {@code path}, {@code subject}, {@code issuer}, {@code serialNumber}, {@code notBefore},
	 *         {@code notAfter}, {@code sigAlgName}, {@code version}, {@code isCA}, {@code keyUsage},
	 *         {@code extendedKeyUsage}, {@code subjectAltNames}, {@code publicKeyAlgorithm},
	 *         {@code fingerprintSHA256}, {@code fingerprintSHA1} and {@code certificate}. For a host
	 *         chain, {@code type} and {@code path} are empty.
	 */
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		// The manager reads the certificates; this BIF turns them into the returned query.
		return httpService.getTrustStoreManager().describe(
		    httpService.getTrustStoreManager().list(
		        arguments.getAsString( Key.host ),
		        arguments.getAsInteger( Key.port )
		    )
		);
	}
}
