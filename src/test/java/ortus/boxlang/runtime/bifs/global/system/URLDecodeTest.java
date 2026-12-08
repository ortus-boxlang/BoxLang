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

package ortus.boxlang.runtime.bifs.global.system;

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

public class URLDecodeTest {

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

	@DisplayName( "It can decode an encoded string" )
	@Test
	public void testDecode() {
		instance.executeSource(
		    """
		    result = URLDecode( "my%20param%20with%20spaces" )
		    """,
		    context );

		assertThat( variables.get( result ) ).isEqualTo( "my param with spaces" );
	}

	@DisplayName( "It decodes a plus sign as a space" )
	@Test
	public void testPlusDecodesToSpace() {
		instance.executeSource(
		    """
		    result = URLDecode( "my+param+with+spaces" )
		    """,
		    context );

		assertThat( variables.get( result ) ).isEqualTo( "my param with spaces" );
	}

	@DisplayName( "It can decode using a non-default charset" )
	@Test
	public void testCharset() {
		instance.executeSource(
		    """
		    result = URLDecode( "%E9", "ISO-8859-1" )
		    """,
		    context );

		assertThat( variables.get( result ) ).isEqualTo( "é" );
	}

	@DisplayName( "It can be used as a member method" )
	@Test
	public void testMemberMethod() {
		instance.executeSource(
		    """
		    result = "my%20param%20with%20spaces".urlDecode()
		    """,
		    context );

		assertThat( variables.get( result ) ).isEqualTo( "my param with spaces" );
	}

	@DisplayName( "It can be used as a member method with a charset" )
	@Test
	public void testMemberMethodWithCharset() {
		instance.executeSource(
		    """
		    result = "%E9".urlDecode( "ISO-8859-1" )
		    """,
		    context );

		assertThat( variables.get( result ) ).isEqualTo( "é" );
	}

}
