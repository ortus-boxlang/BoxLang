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
import java.net.SocketTimeoutException;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.ClosedSelectorException;
import java.nio.channels.SelectableChannel;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;

/**
 * Waits for a non-blocking channel to become ready, with a timeout, and can be woken by {@link #close()}.
 * Java gives Unix domain channels no read or accept timeout, so the Unix transports wait here.
 */
final class UnixSelector {

	/**
	 * The channel waited on.
	 */
	private final SelectableChannel	channel;

	/**
	 * The selector the channel is registered with.
	 */
	private final Selector			selector;

	/**
	 * The key of the channel in the selector.
	 */
	private final SelectionKey		key;

	/**
	 * Set by {@link #close()} so a waiting call knows why it woke.
	 */
	private volatile boolean		closed	= false;

	/**
	 * Registers a non-blocking channel.
	 *
	 * @param channel The non-blocking channel to wait on.
	 *
	 * @throws IOException when the selector cannot be opened.
	 */
	UnixSelector( SelectableChannel channel ) throws IOException {
		this.channel	= channel;
		this.selector	= Selector.open();
		this.key		= channel.register( this.selector, 0 );
	}

	/**
	 * Waits until the channel is ready for an operation.
	 *
	 * @param operation One of the <code>SelectionKey.OP_</code> constants.
	 * @param timeoutMs How long to wait in milliseconds, 0 to wait without limit.
	 *
	 * @throws SocketTimeoutException when the channel was not ready in time.
	 * @throws ClosedChannelException when {@link #close()} was called.
	 * @throws IOException            when the wait failed.
	 */
	void await( int operation, int timeoutMs ) throws IOException {
		try {
			if ( this.closed ) {
				throw new ClosedChannelException();
			}
			this.key.interestOps( operation );
			int ready = this.selector.select( timeoutMs );
			if ( this.closed ) {
				throw new ClosedChannelException();
			}
			this.selector.selectedKeys().clear();
			if ( ready == 0 && timeoutMs > 0 ) {
				throw new SocketTimeoutException( "timed out" );
			}
		} catch ( ClosedSelectorException | java.nio.channels.CancelledKeyException e ) {
			throw new ClosedChannelException();
		}
	}

	/**
	 * Wakes a waiting call and releases the selector. The caller closes the channel itself.
	 */
	void close() {
		this.closed = true;
		try {
			this.selector.wakeup();
			this.channel.close();
			this.selector.close();
		} catch ( IOException e ) {
			// closing twice is not an error
		}
	}

}
