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
package ortus.boxlang.runtime.net.ssl;

import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * A TLS endpoint parsed from a single {@code security.ssl.trust.importCertsFromHosts} entry.
 * <p>
 * Only the host and an optional port survive parsing. A scheme, path, query and fragment are
 * discarded silently, so {@code https://internal.corp/some/path} and {@code internal.corp:443}
 * resolve to the same target. A bracketed IPv6 literal is required when a host contains colons,
 * as in {@code [::1]:8443}.
 *
 * @param host The host name, or the bare address of a bracketed IPv6 literal.
 * @param port The TLS port, defaulting to {@link #DEFAULT_PORT} when the entry names none.
 */
public record CertImportTarget( String host, int port ) {

	/**
	 * The port assumed when an entry does not name one.
	 */
	public static final int DEFAULT_PORT = 443;

	/**
	 * Parses one configuration entry into a host and port.
	 *
	 * @param raw The raw entry, which may include a scheme, a path and an explicit port.
	 *
	 * @return The parsed target.
	 *
	 * @throws BoxRuntimeException If the entry is null or blank, because a blank entry is a
	 *                             configuration mistake rather than something to skip quietly.
	 */
	public static CertImportTarget parse( String raw ) {
		return parse( raw, null );
	}

	/**
	 * Parses an entry, using the supplied port when the entry itself names none. An explicit port in
	 * the entry always wins, since it is unambiguous about what was typed.
	 *
	 * @param raw          The raw entry, which may include a scheme, a path and an explicit port.
	 * @param fallbackPort The port to use when the entry names none, or null for the default.
	 *
	 * @return The parsed target.
	 *
	 * @throws BoxRuntimeException If the entry is null or blank.
	 */
	public static CertImportTarget parse( String raw, Integer fallbackPort ) {
		if ( raw == null || raw.trim().isEmpty() ) {
			throw new BoxRuntimeException( "importCertsFromHosts entries may not be blank" );
		}

		int		fallback	= ( fallbackPort == null || fallbackPort <= 0 || fallbackPort > 65535 ) ? DEFAULT_PORT : fallbackPort;
		String	value		= raw.trim();

		// Drop the scheme. It carries no meaning here: the entry names a TLS endpoint.
		int		schemeIndex	= value.indexOf( "://" );
		if ( schemeIndex > -1 ) {
			value = value.substring( schemeIndex + 3 );
		}

		// Drop a path, query or fragment. Only the endpoint decides which certificate is presented.
		int end = value.length();
		for ( char stop : new char[] { '/', '?', '#' } ) {
			int index = value.indexOf( stop );
			if ( index > -1 && index < end ) {
				end = index;
			}
		}
		value = value.substring( 0, end );

		String	host	= value;
		int		port	= fallback;

		if ( value.startsWith( "[" ) ) {
			// Bracketed IPv6 literal, optionally followed by ":port".
			int close = value.indexOf( ']' );
			if ( close > -1 ) {
				host = value.substring( 1, close );
				int colon = value.indexOf( ':', close );
				if ( colon > -1 ) {
					port = parsePort( value.substring( colon + 1 ), fallback );
				}
			}
		} else {
			// A single colon separates host from port. More than one means a bare IPv6 address,
			// which carries no port.
			int colon = value.indexOf( ':' );
			if ( colon > -1 && colon == value.lastIndexOf( ':' ) ) {
				host	= value.substring( 0, colon );
				port	= parsePort( value.substring( colon + 1 ), fallback );
			}
		}

		if ( host.isEmpty() ) {
			throw new BoxRuntimeException( "importCertsFromHosts entry [" + raw + "] does not contain a host" );
		}

		return new CertImportTarget( host, port );
	}

	/**
	 * Reads a port, falling back when the text is not a usable port number.
	 *
	 * @param value    The text following the port separator.
	 * @param fallback The port to use when the text is not numeric or out of range.
	 *
	 * @return The parsed port, or the fallback.
	 */
	private static int parsePort( String value, int fallback ) {
		try {
			int port = Integer.parseInt( value.trim() );
			return ( port > 0 && port <= 65535 ) ? port : fallback;
		} catch ( NumberFormatException e ) {
			return fallback;
		}
	}

	/**
	 * Renders the target as {@code host:port}, bracketing a host that contains colons.
	 *
	 * @return The endpoint in textual form.
	 */
	@Override
	public String toString() {
		return this.host.indexOf( ':' ) > -1 ? "[" + this.host + "]:" + this.port : this.host + ":" + this.port;
	}
}
