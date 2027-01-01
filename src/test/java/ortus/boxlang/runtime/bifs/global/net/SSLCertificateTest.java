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

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.config.segments.SecurityConfig;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.net.ssl.ExternalTrustStore;
import ortus.boxlang.runtime.net.ssl.CertificateUtil;
import ortus.boxlang.runtime.net.ssl.CompositeX509TrustManager;
import ortus.boxlang.runtime.net.ssl.TestCertificates;
import ortus.boxlang.runtime.net.ssl.TrustStoreManager;
import ortus.boxlang.runtime.scopes.IScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.scopes.VariablesScope;
import ortus.boxlang.runtime.types.DateTime;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Query;
import ortus.boxlang.runtime.types.exceptions.BoxIOException;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.util.FileSystemUtil;

/**
 * Exercises the certificate BIFs end to end: a real TLS server on localhost, driven through
 * {@code sslCertificateInstall()} and {@code sslCertificateList()} as BoxLang source.
 * <p>
 * The server certificate is generated with the JDK's own {@code keytool}, so the tests need no
 * certificate fixtures and no network access beyond the loopback interface.
 */
public class SSLCertificateTest {

	/**
	 * The alias of the certificate this test generates. Deliberately loud, so that if it ever shows
	 * up in a platform dialog there is no doubt it is a temporary test certificate.
	 */
	private static final String											TEST_CERT_ALIAS			= "boxlang-temporary-test-cert-do-not-trust-safe-to-delete";

	/**
	 * How long keytool is given before it is killed. Without this a process waiting on a platform
	 * prompt would hang the suite indefinitely.
	 */
	private static final int											KEYTOOL_TIMEOUT_SECONDS	= 60;

	/**
	 * The shared runtime.
	 */
	static BoxRuntime													instance;

	/**
	 * The context the BIF source is executed in.
	 */
	private IBoxContext													context;

	/**
	 * The variables scope the results are read from.
	 */
	private IScope														variables;

	/**
	 * The server keystore built once for the class, or null when keytool could not be run.
	 */
	private static Path													serverKeyStore;

	/**
	 * The temporary directory holding the generated keystore, deleted when the class finishes so a
	 * run leaves nothing behind in the system temp directory.
	 */
	private static Path													serverKeyStoreDirectory;

	/**
	 * The trust store settings captured before a test, restored afterwards because the runtime
	 * configuration is shared across the suite.
	 */
	private String														originalPath;

	/**
	 * The trust store password captured before a test.
	 */
	private String														originalPassword;

	/**
	 * The password of the store BoxLang manages, captured before a test.
	 */
	private String														originalManagedPassword;

	/**
	 * The OS layer flag captured before a test.
	 */
	private boolean														originalOsLayer;

	/**
	 * The JVM default flag captured before a test.
	 */
	private boolean														originalJvmDefault;

	/**
	 * The import list captured before a test.
	 */
	private List<String>												originalDomains;

	/**
	 * The store BoxLang manages, which is where every install and import lands and therefore the file
	 * these tests inspect. It lives in the runtime home, so each test clears it.
	 */
	private Path														managedStorePath;

	/**
	 * A TLS server listening on a loopback port, started per test and closed afterwards.
	 */
	private SSLServerSocket												tlsServer;

	/**
	 * An HTTPS server serving real HTTP responses over the test certificate, started per test and stopped
	 * afterwards. Used to prove the trust store reaches code paths that speak HTTP rather than only
	 * performing a handshake.
	 */
	private com.sun.net.httpserver.HttpsServer							httpsServer;

	/**
	 * The port the per-test HTTPS server is listening on.
	 */
	private int															httpsPort;

	/**
	 * Counts the TLS connections the per-test server accepted, so a test can prove an import did or did
	 * not touch the network.
	 */
	private final java.util.concurrent.atomic.AtomicInteger				tlsConnections			= new java.util.concurrent.atomic.AtomicInteger();

	/**
	 * The server name the client sent in the last handshake, or null when it sent none. This is how a
	 * test proves SNI was present.
	 */
	private final java.util.concurrent.atomic.AtomicReference<String>	observedServerName		= new java.util.concurrent.atomic.AtomicReference<>();

	/**
	 * The port the per-test TLS server is listening on.
	 */
	private int															tlsPort;

	/**
	 * Builds a runtime and a self-signed server certificate.
	 */
	@BeforeAll
	public static void setUpAll() {
		instance		= BoxRuntime.getInstance( true );
		serverKeyStore	= generateSelfSignedKeyStore();
	}

	/**
	 * Points BoxLang at a clean managed store and captures the settings to restore.
	 */
	@BeforeEach
	public void setUp() {
		this.context	= new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		this.variables	= this.context.getScopeNearby( VariablesScope.name );

		SecurityConfig security = instance.getConfiguration().security;
		this.originalPath				= security.externalStorePath;
		this.originalPassword			= security.externalStorePassword;
		this.originalManagedPassword	= security.storePassword;
		this.originalOsLayer			= security.includeOSStore;
		this.originalJvmDefault			= security.setJVMDefaultSSLContext;
		this.originalDomains			= security.importCertsFromHosts;
	}

	/**
	 * Restores the security settings, removes the managed store, and stops the TLS server.
	 */
	@AfterEach
	public void tearDown() throws Exception {
		if ( this.tlsServer != null ) {
			this.tlsServer.close();
			this.tlsServer = null;
		}

		if ( this.httpsServer != null ) {
			this.httpsServer.stop( 0 );
			this.httpsServer = null;
		}

		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath			= this.originalPath;
		security.externalStorePassword		= this.originalPassword;
		security.storePassword				= this.originalManagedPassword;
		security.includeOSStore				= this.originalOsLayer;
		security.setJVMDefaultSSLContext	= this.originalJvmDefault;
		security.importCertsFromHosts		= this.originalDomains;

		deleteManagedStore();
		instance.getHttpService().getTrustStoreManager().invalidate();
	}

	/**
	 * Verifies the documented column set, including the provenance columns, and that with no BoxLang store
	 * configured the listing reports only the JVM default store rather than failing.
	 */
	@Test
	@DisplayName( "sslCertificateList with no BoxLang store lists only the JVM default, with every column" )
	public void testListEmptyStore( @TempDir Path tempDir ) {
		pointAtManagedStore();

		instance.executeSource( "result = sslCertificateList();", this.context );

		Object raw = this.variables.get( Key.of( "result" ) );
		assertThat( raw ).isInstanceOf( Query.class );

		Query query = ( Query ) raw;
		assertThat( query.getColumnList() ).isEqualTo(
		    "alias,type,path,subject,issuer,serialNumber,notBefore,notAfter,sigAlgName,version,isCA,"
		        + "keyUsage,extendedKeyUsage,subjectAltNames,publicKeyAlgorithm,fingerprintSHA256,fingerprintSHA1,certificate"
		);
		// No external, managed or OS rows; the JVM default is always the last store in the chain.
		assertThat( rowsOfType( query, "external" ) ).isEmpty();
		assertThat( rowsOfType( query, "managed" ) ).isEmpty();
		assertThat( rowsOfType( query, "os" ) ).isEmpty();
		assertThat( query.size() ).isGreaterThan( 0 );
		assertThat( query.getCell( Key.type, 0 ).toString() ).isEqualTo( "jvm" );
	}

	/**
	 * Verifies that a plain {@code http()} call to a public HTTPS site still works with the default
	 * configuration. The composite trust manager layers BoxLang's stores on top of the JVM default and the
	 * OS store; this guards against a regression that layers them in a way that loses trust in publicly
	 * trusted chains.
	 * <p>
	 * No internet connection is ignored (skipped), since the site is public. A trust failure is never
	 * ignored: it means a publicly trusted chain was refused with the default configuration.
	 */
	@Test
	@DisplayName( "A plain http() call to a public HTTPS site works with the default config" )
	public void testPublicHttpsSiteWithDefaultConfig() {
		SecurityConfig		security	= instance.getConfiguration().security;
		TrustStoreManager	manager		= instance.getHttpService().getTrustStoreManager();

		// The documented defaults: no supplied store, the managed store, the JVM default and the OS store
		// all in play, and an empty managed store.
		security.externalStorePath			= null;
		security.externalStorePassword		= "changeit";
		security.storePassword				= "changeit";
		security.includeOSStore				= true;
		security.setJVMDefaultSSLContext	= true;
		security.importCertsFromHosts		= new ArrayList<>();
		this.managedStorePath				= manager.getManagedStorePath();
		deleteManagedStore();
		instance.getHttpService().clearAllClients();
		manager.invalidate();

		try {
			// HTTP/1.1 and HEAD are deliberate: the JDK's HTTP client has a latent internal AssertionError on
			// some response bodies when assertions are enabled (as tests run), unrelated to TLS trust. A
			// HEAD request still performs the TLS handshake the test is about, without a body to trip it.
			instance.executeSource(
			    "result = http( url = \"https://www.google.com/\", httpVersion = \"HTTP/1.1\" ).head().timeout( 15 ).send();",
			    this.context
			);
		} catch ( Exception e ) {
			String detail = messageChain( e );
			// A connectivity failure is ignored. Anything else, in particular a trust failure, is not.
			if ( !isTrustFailure( detail ) && isConnectivityFailure( detail ) ) {
				Assumptions.assumeTrue( false, "No internet connection, so the public HTTPS site could not be reached: " + detail );
			}
			throw new AssertionError( "The default configuration failed on a public HTTPS request: " + detail, e );
		}

		Object raw = this.variables.get( Key.of( "result" ) );
		assertThat( raw ).isInstanceOf( IStruct.class );

		IStruct	result		= ( IStruct ) raw;
		int		statusCode	= result.get( Key.statusCode ) instanceof Number number ? number.intValue() : 0;
		String	detail		= result.getAsString( Key.errorDetail );

		if ( statusCode == 200 ) {
			// A HEAD request has no body; a 200 is the proof that the TLS trust check passed.
			return;
		}

		// A trust failure is exactly what this test exists to catch, so it is never skipped.
		if ( isTrustFailure( detail ) ) {
			throw new AssertionError(
			    "The default configuration refused a publicly trusted certificate: HTTP " + statusCode + " " + detail );
		}

		// The only excuse for not getting a response is the network. Anything else is a failure to surface.
		if ( isConnectivityFailure( detail ) ) {
			Assumptions.assumeTrue( false, "No internet connection, so the public HTTPS site could not be reached: HTTP " + statusCode + " " + detail );
		}
		throw new AssertionError(
		    "Unexpected failure calling a public HTTPS site with the default configuration: HTTP " + statusCode + " " + detail );
	}

	/**
	 * Verifies that a certificate the composite trust manager accepts is still rejected when the server
	 * presents it for a different hostname. A trust manager only judges the chain; hostname checking is
	 * the SSL engine's job, switched on by HTTPS endpoint identification. So this drives a real handshake
	 * with the production context, against a certificate trusted by the managed store but issued for
	 * another host.
	 */
	@Test
	@DisplayName( "A trusted certificate presented for the wrong hostname is rejected" )
	public void testTrustedCertificateForWrongHostnameIsRejected() throws Exception {
		requireServerCertificate();
		pointAtManagedStore();

		// A self-signed certificate whose subject names a different host, together with the private key so
		// a TLS server can present it.
		KeyStore		wrongHostKeyStore		= TestCertificates.selfSignedKeyStore( "not-the-requested-host.invalid" );
		X509Certificate	wrongHostCertificate	= ( X509Certificate ) wrongHostKeyStore.getCertificate( wrongHostKeyStore.aliases().nextElement() );
		startTlsServer( wrongHostKeyStore );

		// Install it as usual, so the managed store trusts this certificate.
		instance.executeSource( "sslCertificateInstall( \"localhost\", " + this.tlsPort + " );", this.context );

		TrustStoreManager			trustStoreManager	= instance.getHttpService().getTrustStoreManager();
		CompositeX509TrustManager	trustManager		= trustStoreManager.getTrustManager();

		// The composite trusts the certificate itself: checking the chain directly succeeds, so the hostname
		// is the only thing left that can reject the handshake.
		assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).hasSize( 1 );
		assertDoesNotThrow( () -> trustManager.checkServerTrusted( new X509Certificate[] { wrongHostCertificate }, "RSA" ) );

		// A real handshake as "localhost" against a certificate issued for another host. Endpoint
		// identification is what enables hostname verification, as an HTTPS client does.
		SSLContext clientContext = trustStoreManager.createSSLContext( null );

		// Without hostname verification the handshake succeeds, which confirms the chain is trusted and
		// the server is presenting the certificate; the rejection below can only be the hostname.
		try ( SSLSocket socket = ( SSLSocket ) clientContext.getSocketFactory().createSocket( "localhost", this.tlsPort ) ) {
			socket.startHandshake();
			assertThat( socket.getSession().getPeerCertificates() ).hasLength( 1 );
		}

		try ( SSLSocket socket = ( SSLSocket ) clientContext.getSocketFactory().createSocket( "localhost", this.tlsPort ) ) {
			SSLParameters parameters = socket.getSSLParameters();
			parameters.setEndpointIdentificationAlgorithm( "HTTPS" );
			socket.setSSLParameters( parameters );

			SSLHandshakeException	thrown							= assertThrows( SSLHandshakeException.class, socket::startHandshake );
			// The refusal is a certificate validation failure; the chain itself was trusted, so this can
			// only be the hostname check.
			boolean					certificateValidationFailure	= false;
			for ( Throwable cause = thrown; cause != null; cause = cause.getCause() ) {
				if ( cause instanceof java.security.cert.CertificateException ) {
					certificateValidationFailure = true;
				}
			}
			assertThat( certificateValidationFailure ).isTrue();
		}
	}

	/**
	 * Verifies the whole install flow against a real TLS endpoint: the chain is read over a
	 * handshake, written to the store, and the listing BIF then reports it with a populated
	 * fingerprint.
	 */
	@Test
	@DisplayName( "sslCertificateInstall stores the chain a host presents" )
	public void testInstallFromHost( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		instance.executeSource( "sslCertificateInstall( \"localhost\", " + this.tlsPort + " );", this.context );

		List<ExternalTrustStore.Entry> stored = ExternalTrustStore.list( this.managedStorePath, "changeit" );
		assertThat( stored ).hasSize( 1 );
		assertThat( stored.get( 0 ).certificate().getSubjectX500Principal().getName() ).contains( "CN=localhost" );

		// The listing BIF describes what was just installed, alongside every other store in the chain. The
		// managed store's row carries its type and path.
		instance.executeSource( "result = sslCertificateList();", this.context );
		Query			query		= ( Query ) this.variables.get( Key.of( "result" ) );
		List<Integer>	managedRows	= rowsOfType( query, "managed" );
		assertThat( managedRows ).hasSize( 1 );
		// getCell uses a 0-based row index.
		int row = managedRows.get( 0 );
		assertThat( query.getCell( Key.type, row ).toString() ).isEqualTo( "managed" );
		assertThat( query.getCell( Key.path, row ).toString() ).isEqualTo( this.managedStorePath.toString() );
		assertThat( query.getCell( Key.subject, row ).toString() ).contains( "CN=localhost" );
		assertThat( query.getCell( Key.fingerprintSHA256, row ).toString() ).matches( "(?:[0-9A-F]{2} )+[0-9A-F]{2}" );
		assertThat( query.getCell( Key.fingerprintSHA1, row ).toString() ).isNotEmpty();
		assertThat( query.getCell( Key.certificate, row ) ).isInstanceOf( X509Certificate.class );
		assertThat( query.getCell( Key.alias, row ).toString() ).hasLength( 64 );
	}

	/**
	 * Verifies that every column of the listing carries a real value, not just the few the other tests
	 * look at. A column wired to the wrong field, or left empty, shows up here.
	 */
	@Test
	@DisplayName( "Every listing column is populated from the certificate" )
	public void testAllListingColumnsPopulated( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		instance.executeSource( "result = sslCertificateList( \"localhost\", " + this.tlsPort + " );", this.context );

		Query query = ( Query ) this.variables.get( Key.of( "result" ) );
		assertThat( query.size() ).isEqualTo( 1 );
		X509Certificate certificate = ( X509Certificate ) query.getCell( Key.certificate, 0 );

		assertThat( query.getCell( Key.subject, 0 ) ).isEqualTo( certificate.getSubjectX500Principal().getName() );
		// A host listing is not reading a store, so there is no store type or path to report.
		assertThat( query.getCell( Key.type, 0 ).toString() ).isEmpty();
		assertThat( query.getCell( Key.path, 0 ).toString() ).isEmpty();
		assertThat( query.getCell( Key.issuer, 0 ) ).isEqualTo( certificate.getIssuerX500Principal().getName() );
		assertThat( query.getCell( Key.sigAlgName, 0 ) ).isEqualTo( certificate.getSigAlgName() );
		assertThat( query.getCell( Key.version, 0 ) ).isEqualTo( certificate.getVersion() );
		assertThat( query.getCell( Key.isCA, 0 ) ).isEqualTo( certificate.getBasicConstraints() >= 0 );
		assertThat( query.getCell( Key.publicKeyAlgorithm, 0 ) ).isEqualTo( certificate.getPublicKey().getAlgorithm() );

		// Serial number: space separated uppercase hex, matching the Windows certificate dialog.
		assertThat( query.getCell( Key.serialNumber, 0 ).toString() ).matches( "[0-9A-F]{2}( [0-9A-F]{2})*" );
		assertThat( query.getCell( Key.serialNumber, 0 ).toString() )
		    .isEqualTo( CertificateUtil.serialNumber( certificate ) );

		// Fingerprints are the real digests, not placeholders.
		assertThat( query.getCell( Key.fingerprintSHA256, 0 ).toString() ).isEqualTo( CertificateUtil.fingerprintSha256( certificate ) );
		assertThat( query.getCell( Key.fingerprintSHA1, 0 ).toString() ).isEqualTo( CertificateUtil.fingerprintSha1( certificate ) );

		// The date columns are dates, not strings.
		assertThat( query.getCell( Key.notBefore, 0 ) ).isInstanceOf( DateTime.class );
		assertThat( query.getCell( Key.notAfter, 0 ) ).isInstanceOf( DateTime.class );

		// Key usage names come from the certificate's own bit set.
		String		expectedKeyUsage	= "";
		boolean[]	usage				= certificate.getKeyUsage();
		if ( usage != null ) {
			java.util.List<String>	names	= new java.util.ArrayList<>();
			String[]				all		= { "digitalSignature", "nonRepudiation", "keyEncipherment", "dataEncipherment", "keyAgreement", "keyCertSign",
			    "cRLSign", "encipherOnly", "decipherOnly" };
			for ( int i = 0; i < usage.length && i < all.length; i++ ) {
				if ( usage[ i ] ) {
					names.add( all[ i ] );
				}
			}
			expectedKeyUsage = String.join( ", ", names );
		}
		assertThat( query.getCell( Key.keyUsage, 0 ).toString() ).isEqualTo( expectedKeyUsage );

		// The remaining three are strings; what matters is that they are present rather than null.
		assertThat( query.getCell( Key.extendedKeyUsage, 0 ) ).isNotNull();
		assertThat( query.getCell( Key.subjectAltNames, 0 ) ).isNotNull();
	}

	/**
	 * Verifies that the install BIF returns a query describing what it stored, with the same columns as
	 * the listing BIF. Lucee returns nothing here; this is a deliberate improvement.
	 */
	@Test
	@DisplayName( "sslCertificateInstall returns the stored certificates as a query" )
	public void testInstallReturnsQuery( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		instance.executeSource( "result = sslCertificateInstall( \"localhost\", " + this.tlsPort + " );", this.context );

		Object raw = this.variables.get( Key.of( "result" ) );
		assertThat( raw ).isInstanceOf( Query.class );

		Query query = ( Query ) raw;
		assertThat( query.size() ).isEqualTo( 1 );
		// Same columns as the listing BIF.
		assertThat( query.getColumnList() ).isEqualTo(
		    "alias,type,path,subject,issuer,serialNumber,notBefore,notAfter,sigAlgName,version,isCA,"
		        + "keyUsage,extendedKeyUsage,subjectAltNames,publicKeyAlgorithm,fingerprintSHA256,fingerprintSHA1,certificate"
		);
		assertThat( query.getCell( Key.type, 0 ).toString() ).isEqualTo( "managed" );
		assertThat( query.getCell( Key.path, 0 ).toString() ).isEqualTo( this.managedStorePath.toString() );
		assertThat( query.getCell( Key.subject, 0 ).toString() ).contains( "CN=localhost" );
		assertThat( query.getCell( Key.certificate, 0 ) ).isInstanceOf( X509Certificate.class );
		assertThat( query.getCell( Key.alias, 0 ).toString() ).hasLength( 64 );
	}

	/**
	 * Verifies that sslCertificateRemove removes a certificate from the managed store by its alias,
	 * returns true, and withdraws trust from the live trust manager at once. A second removal of the same
	 * certificate reports false, since nothing matches any more.
	 */
	@Test
	@DisplayName( "sslCertificateRemove removes an installed certificate and withdraws its trust" )
	public void testRemoveInstalledCertificate() throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		instance.executeSource( "installed = sslCertificateInstall( \"localhost\", " + this.tlsPort + " );", this.context );
		Query	installed	= ( Query ) this.variables.get( Key.of( "installed" ) );
		String	alias		= installed.getCell( Key.alias, 0 ).toString();
		var		live		= instance.getHttpService().getTrustStoreManager().getTrustManager();
		assertThat( holdsTestCertificate( live.getAcceptedIssuers() ) ).isTrue();

		// Cache an HTTP client, so the removal has one to drop.
		instance.getHttpService().getOrBuildClient( "HTTP/1.1", true, 30, null, null, null, null, null, null );
		assertThat( instance.getHttpService().getClientCount() ).isGreaterThan( 0 );

		instance.executeSource( "removed = sslCertificateRemove( \"" + alias + "\" );", this.context );
		assertThat( this.variables.getAsBoolean( Key.of( "removed" ) ) ).isTrue();
		assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).isEmpty();
		// The live trust manager was refreshed, so the certificate is no longer trusted.
		assertThat( holdsTestCertificate( live.getAcceptedIssuers() ) ).isFalse();
		// The cached HTTP clients were cleared, so nothing can keep using the old trust.
		assertThat( instance.getHttpService().getClientCount() ).isEqualTo( 0 );

		// Nothing matches a second time, so nothing is removed.
		instance.executeSource( "removedAgain = sslCertificateRemove( \"" + alias + "\" );", this.context );
		assertThat( this.variables.getAsBoolean( Key.of( "removedAgain" ) ) ).isFalse();
	}

	/**
	 * Verifies that the remove BIF accepts the fingerprints as sslCertificateList reports them — SHA-256
	 * spaced and uppercase, and SHA-1 — so a caller does not have to know the internal alias.
	 */
	@Test
	@DisplayName( "sslCertificateRemove accepts a SHA-256 or SHA-1 fingerprint as reported by the listing" )
	public void testRemoveByFingerprint() throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		instance.executeSource( "sslCertificateInstall( \"localhost\", " + this.tlsPort + " );", this.context );
		instance.executeSource( "listed = sslCertificateList();", this.context );
		Query	listed		= ( Query ) this.variables.get( Key.of( "listed" ) );
		// The listing also includes the JVM default, so pick the managed store's row by its type.
		int		managedRow	= rowsOfType( listed, "managed" ).get( 0 );
		String	sha256		= listed.getCell( Key.fingerprintSHA256, managedRow ).toString();
		String	sha1		= listed.getCell( Key.fingerprintSHA1, managedRow ).toString();

		// SHA-256 with the spaces and case the listing displays.
		instance.executeSource( "removed = sslCertificateRemove( \"" + sha256 + "\" );", this.context );
		assertThat( this.variables.getAsBoolean( Key.of( "removed" ) ) ).isTrue();
		assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).isEmpty();

		// Reinstall and remove by the SHA-1 fingerprint instead, in lower case.
		instance.executeSource( "sslCertificateInstall( \"localhost\", " + this.tlsPort + " );", this.context );
		instance.executeSource( "removedBySha1 = sslCertificateRemove( \"" + sha1.toLowerCase() + "\" );", this.context );
		assertThat( this.variables.getAsBoolean( Key.of( "removedBySha1" ) ) ).isTrue();
		assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).isEmpty();
	}

	/**
	 * Verifies that the remove BIF takes the same path and password override as the install BIF: a
	 * certificate installed into a file of the caller's own is removed from that file, and the managed
	 * store is untouched.
	 */
	@Test
	@DisplayName( "sslCertificateRemove accepts a path and password override" )
	public void testRemoveFromOtherStore( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		Path other = tempDir.resolve( "other.p12" );
		instance.executeSource(
		    "sslCertificateInstall( \"localhost\", " + this.tlsPort + ", \"" + slash( other ) + "\", \"custompass\" );",
		    this.context );

		// The alias is the fingerprint, so it is known without listing the other store.
		X509Certificate	certificate	= ExternalTrustStore.list( other, "custompass" ).get( 0 ).certificate();
		String			alias		= CertificateUtil.alias( certificate );

		instance.executeSource(
		    "removed = sslCertificateRemove( \"" + alias + "\", \"" + slash( other ) + "\", \"custompass\" );",
		    this.context );

		assertThat( this.variables.getAsBoolean( Key.of( "removed" ) ) ).isTrue();
		assertThat( ExternalTrustStore.list( other, "custompass" ) ).isEmpty();
		// The managed store was not the target and is untouched.
		assertThat( Files.notExists( this.managedStorePath ) ).isTrue();
	}

	/**
	 * Verifies that the store the operator supplied stays read-only for removal as well: naming it is
	 * refused and its contents are untouched.
	 */
	@Test
	@DisplayName( "Removing from the supplied store is refused" )
	public void testRemoveFromSuppliedStoreRefused( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		Path			supplied	= tempDir.resolve( "supplied.p12" );
		X509Certificate	original	= jvmDefaultCertificate();
		ExternalTrustStore.add( supplied, "changeit", java.util.Map.of( CertificateUtil.alias( original ), original ) );

		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath		= supplied.toString();
		security.externalStorePassword	= "changeit";
		instance.getHttpService().getTrustStoreManager().invalidate();

		BoxRuntimeException thrown = assertThrows(
		    BoxRuntimeException.class,
		    () -> instance.executeSource(
		        "sslCertificateRemove( \"" + CertificateUtil.alias( original ) + "\", \"" + slash( supplied ) + "\", \"changeit\" );",
		        this.context )
		);
		assertThat( thrown.getMessage() ).contains( "read-only" );
		assertThat( ExternalTrustStore.list( supplied, "changeit" ) ).hasSize( 1 );
	}

	/**
	 * Verifies that the listing BIF can read a chain straight off a host without installing it.
	 */
	@Test
	@DisplayName( "sslCertificateList with a host reports the presented chain" )
	public void testListFromHost( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		instance.executeSource( "result = sslCertificateList( \"localhost\", " + this.tlsPort + " );", this.context );

		Query query = ( Query ) this.variables.get( Key.of( "result" ) );
		assertThat( query.size() ).isEqualTo( 1 );
		assertThat( query.getCell( Key.of( "issuer" ), 0 ).toString() ).contains( "CN=localhost" );
		// Rows describing a live chain carry no store alias.
		assertThat( query.getCell( Key.of( "alias" ), 0 ).toString() ).isEmpty();

		// The host argument takes the same forms the configuration accepts.
		instance.executeSource(
		    "fromUrl = sslCertificateList( \"https://localhost:" + this.tlsPort + "/some/path\" );",
		    this.context );
		assertThat( ( ( Query ) this.variables.get( Key.of( "fromUrl" ) ) ).size() ).isEqualTo( 1 );

		// Reading a chain must not have installed anything.
		assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).isEmpty();
	}

	/**
	 * Verifies that the host argument accepts the same forms as the configuration, so a URL can be
	 * pasted straight into the install BIF.
	 */
	@Test
	@DisplayName( "sslCertificateInstall accepts a pasted URL" )
	public void testInstallFromUrl( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		instance.executeSource(
		    "sslCertificateInstall( \"https://localhost:" + this.tlsPort + "/some/path\" );",
		    this.context );

		List<ExternalTrustStore.Entry> stored = ExternalTrustStore.list( this.managedStorePath, "changeit" );
		assertThat( stored ).hasSize( 1 );
		assertThat( stored.get( 0 ).certificate().getSubjectX500Principal().getName() ).contains( "CN=localhost" );
	}

	/**
	 * Verifies that an install reaches a trust manager that was already built, which is what makes
	 * the change take effect without a restart.
	 */
	@Test
	@DisplayName( "An install is visible to an already-built trust manager" )
	public void testInstallReachesLiveTrustManager( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		// Build the trust manager first, then install into it.
		var trustManager = instance.getHttpService().getTrustStoreManager().getTrustManager();
		assertThat( holdsTestCertificate( trustManager.getAcceptedIssuers() ) ).isFalse();

		instance.executeSource( "sslCertificateInstall( \"localhost\", " + this.tlsPort + " );", this.context );

		// The composite swapped in a rebuilt managed store, so the live manager now carries it.
		assertThat( holdsTestCertificate( trustManager.getAcceptedIssuers() ) ).isTrue();
	}

	/**
	 * Verifies that an install clears the cached HTTP clients, so a client cached before the install
	 * cannot keep using the old trust: the very next HTTP call builds a fresh client and succeeds at
	 * once, with no retry and no manual cache clear.
	 */
	@Test
	@DisplayName( "An install clears cached HTTP clients so the next request succeeds at once" )
	public void testInstallClearsCachedClients() throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startHttpsServer( "text/plain", "hello" );

		String url = "https://localhost:" + this.httpsPort + "/values.txt";

		// Cache a client by making a request that fails the handshake: nothing trusts this certificate yet.
		instance.executeSource( "http( url = \"" + url + "\", httpVersion = \"HTTP/1.1\" ).get().timeout( 5 ).send();", this.context );
		assertThat( instance.getHttpService().getClientCount() ).isGreaterThan( 0 );

		instance.executeSource( "sslCertificateInstall( \"localhost\", " + this.httpsPort + " );", this.context );

		// The cached clients are gone, and the very next call builds a fresh one with the new trust.
		assertThat( instance.getHttpService().getClientCount() ).isEqualTo( 0 );
		instance.executeSource( "result = http( url = \"" + url + "\", httpVersion = \"HTTP/1.1\" ).get().timeout( 5 ).send();", this.context );

		IStruct result = ( IStruct ) this.variables.get( Key.of( "result" ) );
		assertThat( result.get( Key.statusCode ) instanceof Number code ? code.intValue() : 0 ).isEqualTo( 200 );
		assertThat( result.getAsString( Key.fileContent ) ).isEqualTo( "hello" );

		instance.getHttpService().clearAllClients();
	}

	/**
	 * Verifies that the per-call path and password override writes to the given store and leaves the
	 * managed store alone.
	 */
	@Test
	@DisplayName( "A path override redirects the install away from the managed store" )
	public void testInstallToOverridePath( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		Path override = tempDir.resolve( "override.p12" );
		instance.executeSource(
		    "sslCertificateInstall( \"localhost\", " + this.tlsPort + ", \"" + slash( override ) + "\", \"changeit\" );",
		    this.context );

		assertThat( ExternalTrustStore.list( override, "changeit" ) ).hasSize( 1 );
		assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).isEmpty();
	}

	/**
	 * Verifies that naming the managed store explicitly is the same as omitting the path, so the install
	 * still reaches the live trust manager. The alternative would be a write that is trusted only after a
	 * restart, which is the trap this guards against.
	 */
	@Test
	@DisplayName( "Naming the managed store as the path still applies without a restart" )
	public void testExplicitManagedPathRefreshesLiveTrustManager() throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		CompositeX509TrustManager before = instance.getHttpService().getTrustStoreManager().getTrustManager();
		assertThat( holdsTestCertificate( before.getAcceptedIssuers() ) ).isFalse();

		instance.executeSource(
		    "sslCertificateInstall( \"localhost\", " + this.tlsPort + ", \"" + slash( this.managedStorePath ) + "\" );",
		    this.context );

		assertThat( holdsTestCertificate( before.getAcceptedIssuers() ) ).isTrue();
	}

	/**
	 * Verifies that an install writes to the store BoxLang manages and never to the file the operator
	 * supplied. The supplied store is read-only as far as BoxLang is concerned, so an install cannot
	 * change a file the operator owns.
	 */
	@Test
	@DisplayName( "An install leaves a supplied store untouched" )
	public void testInstallLeavesSuppliedStoreUntouched( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		// A supplied store the operator owns, holding one unrelated certificate of its own.
		Path			supplied	= tempDir.resolve( "supplied.p12" );
		X509Certificate	original	= jvmDefaultCertificate();
		ExternalTrustStore.add( supplied, "changeit", java.util.Map.of( CertificateUtil.alias( original ), original ) );

		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath		= supplied.toString();
		security.externalStorePassword	= "changeit";
		instance.getHttpService().getTrustStoreManager().invalidate();

		instance.executeSource( "sslCertificateInstall( \"localhost\", " + this.tlsPort + " );", this.context );

		// The install landed in the managed store...
		assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).hasSize( 1 );
		// ...and the supplied store still holds exactly what the operator put there.
		List<ExternalTrustStore.Entry> suppliedEntries = ExternalTrustStore.list( supplied, "changeit" );
		assertThat( suppliedEntries ).hasSize( 1 );
		assertThat( suppliedEntries.get( 0 ).certificate() ).isEqualTo( original );
	}

	/**
	 * Verifies that an automatic import writes to the store BoxLang manages and never to the file the
	 * operator supplied, which is the same rule an explicit install follows.
	 */
	@Test
	@DisplayName( "An automatic import leaves a supplied store untouched" )
	public void testImportLeavesSuppliedStoreUntouched( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		Path			supplied	= tempDir.resolve( "supplied.p12" );
		X509Certificate	original	= jvmDefaultCertificate();
		ExternalTrustStore.add( supplied, "changeit", java.util.Map.of( CertificateUtil.alias( original ), original ) );

		Path marker = importRecordPath();
		Files.deleteIfExists( marker );

		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath		= supplied.toString();
		security.externalStorePassword	= "changeit";
		security.importCertsFromHosts	= List.of( "localhost:" + this.tlsPort );

		try {
			instance.getHttpService().getTrustStoreManager().invalidate();
			instance.getHttpService().getTrustStoreManager().getTrustManager();

			// The import landed in the managed store...
			assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).hasSize( 1 );
			// ...and the supplied store is exactly as the operator left it.
			List<ExternalTrustStore.Entry> suppliedEntries = ExternalTrustStore.list( supplied, "changeit" );
			assertThat( suppliedEntries ).hasSize( 1 );
			assertThat( suppliedEntries.get( 0 ).certificate() ).isEqualTo( original );
		} finally {
			Files.deleteIfExists( marker );
		}
	}

	/**
	 * Verifies that the trust store covers the WSDL document fetch. That fetch used a raw connection once,
	 * which consults only the JVM-wide default, so an installed certificate was ignored for it: SOAP
	 * against an internal host failed while every other outbound call worked.
	 */
	@Test
	@DisplayName( "An installed certificate is trusted by the WSDL fetch" )
	public void testInstallCoversWsdlFetch() throws Exception {
		requireServerCertificate();
		pointAtManagedStore();

		String wsdl = Files.readString( Path.of( "src/test/resources/wsdl/calculator.wsdl" ) );
		startHttpsServer( "text/xml", wsdl );

		String url = "https://localhost:" + this.httpsPort + "/calculator.wsdl";

		// setJVMDefaultSSLContext is off in these tests, so only the trust store can make this work. Before
		// the install the WSDL cannot be read at all.
		assertThrows( BoxRuntimeException.class, () -> instance.executeSource( "soap( \"" + url + "\" );", this.context ) );

		instance.executeSource( "sslCertificateInstall( \"localhost\", " + this.httpsPort + " );", this.context );

		// The failed attempt must not be cached, or the assertion below could pass without a second fetch.
		instance.getHttpService().clearAllSoapClients();
		instance.executeSource( "client = soap( \"" + url + "\" );", this.context );

		assertThat( this.variables.get( Key.of( "client" ) ) ).isNotNull();
	}

	/**
	 * Verifies that the trust store covers the remote content type request, which likewise used a raw
	 * connection once and so ignored an installed certificate.
	 */
	@Test
	@DisplayName( "An installed certificate is trusted by the remote content type request" )
	public void testInstallCoversRemoteContentType() throws Exception {
		requireServerCertificate();
		pointAtManagedStore();

		startHttpsServer( "text/plain", "hello" );

		String url = "https://localhost:" + this.httpsPort + "/values.txt";

		// The fetch fails on the handshake before the install, because only the trust store can accept this
		// certificate with setJVMDefaultSSLContext off.
		assertThrows( BoxIOException.class, () -> FileSystemUtil.getRemoteFileContentType( url ) );

		instance.executeSource( "sslCertificateInstall( \"localhost\", " + this.httpsPort + " );", this.context );

		assertThat( FileSystemUtil.getRemoteFileContentType( url ) ).isEqualTo( "text/plain" );
	}

	/**
	 * Verifies that an HTTPS call made with no trusted store produces, at TRACE on the HTTP logger, one
	 * plain-language report saying why the certificate the server presented is not trusted.
	 */
	@Test
	@DisplayName( "A TRACE log explains why a certificate is not trusted" )
	public void testTraceLogsTrustReport() throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startHttpsServer( "text/plain", "hello" );

		Logger						httpLogback	= instance.getLoggingService().getLoggerContext().getLogger( instance.getHttpService().getLogger().getName() );
		Level						original	= httpLogback.getLevel();
		ListAppender<ILoggingEvent>	appender	= new ListAppender<>();
		appender.setContext( instance.getLoggingService().getLoggerContext() );
		appender.start();
		instance.getLoggingService().HTTP_LOGGER.addAppender( appender );
		httpLogback.setLevel( Level.TRACE );

		try {
			String url = "https://localhost:" + this.httpsPort + "/values.txt";
			instance.executeSource( "http( \"" + url + "\" ).get().timeout( 5 ).send();", this.context );

			List<String>	messages	= appender.list.stream().map( ILoggingEvent::getFormattedMessage ).toList();

			// The trust manager reports what the server presented and why it was refused, in one event.
			String			report		= messages.stream()
			    .filter( message -> message.startsWith( "SSL: checking the certificate the server presented" ) )
			    .findFirst()
			    .orElseThrow( () -> new AssertionError( "No SSL TRACE report was logged" ) );

			assertThat( report ).contains( "Server's own certificate" );
			// The generated certificate is self-signed and is not a CA, so the report says so on the
			// certificate's own line rather than calling it a root.
			assertThat( report ).contains( "Valid for      : localhost (self-signed, not a CA)" );
			assertThat( report ).doesNotContain( "Root Certificate" );
			assertThat( report ).containsMatch( "    Fingerprint    : [0-9a-f]{64}\\n" );
			// The certificate's only other name is its own common name, so it is listed once on the
			// combined "Valid for" line and there is no separate "Also valid for" row.
			assertThat( report ).doesNotContain( "Also valid for" );
			// The managed store has no file yet, so Java's own store is the only one listed.
			assertThat( report ).contains( "Not trusted by Java's own trust store [" );
			assertThat( report ).doesNotContain( "BoxLang's managed store" );
			assertThat( report ).contains( "Result: NOT TRUSTED" );
			assertThat( report ).contains( "Java's message: " );
		} finally {
			instance.getLoggingService().HTTP_LOGGER.detachAppender( appender );
			appender.stop();
			httpLogback.setLevel( original );
		}
	}

	/**
	 * Verifies that the managed store is created on demand: it does not exist while nothing has been
	 * added, so a runtime that never installs anything never has a store file, and therefore never has
	 * one taking part in the lookup chain.
	 */
	@Test
	@DisplayName( "The managed store does not exist until something is written to it" )
	public void testManagedStoreIsCreatedOnDemand() throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		// Building the trust manager and listing both read the managed store without creating it.
		instance.getHttpService().getTrustStoreManager().getTrustManager();
		instance.executeSource( "result = sslCertificateList();", this.context );

		assertThat( Files.notExists( this.managedStorePath ) ).isTrue();

		instance.executeSource( "sslCertificateInstall( \"localhost\", " + this.tlsPort + " );", this.context );

		assertThat( Files.exists( this.managedStorePath ) ).isTrue();
	}

	/**
	 * Verifies that a write creates the directories the store path needs, since a store can be pointed
	 * at a directory that does not exist yet. The managed store relies on the same behaviour for the
	 * security directory under the runtime home.
	 */
	@Test
	@DisplayName( "A write creates the directories the store path needs" )
	public void testWriteCreatesMissingDirectories( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		// Neither directory exists yet.
		Path nested = tempDir.resolve( "nested" ).resolve( "deeper" ).resolve( "store.p12" );
		assertThat( Files.notExists( nested.getParent() ) ).isTrue();

		instance.executeSource(
		    "sslCertificateInstall( \"localhost\", " + this.tlsPort + ", \"" + slash( nested ) + "\", \"changeit\" );",
		    this.context );

		assertThat( Files.exists( nested ) ).isTrue();
		assertThat( ExternalTrustStore.list( nested, "changeit" ) ).hasSize( 1 );
	}

	/**
	 * Verifies that an unreachable host fails with a message naming the endpoint, rather than
	 * silently doing nothing.
	 */
	@Test
	@DisplayName( "An unreachable host is reported" )
	public void testInstallUnreachableHost( @TempDir Path tempDir ) {
		pointAtManagedStore();

		// Port 1 on the loopback interface has nothing listening.
		BoxRuntimeException thrown = assertThrows(
		    BoxRuntimeException.class,
		    () -> instance.executeSource( "sslCertificateInstall( \"127.0.0.1\", 1 );", this.context ) );

		assertThat( thrown.getMessage() ).contains( "127.0.0.1:1" );
	}

	/**
	 * Verifies that the installed certificate is usable as a trust anchor in the ordinary way, not
	 * merely present in the file.
	 */
	@Test
	@DisplayName( "An installed certificate validates its own chain" )
	public void testInstalledCertificateValidates( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		instance.executeSource( "sslCertificateInstall( \"localhost\", " + this.tlsPort + " );", this.context );

		List<ExternalTrustStore.Entry>	entries	= ExternalTrustStore.list( this.managedStorePath, "changeit" );
		X509Certificate[]				chain	= new X509Certificate[ entries.size() ];
		for ( int i = 0; i < entries.size(); i++ ) {
			chain[ i ] = entries.get( i ).certificate();
		}

		javax.net.ssl.X509TrustManager manager = instance.getHttpService().getTrustStoreManager().getTrustManager();

		// The composite accepts the chain because the managed store now holds it.
		manager.checkServerTrusted( chain, "RSA" );
	}

	/**
	 * Deletes the generated certificate and the directory it was written to, so nothing from this class
	 * is left lying around after a run.
	 */
	@AfterAll
	public static void tearDownAll() {
		if ( serverKeyStoreDirectory == null ) {
			return;
		}
		try ( Stream<Path> entries = Files.walk( serverKeyStoreDirectory ) ) {
			// Reverse order, so directories are removed after the files they contain.
			for ( Path entry : entries.sorted( Comparator.reverseOrder() ).toList() ) {
				Files.deleteIfExists( entry );
			}
		} catch ( IOException e ) {
			// Cleanup is best effort. A leftover temp file must not fail the suite, but it is worth
			// knowing about, so it is reported rather than swallowed.
			System.err.println(
			    "Could not remove the temporary test certificate directory [" + serverKeyStoreDirectory + "]: " + e.getMessage() );
		}
	}

	/**
	 * Verifies that {@code importCertsFromHosts} is a one-time action. The first trust-manager build
	 * imports the configured host and records it; every later rebuild, including after the client cache
	 * is cleared, skips it without touching the network.
	 * <p>
	 * The connection count is the proof: the server accepts exactly once across two builds.
	 */
	@Test
	@DisplayName( "importCertsFromHosts imports once and never again" )
	public void testConfiguredImportHappensOnce( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		// The record lives in the runtime security directory, so clear it before and after to keep the
		// test independent of an earlier run.
		Path marker = importRecordPath();
		Files.deleteIfExists( marker );

		SecurityConfig security = instance.getConfiguration().security;
		security.importCertsFromHosts = List.of( "localhost:" + this.tlsPort );

		try {
			// The configuration changed, so it is applied. Applying it is what runs the imports.
			instance.getHttpService().getTrustStoreManager().invalidate();
			assertThat( this.tlsConnections.get() ).isEqualTo( 1 );

			// The host is recorded, so it is known to have been imported.
			assertThat( Files.readAllLines( marker ) ).contains( "localhost:" + this.tlsPort );

			// Applying it again must not fetch a second time, because the host is recorded.
			instance.getHttpService().getTrustStoreManager().invalidate();

			// No second connection, because the import was already done.
			assertThat( this.tlsConnections.get() ).isEqualTo( 1 );

			// And the certificate is still trusted from the store, not from a re-fetch.
			assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).hasSize( 1 );
		} finally {
			Files.deleteIfExists( marker );
		}
	}

	/**
	 * Verifies that a host whose import fails is not recorded, so it is retried on the next run instead
	 * of being skipped forever.
	 */
	@Test
	@DisplayName( "A failed import is not recorded, so it is retried" )
	public void testFailedImportIsRetried( @TempDir Path tempDir ) throws Exception {
		pointAtManagedStore();

		Path marker = importRecordPath();
		Files.deleteIfExists( marker );

		SecurityConfig security = instance.getConfiguration().security;
		// Port 1 on loopback has nothing listening, so the import fails.
		security.importCertsFromHosts = List.of( "127.0.0.1:1" );

		try {
			// The failure is contained: applying the configuration still leaves a working trust manager.
			instance.getHttpService().getTrustStoreManager().invalidate();

			// Nothing was recorded, so the host will be attempted again next time.
			assertThat( Files.notExists( marker ) || !Files.readAllLines( marker ).contains( "127.0.0.1:1" ) ).isTrue();
		} finally {
			Files.deleteIfExists( marker );
		}
	}

	/**
	 * Verifies that a host already in the record is skipped without a connection, which is what makes a
	 * restart cheap. The connection count is the proof: the server must never be dialled.
	 */
	@Test
	@DisplayName( "An already recorded host is skipped without connecting" )
	public void testRecordedHostIsSkipped( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();

		Path marker = importRecordPath();
		Files.deleteIfExists( marker );

		// Start the server first, so the configured host names the port it is actually listening on.
		startTlsServer();

		SecurityConfig	security	= instance.getConfiguration().security;
		String			host		= "localhost:" + this.tlsPort;
		security.importCertsFromHosts = List.of( host );

		try {
			// Pretend a previous run already imported this host.
			Files.createDirectories( marker.getParent() );
			Files.write( marker, List.of( host ) );

			instance.getHttpService().getTrustStoreManager().invalidate();

			// The server was never dialled, because the host was already recorded.
			assertThat( this.tlsConnections.get() ).isEqualTo( 0 );
		} finally {
			Files.deleteIfExists( marker );
		}
	}

	/**
	 * Verifies that the handshake carries the host name as server name indication. Without it a host
	 * behind SNI-based virtual hosting presents its default certificate, and the wrong chain would be
	 * installed. The server records the name it was sent, which is the only way to prove this.
	 */
	@Test
	@DisplayName( "The install handshake sends the server name (SNI)" )
	public void testInstallSendsSNI( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		// Name the host rather than the address, since an IP must not be advertised.
		instance.executeSource( "sslCertificateInstall( \"localhost\", " + this.tlsPort + " );", this.context );

		assertThat( awaitObservedServerName() ).isEqualTo( "localhost" );
	}

	/**
	 * Verifies that listing a chain also sends the server name, since it performs the same handshake.
	 */
	@Test
	@DisplayName( "The listing handshake sends the server name (SNI)" )
	public void testListSendsSNI( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		instance.executeSource( "sslCertificateList( \"localhost\", " + this.tlsPort + " );", this.context );

		assertThat( awaitObservedServerName() ).isEqualTo( "localhost" );
	}

	/**
	 * Verifies that the per-call password is used for the store named by the per-call path, and that a
	 * wrong password for that store fails loudly rather than silently writing somewhere else.
	 */
	@Test
	@DisplayName( "A password override is used for the store named by the path override" )
	public void testPasswordOverride( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		Path override = tempDir.resolve( "with-password.p12" );
		instance.executeSource(
		    "sslCertificateInstall( \"localhost\", " + this.tlsPort + ", \"" + slash( override ) + "\", \"custompass\" );",
		    this.context );

		// Written under the custom password, and readable with it.
		assertThat( ExternalTrustStore.list( override, "custompass" ) ).hasSize( 1 );
		// Not readable with the default, which proves the override password was the one used.
		assertThrows(
		    BoxRuntimeException.class,
		    () -> ExternalTrustStore.list( override, "changeit" ) );
	}

	/**
	 * Verifies that a store which cannot be read does not break the trust store, and that a chain the
	 * JVM default trusts still validates. This is the degrade path: a bad store must not fail HTTP.
	 */
	@Test
	@DisplayName( "An unreadable store degrades to the JVM default instead of failing" )
	public void testUnreadableStoreDegrades( @TempDir Path tempDir ) throws Exception {
		// Write a valid store, then point the configuration at it with the wrong password.
		Path store = tempDir.resolve( "locked.p12" );
		ExternalTrustStore.add(
		    store,
		    "correctpass",
		    java.util.Map.of( "probe", jvmDefaultCertificate() )
		);

		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath			= store.toString();
		security.externalStorePassword		= "wrongpass";
		security.includeOSStore				= false;
		security.setJVMDefaultSSLContext	= false;
		instance.getHttpService().getTrustStoreManager().invalidate();

		try {
			// The build must not throw, even though the store cannot be opened.
			var manager = instance.getHttpService().getTrustStoreManager().getTrustManager();
			assertThat( manager ).isNotNull();

			// And the JVM default layer still works, so ordinary traffic keeps validating.
			X509Certificate certificate = jvmDefaultCertificate();
			manager.checkServerTrusted( new X509Certificate[] { certificate }, "RSA" );
		} finally {
			instance.getHttpService().getTrustStoreManager().invalidate();
		}
	}

	/**
	 * Verifies that clearing the trust store cache also forgets which hosts were imported, so the next
	 * build pulls them again and a rotated certificate is picked up.
	 */
	@Test
	@DisplayName( "Clearing the trust store cache re-imports configured hosts" )
	public void testCacheClearReimports( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		Path marker = importRecordPath();
		Files.deleteIfExists( marker );

		SecurityConfig security = instance.getConfiguration().security;
		security.importCertsFromHosts = List.of( "localhost:" + this.tlsPort );

		try {
			// Applying the configuration is what runs the imports.
			instance.getHttpService().getTrustStoreManager().invalidate();
			assertThat( this.tlsConnections.get() ).isEqualTo( 1 );
			assertThat( Files.readAllLines( marker ) ).contains( "localhost:" + this.tlsPort );

			// Clearing the trust store cache forgets the record and re-reads the stores, so the host is
			// fetched again there and then. That is what picks up a rotated certificate without a restart.
			instance.executeStatement( "systemCacheClear( \"ssltruststore\" )", this.context );

			assertThat( this.tlsConnections.get() ).isEqualTo( 2 );
			assertThat( Files.readAllLines( marker ) ).contains( "localhost:" + this.tlsPort );
			assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).hasSize( 1 );
		} finally {
			Files.deleteIfExists( marker );
		}
	}

	/**
	 * Verifies that concurrent installs into the same store do not lose an entry, which the in-JVM write
	 * lock around the read-modify-write is there to prevent.
	 */
	@Test
	@DisplayName( "Concurrent installs do not lose entries" )
	public void testConcurrentInstalls( @TempDir Path tempDir ) throws Exception {
		Path									store			= tempDir.resolve( "concurrent.p12" );
		List<X509Certificate>					certificates	= jvmDefaultCertificates( 8 );

		java.util.concurrent.ExecutorService	pool			= java.util.concurrent.Executors.newFixedThreadPool( 8 );
		java.util.concurrent.CountDownLatch		start			= new java.util.concurrent.CountDownLatch( 1 );
		List<java.util.concurrent.Future<?>>	futures			= new ArrayList<>();

		for ( X509Certificate certificate : certificates ) {
			futures.add( pool.submit( () -> {
				start.await();
				ExternalTrustStore.add( store, "changeit", java.util.Map.of( CertificateUtil.alias( certificate ), certificate ) );
				return null;
			} ) );
		}

		start.countDown();
		for ( java.util.concurrent.Future<?> future : futures ) {
			future.get( 60, TimeUnit.SECONDS );
		}
		pool.shutdown();

		// Every certificate made it in, so no write was lost to a concurrent read-modify-write.
		assertThat( ExternalTrustStore.list( store, "changeit" ) ).hasSize( certificates.size() );
	}

	/**
	 * Waits briefly for the server to record the server name it was sent, then returns it.
	 *
	 * @return The server name, or null when none was sent.
	 */
	private String awaitObservedServerName() {
		// The name is recorded on the server thread once its handshake completes, which can land a moment
		// after the client's call returns, so poll rather than assert immediately.
		for ( int i = 0; i < 50; i++ ) {
			String name = this.observedServerName.get();
			if ( name != null ) {
				return name;
			}
			try {
				Thread.sleep( 20 );
			} catch ( InterruptedException e ) {
				Thread.currentThread().interrupt();
				break;
			}
		}
		return this.observedServerName.get();
	}

	/**
	 * Verifies that installing into a store other than the configured one does not refresh the live trust
	 * manager, since that file is not part of the trust chain. The manager instance being unchanged is the
	 * observable difference.
	 */
	@Test
	@DisplayName( "Installing into a non-configured store leaves the live trust manager alone" )
	public void testInstallToOtherStoreDoesNotRefresh( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		// Build the live manager, then install into a different file.
		CompositeX509TrustManager before = instance.getHttpService().getTrustStoreManager().getTrustManager();
		assertThat( holdsTestCertificate( before.getAcceptedIssuers() ) ).isFalse();

		Path other = tempDir.resolve( "other.p12" );
		instance.executeSource(
		    "sslCertificateInstall( \"localhost\", " + this.tlsPort + ", \"" + slash( other ) + "\", \"changeit\" );",
		    this.context );

		// Written where asked...
		assertThat( ExternalTrustStore.list( other, "changeit" ) ).hasSize( 1 );
		// ...the managed store untouched...
		assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).isEmpty();
		// ...and the live manager still in place and still not carrying the certificate, because that file
		// is not part of the trust chain.
		assertThat( instance.getHttpService().getTrustStoreManager().getTrustManager() ).isSameInstanceAs( before );
		assertThat( holdsTestCertificate( before.getAcceptedIssuers() ) ).isFalse();
	}

	/**
	 * Verifies that a password given for the store BoxLang manages is refused with the same wrong-password
	 * error the store would give, whether or not it has been written yet. The certificate must not be
	 * stored under a password the runtime does not read it back with, which would take it out of the trust
	 * chain without any other visible symptom.
	 */
	@Test
	@DisplayName( "A password for the managed store is refused with a wrong-password error" )
	public void testPasswordForManagedStoreRefused( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		// The store does not exist yet, and the answer is still the wrong-password error.
		BoxRuntimeException beforeStoreExists = assertThrows(
		    BoxRuntimeException.class,
		    () -> instance.executeSource(
		        "sslCertificateInstall( \"localhost\", " + this.tlsPort + ", \"\", \"mypass\" );",
		        this.context )
		);
		assertThat( beforeStoreExists.getMessage() ).contains( "Unable to open" );
		assertThat( beforeStoreExists.getMessage() ).contains( "check the configured password" );
		// Nothing was written under the wrong password.
		assertThat( Files.notExists( this.managedStorePath ) ).isTrue();

		// Install one certificate properly, so there is something the wrong password would hide.
		instance.executeSource( "sslCertificateInstall( \"localhost\", " + this.tlsPort + " );", this.context );
		assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).hasSize( 1 );

		BoxRuntimeException thrown = assertThrows(
		    BoxRuntimeException.class,
		    () -> instance.executeSource(
		        "sslCertificateInstall( \"localhost\", " + this.tlsPort + ", \"\", \"mypass\" );",
		        this.context )
		);
		// The same error the store itself gives when opened with the wrong password.
		assertThat( thrown.getMessage() ).contains( "Unable to open" );
		assertThat( thrown.getMessage() ).contains( "check the configured password" );

		// The store is still readable with its own password, so nothing was taken out of the trust chain.
		assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).hasSize( 1 );
		assertThat( instance.getHttpService().getTrustStoreManager().getTrustManager() ).isNotNull();
	}

	/**
	 * Verifies that the store the operator supplied is never written to, even when a caller names it
	 * explicitly. It is read-only, and an install into the wrong file would be invisible until something
	 * else failed.
	 */
	@Test
	@DisplayName( "An install naming the supplied store is refused" )
	public void testInstallIntoSuppliedStoreRefused( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		Path			supplied	= tempDir.resolve( "supplied.p12" );
		X509Certificate	original	= jvmDefaultCertificate();
		ExternalTrustStore.add( supplied, "changeit", java.util.Map.of( CertificateUtil.alias( original ), original ) );

		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath		= supplied.toString();
		security.externalStorePassword	= "changeit";
		instance.getHttpService().getTrustStoreManager().invalidate();

		BoxRuntimeException thrown = assertThrows(
		    BoxRuntimeException.class,
		    () -> instance.executeSource(
		        "sslCertificateInstall( \"localhost\", " + this.tlsPort + ", \"" + slash( supplied ) + "\", \"changeit\" );",
		        this.context )
		);
		assertThat( thrown.getMessage() ).contains( "read-only" );

		// Untouched: the operator's store still holds exactly what they put there.
		List<ExternalTrustStore.Entry> entries = ExternalTrustStore.list( supplied, "changeit" );
		assertThat( entries ).hasSize( 1 );
		assertThat( entries.get( 0 ).certificate() ).isEqualTo( original );
	}

	/**
	 * Verifies that the install BIF accepts a bracketed IPv6 host. The parser supports it, and this
	 * exercises it through the BIF rather than only through the parser's own tests.
	 */
	@Test
	@DisplayName( "A bracketed IPv6 host is accepted by the install BIF" )
	public void testInstallWithIpv6Host( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		// ::1 is the loopback address, so the same test server answers and the chain must still be stored.
		instance.executeSource( "sslCertificateInstall( \"[::1]\", " + this.tlsPort + " );", this.context );

		assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).hasSize( 1 );
	}

	/**
	 * Verifies that the listing BIF fails when the configured store cannot be opened, rather than
	 * reporting an empty store. A BIF is an explicit call, so a bad store is an error worth surfacing.
	 */
	@Test
	@DisplayName( "Listing an unreadable store fails" )
	public void testListUnreadableStoreFails( @TempDir Path tempDir ) throws Exception {
		Path store = tempDir.resolve( "locked.p12" );
		ExternalTrustStore.add( store, "correctpass", java.util.Map.of( "probe", jvmDefaultCertificate() ) );

		SecurityConfig security = instance.getConfiguration().security;
		security.externalStorePath		= store.toString();
		// The wrong password, so the store cannot be opened.
		security.externalStorePassword	= "wrongpass";

		assertThrows(
		    BoxRuntimeException.class,
		    () -> instance.executeSource( "sslCertificateList();", this.context ) );
	}

	/**
	 * Verifies that several configured hosts are all handled in one build, and each is recorded. Two
	 * distinct entries pointing at the same test server stand in for two hosts, which is enough to
	 * exercise the multi-host path.
	 */
	@Test
	@DisplayName( "Several configured hosts are all imported in one build" )
	public void testMultipleHostsImportedInOneBuild( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		Path marker = importRecordPath();
		Files.deleteIfExists( marker );

		SecurityConfig	security	= instance.getConfiguration().security;
		String			named		= "localhost:" + this.tlsPort;
		String			byAddress	= "127.0.0.1:" + this.tlsPort;
		security.importCertsFromHosts = List.of( named, byAddress );

		try {
			// Applying the configuration fetches every host that is not already recorded.
			instance.getHttpService().getTrustStoreManager().invalidate();

			// Both hosts were fetched, one connection each.
			assertThat( this.tlsConnections.get() ).isEqualTo( 2 );
			// Both are recorded, so neither is retried.
			assertThat( Files.readAllLines( marker ) ).containsAtLeast( named, byAddress );
			// And the chain they presented is in the store.
			assertThat( ExternalTrustStore.list( this.managedStorePath, "changeit" ) ).hasSize( 1 );
		} finally {
			Files.deleteIfExists( marker );
		}
	}

	/**
	 * Verifies that nothing is logged as trusted when the store write fails, which is the whole point of
	 * logging after the write rather than before it. The store path is put under a path component that is
	 * a regular file, so the directory cannot be created and the write must fail.
	 */
	@Test
	@DisplayName( "A failed store write logs no trusted certificate" )
	public void testNoTrustedLogWhenStoreWriteFails( @TempDir Path tempDir ) throws Exception {
		requireServerCertificate();
		pointAtManagedStore();
		startTlsServer();

		// A regular file standing where a directory would have to be, so creating the parent fails.
		Path blocker = tempDir.resolve( "blocker" );
		Files.writeString( blocker, "not a directory" );
		Path						impossible	= blocker.resolve( "store.p12" );

		ListAppender<ILoggingEvent>	appender	= new ListAppender<>();
		appender.setContext( instance.getLoggingService().getLoggerContext() );
		appender.start();
		instance.getLoggingService().HTTP_LOGGER.addAppender( appender );

		try {
			// The install cannot write, so it must fail...
			assertThrows(
			    BoxRuntimeException.class,
			    () -> instance.executeSource(
			        "sslCertificateInstall( \"localhost\", " + this.tlsPort + ", \"" + slash( impossible ) + "\", \"changeit\" );",
			        this.context )
			);

			// ...and nothing may have been reported as trusted, because nothing was stored.
			assertThat(
			    appender.list.stream()
			        .map( event -> event.getFormattedMessage() )
			        .filter( text -> text.startsWith( "Trusted certificate" ) )
			        .toList()
			).isEmpty();
		} finally {
			instance.getLoggingService().HTTP_LOGGER.detachAppender( appender );
		}
	}

	/**
	 * The record of hosts already imported, in the runtime security directory.
	 *
	 * @return The import record path.
	 */
	private static Path importRecordPath() {
		return instance.getRuntimeHome().resolve( "security" ).resolve( ortus.boxlang.runtime.net.ssl.ImportedHosts.DEFAULT_FILE_NAME );
	}

	/**
	 * Reads a certificate the JVM default store trusts.
	 *
	 * @return A certificate from the JVM default trust store.
	 */
	private static X509Certificate jvmDefaultCertificate() {
		return jvmDefaultCertificates( 1 ).get( 0 );
	}

	/**
	 * Reads certificates the JVM default store trusts, for use as test material.
	 *
	 * @param count The number wanted.
	 *
	 * @return The certificates.
	 */
	private static List<X509Certificate> jvmDefaultCertificates( int count ) {
		try {
			javax.net.ssl.TrustManagerFactory factory = javax.net.ssl.TrustManagerFactory.getInstance(
			    javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm() );
			factory.init( ( KeyStore ) null );
			for ( javax.net.ssl.TrustManager manager : factory.getTrustManagers() ) {
				if ( manager instanceof javax.net.ssl.X509TrustManager x509 ) {
					X509Certificate[] issuers = x509.getAcceptedIssuers();
					Assumptions.assumeTrue( issuers.length >= count, "The JVM default trust store has too few certificates" );
					return List.of( issuers ).subList( 0, count );
				}
			}
		} catch ( Exception e ) {
			throw new AssertionError( "Unable to read the JVM default trust store", e );
		}
		throw new AssertionError( "The JVM default trust store supplied no X509 trust manager" );
	}

	/**
	 * Reports whether a trust manager carries this test's own certificate. It is identified by its
	 * subject and by the loud organisation field, so an unrelated localhost certificate could not
	 * satisfy the check by accident.
	 *
	 * @param issuers The accepted issuers.
	 *
	 * @return True when the test certificate is among them.
	 */
	private static boolean holdsTestCertificate( X509Certificate[] issuers ) {
		if ( issuers == null ) {
			return false;
		}
		for ( X509Certificate certificate : issuers ) {
			String subject = certificate.getSubjectX500Principal().getName();
			if ( subject.contains( "CN=localhost" ) && subject.contains( "TEMPORARY TEST CERTIFICATE" ) ) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Renders a path for embedding in BoxLang source.
	 *
	 * @param path The path to render.
	 *
	 * @return The path with forward slashes, which BoxLang accepts on every platform.
	 */
	private static String slash( Path path ) {
		return path.toAbsolutePath().toString().replace( '\\', '/' );
	}

	/**
	 * Finds the rows of a listing whose {@code type} column matches, so a test can pick one store's rows
	 * out from the others.
	 *
	 * @param query The listing query.
	 * @param type  The store type to match.
	 *
	 * @return The 0-based row indexes of the matching rows.
	 */
	private static List<Integer> rowsOfType( Query query, String type ) {
		List<Integer> rows = new ArrayList<>();
		for ( int i = 0; i < query.size(); i++ ) {
			if ( type.equals( String.valueOf( query.getCell( Key.type, i ) ) ) ) {
				rows.add( i );
			}
		}
		return rows;
	}

	/**
	 * Joins the messages of an exception and its causes, so a failure wrapped by the runtime is still
	 * recognized for what it is.
	 *
	 * @param throwable The exception to describe.
	 *
	 * @return The combined message chain.
	 */
	private static String messageChain( Throwable throwable ) {
		StringBuilder	builder	= new StringBuilder();
		Throwable		current	= throwable;
		while ( current != null ) {
			if ( builder.length() > 0 ) {
				builder.append( " | " );
			}
			builder.append( current.getClass().getName() ).append( ": " ).append( current.getMessage() );
			current = current.getCause();
		}
		return builder.toString();
	}

	/**
	 * Reports whether an error message describes a TLS trust failure. This is what the public HTTPS test
	 * exists to catch, so such a message is never treated as a skip.
	 *
	 * @param detail The error text, which may be null.
	 *
	 * @return True when the text names a TLS or certificate validation failure.
	 */
	private static boolean isTrustFailure( String detail ) {
		if ( detail == null ) {
			return false;
		}
		String lower = detail.toLowerCase( Locale.ROOT );
		for ( String marker : List.of( "pkix", "ssl", "certificat", "trustanchor", "trust anchor", "certpath" ) ) {
			if ( lower.contains( marker ) ) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Reports whether an error message describes a failure to reach the network at all, which is the only
	 * failure the public HTTPS test ignores.
	 *
	 * @param detail The error text, which may be null.
	 *
	 * @return True when the text names a DNS, connection or timeout failure.
	 */
	private static boolean isConnectivityFailure( String detail ) {
		if ( detail == null ) {
			return false;
		}
		String lower = detail.toLowerCase( Locale.ROOT );
		for ( String marker : List.of( "unknown host", "unknownhostexception", "connection failure", "connection refused",
		    "connectexception", "no route to host", "network is unreachable", "unreachable", "timed out", "timeout",
		    "name or service not known", "temporary failure in name resolution", "nodename nor servname", "failed to connect",
		    "could not resolve", "unable to resolve", "connection reset", "offline" ) ) {
			if ( lower.contains( marker ) ) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Fails a test when the server certificate could not be generated, which means keytool is unavailable
	 * or unusable. It fails rather than skips on purpose: a skipped test looks like a passing suite, and a
	 * keytool-dependent test that never ran is worse than one that goes red.
	 */
	private static void requireServerCertificate() {
		if ( serverKeyStore == null ) {
			throw new AssertionError(
			    "keytool is unavailable, or the test certificate could not be generated, so this test cannot run. "
			        + "It fails rather than skips, so that it is never skipped silently."
			);
		}
	}

	/**
	 * Points the tests at a clean store BoxLang manages, and disables the other layers so a test only
	 * ever exercises that store. Installs and imports always land in the managed store, so this is what
	 * gives each test a store of its own without touching a file the operator supplied.
	 */
	private void pointAtManagedStore() {
		SecurityConfig		security	= instance.getConfiguration().security;
		TrustStoreManager	manager		= instance.getHttpService().getTrustStoreManager();

		this.managedStorePath = manager.getManagedStorePath();
		deleteManagedStore();

		security.externalStorePath			= null;
		security.storePassword				= "changeit";
		security.includeOSStore				= false;
		security.setJVMDefaultSSLContext	= false;
		security.importCertsFromHosts		= new ArrayList<>();
		manager.invalidate();
	}

	/**
	 * Removes the store BoxLang manages, so a test starts from nothing and leaves nothing behind.
	 */
	private void deleteManagedStore() {
		if ( this.managedStorePath == null ) {
			return;
		}
		try {
			Files.deleteIfExists( this.managedStorePath );
		} catch ( IOException e ) {
			// Cleanup is best effort: a leftover store must not fail a test.
			System.err.println( "Could not remove the managed trust store [" + this.managedStorePath + "]: " + e.getMessage() );
		}
	}

	/**
	 * Starts an HTTPS server on a loopback port that answers every request with the given body, using the
	 * same generated certificate as the rest of this class. This is what makes it possible to prove the
	 * trust store reaches code paths that really speak HTTP, rather than only performing a handshake.
	 *
	 * @param contentType The Content-Type to answer with.
	 * @param body        The body to answer with.
	 *
	 * @throws Exception If the server cannot be started.
	 */
	private void startHttpsServer( String contentType, String body ) throws Exception {
		char[]		password	= "changeit".toCharArray();
		KeyStore	keyStore	= KeyStore.getInstance( "PKCS12" );
		try ( InputStream input = Files.newInputStream( serverKeyStore ) ) {
			keyStore.load( input, password );
		}

		KeyManagerFactory keyManagerFactory = KeyManagerFactory.getInstance( KeyManagerFactory.getDefaultAlgorithm() );
		keyManagerFactory.init( keyStore, password );

		SSLContext sslContext = SSLContext.getInstance( "TLS" );
		sslContext.init( keyManagerFactory.getKeyManagers(), null, null );

		this.httpsServer = com.sun.net.httpserver.HttpsServer.create( new java.net.InetSocketAddress( "127.0.0.1", 0 ), 0 );
		this.httpsServer.setHttpsConfigurator( new com.sun.net.httpserver.HttpsConfigurator( sslContext ) );
		this.httpsServer.createContext( "/", exchange -> {
			byte[] payload = body.getBytes( java.nio.charset.StandardCharsets.UTF_8 );
			exchange.getResponseHeaders().set( "Content-Type", contentType );
			exchange.sendResponseHeaders( 200, payload.length );
			try ( OutputStream output = exchange.getResponseBody() ) {
				output.write( payload );
			}
		} );
		this.httpsServer.start();
		this.httpsPort = this.httpsServer.getAddress().getPort();
	}

	/**
	 * Starts a TLS server on a loopback port that completes handshakes and presents the generated
	 * self-signed certificate.
	 *
	 * @throws Exception If the server cannot be started.
	 */
	private void startTlsServer() throws Exception {
		char[]		password	= "changeit".toCharArray();
		KeyStore	keyStore	= KeyStore.getInstance( "PKCS12" );
		try ( InputStream input = Files.newInputStream( serverKeyStore ) ) {
			keyStore.load( input, password );
		}
		startTlsServer( keyStore );
	}

	/**
	 * Starts a TLS server on a loopback port that completes handshakes with the key and certificate from
	 * the given keystore. The server is assigned to the per-test field so it is closed in tearDown.
	 *
	 * @param keyStore The keystore holding the server key and certificate under the test alias.
	 *
	 * @throws Exception If the server cannot be started.
	 */
	private void startTlsServer( KeyStore keyStore ) throws Exception {
		char[]				password			= "changeit".toCharArray();
		KeyManagerFactory	keyManagerFactory	= KeyManagerFactory.getInstance( KeyManagerFactory.getDefaultAlgorithm() );
		keyManagerFactory.init( keyStore, password );

		SSLContext sslContext = SSLContext.getInstance( "TLS" );
		sslContext.init( keyManagerFactory.getKeyManagers(), null, null );

		this.tlsServer	= ( SSLServerSocket ) sslContext.getServerSocketFactory().createServerSocket( 0 );
		this.tlsPort	= this.tlsServer.getLocalPort();

		// The fetcher only performs a handshake, so the server accepts, handshakes and lets the
		// client close. Accepts are counted, so a test can prove how many connections were made, and the
		// server name is captured so a test can prove the handshake carried SNI.
		Thread acceptor = new Thread( () -> {
			while ( this.tlsServer != null && !this.tlsServer.isClosed() ) {
				try ( SSLSocket client = ( SSLSocket ) this.tlsServer.accept() ) {
					this.tlsConnections.incrementAndGet();
					client.startHandshake();
					captureServerName( client.getSession() );
				} catch ( Exception e ) {
					// A client that aborts its handshake, for example after rejecting the certificate, ends
					// this connection only; the server keeps listening for the next one.
				}
			}
		}, "bx-ssl-test-server" );
		acceptor.setDaemon( true );
		acceptor.start();
	}

	/**
	 * Records the server name the client sent in the handshake, so a test can assert SNI was present.
	 *
	 * @param session The negotiated session.
	 */
	private void captureServerName( javax.net.ssl.SSLSession session ) {
		if ( session instanceof javax.net.ssl.ExtendedSSLSession extended ) {
			extended.getRequestedServerNames().stream()
			    .filter( name -> name instanceof javax.net.ssl.SNIHostName )
			    .map( name -> ( ( javax.net.ssl.SNIHostName ) name ).getAsciiName() )
			    .findFirst()
			    .ifPresent( this.observedServerName::set );
		}
	}

	/**
	 * Generates a self-signed server certificate into a temporary keystore using the JDK's keytool.
	 *
	 * @return The keystore path, or null when keytool could not be run.
	 */
	private static Path generateSelfSignedKeyStore() {
		try {
			String	suffix	= System.getProperty( "os.name", "" ).toLowerCase().contains( "win" ) ? ".exe" : "";
			Path	keytool	= Path.of( System.getProperty( "java.home" ), "bin", "keytool" + suffix );
			if ( !Files.isExecutable( keytool ) ) {
				return null;
			}

			Path directory = Files.createTempDirectory( "boxlang-temporary-test-cert-" );
			serverKeyStoreDirectory = directory;

			Files.createDirectories( directory );
			Path			keyStore	= directory.resolve( "server.p12" );

			ProcessBuilder	builder		= new ProcessBuilder(
			    keytool.toString(),
			    "-genkeypair",
			    // The alias and subject are deliberately loud: this certificate is temporary, is only
			    // ever used by this test, and must never be trusted by anything real.
			    "-alias", TEST_CERT_ALIAS,
			    "-keyalg", "RSA",
			    "-keysize", "2048",
			    "-dname", "CN=localhost, OU=BoxLang automated test, O=TEMPORARY TEST CERTIFICATE - SAFE TO DELETE",
			    // A DNS name and the loopback address, so a real HTTPS request to localhost can complete hostname
			    // verification rather than only passing a chain check.
			    "-ext", "san=dns:localhost",
			    "-validity", "1",
			    "-storetype", "PKCS12",
			    "-keystore", keyStore.toString(),
			    "-storepass", "changeit",
			    "-keypass", "changeit"
			);
			builder.redirectErrorStream( true );
			Process	process	= builder.start();

			// Drain the output on a separate thread. Reading it inline would block until keytool
			// exits, which makes the timeout below unreachable — the exact hang this guards against.
			Thread	drainer	= new Thread( () -> {
								try ( InputStream output = process.getInputStream() ) {
									output.transferTo( OutputStream.nullOutputStream() );
								} catch ( IOException e ) {
									// Nothing useful to do here; the exit code is what decides the outcome.
								}
							}, "bx-ssl-keytool-output" );
			drainer.setDaemon( true );
			drainer.start();

			// A process that will not finish, such as one waiting on a platform prompt, is killed
			// rather than left to hang the suite.
			if ( !process.waitFor( KEYTOOL_TIMEOUT_SECONDS, TimeUnit.SECONDS ) ) {
				process.destroyForcibly();
				return null;
			}

			if ( process.exitValue() != 0 ) {
				return null;
			}
			return Files.exists( keyStore ) ? keyStore : null;
		} catch ( Exception e ) {
			return null;
		}
	}
}
