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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.config.segments.SecurityConfig;
import ortus.boxlang.runtime.logging.BoxLangLogger;
import ortus.boxlang.runtime.logging.LoggingService;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.DateTime;
import ortus.boxlang.runtime.types.Query;
import ortus.boxlang.runtime.types.QueryColumnType;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * Owns the BoxLang trust stores: where they live, which certificates go into them, and how the
 * resulting trust decisions reach the HTTP stack. There are two, and their roles differ: the store an
 * operator supplies is read-only, and the store BoxLang manages is where everything BoxLang adds goes.
 */
public class TrustStoreManager {

	/**
	 * The store file name used under {@code <boxlangHome>/security} when none is configured.
	 */
	public static final String					DEFAULT_STORE_FILE		= "boxlang-truststore.p12";

	/**
	 * How long an automatic import waits for one host. Short on purpose: this runs on the build path,
	 * possibly at startup, so a dead host must not hold things up for long.
	 */
	public static final int						IMPORT_TIMEOUT_MILLIS	= 2000;

	/**
	 * The {@code type} reported for certificates read from the store an operator supplied.
	 */
	public static final String					TYPE_EXTERNAL			= "external";

	/**
	 * The {@code type} reported for certificates read from the store BoxLang manages.
	 */
	public static final String					TYPE_MANAGED			= "managed";

	/**
	 * The {@code type} reported for certificates read from the JVM default trust store.
	 */
	public static final String					TYPE_JVM				= "jvm";

	/**
	 * The {@code type} reported for certificates read from the operating system trust store.
	 */
	public static final String					TYPE_OS					= "os";

	/**
	 * Key usage bit names, in the order the certificate encodes them.
	 */
	private static final String[]				KEY_USAGE_NAMES			= {
	    "digitalSignature", "nonRepudiation", "keyEncipherment", "dataEncipherment",
	    "keyAgreement", "keyCertSign", "cRLSign", "encipherOnly", "decipherOnly"
	};

	/**
	 * The runtime this manager belongs to.
	 */
	private final BoxRuntime					runtime;

	/**
	 * The live composite trust manager, built once and refreshed in place from then on.
	 */
	private volatile CompositeX509TrustManager	composite;

	/**
	 * Where the OS trust store lives, as last read, for the TRACE report. Null when the platform exposes
	 * no file (Windows, macOS) or nothing has been read yet.
	 */
	private volatile String						osStorePath;

	/**
	 * Guards the configured imports, which are the only part of a build that touches the network. Kept
	 * separate from the monitor that publishes the composite, so a slow host cannot block it.
	 */
	private final Object						importLock				= new Object();

	/**
	 * Whether a store read failure has already been reported, so a misconfigured store does not log on
	 * every build.
	 */
	private final AtomicBoolean					storeFailureLogged		= new AtomicBoolean( false );

	/**
	 * Whether a JVM default trust store failure has already been reported, for the same reason.
	 */
	private final AtomicBoolean					jreDefaultFailureLogged	= new AtomicBoolean( false );

	/**
	 * Whether the store path being a single certificate rather than a keystore has already been reported,
	 * for the same reason.
	 */
	private final AtomicBoolean					certificateFileLogged	= new AtomicBoolean( false );

	/**
	 * Whether a failure reading the managed store has already been reported, for the same reason.
	 */
	private final AtomicBoolean					managedFailureLogged	= new AtomicBoolean( false );

	/**
	 * Creates the manager.
	 *
	 * @param runtime The runtime whose configuration and home directory are used.
	 */
	public TrustStoreManager( BoxRuntime runtime ) {
		this.runtime = runtime;
	}

	/**
	 * The logger for trust store activity, preferring the HTTP logger used by the rest of the
	 * outbound stack.
	 *
	 * @return The logger to use.
	 */
	private BoxLangLogger logger() {
		LoggingService logging = this.runtime.getLoggingService();
		return logging.HTTP_LOGGER != null ? logging.HTTP_LOGGER : logging.getRuntimeLogger();
	}

	/**
	 * The security configuration segment.
	 *
	 * @return The security configuration.
	 */
	private SecurityConfig security() {
		return this.runtime.getConfiguration().security;
	}

	/**
	 * The store file the operator supplies, or null when none is configured. The path is made absolute
	 * and resolved, and its spelling is kept as configured.
	 *
	 * @return The path of the supplied store, or null when there is none.
	 */
	public Path getExternalStorePath() {
		String configured = security().externalStorePath;
		if ( configured == null || configured.isEmpty() ) {
			return null;
		}
		return resolvePath( configured );
	}

	/**
	 * The store BoxLang manages, at a fixed location under the runtime home. Everything BoxLang adds
	 * goes here. The file is created on the first write, so it does not exist until something is added.
	 * <p>
	 * The path is the real absolute path: the runtime home, resolved to its real location even when it was
	 * configured as a relative path, with the security directory and store file under it.
	 *
	 * @return The real absolute path of the managed store.
	 */
	public Path getManagedStorePath() {
		return getSecurityDirectory().resolve( DEFAULT_STORE_FILE );
	}

	/**
	 * Makes a configured path absolute and resolves its relative segments, without changing its spelling.
	 * <p>
	 * Case must never be rewritten here: this is a path used for I/O, and macOS supports case-sensitive
	 * APFS volumes, where lowercasing turns a real file into a different one that may not exist. Identity
	 * between two paths is decided by {@link #sameStore} instead, which asks the filesystem.
	 *
	 * @param configured The path to resolve.
	 *
	 * @return The absolute, resolved path, as spelled.
	 */
	private Path resolvePath( String configured ) {
		return Path.of( configured ).toAbsolutePath().normalize();
	}

	/**
	 * Reports whether two paths name the same file, asking the filesystem rather than comparing text.
	 * <p>
	 * A string comparison is not enough. On a case-insensitive filesystem two spellings of one file differ
	 * as text, and a symlink, a hard link or a Windows short name can reach the same file through a
	 * completely different path. {@link Files#isSameFile} resolves all of that.
	 *
	 * @param first  One path, or null when there is none.
	 * @param second The other path, or null when there is none.
	 *
	 * @return True when both name the same existing file. False when either is null or does not exist,
	 *         since then there is nothing to alias.
	 */
	private static boolean sameStore( Path first, Path second ) {
		if ( first == null || second == null ) {
			return false;
		}
		try {
			return Files.isSameFile( first, second );
		} catch ( IOException e ) {
			// Either path does not exist yet, so they cannot be the same file. Text equality is still worth
			// checking, so two spellings of a store that is about to be created are recognized as one.
			return first.equals( second );
		}
	}

	/**
	 * The password of the store the operator supplies, defaulting when configuration does not set one.
	 *
	 * @return The password, never null.
	 */
	public String getExternalStorePassword() {
		return passwordOrDefault( security().externalStorePassword );
	}

	/**
	 * The password of the store BoxLang manages, defaulting when configuration does not set one.
	 *
	 * @return The password, never null.
	 */
	public String getManagedStorePassword() {
		return passwordOrDefault( security().storePassword );
	}

	/**
	 * Falls back to the default trust store password when none is configured. A trust store holds only
	 * public certificates, so this password guards against tampering rather than disclosure.
	 *
	 * @param configured The configured password, which may be null or blank.
	 *
	 * @return The password to use, never null.
	 */
	private static String passwordOrDefault( String configured ) {
		return ( configured == null || configured.isEmpty() ) ? ExternalTrustStore.DEFAULT_PASSWORD : configured;
	}

	/**
	 * Whether the operating system trust store should be consulted.
	 *
	 * @return True when the OS layer is enabled.
	 */
	public boolean isIncludeOSStore() {
		return security().includeOSStore;
	}

	/**
	 * Whether the trust store should also be installed as the JVM-wide default.
	 *
	 * @return True when the JVM default should be replaced.
	 */
	public boolean isSetJVMDefaultSSLContext() {
		return security().setJVMDefaultSSLContext;
	}

	/**
	 * The hosts whose certificates are imported on first use.
	 *
	 * @return The configured entries, never null.
	 */
	public List<String> getImportCertsFromHosts() {
		List<String> configured = security().importCertsFromHosts;
		return configured == null ? List.of() : configured;
	}

	/**
	 * Returns the live composite trust manager, building it on first use. Building imports the
	 * certificates named by {@code importCertsFromHosts} into the managed store, then reads the supplied
	 * store, the managed store and the JVM default. The OS layer is not touched here; it is loaded lazily
	 * by the composite itself.
	 * <p>
	 * Hosts are fetched in parallel and each has a short timeout, so an unreachable host cannot hold the
	 * build up for long. The fetches are kept off the monitor that publishes the composite, so nothing
	 * that only wants that monitor is stuck behind a host that never answers.
	 *
	 * @return The composite trust manager.
	 */
	public CompositeX509TrustManager getTrustManager() {
		CompositeX509TrustManager existing = this.composite;
		if ( existing != null ) {
			return existing;
		}

		// The imports are the only slow part of a build, so they stay outside the monitor: holding it across
		// them would block invalidate() for as long as a dead host takes to time out.
		runConfiguredImports();

		// The stores are read inside the monitor that publishes the snapshot, and that is deliberate. Reading
		// them outside it leaves a window in which an install lands, finds no composite to refresh, and is
		// then overwritten by a snapshot taken before that write, so the certificate is silently missing from
		// that client until some later refresh. Reading under the same monitor as refreshManaged() closes it:
		// whichever runs second sees the other's work.
		synchronized ( this ) {
			if ( this.composite == null ) {
				this.composite = new CompositeX509TrustManager(
				    buildExternalManager(),
				    buildManagedManager(),
				    buildJreDefaultManager(),
				    isIncludeOSStore() ? this::buildOSManager : null,
				    logger(),
				    new CompositeX509TrustManager.StoreLocations(
				        () -> {
					        Path external = getExternalStorePath();
					        return external == null ? null : external.toString();
				        },
				        () -> getManagedStorePath().toString(),
				        TrustStoreManager::getJvmDefaultStorePath,
				        () -> isIncludeOSStore() ? this.osStorePath : null
				    )
				);
			}
			return this.composite;
		}
	}

	/**
	 * Runs the configured imports, one caller at a time. A host already recorded as imported is skipped
	 * without touching the network, so a run with everything recorded costs a file read.
	 */
	private void runConfiguredImports() {
		synchronized ( this.importLock ) {
			importConfiguredHosts();
		}
	}

	/**
	 * Builds an SSL context that trusts what the composite trusts.
	 *
	 * @param keyManagers Client key managers, or null when no client certificate is configured.
	 *
	 * @return The SSL context.
	 *
	 * @throws BoxRuntimeException If the context cannot be created.
	 */
	public SSLContext createSSLContext( KeyManager[] keyManagers ) {
		try {
			SSLContext context = SSLContext.getInstance( "TLS" );
			context.init( keyManagers, new TrustManager[] { getTrustManager() }, new SecureRandom() );
			return context;
		} catch ( Exception e ) {
			throw new BoxRuntimeException( "Unable to build an SSL context from the BoxLang trust store", e );
		}
	}

	/**
	 * Installs the certificate chain a host presents into the store BoxLang manages, or into the store the
	 * caller names.
	 * <p>
	 * This is the entry point that decides where a certificate goes. The write itself is
	 * {@link #install(CertImportTarget, Path, String)}, which knows nothing about which store it is given.
	 * The supplied store is never written to. A password is only taken from the caller for a file BoxLang
	 * does not manage; the managed store always uses its configured password.
	 *
	 * @param target           The endpoint to read the chain from.
	 * @param pathOverride     A per-call store path, or null to use the managed store. Provided so an
	 *                         explicit call can target a file of the caller's own.
	 * @param passwordOverride A per-call store password, honoured only for a file BoxLang does not manage.
	 *
	 * @return The certificates that were stored, as entries carrying their aliases.
	 *
	 * @throws BoxRuntimeException If the chain cannot be read, the store cannot be written, the supplied
	 *                             store is named, or a password is given for the managed store that is not
	 *                             its own.
	 */
	public List<ListedCertificate> install( CertImportTarget target, String pathOverride, String passwordOverride ) {
		StoreDestination				destination	= resolveStoreDestination( pathOverride, passwordOverride );
		List<ExternalTrustStore.Entry>	stored		= install( target, destination.path(), destination.password() );

		// An install into the managed store must reach the trust managers already in use, so the new
		// certificate applies without a restart. Installing into some other file leaves the live trust
		// manager alone, since that file is not part of the trust chain.
		if ( destination.managed() ) {
			refreshManaged();
		}

		// The result says where the certificates went. A file named per call is not one of the chain's
		// stores, so it carries the path but no type.
		return toListed( stored, destination.managed() ? TYPE_MANAGED : "", destination.path().toString() );
	}

	/**
	 * Removes a certificate from the store BoxLang manages, or from the store the caller names.
	 * <p>
	 * The certificate is named by its alias or by any of its fingerprints — SHA-256 or SHA-1, in any
	 * case, with or without separators — so a caller can remove one using whichever the listing gave
	 * them. Like {@link #install(CertImportTarget, String, String)}, the default target is the store
	 * BoxLang manages and a per-call path and password reach a file of the caller's own; the supplied
	 * store stays read-only and is refused.
	 * <p>
	 * Removing from the store BoxLang manages refreshes the live trust manager, so trust is withdrawn
	 * immediately, with no restart.
	 *
	 * @param aliasOrFingerprint The alias, or a SHA-256 or SHA-1 fingerprint, of the certificate to remove.
	 * @param pathOverride       A per-call store path, or null to use the managed store.
	 * @param passwordOverride   A per-call store password, honoured only for a file BoxLang does not manage.
	 *
	 * @return True when a certificate was removed, false when the store does not exist or nothing matched.
	 *
	 * @throws BoxRuntimeException If no identifier is given, the store cannot be written, the supplied
	 *                             store is named, or a password is given for the managed store that is not
	 *                             its own.
	 */
	public boolean remove( String aliasOrFingerprint, String pathOverride, String passwordOverride ) {
		StoreDestination			destination	= resolveStoreDestination( pathOverride, passwordOverride );
		ExternalTrustStore.Entry	removed		= ExternalTrustStore.remove( destination.path(), destination.password(), aliasOrFingerprint );

		if ( removed == null ) {
			return false;
		}

		logger().info(
		    "Removed trusted certificate [{}] with alias [{}], SHA-256 fingerprint [{}]",
		    removed.certificate().getSubjectX500Principal().getName(),
		    removed.alias(),
		    CertificateUtil.fingerprintSha256( removed.certificate() )
		);

		// A removal from the managed store must reach the trust managers already in use, so the
		// certificate stops being trusted without a restart.
		if ( destination.managed() ) {
			refreshManaged();
		}

		return true;
	}

	/**
	 * Installs the certificate chain a host presents into the given store, using the given password.
	 * <p>
	 * This has no opinion about which store it is given. It reads the chain, writes it into that file with
	 * that password, and returns what it stored. Whether the file is part of the live trust chain, whether
	 * it is the one BoxLang manages, and whether anything should be refreshed afterwards are not questions
	 * this method asks.
	 *
	 * @param target   The endpoint to read the chain from.
	 * @param store    The store file to write.
	 * @param password The password that opens that store.
	 *
	 * @return The certificates that were stored, as entries carrying their aliases.
	 *
	 * @throws BoxRuntimeException If the chain cannot be read or the store cannot be written.
	 */
	public List<ExternalTrustStore.Entry> install( CertImportTarget target, Path store, String password ) {
		X509Certificate[]				chain	= CertificateFetcher.fetch( target.host(), target.port() );
		Map<String, X509Certificate>	entries	= toEntries( chain );

		ExternalTrustStore.add( store, password, entries );

		// Logged only after the write, so nothing is reported as trusted before it is in the store.
		for ( Map.Entry<String, X509Certificate> entry : entries.entrySet() ) {
			logger().info(
			    "Trusted certificate [{}] from [{}], SHA-256 fingerprint [{}]",
			    entry.getValue().getSubjectX500Principal().getName(),
			    target,
			    CertificateUtil.fingerprintSha256( entry.getValue() )
			);
		}

		return asEntryList( entries );
	}

	/**
	 * Where an install or a removal targets: the store file, the password that opens it, and whether it is
	 * the store BoxLang manages, which is the one that is part of the live trust chain.
	 *
	 * @param path     The store file to write or read.
	 * @param password The password that opens it.
	 * @param managed  True when it is the store BoxLang manages.
	 */
	private record StoreDestination( Path path, String password, boolean managed ) {
	}

	/**
	 * Decides which store an install or a removal targets and with which password, and enforces the rules
	 * that go with that choice. This is the only place that knows one store from another:
	 * <ul>
	 * <li>The default is the store BoxLang manages, opened with its configured password. A different
	 * password is refused with the wrong-password error the store itself gives, whether or not it has been
	 * written yet, so nothing is ever stored under a password the runtime does not read back.</li>
	 * <li>Naming the managed store explicitly, or through an alias of it, is treated exactly as omitting
	 * the path.</li>
	 * <li>The store the operator supplied is read-only and is refused, however it is spelled.</li>
	 * <li>Any other file is used with the password given, or the managed store's password when none is
	 * given.</li>
	 * </ul>
	 *
	 * @param pathOverride     A per-call store path, or null to use the managed store.
	 * @param passwordOverride A per-call store password, or null to use the managed store's password.
	 *
	 * @return The store to use and the password to open it with.
	 *
	 * @throws BoxRuntimeException If the supplied store is named, or a password is given for the managed
	 *                             store that is not its own.
	 */
	private StoreDestination resolveStoreDestination( String pathOverride, String passwordOverride ) {
		Path	managedPath			= getManagedStorePath();
		Path	externalPath		= getExternalStorePath();
		String	managedPassword		= getManagedStorePassword();
		boolean	explicitPassword	= passwordOverride != null && !passwordOverride.isEmpty();
		Path	path;
		boolean	managed;

		if ( pathOverride == null || pathOverride.isEmpty() ) {
			path	= managedPath;
			managed	= true;
		} else {
			path	= resolvePath( pathOverride );
			// Asked of the filesystem, not compared as text, so an alias of the managed store is still
			// recognized as it.
			managed	= sameStore( path, managedPath );
		}

		if ( managed ) {
			if ( explicitPassword && !passwordOverride.equals( managedPassword ) ) {
				// Reported as the wrong-password error the store itself would give, even when the store does
				// not exist yet.
				throw new BoxRuntimeException(
				    ExternalTrustStore.unreadableMessage( managedPath, "keystore password was incorrect" )
				);
			}
			return new StoreDestination( managedPath, managedPassword, true );
		}

		if ( sameStore( path, externalPath ) ) {
			throw new BoxRuntimeException(
			    "The trust store you supplied [" + externalPath + "] is read-only, so BoxLang does not change it. "
			        + "Certificates BoxLang adds go in the store it manages [" + managedPath + "]. To change the supplied "
			        + "store, edit it yourself, or pass a per-call path to work on another file."
			);
		}

		return new StoreDestination( path, explicitPassword ? passwordOverride : managedPassword, false );
	}

	/**
	 * One certificate in a listing, together with where it came from.
	 *
	 * @param alias       The keystore alias, or null when the source has no alias for it (a live chain, the
	 *                    JVM default store or the OS store).
	 * @param type        The kind of source: {@link #TYPE_EXTERNAL}, {@link #TYPE_MANAGED}, {@link #TYPE_JVM}
	 *                    or {@link #TYPE_OS}; null for a certificate read from a live chain.
	 * @param path        The file or directory the store was read from, or null when there is none (a live
	 *                    chain, or a platform store with no file behind it).
	 * @param certificate The certificate.
	 */
	public record ListedCertificate( String alias, String type, String path, X509Certificate certificate ) {
	}

	/**
	 * Turns stored entries into listed rows carrying the store they belong to.
	 *
	 * @param entries The stored certificates.
	 * @param type    The store type to report, or an empty string when it is not one of the chain's stores.
	 * @param path    The store file the certificates were written to.
	 *
	 * @return The listed rows.
	 */
	private static List<ListedCertificate> toListed( List<ExternalTrustStore.Entry> entries, String type, String path ) {
		List<ListedCertificate> listed = new ArrayList<>( entries.size() );
		for ( ExternalTrustStore.Entry entry : entries ) {
			listed.add( new ListedCertificate( entry.alias(), type, path, entry.certificate() ) );
		}
		return listed;
	}

	/**
	 * Reads certificates, either the chain a host presents or every store that takes part in trust.
	 * <p>
	 * Without a host, every source in the lookup chain is listed, each row carrying the kind of source it
	 * came from and, where there is one, the file or directory behind it: the supplied store (if
	 * configured), the store BoxLang manages, the JVM default trust store, and the OS trust store (when
	 * enabled). A certificate present in more than one store is reported once per store.
	 *
	 * @param host The host to read a chain from, or null or blank to read the stores. The same forms the
	 *             configuration accepts are allowed, such as {@code https://internal.corp:8443}.
	 * @param port The TLS port, used when the host does not name one.
	 *
	 * @return The certificates, as entries. The caller turns these into a query.
	 *
	 * @throws BoxRuntimeException If a host was given and its chain cannot be read, or a store
	 *                             cannot be read.
	 */
	public List<ListedCertificate> list( String host, Integer port ) {
		if ( host == null || host.trim().isEmpty() ) {
			return listStores();
		}

		CertImportTarget		target	= CertImportTarget.parse( host, port );
		X509Certificate[]		chain	= CertificateFetcher.fetch( target.host(), target.port() );

		List<ListedCertificate>	entries	= new ArrayList<>( chain.length );
		for ( X509Certificate certificate : chain ) {
			// A certificate read from a live chain is not in a store, so it has no alias, type or path.
			entries.add( new ListedCertificate( null, null, null, certificate ) );
		}
		return entries;
	}

	/**
	 * Collects the certificates from every store in the lookup chain: the supplied store, the managed
	 * store, the JVM default and, when enabled, the OS store. Each row records its type and, where there
	 * is one, the file or directory the store lives in.
	 *
	 * @return The certificates, as entries carrying their provenance.
	 *
	 * @throws BoxRuntimeException If a store cannot be read.
	 */
	private List<ListedCertificate> listStores() {
		List<ListedCertificate>	entries		= new ArrayList<>();

		Path					external	= getExternalStorePath();
		if ( external != null ) {
			for ( ExternalTrustStore.Entry entry : ExternalTrustStore.list( external, getExternalStorePassword() ) ) {
				entries.add( new ListedCertificate( entry.alias(), TYPE_EXTERNAL, external.toString(), entry.certificate() ) );
			}
		}

		// The managed store is always read, even when it does not exist yet, since that simply yields nothing.
		Path managed = getManagedStorePath();
		for ( ExternalTrustStore.Entry entry : ExternalTrustStore.list( managed, getManagedStorePassword() ) ) {
			entries.add( new ListedCertificate( entry.alias(), TYPE_MANAGED, managed.toString(), entry.certificate() ) );
		}

		addJvmDefaultStoreEntries( entries );
		addOsStoreEntries( entries );

		return entries;
	}

	/**
	 * Adds the certificates of the JVM default trust store to a listing, tagged with its type and the path
	 * of the store it is reading. These come from the trust manager, which carries no keystore aliases, so
	 * those rows have none.
	 *
	 * @param entries The listing being built.
	 */
	private void addJvmDefaultStoreEntries( List<ListedCertificate> entries ) {
		X509TrustManager manager = buildJreDefaultManager();
		if ( manager == null ) {
			return;
		}
		String path = getJvmDefaultStorePath();
		for ( X509Certificate certificate : manager.getAcceptedIssuers() ) {
			entries.add( new ListedCertificate( null, TYPE_JVM, path, certificate ) );
		}
	}

	/**
	 * The path of the effective JVM default trust store, so a listing can say where its certificates came
	 * from. The {@code javax.net.ssl.trustStore} property wins when set; otherwise it is the JDK's own
	 * {@code cacerts} file. Empty when neither can be named.
	 *
	 * @return The path, or an empty string when there is none to report.
	 */
	private static String getJvmDefaultStorePath() {
		String configured = System.getProperty( "javax.net.ssl.trustStore" );
		if ( configured != null && !configured.isEmpty() ) {
			return configured;
		}
		Path cacerts = Path.of( System.getProperty( "java.home", "" ), "lib", "security", "cacerts" );
		return Files.exists( cacerts ) ? cacerts.toString() : "";
	}

	/**
	 * Adds the certificates of the OS trust store to a listing, when the layer is enabled and the platform
	 * has one. Only Linux-backed stores have a path to report; Windows and macOS are read through providers
	 * and their rows carry no path.
	 *
	 * @param entries The listing being built.
	 */
	private void addOsStoreEntries( List<ListedCertificate> entries ) {
		if ( !isIncludeOSStore() ) {
			return;
		}
		OSTrustStore.Source source = OSTrustStore.loadSource();
		if ( source == null ) {
			return;
		}
		X509TrustManager manager = toTrustManager( source.keyStore() );
		if ( manager == null ) {
			return;
		}
		String path = source.path() == null ? "" : source.path();
		for ( X509Certificate certificate : manager.getAcceptedIssuers() ) {
			entries.add( new ListedCertificate( null, TYPE_OS, path, certificate ) );
		}
	}

	/**
	 * Describes certificates as a query with one row each, using the column set the certificate BIFs
	 * return. This is the single route both BIFs use to build their result, so their columns cannot
	 * drift apart.
	 *
	 * @param entries The certificates to describe.
	 *
	 * @return A query with one row per certificate.
	 */
	public Query describe( List<ListedCertificate> entries ) {
		return toQuery( entries );
	}

	/**
	 * Re-reads everything into the trust manager: the configured imports are run again, and the supplied
	 * store, the managed store, the JVM default and the OS layer are all rebuilt from the current
	 * configuration and from what is on disk.
	 * <p>
	 * The composite is refreshed in place rather than discarded, and that is deliberate. SSL contexts
	 * built earlier still hold the instance they were handed, so dropping it would strand them on stale
	 * trust — a certificate installed after this point would never reach them. One shared instance means
	 * every install reaches every client.
	 * <p>
	 * The once-only log flags are cleared here too, so a refresh reports a problem that is still present.
	 * Otherwise a misconfigured store would stay silent after having been reported once, and a cache clear
	 * — the operator asking for things to be read afresh — would not show that it is still broken.
	 */
	public void invalidate() {
		CompositeX509TrustManager existing = this.composite;
		if ( existing == null ) {
			// Nothing has been built yet, so the first build reads the current configuration anyway.
			return;
		}

		// Imports first, so the stores are read after anything they add has landed.
		runConfiguredImports();

		synchronized ( this ) {
			// A refresh reports every problem again, even one that was already reported before it.
			this.storeFailureLogged.set( false );
			this.jreDefaultFailureLogged.set( false );
			this.certificateFileLogged.set( false );
			this.managedFailureLogged.set( false );

			existing.swapExternal( buildExternalManager() );
			existing.swapManaged( buildManagedManager() );
			existing.swapJreDefault( buildJreDefaultManager() );
			existing.swapOsSupplier( isIncludeOSStore() ? this::buildOSManager : null );
		}
	}

	/**
	 * Installs the trust store as the JVM-wide default, so libraries BoxLang does not drive still
	 * have a chance to pick it up. Does nothing when the configuration disables it.
	 */
	public void applyJvmDefault() {
		if ( !isSetJVMDefaultSSLContext() ) {
			return;
		}
		try {
			SSLContext context = createSSLContext( null );
			SSLContext.setDefault( context );
			javax.net.ssl.HttpsURLConnection.setDefaultSSLSocketFactory( context.getSocketFactory() );
			logger().debug( "Installed the BoxLang trust store as the JVM default trust configuration" );
		} catch ( Exception e ) {
			// A JVM default that has already been used cannot be replaced; that is not a reason to
			// fail startup, since BoxLang's own HTTP stack still uses the trust store directly.
			logger().warn( "Unable to install the BoxLang trust store as the JVM default: {}", e.getMessage() );
		}
	}

	/**
	 * Renders a configured entry for a log line, naming a blank one rather than printing empty brackets.
	 *
	 * @param raw The raw entry, which may be null or blank.
	 *
	 * @return The entry as it should appear in a log line.
	 */
	private static String describeEntry( String raw ) {
		return ( raw == null || raw.trim().isEmpty() ) ? "a blank entry" : raw;
	}

	/**
	 * Imports the certificate chains named by {@code importCertsFromHosts}, once per host and never
	 * again. A host already recorded as imported is skipped without touching the network, so a restart
	 * does not re-fetch anything. A host that failed is not recorded, so it is retried on the next run.
	 * One bad entry never stops the others or fails startup.
	 * <p>
	 * Hosts are fetched in parallel with a short timeout, so one unreachable host does not delay the
	 * rest. Everything fetched is then written to the store in a single read and write, and the live
	 * trust manager is refreshed once. No query is built here; that belongs to the BIF that returns it.
	 */
	private void importConfiguredHosts() {
		List<String> configured = getImportCertsFromHosts();
		if ( configured.isEmpty() ) {
			return;
		}

		ImportedHosts	tracker			= new ImportedHosts( getImportRecordPath() );
		Set<String>		alreadyImported	= tracker.load();

		// Only the hosts that still need importing are fetched. Both sides are trimmed: the record is
		// trimmed when it is read back, so an entry configured with surrounding whitespace would otherwise
		// never match its own record and would be fetched again on every start.
		List<String>	toFetch			= configured.stream()
		    .filter( raw -> !alreadyImported.contains( raw.trim() ) )
		    .toList();
		if ( toFetch.isEmpty() ) {
			return;
		}

		Map<String, X509Certificate>	pending			= new LinkedHashMap<>();
		Map<String, String>				sourceOf		= new LinkedHashMap<>();
		List<String>					importedHosts	= new ArrayList<>();

		// Fetched in parallel: one slow or dead host must not hold up the others.
		try ( ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor() ) {
			Map<String, Map<String, X509Certificate>>	fetched	= new ConcurrentHashMap<>();
			List<Future<?>>								tasks	= new ArrayList<>();

			for ( String raw : toFetch ) {
				tasks.add( pool.submit( () -> {
					CertImportTarget	target	= CertImportTarget.parse( raw );
					X509Certificate[]	chain	= CertificateFetcher.fetch( target.host(), target.port(), IMPORT_TIMEOUT_MILLIS );
					fetched.put( raw, toEntries( chain ) );
					return null;
				} ) );
			}

			for ( int i = 0; i < tasks.size(); i++ ) {
				String raw = toFetch.get( i );
				try {
					tasks.get( i ).get();
					Map<String, X509Certificate> entries = fetched.get( raw );
					if ( entries != null ) {
						// putIfAbsent, so when two hosts present the same certificate the first one is
						// named as its source rather than whichever finished last.
						entries.keySet().forEach( alias -> sourceOf.putIfAbsent( alias, raw ) );
						pending.putAll( entries );
						// Recorded as imported only after the fetch succeeded, so a failure is retried. Stored
						// trimmed, which is how the record is read back.
						importedHosts.add( raw.trim() );
					}
				} catch ( Exception e ) {
					// A host that failed is logged and skipped, never fatal. The cause is unwrapped so the
					// log names the real problem rather than the wrapper the executor reports.
					Throwable	cause	= ( e.getCause() != null ) ? e.getCause() : e;
					String		reason	= ( cause.getMessage() != null ) ? cause.getMessage() : cause.getClass().getSimpleName();
					logger().warn( "Unable to import certificates from [{}]: {}", describeEntry( raw ), reason );
				}
			}
		}

		if ( pending.isEmpty() ) {
			return;
		}

		// One read and one write for every host that needed importing, into the managed store. The
		// supplied store is never written to.
		try {
			ExternalTrustStore.add( getManagedStorePath(), getManagedStorePassword(), pending );
		} catch ( Exception e ) {
			// An automatic import must never fail startup or a request.
			logger().warn( "Unable to store the automatically imported certificates: {}", e.getMessage() );
			return;
		}

		// Logged only now, so nothing is ever reported as trusted before it is actually in the store.
		for ( Map.Entry<String, X509Certificate> entry : pending.entrySet() ) {
			logger().info(
			    "Trusted certificate [{}] from [{}], SHA-256 fingerprint [{}]",
			    entry.getValue().getSubjectX500Principal().getName(),
			    sourceOf.getOrDefault( entry.getKey(), "an imported host" ),
			    CertificateUtil.fingerprintSha256( entry.getValue() )
			);
		}

		// The record is best effort: a failure means those hosts are simply imported once more next run.
		alreadyImported.addAll( importedHosts );
		try {
			tracker.save( alreadyImported );
		} catch ( Exception e ) {
			logger().warn( "Unable to record the imported certificate hosts: {}", e.getMessage() );
		}
	}

	/**
	 * Turns a map of alias to certificate into the entry list the description query wants.
	 *
	 * @param entries The certificates, keyed by alias.
	 *
	 * @return The entries.
	 */
	private List<ExternalTrustStore.Entry> asEntryList( Map<String, X509Certificate> entries ) {
		List<ExternalTrustStore.Entry> list = new ArrayList<>( entries.size() );
		entries.forEach( ( alias, certificate ) -> list.add( new ExternalTrustStore.Entry( alias, certificate ) ) );
		return list;
	}

	/**
	 * The record of hosts whose certificates have already been imported.
	 *
	 * @return The import record path, in the runtime security directory.
	 */
	private Path getImportRecordPath() {
		return getSecurityDirectory().resolve( ImportedHosts.DEFAULT_FILE_NAME );
	}

	/**
	 * Deletes the record of imported hosts, so the next build of the trust manager imports every
	 * configured host again. This is how an on-demand cache clear picks up a rotated certificate.
	 * <p>
	 * Never throws. Failing to clear the record only means the imports are not repeated, which is not
	 * worth failing a cache clear over.
	 */
	public void clearImportRecord() {
		try {
			Path record = getImportRecordPath();
			Files.deleteIfExists( record );
			logger().debug( "Cleared the imported certificate host record [{}], so configured hosts will be imported again", record );
		} catch ( Exception e ) {
			// Deliberately broad: nothing here may escape, including a failure to resolve the path.
			logger().warn( "Unable to clear the imported certificate host record: {}", e.getMessage() );
		}
	}

	/**
	 * The runtime security directory. It is only a location; nothing is created here, so reading a
	 * path has no side effect. The directory is created when something is actually written to it.
	 *
	 * @return The security directory.
	 */
	private Path getSecurityDirectory() {
		Path home = this.runtime.getRuntimeHome();
		try {
			// The runtime home always exists, so this resolves a relative home to its real absolute location.
			home = home.toRealPath();
		} catch ( IOException e ) {
			home = home.toAbsolutePath().normalize();
		}
		return home.resolve( "security" );
	}

	/**
	 * Rebuilds the managed store trust manager, swaps it into the live composite, and clears the cached
	 * HTTP clients so the next request builds a fresh client that uses the updated store.
	 * <p>
	 * Taken under the same monitor {@link #invalidate()} uses, so an install racing a refresh cannot lose
	 * to it: whichever runs second reads the store after the other finished, so the certificate is in the
	 * live manager either way.
	 */
	private void refreshManaged() {
		synchronized ( this ) {
			CompositeX509TrustManager existing = this.composite;
			if ( existing != null ) {
				existing.swapManaged( buildManagedManager() );
			}
		}

		// A cached client can hold connections and TLS state established before the change. Drop the
		// cached clients so the next HTTP call builds a new one and cannot keep using the old trust.
		this.runtime.getHttpService().clearAllClients();
	}

	/**
	 * Builds the trust manager for the store the operator supplies.
	 * <p>
	 * A store that cannot be read — a wrong password, a corrupt file, or a file that is neither a
	 * keystore nor a certificate — does not stop anything. It is reported once, clearly, and this source
	 * then contributes nothing, so the other sources still apply. The message is logged once per build
	 * rather than on every check, since a misconfigured store would otherwise flood the log; a refresh
	 * clears that flag so the problem is reported again after a cache clear.
	 *
	 * @return The trust manager, or null when no store is supplied or it could not be read.
	 */
	private X509TrustManager buildExternalManager() {
		Path configured = getExternalStorePath();
		if ( configured == null ) {
			return null;
		}

		ExternalTrustStore.Loaded	loaded	= null;
		boolean						existed	= false;
		try {
			loaded	= ExternalTrustStore.load( configured, getExternalStorePassword() );
			existed	= loaded.existed();
		} catch ( BoxRuntimeException e ) {
			if ( this.storeFailureLogged.compareAndSet( false, true ) ) {
				logger().error(
				    "The supplied trust store [{}] could not be read, so BoxLang is trusting only the managed store, "
				        + "the JVM default and the operating system store. Check the configured password, and that the file "
				        + "is a valid keystore or a certificate. This is reported once. Cause: {}",
				    configured,
				    e.getMessage()
				);
			}
			return null;
		}

		if ( !existed ) {
			return null;
		}

		if ( loaded.certificateFile() ) {
			// A certificate file works, so nothing is refused. A keystore is simply the better home for more
			// than one certificate, so the operator is told which one they have.
			if ( this.certificateFileLogged.compareAndSet( false, true ) ) {
				logger().info(
				    "[{}] holds a certificate rather than a trust store, so its certificates are trusted from memory. "
				        + "A keystore (such as .p12 or .jks) is preferred, since a store is the natural home for more than "
				        + "one certificate.",
				    configured
				);
			}
		}

		return reportManager( toTrustManager( loaded.keyStore() ), configured );
	}

	/**
	 * Builds the trust manager for the store BoxLang manages. Unlike the supplied store, a missing file
	 * here is the normal state: it means nothing has been installed or imported yet.
	 *
	 * @return The trust manager, or null when nothing has been added yet.
	 */
	private X509TrustManager buildManagedManager() {
		Path						path	= getManagedStorePath();

		ExternalTrustStore.Loaded	loaded;
		try {
			loaded = ExternalTrustStore.load( path, getManagedStorePassword() );
		} catch ( BoxRuntimeException e ) {
			if ( this.managedFailureLogged.compareAndSet( false, true ) ) {
				logger().error(
				    "The store BoxLang manages [{}] could not be read, so anything installed into it is not being "
				        + "trusted. Check the configured storePassword. This is reported once. Cause: {}",
				    path,
				    e.getMessage()
				);
			}
			return null;
		}

		if ( !loaded.existed() ) {
			return null;
		}

		return reportManager( toTrustManager( loaded.keyStore() ), path );
	}

	/**
	 * Reports a store that yielded no usable certificates, and returns the manager.
	 *
	 * @param manager The manager to return, which may be null.
	 * @param path    The store it came from, for the log line.
	 *
	 * @return The manager, unchanged.
	 */
	private X509TrustManager reportManager( X509TrustManager manager, Path path ) {
		if ( manager == null ) {
			if ( this.storeFailureLogged.compareAndSet( false, true ) ) {
				logger().warn( "The trust store [{}] contains no usable certificates, so it adds nothing to trust", path );
			}
		} else {
			// A readable store clears the once-only flag, so a later failure is reported again.
			this.storeFailureLogged.set( false );
		}
		return manager;
	}

	/**
	 * Builds the JVM default trust manager. Reading it through this route means an operator who
	 * set {@code javax.net.ssl.trustStore} still gets their store, as the effective default.
	 * <p>
	 * A failure here does not stop anything. It is reported once and this source then contributes
	 * nothing, so HTTP still works against whatever the other sources trust.
	 *
	 * @return The trust manager, or null when the JVM default could not be read.
	 */
	private X509TrustManager buildJreDefaultManager() {
		try {
			TrustManagerFactory factory = TrustManagerFactory.getInstance( TrustManagerFactory.getDefaultAlgorithm() );
			factory.init( ( KeyStore ) null );
			for ( TrustManager manager : factory.getTrustManagers() ) {
				if ( manager instanceof X509TrustManager x509 ) {
					return x509;
				}
			}
			reportJreDefaultFailure( "the JVM default trust store supplied no X509 trust manager" );
		} catch ( Exception e ) {
			reportJreDefaultFailure( e.getMessage() );
		}
		return null;
	}

	/**
	 * Releases what this manager holds. Called on runtime shutdown. Never blocks: shutting the fetch
	 * executor down does not wait for in-flight fetches.
	 */
	public void shutdown() {
		CertificateFetcher.shutdown();
	}

	/**
	 * Reports a failure to read the JVM default trust store, once, so it cannot flood the log.
	 *
	 * @param reason What went wrong.
	 */
	private void reportJreDefaultFailure( String reason ) {
		if ( this.jreDefaultFailureLogged.compareAndSet( false, true ) ) {
			logger().error(
			    "The JVM default trust store could not be read, so BoxLang is trusting only its own store and the "
			        + "operating system store. This is reported once. Cause: {}",
			    reason
			);
		}
	}

	/**
	 * Builds the OS trust manager, logging whatever the platform did.
	 *
	 * @return The trust manager, or null when the platform has no usable store.
	 */
	private X509TrustManager buildOSManager() {
		OSTrustStore.Source	source		= OSTrustStore.loadSource();
		KeyStore			keyStore	= source == null ? null : source.keyStore();
		// Remembered for the TRACE report, which names the file or directory the store was read from.
		this.osStorePath = ( source == null || source.path() == null ) ? null : source.path();
		if ( keyStore == null ) {
			logger().debug( "No operating system trust store is available on this platform" );
			return null;
		}
		X509TrustManager manager = toTrustManager( keyStore );
		if ( manager != null ) {
			logger().debug( "Loaded the operating system trust store" );
		} else {
			logger().debug( "The operating system trust store was read but has no usable certificates, so it is skipped" );
		}
		return manager;
	}

	/**
	 * Wraps a keystore in a trust manager.
	 * <p>
	 * A store with no certificates yields no usable trust manager, deliberately. The JDK will happily build
	 * one for an empty store, but its first validation throws a plain {@code RuntimeException} — "the
	 * trustAnchors parameter must be non-empty" — rather than the {@code CertificateException} the composite
	 * catches while walking its sources. Returning it would therefore abort the whole lookup, taking the JVM
	 * default and the OS store down with it, instead of falling through to them.
	 *
	 * @param keyStore The keystore to wrap.
	 *
	 * @return The trust manager, or null when the keystore yields none, which happens for an empty
	 *         keystore.
	 */
	private X509TrustManager toTrustManager( KeyStore keyStore ) {
		try {
			TrustManagerFactory factory = TrustManagerFactory.getInstance( TrustManagerFactory.getDefaultAlgorithm() );
			factory.init( keyStore );
			for ( TrustManager manager : factory.getTrustManagers() ) {
				if ( manager instanceof X509TrustManager x509 ) {
					// An existing but empty store is the case that matters: it has nothing to contribute, and
					// handing it to the composite would break the fallback the composite exists for.
					return x509.getAcceptedIssuers().length == 0 ? null : x509;
				}
			}
		} catch ( Exception e ) {
			// A store that cannot be read simply means this source has nothing to add.
		}
		return null;
	}

	/**
	 * Chooses the certificates to store from a presented chain. The entire chain is stored, root
	 * included when the server sends it, so a chain that omits the root still ends up with its
	 * intermediates rather than only the leaf.
	 *
	 * @param chain The presented chain, leaf first.
	 *
	 * @return The certificates to store, keyed by their fingerprint alias.
	 */
	private Map<String, X509Certificate> toEntries( X509Certificate[] chain ) {
		Map<String, X509Certificate> entries = new LinkedHashMap<>();
		for ( X509Certificate certificate : chain ) {
			entries.put( CertificateUtil.alias( certificate ), certificate );
		}
		return entries;
	}

	/**
	 * Builds the query returned by the certificate listing BIF.
	 *
	 * @param entries The certificates to describe.
	 *
	 * @return A query with one row per certificate.
	 */
	private Query toQuery( List<ListedCertificate> entries ) {
		Query query = new Query();
		query
		    .addColumn( Key.alias, QueryColumnType.VARCHAR )
		    .addColumn( Key.type, QueryColumnType.VARCHAR )
		    .addColumn( Key.path, QueryColumnType.VARCHAR )
		    .addColumn( Key.subject, QueryColumnType.VARCHAR )
		    .addColumn( Key.issuer, QueryColumnType.VARCHAR )
		    .addColumn( Key.serialNumber, QueryColumnType.VARCHAR )
		    .addColumn( Key.notBefore, QueryColumnType.TIMESTAMP )
		    .addColumn( Key.notAfter, QueryColumnType.TIMESTAMP )
		    .addColumn( Key.sigAlgName, QueryColumnType.VARCHAR )
		    .addColumn( Key.version, QueryColumnType.INTEGER )
		    .addColumn( Key.isCA, QueryColumnType.BOOLEAN )
		    .addColumn( Key.keyUsage, QueryColumnType.VARCHAR )
		    .addColumn( Key.extendedKeyUsage, QueryColumnType.VARCHAR )
		    .addColumn( Key.subjectAltNames, QueryColumnType.VARCHAR )
		    .addColumn( Key.publicKeyAlgorithm, QueryColumnType.VARCHAR )
		    .addColumn( Key.fingerprintSHA256, QueryColumnType.VARCHAR )
		    .addColumn( Key.fingerprintSHA1, QueryColumnType.VARCHAR )
		    .addColumn( Key.certificate, QueryColumnType.OBJECT );

		for ( ListedCertificate entry : entries ) {
			X509Certificate certificate = entry.certificate();
			query.addRow( new Object[] {
			    entry.alias() == null ? "" : entry.alias(),
			    entry.type() == null ? "" : entry.type(),
			    entry.path() == null ? "" : entry.path(),
			    certificate.getSubjectX500Principal().getName(),
			    certificate.getIssuerX500Principal().getName(),
			    CertificateUtil.serialNumber( certificate ),
			    new DateTime( certificate.getNotBefore().toInstant() ),
			    new DateTime( certificate.getNotAfter().toInstant() ),
			    certificate.getSigAlgName(),
			    certificate.getVersion(),
			    certificate.getBasicConstraints() >= 0,
			    describeKeyUsage( certificate ),
			    describeExtendedKeyUsage( certificate ),
			    describeSubjectAlternativeNames( certificate ),
			    certificate.getPublicKey().getAlgorithm(),
			    CertificateUtil.fingerprintSha256( certificate ),
			    CertificateUtil.fingerprintSha1( certificate ),
			    certificate
			} );
		}

		return query;
	}

	/**
	 * Renders the key usage extension as a comma separated list of names.
	 *
	 * @param certificate The certificate to read.
	 *
	 * @return The names of the set usage bits, or an empty string when the extension is absent.
	 */
	private String describeKeyUsage( X509Certificate certificate ) {
		boolean[] usage = certificate.getKeyUsage();
		if ( usage == null ) {
			return "";
		}
		List<String> names = new ArrayList<>();
		for ( int i = 0; i < usage.length && i < KEY_USAGE_NAMES.length; i++ ) {
			if ( usage[ i ] ) {
				names.add( KEY_USAGE_NAMES[ i ] );
			}
		}
		return String.join( ", ", names );
	}

	/**
	 * Renders the extended key usage extension as a comma separated list.
	 *
	 * @param certificate The certificate to read.
	 *
	 * @return The extended key usages, or an empty string when the extension is absent.
	 */
	private String describeExtendedKeyUsage( X509Certificate certificate ) {
		try {
			List<String> usages = certificate.getExtendedKeyUsage();
			return usages == null ? "" : String.join( ", ", usages );
		} catch ( CertificateException e ) {
			return "";
		}
	}

	/**
	 * Renders the subject alternative names as a semicolon separated list, labelling each entry
	 * with its general name type.
	 *
	 * @param certificate The certificate to read.
	 *
	 * @return The alternative names, or an empty string when the extension is absent.
	 */
	private String describeSubjectAlternativeNames( X509Certificate certificate ) {
		try {
			var names = certificate.getSubjectAlternativeNames();
			if ( names == null ) {
				return "";
			}
			List<String> rendered = new ArrayList<>();
			for ( List<?> name : names ) {
				if ( name != null && name.size() >= 2 ) {
					rendered.add( generalNameLabel( name.get( 0 ) ) + ":" + name.get( 1 ) );
				}
			}
			return String.join( "; ", rendered );
		} catch ( CertificateException e ) {
			return "";
		}
	}

	/**
	 * Names a general name type as the certificate viewer would.
	 *
	 * @param type The numeric general name type.
	 *
	 * @return The label for the type.
	 */
	private String generalNameLabel( Object type ) {
		int value = ( type instanceof Integer integer ) ? integer : -1;
		return switch ( value ) {
			case 0 -> "otherName";
			case 1 -> "email";
			case 2 -> "DNS";
			case 4 -> "directoryName";
			case 6 -> "URI";
			case 7 -> "IP";
			case 8 -> "registeredID";
			default -> "name" + value;
		};
	}
}
