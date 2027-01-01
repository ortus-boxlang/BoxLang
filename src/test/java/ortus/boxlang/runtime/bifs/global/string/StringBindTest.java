/**
 * [BoxLang]
 *
 * Copyright [2023] [Ortus Solutions, Corp]
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the
 * License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS"
 * BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the specific language
 * governing permissions and limitations under the License.
 */
package ortus.boxlang.runtime.bifs.global.string;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.AfterAll;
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

public class StringBindTest {

	static BoxRuntime	instance;
	IBoxContext			context;
	IScope				variables;
	static Key			result	= new Key( "result" );

	@BeforeAll
	public static void setUp() {
		instance = BoxRuntime.getInstance( true );
	}

	@AfterAll
	public static void teardown() {

	}

	@BeforeEach
	public void setupEach() {
		context		= new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		variables	= context.getScopeNearby( VariablesScope.name );
	}

	@DisplayName( "It can do string binding using the bif" )
	@Test
	public void testItCanDoStringBinding() {
		instance.executeSource(
		    """
		    result = stringBind("Hello ${name}", { name: "World" });
		    """, context );

		assertThat( variables.get( result ) ).isEqualTo( "Hello World" );
	}

	@DisplayName( "It can do string binding using the bif with multiple placeholders" )
	@Test
	public void testItCanDoStringBindingWithMultiplePlaceholders() {
		instance.executeSource(
		    """
		    result = stringBind("Hello ${name}, ${greeting}", { name: "World", greeting: "Good Morning" });
		    """, context );

		assertThat( variables.get( result ) ).isEqualTo( "Hello World, Good Morning" );
	}

	@DisplayName( "String binding leaves missing placeholders unchanged" )
	@Test
	public void testMissingPlaceholderIsUnchanged() {
		instance.executeSource(
		    """
		    result = stringBind("Hello ${name}", {});
		    """, context );

		assertThat( variables.get( result ) ).isEqualTo( "Hello ${name}" );
	}

	@DisplayName( "String binding only replaces found patterns, including an empty default syntax" )
	@Test
	public void testStringBindingOnlyReplacesFoundPatterns() {
		instance.executeSource(
		    """
		    result = stringBind("x${missing}y${present}z${empty:}w", { present: "P" });
		    """, context );

		assertThat( variables.get( result ) ).isEqualTo( "x${missing}yPz${empty:}w" );
	}

	@DisplayName( "String binding still honours an explicit default while leaving missing keys literal" )
	@Test
	public void testStringBindingHonoursExplicitDefault() {
		instance.executeSource(
		    """
		    result = stringBind("a${missing}b${missing:fallback}c", {});
		    """, context );

		assertThat( variables.get( result ) ).isEqualTo( "a${missing}bfallbackc" );
	}

	@DisplayName( "String binding leaves a missing placeholder unchanged via the member function" )
	@Test
	public void testMemberFunctionLeavesMissingPlaceholderUnchanged() {
		instance.executeSource(
		    """
		    value = "Hello ${name}";
		    result = value.bind({});
		    """, context );

		assertThat( variables.get( result ) ).isEqualTo( "Hello ${name}" );
	}

	@DisplayName( "It can do a string binding using the member function" )
	@Test
	public void testItCanDoStringBindingUsingMemberFunction() {
		instance.executeSource(
		    """
		    value = "Hello ${name}";
		    result = value.bind({ name: "World" });
		    """, context );

		assertThat( variables.get( result ) ).isEqualTo( "Hello World" );
	}

}
