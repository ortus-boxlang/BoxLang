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

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * Tests the parsing of {@code security.ssl.trust.importCertsFromHosts} entries, where only the host and an optional port
 * survive and a scheme, path, query and fragment are discarded.
 */
public class CertImportTargetTest {

	/**
	 * Verifies that a bare host defaults to port 443.
	 */
	@Test
	@DisplayName( "A bare host defaults to port 443" )
	public void testBareHost() {
		CertImportTarget target = CertImportTarget.parse( "internal.corp" );
		assertThat( target.host() ).isEqualTo( "internal.corp" );
		assertThat( target.port() ).isEqualTo( 443 );
	}

	/**
	 * Verifies that an explicit port is read.
	 */
	@Test
	@DisplayName( "An explicit port is honoured" )
	public void testExplicitPort() {
		CertImportTarget target = CertImportTarget.parse( "internal.corp:8443" );
		assertThat( target.host() ).isEqualTo( "internal.corp" );
		assertThat( target.port() ).isEqualTo( 8443 );
	}

	/**
	 * Verifies that a scheme, path, query and fragment are discarded, which is what lets someone
	 * paste a URL out of habit and still get a usable entry.
	 */
	@Test
	@DisplayName( "A scheme, path, query and fragment are discarded" )
	public void testSchemeAndPathDiscarded() {
		assertThat( CertImportTarget.parse( "https://internal.corp/some/path" ) ).isEqualTo( new CertImportTarget( "internal.corp", 443 ) );
		assertThat( CertImportTarget.parse( "https://internal.corp/p#frag" ) ).isEqualTo( new CertImportTarget( "internal.corp", 443 ) );
		assertThat( CertImportTarget.parse( "internal.corp/?q=1" ) ).isEqualTo( new CertImportTarget( "internal.corp", 443 ) );
	}

	/**
	 * Verifies that an http scheme still resolves to port 443, because a certificate only exists on
	 * a TLS port and the scheme carries no meaning here.
	 */
	@Test
	@DisplayName( "An http scheme still resolves to 443" )
	public void testHttpSchemeStillUsesTlsPort() {
		assertThat( CertImportTarget.parse( "http://internal.corp" ).port() ).isEqualTo( 443 );
	}

	/**
	 * Verifies that a bracketed IPv6 literal parses with and without a port, and that the brackets
	 * are not kept as part of the host.
	 */
	@Test
	@DisplayName( "A bracketed IPv6 literal is parsed" )
	public void testBracketedIpv6() {
		assertThat( CertImportTarget.parse( "[::1]:8443" ) ).isEqualTo( new CertImportTarget( "::1", 8443 ) );
		assertThat( CertImportTarget.parse( "[2001:db8::1]" ) ).isEqualTo( new CertImportTarget( "2001:db8::1", 443 ) );
	}

	/**
	 * Verifies that an unbracketed IPv6 address is kept whole rather than split on a colon, since a
	 * split there would produce a nonsense host.
	 */
	@Test
	@DisplayName( "An unbracketed IPv6 address is kept whole" )
	public void testUnbracketedIpv6HasNoPort() {
		assertThat( CertImportTarget.parse( "2001:db8::1" ) ).isEqualTo( new CertImportTarget( "2001:db8::1", 443 ) );
	}

	/**
	 * Verifies that surrounding whitespace is ignored and a non-numeric or out of range port falls
	 * back to the default.
	 */
	@Test
	@DisplayName( "Whitespace is trimmed and a bad port falls back to 443" )
	public void testLooseInput() {
		assertThat( CertImportTarget.parse( "  internal.corp  " ) ).isEqualTo( new CertImportTarget( "internal.corp", 443 ) );
		assertThat( CertImportTarget.parse( "internal.corp:notaport" ).port() ).isEqualTo( 443 );
		assertThat( CertImportTarget.parse( "internal.corp:99999" ).port() ).isEqualTo( 443 );
	}

	/**
	 * Verifies that a blank entry is rejected rather than silently ignored, because it is a
	 * configuration mistake.
	 */
	@Test
	@DisplayName( "A blank entry is rejected" )
	public void testBlankEntryRejected() {
		assertThrows( BoxRuntimeException.class, () -> CertImportTarget.parse( "   " ) );
		assertThrows( BoxRuntimeException.class, () -> CertImportTarget.parse( null ) );
	}

	/**
	 * Verifies that rendering an IPv6 host puts the brackets back, so the result is a usable
	 * endpoint rather than an ambiguous one.
	 */
	@Test
	@DisplayName( "IPv6 hosts are bracketed when rendered" )
	public void testToStringBracketsIpv6() {
		assertThat( new CertImportTarget( "::1", 8443 ).toString() ).isEqualTo( "[::1]:8443" );
		assertThat( new CertImportTarget( "internal.corp", 443 ).toString() ).isEqualTo( "internal.corp:443" );
	}

	/**
	 * Verifies that a caller-supplied port is used when the entry names none, which is how the BIF's
	 * port argument and the configuration share one parser.
	 */
	@Test
	@DisplayName( "A caller-supplied port is used when the entry names none" )
	public void testFallbackPort() {
		assertThat( CertImportTarget.parse( "internal.corp", 8443 ) ).isEqualTo( new CertImportTarget( "internal.corp", 8443 ) );
		assertThat( CertImportTarget.parse( "https://internal.corp/path", 8443 ).port() ).isEqualTo( 8443 );
	}

	/**
	 * Verifies that a port written into the entry beats the caller-supplied port, since the entry is
	 * unambiguous about what was typed.
	 */
	@Test
	@DisplayName( "An explicit port in the entry beats the caller-supplied port" )
	public void testExplicitPortWins() {
		assertThat( CertImportTarget.parse( "https://internal.corp:9443", 8443 ).port() ).isEqualTo( 9443 );
		assertThat( CertImportTarget.parse( "[::1]:9443", 8443 ).port() ).isEqualTo( 9443 );
		assertThat( CertImportTarget.parse( "internal.corp:9443", 8443 ).port() ).isEqualTo( 9443 );
	}

	/**
	 * Verifies that a null or out of range caller-supplied port falls back to 443.
	 */
	@Test
	@DisplayName( "A null or out of range fallback port falls back to 443" )
	public void testFallbackPortBounds() {
		assertThat( CertImportTarget.parse( "internal.corp", null ).port() ).isEqualTo( 443 );
		assertThat( CertImportTarget.parse( "internal.corp", 0 ).port() ).isEqualTo( 443 );
		assertThat( CertImportTarget.parse( "internal.corp", 99999 ).port() ).isEqualTo( 443 );
	}
}
