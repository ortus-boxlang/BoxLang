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
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.SelectionKey;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;

/**
 * A listening Unix domain socket, on a non-blocking {@link java.nio.channels.ServerSocketChannel}.
 * Closing it removes the socket file it created.
 */
final class UnixListener implements StreamListener {

	/**
	 * The listening channel, in non-blocking mode.
	 */
	private final ServerSocketChannel	channel;

	/**
	 * Waits for a connection.
	 */
	private final UnixSelector			selector;

	/**
	 * The socket file this listener created.
	 */
	private final Path					path;

	/**
	 * Binds a Unix domain socket and starts listening on it.
	 *
	 * @param path    The path of the socket file. It must not exist yet.
	 * @param backlog How many connections may wait to be accepted.
	 * @param mode    The permissions of the socket file such as <code>0600</code>, or null to keep the default.
	 *
	 * @throws IOException when the path is taken, the folder is missing, or the permissions cannot be set.
	 */
	UnixListener( String path, int backlog, String mode ) throws IOException {
		this.path = Path.of( path );
		ServerSocketChannel server = ServerSocketChannel.open( StandardProtocolFamily.UNIX );
		try {
			server.bind( UnixDomainSocketAddress.of( this.path ), backlog );
			if ( mode != null ) {
				try {
					Files.setPosixFilePermissions( this.path, PosixFilePermissions.fromString( permissionText( mode ) ) );
				} catch ( UnsupportedOperationException e ) {
					throw new IOException( "this platform has no POSIX file permissions, so mode() cannot be used", e );
				}
			}
			server.configureBlocking( false );
		} catch ( IOException | RuntimeException e ) {
			server.close();
			throw e;
		}
		this.channel	= server;
		this.selector	= new UnixSelector( server );
	}

	/**
	 * Turns an octal mode such as <code>0600</code> into the <code>rw-------</code> form Java wants.
	 *
	 * @param mode Three or four octal digits.
	 *
	 * @return The permission text.
	 *
	 * @throws IllegalArgumentException when the mode is not octal digits.
	 */
	private static String permissionText( String mode ) {
		String digits = mode.length() == 4 ? mode.substring( 1 ) : mode;
		if ( !digits.matches( "[0-7]{3}" ) ) {
			throw new IllegalArgumentException( "mode must be three or four octal digits such as 0600" );
		}
		StringBuilder text = new StringBuilder();
		for ( char digit : digits.toCharArray() ) {
			int bits = digit - '0';
			text.append( ( bits & 4 ) != 0 ? 'r' : '-' ).append( ( bits & 2 ) != 0 ? 'w' : '-' ).append( ( bits & 1 ) != 0 ? 'x' : '-' );
		}
		return text.toString();
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public StreamConnection accept( int timeoutMs ) throws IOException {
		while ( true ) {
			SocketChannel accepted = this.channel.accept();
			if ( accepted != null ) {
				return new UnixConnection( accepted );
			}
			this.selector.await( SelectionKey.OP_ACCEPT, timeoutMs );
		}
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public IStruct localAddress() {
		IStruct result = new Struct();
		result.put( Key.path, this.path.toString() );
		return result;
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public void close() {
		this.selector.close();
		try {
			Files.deleteIfExists( this.path );
		} catch ( IOException e ) {
			// the file may already be gone
		}
	}

}
