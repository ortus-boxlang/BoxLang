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

import java.io.IOException;

import ortus.boxlang.runtime.types.IStruct;

/**
 * A listening stream socket (TCP or Unix domain) that hands out connections. {@link #close()} ends a pending {@link #accept(int)}.
 */
interface StreamListener {

	/**
	 * Waits for the next connection.
	 *
	 * @param timeoutMs How long to wait in milliseconds, 0 to wait without limit.
	 *
	 * @return The accepted connection.
	 *
	 * @throws java.net.SocketTimeoutException when nobody connected in time.
	 * @throws IOException                     when the listener failed or was closed.
	 */
	StreamConnection accept( int timeoutMs ) throws IOException;

	/**
	 * The address the listener is bound to.
	 *
	 * @return A struct with <code>host</code> and <code>port</code>, or with <code>path</code> for a Unix socket.
	 */
	IStruct localAddress();

	/**
	 * Stops listening and ends a pending {@link #accept(int)}.
	 */
	void close();

}
