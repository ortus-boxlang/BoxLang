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
package ortus.boxlang.runtime.config.util;

import static com.google.common.truth.Truth.assertThat;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;

public class PlaceholderHelperTest {

	/**
	 * Preload the runtime so PlaceholderHelper's static initializer (which resolves
	 * {@code boxlang-home} via BoxRuntime) runs against an already-started runtime
	 * instead of booting it re-entrantly during class initialization.
	 */
	@BeforeAll
	public static void setUp() {
		BoxRuntime.getInstance( true );
	}

	@DisplayName( "PlaceholderHelper.resolve() should resolve JVM system properties as placeholders" )
	@Test
	public void testResolveWithSystemProperties() {
		String	input		= "Temp directory: ${java.io.tmpdir}";

		String	resolved	= PlaceholderHelper.resolve( input );

		assertThat( resolved ).isEqualTo( "Temp directory: " + System.getProperty( "java.io.tmpdir" ) );
	}

	@DisplayName( "PlaceholderHelper.resolve() should prefer a system property over an env var for bare names" )
	@Test
	public void testSystemPropertyWinsOverEnvVar() {
		// The bare name resolves from the system property (added last to the placeholder map),
		// while the legacy env. prefix still resolves from the environment variable.
		String resolved = PlaceholderHelper.resolve( "${user.home}" );

		assertThat( resolved ).isEqualTo( System.getProperty( "user.home" ) );
	}

	@DisplayName( "PlaceholderHelper.resolve() should resolve placeholders in the input string with no case sensitivity" )
	@Test
	public void testResolveWithValidPlaceholders() {
		String	input		= "User home directory: ${boxlang-HOME}, Temp directory: ${java-temp}";
		String	expected	= "User home directory: " + System.getProperty( "user.home" ) + File.separator + ".boxlang, Temp directory: "
		    + System.getProperty( "java.io.tmpdir" );

		String	resolved	= PlaceholderHelper.resolve( input );

		assertThat( resolved ).isEqualTo( expected );
	}

	@DisplayName( "PlaceholderHelper.resolve() replaces unknown placeholders with an empty string" )
	@Test
	public void testResolveWithUnknownPlaceholder() {
		String	input		= "Unknown placeholder: ${unknown-placeholder}";
		String	expected	= "Unknown placeholder: ";

		String	resolved	= PlaceholderHelper.resolve( input );

		assertThat( resolved ).isEqualTo( expected );
	}

	@DisplayName( "PlaceholderHelper.resolvePreservingUnresolved() leaves unknown placeholders intact" )
	@Test
	public void testResolvePreservingUnresolved() {
		String	input		= "Unknown placeholder: ${unknown-placeholder}";
		String	expected	= "Unknown placeholder: ${unknown-placeholder}";

		String	resolved	= PlaceholderHelper.resolvePreservingUnresolved( input, PlaceholderHelper.getPlaceholderMap() );

		assertThat( resolved ).isEqualTo( expected );
	}

	@DisplayName( "PlaceholderHelper.resolve() replaces a missing placeholder and an empty default with an empty string" )
	@Test
	public void testResolveWithEmptyDefault() {
		IStruct map = Struct.of( "present", "value" );

		assertThat( PlaceholderHelper.resolve( "before${missing}after", map ) ).isEqualTo( "beforeafter" );
		assertThat( PlaceholderHelper.resolve( "before${missing:}after", map ) ).isEqualTo( "beforeafter" );
		assertThat( PlaceholderHelper.resolve( "before${present:}after", map ) ).isEqualTo( "beforevalueafter" );
		assertThat( PlaceholderHelper.resolve( "before${missing:}after${missing}end", map ) ).isEqualTo( "beforeafterend" );
	}

	@DisplayName( "PlaceholderHelper.resolve() uses a default only when the placeholder has no value" )
	@Test
	public void testResolveWithDefaultValue() {
		IStruct map = Struct.of( "present", "value", "blank", "" );

		assertThat( PlaceholderHelper.resolve( "${missing:fallback}", map ) ).isEqualTo( "fallback" );
		assertThat( PlaceholderHelper.resolve( "${present:fallback}", map ) ).isEqualTo( "value" );
		// A default may itself contain colons
		assertThat( PlaceholderHelper.resolve( "${missing:a:b}", map ) ).isEqualTo( "a:b" );
		// An empty value wins over the default
		assertThat( PlaceholderHelper.resolve( "${blank:fallback}", map ) ).isEqualTo( "" );
	}

	@DisplayName( "PlaceholderHelper.resolvePreservingUnresolved() leaves a missing placeholder and an empty default intact" )
	@Test
	public void testResolvePreservingUnresolvedMissing() {
		IStruct map = Struct.of( "present", "value" );

		assertThat( PlaceholderHelper.resolvePreservingUnresolved( "before${missing}after", map ) ).isEqualTo( "before${missing}after" );
		assertThat( PlaceholderHelper.resolvePreservingUnresolved( "before${missing:}after", map ) ).isEqualTo( "before${missing:}after" );
		// An explicit default is still honoured, and a present value still wins
		assertThat( PlaceholderHelper.resolvePreservingUnresolved( "${missing:fallback}", map ) ).isEqualTo( "fallback" );
		assertThat( PlaceholderHelper.resolvePreservingUnresolved( "${present:fallback}", map ) ).isEqualTo( "value" );
	}

	@DisplayName( "PlaceholderHelper.resolvePreservingUnresolved() decrypts each replacement value" )
	@Test
	public void testResolvePreservingUnresolvedWithDecryptor() {
		// Mirrors ConfigSecretUtil.decryptIfEncrypted: transform the values it understands and
		// hand everything else back untouched, which keeps unresolved placeholders intact.
		IStruct	map			= Struct.of( "present", "value", "encrypted", "bxsecret:value" );

		String	resolved	= PlaceholderHelper.resolvePreservingUnresolved(
		    "${encrypted}/${present}/${missing}",
		    map,
		    value -> value.startsWith( "bxsecret:" ) ? value.substring( "bxsecret:".length() ) : value );

		assertThat( resolved ).isEqualTo( "value/value/${missing}" );
	}

	@DisplayName( "PlaceholderHelper.resolve() should not resolve placeholders with invalid syntax" )
	@Test
	public void testResolveWithMixedPlaceholders() {
		String	input		= "User home directory: ${boxlang-home}, Unknown placeholder: ${unknown-placeholder}";
		String	expected	= "User home directory: " + System.getProperty( "user.home" ) + File.separator + ".boxlang"
		    + ", Unknown placeholder: ";

		String	resolved	= PlaceholderHelper.resolve( input );
		assertThat( resolved ).isEqualTo( expected );
	}

	@DisplayName( "PlaceholderHelper.resolve() should not resolve placeholders with invalid syntax" )
	@Test
	public void testResolveWithEmptyInput() {
		String	input		= "";
		String	expected	= "";

		String	resolved	= PlaceholderHelper.resolve( input );

		assertThat( resolved ).isEqualTo( expected );
	}

	@DisplayName( "Placeholder can replace with a custom map" )
	@Test
	public void testResolveWithCustomMap() {
		String				input		= "User home directory: ${test1}, Temp directory: ${test2} and ${test3}";
		String				expected	= "User home directory: test, Temp directory: love and ";
		Map<String, String>	map			= Map.of( "test1", "test", "test2", "love" );

		String				resolved	= PlaceholderHelper.resolve( input, map );

		assertThat( resolved ).isEqualTo( expected );
	}

	@DisplayName( "Placeholder can replace with a custom map and default values" )
	@Test
	public void testResolveWithCustomMapAndDefaultValues() {
		String				input		= "User home directory: ${test1}, Temp directory: ${test2} and ${test3:awesome}";
		String				expected	= "User home directory: test, Temp directory: love and awesome";
		Map<String, String>	map			= Map.of( "test1", "test", "test2", "love" );

		String				resolved	= PlaceholderHelper.resolve( input, map );

		assertThat( resolved ).isEqualTo( expected );
	}

	@DisplayName( "resolveAll() replaces missing values with an empty string in struct keys, arrays and nested structs" )
	@Test
	public void testResolveAllMissingValues() {
		IStruct	input		= Struct.of(
		    "missing", "before${missing}after",
		    "emptyDefault", "${missing:}",
		    "emptyDefaultWithValue", "${present:}",
		    "default", "${missing:fallback}",
		    "nested", Array.of( "${missing}", "${present}" ),
		    "deep", Struct.of( "inner", "${missing}" ),
		    "${keyMissing}", "value"
		);
		IStruct	map			= Struct.of( "present", "value" );

		IStruct	resolved	= PlaceholderHelper.resolveAll( input, map, null );

		assertThat( resolved.get( "missing" ) ).isEqualTo( "beforeafter" );
		assertThat( resolved.get( "emptyDefault" ) ).isEqualTo( "" );
		assertThat( resolved.get( "emptyDefaultWithValue" ) ).isEqualTo( "value" );
		assertThat( resolved.get( "default" ) ).isEqualTo( "fallback" );
		assertThat( ( Array ) resolved.get( "nested" ) ).containsExactly( "", "value" ).inOrder();
		assertThat( ( ( IStruct ) resolved.get( "deep" ) ).get( "inner" ) ).isEqualTo( "" );
		assertThat( resolved.get( "" ) ).isEqualTo( "value" );
	}

	@DisplayName( "Placeholder can replace more than one placeholder of the same name" )
	@Test
	public void testResolveMultiple() {
		String				input		= "foo ${brad} bar ${brad} baz ${brad} bum";
		String				expected	= "foo wood bar wood baz wood bum";
		Map<String, String>	map			= Map.of( "brad", "wood" );

		String				resolved	= PlaceholderHelper.resolve( input, map );

		assertThat( resolved ).isEqualTo( expected );
	}

	@DisplayName( "Placeholder can recursively replace" )
	@Test
	public void testResolveRecursive() {
		IStruct	input		= Struct.of(
		    "foo", "${brad}",
		    "bar", Struct.of( "baz", "${jon}" ),
		    "bum", Array.of( "${luis}", "${brad}" ),
		    "nested ${brad}", Struct.of( "${luis}", "Cool" )
		);
		IStruct	map			= Struct.of( "brad", "wood", "luis", "majano", "jon", "clausen" );

		IStruct	resolved	= PlaceholderHelper.resolveAll( input, map );

		assertThat( resolved.get( "foo" ) ).isEqualTo( "wood" );
		assertThat( ( ( IStruct ) resolved.get( "bar" ) ).get( "baz" ) ).isEqualTo( "clausen" );
		assertThat( resolved.get( "bum" ) ).isInstanceOf( Array.class );
		Array bumArray = ( Array ) resolved.get( "bum" );
		assertThat( bumArray.get( 0 ) ).isEqualTo( "majano" );
		assertThat( bumArray.get( 1 ) ).isEqualTo( "wood" );
		assertThat( ( ( IStruct ) resolved.get( "nested wood" ) ).get( "majano" ) ).isEqualTo( "Cool" );

	}

	@DisplayName( "Placeholder recursion supports standard Maps and Lists" )
	@Test
	public void testResolveRecursiveJavaCollections() {
		Map<String, Object> nested = new LinkedHashMap<>();
		nested.put( "${name}", "${value}" );
		Map<String, Object> input = new LinkedHashMap<>();
		input.put( "nested", nested );
		input.put( "values", new ArrayList<>( java.util.List.of( "${value}" ) ) );

		PlaceholderHelper.resolveAll( input, Struct.of( "name", "secret", "value", "resolved" ) );

		assertThat( ( ( Map<?, ?> ) input.get( "nested" ) ).get( "secret" ) ).isEqualTo( "resolved" );
		assertThat( ( ( java.util.List<?> ) input.get( "values" ) ).get( 0 ) ).isEqualTo( "resolved" );
	}

}
