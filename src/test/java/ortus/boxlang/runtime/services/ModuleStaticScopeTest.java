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
package ortus.boxlang.runtime.services;

import static com.google.common.truth.Truth.assertThat;

import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.modules.ModuleRecord;
import ortus.boxlang.runtime.runnables.IClassRunnable;
import ortus.boxlang.runtime.scopes.IScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.scopes.VariablesScope;

/**
 * Tests that a class inside a module has one static scope, whatever name is used to reach it.
 */
class ModuleStaticScopeTest {

	/** The runtime under test. */
	BoxRuntime			runtime;

	/** The module service of the runtime under test. */
	ModuleService		service;

	/** The request context each test runs its script in. */
	IBoxContext			context;

	/** The variables scope of {@link #context}, where the scripts leave their results. */
	IScope				variables;

	/**
	 * Folder that holds the {@code staticScopeModule} fixture. It is deliberately not normalized (it keeps a
	 * {@code ./} segment), like a {@code modulesDirectory} of {@code ./modules} in {@code boxlang.json}.
	 */
	static final Path	STATIC_MODULES	= Paths.get( "src/test/resources/./static-modules" ).toAbsolutePath();

	/** The name of the fixture module. */
	static final Key	MODULE			= Key.of( "staticScopeModule" );

	/**
	 * Registers and activates the fixture module and creates a fresh request context.
	 */
	@BeforeEach
	void setup() {
		this.runtime	= BoxRuntime.getInstance( true );
		this.service	= this.runtime.getModuleService();
		this.service.buildRegistryFromPath( STATIC_MODULES );
		this.service.register( MODULE );
		this.service.activate( MODULE );
		this.context	= new ScriptingRequestBoxContext( this.runtime.getRuntimeContext() );
		this.variables	= this.context.getScopeNearby( VariablesScope.name );
	}

	/**
	 * Unloads the fixture module and removes its mappings so other tests do not see it.
	 */
	@AfterEach
	void teardown() {
		ModuleRecord record = this.service.getModuleRecord( MODULE );
		if ( record == null ) {
			return;
		}
		try {
			this.service.unload( MODULE, true );
		} catch ( Exception ignored ) {
			// Best effort: nothing to unload if activation failed
		}
		try {
			this.runtime.getConfiguration().unregisterMapping( record.mapping );
			this.runtime.getConfiguration().unregisterMapping( record.publicMapping );
		} catch ( Exception ignored ) {
			// Best effort: the mappings may never have been registered
		}
		this.service.getRegistry().remove( MODULE );
	}

	/**
	 * Verifies that writes through the short class name ({@code Counter::count}) inside a module class
	 * are seen through the full module name ({@code bxModules.staticScopeModule.core.Counter::count})
	 * and through {@code static.count}. Before the fix, with a module path that was not normalized, the
	 * full name and the short name put the class in two class pools, so it was loaded twice with two static
	 * scopes and the full-name read stayed at 0 after two bumps.
	 */
	@DisplayName( "A module class reached by its short name and its full name shares one static scope" )
	@Test
	void testShortAndFullNameShareStaticScope() {
		this.runtime.executeSource(
		    """
		    first      = bxModules.staticScopeModule.core.Counter::bumpByShortName();
		    second     = bxModules.staticScopeModule.core.Counter::bumpByShortName();
		    readFull   = bxModules.staticScopeModule.core.Counter::count;
		    byStatic   = bxModules.staticScopeModule.core.Counter::bumpByStatic();
		    readFull2  = bxModules.staticScopeModule.core.Counter::count;
		    """,
		    this.context, BoxSourceType.BOXSCRIPT );

		assertThat( this.variables.get( Key.of( "first" ) ) ).isEqualTo( 1 );
		assertThat( this.variables.get( Key.of( "second" ) ) ).isEqualTo( 2 );
		assertThat( this.variables.get( Key.of( "readFull" ) ) ).isEqualTo( 2 );
		assertThat( this.variables.get( Key.of( "byStatic" ) ) ).isEqualTo( 3 );
		assertThat( this.variables.get( Key.of( "readFull2" ) ) ).isEqualTo( 3 );
	}

	/**
	 * Verifies that an instance created by the short name inside the module ({@code new Counter()}) and one created by
	 * the full module name from outside are instances of the same Java class, and both report the full module name in
	 * their metadata (BL-2872).
	 */
	@DisplayName( "new by short name inside a module and by full name outside give the same class" )
	@Test
	void testNewByShortAndFullNameGiveSameClass() {
		this.runtime.executeSource(
		    """
		    byFull      = new bxModules.staticScopeModule.core.Counter();
		    byShort     = bxModules.staticScopeModule.core.Counter::makeByShortName();
		    nameFull    = getMetadata( byFull ).name;
		    nameShort   = getMetadata( byShort ).name;
		    """,
		    this.context, BoxSourceType.BOXSCRIPT );

		IClassRunnable	byFull	= ( IClassRunnable ) this.variables.get( Key.of( "byFull" ) );
		IClassRunnable	byShort	= ( IClassRunnable ) this.variables.get( Key.of( "byShort" ) );

		assertThat( byShort.getClass() ).isSameInstanceAs( byFull.getClass() );
		assertThat( this.variables.getAsString( Key.of( "nameShort" ) ) ).isEqualTo( this.variables.getAsString( Key.of( "nameFull" ) ) );
		assertThat( this.variables.getAsString( Key.of( "nameFull" ) ) ).isEqualTo( "bxModules.staticScopeModule.core.Counter" );
	}

}
