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

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Reads the operating system's trust store, so that a certificate the platform already trusts does
 * not have to be installed a second time for BoxLang.
 * <p>
 * Each platform needs a different route, and none of them is guaranteed to be present. Windows
 * exposes its stores through the {@code SunMSCAPI} provider, macOS through {@code KeychainStore},
 * and Linux has no provider at all, so its CA bundle is parsed directly. Every failure returns
 * null rather than throwing, leaving the caller to carry on with the sources it already has.
 */
public class OSTrustStore {

	/**
	 * Windows machine root certificate store, served by the {@code SunMSCAPI} provider.
	 */
	private static final String		WINDOWS_STORE		= "Windows-ROOT";

	/**
	 * Default macOS keychain, served by the {@code KeychainStore} provider.
	 */
	private static final String		MAC_STORE			= "KeychainStore";

	/**
	 * The in-memory type used to hold certificates parsed from a Linux bundle. It is never written.
	 */
	private static final String		MEMORY_TYPE			= "PKCS12";

	/**
	 * Linux CA bundle locations, in the order they are tried.
	 */
	private static final List<Path>	LINUX_BUNDLES		= List.of(
	    Path.of( "/etc/ssl/certs/ca-certificates.crt" ),
	    Path.of( "/etc/pki/tls/certs/ca-bundle.crt" )
	);

	/**
	 * Directory of individual PEM certificates, used by distributions that ship a rehashed store.
	 */
	private static final Path		LINUX_CERT_DIR		= Path.of( "/etc/ssl/certs" );

	/**
	 * Matches the name OpenSSL's {@code c_rehash} gives a certificate file, eight lowercase hex digits
	 * and a numeric suffix, such as {@code 9a5ba575.0}. These names carry no extension, so an
	 * extension-only check would skip every certificate in a rehashed directory.
	 */
	private static final Pattern	HASHED_CERTIFICATE	= Pattern.compile( "[0-9a-f]{8}\\.[0-9]+" );

	/**
	 * An operating system trust store that was read, together with where it came from.
	 *
	 * @param keyStore The store holding the platform's trusted root certificates.
	 * @param path     The file or directory it was read from, or null when the platform exposes no file
	 *                 (Windows and macOS are read through providers).
	 */
	public record Source( KeyStore keyStore, String path ) {
	}

	/**
	 * Utility class; not instantiable.
	 */
	private OSTrustStore() {
		// Static helpers only
	}

	/**
	 * Loads the operating system trust store for the current platform.
	 *
	 * @return The OS trust store, or null when the platform has none or it cannot be read.
	 */
	public static KeyStore load() {
		Source source = loadSource();
		return source == null ? null : source.keyStore();
	}

	/**
	 * Loads the operating system trust store for the current platform, along with the location it was read
	 * from, so a listing can report where a certificate came from.
	 *
	 * @return The store and its location, or null when the platform has none or it cannot be read.
	 */
	public static Source loadSource() {
		String os = System.getProperty( "os.name", "" ).toLowerCase( Locale.ROOT );
		try {
			if ( os.contains( "win" ) ) {
				return new Source( fromProvider( WINDOWS_STORE ), null );
			}
			if ( os.contains( "mac" ) || os.contains( "darwin" ) ) {
				return new Source( fromProvider( MAC_STORE ), null );
			}
			return fromLinuxBundle();
		} catch ( Exception e ) {
			// A missing provider, a locked keychain or an unreadable bundle all mean the same thing
			// here: this source contributes nothing.
			return null;
		}
	}

	/**
	 * Loads a store that a platform provider supplies.
	 *
	 * @param type The provider-backed keystore type.
	 *
	 * @return The loaded store.
	 *
	 * @throws Exception If the provider is absent or the store cannot be read.
	 */
	private static KeyStore fromProvider( String type ) throws Exception {
		KeyStore store = KeyStore.getInstance( type );
		store.load( null, null );
		return store;
	}

	/**
	 * Builds an in-memory store from the distribution's CA bundle, falling back to its directory
	 * of individual certificates.
	 *
	 * @return The store and the bundle or directory path it was read from, or null when no bundle or
	 *         directory could be read.
	 *
	 * @throws Exception If the certificate factory is unavailable.
	 */
	private static Source fromLinuxBundle() throws Exception {
		for ( Path bundle : LINUX_BUNDLES ) {
			if ( Files.isRegularFile( bundle ) ) {
				KeyStore store = newMemoryStore();
				if ( ingest( store, bundle ) ) {
					return new Source( store, bundle.toString() );
				}
			}
		}

		if ( Files.isDirectory( LINUX_CERT_DIR ) ) {
			KeyStore store = newMemoryStore();
			if ( loadCertificateDirectory( store, LINUX_CERT_DIR ) ) {
				return new Source( store, LINUX_CERT_DIR.toString() );
			}
		}

		return null;
	}

	/**
	 * Reads every certificate in a directory into the store. Used by the fallback for distributions that
	 * ship a rehashed directory rather than a bundle.
	 *
	 * @param store The store to add to.
	 * @param dir   The directory holding PEM certificates.
	 *
	 * @return True when at least one certificate was added.
	 *
	 * @throws Exception If the directory cannot be listed.
	 */
	static boolean loadCertificateDirectory( KeyStore store, Path dir ) throws Exception {
		boolean added = false;
		try ( Stream<Path> files = Files.list( dir ) ) {
			for ( Path file : files.filter( OSTrustStore::looksLikePEM ).toList() ) {
				added |= ingest( store, file );
			}
		}
		return added;
	}

	/**
	 * Parses every certificate in a bundle or PEM file into the store.
	 * <p>
	 * Each certificate is stored under its own fingerprint, so a directory of PEMs cannot have one
	 * file's certificates overwrite another's, and a certificate that appears twice is held once.
	 *
	 * @param store The store to add to.
	 * @param file  The bundle or PEM file to read.
	 *
	 * @return True when at least one certificate was added.
	 *
	 * @throws Exception If the certificate factory is unavailable.
	 */
	private static boolean ingest( KeyStore store, Path file ) throws Exception {
		CertificateFactory factory = CertificateFactory.getInstance( "X.509" );
		try ( InputStream input = Files.newInputStream( file ) ) {
			// generateCertificates handles a multi-certificate PEM or DER stream directly.
			Collection<? extends Certificate>	certificates	= factory.generateCertificates( input );
			int									added			= 0;
			for ( Certificate certificate : certificates ) {
				if ( certificate instanceof X509Certificate x509 ) {
					try {
						store.setCertificateEntry( CertificateUtil.alias( x509 ), x509 );
						added++;
					} catch ( Exception e ) {
						// A certificate that cannot be fingerprinted is skipped rather than stopping the rest.
					}
				}
			}
			return added > 0;
		} catch ( Exception e ) {
			// A file in the store directory that is not a certificate is simply skipped.
			return false;
		}
	}

	/**
	 * Creates the empty in-memory store used for parsed bundles.
	 *
	 * @return The empty store.
	 *
	 * @throws Exception If the type is unavailable.
	 */
	private static KeyStore newMemoryStore() throws Exception {
		KeyStore store = KeyStore.getInstance( MEMORY_TYPE );
		store.load( null, null );
		return store;
	}

	/**
	 * Reports whether a file in the certificate directory is worth parsing.
	 *
	 * @param path The candidate file.
	 *
	 * @return True for files with a certificate-like extension, or a rehashed OpenSSL file name.
	 */
	private static boolean looksLikePEM( Path path ) {
		String name = path.getFileName().toString().toLowerCase( Locale.ROOT );
		return name.endsWith( ".pem" ) || name.endsWith( ".crt" ) || name.endsWith( ".cer" )
		    || HASHED_CERTIFICATE.matcher( name ).matches();
	}
}
