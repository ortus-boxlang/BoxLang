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
package ortus.boxlang.runtime.net;

import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.SocketException;
import java.net.URISyntaxException;
import java.net.URLConnection;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.async.BoxFuture;
import ortus.boxlang.runtime.dynamic.Attempt;
import ortus.boxlang.runtime.dynamic.casters.ArrayCaster;
import ortus.boxlang.runtime.dynamic.casters.BooleanCaster;
import ortus.boxlang.runtime.dynamic.casters.CastAttempt;
import ortus.boxlang.runtime.dynamic.casters.DoubleCaster;
import ortus.boxlang.runtime.dynamic.casters.FunctionCaster;
import ortus.boxlang.runtime.dynamic.casters.IntegerCaster;
import ortus.boxlang.runtime.dynamic.casters.NumberCaster;
import ortus.boxlang.runtime.dynamic.casters.StringCaster;
import ortus.boxlang.runtime.dynamic.casters.StructCaster;
import ortus.boxlang.runtime.events.BoxEvent;
import ortus.boxlang.runtime.logging.BoxLangLogger;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.HttpService;
import ortus.boxlang.runtime.services.InterceptorService;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.DateTime;
import ortus.boxlang.runtime.types.Function;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Query;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.types.util.JSONUtil;
import ortus.boxlang.runtime.types.util.ListUtil;
import ortus.boxlang.runtime.util.EncryptionUtil;
import ortus.boxlang.runtime.util.FileSystemUtil;
import ortus.boxlang.runtime.util.ResolvedFilePath;
import ortus.boxlang.runtime.util.ZipUtil;

/**
 * This class represents an HTTP client for making network requests.
 * It encapsulates the implementation library we use for HTTP operations.
 * It encapsulates configuration and functionality for sending HTTP requests
 * and handling responses.
 */
public class BoxHttpClient {

	/** Matches URL characters requiring encoding while preserving delimiters and existing percent escapes. */
	private static final Pattern										URL_UNSAFE_CHARACTERS		= Pattern
	    .compile( "%(?![0-9A-Fa-f]{2})|[^A-Za-z0-9\\-._~:/?#\\[\\]@!$&'()*+,;=%]+" );

	/**
	 * ------------------------------------------------------------------------------
	 * Default Constants
	 * ------------------------------------------------------------------------------
	 */

	public static final String											HTTP_1						= "HTTP/1.1";
	public static final String											HTTP_2						= "HTTP/2";
	public static final String											DEFAULT_USER_AGENT			= "BoxLang-HttpClient/1.0";
	public static final String											DEFAULT_CHARSET				= StandardCharsets.UTF_8.name();
	public static final String											DEFAULT_METHOD				= "GET";
	public static final int												DEFAULT_CONNECTION_TIMEOUT	= 15;
	public static final int												DEFAULT_READ_TIMEOUT		= 15;
	public static final int												DEFAULT_REQUEST_TIMEOUT		= 0;
	public static final boolean											DEFAULT_THROW_ON_ERROR		= false;
	/** Retry: default wait between attempts in seconds */
	public static final double											DEFAULT_RETRY_DELAY			= 1.0;
	/** Retry: default cap for the wait between attempts in seconds */
	public static final double											DEFAULT_RETRY_MAX_DELAY		= 60.0;
	/** Retry: default status codes that trigger a retry */
	public static final List<Integer>									DEFAULT_RETRY_ON			= List.of( 408, 429, 502, 503, 504 );
	/** Retry: fixed backoff, the same wait every time */
	public static final String											RETRY_BACKOFF_FIXED			= "fixed";
	/** Retry: exponential backoff, the wait doubles every attempt up to the max delay */
	public static final String											RETRY_BACKOFF_EXPONENTIAL	= "exponential";
	/** Max bytes handed to an onBinaryChunk callback per read */
	public static final int												BINARY_CHUNK_SIZE			= 8192;
	/** How often the idle watchdog checks for stalled streams */
	private static final long											IDLE_WATCHDOG_INTERVAL_MS	= 250;
	/** Single daemon thread that closes stalled binary and SSE streams */
	private static final ScheduledExecutorService						IDLE_WATCHDOG_SCHEDULER		= Executors
	    .newSingleThreadScheduledExecutor( runnable -> {
																										    Thread thread = new Thread( runnable,
																										        "bx-http-idle-watchdog" );
																										    thread.setDaemon( true );
																										    return thread;
																									    } );
	private static final Set<String>									JAVA_RESTRICTED_HEADERS		= Set.of(
	    "connection",
	    "content-length",
	    "expect",
	    "host",
	    "upgrade"
	);

	// HTTP Status Codes
	public static final int												STATUS_REQUEST_TIMEOUT		= 408;
	public static final int												STATUS_INTERNAL_ERROR		= 500;
	public static final int												STATUS_BAD_GATEWAY			= 502;

	/**
	 * ------------------------------------------------------------------------------
	 * Static Services
	 * ------------------------------------------------------------------------------
	 */

	private static final BoxRuntime										runtime						= BoxRuntime.getInstance();
	private static final InterceptorService								interceptorService			= runtime.getInterceptorService();

	/**
	 * ------------------------------------------------------------------------------
	 * Client Properties
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * The underlying HttpClient used for making HTTP requests.
	 */
	private final HttpClient											httpClient;

	/**
	 * The HttpService that manages this client.
	 */
	private final HttpService											httpService;

	/**
	 * The Logger used for logging HTTP operations.
	 */
	private final BoxLangLogger											logger;

	private final String												clientKey;
	private final String												httpVersion;
	private final boolean												followRedirects;
	private final Integer												connectTimeoutSeconds;
	private final Set<String>											observedHosts				= ConcurrentHashMap.newKeySet();

	/**
	 * Tracks the last date + time the client was used.
	 * Uses AtomicReference for thread-safe updates without synchronization.
	 */
	private final java.util.concurrent.atomic.AtomicReference<Instant>	lastUsedTimestamp			= new java.util.concurrent.atomic.AtomicReference<>(
	    null );

	/**
	 * Statistics tracking for this client.
	 * Uses AtomicLong for thread-safe updates without synchronization.
	 */
	private final java.util.concurrent.atomic.AtomicLong				totalRequests				= new java.util.concurrent.atomic.AtomicLong(
	    0 );
	private final java.util.concurrent.atomic.AtomicLong				successfulRequests			= new java.util.concurrent.atomic.AtomicLong(
	    0 );
	private final java.util.concurrent.atomic.AtomicLong				failedRequests				= new java.util.concurrent.atomic.AtomicLong(
	    0 );
	private final java.util.concurrent.atomic.AtomicLong				timeoutFailures				= new java.util.concurrent.atomic.AtomicLong(
	    0 );
	private final java.util.concurrent.atomic.AtomicLong				connectionFailures			= new java.util.concurrent.atomic.AtomicLong(
	    0 );
	private final java.util.concurrent.atomic.AtomicLong				tlsFailures					= new java.util.concurrent.atomic.AtomicLong(
	    0 );
	private final java.util.concurrent.atomic.AtomicLong				httpProtocolFailures		= new java.util.concurrent.atomic.AtomicLong(
	    0 );
	private final java.util.concurrent.atomic.AtomicLong				bytesReceived				= new java.util.concurrent.atomic.AtomicLong(
	    0 );
	private final java.util.concurrent.atomic.AtomicLong				bytesSent					= new java.util.concurrent.atomic.AtomicLong(
	    0 );
	private final java.util.concurrent.atomic.AtomicLong				totalExecutionTimeMs		= new java.util.concurrent.atomic.AtomicLong(
	    0 );
	private final java.util.concurrent.atomic.AtomicLong				minExecutionTimeMs			= new java.util.concurrent.atomic.AtomicLong(
	    Long.MAX_VALUE );
	private final java.util.concurrent.atomic.AtomicLong				maxExecutionTimeMs			= new java.util.concurrent.atomic.AtomicLong(
	    0 );
	private final Instant												createdAt					= Instant.now();

	/**
	 * ------------------------------------------------------------------------------
	 * Constructor
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * Constructor to create a BoxHttpClient with the specified HttpClient.
	 *
	 * @param httpClient  The underlying HttpClient to be used for HTTP operations.
	 * @param httpService The HttpService managing this client.
	 */
	public BoxHttpClient( HttpClient httpClient, HttpService httpService ) {
		this( httpClient, httpService, null, null, false, null );
	}

	/**
	 * Constructor to create a BoxHttpClient with configuration metadata.
	 *
	 * @param httpClient            The underlying HttpClient to be used for HTTP operations.
	 * @param httpService           The HttpService managing this client.
	 * @param clientKey             The cache key for this client.
	 * @param httpVersion           The configured HTTP version.
	 * @param followRedirects       Whether redirects are followed.
	 * @param connectTimeoutSeconds The configured connection timeout in seconds, or null when unbounded.
	 */
	public BoxHttpClient(
	    HttpClient httpClient,
	    HttpService httpService,
	    String clientKey,
	    String httpVersion,
	    boolean followRedirects,
	    Integer connectTimeoutSeconds ) {
		this.httpClient				= httpClient;
		this.httpService			= httpService;
		this.logger					= this.httpService.getLogger();
		this.clientKey				= clientKey;
		this.httpVersion			= httpVersion;
		this.followRedirects		= followRedirects;
		this.connectTimeoutSeconds	= connectTimeoutSeconds;
	}

	/**
	 * ------------------------------------------------------------------------------
	 * New Request Methods
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * Create a new fluent HTTP request builder.
	 *
	 * @param url     The URL to send the request to
	 * @param context The BoxLang context for the request
	 * @param debug   Whether debug mode is enabled
	 *
	 * @return A new HttpRequestBuilder instance
	 */
	public BoxHttpRequest newRequest( String url, ortus.boxlang.runtime.context.IBoxContext context, boolean debug ) {
		return new BoxHttpRequest( url, context, debug );
	}

	/**
	 * Create a new fluent HTTP request builder with debug mode disabled.
	 *
	 * @param url     The URL to send the request to
	 * @param context The BoxLang context for the request
	 *
	 * @return A new HttpRequestBuilder instance
	 */
	public BoxHttpRequest newRequest( String url, ortus.boxlang.runtime.context.IBoxContext context ) {
		return new BoxHttpRequest( url, context, false );
	}

	/**
	 * ------------------------------------------------------------------------------
	 * Client Getters
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * Get the underlying HttpClient.
	 *
	 * @return The HttpClient
	 */
	public HttpClient getHttpClient() {
		return this.httpClient;
	}

	/**
	 * Get the HttpService managing this client.
	 *
	 * @return The HttpService
	 */
	public HttpService getHttpService() {
		return this.httpService;
	}

	/**
	 * Get the logger for this client.
	 *
	 * @return The BoxLangLogger
	 */
	public BoxLangLogger getLogger() {
		return this.logger;
	}

	/**
	 * Get the last used timestamp.
	 *
	 * @return The Instant when this client was last used, or null if never used
	 */
	public Instant getLastUsedTimestamp() {
		return this.lastUsedTimestamp.get();
	}

	/**
	 * Update the last used timestamp to now.
	 */
	public void updateLastUsedTimestamp() {
		this.lastUsedTimestamp.set( Instant.now() );
	}

	/**
	 * Record the requested host before network execution starts.
	 *
	 * @param request The prepared request to observe.
	 */
	private void observeRequest( HttpRequest request ) {
		String host = request.uri().getHost();
		if ( host != null ) {
			this.observedHosts.add( host );
		}
	}

	/**
	 * Get statistics for this HTTP client.
	 *
	 * @return A Struct containing usage statistics
	 */
	public IStruct getStatistics() {
		long minTime = this.minExecutionTimeMs.get();
		return Struct.ofNonConcurrent(
		    "clientKey", this.clientKey,
		    "httpVersion", this.httpVersion,
		    "followRedirects", this.followRedirects,
		    "connectTimeoutSeconds", this.connectTimeoutSeconds != null ? this.connectTimeoutSeconds : 0,
		    "connectTimeoutConfigured", this.connectTimeoutSeconds != null,
		    "observedHosts", new ArrayList<>( this.observedHosts ),
		    Key.averageExecutionTimeMs, this.getAverageExecutionTimeMs(),
		    Key.bytesReceived, this.bytesReceived.get(),
		    Key.bytesSent, this.bytesSent.get(),
		    Key.connectionFailures, this.connectionFailures.get(),
		    Key.createdAt, new DateTime( this.createdAt ),
		    Key.failedRequests, this.failedRequests.get(),
		    Key.httpProtocolFailures, this.httpProtocolFailures.get(),
		    Key.lastUsedTimestamp, this.lastUsedTimestamp.get(),
		    Key.maxExecutionTimeMs, this.maxExecutionTimeMs.get(),
		    Key.minExecutionTimeMs, minTime == Long.MAX_VALUE ? 0 : minTime,
		    Key.successfulRequests, this.successfulRequests.get(),
		    Key.timeoutFailures, this.timeoutFailures.get(),
		    Key.tlsFailures, this.tlsFailures.get(),
		    Key.totalExecutionTimeMs, this.totalExecutionTimeMs.get(),
		    Key.totalRequests, this.totalRequests.get() );
	}

	/**
	 * Get the total number of requests made by this client.
	 *
	 * @return The total request count
	 */
	public long getTotalRequests() {
		return this.totalRequests.get();
	}

	/**
	 * Get the number of successful requests.
	 *
	 * @return The successful request count
	 */
	public long getSuccessfulRequests() {
		return this.successfulRequests.get();
	}

	/**
	 * Get the number of failed requests.
	 *
	 * @return The failed request count
	 */
	public long getFailedRequests() {
		return this.failedRequests.get();
	}

	/**
	 * Get the number of timeout failures.
	 *
	 * @return The timeout failure count
	 */
	public long getTimeoutFailures() {
		return this.timeoutFailures.get();
	}

	/**
	 * Get the number of connection failures.
	 *
	 * @return The connection failure count
	 */
	public long getConnectionFailures() {
		return this.connectionFailures.get();
	}

	/**
	 * Get the number of TLS/SSL failures.
	 *
	 * @return The TLS failure count
	 */
	public long getTlsFailures() {
		return this.tlsFailures.get();
	}

	/**
	 * Get the number of HTTP protocol failures.
	 *
	 * @return The HTTP protocol failure count
	 */
	public long getHttpProtocolFailures() {
		return this.httpProtocolFailures.get();
	}

	/**
	 * Get the total bytes received by this client.
	 *
	 * @return The total bytes received
	 */
	public long getBytesReceived() {
		return this.bytesReceived.get();
	}

	/**
	 * Get the total bytes sent by this client.
	 *
	 * @return The total bytes sent
	 */
	public long getBytesSent() {
		return this.bytesSent.get();
	}

	/**
	 * Get the total execution time for all requests.
	 *
	 * @return The total execution time in milliseconds
	 */
	public long getTotalExecutionTimeMs() {
		return this.totalExecutionTimeMs.get();
	}

	/**
	 * Get the average execution time per request.
	 *
	 * @return The average execution time in milliseconds, or 0 if no requests have
	 *         been made
	 */
	public long getAverageExecutionTimeMs() {
		long total = this.totalRequests.get();
		return total > 0 ? this.totalExecutionTimeMs.get() / total : 0;
	}

	/**
	 * Get the minimum execution time for a single request.
	 *
	 * @return The minimum execution time in milliseconds, or 0 if no requests have
	 *         been made
	 */
	public long getMinExecutionTimeMs() {
		long min = this.minExecutionTimeMs.get();
		return min == Long.MAX_VALUE ? 0 : min;
	}

	/**
	 * Get the maximum execution time for a single request.
	 *
	 * @return The maximum execution time in milliseconds
	 */
	public long getMaxExecutionTimeMs() {
		return this.maxExecutionTimeMs.get();
	}

	/**
	 * Get the timestamp when this HTTP client was created.
	 *
	 * @return The creation timestamp
	 */
	public Instant getCreatedAt() {
		return this.createdAt;
	}

	/**
	 * Reset all statistics for this client.
	 * Useful for testing or periodic resets.
	 * Note: createdAt timestamp is NOT reset.
	 */
	public void resetStatistics() {
		this.totalRequests.set( 0 );
		this.successfulRequests.set( 0 );
		this.failedRequests.set( 0 );
		this.timeoutFailures.set( 0 );
		this.connectionFailures.set( 0 );
		this.tlsFailures.set( 0 );
		this.httpProtocolFailures.set( 0 );
		this.bytesReceived.set( 0 );
		this.bytesSent.set( 0 );
		this.totalExecutionTimeMs.set( 0 );
		this.minExecutionTimeMs.set( Long.MAX_VALUE );
		this.maxExecutionTimeMs.set( 0 );
	}

	/**
	 * ------------------------------------------------------------------------------
	 * Inner Classes: Fluent Request Builder
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * Fluent HTTP request builder for creating and executing HTTP requests.
	 * Provides a rich DSL for configuring all aspects of an HTTP request.
	 */
	public class BoxHttpRequest {

		// The target URL
		private String											url;
		// The port number (if specified)
		private Integer											port;
		// The BoxLang context
		private ortus.boxlang.runtime.context.IBoxContext		context;
		// Unique request ID
		private final String									requestID			= java.util.UUID.randomUUID().toString();
		// Request start time, set during execution
		private DateTime										startTime;

		// If debug mode is enabled: not used right now, maybe later we do something
		// with it.
		private boolean											debug				= false;
		// Http version
		private String											httpVersion			= HTTP_2;
		// The HTTP method
		private String											method				= DEFAULT_METHOD;
		// Request timeout in seconds
		private Integer											timeout				= DEFAULT_REQUEST_TIMEOUT;
		// Maximum characters retained in fileContent for streaming : 1 MB by default
		private int												streamContentLimit	= 1_048_576;
		// The User-Agent header
		private String											userAgent			= DEFAULT_USER_AGENT;
		// The Charset to use
		private String											charset				= DEFAULT_CHARSET;
		// Whether to throw on error status codes
		private boolean											throwOnError		= DEFAULT_THROW_ON_ERROR;
		// Binary Markers
		private boolean											isBinaryRequest		= false;
		private boolean											isBinaryNever		= false;
		// Parameters and body
		private ortus.boxlang.runtime.types.Array				params				= new ortus.boxlang.runtime.types.Array();
		/** Whether the original request URL is encoded. */
		private boolean											encodeUrl			= false;
		// Multi part mode
		private boolean											multipart			= false;

		// Basic Authentication
		private String											username;
		private String											password;
		// BASIC (default) or NTLM
		private String											authType			= "BASIC";

		// NTLM Authentication
		private String											domain;
		private String											workstation;

		// Callbacks
		private ortus.boxlang.runtime.types.Function			onRequestStartCallback;
		private ortus.boxlang.runtime.types.Function			onChunkCallback;
		private ortus.boxlang.runtime.types.Function			onBinaryChunkCallback;
		// Idle watchdog for binary and SSE streams, null when not streaming or no timeout is set
		private IdleWatchdog									idleWatchdog;
		private ortus.boxlang.runtime.types.Function			onErrorCallback;
		private ortus.boxlang.runtime.types.Function			onCompleteCallback;

		// Retry settings, retry is off until retryTimes > 0
		private int												retryTimes			= 0;
		private double											retryDelay			= DEFAULT_RETRY_DELAY;
		private Set<Integer>									retryOn				= new java.util.LinkedHashSet<>( DEFAULT_RETRY_ON );
		private String											retryBackoff		= RETRY_BACKOFF_FIXED;
		private double											retryMaxDelay		= DEFAULT_RETRY_MAX_DELAY;
		private ortus.boxlang.runtime.types.Function			retryWhenCallback;
		private ortus.boxlang.runtime.types.Function			onRetryCallback;
		// Retry attempt state
		private int												retryCount			= 0;
		private boolean											deferFinalCallbacks	= false;
		private final List<Runnable>							deferredCallbacks	= new ArrayList<>();
		// True once a streaming chunk callback has fired, a retry would replay chunks
		private boolean											chunkDelivered		= false;

		// Response transformer (takes httpResult, returns transformed value)
		private java.util.function.Function<IStruct, Object>	transformer;

		// SSE (Server-Sent Events) handling
		private boolean											forceSSE			= false;
		private String											lastEventId			= null;

		// File handling
		private String											outputDirectory;
		private String											outputFile;

		// Results
		private IStruct											httpResult			= new Struct( false );
		// Internal HttpRequest being built
		private HttpRequest										targetHttpRequest;
		// Error Marker
		private boolean											error				= false;
		private String											errorMessage		= null;
		private Throwable										requestException	= null;
		private long											receivedBytes		= 0;
		private boolean											streamTruncated		= false;

		/**
		 * ------------------------------------------------------------------------------
		 * Constructors
		 * ------------------------------------------------------------------------------
		 */

		/**
		 * Constructor
		 *
		 * @param url     The URL to send the request to
		 * @param context The BoxLang context
		 */
		public BoxHttpRequest(
		    String url, ortus.boxlang.runtime.context.IBoxContext context ) {
			this( url, context, false );
		}

		/**
		 * Constructor
		 *
		 * @param url     The URL to send the request to
		 * @param context The BoxLang context
		 * @param debug   Whether debug mode is enabled
		 */
		public BoxHttpRequest( String url, ortus.boxlang.runtime.context.IBoxContext context, boolean debug ) {
			this.url		= url;
			this.context	= context;
			this.debug		= debug;
		}

		/**
		 * ------------------------------------------------------------------------------
		 * Getters
		 * ------------------------------------------------------------------------------
		 */

		/**
		 * Get the HTTP Result Struct
		 */
		public IStruct getHttpResult() {
			return this.httpResult;
		}

		/**
		 * Has error
		 *
		 * @return true if there was an error, false otherwise
		 */
		public boolean hasError() {
			return this.error;
		}

		/**
		 * Was successful
		 *
		 * @return true if the request was successful, false otherwise
		 */
		public boolean wasSuccessful() {
			return !this.error;
		}

		/**
		 * Get the exception that occurred during the request, if any
		 *
		 * @return The exception that occurred, or null if none
		 */
		public Throwable getException() {
			return this.requestException;
		}

		/**
		 * Get the error message, if any
		 */
		public String getErrorMessage() {
			return this.errorMessage;
		}

		/**
		 * --------------------------------------------------------------------------
		 * Fluent DSL: Configuration Methods
		 * --------------------------------------------------------------------------
		 */

		/**
		 * Set the URL
		 *
		 * @param url The URL to send the request to
		 */
		public BoxHttpRequest url( String url ) {
			this.url = url;
			return this;
		}

		/**
		 * Set the context
		 *
		 * @param context The BoxLang context
		 */
		public BoxHttpRequest context( ortus.boxlang.runtime.context.IBoxContext context ) {
			this.context = context;
			return this;
		}

		/**
		 * Set the output directory for file downloads
		 *
		 * @param outputDirectory The output directory path
		 */
		public BoxHttpRequest outputDirectory( String outputDirectory ) {
			this.outputDirectory = outputDirectory;
			return this;
		}

		/**
		 * Set debug mode
		 *
		 * @param debug Whether debug mode is enabled
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest debug( boolean debug ) {
			this.debug = debug;
			return this;
		}

		/**
		 * Set whether the request is binary
		 */
		public BoxHttpRequest asBinary() {
			this.isBinaryRequest = true;
			return this;
		}

		/**
		 * Set binary never
		 */
		public BoxHttpRequest asBinaryNever() {
			this.isBinaryNever = true;
			return this;
		}

		/**
		 * Set HTTP/1.1 as the HTTP version
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest http1() {
			this.httpVersion = HTTP_1;
			return this;
		}

		/**
		 * Set HTTP/2 as the HTTP version
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest http2() {
			this.httpVersion = HTTP_2;
			return this;
		}

		/**
		 * Set the HTTP version (HTTP/1.1 or HTTP/2)
		 *
		 * @param version The HTTP version to use, null defaults to HTTP/2
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest httpVersion( String version ) {
			if ( version == null ) {
				version = HTTP_2;
			}
			this.httpVersion = version;
			return this;
		}

		/**
		 * Multipart mode
		 *
		 * @param multipart Whether the request is multipart.
		 *
		 * @return This builder for chaining.
		 */
		public BoxHttpRequest multipart( boolean multipart ) {
			this.multipart = multipart;
			return this;
		}

		/**
		 * Sets whether to encode the original request URL.
		 *
		 * @param encodeUrl whether to encode the original request URL
		 *
		 * @return this builder for chaining
		 */
		public BoxHttpRequest encodeUrl( boolean encodeUrl ) {
			this.encodeUrl = encodeUrl;
			return this;
		}

		/**
		 * Set the HTTP method (GET, POST, PUT, DELETE, PATCH, HEAD, OPTIONS, TRACE)
		 *
		 * @param method The HTTP method to use
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest method( String method ) {
			this.method = method.toUpperCase();
			return this;
		}

		/**
		 * Set the HTTP method to GET
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest get() {
			this.method = "GET";
			return this;
		}

		/**
		 * Set the HTTP method to POST
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest post() {
			this.method = "POST";
			return this;
		}

		/**
		 * Set the HTTP method to PUT
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest put() {
			this.method = "PUT";
			return this;
		}

		/**
		 * Set the HTTP method to DELETE
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest delete() {
			this.method = "DELETE";
			return this;
		}

		/**
		 * Set the HTTP method to PATCH
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest patch() {
			this.method = "PATCH";
			return this;
		}

		/**
		 * Set the HTTP method to HEAD
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest head() {
			this.method = "HEAD";
			return this;
		}

		/**
		 * Set the HTTP method to OPTIONS
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest options() {
			this.method = "OPTIONS";
			return this;
		}

		/**
		 * Set the HTTP method to TRACE
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest trace() {
			this.method = "TRACE";
			return this;
		}

		/**
		 * Alias for get() - familiar fetch API naming
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest fetch() {
			this.method = "GET";
			return this;
		}

		/**
		 * Set the request timeout in seconds
		 *
		 * @param timeout The timeout in seconds
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest timeout( Integer timeout ) {
			this.timeout = timeout;
			return this;
		}

		/**
		 * Set the maximum number of characters retained in fileContent for a streaming response.
		 * Chunk callbacks continue receiving the complete response after this limit is reached.
		 *
		 * @param maxLength Maximum retained characters; must be greater than zero
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest maxStreamingContentLength( int maxLength ) {
			if ( maxLength <= 0 ) {
				throw new IllegalArgumentException( "Maximum streaming content length must be greater than zero" );
			}
			this.streamContentLimit = maxLength;
			return this;
		}

		/**
		 * Set the port number for the request
		 *
		 * @param port The port number
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest port( Integer port ) {
			this.port = port;
			return this;
		}

		/**
		 * Set the User-Agent header
		 *
		 * @param userAgent The user agent string
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest userAgent( String userAgent ) {
			this.userAgent = userAgent;
			return this;
		}

		/**
		 * Set the charset for the request
		 *
		 * @param charset The charset to use
		 *
		 * @return This builder for chaining
		 *
		 * @throws BoxRuntimeException if the charset is not supported
		 */
		public BoxHttpRequest charset( String charset ) {
			// Validate charset is supported
			if ( charset != null && !charset.isEmpty() ) {
				try {
					Charset.forName( charset );
				} catch ( Exception e ) {
					throw new BoxRuntimeException( "Invalid or unsupported charset: " + charset, e );
				}
			}
			this.charset = charset;
			return this;
		}

		/**
		 * Set whether to throw an error on HTTP error status codes (4xx, 5xx)
		 *
		 * @param throwOnError Whether to throw on error
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest throwOnError( boolean throwOnError ) {
			this.throwOnError = throwOnError;
			return this;
		}

		/**
		 * Set the params for the request
		 *
		 * @param params The params to set
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest params( ortus.boxlang.runtime.types.Array params ) {
			this.params = params;
			return this;
		}

		/**
		 * Set the request body directly (simpler alternative to using params)
		 *
		 * @param body The body content (String or byte[])
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest body( Object body ) {
			ortus.boxlang.runtime.types.IStruct param = new ortus.boxlang.runtime.types.Struct();
			param.put( ortus.boxlang.runtime.scopes.Key.type, "body" );
			param.put( ortus.boxlang.runtime.scopes.Key.value, body );
			this.params.add( param );
			return this;
		}

		/**
		 * Set the request body as XML with appropriate Content-Type header
		 *
		 * @param xmlContent The XML content as a string
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest xmlBody( String xmlContent ) {
			this.header( "Content-Type", "application/xml; charset=" + this.charset );
			return this.body( xmlContent );
		}

		/**
		 * Set the request body as JSON with appropriate Content-Type header
		 *
		 * @param jsonContent The JSON content as a string
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest jsonBody( String jsonContent ) {
			// Add Content-Type header for JSON
			this.header( "Content-Type", "application/json; charset=utf-8" );
			// Add body
			return this.body( jsonContent );
		}

		/**
		 * Add a header to the request
		 *
		 * @param name  The header name
		 * @param value The header value
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest header( String name, String value ) {
			ortus.boxlang.runtime.types.IStruct param = new ortus.boxlang.runtime.types.Struct();
			param.put( ortus.boxlang.runtime.scopes.Key.type, "header" );
			param.put( ortus.boxlang.runtime.scopes.Key._NAME, name );
			param.put( ortus.boxlang.runtime.scopes.Key.value, value );
			this.params.add( param );
			return this;
		}

		/**
		 * Add a URL parameter (query string parameter)
		 *
		 * @param name  The parameter name
		 * @param value The parameter value
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest urlParam( String name, String value ) {
			ortus.boxlang.runtime.types.IStruct param = new ortus.boxlang.runtime.types.Struct();
			param.put( ortus.boxlang.runtime.scopes.Key.type, "url" );
			param.put( ortus.boxlang.runtime.scopes.Key._NAME, name );
			param.put( ortus.boxlang.runtime.scopes.Key.value, value );
			param.put( ortus.boxlang.runtime.scopes.Key.encoded, true );
			this.params.add( param );
			return this;
		}

		/**
		 * Add a URL parameter with explicit encoding control
		 *
		 * @param name    The parameter name
		 * @param value   The parameter value
		 * @param encoded Whether the value should be URL encoded
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest urlParam( String name, String value, boolean encoded ) {
			ortus.boxlang.runtime.types.IStruct param = new ortus.boxlang.runtime.types.Struct();
			param.put( ortus.boxlang.runtime.scopes.Key.type, "url" );
			param.put( ortus.boxlang.runtime.scopes.Key._NAME, name );
			param.put( ortus.boxlang.runtime.scopes.Key.value, value );
			param.put( ortus.boxlang.runtime.scopes.Key.encoded, encoded );
			this.params.add( param );
			return this;
		}

		/**
		 * Add a form field parameter
		 *
		 * @param name  The field name
		 * @param value The field value
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest formField( String name, String value ) {
			ortus.boxlang.runtime.types.IStruct param = new ortus.boxlang.runtime.types.Struct();
			param.put( ortus.boxlang.runtime.scopes.Key.type, "formfield" );
			param.put( ortus.boxlang.runtime.scopes.Key._NAME, name );
			param.put( ortus.boxlang.runtime.scopes.Key.value, value );
			this.params.add( param );
			return this;
		}

		/**
		 * Add a form field parameter with explicit encoding control
		 *
		 * @param name    The field name
		 * @param value   The field value
		 * @param encoded Whether the value should be URL encoded
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest formField( String name, String value, boolean encoded ) {
			ortus.boxlang.runtime.types.IStruct param = new ortus.boxlang.runtime.types.Struct();
			param.put( ortus.boxlang.runtime.scopes.Key.type, "formfield" );
			param.put( ortus.boxlang.runtime.scopes.Key._NAME, name );
			param.put( ortus.boxlang.runtime.scopes.Key.value, value );
			param.put( ortus.boxlang.runtime.scopes.Key.encoded, encoded );
			this.params.add( param );
			return this;
		}

		/**
		 * Add a cookie to the request
		 *
		 * @param name  The cookie name
		 * @param value The cookie value
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest cookie( String name, String value ) {
			ortus.boxlang.runtime.types.IStruct param = new ortus.boxlang.runtime.types.Struct();
			param.put( ortus.boxlang.runtime.scopes.Key.type, "cookie" );
			param.put( ortus.boxlang.runtime.scopes.Key._NAME, name );
			param.put( ortus.boxlang.runtime.scopes.Key.value, value );
			this.params.add( param );
			return this;
		}

		/**
		 * Add a file to upload
		 *
		 * @param name     The field name
		 * @param filePath The path to the file to upload
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest file( String name, String filePath ) {
			return this.file( name, filePath, null );
		}

		/**
		 * Add a file to upload with explicit MIME type
		 *
		 * @param name     The field name
		 * @param filePath The path to the file to upload
		 * @param mimeType The MIME type of the file
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest file( String name, String filePath, String mimeType ) {
			IStruct param = new Struct( false );
			param.put( Key.type, "file" );
			param.put( Key._NAME, name );
			param.put( Key.file, filePath );
			param.put( Key.mimetype, mimeType );
			this.params.add( param );
			this.multipart = true;
			return this;
		}

		/**
		 * Configure Basic Authentication
		 *
		 * @param username The username
		 * @param password The password
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest withBasicAuth( String username, String password ) {
			this.username	= username;
			this.password	= password;
			this.authType	= "BASIC";
			return this;
		}

		/**
		 * Configure NTLM Authentication
		 * NTLM does not work over HTTP/2, so this forces HTTP/1.1.
		 *
		 * @param username    The username
		 * @param password    The password
		 * @param domain      The NTLM domain
		 * @param workstation The NTLM workstation
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest withNTLMAuth( String username, String password, String domain, String workstation ) {
			this.username		= username;
			this.password		= password;
			this.domain			= domain;
			this.workstation	= workstation;
			this.authType		= "NTLM";
			this.httpVersion	= HTTP_1; // NTLM does not work over HTTP/2
			return this;
		}

		/**
		 * Set the authentication type
		 *
		 * @param authType The authentication type (BASIC, NTLM)
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest authType( String authType ) {
			this.authType = authType.toUpperCase();
			return this;
		}

		/**
		 * Set the callback function for request start (called before request is sent)
		 *
		 * @param callback The request start callback function
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest onRequestStart( ortus.boxlang.runtime.types.Function callback ) {
			this.onRequestStartCallback = callback;
			return this;
		}

		/**
		 * Set the callback function for streaming chunk processing
		 *
		 * @param callback The chunk callback function
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest onChunk( ortus.boxlang.runtime.types.Function callback ) {
			this.onChunkCallback = callback;
			return this;
		}

		/**
		 * Set the callback function for raw binary response streaming.
		 * <p>
		 * The callback receives each chunk of the response body as a byte array exactly as it was read from
		 * the network (no text decoding and no line splitting), plus an info struct with
		 * <code>chunkNumber</code>, <code>totalBytes</code>, <code>headers</code> (first chunk only),
		 * <code>result</code> and <code>httpClient</code>. Returning an explicit boolean <code>false</code>
		 * stops the stream and closes the connection immediately.
		 * <p>
		 * When set, this takes precedence over {@link #onChunk(Function)}, and the request
		 * <code>timeout</code> acts as an idle timeout: the longest wait for the response headers or between
		 * received bytes. A non 2xx status skips the callback and is reported through the error callback.
		 * <p>
		 * Example:
		 *
		 * <pre>
		 * http( "https://example.com/audio.mp3" )
		 *     .timeout( 30 )
		 *     .onBinaryChunk( ( bytes, info ) => {
		 *         output.write( bytes )
		 *         // Stop after 1MB
		 *         return info.totalBytes lt 1048576
		 *     } )
		 *     .send()
		 * </pre>
		 *
		 * @param callback The binary chunk callback function
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest onBinaryChunk( ortus.boxlang.runtime.types.Function callback ) {
			this.onBinaryChunkCallback = callback;
			return this;
		}

		/**
		 * Set the callback function for error handling
		 *
		 * @param callback The error callback function
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest onError( ortus.boxlang.runtime.types.Function callback ) {
			this.onErrorCallback = callback;
			return this;
		}

		/**
		 * Set the callback function for request completion
		 *
		 * @param callback The completion callback function
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest onComplete( ortus.boxlang.runtime.types.Function callback ) {
			this.onCompleteCallback = callback;
			return this;
		}

		/**
		 * Configure retries. Retry is off until the number of retries is greater than zero.
		 * <p>
		 * Accepts a number (the retry times) or a struct with any of the keys
		 * <code>times</code>, <code>delay</code>, <code>on</code>, <code>backoff</code>, <code>maxDelay</code>,
		 * <code>when</code> and <code>onRetry</code>. Only the keys you pass are set, the last call wins per setting.
		 *
		 * @param options The retry times (numeric) or a struct of retry options
		 *
		 * @return This builder for chaining
		 *
		 * @throws BoxRuntimeException If the value or any option is invalid
		 */
		public BoxHttpRequest withRetry( Object options ) {
			if ( options == null ) {
				throw new BoxRuntimeException( "withRetry() requires a number of retries or a struct of options" );
			}
			CastAttempt<IStruct> structAttempt = StructCaster.attempt( options );
			if ( structAttempt.wasSuccessful() ) {
				IStruct struct = structAttempt.get();
				for ( Key key : new ArrayList<>( struct.keySet() ) ) {
					Object value = struct.get( key );
					switch ( key.getName().toLowerCase() ) {
						case "times" -> withRetryTimes( value );
						case "delay" -> withRetryDelay( value );
						case "on" -> withRetryOn( value );
						case "backoff" -> withRetryBackoff( value );
						case "maxdelay" -> withRetryMaxDelay( value );
						case "when" -> withRetryWhen( value );
						case "onretry" -> onRetry( value );
						default -> throw new BoxRuntimeException(
						    "Unknown withRetry() option [" + key.getName() + "]. Valid options are: times, delay, on, backoff, maxDelay, when, onRetry" );
					}
				}
				return this;
			}
			return withRetryTimes( options );
		}

		/**
		 * Set the number of retries from a numeric value. Zero turns retry off.
		 *
		 * @param value The number of retries, a whole number of zero or more
		 *
		 * @return This builder for chaining
		 *
		 * @throws BoxRuntimeException If the value is not a whole number of zero or more
		 */
		private BoxHttpRequest withRetryTimes( Object value ) {
			double times = castRetryNumber( "times", value );
			if ( times != Math.rint( times ) ) {
				throw new BoxRuntimeException( "The retry times [" + value + "] must be a whole number" );
			}
			this.retryTimes = ( int ) times;
			return this;
		}

		/**
		 * Seconds to wait between attempts. Default 1.
		 *
		 * @param seconds The wait in seconds, zero or more
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest withRetryDelay( Object seconds ) {
			this.retryDelay = castRetryNumber( "delay", seconds );
			return this;
		}

		/**
		 * The status codes that trigger a retry. Default 408, 429, 502, 503, 504.
		 *
		 * @param codes An array of codes, a comma list or a single code. An empty value retries on no status code.
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest withRetryOn( Object codes ) {
			Set<Integer> parsed = new java.util.LinkedHashSet<>();
			if ( codes == null ) {
				throw new BoxRuntimeException( "The retry on value cannot be null" );
			}
			// An array, or a comma list, or a single number. Every entry goes through the same validator
			CastAttempt<Array> arrayAttempt = ArrayCaster.attempt( codes );
			if ( arrayAttempt.wasSuccessful() ) {
				for ( Object code : arrayAttempt.get() ) {
					parsed.add( castRetryStatus( code ) );
				}
			} else if ( codes instanceof Number ) {
				parsed.add( castRetryStatus( codes ) );
			} else {
				for ( Object code : ListUtil.asList( StringCaster.cast( codes ), "," ) ) {
					String part = StringCaster.cast( code ).trim();
					if ( !part.isEmpty() ) {
						parsed.add( castRetryStatus( part ) );
					}
				}
			}
			this.retryOn = parsed;
			return this;
		}

		/**
		 * The wait strategy: <code>fixed</code> (default) or <code>exponential</code> (the wait doubles every attempt).
		 *
		 * @param backoff fixed or exponential
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest withRetryBackoff( Object backoff ) {
			String value = backoff == null ? "" : StringCaster.cast( backoff ).trim().toLowerCase();
			if ( !RETRY_BACKOFF_FIXED.equals( value ) && !RETRY_BACKOFF_EXPONENTIAL.equals( value ) ) {
				throw new BoxRuntimeException( "The retry backoff [" + backoff + "] must be one of: fixed, exponential" );
			}
			this.retryBackoff = value;
			return this;
		}

		/**
		 * The longest wait in seconds, for the backoff and for a <code>Retry-After</code> header. If the server asks
		 * for more than this, retrying stops and that response is returned. Default 60.
		 *
		 * @param seconds The cap in seconds, zero or more
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest withRetryMaxDelay( Object seconds ) {
			this.retryMaxDelay = castRetryNumber( "maxDelay", seconds );
			return this;
		}

		/**
		 * A predicate that receives the HTTP result struct. Return true to retry, in addition to the retry on status codes.
		 *
		 * @param callback A function ( httpResult ) returning a boolean, or null to clear it
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest withRetryWhen( Object callback ) {
			this.retryWhenCallback = castRetryFunction( "when", callback );
			return this;
		}

		/**
		 * A callback fired before each wait. It receives the attempt number that just failed, the HTTP result struct
		 * and the seconds it will wait.
		 *
		 * @param callback A function ( attempt, httpResult, waitSeconds ), or null to clear it
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest onRetry( Object callback ) {
			this.onRetryCallback = castRetryFunction( "onRetry", callback );
			return this;
		}

		/**
		 * Cast a retry setting to a number of zero or more, rejecting NaN and infinite values.
		 *
		 * @param name  The setting name, used in the error message
		 * @param value The value to cast
		 *
		 * @return The number
		 *
		 * @throws BoxRuntimeException If the value is not a number or is negative
		 */
		private double castRetryNumber( String name, Object value ) {
			CastAttempt<Number> attempt = NumberCaster.attempt( value );
			if ( !attempt.wasSuccessful() ) {
				throw new BoxRuntimeException( "The retry " + name + " [" + value + "] must be a number" );
			}
			double number = attempt.get().doubleValue();
			if ( Double.isNaN( number ) || Double.isInfinite( number ) || number < 0 ) {
				throw new BoxRuntimeException( "The retry " + name + " [" + value + "] must be zero or greater" );
			}
			return number;
		}

		/**
		 * Cast a retry on value to an HTTP status code. The value is checked as a whole number from
		 * 100 to 599 before it is narrowed, so 503.9 or an overflowing number is rejected.
		 *
		 * @param value The value to cast
		 *
		 * @return The status code
		 *
		 * @throws BoxRuntimeException If the value is not a whole number from 100 to 599
		 */
		private int castRetryStatus( Object value ) {
			// Validate before narrowing so 503.9 or an overflowing value is rejected, not turned into another status
			CastAttempt<Number> attempt = NumberCaster.attempt( value );
			if ( attempt.wasSuccessful() ) {
				double number = attempt.get().doubleValue();
				if ( number == Math.rint( number ) && number >= 100 && number <= 599 ) {
					return ( int ) number;
				}
			}
			throw new BoxRuntimeException( "The retry on status code [" + value + "] must be a number from 100 to 599" );
		}

		/**
		 * Cast a retry callback to a BoxLang function.
		 *
		 * @param name  The setting name, used in the error message
		 * @param value The function, or null to clear the callback
		 *
		 * @return The function, or null when the value is null
		 *
		 * @throws BoxRuntimeException If the value is not a function
		 */
		private ortus.boxlang.runtime.types.Function castRetryFunction( String name, Object value ) {
			if ( value == null ) {
				return null;
			}
			CastAttempt<ortus.boxlang.runtime.types.Function> attempt = FunctionCaster.attempt( value );
			if ( !attempt.wasSuccessful() ) {
				throw new BoxRuntimeException( "The retry " + name + " value must be a function" );
			}
			return attempt.get();
		}

		/**
		 * Set a custom transformer function to process the HTTP result.
		 * The transformer receives the httpResult struct and returns the transformed
		 * value.
		 *
		 * @param transformer The transformer function (Java Function or BoxLang
		 *                    Function)
		 *
		 * @return This builder for chaining
		 */
		@SuppressWarnings( "unchecked" )
		public BoxHttpRequest transform( Object transformer ) {
			if ( transformer instanceof java.util.function.Function ) {
				this.transformer = ( java.util.function.Function<IStruct, Object> ) transformer;
			} else if ( transformer instanceof ortus.boxlang.runtime.types.Function ) {
				// Wrap BoxLang Function in a Java Function
				ortus.boxlang.runtime.types.Function blFunction = ( ortus.boxlang.runtime.types.Function ) transformer;
				this.transformer = ( result ) -> this.context.invokeFunction( blFunction, new Object[] { result } );
			} else {
				throw new BoxRuntimeException( "Transformer must be a Function" );
			}
			return this;
		}

		/**
		 * Transform the response by parsing the fileContent as JSON.
		 * This is a pre-built transformer that automatically converts JSON responses to
		 * BoxLang types.
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest asJSON() {
			this.transformer = ( result ) -> {
				Object	fileContent		= result.get( Key.fileContent );
				// Convert the filecontent from JSON to BoxLang native
				Object	inflatedJSON	= JSONUtil.fromJSON( fileContent );
				return JSONUtil.mapToBLTypes( inflatedJSON, true );
			};
			return this;
		}

		/**
		 * Transform the response by returning the fileContent as-is (text).
		 * This is a pre-built transformer that extracts the response body as a string.
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest asText() {
			this.transformer = ( result ) -> result.get( Key.fileContent );
			return this;
		}

		/**
		 * Transform the response by parsing the fileContent as XML.
		 * This is a pre-built transformer that converts XML responses to BoxLang XML
		 * objects.
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest asXML() {
			this.transformer = ( result ) -> {
				Object	fileContent	= result.get( Key.fileContent );
				String	xmlString	= fileContent instanceof String ? ( String ) fileContent : fileContent.toString();
				return new ortus.boxlang.runtime.types.XML( xmlString );
			};
			return this;
		}

		/**
		 * Set the output file for saving the response
		 *
		 * @param file The file name or path
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest outputFile( String file ) {
			this.outputFile = file;
			return this;
		}

		/**
		 * Conditional execution - execute the lambda only if the condition is true
		 *
		 * @param condition The condition to check
		 * @param action    The action to execute if condition is true
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest when( boolean condition, java.util.function.Consumer<BoxHttpRequest> action ) {
			if ( condition ) {
				action.accept( this );
			}
			return this;
		}

		/**
		 * Conditional execution - execute the lambda only if the value is null
		 *
		 * @param value  The value to check
		 * @param action The action to execute if value is null
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest ifNull( Object value, java.util.function.Consumer<BoxHttpRequest> action ) {
			if ( value == null ) {
				action.accept( this );
			}
			return this;
		}

		/**
		 * Conditional execution - execute the lambda only if the value is not null
		 *
		 * @param value  The value to check
		 * @param action The action to execute if value is not null
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest ifNotNull( Object value, java.util.function.Consumer<BoxHttpRequest> action ) {
			if ( value != null ) {
				action.accept( this );
			}
			return this;
		}

		/**
		 * Enable or force SSE (Server-Sent Events) mode
		 *
		 * @param sse Whether to force SSE mode
		 *
		 * @return This builder for chaining
		 */
		public BoxHttpRequest sse( boolean sse ) {
			this.forceSSE = sse;
			return this;
		}

		/**
		 * This method returns a struct of what the request would look like when
		 * sending.
		 * It is used for debugging to know the state of the Request before sending.
		 *
		 * @return A Struct representing the request state
		 */
		public IStruct inspect() {
			IStruct requestStruct = new Struct( false );
			requestStruct.put( Key.authType, this.authType );
			requestStruct.put( Key.charset, this.charset );
			requestStruct.put( Key.error, this.error );
			requestStruct.put( Key.errorMessage, this.errorMessage );
			requestStruct.put( Key.httpVersion, this.httpVersion );
			requestStruct.put( Key.isBinaryNever, this.isBinaryNever );
			requestStruct.put( Key.isBinaryRequest, this.isBinaryRequest );
			requestStruct.put( Key.method, this.method );
			requestStruct.put( Key.multipart, this.multipart );
			requestStruct.put( Key.outputDirectory, this.outputDirectory );
			requestStruct.put( Key.outputFile, this.outputFile );
			requestStruct.put( Key.params, this.params );
			requestStruct.put( Key.port, this.port );
			requestStruct.put( Key.requestID, this.requestID );
			requestStruct.put( Key.sse, this.forceSSE );
			requestStruct.put( Key.throwOnError, this.throwOnError );
			requestStruct.put( Key.timeout, this.timeout );
			requestStruct.put( Key.URL, this.url );
			requestStruct.put( Key.userAgent, this.userAgent );
			requestStruct.put( Key.username, this.username != null ? "****" : null );
			return requestStruct;
		}

		/**
		 * ------------------------------------------------------------------------------
		 * Processors
		 * ------------------------------------------------------------------------------
		 */

		/**
		 * Process form fields for the request
		 *
		 * @param requestBuilder The HttpRequest.Builder to modify
		 * @param bodyPublisher  The body publisher (if any)
		 * @param formFields     The list of form fields
		 *
		 * @return The body publisher with form data
		 *
		 * @throws BoxRuntimeException if an error occurs during processing
		 */
		private HttpRequest.BodyPublisher processFormFields(
		    HttpRequest.Builder requestBuilder,
		    HttpRequest.BodyPublisher bodyPublisher,
		    List<IStruct> formFields ) {
			// Cannot have an existing body when using form fields
			if ( bodyPublisher != null ) {
				throw new BoxRuntimeException(
				    "Cannot use a formfield httpparam with an existing http body: " + bodyPublisher.toString() );
			}

			bodyPublisher = HttpRequest.BodyPublishers.ofString(
			    formFields.stream()
			        .map( formField -> {
				        String value = StringCaster.cast( formField.get( Key.value ) );
				        if ( BooleanCaster.cast( formField.getOrDefault( Key.encoded, true ) ) ) {
					        value = EncryptionUtil.urlEncode( value, StandardCharsets.UTF_8 );
				        }
				        return StringCaster.cast( formField.get( Key._name ) ) + "=" + value;
			        } )
			        .collect( Collectors.joining( "&" ) ) );

			requestBuilder.header( "Content-Type", "application/x-www-form-urlencoded" );
			return bodyPublisher;
		}

		/**
		 * Process file uploads for the request
		 *
		 * @param requestBuilder The HttpRequest.Builder to modify
		 * @param bodyPublisher  The body publisher (if any)
		 * @param formFields     The list of form fields
		 * @param files          The list of files
		 *
		 * @return The body publisher with multipart data
		 *
		 * @throws IOException
		 *
		 * @throws BoxRuntimeException if an error occurs during processing
		 */
		private HttpRequest.BodyPublisher processFiles(
		    HttpRequest.Builder requestBuilder,
		    HttpRequest.BodyPublisher bodyPublisher,
		    List<IStruct> formFields,
		    List<IStruct> files ) throws IOException {
			// Cannot have an existing body when using multipart
			if ( bodyPublisher != null ) {
				throw new BoxRuntimeException(
				    "Cannot use a multipart body with an existing http body: " + bodyPublisher.toString() );
			}

			HttpRequestMultipartBody.Builder multipartBodyBuilder = new HttpRequestMultipartBody.Builder();
			for ( IStruct param : files ) {
				ResolvedFilePath	path		= FileSystemUtil.expandPath( context, StringCaster.cast( param.get( Key.file ) ) );
				File				file		= path.absolutePath().toFile();
				String				mimeType	= Optional
				    .ofNullable( param.getAsString( Key.mimetype ) )
				    .orElseGet( () -> URLConnection.getFileNameMap().getContentTypeFor( file.getName() ) );
				multipartBodyBuilder.addPart( StringCaster.cast( param.get( Key._name ) ), file, mimeType, file.getName() );
			}

			for ( IStruct formField : formFields ) {
				multipartBodyBuilder.addPart( StringCaster.cast( formField.get( Key._name ) ),
				    StringCaster.cast( formField.get( Key.value ) ) );
			}

			HttpRequestMultipartBody multipartBody = multipartBodyBuilder.build();
			requestBuilder.header( "Content-Type", multipartBody.getContentType() );
			bodyPublisher = HttpRequest.BodyPublishers.ofByteArray( multipartBody.getBody() );
			return bodyPublisher;
		}

		/**
		 * Process the parameters for the request
		 *
		 * @param uriBuilder     The URIBuilder to modify
		 * @param requestBuilder The HttpRequest.Builder to modify
		 * @param formFields     The list of form fields
		 * @param files          The list of files
		 * @param bodyPublisher  The body publisher (if any)
		 *
		 * @return The body publisher (possibly modified)
		 *
		 * @throws BoxRuntimeException if an error occurs during processing
		 */
		private HttpRequest.BodyPublisher processParams(
		    URIBuilder uriBuilder,
		    HttpRequest.Builder requestBuilder,
		    List<IStruct> formFields,
		    List<IStruct> files,
		    HttpRequest.BodyPublisher bodyPublisher ) {

			// Iterate over each param and process based on type
			for ( Object p : this.params ) {
				IStruct	param	= StructCaster.cast( p );
				String	type	= StringCaster.cast( param.get( Key.type ) );

				// Process based on type
				switch ( type.toLowerCase() ) {
					// We need to use `setHeader` to overwrite any previously set headers
					case "header" -> {
						String headerName = StringCaster.cast( param.get( Key._NAME ) );
						if ( headerName != null && JAVA_RESTRICTED_HEADERS.contains( headerName.toLowerCase() ) ) {
							logger.trace( "Ignoring restricted header [{}] for Java HttpClient compatibility", headerName );
							continue;
						}
						// We need to downgrade our HTTP version if a TE header is present and is not
						// `trailers`
						// because HTTP/2 does not support the TE header with any other values
						if ( headerName.equalsIgnoreCase( "TE" )
						    && !StringCaster.cast( param.get( Key.value ) ).equalsIgnoreCase( "trailers" ) ) {
							requestBuilder.version( HttpClient.Version.HTTP_1_1 );
						}
						requestBuilder.setHeader( headerName, StringCaster.cast( param.get( Key.value ) ) );
					}

					// Set body content
					case "body" -> {
						if ( bodyPublisher != null ) {
							throw new BoxRuntimeException( "Cannot use a body httpparam with an existing http body: "
							    + bodyPublisher.toString() );
						}
						if ( param.get( Key.value ) instanceof byte[] bodyBytes ) {
							bodyPublisher = HttpRequest.BodyPublishers.ofByteArray( bodyBytes );
						} else if ( StringCaster.attempt( param.get( Key.value ) ).wasSuccessful() ) {
							bodyPublisher = HttpRequest.BodyPublishers
							    .ofString( StringCaster.cast( param.get( Key.value ) ) );
						} else {
							throw new BoxRuntimeException(
							    "The body attribute provided is not a valid string nor a binary object." );
						}
					}

					// XML body
					case "xml" -> {
						if ( bodyPublisher != null ) {
							throw new BoxRuntimeException( "Cannot use a xml httpparam with an existing http body: "
							    + bodyPublisher.toString() );
						}
						requestBuilder.header( "Content-Type", "text/xml" );
						bodyPublisher = HttpRequest.BodyPublishers.ofString( StringCaster.cast( param.get( Key.value ) ) );
					}

					// CGI parameter - uses URL encoding
					case "cgi" -> requestBuilder.header( StringCaster.cast( param.get( Key._NAME ) ),
					    BooleanCaster.cast( param.getOrDefault( Key.encoded, false ) )
					        ? EncryptionUtil.urlEncode( StringCaster.cast( param.get( Key.value ) ) )
					        : StringCaster.cast( param.get( Key.value ) ) );

					// File to upload
					case "file" -> files.add( param );

					// URL parameter
					case "url" -> uriBuilder.addParameter(
					    StringCaster.cast( param.get( Key._NAME ) ),
					    BooleanCaster.cast( param.getOrDefault( Key.encoded, true ) )
					        ? EncryptionUtil.urlEncode( StringCaster.cast( param.get( Key.value ) ),
					            StandardCharsets.UTF_8 )
					        : StringCaster.cast( param.get( Key.value ) ) );

					// Form field
					case "formfield" -> formFields.add( param );

					// Cookie
					case "cookie" -> requestBuilder.header( "Cookie",
					    StringCaster.cast( param.get( Key._NAME ) )
					        + "="
					        + EncryptionUtil.urlEncode( StringCaster.cast( param.get( Key.value ) ),
					            StandardCharsets.UTF_8 ) );

					// Unhandled type
					default -> throw new BoxRuntimeException( "Unhandled HTTPParam type: " + type );
				}
			}
			return bodyPublisher;
		}

		/**
		 * Setup Basic Authentication header
		 *
		 * @param requestBuilder The HttpRequest.Builder to add the header to
		 */
		private void setupBasicAuth( HttpRequest.Builder requestBuilder ) {
			String	auth		= ( this.username != null ? this.username : "" ) + ":"
			    + ( this.password != null ? this.password : "" );
			String	encodedAuth	= Base64.getEncoder().encodeToString( auth.getBytes( StandardCharsets.UTF_8 ) );
			requestBuilder.header( "Authorization", "Basic " + encodedAuth );
		}

		/**
		 * Prepare the HttpRequest based on the configured parameters.
		 *
		 * @throws URISyntaxException
		 * @throws IOException
		 */
		private BoxHttpRequest prepareRequest() throws URISyntaxException, IOException {
			String requestUrl = this.url;
			if ( this.encodeUrl ) {
				int	schemeEnd		= requestUrl.indexOf( "://" );
				int	authorityEnd	= requestUrl.length();
				for ( char delimiter : new char[] { '/', '?', '#' } ) {
					int position = requestUrl.indexOf( delimiter, schemeEnd < 0 ? 0 : schemeEnd + 3 );
					if ( position >= 0 ) {
						authorityEnd = Math.min( authorityEnd, position );
					}
				}
				requestUrl = requestUrl.substring( 0, authorityEnd ) + URL_UNSAFE_CHARACTERS.matcher( requestUrl.substring( authorityEnd ) )
				    .replaceAll( match -> EncryptionUtil.urlEncode( match.group(), StandardCharsets.UTF_8 ) );
			}
			// Setup Request Builders
			HttpRequest.Builder			requestBuilder	= HttpRequest.newBuilder();
			URIBuilder					uriBuilder		= new URIBuilder( requestUrl );
			HttpRequest.BodyPublisher	bodyPublisher	= null;
			List<IStruct>				formFields		= new ArrayList<>();
			List<IStruct>				files			= new ArrayList<>();

			// Process Port if provided
			if ( this.port != null ) {
				uriBuilder.setPort( this.port );
			}

			// Basic metadata for the request and results
			requestBuilder
			    .version( this.httpVersion.equalsIgnoreCase( HTTP_1 ) ? HttpClient.Version.HTTP_1_1
			        : HttpClient.Version.HTTP_2 )
			    .header( "User-Agent", this.userAgent )
			    .header( "Accept-Encoding", "gzip, deflate" );

			// Set a request Timeout if specified
			if ( this.timeout > 0 ) {
				requestBuilder.timeout( java.time.Duration.ofSeconds( this.timeout ) );
			}

			// Setup Accept and Cache-Control headers based on SSE mode
			if ( this.forceSSE ) {
				requestBuilder
				    .header( "Accept", "text/event-stream" )
				    .header( "Cache-Control", "no-cache" );
			} else {
				requestBuilder
				    .header( "Accept", "*/*" )
				    .header( "Cache-Control", "no-cache" );
			}

			// Setup Basic Auth if provided
			if ( this.username != null && this.password != null && !"NTLM".equalsIgnoreCase( this.authType ) ) {
				setupBasicAuth( requestBuilder );
			}

			// Process HTTP Params - returns the bodyPublisher if any body-type params were
			// found
			bodyPublisher = processParams( uriBuilder, requestBuilder, formFields, files, bodyPublisher );

			// Process Files - multipart/form-data
			if ( !files.isEmpty() ) {
				bodyPublisher = processFiles( requestBuilder, bodyPublisher, formFields, files );
			} else if ( !formFields.isEmpty() ) {
				// application/x-www-form-urlencoded
				// Process Form Fields
				bodyPublisher = processFormFields( requestBuilder, bodyPublisher, formFields );
			}

			// Set body publisher to empty string if still null
			// We also explicitly set the Content-Length: 0 header because even ofString("")
			// may not reliably include it, especially over HTTP/2 which uses frame-based length.
			if ( bodyPublisher == null ) {
				bodyPublisher = HttpRequest.BodyPublishers.ofString( "" );
				requestBuilder.header( "Content-Length", "0" );
			}

			// Finalize Request Building with different settings
			requestBuilder
			    .method( this.method, bodyPublisher )
			    .uri( uriBuilder.build() );

			// Build the final HttpRequest
			this.targetHttpRequest = requestBuilder.build();

			return this;
		}

		/**
		 * --------------------------------------------------------------------------
		 * Terminal Operations (Execution)
		 * --------------------------------------------------------------------------
		 */

		/**
		 * Execute the HTTP request and process the response.
		 * <p>
		 * This is the main terminal operation that executes the HTTP request based on
		 * the configured
		 * parameters. The method handles both streaming and buffered response modes,
		 * manages callbacks,
		 * tracks statistics, and provides comprehensive error handling.
		 * <p>
		 * <strong>Execution Flow:</strong>
		 * <ol>
		 * <li>Request Preparation: Builds the HttpRequest with all configured
		 * parameters (URL, method, headers, body, auth, etc.)</li>
		 * <li>Pre-Request Setup: Initializes timing, updates client statistics,
		 * populates result metadata</li>
		 * <li>Request Start Event: Fires ON_HTTP_REQUEST interceptor event and
		 * onRequestStart callback</li>
		 * <li>Request Execution:
		 * <ul>
		 * <li>Streaming Mode: If onChunk callback is provided, processes response in
		 * chunks with SSE detection</li>
		 * <li>Buffered Mode: Receives entire response then processes (default)</li>
		 * </ul>
		 * </li>
		 * <li>Response Processing: Decodes, transforms, and populates httpResult
		 * struct</li>
		 * <li>Post-Response Events: Fires ON_HTTP_RESPONSE interceptor and onComplete
		 * callback</li>
		 * <li>Finalization: Calculates execution time and updates client
		 * statistics</li>
		 * </ol>
		 * <p>
		 * <strong>Error Handling:</strong>
		 * <p>
		 * The method catches and handles multiple exception types gracefully:
		 * <ul>
		 * <li><strong>HttpTimeoutException:</strong> Request timeout - sets 408 status,
		 * calls onError callback</li>
		 * <li><strong>SocketException/ConnectException:</strong> Connection failures
		 * (DNS, SSL/TLS, network) - sets 502 status</li>
		 * <li><strong>BoxRuntimeException:</strong> Re-thrown immediately (validation
		 * errors, hard-stop errors)</li>
		 * <li><strong>InterruptedException:</strong> Thread interrupted - sets error
		 * state and re-interrupts thread</li>
		 * <li><strong>ExecutionException:</strong> Wraps various HTTP execution
		 * failures - unwraps and handles inner exception</li>
		 * <li><strong>Other Exceptions:</strong> Catch-all for unexpected errors - sets
		 * 500 status</li>
		 * </ul>
		 * <p>
		 * <strong>Statistics Tracking:</strong>
		 * <p>
		 * Updates various client-level metrics:
		 * <ul>
		 * <li>Total/successful/failed request counts</li>
		 * <li>Execution time (min/max/total)</li>
		 * <li>Bytes sent/received</li>
		 * <li>Failure type counters (timeout, connection, TLS, protocol)</li>
		 * </ul>
		 * <p>
		 * <strong>Usage Example:</strong>
		 *
		 * <pre>
		 *
		 * BoxHttpRequest request = httpClient.newRequest( "https://api.example.com/data" )
		 *     .method( "POST" )
		 *     .header( "Content-Type", "application/json" )
		 *     .onComplete( result -> {
		 * 	} )
		 *     .send();
		 *
		 * IStruct result = request.getHttpResult();
		 * </pre>
		 *
		 * @return This BoxHttpRequest instance with populated httpResult struct
		 *         containing:
		 *         <ul>
		 *         <li>statusCode - HTTP status code (e.g., 200, 404, 500)</li>
		 *         <li>statusText - HTTP status text (e.g., "OK", "Not Found")</li>
		 *         <li>fileContent - Response body (String or byte[])</li>
		 *         <li>headers - Response headers as IStruct</li>
		 *         <li>charset - Response charset</li>
		 *         <li>executionTime - Request duration in milliseconds</li>
		 *         <li>request - Original request metadata</li>
		 *         <li>errorDetail - Error message if request failed</li>
		 *         <li>stream - Boolean indicating if streaming mode was used</li>
		 *         <li>sse - Boolean indicating if SSE mode was detected/forced</li>
		 *         </ul>
		 *
		 * @see #ifSuccessful(Consumer) For conditional success handling
		 * @see #ifFailed(BiConsumer) For conditional failure handling
		 * @see #onRequestStart(Function) For pre-request callbacks
		 * @see #onChunk(Function) For streaming mode
		 * @see #onComplete(Function) For post-request callbacks
		 * @see #onError(Function) For error callbacks
		 */
		private BoxHttpRequest invoke() {
			try {
				// Mark the start time of the request
				this.startTime = new DateTime();

				// Update client usage tracking
				BoxHttpClient.this.updateLastUsedTimestamp();
				BoxHttpClient.this.totalRequests.incrementAndGet();

				/**
				 * ------------------------------------------------------------------------------
				 * PREPARE THE REQUEST
				 * ------------------------------------------------------------------------------
				 * This builds the HttpRequest object based on the provided configuration
				 * It setups the this.targetHttpRequest object for execution
				 * This is used by streaming and buffered modes
				 */
				prepareRequest();
				BoxHttpClient.this.observeRequest( this.targetHttpRequest );

				/**
				 * ------------------------------------------------------------------------------
				 * BYTES SENT TRACKING
				 * ------------------------------------------------------------------------------
				 */
				this.targetHttpRequest.bodyPublisher().ifPresent( publisher -> {
					publisher.contentLength();
					long contentLength = publisher.contentLength();
					if ( contentLength > 0 ) {
						BoxHttpClient.this.bytesSent.addAndGet( contentLength );
					}
				} );

				/**
				 * ------------------------------------------------------------------------------
				 * PRE-REQUEST RESULT SETUP
				 * ------------------------------------------------------------------------------
				 */

				// Prepare the Http Reesults with the request info so we can start
				this.httpResult.put( Key.requestID, this.requestID );
				this.httpResult.put( Key.userAgent, this.userAgent );
				this.httpResult.put( Key.stream, this.onChunkCallback != null || this.onBinaryChunkCallback != null );
				// Note, if sse was not set explicitly, this will be false
				// Content type detection for SSE is done after receiving the response headers
				this.httpResult.put( Key.sse, this.forceSSE );
				this.httpResult.put( Key.startTime, this.startTime );
				this.httpResult.put(
				    Key.request,
				    Struct.ofNonConcurrent(
				        Key.charset, this.charset,
				        Key.headers, Struct.fromMap( this.targetHttpRequest.headers().map() ),
				        Key.httpVersion, this.httpVersion,
				        Key.method, method,
				        Key.multipart, this.multipart,
				        Key.timeout, this.timeout,
				        Key.URL, this.targetHttpRequest.uri().toString() ) );

				/**
				 * ------------------------------------------------------------------------------
				 * ON HTTP REQUEST EVENT
				 * ------------------------------------------------------------------------------
				 */
				interceptorService.announce(
				    BoxEvent.ON_HTTP_REQUEST,
				    ( java.util.function.Supplier<IStruct> ) () -> Struct.ofNonConcurrent(
				        Key.result, this.httpResult,
				        Key.httpClient, BoxHttpClient.this,
				        Key.httpRequest, this.targetHttpRequest ) );

				/**
				 * ------------------------------------------------------------------------------
				 * EXECUTE THE REQUEST
				 * ------------------------------------------------------------------------------
				 * - Streaming mode if onChunkCallback or onBinaryChunkCallback is provided
				 * - Buffered mode otherwise
				 */

				if ( this.onChunkCallback != null || this.onBinaryChunkCallback != null ) {
					// Streaming mode: process response in chunks
					invokeStreaming();
				} else {
					// Buffered mode: get the full response at once
					invokeBuffered();
				}
			} catch ( ExecutionException e ) {
				Throwable innerException = e.getCause();
				this.error				= true;
				this.requestException	= e;
				this.errorMessage		= e.getMessage();

				logger.error( "ExecutionException during HTTP request", e );

				// Handle timeout exceptions FIRST (most specific)
				if ( innerException instanceof HttpTimeoutException ) {
					logger.trace( "HttpTimeoutException detected - request timed out after {} seconds", this.timeout );
					BoxHttpClient.this.timeoutFailures.incrementAndGet();
					HttpResponseHelper.populateErrorResponse(
					    this.httpResult,
					    STATUS_REQUEST_TIMEOUT,
					    "Request Timeout",
					    "Request Timeout",
					    "The request timed out after " + this.timeout + " second(s)",
					    this.charset,
					    Duration.between( this.startTime.toInstant(), Instant.now() ).toMillis() );
					// Call onError callback if provided
					if ( onErrorCallback != null ) {
						fireFinalCallback( this.onErrorCallback, new Object[] { innerException, this.httpResult } );
					}
				}
				// Handle connection exceptions
				else if ( innerException instanceof SocketException ) {
					logger.trace( "SocketException detected: {}", innerException.getMessage() );
					// Check if it's a TLS/SSL failure
					if ( innerException instanceof javax.net.ssl.SSLException ||
					    ( innerException.getCause() instanceof javax.net.ssl.SSLException ) ) {
						BoxHttpClient.this.tlsFailures.incrementAndGet();
					} else {
						BoxHttpClient.this.connectionFailures.incrementAndGet();
					}
					String errorDetail;
					if ( innerException instanceof ConnectException ) {
						if ( this.targetHttpRequest.uri() != null ) {
							errorDetail = String.format( "Unknown host: %s: Name or service not known.",
							    this.targetHttpRequest.uri().getHost() );
						} else {
							errorDetail = String.format( "Unknown host: %s: Name or service not known.",
							    this.targetHttpRequest.uri().toString() );
						}
					} else {
						errorDetail = "Connection Failure: " + innerException.getMessage();
					}
					HttpResponseHelper.populateErrorResponse(
					    this.httpResult,
					    STATUS_BAD_GATEWAY,
					    "Bad Gateway",
					    "Connection Failure",
					    errorDetail,
					    this.charset,
					    Duration.between( this.startTime.toInstant(), Instant.now() ).toMillis() );
					// Call onError callback if provided
					if ( onErrorCallback != null ) {
						fireFinalCallback( this.onErrorCallback, new Object[] { innerException, this.httpResult } );
					}
				}
				// Handle any other ExecutionException
				else {
					logger.error(
					    "Unhandled ExecutionException with inner exception: {}",
					    innerException != null ? innerException.getClass().getName() : "null", e );
					// Track as HTTP protocol failure if it's an HTTP-related exception
					if ( innerException != null &&
					    ( innerException.getClass().getName().contains( "Http" ) ||
					        innerException.getClass().getName().contains( "Protocol" ) ) ) {
						BoxHttpClient.this.httpProtocolFailures.incrementAndGet();
					}
					String errorDetail = innerException != null
					    ? innerException.getClass().getName() + ": " + innerException.getMessage()
					    : e.getMessage();
					HttpResponseHelper.populateErrorResponse(
					    this.httpResult,
					    STATUS_INTERNAL_ERROR,
					    "Internal Server Error",
					    "",
					    errorDetail,
					    this.charset,
					    Duration.between( this.startTime.toInstant(), Instant.now() ).toMillis() );
					// Call onError callback if provided
					if ( onErrorCallback != null ) {
						fireFinalCallback( this.onErrorCallback,
						    new Object[] { innerException != null ? innerException : e, this.httpResult } );
					}
				}
			} catch ( InterruptedException e ) {
				// interrupt the thread
				Thread.currentThread().interrupt();
				logger.warn( "Thread interrupted during HTTP request", e );
				this.error				= true;
				this.errorMessage		= e.getMessage();
				this.requestException	= e;
				this.httpResult.put( Key.errorDetail, "Thread interrupted: " + e.getMessage() );
				// Throwing InterruptedException to respect thread interruption
				throw new BoxRuntimeException( "Thread interrupted during HTTP request", e );
			}
			// BoxRuntimeException should always be re-thrown (e.g., binary validation
			// errors, hard-stop errors, etc.)
			catch ( BoxRuntimeException e ) {
				logger.error( "BoxRuntimeException during HTTP request - re-throwing", e );
				throw e;
			}
			// Catch-all for any other unexpected exceptions
			catch ( Exception e ) {
				logger.error( "Unexpected exception during HTTP request", e );
				if ( this.onErrorCallback != null ) {
					fireFinalCallback( this.onErrorCallback,
					    new Object[] { e, this.httpResult } );
				}
				this.error				= true;
				this.errorMessage		= e.getMessage();
				this.requestException	= e;
				this.httpResult.put( Key.statusCode, STATUS_INTERNAL_ERROR );
				this.httpResult.put( Key.status_code, STATUS_INTERNAL_ERROR );
				this.httpResult.put( Key.statusText, "Internal Server Error" );
				this.httpResult.put( Key.status_text, "Internal Server Error" );
				this.httpResult.put( Key.errorDetail, e.getClass().getName() + ": " + e.getMessage() );
				this.httpResult.put( Key.charset, this.charset );
				this.httpResult.put( Key.executionTime,
				    Duration.between( this.startTime.toInstant(), Instant.now() ).toMillis() );
			} finally {
				// Always calculate execution time if not already set (success path)
				if ( this.startTime != null && !this.httpResult.containsKey( Key.executionTime ) ) {
					this.httpResult.put( Key.executionTime,
					    Duration.between( this.startTime.toInstant(), Instant.now() ).toMillis() );
				}

				// Always provide a stable result shape, even for low-level failures.
				ensureDefaultResponseKeys();

				// Update statistics based on request outcome
				if ( this.error ) {
					BoxHttpClient.this.failedRequests.incrementAndGet();
				} else {
					BoxHttpClient.this.successfulRequests.incrementAndGet();
				}

				// Track execution time
				if ( this.httpResult.containsKey( Key.executionTime ) ) {
					long executionTime = ( ( Number ) this.httpResult.get( Key.executionTime ) ).longValue();
					BoxHttpClient.this.totalExecutionTimeMs.addAndGet( executionTime );

					// Update min execution time
					long currentMin;
					do {
						currentMin = BoxHttpClient.this.minExecutionTimeMs.get();
						if ( executionTime >= currentMin )
							break;
					} while ( !BoxHttpClient.this.minExecutionTimeMs.compareAndSet( currentMin, executionTime ) );

					// Update max execution time
					long currentMax;
					do {
						currentMax = BoxHttpClient.this.maxExecutionTimeMs.get();
						if ( executionTime <= currentMax )
							break;
					} while ( !BoxHttpClient.this.maxExecutionTimeMs.compareAndSet( currentMax, executionTime ) );
				}

				// Track bytes consumed directly from the HTTP response body.
				if ( this.receivedBytes > 0 ) {
					BoxHttpClient.this.bytesReceived.addAndGet( this.receivedBytes );
				}

				/**
				 * ------------------------------------------------------------------------------
				 * ON HTTP ERROR EVENT
				 * ------------------------------------------------------------------------------
				 * When a network-level failure occurs (timeout, DNS, connection error, etc.)
				 * the success-path announcements inside invokeBuffered/invokeStreaming are
				 * never reached. We announce ON_HTTP_ERROR here so that interceptors can
				 * observe and react to failed requests (e.g. host attribution, circuit-breaking,
				 * tracing).
				 *
				 * The {@code result} struct is fully populated by {@link #ensureDefaultResponseKeys()}
				 * before this point, so its shape is stable regardless of failure type.
				 */
				if ( this.error ) {
					interceptorService.announce(
					    BoxEvent.ON_HTTP_ERROR,
					    ( java.util.function.Supplier<IStruct> ) () -> Struct.ofNonConcurrent(
					        Key.result, this.httpResult,
					        Key.httpClient, BoxHttpClient.this ) );
				}
			}

			return this;
		}

		/**
		 * Run the request, retrying when retry is configured.
		 * <p>
		 * Each attempt runs the full {@link #invoke()} pipeline with its own timeout. The <code>onError</code> and
		 * <code>onComplete</code> callbacks are held back and only fire for the final attempt. A retry happens when the
		 * status code is in the retry on list or the retry when predicate returns true. A <code>Retry-After</code>
		 * header sets the wait, and if it is longer than the max delay, retrying stops. Retrying also stops once a
		 * streaming chunk callback has fired.
		 */
		private void invokeWithRetry() {
			if ( this.retryTimes <= 0 ) {
				// Set before invoke so the onError and onComplete callbacks see it too
				this.httpResult.put( Key.retryCount, 0 );
				invoke();
				return;
			}

			this.retryCount				= 0;
			this.deferFinalCallbacks	= true;
			try {
				while ( true ) {
					this.deferredCallbacks.clear();
					invoke();

					if ( this.retryCount >= this.retryTimes || !shouldRetry() ) {
						break;
					}

					double waitSeconds = nextRetryWaitSeconds( this.retryCount + 1 );
					if ( waitSeconds < 0 ) {
						// Retry-After is longer than the max delay, hand back this response
						break;
					}

					this.retryCount++;
					logger.debug( "Retrying HTTP request [{}], attempt {} of {} in {} second(s)", this.requestID, this.retryCount, this.retryTimes,
					    waitSeconds );
					if ( this.onRetryCallback != null ) {
						this.context.invokeFunction( this.onRetryCallback, new Object[] { this.retryCount, this.httpResult, waitSeconds } );
					}
					sleepSeconds( waitSeconds );
					resetAttemptState();
				}
			} finally {
				this.deferFinalCallbacks = false;
			}

			this.httpResult.put( Key.retryCount, this.retryCount );
			// Fire the held back callbacks of the final attempt
			List<Runnable> toFire = new ArrayList<>( this.deferredCallbacks );
			this.deferredCallbacks.clear();
			toFire.forEach( Runnable::run );
		}

		/**
		 * Should the attempt that just finished be retried?
		 */
		private boolean shouldRetry() {
			if ( this.chunkDelivered ) {
				return false;
			}
			Object	rawStatus	= this.httpResult.get( Key.statusCode );
			int		statusCode	= rawStatus == null ? STATUS_INTERNAL_ERROR : IntegerCaster.cast( rawStatus );
			if ( this.retryOn.contains( statusCode ) ) {
				return true;
			}
			if ( this.retryWhenCallback != null ) {
				return BooleanCaster.cast( this.context.invokeFunction( this.retryWhenCallback, new Object[] { this.httpResult } ) );
			}
			return false;
		}

		/**
		 * Work out the wait before the next attempt.
		 *
		 * @param retryNumber The retry about to happen, starting at 1
		 *
		 * @return The seconds to wait, or -1 if the server asked for longer than the max delay
		 */
		private double nextRetryWaitSeconds( int retryNumber ) {
			Double retryAfter = parseRetryAfterSeconds();
			if ( retryAfter != null ) {
				return retryAfter > this.retryMaxDelay ? -1 : retryAfter;
			}
			double wait = this.retryDelay;
			if ( RETRY_BACKOFF_EXPONENTIAL.equals( this.retryBackoff ) ) {
				wait = this.retryDelay * Math.pow( 2, retryNumber - 1 );
			}
			return Math.min( wait, this.retryMaxDelay );
		}

		/**
		 * Read the Retry-After response header, in seconds or as an HTTP date.
		 *
		 * @return The seconds to wait, or null when the header is missing or cannot be read
		 */
		private Double parseRetryAfterSeconds() {
			Object headers = this.httpResult.get( Key.responseHeader );
			if ( ! ( headers instanceof IStruct headerStruct ) ) {
				return null;
			}
			String value = HttpResponseHelper.extractFirstHeaderByName( headerStruct, Key.of( "Retry-After" ) );
			if ( value == null || value.isBlank() ) {
				return null;
			}
			value = value.trim();
			CastAttempt<Double> secondsAttempt = DoubleCaster.attempt( value );
			if ( secondsAttempt.wasSuccessful() ) {
				double seconds = secondsAttempt.get();
				// NaN and Infinity are treated as an unreadable header
				return Double.isNaN( seconds ) || Double.isInfinite( seconds ) || seconds < 0 ? null : seconds;
			}
			// not a number, try an HTTP date
			try {
				java.time.ZonedDateTime	date	= java.time.ZonedDateTime.parse( value, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME );
				double					seconds	= Duration.between( Instant.now(), date.toInstant() ).toMillis() / 1000.0;
				return Math.max( 0, seconds );
			} catch ( java.time.format.DateTimeParseException e ) {
				return null;
			}
		}

		/**
		 * Wait before the next attempt. The thread's interrupt flag is kept if it is interrupted while waiting.
		 *
		 * @param seconds The seconds to wait, nothing happens for zero or less
		 *
		 * @throws BoxRuntimeException If the thread is interrupted while waiting
		 */
		private void sleepSeconds( double seconds ) {
			if ( seconds <= 0 ) {
				return;
			}
			try {
				Thread.sleep( ( long ) ( seconds * 1000 ) );
			} catch ( InterruptedException e ) {
				Thread.currentThread().interrupt();
				throw new BoxRuntimeException( "Thread interrupted while waiting to retry the HTTP request", e );
			}
		}

		/**
		 * Clear everything the last attempt left behind so the next one starts clean.
		 */
		private void resetAttemptState() {
			// A fresh struct, so results already handed to onRetry callbacks are not overwritten
			this.httpResult			= new Struct( false );
			this.error				= false;
			this.errorMessage		= null;
			this.requestException	= null;
			this.receivedBytes		= 0;
			this.streamTruncated	= false;
			this.idleWatchdog		= null;
		}

		/**
		 * Fire the onError or onComplete callback, or hold it back while retries are possible so only
		 * the final attempt reports.
		 */
		private void fireFinalCallback( ortus.boxlang.runtime.types.Function callback, Object[] arguments ) {
			if ( this.deferFinalCallbacks ) {
				this.deferredCallbacks.add( () -> this.context.invokeFunction( callback, arguments ) );
			} else {
				this.context.invokeFunction( callback, arguments );
			}
		}

		/**
		 * Send the request asynchronously.
		 *
		 * @return A BoxFuture representing the asynchronous operation
		 */
		public BoxFuture<Object> sendAsync() {
			return BoxFuture.run(
			    () -> send(),
			    getHttpService().getHttpExecutor().executor() );
		}

		/**
		 * Send the request and get the result, throwing any exceptions encountered.
		 * If a transformer is set, it will be applied to the result.
		 *
		 * @return The result struct or a transformed result (if transformer is set)
		 */
		public Object send() {
			// Invoke the request, retrying transient failures when configured
			invokeWithRetry();

			// IF THROW ON ERROR IS ENABLED, THROW FOR HTTP ERRORS
			// Check the status code, if it's >= 400 and throwOnError is true, rethrow
			// This only looks at the final result, after any retries
			int statusCode = IntegerCaster.cast( this.httpResult.get( Key.statusCode ) );
			if ( this.throwOnError && statusCode >= 400 ) {
				throw new BoxRuntimeException(
				    "HTTP request failed with status code [" + statusCode + "]",
				    this.httpResult.getAsString( Key.fileContent ),
				    this.httpResult.getAsStruct( Key.request ),
				    this.requestException );
			}

			// Apply transformer if set
			if ( this.transformer != null ) {
				return this.transformer.apply( this.httpResult );
			}

			// Return the result struct
			return this.httpResult;
		}

		/**
		 * Ensure all expected response keys exist, regardless of success or failure mode.
		 */
		private void ensureDefaultResponseKeys() {
			if ( !this.httpResult.containsKey( Key.responseHeader ) ) {
				this.httpResult.put( Key.responseHeader, new Struct( false ) );
			}
			if ( !this.httpResult.containsKey( Key.header ) ) {
				this.httpResult.put( Key.header, "" );
			}

			if ( !this.httpResult.containsKey( Key.statusCode ) ) {
				this.httpResult.put( Key.statusCode, STATUS_INTERNAL_ERROR );
			}
			if ( !this.httpResult.containsKey( Key.status_code ) ) {
				this.httpResult.put( Key.status_code, this.httpResult.get( Key.statusCode ) );
			}
			if ( !this.httpResult.containsKey( Key.statusText ) ) {
				this.httpResult.put( Key.statusText, "Internal Server Error" );
			}
			if ( !this.httpResult.containsKey( Key.status_text ) ) {
				this.httpResult.put( Key.status_text, this.httpResult.get( Key.statusText ) );
			}

			if ( !this.httpResult.containsKey( Key.fileContent ) ) {
				this.httpResult.put( Key.fileContent, "" );
			}
			if ( !this.httpResult.containsKey( Key.errorDetail ) ) {
				this.httpResult.put( Key.errorDetail, "" );
			}

			if ( !this.httpResult.containsKey( Key.HTTP_Version ) ) {
				this.httpResult.put( Key.HTTP_Version, "" );
			}
			if ( !this.httpResult.containsKey( Key.mimetype ) ) {
				this.httpResult.put( Key.mimetype, "" );
			}
			if ( !this.httpResult.containsKey( Key.charset ) ) {
				this.httpResult.put( Key.charset, this.charset != null ? this.charset : DEFAULT_CHARSET );
			}
			if ( !this.httpResult.containsKey( Key.text ) ) {
				this.httpResult.put( Key.text, true );
			}
			if ( !this.httpResult.containsKey( Key.cookies ) ) {
				this.httpResult.put( Key.cookies, new Query() );
			}

			if ( !this.httpResult.containsKey( Key.request ) ) {
				this.httpResult.put( Key.request, new Struct( false ) );
			}
			if ( !this.httpResult.containsKey( Key.stream ) ) {
				this.httpResult.put( Key.stream, false );
			}
			if ( !this.httpResult.containsKey( Key.sse ) ) {
				this.httpResult.put( Key.sse, false );
			}
			if ( !this.httpResult.containsKey( Key.executionTime ) ) {
				this.httpResult.put( Key.executionTime, 0L );
			}
		}

		/**
		 * This can be used as a terminal operation to process the failure case
		 * of the HTTP request.
		 *
		 * The callback function will be called if the request failed.
		 * Example:
		 *
		 * <pre>
		 * httpRequestBuilder
		 *     .ifFailed( ( exception, httpResult ) -> {
		 * 		// Handle failure
		 * 	} );
		 * </pre>
		 *
		 * @param callback The function to call on failure
		 *
		 * @return The HttpRequestBuilder for chaining
		 */
		public BoxHttpRequest ifFailed( BiConsumer<Throwable, IStruct> callback ) {
			if ( this.error ) {
				callback.accept( this.requestException, this.httpResult );
			}
			return this;
		}

		/**
		 * This can be used as a terminal operation to process the success case
		 * of the HTTP request.
		 * The callback function will be called if the request was successful.
		 * Example:
		 *
		 * <pre>
		 * httpRequestBuilder
		 *     .ifSuccessful( ( httpResult ) -> {
		 * 		// Handle success
		 * 	} );
		 * </pre>
		 *
		 * @param callback The function to call on success
		 *
		 * @return The HttpRequestBuilder for chaining
		 */
		public BoxHttpRequest ifSuccessful( Consumer<IStruct> callback ) {
			if ( !this.error ) {
				callback.accept( this.httpResult );
			}
			return this;
		}

		/**
		 * --------------------------------------------------------------------------
		 * Internal Executors and Processors
		 * --------------------------------------------------------------------------
		 */

		/**
		 * Execute a buffered HTTP request and process the response.
		 * This is called from the main invoke() method which takes care of error
		 * handling.
		 *
		 * @throws IOException          If an I/O error occurs
		 * @throws ExecutionException   If the HTTP request fails
		 * @throws InterruptedException If the request is interrupted
		 * @throws BoxRuntimeException  If response handling fails
		 */
		private void invokeBuffered() throws IOException, ExecutionException, InterruptedException {
			/**
			 * ------------------------------------------------------------------------------
			 * ON REQUEST START EVENT
			 * ------------------------------------------------------------------------------
			 */
			if ( this.onRequestStartCallback != null ) {
				context.invokeFunction(
				    this.onRequestStartCallback,
				    Struct.ofNonConcurrent(
				        Key.result, this.httpResult,
				        Key.httpClient, BoxHttpClient.this,
				        Key.httpRequest, this.targetHttpRequest ) );
			}

			/**
			 * ------------------------------------------------------------------------------
			 * Make the HTTP Request (Buffered)
			 * ------------------------------------------------------------------------------
			 */

			HttpResponse<byte[]> response;

			// Handle NTLM authentication if specified
			if ( !"NTLM".equalsIgnoreCase( this.authType ) ) {
				response = BoxHttpClient.this.httpClient.sendAsync( this.targetHttpRequest, HttpResponse.BodyHandlers.ofByteArray() ).get();
			} else {
				// Type 1 message
				HttpRequest			type1			= HttpRequest.newBuilder( this.targetHttpRequest, ( name, value ) -> true )
				    .method( this.method, HttpRequest.BodyPublishers.noBody() )
				    .setHeader( "Authorization", "NTLM " + NTLMHelper.createType1( this.domain, this.workstation ) )
				    .build();
				HttpResponse<Void>	type1Response	= httpClient
				    .sendAsync( type1, HttpResponse.BodyHandlers.discarding() )
				    .get();

				// Extract the NTLM challenge from the response headers
				String				challenge		= null;
				for ( String header : type1Response.headers().allValues( "WWW-Authenticate" ) ) {
					if ( header.startsWith( "NTLM " ) ) {
						challenge = header.substring( 5 );
						break;
					}
				}
				if ( challenge == null ) {
					throw new BoxRuntimeException( "NTLM login failed: No challenge received from server." );
				}

				// Parse the existing challenge (the complete encoded Type 2 message)
				byte[]		type2			= NTLMHelper.parseType2( challenge );

				// Type 3 message
				String		type3			= NTLMHelper.createType3( this.username, this.password, this.domain, this.workstation, type2 );

				HttpRequest	type3Request	= HttpRequest.newBuilder( this.targetHttpRequest, ( name, value ) -> true )
				    .setHeader( "Authorization", "NTLM " + type3 )
				    .build();
				response = httpClient
				    .sendAsync( type3Request, HttpResponse.BodyHandlers.ofByteArray() )
				    .get();
			}

			/**
			 * ------------------------------------------------------------------------------
			 * ON HTTP RAW RESPONSE EVENT
			 * ------------------------------------------------------------------------------
			 */
			// Useful for debugging and pre-processing and timing, since the other events
			// are after the response is processed
			interceptorService.announce(
			    BoxEvent.ON_HTTP_RAW_RESPONSE,
			    ( java.util.function.Supplier<IStruct> ) () -> Struct.ofNonConcurrent(
			        Key.result, this.httpResult,
			        Key.response, response,
			        Key.httpClient, BoxHttpClient.this,
			        Key.httpRequest, this.targetHttpRequest ) );

			/**
			 * ------------------------------------------------------------------------------
			 * PROCESS BUFFERED RESPONSE
			 * ------------------------------------------------------------------------------
			 * This makes sure the response is processed for BoxLang consumption
			 */
			processBufferedResponse( response );

			/**
			 * ------------------------------------------------------------------------------
			 * ON HTTP RESPONSE EVENT
			 * ------------------------------------------------------------------------------
			 */
			interceptorService.announce(
			    BoxEvent.ON_HTTP_RESPONSE,
			    ( java.util.function.Supplier<IStruct> ) () -> Struct.ofNonConcurrent(
			        Key.result, this.httpResult,
			        Key.response, response,
			        Key.httpClient, BoxHttpClient.this,
			        Key.chunkCount, 0 ) );

			/**
			 * ------------------------------------------------------------------------------
			 * ON COMPLETE CALLBACK
			 * ------------------------------------------------------------------------------
			 */
			if ( this.onCompleteCallback != null ) {
				fireFinalCallback( this.onCompleteCallback,
				    new Object[] {
				        this.httpResult, // result
				        response, // response
				        BoxHttpClient.this, // httpClient
				        0 // chunkCount is 0 for buffered responses
				    } );
			}
		}

		/**
		 * Process a buffered HTTP response (non-streaming).
		 * This method handles decoding, charset conversion, binary validation,
		 * and output file saving.
		 *
		 * @param response The HTTP response with byte[] body
		 *
		 * @return The processed response body
		 *
		 * @throws IOException         If an I/O error occurs
		 * @throws BoxRuntimeException If the response is binary but getAsBinary is set
		 *                             to 'never'.
		 *                             Unable to determine filename from response for
		 *                             output.
		 */
		private Object processBufferedResponse( HttpResponse<byte[]> response ) throws IOException {
			// Get the response Headers and convert them to a native BoxLang struct
			HttpHeaders	httpHeaders			= Optional
			    .ofNullable( response.headers() )
			    .orElse( HttpHeaders.of( Map.of(), ( a, b ) -> true ) );
			IStruct		headers				= HttpResponseHelper.transformToResponseHeaderStruct( httpHeaders.map() );

			// Prepare HTTP response metadata as a string
			String		httpVersionString	= HttpResponseHelper.getHttpVersionString( response.version() );

			// Populate standard response metadata
			HttpResponseHelper.populateResponseMetadata( this.httpResult, headers, httpVersionString,
			    response.statusCode() );

			// Determine binary response handling
			byte[] responseBytes = response.body();
			this.receivedBytes = responseBytes == null ? 0 : responseBytes.length;
			Object	responseBody	= null;
			String	responseCharset	= this.charset;

			// Process body if not null
			if ( responseBytes != null && responseBytes.length > 0 ) {
				String	contentType		= HttpResponseHelper.extractFirstHeaderByName( headers, Key.contentType );
				String	contentEncoding	= HttpResponseHelper.extractFirstHeaderByName( headers, Key.contentEncoding );

				// Decode content encoding if present (gzip, deflate)
				if ( contentEncoding != null ) {
					// Split the Content-Encoding header into individual encodings
					String[] encodings = contentEncoding.split( "," );
					for ( String encoding : encodings ) {
						encoding = encoding.trim().toLowerCase();
						if ( encoding.equals( "gzip" ) ) {
							responseBytes = ZipUtil.extractGZipContent( responseBytes );
						} else if ( encoding.equals( "deflate" ) ) {
							responseBytes = ZipUtil.inflateDeflatedContent( responseBytes );
						}
					}
				}

				// Determine if response should be treated as binary
				Boolean isBinaryContentType = FileSystemUtil.isBinaryMimeType( contentType );
				if ( ( this.isBinaryRequest || isBinaryContentType ) && !this.isBinaryNever ) {
					responseBody = responseBytes;
				} else if ( this.isBinaryNever && isBinaryContentType ) {
					throw new BoxRuntimeException(
					    "The response is a binary type, but the getAsBinary attribute was set to 'never'" );
				} else {
					// Extract charset from Content-Type or use default
					responseCharset = HttpResponseHelper.extractCharset( contentType );
					if ( responseCharset == null ) {
						responseCharset = this.charset;
					}
					// Validate charset before using
					try {
						responseBody = new String( responseBytes, Charset.forName( responseCharset ) );
					} catch ( Exception e ) {
						logger.warn( "Invalid charset '{}', falling back to default: {}", responseCharset, DEFAULT_CHARSET );
						responseBody	= new String( responseBytes, Charset.forName( DEFAULT_CHARSET ) );
						responseCharset	= DEFAULT_CHARSET;
					}
				}
			}

			// Handle output file saving if specified (always execute, even if body is
			// null/empty)
			if ( this.outputDirectory != null ) {
				String	filename		= HttpResponseHelper.resolveOutputFilename( headers, this.outputFile,
				    this.targetHttpRequest.uri() );
				String	destinationPath	= Path.of( this.outputDirectory, filename ).toAbsolutePath().toString();

				// Write the file based on response body type (or empty file if no body)
				if ( responseBody instanceof String responseString ) {
					FileSystemUtil.write( destinationPath, responseString, responseCharset, true );
				} else if ( responseBody instanceof byte[] bodyBytes ) {
					FileSystemUtil.write( destinationPath, bodyBytes, true );
				} else {
					// No body or null body - create empty file
					FileSystemUtil.write( destinationPath, "", this.charset, true );
				}
			}

			// Fill out the httpResult struct (always populated regardless of body presence)
			this.httpResult.put(
			    Key.fileContent,
			    response.statusCode() == STATUS_REQUEST_TIMEOUT ? "Request Timeout"
			        : ( responseBody != null ? responseBody : "" ) );
			this.httpResult.put( Key.errorDetail, response.statusCode() == STATUS_REQUEST_TIMEOUT ? "" : "" );
			this.httpResult.put( Key.executionTime,
			    Duration.between( this.startTime.toInstant(), Instant.now() ).toMillis() );

			// Process Content-Type header (mimetype, charset, text determination)
			String contentType = HttpResponseHelper.extractFirstHeaderByName( headers, Key.contentType );
			HttpResponseHelper.processContentType( this.httpResult, headers, contentType, this.charset );

			return responseBody;
		}

		/**
		 * Process a streaming HTTP response with chunked callbacks.
		 * Detects SSE mode and delegates to appropriate handler.
		 * <p>
		 * This method handles the response in a streaming fashion, invoking the onChunk
		 * callback
		 * for each chunk of data as it arrives. It reuses the same header processing
		 * and response
		 * metadata logic as the buffered response handler.
		 *
		 * @throws IOException          If an I/O error occurs
		 * @throws ExecutionException   If the HTTP request fails
		 * @throws InterruptedException If the request is interrupted
		 * @throws BoxRuntimeException  If response handling fails
		 */
		private void invokeStreaming() throws IOException, ExecutionException, InterruptedException {

			/**
			 * ------------------------------------------------------------------------------
			 * ON REQUEST START EVENT
			 * ------------------------------------------------------------------------------
			 */
			if ( this.onRequestStartCallback != null ) {
				context.invokeFunction(
				    this.onRequestStartCallback,
				    Struct.ofNonConcurrent(
				        Key.result, this.httpResult,
				        Key.httpClient, BoxHttpClient.this,
				        Key.httpRequest, this.targetHttpRequest ) );
			}

			/**
			 * ------------------------------------------------------------------------------
			 * Make the HTTP Request (Streaming)
			 * ------------------------------------------------------------------------------
			 * Send request with streaming body handler (using InputStream for better
			 * control)
			 * Because it could be SSE or regular streaming, we need to handle both cases
			 */
			HttpResponse<InputStream>	response		= httpClient
			    .sendAsync(
			        this.targetHttpRequest,
			        HttpResponse.BodyHandlers.ofInputStream() )
			    .get();
			CountingInputStream			responseBody	= new CountingInputStream( response.body() );
			try ( responseBody ) {

				/**
				 * ------------------------------------------------------------------------------
				 * PROCESS RESPONSE HEADERS AND METADATA
				 * ------------------------------------------------------------------------------
				 */

				// Process response headers and metadata
				HttpHeaders	httpHeaders			= Optional
				    .ofNullable( response.headers() )
				    .orElse( HttpHeaders.of( Map.of(), ( a, b ) -> true ) );
				IStruct		headers				= HttpResponseHelper.transformToResponseHeaderStruct( httpHeaders.map() );

				// Prepare HTTP response metadata
				String		httpVersionString	= HttpResponseHelper.getHttpVersionString( response.version() );

				// Populate standard response metadata
				HttpResponseHelper.populateResponseMetadata( this.httpResult, headers, httpVersionString,
				    response.statusCode() );

				// Process Content-Type header and extract charset for streaming
				String	contentType		= HttpResponseHelper.extractFirstHeaderByName( headers, Key.contentType );
				String	charset			= HttpResponseHelper.processContentType( this.httpResult, headers, contentType, this.charset );
				String	contentEncoding	= HttpResponseHelper.extractFirstHeaderByName( headers, Key.contentEncoding );

				// Binary mode wins over everything else. Otherwise determine if SSE mode (auto-detect or forced)
				boolean	isBinary		= this.onBinaryChunkCallback != null;
				boolean	isSSE			= !isBinary && ( this.forceSSE || ( contentType != null && contentType.contains( "text/event-stream" ) ) );

				// Execution Markers
				this.httpResult.put( Key.stream, true );
				this.httpResult.put( Key.sse, isSSE );

				// Binary and SSE streams get an idle watchdog: the timeout is the longest wait between received bytes
				if ( ( isBinary || isSSE ) && this.timeout > 0 ) {
					this.idleWatchdog = new IdleWatchdog( response.body(), this.timeout );
				}

				/**
				 * ------------------------------------------------------------------------------
				 * ON HTTP RAW RESPONSE EVENT
				 * ------------------------------------------------------------------------------
				 */
				interceptorService.announce(
				    BoxEvent.ON_HTTP_RAW_RESPONSE,
				    ( java.util.function.Supplier<IStruct> ) () -> Struct.ofNonConcurrent(
				        Key.result, this.httpResult,
				        Key.response, response,
				        Key.httpClient, BoxHttpClient.this,
				        Key.httpRequest, this.targetHttpRequest ) );

				/**
				 * ------------------------------------------------------------------------------
				 * PROCESS STREAMING RESPONSE BY MODE
				 * ------------------------------------------------------------------------------
				 */
				int statusCode = response.statusCode();
				if ( ( isBinary || isSSE ) && ( statusCode < 200 || statusCode > 299 ) ) {
					// Never hand an error body to a binary or event callback
					processStreamingHttpError( responseBody, charset, contentEncoding, statusCode );
				} else if ( isBinary ) {
					processBinaryStream( response, responseBody, headers, contentEncoding );
				} else if ( isSSE ) {
					processSSEStream( response, responseBody, headers, charset, contentEncoding );
				} else {
					processRegularStream( response, responseBody, headers, charset, contentEncoding );
				}
			} finally {
				this.receivedBytes = responseBody.getCount();
				if ( this.idleWatchdog != null ) {
					this.idleWatchdog.close();
				}
			}
		}

		/**
		 * Process an SSE (Server-Sent Events) stream
		 *
		 * @param response        The HTTP response with InputStream body
		 * @param responseBody    The protected response body stream
		 * @param headers         The response headers struct
		 * @param charset         The charset to use for reading
		 * @param contentEncoding The content encoding (ignored for SSE, always text)
		 *
		 * @throws IOException If an I/O error occurs
		 */
		private void processSSEStream(
		    HttpResponse<InputStream> response,
		    CountingInputStream responseBody,
		    IStruct headers,
		    String charset,
		    String contentEncoding ) throws IOException {

			// Logging essential for SSE processing
			BoxLangLogger streamLogger = getLogger();
			streamLogger.trace( "Starting SSE stream processing. Charset: {}", charset );

			// Prepare for SSE processing
			SSEParser		parser			= new SSEParser();
			StringBuilder	accumulatedData	= new StringBuilder();
			AtomicLong		eventCount		= new AtomicLong( 0 );
			AtomicBoolean	streamingError	= new AtomicBoolean( false );
			boolean			stopped			= false;

			// Read SSE stream as text, honoring any Content-Encoding
			// Try with Resources to ensure streams are closed properly
			try (
			    java.io.InputStream decodedInputStream = HttpResponseHelper.decodeInputStream( responseBody,
			        contentEncoding );
			    java.io.InputStreamReader reader = new java.io.InputStreamReader( decodedInputStream,
			        Charset.forName( charset ) );
			    java.io.BufferedReader bufferedReader = new java.io.BufferedReader( reader ) ) {

				String line;

				while ( ( line = bufferedReader.readLine() ) != null ) {

					// Check for streaming error to stop processing
					if ( streamingError.get() ) {
						break;
					}

					try {
						Attempt<SSEParserResult> result = parser.parseLine( line );
						if ( result.wasSuccessful() ) {
							SSEParserResult parserResult = result.get();

							// Handle SSE Event
							if ( parserResult instanceof SSEEvent sseEvent ) {
								// Update lastEventId if present
								eventCount.incrementAndGet();
								if ( sseEvent.id() != null && !sseEvent.id().isEmpty() ) {
									this.lastEventId = sseEvent.id();
								}

								// Retain a bounded prefix while callbacks continue receiving all events.
								this.streamTruncated	|= appendTruncated(
								    accumulatedData,
								    sseEvent.data() + System.lineSeparator(),
								    this.streamContentLimit
								);

								// Log the SSE event details
								// streamLogger.trace( "SSE Event #{}: type={}, id={}",
								// eventCount.get(),
								// sseEvent.event() != null ? sseEvent.event() : "message",
								// sseEvent.id() != null ? sseEvent.id() : "none" );

								// Invoke onChunk callback with SSE event
								this.chunkDelivered		= true;
								Object callbackResult = context.invokeFunction(
								    onChunkCallback,
								    new Object[] {
								        sseEvent.toStruct(), // event struct
								        this.lastEventId, // lastEventId
								        this.httpResult, // httpResult
								        BoxHttpClient.this, // httpClient
								        response // rawResponse
								    } );

								// An explicit false stops the stream; closing the resources below cancels the connection
								if ( isStopSignal( callbackResult ) ) {
									stopped = true;
									break;
								}
							}
							// Handle SSE Retry Directive
							else if ( parserResult instanceof SSERetryDirective retryDirective ) {
								streamLogger.debug( "SSE retry directive: {}ms", retryDirective.retryDelayMs() );
								// TODO: Handle retry logic if needed
							}
						}

					} catch ( Exception e ) {
						streamingError.set( true );
						streamLogger.error( "Error processing SSE event", e );

						this.error				= true;
						this.requestException	= e;
						this.errorMessage		= e.getMessage();
						this.httpResult.put( Key.errorDetail, "SSE parsing error: " + e.getMessage() );

						// Call onError callback
						if ( onErrorCallback != null ) {
							try {
								fireFinalCallback( this.onErrorCallback, new Object[] { e, this.httpResult } );
							} catch ( Exception callbackError ) {
								streamLogger.error( "Error in onError callback during SSE", callbackError );
							}
						}
						break;
					}
				}
			} catch ( IOException e ) {
				// The idle watchdog closes the stream to unblock the read, any other failure is not ours to handle
				if ( this.idleWatchdog == null || !this.idleWatchdog.timedOut() ) {
					throw e;
				}
			}

			// A stalled stream is reported as a timeout and skips the completion events
			if ( this.idleWatchdog != null && this.idleWatchdog.timedOut() ) {
				reportIdleTimeout();
				return;
			}

			// Finalize httpResult
			String finalContent = accumulatedData.toString();
			this.httpResult.put( Key.fileContent, finalContent );
			this.httpResult.put( "streamContentTruncated", this.streamTruncated );
			this.httpResult.put( "streamCompleted", !stopped );
			this.httpResult.put( Key.errorDetail, "" );
			this.httpResult.put( Key.executionTime, Duration.between( startTime.toInstant(), Instant.now() ).toMillis() );
			this.httpResult.put( Key.totalEvents, eventCount.get() );

			/**
			 * ------------------------------------------------------------------------------
			 * ON HTTP RESPONSE EVENT
			 * ------------------------------------------------------------------------------
			 */
			interceptorService.announce(
			    BoxEvent.ON_HTTP_RESPONSE,
			    ( java.util.function.Supplier<IStruct> ) () -> Struct.ofNonConcurrent(
			        Key.requestID, requestID,
			        Key.response, response,
			        Key.result, httpResult,
			        Key.stream, true,
			        Key.sse, true,
			        Key.eventCount, eventCount ) );

			/**
			 * ------------------------------------------------------------------------------
			 * ON COMPLETE CALLBACK
			 * ------------------------------------------------------------------------------
			 */
			if ( onCompleteCallback != null ) {
				fireFinalCallback( this.onCompleteCallback,
				    new Object[] {
				        this.httpResult, // result
				        response, // response
				        BoxHttpClient.this, // httpClient
				        eventCount.get() // eventCount for SSE
				    } );
			}
		}

		/**
		 * Process a regular (non-SSE) streaming response
		 *
		 * @param response        The HTTP response with InputStream body
		 * @param responseBody    The protected response body stream
		 * @param headers         The response headers struct
		 * @param charset         The charset to use for reading
		 * @param contentEncoding The content encoding (gzip, deflate, etc.)
		 *
		 * @throws IOException If an I/O error occurs
		 */
		private void processRegularStream(
		    HttpResponse<InputStream> response,
		    CountingInputStream responseBody,
		    IStruct headers,
		    String charset,
		    String contentEncoding ) throws IOException {

			// This logging tracers are useful for debugging streaming issues
			BoxLangLogger streamLogger = getLogger();
			streamLogger.trace( "Starting regular stream processing. Charset: {}, Content-Encoding: {}", charset,
			    contentEncoding );
			// Prepare for streaming processing
			StringBuilder	accumulatedContent	= new StringBuilder();
			AtomicLong		chunkCount			= new AtomicLong( 0 );
			AtomicBoolean	streamingError		= new AtomicBoolean( false );
			AtomicLong		totalContentLength	= new AtomicLong( 0 );

			// Read the response body line by line with proper charset and decoding
			// Try with Resources to ensure streams are closed properly
			try (
			    java.io.InputStream decodedInputStream = HttpResponseHelper.decodeInputStream( responseBody,
			        contentEncoding );
			    java.io.InputStreamReader reader = new java.io.InputStreamReader( decodedInputStream,
			        Charset.forName( charset ) );
			    java.io.BufferedReader bufferedReader = new java.io.BufferedReader( reader ) ) {

				String line;

				while ( ( line = bufferedReader.readLine() ) != null ) {

					// Check for streaming error to stop processing
					if ( streamingError.get() ) {
						break;
					}

					try {
						long	currentChunk	= chunkCount.incrementAndGet();
						long	totalLength		= totalContentLength.addAndGet( line.length() + System.lineSeparator().length() );
						// streamLogger.trace( "Processing chunk #{}", currentChunk );

						// Retain a bounded prefix while callbacks continue receiving all chunks.
						this.streamTruncated	|= appendTruncated(
						    accumulatedContent,
						    line + System.lineSeparator(),
						    this.streamContentLimit
						);

						// Invoke onChunk callback with regular chunk data
						this.chunkDelivered		= true;
						context.invokeFunction(
						    onChunkCallback,
						    new Object[] {
						        currentChunk, // chunkNumber
						        line, // content
						        totalLength, // totalBytes (cumulative decoded characters for compatibility)
						        this.httpResult, // httpResult
						        BoxHttpClient.this, // httpClient
						        response // rawResponse
						    } );

					} catch ( Exception e ) {
						streamingError.set( true );
						streamLogger.error( "Error in onChunk callback", e );

						this.error				= true;
						this.requestException	= e;
						this.errorMessage		= e.getMessage();
						this.httpResult.put( Key.errorDetail, "Streaming callback error: " + e.getMessage() );

						if ( onErrorCallback != null ) {
							try {
								fireFinalCallback( this.onErrorCallback, new Object[] { e, this.httpResult } );
							} catch ( Exception callbackError ) {
								streamLogger.error( "Error in onError callback", callbackError );
							}
						}
						break;
					}
				}
			}

			String finalContent = accumulatedContent.toString();
			this.httpResult.put( Key.fileContent, finalContent );
			this.httpResult.put( "streamContentTruncated", this.streamTruncated );
			this.httpResult.put( Key.errorDetail, "" );
			this.httpResult.put( Key.executionTime, Duration.between( startTime.toInstant(), Instant.now() ).toMillis() );

			// Handle output file saving
			if ( this.outputDirectory != null ) {
				String	filename		= HttpResponseHelper.resolveOutputFilename( headers, this.outputFile,
				    this.targetHttpRequest.uri() );
				String	destinationPath	= Path.of( this.outputDirectory, filename ).toAbsolutePath().toString();
				FileSystemUtil.write( destinationPath, finalContent, charset, true );
			}

			/**
			 * ------------------------------------------------------------------------------
			 * ON HTTP RESPONSE EVENT
			 * ------------------------------------------------------------------------------
			 */
			interceptorService.announce(
			    BoxEvent.ON_HTTP_RESPONSE,
			    ( java.util.function.Supplier<IStruct> ) () -> Struct.ofNonConcurrent(
			        Key.result, httpResult,
			        Key.response, response,
			        Key.httpClient, BoxHttpClient.this,
			        Key.chunkCount, chunkCount.get() ) );

			/**
			 * ------------------------------------------------------------------------------
			 * ON COMPLETE CALLBACK
			 * ------------------------------------------------------------------------------
			 */
			if ( onCompleteCallback != null ) {
				fireFinalCallback( this.onCompleteCallback,
				    new Object[] {
				        this.httpResult, // result
				        response, // response
				        BoxHttpClient.this, // httpClient
				        chunkCount.get()
				    } );
			}
		}

		/**
		 * Process a raw binary streaming response. Each read from the network is handed to the
		 * onBinaryChunk callback as a byte array, with no text decoding or line splitting.
		 * An explicit boolean false returned by the callback stops the stream and closes the connection.
		 *
		 * @param response        The HTTP response with InputStream body
		 * @param responseBody    The protected response body stream
		 * @param headers         The response headers struct, passed to the first chunk only
		 * @param contentEncoding The content encoding (gzip, deflate, etc.)
		 *
		 * @throws IOException If an I/O error occurs
		 */
		private void processBinaryStream(
		    HttpResponse<InputStream> response,
		    CountingInputStream responseBody,
		    IStruct headers,
		    String contentEncoding ) throws IOException {

			BoxLangLogger streamLogger = getLogger();
			streamLogger.trace( "Starting binary stream processing. Content-Encoding: {}", contentEncoding );

			byte[]	buffer			= new byte[ BINARY_CHUNK_SIZE ];
			long	chunkCount		= 0;
			long	totalBytes		= 0;
			boolean	stopped			= false;
			boolean	callbackFailed	= false;

			try ( java.io.InputStream decodedInputStream = HttpResponseHelper.decodeInputStream( responseBody, contentEncoding ) ) {
				int read;
				// read() returns as soon as any bytes are available, which gives progressive delivery
				while ( ( read = decodedInputStream.read( buffer ) ) != -1 ) {
					if ( read == 0 ) {
						continue;
					}
					chunkCount++;
					totalBytes += read;

					try {
						IStruct info = Struct.ofNonConcurrent(
						    Key.chunkNumber, chunkCount,
						    Key.totalBytes, totalBytes,
						    Key.result, this.httpResult,
						    Key.httpClient, BoxHttpClient.this );
						if ( chunkCount == 1 ) {
							info.put( Key.headers, headers );
						}

						this.chunkDelivered = true;
						Object callbackResult = context.invokeFunction(
						    this.onBinaryChunkCallback,
						    new Object[] { java.util.Arrays.copyOf( buffer, read ), info } );

						if ( isStopSignal( callbackResult ) ) {
							stopped = true;
							break;
						}
					} catch ( Exception e ) {
						callbackFailed = true;
						streamLogger.error( "Error in onBinaryChunk callback", e );

						this.error				= true;
						this.requestException	= e;
						this.errorMessage		= e.getMessage();
						this.httpResult.put( Key.errorDetail, "Streaming callback error: " + e.getMessage() );

						if ( this.onErrorCallback != null ) {
							try {
								fireFinalCallback( this.onErrorCallback, new Object[] { e, this.httpResult } );
							} catch ( Exception callbackError ) {
								streamLogger.error( "Error in onError callback", callbackError );
							}
						}
						break;
					}
				}
			} catch ( IOException e ) {
				// The idle watchdog closes the stream to unblock the read, any other failure is not ours to handle
				if ( this.idleWatchdog == null || !this.idleWatchdog.timedOut() ) {
					throw e;
				}
			}

			// A stalled stream is reported as a timeout and skips the completion events
			if ( this.idleWatchdog != null && this.idleWatchdog.timedOut() ) {
				reportIdleTimeout();
				return;
			}

			// Binary content is never accumulated, only counted
			this.httpResult.put( Key.fileContent, "" );
			this.httpResult.put( Key.chunkCount, chunkCount );
			this.httpResult.put( Key.totalBytes, totalBytes );
			this.httpResult.put( "streamCompleted", !stopped && !callbackFailed );
			if ( !callbackFailed ) {
				this.httpResult.put( Key.errorDetail, "" );
			}
			this.httpResult.put( Key.executionTime, Duration.between( startTime.toInstant(), Instant.now() ).toMillis() );

			final long finalChunkCount = chunkCount;
			interceptorService.announce(
			    BoxEvent.ON_HTTP_RESPONSE,
			    ( java.util.function.Supplier<IStruct> ) () -> Struct.ofNonConcurrent(
			        Key.result, httpResult,
			        Key.response, response,
			        Key.httpClient, BoxHttpClient.this,
			        Key.chunkCount, finalChunkCount ) );

			if ( this.onCompleteCallback != null ) {
				fireFinalCallback( this.onCompleteCallback,
				    new Object[] {
				        this.httpResult, // result
				        response, // response
				        BoxHttpClient.this, // httpClient
				        chunkCount
				    } );
			}
		}

		/**
		 * Handle a non 2xx response on a binary or SSE stream. The body is read (bounded by the stream content
		 * limit and the idle watchdog) and reported as <code>HTTP &lt;status&gt;: &lt;body&gt;</code> through the
		 * result struct and the onError callback. The chunk callbacks are never invoked.
		 *
		 * @param responseBody    The protected response body stream
		 * @param charset         The charset used to decode the error body
		 * @param contentEncoding The content encoding (gzip, deflate, etc.)
		 * @param statusCode      The HTTP status code
		 *
		 * @throws IOException If an I/O error occurs
		 */
		private void processStreamingHttpError(
		    CountingInputStream responseBody,
		    String charset,
		    String contentEncoding,
		    int statusCode ) throws IOException {

			String body = "";
			try ( java.io.InputStream decodedInputStream = HttpResponseHelper.decodeInputStream( responseBody, contentEncoding ) ) {
				body = new String( decodedInputStream.readNBytes( this.streamContentLimit ), Charset.forName( charset ) );
			} catch ( IOException e ) {
				if ( this.idleWatchdog == null || !this.idleWatchdog.timedOut() ) {
					throw e;
				}
			}

			if ( this.idleWatchdog != null && this.idleWatchdog.timedOut() ) {
				reportIdleTimeout();
				return;
			}

			String				message		= "HTTP " + statusCode + ": " + body;
			BoxRuntimeException	exception	= new BoxRuntimeException( message );

			this.error				= true;
			this.requestException	= exception;
			this.errorMessage		= message;
			this.httpResult.put( Key.fileContent, body );
			this.httpResult.put( Key.errorDetail, message );
			this.httpResult.put( "streamCompleted", false );
			this.httpResult.put( Key.executionTime, Duration.between( startTime.toInstant(), Instant.now() ).toMillis() );

			if ( this.onErrorCallback != null ) {
				fireFinalCallback( this.onErrorCallback, new Object[] { exception, this.httpResult } );
			}
		}

		/**
		 * Report a binary or SSE stream that stalled for longer than the idle timeout as a request timeout.
		 */
		private void reportIdleTimeout() {
			BoxHttpClient.this.timeoutFailures.incrementAndGet();
			String					detail		= "The stream was idle for more than " + this.timeout + " second(s) without receiving data";
			HttpTimeoutException	exception	= new HttpTimeoutException( detail );

			this.error				= true;
			this.requestException	= exception;
			this.errorMessage		= detail;
			HttpResponseHelper.populateErrorResponse(
			    this.httpResult,
			    STATUS_REQUEST_TIMEOUT,
			    "Request Timeout",
			    "Request Timeout",
			    detail,
			    this.charset,
			    Duration.between( this.startTime.toInstant(), Instant.now() ).toMillis() );
			this.httpResult.put( "streamCompleted", false );

			if ( this.onErrorCallback != null ) {
				fireFinalCallback( this.onErrorCallback, new Object[] { exception, this.httpResult } );
			}
		}

		/**
		 * A streaming callback stops the stream only by returning an explicit boolean false.
		 * Null and any other value mean keep streaming.
		 *
		 * @param callbackResult The value returned by the callback
		 *
		 * @return True if the stream should stop
		 */
		private boolean isStopSignal( Object callbackResult ) {
			return Boolean.FALSE.equals( callbackResult );
		}

		/**
		 * Append up to the configured limit and report whether content was truncated.
		 */
		private boolean appendTruncated( StringBuilder target, String content, int maxLength ) {
			int remaining = maxLength - target.length();
			if ( remaining <= 0 ) {
				return !content.isEmpty();
			}
			if ( content.length() <= remaining ) {
				target.append( content );
				return false;
			}
			target.append( content, 0, remaining );
			return true;
		}

		/**
		 * Counts raw response bytes while preserving normal stream close behavior.
		 */
		private final class CountingInputStream extends FilterInputStream {

			private long count;

			private CountingInputStream( InputStream inputStream ) {
				super( inputStream );
			}

			@Override
			public int read() throws IOException {
				int value = super.read();
				if ( value >= 0 ) {
					this.count++;
					touchWatchdog();
				}
				return value;
			}

			@Override
			public int read( byte[] buffer, int offset, int length ) throws IOException {
				int bytesRead = super.read( buffer, offset, length );
				if ( bytesRead > 0 ) {
					this.count += bytesRead;
					touchWatchdog();
				}
				return bytesRead;
			}

			/**
			 * Any received byte resets the idle timeout
			 */
			private void touchWatchdog() {
				IdleWatchdog watchdog = BoxHttpRequest.this.idleWatchdog;
				if ( watchdog != null ) {
					watchdog.touch();
				}
			}

			private long getCount() {
				return this.count;
			}
		}
	} // End of BoxHttpRequest class

	/**
	 * Idle watchdog for streaming responses. If no bytes are received for the configured number of seconds,
	 * the response stream is closed, which unblocks the pending read and releases the connection.
	 */
	private static final class IdleWatchdog implements AutoCloseable {

		private final AtomicLong			lastActivity	= new AtomicLong( System.nanoTime() );
		private final AtomicBoolean			timedOut		= new AtomicBoolean( false );
		private final ScheduledFuture<?>	task;

		private IdleWatchdog( InputStream stream, int timeoutSeconds ) {
			long timeoutNanos = TimeUnit.SECONDS.toNanos( timeoutSeconds );
			this.task = IDLE_WATCHDOG_SCHEDULER.scheduleAtFixedRate( () -> {
				if ( System.nanoTime() - this.lastActivity.get() > timeoutNanos && this.timedOut.compareAndSet( false, true ) ) {
					try {
						stream.close();
					} catch ( IOException ignored ) {
						// Closing is best effort, the pending read fails either way
					}
				}
			}, IDLE_WATCHDOG_INTERVAL_MS, IDLE_WATCHDOG_INTERVAL_MS, TimeUnit.MILLISECONDS );
		}

		private void touch() {
			this.lastActivity.set( System.nanoTime() );
		}

		private boolean timedOut() {
			return this.timedOut.get();
		}

		@Override
		public void close() {
			this.task.cancel( false );
		}
	}
}
