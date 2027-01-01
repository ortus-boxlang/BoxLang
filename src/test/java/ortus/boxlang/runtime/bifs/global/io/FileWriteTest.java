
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
import ortus.boxlang.runtime.util.FileSystemUtil;

public class FileWriteTest {

	static BoxRuntime	instance;
	IBoxContext			context;
	IScope				variables;
	static Key			result				= new Key( "result" );
	static String		testTextFile		= "src/test/resources/tmp/FileWriteTest/text.txt";
	static String		testTextNumberFile	= "src/test/resources/tmp/FileWriteTest/textNumber.txt";
	static String		testTextFile2		= "src/test/resources/tmp/FileWriteTest/nested/path/text2.txt";
	static String		testNestedFile		= "src/test/resources/tmp/FileWriteTest/nested/path/text.txt";
	static String		testBinaryFile		= "src/test/resources/tmp/FileWriteTest/test.jpg";
	static String		tmpDirectory		= "src/test/resources/tmp/FileWriteTest";

	@BeforeAll
	public static void setUp() throws IOException {
		instance = BoxRuntime.getInstance( true );

	}

	@AfterAll
	public static void teardown() throws IOException {

		if ( FileSystemUtil.exists( tmpDirectory ) ) {
			FileSystemUtil.deleteDirectory( tmpDirectory, true );
		}

	}

	@BeforeEach
	public void setupEach() throws IOException {
		context		= new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		variables	= context.getScopeNearby( VariablesScope.name );
		if ( !FileSystemUtil.exists( tmpDirectory ) ) {
			FileSystemUtil.createDirectory( tmpDirectory );
		}
	}

	@DisplayName( "It can overwrite a file with token replacements without adding extra content" )
	@Test
	public void testFileWriteOverwrite() throws IOException {
		String testFile = Path.of( "src/test/resources/filewrite-test-box.json" ).toAbsolutePath().toString();
		variables.put( Key.of( "testFile" ), testFile );

		// @formatter:off
		instance.executeSource(
		    """
				originalContent = fileRead( testFile )
				fileWrite( testFile, originalContent.replaceNoCase( "@MODULE_NAME@", "bx-test", "all" ) )

				try{
					result = isJSON( fileRead( testFile ) )
				} finally{
					fileWrite( testFile, originalContent )
				}
		    """,
		    context );
		// @formatter:on

		assertThat( variables.get( result ) ).isEqualTo( true );
	}

	@DisplayName( "It tests the ability to write a text file with the default charset and ensure options" )
	@Test
	public void testTextFileWrite() throws IOException {
		variables.put( Key.of( "testFile" ), Path.of( testTextFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = FileWrite( testFile, "I am writing!" );
		    """,
		    context );

		assertTrue( FileSystemUtil.exists( testTextFile ) );
		assertThat( FileSystemUtil.readString( testTextFile ) ).isEqualTo( "I am writing!" );
	}

	@DisplayName( "It tests the ability to write a text file with non string data" )
	@Test
	public void testTextFileWriteNumber() throws IOException {
		variables.put( Key.of( "testFile" ), Path.of( testTextNumberFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = FileWrite( testFile, 0 );
		    """,
		    context );

		assertTrue( FileSystemUtil.exists( testTextNumberFile ) );
		assertThat( FileSystemUtil.readString( testTextNumberFile ) ).isEqualTo( "0" );
	}

	@DisplayName( "It tests the ability to write a text file with the a specified charset" )
	@Test
	public void testCharsetTextFileWrite() throws IOException {
		variables.put( Key.of( "testFile" ), Path.of( testTextFile2 ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = FileWrite( testFile, "I am writing 2!", "utf-16" );
		    """,
		    context );

		assertTrue( FileSystemUtil.exists( testTextFile2 ) );
		assertThat( FileSystemUtil.readString( testTextFile2, "utf-16" ) ).isEqualTo( "I am writing 2!" );
	}

	@DisplayName( "It tests the ability to create the nested directories to a file" )
	@Test
	public void testNestedFileWrite() throws IOException {
		variables.put( Key.of( "testFile" ), Path.of( testNestedFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    result = FileWrite( testFile, "I am nested!", "utf-8", true );
		    """,
		    context );

		assertTrue( FileSystemUtil.exists( testNestedFile ) );
		assertThat( FileSystemUtil.readString( testNestedFile ) ).isEqualTo( "I am nested!" );
	}

	@DisplayName( "It tests the ability to write a text file using a file object" )
	@Test
	public void testTextFileWriteWithFileObject() throws IOException {
		variables.put( Key.of( "testFile" ), Path.of( testTextFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "write" );
		    FileWrite( fileObj, "Written via file object!" );
		    fileClose( fileObj );
		    """,
		    context );

		assertTrue( FileSystemUtil.exists( testTextFile ) );
		assertThat( FileSystemUtil.readString( testTextFile ) ).isEqualTo( "Written via file object!" );
	}

	@DisplayName( "It tests the ability to write a binary file" )
	@Test
	public void testBinaryFileWrite() throws IOException {
		variables.put( Key.of( "testFile" ), Path.of( testBinaryFile ).toAbsolutePath().toString() );
		BufferedInputStream	urlStream		= new BufferedInputStream(
		    URI.create( "https://ortus-public.s3.amazonaws.com/logos/ortus-medium.jpg" ).toURL().openStream() );
		byte[]				binaryContent	= urlStream.readAllBytes();
		variables.put( Key.of( "binaryContent" ), binaryContent );
		instance.executeSource(
		    """
		    result = FileWrite( variables.testFile, binaryContent );
		    """,
		    context );
		assertTrue( FileSystemUtil.exists( testBinaryFile ) );
		assertThat( FileSystemUtil.readBinary( testBinaryFile ) ).isEqualTo( binaryContent );
	}

	@DisplayName( "It can write a string through an open file object in write mode" )
	@Test
	public void testWriteStringThroughOpenFile() throws IOException {
		if ( FileSystemUtil.exists( testTextFile ) ) {
			FileSystemUtil.deleteFile( testTextFile );
		}
		variables.put( Key.of( "testFile" ), Path.of( testTextFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "write" );
		    fileWrite( fileObj, "Hello " );
		    fileWrite( fileObj, "World!" );
		    fileClose( fileObj );
		    """,
		    context );

		assertThat( FileSystemUtil.readString( testTextFile ) ).isEqualTo( "Hello World!" );
	}

	@DisplayName( "It can write binary chunks through an open file object in append mode" )
	@Test
	public void testWriteBinaryChunksThroughOpenFile() throws IOException {
		if ( FileSystemUtil.exists( testTextFile ) ) {
			FileSystemUtil.deleteFile( testTextFile );
		}
		variables.put( Key.of( "testFile" ), Path.of( testTextFile ).toAbsolutePath().toString() );
		variables.put( Key.of( "chunk1" ), "chunk1-".getBytes( "UTF-8" ) );
		variables.put( Key.of( "chunk2" ), "chunk2-".getBytes( "UTF-8" ) );
		variables.put( Key.of( "chunk3" ), "chunk3".getBytes( "UTF-8" ) );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "append" );
		    fileWrite( fileObj, chunk1 );
		    fileWrite( fileObj, chunk2 );
		    fileWrite( fileObj, chunk3 );
		    fileClose( fileObj );
		    """,
		    context );

		assertThat( FileSystemUtil.readString( testTextFile ) ).isEqualTo( "chunk1-chunk2-chunk3" );
	}

	@DisplayName( "It can append a string through an open file object in append mode" )
	@Test
	public void testAppendStringThroughOpenFile() throws IOException {
		variables.put( Key.of( "testFile" ), Path.of( testTextFile ).toAbsolutePath().toString() );
		// Seed the file first
		FileSystemUtil.write( testTextFile, "original", "UTF-8", false );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "append" );
		    fileWrite( fileObj, "-appended" );
		    fileClose( fileObj );
		    """,
		    context );

		assertThat( FileSystemUtil.readString( testTextFile ) ).isEqualTo( "original-appended" );
	}

	@DisplayName( "It preserves binary data written through an open write-mode file object" )
	@Test
	public void testWriteBinaryThroughWriteModeFileObject() throws IOException {
		String	binaryFile	= tmpDirectory + "/binary-write-mode.bin";
		byte[]	ramp		= new byte[ 4096 ];
		for ( int i = 0; i < ramp.length; i++ ) {
			ramp[ i ] = ( byte ) ( i % 256 );
		}
		if ( FileSystemUtil.exists( binaryFile ) ) {
			FileSystemUtil.deleteFile( binaryFile );
		}
		variables.put( Key.of( "testFile" ), Path.of( binaryFile ).toAbsolutePath().toString() );
		variables.put( Key.of( "binaryContent" ), ramp );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "write" );
		    fileWrite( fileObj, binaryContent );
		    fileClose( fileObj );
		    """,
		    context );

		assertThat( FileSystemUtil.readBinary( binaryFile ) ).isEqualTo( ramp );
	}

	@DisplayName( "It preserves binary data written in chunks through an open write-mode file object" )
	@Test
	public void testWriteBinaryChunksThroughWriteModeFileObject() throws IOException {
		String	binaryFile	= tmpDirectory + "/binary-chunks-write-mode.bin";
		byte[]	contents	= new byte[ 1024 ];
		for ( int i = 0; i < contents.length; i++ ) {
			contents[ i ] = ( byte ) ( ( i * 7 ) % 256 );
		}
		if ( FileSystemUtil.exists( binaryFile ) ) {
			FileSystemUtil.deleteFile( binaryFile );
		}
		variables.put( Key.of( "testFile" ), Path.of( binaryFile ).toAbsolutePath().toString() );
		variables.put( Key.of( "chunk" ), contents );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "write" );
		    for( i = 1; i <= 4; i++ ) {
		    	fileWrite( fileObj, chunk );
		    }
		    fileClose( fileObj );
		    """,
		    context );

		byte[] expected = new byte[ contents.length * 4 ];
		for ( int i = 0; i < 4; i++ ) {
			System.arraycopy( contents, 0, expected, i * contents.length, contents.length );
		}
		assertThat( FileSystemUtil.readBinary( binaryFile ) ).isEqualTo( expected );
	}

	@DisplayName( "It truncates an existing file opened in write mode" )
	@Test
	public void testWriteModeTruncatesExistingFile() throws IOException {
		String writeFile = tmpDirectory + "/truncate-write-mode.txt";
		FileSystemUtil.write( writeFile, "0123456789", "UTF-8", false );
		variables.put( Key.of( "testFile" ), Path.of( writeFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "write" );
		    fileWrite( fileObj, "ABC" );
		    fileClose( fileObj );
		    """,
		    context );

		assertThat( FileSystemUtil.readString( writeFile ) ).isEqualTo( "ABC" );
	}

	@DisplayName( "It truncates an existing file opened in write mode with a charset" )
	@Test
	public void testWriteModeTruncatesExistingFileWithCharset() throws IOException {
		String writeFile = tmpDirectory + "/truncate-write-mode-charset.txt";
		FileSystemUtil.write( writeFile, "0123456789", "UTF-8", false );
		variables.put( Key.of( "testFile" ), Path.of( writeFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "write", "utf-8" );
		    fileWrite( fileObj, "ABC" );
		    fileClose( fileObj );
		    """,
		    context );

		assertThat( FileSystemUtil.readString( writeFile ) ).isEqualTo( "ABC" );
	}

	@DisplayName( "It creates a new file when opened in write mode with seekable true" )
	@Test
	public void testWriteModeSeekableCreatesNewFile() throws IOException {
		String writeFile = tmpDirectory + "/seekable-new-file.txt";
		if ( FileSystemUtil.exists( writeFile ) ) {
			FileSystemUtil.deleteFile( writeFile );
		}
		variables.put( Key.of( "testFile" ), Path.of( writeFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "write", "utf-8", true );
		    fileWrite( fileObj, "hello" );
		    fileClose( fileObj );
		    """,
		    context );

		assertThat( FileSystemUtil.exists( writeFile ) ).isTrue();
		assertThat( FileSystemUtil.readString( writeFile ) ).isEqualTo( "hello" );
	}

	@DisplayName( "It writes lines through an open write-mode file object" )
	@Test
	public void testWriteLineThroughWriteModeFileObject() throws IOException {
		String writeFile = tmpDirectory + "/writeline-write-mode.txt";
		if ( FileSystemUtil.exists( writeFile ) ) {
			FileSystemUtil.deleteFile( writeFile );
		}
		variables.put( Key.of( "testFile" ), Path.of( writeFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "write" );
		    fileWriteLine( fileObj, "box" );
		    fileWriteLine( fileObj, "lang" );
		    fileWriteLine( fileObj, "is" );
		    fileWriteLine( fileObj, "awesome" );
		    fileClose( fileObj );
		    """,
		    context );

		assertThat( FileSystemUtil.readString( writeFile ) )
		    .isEqualTo( String.join( System.lineSeparator(), "box", "lang", "is", "awesome" ) );
	}

	@DisplayName( "It appends binary data without truncating existing content" )
	@Test
	public void testAppendBinaryPreservesExistingContent() throws IOException {
		String	appendFile	= tmpDirectory + "/binary-append.bin";
		byte[]	existing	= new byte[] { 0x41, ( byte ) 0x80, ( byte ) 0xFF };
		byte[]	appended	= new byte[] { 0x00, 0x7F, ( byte ) 0x80 };
		Files.write( Path.of( appendFile ), existing );

		variables.put( Key.of( "testFile" ), Path.of( appendFile ).toAbsolutePath().toString() );
		variables.put( Key.of( "binaryContent" ), appended );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "append" );
		    fileWrite( fileObj, binaryContent );
		    fileClose( fileObj );
		    """,
		    context );

		assertThat( FileSystemUtil.readBinary( appendFile ) ).isEqualTo( new byte[] { 0x41, ( byte ) 0x80, ( byte ) 0xFF, 0x00, 0x7F, ( byte ) 0x80 } );
	}

	@DisplayName( "It writes in place without truncating when opened in seekable write mode on an existing file" )
	@Test
	public void testWriteModeSeekableExistingFileWritesInPlace() throws IOException {
		String writeFile = tmpDirectory + "/seekable-existing-file.txt";
		FileSystemUtil.write( writeFile, "0123456789", "UTF-8", false );
		variables.put( Key.of( "testFile" ), Path.of( writeFile ).toAbsolutePath().toString() );
		instance.executeSource(
		    """
		    fileObj = fileOpen( testFile, "write", "utf-8", true );
		    fileWrite( fileObj, "ABC" );
		    fileClose( fileObj );
		    """,
		    context );

		assertThat( FileSystemUtil.readString( writeFile ) ).isEqualTo( "ABC3456789" );
	}

}
