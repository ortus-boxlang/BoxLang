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
package ortus.boxlang.runtime.dynamic.casters;

import static com.google.common.truth.Truth.assertThat;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import TestCases.interop.GetterSideEffects;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.StructObjectWrapper;

public class StructCasterTest {

	@DisplayName( "It can cast a BL Struct to a Struct" )
	@Test
	void testItCanCastStruct() {
		assertThat( StructCaster.cast( new Struct() ) instanceof IStruct ).isTrue();
	}

	@DisplayName( "It can cast arguments scope to a Struct" )
	@Test
	void testItCanCastArgumentsScope() {
		assertThat( StructCaster.cast( new ArgumentsScope() ) instanceof IStruct ).isTrue();
	}

	@DisplayName( "It can cast a Java Map to a Struct" )
	@Test
	void testItCanCastMap() {
		assertThat( StructCaster.cast( new HashMap<Object, Object>() ) instanceof IStruct ).isTrue();

		// Unmodifiable
		assertThat( StructCaster.cast( Map.of() ) instanceof IStruct ).isTrue();
		assertThat( StructCaster.cast( Map.copyOf( Map.of() ) ) instanceof IStruct ).isTrue();

		// unmodifable Collection
		Map<String, String> modifiableMap = new HashMap<>();
		modifiableMap.put( "key1", "value1" );
		modifiableMap.put( "key2", "value2" );

		Map<String, String> unmodifiableMap = Collections.unmodifiableMap( modifiableMap );

		assertThat( StructCaster.cast( unmodifiableMap ) instanceof IStruct ).isTrue();

	}

	@DisplayName( "It can cast a POJO to a Struct" )
	@Test
	void testItCanCastPOJO() {
		Object	obj		= new myObject();
		IStruct	casted	= StructCasterLoose.cast( obj );
		assertThat( casted ).containsKey( Key._NAME );
		assertThat( casted.getAsString( Key._NAME ) ).isEqualTo( "Brad" );

		assertThat( casted ).containsKey( Key.of( "age" ) );
		assertThat( casted.getAsInteger( Key.of( "age" ) ) ).isEqualTo( 45 );

	}

	@DisplayName( "It casts a POJO to a struct view that reads only the requested key" )
	@Test
	void testItCastsAPojoToALiveView() {
		GetterSideEffects	target	= new GetterSideEffects();
		IStruct				casted	= StructCasterLoose.cast( target );

		assertThat( casted ).isInstanceOf( StructObjectWrapper.class );
		assertThat( casted.containsKey( Key.of( "name" ) ) ).isTrue();
		assertThat( casted.containsKey( Key.of( "nope" ) ) ).isFalse();

		// Reading one key must not run the other getters
		assertThat( casted.get( Key.of( "name" ) ) ).isEqualTo( "luis" );
		assertThat( target.nameCalls ).isEqualTo( 1 );
		assertThat( target.otherCalls ).isEqualTo( 0 );
		assertThat( target.valueCalls ).isEqualTo( 0 );
	}

	@DisplayName( "It keeps the same struct view behavior for a Throwable, which gathers eagerly" )
	@Test
	void testItStillGathersThrowables() {
		IStruct casted = StructCasterLoose.cast( new RuntimeException( "boom" ) );

		assertThat( casted ).isNotInstanceOf( StructObjectWrapper.class );
		assertThat( casted.containsKey( Key.of( "message" ) ) ).isTrue();
	}

	public static class myObject {

		public String	name	= "Brad";
		public Integer	age		= 45;
	};

}
