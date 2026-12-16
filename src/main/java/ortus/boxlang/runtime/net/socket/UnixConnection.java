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
import java.net.SocketAddress;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.SocketChannel;

import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;

/**
 * A connected Unix domain stream, on a non-blocking {@link java.nio.channels.SocketChannel} that waits through a {@link UnixSelector}.
 */
final class UnixConnection implements StreamConnection {

	/**
	 * The key of the path in an address struct.
	 */
	static final Key			PATH	= Key.of( "path" );

	/**
	 * The connected channel, in non-blocking mode.
	 */
	private final SocketChannel	channel;

	/**
	 * Waits for the channel to be ready.
	 */
	private final UnixSelector	selector;

	/**
	 * Wraps a connected channel and makes it non-blocking.
	 *
	 * @param channel The connected channel.
	 *
	 * @throws IOException when the channel cannot be switched to non-blocking mode.
	 */
	UnixConnection( SocketChannel channel ) throws IOException {
		channel.configureBlocking( false );
		this.channel	= channel;
		this.selector	= new UnixSelector( channel );
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public int read( byte[] buffer, int offset, int length, int timeoutMs ) throws IOException {
		ByteBuffer target = ByteBuffer.wrap( buffer, offset, length );
		while ( true ) {
			int count = this.channel.read( target );
			if ( count != 0 ) {
				return count;
			}
			this.selector.await( SelectionKey.OP_READ, timeoutMs );
		}
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public void write( byte[] data ) throws IOException {
		ByteBuffer source = ByteBuffer.wrap( data );
		while ( source.hasRemaining() ) {
			if ( this.channel.write( source ) == 0 ) {
				this.selector.await( SelectionKey.OP_WRITE, 0 );
			}
		}
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public IStruct localAddress() {
		return address( this::local );
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public IStruct remoteAddress() {
		return address( this::remote );
	}

	/**
	 * Reads the local address of the channel.
	 *
	 * @return The address, or null when the channel is closed.
	 *
	 * @throws IOException when the address cannot be read.
	 */
	private SocketAddress local() throws IOException {
		return this.channel.getLocalAddress();
	}

	/**
	 * Reads the remote address of the channel.
	 *
	 * @return The address, or null when the channel is closed.
	 *
	 * @throws IOException when the address cannot be read.
	 */
	private SocketAddress remote() throws IOException {
		return this.channel.getRemoteAddress();
	}

	/**
	 * Something that reads an address and may fail.
	 */
	@FunctionalInterface
	private interface AddressSource {

		/**
		 * Reads the address.
		 *
		 * @return The address, or null.
		 *
		 * @throws IOException when the address cannot be read.
		 */
		SocketAddress get() throws IOException;
	}

	/**
	 * Turns an address into the struct BoxLang code sees.
	 *
	 * @param source Where the address comes from.
	 *
	 * @return A struct with <code>path</code>, empty when the address has none (an unnamed client).
	 */
	private static IStruct address( AddressSource source ) {
		IStruct result = new Struct();
		try {
			if ( source.get() instanceof UnixDomainSocketAddress unix ) {
				result.put( PATH, unix.getPath().toString() );
				return result;
			}
		} catch ( IOException e ) {
			// a closed channel has no address
		}
		result.put( PATH, "" );
		return result;
	}

	/**
	 * {@inheritDoc}
	 */
	@Override
	public void close() {
		this.selector.close();
	}

}
