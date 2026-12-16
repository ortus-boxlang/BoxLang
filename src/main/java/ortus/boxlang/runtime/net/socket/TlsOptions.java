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
package ortus.boxlang.runtime.net.socket;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import ortus.boxlang.runtime.dynamic.casters.BooleanCaster;
import ortus.boxlang.runtime.dynamic.casters.StringCaster;
import ortus.boxlang.runtime.dynamic.casters.StructCaster;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * The TLS settings of a socket: what the <code>tls</code> option of <code>socketNew()</code> and the argument of <code>startTls()</code> mean.
 * <p>
 * <code>tls: true</code> verifies the other side against the default trust store. A struct can set:
 * <ul>
 * <li><code>verify</code> - check the certificate chain and the host name (default true).</li>
 * <li><code>trust</code> - a PEM file with extra certificate authorities to trust. A server that asks for client certificates trusts only these.</li>
 * <li><code>clientCert</code> and <code>clientCertPassword</code> - the identity to present, a PKCS12 file and its password, for a client or a server.</li>
 * <li><code>serverName</code> - the name to send and to check instead of the host that was connected to.</li>
 * <li><code>clientAuth</code> - on a server, <code>"required"</code> makes every client present a certificate.</li>
 * </ul>
 */
public final class TlsOptions {

	/**
	 * The option names a TLS struct may hold.
	 */
	private static final Set<Key>	KNOWN_KEYS	= Set.of( Key.verify, Key.trust, Key.clientCert, Key.clientCertPassword, Key.serverName, Key.clientAuth );

	/**
	 * Whether the certificate chain and the host name are checked.
	 */
	private final boolean			verify;

	/**
	 * The PEM file with extra certificate authorities, or null.
	 */
	private final String			trust;

	/**
	 * The PKCS12 file with the certificate and private key to present, or null.
	 */
	private final String			clientCert;

	/**
	 * The password of the PKCS12 file, or null.
	 */
	private final String			clientCertPassword;

	/**
	 * The name to send and to check instead of the connected host, or null.
	 */
	private final String			serverName;

	/**
	 * Whether a server demands a certificate from every client.
	 */
	private final boolean			clientAuthRequired;

	/**
	 * Creates the settings.
	 *
	 * @param verify             Whether the certificate chain and the host name are checked.
	 * @param trust              The PEM file with extra certificate authorities, or null.
	 * @param clientCert         The PKCS12 file with the identity to present, or null.
	 * @param clientCertPassword The password of the PKCS12 file, or null.
	 * @param serverName         The name to send and to check, or null for the connected host.
	 * @param clientAuthRequired Whether a server demands a certificate from every client.
	 */
	private TlsOptions( boolean verify, String trust, String clientCert, String clientCertPassword, String serverName, boolean clientAuthRequired ) {
		this.verify				= verify;
		this.trust				= trust;
		this.clientCert			= clientCert;
		this.clientCertPassword	= clientCertPassword;
		this.serverName			= serverName;
		this.clientAuthRequired	= clientAuthRequired;
	}

	/**
	 * Reads the <code>tls</code> option.
	 *
	 * @param value Null or <code>false</code> for no TLS, <code>true</code> for the defaults, or a struct of settings.
	 *
	 * @return The settings, or null when TLS is off.
	 *
	 * @throws BoxRuntimeException of type <code>SocketException</code> for an unknown setting or a value of the wrong kind.
	 */
	public static TlsOptions from( Object value ) {
		if ( value == null ) {
			return null;
		}
		if ( value instanceof Boolean enabled ) {
			return enabled ? new TlsOptions( true, null, null, null, null, false ) : null;
		}
		IStruct options = StructCaster.cast( value, false );
		if ( options == null ) {
			throw SocketErrors.error( "The tls option must be true, false or a struct" );
		}
		for ( Key key : options.keySet() ) {
			if ( !KNOWN_KEYS.contains( key ) ) {
				throw SocketErrors.error( "Unknown tls option [" + key.getName() + "]. Valid options are: "
				    + KNOWN_KEYS.stream().map( Key::getName ).sorted().collect( Collectors.joining( ", " ) ) );
			}
		}
		Object	clientAuth			= options.get( Key.clientAuth );
		boolean	clientAuthRequired	= clientAuth != null && !Boolean.FALSE.equals( BooleanCaster.cast( clientAuth, false ) );
		if ( clientAuthRequired && !"required".equalsIgnoreCase( StringCaster.cast( clientAuth ) ) ) {
			throw SocketErrors.error( "The tls option clientAuth must be false or \"required\"" );
		}
		Object verify = options.get( Key.verify );
		return new TlsOptions(
		    verify == null || !Boolean.FALSE.equals( BooleanCaster.cast( verify, false ) ),
		    text( options, Key.trust ),
		    text( options, Key.clientCert ),
		    text( options, Key.clientCertPassword ),
		    text( options, Key.serverName ),
		    clientAuthRequired
		);
	}

	/**
	 * Reads a setting as text.
	 *
	 * @param options The TLS struct.
	 * @param key     The setting key.
	 *
	 * @return The value as text, or null when it is not set or empty.
	 */
	private static String text( IStruct options, Key key ) {
		Object value = options.get( key );
		if ( value == null ) {
			return null;
		}
		String text = StringCaster.cast( value );
		return text.isEmpty() ? null : text;
	}

	/**
	 * Whether the certificate chain and the host name are checked.
	 *
	 * @return True unless <code>verify: false</code> was given.
	 */
	public boolean verify() {
		return this.verify;
	}

	/**
	 * The name to send and to check instead of the connected host.
	 *
	 * @return The name, or null to use the connected host.
	 */
	public String serverName() {
		return this.serverName;
	}

	/**
	 * Whether a server demands a certificate from every client.
	 *
	 * @return True for <code>clientAuth: "required"</code>.
	 */
	public boolean clientAuthRequired() {
		return this.clientAuthRequired;
	}

	/**
	 * Builds the TLS context for the side that connects.
	 *
	 * @return A context that trusts the default roots plus the <code>trust</code> file, or everything when <code>verify</code> is false.
	 *
	 * @throws BoxRuntimeException of type <code>SocketException</code> when a certificate file cannot be read.
	 */
	public SSLContext clientContext() {
		return context( this.verify ? clientTrust() : new TrustManager[] { new TrustEverything() } );
	}

	/**
	 * Builds the TLS context for the side that listens.
	 *
	 * @return A context that presents the <code>clientCert</code> identity and, for <code>clientAuth: "required"</code>, trusts only the <code>trust</code> file.
	 *
	 * @throws BoxRuntimeException of type <code>SocketException</code> when a certificate file cannot be read, when the server has no identity, or when client
	 *                             certificates are required without a <code>trust</code> file.
	 */
	public SSLContext serverContext() {
		if ( this.clientCert == null ) {
			throw SocketErrors.error( "A TLS server needs the tls option clientCert, the PKCS12 file with its certificate and private key" );
		}
		if ( this.clientAuthRequired && this.trust == null ) {
			throw SocketErrors
			    .error( "The tls option clientAuth \"required\" needs the tls option trust, the PEM file with the certificate authorities of the clients" );
		}
		return context( this.clientAuthRequired ? new TrustManager[] { trustedFromFile() } : null );
	}

	/**
	 * Creates a TLS context.
	 *
	 * @param trustManagers What decides whom to trust, or null for the default.
	 *
	 * @return The context.
	 */
	private SSLContext context( TrustManager[] trustManagers ) {
		try {
			SSLContext context = SSLContext.getInstance( "TLS" );
			context.init( keyManagers(), trustManagers, null );
			return context;
		} catch ( GeneralSecurityException e ) {
			throw SocketErrors.error( "Could not set up TLS: " + e.getMessage(), e );
		}
	}

	/**
	 * Loads the identity to present.
	 *
	 * @return The key managers for the <code>clientCert</code> file, or null when there is none.
	 */
	private KeyManager[] keyManagers() {
		if ( this.clientCert == null ) {
			return null;
		}
		try ( InputStream in = Files.newInputStream( Path.of( this.clientCert ) ) ) {
			char[]		password	= this.clientCertPassword == null ? new char[ 0 ] : this.clientCertPassword.toCharArray();
			KeyStore	store		= KeyStore.getInstance( "PKCS12" );
			store.load( in, password );
			KeyManagerFactory factory = KeyManagerFactory.getInstance( KeyManagerFactory.getDefaultAlgorithm() );
			factory.init( store, password );
			return factory.getKeyManagers();
		} catch ( IOException | GeneralSecurityException e ) {
			throw SocketErrors.error( "Could not read the tls clientCert file [" + this.clientCert + "]: " + e.getMessage(), e );
		}
	}

	/**
	 * Builds what a verifying client trusts: the default roots, and the <code>trust</code> file when there is one.
	 *
	 * @return The trust managers.
	 */
	private TrustManager[] clientTrust() {
		try {
			TrustManagerFactory defaults = TrustManagerFactory.getInstance( TrustManagerFactory.getDefaultAlgorithm() );
			defaults.init( ( KeyStore ) null );
			if ( this.trust == null ) {
				return defaults.getTrustManagers();
			}
			return new TrustManager[] { new FirstTrusting( List.of( ( X509TrustManager ) defaults.getTrustManagers()[ 0 ], trustedFromFile() ) ) };
		} catch ( GeneralSecurityException e ) {
			throw SocketErrors.error( "Could not set up TLS: " + e.getMessage(), e );
		}
	}

	/**
	 * Builds a trust manager that trusts only the certificates of the <code>trust</code> file.
	 *
	 * @return The trust manager.
	 */
	private X509TrustManager trustedFromFile() {
		try ( InputStream in = Files.newInputStream( Path.of( this.trust ) ) ) {
			Collection<? extends Certificate>	certificates	= CertificateFactory.getInstance( "X.509" ).generateCertificates( in );
			KeyStore							store			= KeyStore.getInstance( "PKCS12" );
			store.load( null, null );
			int index = 0;
			for ( Certificate certificate : certificates ) {
				store.setCertificateEntry( "trust-" + index++, certificate );
			}
			if ( index == 0 ) {
				throw new CertificateException( "the file holds no certificate" );
			}
			TrustManagerFactory factory = TrustManagerFactory.getInstance( TrustManagerFactory.getDefaultAlgorithm() );
			factory.init( store );
			return ( X509TrustManager ) factory.getTrustManagers()[ 0 ];
		} catch ( IOException | GeneralSecurityException e ) {
			throw SocketErrors.error( "Could not read the tls trust file [" + this.trust + "]: " + e.getMessage(), e );
		}
	}

	/**
	 * Trusts a certificate when any of several trust managers does.
	 */
	private static final class FirstTrusting implements X509TrustManager {

		/**
		 * The trust managers to ask, in order.
		 */
		private final List<X509TrustManager> managers;

		/**
		 * Creates the combined trust manager.
		 *
		 * @param managers The trust managers to ask, in order.
		 */
		FirstTrusting( List<X509TrustManager> managers ) {
			this.managers = managers;
		}

		/**
		 * {@inheritDoc}
		 */
		@Override
		public void checkClientTrusted( X509Certificate[] chain, String authType ) throws CertificateException {
			check( chain, authType, true );
		}

		/**
		 * {@inheritDoc}
		 */
		@Override
		public void checkServerTrusted( X509Certificate[] chain, String authType ) throws CertificateException {
			check( chain, authType, false );
		}

		/**
		 * Asks each trust manager until one accepts the chain.
		 *
		 * @param chain    The certificate chain of the other side.
		 * @param authType The key exchange type.
		 * @param client   True to check the chain of a client, false for a server.
		 *
		 * @throws CertificateException when none of the trust managers accepts the chain.
		 */
		private void check( X509Certificate[] chain, String authType, boolean client ) throws CertificateException {
			CertificateException failure = null;
			for ( X509TrustManager manager : this.managers ) {
				try {
					if ( client ) {
						manager.checkClientTrusted( chain, authType );
					} else {
						manager.checkServerTrusted( chain, authType );
					}
					return;
				} catch ( CertificateException e ) {
					failure = failure == null ? e : failure;
				}
			}
			throw failure;
		}

		/**
		 * {@inheritDoc}
		 */
		@Override
		public X509Certificate[] getAcceptedIssuers() {
			List<X509Certificate> issuers = new ArrayList<>();
			this.managers.forEach( manager -> issuers.addAll( List.of( manager.getAcceptedIssuers() ) ) );
			return issuers.toArray( new X509Certificate[ 0 ] );
		}
	}

	/**
	 * Trusts every certificate. Used only for <code>verify: false</code>.
	 */
	private static final class TrustEverything implements X509TrustManager {

		/**
		 * Creates the trust manager that trusts everything.
		 */
		TrustEverything() {
		}

		/**
		 * {@inheritDoc}
		 */
		@Override
		public void checkClientTrusted( X509Certificate[] chain, String authType ) {
			// verify: false accepts any certificate
		}

		/**
		 * {@inheritDoc}
		 */
		@Override
		public void checkServerTrusted( X509Certificate[] chain, String authType ) {
			// verify: false accepts any certificate
		}

		/**
		 * {@inheritDoc}
		 */
		@Override
		public X509Certificate[] getAcceptedIssuers() {
			return new X509Certificate[ 0 ];
		}
	}

}
