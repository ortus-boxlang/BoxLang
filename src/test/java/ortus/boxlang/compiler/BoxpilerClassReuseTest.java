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
package ortus.boxlang.compiler;

import static com.google.common.truth.Truth.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.runnables.RunnableLoader;
import ortus.boxlang.runtime.scopes.IScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.scopes.VariablesScope;

/**
 * Covers the reuse of a class file lookup by {@link Boxpiler#compileClass(ortus.boxlang.runtime.util.ResolvedFilePath)}: a class
 * edited on disk is picked up by the next {@code new}, static call or static constant read, with no delay, and a cleared page
 * pool forgets every remembered lookup.
 */
public class BoxpilerClassReuseTest {

	/** The shared runtime. */
	static BoxRuntime	instance;

	/** The mapping name the test classes live under. */
	static final String	MAPPING	= "/boxpilerClassReuseTest";

	/** The folder of the test classes, registered as {@link #MAPPING}. */
	@TempDir
	static Path			classDirectory;

	/** A fresh request context per test. */
	IBoxContext			context;

	/** The variables scope of {@link #context}. */
	IScope				variables;

	/** The key the scripts write their answer to. */
	static final Key	result	= Key.of( "result" );

	/**
	 * A suffix that makes the class names unique to this run. Compiled classes are kept on disk under their FQN, and a trusted
	 * cache would load a class file left there by an earlier run.
	 */
	static final String	RUN		= "R" + System.nanoTime();

	/** The trusted cache setting before a test, restored after it. */
	Boolean				trustedCacheBefore;

	/**
	 * Starts the runtime and registers the class folder as a mapping.
	 */
	@BeforeAll
	public static void setUp() {
		instance = BoxRuntime.getInstance( true );
		instance.getConfiguration().registerMapping( MAPPING, classDirectory.toAbsolutePath().toString() );
	}

	/**
	 * Removes the mapping.
	 */
	@AfterAll
	public static void tearDown() {
		instance.getConfiguration().unregisterMapping( MAPPING );
	}

	/**
	 * Creates a new request context for each test and remembers the trusted cache setting.
	 */
	@BeforeEach
	public void setupEach() {
		this.context			= new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		this.variables			= this.context.getScopeNearby( VariablesScope.name );
		this.trustedCacheBefore	= instance.getConfiguration().trustedCache;
	}

	/**
	 * Restores the trusted cache setting.
	 */
	@AfterEach
	public void teardownEach() {
		instance.getConfiguration().trustedCache = this.trustedCacheBefore;
	}

	/**
	 * Writes a class whose instance method, static method and static constant all return a version number, and sets the file
	 * time so that the change is seen even on a file system with coarse timestamps.
	 *
	 * @param name    The class name
	 * @param version The version the class reports
	 * @param mtime   The file time to set, in epoch millis
	 *
	 * @throws IOException if the file can not be written
	 */
	private void writeClass( String name, int version, long mtime ) throws IOException {
		Path file = classDirectory.resolve( name + ".bx" );
		Files.writeString( file, """
		                         class {
		                         	static {
		                         		VERSION = %d;
		                         	}
		                         	function version() { return %d; }
		                         	static function staticVersion() { return %d; }
		                         }
		                         """.formatted( version, version, version ) );
		assertThat( file.toFile().setLastModified( mtime ) ).isTrue();
	}

	/**
	 * Reads the version of a class through {@code new}, a static call and a static constant.
	 *
	 * @param name The class name
	 *
	 * @return The three versions as "new/static/constant"
	 */
	private String versions( String name ) {
		String fqn = MAPPING.substring( 1 ) + "." + name;
		instance.executeSource( """
		                        result = new %s().version() & "/" & %s::staticVersion() & "/" & %s::VERSION;
		                        """.formatted( fqn, fqn, fqn ), this.context );
		return this.variables.getAsString( result );
	}

	/**
	 * A class edited on disk is recompiled on the next use, at once, through every way of reaching it.
	 *
	 * @throws IOException if the class file can not be written
	 */
	@Test
	@DisplayName( "An edited class is picked up at once" )
	public void testEditedClassIsPickedUp() throws IOException {
		instance.getConfiguration().trustedCache = false;
		long now = System.currentTimeMillis();
		writeClass( "Edited" + RUN, 1, now - 60_000 );
		assertThat( versions( "Edited" + RUN ) ).isEqualTo( "1/1/1" );
		// Read again, so the remembered lookup is used
		assertThat( versions( "Edited" + RUN ) ).isEqualTo( "1/1/1" );

		writeClass( "Edited" + RUN, 2, now - 30_000 );
		assertThat( versions( "Edited" + RUN ) ).isEqualTo( "2/2/2" );
		assertThat( versions( "Edited" + RUN ) ).isEqualTo( "2/2/2" );
	}

	/**
	 * Under a trusted cache a class is never checked again once loaded, as before.
	 *
	 * @throws IOException if the class file can not be written
	 */
	@Test
	@DisplayName( "A trusted cache keeps the loaded class" )
	public void testTrustedCacheKeepsClass() throws IOException {
		instance.getConfiguration().trustedCache = true;
		long now = System.currentTimeMillis();
		writeClass( "Trusted" + RUN, 1, now - 60_000 );
		assertThat( versions( "Trusted" + RUN ) ).isEqualTo( "1/1/1" );

		writeClass( "Trusted" + RUN, 2, now - 30_000 );
		assertThat( versions( "Trusted" + RUN ) ).isEqualTo( "1/1/1" );
	}

	/**
	 * Clearing the page pool forgets remembered lookups, so the next use loads the class again from its pool.
	 *
	 * @throws IOException if the class file can not be written
	 */
	@Test
	@DisplayName( "Clearing the page pool forgets remembered lookups" )
	public void testClearPagePool() throws IOException {
		instance.getConfiguration().trustedCache = false;
		Boxpiler boxpiler = ( Boxpiler ) RunnableLoader.getInstance().getBoxpiler();
		writeClass( "Cleared" + RUN, 1, System.currentTimeMillis() - 60_000 );
		assertThat( versions( "Cleared" + RUN ) ).isEqualTo( "1/1/1" );
		assertThat( boxpiler.classInfoByPath ).isNotEmpty();

		boxpiler.clearPagePool();
		assertThat( boxpiler.classInfoByPath ).isEmpty();
		assertThat( versions( "Cleared" + RUN ) ).isEqualTo( "1/1/1" );
	}
}
