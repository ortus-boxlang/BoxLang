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
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;

import javax.net.ssl.SSLSocket;

import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;

/**
 * A connected TCP stream, plain or TLS, on a {@link java.net.Socket}.
 */
final class TcpConnection implements StreamConnection {

	/**
	 * The key of the host in an address struct.
	 */
	static final Key			HOST			= Key.of( "host" );

	/**
	 * The key of the port in an address struct.
	 */
	static final Key			PORT			= Key.of( "port" );

	/**
	 * How long closing a TLS connection waits for the other side's close_notify, in milliseconds.
	 */
	private static final int	CLOSE_WAIT_MS	= 100;

	/**
	 * The underlying socket, an <code>SSLSocket</code> once TLS is on.
	 */
	private final Socket		socket;

	/**
	 * The input stream of the socket.
	 */
	private final InputStream	in;

	/**
	 * The output stream of the socket.
	 */
	private final OutputStream	out;

	/**
	 * Wraps a connected socket.
	 *
	 * @param socket The connected socket.
	 *
	 * @throws IOException when the streams of the socket cannot be opened.
	 */
	TcpConnection( Socket socket ) throws IOException {
		this.socket	= socket;
		this.in		= socket.getInputStream();
		this.out	= socket.getOutputStream();
	}

	/**
	 * The underlying socket, for layering TLS on it.
	 *
	 * @return The socket.
	 */
	Socket socket() {
		return this.socket;
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public int read( byte[] buffer, int offset, int length, int timeoutMs ) throws IOException {
		this.socket.setSoTimeout( timeoutMs );
		return this.in.read( buffer, offset, length );
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public void write( byte[] data ) throws IOException {
		this.out.write( data );
		this.out.flush();
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public IStruct localAddress() {
		return address( this.socket.getLocalSocketAddress() );
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public IStruct remoteAddress() {
		return address( this.socket.getRemoteSocketAddress() );
	}

	/**
	 * Turns a socket address into the struct BoxLang code sees.
	 *
	 * @param address The address, or null.
	 *
	 * @return A struct with <code>host</code> and <code>port</code>.
	 */
	static IStruct address( SocketAddress address ) {
		IStruct result = new Struct();
		if ( address instanceof InetSocketAddress inet ) {
			result.put( HOST, inet.getAddress() == null ? inet.getHostString() : inet.getAddress().getHostAddress() );
			result.put( PORT, inet.getPort() );
		}
		return result;
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public void close() {
		try {
			if ( this.socket instanceof SSLSocket ) {
				// Closing a TLS socket waits for the other side's close_notify, up to the read timeout. Do not hold a caller for that long.
				this.socket.setSoTimeout( CLOSE_WAIT_MS );
			}
			this.socket.close();
		} catch ( IOException e ) {
			// closing twice or on a broken connection is not an error
		}
	}

}
