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
package ortus.boxlang.runtime.cache.providers;

import static com.google.common.truth.Truth.assertThat;

import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.async.executors.BoxExecutor;
import ortus.boxlang.runtime.cache.filters.WildcardFilter;
import ortus.boxlang.runtime.config.segments.CacheConfig;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.AsyncService;
import ortus.boxlang.runtime.services.AsyncService.ExecutorType;
import ortus.boxlang.runtime.services.CacheService;
import ortus.boxlang.runtime.types.IStruct;

public class BoxCacheProviderTest {

	static BoxRuntime		instance;
	static BoxCacheProvider	boxCache;
	static CacheConfig		config			= new CacheConfig();
	static CacheService		cacheService	= Mockito.mock( CacheService.class );
	static BoxExecutor		boxExecutor		= AsyncService.buildExecutor( "tests", ExecutorType.SCHEDULED, 20 );

	@BeforeAll
	static void setup() {
		instance = BoxRuntime.getInstance( true );
		Mockito.when( cacheService.getTaskScheduler() ).thenReturn( boxExecutor );
		Mockito.when( cacheService.getRuntime() ).thenReturn( instance );

		boxCache = new BoxCacheProvider();
		boxCache.configure( cacheService, config );
	}

	@AfterAll
	static void tearDown() {
		boxCache.shutdown();
	}

	@BeforeEach
	void reset() {
		boxCache.clearAll();
		boxCache.getStats().reset();
	}

	@Test
	@DisplayName( "When creating a BoxCacheProvider, it should have initial properties set" )
	void testBoxCacheProviderInitialization() {
		assertThat( boxCache ).isNotNull();
		assertThat( boxCache.isEnabled() ).isTrue();
		assertThat( boxCache.isReportingEnabled() ).isTrue();
		assertThat( boxCache.getObjectStore() ).isNotNull();
		assertThat( boxCache.getConfig() ).isNotNull();
		assertThat( boxCache.getStats() ).isNotNull();
		assertThat( boxCache.getReapingFuture() ).isNotNull();
		assertThat( boxCache.getReapingFuture().isDone() ).isFalse();
		assertThat( boxCache.getName().getName() ).isEqualTo( "default" );
		assertThat( boxCache.getObjectStore().getName() ).isEqualTo( "ConcurrentStore" );
	}

	@Test
	@DisplayName( "Shutdown cancels the reaping future" )
	void testShutdownCancelsReaper() {
		BoxCacheProvider cache = new BoxCacheProvider();
		cache.configure( cacheService, new CacheConfig( Key.of( "shutdown-reaper-test" ) ) );
		assertThat( cache.getReapingFuture() ).isNotNull();
		assertThat( cache.getReapingFuture().isCancelled() ).isFalse();

		cache.shutdown();

		assertThat( cache.getReapingFuture().isCancelled() ).isTrue();
		assertThat( cache.isEnabled() ).isFalse();
	}

	@Test
	@DisplayName( "Get the cache store metdata key map" )
	void testGetCacheStoreMetadataKeyMap() {
		assertThat( boxCache.getStoreMetadataKeyMap() ).isNotNull();
		assertThat( boxCache.getStoreMetadataKeyMap().size() ).isEqualTo( 9 );
	}

	@Test
	@DisplayName( "Get the cache store metadata report" )
	void testGetCacheStoreMetadataReport() {
		// Store 2 cache items
		boxCache.set( "key1", "value1" );
		boxCache.set( "key2", "value2" );

		// Get the metadata report
		var metadataReport = boxCache.getStoreMetadataReport();

		// Verify that it contains an entry for each entry in the cache
		assertThat( metadataReport.get( "key1" ) ).isNotNull();
		assertThat( metadataReport.get( "key2" ) ).isNotNull();
	}

	@Test
	@DisplayName( "Get the cache store metadata report for a specific key" )
	void testGetCachedObjectMetadata() {
		boxCache.set( "key1", "testing" );
		var results = boxCache.getCachedObjectMetadata( "key1" );
		assertThat( results ).isNotNull();
		assertThat( results.get( "hits" ) ).isEqualTo( 0 );
	}

	@Test
	@DisplayName( "It can clear all cache items with a filter" )
	void testClearAllWithFilter() {
		boxCache.set( "testKey", "test" );
		boxCache.set( "testKey2", "test" );
		boxCache.set( "key3", "test" );

		boxCache.clearAll( new WildcardFilter( "testKe*" ) );

		assertThat( boxCache.lookup( "testKey" ) ).isFalse();
		assertThat( boxCache.lookup( "testKey2" ) ).isFalse();
	}

	@Test
	@DisplayName( "It can clear specific cache items" )
	void testClear() {
		boxCache.set( "testKey", "test" );
		assertThat( boxCache.lookup( "testKey" ) ).isTrue();
		boxCache.clear( "testKey" );
		assertThat( boxCache.lookup( "testKey" ) ).isFalse();
	}

	@Test
	@DisplayName( "It can clear cache items by prefix" )
	void testClearByPrefix() {
		boxCache.set( "testKey", "test" );
		assertThat( boxCache.lookup( "testKey" ) ).isTrue();
		boxCache.clearByPrefix( List.of( "test" ), 10 );
		assertThat( boxCache.lookup( "testKey" ) ).isFalse();
	}

	@Test
	@DisplayName( "It can clear multiple cache items" )
	void testClearMultiple() {
		boxCache.set( "testKey", "test" );
		boxCache.set( "testKey2", "test" );
		assertThat( boxCache.lookup( "testKey" ) ).isTrue();
		assertThat( boxCache.lookup( "testKey2" ) ).isTrue();
		boxCache.clear( "testKey", "testKey2" );
		assertThat( boxCache.lookup( "testKey" ) ).isFalse();
		assertThat( boxCache.lookup( "testKey2" ) ).isFalse();
	}

	@Test
	@DisplayName( "It can get all keys in the cache" )
	void testGetKeys() {
		boxCache.set( "testKey", "test" );
		boxCache.set( "testKey2", "test" );

		assertThat( boxCache.getKeys() ).containsAtLeast( "testKey", "testKey2" );
	}

	@Test
	@DisplayName( "It can get all keys in the cache using a key filter" )
	void testGetKeysWithFilter() {
		boxCache.set( "testKey", "test" );
		boxCache.set( "testKey2", "test" );
		boxCache.set( "key3", "test" );

		assertThat( boxCache.getKeys( new WildcardFilter( "testKe*" ) ).size() ).isEqualTo( 2 );
	}

	@Test
	@DisplayName( "It can get a key stream from the cache" )
	void testGetKeyStream() {
		boxCache.set( "testKey", "test" );
		boxCache.set( "testKey2", "test" );

		assertThat( boxCache.getKeysStream() ).isNotNull();
	}

	@Test
	@DisplayName( "It can get a key stream with a cache filter from the cache" )
	void testGetKeyStreamWithFilter() {
		boxCache.set( "testKey", "test" );
		boxCache.set( "testKey2", "test" );
		boxCache.set( "asdfsd1", "test" );
		boxCache.set( "asdfsd2", "test" );

		var test = boxCache
		    .getKeysStream( new WildcardFilter( "testKe*" ) )
		    .count();
		assertThat( test ).isEqualTo( 2 );
	}

	@Test
	@DisplayName( "It can lookup for cache keys" )
	void testLookup() {
		boxCache.set( "testKey", "test" );
		assertThat( boxCache.lookup( "testKey" ) ).isTrue();
		assertThat( boxCache.lookup( "bogusmasterkey" ) ).isFalse();
	}

	@Test
	@DisplayName( "It can lookup for multiple cache keys" )
	void testLookupMultiple() {
		boxCache.set( "testKey", "test" );
		boxCache.set( "testKey2", "test" );

		var results = boxCache.lookup( "testKey", "testKey2" );

		assertThat( results.size() ).isEqualTo( 2 );
		assertThat( results.getAsBoolean( Key.of( "testKey" ) ) ).isTrue();
		assertThat( results.getAsBoolean( Key.of( "testKey2" ) ) ).isTrue();
	}

	@Test
	@DisplayName( "It can lookup for multiple cache keys with a filter" )
	void testLookupMultipleWithFilter() {
		boxCache.set( "testKey", "test" );
		boxCache.set( "testKey2", "test" );
		boxCache.set( "asdfsd1", "test" );
		boxCache.set( "asdfsd2", "test" );

		var results = boxCache.lookup( new WildcardFilter( "testKe*" ) );

		assertThat( results.size() ).isEqualTo( 2 );
		assertThat( results.getAsBoolean( Key.of( "testKey" ) ) ).isTrue();
		assertThat( results.getAsBoolean( Key.of( "testKey2" ) ) ).isTrue();
	}

	@Test
	@DisplayName( "It can get a cache item with stats" )
	void testGet() {
		boxCache.set( "testKey", "test" );
		assertThat( boxCache.get( "testKey" ).get() ).isEqualTo( "test" );
		assertThat( boxCache.getStats().misses() ).isEqualTo( 0 );
		// Invalid one
		assertThat( boxCache.get( "bogusKey" ).isPresent() ).isFalse();
		assertThat( boxCache.getStats().hits() ).isEqualTo( 1 );
		assertThat( boxCache.getStats().misses() ).isEqualTo( 1 );
	}

	@Test
	@DisplayName( "It can get multiple cache items" )
	void testGetMultiple() {
		boxCache.set( "testKey", "test" );
		boxCache.set( "testKey2", "test" );

		IStruct results = boxCache.get( "testKey", "testKey2" );

		assertThat( results.size() ).isEqualTo( 2 );
		assertThat( results.getAsAttempt( Key.of( "testKey" ) ).get() ).isEqualTo( "test" );
		assertThat( results.getAsAttempt( Key.of( "testKey2" ) ).get() ).isEqualTo( "test" );
	}

	@Test
	@DisplayName( "It can get multiple cache items with a filter" )
	void testGetMultipleWithFilter() {
		boxCache.set( "testKey", "test" );
		boxCache.set( "testKey2", "test" );
		boxCache.set( "asdfsd1", "test" );
		boxCache.set( "asdfsd2", "test" );

		IStruct results = boxCache.get( new WildcardFilter( "testKe*" ) );

		assertThat( results.getAsAttempt( Key.of( "testKey" ) ).get() ).isEqualTo( "test" );
		assertThat( results.getAsAttempt( Key.of( "testKey2" ) ).get() ).isEqualTo( "test" );
	}

	@Test
	@DisplayName( "It can do getOrSet() operations" )
	void testGetOrSet() {
		// Clear just in case
		boxCache.clear( "testKey" );
		assertThat( boxCache.getOrSet( "testKey", () -> "test" ) ).isEqualTo( "test" );
		// Lookkup test
		assertThat( boxCache.lookup( "testKey" ) ).isTrue();
		assertThat( boxCache.getOrSet( "testKey", () -> "test" ) ).isEqualTo( "test" );
	}

	@Test
	@DisplayName( "It can do getOrSet() operations with a timeout" )
	void testGetOrSetWithTimeout() throws InterruptedException {
		// Clear just in case
		boxCache.clear( "testKey" );
		assertThat( boxCache.getOrSet( "testKey", () -> "test", 1 ) ).isEqualTo( "test" );
		Thread.sleep( 3000 );
		System.out.println( boxCache.lookup( "testKey" ) );
		System.out.println( boxCache.get( "testKey" ) );
	}

	@Test
	@DisplayName( "It can set with timeout and lastaccesstimeouts as empty strings and ues the defaults" )
	void testSetWithTimeouts() {
		boxCache.set( "testKey", "test", "", "" );
		assertThat( boxCache.lookup( "testKey" ) ).isTrue();
		assertThat( boxCache.get( "testKey" ).get() ).isEqualTo( "test" );
	}

	@Test
	@DisplayName( "It updates the per-entry hits metadata when calling get()" )
	void testGetUpdatesHitsMetadata() {
		boxCache.set( "testKey", "test" );
		assertThat( boxCache.getCachedObjectMetadata( "testKey" ).get( "hits" ) ).isEqualTo( 0L );

		boxCache.get( "testKey" );
		boxCache.get( "testKey" );
		boxCache.get( "testKey" );

		assertThat( boxCache.getCachedObjectMetadata( "testKey" ).get( "hits" ) ).isEqualTo( 3L );
	}

	@Test
	@DisplayName( "It updates the per-entry lastAccessed metadata when calling get()" )
	void testGetUpdatesLastAccessedMetadata() throws InterruptedException {
		boxCache.set( "testKey", "test" );
		var originalLastAccessed = boxCache.getCachedObjectMetadata( "testKey" ).get( "lastAccessed" );

		// Ensure the clock moves forward before the next access
		Thread.sleep( 10 );
		boxCache.get( "testKey" );

		var updatedLastAccessed = boxCache.getCachedObjectMetadata( "testKey" ).get( "lastAccessed" );
		assertThat( updatedLastAccessed ).isNotEqualTo( originalLastAccessed );
	}

	@Test
	@DisplayName( "It does not update hits metadata when using quiet lookup/metadata accessors" )
	void testQuietAccessorsDoNotUpdateHits() {
		boxCache.set( "testKey", "test" );

		// None of these should be tracked as a "hit" on the entry
		boxCache.getCachedObjectMetadata( "testKey" );
		boxCache.getQuiet( "testKey" );
		boxCache.lookupQuiet( "testKey" );
		boxCache.getCacheEntry( "testKey" );
		boxCache.lookup( "testKey" );

		assertThat( boxCache.getCachedObjectMetadata( "testKey" ).get( "hits" ) ).isEqualTo( 0L );
	}

	@Test
	@DisplayName( "The stats report the live number of entries" )
	void testStatsObjectCount() {
		assertThat( boxCache.getStats().objectCount() ).isEqualTo( 0 );

		boxCache.set( "one", 1 );
		boxCache.set( "two", 2 );

		assertThat( boxCache.getStats().objectCount() ).isEqualTo( 2 );
		assertThat( boxCache.getStats().toStruct().get( Key.of( "objectCount" ) ) ).isEqualTo( 2 );

		boxCache.clear( "one" );

		assertThat( boxCache.getStats().objectCount() ).isEqualTo( 1 );
	}

	@Test
	@DisplayName( "The stats count an expired entry until it is removed, without counting a hit or a miss" )
	void testStatsExpiredCount() throws InterruptedException {
		boxCache.set( "fresh", "v" );
		boxCache.set( "stale", "v", 1 );
		assertThat( boxCache.getStats().expiredCount() ).isEqualTo( 0 );

		Thread.sleep( 1300 );

		assertThat( boxCache.getStats().expiredCount() ).isEqualTo( 1 );
		assertThat( boxCache.getStats().objectCount() ).isEqualTo( 2 );
		assertThat( boxCache.getStats().hits() ).isEqualTo( 0L );
		assertThat( boxCache.getStats().misses() ).isEqualTo( 0L );

		boxCache.reap();

		assertThat( boxCache.getStats().expiredCount() ).isEqualTo( 0 );
		assertThat( boxCache.getStats().objectCount() ).isEqualTo( 1 );
	}
}
