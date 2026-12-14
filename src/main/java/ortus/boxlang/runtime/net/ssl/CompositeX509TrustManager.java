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

import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import javax.net.ssl.X509TrustManager;

/**
 * A trust manager that consults several sources in turn: a store supplied by the operator, the store
 * BoxLang manages, the JVM's default trust store, then the operating system trust store.
 * <p>
 * The semantics are union — a chain is trusted as soon as any source accepts it — so the order only
 * decides how much work a rejection costs. The operating system store is deliberately last and is
 * loaded lazily: it is only read when the earlier sources have all refused a chain, or when
 * {@link #getAcceptedIssuers()} is called. A deployment whose certificates are already covered by
 * those earlier sources therefore never pays for it.
 * <p>
 * Every source is optional and may be null; a null one simply contributes nothing. The managed store
 * is held behind a volatile reference so an install can swap in a rebuilt manager and have it take
 * effect on already-created SSL contexts, with no restart.
 */
public class CompositeX509TrustManager implements X509TrustManager {

	/**
	 * The store the operator supplies, or null when none is supplied.
	 */
	private volatile X509TrustManager			external;

	/**
	 * The store BoxLang manages, or null when nothing has been added to it yet.
	 */
	private volatile X509TrustManager			managed;

	/**
	 * The JVM's effective default trust store, or null when it could not be read.
	 */
	private volatile X509TrustManager			jreDefault;

	/**
	 * Supplies the OS trust manager on first use, or null when the OS layer is disabled. Swappable,
	 * because the configuration that decides whether the layer is on can change while a composite lives.
	 */
	private volatile Supplier<X509TrustManager>	osSupplier;

	/**
	 * The OS trust manager, once loaded. Null means it was absent or failed to load.
	 */
	private volatile X509TrustManager			os;

	/**
	 * Guards {@link #os} so the OS store is read at most once, however many threads ask.
	 */
	private volatile boolean					osLoaded;

	/**
	 * The union of every source's accepted issuers, built once and reused. Cleared whenever a source is
	 * swapped, since that changes the answer.
	 */
	private volatile X509Certificate[]			acceptedIssuers;

	/**
	 * Creates the composite.
	 *
	 * @param external   The trust manager for the operator-supplied store, or null when there is none.
	 * @param managed    The trust manager for the store BoxLang manages, or null when it does not exist.
	 * @param jreDefault The JVM default trust manager, or null when it could not be read. Every source is
	 *                   optional; a null one simply contributes nothing.
	 * @param osSupplier Supplies the OS trust manager on first use, or null to disable that layer.
	 */
	public CompositeX509TrustManager( X509TrustManager external, X509TrustManager managed, X509TrustManager jreDefault,
	    Supplier<X509TrustManager> osSupplier ) {
		this.external	= external;
		this.managed	= managed;
		this.jreDefault	= jreDefault;
		this.osSupplier	= osSupplier;
	}

	/**
	 * Replaces the managed store trust manager, so certificates installed after this instance was built
	 * are visible to every SSL context already using it.
	 *
	 * @param managed The rebuilt trust manager, or null when the store does not exist.
	 */
	public void swapManaged( X509TrustManager managed ) {
		synchronized ( this ) {
			this.managed			= managed;
			// The union of issuers has changed, so drop the cached answer.
			this.acceptedIssuers	= null;
		}
	}

	/**
	 * Replaces the supplied store's trust manager, for the same reason {@link #swapManaged} exists: a
	 * composite that a live SSL context is already using has to be brought up to date, not abandoned.
	 *
	 * @param external The rebuilt trust manager, or null when no store is supplied or it cannot be read.
	 */
	public void swapExternal( X509TrustManager external ) {
		synchronized ( this ) {
			this.external			= external;
			this.acceptedIssuers	= null;
		}
	}

	/**
	 * Replaces the JVM default trust manager, so a change to what the JVM default resolves to reaches a
	 * composite that is already in use.
	 *
	 * @param jreDefault The rebuilt trust manager, or null when it cannot be read.
	 */
	public void swapJreDefault( X509TrustManager jreDefault ) {
		synchronized ( this ) {
			this.jreDefault			= jreDefault;
			this.acceptedIssuers	= null;
		}
	}

	/**
	 * Replaces the OS layer, and forgets whatever was loaded, so the layer reflects the current
	 * configuration. The OS store is then read again the next time it is actually needed.
	 *
	 * @param osSupplier Supplies the OS trust manager on first use, or null to disable the layer.
	 */
	public void swapOsSupplier( Supplier<X509TrustManager> osSupplier ) {
		synchronized ( this ) {
			this.osSupplier			= osSupplier;
			this.os					= null;
			this.osLoaded			= false;
			this.acceptedIssuers	= null;
		}
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public void checkClientTrusted( X509Certificate[] chain, String authType ) throws CertificateException {
		check( chain, authType, false );
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public void checkServerTrusted( X509Certificate[] chain, String authType ) throws CertificateException {
		check( chain, authType, true );
	}

	/**
	 * {@inheritDoc}
	 * <p>
	 * Calling this loads the OS store, because the hint has to answer before any chain is seen. The
	 * result is cached, since JSSE asks once per handshake that requests a client certificate, and
	 * rebuilding the union every time would be wasted work.
	 */
	@Override
	public X509Certificate[] getAcceptedIssuers() {
		X509Certificate[] cached = this.acceptedIssuers;
		if ( cached != null ) {
			// Cloned, so a caller cannot change what the next handshake sees.
			return cached.clone();
		}
		synchronized ( this ) {
			if ( this.acceptedIssuers != null ) {
				return this.acceptedIssuers.clone();
			}
			List<X509Certificate> issuers = new ArrayList<>();
			collect( issuers, this.external );
			collect( issuers, this.managed );
			collect( issuers, this.jreDefault );
			collect( issuers, loadOs() );
			this.acceptedIssuers = issuers.toArray( new X509Certificate[ 0 ] );
			return this.acceptedIssuers.clone();
		}
	}

	/**
	 * Validates a chain against each source in turn.
	 *
	 * @param chain    The chain to validate.
	 * @param authType The authentication type.
	 * @param server   True to validate as a server chain, false for a client chain.
	 *
	 * @throws CertificateException If no source accepts the chain. The last failure is rethrown so
	 *                              the caller sees the reason the JVM stores gave.
	 */
	private void check( X509Certificate[] chain, String authType, boolean server ) throws CertificateException {
		if ( chain == null || chain.length == 0 ) {
			throw new CertificateException( "Empty certificate chain" );
		}

		CertificateException	failure	= null;

		// Each source is captured once. Reading a volatile field twice, once for the null test and again to
		// use it, lets a concurrent swap replace it with null in between, which would dereference null
		// instead of trying the remaining sources.
		X509TrustManager		source	= this.external;
		if ( source != null ) {
			try {
				validate( source, chain, authType, server );
				return;
			} catch ( CertificateException e ) {
				failure = e;
			}
		}

		source = this.managed;
		if ( source != null ) {
			try {
				validate( source, chain, authType, server );
				return;
			} catch ( CertificateException e ) {
				failure = e;
			}
		}

		source = this.jreDefault;
		if ( source != null ) {
			try {
				validate( source, chain, authType, server );
				return;
			} catch ( CertificateException e ) {
				failure = e;
			}
		}

		X509TrustManager osManager = loadOs();
		if ( osManager != null ) {
			try {
				validate( osManager, chain, authType, server );
				return;
			} catch ( CertificateException e ) {
				failure = e;
			}
		}

		throw failure != null ? failure : new CertificateException( "No trust manager could validate the certificate chain" );
	}

	/**
	 * Runs one trust manager's validation.
	 *
	 * @param manager  The trust manager to use.
	 * @param chain    The chain to validate.
	 * @param authType The authentication type.
	 * @param server   True to validate as a server chain, false for a client chain.
	 *
	 * @throws CertificateException If this trust manager rejects the chain.
	 */
	private void validate( X509TrustManager manager, X509Certificate[] chain, String authType, boolean server ) throws CertificateException {
		if ( server ) {
			manager.checkServerTrusted( chain, authType );
		} else {
			manager.checkClientTrusted( chain, authType );
		}
	}

	/**
	 * Loads the OS trust manager on first use. A failure is remembered, so a platform that has no
	 * usable store is not probed again.
	 *
	 * @return The OS trust manager, or null when the layer is disabled or unavailable.
	 */
	private X509TrustManager loadOs() {
		if ( this.osLoaded ) {
			return this.os;
		}
		synchronized ( this ) {
			if ( this.osLoaded ) {
				return this.os;
			}
			if ( this.osSupplier != null ) {
				try {
					this.os = this.osSupplier.get();
				} catch ( Exception e ) {
					this.os = null;
				}
			}
			this.osLoaded = true;
			return this.os;
		}
	}

	/**
	 * Adds a trust manager's accepted issuers to the running list, skipping a null manager.
	 *
	 * @param issuers The list to add to.
	 * @param manager The trust manager to read, which may be null.
	 */
	private void collect( List<X509Certificate> issuers, X509TrustManager manager ) {
		if ( manager == null ) {
			return;
		}
		X509Certificate[] accepted = manager.getAcceptedIssuers();
		if ( accepted != null ) {
			for ( X509Certificate certificate : accepted ) {
				issuers.add( certificate );
			}
		}
	}
}
