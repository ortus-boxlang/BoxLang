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
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;

import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.util.FileSystemUtil;

/**
 * A trust store file that is external to the JVM's default store, holding the certificates BoxLang
 * trusts beyond it. Both of BoxLang's stores are files of this kind: the one an operator supplies, and
 * the one BoxLang manages.
 * <p>
 * The store is read from disk on every operation, so an edit made outside BoxLang is picked up
 * without any reload step. Writes go to a temporary file in the same directory and are moved
 * into place, so an interrupted install cannot leave a half-written store behind.
 * <p>
 * What the file is, is detected from its contents rather than its name. A JKS store begins with the
 * {@code 0xFEEDFEED} magic number, and anything else is tried as PKCS12. The detected type is used
 * again when saving, because {@link KeyStore#getDefaultType()} is PKCS12 and writing a JKS store back
 * without naming JKS would silently convert the file.
 * <p>
 * Failing both of those, the file is read as one or more certificates, which is what a {@code .cer},
 * {@code .crt} or {@code .pem} holds. Those are trusted from memory, and they can only be read: a
 * certificate is not a store, so writing to that file would replace the operator's certificate with
 * something they did not ask for, and {@link #add} refuses.
 */
public class ExternalTrustStore {

	/**
	 * Password used when the configuration does not supply one.
	 */
	public static final String	DEFAULT_PASSWORD	= "changeit";

	/**
	 * Keystore type assumed for anything that is not recognised as JKS.
	 */
	private static final String	PKCS12				= "PKCS12";

	/**
	 * Keystore type identified by the {@code 0xFEEDFEED} magic number.
	 */
	private static final String	JKS					= "JKS";

	/**
	 * The first four bytes of a JKS keystore.
	 */
	private static final byte[]	JKS_MAGIC			= { ( byte ) 0xFE, ( byte ) 0xED, ( byte ) 0xFE, ( byte ) 0xED };

	/**
	 * Guards the read-modify-write of the store file, so concurrent installs in this JVM cannot lose an
	 * entry. It does not coordinate with other processes.
	 */
	private static final Object	WRITE_LOCK			= new Object();

	/**
	 * A keystore read from disk, together with how it was identified.
	 *
	 * @param keyStore        The loaded keystore, empty when the file does not exist yet.
	 * @param type            The detected keystore type, which must be named again when saving.
	 * @param existed         Whether a store file was actually present.
	 * @param certificateFile Whether the path holds a certificate rather than a keystore. Such a file is
	 *                        read into memory and trusted, and cannot be written back to.
	 */
	public record Loaded( KeyStore keyStore, String type, boolean existed, boolean certificateFile ) {
	}

	/**
	 * A single trusted certificate, with the alias it is stored under.
	 *
	 * @param alias       The keystore alias, or null for a certificate that was not read from a store.
	 * @param certificate The certificate.
	 */
	public record Entry( String alias, X509Certificate certificate ) {
	}

	/**
	 * Utility class; not instantiable.
	 */
	private ExternalTrustStore() {
		// Static helpers only
	}

	/**
	 * Opens the store at the given path, creating an empty in-memory store when the file is absent.
	 *
	 * @param path     The store file. A null or missing path yields an empty store.
	 * @param password The store password; the default is used when null or empty.
	 *
	 * @return The loaded store and its detected type.
	 *
	 * @throws BoxRuntimeException If the file exists but cannot be opened, which usually means the
	 *                             password does not match the store.
	 */
	public static Loaded load( Path path, String password ) {
		char[] pass = toPassword( password );

		if ( path == null || Files.notExists( path ) ) {
			return new Loaded( empty( PKCS12 ), PKCS12, false, false );
		}

		String		type	= detectType( path );
		Exception	storeFailure;

		try {
			KeyStore keyStore = KeyStore.getInstance( type );
			try ( InputStream input = Files.newInputStream( path ) ) {
				keyStore.load( input, pass );
			}
			return new Loaded( keyStore, type, true, false );
		} catch ( IOException | GeneralSecurityException e ) {
			storeFailure = e;
		}

		// Not a keystore. It may be a single certificate, which is a reasonable thing to be handed, so it
		// is read into an in-memory store and trusted. Such a file cannot be written back to, so an add
		// against it is refused rather than replacing it.
		KeyStore asCertificates = readCertificates( path );
		if ( asCertificates != null ) {
			return new Loaded( asCertificates, PKCS12, true, true );
		}

		throw new BoxRuntimeException( unreadableMessage( path, storeFailure.getMessage() ), storeFailure );
	}

	/**
	 * The message reported when a store cannot be opened. Shared so that a caller which already knows the
	 * password cannot match gives the same answer as the store itself does, whether or not the file has
	 * been written yet.
	 *
	 * @param path  The store file.
	 * @param cause Why the store could not be opened.
	 *
	 * @return The message to report.
	 */
	public static String unreadableMessage( Path path, String cause ) {
		return "Unable to open [" + path + "] as a trust store. It is neither a keystore (such as a .p12 or .jks) "
		    + "nor a certificate. If it is a keystore, check the configured password. Cause: " + cause;
	}

	/**
	 * Tries to read a file as one or more certificates, which is what a .cer, .crt or .pem file holds.
	 *
	 * @param path The file to read.
	 *
	 * @return An in-memory store holding those certificates, or null when the file is not a certificate.
	 */
	private static KeyStore readCertificates( Path path ) {
		try ( InputStream input = Files.newInputStream( path ) ) {
			// generateCertificates handles a multi-certificate PEM or DER stream directly.
			Collection<? extends Certificate> certificates = CertificateFactory.getInstance( "X.509" ).generateCertificates( input );
			if ( certificates.isEmpty() ) {
				return null;
			}
			KeyStore	store	= empty( PKCS12 );
			int			index	= 0;
			for ( Certificate certificate : certificates ) {
				store.setCertificateEntry( "certificate-" + index++, certificate );
			}
			return store;
		} catch ( Exception e ) {
			// Any failure here just means it is not a certificate either, and the caller reports that.
			return null;
		}
	}

	/**
	 * Adds certificates to the store and writes it back out.
	 * <p>
	 * A file that holds a certificate rather than a store is refused: writing a keystore over it would
	 * destroy the operator's certificate, and nothing about an install needs that. A keystore is the
	 * natural home for more than one certificate, so the caller is told to use one.
	 *
	 * @param path     The store file.
	 * @param password The store password; the default is used when null or empty.
	 * @param entries  The certificates to add, keyed by the alias to store them under.
	 *
	 * @throws BoxRuntimeException If the path holds a certificate rather than a store, or the store cannot
	 *                             be read or written.
	 */
	public static void add( Path path, String password, Map<String, X509Certificate> entries ) {
		if ( entries == null || entries.isEmpty() ) {
			return;
		}

		// Locked for the whole read-modify-write, so two installs in this JVM cannot lose one of the
		// entries to a lost update. Other processes are not coordinated with; the atomic move below is
		// what keeps the file itself from being seen half written.
		synchronized ( WRITE_LOCK ) {
			Loaded loaded = load( path, password );
			if ( loaded.certificateFile() ) {
				throw new BoxRuntimeException(
				    "Unable to add certificates to [" + path + "]: it holds a certificate rather than a trust store, "
				        + "and writing to it would replace that certificate with a keystore. Point this at a keystore "
				        + "(such as a .p12 or .jks), or at a file that does not exist yet."
				);
			}
			try {
				for ( Map.Entry<String, X509Certificate> entry : entries.entrySet() ) {
					loaded.keyStore().setCertificateEntry( entry.getKey(), entry.getValue() );
				}
			} catch ( GeneralSecurityException e ) {
				throw new BoxRuntimeException( "Unable to add certificates to [" + path + "]", e );
			}
			save( path, password, loaded );
		}
	}

	/**
	 * Lists every certificate in the store.
	 *
	 * @param path     The store file.
	 * @param password The store password; the default is used when null or empty.
	 *
	 * @return The stored certificates, empty when the store does not exist.
	 *
	 * @throws BoxRuntimeException If the store cannot be read.
	 */
	public static List<Entry> list( Path path, String password ) {
		Loaded loaded = load( path, password );
		if ( !loaded.existed() ) {
			return List.of();
		}
		List<Entry>			result	= new ArrayList<>();
		Enumeration<String>	aliases	= null;
		try {
			aliases = loaded.keyStore().aliases();
			while ( aliases.hasMoreElements() ) {
				String alias = aliases.nextElement();
				try {
					Certificate certificate = loaded.keyStore().getCertificate( alias );
					if ( certificate instanceof X509Certificate x509 ) {
						result.add( new Entry( alias, x509 ) );
					}
				} catch ( GeneralSecurityException e ) {
					// A single unreadable entry must not hide the rest of the store.
				}
			}
		} catch ( GeneralSecurityException e ) {
			throw new BoxRuntimeException( "Unable to enumerate the trust store [" + path + "]", e );
		}
		return result;
	}

	/**
	 * Writes the store to disk through a temporary file in the same directory.
	 * <p>
	 * The temporary file is removed again when the write or the move fails, so a failed write leaves
	 * nothing behind in the directory holding the store.
	 *
	 * @param path     The store file.
	 * @param password The store password; the default is used when null or empty.
	 * @param loaded   The store to write, whose type is used for the save.
	 *
	 * @throws BoxRuntimeException If the directory cannot be created or the store cannot be written.
	 */
	private static void save( Path path, String password, Loaded loaded ) {
		Path temp = null;
		try {
			Path parent = path.toAbsolutePath().getParent();
			FileSystemUtil.createDirectoryIfMissing( parent );

			temp = Files.createTempFile( parent, "boxlang-truststore", ".tmp" );
			try ( OutputStream output = Files.newOutputStream( temp ) ) {
				loaded.keyStore().store( output, toPassword( password ) );
			}

			try {
				Files.move( temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE );
			} catch ( AtomicMoveNotSupportedException e ) {
				Files.move( temp, path, StandardCopyOption.REPLACE_EXISTING );
			}
			// Moved into place, so there is no temporary file left to clean up.
			temp = null;
		} catch ( IOException | GeneralSecurityException e ) {
			throw new BoxRuntimeException( "Unable to write the trust store [" + path + "]", e );
		} finally {
			deleteQuietly( temp );
		}
	}

	/**
	 * Deletes a file, ignoring any failure. Used for cleanup, where a problem is not worth failing the
	 * operation that is already on its way out.
	 *
	 * @param path The file to delete, or null when there is nothing to delete.
	 */
	private static void deleteQuietly( Path path ) {
		if ( path == null ) {
			return;
		}
		try {
			Files.deleteIfExists( path );
		} catch ( IOException e ) {
			// Cleanup only.
		}
	}

	/**
	 * Identifies the keystore type from the file's leading bytes.
	 *
	 * @param path The store file.
	 *
	 * @return {@code JKS} when the magic number matches, otherwise {@code PKCS12}.
	 */
	private static String detectType( Path path ) {
		try ( InputStream input = Files.newInputStream( path ) ) {
			byte[] magic = input.readNBytes( JKS_MAGIC.length );
			if ( magic.length == JKS_MAGIC.length ) {
				boolean matches = true;
				for ( int i = 0; i < JKS_MAGIC.length; i++ ) {
					if ( magic[ i ] != JKS_MAGIC[ i ] ) {
						matches = false;
						break;
					}
				}
				if ( matches ) {
					return JKS;
				}
			}
		} catch ( IOException e ) {
			// Fall through to the default type; the load that follows reports the real problem.
		}
		return PKCS12;
	}

	/**
	 * Creates an empty in-memory keystore of the requested type.
	 *
	 * @param type The keystore type.
	 *
	 * @return The empty keystore.
	 *
	 * @throws BoxRuntimeException If the type is unavailable.
	 */
	private static KeyStore empty( String type ) {
		try {
			KeyStore keyStore = KeyStore.getInstance( type );
			keyStore.load( null, null );
			return keyStore;
		} catch ( GeneralSecurityException | IOException e ) {
			throw new BoxRuntimeException( "Unable to create an in-memory [" + type + "] keystore", e );
		}
	}

	/**
	 * Turns the configured password into the character array the keystore API expects.
	 *
	 * @param password The configured password, which may be null or empty.
	 *
	 * @return The password characters, defaulting to {@link #DEFAULT_PASSWORD}.
	 */
	private static char[] toPassword( String password ) {
		return ( password == null || password.isEmpty() ? DEFAULT_PASSWORD : password ).toCharArray();
	}
}
