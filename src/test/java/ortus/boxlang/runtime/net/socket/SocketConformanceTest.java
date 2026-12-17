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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;

/**
 * Runs the socket conformance scripts in <code>src/test/resources/socket-conformance</code>. The same scripts run on MatchBox, which implements
 * the same <code>socketNew()</code> API, so a script that passes here and there shows both runtimes behave alike. A script fails by throwing.
 */
public class SocketConformanceTest {

	/**
	 * The folder of the conformance scripts.
	 */
	private static final Path	SCRIPTS			= Path.of( "src/test/resources/socket-conformance" );

	/**
	 * The system setting that tells the TLS script where the generated certificates are.
	 */
	private static final String	CERT_SETTING	= "SOCKET_TEST_CERT_DIR";

	/**
	 * The BoxLang runtime shared by the tests.
	 */
	static BoxRuntime			instance;

	/**
	 * The folder of the generated certificates.
	 */
	@TempDir
	static Path					certificates;

	/**
	 * Starts the runtime and generates the certificates.
	 *
	 * @throws Exception when the certificates cannot be generated.
	 */
	@BeforeAll
	public static void setUp() throws Exception {
		instance = BoxRuntime.getInstance( true );
		SocketTlsFixtures.writeTo( certificates );
		System.setProperty( CERT_SETTING, certificates.toString() );
	}

	/**
	 * Removes the system setting again.
	 */
	@AfterAll
	public static void tearDown() {
		System.clearProperty( CERT_SETTING );
	}

	/**
	 * Lists the conformance scripts.
	 *
	 * @return The script files, in name order.
	 *
	 * @throws IOException when the folder cannot be read.
	 */
	static Stream<Path> scripts() throws IOException {
		try ( Stream<Path> files = Files.list( SCRIPTS ) ) {
			return files.filter( file -> file.getFileName().toString().endsWith( ".bxs" ) ).sorted().toList().stream();
		}
	}

	/**
	 * Runs one conformance script. The script throws when a check fails, which fails the test.
	 *
	 * @param script The script file.
	 *
	 * @throws IOException when the script cannot be read.
	 */
	@DisplayName( "Conformance script" )
	@ParameterizedTest( name = "{0}" )
	@MethodSource( "scripts" )
	public void testScript( Path script ) throws IOException {
		// The unix socket script sets POSIX permissions on the socket file, which Windows does not have
		Assumptions.assumeFalse( script.getFileName().toString().startsWith( "02_unix" ) && System.getProperty( "os.name" ).toLowerCase().contains( "win" ),
		    "unix sockets with file permissions are not tested on Windows" );
		IBoxContext context = new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		instance.executeSource( Files.readString( script ), context );
	}

}
