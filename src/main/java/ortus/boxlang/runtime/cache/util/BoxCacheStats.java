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
package ortus.boxlang.runtime.cache.util;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

import ortus.boxlang.runtime.cache.providers.ICacheProvider;
import ortus.boxlang.runtime.cache.store.IObjectStore;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;

public class BoxCacheStats implements ICacheStats {

	/**
	 * --------------------------------------------------------------------------
	 * Private Properties
	 * --------------------------------------------------------------------------
	 */
	private AtomicLong				garbageCollections;
	private AtomicLong				evictionCount;
	private AtomicLong				hits;
	private AtomicLong				misses;
	private Instant					lastReapDatetime;
	private AtomicLong				reapCount;
	private Instant					started;
	private long					size;

	/**
	 * The provider whose store is counted for the live statistics, or null for a stats object that has no cache behind it
	 */
	private final ICacheProvider	provider;

	/**
	 * Constructor for stats that have no cache behind them: the live counts are always 0
	 */
	public BoxCacheStats() {
		this( null );
	}

	/**
	 * Constructor
	 *
	 * @param provider The provider that owns these stats. Its store is read for {@link #objectCount()} and {@link #expiredCount()}
	 */
	public BoxCacheStats( ICacheProvider provider ) {
		this.provider = provider;
		reset();
	}

	/**
	 * --------------------------------------------------------------------------
	 * Public Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Record an eviction hit
	 */
	public ICacheStats recordEviction() {
		this.evictionCount.incrementAndGet();
		return this;
	}

	/**
	 * Record a cache hit
	 */
	public ICacheStats recordHit() {
		this.hits.incrementAndGet();
		return this;
	}

	/**
	 * Record a cache miss
	 */
	public ICacheStats recordMiss() {
		this.misses.incrementAndGet();
		return this;
	}

	/**
	 * Record a cache garbage collection
	 */
	public ICacheStats recordGCHit() {
		this.garbageCollections.incrementAndGet();
		return this;
	}

	/**
	 * Record a cache reap
	 */
	public ICacheStats recordReap() {
		this.reapCount.incrementAndGet();
		this.lastReapDatetime = Instant.now();
		return this;
	}

	/**
	 * --------------------------------------------------------------------------
	 * Interface Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Get the cache's hit rate = hits / (hits + misses)
	 *
	 * @return The hit ratio in percentage or 0 if no hits or misses
	 */
	public int hitRate() {
		long	_hits	= this.hits.get();
		long	_misses	= this.misses.get();
		long	total	= _hits + _misses;

		if ( total == 0 ) {
			return 0;
		}

		return ( int ) ( ( ( double ) _hits / total ) * 100 );
	}

	/**
	 * How many entries are in the cache. This should take a live snapshot.
	 *
	 * @return The live object count regardless of expiration
	 */
	public int objectCount() {
		return this.provider == null ? 0 : this.provider.getSize();
	}

	/**
	 * How many entries are expired in the cache. This should take a live snapshot.
	 *
	 * @return The expired count
	 */
	public int expiredCount() {
		IObjectStore store = this.provider == null ? null : this.provider.getObjectStore();
		if ( store == null ) {
			return 0;
		}
		// A live snapshot: entries that have expired but have not been removed yet. Reading them quietly keeps hits and access times untouched
		return ( int ) store.getKeysStream()
		    .map( store::getQuiet )
		    .filter( entry -> entry != null && entry.isExpired() )
		    .count();
	}

	/**
	 * Reset the cache's statistics
	 *
	 * @return The stats object
	 */
	public ICacheStats reset() {
		this.garbageCollections	= new AtomicLong( 0 );
		this.evictionCount		= new AtomicLong( 0 );
		this.hits				= new AtomicLong( 0 );
		this.misses				= new AtomicLong( 0 );
		this.lastReapDatetime	= Instant.now();
		this.reapCount			= new AtomicLong( 0 );
		this.started			= Instant.now();
		this.size				= 0;
		return this;
	}

	/**
	 * Get the total cache's garbage collections of Soft/Weak references
	 *
	 * @return The garbage collections
	 */
	public long garbageCollections() {
		return this.garbageCollections.get();
	}

	/**
	 * Get the total cache's evictions due to cache constraints (e.g. size, memory, etc)
	 *
	 * @return The eviction count
	 */
	public long evictionCount() {
		return this.evictionCount.get();
	}

	/**
	 * Get the total cache's hits
	 *
	 * @return The hits
	 */
	public long hits() {
		return this.hits.get();
	}

	/**
	 * Get the total cache's misses
	 *
	 * @return The misses
	 */
	public long misses() {
		return this.misses.get();
	}

	/**
	 * Get the date/time of the last reap the cache did
	 *
	 * @return date/time or null if never reaped
	 */
	public Instant lastReapDatetime() {
		return this.lastReapDatetime;
	}

	/**
	 * How many times the cache has been reaped
	 *
	 * @return The reap count
	 */
	public long reapCount() {
		return this.reapCount.get();
	}

	/**
	 * When the cache was started
	 */
	public Instant started() {
		return this.started;
	}

	/**
	 * Get the total cache's size in bytes
	 *
	 * @return The size in bytes
	 */
	public long size() {
		return this.size;
	}

	/**
	 * Get a Struct representation of the cache's statistics
	 */
	public IStruct toStruct() {
		return Struct.of(
		    "garbageCollections", this.garbageCollections.get(),
		    "evictionCount", this.evictionCount.get(),
		    "hits", this.hits.get(),
		    "hitRate", hitRate(),
		    "misses", this.misses.get(),
		    "lastReapDatetime", this.lastReapDatetime,
		    "reapCount", this.reapCount.get(),
		    "started", this.started,
		    // Dynamic stats
		    "size", size(),
		    "objectCount", objectCount(),
		    "expiredCount", expiredCount()
		);
	}
}
