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
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;
import javax.net.ssl.X509TrustManager;

import ortus.boxlang.runtime.logging.BoxLangLogger;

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
	 * Where TRACE reports are written, or null when there is nowhere to write them. Only ever written to
	 * at TRACE, so nothing here costs anything while TRACE is off.
	 */
	private final BoxLangLogger					logger;

	/**
	 * Supplies the file or directory each store lives in, for the TRACE report. Each supplier may return
	 * null when that store has no location to report (for example the OS store on Windows or macOS).
	 *
	 * @param external   The supplied store's file.
	 * @param managed    The managed store's file.
	 * @param jvmDefault The JVM default trust store's file.
	 * @param os         The OS trust store's file or directory.
	 */
	public record StoreLocations( Supplier<String> external, Supplier<String> managed, Supplier<String> jvmDefault, Supplier<String> os ) {
	}

	/**
	 * The store locations to show in the trace report, or null when there are none to show.
	 */
	private final StoreLocations			storeLocations;

	/**
	 * How dates are written in the report: month/day/year, no time and no time zone. Certificates are
	 * about days, and a reader should not have to parse ISO timestamps.
	 */
	private static final DateTimeFormatter	DATE_FORMAT	= DateTimeFormatter.ofPattern( "MM/dd/yyyy" ).withZone( ZoneOffset.UTC );

	/**
	 * Creates the composite without a logger, so nothing is traced.
	 *
	 * @param external   The trust manager for the operator-supplied store, or null when there is none.
	 * @param managed    The trust manager for the store BoxLang manages, or null when it does not exist.
	 * @param jreDefault The JVM default trust manager, or null when it could not be read.
	 * @param osSupplier Supplies the OS trust manager on first use, or null to disable that layer.
	 */
	public CompositeX509TrustManager( X509TrustManager external, X509TrustManager managed, X509TrustManager jreDefault,
	    Supplier<X509TrustManager> osSupplier ) {
		this( external, managed, jreDefault, osSupplier, null, null );
	}

	/**
	 * Creates the composite.
	 *
	 * @param external   The trust manager for the operator-supplied store, or null when there is none.
	 * @param managed    The trust manager for the store BoxLang manages, or null when it does not exist.
	 * @param jreDefault The JVM default trust manager, or null when it could not be read. Every source is
	 *                   optional; a null one simply contributes nothing.
	 * @param osSupplier Supplies the OS trust manager on first use, or null to disable that layer.
	 * @param logger     Where TRACE reports are written, or null to trace nothing.
	 */
	public CompositeX509TrustManager( X509TrustManager external, X509TrustManager managed, X509TrustManager jreDefault,
	    Supplier<X509TrustManager> osSupplier, BoxLangLogger logger ) {
		this( external, managed, jreDefault, osSupplier, logger, null );
	}

	/**
	 * Creates the composite.
	 *
	 * @param external       The trust manager for the operator-supplied store, or null when there is none.
	 * @param managed        The trust manager for the store BoxLang manages, or null when it does not exist.
	 * @param jreDefault     The JVM default trust manager, or null when it could not be read. Every source is
	 *                       optional; a null one simply contributes nothing.
	 * @param osSupplier     Supplies the OS trust manager on first use, or null to disable that layer.
	 * @param logger         Where TRACE reports are written, or null to trace nothing.
	 * @param storeLocations Where each store lives for the TRACE report, or null to show no locations.
	 */
	public CompositeX509TrustManager( X509TrustManager external, X509TrustManager managed, X509TrustManager jreDefault,
	    Supplier<X509TrustManager> osSupplier, BoxLangLogger logger, StoreLocations storeLocations ) {
		this.external		= external;
		this.managed		= managed;
		this.jreDefault		= jreDefault;
		this.osSupplier		= osSupplier;
		this.logger			= logger;
		this.storeLocations	= storeLocations;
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
	 * <p>
	 * At TRACE, a plain-language report is built in memory while the sources are consulted and written as a
	 * <b>one</b> log event before returning or throwing. One event is written as a unit by the appender, so
	 * concurrent connections cannot break each other's reports apart, and nothing is built at all when
	 * TRACE is off. The report says which certificate the server presented, when each one is valid and its
	 * SHA-256 fingerprint, whether each store trusts the certificate, and on a failure the reason and, last,
	 * the raw message the JDK gave.
	 *
	 * @param chain    The chain to validate.
	 * @param authType The authentication type.
	 * @param server   True to validate as a server chain, false for a client chain.
	 *
	 * @throws CertificateException If no source accepts the chain. The last failure is rethrown so
	 *                              the caller sees the reason the JVM stores gave.
	 */
	private void check( X509Certificate[] chain, String authType, boolean server ) throws CertificateException {
		boolean trace = false;
		try {
			trace = this.logger != null && this.logger.isTraceEnabled();
		} catch ( Throwable ignored ) {
			// Tracing must never affect the trust decision.
		}

		if ( chain == null || chain.length == 0 ) {
			if ( trace ) {
				try {
					this.logger.trace( "SSL: the {} did not present any certificate to check", server ? "server" : "client" );
				} catch ( Throwable ignored ) {
					// Tracing must never affect the trust decision.
				}
			}
			throw new CertificateException( "Empty certificate chain" );
		}

		// The certificate descriptions need to know which certificates are trusted roots, so they are
		// built once every source that took part has been consulted. Every step of reporting is
		// best-effort: any failure disables it rather than affecting the handshake.
		List<X509Certificate>	trustAnchors	= null;
		StringBuilder			report			= null;
		if ( trace ) {
			try {
				trustAnchors = new ArrayList<>();
				addAcceptedIssuers( trustAnchors, this.external );
				addAcceptedIssuers( trustAnchors, this.managed );
				addAcceptedIssuers( trustAnchors, this.jreDefault );
				report = new StringBuilder( 640 );
			} catch ( Throwable t ) {
				trace = false;
			}
		}

		CertificateException	failure		= null;
		String					trustedBy	= null;

		// Each source is captured once. Reading a volatile field twice, once for the null test and again to
		// use it, lets a concurrent swap replace it with null in between, which would dereference null
		// instead of trying the remaining sources.
		// A store is only reported when it actually exists and took part in the check. A store that is not
		// configured, not enabled, or has no file yet gets no line at all.
		X509TrustManager		source		= this.external;
		if ( source != null ) {
			try {
				validate( source, chain, authType, server );
				trustedBy = "your external store";
			} catch ( CertificateException e ) {
				failure = e;
			}
			if ( trace ) {
				appendStoreResult( report, describeStore( "Your external store", this.storeLocations == null ? null : this.storeLocations.external() ),
				    trustedBy != null );
			}
		}

		if ( trustedBy == null ) {
			source = this.managed;
			if ( source != null ) {
				try {
					validate( source, chain, authType, server );
					trustedBy = "BoxLang's managed store";
				} catch ( CertificateException e ) {
					failure = e;
				}
				if ( trace ) {
					appendStoreResult( report, describeStore( "BoxLang's managed store", this.storeLocations == null ? null : this.storeLocations.managed() ),
					    trustedBy != null );
				}
			}
		}

		if ( trustedBy == null ) {
			source = this.jreDefault;
			if ( source != null ) {
				try {
					validate( source, chain, authType, server );
					trustedBy = "Java's own trust store";
				} catch ( CertificateException e ) {
					failure = e;
				}
				if ( trace ) {
					appendStoreResult( report, describeStore( "Java's own trust store", this.storeLocations == null ? null : this.storeLocations.jvmDefault() ),
					    trustedBy != null );
				}
			}
		}

		if ( trustedBy == null ) {
			// Loaded only now, after everything before it has refused, so the OS store is never read for a
			// connection the earlier sources already accepted. Reading it also tells us where it lives.
			source = loadOs();
			if ( source != null ) {
				try {
					validate( source, chain, authType, server );
					trustedBy = "the operating system's trust store";
				} catch ( CertificateException e ) {
					failure = e;
				}
				if ( trace ) {
					addAcceptedIssuers( trustAnchors, source );
					appendStoreResult( report, describeStore( "The OS trust store", this.storeLocations == null ? null : this.storeLocations.os() ),
					    trustedBy != null );
				}
			}
		}

		if ( trustedBy != null ) {
			if ( trace ) {
				try {
					report.append( "  Result: TRUSTED by " ).append( trustedBy ).append( '\n' );
				} catch ( Throwable ignored ) {
					// Tracing must never affect the trust decision.
				}
				logTrace( report, chain, server, trustAnchors );
			}
			return;
		}

		if ( trace ) {
			try {
				appendFailureReport( report, chain, failure );
			} catch ( Throwable ignored ) {
				// Tracing must never affect the trust decision.
			}
			logTrace( report, chain, server, trustAnchors );
		}

		throw failure != null ? failure : new CertificateException( "No trust manager could validate the certificate chain" );
	}

	/**
	 * Starts a TRACE report with the certificates the other side presented, described in plain terms: who
	 * each one was issued to, who issued it, the names it is valid for, when it is valid and its SHA-256
	 * fingerprint. No SSL jargon is assumed of the reader.
	 *
	 * @param report       The report being built.
	 * @param chain        The certificates presented, the other side's own first.
	 * @param server       True when the certificates came from a server, false for a client.
	 * @param trustAnchors The root certificates trusted by the stores consulted, used to recognise a
	 *                     cross-signed copy of a root as a root.
	 */
	private static void appendCertificateReport( StringBuilder report, X509Certificate[] chain, boolean server,
	    List<X509Certificate> trustAnchors ) {
		String side = server ? "server" : "client";
		report.append( "SSL: checking the " ).append( chain.length == 1 ? "certificate" : chain.length + " certificates" )
		    .append( " the " ).append( side ).append( " presented\n" );

		// The other side's own certificate comes first; a certificate that is a CA and either signs
		// itself or is a trusted root (such as a cross-signed copy of a root) is the Root Certificate;
		// everything between the two is an intermediate. A server often leaves the root out, in which
		// case the list simply ends with an intermediate certificate.
		String[]	names				= new String[ chain.length ];
		int			intermediateNumber	= 0;
		for ( int i = 1; i < chain.length; i++ ) {
			if ( isRootCertificate( chain[ i ], trustAnchors ) ) {
				names[ i ] = "Root Certificate";
			} else {
				intermediateNumber++;
				// The first one needs no number; the ones after it do, so each can be told apart.
				names[ i ] = "Intermediate Cert" + ( intermediateNumber > 1 ? " " + intermediateNumber : "" );
			}
		}

		Instant now = Instant.now();
		for ( int i = 0; i < chain.length; i++ ) {
			try {
				X509Certificate certificate = chain[ i ];
				if ( certificate == null ) {
					report.append( "  Certificate " ).append( i + 1 ).append( " is missing\n" );
					continue;
				}

				String role;
				if ( i == 0 ) {
					role = server ? "Server's own certificate" : "Client's own certificate";
					// A self-signed root has no issuer line of its own, so say so where it is named. A
					// self-signed certificate that is not a CA is marked on its "Valid for" line.
					if ( isSelfIssued( certificate ) && isCertificateAuthority( certificate ) ) {
						role += " (self-signed)";
					}
				} else {
					role = names[ i ];
				}
				report.append( "  " ).append( role ).append( '\n' );

				String identity = null;
				try {
					// The server's (or client's) own certificate is the only one a host name is matched
					// against, so its line lists every name it is valid for, common name and alternative
					// names together.
					identity = i == 0 ? describeNames( certificate ) : certificate.getSubjectX500Principal().getName();
				} catch ( Throwable ignored ) {
					// The row is omitted when the certificate cannot be read this far.
				}
				if ( identity != null ) {
					if ( isSelfIssued( certificate ) && !isCertificateAuthority( certificate ) ) {
						// A self-signed certificate that is not a certificate authority cannot be a root;
						// worth calling out, since it looks like one at first glance.
						identity += " (self-signed, not a CA)";
					}
					report.append( i == 0 ? "    Valid for      : " : "    Issued to      : " ).append( identity ).append( '\n' );
				}

				// Normally the certificate that issued this one is the very next certificate in the list,
				// and its own "Issued to" names it, so repeating it here adds nothing. The line is shown
				// only when that is not the case: a certificate whose issuer is not the next one in the
				// list (the order is different, or something is missing between them), or the topmost
				// certificate that is not self-signed (the server left the root out), whose issuer would
				// otherwise not be named at all. A self-signed certificate has no issuer to name.
				try {
					if ( !isSelfIssued( certificate )
					    && ( i + 1 >= chain.length || !certificate.getIssuerX500Principal().equals( chain[ i + 1 ].getSubjectX500Principal() ) ) ) {
						report.append( "    Issued by      : " ).append( certificate.getIssuerX500Principal().getName() ).append( '\n' );
					}
				} catch ( Throwable ignored ) {
					// The row is omitted when the issuer cannot be read.
				}

				try {
					report.append( "    Expiry         : " ).append( DATE_FORMAT.format( certificate.getNotBefore().toInstant() ) ).append( " to " )
					    .append( DATE_FORMAT.format( certificate.getNotAfter().toInstant() ) ).append( " - " )
					    .append( describeValidity( certificate, now ) ).append( '\n' );
				} catch ( Throwable ignored ) {
					// The row is omitted when the dates cannot be read or formatted.
				}

				try {
					report.append( "    Fingerprint    : " ).append( CertificateUtil.fingerprintSha256Compact( certificate ) ).append( '\n' );
				} catch ( Throwable ignored ) {
					// The row is omitted when the certificate cannot be encoded.
				}
			} catch ( Throwable ignored ) {
				// One unreadable certificate must not lose the rest of the report.
			}
		}
	}

	/**
	 * Reports whether a certificate is a root certificate: a certificate authority that either signs
	 * itself or is the same subject and key as a trusted root in one of the stores. The second case
	 * covers a cross-signed copy of a root, which is a CA issued by another CA but is still the root
	 * whose key the chain ends at.
	 *
	 * @param certificate  The certificate to test.
	 * @param trustAnchors The root certificates trusted by the stores consulted.
	 *
	 * @return True when the certificate is a certificate authority and is either self-signed or
	 *         matches a trusted root's subject and public key.
	 */
	private static boolean isRootCertificate( X509Certificate certificate, List<X509Certificate> trustAnchors ) {
		try {
			if ( certificate == null || !isCertificateAuthority( certificate ) ) {
				return false;
			}
			if ( isSelfIssued( certificate ) ) {
				return true;
			}
			if ( trustAnchors == null ) {
				return false;
			}
			byte[] ownKey = certificate.getPublicKey().getEncoded();
			for ( X509Certificate anchor : trustAnchors ) {
				if ( anchor == null ) {
					continue;
				}
				try {
					if ( anchor.getSubjectX500Principal().equals( certificate.getSubjectX500Principal() )
					    && Arrays.equals( anchor.getPublicKey().getEncoded(), ownKey ) ) {
						return true;
					}
				} catch ( Throwable ignored ) {
					// One unreadable anchor is simply skipped.
				}
			}
		} catch ( Throwable ignored ) {
			// An unreadable certificate is not classified as a root.
		}
		return false;
	}

	/**
	 * Adds the root certificates trusted by a trust manager to the list used to recognise roots. Any
	 * failure is ignored: this only improves the report and must never affect the trust decision.
	 *
	 * @param trustAnchors The list to add to.
	 * @param manager      The trust manager to read from; null does nothing.
	 */
	private static void addAcceptedIssuers( List<X509Certificate> trustAnchors, X509TrustManager manager ) {
		if ( trustAnchors == null || manager == null ) {
			return;
		}
		try {
			X509Certificate[] accepted = manager.getAcceptedIssuers();
			if ( accepted != null ) {
				for ( X509Certificate certificate : accepted ) {
					if ( certificate != null ) {
						trustAnchors.add( certificate );
					}
				}
			}
		} catch ( Throwable ignored ) {
			// Tracing must never affect the trust decision.
		}
	}

	/**
	 * Writes the one TRACE report: the certificates the other side presented first, then the store
	 * results and outcome already collected in the tail. Reporting is best-effort: any failure is
	 * swallowed so it can never affect the handshake.
	 *
	 * @param tail         The store results and outcome lines.
	 * @param chain        The certificates presented, the other side's own first.
	 * @param server       True when the certificates came from a server, false for a client.
	 * @param trustAnchors The root certificates trusted by the stores consulted.
	 */
	private void logTrace( StringBuilder tail, X509Certificate[] chain, boolean server, List<X509Certificate> trustAnchors ) {
		try {
			if ( this.logger == null ) {
				return;
			}
			StringBuilder message = new StringBuilder( 640 );
			try {
				appendCertificateReport( message, chain, server, trustAnchors );
			} catch ( Throwable ignored ) {
				// Keep whatever was built and the outcome below; tracing must never affect the handshake.
			}
			try {
				if ( tail != null ) {
					message.append( tail );
				}
			} catch ( Throwable ignored ) {
				// Tracing must never affect the handshake.
			}
			this.logger.trace( message.toString() );
		} catch ( Throwable ignored ) {
			// Tracing must never affect the handshake.
		}
	}

	/**
	 * Reports whether a certificate was issued by itself. To be a root certificate it must also be a
	 * certificate authority. Any failure to read the names is treated as not self-issued.
	 *
	 * @param certificate The certificate to test, possibly null.
	 *
	 * @return True when its issuer is the same as its subject.
	 */
	private static boolean isSelfIssued( X509Certificate certificate ) {
		try {
			return certificate != null && certificate.getSubjectX500Principal().equals( certificate.getIssuerX500Principal() );
		} catch ( Throwable ignored ) {
			return false;
		}
	}

	/**
	 * Reports whether a certificate is a certificate authority, which is what lets it issue other
	 * certificates. Read from the certificate's basic constraints extension: {@code getBasicConstraints()}
	 * returns -1 when the certificate is not a CA. Any failure to read it is treated as not a CA.
	 *
	 * @param certificate The certificate to test, possibly null.
	 *
	 * @return True when the certificate is a CA.
	 */
	private static boolean isCertificateAuthority( X509Certificate certificate ) {
		try {
			return certificate != null && certificate.getBasicConstraints() != -1;
		} catch ( Throwable ignored ) {
			return false;
		}
	}

	/**
	 * Describes, in plain words, whether a certificate is valid right now.
	 *
	 * @param certificate The certificate to describe.
	 * @param now         The current instant.
	 *
	 * @return "valid (expires in ...)", "EXPIRED on ... (... ago)" or "NOT VALID YET ...".
	 */
	private static String describeValidity( X509Certificate certificate, Instant now ) {
		Instant	notBefore	= certificate.getNotBefore().toInstant();
		Instant	notAfter	= certificate.getNotAfter().toInstant();
		if ( notAfter.isBefore( now ) ) {
			return "EXPIRED on " + DATE_FORMAT.format( notAfter ) + " (" + describeDuration( Duration.between( notAfter, now ) ) + " ago)";
		}
		if ( notBefore.isAfter( now ) ) {
			return "NOT VALID YET - becomes valid on " + DATE_FORMAT.format( notBefore ) + " (in " + describeDuration( Duration.between( now, notBefore ) )
			    + ")";
		}
		return "valid (expires in " + describeDuration( Duration.between( now, notAfter ) ) + ")";
	}

	/**
	 * Lists every name a certificate is valid for, as one plain list: the common name from its subject
	 * plus the names recorded as subject alternative names (DNS names, IP addresses, URIs, email
	 * addresses). No distinction is made between where each name came from — the reader just wants to
	 * know whether the host or address they are calling is on it. A name listed twice is shown once, in
	 * the spelling it first appeared with.
	 *
	 * @param certificate The certificate to read.
	 *
	 * @return The names, comma separated. When the certificate names nothing this way, its full subject is
	 *         returned instead so the line still says who it was issued to.
	 */
	private static String describeNames( X509Certificate certificate ) {
		// Keyed by the lowercased name so a difference in case does not show the same name twice.
		Map<String, String> names = new LinkedHashMap<>();
		try {
			String cn = commonName( certificate );
			if ( cn != null && !cn.isEmpty() ) {
				names.putIfAbsent( cn.toLowerCase( Locale.ROOT ), cn );
			}
		} catch ( Throwable ignored ) {
			// Without a readable common name the alternative names still show below.
		}
		try {
			Collection<List<?>> alternatives = certificate == null ? null : certificate.getSubjectAlternativeNames();
			if ( alternatives != null ) {
				for ( List<?> name : alternatives ) {
					try {
						if ( name == null || name.size() < 2 ) {
							continue;
						}
						int type = name.get( 0 ) instanceof Integer value ? value : -1;
						// DNS, IP, URI and email addresses; other general name types are not something a
						// caller dials and are left out of the plain list.
						if ( type == 1 || type == 2 || type == 6 || type == 7 ) {
							Object raw = name.get( 1 );
							if ( raw == null ) {
								continue;
							}
							String value = String.valueOf( raw );
							if ( !value.isEmpty() ) {
								names.putIfAbsent( value.toLowerCase( Locale.ROOT ), value );
							}
						}
					} catch ( Throwable ignored ) {
						// One unreadable alternative name is skipped; the rest still show.
					}
				}
			}
		} catch ( Throwable ignored ) {
			// Unreadable alternative names simply contribute nothing; the common name still shows.
		}
		if ( names.isEmpty() ) {
			try {
				return certificate == null ? "" : certificate.getSubjectX500Principal().getName();
			} catch ( Throwable ignored ) {
				return "";
			}
		}
		try {
			return String.join( ", ", names.values() );
		} catch ( Throwable ignored ) {
			return "";
		}
	}

	/**
	 * Reads the common name (CN) out of a certificate's subject, or null when it has none that can be
	 * read.
	 *
	 * @param certificate The certificate to read.
	 *
	 * @return The common name, or null.
	 */
	private static String commonName( X509Certificate certificate ) {
		try {
			if ( certificate == null ) {
				return null;
			}
			for ( Rdn rdn : new LdapName( certificate.getSubjectX500Principal().getName() ).getRdns() ) {
				if ( rdn != null && "CN".equalsIgnoreCase( rdn.getType() ) ) {
					Object value = rdn.getValue();
					return value == null ? null : String.valueOf( value );
				}
			}
		} catch ( Throwable ignored ) {
			// A subject that is not a parseable name simply yields no common name, so the names are shown.
		}
		return null;
	}

	/**
	 * Appends one line of the report saying whether a store trusts the certificate, starting with
	 * "Trusted by" or "Not trusted by" so the answer is the first thing read.
	 *
	 * @param report  The report being built.
	 * @param label   The plain name of the store, with its path in brackets when it has one.
	 * @param trusted True when this store accepted the certificate.
	 */
	private static void appendStoreResult( StringBuilder report, String label, boolean trusted ) {
		try {
			report.append( trusted ? "  Trusted by " : "  Not trusted by " ).append( label ).append( '\n' );
		} catch ( Throwable ignored ) {
			// Tracing must never affect the trust decision.
		}
	}

	/**
	 * Names a store for the report, adding the file or directory it lives in when there is one. The
	 * location is read from the supplier now, at report time, so it is always current.
	 *
	 * @param name The plain name of the store.
	 * @param path Supplies the store's location, or null when there is none to show.
	 *
	 * @return The label, for example {@code BoxLang's managed store [C:\...\boxlang-truststore.p12]}.
	 */
	private static String describeStore( String name, Supplier<String> path ) {
		String location = null;
		if ( path != null ) {
			try {
				location = path.get();
			} catch ( Throwable ignored ) {
				// A location that cannot be read simply is not shown; the report still goes out.
				location = null;
			}
		}
		try {
			return ( location == null || location.isEmpty() ) ? name : name + " [" + location + "]";
		} catch ( Throwable ignored ) {
			return name;
		}
	}

	/**
	 * Finishes a TRACE report when no store trusted the certificate. Says why in plain words, then adds the
	 * raw message the JDK gave last so it is still available for a support case, but not the first thing the
	 * reader sees.
	 *
	 * @param report  The report being built.
	 * @param chain   The certificates presented, the other side's own first.
	 * @param failure The last failure a store gave, or null when none was tried.
	 */
	private static void appendFailureReport( StringBuilder report, X509Certificate[] chain, Exception failure ) {
		try {
			X509Certificate	own				= chain == null || chain.length == 0 ? null : chain[ 0 ];
			Instant			now				= Instant.now();
			boolean			selfIssued		= isSelfIssued( own );

			boolean			ownExpired		= isExpired( own, now );
			boolean			ownTooEarly		= isNotYetValid( own, now );
			boolean			otherExpired	= false;
			boolean			otherTooEarly	= false;
			if ( chain != null ) {
				for ( int i = 1; i < chain.length; i++ ) {
					otherExpired	|= isExpired( chain[ i ], now );
					otherTooEarly	|= isNotYetValid( chain[ i ], now );
				}
			}

			report.append( "  Result: NOT TRUSTED\n" );
			if ( ownExpired ) {
				report.append( "  Why: the server's own certificate has EXPIRED\n" );
			} else if ( ownTooEarly ) {
				report.append( "  Why: the server's own certificate is NOT VALID YET\n" );
			}
			if ( otherExpired ) {
				report.append( "  Why: another certificate that came with it has EXPIRED\n" );
			} else if ( otherTooEarly ) {
				report.append( "  Why: another certificate that came with it is NOT VALID YET\n" );
			}
			if ( selfIssued ) {
				report.append( "  Why: it is self-signed, and it is not in any of the trust stores\n" );
			} else if ( own != null && !ownExpired && !ownTooEarly ) {
				report.append( "  Why: no trust store trusts it, and none trusts whoever issued it\n" );
			}

			String raw = null;
			try {
				raw = failure == null ? null : failure.getMessage();
			} catch ( Throwable ignored ) {
				// Without a readable message the plain reason above is still logged.
			}
			if ( raw != null && !raw.isEmpty() ) {
				report.append( "  Java's message: " ).append( raw ).append( '\n' );
			}
		} catch ( Throwable ignored ) {
			// Tracing must never affect the trust decision.
		}
	}

	/**
	 * Reports whether a certificate's own expiry date is in the past, treating unreadable dates as not
	 * expired.
	 *
	 * @param certificate The certificate to test, possibly null.
	 * @param now         The current instant.
	 *
	 * @return True when the certificate has expired.
	 */
	private static boolean isExpired( X509Certificate certificate, Instant now ) {
		try {
			return certificate != null && certificate.getNotAfter().toInstant().isBefore( now );
		} catch ( Throwable ignored ) {
			return false;
		}
	}

	/**
	 * Reports whether a certificate is not valid yet, treating unreadable dates as valid.
	 *
	 * @param certificate The certificate to test, possibly null.
	 * @param now         The current instant.
	 *
	 * @return True when the certificate is not valid until a later date.
	 */
	private static boolean isNotYetValid( X509Certificate certificate, Instant now ) {
		try {
			return certificate != null && certificate.getNotBefore().toInstant().isAfter( now );
		} catch ( Throwable ignored ) {
			return false;
		}
	}

	/**
	 * Renders a length of time in the largest whole unit that fits, for a plain-language validity line.
	 *
	 * @param duration The length of time.
	 *
	 * @return For example "12 days", "3 hours" or "less than a minute".
	 */
	private static String describeDuration( Duration duration ) {
		long days = duration.toDays();
		if ( days > 0 ) {
			return days + ( days == 1 ? " day" : " days" );
		}
		long hours = duration.toHours();
		if ( hours > 0 ) {
			return hours + ( hours == 1 ? " hour" : " hours" );
		}
		long minutes = duration.toMinutes();
		if ( minutes > 0 ) {
			return minutes + ( minutes == 1 ? " minute" : " minutes" );
		}
		return "less than a minute";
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
