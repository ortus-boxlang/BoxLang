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
package ortus.boxlang.runtime.components.net;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.sun.net.httpserver.HttpServer;

import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.scopes.IScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.scopes.VariablesScope;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * Tests for the retry feature of the http component and the http() BIF (BL-2841).
 * <p>
 * Every test talks to a scripted local server that answers each request with the next scripted response and records
 * when each request arrived and what it carried.
 */
public class HTTPRetryTest {

	static BoxRuntime	instance;
	IBoxContext			context;
	IScope				variables;
	static Key			result	= new Key( "result" );

	ScriptedServer		server;

	/**
	 * Start the BoxLang runtime once for the whole class.
	 */
	@BeforeAll
	public static void setUp() {
		instance = BoxRuntime.getInstance( true );
	}

	/**
	 * Create a fresh context, result holders and scripted server for each test.
	 */
	@BeforeEach
	public void setupEach() throws IOException {
		context		= new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		variables	= context.getScopeNearby( VariablesScope.name );
		variables.put( "waits", new Array() );
		variables.put( "attempts", new Array() );
		variables.put( "errors", new Array() );
		variables.put( "completes", new Array() );
		variables.put( "chunks", new Array() );
		server = new ScriptedServer();
	}

	/**
	 * Stop the scripted server, including its thread pool.
	 */
	@AfterEach
	public void tearDownEach() {
		server.stop();
	}

	/**
	 * Run BoxLang source, replacing {{url}} with the scripted server's base URL.
	 */
	private void run( String source ) {
		instance.executeSource( source.replace( "{{url}}", server.url() ), context, BoxSourceType.BOXSCRIPT );
	}

	/**
	 * The result struct of the last request.
	 */
	private IStruct httpResult() {
		return variables.getAsStruct( result );
	}

	/**
	 * A BoxLang array held in the variables scope.
	 */
	private Array array( String name ) {
		return variables.getAsArray( Key.of( name ) );
	}

	/**
	 * The status code of the last result.
	 */
	private int status() {
		return httpResult().getAsInteger( Key.statusCode );
	}

	/**
	 * The retryCount of the last result.
	 */
	private int retryCount() {
		return httpResult().getAsInteger( Key.of( "retryCount" ) );
	}

	/**
	 * ------------------------------------------------------------------------------
	 * Component: basic behavior
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * It does not retry unless asked to
	 */
	@DisplayName( "It does not retry unless asked to" )
	@Test
	public void testNoRetryByDefault() {
		server.script( Reply.status( 503 ), Reply.status( 200 ) );

		run( """
		     bx:http url="{{url}}" result="result";
		     """ );

		assertThat( status() ).isEqualTo( 503 );
		assertThat( server.count() ).isEqualTo( 1 );
		assertThat( retryCount() ).isEqualTo( 0 );
	}

	/**
	 * It retries a 503 and returns the first success
	 */
	@DisplayName( "It retries a 503 and returns the first success" )
	@Test
	public void testRetriesUntilSuccess() {
		server.script( Reply.status( 503 ), Reply.status( 503 ), Reply.ok( "done" ) );

		run( """
		     bx:http url="{{url}}" retry=5 retryDelay=0 result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( httpResult().getAsString( Key.fileContent ) ).isEqualTo( "done" );
		assertThat( server.count() ).isEqualTo( 3 );
		assertThat( retryCount() ).isEqualTo( 2 );
	}

	/**
	 * It stops after the retry count and returns the last response
	 */
	@DisplayName( "It stops after the retry count and returns the last response" )
	@Test
	public void testRetriesExhausted() {
		server.script( Reply.status( 503 ).body( "nope" ) );

		run( """
		     bx:http url="{{url}}" retry=2 retryDelay=0 result="result";
		     """ );

		assertThat( status() ).isEqualTo( 503 );
		assertThat( httpResult().getAsString( Key.fileContent ) ).isEqualTo( "nope" );
		assertThat( server.count() ).isEqualTo( 3 );
		assertThat( retryCount() ).isEqualTo( 2 );
	}

	/**
	 * It retries on the default status codes
	 */
	@DisplayName( "It retries on the default status codes" )
	@ParameterizedTest
	@ValueSource( ints = { 408, 429, 502, 503, 504 } )
	public void testDefaultRetryOnCodes( int code ) {
		server.script( Reply.status( code ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=0 result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( server.count() ).isEqualTo( 2 );
	}

	/**
	 * It does not retry other status codes by default
	 */
	@DisplayName( "It does not retry other status codes by default" )
	@ParameterizedTest
	@ValueSource( ints = { 400, 401, 403, 404, 405, 500, 501, 301 } )
	public void testDefaultDoesNotRetryOtherCodes( int code ) {
		server.script( Reply.status( code ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=3 retryDelay=0 redirect=false result="result";
		     """ );

		assertThat( status() ).isEqualTo( code );
		assertThat( server.count() ).isEqualTo( 1 );
		assertThat( retryCount() ).isEqualTo( 0 );
	}

	/**
	 * retry=0 disables retry
	 */
	@DisplayName( "retry=0 disables retry" )
	@Test
	public void testRetryZeroDisables() {
		server.script( Reply.status( 503 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=0 retryDelay=0 retryOn="503" result="result";
		     """ );

		assertThat( status() ).isEqualTo( 503 );
		assertThat( server.count() ).isEqualTo( 1 );
	}

	/**
	 * A success is never retried
	 */
	@DisplayName( "A success is never retried" )
	@Test
	public void testSuccessNotRetried() {
		server.script( Reply.ok( "fine" ), Reply.ok( "again" ) );

		run( """
		     bx:http url="{{url}}" retry=3 retryDelay=0 result="result";
		     """ );

		assertThat( httpResult().getAsString( Key.fileContent ) ).isEqualTo( "fine" );
		assertThat( server.count() ).isEqualTo( 1 );
		assertThat( retryCount() ).isEqualTo( 0 );
	}

	/**
	 * The result of an earlier attempt does not leak into the final one
	 */
	@DisplayName( "The result of an earlier attempt does not leak into the final one" )
	@Test
	public void testResultIsFromFinalAttemptOnly() {
		server.script( Reply.status( 503 ).header( "X-Attempt", "first" ).body( "first body" ), Reply.ok( "second body" ).header( "X-Second", "yes" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=0 result="result";
		     """ );

		IStruct headers = httpResult().getAsStruct( Key.responseHeader );
		assertThat( headers.containsKey( Key.of( "X-Second" ) ) ).isTrue();
		assertThat( headers.containsKey( Key.of( "X-Attempt" ) ) ).isFalse();
		assertThat( httpResult().getAsString( Key.fileContent ) ).isEqualTo( "second body" );
		assertThat( httpResult().getAsString( Key.errorDetail ) ).isEmpty();
	}

	/**
	 * ------------------------------------------------------------------------------
	 * retryOn
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * retryOn takes an array
	 */
	@DisplayName( "retryOn takes an array" )
	@Test
	public void testRetryOnArray() {
		server.script( Reply.status( 500 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=0 retryOn=[ 500 ] result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( server.count() ).isEqualTo( 2 );
	}

	/**
	 * retryOn takes a comma list
	 */
	@DisplayName( "retryOn takes a comma list" )
	@Test
	public void testRetryOnList() {
		server.script( Reply.status( 501 ), Reply.status( 500 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=2 retryDelay=0 retryOn="500, 501" result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( server.count() ).isEqualTo( 3 );
	}

	/**
	 * retryOn takes a single number
	 */
	@DisplayName( "retryOn takes a single number" )
	@Test
	public void testRetryOnNumber() {
		server.script( Reply.status( 500 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=0 retryOn=500 result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
	}

	/**
	 * A custom retryOn replaces the defaults
	 */
	@DisplayName( "A custom retryOn replaces the defaults" )
	@Test
	public void testRetryOnReplacesDefaults() {
		server.script( Reply.status( 503 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=2 retryDelay=0 retryOn=[ 500 ] result="result";
		     """ );

		assertThat( status() ).isEqualTo( 503 );
		assertThat( server.count() ).isEqualTo( 1 );
	}

	/**
	 * An empty retryOn retries on no status code
	 */
	@DisplayName( "An empty retryOn retries on no status code" )
	@Test
	public void testRetryOnEmpty() {
		server.script( Reply.status( 503 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=2 retryDelay=0 retryOn=[] result="result";
		     """ );

		assertThat( status() ).isEqualTo( 503 );
		assertThat( server.count() ).isEqualTo( 1 );
	}

	/**
	 * ------------------------------------------------------------------------------
	 * Delay, backoff and Retry-After
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * It waits retryDelay seconds between attempts
	 */
	@DisplayName( "It waits retryDelay seconds between attempts" )
	@Test
	public void testFixedDelayIsHonored() {
		server.script( Reply.status( 503 ) );

		run( """
		     bx:http url="{{url}}" retry=2 retryDelay=0.3 result="result";
		     """ );

		List<Long> gaps = server.gapsMillis();
		assertThat( gaps ).hasSize( 2 );
		assertThat( gaps.get( 0 ) ).isAtLeast( 280L );
		assertThat( gaps.get( 1 ) ).isAtLeast( 280L );
	}

	/**
	 * exponential backoff doubles the wait each retry
	 */
	@DisplayName( "exponential backoff doubles the wait each retry" )
	@Test
	public void testExponentialBackoff() {
		server.script( Reply.status( 503 ) );

		run( """
		     bx:http url="{{url}}" retry=3 retryDelay=0.1 retryBackoff="exponential"
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( array( "waits" ) ).containsExactly( 0.1, 0.2, 0.4 ).inOrder();
		List<Long> gaps = server.gapsMillis();
		assertThat( gaps.get( 0 ) ).isAtLeast( 90L );
		assertThat( gaps.get( 1 ) ).isAtLeast( 190L );
		assertThat( gaps.get( 2 ) ).isAtLeast( 390L );
	}

	/**
	 * fixed backoff keeps the same wait
	 */
	@DisplayName( "fixed backoff keeps the same wait" )
	@Test
	public void testFixedBackoffKeepsSameWait() {
		server.script( Reply.status( 503 ) );

		run( """
		     bx:http url="{{url}}" retry=3 retryDelay=0.05 retryBackoff="fixed"
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( array( "waits" ) ).containsExactly( 0.05, 0.05, 0.05 ).inOrder();
	}

	/**
	 * retryMaxDelay caps the exponential wait
	 */
	@DisplayName( "retryMaxDelay caps the exponential wait" )
	@Test
	public void testMaxDelayCapsBackoff() {
		server.script( Reply.status( 503 ) );

		run( """
		     bx:http url="{{url}}" retry=4 retryDelay=0.1 retryBackoff="exponential" retryMaxDelay=0.25
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( array( "waits" ) ).containsExactly( 0.1, 0.2, 0.25, 0.25 ).inOrder();
	}

	/**
	 * retryMaxDelay caps a fixed delay too
	 */
	@DisplayName( "retryMaxDelay caps a fixed delay too" )
	@Test
	public void testMaxDelayCapsFixed() {
		server.script( Reply.status( 503 ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=5 retryMaxDelay=0.1
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( array( "waits" ) ).containsExactly( 0.1 );
	}

	/**
	 * Backoff names are case insensitive
	 */
	@DisplayName( "Backoff names are case insensitive" )
	@Test
	public void testBackoffCaseInsensitive() {
		server.script( Reply.status( 503 ) );

		run( """
		     bx:http url="{{url}}" retry=2 retryDelay=0.01 retryBackoff="Exponential"
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( array( "waits" ) ).containsExactly( 0.01, 0.02 ).inOrder();
	}

	/**
	 * Retry-After in seconds sets the wait
	 */
	@DisplayName( "Retry-After in seconds sets the wait" )
	@Test
	public void testRetryAfterSeconds() {
		server.script( Reply.status( 429 ).header( "Retry-After", "1" ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=0
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( array( "waits" ) ).containsExactly( 1.0 );
		assertThat( server.gapsMillis().get( 0 ) ).isAtLeast( 950L );
	}

	/**
	 * Retry-After wins over retryDelay and backoff
	 */
	@DisplayName( "Retry-After wins over retryDelay and backoff" )
	@Test
	public void testRetryAfterOverridesDelay() {
		server.script( Reply.status( 503 ).header( "Retry-After", "0" ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=30 retryMaxDelay=60 retryBackoff="exponential"
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( array( "waits" ) ).containsExactly( 0.0 );
		assertThat( server.gapsMillis().get( 0 ) ).isLessThan( 5000L );
	}

	/**
	 * Retry-After as an HTTP date sets the wait
	 */
	@DisplayName( "Retry-After as an HTTP date sets the wait" )
	@Test
	public void testRetryAfterHttpDate() {
		String date = DateTimeFormatter.RFC_1123_DATE_TIME.format( ZonedDateTime.now( ZoneOffset.UTC ).plusSeconds( 2 ) );
		server.script( Reply.status( 503 ).header( "Retry-After", date ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=0
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		double waited = ( ( Number ) array( "waits" ).get( 0 ) ).doubleValue();
		assertThat( waited ).isGreaterThan( 0.0 );
		assertThat( waited ).isAtMost( 2.0 );
	}

	/**
	 * A Retry-After date in the past retries right away
	 */
	@DisplayName( "A Retry-After date in the past retries right away" )
	@Test
	public void testRetryAfterDateInPast() {
		String date = DateTimeFormatter.RFC_1123_DATE_TIME.format( ZonedDateTime.now( ZoneOffset.UTC ).minusMinutes( 5 ) );
		server.script( Reply.status( 503 ).header( "Retry-After", date ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=20
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( array( "waits" ) ).containsExactly( 0.0 );
	}

	/**
	 * A Retry-After longer than retryMaxDelay stops retrying and returns that response
	 */
	@DisplayName( "A Retry-After longer than retryMaxDelay stops retrying and returns that response" )
	@Test
	public void testRetryAfterLongerThanMaxDelayStops() {
		server.script( Reply.status( 429 ).header( "Retry-After", "120" ).body( "slow down" ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=3 retryDelay=0 retryMaxDelay=5
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( status() ).isEqualTo( 429 );
		assertThat( httpResult().getAsString( Key.fileContent ) ).isEqualTo( "slow down" );
		assertThat( server.count() ).isEqualTo( 1 );
		assertThat( array( "waits" ) ).isEmpty();
		assertThat( retryCount() ).isEqualTo( 0 );
	}

	/**
	 * A Retry-After exactly at retryMaxDelay is honored
	 */
	@DisplayName( "A Retry-After exactly at retryMaxDelay is honored" )
	@Test
	public void testRetryAfterEqualToMaxDelayRetries() {
		server.script( Reply.status( 429 ).header( "Retry-After", "1" ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=0 retryMaxDelay=1 result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
	}

	/**
	 * An unreadable Retry-After falls back to the normal wait
	 */
	@DisplayName( "An unreadable Retry-After falls back to the normal wait" )
	@Test
	public void testRetryAfterGarbageFallsBack() {
		server.script( Reply.status( 503 ).header( "Retry-After", "soon" ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=0.05
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( array( "waits" ) ).containsExactly( 0.05 );
	}

	/**
	 * A non-finite Retry-After falls back to the normal wait
	 */
	@DisplayName( "A non-finite Retry-After falls back to the normal wait" )
	@ParameterizedTest
	@ValueSource( strings = { "NaN", "Infinity", "-Infinity" } )
	public void testRetryAfterNonFiniteFallsBack( String header ) {
		server.script( Reply.status( 503 ).header( "Retry-After", header ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=0.05
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( array( "waits" ) ).containsExactly( 0.05 );
	}

	/**
	 * Result structs given to onRetry are not overwritten by later attempts
	 */
	@DisplayName( "Result structs given to onRetry are not overwritten by later attempts" )
	@Test
	public void testRetainedResultsAreNotOverwritten() {
		server.script( Reply.status( 503 ).body( "a" ), Reply.status( 502 ).body( "b" ), Reply.ok( "c" ) );

		run( """
		     bx:http url="{{url}}" retry=3 retryDelay=0
		     	onRetry=( attempt, r, wait ) => { attempts.append( r ) }
		     	result="result";
		     """ );

		Array kept = array( "attempts" );
		assertThat( kept ).hasSize( 2 );
		assertThat( ( ( IStruct ) kept.get( 0 ) ).get( Key.statusCode ) ).isEqualTo( 503 );
		assertThat( ( ( IStruct ) kept.get( 0 ) ).get( Key.fileContent ) ).isEqualTo( "a" );
		assertThat( ( ( IStruct ) kept.get( 1 ) ).get( Key.statusCode ) ).isEqualTo( 502 );
		assertThat( ( ( IStruct ) kept.get( 1 ) ).get( Key.fileContent ) ).isEqualTo( "b" );
		assertThat( status() ).isEqualTo( 200 );
	}

	/**
	 * onComplete sees retryCount when retry is off
	 */
	@DisplayName( "onComplete sees retryCount when retry is off" )
	@Test
	public void testCallbacksSeeRetryCount() {
		server.script( Reply.ok( "ok" ) );
		run( """
		     bx:http url="{{url}}" onComplete=( r ) => { completes.append( r.retryCount ) } result="result";
		     """ );
		assertThat( array( "completes" ) ).containsExactly( 0 );
	}

	/**
	 * onComplete sees the final retryCount after retries
	 */
	@DisplayName( "onComplete sees the final retryCount after retries" )
	@Test
	public void testOnCompleteSeesRetryCountAfterRetries() {
		server.script( Reply.status( 503 ), Reply.ok( "ok" ) );
		run( """
		     bx:http url="{{url}}" retry=2 retryDelay=0 onComplete=( r ) => { completes.append( r.retryCount ) } result="result";
		     """ );
		assertThat( array( "completes" ) ).containsExactly( 1 );
	}

	/**
	 * onError sees retryCount when retry is off
	 */
	@DisplayName( "onError sees retryCount when retry is off" )
	@Test
	public void testOnErrorSeesRetryCountWithoutRetry() {
		server.script( Reply.ok( "slow" ).delay( 3000 ) );

		run( """
		     bx:http url="{{url}}" timeout=1 onError=( e, r ) => { errors.append( r.retryCount ) } result="result";
		     """ );

		assertThat( array( "errors" ) ).containsExactly( 0 );
	}

	/**
	 * A negative Retry-After falls back to the normal wait
	 */
	@DisplayName( "A negative Retry-After falls back to the normal wait" )
	@Test
	public void testRetryAfterNegativeFallsBack() {
		server.script( Reply.status( 503 ).header( "Retry-After", "-5" ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=0.05
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( array( "waits" ) ).containsExactly( 0.05 );
	}

	/**
	 * ------------------------------------------------------------------------------
	 * retryWhen and onRetry
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * retryWhen can retry a response that is not in retryOn
	 */
	@DisplayName( "retryWhen can retry a response that is not in retryOn" )
	@Test
	public void testRetryWhenOnSuccessStatus() {
		server.script( Reply.ok( "pending" ), Reply.ok( "pending" ), Reply.ok( "done" ) );

		run( """
		     bx:http url="{{url}}" retry=5 retryDelay=0
		     	retryWhen=( r ) => r.fileContent == "pending" result="result";
		     """ );

		assertThat( httpResult().getAsString( Key.fileContent ) ).isEqualTo( "done" );
		assertThat( server.count() ).isEqualTo( 3 );
		assertThat( retryCount() ).isEqualTo( 2 );
	}

	/**
	 * retryWhen receives the http result struct
	 */
	@DisplayName( "retryWhen receives the http result struct" )
	@Test
	public void testRetryWhenReceivesResult() {
		server.script( Reply.status( 200 ).header( "X-Ready", "no" ).body( "x" ), Reply.status( 200 ).header( "X-Ready", "yes" ).body( "y" ) );

		run( """
		     bx:http url="{{url}}" retry=2 retryDelay=0
		     	retryWhen=( r ) => {
		     		attempts.append( r.statusCode );
		     		return r.responseHeader[ "X-Ready" ] == "no";
		     	}
		     	result="result";
		     """ );

		assertThat( array( "attempts" ) ).containsExactly( 200, 200 ).inOrder();
		assertThat( httpResult().getAsString( Key.fileContent ) ).isEqualTo( "y" );
	}

	/**
	 * A retryWhen that returns false does not cancel a retryOn match
	 */
	@DisplayName( "A retryWhen that returns false does not cancel a retryOn match" )
	@Test
	public void testRetryWhenFalseDoesNotBlockRetryOn() {
		server.script( Reply.status( 503 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=0
		     	retryWhen=( r ) => false result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( server.count() ).isEqualTo( 2 );
	}

	/**
	 * retryWhen is respected up to the retry limit
	 */
	@DisplayName( "retryWhen is respected up to the retry limit" )
	@Test
	public void testRetryWhenRespectsLimit() {
		server.script( Reply.ok( "pending" ) );

		run( """
		     bx:http url="{{url}}" retry=2 retryDelay=0
		     	retryWhen=( r ) => true result="result";
		     """ );

		assertThat( server.count() ).isEqualTo( 3 );
		assertThat( retryCount() ).isEqualTo( 2 );
	}

	/**
	 * onRetry gets the attempt number, the result and the wait
	 */
	@DisplayName( "onRetry gets the attempt number, the result and the wait" )
	@Test
	public void testOnRetryArguments() {
		server.script( Reply.status( 503 ).body( "a" ), Reply.status( 502 ).body( "b" ), Reply.ok( "c" ) );

		run( """
		     bx:http url="{{url}}" retry=3 retryDelay=0.01
		     	onRetry=( attempt, r, wait ) => {
		     		attempts.append( attempt );
		     		errors.append( r.statusCode );
		     		completes.append( r.fileContent );
		     		waits.append( wait );
		     	}
		     	result="result";
		     """ );

		assertThat( array( "attempts" ) ).containsExactly( 1, 2 ).inOrder();
		assertThat( array( "errors" ) ).containsExactly( 503, 502 ).inOrder();
		assertThat( array( "completes" ) ).containsExactly( "a", "b" ).inOrder();
		assertThat( array( "waits" ) ).containsExactly( 0.01, 0.01 ).inOrder();
	}

	/**
	 * onRetry is not called when nothing is retried
	 */
	@DisplayName( "onRetry is not called when nothing is retried" )
	@Test
	public void testOnRetryNotCalledOnSuccess() {
		server.script( Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=3 onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( array( "waits" ) ).isEmpty();
	}

	/**
	 * ------------------------------------------------------------------------------
	 * Timeouts and connection failures
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * A timeout is retried and each attempt gets its own timeout
	 */
	@DisplayName( "A timeout is retried and each attempt gets its own timeout" )
	@Test
	public void testTimeoutIsRetried() {
		server.script( Reply.ok( "slow" ).delay( 3000 ), Reply.ok( "fast" ) );

		run( """
		     bx:http url="{{url}}" timeout=1 retry=1 retryDelay=0 result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( httpResult().getAsString( Key.fileContent ) ).isEqualTo( "fast" );
		assertThat( server.count() ).isEqualTo( 2 );
		assertThat( retryCount() ).isEqualTo( 1 );
	}

	/**
	 * A timeout on every attempt ends as a 408
	 */
	@DisplayName( "A timeout on every attempt ends as a 408" )
	@Test
	public void testTimeoutExhausted() {
		server.script( Reply.ok( "slow" ).delay( 3000 ) );

		run( """
		     bx:http url="{{url}}" timeout=1 retry=1 retryDelay=0 result="result";
		     """ );

		assertThat( status() ).isEqualTo( 408 );
		assertThat( server.count() ).isEqualTo( 2 );
		assertThat( retryCount() ).isEqualTo( 1 );
	}

	/**
	 * A timeout is not retried when 408 is removed from retryOn
	 */
	@DisplayName( "A timeout is not retried when 408 is removed from retryOn" )
	@Test
	public void testTimeoutNotRetriedWhenNotListed() {
		server.script( Reply.ok( "slow" ).delay( 3000 ), Reply.ok( "fast" ) );

		run( """
		     bx:http url="{{url}}" timeout=1 retry=1 retryDelay=0 retryOn=[ 503 ] result="result";
		     """ );

		assertThat( status() ).isEqualTo( 408 );
		assertThat( server.count() ).isEqualTo( 1 );
	}

	/**
	 * A connection failure is retried as a 502
	 */
	@DisplayName( "A connection failure is retried as a 502" )
	@Test
	public void testConnectionFailureIsRetried() throws IOException {
		int deadPort;
		try ( ServerSocket socket = new ServerSocket( 0, 1, java.net.InetAddress.getLoopbackAddress() ) ) {
			deadPort = socket.getLocalPort();
		}
		variables.put( "deadUrl", "http://127.0.0.1:" + deadPort + "/" );

		run( """
		     bx:http url=deadUrl retry=2 retryDelay=0
		     	onRetry=( attempt, r, wait ) => { attempts.append( r.statusCode ) }
		     	result="result";
		     """ );

		assertThat( status() ).isEqualTo( 502 );
		assertThat( array( "attempts" ) ).containsExactly( 502, 502 ).inOrder();
		assertThat( retryCount() ).isEqualTo( 2 );
	}

	/**
	 * ------------------------------------------------------------------------------
	 * throwOnError, onError, onComplete apply to the final result only
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * throwOnError only throws after the last attempt
	 */
	@DisplayName( "throwOnError only throws after the last attempt" )
	@Test
	public void testThrowOnErrorAfterLastAttempt() {
		server.script( Reply.status( 503 ) );

		BoxRuntimeException e = assertThrows( BoxRuntimeException.class,
		    () -> run( """
		               bx:http url="{{url}}" retry=2 retryDelay=0 throwOnError=true result="result";
		               """ ) );

		assertThat( e.getMessage() ).contains( "503" );
		assertThat( server.count() ).isEqualTo( 3 );
	}

	/**
	 * throwOnError does not throw when a retry succeeds
	 */
	@DisplayName( "throwOnError does not throw when a retry succeeds" )
	@Test
	public void testThrowOnErrorNotThrownWhenRetrySucceeds() {
		server.script( Reply.status( 503 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=2 retryDelay=0 throwOnError=true result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
	}

	/**
	 * throwOnError throws right away for a status that is not retried
	 */
	@DisplayName( "throwOnError throws right away for a status that is not retried" )
	@Test
	public void testThrowOnErrorNotRetriedStatus() {
		server.script( Reply.status( 404 ), Reply.ok( "ok" ) );

		assertThrows( BoxRuntimeException.class, () -> run( """
		                                                    bx:http url="{{url}}" retry=2 retryDelay=0 throwOnError=true result="result";
		                                                    """ ) );
		assertThat( server.count() ).isEqualTo( 1 );
	}

	/**
	 * onError fires once, for the final attempt
	 */
	@DisplayName( "onError fires once, for the final attempt" )
	@Test
	public void testOnErrorFiresOnce() throws IOException {
		int deadPort;
		try ( ServerSocket socket = new ServerSocket( 0, 1, java.net.InetAddress.getLoopbackAddress() ) ) {
			deadPort = socket.getLocalPort();
		}
		variables.put( "deadUrl", "http://127.0.0.1:" + deadPort + "/" );

		run( """
		     bx:http url=deadUrl retry=3 retryDelay=0
		     	onError=( e, r ) => { errors.append( r.statusCode ) }
		     	result="result";
		     """ );

		assertThat( array( "errors" ) ).hasSize( 1 );
		assertThat( array( "errors" ).get( 0 ) ).isEqualTo( 502 );
	}

	/**
	 * onError does not fire when a retry recovers
	 */
	@DisplayName( "onError does not fire when a retry recovers" )
	@Test
	public void testOnErrorSkippedWhenRetryRecovers() {
		server.script( Reply.ok( "slow" ).delay( 3000 ), Reply.ok( "fast" ) );

		run( """
		     bx:http url="{{url}}" timeout=1 retry=1 retryDelay=0
		     	onError=( e, r ) => { errors.append( r.statusCode ) }
		     	result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( array( "errors" ) ).isEmpty();
	}

	/**
	 * onError fires once when a timeout is not retried
	 */
	@DisplayName( "onError fires once when a timeout is not retried" )
	@Test
	public void testOnErrorFiresWhenNotRetried() {
		server.script( Reply.ok( "slow" ).delay( 3000 ) );

		run( """
		     bx:http url="{{url}}" timeout=1 retry=2 retryDelay=0 retryOn=[ 503 ]
		     	onError=( e, r ) => { errors.append( r.statusCode ) }
		     	result="result";
		     """ );

		assertThat( array( "errors" ) ).hasSize( 1 );
	}

	/**
	 * onComplete fires once when a retry succeeds
	 */
	@DisplayName( "onComplete fires once when a retry succeeds" )
	@Test
	public void testOnCompleteFiresOnceOnSuccess() {
		server.script( Reply.status( 503 ), Reply.status( 503 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=3 retryDelay=0
		     	onComplete=( r ) => { completes.append( r.statusCode ) }
		     	result="result";
		     """ );

		assertThat( array( "completes" ) ).containsExactly( 200 );
	}

	/**
	 * onComplete fires once when retries run out
	 */
	@DisplayName( "onComplete fires once when retries run out" )
	@Test
	public void testOnCompleteFiresOnceWhenExhausted() {
		server.script( Reply.status( 503 ) );

		run( """
		     bx:http url="{{url}}" retry=2 retryDelay=0
		     	onComplete=( r ) => { completes.append( r.statusCode ) }
		     	result="result";
		     """ );

		assertThat( array( "completes" ) ).containsExactly( 503 );
	}

	/**
	 * onComplete fires once with no retry configured
	 */
	@DisplayName( "onComplete fires once with no retry configured" )
	@Test
	public void testOnCompleteWithoutRetry() {
		server.script( Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" onComplete=( r ) => { completes.append( r.statusCode ) } result="result";
		     """ );

		assertThat( array( "completes" ) ).containsExactly( 200 );
	}

	/**
	 * ------------------------------------------------------------------------------
	 * Requests are replayed
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * The method, headers and POST body are sent again on every attempt
	 */
	@DisplayName( "The method, headers and POST body are sent again on every attempt" )
	@Test
	public void testRequestIsReplayed() {
		server.script( Reply.status( 503 ), Reply.status( 503 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" method="POST" retry=2 retryDelay=0 result="result" {
		     	bx:httpparam type="header" name="X-Token" value="abc";
		     	bx:httpparam type="header" name="Content-Type" value="application/json";
		     	bx:httpparam type="body" value='{"name":"BoxLang"}';
		     }
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( server.methods() ).containsExactly( "POST", "POST", "POST" );
		assertThat( server.bodies() ).containsExactly( "{\"name\":\"BoxLang\"}", "{\"name\":\"BoxLang\"}", "{\"name\":\"BoxLang\"}" );
		assertThat( server.headerValues( "X-Token" ) ).containsExactly( "abc", "abc", "abc" );
	}

	/**
	 * Form fields are sent again on every attempt
	 */
	@DisplayName( "Form fields are sent again on every attempt" )
	@Test
	public void testFormFieldsReplayed() {
		server.script( Reply.status( 503 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" method="POST" retry=1 retryDelay=0 result="result" {
		     	bx:httpparam type="formfield" name="a" value="1";
		     	bx:httpparam type="formfield" name="b" value="2";
		     }
		     """ );

		assertThat( server.bodies() ).containsExactly( "a=1&b=2", "a=1&b=2" );
	}

	/**
	 * Each attempt is a new request id on the server side but one logical result
	 */
	@DisplayName( "Each attempt is a new request id on the server side but one logical result" )
	@Test
	public void testRequestIdStableForTheCall() {
		server.script( Reply.status( 503 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry=1 retryDelay=0 result="result";
		     """ );

		assertThat( httpResult().getAsString( Key.requestID ) ).isNotEmpty();
		assertThat( server.count() ).isEqualTo( 2 );
	}

	/**
	 * ------------------------------------------------------------------------------
	 * Struct form and mixing
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * The retry attribute takes a struct of options
	 */
	@DisplayName( "The retry attribute takes a struct of options" )
	@Test
	public void testRetryAttributeStruct() {
		server.script( Reply.status( 500 ), Reply.status( 500 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry={ times : 2, delay : 0, on : [ 500 ] } result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( server.count() ).isEqualTo( 3 );
	}

	/**
	 * A struct can carry every option
	 */
	@DisplayName( "A struct can carry every option" )
	@Test
	public void testRetryStructAllOptions() {
		server.script( Reply.ok( "pending" ), Reply.status( 503 ), Reply.ok( "done" ) );

		run( """
		     bx:http url="{{url}}" result="result"
		     	retry={
		     		times : 3,
		     		delay : 0.01,
		     		on : "503",
		     		backoff : "exponential",
		     		maxDelay : 1,
		     		when : ( r ) => r.fileContent == "pending",
		     		onRetry : ( attempt, r, wait ) => { waits.append( wait ) }
		     	};
		     """ );

		assertThat( httpResult().getAsString( Key.fileContent ) ).isEqualTo( "done" );
		assertThat( array( "waits" ) ).containsExactly( 0.01, 0.02 ).inOrder();
	}

	/**
	 * Struct keys are case insensitive
	 */
	@DisplayName( "Struct keys are case insensitive" )
	@Test
	public void testRetryStructKeysCaseInsensitive() {
		server.script( Reply.status( 503 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry={ TIMES : 1, Delay : 0, MaxDelay : 5 } result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
	}

	/**
	 * A struct only sets the keys it contains
	 */
	@DisplayName( "A struct only sets the keys it contains" )
	@Test
	public void testRetryStructKeepsOtherAttributes() {
		server.script( Reply.status( 500 ), Reply.ok( "ok" ) );

		run( """
		     bx:http url="{{url}}" retry={ times : 1 } retryDelay=0 retryOn=[ 500 ] result="result";
		     """ );

		assertThat( status() ).isEqualTo( 200 );
	}

	/**
	 * A struct overrides the separate attributes
	 */
	@DisplayName( "A struct overrides the separate attributes" )
	@Test
	public void testRetryStructOverridesAttributes() {
		server.script( Reply.status( 503 ) );

		run( """
		     bx:http url="{{url}}" retry={ times : 1, delay : 0.07 } retryDelay=9
		     	onRetry=( attempt, r, wait ) => { waits.append( wait ) } result="result";
		     """ );

		assertThat( array( "waits" ) ).containsExactly( 0.07 );
	}

	/**
	 * ------------------------------------------------------------------------------
	 * Validation
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * Bad retry values are rejected
	 */
	@DisplayName( "Bad retry values are rejected" )
	@ParameterizedTest
	@ValueSource( strings = {
	    "retry=-1",
	    "retry=\"abc\"",
	    "retry=1.5",
	    "retry=[ 1 ]",
	    "retry=1 retryDelay=-1",
	    "retry=1 retryDelay=\"soon\"",
	    "retry=1 retryMaxDelay=-1",
	    "retry=1 retryBackoff=\"bogus\"",
	    "retry=1 retryOn=\"abc\"",
	    "retry=1 retryOn=[ 99 ]",
	    "retry=1 retryOn=99",
	    "retry=1 retryOn=600",
	    "retry=1 retryOn=503.5",
	    "retry=1 retryOn=[ 503.9 ]",
	    "retry=1 retryOn=[ 4294967799 ]",
	    "retry=1 retryOn=\"99,503\"",
	    "retry=1 retryOn=[ 600 ]",
	    "retry=1 retryOn=[ \"x\" ]",
	    "retry={ times : 1, bogus : 2 }",
	    "retry={ times : -2 }",
	    "retry={ times : 1, backoff : \"nope\" }",
	    "retry={ times : 1, when : \"notAFunction\" }",
	    "retry={ times : 1, onRetry : 5 }"
	} )
	public void testInvalidValuesRejected( String attributes ) {
		server.script( Reply.ok( "ok" ) );

		assertThrows( RuntimeException.class, () -> run( "bx:http url=\"{{url}}\" " + attributes + " result=\"result\";" ) );
		assertThat( server.count() ).isEqualTo( 0 );
	}

	/**
	 * ------------------------------------------------------------------------------
	 * http() BIF and fluent API
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * withRetry( numeric ) retries from the BIF
	 */
	@DisplayName( "withRetry( numeric ) retries from the BIF" )
	@Test
	public void testFluentWithRetryNumber() {
		server.script( Reply.status( 503 ), Reply.status( 429 ), Reply.ok( "ok" ) );

		run( """
		     result = http( "{{url}}" ).withRetry( 2 ).withRetryDelay( 0 ).send()
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( server.count() ).isEqualTo( 3 );
		assertThat( retryCount() ).isEqualTo( 2 );
	}

	/**
	 * withRetry( struct ) retries from the BIF
	 */
	@DisplayName( "withRetry( struct ) retries from the BIF" )
	@Test
	public void testFluentWithRetryStruct() {
		server.script( Reply.status( 500 ), Reply.ok( "ok" ) );

		run( """
		     result = http( "{{url}}" ).withRetry( { times : 1, delay : 0, on : [ 500 ] } ).send()
		     """ );

		assertThat( status() ).isEqualTo( 200 );
	}

	/**
	 * withRetry( numeric ) mixes with the companion methods
	 */
	@DisplayName( "withRetry( numeric ) mixes with the companion methods" )
	@Test
	public void testFluentMixedWithMethods() {
		server.script( Reply.status( 500 ), Reply.status( 500 ), Reply.ok( "ok" ) );

		run( """
		     result = http( "{{url}}" )
		     	.withRetry( 2 )
		     	.withRetryDelay( 0.02 )
		     	.withRetryOn( [ 500 ] )
		     	.withRetryBackoff( "exponential" )
		     	.withRetryMaxDelay( 1 )
		     	.onRetry( ( attempt, r, wait ) => waits.append( wait ) )
		     	.send()
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( array( "waits" ) ).containsExactly( 0.02, 0.04 ).inOrder();
	}

	/**
	 * withRetry( struct ) mixes with the companion methods
	 */
	@DisplayName( "withRetry( struct ) mixes with the companion methods" )
	@Test
	public void testFluentStructMixedWithMethods() {
		server.script( Reply.ok( "pending" ), Reply.ok( "done" ) );

		run( """
		     result = http( "{{url}}" )
		     	.withRetry( { times : 3 } )
		     	.withRetryDelay( 0 )
		     	.withRetryWhen( ( r ) => r.fileContent == "pending" )
		     	.send()
		     """ );

		assertThat( httpResult().getAsString( Key.fileContent ) ).isEqualTo( "done" );
	}

	/**
	 * The last call wins per setting
	 */
	@DisplayName( "The last call wins per setting" )
	@Test
	public void testFluentLastCallWins() {
		server.script( Reply.status( 503 ) );

		run( """
		     result = http( "{{url}}" )
		     	.withRetry( { times : 1, delay : 5 } )
		     	.withRetryDelay( 0.03 )
		     	.onRetry( ( attempt, r, wait ) => waits.append( wait ) )
		     	.send()
		     """ );
		assertThat( array( "waits" ) ).containsExactly( 0.03 );

		variables.put( "waits", new Array() );
		server.script( Reply.status( 503 ) );
		run( """
		     result = http( "{{url}}" )
		     	.withRetryDelay( 5 )
		     	.withRetry( { times : 1, delay : 0.04 } )
		     	.onRetry( ( attempt, r, wait ) => waits.append( wait ) )
		     	.send()
		     """ );
		assertThat( array( "waits" ) ).containsExactly( 0.04 );

		variables.put( "waits", new Array() );
		server.script( Reply.status( 503 ) );
		run( """
		     result = http( "{{url}}" )
		     	.withRetry( 1 )
		     	.withRetry( 2 )
		     	.withRetryDelay( 0 )
		     	.send()
		     """ );
		assertThat( retryCount() ).isEqualTo( 2 );
	}

	/**
	 * withRetry( 0 ) turns retry off again
	 */
	@DisplayName( "withRetry( 0 ) turns retry off again" )
	@Test
	public void testFluentWithRetryZeroDisables() {
		server.script( Reply.status( 503 ), Reply.ok( "ok" ) );

		run( """
		     result = http( "{{url}}" ).withRetry( 3 ).withRetryDelay( 0 ).withRetry( 0 ).send()
		     """ );

		assertThat( status() ).isEqualTo( 503 );
		assertThat( server.count() ).isEqualTo( 1 );
	}

	/**
	 * withRetryOn takes an array, a list and a number
	 */
	@DisplayName( "withRetryOn takes an array, a list and a number" )
	@Test
	public void testFluentRetryOnForms() {
		server.script( Reply.status( 500 ), Reply.status( 501 ), Reply.status( 418 ), Reply.ok( "ok" ) );

		run( """
		     result = http( "{{url}}" ).withRetry( 1 ).withRetryDelay( 0 ).withRetryOn( [ 500 ] ).send()
		     result = http( "{{url}}" ).withRetry( 1 ).withRetryDelay( 0 ).withRetryOn( "501,502" ).send()
		     result = http( "{{url}}" ).withRetry( 1 ).withRetryDelay( 0 ).withRetryOn( 418 ).send()
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( server.count() ).isEqualTo( 4 );
	}

	/**
	 * throwOnError and retry work together in the fluent API
	 */
	@DisplayName( "throwOnError and retry work together in the fluent API" )
	@Test
	public void testFluentThrowOnError() {
		server.script( Reply.status( 503 ) );

		assertThrows( BoxRuntimeException.class, () -> run( """
		                                                    result = http( "{{url}}" ).withRetry( 2 ).withRetryDelay( 0 ).throwOnError( true ).send()
		                                                    """ ) );
		assertThat( server.count() ).isEqualTo( 3 );
	}

	/**
	 * onError and onComplete fire once in the fluent API
	 */
	@DisplayName( "onError and onComplete fire once in the fluent API" )
	@Test
	public void testFluentFinalCallbacksOnce() {
		server.script( Reply.status( 503 ), Reply.status( 503 ), Reply.ok( "ok" ) );

		run( """
		     result = http( "{{url}}" )
		     	.withRetry( 3 )
		     	.withRetryDelay( 0 )
		     	.onError( ( e, r ) => errors.append( r.statusCode ) )
		     	.onComplete( ( r ) => completes.append( r.statusCode ) )
		     	.send()
		     """ );

		assertThat( array( "errors" ) ).isEmpty();
		assertThat( array( "completes" ) ).containsExactly( 200 );
	}

	/**
	 * A transformer sees the final result
	 */
	@DisplayName( "A transformer sees the final result" )
	@Test
	public void testFluentTransformerSeesFinalResult() {
		server.script( Reply.status( 503 ), Reply.ok( "{\"ok\":true}" ).header( "Content-Type", "application/json" ) );

		run( """
		     result = http( "{{url}}" ).withRetry( 2 ).withRetryDelay( 0 ).asJSON().send()
		     """ );

		assertThat( variables.get( result ) ).isNotNull();
		assertThat( server.count() ).isEqualTo( 2 );
	}

	/**
	 * sendAsync retries too
	 */
	@DisplayName( "sendAsync retries too" )
	@Test
	public void testSendAsyncRetries() {
		server.script( Reply.status( 503 ), Reply.ok( "ok" ) );

		run( """
		     future = http( "{{url}}" ).withRetry( 2 ).withRetryDelay( 0 ).sendAsync()
		     result = future.get()
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( server.count() ).isEqualTo( 2 );
	}

	/**
	 * Bad fluent values are rejected
	 */
	@DisplayName( "Bad fluent values are rejected" )
	@ParameterizedTest
	@ValueSource( strings = {
	    "withRetry( -1 )",
	    "withRetry( \"abc\" )",
	    "withRetry( 1.5 )",
	    "withRetry( { bogus : 1 } )",
	    "withRetry( { times : \"x\" } )",
	    "withRetryDelay( -1 )",
	    "withRetryDelay( \"abc\" )",
	    "withRetryMaxDelay( -3 )",
	    "withRetryBackoff( \"linear\" )",
	    "withRetryOn( [ \"abc\" ] )",
	    "withRetryOn( [ 42 ] )",
	    "withRetryWhen( \"nope\" )",
	    "onRetry( 7 )"
	} )
	public void testFluentInvalidValuesRejected( String call ) {
		server.script( Reply.ok( "ok" ) );

		assertThrows( RuntimeException.class, () -> run( "result = http( \"{{url}}\" )." + call + ".send()" ) );
		assertThat( server.count() ).isEqualTo( 0 );
	}

	/**
	 * ------------------------------------------------------------------------------
	 * Streaming
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * A binary stream that is rejected before any bytes arrive is retried
	 */
	@DisplayName( "A binary stream that is rejected before any bytes arrive is retried" )
	@Test
	public void testBinaryStreamRejectedIsRetried() {
		server.script( Reply.status( 503 ).body( "busy" ), Reply.ok( "AUDIO" ).header( "Content-Type", "audio/mpeg" ) );

		run( """
		     result = http( "{{url}}" )
		     	.withRetry( 2 )
		     	.withRetryDelay( 0 )
		     	.onBinaryChunk( ( bytes, info ) => { chunks.append( bytes.len() ) } )
		     	.onError( ( e, r ) => errors.append( e.message ) )
		     	.send()
		     """ );

		assertThat( status() ).isEqualTo( 200 );
		assertThat( server.count() ).isEqualTo( 2 );
		assertThat( array( "chunks" ) ).isNotEmpty();
		assertThat( array( "errors" ) ).isEmpty();
	}

	/**
	 * A binary stream error is reported once when retries run out
	 */
	@DisplayName( "A binary stream error is reported once when retries run out" )
	@Test
	public void testBinaryStreamErrorReportedOnce() {
		server.script( Reply.status( 503 ).body( "busy" ) );

		run( """
		     result = http( "{{url}}" )
		     	.withRetry( 2 )
		     	.withRetryDelay( 0 )
		     	.onBinaryChunk( ( bytes, info ) => { chunks.append( bytes.len() ) } )
		     	.onError( ( e, r ) => errors.append( e.message ) )
		     	.send()
		     """ );

		assertThat( status() ).isEqualTo( 503 );
		assertThat( server.count() ).isEqualTo( 3 );
		assertThat( array( "chunks" ) ).isEmpty();
		assertThat( array( "errors" ) ).hasSize( 1 );
	}

	/**
	 * A stream is not retried once a chunk has been delivered
	 */
	@DisplayName( "A stream is not retried once a chunk has been delivered" )
	@Test
	public void testNoRetryAfterChunkDelivered() {
		server.script( Reply.status( 503 ).body( "line one\nline two\n" ), Reply.ok( "other\n" ) );

		run( """
		     result = http( "{{url}}" )
		     	.withRetry( 3 )
		     	.withRetryDelay( 0 )
		     	.onChunk( ( chunkNumber, content ) => { chunks.append( content ) } )
		     	.send()
		     """ );

		assertThat( array( "chunks" ) ).isNotEmpty();
		assertThat( server.count() ).isEqualTo( 1 );
		assertThat( status() ).isEqualTo( 503 );
	}

	/**
	 * ------------------------------------------------------------------------------
	 * Scripted server
	 * ------------------------------------------------------------------------------
	 */

	/**
	 * A scripted response.
	 */
	static class Reply {

		int					status;
		String				body		= "";
		long				delayMillis	= 0;
		Map<String, String>	headers		= new LinkedHashMap<>();

		/**
		 * A reply with the given status code and no body.
		 */
		static Reply status( int status ) {
			Reply reply = new Reply();
			reply.status = status;
			return reply;
		}

		/**
		 * A 200 reply with a body.
		 */
		static Reply ok( String body ) {
			return status( 200 ).body( body );
		}

		/**
		 * Set the reply body.
		 */
		Reply body( String body ) {
			this.body = body;
			return this;
		}

		/**
		 * Add a response header to the reply.
		 */
		Reply header( String name, String value ) {
			this.headers.put( name, value );
			return this;
		}

		/**
		 * Hold the reply back for the given milliseconds, used to force a client timeout.
		 */
		Reply delay( long millis ) {
			this.delayMillis = millis;
			return this;
		}
	}

	/**
	 * A local server that plays back scripted responses in order, repeating the last one, and records every request.
	 */
	static class ScriptedServer {

		private final HttpServer							httpServer;
		private final java.util.concurrent.ExecutorService	executor	= Executors.newCachedThreadPool();
		private volatile List<Reply>						replies		= List.of( Reply.ok( "" ) );
		private final AtomicInteger							counter		= new AtomicInteger();
		private final List<Long>							arrivals	= Collections.synchronizedList( new ArrayList<>() );
		private final List<String>							methods		= Collections.synchronizedList( new ArrayList<>() );
		private final List<String>							bodies		= Collections.synchronizedList( new ArrayList<>() );
		private final List<Map<String, String>>				headerLog	= Collections.synchronizedList( new ArrayList<>() );

		ScriptedServer() throws IOException {
			this.httpServer = HttpServer.create( new InetSocketAddress( "127.0.0.1", 0 ), 0 );
			this.httpServer.setExecutor( this.executor );
			this.httpServer.createContext( "/", exchange -> {
				int		index	= this.counter.getAndIncrement();
				Reply	reply	= this.replies.get( Math.min( index, this.replies.size() - 1 ) );
				this.arrivals.add( System.nanoTime() );
				this.methods.add( exchange.getRequestMethod() );
				this.bodies.add( new String( exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8 ) );
				Map<String, String> seen = new LinkedHashMap<>();
				exchange.getRequestHeaders().forEach( ( name, values ) -> seen.put( name.toLowerCase(), String.join( ",", values ) ) );
				this.headerLog.add( seen );

				try {
					if ( reply.delayMillis > 0 ) {
						Thread.sleep( reply.delayMillis );
					}
					reply.headers.forEach( ( name, value ) -> exchange.getResponseHeaders().add( name, value ) );
					byte[] bytes = reply.body.getBytes( StandardCharsets.UTF_8 );
					exchange.sendResponseHeaders( reply.status, bytes.length == 0 ? -1 : bytes.length );
					if ( bytes.length > 0 ) {
						try ( OutputStream out = exchange.getResponseBody() ) {
							out.write( bytes );
						}
					}
				} catch ( Exception e ) {
					// the client gave up on a delayed response, that is expected for the timeout tests
				} finally {
					exchange.close();
				}
			} );
			this.httpServer.start();
		}

		/**
		 * The base URL of the server.
		 */
		String url() {
			return "http://127.0.0.1:" + this.httpServer.getAddress().getPort() + "/";
		}

		/**
		 * Set the replies to play back in order. The last one repeats.
		 */
		void script( Reply... replies ) {
			this.replies = List.of( replies );
		}

		/**
		 * How many requests the server has received.
		 */
		int count() {
			return this.counter.get();
		}

		/**
		 * The HTTP method of each request received.
		 */
		List<String> methods() {
			return new ArrayList<>( this.methods );
		}

		/**
		 * The body of each request received.
		 */
		List<String> bodies() {
			return new ArrayList<>( this.bodies );
		}

		/**
		 * The value of a request header for each request received, null when it was not sent.
		 */
		List<String> headerValues( String name ) {
			List<String> values = new ArrayList<>();
			synchronized ( this.headerLog ) {
				for ( Map<String, String> headers : this.headerLog ) {
					values.add( headers.get( name.toLowerCase() ) );
				}
			}
			return values;
		}

		/**
		 * Milliseconds between consecutive request arrivals.
		 */
		List<Long> gapsMillis() {
			List<Long> gaps;
			synchronized ( this.arrivals ) {
				gaps = new ArrayList<>();
				for ( int i = 1; i < this.arrivals.size(); i++ ) {
					gaps.add( ( this.arrivals.get( i ) - this.arrivals.get( i - 1 ) ) / 1_000_000 );
				}
			}
			return gaps;
		}

		/**
		 * Stop the server and its thread pool.
		 */
		void stop() {
			this.httpServer.stop( 0 );
			this.executor.shutdownNow();
		}
	}
}
