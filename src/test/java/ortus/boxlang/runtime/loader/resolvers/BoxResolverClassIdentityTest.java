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
package ortus.boxlang.runtime.loader.resolvers;

import static com.google.common.truth.Truth.assertThat;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.runnables.IClassRunnable;
import ortus.boxlang.runtime.scopes.IScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.scopes.VariablesScope;
import ortus.boxlang.runtime.types.IStruct;

/**
 * Tests which names of a BoxLang class lead to one Java class and which lead to two (BL-2872).
 * <p>
 * The compiled bytecode keeps the name and mapping a class was reached through, and classes are pooled by
 * mapping directory. So:
 * <ul>
 * <li>one mapping, however its directory is spelled ({@code ./}, {@code ..}, trailing slash), and whether the class is
 * reached by its full name or by its short name, must give one class with one static scope;</li>
 * <li>two mappings with different names on the same directory must still give two classes, each keeping the name it
 * was reached through, with its own static scope.</li>
 * </ul>
 */
class BoxResolverClassIdentityTest {

	/** The folder that holds the {@code Baz.bx} and {@code MakeByShortName.bxs} fixtures, normalized. */
	static final Path	FIXTURES	= Paths.get( "src/test/resources/class-mapping-identity" ).toAbsolutePath().normalize();

	/** The runtime under test. */
	BoxRuntime			runtime;

	/** The request context each test runs its script in. */
	IBoxContext			context;

	/** The variables scope of {@link #context}, where the scripts leave their results. */
	IScope				variables;

	/** The mapping names a test registered, so {@link #teardown()} can remove them. */
	List<String>		mappings	= new ArrayList<>();

	/**
	 * Gets the runtime and creates a fresh request context.
	 */
	@BeforeEach
	void setup() {
		this.runtime	= BoxRuntime.getInstance( true );
		this.context	= new ScriptingRequestBoxContext( this.runtime.getRuntimeContext() );
		this.variables	= this.context.getScopeNearby( VariablesScope.name );
	}

	/**
	 * Removes the mappings the test registered.
	 */
	@AfterEach
	void teardown() {
		this.mappings.forEach( name -> this.runtime.getConfiguration().unregisterMapping( name ) );
		this.mappings.clear();
	}

	/**
	 * Verifies that one mapping, whatever the spelling of its directory, gives one class: the full name
	 * ({@code mapping.Baz}) and the short name used from a template in the same folder ({@code Baz}) reach the same Java
	 * class and share one static scope. Before BL-2872 a directory that was not normalized put the two names in two class
	 * pools, so the class was loaded twice with two static scopes.
	 *
	 * @param spelling How the mapping directory is written, relative to the fixtures folder
	 */
	@DisplayName( "One mapping, any directory spelling: full and short name give one class and one static scope" )
	@ParameterizedTest
	@ValueSource( strings = { "", "/", "/./", "/../class-mapping-identity" } )
	void testOneMappingGivesOneClass( String spelling ) {
		// A mapping name per spelling, so each run compiles its own class and starts its counter at zero
		String mapping = "/bl2872Same" + this.mappings.size() + Math.abs( spelling.hashCode() );
		register( mapping, FIXTURES.toString() + spelling );
		String dotted = mapping.substring( 1 );

		this.runtime.executeSource(
		    """
		    fullBaz   = new %1$s.Baz();
		    fullBump  = %1$s.Baz::bump();
		    include "%2$s/MakeByShortName.bxs";
		    fullRead  = %1$s.Baz::count;
		    """.formatted( dotted, mapping ),
		    this.context, BoxSourceType.BOXSCRIPT );

		IClassRunnable	fullBaz		= ( IClassRunnable ) this.variables.get( Key.of( "fullBaz" ) );
		IClassRunnable	shortBaz	= ( IClassRunnable ) this.variables.get( Key.of( "shortBaz" ) );

		assertThat( shortBaz.getClass() ).isSameInstanceAs( fullBaz.getClass() );
		assertThat( this.variables.get( Key.of( "fullBump" ) ) ).isEqualTo( 1 );
		assertThat( this.variables.get( Key.of( "shortBump" ) ) ).isEqualTo( 2 );
		assertThat( this.variables.get( Key.of( "fullRead" ) ) ).isEqualTo( 2 );
	}

	/**
	 * Verifies that two mappings with different names on the same directory still give two classes, as they did before
	 * BL-2872: each keeps the name it was reached through in its metadata and has its own static scope. The second
	 * mapping is spelled with a {@code ./} segment, so after normalization both share a class pool, which must not merge
	 * the two classes.
	 */
	@DisplayName( "Two mapping names on one directory still give two classes with their own names and statics" )
	@Test
	void testTwoMappingNamesGiveTwoClasses() {
		register( "/bl2872MapA", FIXTURES.toString() );
		register( "/bl2872MapB", FIXTURES.getParent().toString() + "/./class-mapping-identity" );

		this.runtime.executeSource(
		    """
		    bazA   = new bl2872MapA.Baz();
		    bazB   = new bl2872MapB.Baz();
		    bl2872MapA.Baz::bump();
		    bumpA  = bl2872MapA.Baz::bump();
		    bumpB  = bl2872MapB.Baz::bump();
		    nameA  = getMetadata( bazA ).name;
		    nameB  = getMetadata( bazB ).name;
		    """,
		    this.context, BoxSourceType.BOXSCRIPT );

		IClassRunnable	bazA	= ( IClassRunnable ) this.variables.get( Key.of( "bazA" ) );
		IClassRunnable	bazB	= ( IClassRunnable ) this.variables.get( Key.of( "bazB" ) );

		assertThat( bazB.getClass() ).isNotSameInstanceAs( bazA.getClass() );
		assertThat( this.variables.get( Key.of( "bumpA" ) ) ).isEqualTo( 2 );
		assertThat( this.variables.get( Key.of( "bumpB" ) ) ).isEqualTo( 1 );
		assertThat( this.variables.getAsString( Key.of( "nameA" ) ) ).isEqualTo( "bl2872MapA.Baz" );
		assertThat( this.variables.getAsString( Key.of( "nameB" ) ) ).isEqualTo( "bl2872MapB.Baz" );
	}

	/**
	 * Verifies that the values baked into the bytecode are still right when the mapping directory is not normalized:
	 * the metadata name is the name the class was reached through, and the metadata path is the real file.
	 */
	@DisplayName( "A class reached through a mapping that is not normalized keeps the right metadata name and path" )
	@Test
	void testMetadataWithNonNormalizedMapping() {
		register( "/bl2872Meta", FIXTURES.getParent().toString() + "/./class-mapping-identity/" );

		this.runtime.executeSource(
		    """
		    meta = getMetadata( new bl2872Meta.Baz() );
		    """,
		    this.context, BoxSourceType.BOXSCRIPT );

		IStruct meta = this.variables.getAsStruct( Key.of( "meta" ) );
		assertThat( meta.getAsString( Key._NAME ) ).isEqualTo( "bl2872Meta.Baz" );
		assertThat( Paths.get( meta.getAsString( Key.path ) ).normalize() ).isEqualTo( FIXTURES.resolve( "Baz.bx" ) );
	}

	/**
	 * Registers a mapping for the current test and remembers it for {@link #teardown()}.
	 *
	 * @param name      The mapping name, with its leading slash
	 * @param directory The directory it points to, as written (not normalized on purpose)
	 */
	private void register( String name, String directory ) {
		this.runtime.getConfiguration().registerMapping( name, directory );
		this.mappings.add( name );
	}

}
