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
package ortus.boxlang.runtime.util;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.CopyOption;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.commons.io.ByteOrderMark;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.io.input.BOMInputStream;
import org.apache.commons.lang3.Strings;
import org.apache.commons.lang3.SystemUtils;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.dynamic.casters.ArrayCaster;
import ortus.boxlang.runtime.dynamic.casters.BooleanCaster;
import ortus.boxlang.runtime.dynamic.casters.IntegerCaster;
import ortus.boxlang.runtime.dynamic.casters.StringCaster;
import ortus.boxlang.runtime.events.BoxEvent;
import ortus.boxlang.runtime.net.BoxHttpClient;
import ortus.boxlang.runtime.net.HttpResponseHelper;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.InterceptorService;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.BoxFile;
import ortus.boxlang.runtime.types.DateTime;
import ortus.boxlang.runtime.types.Function;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.exceptions.BoxIOException;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.types.util.ListUtil;
import ortus.boxlang.runtime.types.util.TypeUtil;
import ortus.boxlang.runtime.util.conversion.RuntimeObjectInputStream;

/**
 * Utility class for file system operations in BoxLang.
 * <p>
 * Provides a comprehensive set of static methods for reading, writing, copying, moving, deleting files and directories,
 * handling file permissions, resolving and contracting paths, working with MIME types, and performing file security checks.
 * <p>
 * Key features:
 * <ul>
 * <li>Read and write files with support for character encoding and binary/text detection.</li>
 * <li>Create, delete, move, and copy files and directories, with options for recursion and filtering.</li>
 * <li>Manage POSIX file permissions and convert between octal and permission sets.</li>
 * <li>Resolve and contract file paths based on BoxLang mappings and context.</li>
 * <li>Determine MIME types and whether files are binary or text.</li>
 * <li>Perform case-insensitive path resolution for file systems that support it.</li>
 * <li>Serialize and deserialize objects to and from files.</li>
 * <li>Security checks for allowed/disallowed file extensions for operations.</li>
 * <li>Utility methods for working with input streams, temporary directories, and resources.</li>
 * </ul>
 * <p>
 * This class is designed to be final and contains only static methods.
 * <p>
 * Exceptions thrown by methods are wrapped in BoxLang-specific runtime or IO exceptions.
 *
 * @author Ortus Solutions, Corp
 *
 * @since 1.0.0
 */
public final class FileSystemUtil {

	/**
	 * Flag for whether FS is case sensitive or not to short circuit case insensitive path resolution
	 */
	private static boolean												isCaseSensitiveFS					= caseSensitivityCheck();

	/**
	 * Cache of directory listings used by case-insensitive path resolution, keyed by directory path.
	 * Entries are revalidated against the directory's last-modified time on every use.
	 */
	private static final ConcurrentHashMap<String, DirectoryListing>	DIRECTORY_LISTING_CACHE				= new ConcurrentHashMap<>();

	/**
	 * Max number of directories kept in {@link #DIRECTORY_LISTING_CACHE} before it is reset
	 */
	private static final int											DIRECTORY_LISTING_CACHE_MAX_SIZE	= 10_000;

	/**
	 * A directory listing is only cached when the directory was last modified longer ago than this many milliseconds.
	 * This guards against file systems whose timestamps are too coarse to tell two changes apart.
	 */
	private static final long											DIRECTORY_LISTING_MIN_AGE_MS		= 2_000;

	/**
	 * A cached directory listing
	 *
	 * @param lastModified The directory's last-modified time when it was listed
	 * @param children     The directory's children grouped by case-folded name, in listing order
	 */
	private record DirectoryListing( FileTime lastModified, Map<String, List<String>> children ) {
	}

	/**
	 * The default charset for file operations in BoxLang
	 */
	public static final Charset				DEFAULT_CHARSET				= StandardCharsets.UTF_8;

	/**
	 * MimeType suffixes which denote files which should be treated as text - e.g.
	 * application/json, application/xml, etc
	 */
	// @formatter:off
	public static final ArrayList<String>	TEXT_MIME_SUFFIXES		= new ArrayList<String>() {
			{
				add( "json" );
				add( "xml" );
				add( "javascript" );
				add( "plain" );
				add( "pkcs" );
				add( "x-x509" );
				add( "x-pem" );
				add( "x-x509" );
			}
		};
		// @formatter:on

	/**
	 * MimeType prefixes which denote text files - e.g. text/plain, text/x-yaml
	 */
	// @formatter:off
	public static final ArrayList<String>	TEXT_MIME_PREFIXES		= new ArrayList<String>() {
		{
			add( "text" );
			add( "message" );
		}
	};
	// @formatter:on

	/**
	 * Octal representations for Posix strings to octals
	 * Thanks to
	 * http://www.java2s.com/example/java-utility-method/posix/tooctalfilemode-set-posixfilepermission-permissions-64fb4.html
	 */
	private static final int				OWNER_READ_FILEMODE			= 0400;
	private static final int				OWNER_WRITE_FILEMODE		= 0200;
	private static final int				OWNER_EXEC_FILEMODE			= 0100;
	private static final int				GROUP_READ_FILEMODE			= 0040;
	private static final int				GROUP_WRITE_FILEMODE		= 0020;
	private static final int				GROUP_EXEC_FILEMODE			= 0010;
	private static final int				OTHERS_READ_FILEMODE		= 0004;
	private static final int				OTHERS_WRITE_FILEMODE		= 0002;
	private static final int				OTHERS_EXEC_FILEMODE		= 0001;

	/**
	 * How many times {@link #moveReplacing} retries a failed atomic replace before giving up.
	 */
	private static final int				ATOMIC_MOVE_ATTEMPTS		= 40;

	/**
	 * How long to pause between atomic replace attempts, in milliseconds.
	 */
	private static final long				ATOMIC_MOVE_RETRY_MILLIS	= 25;

	/**
	 * The Necessary constants for the file mode
	 */
	public static final boolean				IS_WINDOWS					= SystemUtils.IS_OS_WINDOWS;

	/**
	 * The OS line separator
	 */
	public static final String				LINE_SEPARATOR				= System.getProperty( "line.separator" );

	/**
	 * A starting file slash prefix
	 */
	public static final String				SLASH_PREFIX				= "/";

	/**
	 * The interceptor service for BoxLang
	 */
	private static InterceptorService		interceptorService			= BoxRuntime.getInstance().getInterceptorService();

	/**
	 * ------------------------------------------------------------------
	 * Reading Methods
	 * ------------------------------------------------------------------
	 */

	/**
	 * Reads a file or HTTP(S) URL as either text or binary data.
	 *
	 * @deprecated Use {@link #readString(String, String)} for text or {@link #readBinary(String)} for binary data.
	 *             The explicit methods avoid the legacy type-selection behavior.
	 *
	 * @param filePath        the file path or HTTP(S) URL to read
	 * @param charset         the charset to use when {@code resultsAsString} is true; the default charset is used when null
	 * @param bufferSize      ignored; retained for backward compatibility
	 * @param resultsAsString whether to return decoded text instead of binary data
	 *
	 * @return a String when {@code resultsAsString} is true; otherwise a byte array
	 *
	 * @throws BoxIOException      if the file or URL cannot be read
	 * @throws BoxRuntimeException if the URL cannot be parsed
	 */
	@Deprecated
	public static Object read( String filePath, String charset, Integer bufferSize, boolean resultsAsString ) {
		Path	path	= null;
		boolean	isURL	= false;
		if ( filePath.substring( 0, 4 ).equalsIgnoreCase( "http" ) ) {
			isURL = true;
		} else {
			path = Path.of( filePath );
		}

		boolean allowBinary = !resultsAsString;

		try {
			if ( isURL ) {
				try {
					URL fileURL = URI.create( filePath ).toURL();
					if ( allowBinary && isBinaryFile( filePath ) ) {
						return IOUtils.toByteArray( fileURL.openStream() );
					} else {
						return StringCaster.cast( fileURL.openStream(), charset, true );
					}
				} catch ( MalformedURLException e ) {
					throw new BoxRuntimeException(
					    "The url [" + filePath + "] could not be parsed.  The reason was: " + e.getMessage() + "("
					        + e.getCause() + ")" );
				}

			} else {
				if ( allowBinary && isBinaryFile( filePath ) ) {
					return Files.readAllBytes( path );
				} else {
					// @formatter:off
					try (
					    BOMInputStream inputStream = BOMInputStream.builder()
					        .setPath( path )
					        .setByteOrderMarks( ByteOrderMark.UTF_8, ByteOrderMark.UTF_16BE, ByteOrderMark.UTF_16LE, ByteOrderMark.UTF_32BE,
					            ByteOrderMark.UTF_32LE )
					        .setInclude( false )
					        .get()
						) {
							InputStreamReader inputReader = null;
							if ( charset != null ) {
								inputReader = new InputStreamReader( inputStream, charset );
							} else {
								inputReader = new InputStreamReader( inputStream );
							}
							if( bufferSize == null ) {
								try ( BufferedReader reader = new BufferedReader( inputReader ) ) {
									return reader.lines().collect( Collectors.joining( FileSystemUtil.LINE_SEPARATOR ) );
								}
							} else {
								try ( BufferedReader reader = new BufferedReader( inputReader, bufferSize ) ) {
									return reader.lines().collect( Collectors.joining( FileSystemUtil.LINE_SEPARATOR ) );
								}
							}
						}
					// @formatter:on
				}
			}

		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	/**
	 * Reads a file or HTTP(S) URL as raw bytes.
	 *
	 * @param filePath the file path or HTTP(S) URL to read
	 *
	 * @return the file or URL contents as a byte array
	 *
	 * @throws BoxIOException      if the file or URL cannot be read
	 * @throws BoxRuntimeException if the URL cannot be parsed
	 */
	public static byte[] readBinary( String filePath ) {
		try ( InputStream inputStream = openReadStream( filePath ) ) {
			return IOUtils.toByteArray( inputStream );
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	private static InputStream openReadStream( String filePath ) throws IOException {
		if ( filePath.substring( 0, 4 ).equalsIgnoreCase( "http" ) ) {
			try {
				URL fileURL = URI.create( filePath ).toURL();
				return fileURL.openStream();
			} catch ( MalformedURLException e ) {
				throw new BoxRuntimeException(
				    "The url [" + filePath + "] could not be parsed.  The reason was: " + e.getMessage() + "(" + e.getCause() + ")" );
			}
		}
		return Files.newInputStream( Path.of( filePath ) );
	}

	/**
	 * Reads a file or HTTP(S) URL as text using the default charset.
	 *
	 * @param filePath the file path or HTTP(S) URL to read
	 *
	 * @return the file or URL contents as a String
	 *
	 * @throws BoxIOException      if the file or URL cannot be read
	 * @throws BoxRuntimeException if the URL cannot be parsed
	 */
	public static String readString( String filePath ) {
		return readString( filePath, null );
	}

	/**
	 * Reads a file or HTTP(S) URL as text.
	 *
	 * @param filePath the file path or HTTP(S) URL to read
	 * @param charset  the charset to use; the default charset is used when null
	 *
	 * @return the file or URL contents as a String
	 *
	 * @throws BoxIOException      if the file or URL cannot be read
	 * @throws BoxRuntimeException if the URL cannot be parsed
	 */
	public static String readString( String filePath, String charset ) {
		try (
		    BOMInputStream inputStream = BOMInputStream.builder()
		        .setInputStream( openReadStream( filePath ) )
		        .setByteOrderMarks( ByteOrderMark.UTF_8, ByteOrderMark.UTF_16BE, ByteOrderMark.UTF_16LE, ByteOrderMark.UTF_32BE,
		            ByteOrderMark.UTF_32LE )
		        .setInclude( false )
		        .get() ) {
			String detectedCharset = inputStream.getBOMCharsetName();
			return StringCaster.cast( inputStream.readAllBytes(), charset != null ? charset : detectedCharset );
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	/**
	 * Reads a file or HTTP(S) URL as binary data.
	 *
	 * @deprecated Use {@link #readBinary(String)}. The buffer size is ignored by this legacy overload.
	 *
	 * @param filePath   the file path or HTTP(S) URL to read
	 * @param charset    ignored; retained for backward compatibility
	 * @param bufferSize ignored; retained for backward compatibility
	 *
	 * @return the file or URL contents as a byte array
	 *
	 * @throws BoxIOException      if the file or URL cannot be read
	 * @throws BoxRuntimeException if the URL cannot be parsed
	 */
	@Deprecated
	public static Object read( String filePath, String charset, Integer bufferSize ) {
		return read( filePath, charset, bufferSize, false );
	}

	/**
	 * Reads a file or HTTP(S) URL as binary data.
	 *
	 * @deprecated Use {@link #readBinary(String)}.
	 *
	 * @param filePath the file path or HTTP(S) URL to read
	 *
	 * @return the file or URL contents as a byte array
	 *
	 * @throws BoxIOException      if the file or URL cannot be read
	 * @throws BoxRuntimeException if the URL cannot be parsed
	 */
	@Deprecated
	public static Object read( String filePath ) {
		return read( filePath, null, null );
	}

	/**
	 * ------------------------------------------------------------------
	 * Matching Helpers
	 * ------------------------------------------------------------------
	 */

	/**
	 * Matches a file path against a glob pattern
	 *
	 * @param filter   the glob pattern to match against
	 * @param filePath the path to match
	 *
	 * @return true if the file path matches the pattern, false otherwise
	 */
	public static Boolean fileMatchesPattern( String filter, Path filePath ) {
		ArrayList<PathMatcher> pathMatchers = ListUtil.asList( filter, "|" )
		    .stream()
		    .map( filterString -> FileSystems.getDefault().getPathMatcher( "glob:" + filterString ) )
		    .collect( Collectors.toCollection( ArrayList::new ) );

		return pathMatchers.stream().anyMatch( pathMatcher -> pathMatcher.matches( filePath ) );
	}

	/**
	 * Matches the type of a file or directory
	 *
	 * @param item the path to match
	 * @param type the type to match
	 *
	 * @return a boolean as to whether the path matches the type
	 */
	public static Boolean matchesType( Path item, String type ) {
		switch ( type ) {
			case "directory" :
			case "dir" :
				return Files.isDirectory( item );
			case "file" :
				return Files.isRegularFile( item );
			default :
				return true;
		}
	}

	/**
	 * ------------------------------------------------------------------
	 * File Operations
	 * ------------------------------------------------------------------
	 */

	/**
	 * Deletes a file from a string path.
	 *
	 * @param filePath the path to create. This can be root-relative or absolute.
	 *
	 * @throws IOException if an I/O error occurs deleting the file or if the path is invalid
	 */
	public static void deleteFile( String filePath ) {
		try {
			Files.delete( Path.of( filePath ) );
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	/**
	 * ------------------------------------------------------------------
	 * Symbolic Links
	 * ------------------------------------------------------------------
	 */

	/**
	 * Is the path a symbolic link? True even if the link is dangling (its target does not exist)
	 *
	 * @param path the path to test
	 *
	 * @return true if the path is a symbolic link
	 */
	public static boolean isSymlink( Path path ) {
		return Files.isSymbolicLink( path );
	}

	/**
	 * Reads the target of a symbolic link
	 *
	 * @param path    the symbolic link
	 * @param resolve if true, the target is returned as an absolute path resolved against the link's parent directory. If false, the target is returned
	 *                exactly as stored in the link.
	 *
	 * @return the target of the link
	 *
	 * @throws BoxRuntimeException if the path is not a symbolic link
	 */
	public static String readSymlink( Path path, boolean resolve ) {
		if ( !Files.isSymbolicLink( path ) ) {
			throw new BoxRuntimeException( "The path [" + path + "] is not a symbolic link." );
		}
		try {
			Path target = Files.readSymbolicLink( path );
			if ( resolve ) {
				Path parent = path.toAbsolutePath().getParent();
				target = parent != null ? parent.resolve( target ) : target;
				return target.normalize().toString();
			}
			return target.toString();
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	/**
	 * Creates a symbolic link
	 *
	 * @param link      the path of the link to create
	 * @param target    the path the link points to. Stored exactly as given.
	 * @param overwrite if true, an existing link or file at the link path is replaced. Existing directories are never replaced.
	 *
	 * @return the path of the created link
	 *
	 * @throws BoxRuntimeException if the link already exists and overwrite is false, or if the link cannot be created, for example when the operating
	 *                             system or filesystem does not allow the current user to create symbolic links
	 */
	public static String createSymlink( String link, String target, boolean overwrite ) {
		Path linkPath = Path.of( link );
		try {
			if ( Files.exists( linkPath, LinkOption.NOFOLLOW_LINKS ) ) {
				if ( !overwrite ) {
					throw new BoxRuntimeException( "The path [" + link + "] already exists and the overwrite argument is set to false." );
				}
				if ( Files.isDirectory( linkPath, LinkOption.NOFOLLOW_LINKS ) ) {
					throw new BoxRuntimeException( "The path [" + link + "] is a directory and cannot be replaced by a symbolic link." );
				}
				Files.delete( linkPath );
			}
			Path parent = linkPath.toAbsolutePath().getParent();
			if ( parent != null && !Files.exists( parent ) ) {
				Files.createDirectories( parent );
			}
			Files.createSymbolicLink( linkPath, Path.of( target ) );
		} catch ( UnsupportedOperationException | IOException | java.lang.SecurityException e ) {
			throw new BoxRuntimeException( "Could not create the symbolic link [" + link + "] pointing to [" + target + "]: " + e.getMessage(), e );
		}
		return linkPath.toAbsolutePath().toString();
	}

	/**
	 * Writes a file given a path and string contents using the default charset (UTF-8)
	 *
	 * @param filePath The absolute path to write the file to
	 * @param contents The contents of the file as a string
	 *
	 * @throws IOException if an I/O error occurs writing the file
	 */
	public static void write( String filePath, String contents ) {
		write( filePath, contents.getBytes( DEFAULT_CHARSET ), false );
	}

	/**
	 * Writes a file given a string and specified charset
	 *
	 * @param filePath The absolute path to write the file to
	 * @param contents The contents of the file as a string
	 * @param charset  The charset to use for the file encoding
	 *
	 * @throws IOException if an I/O error occurs writing the file
	 */
	public static void write( String filePath, String contents, String charset ) {
		write( filePath, contents.getBytes( Charset.forName( charset ) ), false );
	}

	/**
	 * Writes a file given a string and specified charset with ensured directory
	 *
	 * @param filePath        The absolute path to write the file to
	 * @param contents        The contents of the file as a string
	 * @param charset         The charset to use for the file encoding
	 * @param ensureDirectory Ensure the directory exists before writing the file if true
	 *
	 * @throws IOException if an I/O error occurs writing the file
	 */
	public static void write( String filePath, String contents, String charset, boolean ensureDirectory ) {
		write( filePath, contents.getBytes( Charset.forName( charset ) ), ensureDirectory );
	}

	/**
	 * Writes a file given a path, byte array, and a boolean as to whether the
	 * directory should be assured before the write
	 *
	 * @param filePath        The absolute path to write the file to
	 * @param contents        The contents of the file as a charset encoded byte array
	 * @param ensureDirectory Ensure the directory exists before writing the file if true
	 *
	 * @throws IOException if an I/O error occurs writing the file
	 */
	public static void write( String filePath, byte[] contents, boolean ensureDirectory ) {
		Path fileTarget = Path.of( filePath );

		try {

			if ( ensureDirectory && !Files.exists( fileTarget.getParent() ) ) {
				Files.createDirectories( fileTarget.getParent() );
			}

			// Single write operation that creates OR truncates existing file
			Files.write(
			    fileTarget,
			    contents,
			    StandardOpenOption.CREATE,
			    StandardOpenOption.WRITE,
			    StandardOpenOption.TRUNCATE_EXISTING
			);

		} catch ( NoSuchFileException e ) {
			throw new BoxRuntimeException(
			    "The file [" + filePath + "] could not be written. The directory ["
			        + Path.of( filePath ).getParent().toString() + "] does not exist." );
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	/**
	 * Writes a file given a path and string contents using the default charset (UTF-8), atomically.
	 *
	 * @param filePath The absolute path to write the file to
	 * @param contents The contents of the file as a string
	 *
	 * @throws IOException if an I/O error occurs writing the file
	 */
	public static void writeAtomic( String filePath, String contents ) {
		writeAtomic( filePath, contents.getBytes( DEFAULT_CHARSET ), false );
	}

	/**
	 * Writes a file given a string and specified charset, atomically.
	 *
	 * @param filePath The absolute path to write the file to
	 * @param contents The contents of the file as a string
	 * @param charset  The charset to use for the file encoding
	 *
	 * @throws IOException if an I/O error occurs writing the file
	 */
	public static void writeAtomic( String filePath, String contents, String charset ) {
		writeAtomic( filePath, contents.getBytes( Charset.forName( charset ) ), false );
	}

	/**
	 * Writes a file given a string and specified charset with ensured directory, atomically.
	 *
	 * @param filePath        The absolute path to write the file to
	 * @param contents        The contents of the file as a string
	 * @param charset         The charset to use for the file encoding
	 * @param ensureDirectory Ensure the directory exists before writing the file if true
	 *
	 * @throws IOException if an I/O error occurs writing the file
	 */
	public static void writeAtomic( String filePath, String contents, String charset, boolean ensureDirectory ) {
		writeAtomic( filePath, contents.getBytes( Charset.forName( charset ) ), ensureDirectory );
	}

	/**
	 * Writes a file given a path and byte array atomically, so that another reader can never observe a
	 * partially written file.
	 * <p>
	 * The contents are written to a temporary file in the same directory and then swapped in with an
	 * atomic move, so a reader always sees either the previous contents or the complete new contents -
	 * never a truncated file. An interrupted write leaves the previous file untouched rather than
	 * emptying it.
	 *
	 * @param filePath        The absolute path to write the file to
	 * @param contents        The contents of the file as a charset encoded byte array
	 * @param ensureDirectory Ensure the directory exists before writing the file if true
	 *
	 * @throws IOException if an I/O error occurs writing the file
	 */
	public static void writeAtomic( String filePath, byte[] contents, boolean ensureDirectory ) {
		Path	fileTarget	= Path.of( filePath ).toAbsolutePath();
		Path	directory	= fileTarget.getParent();

		try {

			if ( ensureDirectory && directory != null && !Files.exists( directory ) ) {
				Files.createDirectories( directory );
			}

			// Same directory as the target, so the move is a rename rather than a cross-device copy.
			// Note: createTempFile applies owner-only permissions on POSIX, which is appropriate for a
			// file that can hold credentials - but it must not narrow an existing file's permissions.
			Path tempFile = Files.createTempFile( directory, fileTarget.getFileName().toString(), ".tmp" );
			try {
				Files.write( tempFile, contents, StandardOpenOption.WRITE );
				moveReplacing( tempFile, fileTarget );
			} finally {
				// A no-op when the move succeeded; cleans up when it did not
				Files.deleteIfExists( tempFile );
			}

		} catch ( NoSuchFileException e ) {
			throw new BoxRuntimeException(
			    "The file [" + filePath + "] could not be written. The directory ["
			        + ( directory != null ? directory.toString() : "null" ) + "] does not exist." );
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	/**
	 * Give a replacement file the permissions of the file it is replacing.
	 * <p>
	 * {@code Files.createTempFile} creates owner-only files on POSIX. Swapping one in over an existing file
	 * would therefore narrow that file to the writer's user id: on a shared volume, any node running as a
	 * different user id would afterwards read it as unreadable. For a cache entry that is a silent cache miss,
	 * and in the clustered cache a lost claim record. Carrying the existing permissions across the swap keeps
	 * the file as shareable as it already was. When the target does not exist yet, the temp file's own
	 * permissions are left alone - the caller's directory policy then decides who can see it.
	 * <p>
	 * A no-op on filesystems without POSIX permissions (Windows), and never fails the write: permissions are a
	 * best-effort concern, and refusing to replace a file because they could not be copied would be worse.
	 *
	 * @param source The fully written temporary file about to be moved into place
	 * @param target The file it replaces
	 */
	private static void carryPermissions( Path source, Path target ) {
		try {
			PosixFileAttributeView sourceView = Files.getFileAttributeView( source, PosixFileAttributeView.class );
			if ( sourceView == null || !Files.exists( target ) ) {
				// A brand new entry is left exactly as the OS created it (umask and all). There is no "as before"
				// to copy, and inventing wider permissions for a file nobody asked to share is not this helper's
				// job.
				return;
			}
			PosixFileAttributeView targetView = Files.getFileAttributeView( target, PosixFileAttributeView.class );
			if ( targetView == null ) {
				return;
			}
			// Replacing an entry keeps what the entry already had: the replacement was written to a temp file, and
			// POSIX creates those owner-only, so without this a shared cache entry would narrow to owner-only - and
			// on a volume without setgid it would also change group, which is just as unreadable to the other nodes.
			PosixFileAttributes attributes = targetView.readAttributes();
			sourceView.setPermissions( attributes.permissions() );
			sourceView.setGroup( attributes.group() );
		} catch ( IOException | UnsupportedOperationException e ) {
			// Best effort only - see above
		}
	}

	/**
	 * Replace a file with an atomic move, retrying when the platform refuses to replace a file that is
	 * currently open.
	 * <p>
	 * Windows fails a replace with {@code AccessDeniedException} while another thread or process has the
	 * target open for reading, which is exactly what a reload-on-change watcher or a
	 * {@code bx:schedule} reload does while a task is being persisted. Retrying briefly turns a failed
	 * write into a slightly delayed one. On POSIX the first attempt succeeds and this never loops.
	 *
	 * @param source The fully written temporary file
	 * @param target The file to replace
	 *
	 * @throws IOException if every attempt failed
	 */
	private static void moveReplacing( Path source, Path target ) throws IOException {
		carryPermissions( source, target );
		IOException lastFailure = null;

		for ( int attempt = 1; attempt <= ATOMIC_MOVE_ATTEMPTS; attempt++ ) {
			try {
				try {
					Files.move( source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING );
				} catch ( AtomicMoveNotSupportedException e ) {
					// Some filesystems cannot promise atomicity. Replacing is still strictly better than
					// truncating the target in place, which is what a plain write does.
					Files.move( source, target, StandardCopyOption.REPLACE_EXISTING );
				}
				return;
			} catch ( IOException e ) {
				lastFailure = e;
				try {
					Thread.sleep( ATOMIC_MOVE_RETRY_MILLIS );
				} catch ( InterruptedException interrupted ) {
					Thread.currentThread().interrupt();
					throw e;
				}
			}
		}

		throw lastFailure;
	}

	/**
	 * Moves a file from source to destination
	 *
	 * @param source      the source file path
	 * @param destination the destination file path
	 */
	public static void move( String source, String destination ) {
		move( source, destination, true );
	}

	/**
	 * Moves a file from source to destination
	 *
	 * @param source      the source file path
	 * @param destination the destination file path
	 * @param createPath  whether to create the parent directory if it does not exist
	 */
	public static void move( String source, String destination, boolean createPath ) {
		move( source, destination, createPath, false );
	}

	/**
	 * Moves a file from source to destination
	 *
	 * @param source      the source file path
	 * @param destination the destination file path
	 * @param createPath  whether to create the parent directory if it does not exist
	 * @param overwrite   whether to overwrite the destination file if it exists
	 */
	public static void move( String source, String destination, boolean createPath, boolean overwrite ) {
		Path	start	= Path.of( source );
		Path	end		= Path.of( destination );
		if ( !createPath && !Files.exists( end.getParent() ) ) {
			throw new BoxRuntimeException( "The directory [" + end.toAbsolutePath().toString()
			    + "] cannot be created because the parent directory [" + end.getParent().toAbsolutePath().toString()
			    + "] does not exist.  To prevent this error set the createPath argument to true." );
		} else {
			try {
				if ( Files.exists( end ) ) {
					if ( !overwrite ) {
						throw new BoxRuntimeException( "The target path of [" + end.toAbsolutePath().toString() + "] already exists" );
					} else {
						Files.delete( end );
					}
				}
				if ( createPath ) {
					Files.createDirectories( end.getParent() );
				}
				Files.move( start, end );
			} catch ( IOException e ) {
				throw new BoxIOException( e );
			}
		}
	}

	/**
	 * Is the file path a valid file path. If the test throws an exception, it is
	 * assumed that the file path is invalid.
	 *
	 * @param filePath the file path
	 *
	 * @return a boolean as to whether the file path is valid
	 */
	public static boolean isValidFilePath( Path filePath ) {
		return Files.exists( filePath );
	}

	/**
	 * Is the file path a valid file path
	 *
	 * @param filePath the file path string
	 *
	 * @return a boolean as to whether the file path is valid
	 */
	public static boolean isValidFilePath( String filePath ) {
		try {
			return isValidFilePath( Path.of( filePath ) );
		} catch ( InvalidPathException e ) {
			return false;
		}
	}

	/**
	 * Tests whether a file is binary
	 *
	 * @param filePath the file path string
	 *
	 * @return a boolean as to whether the file is binary
	 *
	 * @throws IOException
	 */
	public static boolean isBinaryFile( String filePath ) {
		return isBinaryMimeType( getMimeType( filePath ) );
	}

	/**
	 * Tests whether a given mime type is a binary mime type
	 *
	 * @param mimeType the mime type string to test
	 *
	 * @return a boolean as to whether the mime type is binary
	 */
	public static boolean isBinaryMimeType( String mimeType ) {
		// if we can't determine a mimetype from a path we assume the file is text (
		// e.g. a friendly URL )
		if ( mimeType == null || mimeType.split( "/" ).length == 1 ) {
			return false;
		}

		// if this is a content-type header we need to strip the charset
		if ( mimeType.split( ";" ).length > 1 ) {
			mimeType = mimeType.split( ";" )[ 0 ];
		}

		String[] mimeParts = mimeType.split( "/" );

		return !TEXT_MIME_PREFIXES.contains( mimeParts[ 0 ].toLowerCase() )
		    && !TEXT_MIME_SUFFIXES.stream().anyMatch( suffix -> mimeParts[ 1 ].toLowerCase().startsWith( StringCaster.cast( suffix ).toLowerCase() ) );
	}

	/**
	 * Gets the MIME type for the file path/file object you have specified.
	 *
	 * @param filePath the file path string or File instance
	 *
	 * @return the MIME type string or null if not found
	 */
	public static String getMimeType( String filePath ) {
		try {
			if ( filePath.substring( 0, 4 ).equalsIgnoreCase( "http" ) ) {
				String contentType = Files.probeContentType( Paths.get( new URI( filePath ).toURL().getFile() ).getFileName() );
				if ( contentType == null ) {
					contentType = getRemoteFileContentType( filePath );
				}
				return contentType;
			} else {
				return Files.probeContentType( Paths.get( filePath ).getFileName() );
			}
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		} catch ( URISyntaxException e ) {
			throw new BoxRuntimeException( "The provided URL [" + filePath + "] is not a valid. " + e.getMessage() );
		}
	}

	/**
	 * Retrieves the content type of a remote file
	 * <p>
	 * The request goes through the shared HTTP stack, not a raw connection of our own, so the BoxLang
	 * trust store, the proxy settings and the timeouts all apply. A raw {@code HttpURLConnection} would
	 * consult only the JVM-wide default, so a certificate installed with {@code sslCertificateInstall}
	 * would not be trusted for this request.
	 *
	 * @param src The remote URL to ask about
	 *
	 * @return The Content-Type header, or null when the response carries none
	 */
	public static String getRemoteFileContentType( String src ) {
		try {
			// Parsed first so a malformed URL is reported as such, rather than as a failed request.
			new URI( src );

			BoxHttpClient	httpClient	= BoxRuntime.getInstance().getHttpService().getOrBuildClient(
			    "HTTP/1.1",
			    true,
			    BoxHttpClient.DEFAULT_CONNECTION_TIMEOUT,
			    null, null, null, null,
			    null, null
			);

			// A HEAD request, so the content is not downloaded to learn its type.
			IStruct			result		= ( IStruct ) httpClient
			    .newRequest( src, BoxRuntime.getInstance().getRuntimeContext() )
			    .head()
			    .timeout( BoxHttpClient.DEFAULT_READ_TIMEOUT )
			    .send();

			// The shared stack reports a failed request as a result rather than an exception, so an error
			// status is raised here. Without this a handshake failure would look like a response with no
			// Content-Type, and this method would quietly return null.
			Object			rawStatus	= result.get( Key.statusCode );
			int				statusCode	= ( rawStatus == null ) ? 0 : IntegerCaster.cast( rawStatus );
			if ( statusCode >= 400 ) {
				throw new BoxRuntimeException( "The request for [" + src + "] returned HTTP [" + statusCode + "]" );
			}

			return HttpResponseHelper.extractFirstHeaderByName( result.getAsStruct( Key.responseHeader ), Key.contentType );
		} catch ( URISyntaxException e ) {
			throw new RuntimeException( "Error parsing URI: " + src, e );
		} catch ( Exception e ) {
			// A failed fetch has always been reported as a BoxIOException here, so the shared HTTP stack's
			// own failure is carried through as the cause of one rather than changing the type callers see.
			throw new BoxIOException( "Error fetching content type for URL: " + src, new IOException( e.getMessage(), e ) );
		}
	}

	/**
	 * Tests whether a file or directory exists
	 *
	 * @param path Can be a relative or absolute path
	 *
	 * @return
	 */
	public static Boolean exists( String path ) {
		try {
			return Files.exists( Paths.get( path ).toAbsolutePath() );
		} catch ( java.nio.file.InvalidPathException e ) {
			return false;
		}
	}

	/**
	 * Returns a struct of information on a file - supports the FileInfo and
	 * GetFileInfo BIFs
	 *
	 * @param filePath The filepath or File object
	 * @param verbose  Currently returns the GetFileInfo additional information -
	 *                 this should be either deprecated or expanded at a later date
	 *
	 * @return a Struct containing the info of the file or directory
	 */
	public static IStruct info( Object filePath, Boolean verbose ) {
		Path path = null;
		if ( filePath instanceof String stringPath ) {
			path = Path.of( stringPath );
		} else if ( filePath instanceof Path pathPath ) {
			path = pathPath;
		} else if ( filePath instanceof File filePathFile ) {
			path = filePathFile.toPath();
		} else if ( filePath instanceof BoxFile filePathFile ) {
			path = filePathFile.getPath();
		} else {
			throw new BoxRuntimeException( "The provided filePath argument must be a string, Path, File, or BoxFile instance." );
		}
		IStruct infoStruct = new Struct();
		try {
			infoStruct.put( "name", path.getFileName().toString() );
			infoStruct.put( "path", path.toAbsolutePath().toString() );
			infoStruct.put( "size", Files.isDirectory( path ) ? 0l : Files.size( path ) );
			infoStruct.put( "type", Files.isDirectory( path ) ? "directory" : "file" );
			boolean isLink = Files.isSymbolicLink( path );
			infoStruct.put( "isLink", isLink );
			infoStruct.put( "linkTarget", isLink ? Files.readSymbolicLink( path ).toString() : "" );
			infoStruct.put( "lastModified",
			    new DateTime( Files.getLastModifiedTime( path ).toInstant() ).setFormat( "MMMM, d, yyyy HH:mm:ss Z" ) );
			if ( verbose == null || !verbose ) {
				// fileInfo method compatibile keys
				infoStruct.put( "attributes", "" );
				infoStruct.put( "mode",
				    isPosixCompliant( path ) ? StringCaster.cast( posixSetToOctal( Files.getPosixFilePermissions( path ) ) )
				        : "" );
				infoStruct.put( "read", Files.isReadable( path ) );
				infoStruct.put( "write", Files.isWritable( path ) );
				infoStruct.put( "execute", Files.isExecutable( path ) );
				infoStruct.put( "checksum", !Files.isDirectory( path ) ? EncryptionUtil.checksum( path, "md5" ) : "" );
			} else {
				// getFileInfo method compatibile keys
				infoStruct.put( "parent", path.getParent().toAbsolutePath().toString() );
				infoStruct.put( "isHidden", Files.isHidden( path ) );
				infoStruct.put( "canRead", Files.isReadable( path ) );
				infoStruct.put( "canWrite", Files.isWritable( path ) );
				infoStruct.put( "canExecute", Files.isExecutable( path ) );
				infoStruct.put( "isArchive", IS_WINDOWS ? Files.getAttribute( path, "dos:archive" ) : false );
				infoStruct.put( "isSystem", IS_WINDOWS ? Files.getAttribute( path, "dos:system" ) : false );
				infoStruct.put( "isAttributesSupported", IS_WINDOWS );
				infoStruct.put( "isModeSupported", isPosixCompliant( path ) );
				infoStruct.put( "isCaseSensitive",
				    !Files.exists( Path.of( path.toAbsolutePath().toString().toUpperCase() ) ) );
			}
			return infoStruct;
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	/**
	 * Serializes a target Serializable object to a file destination as binary data.
	 * If the file already exists, it will be overwritten.
	 *
	 * @param target   The target object to serialize
	 * @param filePath The file path to serialize to
	 */
	public static void serializeToFile( Object target, Path filePath ) {
		Path directory = filePath.toAbsolutePath().getParent();

		try {
			// Serialize to a sibling temp file, then swap it in. A plain truncate-then-write lets another
			// process read a half-written stream, which fails deserialization with EOFException - and in a
			// clustered cache that is a reader crashing because a writer was mid-write, not a corrupt entry.
			Path tempFile = Files.createTempFile( directory, filePath.getFileName().toString(), ".tmp" );
			try {
				try ( OutputStream fileStream = Files.newOutputStream( tempFile, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
				    StandardOpenOption.WRITE ) ) {
					try ( ObjectOutputStream objStream = new ObjectOutputStream( fileStream ) ) {
						objStream.writeObject( target );
					} catch ( IOException e ) {
						throw new BoxIOException( String.format(
						    "The target entry [%s] could not be written to the file path [%s]. The message received was: %s",
						    TypeUtil.getObjectName( target ),
						    filePath.toString(),
						    e.getMessage()
						),
						    e
						);
					}
				}
				moveReplacing( tempFile, filePath );
			} finally {
				Files.deleteIfExists( tempFile );
			}
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	/**
	 * Deserializes a target Serializable object from a file destination as binary data
	 *
	 * @param filePath The file path to deserialize from
	 *
	 * @return The deserialized object
	 */
	public static Object deserializeFromFile( Path filePath ) {
		try ( InputStream fileStream = Files.newInputStream( filePath ) ) {
			try ( RuntimeObjectInputStream objStream = new RuntimeObjectInputStream( fileStream ) ) {
				return objStream.readObject();
			} catch ( ClassNotFoundException e ) {
				throw new BoxRuntimeException(
				    "Cannot cast the deserialized object to a known class.",
				    e
				);
			} catch ( IOException e ) {
				throw new BoxIOException( String.format(
				    "The file path [%s] could not be read. The message received was: %s",
				    filePath.toString(),
				    e.getMessage()
				),
				    e
				);
			}
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	/**
	 * Copy a resource to a path
	 *
	 * @param resourcePath The path to the resource to copy
	 * @param targetPath   The path to copy the resource to
	 * @param overwrite    True if the file should be overwritten if it exists
	 *
	 * @throws BoxRuntimeException if the resource cannot be found or copied
	 */
	public static void copyResourceToPath( String resourcePath, Path targetPath, boolean overwrite ) {
		// Check if the file exists, and if overwrite is true, then skip
		if ( Files.exists( targetPath ) && !overwrite ) {
			return;
		}

		// Check if the resource path is valid
		if ( resourcePath == null || resourcePath.isEmpty() ) {
			throw new BoxRuntimeException( "Resource path cannot be null or empty." );
		}

		// Open the resource as an InputStream
		try ( InputStream inputStream = BoxRuntime.class.getResourceAsStream( resourcePath ) ) {
			if ( inputStream == null ) {
				throw new BoxRuntimeException( "Resource not found: " + resourcePath );
			}
			CopyOption[] options = overwrite
			    ? new CopyOption[] { StandardCopyOption.REPLACE_EXISTING }
			    : new CopyOption[ 0 ];
			Files.copy(
			    inputStream,
			    targetPath,
			    options
			);
		} catch ( IOException e ) {
			throw new BoxRuntimeException( "Could not copy resource [" + resourcePath + "] to [" + targetPath + "]", e );
		}
	}

	/**
	 * ------------------------------------------------------------------
	 * Directory Operations
	 * ------------------------------------------------------------------
	 */

	/**
	 * Creates a directory from a string path, using the default permissions and ensuring the path exists.
	 *
	 * @param directoryPath the path to create. This can be root-relative or absolute.
	 *
	 * @throws IOException if an I/O error occurs creating the directory or if the path is invalid
	 */
	public static void createDirectory( String directoryPath ) {
		createDirectory( directoryPath, true, null );
	}

	/**
	 * Creates a directory from a string path.
	 *
	 * @param directoryPath the path to create. This can be root-relative or absolute.
	 * @param createPath    whether to create the full path or just the directory
	 * @param mode          the POSIX permissions to set on the directory, or null to use default permissions
	 *
	 * @throws IOException if an I/O error occurs creating the directory or if the path is invalid
	 */
	public static void createDirectory( String directoryPath, boolean createPath, String mode ) {
		try {
			if ( createPath ) {
				Files.createDirectories( Path.of( directoryPath ) );
			} else {
				Files.createDirectory( Path.of( directoryPath ) );
			}

			if ( mode != null ) {
				FileSystemUtil.setPosixPermissions( directoryPath, mode );
			}
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	/**
	 * ------------------------------------------------------------------
	 * Directory Deletions
	 * ------------------------------------------------------------------
	 */

	/**
	 * Deletes a file from a string path.
	 *
	 * @param directoryPath the path to create. This can be root-relative or absolute.
	 * @param recursive     whether to delete the directory recursively, including all contents
	 *
	 * @throws IOException if an I/O error occurs deleting the directory or if the path is invalid
	 */
	public static void deleteDirectory( String directoryPath, boolean recursive ) {
		deleteDirectory( directoryPath, recursive, false );
	}

	/**
	 * Deletes a directory from a string path.
	 *
	 * @param directoryPath the path to delete. This can be root-relative or absolute.
	 * @param recursive     whether to delete the directory recursively, including all contents
	 * @param followLinks   whether to follow symbolic links when recursing. If false, links are removed as links and their targets are never touched.
	 *                      A symbolic link given as the top-level path only has the link itself removed, whatever the value of followLinks. If true, the
	 *                      contents of the folders that links inside the directory point to are deleted as well, except for a link that leads back into
	 *                      the tree being deleted or to a folder above it. That kind of link is removed as a link, so cycles cannot loop or delete the
	 *                      folder the tree lives in.
	 *
	 * @throws IOException if an I/O error occurs deleting the directory or if the path is invalid
	 */
	public static void deleteDirectory( String directoryPath, boolean recursive, boolean followLinks ) {
		deleteDirectory( directoryPath, recursive, followLinks, true, new ArrayList<>() );
	}

	/**
	 * Deletes a directory, tracking the real paths of the directories being emptied so link cycles can be detected.
	 *
	 * @param directoryPath the path to delete
	 * @param recursive     whether to delete the contents first
	 * @param followLinks   whether to follow symbolic links found inside the directory
	 * @param topLevel      true for the path the caller asked to delete, false for anything found while recursing. A symbolic link at the top level is
	 *                      always removed as a link.
	 * @param active        the real paths of the directories above this one that are still being emptied. Only used when following links.
	 */
	private static void deleteDirectory( String directoryPath, boolean recursive, boolean followLinks, boolean topLevel, List<Path> active ) {
		Path			targetDirectory	= Path.of( directoryPath );
		LinkOption[]	linkOptions		= followLinks ? new LinkOption[ 0 ] : new LinkOption[] { LinkOption.NOFOLLOW_LINKS };

		// A symbolic link is only descended into when followLinks is true, and never when it is the path the caller gave us
		boolean			isLink			= Files.isSymbolicLink( targetDirectory );
		boolean			descend			= recursive && ( !isLink || ( followLinks && !topLevel ) );
		Path			realPath		= null;

		if ( descend && followLinks ) {
			try {
				realPath = targetDirectory.toRealPath();
			} catch ( IOException e ) {
				throw new BoxIOException( e );
			}
			final Path resolved = realPath;
			// This is a directory that is already being emptied, or one that contains it. Following it would loop or delete the folder we
			// are inside, so only the link is removed.
			if ( active.stream().anyMatch( dir -> dir.startsWith( resolved ) ) ) {
				descend = false;
			}
		}

		if ( descend ) {
			if ( realPath != null ) {
				active.add( realPath );
			}
			try ( DirectoryStream<Path> stream = Files.newDirectoryStream( targetDirectory ) ) {
				for ( Path entry : stream ) {
					if ( Files.isDirectory( entry, linkOptions ) ) {
						deleteDirectory( entry.toString(), true, followLinks, false, active );
					} else {
						Files.delete( entry );
					}
				}
			} catch ( IOException e ) {
				throw new BoxIOException( e );
			} finally {
				if ( realPath != null ) {
					active.remove( active.size() - 1 );
				}
			}
		}

		try {
			Files.delete( targetDirectory );
		} catch ( DirectoryNotEmptyException e ) {
			throw new BoxRuntimeException( "The directory " + directoryPath
			    + " is not empty and may not be deleted without the recursive option." );
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	/**
	 * ------------------------------------------------------------------
	 * Directory Listing
	 * ------------------------------------------------------------------
	 */

	/**
	 * Lists the contents of a directory
	 *
	 * @param path    the path to list
	 * @param recurse whether to recurse into subdirectories
	 * @param filter  a glob filter or a closure to filter the results as a Predicate
	 * @param sort    a string containing the sort field and direction
	 * @param type    the type of files to list
	 *
	 * @return a stream of paths
	 */
	public static Stream<Path> listDirectory( String path, boolean recurse, Object filter, String sort, String type ) {
		return listDirectory( path, recurse, filter, sort, type, false );
	}

	/**
	 * Lists the contents of a directory
	 *
	 * @param path        the path to list
	 * @param recurse     whether to recurse into subdirectories
	 * @param filter      a glob filter or a closure to filter the results as a Predicate
	 * @param sort        a string containing the sort field and direction
	 * @param type        the type of files to list
	 * @param followLinks whether to descend into symbolic links to directories when recursing. The top-level path is always resolved.
	 *
	 * @return a stream of paths
	 */
	@SuppressWarnings( "unchecked" )
	public static Stream<Path> listDirectory( String path, boolean recurse, Object filter, String sort, String type, boolean followLinks ) {
		Path targetPath = Path.of( path );

		// If path doesn't exist, return an empty stream
		if ( !Files.exists( targetPath ) ) {
			return Stream.empty();
		}

		// Setup variables
		final String		theType			= type.toLowerCase();
		String[]			sortElements	= sort.split( ( "\\s+" ) );
		String				sortField		= sortElements[ 0 ];
		String				sortDirection	= sortElements.length > 1 ? sortElements[ 1 ].toLowerCase() : "asc";
		Comparator<Path>	pathSort		= null;
		Stream<Path>		directoryStream	= null;

		switch ( sortField ) {
			case "size" :
				pathSort = ( final Path a, final Path b ) -> {
					try {
						return sortDirection.equals( "desc" )
						    ? ( int ) Long.compareUnsigned( Files.size( b ), Files.size( a ) )
						    : ( int ) Long.compareUnsigned( Files.size( a ), Files.size( b ) );
					} catch ( IOException e ) {
						return Long.compareUnsigned( 0l, 0l );
					}
				};
				break;
			case "directory" :
				pathSort = ( final Path a, final Path b ) -> sortDirection.equals( "desc" )
				    ? b.getParent().toString().compareTo( a.getParent().toString() )
				    : a.getParent().toString().compareTo( b.getParent().toString() );
				break;
			case "namenocase" :
				pathSort = ( final Path a, final Path b ) -> sortDirection.equals( "desc" )
				    ? b.toString().toLowerCase().compareTo( a.toString().toLowerCase() )
				    : a.toString().toLowerCase().compareTo( b.toString().toLowerCase() );
				break;
			default :
				pathSort = ( final Path a, final Path b ) -> sortDirection.equals( "desc" )
				    ? b.toString().compareTo( a.toString() )
				    : a.toString().compareTo( b.toString() );
				break;
		}

		// The top-level path is the one the caller asked for, so a symbolic link there is always resolved.
		// Links found while walking are only descended into when followLinks is true.
		FileVisitOption[]	walkOptions	= followLinks ? new FileVisitOption[] { FileVisitOption.FOLLOW_LINKS } : new FileVisitOption[ 0 ];
		int					maxDepth	= recurse ? Integer.MAX_VALUE : 1;

		try {
			Path walkRoot = !followLinks && Files.isSymbolicLink( targetPath ) ? targetPath.toRealPath() : targetPath;
			directoryStream = Files.walk( walkRoot, maxDepth, walkOptions )
			    // Present results under the path the caller gave us, not the resolved one
			    .map( walked -> walkRoot == targetPath ? walked : targetPath.resolve( walkRoot.relativize( walked ) ) )
			    .parallel()
			    .filter( filterPath -> !filterPath.equals( targetPath ) );
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}

		// Apply the type filter
		directoryStream = directoryStream.filter( item -> matchesType( item, theType ) );

		// Is the filter a string or a closure?
		if ( filter instanceof String castedFilter && castedFilter.length() > 1 ) {
			directoryStream = directoryStream.filter( item -> fileMatchesPattern( castedFilter, item.getFileName() ) );
		}
		// Predicate filter
		else if ( filter instanceof java.util.function.Predicate<?> ) {
			directoryStream = directoryStream.filter( ( java.util.function.Predicate<Path> ) filter );
		}

		// Finally, sort the stream
		return directoryStream.sorted( pathSort );
	}

	/**
	 * Copies a file or directory from source to destination. overwrite defaults to false
	 *
	 * @param source      the source file path
	 * @param destination the destination file path
	 * @param recurse     whether to recurse into subdirectories
	 * @param filter      a glob filter or a closure to filter the results as a Predicate
	 * @param createPaths whether to create the parent directory if it does not exist
	 */
	public static void copyDirectory(
	    String source,
	    String destination,
	    boolean recurse,
	    Object filter,
	    boolean createPaths ) {
		copyDirectory( source, destination, recurse, filter, createPaths, false );
	}

	/**
	 * Copies a file or directory from source to destination
	 *
	 * @param source      the source file path
	 * @param destination the destination file path
	 * @param recurse     whether to recurse into subdirectories
	 * @param filter      a glob filter or a closure to filter the results as a Predicate
	 * @param createPaths whether to create the parent directory if it does not exist
	 * @param overwrite   whether to overwrite existing files at the destination
	 */
	public static void copyDirectory(
	    String source,
	    String destination,
	    boolean recurse,
	    Object filter,
	    boolean createPaths,
	    boolean overwrite ) {
		copyDirectory( source, destination, recurse, filter, createPaths, overwrite, false );
	}

	/**
	 * Copies a file or directory from source to destination
	 *
	 * @param source      the source file path
	 * @param destination the destination file path
	 * @param recurse     whether to recurse into subdirectories
	 * @param filter      a glob filter or a closure to filter the results as a Predicate
	 * @param createPaths whether to create the parent directory if it does not exist
	 * @param overwrite   whether to overwrite existing files at the destination
	 * @param followLinks whether to follow symbolic links. If false, a link inside the source is copied as a link. If true, the target content is copied.
	 */
	public static void copyDirectory(
	    String source,
	    String destination,
	    boolean recurse,
	    Object filter,
	    boolean createPaths,
	    boolean overwrite,
	    boolean followLinks ) {
		Path				start	= Path.of( source );
		Path				end		= Path.of( destination );
		List<CopyOption>	options	= new ArrayList<>();
		if ( overwrite ) {
			options.add( StandardCopyOption.REPLACE_EXISTING );
		}
		if ( !followLinks ) {
			options.add( LinkOption.NOFOLLOW_LINKS );
		}
		CopyOption[] copyOptions = options.toArray( new CopyOption[ 0 ] );

		if ( createPaths && !Files.exists( end ) ) {
			try {
				Files.createDirectories( end );
			} catch ( IOException e ) {
				throw new BoxIOException( e );
			}
		}

		if ( Files.isDirectory( start ) ) {
			Stream<Path> directoryListing = null;
			if ( filter instanceof String filterString ) {
				directoryListing = listDirectory( source, recurse, filterString, "name", "all", followLinks );
			} else if ( filter instanceof java.util.function.Predicate<?> filterPredicate ) {
				directoryListing = listDirectory( source, recurse, createPaths ? filterPredicate : null, "name", "all", followLinks );
			} else {
				throw new BoxRuntimeException( "The filter argument to the method DirectoryCopy filter must either be a string or function/closure" );
			}
			if ( !recurse ) {
				// A shallow copy only copies files, not sub directories. Symbolic links are copied as links, even when they point to a directory
				// or to nothing, unless we are following links.
				directoryListing = directoryListing.filter( item -> Files.isRegularFile( item ) || ( !followLinks && Files.isSymbolicLink( item ) ) );
			}
			directoryListing.forEachOrdered( path -> {
				Path	sourcePath		= Path.of( source );
				Path	relativePath	= sourcePath.relativize( path );
				Path	targetPath		= Path.of( destination ).resolve( relativePath );
				Path	targetParent	= targetPath.getParent();
				if ( recurse && !Files.exists( targetParent ) ) {
					try {
						Files.createDirectories( targetParent );
					} catch ( IOException e ) {
						throw new BoxIOException( e );
					}

				}
				try {
					// our stream is in parallel async so if this is a directory it may already have
					// been created. A symbolic link at the target is not a directory, so it reaches the copy and its overwrite rules.
					if ( !Files.isDirectory( targetPath, LinkOption.NOFOLLOW_LINKS ) ) {
						Files.copy( path, targetPath, copyOptions );
					}
				} catch ( IOException e ) {
					throw new BoxIOException( e );
				}
			} );
		} else {
			try {
				Files.copy( start, end, overwrite ? new CopyOption[] { StandardCopyOption.REPLACE_EXISTING } : new CopyOption[ 0 ] );
			} catch ( IOException e ) {
				throw new BoxIOException( e );
			}
		}
	}

	/**
	 * Get the system temp directory. Always ends wtih a file separator.
	 *
	 * @return The system temp directory
	 */
	public static String getTempDirectory() {
		String tempDir = System.getProperty( "java.io.tmpdir" );
		if ( !tempDir.endsWith( "/" ) && !tempDir.endsWith( "\\" ) ) {
			tempDir += File.separator;
		}
		return tempDir;
	}

	/**
	 * Create a directory if it doesn't exist
	 *
	 * @param path The path(s) to the directory to create
	 *
	 * @throws BoxRuntimeException if the directory cannot be created
	 */
	public static void createDirectoryIfMissing( String path ) {
		createDirectoryIfMissing( Path.of( path ) );
	}

	/**
	 * Create a directory if it doesn't exist
	 *
	 * @param path The path(s) to the directory to create
	 *
	 * @throws BoxRuntimeException if the directory cannot be created
	 */
	public static void createDirectoryIfMissing( Path path ) {
		if ( Files.notExists( path ) ) {
			try {
				Files.createDirectories( path );
			} catch ( IOException e ) {
				throw new BoxRuntimeException( "Could not create directory at [" + path + "]", e );
			}
		}
	}

	/**
	 * ------------------------------------------------------------------
	 * Permission Operations
	 * ------------------------------------------------------------------
	 */

	/**
	 * gets the posix permission of a file or directory
	 *
	 * @param filePath the file path string
	 *
	 * @return the permission set
	 *
	 * @throws IOException if an I/O error occurs getting the permissions or if the path is invalid
	 */
	public static Set<PosixFilePermission> getPosixPermissions( String filePath ) {
		Path path = Path.of( filePath );
		if ( !isPosixCompliant( path ) ) {
			throw new BoxRuntimeException(
			    "The underlying file system for path  [" + filePath + "] is not posix compliant." );
		} else {
			try {
				return Files.getPosixFilePermissions( Path.of( filePath ) );
			} catch ( IOException e ) {
				throw new BoxIOException( e );
			}
		}
	}

	/**
	 * Tests whether the file system requested by the path is posix compliant
	 *
	 * @param filePath the file path string
	 *
	 * @return A boolean as to whether the the file system is compliant
	 */
	public static boolean isPosixCompliant( Object filePath ) {
		Path path = null;
		if ( filePath instanceof String ) {
			path = Path.of( ( String ) filePath );
		} else {
			path = ( Path ) filePath;
		}
		return path.getFileSystem().supportedFileAttributeViews().contains( "posix" );
	}

	/**
	 * Sets the posix permissions on a file
	 *
	 * @param filePath the file path string or File instance
	 * @param mode     the cast three-digit string noting the permissions
	 */
	public static void setPosixPermissions( Object filePath, String mode ) {
		Path path = null;
		if ( filePath instanceof String ) {
			path = Path.of( ( String ) filePath );
		} else {
			path = ( Path ) filePath;
		}
		if ( !isPosixCompliant( path ) ) {
			throw new BoxRuntimeException(
			    "The underlying file system for path  [" + filePath + "] is not posix compliant." );
		} else if ( mode.length() != 3 ) {
			throw new BoxRuntimeException( "The file or directory mode [" + mode + "] is not a valid permission set." );
		} else {
			try {
				// try an integer cast to make sure it's a valid directive set
				try {
					IntegerCaster.cast( mode );
				} catch ( Exception e ) {
					throw new BoxRuntimeException(
					    "The file or directory mode [" + mode + "] is not a valid permission set." );
				}
				Files.setPosixFilePermissions( path, octalToPosixPermissions( mode ) );
			} catch ( IOException e ) {
				throw new BoxIOException( e );
			}
		}
	}

	/**
	 * Utility method to parse numeric permission mode in to a usable permission set
	 *
	 * @param mode The numeric string representation of the mode ( e.g. 755, 644, etc )
	 *
	 * @return The PosixFilePermission set
	 */
	public static Set<PosixFilePermission> octalToPosixPermissions( String mode ) {
		final char[]	directiveSet	= mode.toCharArray();
		final char[]	attributeSet	= { '-', '-', '-', '-', '-', '-', '-', '-', '-' };
		for ( int i = directiveSet.length - 1; i >= 0; i-- ) {
			int n = directiveSet[ i ] - '0';
			if ( i == directiveSet.length - 1 ) {
				if ( ( n & 1 ) != 0 )
					attributeSet[ 8 ] = 'x';
				if ( ( n & 2 ) != 0 )
					attributeSet[ 7 ] = 'w';
				if ( ( n & 4 ) != 0 )
					attributeSet[ 6 ] = 'r';
			} else if ( i == directiveSet.length - 2 ) {
				if ( ( n & 1 ) != 0 )
					attributeSet[ 5 ] = 'x';
				if ( ( n & 2 ) != 0 )
					attributeSet[ 4 ] = 'w';
				if ( ( n & 4 ) != 0 )
					attributeSet[ 3 ] = 'r';
			} else if ( i == directiveSet.length - 3 ) {
				if ( ( n & 1 ) != 0 )
					attributeSet[ 2 ] = 'x';
				if ( ( n & 2 ) != 0 )
					attributeSet[ 1 ] = 'w';
				if ( ( n & 4 ) != 0 )
					attributeSet[ 0 ] = 'r';
			}
		}
		String attributes = new String( attributeSet );
		return PosixFilePermissions.fromString( attributes );
	}

	/**
	 * Converts a set of {@link PosixFilePermission} to chmod-style octal file mode.
	 *
	 * @param permissions the posix permissions set
	 *
	 * @return the octal integer representing the permission set
	 */
	public static int posixSetToOctal( Set<PosixFilePermission> permissions ) {
		int octal = 0;
		for ( PosixFilePermission permissionBit : permissions ) {
			switch ( permissionBit ) {
				case OWNER_READ :
					octal |= OWNER_READ_FILEMODE;
					break;
				case OWNER_WRITE :
					octal |= OWNER_WRITE_FILEMODE;
					break;
				case OWNER_EXECUTE :
					octal |= OWNER_EXEC_FILEMODE;
					break;
				case GROUP_READ :
					octal |= GROUP_READ_FILEMODE;
					break;
				case GROUP_WRITE :
					octal |= GROUP_WRITE_FILEMODE;
					break;
				case GROUP_EXECUTE :
					octal |= GROUP_EXEC_FILEMODE;
					break;
				case OTHERS_READ :
					octal |= OTHERS_READ_FILEMODE;
					break;
				case OTHERS_WRITE :
					octal |= OTHERS_WRITE_FILEMODE;
					break;
				case OTHERS_EXECUTE :
					octal |= OTHERS_EXEC_FILEMODE;
					break;
			}
		}
		return octal;
	}

	/**
	 * ------------------------------------------------------------------
	 * Helper Operations
	 * ------------------------------------------------------------------
	 */

	/**
	 * Take input stream, read it, and return byte array
	 *
	 * @param inputStream The input stream to read
	 *
	 * @return The byte array
	 */
	public static byte[] convertInputStreamToByteArray( InputStream inputStream ) {
		ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();

		try ( byteArrayOutputStream ) {
			byte[]	buffer	= new byte[ 1024 ];
			int		length;
			while ( ( length = inputStream.read( buffer ) ) != -1 ) {
				byteArrayOutputStream.write( buffer, 0, length );
			}
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}

		return byteArrayOutputStream.toByteArray();
	}

	/**
	 * Take input stream, read it, and return string
	 *
	 * @param inputStream The input stream to read
	 *
	 * @return The string
	 */
	public static String convertInputStreamToString( InputStream inputStream ) {
		return new String( convertInputStreamToByteArray( inputStream ), DEFAULT_CHARSET );
	}

	/**
	 * Expands a path to an absolute path. If the path is already absolute, it is
	 * returned as is.
	 *
	 * @param context The context in which the BIF is being invoked.
	 * @param path    The path to expand
	 *
	 * @return The expanded path represented in a ResolvedFilePath record
	 */
	public static ResolvedFilePath expandPath( IBoxContext context, String path ) {
		return expandPath( context, path, false );
	}

	/**
	 * Expands a path to an absolute path. If the path is already absolute, it is
	 * returned as is.
	 *
	 * @param context The context in which the BIF is being invoked.
	 * @param path    The path to expand
	 *
	 * @return The expanded path represented in a ResolvedFilePath record
	 */
	public static ResolvedFilePath expandPath( IBoxContext context, String path, boolean externalOnly ) {
		ResolvedFilePath resolvedFilePath = context.findClosestTemplate();
		return expandPath( context, path, resolvedFilePath, externalOnly );
	}

	/**
	 * Expands a path to an absolute path. If the path is already absolute, it is
	 * returned as is.
	 *
	 * @param context  The context in which the BIF is being invoked.
	 * @param path     The path to expand
	 * @param basePath The base path to use for relative paths
	 *
	 * @return The expanded path represented in a ResolvedFilePath record
	 */
	public static ResolvedFilePath expandPath( IBoxContext context, String path, ResolvedFilePath basePath ) {
		return expandPath( context, path, basePath, false );
	}

	/**
	 * Expands a path to an absolute path. If the path is already absolute, it is
	 * returned as is.
	 *
	 * @param context      The context in which the BIF is being invoked.
	 * @param path         The path to expand
	 * @param basePath     The base path to use for relative paths
	 * @param externalOnly Whether to only consider external paths.
	 *
	 * @return The expanded path represented in a ResolvedFilePath record
	 */
	public static ResolvedFilePath expandPath( IBoxContext context, String path, ResolvedFilePath basePath, boolean externalOnly ) {
		IStruct mappings = context.getConfig().getAsStruct( Key.mappings );
		return expandPath( mappings, path, basePath, externalOnly );
	}

	/**
	 * Expands a path to an absolute path. If the path is already absolute, it is
	 * returned as is.
	 *
	 * @param mappings The mappings to use for resolving the path.
	 * @param path     The path to expand
	 * @param basePath The base path to use for relative paths
	 *
	 * @return The expanded path represented in a ResolvedFilePath record
	 */
	public static ResolvedFilePath expandPath( IStruct mappings, String path, ResolvedFilePath basePath, boolean externalOnly ) {
		return expandPath( mappings, path, basePath, externalOnly, false );
	}

	/**
	 * Expands a path to an absolute path. If the path is already absolute, it is
	 * returned as is.
	 *
	 * @param mappings      The mappings to use for resolving the path.
	 * @param path          The path to expand
	 * @param basePath      The base path to use for relative paths
	 * @param forceRelative Whether to force the path to be treated as relative. Absolute paths will be expanded again.
	 *
	 * @return The expanded path represented in a ResolvedFilePath record
	 */
	@SuppressWarnings( "unused" )
	public static ResolvedFilePath expandPath( IStruct mappings, String path, ResolvedFilePath basePath, boolean externalOnly, boolean forceRelative ) {
		// This really isn't a valid path, but ColdBox does this by carelessly appending too many slashes to view paths
		if ( path.startsWith( "//" ) ) {
			// strip one of them off
			path = path.substring( 1 );
		}
		// Change all instances of \ to / to make it Java Standard.
		path = path.replace( "\\", "/" );
		String	originalPath		= path;
		Path	originalPathPath	= null;
		originalPathPath = Path.of( originalPath );
		// If we're forcing the input to be treated as relative, then never allow it to be absolute.
		boolean isAbsolute = forceRelative ? false : originalPathPath.isAbsolute();

		// If the incoming path does NOT start with a /, then we make it relative to the current template (if there is one)
		if ( !isAbsolute && !path.startsWith( SLASH_PREFIX ) ) {
			if ( basePath != null ) {
				// There are codepaths where ad-hoc source code has a source path of "unknown". That's not really ideal, but
				// if we try to process this, we'll get crazy errors.
				if ( basePath.absolutePath() != null && !basePath.absolutePath().toString().equals( "unknown" ) ) {
					return basePath.newFromRelative( mappings, path );
				}
			}
			// No template, no problem. Slap a slash on, and we'll match it below
			path = SLASH_PREFIX + path;
		}

		// Let's find the longest mapping that matches the start of the path
		// Mappings are already sorted by length, so we can just take the first one that matches
		final String			finalPath				= path;
		Map.Entry<Key, Object>	matchingMappingEntry	= mappings
		    .entrySet()
		    .stream()
		    .parallel()
		    .filter( entry -> {
															    if ( externalOnly && ! ( ( Mapping ) entry.getValue() ).external() ) {
																    return false;
															    }
															    // Don't match the root mapping yet, we'll do that below
															    if ( entry.getKey().getName().equals( "/" ) ) {
																    return false;
															    }
															    // Standard startswith check
															    // /foo/bar/baz starts with /foo/bar
															    if ( Strings.CI.startsWith( finalPath, entry.getKey().getName() ) ) {
																    return true;
															    }
															    // Edge case where mapping is defined with trailing slash, but expand path was called without a trailing slash
															    // /foo/bar "starts with" /foo/bar/
															    if ( entry.getKey().getName().length() == finalPath.length() + 1
															        && ( finalPath + "/" ).equalsIgnoreCase( entry.getKey().getName() ) ) {
																    return true;
															    }
															    return false;
														    } )
		    .findFirst()
		    .orElse( null );
		if ( matchingMappingEntry != null ) {
			path = path.substring( Math.min( matchingMappingEntry.getKey().getName().length(), path.length() ) );
			String	matchingMapping	= matchingMappingEntry.getValue().toString();
			Path	result			= Path.of( matchingMapping, path ).toAbsolutePath();

			return ResolvedFilePath.of( matchingMappingEntry.getKey().getName(), matchingMapping, Path.of( finalPath ).normalize().toString(),
			    result.normalize() );

		}

		// System.out.println( "Original path path: " + originalPathPath.toString() );
		// System.out.println( "Original path exists: " + Files.exists( originalPathPath ) );
		// System.out.println( "Original path isAbsolute: " + isAbsolute );
		// System.out.println( "Original path resolved: " + ResolvedFilePath.of( originalPathPath ).absolutePath().toString() );
		// System.out.println( "File Separator is unix: " + File.separator.equals( "/" ) );

		// If C:/foo is absolute, then great, but /foo has to actually exist on disk before I'll take it as really absolute
		if ( isAbsolute && !originalPath.equals( "/" ) ) {
			// detect if *nix OS file system...
			if ( File.separator.equals( "/" ) ) {
				// System.out.println( "We are Unix now... " );
				// ... if so the path needs to start with / AND the parent must exist (and the parent can't be /)
				Boolean originalPathExists = null;
				if ( originalPath.startsWith( "/" ) && ! ( originalPathExists = Files.exists( originalPathPath ) )
				    && !originalPathPath.getParent().toString().equals( "/" ) ) {
					// System.out.println( "We are in the conditional now... " );
					String[]	pathParts	= originalPath.substring( 1, originalPath.length() - 1 ).split( "/" );
					String		tld			= "/" + pathParts[ 0 ];
					boolean		tldExists	= Files.exists( Path.of( tld ) );
					if ( tldExists ) {
						return ResolvedFilePath.of( originalPathPath );
					}
				} else if ( originalPathExists != null ? originalPathExists : Files.exists( originalPathPath ) ) {
					return ResolvedFilePath.of( originalPathPath );
				}
			} else {

				return ResolvedFilePath.of( originalPathPath );

			}
		}

		if ( interceptorService.hasState( BoxEvent.ON_MISSING_MAPPING.key() ) ) {
			IStruct interceptData = Struct.ofNonConcurrent( Key.path, path, Key.resolvedFilePath, null );
			// An interceptor can populate a ResolvedFilePath instance in the interceptData struct to supply the resolved path
			interceptorService.announce(
			    BoxEvent.ON_MISSING_MAPPING,
			    interceptData
			);
			if ( interceptData.get( Key.resolvedFilePath ) != null ) {
				// if an interceptor puts a bad value here, we'll get a class cast exception. We can validate it, but it should error either way.
				return ( ResolvedFilePath ) interceptData.get( Key.resolvedFilePath );
			}
		}

		// We give up, just assume it uses the root mapping of /
		Mapping rootMapping = mappings.getAs( Mapping.class, Key._slash );
		// This SHOULD always exist, but I suppose it could be deleted technically.
		if ( rootMapping == null ) {
			throw new BoxRuntimeException( "No mapping found for /, cannot expand path." );
		}
		// Not sure there is really any valid value we can return here. If the / mapping is marked private, then we basically can't expand
		// anything not serviced by a more specific mapping.
		if ( externalOnly && !rootMapping.external() ) {
			throw new BoxRuntimeException( "The mapping for / is not external, cannot expand path." );
		}
		String	rootMappingTarget	= rootMapping.path();
		Path	result				= Path.of( rootMappingTarget, path ).toAbsolutePath();
		return ResolvedFilePath.of( "/", rootMappingTarget, Path.of( finalPath ).normalize().toString(), result.normalize() );
	}

	/**
	 * Tries to match a given absolute path to mappings in the environment and will return a path that is contracted by the shortest matched mapping. If there are no matches, returns the absolute path it was given.
	 *
	 * @param context The context in which the BIF is being invoked.
	 * @param path    The path to contract
	 *
	 * @return The contracted path represented in a ResolvedFilePath record. (The contracted path will be in the relativePath property)
	 */
	public static ResolvedFilePath contractPath( IBoxContext context, String path ) {
		return contractPath( context, path, null );
	}

	/**
	 * Tries to match a given absolute path to mappings in the environment and will return a path that is contracted by the shortest matched mapping. If there are no matches, returns the absolute path it was given.
	 *
	 * @param context          The context in which the BIF is being invoked.
	 * @param path             The path to contract
	 * @param preferredMapping A mapping to check for a match first
	 *
	 * @return The contracted path represented in a ResolvedFilePath record. (The contracted path will be in the relativePath property)
	 */
	public static ResolvedFilePath contractPath( IBoxContext context, String path, String preferredMapping ) {
		IStruct mappings = context.getConfig().getAsStruct( Key.mappings );
		return contractPath( mappings, path, preferredMapping );
	}

	/**
	 * Tries to match a given absolute path to mappings in the environment and will return a path that is contracted by the shortest matched mapping. If there are no matches, returns the absolute path it was given.
	 *
	 * @param mappings         The mappings to use for path contraction
	 * @param path             The path to contract
	 * @param preferredMapping A mapping to check for a match first
	 *
	 * @return The contracted path represented in a ResolvedFilePath record. (The contracted path will be in the relativePath property)
	 */
	public static ResolvedFilePath contractPath( IStruct mappings, String path, String preferredMapping ) {
		String finalPath = Path.of( path ).normalize().toString().replace( "\\", "/" );

		if ( preferredMapping != null && mappings.get( Key.of( preferredMapping ) ) != null ) {
			String mappingDirectory = mappings.getAs( Mapping.class, Key.of( preferredMapping ) ).path();
			mappingDirectory = Path.of( mappingDirectory ).normalize().toString().replace( "\\", "/" );
			if ( File.separator.equals( "/" ) ? finalPath.startsWith( mappingDirectory )
			    : Strings.CI.startsWith( finalPath, mappingDirectory ) ) {

				// strip the dir from the path
				String contractedPath = finalPath.substring( mappingDirectory.length() );

				if ( !contractedPath.startsWith( "/" ) ) {
					contractedPath = "/" + contractedPath;
				}

				if ( !preferredMapping.equals( "/" ) ) {
					// Avoid double //
					if ( preferredMapping.endsWith( "/" ) && contractedPath.startsWith( "/" ) ) {
						contractedPath = contractedPath.substring( 1 );
					}
					// Add mapping name back to relative path (which is inside of mapping root)
					contractedPath = preferredMapping + contractedPath;
				}

				return ResolvedFilePath.of(
				    preferredMapping,
				    mappingDirectory,
				    contractedPath,
				    Path.of( finalPath )
				);
			}

		}

		Map.Entry<Key, String> matchingMappingEntry = mappings
		    .entrySet()
		    .stream()
		    // negating length comparator to sort in descending order (checking longest match first)
		    .sorted( Comparator.comparingInt( entry -> -entry.getKey().getName().length() ) )
		    .map( entry -> new AbstractMap.SimpleEntry<Key, String>( entry.getKey(),
		        Path.of( entry.getValue().toString() ).normalize().toString().replace( "\\", "/" ) ) )
		    .filter( entry -> {
			    return File.separator.equals( "/" ) ? finalPath.startsWith( entry.getValue() )
			        : Strings.CI.startsWith( finalPath, entry.getValue() );
		    } )
		    .findFirst()
		    .orElse( null );

		if ( matchingMappingEntry != null ) {
			String contractedPath = finalPath.replace( matchingMappingEntry.getValue(), "" );
			if ( !contractedPath.startsWith( "/" ) ) {
				contractedPath = "/" + contractedPath;
			}

			String mappingName = matchingMappingEntry.getKey().getName();
			if ( !mappingName.equals( "/" ) ) {
				// Add mapping name back to relative path (which is inside of mapping root)
				contractedPath = mappingName + contractedPath;
			}

			return ResolvedFilePath.of(
			    matchingMappingEntry.getKey().getName(),
			    matchingMappingEntry.getValue(),
			    contractedPath,
			    Path.of( finalPath )
			);

		}

		return ResolvedFilePath.of(
		    null,
		    null,
		    finalPath,
		    Path.of( finalPath )
		);

	}

	/**
	 * Performs case insensitive path resolution. This will return a path, which may be different in case than the incoming path.
	 *
	 * @param path The path to check
	 *
	 * @return The resolved path or null if not found
	 */
	public static Path pathExistsCaseInsensitive( Path path ) {
		if ( Files.exists( path ) ) {
			return path;
		}
		return findCaseInsensitiveMatch( path );
	}

	/**
	 * Resolves a path by matching every segment case insensitively against the real directory contents.
	 * Unlike {@link #pathExistsCaseInsensitive(Path)}, this does not check first whether the path exists as given,
	 * so callers that already know the exact path is missing can skip that extra file system check.
	 * <p>
	 * Directory listings are cached (see {@link #DIRECTORY_LISTING_CACHE}) and revalidated against the directory's
	 * last-modified time, so repeated lookups in the same directories do not list them again.
	 * <p>
	 * On a case-insensitive file system this always returns null, since an exact check is all that is needed there.
	 *
	 * @param path The path to resolve
	 *
	 * @return The resolved path, which may differ in case from the incoming path, or null if not found
	 */
	public static Path findCaseInsensitiveMatch( Path path ) {
		if ( isCaseSensitiveFS ) {
			String		realPath		= "";
			String[]	pathSegments	= path.toString().replace( '\\', '/' ).split( "/" );
			if ( pathSegments.length > 0 && pathSegments[ 0 ].contains( ":" ) ) {
				realPath = pathSegments[ 0 ];
			}
			Boolean first = true;
			for ( String thisSegment : pathSegments ) {
				// Skip windows drive letter
				if ( realPath == pathSegments[ 0 ] && pathSegments[ 0 ].contains( ":" ) && first ) {
					first = false;
					continue;
				}
				// Skip empty segments
				if ( thisSegment.length() == 0 ) {
					continue;
				}

				Map<String, List<String>> children = getDirectoryListing( realPath + "/" );
				// This will happen if we have a matched file in the middle of a path like /foo/index.cfm/bar
				if ( children == null ) {
					return null;
				}
				// We're taking the FIRST MATCH in listing order. Buyer beware
				String match = findFirstIgnoreCase( children, thisSegment );
				// If we found no match, we've hit a dead end
				if ( match == null ) {
					return null;
				}
				realPath += "/" + match;
			}
			// If we made it through the loop, we've found a match
			return Paths.get( realPath );
		}
		return null;
	}

	/**
	 * Clears the cache of directory listings used by {@link #findCaseInsensitiveMatch(Path)}.
	 * The cache revalidates itself against directory modification times, so this is only needed
	 * to release memory or in tests.
	 */
	public static void clearDirectoryListingCache() {
		DIRECTORY_LISTING_CACHE.clear();
	}

	/**
	 * Returns the children of a directory, grouped by their case-folded name (see {@link #foldCase(String)}).
	 * Each group keeps the names in the order {@link File#list()} returned them, so the first entry of a group
	 * is the same first match the previous linear scan found.
	 * <p>
	 * A cached listing is reused while the directory's last-modified time is unchanged. A listing is only
	 * cached when the directory was last modified more than {@link #DIRECTORY_LISTING_MIN_AGE_MS} ago, so a
	 * change made within the same timestamp tick (on file systems with coarse timestamps) cannot be missed.
	 *
	 * @param directory The directory path, as built by {@link #findCaseInsensitiveMatch(Path)}
	 *
	 * @return The grouped children, or null if the path is not a readable directory
	 */
	private static Map<String, List<String>> getDirectoryListing( String directory ) {
		FileTime lastModified;
		try {
			lastModified = Files.getLastModifiedTime( Paths.get( directory ) );
		} catch ( IOException | InvalidPathException | SecurityException e ) {
			DIRECTORY_LISTING_CACHE.remove( directory );
			return null;
		}

		DirectoryListing cached = DIRECTORY_LISTING_CACHE.get( directory );
		if ( cached != null && cached.lastModified().equals( lastModified ) ) {
			return cached.children();
		}

		String[] names = new File( directory ).list();
		if ( names == null ) {
			DIRECTORY_LISTING_CACHE.remove( directory );
			return null;
		}

		Map<String, List<String>> children = new HashMap<>( names.length * 2 );
		for ( String name : names ) {
			children.computeIfAbsent( foldCase( name ), k -> new ArrayList<>( 1 ) ).add( name );
		}

		if ( System.currentTimeMillis() - lastModified.toMillis() > DIRECTORY_LISTING_MIN_AGE_MS ) {
			// Keep memory bounded. Entries are cheap to rebuild, so a full reset is good enough.
			if ( DIRECTORY_LISTING_CACHE.size() >= DIRECTORY_LISTING_CACHE_MAX_SIZE ) {
				DIRECTORY_LISTING_CACHE.clear();
			}
			DIRECTORY_LISTING_CACHE.put( directory, new DirectoryListing( lastModified, children ) );
		} else {
			DIRECTORY_LISTING_CACHE.remove( directory );
		}
		return children;
	}

	/**
	 * Finds the first child whose name equals the segment ignoring case.
	 * Every name that {@link String#equalsIgnoreCase(String)} matches has the same case-folded key,
	 * so only that group needs to be scanned.
	 *
	 * @param children The grouped children from {@link #getDirectoryListing(String)}
	 * @param segment  The path segment to look for
	 *
	 * @return The real name of the first matching child, or null if none matches
	 */
	private static String findFirstIgnoreCase( Map<String, List<String>> children, String segment ) {
		List<String> candidates = children.get( foldCase( segment ) );
		if ( candidates == null ) {
			return null;
		}
		for ( String candidate : candidates ) {
			if ( segment.equalsIgnoreCase( candidate ) ) {
				return candidate;
			}
		}
		return null;
	}

	/**
	 * Folds a name to a key such that two names matched by {@link String#equalsIgnoreCase(String)} always get the
	 * same key. It applies the same per code point comparison that method uses: upper case, then lower case.
	 *
	 * @param name The name to fold
	 *
	 * @return The case-folded key
	 */
	private static String foldCase( String name ) {
		StringBuilder folded = new StringBuilder( name.length() );
		name.codePoints().forEach( cp -> folded.appendCodePoint( Character.toLowerCase( Character.toUpperCase( cp ) ) ) );
		return folded.toString();
	}

	/**
	 * Creates a URI from a file path string
	 *
	 * @param input the file path string
	 *
	 * @return the URI
	 *
	 * @throws Exception
	 */
	public static URI createFileUri( String input ) {
		try {
			if ( input.startsWith( "/" ) || input.contains( ":" ) ) {
				if ( input.matches( "^[A-Za-z]:.*" ) ) {
					// Windows absolute path (e.g., C:\path\to\file)
					// Normalise backslashes and prepend "/" so the path component is "/C:/..."
					// Use the multi-argument URI constructor which encodes spaces and other
					// special characters automatically.
					return new URI( "file", "", "/" + input.replace( "\\", "/" ), null );
				} else if ( input.startsWith( "/" ) ) {
					// Unix-style absolute path (e.g., /path/to/file)
					// Use the multi-argument URI constructor which encodes spaces and other
					// special characters automatically.
					return new URI( "file", "", input, null );
				} else {
					// Already has a URI scheme (e.g., file:///path/to/file).
					// We deliberately use simple space-encoding here rather than the
					// multi-argument URI constructor to avoid double-encoding a string
					// that may already be partially percent-encoded.
					return new URI( input.replace( "\\", "/" ).replace( " ", "%20" ) );
				}
			} else {
				// Relative path: use multi-argument constructor to correctly encode
				// spaces and other special characters
				return new URI( null, null, input.replace( "\\", "/" ), null );
			}
		} catch ( URISyntaxException e ) {
			throw new RuntimeException( "The provided file path [" + input + "] is not a valid URI.", e );
		}
	}

	/**
	 * Creates a filter predicate for a directory stream based on the provided closure.
	 *
	 * @param context The context in which the BIF is being invoked.
	 * @param closure The closure to use for filtering.
	 *
	 * @return A predicate that filters paths based on the closure.
	 */
	public static java.util.function.Predicate<Path> createPathFilterPredicate( IBoxContext context, Function closure ) {
		return path -> BooleanCaster.cast( context.invokeFunction( closure, new Object[] { path.toString() } ) );
	}

	/**
	 * ------------------------------------------------------------------
	 * File Security Methods
	 * ------------------------------------------------------------------
	 */

	/**
	 * Determines whether a file operation is allowed or not based on the file extension.
	 *
	 * @param context The context in which the BIF is being invoked.
	 * @param file    The file to check, which can be a file name or a full path.
	 *
	 * @return true if the file operation is allowed, false otherwise.
	 */
	public static boolean isFileOperationAllowed( IBoxContext context, String file ) {
		String fileExtension = FilenameUtils.getExtension( file );
		return isExtensionAllowed( context, fileExtension );
	}

	/**
	 * Determines whether a file operation is allowed or not based on the file extension.
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param file      The file to check, which can be a file name or a full path.
	 * @param overrides A string of extensions which override the default disallow list
	 *
	 * @return true if the file operation is allowed, false otherwise.
	 */
	public static boolean isFileOperationAllowed( IBoxContext context, String file, String overrides ) {
		String fileExtension = FilenameUtils.getExtension( file );
		return isExtensionAllowed( context, fileExtension, overrides );
	}

	/**
	 * Determines whether a file extension is allowed or not.
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param extension The file extension to check, which can be just the extension or a full path.
	 *
	 * @return true if the extension is allowed, false otherwise.
	 */
	public static boolean isExtensionAllowed( IBoxContext context, String extension ) {
		return isExtensionAllowed( context, extension, null );
	}

	/**
	 * Determines whether a file extension is allowed or not.
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param extension The file extension to check, which can be just the extension or a full path.
	 * @param overrides A string of extensions which override the default disallow list
	 *
	 * @return true if the extension is allowed, false otherwise.
	 */
	public static boolean isExtensionAllowed( IBoxContext context, String extension, String overrides ) {

		if ( overrides != null
		    &&
		    ListUtil.asList( overrides, ListUtil.DEFAULT_DELIMITER ).stream().map( Key::of ).anyMatch( ext -> Key.of( extension ).equals( ext ) ) ) {
			return true;
		}

		Object	allowed	= context.getConfigItem( Key.allowedFileOperationExtensions, new Array() );
		Array	allowedExtensions;
		if ( allowed instanceof Array || allowed instanceof List ) {
			allowedExtensions = ArrayCaster.cast( allowed );
		} else {
			allowedExtensions = ListUtil.asList( StringCaster.cast( allowed ), "" );
		}

		Object	disallowed	= context.getConfigItem( Key.disallowedFileOperationExtensions, new Array() );
		Array	disallowedExtensions;
		if ( disallowed instanceof Array || disallowed instanceof List ) {
			disallowedExtensions = ArrayCaster.cast( disallowed );
		} else {
			disallowedExtensions = ListUtil.asList( StringCaster.cast( disallowed ), ListUtil.DEFAULT_DELIMITER );
		}

		// Allowed always supercedes disallowed
		if ( allowedExtensions.contains( "*" ) || allowedExtensions.stream().map( Key::of ).anyMatch( ext -> Key.of( extension ).equals( ext ) ) ) {
			return true;
		} else {
			return !disallowedExtensions.stream().map( Key::of ).anyMatch( ext -> Key.of( extension ).equals( ext ) );
		}
	}

	/**
	 * ------------------------------------------------------------------
	 * Private Helpers
	 * ------------------------------------------------------------------
	 */

	/**
	 * Checks if the file system is case sensitive by creating two files with similar names and checking if they can coexist.
	 *
	 * @return true if the file system is case sensitive, false otherwise
	 */
	private static boolean caseSensitivityCheck() {
		try {
			File	currentWorkingDir	= new File( System.getProperty( "java.io.tmpdir" ) );
			File	case1				= new File( currentWorkingDir, "case1" );
			File	case2				= new File( currentWorkingDir, "Case1" );
			case1.createNewFile();
			if ( case2.createNewFile() ) {
				case1.delete();
				case2.delete();
				return true;
			} else {
				case1.delete();
				return false;
			}
		} catch ( Throwable e ) {
			e.printStackTrace();
		}
		return true;
	}

}
