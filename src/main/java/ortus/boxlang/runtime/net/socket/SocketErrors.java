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

import ortus.boxlang.runtime.types.exceptions.BoxSocketException;
import ortus.boxlang.runtime.types.exceptions.BoxSocketTimeoutException;

/**
 * Builds the exceptions the socket API throws: {@link BoxSocketException} for every failure and {@link BoxSocketTimeoutException} when a call waited
 * longer than its timeout.
 */
public final class SocketErrors {

	/**
	 * Utility class, not instantiated.
	 */
	private SocketErrors() {
	}

	/**
	 * Creates a {@link BoxSocketException}.
	 *
	 * @param message What went wrong, in a sentence.
	 *
	 * @return The exception to throw.
	 */
	public static BoxSocketException error( String message ) {
		return new BoxSocketException( message );
	}

	/**
	 * Creates a {@link BoxSocketException} that keeps the Java exception that caused it.
	 *
	 * @param message What went wrong, in a sentence.
	 * @param cause   The Java exception behind the failure.
	 *
	 * @return The exception to throw.
	 */
	public static BoxSocketException error( String message, Throwable cause ) {
		return new BoxSocketException( message, cause );
	}

	/**
	 * Creates a {@link BoxSocketTimeoutException}.
	 *
	 * @param what The call that timed out, such as <code>readLine</code>.
	 * @param ms   How long it waited in milliseconds.
	 *
	 * @return The exception to throw.
	 */
	public static BoxSocketTimeoutException timeout( String what, int ms ) {
		return new BoxSocketTimeoutException( what, ms );
	}

}
