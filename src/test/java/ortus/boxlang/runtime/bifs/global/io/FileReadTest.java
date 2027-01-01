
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

package ortus.boxlang.runtime.bifs.global.io;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.net.URI;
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
import ortus.boxlang.runtime.types.exceptions.BoxValidationException;
import ortus.boxlang.runtime.util.FileSystemUtil;

public class FileReadTest {

	static BoxRuntime	instance;
	IBoxContext			context;
	IScope				variables;
	static Key			result			= new Key( "result" );
	static String		testTextFile	= "src/test/resources/tmp/fileReadTest/text.txt";
	static String		testURLFile		= "https://raw.githubusercontent.com/ColdBox/coldbox-platform/development/license.txt";
	static String		testURLImage	= "https://ortus-public.s3.amazonaws.com/logos/ortus-medium.jpg";
	static String		testBinaryFile	= "src/test/resources/tmp/fileReadTest/test.jpg";
	static String		testKeyFile		= "src/test/resources/tmp/fileReadTest/test.key";
	static String		testCertFile	= "src/test/resources/tmp/fileReadTest/test.pem";
	static String		tmpDirectory	= "src/test/resources/tmp/fileReadTest";

	@BeforeAll
	public static void setUp() throws IOException {
		instance = BoxRuntime.getInstance( true );

		if ( !FileSystemUtil.exists( testTextFile ) ) {
			FileSystemUtil.write( testTextFile, "file read test!".getBytes( "UTF-8" ), true );
		}

		if ( !FileSystemUtil.exists( testKeyFile ) ) {
			FileSystemUtil.write( testKeyFile, "-----BEGIN PRIVATE KEY-----".getBytes( "UTF-8" ), true );
		}

		if ( !FileSystemUtil.exists( testCertFile ) ) {
			FileSystemUtil.write( testCertFile, "-----BEGIN CERTIFICATE-----".getBytes( "UTF-8" ), true );
		}

		if ( !FileSystemUtil.exists( testBinaryFile ) ) {
			BufferedInputStream urlStream = new BufferedInputStream( URI.create( testURLImage ).toURL().openStream() );
			FileSystemUtil.write( testBinaryFile, urlStream.readAllBytes(), true );
		}

	}

	@AfterAll
	public static void teardown() throws IOException {

		if ( FileSystemUtil.exists( tmpDirectory ) ) {
			FileSystemUtil.deleteDirectory( tmpDirectory, true );
		}

	}

	@BeforeEach
	public void setupEach() {
		context		= new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		variables	= context.getScopeNearby( VariablesScope.name );
	}

	@DisplayName( "It tests the ability to read a text file" )
	@Test
	public void testTextFileRead() {
		variables.put( Key.of( "testFile" ), Path.of( testTextFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = fileRead( variables.testFile );
		    """,
		    context );
		String result = variables.getAsString( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
		assertThat( result ).isEqualTo( "file read test!" );
	}

	@DisplayName( "It tests the ability to read a URL text file" )
	@Test
	public void testURLFileRead() {
		variables.put( Key.of( "testFile" ), testURLFile );
		instance.executeSource(
		    """
		    result = fileRead( variables.testFile );
		    """,
		    context );
		String result = variables.getAsString( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
		assertThat( result ).contains( "ColdBox Framework" );
		assertThat( result ).contains( "\n" );
	}

	@DisplayName( "It tests that a URL binary file read by fileRead wil return a string" )
	@Test
	public void testURLBinaryFileRead() {
		variables.put( Key.of( "testFile" ), testURLImage );
		instance.executeSource(
		    """
		    result = fileRead( variables.testFile );
		    """,
		    context );
		Object result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
	}

	@DisplayName( "It tests the ability to read a text file with a charset arg" )
	@Test
	public void testTextFileCharsetRead() {
		variables.put( Key.of( "testFile" ), Path.of( testTextFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = fileRead( variables.testFile, "utf-8" );
		    """,
		    context );
		String result = variables.getAsString( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
		assertThat( result ).isEqualTo( "file read test!" );
	}

	@DisplayName( "It tests the ability to read a text file with a buffersize arg" )
	@Test
	public void testTextFileBufferRead() {
		variables.put( Key.of( "testFile" ), Path.of( testTextFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = fileRead( variables.testFile, 10 );
		    """,
		    context );
		String result = variables.getAsString( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
		assertThat( result ).isEqualTo( "file read test!" );
	}

	@DisplayName( "It tests the ability to read a text file with a charset and buffersize arg" )
	@Test
	public void testTextFileCharsetBufferRead() {
		variables.put( Key.of( "testFile" ), Path.of( testTextFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = fileRead( variables.testFile, "utf-8", 10 );
		    """,
		    context );
		String result = variables.getAsString( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
		assertThat( result ).isEqualTo( "file read test!" );
	}

	@DisplayName( "It tests the ability to read a binary file and return it as a string" )
	@Test
	public void testBinaryFileRead() {
		variables.put( Key.of( "testFile" ), Path.of( testBinaryFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = fileRead( variables.testFile );
		    """,
		    context );
		Object result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( String.class );
	}

	@DisplayName( "It tests that fileReadBinary will return a byte array" )
	@Test
	public void testBinaryFileReadBIF() {
		variables.put( Key.of( "testFile" ), Path.of( testBinaryFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = fileReadBinary( variables.testFile );
		    """,
		    context );
		Object result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( byte[].class );
	}

	@DisplayName( "It tests that fileReadBinary returns bytes for a self-extracting text-plus-binary file" )
	@Test
	public void testSelfExtractingBinaryFileReadBIF() throws IOException {
		String	selfExtractingFile	= tmpDirectory + "/self-extracting.bin";
		byte[]	textHeader			= "#!/bin/sh\necho launcher\n".getBytes( "UTF-8" );
		byte[]	binaryPayload		= new byte[] { 0, 1, 2, ( byte ) 0xFF, 3, 4 };
		byte[]	contents			= new byte[ textHeader.length + binaryPayload.length ];
		System.arraycopy( textHeader, 0, contents, 0, textHeader.length );
		System.arraycopy( binaryPayload, 0, contents, textHeader.length, binaryPayload.length );
		Files.write( Path.of( selfExtractingFile ), contents );

		variables.put( Key.of( "testFile" ), Path.of( selfExtractingFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = fileReadBinary( variables.testFile );
		    """,
		    context );
		Object result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( byte[].class );
		assertThat( ( byte[] ) result ).isEqualTo( contents );
	}

	@DisplayName( "It tests the ability to read a text file using a file object" )
	@Test
	public void testTextFileReadWithFileObject() {
		String streamFile = tmpDirectory + "/stream-read.txt";
		variables.put( Key.of( "testFile" ), Path.of( streamFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    FileWrite( testFile, "read via file object" );
		    fileObj = fileOpen( testFile, "read" );
		    result = fileRead( fileObj );
		    fileClose( fileObj );
		    """,
		    context );
		assertThat( variables.get( result ) ).isEqualTo( "read via file object" );
	}

	@DisplayName( "It reads consecutive chunks from an open file object" )
	@Test
	public void testTextFileReadChunksWithFileObject() {
		String chunkFile = tmpDirectory + "/chunk-read.txt";
		variables.put( Key.of( "testFile" ), Path.of( chunkFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    fileWrite( testFile, "abcdefghijklmnop" );
		    fileObj = fileOpen( testFile );
		    first = fileRead( fileObj, 3 );
		    second = fileRead( fileObj, 3 );
		    third = fileRead( fileObj, 3 );
		    fileClose( fileObj );
		    """,
		    context );
		assertThat( variables.get( Key.of( "first" ) ) ).isEqualTo( "abc" );
		assertThat( variables.get( Key.of( "second" ) ) ).isEqualTo( "def" );
		assertThat( variables.get( Key.of( "third" ) ) ).isEqualTo( "ghi" );
	}

	@DisplayName( "Will correctly detect common cert extensions as text" )
	@Test
	public void testCertExtensions() {
		variables.put( Key.of( "testFile" ), Path.of( testKeyFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = fileRead( variables.testFile );
		    """,
		    context );
		Object result = variables.get( Key.of( "result" ) );
		assertTrue( result instanceof String );
		assertThat( result ).isEqualTo( "-----BEGIN PRIVATE KEY-----" );

		variables.put( Key.of( "testFile" ), Path.of( testCertFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = fileRead( variables.testFile );
		    """,
		    context );
		result = variables.get( Key.of( "result" ) );
		assertTrue( result instanceof String );
		assertThat( result ).isEqualTo( "-----BEGIN CERTIFICATE-----" );
	}

	@DisplayName( "It can read remaining content from an open file object" )
	@Test
	public void testReadRemainingFromOpenFile() {
		String streamFile = tmpDirectory + "/stream-remaining.txt";
		variables.put( Key.of( "testFile" ), Path.of( streamFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    FileWrite( testFile, "line1\nline2\nline3" );
		    fileObj = fileOpen( testFile, "read" );
		    first = fileReadLine( fileObj );
		    result = fileRead( fileObj );
		    fileClose( fileObj );
		    """,
		    context );
		assertThat( variables.getAsString( Key.of( "first" ) ) ).isEqualTo( "line1" );
		assertThat( variables.get( result ) ).isEqualTo( "line2\nline3" );
	}

	@DisplayName( "It can read entire file content from an open file object at position 0" )
	@Test
	public void testReadEntireFileFromOpenObject() {
		String streamFile = tmpDirectory + "/stream-entire.txt";
		variables.put( Key.of( "testFile" ), Path.of( streamFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    FileWrite( testFile, "complete content" );
		    fileObj = fileOpen( testFile, "read" );
		    result = fileRead( fileObj );
		    fileClose( fileObj );
		    """,
		    context );
		assertThat( variables.get( result ) ).isEqualTo( "complete content" );
	}

	@DisplayName( "It returns empty string when reading from an open file at EOF" )
	@Test
	public void testReadFromOpenFileAtEOF() {
		String streamFile = tmpDirectory + "/stream-eof.txt";
		variables.put( Key.of( "testFile" ), Path.of( streamFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    FileWrite( testFile, "short" );
		    fileObj = fileOpen( testFile, "read" );
		    discard = fileRead( fileObj );
		    result = fileRead( fileObj );
		    fileClose( fileObj );
		    """,
		    context );
		assertThat( variables.get( result ) ).isEqualTo( "" );
	}

	@DisplayName( "It reads a counted number of bytes from a readBinary file object" )
	@Test
	public void testBinaryFileReadWithFileObjectCounted() throws IOException {
		String	binaryFile	= tmpDirectory + "/binary-counted.bin";
		byte[]	contents	= new byte[ 4096 ];
		for ( int i = 0; i < contents.length; i++ ) {
			contents[ i ] = ( byte ) ( i % 256 );
		}
		Files.write( Path.of( binaryFile ), contents );

		variables.put( Key.of( "testFile" ), Path.of( binaryFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "readBinary" );
		    result = fileRead( fileObj, 8 );
		    fileClose( fileObj );
		    """,
		    context );
		Object result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( byte[].class );
		assertThat( ( byte[] ) result ).isEqualTo( new byte[] { 0, 1, 2, 3, 4, 5, 6, 7 } );
	}

	@DisplayName( "It returns only the remaining bytes for a counted read near EOF of a readBinary file object" )
	@Test
	public void testBinaryFileReadWithFileObjectNearEOF() throws IOException {
		// The original report was a JPEG completeness check: seek to the last two bytes and read the trailing marker
		String	binaryFile	= tmpDirectory + "/binary-trailing.bin";
		byte[]	contents	= new byte[ 64 ];
		for ( int i = 0; i < contents.length; i++ ) {
			contents[ i ] = ( byte ) ( i % 256 );
		}
		Files.write( Path.of( binaryFile ), contents );

		variables.put( Key.of( "testFile" ), Path.of( binaryFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "readBinary" );
		    fileSeek( fileObj, 62 );
		    result = fileReadBinary( fileObj, 2 );
		    oversized = fileRead( fileObj, 500 );
		    fileClose( fileObj );
		    """,
		    context );
		assertThat( ( byte[] ) variables.get( Key.of( "result" ) ) ).isEqualTo( new byte[] { 62, 63 } );
		assertThat( ( byte[] ) variables.get( Key.of( "oversized" ) ) ).isEmpty();
	}

	@DisplayName( "It returns an empty byte array for a counted read of a readBinary file object at EOF" )
	@Test
	public void testBinaryFileReadWithFileObjectAtEOF() throws IOException {
		String binaryFile = tmpDirectory + "/binary-eof.bin";
		Files.write( Path.of( binaryFile ), new byte[] { 1, 2, 3 } );

		variables.put( Key.of( "testFile" ), Path.of( binaryFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "readBinary" );
		    discard = fileRead( fileObj );
		    result = fileRead( fileObj, 4 );
		    fileClose( fileObj );
		    """,
		    context );
		Object result = variables.get( Key.of( "result" ) );
		assertThat( result ).isInstanceOf( byte[].class );
		assertThat( ( byte[] ) result ).isEmpty();
	}

	@DisplayName( "It returns only the remaining characters for a counted text read at EOF of a file object" )
	@Test
	public void testTextFileReadWithFileObjectNearEOF() {
		String streamFile = tmpDirectory + "/stream-short-read.txt";
		variables.put( Key.of( "testFile" ), Path.of( streamFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    fileWrite( testFile, "abcdefgh" );
		    fileObj = fileOpen( testFile, "read" );
		    fileSeek( fileObj, 6 );
		    result = fileRead( fileObj, 50 );
		    fileClose( fileObj );
		    """,
		    context );
		assertThat( variables.getAsString( Key.of( "result" ) ) ).isEqualTo( "gh" );
	}

	@DisplayName( "It throws a validation exception when a file object is read with a zero buffer size" )
	@Test
	public void testThrowsExceptionForZeroBufferSizeWithFileObject() throws IOException {
		String binaryFile = tmpDirectory + "/binary-zero-buffer.bin";
		Files.write( Path.of( binaryFile ), new byte[] { 1, 2, 3 } );
		variables.put( Key.of( "testFile" ), Path.of( binaryFile ).toAbsolutePath().toString() );

		assertThrows( BoxValidationException.class, () -> {
			instance.executeSource(
			    """
			    fileObj = fileOpen( testFile, "readBinary" );
			    try {
			    	result = fileRead( fileObj, 0 );
			    } finally {
			    	fileClose( fileObj );
			    }
			    """,
			    context );
		} );
	}

	@DisplayName( "It throws a validation exception when a file object is read with a negative buffer size" )
	@Test
	public void testThrowsExceptionForNegativeBufferSizeWithFileObject() throws IOException {
		String binaryFile = tmpDirectory + "/binary-negative-buffer.bin";
		Files.write( Path.of( binaryFile ), new byte[] { 1, 2, 3 } );
		variables.put( Key.of( "testFile" ), Path.of( binaryFile ).toAbsolutePath().toString() );

		assertThrows( BoxValidationException.class, () -> {
			instance.executeSource(
			    """
			    fileObj = fileOpen( testFile, "readBinary" );
			    try {
			    	result = fileRead( fileObj, -4 );
			    } finally {
			    	fileClose( fileObj );
			    }
			    """,
			    context );
		} );
	}

	@DisplayName( "It throws a validation exception when a file object is read with a negative named buffersize" )
	@Test
	public void testThrowsExceptionForNegativeNamedBufferSizeWithFileObject() throws IOException {
		String textFile = tmpDirectory + "/named-negative-buffer.txt";
		Files.write( Path.of( textFile ), "abcdef".getBytes( "UTF-8" ) );
		variables.put( Key.of( "testFile" ), Path.of( textFile ).toAbsolutePath().toString() );

		assertThrows( BoxValidationException.class, () -> {
			instance.executeSource(
			    """
			    fileObj = fileOpen( testFile, "read" );
			    try {
			    	result = fileRead( filepath=fileObj, buffersize=-4 );
			    } finally {
			    	fileClose( fileObj );
			    }
			    """,
			    context );
		} );
	}

	@DisplayName( "It does not constrain the buffer size argument for path-based reads" )
	@Test
	public void testPathBasedReadIgnoresBufferSizeValidation() {
		variables.put( Key.of( "testFile" ), Path.of( testTextFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = fileRead( variables.testFile, 0 );
		    """,
		    context );
		assertThat( variables.getAsString( Key.of( "result" ) ) ).isEqualTo( "file read test!" );
	}

}
