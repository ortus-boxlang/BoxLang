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
package ortus.boxlang.runtime.scopes;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The set of every name that a context may report as a visible scope.
 * <p>
 * An unscoped lookup such as {@code foo} asks the context chain whether {@code foo} is the name of a visible scope, so that a local
 * variable can never hide a scope of the same name. That question walks every parent context. Almost every key is not a scope name
 * anywhere, and this set lets {@code isKeyVisibleScope( Key )} answer {@code false} for those keys without the walk.
 * <p>
 * Every {@link BaseScope} registers its own name when it is created, so core scopes and the scopes of modules (url, form, cgi, cookie
 * and so on) are always present before any context can report them. A context that reports a name that no scope object carries (for
 * example {@code super} or {@code thread}) must call {@link #register(Key)} before it can report that name, typically from a static
 * initializer.
 * <p>
 * The set only grows. It holds scope names, which are a small, bounded set in practice. It is safe to use from any thread.
 */
public final class ScopeNames {

	/**
	 * Every registered scope name. Thread safe. Keys compare without case, as scope names do.
	 */
	private static final Set<Key> NAMES = ConcurrentHashMap.newKeySet();

	static {
		// The names of the scopes BoxLang and its web runtimes know, registered up front, so a scope that is restored without its
		// constructor (a deserialized session, for one) is never hidden by a variable of the same name
		for ( String name : new String[] { "variables", "local", "arguments", "this", "super", "thread", "request", "application",
		    "session", "client", "server", "cluster", "url", "form", "cgi", "cookie" } ) {
			NAMES.add( Key.of( name ) );
		}
	}

	/**
	 * Utility class, not to be instantiated.
	 */
	private ScopeNames() {
	}

	/**
	 * Registers a name that a context may report as a visible scope. Registering a name twice is harmless.
	 *
	 * @param name The scope name. Ignored when null.
	 */
	public static void register( Key name ) {
		// contains() is a lock free read; most calls come from scope constructors with a name that is already registered
		if ( name != null && !NAMES.contains( name ) ) {
			NAMES.add( name );
		}
	}

	/**
	 * Tells whether a key could be the name of a visible scope in some context.
	 *
	 * @param key The key to check
	 *
	 * @return False when no scope and no context ever registered this name, so the key can not be a visible scope anywhere. True
	 *         when it may be one; the context chain then decides.
	 */
	public static boolean isPossibleScopeName( Key key ) {
		return key != null && NAMES.contains( key );
	}
}
