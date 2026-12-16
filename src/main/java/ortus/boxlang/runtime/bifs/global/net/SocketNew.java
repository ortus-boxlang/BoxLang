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
package ortus.boxlang.runtime.bifs.global.net;

import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.UnsupportedCharsetException;
import java.util.Set;

import ortus.boxlang.runtime.bifs.BIF;
import ortus.boxlang.runtime.bifs.BoxBIF;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.net.socket.BoxSocket;
import ortus.boxlang.runtime.net.socket.SocketErrors;
import ortus.boxlang.runtime.net.socket.SocketType;
import ortus.boxlang.runtime.net.socket.TlsOptions;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Argument;
import ortus.boxlang.runtime.types.IStruct;

/**
 * Implements <code>socketNew()</code>, which creates the fluent {@link BoxSocket} object for Unix domain, TCP and UDP sockets.
 */
@BoxBIF( description = "Create a fluent socket: unix, tcp or udp, with optional TLS" )
public class SocketNew extends BIF {

	/**
	 * The key of the socket type in the struct form of the first argument.
	 */
	private static final Key			TYPE_KEY	= Key.of( "type" );

	/**
	 * The key of the TLS settings.
	 */
	private static final Key			TLS_KEY		= Key.of( "tls" );

	/**
	 * The key of the character set.
	 */
	private static final Key			CHARSET_KEY	= Key.of( "charset" );

	/**
	 * The key of the default timeout.
	 */
	private static final Key			TIMEOUT_KEY	= Key.of( "timeout" );

	/**
	 * The key of the options argument.
	 */
	private static final Key			OPTIONS_KEY	= Key.of( "options" );

	/**
	 * The option names <code>socketNew()</code> understands.
	 */
	private static final Set<String>	OPTIONS		= Set.of( "type", "tls", "charset", "timeout" );

	/**
	 * Constructor
	 */
	public SocketNew() {
		super();
		declaredArguments = new Argument[] {
		    new Argument( true, Argument.ANY, Key.type ),
		    new Argument( false, Argument.STRUCT, OPTIONS_KEY )
		};
	}

	/**
	 * Creates a new, unopened socket. The socket is fluent: setup methods return it, so a server or a client is made in one expression.
	 * <p>
	 * The first argument is the type, a string, or a struct that holds the type and the options together:
	 *
	 * <pre>
	 * socketNew( "tcp", { tls: true, timeout: 5000 } )
	 * socketNew( { type: "tcp", tls: true, timeout: 5000 } )
	 * </pre>
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param arguments Argument scope for the BIF.
	 *
	 * @argument.type The type of socket: <code>unix</code> (a file path), <code>tcp</code> (host and port) or <code>udp</code> (datagrams). A struct holds the
	 *                type and the options.
	 *
	 * @argument.options A struct of options. <code>tls</code> is <code>true</code> or a struct (<code>verify</code>, <code>trust</code>, <code>clientCert</code>,
	 *                   <code>clientCertPassword</code>, <code>serverName</code>, <code>clientAuth</code>) and works for <code>tcp</code> only.
	 *                   <code>charset</code> is the character set of text (default UTF-8). <code>timeout</code> is how long blocking calls wait by default,
	 *                   in milliseconds (default: without limit).
	 *
	 * @return A {@link BoxSocket}.
	 */
	@Override
	public BoxSocket _invoke( IBoxContext context, ArgumentsScope arguments ) {
		Object	first	= arguments.get( Key.type );
		IStruct	options	= arguments.getAsStruct( OPTIONS_KEY );
		String	typeName;
		if ( first instanceof IStruct struct ) {
			if ( options != null ) {
				throw SocketErrors.error( "socketNew() takes a struct of options as the first argument or as the second, not both" );
			}
			options = struct;
			Object type = struct.get( TYPE_KEY );
			if ( type == null ) {
				throw SocketErrors.error( "The struct given to socketNew() needs a type: unix, tcp or udp" );
			}
			typeName = String.valueOf( type );
		} else {
			typeName = String.valueOf( first );
		}
		SocketType type = SocketType.parse( typeName );
		if ( options != null ) {
			for ( Key key : options.keySet() ) {
				if ( !OPTIONS.contains( key.getName().toLowerCase() ) ) {
					throw SocketErrors.error( "Unknown socket option [" + key.getName() + "]. Valid options are: type, tls, charset, timeout" );
				}
			}
		}
		TlsOptions tls = options == null ? null : TlsOptions.from( options.get( TLS_KEY ) );
		if ( tls != null && type != SocketType.TCP ) {
			throw SocketErrors.error( "TLS is supported for tcp sockets only, not " + type.boxName() );
		}
		return new BoxSocket( type, charset( options ), tls, timeout( options ) );
	}

	/**
	 * Reads the <code>charset</code> option.
	 *
	 * @param options The options, or null.
	 *
	 * @return The character set, UTF-8 when not given.
	 */
	private static Charset charset( IStruct options ) {
		Object name = options == null ? null : options.get( CHARSET_KEY );
		if ( name == null ) {
			return Charset.forName( "UTF-8" );
		}
		try {
			return Charset.forName( String.valueOf( name ) );
		} catch ( IllegalCharsetNameException | UnsupportedCharsetException e ) {
			throw SocketErrors.error( "Unknown charset [" + name + "]", e );
		}
	}

	/**
	 * Reads the <code>timeout</code> option.
	 *
	 * @param options The options, or null.
	 *
	 * @return The default wait in milliseconds, 0 when not given.
	 */
	private static int timeout( IStruct options ) {
		Object value = options == null ? null : options.get( TIMEOUT_KEY );
		if ( value == null ) {
			return 0;
		}
		if ( ! ( value instanceof Number number ) || number.doubleValue() < 0 ) {
			throw SocketErrors.error( "The socket option timeout must be a number of milliseconds, zero or more" );
		}
		return number.intValue();
	}

}
