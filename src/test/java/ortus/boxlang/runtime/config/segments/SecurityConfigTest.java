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

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.net.ssl.ExternalTrustStore;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;

public class SecurityConfigTest {

	private SecurityConfig securityConfig;

	@BeforeEach
	public void setUp() {
		securityConfig = new SecurityConfig();
	}

	@Test
	public void testIsBIFDisallowed_AllowedBIF() {
		String bifName = "allowedBIF";
		assertTrue( securityConfig.isBIFAllowed( Key.of( bifName ) ) );
	}

	@Test
	public void testisBIFAllowed_DisallowedBIF() {
		String bifName = "disallowedBIF";
		securityConfig.disallowedBIFs.add( Key.of( bifName ) );
		assertThrows( SecurityException.class, () -> securityConfig.isBIFAllowed( Key.of( bifName ) ) );
	}

	@Test
	public void testisComponentAllowed_AllowedComponent() {
		String componentName = "allowedComponent";
		assertTrue( securityConfig.isComponentAllowed( Key.of( componentName ) ) );
	}

	@Test
	public void testisComponentAllowed_DisallowedComponent() {
		String componentName = "disallowedComponent";
		securityConfig.disallowedComponents.add( Key.of( componentName ) );
		assertThrows( SecurityException.class, () -> securityConfig.isComponentAllowed( Key.of( componentName ) ) );
	}

	@DisplayName( "Check if a class import is allowed" )
	@Test
	public void testIsImportDisallowed_AllowedImport() {
		String importName = "java.lang.Runnable";
		assertTrue( securityConfig.isClassAllowed( importName ) );
		// Verify it's in the allowedImportsLookup
		assertTrue( securityConfig.allowedImportsLookup.containsKey( importName ) );
	}

	@DisplayName( "Check if a class import is disallowed" )
	@Test
	public void testIsImportDisallowed_DisallowedImport() {
		String importName = "java\\.lang\\.String";
		securityConfig.disallowedImports.add( importName );
		assertThrows( SecurityException.class, () -> securityConfig.isClassAllowed( "java.lang.String" ) );
	}

	@DisplayName( "It uses a configured secret seed without reading or creating the seed file" )
	@Test
	void testConfiguredSecretSeedDoesNotAccessRuntime() {
		securityConfig.process( Struct.of( Key.secretSeed, "configured-seed" ) );

		assertTrue( securityConfig.getSecretSeed().equals( "configured-seed" ) );
	}

	/**
	 * Verifies the trust store defaults: the OS layer and the JVM default are on, no supplied store is
	 * configured, the managed store password is the documented default, and nothing is imported on first
	 * use.
	 */
	@DisplayName( "Trust store settings default to the documented values" )
	@Test
	void testTrustStoreDefaults() {
		assertThat( securityConfig.includeOSStore ).isTrue();
		assertThat( securityConfig.setJVMDefaultSSLContext ).isTrue();
		assertThat( securityConfig.externalStorePath ).isNull();
		assertThat( securityConfig.externalStorePassword ).isEqualTo( ExternalTrustStore.DEFAULT_PASSWORD );
		assertThat( securityConfig.storePassword ).isEqualTo( ExternalTrustStore.DEFAULT_PASSWORD );
		assertThat( securityConfig.importCertsFromHosts ).isEmpty();
	}

	/**
	 * Verifies that the supplied store's path and password are read from their nested block, and that the
	 * managed store's password is read flat from {@code trust}, since it has no path of its own.
	 */
	@DisplayName( "The supplied store block and the managed store password are read" )
	@Test
	void testExternalTrustStoreBlock() {
		securityConfig.process(
		    Struct.of(
		        Key.ssl, Struct.of(
		            Key.trust, Struct.of(
		                Key.externalStore, Struct.of(
		                    Key.path, "/opt/boxlang/corp-ca.p12",
		                    Key.password, "s3cret"
		                ),
		                Key.storePassword, "managedpass"
		            )
		        )
		    )
		);

		assertThat( securityConfig.externalStorePath ).isEqualTo( "/opt/boxlang/corp-ca.p12" );
		assertThat( securityConfig.externalStorePassword ).isEqualTo( "s3cret" );
		assertThat( securityConfig.storePassword ).isEqualTo( "managedpass" );
	}

	/**
	 * Verifies that the OS layer can be turned off and the JVM default context can be left alone, which
	 * is what an embedded deployment needs so its trust decisions stay local.
	 */
	@DisplayName( "The OS layer and the JVM default context are switchable" )
	@Test
	void testTrustStoreSwitches() {
		securityConfig.process(
		    Struct.of(
		        Key.ssl, Struct.of(
		            Key.trust, Struct.of( Key.includeOSStore, false ),
		            Key.setJVMDefaultSSLContext, false
		        )
		    )
		);

		assertThat( securityConfig.includeOSStore ).isFalse();
		assertThat( securityConfig.setJVMDefaultSSLContext ).isFalse();
	}

	/**
	 * Verifies that hosts to import from can be given as a JSON array, which is the documented form.
	 */
	@DisplayName( "Import hosts are read from an array" )
	@Test
	void testImportCertsFromHostsArray() {
		securityConfig.process(
		    Struct.of( Key.ssl, Struct.of(
		        Key.trust, Struct.of(
		            Key.importCertsFromHosts, List.of( "internal.corp", "internal.corp:8443" )
		        )
		    ) )
		);

		assertThat( securityConfig.importCertsFromHosts ).containsExactly( "internal.corp", "internal.corp:8443" ).inOrder();
	}

	/**
	 * Verifies that a single delimited string is also accepted, since the config helper allows it.
	 */
	@DisplayName( "Import hosts are read from a delimited string" )
	@Test
	void testImportCertsFromHostsString() {
		securityConfig.process(
		    Struct.of( Key.ssl, Struct.of( Key.trust, Struct.of( Key.importCertsFromHosts, "internal.corp,other.corp" ) ) )
		);

		assertThat( securityConfig.importCertsFromHosts ).containsExactly( "internal.corp", "other.corp" ).inOrder();
	}

	/**
	 * Verifies the shape of the settings: the store file sits in its own block under {@code trust}, the
	 * trust-wide switches sit alongside that block, and the context-wide switch sits one level up next
	 * to {@code trust} because it replaces the whole SSL context rather than just its trust side. Nothing
	 * leaks to the top level of the security segment, where a reader could not tell what it applied to.
	 */
	@DisplayName( "The store file, the trust switches and the context switch each sit at their own level" )
	@Test
	void testTrustStoreSettingsAreNested() {
		securityConfig.process(
		    Struct.of(
		        Key.ssl, Struct.of(
		            Key.trust, Struct.of(
		                Key.externalStore, Struct.of( Key.path, "/opt/boxlang/corp-ca.p12" ),
		                Key.storePassword, "managedpass",
		                Key.includeOSStore, false,
		                Key.importCertsFromHosts, List.of( "internal.corp" )
		            ),
		            Key.setJVMDefaultSSLContext, false
		        )
		    )
		);

		var asStruct = securityConfig.asStruct();

		// Nothing at the top level of the security segment.
		assertThat( asStruct.get( Key.includeOSStore ) ).isNull();
		assertThat( asStruct.get( Key.importCertsFromHosts ) ).isNull();
		assertThat( asStruct.get( Key.setJVMDefaultSSLContext ) ).isNull();

		IStruct ssl = asStruct.getAsStruct( Key.ssl );
		assertThat( ssl ).isNotNull();

		// The context-wide switch belongs to ssl, not to trust.
		assertThat( ssl.getAsBoolean( Key.setJVMDefaultSSLContext ) ).isFalse();

		IStruct trust = ssl.getAsStruct( Key.trust );
		assertThat( trust ).isNotNull();
		assertThat( trust.get( Key.setJVMDefaultSSLContext ) ).isNull();

		// The supplied store keeps its own block inside trust.
		IStruct externalStore = trust.getAsStruct( Key.externalStore );
		assertThat( externalStore.getAsString( Key.path ) ).isEqualTo( "/opt/boxlang/corp-ca.p12" );

		// The trust-wide switches are siblings of that block, not members of it.
		assertThat( trust.getAsString( Key.storePassword ) ).isEqualTo( "managedpass" );
		assertThat( trust.getAsBoolean( Key.includeOSStore ) ).isFalse();
		assertThat( trust.get( Key.importCertsFromHosts ) ).isNotNull();
		assertThat( externalStore.get( Key.includeOSStore ) ).isNull();
		assertThat( externalStore.get( Key.importCertsFromHosts ) ).isNull();
		assertThat( externalStore.get( Key.storePassword ) ).isNull();
	}

}
