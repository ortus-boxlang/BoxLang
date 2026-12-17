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

import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.RequestBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.context.ThreadBoxContext;
import ortus.boxlang.runtime.types.Closure;
import ortus.boxlang.runtime.types.Function;
import ortus.boxlang.runtime.types.exceptions.BoxSocketException;

/**
 * The event handlers of one socket and the threads that call them.
 * <p>
 * A handler is a BoxLang function. Attaching a data handler (<code>onLine</code>, <code>onData</code> or <code>onDatagram</code>) to a connected socket
 * starts a read loop on a virtual thread of its own, and attaching <code>onAccept</code> to a listening socket starts an accept loop. A loop reads with
 * the blocking calls of the socket and calls the handler for each line, chunk, datagram or client, one at a time and in order. Handlers of different
 * sockets run on different threads at the same time.
 * <p>
 * Everything the loops do is logged to the <code>socket</code> logger.
 */
final class SocketEvents {

	/**
	 * The most bytes one <code>onData</code> call receives.
	 */
	private static final int		CHUNK_BYTES		= 8192;

	/**
	 * The size of the largest datagram <code>onDatagram</code> receives.
	 */
	private static final int		DATAGRAM_BYTES	= 65507;

	/**
	 * The socket these handlers belong to.
	 */
	private final BoxSocket			socket;

	/**
	 * Runs once when the loop starts.
	 */
	private volatile Function		onOpen;

	/**
	 * Runs once when the socket is closed, however it ends.
	 */
	private volatile Function		onClose;

	/**
	 * Runs for an error in a handler or in the socket.
	 */
	private volatile Function		onError;

	/**
	 * Runs for each line.
	 */
	private volatile Function		onLine;

	/**
	 * Runs for each chunk of bytes.
	 */
	private volatile Function		onData;

	/**
	 * Runs for each datagram.
	 */
	private volatile Function		onDatagram;

	/**
	 * Runs for each accepted client.
	 */
	private volatile Function		onAccept;

	/**
	 * The thread of the running loop, or null when none runs.
	 */
	private volatile Thread			loop;

	/**
	 * The context the handlers run in, made from the first handler that was attached.
	 */
	private volatile IBoxContext	context;

	/**
	 * Whether <code>onClose</code> already ran.
	 */
	private final AtomicBoolean		closeFired		= new AtomicBoolean( false );

	/**
	 * Creates the handlers of a socket.
	 *
	 * @param socket The socket.
	 */
	SocketEvents( BoxSocket socket ) {
		this.socket = socket;
	}

	/**
	 * Tells whether a loop owns the incoming data, so the blocking calls that read it must not be used.
	 *
	 * @return True when a data handler or an accept handler is attached.
	 */
	boolean ownsInput() {
		return this.onLine != null || this.onData != null || this.onDatagram != null || this.onAccept != null;
	}

	/**
	 * Tells whether the calling thread is the loop of this socket.
	 *
	 * @return True on the loop thread.
	 */
	boolean onLoopThread() {
		return Thread.currentThread() == this.loop;
	}

	/**
	 * Sets the handler that runs when the loop starts. Attach it before the data handler.
	 *
	 * @param handler The function, called with the socket.
	 */
	void open( Function handler ) {
		this.onOpen = remember( handler );
	}

	/**
	 * Sets the handler that runs once when the socket closes.
	 *
	 * @param handler The function, called with the socket.
	 */
	void close( Function handler ) {
		this.onClose = remember( handler );
	}

	/**
	 * Sets the handler that runs for errors.
	 *
	 * @param handler The function, called with the error and the socket.
	 */
	void error( Function handler ) {
		this.onError = remember( handler );
	}

	/**
	 * Sets the line handler and starts the read loop.
	 *
	 * @param handler The function, called with the line and the socket.
	 */
	void line( Function handler ) {
		requireNoOther( "onLine", this.onData != null || this.onDatagram != null );
		this.onLine = remember( handler );
		startReading( "onLine" );
	}

	/**
	 * Sets the data handler and starts the read loop.
	 *
	 * @param handler The function, called with the bytes and the socket.
	 */
	void data( Function handler ) {
		requireNoOther( "onData", this.onLine != null || this.onDatagram != null );
		this.onData = remember( handler );
		startReading( "onData" );
	}

	/**
	 * Sets the datagram handler and starts the receive loop.
	 *
	 * @param handler The function, called with the datagram struct and the socket.
	 */
	void datagram( Function handler ) {
		requireNoOther( "onDatagram", this.onLine != null || this.onData != null );
		this.onDatagram = remember( handler );
		startReading( "onDatagram" );
	}

	/**
	 * Sets the client handler. The accept loop starts when the socket listens, or at once when it already does.
	 *
	 * @param handler The function, called with the client socket.
	 */
	void accept( Function handler ) {
		this.onAccept = remember( handler );
		if ( this.socket.isListening() ) {
			startAccepting();
		}
	}

	/**
	 * Starts the accept loop when a client handler is attached. Called when the socket starts to listen.
	 */
	void listening() {
		if ( this.onAccept != null ) {
			startAccepting();
		}
	}

	/**
	 * Runs the close handler once. Called when the socket closes, from any thread.
	 */
	void closed() {
		Function handler = this.onClose;
		if ( handler == null || !this.closeFired.compareAndSet( false, true ) ) {
			return;
		}
		Thread.startVirtualThread( () -> {
			logger().info( "{} closed", this.socket );
			call( handler, this.socket );
		} );
	}

	/**
	 * Keeps a handler and the context it will run in.
	 *
	 * @param handler The function.
	 *
	 * @return The same function.
	 */
	private Function remember( Function handler ) {
		if ( handler == null ) {
			throw SocketErrors.error( "The handler must be a function" );
		}
		if ( this.context == null ) {
			IBoxContext parent = handler instanceof Closure closure ? closure.getDeclaringContext() : null;
			if ( parent == null ) {
				parent = RequestBoxContext.getCurrent();
			}
			this.context = parent == null
			    ? new ScriptingRequestBoxContext( BoxRuntime.getInstance().getRuntimeContext() )
			    : new ThreadBoxContext( parent );
		}
		return handler;
	}

	/**
	 * Fails when a handler of another kind of data is attached already.
	 *
	 * @param name  The handler being attached.
	 * @param other Whether a handler of another kind exists.
	 */
	private static void requireNoOther( String name, boolean other ) {
		if ( other ) {
			throw SocketErrors
			    .error( name + "() cannot be used together with another data handler: a socket delivers lines, bytes or datagrams, not two of them" );
		}
	}

	/**
	 * Starts the read loop of a connected socket, or of a bound UDP socket, once.
	 *
	 * @param name The handler being attached, for the error message.
	 */
	private synchronized void startReading( String name ) {
		if ( this.loop != null ) {
			return;
		}
		if ( this.socket.type().equals( "udp" ) ? !this.socket.isOpen() : !this.socket.isConnected() ) {
			throw SocketErrors.error( name + "() needs a connected socket. Connect it first, then attach the handler." );
		}
		this.loop = Thread.ofVirtual().name( "socket-read-" + System.identityHashCode( this.socket ) ).unstarted( this::readLoop );
		this.loop.start();
	}

	/**
	 * Starts the accept loop once.
	 */
	private synchronized void startAccepting() {
		if ( this.loop != null ) {
			return;
		}
		this.loop = Thread.ofVirtual().name( "socket-accept-" + System.identityHashCode( this.socket ) ).unstarted( this::acceptLoop );
		this.loop.start();
	}

	/**
	 * Reads lines, bytes or datagrams until the socket ends, and calls the handler for each.
	 */
	private void readLoop() {
		logger().info( "{} reading", this.socket );
		call( this.onOpen, this.socket );
		try {
			while ( this.socket.isOpen() ) {
				Object		item;
				Function	handler;
				if ( this.onLine != null ) {
					item	= this.socket.readLine( 0 );
					handler	= this.onLine;
				} else if ( this.onData != null ) {
					item	= this.socket.read( CHUNK_BYTES, 0 );
					handler	= this.onData;
				} else {
					item	= this.socket.receive( DATAGRAM_BYTES, 0 );
					handler	= this.onDatagram;
				}
				if ( item == null ) {
					break;
				}
				if ( !call( handler, item, this.socket ) ) {
					break;
				}
			}
		} catch ( BoxSocketException e ) {
			if ( this.socket.isOpen() ) {
				fail( e );
			}
		} catch ( RuntimeException e ) {
			fail( e );
		} finally {
			this.socket.close();
		}
	}

	/**
	 * Accepts clients until the socket closes, and gives each to the client handler on a thread of its own.
	 */
	private void acceptLoop() {
		logger().info( "{} accepting", this.socket );
		call( this.onOpen, this.socket );
		try {
			while ( this.socket.isOpen() ) {
				BoxSocket client = this.socket.accept( 0 );
				logger().info( "{} accepted {}", this.socket, client );
				Thread.startVirtualThread( () -> serve( client ) );
			}
		} catch ( BoxSocketException e ) {
			if ( this.socket.isOpen() ) {
				fail( e );
			}
		} catch ( RuntimeException e ) {
			fail( e );
		} finally {
			this.socket.close();
		}
	}

	/**
	 * Gives a client to the client handler. A client the handler fails on is closed, unless an error handler took over.
	 *
	 * @param client The accepted socket.
	 */
	private void serve( BoxSocket client ) {
		if ( !call( this.onAccept, client ) ) {
			client.close();
		}
	}

	/**
	 * Calls a handler and keeps an error in it from ending the thread.
	 *
	 * @param handler   The handler, or null to do nothing.
	 * @param arguments The arguments.
	 *
	 * @return False when the loop should end: the handler failed and no error handler took over.
	 */
	private boolean call( Function handler, Object... arguments ) {
		if ( handler == null ) {
			return true;
		}
		try {
			this.context.invokeFunction( handler, arguments );
			return true;
		} catch ( RuntimeException e ) {
			logger().error( "{} handler failed: {}", this.socket, e.getMessage(), e );
			Function errors = this.onError;
			if ( errors == null || handler == errors ) {
				return false;
			}
			try {
				this.context.invokeFunction( errors, new Object[] { e, this.socket } );
				return true;
			} catch ( RuntimeException inner ) {
				logger().error( "{} error handler failed: {}", this.socket, inner.getMessage(), inner );
				return false;
			}
		}
	}

	/**
	 * Reports an error of the socket itself, a failed read or a loop that cannot go on, to the log and the error handler. The socket is closed after it.
	 *
	 * @param e The error.
	 */
	private void fail( RuntimeException e ) {
		logger().error( "{} failed: {}", this.socket, e.getMessage(), e );
		Function errors = this.onError;
		if ( errors == null ) {
			return;
		}
		try {
			this.context.invokeFunction( errors, new Object[] { e, this.socket } );
		} catch ( RuntimeException inner ) {
			logger().error( "{} error handler failed: {}", this.socket, inner.getMessage(), inner );
		}
	}

	/**
	 * Gives the <code>socket</code> logger.
	 *
	 * @return The logger.
	 */
	private static Logger logger() {
		return BoxRuntime.getInstance().getLoggingService().SOCKET_LOGGER;
	}

}
