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
package ortus.boxlang.runtime.context;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.scopes.BaseScope;
import ortus.boxlang.runtime.scopes.IScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.scopes.LocalScope;
import ortus.boxlang.runtime.scopes.ScopeNames;
import ortus.boxlang.runtime.scopes.VariablesScope;
import ortus.boxlang.runtime.types.Argument;
import ortus.boxlang.runtime.types.SampleUDF;
import ortus.boxlang.runtime.types.UDF;

/**
 * Verifies that a scope name is never hidden by a variable of the same name in an unscoped lookup, now that
 * {@link BaseBoxContext#isKeyVisibleScope(Key)} skips the context walk for keys that are not in {@link ScopeNames}.
 */
@DisplayName( "Scope name visibility in unscoped lookups" )
public class ScopeNameVisibilityTest {

	/** The shared runtime. */
	static BoxRuntime	instance;

	/** A fresh request context per test. */
	IBoxContext			context;

	/** The variables scope of {@link #context}. */
	IScope				variables;

	/** The key the scripts write their answer to. */
	static final Key	result	= Key.of( "result" );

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
	 * A request context that carries an extra scope, as a module context (web support, for example) does with url or form.
	 */
	static class ModuleScopeContext extends ScriptingRequestBoxContext {

		/** The name of the module scope. Never registered by hand: the scope registers itself. */
		static final Key	MODULE_SCOPE_NAME	= Key.of( "scopeNameVisibilityTestModuleScope" );

		/** The module scope. */
		final IScope		moduleScope			= new BaseScope( MODULE_SCOPE_NAME );

		/**
		 * Creates the context under the runtime context.
		 *
		 * @param parent The parent context
		 */
		ModuleScopeContext( IBoxContext parent ) {
			super( parent );
		}

		/**
		 * {@inheritDoc} Also reports the module scope.
		 */
		@Override
		public boolean isKeyVisibleScope( Key key, boolean nearby, boolean shallow ) {
			if ( key.equals( MODULE_SCOPE_NAME ) ) {
				return true;
			}
			return super.isKeyVisibleScope( key, nearby, shallow );
		}

		/**
		 * {@inheritDoc} Also finds the module scope by name.
		 */
		@Override
		public ScopeSearchResult scopeFindNearby( Key key, IScope defaultScope, boolean shallow, boolean forAssign ) {
			if ( key.equals( MODULE_SCOPE_NAME ) ) {
				return new ScopeSearchResult( this.moduleScope, this.moduleScope, key, true );
			}
			return super.scopeFindNearby( key, defaultScope, shallow, forAssign );
		}
	}

	/**
	 * A scope created by a module context registers its own name, so a local variable of the same name in a function called
	 * below that context does not hide it.
	 */
	@Test
	@DisplayName( "A module scope is not hidden by a local of the same name" )
	public void testModuleScopeIsNotHiddenByLocal() {
		ModuleScopeContext	moduleContext	= new ModuleScopeContext( instance.getRuntimeContext() );
		UDF					udf				= new SampleUDF( UDF.Access.PUBLIC, Key.of( "foo" ), "any", new Argument[] {}, null );
		FunctionBoxContext	caller			= new FunctionBoxContext( moduleContext, udf );
		FunctionBoxContext	callee			= new FunctionBoxContext( caller, udf );
		callee.getScopeNearby( LocalScope.name ).put( ModuleScopeContext.MODULE_SCOPE_NAME, "local shadow" );

		assertThat( ScopeNames.isPossibleScopeName( ModuleScopeContext.MODULE_SCOPE_NAME ) ).isTrue();
		assertThat( callee.isKeyVisibleScope( ModuleScopeContext.MODULE_SCOPE_NAME ) ).isTrue();
		assertThat( callee.scopeFindNearby( ModuleScopeContext.MODULE_SCOPE_NAME, null, false ).scope() ).isSameInstanceAs( moduleContext.moduleScope );
	}

	/**
	 * Names that a context reports but that no scope object carries are registered by the context classes that report them.
	 *
	 * @throws ClassNotFoundException if a context class can not be loaded
	 */
	@Test
	@DisplayName( "Pseudo scope names super and thread are registered" )
	public void testPseudoScopeNamesAreRegistered() throws ClassNotFoundException {
		Class.forName( FunctionBoxContext.class.getName() );
		Class.forName( ThreadComponentBoxContext.class.getName() );
		assertThat( ScopeNames.isPossibleScopeName( Key._super ) ).isTrue();
		assertThat( ScopeNames.isPossibleScopeName( Key.thread ) ).isTrue();
		assertThat( ScopeNames.isPossibleScopeName( Key.of( "aNameNoScopeEverHad" ) ) ).isFalse();
	}

	/**
	 * Locals, arguments and variables keep their precedence for names that are not scope names, at any call depth.
	 */
	@Test
	@DisplayName( "Unscoped precedence is local, arguments, then variables, at depth" )
	public void testUnscopedPrecedence() {
		// @formatter:off
		instance.executeSource(
		    """
		    shared = "variables";
		    onlyVars = "variables";
		    function inner( shared = "arguments", onlyArgs = "arguments" ) {
		    	var out = [ shared, onlyArgs, onlyVars ];
		    	var shared = "local";
		    	out.append( shared );
		    	return out;
		    }
		    function outer( depth ) {
		    	var shared = "outer local";
		    	return depth > 0 ? outer( depth - 1 ) : inner();
		    }
		    result = outer( 10 );
		    """,
		    this.context );
		// @formatter:on
		assertThat( this.variables.getAsArray( result ).toString() ).isEqualTo( "[arguments, arguments, variables, local]" );
	}

	/**
	 * A local variable named like a scope does not hide the scope.
	 */
	@Test
	@DisplayName( "A local named request does not hide the request scope" )
	public void testLocalNamedLikeScope() {
		// @formatter:off
		instance.executeSource(
		    """
		    function test() {
		    	local[ "request" ] = "shadow";
		    	request.scopeNameVisibilityMarker = "request scope";
		    	return request.scopeNameVisibilityMarker;
		    }
		    result = test();
		    """,
		    this.context );
		// @formatter:on
		assertThat( this.variables.get( result ) ).isEqualTo( "request scope" );
	}

	/**
	 * Inside a thread body, {@code thread} is the thread scope even when a local of that name exists.
	 */
	@Test
	@DisplayName( "A local named thread does not hide the thread scope" )
	public void testLocalNamedThread() {
		// @formatter:off
		instance.executeSource(
		    """
		    thread name="scopeNameVisibilityThread" {
		    	local[ "thread" ] = "shadow";
		    	thread.foo = "bar";
		    }
		    threadJoin( "scopeNameVisibilityThread" );
		    result = scopeNameVisibilityThread.foo;
		    """,
		    this.context );
		// @formatter:on
		assertThat( this.variables.get( result ) ).isEqualTo( "bar" );
	}

	/**
	 * The names of the built-in scopes are known before any scope object exists, so a scope restored without its constructor (a
	 * deserialized session) is never hidden by a variable of the same name.
	 */
	@Test
	@DisplayName( "Built-in scope names are registered up front" )
	public void testBuiltInNamesSeeded() {
		for ( String name : new String[] { "session", "application", "client", "request", "server", "cluster", "url", "form", "cgi",
		    "cookie", "thread", "super", "local", "arguments", "variables", "this" } ) {
			assertThat( ortus.boxlang.runtime.scopes.ScopeNames.isPossibleScopeName( Key.of( name ) ) ).isTrue();
		}
	}
}
