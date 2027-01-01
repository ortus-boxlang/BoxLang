/**
 * [BoxLang]
 *
 * Copyright [2023] [Ortus Solutions, Corp]
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND,
 * either express or implied. See the License for the specific language governing permissions and limitations under the License.
 */
package ortus.boxlang.runtime.bifs.global.net;

import java.util.Set;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.bifs.BIF;
import ortus.boxlang.runtime.bifs.BoxBIF;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.net.BoxHttpClient;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.HttpService;
import ortus.boxlang.runtime.types.Argument;
import ortus.boxlang.runtime.validation.Validator;

@BoxBIF( description = "Returns a fluent HTTP client for making HTTP requests" )
public class HTTP extends BIF {

	private static final HttpService httpService = BoxRuntime.getInstance().getHttpService();

	/**
	 * Constructor
	 */
	public HTTP() {
		super();
		declaredArguments = new Argument[] {
		    // Target URL
		    new Argument( true, Argument.STRING, Key.URL ),
		    // Connection settings
		    new Argument( false, Argument.NUMERIC, Key.connectionTimeout, BoxHttpClient.DEFAULT_CONNECTION_TIMEOUT ),
		    new Argument( false, Argument.BOOLEAN, Key.redirect, true ),
		    new Argument( false, Argument.STRING, Key.httpVersion, BoxHttpClient.HTTP_2 ),
		    // Proxy Info
		    new Argument( false, Argument.STRING, Key.proxyServer, Set.of( Validator.requires( Key.proxyPort ) ) ),
		    new Argument( false, Argument.INTEGER, Key.proxyPort, Set.of( Validator.requires( Key.proxyServer ) ) ),
		    new Argument( false, Argument.STRING, Key.proxyUser, Set.of( Validator.requires( Key.proxyPassword ) ) ),
		    new Argument( false, Argument.STRING, Key.proxyPassword, Set.of( Validator.requires( Key.proxyUser ) ) ),
		    // Connection certificates
		    new Argument( false, Argument.STRING, Key.clientCert ),
		    new Argument( false, Argument.STRING, Key.clientCertPassword ),
		};
	}

	/**
	 * Returns a fluent HTTP request builder for making HTTP requests.
	 *
	 * This BIF creates a new or retrieves an existing BoxHttpClient instance based on the provided
	 * connection parameters. The client can be used to fluently build and execute HTTP requests
	 * with support for various HTTP versions, redirects, timeouts, proxy configuration, and client certificates.
	 *
	 * Example usage:
	 *
	 * <pre>
	 * // Simple GET request, returning the result struct (statusCode, fileContent, responseHeader, etc)
	 * result = http( "https://api.example.com/data" ).send()
	 *
	 * // POST a JSON body with a header and a request timeout in seconds
	 * result = http( "https://api.example.com/data" )
	 *     .post()
	 *     .header( "Accept", "application/json" )
	 *     .jsonBody( '{"name":"BoxLang"}' )
	 *     .timeout( 30 )
	 *     .send()
	 *
	 * // Throw an exception for 4xx and 5xx responses
	 * result = http( "https://api.example.com/data" ).throwOnError( true ).send()
	 * </pre>
	 *
	 * Retrying transient failures (BL-2841):
	 *
	 * <pre>
	 * // Retry up to 3 times, waiting 1 second, on 408, 429, 502, 503 and 504 (timeouts are 408, connection failures 502)
	 * result = http( "https://api.example.com/data" ).withRetry( 3 ).send()
	 *
	 * // All options in one struct, mixed with the companion methods. The last call wins per setting.
	 * result = http( "https://api.example.com/data" )
	 *     .withRetry( { times : 5, delay : 2, backoff : "exponential", maxDelay : 30, on : [ 429, 503 ] } )
	 *     .withRetryWhen( ( httpResult ) => httpResult.fileContent contains "try again" )
	 *     .onRetry( ( attempt, httpResult, waitSeconds ) => println( "Retry #attempt# in #waitSeconds#s" ) )
	 *     .send()
	 * </pre>
	 *
	 * A <code>Retry-After</code> header sets the wait. If it is longer than <code>maxDelay</code> (default 60), retrying
	 * stops and that response is returned. <code>onError</code>, <code>onComplete</code> and <code>throwOnError</code>
	 * apply to the final result only, and the result struct has a <code>retryCount</code> key.
	 *
	 * Streaming raw binary responses (New in 1.19.0):
	 *
	 * <pre>
	 * // Receive the raw bytes of a streaming response, such as audio, as they arrive.
	 * // timeout is an idle timeout while streaming: the longest wait for headers or between received bytes.
	 * result = http( "https://api.example.com/v1/speech" )
	 *     .post()
	 *     .header( "Authorization", "Bearer #apiKey#" )
	 *     .jsonBody( '{"text":"Hello from BoxLang"}' )
	 *     .timeout( 30 )
	 *     .onBinaryChunk( ( bytes, info ) => {
	 *         // info has chunkNumber, totalBytes, result, httpClient and headers (first chunk only)
	 *         socket.send( bytes )
	 *         // An explicit false stops streaming and closes the connection
	 *         return !socket.isClosed()
	 *     } )
	 *     .onError( ( error, httpResult ) => {
	 *         // A non 2xx status is reported as "HTTP 401: body", a stalled stream as a 408 timeout
	 *         println( "Stream failed: #error.message#" )
	 *     } )
	 *     .send()
	 *
	 * println( "Received #result.totalBytes# bytes in #result.chunkCount# chunks" )
	 *
	 * // Save a stream to a file without holding it in memory
	 * out = createObject( "java", "java.io.FileOutputStream" ).init( "/downloads/audio.mp3" )
	 * try {
	 *     http( "https://example.com/audio.mp3" )
	 *         .onBinaryChunk( ( bytes, info ) => out.write( bytes ) )
	 *         .send()
	 * } finally {
	 *     out.close()
	 * }
	 *
	 * // Stop a stream early. The status is unchanged and result.streamCompleted is false
	 * result = http( "https://example.com/audio.mp3" )
	 *     .onBinaryChunk( ( bytes, info ) => info.totalBytes lt 5000 )
	 *     .send()
	 *
	 * // Stop a Server-Sent Events stream
	 * http( "https://api.example.com/events" )
	 *     .sse( true )
	 *     .onChunk( ( event ) => {
	 *         if ( event.data == "[DONE]" ) {
	 *             return false
	 *         }
	 *         println( event.data )
	 *     } )
	 *     .send()
	 * </pre>
	 *
	 * @param context   The BoxLang execution context
	 * @param arguments The arguments provided to the BIF
	 *
	 * @argument.URL The URL the request will be sent to. The returned request can be refined with fluent methods such as
	 *               get(), post(), header(), body(), jsonBody() and timeout(), and is executed with send().
	 *
	 * @argument.connectionTimeout The connection timeout in seconds (default: 15)
	 *
	 * @argument.redirect Whether to automatically follow HTTP redirects (default: true)
	 *
	 * @argument.httpVersion The HTTP version to use, either "HTTP/2" or "HTTP/1.1" (default: HTTP/2)
	 *
	 * @argument.proxyServer The proxy server address (requires proxyPort)
	 *
	 * @argument.proxyPort The proxy server port (requires proxyServer)
	 *
	 * @argument.proxyUser The proxy authentication username (requires proxyPassword)
	 *
	 * @argument.proxyPassword The proxy authentication password (requires proxyUser)
	 *
	 * @argument.clientCert The path to the client certificate file
	 *
	 * @argument.clientCertPassword The password for the client certificate
	 *
	 * @return A new HTTP request object (BoxHttpClient.BoxHttpRequest) bound to a pooled client that matches the connection
	 *         settings. Call send() to execute it.
	 */
	@Override
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		// Get a new or existing BoxHttpClient
		return httpService.getOrBuildClient(
		    arguments.getAsString( Key.httpVersion ),
		    arguments.getAsBoolean( Key.redirect ),
		    arguments.getAsInteger( Key.connectionTimeout ),
		    arguments.getAsString( Key.proxyServer ),
		    arguments.getAsInteger( Key.proxyPort ),
		    arguments.getAsString( Key.proxyUser ),
		    arguments.getAsString( Key.proxyPassword ),
		    arguments.getAsString( Key.clientCert ),
		    arguments.getAsString( Key.clientCertPassword )
		)
		    .newRequest( arguments.getAsString( Key.URL ), context );
	}

}
