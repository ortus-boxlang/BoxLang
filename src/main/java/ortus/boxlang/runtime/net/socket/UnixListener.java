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

import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.util.FileSystemUtil;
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
					// FileSystemUtil takes three octal digits, so 0600 becomes 600
					FileSystemUtil.setPosixPermissions( this.path, mode.length() == 4 ? mode.substring( 1 ) : mode );
				} catch ( BoxRuntimeException e ) {
					throw SocketErrors.error( "Could not set the permissions [" + mode + "] on the socket file: " + e.getMessage(), e );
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
