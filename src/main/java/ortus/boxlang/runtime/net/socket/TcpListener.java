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
import java.net.ServerSocket;
import java.net.Socket;

import javax.net.ssl.SSLServerSocket;

import ortus.boxlang.runtime.types.IStruct;

/**
 * A listening TCP socket, plain or TLS, on a {@link java.net.ServerSocket}.
 */
final class TcpListener implements StreamListener {

	/**
	 * The server socket, an <code>SSLServerSocket</code> for TLS.
	 */
	private final ServerSocket server;

	/**
	 * Wraps a bound server socket.
	 *
	 * @param server The bound server socket.
	 */
	TcpListener( ServerSocket server ) {
		this.server = server;
	}

	/**
	 * Whether the listener accepts TLS connections.
	 *
	 * @return True for an <code>SSLServerSocket</code>.
	 */
	boolean isTls() {
		return this.server instanceof SSLServerSocket;
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public StreamConnection accept( int timeoutMs ) throws IOException {
		this.server.setSoTimeout( timeoutMs );
		Socket socket = this.server.accept();
		return new TcpConnection( socket );
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public IStruct localAddress() {
		return TcpConnection.address( this.server.getLocalSocketAddress() );
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public void close() {
		try {
			this.server.close();
		} catch ( IOException e ) {
			// closing twice is not an error
		}
	}

}
