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
package ortus.boxlang.runtime.types.exceptions;

/**
 * Thrown for every failure of a socket created by <code>socketNew()</code>: a call in the wrong state, a refused connection, a failed read or write, a
 * closed socket, a failed TLS handshake or an unknown option. Catch it by its type, <code>BoxSocketException</code>.
 */
public class BoxSocketException extends BoxIOException {

	/**
	 * The exception type, as <code>catch</code> matches it.
	 */
	public static final String TYPE = "BoxSocketException";

	/**
	 * Constructor
	 *
	 * @param message What went wrong, in a sentence
	 */
	public BoxSocketException( String message ) {
		this( message, TYPE, null );
	}

	/**
	 * Constructor
	 *
	 * @param message What went wrong, in a sentence
	 * @param cause   The Java exception behind the failure
	 */
	public BoxSocketException( String message, Throwable cause ) {
		this( message, TYPE, cause );
	}

	/**
	 * Constructor for subclasses that have a type of their own.
	 *
	 * @param message What went wrong, in a sentence
	 * @param type    The exception type
	 * @param cause   The Java exception behind the failure, or null
	 */
	protected BoxSocketException( String message, String type, Throwable cause ) {
		super( message, cause == null || cause.getMessage() == null ? "" : cause.getMessage(), type, cause );
	}

}
