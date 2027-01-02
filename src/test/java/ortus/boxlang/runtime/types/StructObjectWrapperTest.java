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
package ortus.boxlang.runtime.types;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import TestCases.interop.GetterSideEffects;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.types.exceptions.KeyNotFoundException;
import ortus.boxlang.runtime.types.exceptions.NoFieldException;

/**
 * Verifies the struct view over a Java object: reads touch only the requested key, bulk access gathers
 * everything once into a deduped lowercase key set, writes go to a field or a setter, and keys can never be
 * invented or removed.
 */
public class StructObjectWrapperTest {

	private IBoxContext	context	= new ScriptingRequestBoxContext();

	private Key			name	= Key.of( "name" );

	/**
	 * Reading a key that is a public field returns the field and runs no getter.
	 */
	@DisplayName( "It reads a public field without running getters" )
	@Test
	void testItReadsAPublicFieldWithoutRunningGetters() {
		GetterSideEffects	target	= new GetterSideEffects();
		StructObjectWrapper	view	= new StructObjectWrapper( target, false );

		assertThat( view.get( Key.of( "nameCalls" ) ) ).isEqualTo( 0 );
		assertThat( target.nameCalls ).isEqualTo( 0 );
		assertThat( target.otherCalls ).isEqualTo( 0 );
	}

	/**
	 * Reading a key that is a getter runs only that getter.
	 */
	@DisplayName( "It reads a getter key without running unrelated getters" )
	@Test
	void testItReadsAGetterWithoutRunningUnrelatedGetters() {
		GetterSideEffects	target	= new GetterSideEffects();
		StructObjectWrapper	view	= new StructObjectWrapper( target, false );

		assertThat( view.get( name ) ).isEqualTo( "luis" );
		assertThat( target.nameCalls ).isEqualTo( 1 );
		assertThat( target.otherCalls ).isEqualTo( 0 );
		assertThat( target.valueCalls ).isEqualTo( 0 );
		assertThat( target.nothingCalls ).isEqualTo( 0 );
	}

	/**
	 * The public field wins when a getter of the same name also exists.
	 */
	@DisplayName( "It prefers the field over a getter of the same name" )
	@Test
	void testItPrefersTheFieldOverTheGetter() {
		StructObjectWrapper view = new StructObjectWrapper( new GetterSideEffects(), false );

		assertThat( view.get( Key.of( "dualField" ) ) ).isEqualTo( "field" );
	}

	/**
	 * A getter that only takes arguments is not a key.
	 */
	@DisplayName( "It ignores getters that require arguments" )
	@Test
	void testItIgnoresGettersWithArguments() {
		StructObjectWrapper view = new StructObjectWrapper( new GetterSideEffects(), false );

		assertThat( view.containsKey( Key.of( "sized" ) ) ).isFalse();
		assertThat( view.get( Key.of( "sized" ) ) ).isNull();
	}

	/**
	 * A key that exists but holds null is present, and getRaw keeps the null wrapped.
	 */
	@DisplayName( "It reports a null valued key as present" )
	@Test
	void testItReportsNullValuedKeysAsPresent() {
		GetterSideEffects	target	= new GetterSideEffects();
		StructObjectWrapper	view	= new StructObjectWrapper( target, false );

		assertThat( view.containsKey( Key.of( "nothing" ) ) ).isTrue();
		assertThat( view.get( Key.of( "nothing" ) ) ).isNull();
		assertThat( view.getRaw( Key.of( "nothing" ) ) ).isInstanceOf( NullValue.class );
		// keyExists reads no getter, but each explicit read runs it once
		assertThat( target.nothingCalls ).isEqualTo( 2 );
	}

	/**
	 * A present null key returns null rather than the default, while an absent key returns the default.
	 */
	@DisplayName( "It returns a null value rather than the default for a present null key" )
	@Test
	void testItReturnsNullRatherThanTheDefault() {
		StructObjectWrapper view = new StructObjectWrapper( new GetterSideEffects(), false );

		assertThat( view.getOrDefault( Key.of( "nothing" ), "fallback" ) ).isNull();
		assertThat( view.getOrDefault( Key.of( "missing" ), "fallback" ) ).isEqualTo( "fallback" );
	}

	/**
	 * An unknown key is simply absent, and no getter runs to find that out.
	 */
	@DisplayName( "It reports an unknown key as absent without running getters" )
	@Test
	void testItReportsUnknownKeysAsAbsent() {
		GetterSideEffects	target	= new GetterSideEffects();
		StructObjectWrapper	view	= new StructObjectWrapper( target, false );

		assertThat( view.containsKey( Key.of( "nope" ) ) ).isFalse();
		assertThat( view.get( Key.of( "nope" ) ) ).isNull();
		assertThat( view.getRaw( Key.of( "nope" ) ) ).isNull();
		assertThat( target.nameCalls ).isEqualTo( 0 );
		assertThat( target.otherCalls ).isEqualTo( 0 );
	}

	/**
	 * Dereferencing an unknown key returns null when safe and lists the allowed keys when not.
	 */
	@DisplayName( "It throws for an unknown key unless dereferenced safely" )
	@Test
	void testItThrowsForUnknownKeysWhenNotSafe() {
		StructObjectWrapper		view	= new StructObjectWrapper( new GetterSideEffects(), false );
		KeyNotFoundException	error	= assertThrows( KeyNotFoundException.class, () -> view.dereference( context, Key.of( "nope" ), false ) );

		assertThat( error.getMessage() ).contains( "nope" );
		assertThat( view.dereference( context, Key.of( "nope" ), true ) ).isNull();
	}

	/**
	 * keyExists does not run a getter, but an explicit read surfaces that getter's error.
	 */
	@DisplayName( "It reports a failing getter as existing and surfaces the error on read" )
	@Test
	void testItSurfacesFailingGetterOnlyOnRead() {
		StructObjectWrapper view = new StructObjectWrapper( new GetterSideEffects(), false );

		assertThat( view.containsKey( Key.of( "boom" ) ) ).isTrue();
		assertThrows( RuntimeException.class, () -> view.get( Key.of( "boom" ) ) );
		assertThrows( RuntimeException.class, () -> view.dereference( context, Key.of( "boom" ), true ) );
	}

	/**
	 * Dereference unwraps a null value and returns the value for a real key.
	 */
	@DisplayName( "It dereferences getter keys" )
	@Test
	void testItDereferencesGetterKeys() {
		StructObjectWrapper view = new StructObjectWrapper( new GetterSideEffects(), false );

		assertThat( view.dereference( context, name, false ) ).isEqualTo( "luis" );
		assertThat( view.dereference( context, Key.of( "nothing" ), false ) ).isNull();
	}

	/**
	 * Keys are matched without regard to case.
	 */
	@DisplayName( "It matches keys without case sensitivity" )
	@Test
	void testItMatchesKeysWithoutCase() {
		StructObjectWrapper view = new StructObjectWrapper( new GetterSideEffects(), false );

		assertThat( view.containsKey( "NAME" ) ).isTrue();
		assertThat( view.containsKey( Key.of( "nAmE" ) ) ).isTrue();
		assertThat( view.get( "NAME" ) ).isEqualTo( "luis" );
	}

	/**
	 * Static members of a Class target are keys, and unrelated keys stay absent.
	 */
	@DisplayName( "It exposes the static members of a Class target" )
	@Test
	void testItExposesStaticMembersOfAClass() {
		StructObjectWrapper view = new StructObjectWrapper( java.lang.System.class, false );

		assertThat( view.containsKey( Key.of( "out" ) ) ).isTrue();
		assertThat( view.containsKey( Key.of( "foo" ) ) ).isFalse();
		assertThat( view.get( Key.of( "out" ) ) ).isSameInstanceAs( java.lang.System.out );
	}

	/**
	 * The limited view hides static members, matching the JSON serializer's view.
	 */
	@DisplayName( "It hides static members when limited" )
	@Test
	void testItHidesStaticMembersWhenLimited() {
		StructObjectWrapper view = new StructObjectWrapper( java.lang.System.class, true );

		assertThat( view.containsKey( Key.of( "out" ) ) ).isFalse();
	}

	/**
	 * The limited view hides the getter inherited from Object that the normal view exposes as "class".
	 */
	@DisplayName( "It hides Object getters when limited" )
	@Test
	void testItHidesObjectGettersWhenLimited() {
		StructObjectWrapper	normal	= new StructObjectWrapper( new GetterSideEffects(), false );
		StructObjectWrapper	limited	= new StructObjectWrapper( new GetterSideEffects(), true );

		assertThat( normal.containsKey( Key.of( "class" ) ) ).isTrue();
		assertThat( limited.containsKey( Key.of( "class" ) ) ).isFalse();
	}

	/**
	 * Writes go to the public field when one exists.
	 */
	@DisplayName( "It writes a key by assigning the field" )
	@Test
	void testItWritesAField() {
		GetterSideEffects	target	= new GetterSideEffects();
		StructObjectWrapper	view	= new StructObjectWrapper( target, false );

		assertThat( view.put( Key.of( "dualField" ), "changed" ) ).isEqualTo( "field" );
		assertThat( target.dualField ).isEqualTo( "changed" );
		assertThat( view.get( Key.of( "dualField" ) ) ).isEqualTo( "changed" );
	}

	/**
	 * Writes call the setter when there is no public field.
	 */
	@DisplayName( "It writes a key by calling the setter when there is no field" )
	@Test
	void testItWritesViaSetter() {
		GetterSideEffects	target	= new GetterSideEffects();
		StructObjectWrapper	view	= new StructObjectWrapper( target, false );

		assertThat( view.put( Key.of( "setterValue" ), "written" ) ).isEqualTo( "start" );
		assertThat( target.setterCalls ).isEqualTo( 1 );
		assertThat( target.getSetterValue() ).isEqualTo( "written" );
		assertThat( view.get( Key.of( "setterValue" ) ) ).isEqualTo( "written" );
	}

	/**
	 * Assign reports the value it assigned and reaches the object.
	 */
	@DisplayName( "It assigns a key through the wrapper" )
	@Test
	void testItAssignsKeys() {
		GetterSideEffects	target	= new GetterSideEffects();
		StructObjectWrapper	view	= new StructObjectWrapper( target, false );

		assertThat( view.assign( context, Key.of( "setterValue" ), "assigned" ) ).isEqualTo( "assigned" );
		assertThat( target.getSetterValue() ).isEqualTo( "assigned" );
	}

	/**
	 * putIfAbsent writes only when the key is absent.
	 */
	@DisplayName( "It writes through putIfAbsent only for absent keys" )
	@Test
	void testItWritesThroughPutIfAbsent() {
		GetterSideEffects	target	= new GetterSideEffects();
		StructObjectWrapper	view	= new StructObjectWrapper( target, false );

		assertThat( view.putIfAbsent( Key.of( "setterValue" ), "ignored" ) ).isEqualTo( "start" );
		assertThat( target.setterCalls ).isEqualTo( 0 );
	}

	/**
	 * Writing an unknown key is rejected with the key name, the object, and the available keys.
	 */
	@DisplayName( "It rejects writes to unknown keys with a useful message" )
	@Test
	void testItRejectsWritesToUnknownKeys() {
		StructObjectWrapper	view	= new StructObjectWrapper( new GetterSideEffects(), false );
		NoFieldException	error	= assertThrows( NoFieldException.class, () -> view.put( Key.of( "nope" ), "value" ) );

		assertThat( error.getMessage() ).contains( "nope" );
		assertThat( error.getMessage() ).contains( "GetterSideEffects" );
		assertThat( error.getMessage() ).contains( "namecalls" );
	}

	/**
	 * Keys cannot be removed from a Java object.
	 */
	@DisplayName( "It rejects removing and clearing keys" )
	@Test
	void testItRejectsRemovingKeys() {
		StructObjectWrapper view = new StructObjectWrapper( new GetterSideEffects(), false );

		assertThat( assertThrows( BoxRuntimeException.class, () -> view.remove( name ) ).getMessage() ).contains( "cannot be removed" );
		assertThat( assertThrows( BoxRuntimeException.class, () -> view.clear() ).getMessage() ).contains( "cannot be removed" );
	}

	/**
	 * Bulk access gathers the object once, exposes deduped lowercase keys, and answers later reads from the
	 * gathered view instead of the live object.
	 */
	@DisplayName( "It gathers every key once and answers later reads from the gathered view" )
	@Test
	void testItGathersOnceAndAnswersFromTheGatheredView() {
		GetterSideEffects	target	= new GetterSideEffects();
		StructObjectWrapper	view	= new StructObjectWrapper( target, false );

		Set<Key>			keys	= view.keySet();

		assertThat( keys ).containsAtLeast( Key.of( "name" ), Key.of( "other" ), Key.of( "dualField" ) );
		assertThat( keys ).containsAtLeast( Key.of( "namecalls" ), Key.of( "othercalls" ) );
		// One entry per key, deduped without case, and every key name lowercased
		assertThat( keys.stream().map( key -> key.getName().toLowerCase() ).distinct().count() ).isEqualTo( keys.size() );
		assertThat( keys.stream().allMatch( key -> key.getName().equals( key.getName().toLowerCase() ) ) ).isTrue();
		// Each getter ran exactly once to build the view
		assertThat( target.nameCalls ).isEqualTo( 1 );
		assertThat( target.otherCalls ).isEqualTo( 1 );

		// Later reads answer from the gathered view, so the getter does not run again
		target.getOther();
		assertThat( target.otherCalls ).isEqualTo( 2 );
		assertThat( view.get( Key.of( "other" ) ) ).isEqualTo( "other" );
		assertThat( target.otherCalls ).isEqualTo( 2 );
	}

	/**
	 * size, isEmpty, values, entrySet, getWrapped and getType work off the gathered view.
	 */
	@DisplayName( "It supports the bulk map operations" )
	@Test
	void testItSupportsBulkOperations() {
		StructObjectWrapper view = new StructObjectWrapper( new GetterSideEffects(), false );

		assertThat( view.isEmpty() ).isFalse();
		assertThat( view.size() ).isEqualTo( view.keySet().size() );
		assertThat( view.values() ).isNotEmpty();
		assertThat( view.entrySet() ).isNotEmpty();
		assertThat( view.getKeys() ).containsExactlyElementsIn( view.keySet() );
		assertThat( view.getKeysAsStrings() ).contains( "name" );
		assertThat( view.getWrapped() ).isNotEmpty();
		assertThat( view.getType() ).isEqualTo( Struct.TYPES.DEFAULT );
		assertThat( view.isCaseSensitive() ).isFalse();
		assertThat( view.isSoftReferenced() ).isFalse();
		assertThat( view.getBoxMeta() ).isNotNull();
		assertThat( view.asString() ).isNotEmpty();
		assertThat( view.toString() ).isNotEmpty();
		assertThat( view.containsValue( "luis" ) ).isTrue();
		assertThat( view.equals( "not a struct" ) ).isFalse();
	}

	/**
	 * The gathered view always agrees with the single key view, including for a key that has both a field
	 * and a getter.
	 */
	@DisplayName( "It keeps the gathered view in step with single key reads and writes" )
	@Test
	void testItKeepsTheGatheredViewInStep() {
		GetterSideEffects	target	= new GetterSideEffects();
		StructObjectWrapper	view	= new StructObjectWrapper( target, false );

		assertThat( view.size() ).isGreaterThan( 0 );
		assertThat( view.get( Key.of( "dualField" ) ) ).isEqualTo( "field" );

		view.put( Key.of( "dualField" ), "after" );
		assertThat( target.dualField ).isEqualTo( "after" );
		assertThat( view.get( Key.of( "dualField" ) ) ).isEqualTo( "after" );
	}

	/**
	 * Member functions of a struct are still reachable on the view.
	 */
	@DisplayName( "It supports struct member functions" )
	@Test
	void testItSupportsStructMemberFunctions() {
		StructObjectWrapper view = new StructObjectWrapper( new GetterSideEffects(), false );

		assertThat( view.dereferenceAndInvoke( context, Key.of( "keyExists" ), new Object[] { "name" }, false ) ).isEqualTo( true );
		assertThat( view.getFunctionContextThisClassForInvoke( context ) ).isNull();
		assertThat( view.getFunctionContextThisStaticClassForInvoke( context ) ).isNull();
		assertThat( view.getFunctionContextThisInterfaceForInvoke() ).isNull();
	}
}
