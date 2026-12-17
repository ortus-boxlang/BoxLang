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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.channels.ClosedChannelException;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.List;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

import ortus.boxlang.runtime.dynamic.casters.StringCaster;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Function;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.exceptions.BoxSocketException;

/**
 * The object <code>socketNew()</code> returns: one fluent socket of type <code>unix</code>, <code>tcp</code> or <code>udp</code>.
 * <p>
 * A socket moves through states. A new socket is {@code bind}-ed and {@code listen}-ed (a server), or {@code connect}-ed (a client), or for UDP
 * bound and used at once. {@code accept} on a listening socket returns a new connected socket. Setup methods return the socket so calls chain:
 *
 * <pre>
 * server = socketNew( "unix" ).bind( path ).mode( "0600" ).listen();
 * client = server.accept();
 * line = client.readLine();
 * </pre>
 * <p>
 * A blocking call blocks only the calling thread, and {@link #close()} from another thread makes a blocked call throw. Reading is not meant to be
 * done from two threads at once on the same socket.
 */
public class BoxSocket {

	/**
	 * Where a socket is in its life.
	 */
	private enum State {
		/** Created, nothing done yet. */
		NEW,
		/** Bound to an address, not listening yet. */
		BOUND,
		/** Listening for connections. */
		LISTENING,
		/** Connected to another socket, or a UDP socket that can send and receive. */
		CONNECTED,
		/** Closed for good. */
		CLOSED
	}

	/**
	 * The longest line <code>readLine()</code> accepts, in bytes, so a peer cannot fill the memory.
	 */
	private static final int			MAX_LINE_BYTES			= 16 * 1024 * 1024;

	/**
	 * The size of a UDP datagram that <code>receive()</code> reads by default.
	 */
	private static final int			DEFAULT_DATAGRAM_BYTES	= 65507;

	/**
	 * The connection backlog when <code>listen()</code> gets none.
	 */
	private static final int			DEFAULT_BACKLOG			= 50;

	/**
	 * The kind of socket.
	 */
	private final SocketType			type;

	/**
	 * The character set of text read and written.
	 */
	private final Charset				charset;

	/**
	 * The TLS settings, or null when TLS is off.
	 */
	private TlsOptions					tls;

	/**
	 * How long blocking calls wait in milliseconds by default, 0 for without limit.
	 */
	private volatile int				defaultTimeoutMs;

	/**
	 * Whether this socket came from <code>accept()</code>, which decides the TLS role of <code>startTls()</code>.
	 */
	private final boolean				accepted;

	/**
	 * The current state.
	 */
	private volatile State				state					= State.NEW;

	/**
	 * The host given to <code>bind()</code> for TCP and UDP.
	 */
	private String						bindHost;

	/**
	 * The port given to <code>bind()</code> for TCP and UDP.
	 */
	private int							bindPort;

	/**
	 * The path given to <code>bind()</code> for a Unix socket.
	 */
	private String						bindPath;

	/**
	 * The file permissions given to <code>mode()</code> for a Unix socket, or null.
	 */
	private String						mode;

	/**
	 * The host a TCP client connected to, which <code>startTls()</code> checks the certificate against.
	 */
	private String						connectedHost;

	/**
	 * The listener of a listening TCP or Unix socket.
	 */
	private volatile StreamListener		listener;

	/**
	 * The connection of a connected TCP or Unix socket.
	 */
	private volatile StreamConnection	connection;

	/**
	 * The socket of a UDP socket.
	 */
	private volatile DatagramSocket		datagram;

	/**
	 * Whether the connection is encrypted.
	 */
	private volatile boolean			encrypted				= false;

	/**
	 * Bytes read from the connection that no call asked for yet.
	 */
	private byte[]						pending					= new byte[ 8192 ];

	/**
	 * Where the unread bytes of {@link #pending} start.
	 */
	private int							pendingStart			= 0;

	/**
	 * Where the unread bytes of {@link #pending} end.
	 */
	private int							pendingEnd				= 0;

	/**
	 * Guards the read side of a connection.
	 */
	private final Object				readLock				= new Object();

	/**
	 * The event handlers of this socket and the threads that run them.
	 */
	private final SocketEvents			events					= new SocketEvents( this );

	/**
	 * Guards the write side of a connection.
	 */
	private final Object				writeLock				= new Object();

	/**
	 * Creates a new socket.
	 *
	 * @param type      The kind of socket.
	 * @param charset   The character set of text read and written.
	 * @param tls       The TLS settings, or null for none.
	 * @param timeoutMs The default wait of blocking calls in milliseconds, 0 for without limit.
	 */
	public BoxSocket( SocketType type, Charset charset, TlsOptions tls, int timeoutMs ) {
		this.type				= type;
		this.charset			= charset;
		this.tls				= tls;
		this.defaultTimeoutMs	= timeoutMs;
		this.accepted			= false;
	}

	/**
	 * Creates the socket for a connection a listener accepted.
	 *
	 * @param parent     The listening socket it came from.
	 * @param connection The accepted connection.
	 * @param encrypted  Whether the connection is already encrypted.
	 */
	private BoxSocket( BoxSocket parent, StreamConnection connection, boolean encrypted ) {
		this.type				= parent.type;
		this.charset			= parent.charset;
		this.tls				= parent.tls;
		this.defaultTimeoutMs	= parent.defaultTimeoutMs;
		this.accepted			= true;
		this.connection			= connection;
		this.encrypted			= encrypted;
		this.state				= State.CONNECTED;
	}

	// ---- setup ----

	/**
	 * Binds a Unix socket to a file path. The socket starts to listen on {@link #listen()}.
	 *
	 * @param path The path of the socket file. It must not exist.
	 *
	 * @return This socket.
	 */
	public BoxSocket bind( String path ) {
		requireType( "bind", SocketType.UNIX );
		requireState( "bind", State.NEW );
		this.bindPath	= path;
		this.state		= State.BOUND;
		return this;
	}

	/**
	 * Binds a TCP or UDP socket to all interfaces.
	 *
	 * @param port The port, 0 for any free port.
	 *
	 * @return This socket.
	 */
	public BoxSocket bind( Number port ) {
		return bind( "0.0.0.0", port );
	}

	/**
	 * Binds a TCP or UDP socket to a host and port. A TCP socket starts to listen on {@link #listen()}, a UDP socket is ready at once.
	 *
	 * @param host The host or address of an interface, such as <code>127.0.0.1</code>.
	 * @param port The port, 0 for any free port.
	 *
	 * @return This socket.
	 */
	public BoxSocket bind( String host, Number port ) {
		if ( this.type == SocketType.UNIX ) {
			throw SocketErrors.error( "bind() of a unix socket takes a path, not a host and port" );
		}
		requireState( "bind", State.NEW );
		this.bindHost	= host;
		this.bindPort	= port.intValue();
		if ( this.type == SocketType.UDP ) {
			try {
				this.datagram	= new DatagramSocket( new InetSocketAddress( host, this.bindPort ) );
				this.state		= State.CONNECTED;
			} catch ( IOException e ) {
				throw SocketErrors.error( "Could not bind the udp socket to " + host + ":" + port + ": " + e.getMessage(), e );
			}
		} else {
			this.state = State.BOUND;
		}
		return this;
	}

	/**
	 * Sets the file permissions of the socket file a Unix socket creates, for example <code>"0600"</code>. Call it before {@link #listen()}.
	 *
	 * @param permissions Three or four octal digits.
	 *
	 * @return This socket.
	 */
	public BoxSocket mode( String permissions ) {
		requireType( "mode", SocketType.UNIX );
		requireState( "mode", State.NEW, State.BOUND );
		this.mode = permissions;
		return this;
	}

	/**
	 * Sets how long blocking calls wait by default.
	 *
	 * @param ms The wait in milliseconds, 0 for without limit.
	 *
	 * @return This socket.
	 */
	public BoxSocket timeout( Number ms ) {
		this.defaultTimeoutMs = nonNegative( ms, "timeout" );
		return this;
	}

	/**
	 * Starts listening with the default backlog.
	 *
	 * @return This socket.
	 */
	public BoxSocket listen() {
		return listen( DEFAULT_BACKLOG );
	}

	/**
	 * Starts listening for connections. The socket must be bound with {@link #bind(String)} or {@link #bind(String, Number)}.
	 *
	 * @param backlog How many connections may wait to be accepted.
	 *
	 * @return This socket.
	 */
	public BoxSocket listen( Number backlog ) {
		if ( this.type == SocketType.UDP ) {
			throw SocketErrors.error( "listen() is for stream sockets, a udp socket receives with receive()" );
		}
		requireState( "listen", State.BOUND );
		int queue = nonNegative( backlog, "backlog" );
		try {
			if ( this.type == SocketType.UNIX ) {
				this.listener = new UnixListener( this.bindPath, queue, this.mode );
			} else {
				this.listener = new TcpListener( tcpServer( queue ) );
			}
			this.state = State.LISTENING;
		} catch ( IOException e ) {
			throw SocketErrors.error( "Could not listen on " + describeBinding() + ": " + e.getMessage(), e );
		}
		this.events.listening();
		return this;
	}

	/**
	 * Starts listening with the default backlog and gives each client to a function, on a thread of its own.
	 *
	 * @param onAccept The function, called with the client socket.
	 *
	 * @return This socket.
	 */
	public BoxSocket listen( Function onAccept ) {
		this.events.accept( onAccept );
		return listen();
	}

	/**
	 * Creates the bound server socket of a TCP listener, with TLS when it is on.
	 *
	 * @param backlog How many connections may wait to be accepted.
	 *
	 * @return The bound server socket.
	 *
	 * @throws IOException when the address is taken or not available.
	 */
	private ServerSocket tcpServer( int backlog ) throws IOException {
		ServerSocket server;
		if ( this.tls == null ) {
			server = new ServerSocket();
		} else {
			SSLServerSocket secure = ( SSLServerSocket ) this.tls.serverContext().getServerSocketFactory().createServerSocket();
			secure.setEnabledProtocols( new String[] { "TLSv1.3", "TLSv1.2" } );
			secure.setNeedClientAuth( this.tls.clientAuthRequired() );
			server = secure;
		}
		server.setReuseAddress( true );
		server.bind( new InetSocketAddress( this.bindHost, this.bindPort ), backlog );
		return server;
	}

	/**
	 * Connects a Unix socket to a listening one.
	 *
	 * @param path The path of the socket file.
	 *
	 * @return This socket.
	 */
	public BoxSocket connect( String path ) {
		requireType( "connect", SocketType.UNIX );
		requireState( "connect", State.NEW );
		try {
			java.nio.channels.SocketChannel channel = java.nio.channels.SocketChannel.open( java.net.StandardProtocolFamily.UNIX );
			try {
				channel.connect( java.net.UnixDomainSocketAddress.of( path ) );
				this.connection = new UnixConnection( channel );
			} catch ( IOException | RuntimeException e ) {
				channel.close();
				throw e;
			}
			this.state = State.CONNECTED;
		} catch ( IOException e ) {
			throw SocketErrors.error( "Could not connect to " + path + ": " + e.getMessage(), e );
		}
		return this;
	}

	/**
	 * Connects a TCP socket to a server, doing the TLS handshake when TLS is on.
	 *
	 * @param host The host name or address of the server.
	 * @param port The port of the server.
	 *
	 * @return This socket.
	 */
	public BoxSocket connect( String host, Number port ) {
		requireType( "connect", SocketType.TCP );
		requireState( "connect", State.NEW );
		Socket raw = new Socket();
		try {
			raw.connect( new InetSocketAddress( host, port.intValue() ), this.defaultTimeoutMs );
			this.connectedHost = host;
			if ( this.tls != null ) {
				raw				= layerTlsClient( raw, host, port.intValue() );
				this.encrypted	= true;
			}
			this.connection	= new TcpConnection( raw );
			this.state		= State.CONNECTED;
		} catch ( SocketTimeoutException e ) {
			closeQuietly( raw );
			throw SocketErrors.timeout( "connect", this.defaultTimeoutMs );
		} catch ( IOException e ) {
			closeQuietly( raw );
			throw SocketErrors.error( "Could not connect to " + host + ":" + port + ": " + e.getMessage(), e );
		}
		return this;
	}

	/**
	 * Upgrades a connected TCP socket to TLS with the TLS settings it was created with, or the defaults.
	 *
	 * @return This socket.
	 */
	public BoxSocket startTls() {
		return startTls( this.tls == null ? Boolean.TRUE : null );
	}

	/**
	 * Upgrades a connected TCP socket to TLS in place, for protocols such as SMTP or IMAP that start in plain text. Call it after the
	 * plain text part of the conversation, when no unread bytes are left. On a socket from <code>accept()</code> this socket acts as the TLS server.
	 *
	 * @param options <code>true</code> for the defaults, or a struct of TLS settings, or null to keep the settings the socket was created with.
	 *
	 * @return This socket.
	 */
	public BoxSocket startTls( Object options ) {
		requireType( "startTls", SocketType.TCP );
		requireState( "startTls", State.CONNECTED );
		if ( this.encrypted ) {
			throw SocketErrors.error( "The socket is already using TLS" );
		}
		synchronized ( this.readLock ) {
			if ( this.pendingEnd > this.pendingStart ) {
				throw SocketErrors
				    .error( "startTls() needs all received bytes to be read first, " + ( this.pendingEnd - this.pendingStart ) + " bytes are unread" );
			}
			if ( options != null ) {
				this.tls = TlsOptions.from( options );
			}
			TcpConnection	plain	= ( TcpConnection ) this.connection;
			Socket			raw		= plain.socket();
			try {
				Socket secure;
				if ( this.accepted ) {
					secure = this.tls.serverContext().getSocketFactory().createSocket( raw, new ByteArrayInputStream( new byte[ 0 ] ), true );
					SSLSocket server = ( SSLSocket ) secure;
					server.setUseClientMode( false );
					server.setNeedClientAuth( this.tls.clientAuthRequired() );
					server.setEnabledProtocols( new String[] { "TLSv1.3", "TLSv1.2" } );
					server.startHandshake();
				} else {
					secure = layerTlsClient( raw, this.connectedHost, raw.getPort() );
				}
				this.connection	= new TcpConnection( secure );
				this.encrypted	= true;
			} catch ( IOException e ) {
				closeQuietly( raw );
				this.state = State.CLOSED;
				throw SocketErrors.error( "The TLS handshake failed: " + e.getMessage(), e );
			}
		}
		return this;
	}

	/**
	 * Layers a TLS client over a connected socket and does the handshake.
	 *
	 * @param raw  The connected plain socket.
	 * @param host The host that was connected to.
	 * @param port The port that was connected to.
	 *
	 * @return The TLS socket, which owns the plain one.
	 *
	 * @throws IOException when the handshake fails, for example because the certificate is not trusted or does not match the host.
	 */
	private Socket layerTlsClient( Socket raw, String host, int port ) throws IOException {
		SSLContext			context	= this.tls.clientContext();
		SSLSocketFactory	factory	= context.getSocketFactory();
		String				name	= this.tls.serverName() == null ? host : this.tls.serverName();
		SSLSocket			secure	= ( SSLSocket ) factory.createSocket( raw, name, port, true );
		SSLParameters		params	= secure.getSSLParameters();
		if ( this.tls.verify() ) {
			params.setEndpointIdentificationAlgorithm( "HTTPS" );
		}
		if ( this.tls.serverName() != null ) {
			params.setServerNames( List.of( new SNIHostName( this.tls.serverName() ) ) );
		}
		params.setProtocols( new String[] { "TLSv1.3", "TLSv1.2" } );
		secure.setSSLParameters( params );
		secure.setSoTimeout( this.defaultTimeoutMs );
		secure.startHandshake();
		return secure;
	}

	// ---- servers ----

	/**
	 * Waits for a connection with the default timeout.
	 *
	 * @return The connected socket.
	 */
	public BoxSocket accept() {
		return accept( null );
	}

	/**
	 * Waits for a connection on a listening socket.
	 *
	 * @param timeoutMs How long to wait in milliseconds, 0 for without limit, null for the default timeout.
	 *
	 * @return A new connected socket for the client.
	 */
	public BoxSocket accept( Number timeoutMs ) {
		requireNoHandlers( "accept" );
		requireState( "accept", State.LISTENING );
		int				wait	= timeoutOf( timeoutMs );
		StreamListener	current	= this.listener;
		try {
			StreamConnection	accepted	= current.accept( wait );
			boolean				secure		= current instanceof TcpListener tcp && tcp.isTls();
			return new BoxSocket( this, accepted, secure );
		} catch ( SocketTimeoutException e ) {
			throw SocketErrors.timeout( "accept", wait );
		} catch ( IOException | java.nio.channels.ClosedSelectorException e ) {
			throw failure( "accept", e );
		}
	}

	// ---- stream I/O ----

	/**
	 * Reads one line with the default timeout.
	 *
	 * @return The line without its line ending, or null at the end of the stream.
	 */
	public String readLine() {
		return readLine( null );
	}

	/**
	 * Reads one line. A line ends at a line feed, and a carriage return before it is dropped.
	 *
	 * @param timeoutMs How long to wait for data in milliseconds, 0 for without limit, null for the default timeout.
	 *
	 * @return The line without its line ending, or null at the end of the stream.
	 */
	public String readLine( Number timeoutMs ) {
		requireNoHandlers( "readLine" );
		StreamConnection	current	= requireConnection( "readLine" );
		int					wait	= timeoutOf( timeoutMs );
		synchronized ( this.readLock ) {
			try {
				while ( true ) {
					for ( int i = this.pendingStart; i < this.pendingEnd; i++ ) {
						if ( this.pending[ i ] == '\n' ) {
							int		end		= i > this.pendingStart && this.pending[ i - 1 ] == '\r' ? i - 1 : i;
							String	line	= new String( this.pending, this.pendingStart, end - this.pendingStart, this.charset );
							this.pendingStart = i + 1;
							return line;
						}
					}
					if ( this.pendingEnd - this.pendingStart > MAX_LINE_BYTES ) {
						throw SocketErrors.error( "A line is longer than " + MAX_LINE_BYTES + " bytes" );
					}
					if ( fill( current, wait ) < 0 ) {
						if ( this.pendingEnd > this.pendingStart ) {
							String rest = new String( this.pending, this.pendingStart, this.pendingEnd - this.pendingStart, this.charset );
							this.pendingStart = this.pendingEnd = 0;
							return rest;
						}
						return null;
					}
				}
			} catch ( SocketTimeoutException e ) {
				throw SocketErrors.timeout( "readLine", wait );
			} catch ( IOException | java.nio.channels.ClosedSelectorException e ) {
				throw failure( "readLine", e );
			}
		}
	}

	/**
	 * Reads more bytes into the pending buffer.
	 *
	 * @param current The connection to read from.
	 * @param wait    How long to wait for data in milliseconds, 0 for without limit.
	 *
	 * @return The number of bytes added, or -1 at the end of the stream.
	 *
	 * @throws IOException when the read fails or times out.
	 */
	private int fill( StreamConnection current, int wait ) throws IOException {
		if ( this.pendingStart == this.pendingEnd ) {
			this.pendingStart = this.pendingEnd = 0;
		}
		if ( this.pendingEnd == this.pending.length ) {
			if ( this.pendingStart > 0 ) {
				System.arraycopy( this.pending, this.pendingStart, this.pending, 0, this.pendingEnd - this.pendingStart );
				this.pendingEnd		-= this.pendingStart;
				this.pendingStart	= 0;
			} else {
				this.pending = Arrays.copyOf( this.pending, this.pending.length * 2 );
			}
		}
		int count = current.read( this.pending, this.pendingEnd, this.pending.length - this.pendingEnd, wait );
		if ( count > 0 ) {
			this.pendingEnd += count;
		}
		return count;
	}

	/**
	 * Reads some bytes with the default timeout.
	 *
	 * @param maxBytes The most bytes to return.
	 *
	 * @return The bytes read, at least one, or null at the end of the stream.
	 */
	public byte[] read( Number maxBytes ) {
		return read( maxBytes, null );
	}

	/**
	 * Reads some bytes: whatever has arrived, up to a limit, waiting only when nothing is there.
	 *
	 * @param maxBytes  The most bytes to return.
	 * @param timeoutMs How long to wait for data in milliseconds, 0 for without limit, null for the default timeout.
	 *
	 * @return The bytes read, at least one, or null at the end of the stream.
	 */
	public byte[] read( Number maxBytes, Number timeoutMs ) {
		requireNoHandlers( "read" );
		StreamConnection	current	= requireConnection( "read" );
		int					wait	= timeoutOf( timeoutMs );
		int					limit	= nonNegative( maxBytes, "maxBytes" );
		if ( limit == 0 ) {
			return new byte[ 0 ];
		}
		synchronized ( this.readLock ) {
			try {
				if ( this.pendingEnd == this.pendingStart && fill( current, wait ) < 0 ) {
					return null;
				}
				int		count	= Math.min( limit, this.pendingEnd - this.pendingStart );
				byte[]	result	= Arrays.copyOfRange( this.pending, this.pendingStart, this.pendingStart + count );
				this.pendingStart += count;
				return result;
			} catch ( SocketTimeoutException e ) {
				throw SocketErrors.timeout( "read", wait );
			} catch ( IOException | java.nio.channels.ClosedSelectorException e ) {
				throw failure( "read", e );
			}
		}
	}

	/**
	 * Writes text or bytes to the connection.
	 *
	 * @param data A string, written in the socket character set, or binary data.
	 *
	 * @return This socket.
	 */
	public BoxSocket write( Object data ) {
		StreamConnection	current	= requireConnection( "write" );
		byte[]				bytes	= bytesOf( "write", data );
		synchronized ( this.writeLock ) {
			try {
				current.write( bytes );
			} catch ( IOException | java.nio.channels.ClosedSelectorException e ) {
				throw failure( "write", e );
			}
		}
		return this;
	}

	/**
	 * Writes text and a line feed to the connection.
	 *
	 * @param text The text of the line.
	 *
	 * @return This socket.
	 */
	public BoxSocket writeLine( Object text ) {
		return write( StringCaster.cast( text ) + "\n" );
	}

	/**
	 * Sends anything the socket still holds. Writes go out at once, so this only checks that the socket is connected.
	 *
	 * @return This socket.
	 */
	public BoxSocket flush() {
		requireConnection( "flush" );
		return this;
	}

	// ---- datagrams ----

	/**
	 * Sends one UDP datagram. A socket that was not bound gets any free port.
	 *
	 * @param data Text or binary data, up to the size of one datagram.
	 * @param host The host or address to send to.
	 * @param port The port to send to.
	 *
	 * @return This socket.
	 */
	public BoxSocket send( Object data, String host, Number port ) {
		requireType( "send", SocketType.UDP );
		requireOpen( "send" );
		byte[] bytes = bytesOf( "send", data );
		try {
			datagramSocket().send( new DatagramPacket( bytes, bytes.length, InetAddress.getByName( host ), port.intValue() ) );
		} catch ( IOException e ) {
			throw failure( "send", e );
		}
		return this;
	}

	/**
	 * Receives one UDP datagram with the default timeout.
	 *
	 * @return A struct with <code>data</code> (binary) and <code>address</code> (the sender's <code>host</code> and <code>port</code>).
	 */
	public IStruct receive() {
		return receive( DEFAULT_DATAGRAM_BYTES, null );
	}

	/**
	 * Receives one UDP datagram with the default timeout.
	 *
	 * @param maxBytes The size of the largest datagram to accept. Longer ones are cut.
	 *
	 * @return A struct with <code>data</code> (binary) and <code>address</code> (the sender's <code>host</code> and <code>port</code>).
	 */
	public IStruct receive( Number maxBytes ) {
		return receive( maxBytes, null );
	}

	/**
	 * Receives one UDP datagram.
	 *
	 * @param maxBytes  The size of the largest datagram to accept. Longer ones are cut.
	 * @param timeoutMs How long to wait in milliseconds, 0 for without limit, null for the default timeout.
	 *
	 * @return A struct with <code>data</code> (binary) and <code>address</code> (the sender's <code>host</code> and <code>port</code>).
	 */
	public IStruct receive( Number maxBytes, Number timeoutMs ) {
		requireNoHandlers( "receive" );
		requireType( "receive", SocketType.UDP );
		requireOpen( "receive" );
		int	wait	= timeoutOf( timeoutMs );
		int	limit	= nonNegative( maxBytes, "maxBytes" );
		try {
			DatagramSocket	socket	= datagramSocket();
			byte[]			buffer	= new byte[ limit ];
			DatagramPacket	packet	= new DatagramPacket( buffer, buffer.length );
			socket.setSoTimeout( wait );
			socket.receive( packet );
			IStruct from = new Struct();
			from.put( Key.host, packet.getAddress().getHostAddress() );
			from.put( Key.port, packet.getPort() );
			IStruct result = new Struct();
			result.put( Key.data, Arrays.copyOf( packet.getData(), packet.getLength() ) );
			result.put( Key.address, from );
			return result;
		} catch ( SocketTimeoutException e ) {
			throw SocketErrors.timeout( "receive", wait );
		} catch ( IOException e ) {
			throw failure( "receive", e );
		}
	}

	/**
	 * Gives the UDP socket, binding it to any free port first when it is not bound.
	 *
	 * @return The UDP socket.
	 *
	 * @throws IOException when the socket cannot be bound.
	 */
	private synchronized DatagramSocket datagramSocket() throws IOException {
		if ( this.datagram == null ) {
			this.datagram	= new DatagramSocket();
			this.state		= State.CONNECTED;
		}
		return this.datagram;
	}

	// ---- state ----

	/**
	 * Whether the socket is not closed.
	 *
	 * @return True until {@link #close()} is called.
	 */
	public boolean isOpen() {
		return this.state != State.CLOSED;
	}

	/**
	 * Whether the socket is connected, or is a UDP socket ready to send and receive.
	 *
	 * @return True for a connected stream socket or a bound UDP socket.
	 */
	public boolean isConnected() {
		return this.state == State.CONNECTED;
	}

	/**
	 * Whether the socket listens for connections.
	 *
	 * @return True after {@link #listen()}.
	 */
	public boolean isListening() {
		return this.state == State.LISTENING;
	}

	/**
	 * Whether the connection is encrypted.
	 *
	 * @return True once TLS is on.
	 */
	public boolean isEncrypted() {
		return this.encrypted;
	}

	/**
	 * The kind of socket.
	 *
	 * @return <code>unix</code>, <code>tcp</code> or <code>udp</code>.
	 */
	public String type() {
		return this.type.boxName();
	}

	/**
	 * The local address of the socket.
	 *
	 * @return A struct with <code>host</code> and <code>port</code>, or with <code>path</code> for a Unix socket. It is empty before the socket is bound.
	 */
	public IStruct address() {
		IStruct result = new Struct();
		if ( this.listener != null ) {
			return this.listener.localAddress();
		}
		if ( this.connection != null ) {
			return this.connection.localAddress();
		}
		if ( this.datagram != null ) {
			return TcpConnection.address( this.datagram.getLocalSocketAddress() );
		}
		if ( this.bindPath != null ) {
			result.put( Key.path, this.bindPath );
		}
		return result;
	}

	/**
	 * The address of the other end of a connection.
	 *
	 * @return A struct with <code>host</code> and <code>port</code>, or with <code>path</code> for a Unix socket. It is empty when there is no connection.
	 */
	public IStruct remoteAddress() {
		StreamConnection current = this.connection;
		return current == null ? new Struct() : current.remoteAddress();
	}

	/**
	 * Closes the socket. A call that waits on it throws. Closing a listening Unix socket removes its socket file. Closing twice is fine.
	 *
	 * @return This socket.
	 */
	public BoxSocket close() {
		this.state = State.CLOSED;
		StreamListener		currentListener		= this.listener;
		StreamConnection	currentConnection	= this.connection;
		DatagramSocket		currentDatagram		= this.datagram;
		if ( currentListener != null ) {
			currentListener.close();
		}
		if ( currentConnection != null ) {
			currentConnection.close();
		}
		if ( currentDatagram != null ) {
			currentDatagram.close();
		}
		this.events.closed();
		return this;
	}

	// ---- event handlers ----

	/**
	 * Sets a function that runs once when the read loop starts. Attach it before the data handler, because attaching that starts the loop.
	 *
	 * @param handler The function, called with the socket.
	 *
	 * @return This socket.
	 */
	public BoxSocket onOpen( Function handler ) {
		this.events.open( handler );
		return this;
	}

	/**
	 * Sets a function that runs once when the socket closes, whoever closes it.
	 *
	 * @param handler The function, called with the socket.
	 *
	 * @return This socket.
	 */
	public BoxSocket onClose( Function handler ) {
		this.events.close( handler );
		return this;
	}

	/**
	 * Sets a function that runs for an error in a handler or in the socket. Without one, the error is logged and the socket is closed.
	 *
	 * @param handler The function, called with the error and the socket.
	 *
	 * @return This socket.
	 */
	public BoxSocket onError( Function handler ) {
		this.events.error( handler );
		return this;
	}

	/**
	 * Sets a function that runs for each line, and starts reading on a thread of its own. After this the blocking read calls are not available.
	 *
	 * @param handler The function, called with the line and the socket.
	 *
	 * @return This socket.
	 */
	public BoxSocket onLine( Function handler ) {
		this.events.line( handler );
		return this;
	}

	/**
	 * Sets a function that runs for each chunk of bytes that arrives, and starts reading on a thread of its own.
	 *
	 * @param handler The function, called with the bytes and the socket.
	 *
	 * @return This socket.
	 */
	public BoxSocket onData( Function handler ) {
		this.events.data( handler );
		return this;
	}

	/**
	 * Sets a function that runs for each UDP datagram, and starts receiving on a thread of its own.
	 *
	 * @param handler The function, called with a struct of <code>data</code> and <code>address</code>, and the socket.
	 *
	 * @return This socket.
	 */
	public BoxSocket onDatagram( Function handler ) {
		this.events.datagram( handler );
		return this;
	}

	/**
	 * Sets a function that runs for each client of a listening socket, on a thread of its own.
	 *
	 * @param handler The function, called with the client socket.
	 *
	 * @return This socket.
	 */
	public BoxSocket onAccept( Function handler ) {
		this.events.accept( handler );
		return this;
	}

	/**
	 * Fails when handlers own the incoming data, because a blocking read would take bytes away from them.
	 *
	 * @param call The name of the method, for the error message.
	 */
	private void requireNoHandlers( String call ) {
		if ( this.events.ownsInput() && !this.events.onLoopThread() ) {
			throw SocketErrors.error( call + "() cannot be used on a socket with handlers, they read it" );
		}
	}

	/**
	 * Describes the socket for printing.
	 *
	 * @return The type, the state and the address.
	 */
	@Override
	public String toString() {
		return "socket[" + this.type.boxName() + ", " + this.state.name().toLowerCase() + ", " + address() + "]";
	}

	// ---- helpers ----

	/**
	 * Gives the connection of a connected stream socket.
	 *
	 * @param call The name of the method, for the error message.
	 *
	 * @return The connection.
	 */
	private StreamConnection requireConnection( String call ) {
		if ( this.type == SocketType.UDP ) {
			throw SocketErrors.error( call + "() is for stream sockets, a udp socket uses send() and receive()" );
		}
		requireState( call, State.CONNECTED );
		return this.connection;
	}

	/**
	 * Checks that the socket is of the kind a method needs.
	 *
	 * @param call     The name of the method, for the error message.
	 * @param required The kind the method needs.
	 */
	private void requireType( String call, SocketType required ) {
		if ( this.type != required ) {
			throw SocketErrors.error( call + "() is for " + required.boxName() + " sockets, this socket is " + this.type.boxName() );
		}
	}

	/**
	 * Checks that the socket is in one of the states a method needs.
	 *
	 * @param call    The name of the method, for the error message.
	 * @param allowed The states the method works in.
	 */
	private void requireState( String call, State... allowed ) {
		State current = this.state;
		for ( State candidate : allowed ) {
			if ( current == candidate ) {
				return;
			}
		}
		if ( current == State.CLOSED ) {
			throw SocketErrors.error( call + "() cannot be used, the socket is closed" );
		}
		throw SocketErrors.error( call + "() cannot be used on a socket that is " + current.name().toLowerCase() );
	}

	/**
	 * Checks that the socket is not closed.
	 *
	 * @param call The name of the method, for the error message.
	 */
	private void requireOpen( String call ) {
		if ( this.state == State.CLOSED ) {
			throw SocketErrors.error( call + "() cannot be used, the socket is closed" );
		}
	}

	/**
	 * Works out how long a call waits.
	 *
	 * @param override The wait given to the call, or null.
	 *
	 * @return The wait in milliseconds, 0 for without limit.
	 */
	private int timeoutOf( Number override ) {
		return override == null ? this.defaultTimeoutMs : nonNegative( override, "timeout" );
	}

	/**
	 * Turns the data of <code>write()</code> or <code>send()</code> into bytes: binary data as it is, anything else as text in the socket character set.
	 *
	 * @param call The method name, for the error message.
	 * @param data Binary data, or a value that casts to a string.
	 *
	 * @return The bytes to send.
	 */
	private byte[] bytesOf( String call, Object data ) {
		if ( data instanceof byte[] binary ) {
			return binary;
		}
		String text = StringCaster.cast( data, false );
		if ( text == null ) {
			throw SocketErrors.error( call + "() takes a string or binary data" );
		}
		return text.getBytes( this.charset );
	}

	/**
	 * Reads a number argument that must not be negative.
	 *
	 * @param value The argument.
	 * @param name  The argument name, for the error message.
	 *
	 * @return The value as an int.
	 */
	private static int nonNegative( Number value, String name ) {
		if ( value == null || value.doubleValue() < 0 ) {
			throw SocketErrors.error( "The argument " + name + " must be zero or more" );
		}
		return value.intValue();
	}

	/**
	 * Turns an I/O failure into the exception BoxLang code sees: a closed socket is said to be closed.
	 *
	 * @param call  The name of the method that failed.
	 * @param cause The Java exception.
	 *
	 * @return The exception to throw.
	 */
	private BoxSocketException failure( String call, Exception cause ) {
		if ( this.state == State.CLOSED || cause instanceof ClosedChannelException || cause instanceof java.nio.channels.ClosedSelectorException ) {
			return SocketErrors.error( call + "() failed, the socket is closed", cause );
		}
		return SocketErrors.error( call + "() failed: " + cause.getMessage(), cause );
	}

	/**
	 * Describes what a listener was asked to bind, for error messages.
	 *
	 * @return The path of a Unix socket, or the host and port.
	 */
	private String describeBinding() {
		return this.type == SocketType.UNIX ? this.bindPath : this.bindHost + ":" + this.bindPort;
	}

	/**
	 * Closes a socket and ignores a failure to do so.
	 *
	 * @param socket The socket to close.
	 */
	private static void closeQuietly( Socket socket ) {
		try {
			socket.close();
		} catch ( IOException e ) {
			// nothing more to do for a socket that did not close
		}
	}

}
