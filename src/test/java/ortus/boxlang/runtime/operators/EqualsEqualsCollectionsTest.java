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
package ortus.boxlang.runtime.operators;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.scopes.IScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.scopes.VariablesScope;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;

/**
 * Pins the results of {@code ==} on arrays and structs, and of comparisons of strings, numbers and dates, which take shorter paths
 * through {@link EqualsEquals}, {@link Compare}, {@link Array#equals(Object)} and {@link Struct#equals(Object)}. Every expectation
 * here is the result BoxLang gave before those shorter paths existed.
 */
@DisplayName( "== on arrays, structs, strings, numbers and dates" )
public class EqualsEqualsCollectionsTest {

	/** The shared runtime. */
	static BoxRuntime	instance;

	/** A fresh request context per test. */
	IBoxContext			context;

	/** The variables scope of {@link #context}. */
	IScope				variables;

	/**
	 * Starts the runtime once for the class.
	 */
	@BeforeAll
	public static void setUp() {
		instance = BoxRuntime.getInstance( true );
	}

	/**
	 * Creates a new request context for each test.
	 */
	@BeforeEach
	public void setupEach() {
		this.context	= new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		this.variables	= this.context.getScopeNearby( VariablesScope.name );
	}

	/**
	 * Runs a script that sets {@code result} to an array of booleans, and returns that array as a string.
	 *
	 * @param source The script
	 *
	 * @return The result array, as "[true, false, ...]"
	 */
	private String results( String source ) {
		instance.executeSource( source, this.context );
		return this.variables.getAsArray( Key.of( "result" ) ).toString();
	}

	/**
	 * Arrays are equal when they hold equal elements in the same order. Elements compare with Java equality: case and type count.
	 */
	@Test
	@DisplayName( "Arrays" )
	public void testArrays() {
		// @formatter:off
		String out = results( """
		    a = [ 1, 2, 3 ];
		    result = [
		    	a == a,
		    	[ 1, 2, 3 ] == [ 1, 2, 3 ],
		    	[ 1, 2 ] == [ 1, 2, 3 ],
		    	[ 1, 2, 3 ] == [ 1, 2 ],
		    	[ 1, 2 ] == [ 2, 1 ],
		    	[] == [],
		    	[ "a" ] == [ "A" ],
		    	[ 1 ] == [ "1" ],
		    	[ { a : 1 }, { b : [ 1, 2 ] } ] == [ { a : 1 }, { b : [ 1, 2 ] } ],
		    	[ { a : 1 } ] == [ { a : 2 } ],
		    	[ [ 1 ], [ 2 ] ] == [ [ 1 ], [ 2 ] ],
		    	[ javacast( "null", "" ) ] == [ javacast( "null", "" ) ],
		    	[ javacast( "null", "" ) ] == [ 1 ],
		    	a != [ 1, 2, 3 ],
		    	[ 1 ] == { a : 1 }
		    ];
		    """ );
		// @formatter:on
		assertThat( out ).isEqualTo( "[true, true, false, false, false, true, false, false, true, false, true, true, false, false, false]" );
	}

	/**
	 * Structs are equal when they have the same keys, without case, and equal values. Values compare with Java equality, so two
	 * null values are not equal: each struct holds its own null marker.
	 */
	@Test
	@DisplayName( "Structs" )
	public void testStructs() {
		// @formatter:off
		String out = results( """
		    s = { a : 1, b : 2 };
		    result = [
		    	s == s,
		    	{ a : 1, b : 2 } == { b : 2, a : 1 },
		    	{ a : 1 } == { A : 1 },
		    	{ a : "x" } == { a : "X" },
		    	{ a : 1 } == { a : 1, b : 2 },
		    	{ a : 1, b : 2 } == { a : 1 },
		    	{ a : 1, b : 2 } == { a : 1, c : 2 },
		    	[ a : 1, b : 2 ] == { b : 2, a : 1 },
		    	{ a : javacast( "null", "" ) } == { a : javacast( "null", "" ) },
		    	{ a : javacast( "null", "" ) } == { b : javacast( "null", "" ) },
		    	{ a : [ 1, { b : 2 } ] } == { a : [ 1, { b : 2 } ] },
		    	{} == {},
		    	s != { a : 1, b : 2 },
		    	{ a : 1 } == [ 1 ]
		    ];
		    """ );
		// @formatter:on
		assertThat( out ).isEqualTo( "[true, true, true, false, false, false, false, true, false, false, true, true, false, false]" );
	}

	/**
	 * Strings and numbers still compare as numbers when both are numeric, and as case insensitive strings otherwise; a date still
	 * compares as a date against a string or a number.
	 */
	@Test
	@DisplayName( "Strings, numbers and dates" )
	public void testStringsNumbersAndDates() {
		// @formatter:off
		String out = results( """
		    d = createDateTime( 2024, 6, 15, 12, 0, 0 );
		    result = [
		    	"1.5" == 1.5,
		    	"1.50" == "1.5",
		    	"abc" == "ABC",
		    	"abc" == "abd",
		    	1 == 1,
		    	1 < 2,
		    	-5 < 3,
		    	2147483647 > -2147483648,
		    	1 == 1.0,
		    	"10" > "9",
		    	"b" > "a",
		    	d == "2024-06-15 12:00:00",
		    	d == "2024-06-15 12:00:01",
		    	d < "2025-01-01",
		    	d == createDateTime( 2024, 6, 15, 12, 0, 0 ),
		    	d == "not a date",
		    	"2024-06-15" == "2024-06-15",
		    	true == "yes",
		    	1 == true
		    ];
		    """ );
		// @formatter:on
		assertThat( out ).isEqualTo(
		    "[true, true, true, false, true, true, true, true, true, true, true, true, false, true, true, false, true, true, false]" );
	}

	/**
	 * Struct equality is the same from Java, including against a plain map and a struct of another type.
	 */
	@Test
	@DisplayName( "Struct and array equals from Java" )
	public void testJavaEquals() {
		IStruct	unordered	= Struct.of( "a", 1, "b", 2 );
		IStruct	ordered		= Struct.linkedOf( "b", 2, "a", 1 );
		assertThat( unordered.equals( ordered ) ).isTrue();
		assertThat( ordered.equals( unordered ) ).isTrue();
		assertThat( unordered.equals( unordered.getWrapped() ) ).isTrue();
		assertThat( unordered.equals( Struct.of( "a", 1 ) ) ).isFalse();
		assertThat( unordered.equals( "a" ) ).isFalse();

		Array array = Array.of( 1, "x", Struct.of( "a", 1 ) );
		assertThat( array.equals( Array.of( 1, "x", Struct.of( "a", 1 ) ) ) ).isTrue();
		assertThat( array.equals( java.util.List.of( 1, "x", Struct.of( "a", 1 ) ) ) ).isTrue();
		assertThat( array.equals( Array.of( 1, "x" ) ) ).isFalse();
		assertThat( array.equals( null ) ).isFalse();
	}

	/**
	 * Equality stays symmetric for structs whose maps look keys up another way: a sorted struct with its own comparator, and a
	 * wrapper of a Java map keyed by strings. Linked and weak structs give the same answer as default ones.
	 */
	@Test
	@DisplayName( "Struct equals is symmetric across struct types" )
	public void testStructEqualsSymmetric() {
		IStruct	plain		= Struct.of( "a", 1 );
		// Compares keys by the length of their names, so "a" and "b" are the same key to it
		IStruct	byLength	= new Struct( ( Key x, Key y ) -> Integer.compare( x.getName().length(), y.getName().length() ) );
		byLength.put( Key.of( "b" ), 1 );
		assertThat( plain.equals( byLength ) ).isEqualTo( byLength.equals( plain ) );

		java.util.Map<Object, Object> javaMap = new java.util.HashMap<>();
		javaMap.put( "a", 1 );
		IStruct wrapper = new ortus.boxlang.runtime.types.StructMapWrapper( javaMap );
		assertThat( plain.equals( wrapper ) ).isEqualTo( wrapper.equals( plain ) );

		IStruct	linked	= new Struct( IStruct.TYPES.LINKED );
		IStruct	weak	= new Struct( IStruct.TYPES.WEAK );
		linked.put( Key.of( "a" ), 1 );
		weak.put( Key.of( "a" ), 1 );
		assertThat( plain.equals( linked ) ).isTrue();
		assertThat( linked.equals( plain ) ).isTrue();
		assertThat( weak.equals( linked ) ).isTrue();
	}

	/**
	 * Arrays of different sizes are unequal, whichever side is longer.
	 */
	@Test
	@DisplayName( "Arrays of different sizes" )
	public void testArraySizeMismatch() {
		Array big = new Array();
		for ( int i = 0; i < 1000; i++ ) {
			big.add( i );
		}
		assertThat( big.equals( new Array() ) ).isFalse();
		assertThat( new Array().equals( big ) ).isFalse();
	}
}
