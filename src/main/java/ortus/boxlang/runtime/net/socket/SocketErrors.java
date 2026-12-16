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
package ortus.boxlang.runtime.net.socket;

import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * Builds the exceptions the socket API throws: <code>SocketException</code> for every failure and
 * <code>SocketTimeoutException</code> when a call waited longer than its timeout.
 */
public final class SocketErrors {

	/**
	 * The exception type of every socket failure.
	 */
	public static final String	SOCKET_EXCEPTION			= "SocketException";

	/**
	 * The exception type of a call that waited longer than its timeout.
	 */
	public static final String	SOCKET_TIMEOUT_EXCEPTION	= "SocketTimeoutException";

	/**
	 * Utility class, not instantiated.
	 */
	private SocketErrors() {
	}

	/**
	 * Creates a <code>SocketException</code>.
	 *
	 * @param message What went wrong, in a sentence.
	 *
	 * @return The exception to throw.
	 */
	public static BoxRuntimeException error( String message ) {
		return new BoxRuntimeException( message, "", SOCKET_EXCEPTION, null, null );
	}

	/**
	 * Creates a <code>SocketException</code> that keeps the Java exception that caused it.
	 *
	 * @param message What went wrong, in a sentence.
	 * @param cause   The Java exception behind the failure.
	 *
	 * @return The exception to throw.
	 */
	public static BoxRuntimeException error( String message, Throwable cause ) {
		return new BoxRuntimeException( message, cause.getMessage() == null ? "" : cause.getMessage(), SOCKET_EXCEPTION, null, cause );
	}

	/**
	 * Creates a <code>SocketTimeoutException</code>.
	 *
	 * @param what The call that timed out, such as <code>readLine</code>.
	 * @param ms   The timeout in milliseconds.
	 *
	 * @return The exception to throw.
	 */
	public static BoxRuntimeException timeout( String what, int ms ) {
		return new BoxRuntimeException( what + "() timed out after " + ms + " ms", "", SOCKET_TIMEOUT_EXCEPTION, null, null );
	}

}
