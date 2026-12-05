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

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.async.executors.BoxExecutor;
import ortus.boxlang.runtime.cache.BoxCache;
import ortus.boxlang.runtime.cache.providers.BoxCacheProvider;
import ortus.boxlang.runtime.cache.providers.CoreProviderType;
import ortus.boxlang.runtime.cache.providers.ICacheProvider;
import ortus.boxlang.runtime.config.segments.CacheConfig;
import ortus.boxlang.runtime.events.BoxEvent;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.types.util.BLCollector;

/**
 * This is a service that provides caching functionality to BoxLang.
 * It is a core service and is started up when the runtime starts.
 * It consists on the ability to register/build cache providers
 * that can be used anywhere in BoxLang.
 */
public class CacheService extends BaseService {

	/**
	 * --------------------------------------------------------------------------
	 * Public Properties
	 * --------------------------------------------------------------------------
	 */

	public static final Class<CoreProviderType>				CORE_TYPES	= CoreProviderType.class;

	/**
	 * --------------------------------------------------------------------------
	 * Private Properties
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Logger
	 */
	private Logger											logger;

	/**
	 * The async service
	 */
	private final AsyncService								asyncService;

	/**
	 * The interceptor service
	 */
	private final InterceptorService						interceptorService;

	/**
	 * The scheduled executor service record
	 */
	private final BoxExecutor								executor;

	/**
	 * The caches registry
	 */
	private final Map<Key, ICacheProvider>					caches		= new ConcurrentHashMap<>();

	/**
	 * Registry of cache provider classes that you can register in BoxCache.
	 * These can be registered manually or via modules.
	 *
	 * The key is the unique provider name, and the value is the Class we will use to build out a new provider
	 */
	private final Map<Key, Class<? extends ICacheProvider>>	providers	= new ConcurrentHashMap<>();

	/**
	 * --------------------------------------------------------------------------
	 * Constructor(s)
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Constructor
	 *
	 * @param runtime The runtime instance
	 */
	public CacheService( BoxRuntime runtime ) {
		super( runtime, Key.cacheService );
		this.asyncService		= runtime.getAsyncService();
		this.interceptorService	= runtime.getInterceptorService();
		// Register the scheduled executor service
		this.executor			= this.asyncService.newScheduledExecutor( "cpu-tasks" );
	}

	/**
	 * --------------------------------------------------------------------------
	 * Public Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Get the scheduled executor service assigned to all caching services
	 *
	 * @return The scheduled executor record
	 */
	public BoxExecutor getTaskScheduler() {
		return this.executor;
	}

	/**
	 * --------------------------------------------------------------------------
	 * Runtime Service Event Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * The configuration load event is fired when the runtime loads the configuration
	 */
	@Override
	public void onConfigurationLoad() {
		this.logger = runtime.getLoggingService().CACHE_LOGGER;
	}

	/**
	 * The startup event is fired when the runtime starts up
	 * This will create all the core caches and register them
	 */
	@Override
	public void onStartup() {
		BoxRuntime.timerUtil.start( "cacheservice-startup" );
		logger.debug( "+ Starting up Cache Service..." );

		// Create now all the registerd configured caches
		this.runtime.getConfiguration().caches
		    .entrySet()
		    .forEach( entry -> {
			    CacheConfig config = ( CacheConfig ) entry.getValue();
			    createCache( entry.getKey(), config.provider, config.properties );
		    } );

		// Announce it
		announce(
		    BoxEvent.AFTER_CACHE_SERVICE_STARTUP,
		    Struct.of( "cacheService", this )
		);

		// Let it be known!
		logger.info( "+ Cache Service started in [{}] ms", BoxRuntime.timerUtil.stopAndGetMillis( "cacheservice-startup" ) );
	}

	/**
	 * The shutdown event is fired when the runtime shuts down
	 *
	 * @param force True if the shutdown is forced
	 */
	@Override
	public void onShutdown( Boolean force ) {
		BoxRuntime.timerUtil.start( "cacheservice-shutdown" );
		logger.debug( "+ Shutting down the Cache Service..." );

		// Announce it
		announce(
		    BoxEvent.BEFORE_CACHE_SERVICE_SHUTDOWN,
		    Struct.of( "cacheService", this )
		);

		// Shutdown all the caches asynchronously
		this.caches
		    .keySet()
		    .parallelStream()
		    .forEach( this::shutdownCache );

		// Announce it
		announce(
		    BoxEvent.AFTER_CACHE_SERVICE_SHUTDOWN,
		    Struct.of( "cacheService", this )
		);

		// Let it be known!
		logger.debug( "+ Cache Service shut down in [{}] ms", BoxRuntime.timerUtil.stopAndGetMillis( "cacheservice-shutdown" ) );
	}

	/**
	 * --------------------------------------------------------------------------
	 * Cache Service Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Shutdown a cache by name and remove it from the registry. If the cache does not exist, it will skip out.
	 *
	 * @param name The name of the cache
	 */
	public synchronized void shutdownCache( Key name ) {
		// Verify it exists or skip out
		if ( !this.caches.containsKey( name ) ) {
			return;
		}

		// Log it
		logger.debug( "Shutting down cache [{}]", name );

		// Get the cache
		var cache = this.caches.get( name );

		// Shutdown the cache
		try {

			// Announce it
			announce(
			    BoxEvent.BEFORE_CACHE_SHUTDOWN,
			    Struct.of( "cacheService", this, "cache", cache )
			);

			cache.shutdown();

			// Announce it
			announce(
			    BoxEvent.AFTER_CACHE_SHUTDOWN,
			    Struct.of( "cacheService", this, "cache", cache )
			);

			// Log it
			logger.debug( "Cache [{}] shut down succesfully", name );

		} catch ( Exception e ) {
			logger.error( "Error shutting down cache [{}]: {}", name, e.getMessage() );
		}

		// Announce
		announce(
		    BoxEvent.BEFORE_CACHE_REMOVAL,
		    Struct.of( "cacheService", this, "cache", cache )
		);

		// Remove it from the registry
		this.caches.remove( name );

		// announce it
		announce(
		    BoxEvent.AFTER_CACHE_REMOVAL,
		    Struct.of( "cacheService", this, "cacheName", name )
		);
	}

	/**
	 * Get a reference to a registered cache provider.
	 * If the cache provider does not exist, it will throw an exception.
	 *
	 * @param name The name of the cache
	 *
	 * @throws BoxRuntimeException If the cache does not exist
	 *
	 * @return The cache provider
	 */
	public ICacheProvider getCache( String name ) {
		return getCache( Key.of( name ) );
	}

	/**
	 * Get a reference to a registered cache provider.
	 * If the cache provider does not exist, it will throw an exception.
	 *
	 * @param name The name of the cache
	 *
	 * @throws BoxRuntimeException If the cache does not exist
	 *
	 * @return The cache provider
	 */
	public ICacheProvider getCache( Key name ) {
		var results = this.caches.get( name );

		if ( results == null ) {
			throw new BoxRuntimeException( "Cache [" + name + "] does not exist. Valid caches are: " + getRegisteredCaches() );
		}

		return results;
	}

	/**
	 * Get back the default cache
	 *
	 * @return The default cache
	 */
	public ICacheProvider getDefaultCache() {
		return this.getCache( Key._DEFAULT );
	}

	/**
	 * Verify if we have a cache registered with the given name
	 *
	 * @param name The name of the cache
	 *
	 * @return True if the cache is registered, false otherwise
	 */
	public boolean hasCache( String name ) {
		return this.hasCache( Key.of( name ) );
	}

	/**
	 * Verify if we have a cache registered with the given name
	 *
	 * @param name The name of the cache
	 *
	 * @return True if the cache is registered, false otherwise
	 */
	public boolean hasCache( Key name ) {
		return this.caches.containsKey( name );
	}

	/**
	 * Replace a registered cache with a new one of the same name that's already configured and ready to go.
	 *
	 * @param name        The name of the cache to replace
	 * @param newProvider The new cache provider
	 *
	 * @return The CacheService
	 */
	public CacheService replaceCache( String name, ICacheProvider newProvider ) {
		return replaceCache( Key.of( name ), newProvider );
	}

	/**
	 * Replace a registered cache with a new one of the same name that's already configured and ready to go.
	 *
	 * @param name        The name of the cache to replace
	 * @param newProvider The new cache provider
	 *
	 * @return The CacheService
	 */
	public CacheService replaceCache( Key name, ICacheProvider newProvider ) {
		// Shutdown the old cache if it exists
		if ( this.hasCache( name ) ) {
			// Announce
			announce(
			    BoxEvent.BEFORE_CACHE_REPLACEMENT,
			    Struct.of(
			        "cacheService", this,
			        "oldCache", this.getCache( name ),
			        "newCache", newProvider
			    )
			);
			// Shutdown the old cache
			this.shutdownCache( name );
		}

		// Register the new cache
		registerCache( newProvider );

		return this;
	}

	/**
	 * This registers an ICacheProvider with the CacheService and links it to the service.
	 * It will also announce the registration of the cache. It's your job to make sure the cache is ready to go.
	 *
	 * @param provider The cache provider to register
	 *
	 * @throws BoxRuntimeException If a cache with the same name already exists
	 */
	public ICacheProvider registerCache( ICacheProvider provider ) {
		// Do we have one already with the name throw an exception
		if ( this.hasCache( provider.getName() ) ) {
			throw new BoxRuntimeException( "Cache [" + provider.getName() + "] already exists." );
		}

		// Register the new cache
		this.caches.put( provider.getName(), provider );

		// Announce
		announce(
		    BoxEvent.AFTER_CACHE_REGISTRATION,
		    Struct.of( "cacheService", this, "cache", provider )
		);

		return provider;
	}

	/**
	 * Create a new named default cache, register it and return it.
	 *
	 * @param name The name of the cache
	 *
	 * @return The created and registered cache
	 */
	public ICacheProvider createDefaultCache( String name ) {
		return createDefaultCache( Key.of( name ) );
	}

	/**
	 * Create a new named default cache, register it and return it.
	 *
	 * @param name The name of the cache
	 *
	 * @return The created and registered cache
	 */
	public ICacheProvider createDefaultCache( Key name ) {
		return createDefaultCache( name, new CacheConfig( name ) );
	}

	/**
	 * Create a new named default cache with a custom config, register it and return it.
	 *
	 * @param name   The name of the cache
	 * @param config The cache configuration
	 *
	 * @return The created and registered cache
	 */
	public ICacheProvider createDefaultCache( String name, CacheConfig config ) {
		return createDefaultCache( Key.of( name ), config );
	}

	/**
	 * Create a new named default cache with a custom config, register it and return it.
	 *
	 * @param name   The name of the cache
	 * @param config The cache configuration
	 *
	 * @return The created and registered cache
	 */
	public ICacheProvider createDefaultCache( Key name, CacheConfig config ) {
		// If the name exists throw an exception
		if ( this.hasCache( name ) ) {
			throw new BoxRuntimeException( "Cache [" + name + "] already exists." );
		}

		// Create the cache with the right name
		var cache = new BoxCacheProvider()
		    .setName( name )
		    .configure( this, config );

		// Register it
		registerCache( cache );

		return cache;
	}

	/**
	 * Get all the registered caches back as an array of strings
	 *
	 * @return The registered caches as an array of strings
	 */
	public Array getRegisteredCaches() {
		return this.caches.keySet()
		    .stream()
		    .map( Key::getName )
		    .collect( BLCollector.toArray() );
	}

	/**
	 * Create a new cache according to the name, provider and properties structure
	 *
	 * @param name       The name of the cache
	 * @param provider   A valid cache provider
	 * @param properties The properties to configure the cache
	 *
	 * @return The created and registered cache
	 */
	public ICacheProvider createCache( String name, String provider, IStruct properties ) {
		return createCache( Key.of( name ), Key.of( provider ), properties );
	}

	/**
	 * Create a new cache if not found according to the name.
	 *
	 * @param name       The name of the cache
	 * @param provider   A valid cache provider
	 * @param properties The properties to configure the cache
	 *
	 * @return The previously registered cache or the newly created one
	 */
	public ICacheProvider createCacheIfAbsent( Key name, Key provider, IStruct properties ) {
		if ( hasCache( name ) ) {
			return getCache( name );
		}
		return createCache( name, provider, properties );
	}

	/**
	 * Create a new cache according to the name, provider and properties structure
	 *
	 * @param name       The name of the cache
	 * @param provider   A valid cache provider
	 * @param properties The properties to configure the cache
	 *
	 * @return The created and registered cache
	 */
	public ICacheProvider createCache( Key name, Key provider, IStruct properties ) {
		// Check if the name is available else throw an exception
		if ( hasCache( name ) ) {
			throw new BoxRuntimeException( "Cache [" + name + "] already exists." );
		}

		// Build the cache provider
		ICacheProvider cache = buildCacheProvider( provider )
		    .setName( name )
		    .configure( this, new CacheConfig( name, provider, properties ) );

		// Register it and return it
		return registerCache( cache );
	}

	/**
	 * Get an array of registered providers as strings
	 */
	public Array getRegisteredProviders() {
		// The core providers are built from CoreProviderType and are never in the custom map, so list both
		return java.util.stream.Stream.concat(
		    java.util.Arrays.stream( CoreProviderType.values() ).map( CoreProviderType::getKey ),
		    this.providers.keySet().stream()
		)
		    .distinct()
		    .map( Key::getName )
		    .collect( BLCollector.toArray() );
	}

	/**
	 * Check if a provider exists
	 *
	 * @param provider The provider to check
	 */
	public boolean hasProvider( String provider ) {
		return hasProvider( Key.of( provider ) );
	}

	/**
	 * Check if a provider exists
	 *
	 * @param provider The provider to check
	 */
	public boolean hasProvider( Key provider ) {
		return CoreProviderType.isCore( provider ) || this.providers.containsKey( provider );
	}

	/**
	 * Get the requested provider by name or throw an exception if it does not exist
	 *
	 * @param provider The name of the provider
	 *
	 * @return The provider class
	 */
	public Class<? extends ICacheProvider> getProvider( String provider ) {
		return getProvider( Key.of( provider ) );
	}

	/**
	 * Get the requested provider by name or throw an exception if it does not exist
	 *
	 * @param provider The name of the provider
	 *
	 * @return The provider class
	 */
	public Class<? extends ICacheProvider> getProvider( Key provider ) {
		if ( CoreProviderType.isCore( provider ) ) {
			return CoreProviderType.getValueByKey( provider ).getProviderClass();
		}

		Class<? extends ICacheProvider> results = this.providers.get( provider );

		if ( results == null ) {
			throw new BoxRuntimeException(
			    "Cache Provider [" + provider + "] does not exist. Valid providers are: " + getRegisteredProviders() );
		}

		return results;
	}

	/**
	 * Register a new cache provider
	 * If the provider already exists, it will throw an exception
	 *
	 * @param name     The name of the provider
	 * @param provider The provider class
	 *
	 * @return The CacheService
	 */
	public CacheService registerProvider( String name, Class<? extends ICacheProvider> provider ) {
		return registerProvider( Key.of( name ), provider );
	}

	/**
	 * Register a new cache provider
	 * If the provider already exists, it will throw an exception
	 *
	 * @param name     The name of the provider
	 * @param provider The provider class
	 *
	 * @return The CacheService
	 */
	public CacheService registerProvider( Key name, Class<? extends ICacheProvider> provider ) {
		// If it exists throw an exception. A core provider always wins when a cache is built, so a custom one with its name would be ignored
		if ( hasProvider( name ) ) {
			throw new BoxRuntimeException( "Custom Provider [" + name + "] already exists." );
		}

		// Register it
		this.providers.put( name, provider );

		// Check for the @BoxCache annotation
		BoxCache metadata = provider.getAnnotation( BoxCache.class );
		if ( metadata != null ) {
			Key aliasKey = Key.of( metadata.alias() );
			// if the alias is not empty and not the same as the name
			if ( !aliasKey.isEmpty() && !aliasKey.equals( name ) ) {
				// Register the alias
				this.providers.put( aliasKey, provider );
			}
		}

		return this;
	}

	/**
	 * Remove a registered provider by name
	 * If the provider does not exist, it will skip out
	 *
	 * @param name The name of the provider
	 *
	 * @return True if the provider was removed, false otherwise
	 */
	public boolean removeProvider( String name ) {
		return removeProvider( Key.of( name ) );
	}

	/**
	 * Remove a registered provider by name
	 * If the provider does not exist, it will skip out
	 *
	 * @param name The name of the provider
	 *
	 * @return True if the provider was removed, false otherwise
	 */
	public boolean removeProvider( Key name ) {
		return this.providers.remove( name ) != null;
	}

	/**
	 * --------------------------------------------------------------------------
	 * Global Cache operations
	 * --------------------------------------------------------------------------
	 */

	/**
	 * This removes all caches from the cache service and triggers a shutdown on each of them
	 * The CacheService will be left in a state where it has no caches registered.
	 */
	public void removeAllCaches() {
		// Do it async using a stream
		this.caches
		    .keySet()
		    .parallelStream()
		    .forEach( this::shutdownCache );
	}

	/**
	 * Clear all elements in all caches
	 */
	public void clearAllCaches() {
		// Do it async using a stream
		// clearAll(), not clear(): a bare clear() resolves to the varargs clear( String... keys ) with no keys, which removes nothing
		// A cache that cannot be cleared (a file store whose directory is gone, say) must not leave the other caches full: log it and go on
		this.caches.values()
		    .parallelStream()
		    .forEach( cache -> {
			    try {
				    cache.clearAll();
			    } catch ( Exception e ) {
				    this.logger.error( "Could not clear the cache [{}]: {}", cache.getName().getName(), e.getMessage(), e );
			    }
		    } );
	}

	/**
	 * Reap all elements in all caches
	 */
	public void reapAllCaches() {
		// Do it async using a stream
		this.caches.values()
		    .parallelStream()
		    .forEach( ICacheProvider::reap );
	}

	/**
	 * --------------------------------------------------------------------------
	 * Private Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Build a core/custom provider
	 *
	 * @param provider The provider to build
	 *
	 * @return The built provider
	 */
	private ICacheProvider buildCacheProvider( Key provider ) {
		// Is this a core provider?
		if ( CoreProviderType.isCore( provider ) ) {
			return CoreProviderType.getValueByKey( provider ).buildProvider();
		}

		// Verify if we have this type of provider registered
		if ( hasProvider( provider ) ) {
			try {
				return getProvider( provider ).getDeclaredConstructor().newInstance();
			} catch ( Exception e ) {
				throw new BoxRuntimeException( "Error building cache provider [" + provider + "]: " + e.getMessage() );
			}
		}

		// Else throw an exception
		throw new BoxRuntimeException(
		    "No cache provider with the name [" + provider + "] is registered. Available providers are: " + getRegisteredProviders()
		);
	}

}
