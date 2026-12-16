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

import java.util.Locale;

import ortus.boxlang.runtime.scopes.Key;

/**
 * The kinds of socket <code>socketNew()</code> can create.
 */
public enum SocketType {

	/**
	 * A Unix domain stream socket, addressed by a file path.
	 */
	UNIX( "unix" ),

	/**
	 * A TCP stream socket, addressed by a host and a port.
	 */
	TCP( "tcp" ),

	/**
	 * A UDP datagram socket, addressed by a host and a port.
	 */
	UDP( "udp" );

	/**
	 * The key of the type, as BoxLang code writes it.
	 */
	private final Key key;

	/**
	 * Creates a type.
	 *
	 * @param name The lowercase name BoxLang code uses for the type.
	 */
	SocketType( String name ) {
		this.key = Key.of( name );
	}

	/**
	 * Reads a type name, ignoring case.
	 *
	 * @param name The type given to <code>socketNew()</code>.
	 *
	 * @return The matching type.
	 *
	 * @throws ortus.boxlang.runtime.types.exceptions.BoxRuntimeException of type <code>SocketException</code> when the name is not a socket type.
	 */
	public static SocketType parse( String name ) {
		try {
			return SocketType.valueOf( name.trim().toUpperCase( Locale.ROOT ) );
		} catch ( IllegalArgumentException e ) {
			throw SocketErrors.error( "Invalid socket type [" + name + "]. Valid types are: unix, tcp, udp" );
		}
	}

	/**
	 * The lowercase name of the type, as BoxLang code writes it.
	 *
	 * @return <code>unix</code>, <code>tcp</code> or <code>udp</code>.
	 */
	public String boxName() {
		return this.key.getName();
	}

	/**
	 * The key of the type, as BoxLang code writes it.
	 *
	 * @return The key <code>unix</code>, <code>tcp</code> or <code>udp</code>.
	 */
	public Key getKey() {
		return this.key;
	}

}
