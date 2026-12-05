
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

package ortus.boxlang.runtime.components.cache;

import java.time.Duration;
import java.util.List;
import java.util.Set;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.cache.providers.ICacheProvider;
import ortus.boxlang.runtime.components.Attribute;
import ortus.boxlang.runtime.components.BoxComponent;
import ortus.boxlang.runtime.components.Component;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.RequestBoxContext;
import ortus.boxlang.runtime.dynamic.Attempt;
import ortus.boxlang.runtime.dynamic.ExpressionInterpreter;
import ortus.boxlang.runtime.dynamic.casters.BooleanCaster;
import ortus.boxlang.runtime.dynamic.casters.DoubleCaster;
import ortus.boxlang.runtime.dynamic.casters.StringCaster;
import ortus.boxlang.runtime.events.BoxEvent;
import ortus.boxlang.runtime.logging.BoxLangLogger;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.CacheService;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.exceptions.AbortException;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.validation.Validator;

@BoxComponent( description = "Manage cached data with get, put, and delete operations", allowsBody = true )
public class Cache extends Component {

	/**
	 * ----------------------------------------
	 * Public Constants
	 * ----------------------------------------
	 */

	/**
	 * The default cache prefix for all cache keys for templates
	 */
	public static final String	CACHE_PREFIX		= "BL_TEMPLATE_";

	/**
	 * Useful constant for calculating cache directives
	 */
	public static final double	SECONDS_IN_DAY		= 86400d;

	/**
	 * The default file store we leverage
	 */
	public static final String	DEFAULT_FILE_STORE	= "FileSystemStore";

	/**
	 * Enumeration of all possible `type` attribute values.
	 */
	public enum CacheAction {

		CACHE,
		OPTIMAL, // Alias to CACHE
		CONTENT,
		CLIENTCACHE,
		SERVERCACHE,
		FLUSH,
		DELETE,
		PUT,
		GET;

		public static CacheAction fromString( String type ) {
			return CacheAction.valueOf( type.trim().toUpperCase() );
		}
	}

	/**
	 * ----------------------------------------
	 * Properties
	 * ----------------------------------------
	 */

	private final BoxLangLogger		logger			= runtime.getLoggingService().CACHE_LOGGER;

	protected final CacheService	cacheService	= BoxRuntime.getInstance().getCacheService();

	protected final ICacheProvider	defaultCache	= cacheService.getDefaultCache();

	/**
	 * Constructor
	 */
	public Cache() {
		super();
		declaredAttributes = new Attribute[] {
		    new Attribute( Key.action,
		        "string",
		        "cache",
		        Set.of(
		            Validator.valueOneOf(
		                "cache",
		                "flush",
		                "clientcache",
		                "servercache",
		                "optimal",
		                "content",
		                "put",
		                "get",
		                "delete" ) ) ),
		    new Attribute( Key.key, "string" ), // "object identifier"
		    new Attribute( Key.value, "any" ), // "value"
		    new Attribute( Key._NAME, "any" ), // "variable or variable name"
		    new Attribute( Key.cacheName, "string" ), // "true|false"
		    new Attribute( Key.metadata, "struct" ), // "true|false"
		    new Attribute( Key.directory, "string" ), // "directory path"
		    new Attribute( Key.timespan, "double" ), // "decimal number of days">
		    new Attribute( Key.idleTime, "double" ), // "decimal number of days"
		    new Attribute( Key.metadata, "struct" ), // "variable name"
		    new Attribute( Key.stripWhitespace, "boolean", false ), // "false|true"
		    new Attribute( Key.throwOnError, "boolean", false ), // "false|true"
		    new Attribute( Key.useCache, "boolean", true ), // "true|false"
		    // TODO: These are specfic to web connectivity and will need to be implemented with the web runtime
		    new Attribute( Key.expireURL, "string" ), // "wildcarded URL reference"
		    new Attribute( Key.password, "string" ), // "password"
		    new Attribute( Key.port, "integer" ), // "port number"
		    new Attribute( Key.protocol, "string" ), // "http://|https://"
		    new Attribute( Key.region, "string" ), // "region_name"
		    new Attribute( Key.useQueryString, "boolean", false ), // "false|true"
		    new Attribute( Key.username, "string" ), // "username"
		    // TODO: Circle back and immplement find nearby checks for these variables - then make them part of the key
		    new Attribute( Key.dependsOn, "string" ),// "variable name list"
		};
	}

	/**
	 * Component which provides caching functionality, including content, individual entries, and HTTP headers
	 *
	 * @param context        The context in which the Component is being invoked
	 * @param attributes     The attributes to the Component
	 * @param body           The body of the Component
	 * @param executionState The execution state of the Component
	 *
	 * @attribute.action The cache action - "flush", "clientcache", "servercache", "optimal", "content", "put", "get"
	 *
	 * @attribute.key Cache key - optional for GET, DELETE functions and when body content is present. If not provided, a unique identifier of the body
	 *                will provide the key
	 *
	 * @attribute.id Alias for key attribute
	 *
	 * @attribute.throw on error - when set to true will throw errors when CRUD actions on the cache fail
	 *
	 * @attribute.name - a variable name for the result of the cache action. Required for GET action
	 *
	 * @attribute.metadata - any additional metadata to store with the cache object
	 *
	 * @attribute.value - mandatory value for put action
	 *
	 * @attribute.cachename - optional cache name. If not provided the default cache will be used
	 *
	 * @attribute.timespan - The duration to cache the object, defaults to either the cache default or unlimited until a server restart
	 *
	 * @attribute.idletime - The maximum idle time for an object to remain in the cache, defaults to the timeout
	 *
	 * @attribute.directory - Optional directory attribute which implements a file storage cache
	 *
	 * @attribute.expireUrl - GLOB pattern or regex this string is found in the URL, the cache object will be invalidated.
	 *
	 * @attribute.protocol - Legacy CFML attribute. Not implemented
	 *
	 * @attribute.port - Legacy CFML attributes. Not implemented
	 *
	 */
	public BodyResult _invoke( IBoxContext context, IStruct attributes, ComponentBody body, IStruct executionState ) {
		CacheAction			cacheAction			= CacheAction.fromString( attributes.getAsString( Key.action ) );
		String				key					= attributes.getAsString( Key.key );
		Object				value				= attributes.get( Key.value );
		String				variable			= attributes.getAsString( Key._NAME );
		String				cacheName			= attributes.getAsString( Key.cacheName );
		String				cacheDirectory		= attributes.getAsString( Key.directory );
		Boolean				useCache			= BooleanCaster.cast( attributes.get( Key.useCache ) );
		Object				timespan			= attributes.get( Key.timespan );
		Object				idleTime			= attributes.get( Key.idleTime );
		Boolean				throwOnError		= BooleanCaster.cast( attributes.get( Key.throwOnError ) );
		ICacheProvider		cacheProvider		= null;
		List<CacheAction>	namedCacheOps		= List.of(
		    CacheAction.GET,
		    CacheAction.PUT,
		    CacheAction.CACHE,
		    CacheAction.OPTIMAL,
		    CacheAction.CONTENT,
		    CacheAction.FLUSH,
		    CacheAction.DELETE
		);
		List<CacheAction>	keyRequiredActions	= List.of(
		    CacheAction.GET,
		    CacheAction.PUT
		);

		if ( key == null && attributes.containsKey( Key.id ) ) {
			key = attributes.getAsString( Key.id );
		}

		if ( key == null && keyRequiredActions.contains( cacheAction ) ) {
			throw new BoxRuntimeException(
			    String.format( "An explict key attribute is required for the cache action [%s]", cacheAction.toString().toLowerCase() )
			);
		}

		if ( timespan == null && idleTime != null ) {
			timespan = idleTime;
		}

		Object result = null;

		if ( !useCache ) {
			if ( cacheAction.equals( CacheAction.CLIENTCACHE ) || cacheAction.equals( CacheAction.SERVERCACHE ) ) {
				return DEFAULT_RETURN;
			} else {
				result = value == null ? processCacheBody( context, body ) : value;
			}
		}

		// Evalutions on cache directive
		if ( !namedCacheOps.contains( cacheAction ) ) {
			IStruct interceptorArgs = Struct.ofNonConcurrent(
			    Key.component, this,
			    Key.context, context,
			    Key.attributes, attributes,
			    Key.body, body,
			    Key.executionState, executionState,
			    Key.result, null
			);
			interceptorService.announce( BoxEvent.ON_CACHE_COMPONENT_ACTION, interceptorArgs );
			if ( interceptorArgs.get( Key.result ) == null ) {
				throw new BoxRuntimeException(
				    String.format( "The specified cache action [%s] is is not valid in the current runtime", cacheAction.toString().toLowerCase() )
				);
			}
		} else {
			if ( cacheName != null ) {
				cacheProvider = context.getApplicationCache( cacheName );
			} else if ( cacheDirectory != null ) {
				Key directoryCacheKey = Key.of( cacheDirectory );
				if ( !cacheService.hasCache( directoryCacheKey ) ) {
					cacheService.createCache(
					    directoryCacheKey,
					    Key.boxCacheProvider,
					    Struct.of(
					        Key.objectStore, DEFAULT_FILE_STORE,
					        Key.directory, cacheDirectory,
					        Key.useLastAccessTimeouts, true
					    )
					);
				}
				cacheProvider = context.getApplicationCache( directoryCacheKey );
			} else {
				cacheProvider = context.getApplicationCache( Key._DEFAULT );
			}

			Duration	timeout;
			Duration	lastAccessTimeout;

			if ( timespan != null && timespan instanceof Duration castDuration ) {
				timeout = castDuration;
			} else {

				timeout = timespan != null
				    ? Duration.ofSeconds( DoubleCaster.cast( DoubleCaster.cast( timespan ) * SECONDS_IN_DAY ).longValue() )
				    : Duration.ofSeconds( 0l );
			}

			if ( idleTime != null && idleTime instanceof Duration castDuration ) {
				lastAccessTimeout = castDuration;
			} else {
				lastAccessTimeout = idleTime != null
				    ? Duration.ofSeconds( DoubleCaster.cast( DoubleCaster.cast( idleTime ) * SECONDS_IN_DAY ).longValue() )
				    : Duration.ofSeconds( 0l );
			}

			switch ( cacheAction ) {
				case GET : {
					if ( variable == null ) {
						throw new BoxRuntimeException( "A variable name is required when specifying the cache action [get]" );
					}
					result = !throwOnError ? cacheProvider.getQuiet( key ) : cacheProvider.get( key );
					break;
				}
				case PUT : {
					try {
						cacheProvider.set(
						    key,
						    value == null ? processCacheBody( context, body ) : value,
						    timeout,
						    lastAccessTimeout
						);
					} catch ( AbortException e ) {
						// Ignore aborts
						throw e;
					} catch ( Throwable e ) {
						if ( throwOnError ) {
							throw new BoxRuntimeException( "An error occurred while attempting to set the cache value", e );
						} else {
							logger.warn( "An error occurred while attempting to flush the cache", e );
						}
					}
					break;
				}
				case CACHE :
				case OPTIMAL :
				case CONTENT : {
					// These actions may omit `key`, so the key is derived from the call site. The compiler
					// injects `_key` holding the file the call site lives in plus where in it the component
					// starts, and the request context supplies the identity of the request being served (a file
					// path in the core runtime, a URL in a web runtime). Both are needed: one addressed request
					// can include many files, and one file can be reached from many requests. Any explicit
					// `key` is appended last, since it may be a dynamic expression resolved only now. The shape
					// mirrors Adobe ColdFusion, e.g.:
					// http://localhost:1443/products_pageid:29cfc3f2..._line:6_col:1
					String	requestKey	= requestCacheKey( context );
					String	callSiteKey	= attributes.getAsString( Key._key );
					String	bodyCacheKey;
					if ( callSiteKey != null ) {
						bodyCacheKey = requestKey != null ? requestKey + "_" + callSiteKey : callSiteKey;
					} else {
						// The compiler couldn't identify the call site, so the request's key is the best we have.
						// With no source identity at all -- ad-hoc code on a request with no template -- fall back
						// to the identity of the body, which is stable per call site for the life of the JVM.
						bodyCacheKey = requestKey != null ? requestKey : CACHE_PREFIX + buildImplicitCacheKey( body );
					}
					if ( key != null ) {
						bodyCacheKey += "_" + key;
					}

					// TODO: Need to figure out how to handle the full page caching
					// These actions only ever cache the body, so the `value` attribute plays no part here
					String bodyOutput = StringCaster.cast( cacheProvider.getOrSet(
					    bodyCacheKey,
					    () -> processCacheBody( context, body ),
					    timeout,
					    lastAccessTimeout
					) );
					if ( bodyOutput != null && !bodyOutput.isEmpty() ) {
						context.writeToBuffer( bodyOutput );
					}
					break;
				}
				case FLUSH : {
					if ( key != null ) {
						if ( throwOnError ) {
							cacheProvider.clear( key );
						} else {
							cacheProvider.clearQuiet( key );
						}
					} else {
						try {
							cacheProvider.clearAll();
						} catch ( AbortException e ) {
							// Ignore aborts
							throw e;
						} catch ( Throwable e ) {
							if ( throwOnError ) {
								throw new BoxRuntimeException( "An error occurred while attempting to flush the cache", e );
							} else {
								logger.warn( "An error occurred while attempting to flush the cache", e );
							}
						}
					}
					break;
				}
				case DELETE : {
					if ( key == null ) {
						throw new BoxRuntimeException( "The cache method [delete] was specified but no key was provided for deletion" );
					}
					if ( throwOnError ) {
						cacheProvider.clear( key );
					} else {
						cacheProvider.clearQuiet( key );
					}
					break;
				}
				default : {
					throw new BoxRuntimeException(
					    String.format( "The cache action [%s] is unknown or is not implemented in this runtime", cacheAction.toString().toLowerCase() ) );
				}
			}

		}

		if ( result instanceof Attempt<?> castedAttempt ) {
			result = castedAttempt.get();
		}

		if ( result instanceof String && BooleanCaster.cast( attributes.get( Key.stripWhitespace ) ) ) {
			result = StringCaster.cast( result ).trim();
		}

		if ( result instanceof BodyResult && ( ( BodyResult ) result ).isEarlyExit() ) {
			return ( ( BodyResult ) result );
		}

		if ( variable != null ) {
			ExpressionInterpreter.setVariable(
			    context,
			    variable,
			    result
			);
		}

		return DEFAULT_RETURN;
	}

	/**
	 * Get the identity of the source being executed for this request, as supplied by the request
	 * context. This is what lets a web runtime contribute its URL where the core contributes a file
	 * path.
	 *
	 * @param context The context in which the component is being invoked
	 *
	 * @return The request's cache key, or null when there is no request context or it has no identity
	 */
	private String requestCacheKey( IBoxContext context ) {
		RequestBoxContext requestContext = context.getRequestContext();
		return requestContext != null ? requestContext.getRequestCacheKey() : null;
	}

	/**
	 * Build the fallback cache key, used only when the compiler-injected {@code _key} and the
	 * request's source identity are not both available, such as ad-hoc code execution.
	 * <p>
	 * The value is the identity hash code of the component's body. The body is a fieldless lambda, so
	 * its content cannot be hashed -- every body hashes identically -- but the compiler emits one
	 * lambda per call site and the JVM reuses the instance, which makes the identity hash a stable
	 * discriminator between call sites for the life of the JVM. It is not stable across JVM restarts,
	 * which is exactly why it is only a fallback.
	 *
	 * @param body The body of the component
	 *
	 * @return The fallback cache key, without the {@link #CACHE_PREFIX}
	 */
	private String buildImplicitCacheKey( ComponentBody body ) {
		return Integer.toHexString( System.identityHashCode( body ) );
	}

	/**
	 * Process the body of the component and return the output as a string
	 *
	 * @param context The context in which the body is being processed
	 * @param body    The body to process
	 *
	 * @return The output of the body as a string
	 */
	private String processCacheBody( IBoxContext context, ComponentBody body ) {
		StringBuffer buffer = new StringBuffer();
		processBody( context, body, buffer );
		return buffer.toString();
	}

}
