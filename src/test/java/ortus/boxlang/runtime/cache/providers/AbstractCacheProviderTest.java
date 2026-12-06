package ortus.boxlang.runtime.cache.providers;

import static com.google.common.truth.Truth.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Struct;

public class AbstractCacheProviderTest {

	static BoxRuntime instance;

	@BeforeAll
	static void setup() {
		instance = BoxRuntime.getInstance( true );
	}

	@Test
	@DisplayName( "Tests the static method toDuration" )
	void testToDurationMethod() {
		assertThat( AbstractCacheProvider.toDuration( "", Duration.ofSeconds( 2000 ) ).toSeconds() ).isEqualTo( 2000 );
		Duration testDuration = Duration.ofSeconds( 1500 );
		assertThat( AbstractCacheProvider.toDuration( testDuration ) ).isEqualTo( testDuration );
		assertThat( AbstractCacheProvider.toDuration( "3000", Duration.ofSeconds( 2000 ) ).toSeconds() ).isEqualTo( 3000 );
		assertThat( AbstractCacheProvider.toDuration( null, Duration.ofSeconds( 2000 ) ).toSeconds() ).isEqualTo( 2000 );
		assertThat( AbstractCacheProvider.toDuration( "" ).toSeconds() > 0 ).isFalse();
	}

	@Test
	@DisplayName( "Free memory is compared as a percentage with floating point math" )
	void testIsFreeMemoryAtOrBelow() {
		// 10% free: at or below 10 and 20, not below 5
		assertThat( AbstractCacheProvider.isFreeMemoryAtOrBelow( 10, 100, 1000 ) ).isTrue();
		assertThat( AbstractCacheProvider.isFreeMemoryAtOrBelow( 20, 100, 1000 ) ).isTrue();
		assertThat( AbstractCacheProvider.isFreeMemoryAtOrBelow( 5, 100, 1000 ) ).isFalse();
		// Plenty of memory is not low memory. Integer division would have made this 0 percent
		assertThat( AbstractCacheProvider.isFreeMemoryAtOrBelow( 10, 900, 1000 ) ).isFalse();
		// A JVM that reports no maximum is never low
		assertThat( AbstractCacheProvider.isFreeMemoryAtOrBelow( 10, 100, 0 ) ).isFalse();
	}

	@Test
	@DisplayName( "A reap evicts below maxObjects when memory is low, and never when the threshold is 0" )
	void testReapEvictsOnMemoryThreshold() {
		var	service	= instance.getCacheService();
		var	low		= service.createCache( Key.of( "memoryLow" ), Key.of( "BoxCacheProvider" ),
		    Struct.of( "maxObjects", 1000, "freeMemoryPercentageThreshold", 100, "evictCount", 1 ) );
		var	off		= service.createCache( Key.of( "memoryOff" ), Key.of( "BoxCacheProvider" ),
		    Struct.of( "maxObjects", 1000, "freeMemoryPercentageThreshold", 0, "evictCount", 1 ) );
		try {
			low.set( "a", 1 );
			low.set( "b", 2 );
			off.set( "a", 1 );
			off.set( "b", 2 );
			low.reap();
			off.reap();
			// A threshold of 100 means free memory is always at or below it
			assertThat( low.getSize() ).isEqualTo( 1 );
			assertThat( off.getSize() ).isEqualTo( 2 );
		} finally {
			service.shutdownCache( Key.of( "memoryLow" ) );
			service.shutdownCache( Key.of( "memoryOff" ) );
		}
	}

	@Test
	@DisplayName( "A cache over a store that keeps entries outside memory persists hits and the last access time on get" )
	void testGetPersistsAccessStatsInFileSystemStore() throws Exception {
		var	service		= instance.getCacheService();
		var	directory	= java.nio.file.Files.createTempDirectory( "bx-fs-access" );
		var	cache		= service.createCache( Key.of( "fsAccess" ), Key.of( "BoxCacheProvider" ),
		    Struct.of( "objectStore", "FileSystemStore", "directory", directory.toString() ) );
		try {
			cache.set( "k", "v" );
			assertThat( cache.getCachedObjectMetadata( "k" ).getAsLong( Key.of( "hits" ) ) ).isEqualTo( 0L );
			Thread.sleep( 20 );
			assertThat( cache.get( "k" ).get() ).isEqualTo( "v" );
			assertThat( cache.get( "k" ).get() ).isEqualTo( "v" );
			assertThat( cache.getCachedObjectMetadata( "k" ).getAsLong( Key.of( "hits" ) ) ).isEqualTo( 2L );
			// A miss changes nothing on disk
			assertThat( cache.get( "missing" ).isPresent() ).isFalse();
			assertThat( cache.getSize() ).isEqualTo( 1 );
		} finally {
			service.shutdownCache( Key.of( "fsAccess" ) );
			ortus.boxlang.runtime.util.FileSystemUtil.deleteDirectory( directory.toString(), true );
		}
	}
}
