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
package ortus.boxlang.runtime.services;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.cache.providers.BoxCacheProvider;
import ortus.boxlang.runtime.cache.providers.ICacheProvider;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

public class CacheServiceTest {

	CacheService	service;
	BoxRuntime		runtime;

	@BeforeEach
	public void setupBeforeEach() {
		runtime	= BoxRuntime.getInstance( false );
		service	= runtime.getCacheService();
	}

	/**
	 * Run shutdown code after each test
	 */
	@AfterEach
	public void tearDown() {
	}

	@DisplayName( "Test it can get an instance of the service" )
	@Test
	void testItCanGetInstance() {
		assertThat( service ).isNotNull();
	}

	@DisplayName( "clearAllCaches empties every registered cache" )
	@Test
	void testClearAllCachesEmptiesEveryCache() {
		String			firstName	= "clearAll-" + UUID.randomUUID();
		String			secondName	= "clearAll-" + UUID.randomUUID();
		ICacheProvider	first		= service.createCache( firstName, "BoxCacheProvider", new Struct() );
		ICacheProvider	second		= service.createCache( secondName, "BoxCacheProvider", new Struct() );
		try {
			first.set( "a", 1 );
			first.set( "b", 2 );
			second.set( "c", 3 );
			assertThat( first.getSize() ).isEqualTo( 2 );

			service.clearAllCaches();

			assertThat( first.getSize() ).isEqualTo( 0 );
			assertThat( second.getSize() ).isEqualTo( 0 );
			assertThat( first.lookup( "a" ) ).isFalse();
		} finally {
			service.shutdownCache( ortus.boxlang.runtime.scopes.Key.of( firstName ) );
			service.shutdownCache( ortus.boxlang.runtime.scopes.Key.of( secondName ) );
		}
	}

	@DisplayName( "The core provider is listed, found and loadable by name" )
	@Test
	void testCoreProviderIsRegistered() {
		assertThat( service.getRegisteredProviders() ).contains( "BoxCacheProvider" );
		assertThat( service.hasProvider( "BoxCacheProvider" ) ).isTrue();
		assertThat( service.hasProvider( "boxcacheprovider" ) ).isTrue();
		assertThat( service.hasProvider( "BoxCache" ) ).isTrue();
		assertThat( service.hasProvider( "NoSuchProvider" ) ).isFalse();
		assertThat( service.getProvider( "BoxCacheProvider" ) ).isEqualTo( BoxCacheProvider.class );
	}

	@DisplayName( "A custom provider is listed next to the core provider" )
	@Test
	void testCustomProviderIsListedWithCore() {
		String name = "CustomProvider" + UUID.randomUUID().toString().replace( "-", "" );
		service.registerProvider( name, BoxCacheProvider.class );
		try {
			assertThat( service.getRegisteredProviders() ).contains( name );
			assertThat( service.getRegisteredProviders() ).contains( "BoxCacheProvider" );
			assertThat( service.hasProvider( name ) ).isTrue();
		} finally {
			service.removeProvider( name );
		}
		assertThat( service.hasProvider( name ) ).isFalse();
	}

	@DisplayName( "A custom provider cannot take the name of a core provider" )
	@Test
	void testCustomProviderCannotShadowCore() {
		BoxRuntimeException e = assertThrows( BoxRuntimeException.class, () -> service.registerProvider( "BoxCacheProvider", BoxCacheProvider.class ) );
		assertThat( e.getMessage() ).contains( "already exists" );
	}

	@DisplayName( "The unknown provider error lists the providers that exist" )
	@Test
	void testUnknownProviderErrorListsCoreProviders() {
		BoxRuntimeException e = assertThrows( BoxRuntimeException.class, () -> service.createCache( "x" + UUID.randomUUID(), "NoSuchProvider", new Struct() ) );
		assertThat( e.getMessage() ).contains( "NoSuchProvider" );
		assertThat( e.getMessage() ).contains( "BoxCacheProvider" );
	}

	@DisplayName( "clearAllCaches clears the other caches when one of them cannot be cleared" )
	@Test
	void testClearAllCachesSurvivesABrokenCache() throws java.io.IOException {
		java.nio.file.Path	directory	= java.nio.file.Files.createTempDirectory( "clearAllBroken" );
		String				brokenName	= "clearAllBroken-" + UUID.randomUUID();
		String				healthyName	= "clearAllHealthy-" + UUID.randomUUID();
		ICacheProvider		broken		= service.createCache( brokenName, "BoxCacheProvider",
		    Struct.of( "objectStore", "FileSystemStore", "directory", directory.toString() ) );
		ICacheProvider		healthy		= service.createCache( healthyName, "BoxCacheProvider", new Struct() );
		try {
			healthy.set( "a", 1 );
			// The directory vanishes, so the file store can no longer be cleaned
			org.apache.commons.io.FileUtils.deleteDirectory( directory.toFile() );

			service.clearAllCaches();

			assertThat( healthy.getSize() ).isEqualTo( 0 );
		} finally {
			service.shutdownCache( ortus.boxlang.runtime.scopes.Key.of( healthyName ) );
			try {
				service.shutdownCache( ortus.boxlang.runtime.scopes.Key.of( brokenName ) );
			} catch ( Exception ignored ) {
				// the broken cache may fail to shut down too
			}
		}
	}
}
