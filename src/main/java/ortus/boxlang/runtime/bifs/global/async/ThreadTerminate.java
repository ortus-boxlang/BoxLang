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

import java.util.Set;

import ortus.boxlang.runtime.bifs.BIF;
import ortus.boxlang.runtime.bifs.BoxBIF;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Argument;
import ortus.boxlang.runtime.validation.Validator;

@BoxBIF( description = "Terminate a running thread" )
public class ThreadTerminate extends BIF {

	/**
	 * Constructor
	 */
	public ThreadTerminate() {
		super();
		declaredArguments = new Argument[] {
		    new Argument( true, Argument.STRING, Key.threadName, Set.of( Validator.NON_EMPTY ) )
		};
	}

	/**
	 * Terminates the thread with the given name. The thread is first interrupted and given a short time to stop;
	 * if it is still alive it is forcibly stopped. The thread is then marked as completed.
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param arguments Argument scope for the BIF.
	 *
	 * @argument.threadName The name of the thread to terminate.
	 *
	 * @throws ortus.boxlang.runtime.types.exceptions.BoxRuntimeException If no thread with that name exists.
	 *
	 * @return Nothing (null).
	 */
	@Override
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		Key threadName = Key.of( arguments.getAsString( Key.threadName ) );
		context.getRequestContextOrFail()
		    .getThreadManager()
		    .terminateThread( threadName );
		return null;
	}

}
