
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

package ortus.boxlang.runtime.bifs.global.encryption;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.scopes.IScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.scopes.VariablesScope;
import ortus.boxlang.runtime.types.exceptions.BoxIOException;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.util.EncryptionUtil;

public class HashTest {

	static BoxRuntime	instance;
	IBoxContext			context;
	IScope				variables;
	static Key			result	= new Key( "result" );

	@BeforeAll
	public static void setUp() {
		instance = BoxRuntime.getInstance( true );
	}

	@AfterAll
	public static void teardown() {

	}

	@BeforeEach
	public void setupEach() {
		context		= new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		variables	= context.getScopeNearby( VariablesScope.name );
	}

	@DisplayName( "It tests the BIF Hash on a string" )
	@Test
	public void testHashString() {
		instance.executeSource(
		    """
		    result = hash( "Hash me baby!" );
		    """,
		    context );
		var result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
		assertThat( variables.getAsString( Key.of( "result" ) ).length() ).isEqualTo( 32 );
	}

	@DisplayName( "It tests the BIF Hash40 on a string" )
	@Test
	public void testHash40String() {
		instance.executeSource(
		    """
		    result = hash40( "Hash me baby!" );
		    """,
		    context );
		var result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
		assertThat( variables.getAsString( Key.of( "result" ) ).length() ).isEqualTo( 40 );
	}

	@DisplayName( "It tests the BIF Hash on a struct" )
	@Test
	public void testHashStruct() {
		instance.executeSource(
		    """
		    result = hash( { "action" : "Hash me baby!" } );
		    """,
		    context );
		var result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
		assertThat( variables.getAsString( Key.of( "result" ) ).length() ).isEqualTo( 32 );
	}

	@DisplayName( "It tests the BIF Hash on a array" )
	@Test
	public void testHashArray() {
		instance.executeSource(
		    """
		    result = hash( [ "Hash me baby!" ] );
		    """,
		    context );
		var result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
		assertThat( variables.getAsString( Key.of( "result" ) ).length() ).isEqualTo( 32 );
	}

	@DisplayName( "It tests the BIF Hash on a string with a different algorithm" )
	@Test
	public void testHashStringAlgorithm() {
		instance.executeSource(
		    """
		    result = hash( "Hash me baby!", "sha512", "utf-16" );
		    """,
		    context );
		var result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
		assertThat( variables.getAsString( Key.of( "result" ) ).length() ).isEqualTo( 128 );
	}

	@DisplayName( "It tests that an invalid algorithm will throw an error" )
	@Test
	public void testHashAlgorithmError() {
		assertThrows(
		    BoxRuntimeException.class,
		    () -> instance.executeSource(
		        """
		        result = hash( "Hash me baby!", "ickyalgorithm" );
		        """,
		        context )
		);

	}

	@DisplayName( "It tests the BIF Hash on a string with an encoding" )
	@Test
	public void testHashEncodedString() {
		instance.executeSource(
		    """
		    result = hash( "Hash me baby!", "md5", "utf-16" );
		    """,
		    context );
		var result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
		assertThat( variables.getAsString( Key.of( "result" ) ).length() ).isEqualTo( 32 );
	}

	@DisplayName( "It tests the BIF Hash on a string with a number of iterations" )
	@Test
	public void testHashIterationsString() {
		instance.executeSource(
		    """
		    result = hash( "Hash me baby!", "md5", "utf-16", 10 );
		    """,
		    context );
		var result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
		assertThat( variables.getAsString( Key.of( "result" ) ).length() ).isEqualTo( 32 );
	}

	@DisplayName( "It tests the String.hash member function" )
	@Test
	public void testMemberString() {
		instance.executeSource(
		    """
		    result = "Hash me baby!".hash();
		    """,
		    context );
		var result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
		assertThat( variables.getAsString( Key.of( "result" ) ).length() ).isEqualTo( 32 );
	}

	@DisplayName( "Tests quick hash algorithm" )
	@Test
	public void testQuickHash() {
		instance.executeSource(
		    """
		    result = hash( "foo", "QUICK" );
		    """,
		    context );
		assertThat( variables.getAsString( Key.of( "result" ) ).length() ).isEqualTo( 16 );
		assertThat( variables.getAsString( Key.of( "result" ) ) ).isEqualTo( "4d780c14822d4653" );
	}

	@DisplayName( "It will provide a consistent output and handle iterations correctly" )
	@Test
	public void testIterations() {
		instance.executeSource(
		    """
		    result = hash("hello world", "md5", "utf-8");
		    """,
		    context );
		assertThat( variables.getAsString( Key.of( "result" ) ) ).isEqualTo( "5eb63bbbe01eeed093cb22bb8f5acdc3" );
		instance.executeSource(
		    """
		    result = hash("hello world", "md5", "utf-8", 1 );
		    """,
		    context );
		assertThat( variables.getAsString( Key.of( "result" ) ) ).isEqualTo( "5eb63bbbe01eeed093cb22bb8f5acdc3" );
		instance.executeSource(
		    """
		    result = hash("hello world", "md5", "utf-8", 2 );
		    """,
		    context );
		assertThat( variables.getAsString( Key.of( "result" ) ) ).isEqualTo( "241d8a27c836427bd7f04461b60e7359" );
		instance.executeSource(
		    """
		    result = hash("hello world", "md5", "utf-8", 3 );
		    """,
		    context );
		assertThat( variables.getAsString( Key.of( "result" ) ) ).isEqualTo( "765ee851263ecc8bdb38f7f13bb137ea" );
		instance.executeSource(
		    """
		    result = hash("hello world", "md5", "utf-8", 4 );
		    """,
		    context );
		assertThat( variables.getAsString( Key.of( "result" ) ) ).isEqualTo( "9074036bc3f46203468c06b09b303fb5" );
		instance.executeSource(
		    """
		    result = hash("hello world", "md5", "utf-8", 5 );
		    """,
		    context );
		assertThat( variables.getAsString( Key.of( "result" ) ) ).isEqualTo( "58113448b78dec752c533eba7f5eab99" );
	}

	@DisplayName( "It tests that a hash of a string and its bytes will be equal" )
	@Test
	public void hashStringAndBytesEqual() {
		instance.executeSource(
		    """
		    testString = "Hash me baby!";
		          assert hash( testString ) == hash( testString.getBytes() );
		          """,
		    context );

	}

	@DisplayName( "It hashes the raw bytes from a self-extracting file" )
	@Test
	public void hashSelfExtractingFileBytes() throws IOException {
		Path	selfExtractingFile	= Files.createTempFile( "boxlang-self-extracting", ".bin" );
		byte[]	textHeader			= "#!/bin/sh\necho launcher\n".getBytes( "UTF-8" );
		byte[]	binaryPayload		= new byte[] { 0, 1, 2, ( byte ) 0xFF, 3, 4 };
		byte[]	contents			= new byte[ textHeader.length + binaryPayload.length ];
		System.arraycopy( textHeader, 0, contents, 0, textHeader.length );
		System.arraycopy( binaryPayload, 0, contents, textHeader.length, binaryPayload.length );
		Files.write( selfExtractingFile, contents );

		variables.put( Key.of( "testFile" ), selfExtractingFile.toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = hash( fileReadBinary( variables.testFile ), "MD5" );
		    """,
		    context );

		assertThat( variables.getAsString( Key.of( "result" ) ) ).isEqualTo( "006d22594c086707b7eec8fc67071850" );
		Files.deleteIfExists( selfExtractingFile );
	}

	/**
	 * Verifies that hash( isFile = true ) gives the same digest as hashing the file's bytes, for every common algorithm, on a file larger
	 * than the read buffer so several chunks are digested (BL-2885).
	 *
	 * @throws IOException When the temporary file cannot be written.
	 */
	@DisplayName( "It hashes a file in chunks with isFile" )
	@Test
	public void hashFileInChunks() throws IOException {
		Path	largeFile	= Files.createTempFile( "boxlang-hash-file", ".bin" );
		byte[]	contents	= new byte[ EncryptionUtil.FILE_HASH_BUFFER_SIZE * 3 + 17 ];
		for ( int i = 0; i < contents.length; i++ ) {
			contents[ i ] = ( byte ) ( i % 251 );
		}
		Files.write( largeFile, contents );
		variables.put( Key.of( "testFile" ), largeFile.toAbsolutePath().toString() );
		try {
			instance.executeSource(
			    """
			    for ( algorithm in [ "MD5", "SHA-1", "SHA-256", "SHA-512" ] ) {
			    	assert hash( input = variables.testFile, algorithm = algorithm, isFile = true ) == hash( fileReadBinary( variables.testFile ), algorithm );
			    }
			    assert hash( input = variables.testFile, algorithm = "SHA-256", numIterations = 3, isFile = true )
			    	== hash( fileReadBinary( variables.testFile ), "SHA-256", "utf-8", 3 );
			    assert hash40( input = variables.testFile, isFile = true ) == hash( fileReadBinary( variables.testFile ), "SHA1" );
			    """,
			    context );
		} finally {
			Files.deleteIfExists( largeFile );
		}
	}

	/**
	 * Verifies that hash( isFile = true ) of an empty file is the digest of no bytes, and that without isFile a string that names an existing
	 * file is still hashed as text (BL-2885).
	 *
	 * @throws IOException When the temporary file cannot be written.
	 */
	@DisplayName( "It hashes an empty file, and hashes a path as text without isFile" )
	@Test
	public void hashEmptyFileAndPathText() throws IOException {
		Path emptyFile = Files.createTempFile( "boxlang-hash-empty", ".bin" );
		variables.put( Key.of( "testFile" ), emptyFile.toAbsolutePath().toString() );
		try {
			instance.executeSource(
			    """
			    emptyHash = hash( input = variables.testFile, algorithm = "SHA-256", isFile = true );
			    textHash = hash( variables.testFile, "SHA-256" );
			    """,
			    context );
			assertThat( variables.getAsString( Key.of( "emptyHash" ) ) )
			    .isEqualTo( "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855" );
			assertThat( variables.getAsString( Key.of( "textHash" ) ) )
			    .isEqualTo( EncryptionUtil.hash( emptyFile.toAbsolutePath().toString().getBytes( "UTF-8" ), "SHA-256", 1 ) );
		} finally {
			Files.deleteIfExists( emptyFile );
		}
	}

	/**
	 * Verifies that hash( isFile = true ) throws for a missing path, for a folder, and with the quick algorithm (BL-2885).
	 *
	 * @throws IOException When the temporary folder cannot be created.
	 */
	@DisplayName( "It refuses a missing path, a folder and the quick algorithm with isFile" )
	@Test
	public void hashFileErrors() throws IOException {
		Path folder = Files.createTempDirectory( "boxlang-hash-folder" );
		variables.put( Key.of( "testFolder" ), folder.toAbsolutePath().toString() );
		try {
			assertThrows( BoxIOException.class,
			    () -> instance.executeSource( "hash( input = variables.testFolder & \"/missing.bin\", isFile = true )", context ) );
			assertThrows( BoxIOException.class, () -> instance.executeSource( "hash( input = variables.testFolder, isFile = true )", context ) );
			assertThrows( BoxRuntimeException.class,
			    () -> instance.executeSource( "hash( input = variables.testFolder, algorithm = \"quick\", isFile = true )", context ) );
		} finally {
			Files.deleteIfExists( folder );
		}
	}

	/**
	 * Verifies that EncryptionUtil.checksum honours its algorithm argument; it used to ignore it and always return MD5 (BL-2885).
	 *
	 * @throws IOException When the temporary file cannot be written.
	 */
	@DisplayName( "EncryptionUtil.checksum uses the algorithm it is given" )
	@Test
	public void checksumHonoursAlgorithm() throws IOException {
		Path file = Files.createTempFile( "boxlang-checksum", ".txt" );
		Files.writeString( file, "abc" );
		try {
			assertThat( EncryptionUtil.checksum( file, "SHA-256" ) )
			    .isEqualTo( "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad" );
			assertThat( EncryptionUtil.checksum( file ) ).isEqualTo( "900150983cd24fb0d6963f7d28e17f72" );
		} finally {
			Files.deleteIfExists( file );
		}
	}

}
