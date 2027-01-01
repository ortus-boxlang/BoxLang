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

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests the composite trust manager's source order and, in particular, that the OS store is read
 * only after the external store and the JVM default have both refused a chain, and at most once.
 */
public class CompositeX509TrustManagerTest {

	/**
	 * The chain handed to the trust managers. The stubs never look at it, so any non-empty chain
	 * stands in for a real one.
	 */
	private static X509Certificate[]	chain;

	/**
	 * Certificates taken from the JVM default trust store, used so issued-issuer assertions have
	 * real material without minting certificates.
	 */
	private static X509Certificate[]	realCertificates;

	/**
	 * Captures a chain and real certificates from the JVM default trust store.
	 */
	@BeforeAll
	public static void setUp() {
		try {
			TrustManagerFactory factory = TrustManagerFactory.getInstance( TrustManagerFactory.getDefaultAlgorithm() );
			factory.init( ( KeyStore ) null );
			for ( TrustManager manager : factory.getTrustManagers() ) {
				if ( manager instanceof X509TrustManager x509 ) {
					realCertificates = x509.getAcceptedIssuers();
					break;
				}
			}
		} catch ( Exception e ) {
			realCertificates = new X509Certificate[ 0 ];
		}
		if ( realCertificates == null ) {
			realCertificates = new X509Certificate[ 0 ];
		}
		chain = realCertificates.length > 0 ? new X509Certificate[] { realCertificates[ 0 ] } : new X509Certificate[ 0 ];
	}

	/**
	 * A trust manager that records how often it was asked, and accepts or refuses on demand.
	 */
	private static class StubTrustManager implements X509TrustManager {

		/**
		 * Whether this manager accepts chains.
		 */
		private final boolean			accept;

		/**
		 * Counts server chain validations.
		 */
		private final AtomicInteger		serverChecks	= new AtomicInteger();

		/**
		 * Counts client chain validations.
		 */
		private final AtomicInteger		clientChecks	= new AtomicInteger();

		/**
		 * Counts issuer requests.
		 */
		private final AtomicInteger		issuerRequests	= new AtomicInteger();

		/**
		 * The issuers reported by this manager.
		 */
		private final X509Certificate[]	issuers;

		/**
		 * Creates the stub.
		 *
		 * @param accept  Whether chains are accepted.
		 * @param issuers The issuers to report.
		 */
		StubTrustManager( boolean accept, X509Certificate[] issuers ) {
			this.accept		= accept;
			this.issuers	= issuers;
		}

		/**
		 * {@inheritDoc}
		 */
		@Override
		public void checkClientTrusted( X509Certificate[] chain, String authType ) throws CertificateException {
			this.clientChecks.incrementAndGet();
			if ( !this.accept ) {
				throw new CertificateException( "client chain rejected by the stub" );
			}
		}

		/**
		 * {@inheritDoc}
		 */
		@Override
		public void checkServerTrusted( X509Certificate[] chain, String authType ) throws CertificateException {
			this.serverChecks.incrementAndGet();
			if ( !this.accept ) {
				throw new CertificateException( "server chain rejected by the stub" );
			}
		}

		/**
		 * {@inheritDoc}
		 */
		@Override
		public X509Certificate[] getAcceptedIssuers() {
			this.issuerRequests.incrementAndGet();
			return this.issuers;
		}
	}

	/**
	 * Verifies that a chain the external store accepts never reaches the JVM default store, and
	 * that the OS store is not read at all.
	 */
	@Test
	@DisplayName( "An accepted chain stops at the external store" )
	public void testExternalStoreWins() {
		Assumptions.assumeTrue( chain.length > 0, "The JVM default trust store is empty" );

		StubTrustManager			external	= new StubTrustManager( true, new X509Certificate[ 0 ] );
		StubTrustManager			jreDefault	= new StubTrustManager( true, new X509Certificate[ 0 ] );
		AtomicInteger				osLoads		= new AtomicInteger();
		CompositeX509TrustManager	composite	= new CompositeX509TrustManager( external, null, jreDefault, () -> {
													osLoads.incrementAndGet();
													return new StubTrustManager( true, new X509Certificate[ 0 ] );
												} );

		assertDoesNotThrow( () -> composite.checkServerTrusted( chain, "RSA" ) );
		assertThat( external.serverChecks.get() ).isEqualTo( 1 );
		assertThat( jreDefault.serverChecks.get() ).isEqualTo( 0 );
		assertThat( osLoads.get() ).isEqualTo( 0 );
	}

	/**
	 * Verifies that the JVM default store is tried when the external store refuses, and that a
	 * match there still avoids reading the OS store.
	 */
	@Test
	@DisplayName( "The JVM default store is tried second, and the OS store is left alone" )
	public void testJreDefaultIsSecond() {
		Assumptions.assumeTrue( chain.length > 0, "The JVM default trust store is empty" );

		StubTrustManager			external	= new StubTrustManager( false, new X509Certificate[ 0 ] );
		StubTrustManager			jreDefault	= new StubTrustManager( true, new X509Certificate[ 0 ] );
		AtomicInteger				osLoads		= new AtomicInteger();
		CompositeX509TrustManager	composite	= new CompositeX509TrustManager( external, null, jreDefault, () -> {
													osLoads.incrementAndGet();
													return new StubTrustManager( true, new X509Certificate[ 0 ] );
												} );

		assertDoesNotThrow( () -> composite.checkServerTrusted( chain, "RSA" ) );
		assertThat( external.serverChecks.get() ).isEqualTo( 1 );
		assertThat( jreDefault.serverChecks.get() ).isEqualTo( 1 );
		assertThat( osLoads.get() ).isEqualTo( 0 );
	}

	/**
	 * Verifies the whole point of the lazy layer: the OS store is read only once both earlier
	 * sources have refused a chain, and its answer is then used.
	 */
	@Test
	@DisplayName( "The OS store is loaded only after both other sources refuse" )
	public void testOsStoreLoadedOnMiss() {
		Assumptions.assumeTrue( chain.length > 0, "The JVM default trust store is empty" );

		StubTrustManager			os			= new StubTrustManager( true, new X509Certificate[ 0 ] );
		AtomicInteger				osLoads		= new AtomicInteger();
		CompositeX509TrustManager	composite	= new CompositeX509TrustManager(
		    new StubTrustManager( false, new X509Certificate[ 0 ] ),
		    null,
		    new StubTrustManager( false, new X509Certificate[ 0 ] ),
		    () -> {
			    osLoads.incrementAndGet();
			    return os;
		    } );

		assertDoesNotThrow( () -> composite.checkServerTrusted( chain, "RSA" ) );
		assertThat( osLoads.get() ).isEqualTo( 1 );
		assertThat( os.serverChecks.get() ).isEqualTo( 1 );
	}

	/**
	 * Verifies that a chain nothing accepts is refused, and that the failure surfaces rather than
	 * being swallowed.
	 */
	@Test
	@DisplayName( "A chain no source accepts is refused" )
	public void testAllSourcesRefuse() {
		Assumptions.assumeTrue( chain.length > 0, "The JVM default trust store is empty" );

		CompositeX509TrustManager composite = new CompositeX509TrustManager(
		    new StubTrustManager( false, new X509Certificate[ 0 ] ),
		    null,
		    new StubTrustManager( false, new X509Certificate[ 0 ] ),
		    () -> new StubTrustManager( false, new X509Certificate[ 0 ] ) );

		assertThrows( CertificateException.class, () -> composite.checkServerTrusted( chain, "RSA" ) );
	}

	/**
	 * Verifies that a disabled OS layer, represented by a null supplier, leaves the two other
	 * sources in charge.
	 */
	@Test
	@DisplayName( "A null OS supplier leaves the other sources in charge" )
	public void testOsLayerDisabled() {
		Assumptions.assumeTrue( chain.length > 0, "The JVM default trust store is empty" );

		CompositeX509TrustManager	composite	= new CompositeX509TrustManager(
		    new StubTrustManager( false, new X509Certificate[ 0 ] ),
		    null,
		    new StubTrustManager( false, new X509Certificate[ 0 ] ),
		    null );
		StubTrustManager			accepting	= new StubTrustManager( true, new X509Certificate[ 0 ] );

		assertThrows( CertificateException.class, () -> composite.checkServerTrusted( chain, "RSA" ) );

		CompositeX509TrustManager acceptingComposite = new CompositeX509TrustManager( accepting, null, accepting, null );
		assertDoesNotThrow( () -> acceptingComposite.checkServerTrusted( chain, "RSA" ) );
	}

	/**
	 * Verifies that the OS store is read at most once, however many chains are refused afterwards.
	 */
	@Test
	@DisplayName( "The OS store is read at most once" )
	public void testOsStoreLoadedOnce() {
		Assumptions.assumeTrue( chain.length > 0, "The JVM default trust store is empty" );

		AtomicInteger				osLoads		= new AtomicInteger();
		CompositeX509TrustManager	composite	= new CompositeX509TrustManager(
		    new StubTrustManager( false, new X509Certificate[ 0 ] ),
		    null,
		    new StubTrustManager( false, new X509Certificate[ 0 ] ),
		    () -> {
			    osLoads.incrementAndGet();
			    return new StubTrustManager( true, new X509Certificate[ 0 ] );
		    } );

		for ( int i = 0; i < 5; i++ ) {
			assertDoesNotThrow( () -> composite.checkServerTrusted( chain, "RSA" ) );
		}
		assertThat( osLoads.get() ).isEqualTo( 1 );
	}

	/**
	 * Verifies that a null JVM default layer is tolerated and the OS layer still answers, which is the
	 * state when the JVM default trust store could not be read. It must degrade, not fail.
	 */
	@Test
	@DisplayName( "A null JVM default layer is tolerated" )
	public void testNullJreDefaultLayer() {
		Assumptions.assumeTrue( chain.length > 0, "The JVM default trust store is empty" );

		StubTrustManager			os			= new StubTrustManager( true, new X509Certificate[ 0 ] );

		// No external store and no JVM default, only the OS layer.
		CompositeX509TrustManager	composite	= new CompositeX509TrustManager( null, null, null, () -> os );

		assertDoesNotThrow( () -> composite.checkServerTrusted( chain, "RSA" ) );

		// Nothing at all trusting means a refusal rather than an error.
		CompositeX509TrustManager nothing = new CompositeX509TrustManager( null, null, null, null );
		assertThrows( CertificateException.class, () -> nothing.checkServerTrusted( chain, "RSA" ) );
	}

	/**
	 * Verifies that the accepted issuers are computed once and reused, since JSSE asks for them on every
	 * handshake that requests a client certificate.
	 */
	@Test
	@DisplayName( "Accepted issuers are cached" )
	public void testAcceptedIssuersCached() {
		Assumptions.assumeTrue( realCertificates.length > 0, "The JVM default trust store is empty" );

		StubTrustManager			os			= new StubTrustManager( true, new X509Certificate[] { realCertificates[ 0 ] } );
		CompositeX509TrustManager	composite	= new CompositeX509TrustManager( null, null, null, () -> os );

		composite.getAcceptedIssuers();
		composite.getAcceptedIssuers();
		composite.getAcceptedIssuers();

		// Asked once, however many times the issuers are requested.
		assertThat( os.issuerRequests.get() ).isEqualTo( 1 );
	}

	/**
	 * Verifies that swapping the managed store discards the cached issuers, so an install is reflected.
	 */
	@Test
	@DisplayName( "Swapping the managed store discards the cached issuers" )
	public void testSwapClearsIssuerCache() {
		Assumptions.assumeTrue( realCertificates.length > 0, "The JVM default trust store is empty" );

		CompositeX509TrustManager		composite	= new CompositeX509TrustManager( null, null, null, null );
		java.util.List<X509Certificate>	before		= java.util.List.of( composite.getAcceptedIssuers() );

		composite.swapManaged( new StubTrustManager( true, new X509Certificate[] { realCertificates[ 0 ] } ) );

		java.util.List<X509Certificate> after = java.util.List.of( composite.getAcceptedIssuers() );
		assertThat( after ).isNotEqualTo( before );
		assertThat( after ).contains( realCertificates[ 0 ] );
	}

	/**
	 * Verifies that asking for the accepted issuers also loads the OS store, because the hint is
	 * built before any chain is seen and so has no miss to trigger on.
	 */
	@Test
	@DisplayName( "Asking for accepted issuers loads the OS store" )
	public void testAcceptedIssuersLoadsOsStore() {
		Assumptions.assumeTrue( realCertificates.length >= 2, "The JVM default trust store has too few certificates" );

		StubTrustManager			os			= new StubTrustManager( true, new X509Certificate[] { realCertificates[ 1 ] } );
		AtomicInteger				osLoads		= new AtomicInteger();
		CompositeX509TrustManager	composite	= new CompositeX509TrustManager(
		    new StubTrustManager( true, new X509Certificate[] { realCertificates[ 0 ] } ),
		    null,
		    new StubTrustManager( true, new X509Certificate[ 0 ] ),
		    () -> {
			    osLoads.incrementAndGet();
			    return os;
		    } );

		X509Certificate[]			issuers		= composite.getAcceptedIssuers();

		assertThat( osLoads.get() ).isEqualTo( 1 );
		assertThat( os.issuerRequests.get() ).isEqualTo( 1 );
		// The union of every source, not just the first one that answered.
		assertThat( Arrays.asList( issuers ) ).contains( realCertificates[ 0 ] );
		assertThat( Arrays.asList( issuers ) ).contains( realCertificates[ 1 ] );
	}

	/**
	 * Verifies that swapping the managed store manager reaches an already-built composite, which
	 * is what makes an install take effect without a restart.
	 */
	@Test
	@DisplayName( "Swapping the managed manager changes the outcome" )
	public void testSwapManaged() {
		Assumptions.assumeTrue( chain.length > 0, "The JVM default trust store is empty" );

		CompositeX509TrustManager composite = new CompositeX509TrustManager(
		    new StubTrustManager( false, new X509Certificate[ 0 ] ),
		    null,
		    new StubTrustManager( false, new X509Certificate[ 0 ] ),
		    null );

		assertThrows( CertificateException.class, () -> composite.checkServerTrusted( chain, "RSA" ) );

		composite.swapManaged( new StubTrustManager( true, new X509Certificate[ 0 ] ) );

		assertDoesNotThrow( () -> composite.checkServerTrusted( chain, "RSA" ) );
	}

	/**
	 * Verifies that a null managed manager is tolerated, which is the state before anything has
	 * been installed.
	 */
	@Test
	@DisplayName( "A null managed manager is tolerated" )
	public void testNullManagedManager() {
		Assumptions.assumeTrue( chain.length > 0, "The JVM default trust store is empty" );

		CompositeX509TrustManager composite = new CompositeX509TrustManager( null, null, new StubTrustManager( true, new X509Certificate[ 0 ] ), null );
		assertDoesNotThrow( () -> composite.checkServerTrusted( chain, "RSA" ) );
	}

	/**
	 * Verifies that an empty or absent chain is refused rather than passed to a source, which would
	 * be meaningless work.
	 */
	@Test
	@DisplayName( "An empty chain is refused" )
	public void testEmptyChainRefused() {
		StubTrustManager			jreDefault	= new StubTrustManager( true, new X509Certificate[ 0 ] );
		CompositeX509TrustManager	composite	= new CompositeX509TrustManager( null, null, jreDefault, null );

		assertThrows( CertificateException.class, () -> composite.checkServerTrusted( new X509Certificate[ 0 ], "RSA" ) );
		assertThrows( CertificateException.class, () -> composite.checkServerTrusted( null, "RSA" ) );
		assertThat( jreDefault.serverChecks.get() ).isEqualTo( 0 );
	}

	/**
	 * Verifies that the issued array is not the composite's own cache, so a caller that modifies what it
	 * was handed cannot change what the next handshake sees. JSSE asks for this on every handshake.
	 */
	@Test
	@DisplayName( "The accepted issuers are not the internal cache" )
	public void testAcceptedIssuersAreCopied() {
		Assumptions.assumeTrue( chain.length > 0, "The JVM default trust store is empty" );

		CompositeX509TrustManager	composite	= new CompositeX509TrustManager( null, null, new StubTrustManager( true, chain ), null );

		X509Certificate[]			first		= composite.getAcceptedIssuers();
		assertThat( first ).isNotEmpty();

		// Damage the array the caller was given, then ask again.
		first[ 0 ] = null;

		X509Certificate[] second = composite.getAcceptedIssuers();
		assertThat( second[ 0 ] ).isNotNull();
		assertThat( second ).isNotSameInstanceAs( first );
	}

	/**
	 * Verifies that a client chain is validated as a client chain, so mutual TLS uses the same
	 * source order.
	 */
	@Test
	@DisplayName( "A client chain uses the same source order" )
	public void testClientChain() {
		Assumptions.assumeTrue( chain.length > 0, "The JVM default trust store is empty" );

		StubTrustManager			external	= new StubTrustManager( false, new X509Certificate[ 0 ] );
		StubTrustManager			jreDefault	= new StubTrustManager( false, new X509Certificate[ 0 ] );
		StubTrustManager			os			= new StubTrustManager( true, new X509Certificate[ 0 ] );

		CompositeX509TrustManager	composite	= new CompositeX509TrustManager( external, null, jreDefault, () -> os );

		assertDoesNotThrow( () -> composite.checkClientTrusted( chain, "RSA" ) );
		assertThat( external.clientChecks.get() ).isEqualTo( 1 );
		assertThat( jreDefault.clientChecks.get() ).isEqualTo( 1 );
		assertThat( os.clientChecks.get() ).isEqualTo( 1 );
		assertThrows( CertificateException.class, () -> new CompositeX509TrustManager(
		    new StubTrustManager( false, new X509Certificate[ 0 ] ),
		    null,
		    new StubTrustManager( false, new X509Certificate[ 0 ] ),
		    () -> new StubTrustManager( false, new X509Certificate[ 0 ] ) ).checkClientTrusted( chain, "RSA" ) );
	}
}
