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
package ortus.boxlang.runtime.bifs.global.async;

import ortus.boxlang.runtime.async.RequestThreadManager;
import ortus.boxlang.runtime.bifs.BIF;
import ortus.boxlang.runtime.bifs.BoxBIF;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Argument;

@BoxBIF( description = "Check if a thread has been interrupted" )
public class IsThreadInterrupted extends BIF {

	/**
	 * Constructor
	 */
	public IsThreadInterrupted() {
		super();
		declaredArguments = new Argument[] {
		    new Argument( false, Argument.STRING, Key._NAME )
		};
	}

	/**
	 * Verifies if a thread has been interrupted. Pass the name of a thread to check that thread, or an empty string to check the current thread,
	 * which must be a thread created by <code>threadNew()</code> or <code>bx:thread</code>.
	 *
	 * <pre>
	 * if ( !isThreadInterrupted( "" ) ) {
	 *     // Do work
	 * }
	 * </pre>
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param arguments Argument scope for the BIF.
	 *
	 * @argument.name The name of the thread to check, or an empty string for the current thread.
	 *
	 * @throws ortus.boxlang.runtime.types.exceptions.BoxRuntimeException If a thread name is passed and no thread with that name exists.
	 *
	 * @return True if interrupted, false otherwise.
	 */
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		Key						threadName		= Key.of( arguments.getAsString( Key._NAME ) );
		RequestThreadManager	threadManager	= context.getRequestContextOrFail().getThreadManager();

		return threadName.isEmpty() ? threadManager.IsThreadInterrupted( context ) : threadManager.IsThreadInterrupted( threadName );
	}

}
