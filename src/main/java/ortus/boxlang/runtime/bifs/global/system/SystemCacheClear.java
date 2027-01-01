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

import java.util.Set;

import ortus.boxlang.runtime.bifs.BIF;
import ortus.boxlang.runtime.bifs.BoxBIF;
import ortus.boxlang.runtime.cache.filters.WildcardFilter;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.interop.DynamicInteropService;
import ortus.boxlang.runtime.jdbc.PendingQuery;
import ortus.boxlang.runtime.net.ssl.TrustStoreManager;
import ortus.boxlang.runtime.runnables.RunnableLoader;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Argument;
import ortus.boxlang.runtime.types.exceptions.ExceptionUtil;
import ortus.boxlang.runtime.validation.Validator;

@BoxBIF( description = "Clear system-level caches" )
public class SystemCacheClear extends BIF {

	/**
	 * Valid caches
	 */
	private static final String[]	VALID_CACHES	= new String[] {
	    "all",
	    "applicationdescriptor",
	    "cfc",
	    "class",
	    "classfiles",
	    "codesnippets",
	    "component",
	    "ct",
	    "customtag",
	    "function",
	    "http",
	    "httpclients",
	    "methodhandle",
	    "object",
	    "page",
	    "query",
	    "ssltruststore",
	    "tag",
	    "template"
	};

	private static final String		DEFAULT_CACHE	= "all";

	/**
	 * Constructor
	 */
	public SystemCacheClear() {
		super();
		this.declaredArguments = new Argument[] {
		    new Argument( false, "string", Key.cacheName, DEFAULT_CACHE, Set.of( Validator.valueOneOf( VALID_CACHES ) ) )
		};
	}

	/**
	 * Clears many of the caches in the runtime. By default with no arguments, it will clear all caches.
	 *
	 * The <code>cacheName</code> argument accepts one of the following values:
	 *
	 * <ul>
	 * <li><code>all</code> - Clear everything</li>
	 * <li><code>applicationdescriptor</code> - Clear the application descriptor cache used for storing parsed application descriptors</li>
	 * <li><code>cfc</code> - Alias for <code>class</code>; clear the class path resolvers (kept for backwards compatibility)</li>
	 * <li><code>class</code> - Clear the class path resolvers</li>
	 * <li><code>classfiles</code> - Clear the cached class files on disk</li>
	 * <li><code>codesnippets</code> - Clear the cached source code snippets used to build exception tag contexts</li>
	 * <li><code>component</code> - Alias for <code>class</code>; clear the class path resolvers</li>
	 * <li><code>ct</code> - Accepted for backwards compatibility; no cache is currently cleared by this value</li>
	 * <li><code>customtag</code> - Accepted for backwards compatibility; no cache is currently cleared by this value</li>
	 * <li><code>function</code> - Accepted for backwards compatibility; no cache is currently cleared by this value</li>
	 * <li><code>http</code> - Clear everything HTTP related: the cached HTTP clients and the built SSL trust manager. The umbrella name, kept for backwards compatibility</li>
	 * <li><code>httpclients</code> - Clear only the cached HTTP clients. Named <code>http</code> before, which read as though it cleared HTTP itself</li>
	 * <li><code>methodhandle</code> - Clear the method handle cache used for dynamic interop calls</li>
	 * <li><code>object</code> - Clear the default cache region</li>
	 * <li><code>page</code> - Clear the compiled class pools</li>
	 * <li><code>query</code> - Clears the cache storing queries</li>
	 * <li><code>ssltruststore</code> - Re-read the trust store and forget which hosts were imported, so every configured host is imported again and a rotated certificate is picked up without a restart</li>
	 * <li><code>tag</code> - Accepted for backwards compatibility; no cache is currently cleared by this value</li>
	 * <li><code>template</code> - Clear all the templates cached using the bx:cache component</li>
	 * </ul>
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param arguments Argument scope for the BIF.
	 *
	 * @argument.cacheName The name of the cache to clear. Defaults to all. Must be one of the values listed above.
	 *
	 * @return null.
	 */
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		String	cacheName	= arguments.getAsString( Key.cacheName ).toLowerCase();
		boolean	clearAll	= cacheName.equals( DEFAULT_CACHE );

		// Application descriptor cache
		if ( clearAll || cacheName.equals( "applicationdescriptor" ) ) {
			context.getRuntime().getApplicationService().clearApplicationDescriptorCache();
		}

		// method handle cache
		if ( clearAll || cacheName.equals( "methodhandle" ) ) {
			DynamicInteropService.clearMethodHandleCache();
		}

		// Page Pool region
		if ( clearAll || cacheName.equals( "page" ) ) {
			PagePoolClear.clear();
		}

		// Class resolvers: component, cfc, left for compat
		if ( clearAll || cacheName.equals( "component" ) || cacheName.equals( "cfc" ) || cacheName.equals( "class" ) ) {
			runtime.getClassLocator().clear();
		}

		// HTTP Clients. "http" is the umbrella name, kept for backwards compatibility, which clears
		// everything HTTP related: the clients here and the trust manager below.
		if ( clearAll || cacheName.equals( "http" ) || cacheName.equals( "httpclients" ) ) {
			runtime.getHttpService().clearAllClients();
		}

		// SSL trust store. It keeps its own name so the two concerns can be cleared independently;
		// "http" clears both. The record of imported hosts is forgotten first, so the refresh below
		// pulls every configured host again and a rotated certificate is picked up without a restart.
		if ( clearAll || cacheName.equals( "http" ) || cacheName.equals( "ssltruststore" ) ) {
			TrustStoreManager manager = runtime.getHttpService().getTrustStoreManager();
			manager.clearImportRecord();
			manager.invalidate();
		}

		// Query Caching
		if ( clearAll || cacheName.equals( "query" ) ) {
			runtime.getCacheService().getDefaultCache().clearAll(
			    new WildcardFilter( PendingQuery.CACHE_PREFIX + "*", true )
			);
		}

		// Specific caches
		if ( clearAll || cacheName.equals( "object" ) || cacheName.equals( "template" ) ) {
			runtime.getCacheService().getDefaultCache().clearAll();
		}

		// Class files cache
		if ( clearAll || cacheName.equals( "classfiles" ) ) {
			RunnableLoader.getInstance().getBoxpiler().clearClassFiles();
		}

		// Tag context code snippet cache
		if ( clearAll || cacheName.equals( "codesnippets" ) ) {
			ExceptionUtil.clearCodeSnippetCache();
		}

		return null;
	}
}
