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
package ortus.boxlang.runtime.config.segments;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.config.util.PropertyHelper;
import ortus.boxlang.runtime.net.ssl.ExternalTrustStore;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.util.EncryptionUtil;

/**
 * The SecurityConfig class is a configuration segment that is used to define the security settings for the BoxLang runtime.
 */
public class SecurityConfig implements IConfigSegment {

	/**
	 * A flag indicating whether the server system scope should be populated.
	 */
	public boolean				populateServerSystemScope			= true;

	/**
	 * The algorithm used to encrypt configuration secrets with the runtime seed.
	 */
	public String				secretAlgorithm						= EncryptionUtil.DEFAULT_ENCRYPTION_ALGORITHM;

	/**
	 * The runtime seed used to encrypt configuration secrets.
	 */
	private String				secretSeed;

	/**
	 * A list of disallowed imports for the runtime
	 * These are a list of regular expressions that are used to match against the import statements in the code
	 * Ex: "disallowedImports": ["java\\.lang\\.(ProcessBuilder|Reflect", "java\\.io\\.(File|FileWriter)"]
	 */
	public Set<String>			disallowedImports					= new HashSet<>();

	/**
	 * Disallowed BIFs in the runtime
	 * Ex: "disallowedBifs": ["createObject", "systemExecute"]
	 */
	public Set<Key>				disallowedBIFs						= new HashSet<>();

	/**
	 * Disallowed Components in the runtime
	 * Ex: "disallowedComponents": [ "execute", "http" ]
	 */
	public Set<Key>				disallowedComponents				= new HashSet<>();

	/**
	 * File extensions which are disallowed for file operations. The allowed array overrides any items in the disallow list.
	 */
	public List<String>			allowedFileOperationExtensions		= new ArrayList<>();
	public List<String>			disallowedFileOperationExtensions	= new ArrayList<>();

	/**
	 * The path of the store file the operator supplies. Null when none is supplied, in which case that
	 * source simply contributes nothing. BoxLang never writes to this file.
	 */
	public String				externalStorePath					= null;

	/**
	 * The password of the supplied store file. Unused when it holds a plain certificate rather than a
	 * keystore.
	 */
	public String				externalStorePassword				= ExternalTrustStore.DEFAULT_PASSWORD;

	/**
	 * The password of the store BoxLang manages. That store holds everything BoxLang adds, whether by
	 * asking it to install a certificate or by importing one from a host. It lives at a fixed location
	 * under the runtime home and is created on the first write.
	 */
	public String				storePassword						= ExternalTrustStore.DEFAULT_PASSWORD;

	/**
	 * Whether the operating system trust store is added to the lookup chain. Its contents are only
	 * read once something actually needs them.
	 */
	public boolean				includeOSStore						= true;

	/**
	 * Whether the SSL context built from this configuration is also installed as the JVM-wide default,
	 * so libraries BoxLang does not drive have a chance to pick it up. It replaces the whole default
	 * context, not just its trust side. Turn this off when BoxLang shares a JVM with other applications
	 * whose trust should not change.
	 */
	public boolean				setJVMDefaultSSLContext				= true;

	/**
	 * Hosts whose certificate chains are imported into the trust store on first use.
	 */
	public List<String>			importCertsFromHosts				= new ArrayList<>();

	/**
	 * --------------------------------------------------------------------------
	 * Private Properties
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Maps of allowed BIFs so lookups get faster as we go
	 */
	public Map<String, Boolean>	allowedImportsLookup				= new ConcurrentHashMap<>();

	/**
	 * --------------------------------------------------------------------------
	 * Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Default empty constructor
	 */
	public SecurityConfig() {
		// Default all things
	}

	/**
	 * Gets the base key algorithm from the configured cipher transformation.
	 * Cipher transformations may include a mode and padding, such as {@code AES/GCM/NoPadding}, but the key generator accepts only the base algorithm ({@code AES}).
	 *
	 * @return The base algorithm used to generate the runtime seed.
	 */
	private String getSecretKeyAlgorithm() {
		// KeyGenerator accepts AES, not a complete transformation such as AES/GCM/NoPadding.
		return this.secretAlgorithm.split( "/", 2 )[ 0 ];
	}

	/**
	 * Gets the runtime seed used to encrypt configuration secrets.
	 *
	 * @return The Base64-encoded runtime seed.
	 */
	public String getSecretSeed() {
		if ( this.secretSeed == null ) {
			synchronized ( this ) {
				if ( this.secretSeed == null ) {
					this.secretSeed = readOrCreateSecretSeed();
				}
			}
		}
		return this.secretSeed;
	}

	/**
	 * Reads the runtime seed from disk, creating it with the configured algorithm when missing.
	 *
	 * @return The Base64-encoded runtime seed.
	 */
	private String readOrCreateSecretSeed() {
		Path	seedDirectory	= BoxRuntime.getInstance().getRuntimeHome().resolve( "config" );
		Path	seedPath		= seedDirectory.resolve( ".seed" );
		try {
			Files.createDirectories( seedDirectory );
			if ( Files.notExists( seedPath ) ) {
				Files.writeString( seedPath, EncryptionUtil.convertSecretKeyToString( EncryptionUtil.generateKey( getSecretKeyAlgorithm() ) ),
				    StandardCharsets.UTF_8 );
			}
			return Files.readString( seedPath ).trim();
		} catch ( IOException e ) {
			throw new BoxRuntimeException( "Could not read runtime home seed file", e );
		}
	}

	/**
	 * Ensure seed file on disk. This only exists for a backwards compat stopgap for bx-plus
	 * 
	 * TODO: remove this methods, once the call to it in BoxRuntime is removed.
	 */
	public void ensureSeedFile() {
		readOrCreateSecretSeed();
	}

	/**
	 * This function takes in the name of a BIF to test if it is disallowed.
	 * The search is case-insensitive.
	 * If it's disallowed, it will throw a SecurityException, else it will return true
	 */
	public boolean isBIFAllowed( Key name ) {
		if ( this.disallowedBIFs.isEmpty() ) {
			// All BIFs are allowed
			return true;
		}

		// Check if it's disallowed
		if ( this.disallowedBIFs.contains( name ) ) {
			throw new SecurityException( "The BIF '" + name + "' is disallowed, please check your security configuration in the language configuration file." );
		}
		return true;
	}

	/**
	 * This function takes in the name of a BIF to test if it is disallowed.
	 * The search is case-insensitive.
	 * If it's disallowed, it will throw a SecurityException, else it will return true
	 * 
	 * Deprecated: Use isBIFAllowed( Key name ) instead
	 */
	@Deprecated
	public boolean isBIFAllowed( String name ) {
		return isBIFAllowed( Key.of( name ) );
	}

	/**
	 * This function takes in the name of a Component to test if it is disallowed.
	 * The search is case-insensitive.
	 * If it's disallowed, it will throw a SecurityException, else it will return true
	 */
	public boolean isComponentAllowed( Key name ) {
		// Check if it's disallowed
		if ( this.disallowedComponents.contains( name ) ) {
			throw new SecurityException(
			    "The Component '" + name + "' is disallowed, please check your security configuration in the language configuration file." );
		}
		return true;
	}

	/**
	 * This function takes in the name of a Component to test if it is disallowed.
	 * The search is case-insensitive.
	 * If it's disallowed, it will throw a SecurityException, else it will return true
	 * 
	 * Deprecated: Use isComponentAllowed( Key name ) instead
	 */
	@Deprecated
	public boolean isComponentAllowed( String name ) {
		return isComponentAllowed( Key.of( name ) );
	}

	/**
	 * This function takes in a fully qualified class name and tests if it is disallowed.
	 * The search is case-insensitive.
	 * If it's disallowed, it will throw a SecurityException, else it will return true
	 */
	public boolean isClassAllowed( String name ) {
		// Is it allowed already?
		if ( this.allowedImportsLookup.containsKey( name ) ) {
			return true;
		}
		// Check if it's disallowed
		if ( this.disallowedImports
		    .stream()
		    .anyMatch( name::matches ) ) {
			throw new SecurityException(
			    "The class '" + name + "' is disallowed, please check your security configuration in the language configuration file." );
		}
		// Add it
		this.allowedImportsLookup.put( name, true );
		return true;
	}

	/**
	 * Processes the configuration struct. Each segment is processed individually from the initial configuration struct.
	 *
	 * @param config the configuration struct
	 *
	 * @return the configuration
	 */
	@Override
	public IConfigSegment process( IStruct config ) {
		PropertyHelper.processListToSet( config, Key.disallowedImports, this.disallowedImports );
		PropertyHelper.processListToSetKey( config, Key.disallowedBIFs, this.disallowedBIFs );
		PropertyHelper.processListToSetKey( config, Key.disallowedComponents, this.disallowedComponents );
		PropertyHelper.processStringOrArrayToList( config, Key.allowedFileOperationExtensions, this.allowedFileOperationExtensions );
		PropertyHelper.processStringOrArrayToList( config, Key.disallowedFileOperationExtensions, this.disallowedFileOperationExtensions );
		this.populateServerSystemScope	= PropertyHelper.processBoolean( config, Key.populateServerSystemScope, this.populateServerSystemScope );
		this.secretAlgorithm			= PropertyHelper.processString( config, Key.secretAlgorithm, this.secretAlgorithm );
		var tmp = PropertyHelper.processString( config, Key.secretSeed, this.secretSeed );
		if ( tmp != null && !tmp.isEmpty() ) {
			this.secretSeed = tmp;
		}

		// SSL trust settings live under "ssl": the trust concerns are grouped under "trust", and the
		// context-wide switch sits alongside them because it replaces the whole context, not just trust.
		IStruct	ssl				= PropertyHelper.processToStruct( config, Key.ssl );
		IStruct	trust			= PropertyHelper.processToStruct( ssl, Key.trust );
		IStruct	externalStore	= PropertyHelper.processToStruct( trust, Key.externalStore );

		this.externalStorePath		= PropertyHelper.processString( externalStore, Key.path, this.externalStorePath );
		this.externalStorePassword	= PropertyHelper.processString( externalStore, Key.password, this.externalStorePassword );
		this.storePassword			= PropertyHelper.processString( trust, Key.storePassword, this.storePassword );
		this.includeOSStore			= PropertyHelper.processBoolean( trust, Key.includeOSStore, this.includeOSStore );
		PropertyHelper.processStringOrArrayToList( trust, Key.importCertsFromHosts, this.importCertsFromHosts );
		this.setJVMDefaultSSLContext = PropertyHelper.processBoolean( ssl, Key.setJVMDefaultSSLContext, this.setJVMDefaultSSLContext );

		return this;
	}

	/**
	 * @inheritDoc
	 */
	@Override
	public IStruct asStruct() {
		return Struct.ofNonConcurrent(
		    Key.allowedFileOperationExtensions, Array.fromList( this.allowedFileOperationExtensions ),
		    Key.disallowedImports, this.disallowedImports,
		    Key.disallowedBIFs, this.disallowedBIFs,
		    Key.disallowedComponents, this.disallowedComponents,
		    Key.disallowedFileOperationExtensions, Array.fromList( this.disallowedFileOperationExtensions ),
		    Key.secretAlgorithm, this.secretAlgorithm,
		    Key.populateServerSystemScope, this.populateServerSystemScope,
		    Key.ssl, Struct.ofNonConcurrent(
		        Key.trust, Struct.ofNonConcurrent(
		            Key.externalStore, Struct.ofNonConcurrent(
		                Key.path, this.externalStorePath,
		                Key.password, this.externalStorePassword
		            ),
		            Key.storePassword, this.storePassword,
		            Key.includeOSStore, this.includeOSStore,
		            Key.importCertsFromHosts, Array.fromList( this.importCertsFromHosts )
		        ),
		        Key.setJVMDefaultSSLContext, this.setJVMDefaultSSLContext
		    )
		);
	}

}
