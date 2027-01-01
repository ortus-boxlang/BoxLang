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
 * One connected stream (a TCP or a Unix domain connection), with the blocking calls a {@link BoxSocket} needs.
 * Every blocking call can be ended from another thread by {@link #close()}.
 */
interface StreamConnection {

	/**
	 * Reads at least one byte, waiting for data.
	 *
	 * @param buffer    Where the bytes go.
	 * @param offset    The first position of the buffer to fill.
	 * @param length    The most bytes to read.
	 * @param timeoutMs How long to wait for data in milliseconds, 0 to wait without limit.
	 *
	 * @return The number of bytes read, or -1 at the end of the stream.
	 *
	 * @throws java.net.SocketTimeoutException when no data arrived in time.
	 * @throws IOException                     when the connection failed or was closed.
	 */
	int read( byte[] buffer, int offset, int length, int timeoutMs ) throws IOException;

	/**
	 * Writes all the bytes.
	 *
	 * @param data The bytes to send.
	 *
	 * @throws IOException when the connection failed or was closed.
	 */
	void write( byte[] data ) throws IOException;

	/**
	 * The address of this end of the connection.
	 *
	 * @return A struct with <code>host</code> and <code>port</code>, or with <code>path</code> for a Unix socket.
	 */
	IStruct localAddress();

	/**
	 * The address of the other end of the connection.
	 *
	 * @return A struct with <code>host</code> and <code>port</code>, or with <code>path</code> for a Unix socket.
	 */
	IStruct remoteAddress();

	/**
	 * Closes the connection and ends any call that waits on it.
	 */
	void close();

}
