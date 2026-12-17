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

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * Reads the certificate chain a TLS endpoint presents.
 * <p>
 * The purpose here is to learn what the server has, not to decide whether to trust it, so the
 * handshake runs against a trust manager that accepts anything. That is what makes it possible
 * to install a certificate for a host whose certificate is not trusted yet, which is the whole
 * point of the install flow.
 */
public class CertificateFetcher {

	/**
	 * Default connect and handshake timeout in milliseconds.
	 */
	public static final int					DEFAULT_TIMEOUT_MILLIS	= 10000;

	/**
	 * Matches a dotted IPv4 literal, so SNI is not attempted for one.
	 */
	private static final Pattern			IPV4_PATTERN			= Pattern.compile( "\\d{1,3}(\\.\\d{1,3}){3}" );

	/**
	 * Accepts any chain, so the handshake completes and the peer certificates can be read.
	 */
	private static final X509TrustManager	TRUST_ALL				= new X509TrustManager() {

																		/**
																		 * {@inheritDoc}
																		 */
																		@Override
																		public void checkClientTrusted( X509Certificate[] chain, String authType ) {
																			// Capturing only
																		}

																		/**
																		 * {@inheritDoc}
																		 */
																		@Override
																		public void checkServerTrusted( X509Certificate[] chain, String authType ) {
																			// Capturing only
																		}

																		/**
																		 * {@inheritDoc}
																		 */
																		@Override
																		public X509Certificate[] getAcceptedIssuers() {
																			return new X509Certificate[ 0 ];
																		}
																	};

	/**
	 * Puts the host into the handshake's server name indication, so the server knows which certificate
	 * to present. An IP literal is skipped: SNI must carry a host name, never an address.
	 *
	 * @param socket The socket whose handshake is about to start.
	 * @param host   The host the chain is being read from.
	 */
	private static void applyServerName( SSLSocket socket, String host ) {
		if ( isIpLiteral( host ) ) {
			return;
		}
		try {
			SSLParameters parameters = socket.getSSLParameters();
			parameters.setServerNames( List.of( new SNIHostName( host ) ) );
			socket.setSSLParameters( parameters );
		} catch ( IllegalArgumentException e ) {
			// A name that SNIHostName will not accept is simply not advertised.
		}
	}

	/**
	 * Reports whether a host is an address rather than a name.
	 *
	 * @param host The host to test.
	 *
	 * @return True for an IPv4 or IPv6 literal.
	 */
	private static boolean isIpLiteral( String host ) {
		// Any colon means IPv6, which never appears in a host name.
		if ( host.indexOf( ':' ) > -1 ) {
			return true;
		}
		return IPV4_PATTERN.matcher( host ).matches();
	}

	/**
	 * Utility class; not instantiable.
	 */
	private CertificateFetcher() {
		// Static helpers only
	}

	/**
	 * Connects to a host and returns the chain it presents, using the default timeout.
	 *
	 * @param host The host name.
	 * @param port The TLS port.
	 *
	 * @return The presented chain, leaf first.
	 *
	 * @throws BoxRuntimeException If the host cannot be reached or the handshake fails.
	 */
	public static X509Certificate[] fetch( String host, int port ) {
		return fetch( host, port, DEFAULT_TIMEOUT_MILLIS );
	}

	/**
	 * Connects to a host and returns the chain it presents.
	 * <p>
	 * The whole operation — name lookup, connection, handshake and reading the chain — is bounded by one
	 * deadline. The work runs on a separate thread so the caller can stop waiting when the deadline
	 * passes: the phases inside keep their own limits, but nothing guarantees they will honour them, and
	 * a name lookup in particular cannot be interrupted. Whatever that thread does after the deadline is
	 * its own business; this call has already given up.
	 *
	 * @param host          The host name.
	 * @param port          The TLS port.
	 * @param timeoutMillis How long the whole operation may take.
	 *
	 * @return The presented chain, leaf first.
	 *
	 * @throws BoxRuntimeException If the host cannot be reached, the handshake fails, or the deadline passes.
	 */
	public static X509Certificate[] fetch( String host, int port, int timeoutMillis ) {
		// Declared outside the try so the timeout branch can still abandon the worker it started.
		Future<X509Certificate[]> future = null;

		try {
			// Submitted inside the try, so a fetch that races a shutdown is reported as the one failure type
			// a caller may ever see, rather than letting a raw rejection escape.
			future = executor().submit( () -> fetchBlocking( host, port, timeoutMillis ) );

			return future.get( timeoutMillis, TimeUnit.MILLISECONDS );
		} catch ( TimeoutException e ) {
			// Abandoned rather than awaited. Cancelling is a request, not a guarantee, which is exactly why
			// the waiting is done here instead of inside the worker.
			if ( future != null ) {
				future.cancel( true );
			}
			throw new BoxRuntimeException( "Gave up after " + timeoutMillis + "ms reading the certificate chain from [" + host + ":" + port + "]" );
		} catch ( ExecutionException e ) {
			Throwable cause = ( e.getCause() != null ) ? e.getCause() : e;
			if ( cause instanceof BoxRuntimeException boxException ) {
				throw boxException;
			}
			throw new BoxRuntimeException( "Unable to read the certificate chain from [" + host + ":" + port + "]", cause );
		} catch ( InterruptedException e ) {
			Thread.currentThread().interrupt();
			throw new BoxRuntimeException( "Interrupted while reading the certificate chain from [" + host + ":" + port + "]", e );
		} catch ( RejectedExecutionException e ) {
			// The executor was shut down underneath us, which happens when a fetch races a runtime shutdown.
			throw new BoxRuntimeException( "Unable to read the certificate chain from [" + host + ":" + port + "]: the resolver was shut down", e );
		}
	}

	/**
	 * Does the actual work for a fetch. Runs on the executor thread, so the caller can walk away from it.
	 *
	 * @param host          The host name.
	 * @param port          The TLS port.
	 * @param timeoutMillis The per-phase timeout, used for the connection and the handshake.
	 *
	 * @return The presented chain, leaf first.
	 *
	 * @throws BoxRuntimeException If the host cannot be reached or the handshake fails.
	 */
	private static X509Certificate[] fetchBlocking( String host, int port, int timeoutMillis ) {
		try {
			SSLContext context = SSLContext.getInstance( "TLS" );
			context.init( null, new TrustManager[] { TRUST_ALL }, new SecureRandom() );

			// Resolved here, on this thread. A lookup that never answers simply leaves this thread parked;
			// the caller has its own deadline and does not wait for it.
			InetAddress address = InetAddress.getByName( host );

			try ( SSLSocket socket = ( SSLSocket ) context.getSocketFactory().createSocket() ) {
				// The handshake must carry the server name (SNI), or a host behind SNI-based virtual
				// hosting presents its default certificate instead of its own. The name is used, not the
				// resolved address, because SNI must carry a name.
				applyServerName( socket, host );
				// Connect to the address already resolved above, so this step does no name lookup of its own.
				socket.connect( new InetSocketAddress( address, port ), timeoutMillis );
				socket.setSoTimeout( timeoutMillis );
				socket.startHandshake();

				List<X509Certificate> chain = new ArrayList<>();
				for ( Certificate certificate : socket.getSession().getPeerCertificates() ) {
					if ( certificate instanceof X509Certificate x509 ) {
						chain.add( x509 );
					}
				}

				if ( chain.isEmpty() ) {
					throw new BoxRuntimeException( "The server at [" + host + ":" + port + "] presented no certificates" );
				}
				return chain.toArray( new X509Certificate[ 0 ] );
			}
		} catch ( BoxRuntimeException e ) {
			throw e;
		} catch ( Exception e ) {
			throw new BoxRuntimeException( "Unable to read the certificate chain from [" + host + ":" + port + "]", e );
		}
	}

	/**
	 * The shared executor that runs fetches. It is never closed, because closing waits for running tasks
	 * and a task stuck in a name lookup cannot be interrupted, which would block the caller for as long as
	 * the lookup took. It is shut down on runtime shutdown instead, which does not wait.
	 */
	private static volatile ExecutorService executor = newExecutor();

	/**
	 * Supplies the executor that runs fetches, creating a new one when the previous was shut down.
	 * Recreating matters because shutdown is permanent, and a runtime can be started again in the same
	 * JVM, which would otherwise leave every later fetch rejected.
	 *
	 * @return The executor to submit a fetch to.
	 */
	private static ExecutorService executor() {
		ExecutorService current = executor;
		if ( current.isShutdown() ) {
			synchronized ( CertificateFetcher.class ) {
				if ( executor.isShutdown() ) {
					executor = newExecutor();
				}
				return executor;
			}
		}
		return current;
	}

	/**
	 * Creates a fetch executor.
	 *
	 * @return A new executor, one virtual thread per fetch.
	 */
	private static ExecutorService newExecutor() {
		return Executors.newVirtualThreadPerTaskExecutor();
	}

	/**
	 * Shuts the executor down without waiting. Safe to call at any time, and idempotent. A fetch that is
	 * already running is abandoned either way, since nothing here can cancel a name lookup. A later fetch
	 * simply starts a fresh executor.
	 */
	public static void shutdown() {
		executor.shutdownNow();
	}
}
