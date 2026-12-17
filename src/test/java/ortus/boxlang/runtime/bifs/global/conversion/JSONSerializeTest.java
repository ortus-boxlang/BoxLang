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
package ortus.boxlang.runtime.bifs.global.conversion;

import static com.google.common.truth.Truth.assertThat;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.events.BoxEvent;
import ortus.boxlang.runtime.events.IInterceptorLambda;
import ortus.boxlang.runtime.interop.DynamicObject;
import ortus.boxlang.runtime.scopes.IScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.scopes.VariablesScope;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Query;

public class JSONSerializeTest {

	static BoxRuntime	instance;
	IBoxContext			context;
	IScope				variables;
	static Key			result	= new Key( "result" );

	@BeforeAll
	public static void setUp() {
		instance = BoxRuntime.getInstance( true );
	}

	@BeforeEach
	public void setupEach() {
		context		= new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		variables	= context.getScopeNearby( VariablesScope.name );
	}

	@AfterEach
	public void teardownEach() {
		instance.getConfiguration().serializationDateTimeMask = null;
	}

	@DisplayName( "It can serialize null" )
	@Test
	public void testCanSerializeNull() {
		instance.executeSource(
		    """
		    	result = JSONSerialize( null )
		    """,
		    context );
		assertThat( variables.get( result ) ).isEqualTo( "null" );
	}

	@DisplayName( "It can serialize a Java Optional as its value, or null when it is empty" )
	@Test
	public void testCanSerializeOptional() {
		variables.put( Key.of( "present" ), java.util.Optional.of( 42 ) );
		variables.put( Key.of( "absent" ), java.util.Optional.empty() );
		variables.put( Key.of( "text" ), java.util.Optional.of( "hi" ) );
		instance.executeSource(
		    """
		    	result = JSONSerialize( { present: present, absent: absent, text: text, alone: present } )
		    """,
		    context );
		java.util.Map<?, ?> parsed = ( java.util.Map<?, ?> ) ortus.boxlang.runtime.types.util.JSONUtil.fromJSON( variables.getAsString( result ) );
		assertThat( parsed.get( "present" ) ).isEqualTo( 42 );
		assertThat( parsed.get( "absent" ) ).isNull();
		assertThat( parsed.get( "text" ) ).isEqualTo( "hi" );
		assertThat( parsed.get( "alone" ) ).isEqualTo( 42 );
	}

	@DisplayName( "It can serialize a string" )
	@Test
	public void testCanSerializeString() {
		instance.executeSource(
		    """
		    	result = JSONSerialize( "Hello World" )
		    """,
		    context );
		assertThat( variables.get( result ) ).isEqualTo( "\"Hello World\"" );
	}

	@DisplayName( "It can serialize a number" )
	@Test
	public void testCanSerializeNumber() {
		instance.executeSource(
		    """
		       	result = JSONSerialize( 42 )
		    """,
		    context );
		assertThat( variables.get( result ) ).isEqualTo( "42" );
	}

	@DisplayName( "It can serialize a boolean" )
	@Test
	public void testCanSerializeBoolean() {
		instance.executeSource(
		    """
		    	result = JSONSerialize( false )
		    """,
		    context );
		assertThat( variables.get( result ) ).isEqualTo( "false" );
	}

	@DisplayName( "It can serialize a array" )
	@Test
	public void testCanSerializeArray() {
		instance.executeSource(
		    """
		    	result = JSONSerialize( [1,"brad",true,[],null] )
		    """,
		    context );
		assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) ).isEqualTo( "[1,\"brad\",true,[],null]" );
	}

	@DisplayName( "It can serialize a BoxLang DateTime" )
	@Test
	public void testCanSerializeDateTimeObject() {
		instance.executeSource(
		    """
		    	setTimezone( "UTC" );
		       	result = JSONSerialize( createDate( 2024, 1, 1 ) )
		    """,
		    context );
		assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) ).isEqualTo( "\"2024-01-01T00:00:00Z\"" );
	}

	@DisplayName( "It can serialize a BoxLang DateTime using the serializationDateTimeMask setting" )
	@Test
	public void testSerializationDateTimeMaskFormatsDate() {
		instance.getConfiguration().serializationDateTimeMask = "yyyy-MM-dd";
		instance.executeSource(
		    """
		    	setTimezone( "UTC" );
		       	result = JSONSerialize( createDate( 2024, 1, 1 ) )
		    """,
		    context );
		assertThat( variables.getAsString( result ) ).isEqualTo( "\"2024-01-01\"" );
	}

	@DisplayName( "It can serialize a BoxLang DateTime using the full month name serializationDateTimeMask" )
	@Test
	public void testSerializationDateTimeMaskWithFullMonthName() {
		instance.getConfiguration().serializationDateTimeMask = "MMMM, dd yyyy hh:mm:ss";
		instance.executeSource(
		    """
		    	setTimezone( "UTC" );
		       	result = JSONSerialize( createDateTime( 2024, 1, 15, 14, 30, 45 ) )
		    """,
		    context );
		assertThat( variables.getAsString( result ) ).isEqualTo( "\"January, 15 2024 02:30:45\"" );
	}

	@DisplayName( "It applies the serializationDateTimeMask to nested dates in structs and queries" )
	@Test
	public void testSerializationDateTimeMaskAppliesToNestedDates() {
		instance.getConfiguration().serializationDateTimeMask = "yyyy-MM-dd";
		instance.executeSource(
		    """
		    	setTimezone( "UTC" );
		       	result = JSONSerialize( [
		    		name: "BoxLang",
		    		when: createDate( 2024, 1, 1 ),
		    		query: queryNew( "when", "timestamp", [[ createDate( 2024, 1, 1 ) ]] )
		    	] )
		    """,
		    context );
		assertThat( variables.getAsString( result ) ).isEqualTo( "{\"name\":\"BoxLang\",\"when\":\"2024-01-01\",\"query\":[{\"when\":\"2024-01-01\"}]}" );
	}

	@DisplayName( "It serializes dates using the default ISO-8601 form when serializationDateTimeMask is unset" )
	@Test
	public void testSerializationDateTimeMaskDefaultIsISO() {
		instance.executeSource(
		    """
		    	setTimezone( "UTC" );
		       	result = JSONSerialize( createDate( 2024, 1, 1 ) )
		    """,
		    context );
		assertThat( variables.getAsString( result ) ).isEqualTo( "\"2024-01-01T00:00:00Z\"" );
	}

	@DisplayName( "It can serialize using the BoxLang DateTime methods" )
	@Test
	public void s() {
		// @formatter:off
		instance.executeSource(
		    """
				import java.time.LocalDate;
				import java.sql.Date;

		       	result = jsonSerialize( {
					localDate: LocalDate.now(),
					sqlDate: Date.valueOf( "2024-01-01" )
				} )
		    """,
		    context );
		// @formatter:on

	}

	@DisplayName( "It can serialize a case sensi1tive struct" )
	@Test
	public void testCanSerializeCaseSensitiveStruct() {
		// @formatter:off
		instance.executeSource(
		    """
				obj = structNew('caseSensitive');
				obj['fOo'] = 'Bar';
				result = JSONSerialize( obj );
		    """,
		    context );

		String expected = """
			{
				"fOo" : "Bar"
			}
			""";
		// @formatter:on

		assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) ).isEqualTo( expected.replaceAll( "\\s", "" ) );
	}

	@DisplayName( "It can serialize a struct" )
	@Test
	public void testCanSerializeStruct() {
		// @formatter:off
		instance.executeSource(
		    """
				setTimezone( "UTC" );
				result = JSONSerialize( [
					"one" : "wood",
					"two" : null,
					"three" : 42,
					"four" : [1,2,3],
					"five" : {},
					"six" : true,
					"date" : createDate( 2024, 1, 1 )
				] )
		    """,
		    context );

		String expected = """
			{
				"one" : "wood",
				"two" : null,
				"three" : 42,
				"four" : [1,2,3],
				"five" : {},
				"six" : true,
				"date" : "2024-01-01T00:00:00Z"
			}
			""";
		// @formatter:on

		assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) ).isEqualTo( expected.replaceAll( "\\s", "" ) );
	}

	@DisplayName( "It serializes BIT columns as booleans without changing numeric query values" )
	@ParameterizedTest( name = "{0} format" )
	@CsvSource( delimiter = '|', textBlock = """
	                                         row    | {"columns":["flag","count"],"data":[[false,0],[true,1],[null,null]]}
	                                         column | {"rowCount":3,"columns":["flag","count"],"data":{"flag":[false,true,null],"count":[0,1,null]}}
	                                         struct | [{"flag":false,"count":0},{"flag":true,"count":1},{"flag":null,"count":null}]
	                                         """ )
	public void testSerializeBitColumnsAsBooleansWithoutMutatingQuery( String queryFormat, String expectedJSON ) {
		instance.executeSource(
		    """
		    query = queryNew( "flag,count", "bit,integer", [[0,0], [1,1], [null,null]] );
		    """,
		    this.context );
		Query query = this.variables.getAsQuery( Key.query );
		assertThat( query.getColumnData( Key.of( "flag" ) ) ).asList().containsExactly( 0, 1, null ).inOrder();

		this.variables.put( Key.queryFormat, queryFormat );
		instance.executeSource( "result = JSONSerialize( query, queryFormat );", this.context );

		assertThat( query.getColumnData( Key.of( "flag" ) ) ).asList().containsExactly( 0, 1, null ).inOrder();
		assertThat( query.getColumnData( Key.count ) ).asList().containsExactly( 0, 1, null ).inOrder();
		assertThat( this.variables.getAsString( result ) ).isEqualTo( expectedJSON );
	}

	@DisplayName( "It announces query serialization before writing JSON" )
	@Test
	public void testQuerySerializationInterceptorCanModifyPayload() {
		AtomicInteger		calls				= new AtomicInteger();
		IInterceptorLambda	interceptor			= data -> {
													calls.incrementAndGet();
													( ( IStruct ) data.get( Key.data ) ).put( Key.of( "intercepted" ), true );
													return false;
												};
		DynamicObject		interceptorObject	= DynamicObject.of( interceptor );
		instance.getInterceptorService().register( interceptorObject, BoxEvent.ON_JSON_QUERY_SERIALIZE.key() );
		try {
			instance.executeSource(
			    "result = JSONSerialize( queryNew( \"flag\", \"bit\", [[1]] ), \"row\" );",
			    context );
			assertThat( calls.get() ).isEqualTo( 1 );
			assertThat( variables.getAsString( result ) )
			    .isEqualTo( "{\"columns\":[\"flag\"],\"data\":[[true]],\"intercepted\":true}" );
		} finally {
			instance.getInterceptorService().unregister( interceptorObject, BoxEvent.ON_JSON_QUERY_SERIALIZE.key() );
		}
	}

	@DisplayName( "It can serialize a query as array of structs" )
	@Test
	public void testCanSerializeQueryArrayOfStructs() {
		// @formatter:off
		instance.executeSource(
		    """
		         result = JSONSerialize( queryNew(
				"col1,col2,col3",
				"numeric,varchar,bit",
				[
					[1,"brad",true],
					[2,"wood",false]
				]
				), "struct" )
		    """,
		context );
		String expected = """
			[
			{ "col1": 1, "col2": "brad", "col3": true},
			{ "col1": 2, "col2": "wood", "col3": false }
			]
		""";
		// @formatter:on
		assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) ).isEqualTo( expected.replaceAll( "\\s", "" ) );
	}

	@DisplayName( "It can serialize a query as row" )
	@Test
	public void testCanSerializeQueryRow() {
		// @formatter:off
		instance.executeSource(
		    """
		        result = JSONSerialize( queryNew(
		    	"col1,col2,col3",
		    	"numeric,varchar,bit",
					[
						[1,"brad",true],
						[2,"wood",false]
					]
					), "row" )
		   """,
		context );
		String expected = """
			{
				"columns" : ["col1","col2","col3"],
				"data" : [
					[1,"brad",true],
					[2,"wood",false]
				]
			}
			""";
		// @formatter:on
		assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) ).isEqualTo( expected.replaceAll( "\\s", "" ) );
	}

	@DisplayName( "It can serialize a query as column" )
	@Test
	public void testCanSerializeQueryColumn() {
		// @formatter:off
		instance.executeSource(
		    """
				result = JSONSerialize( queryNew(
					"col1,col2,col3",
					"numeric,varchar,bit",
					[
						[1,"brad",true],
						[2,"wood",false]
					]
					), "column" )
		    """,
		    context );
		String expected = """
			{
				"rowCount":2,
				"columns" : ["col1","col2","col3"],
				"data" :
				{
				"col1":[ 1, 2 ],
				"col2":["brad", "wood" ],
				"col3":[ true, false ]
				}
			}
			""";

		// @formatter:on
		assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) ).isEqualTo( expected.replaceAll( "\\s", "" ) );
	}

	@DisplayName( "It can serialize a query as array of structs with null values when queryNullToEmpty is enabled" )
	@Test
	public void testCanSerializeQueryArrayOfStructsWithNullValue() {
		try {
			Query.queryNullToEmpty = true;
			// @formatter:off
			instance.executeSource(
			    """
			         query = queryNew(
					"col1,col2,col3",
					"numeric,varchar,bit",
					[
						[1,null,true],
						[2,"wood",false]
					]
				);
				result = JSONSerialize( query, "struct" )
			    """,
			context );
			// @formatter:on

			Query query = variables.getAsQuery( Key.of( "query" ) );
			assertThat( query.getData().get( 0 )[ 1 ] ).isNull();
			assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) )
			    .isEqualTo( "[{\"col1\":1,\"col2\":null,\"col3\":true},{\"col1\":2,\"col2\":\"wood\",\"col3\":false}]" );
			assertThat( variables.getAsString( result ) ).doesNotContain( "\"\"" );
		} finally {
			Query.queryNullToEmpty = false;
		}
	}

	@DisplayName( "It can serialize a query as row with null values when queryNullToEmpty is enabled" )
	@Test
	public void testCanSerializeQueryRowWithNullValue() {
		try {
			Query.queryNullToEmpty = true;
			// @formatter:off
			instance.executeSource(
			    """
			         query = queryNew(
					"col1,col2,col3",
					"numeric,varchar,bit",
					[
						[1,null,true],
						[2,"wood",false]
					]
				);
				result = JSONSerialize( query, "row" )
			    """,
			context );
			// @formatter:on

			Query query = variables.getAsQuery( Key.of( "query" ) );
			assertThat( query.getData().get( 0 )[ 1 ] ).isNull();
			assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) )
			    .isEqualTo( "{\"columns\":[\"col1\",\"col2\",\"col3\"],\"data\":[[1,null,true],[2,\"wood\",false]]}" );
			assertThat( variables.getAsString( result ) ).doesNotContain( "\"\"" );
		} finally {
			Query.queryNullToEmpty = false;
		}
	}

	@DisplayName( "It can serialize a query as column with null values when queryNullToEmpty is enabled" )
	@Test
	public void testCanSerializeQueryColumnWithNullValue() {
		try {
			Query.queryNullToEmpty = true;
			// @formatter:off
			instance.executeSource(
			    """
			         query = queryNew(
					"col1,col2,col3",
					"numeric,varchar,bit",
					[
						[1,null,true],
						[2,"wood",false]
					]
				);
				result = JSONSerialize( query, "column" )
			    """,
			context );
			// @formatter:on

			Query query = variables.getAsQuery( Key.of( "query" ) );
			assertThat( query.getData().get( 0 )[ 1 ] ).isNull();
			assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) )
			    .isEqualTo(
			        "{\"rowCount\":2,\"columns\":[\"col1\",\"col2\",\"col3\"],\"data\":{\"col1\":[1,2],\"col2\":[null,\"wood\"],\"col3\":[true,false]}}" );
			assertThat( variables.getAsString( result ) ).doesNotContain( "\"\"" );
		} finally {
			Query.queryNullToEmpty = false;
		}
	}

	@DisplayName( "It can serialize a string Member" )
	@Test
	public void testCanSerializeStringMember() {
		instance.executeSource(
		    """
		    	result = "Hello World".toJSON()
		    """,
		    context );
		assertThat( variables.get( result ) ).isEqualTo( "\"Hello World\"" );
	}

	@DisplayName( "It can serialize a list Member" )
	@Test
	public void testCanSerializeListMember() {
		instance.executeSource(
		    """
		    	result = "Hello,World".listToJSON()
		    """,
		    context );
		assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) ).isEqualTo( "[\"Hello\",\"World\"]".replaceAll( "\\s", "" ) );
	}

	@DisplayName( "It can serialize a number Member" )
	@Test
	public void testCanSerializeNumberMember() {
		instance.executeSource(
		    """
		    	result = (42).toJSON()
		    """,
		    context );
		assertThat( variables.get( result ) ).isEqualTo( "42" );
	}

	@DisplayName( "It can serialize a boolean Member" )
	@Test
	public void testCanSerializeBooleanMember() {
		instance.executeSource(
		    """
		    	result = false.toJSON()
		    """,
		    context );
		assertThat( variables.get( result ) ).isEqualTo( "false" );
	}

	@DisplayName( "It can serialize a array Member" )
	@Test
	public void testCanSerializeArrayMember() {
		instance.executeSource(
		    """
		    	result = [1,"brad",true,[],null].toJSON()
		    """,
		    context );
		assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) ).isEqualTo( "[1,\"brad\",true,[],null]" );
	}

	@DisplayName( "It can serialize a struct Member" )
	@Test
	public void testCanSerializeStructMember() {
		// @formatter:off
		instance.executeSource(
		    """
		    	result = [
					"one" : "wood",
					"two" : null,
					"three" : 42,
					"four" : [1,2,3],
					"five" : {},
					"six" : true
				].toJSON()
			""",
		context );
		String expected = """
			{
				"one" : "wood",
				"two" : null,
				"three" : 42,
				"four" : [1,2,3],
				"five" : {},
				"six" : true
			}
		""";
		// @formatter:on
		assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) ).isEqualTo( expected.replaceAll( "\\s", "" ) );
	}

	@DisplayName( "It can serialize a query Member" )
	@Test
	public void testCanSerializeQueryMember() {
		// @formatter:off
		instance.executeSource(
		    """
		         result = queryNew(
				"col1,col2,col3",
				"numeric,varchar,bit",
				[
					[1,"brad",true],
					[2,"wood",false]
				]
		      ).toJSON( "struct")
		    """,
		context );
		String expected = """
			[
				{"col1":1, "col2":"brad", "col3":true},
				{"col1":2, "col2":"wood", "col3":false}
			]
		""";
		// @formatter:on
		assertThat( variables.getAsString( result ).replaceAll( "\\s", "" ) ).isEqualTo( expected.replaceAll( "\\s", "" ) );
	}

	@DisplayName( "It can serialize a boxlang class" )
	@Test
	public void testCanSerializeBoxLangClass() {
		// @formatter:off
		instance.executeSource(
		    """
		    	person = new src.test.bx.Person()
				result = jsonSerialize( person )
		    """,
		context );
		// @formatter:on

		var json = variables.getAsString( result );
		assertThat( json ).isNotEmpty();
		assertThat( json ).doesNotContain( "javaSystem" );
		assertThat( json ).doesNotContain( "anotherProp" );
		assertThat( json ).doesNotContain( "anotherProp2" );
	}

	@DisplayName( "It can serialize a boxlang class using the `toJson()` convention" )
	@Test
	public void testCanSerializeBoxLangClassWithCustomSerializer() {
		// @formatter:off
		instance.executeSource(
		    """
		    	person = new src.test.bx.PersonCustom()
				result = jsonSerialize( person )
		    """,
		context );
		// @formatter:on

		var json = variables.getAsString( result );
		assertThat( json ).isNotEmpty();
		assertThat( json ).doesNotContain( "javaSystem" );
		assertThat( json ).doesNotContain( "anotherProp" );
		assertThat( json ).doesNotContain( "anotherProp2" );
		assertThat( json ).doesNotContain( "test" );
		assertThat( json ).doesNotContain( "tags" );
		assertThat( json ).doesNotContain( "createdDate" );
		assertThat( json ).doesNotContain( "modifiedDate" );
	}

	@DisplayName( "It can serialize a boxlang function" )
	@Test
	public void testCanSerializeBoxLangFunction() {
		// @formatter:off
		instance.executeSource(
		    """
		    	function foo() {
					return true;
				}
				result = jsonSerialize( {
					"f": () => {},
					"another" : foo
				} );
		    """,
		context );
		// @formatter:on

		var json = variables.getAsString( result );
		assertThat( json ).isNotEmpty();
	}

	@DisplayName( "It can serialize a non-serializable class as a basic return" )
	@Test
	public void testCanSerializeNonSerializableClass() {
		// @formatter:off
		instance.executeSource(
		    """
		    	test = new src.test.bx.NotSerializable()
				result = jsonSerialize( test )
		    """,
		context );
		// @formatter:on

		var json = variables.getAsString( result );
		assertThat( json ).isEqualTo( "{}" );
	}

	@DisplayName( "It can handle recursion of structs" )
	@Test
	public void testCanHandleRecursion() {
		// @formatter:off
		instance.executeSource(
		    """
		    	foo = {}
				bar = { foo : foo }
				foo.bar = bar
				result = jsonSerialize( foo )
		    """,
		context );
		// @formatter:on

		var json = variables.getAsString( result );
	}

	@DisplayName( "It can handle recursion of classes" )
	@Test
	public void testCanHandleRecursionClasses() {
		// @formatter:off
		instance.executeSource(
		    """
		    	foo = new src.test.java.ortus.boxlang.runtime.bifs.global.conversion.CircularClass()
				bar = new src.test.java.ortus.boxlang.runtime.bifs.global.conversion.CircularClass()
				foo.setValue( bar );
				bar.setValue( foo );
				result = jsonSerialize( foo )
		    """,
		context );
		// @formatter:on

		var json = variables.getAsString( result );
	}

	@DisplayName( "It can handle recursion of Java Map" )
	@Test
	public void testCanHandleRecursionInJavaMap() {
		// @formatter:off
		instance.executeSource(
		    """
		    	foo = new java.util.HashMap()
				foo.put( "one", 1 )
				foo.put( "two", 2 )
				foo.put( "three", 3 )

				bar = new java.util.HashMap()
				bar.put( "foo", foo )

				foo.put( "bar", bar )

				result = jsonSerialize( foo )
		    """,
		context );
		// @formatter:on

		var json = variables.getAsString( result );
	}

	@DisplayName( "It can handle recursion of arrays" )
	@Test
	public void testCanHandleRecursionInArrays() {
		// @formatter:off
		instance.executeSource(
		    """
		    	foo = [ 1, 2, 3 ]
				bar = [ foo ]

				foo.append( bar )

				result = jsonSerialize( foo )
		    """,
		context );
		// @formatter:on

		var json = variables.getAsString( result );
	}

	@DisplayName( "It can handle recursion of Java List" )
	@Test
	public void testCanHandleRecursionInJavaList() {
		// @formatter:off
		instance.executeSource(
		    """
		    	foo = new java.util.ArrayList()
				foo.add( 1 )
				foo.add( 2 )
				foo.add( 3 )

				bar = new java.util.ArrayList()
				bar.add( foo )

				foo.add( bar )

				result = jsonSerialize( foo )
		    """,
		context );
		// @formatter:on

		var json = variables.getAsString( result );
		assertThat( json ).isNotEmpty();
		assertThat( json ).contains( "recursive" );
	}

	@DisplayName( "It can pretty print" )
	@Test
	public void testCanPrettyPrint() {
		// @formatter:off
		instance.executeSource(
		    """
		    	result = jsonSerialize( data: {
					"one" : "wood",
					"two" : null,
					"three" : 42,
					"four" : [1,2,3],
					"five" : {},
					"six" : true
				}, pretty=true )

			""",
		    context );
		// @formatter:on

		var json = variables.getAsString( result );
		assertThat( json ).isNotEmpty();
		assertThat( json ).contains( "wood" );
		assertThat( json ).contains( "null" );
		assertThat( json ).contains( "42" );
		assertThat( json ).contains( "[ 1, 2, 3 ]" );
		assertThat( json ).contains( "{ }" );
		assertThat( json ).contains( "true" );
	}

	@DisplayName( "It can serialize java arrays" )
	@Test
	public void testCanSerializeJavaArrays() {
		// @formatter:off
		instance.executeSource(
		    """
				array1 = [javacast("double",0.0) ,javacast("double",0.30420544445599146)];

				matrix = {   "test":
					[javacast("double[]", array1)]
				}
		    	result = jsonSerialize( data: matrix )

			""",
		    context );
		// @formatter:on

		var json = variables.getAsString( result );
		assertThat( json ).isNotEmpty();
		assertThat( json ).isEqualTo( "{\"test\":[[0,0.30420544445599146]]}" );
	}

	@DisplayName( "It can serialize exception" )
	@Test
	public void testCanSerializeException() {
		// @formatter:off
		instance.executeSource(
		    """
				try {
					1/0;
				} catch (e) {
					result = jsonSerialize( data: e )
				}

			""",
		    context );
		// @formatter:on

		var json = variables.getAsString( result );
		assertThat( json ).isNotEmpty();
	}

	@DisplayName( "It can serialize queries nested inside" )
	@Test
	public void testCanSerializeQueriesNestedInside() {
		// @formatter:off
		instance.executeSource(
		    """
				myQry = queryNew( "col,flag,enabled", "varchar,bit,boolean", [["brad",1,true]] )
				result = jsonSerialize( [ myQry, { flag: myQry.flag[1] } ], "row" );
			""",
		    this.context );
		// @formatter:on

		var json = this.variables.getAsString( result );
		assertThat( json ).isNotEmpty();
		assertThat( json ).isEqualTo( "[{\"columns\":[\"col\",\"flag\",\"enabled\"],\"data\":[[\"brad\",true,true]]},{\"flag\":1}]" );

	}

	@DisplayName( "It will serialize doubles" )
	@Test
	public void testWillSerializeDoubles() {
		// @formatter:off
		instance.executeSource(
		    """
				result = JSONserialize( {
					"q": 5 castas Double
				} );
			""",
		    context );
		// @formatter:on

		var json = variables.getAsString( result );
		assertThat( json ).isNotEmpty();
		assertThat( json ).isEqualTo( "{\"q\":5}" );
	}

	@DisplayName( "It will serialize BigDecimals without using scientific notation" )
	@Test
	public void testWillSerializeBigDecimalsWithoutScientificNotation() {
		// @formatter:off
		instance.executeSource(
		    """
				result = JSONserialize( {
					"q": 0.0000000 + 0
				} );
			""",
		    context );
		// @formatter:on

		var json = variables.getAsString( result );
		assertThat( json ).isNotEmpty();
		assertThat( json ).doesNotContain( "E" );
		assertThat( json ).isEqualTo( "{\"q\":0}" );
	}

	@DisplayName( "It will serialize stream" )
	@Test
	public void testWillSerializeStream() {
		// @formatter:off
		instance.executeSource(
		    """
			data = {
			myStream : [1,2,3].stream()
			}

			result = JSONSerialize( data );
			""",
		    context );
		// @formatter:on

		assertThat( variables.getAsString( result ) ).contains( "\"myStream\":{" );
	}

	@DisplayName( "It will serialize random java obects" )
	@Test
	public void testWillSerializeRandomJavaObjects() {
		// @formatter:off
		instance.executeSource(
		    """
				uri = createObject( "java", "java.net.URI" ).init( "/foo" );
				result = JSONSerialize( { "uri" : uri } );
			""",
		    context );
		// @formatter:on

		assertThat( variables.getAsString( result ) ).contains( "\"RawPath\"" );
		assertThat( variables.getAsString( result ) ).contains( "\"RawAuthority\"" );
		assertThat( variables.getAsString( result ) ).contains( "\"Scheme\"" );
		assertThat( variables.getAsString( result ) ).contains( "\"RawFragment\"" );
		assertThat( variables.getAsString( result ) ).contains( "\"SchemeSpecificPart\"" );
		assertThat( variables.getAsString( result ) ).contains( "\"/foo\"" );
	}

	@DisplayName( "It will serialize Java Instant" )
	@Test
	public void testWillSerializeJavaInstant() {
		// @formatter:off
		instance.executeSource(
		    """
				instant = createObject( "java", "java.time.Instant" ).EPOCH;
				result = JSONSerialize( { "instant" : instant } );
			//	println(result)
			""",
		    context );
		// @formatter:on

		assertThat( variables.getAsString( result ) ).contains( "1970-01-01T00:00:00Z" );
	}

	@DisplayName( "It will serialize Java Duration" )
	@Test
	public void testWillSerializeJavaDuration() {
		// @formatter:off
		instance.executeSource(
		    """
				duration = createObject( "java", "java.time.Duration" ).ofSeconds( 60 );
				result = JSONSerialize( { "duration" : duration } );
				duration2 = createObject( "java", "java.time.Duration" ).ofDays( 2 );
				result2 = JSONSerialize( { "duration2" : duration2 } );
			""",
		    context );
		// @formatter:on
		assertThat( variables.getAsString( result ) ).contains( "0.0006944444444444444" );
		assertThat( variables.getAsString( Key.of( "result2" ) ) ).contains( "2" );
	}

	@DisplayName( "It will serialize Java class" )
	@Test
	public void testWillSerializeJavaClass() {
		// @formatter:off
		instance.executeSource(
		    """
				result = JSONSerialize( "x".getClass() );
				result = JSONSerialize( createObject("java","java.net.InetAddress") );
				result = JSONSerialize( createObject("java","java.net.InetAddress").getLocalHost() );
			""",
		    context );
		// @formatter:on
		// Just assert it wasn't a stack overflow
	}

	@DisplayName( "It can serialize a Set as a JSON array" )
	@Test
	public void testCanSerializeSet() {
		instance.executeSource(
		    """
		    s = setNew( type="linked", values=["a","b","c"] );
		    result = JSONSerialize( s );
		    """,
		    context );
		assertThat( variables.getAsString( result ) ).isEqualTo( "[\"a\",\"b\",\"c\"]" );
	}

	@DisplayName( "It can serialize a Set as a JSON array using a member method" )
	@Test
	public void testCanSerializeSetWithMemberMethod() {
		instance.executeSource(
		    """
		    result = setNew( type="linked", values=["a","b","c"] ).toJSON()

		    """,
		    context );
		assertThat( variables.getAsString( result ) ).isEqualTo( "[\"a\",\"b\",\"c\"]" );
	}

	@DisplayName( "It can serialize a Set nested in a struct" )
	@Test
	public void testCanSerializeSetNestedInStruct() {
		instance.executeSource(
		    """
		    result = JSONSerialize( { "tags": setNew( type="linked", values=["java","boxlang"] ) } );
		    """,
		    context );
		var json = variables.getAsString( result );
		assertThat( json ).contains( "\"tags\":[\"java\",\"boxlang\"]" );
	}

	@DisplayName( "It serializes a java.util.UUID as a quoted JSON string" )
	@Test
	public void testSerializeUUID() {
		// @formatter:off
		instance.executeSource(
		    """
				uuid = createObject( "java", "java.util.UUID" ).randomUUID();
				result = jsonSerialize( uuid );
			""",
		    context );
		// @formatter:on
		String json = variables.getAsString( result );
		assertThat( json ).matches( "\"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\"" );
	}

}
