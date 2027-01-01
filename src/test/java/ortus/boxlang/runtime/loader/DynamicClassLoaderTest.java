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
package ortus.boxlang.runtime.loader;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.modules.ModuleRecord;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.ModuleService;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.exceptions.BoxIOException;

public class DynamicClassLoaderTest {

	static BoxRuntime runtime;

	@BeforeAll
	public static void setUp() {
		runtime = BoxRuntime.getInstance( true );
	}

	@Test
	@DisplayName( "Load Class Successfully" )
	void testLoadClassSuccessfully() throws ClassNotFoundException, IOException {

		// Given
		Path				libPath				= Paths.get( "src/test/resources/libs/" ).toAbsolutePath().normalize();
		URL[]				urls				= DynamicClassLoader.getJarURLs( libPath );
		ClassLoader			parentClassLoader	= getClass().getClassLoader();
		DynamicClassLoader	dynamicClassLoader	= new DynamicClassLoader( Key.of( "TestClassLoader" ), urls, parentClassLoader, false );

		try {
			assertThat( dynamicClassLoader.getURLs() ).hasLength( 3 );
			assertThat( dynamicClassLoader.getResource( "config.properties" ) ).isNotNull();

			// String targetClass = "com.github.benmanes.caffeine.cache.Caffeine";
			String		targetClass	= "HelloWorld";
			Class<?>	loadedClass	= dynamicClassLoader.loadClass(
			    targetClass
			); // Replace with an actual test class name

			// Then
			assertThat( loadedClass ).isNotNull();
			assertThat( loadedClass.getName() ).isEqualTo( targetClass );
			assertThat( loadedClass.getClassLoader() ).isEqualTo( dynamicClassLoader );
			// Check cache
			assertThat( dynamicClassLoader.isCacheEmpty() ).isFalse();
			assertThat( dynamicClassLoader.getCacheSize() ).isEqualTo( 1 );
			assertThat( dynamicClassLoader.getCacheKeys() ).contains( targetClass );
		} finally {
			dynamicClassLoader.close();
		}
	}

	@ParameterizedTest
	@ValueSource( strings = { "HelloWorld", "org.junit.jupiter.api.Test" } )
	@DisplayName( "Load local and parent classes with a null thread context class loader" )
	void testLoadClassWithNullThreadContextClassLoader( String className ) throws Exception {
		URL[]		urls				= { Paths.get( "src/test/resources/libs/helloworld.jar" ).toAbsolutePath().toUri().toURL() };
		Thread		thread				= Thread.currentThread();
		ClassLoader	originalClassLoader	= thread.getContextClassLoader();

		try ( DynamicClassLoader loader = new DynamicClassLoader( Key.of( "NullContextClassLoader" ), urls, getClass().getClassLoader(), false ) ) {
			// PostgreSQL's SharedTimer temporarily clears the context class loader while
			// initializing its query-timeout timer. Class loading must still work in that state.
			thread.setContextClassLoader( null );
			try {
				Class<?> loadedClass = loader.loadClass( className );
				assertThat( loadedClass.getName() ).isEqualTo( className );
			} finally {
				thread.setContextClassLoader( originalClassLoader );
			}
		}
	}

	@Test
	@DisplayName( "Class Not Found" )
	void testClassNotFound() throws Exception {
		// Given
		URL[]				urls				= new URL[] { /* Add your test URLs here */ };
		ClassLoader			parentClassLoader	= getClass().getClassLoader();
		DynamicClassLoader	dynamicClassLoader	= new DynamicClassLoader( Key.of( "TestClassLoader" ), urls, parentClassLoader, false );

		// When
		try {
			dynamicClassLoader.loadClass( "NonExistentClass" );
		} catch ( ClassNotFoundException e ) {
			// Then
			assertThat( e ).isNotNull();
			assertThat( e.getMessage() ).contains( "NonExistentClass" );
		} finally {
			dynamicClassLoader.close();
		}
	}

	@Test
	@DisplayName( "Concurrent direct findClass lookups define a class only once" )
	void testConcurrentDirectFindClass() throws Exception {
		URL[]			urls		= { Paths.get( "src/test/resources/libs/helloworld.jar" ).toAbsolutePath().toUri().toURL() };
		int				threads		= 24;
		int				iterations	= 16;
		ExecutorService	executor	= Executors.newFixedThreadPool( threads );
		String			targetClass	= "HelloWorld";

		try {
			for ( int i = 0; i < iterations; i++ ) {
				try ( DynamicClassLoader loader = new DynamicClassLoader(
				    Key.of( "ConcurrentDirectFindClassLoader" ),
				    urls,
				    getClass().getClassLoader(),
				    false ) ) {
					CyclicBarrier			barrier	= new CyclicBarrier( threads );
					List<Future<Class<?>>>	futures	= new ArrayList<>();

					for ( int t = 0; t < threads; t++ ) {
						futures.add( executor.submit( () -> {
							barrier.await( 10, TimeUnit.SECONDS );
							return loader.findClass( targetClass, false, false );
						} ) );
					}

					Class<?> firstClass = null;
					for ( Future<Class<?>> future : futures ) {
						Class<?> loadedClass = future.get( 10, TimeUnit.SECONDS );
						assertThat( loadedClass ).isNotNull();
						assertThat( loadedClass.getName() ).isEqualTo( targetClass );
						assertThat( loadedClass.getClassLoader() ).isEqualTo( loader );
						if ( firstClass == null ) {
							firstClass = loadedClass;
						} else {
							assertThat( loadedClass ).isSameInstanceAs( firstClass );
						}
					}
				}
			}
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	@DisplayName( "Concurrent findClass and loadClass lookups define a class only once" )
	void testConcurrentFindClassAndLoadClass() throws Exception {
		URL[]			urls		= { Paths.get( "src/test/resources/libs/helloworld.jar" ).toAbsolutePath().toUri().toURL() };
		int				threads		= 24;
		int				iterations	= 16;
		ExecutorService	executor	= Executors.newFixedThreadPool( threads );
		String			targetClass	= "HelloWorld";

		try {
			for ( int i = 0; i < iterations; i++ ) {
				try ( DynamicClassLoader loader = new DynamicClassLoader(
				    Key.of( "ConcurrentFindAndLoadClassLoader" ),
				    urls,
				    getClass().getClassLoader(),
				    false ) ) {
					CyclicBarrier			barrier	= new CyclicBarrier( threads );
					List<Future<Class<?>>>	futures	= new ArrayList<>();

					for ( int t = 0; t < threads; t++ ) {
						boolean useDirectFind = ( t % 2 ) == 0;
						futures.add( executor.submit( () -> {
							barrier.await( 10, TimeUnit.SECONDS );
							return useDirectFind
							    ? loader.findClass( targetClass, false, false )
							    : loader.loadClass( targetClass );
						} ) );
					}

					Class<?> firstClass = null;
					for ( Future<Class<?>> future : futures ) {
						Class<?> loadedClass = future.get( 10, TimeUnit.SECONDS );
						assertThat( loadedClass ).isNotNull();
						assertThat( loadedClass.getName() ).isEqualTo( targetClass );
						assertThat( loadedClass.getClassLoader() ).isEqualTo( loader );
						if ( firstClass == null ) {
							firstClass = loadedClass;
						} else {
							assertThat( loadedClass ).isSameInstanceAs( firstClass );
						}
					}
				}
			}
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	@DisplayName( "Close ClassLoader" )
	void testCloseClassLoader() throws Exception {
		// Given
		URL[]				urls				= new URL[] { /* Add your test URLs here */ };
		ClassLoader			parentClassLoader	= getClass().getClassLoader();
		DynamicClassLoader	dynamicClassLoader	= new DynamicClassLoader( Key.of( "TestClassLoader" ), urls, parentClassLoader, false );

		// When
		dynamicClassLoader.close();

		// Then
		assertThat( dynamicClassLoader.getDynamicParent() ).isNull();
		assertThat( dynamicClassLoader.isCacheEmpty() ).isTrue();
	}

	@Test
	@DisplayName( "Load Class from module" )
	void testLoadClassFromModule() throws ClassNotFoundException, IOException {

		var					runtime				= BoxRuntime.getInstance( true );
		URL[]				urls				= new URL[] {};
		DynamicClassLoader	dynamicClassLoader	= new DynamicClassLoader( Key.of( "TestClassLoaderModule" ), urls, runtime.getRuntimeLoader(), false );

		Key					moduleName			= new Key( "test" );
		String				physicalPath		= Paths.get( "./modules/test" ).toAbsolutePath().toString();
		ModuleRecord		moduleRecord		= new ModuleRecord( physicalPath );
		IBoxContext			context				= new ScriptingRequestBoxContext();
		ModuleService		moduleService		= runtime.getModuleService();

		// When
		moduleRecord
		    .loadDescriptor( context )
		    .register( context )
		    .activate( context );

		moduleService.getRegistry().put( moduleName, moduleRecord );

		String		targetClass	= "HelloWorld";
		Class<?>	loadedClass	= dynamicClassLoader.loadClass( targetClass );
		dynamicClassLoader.close();

		assertThat( loadedClass ).isNotNull();
		assertThat( loadedClass.getName() ).isEqualTo( targetClass );

	}

	@Test
	@DisplayName( "Add Paths - Single String Path" )
	void testAddPathsSingleString() throws Exception {
		// Given
		Path				libPath				= Paths.get( "src/test/resources/libs/" ).toAbsolutePath().normalize();
		ClassLoader			parentClassLoader	= getClass().getClassLoader();
		DynamicClassLoader	dynamicClassLoader	= new DynamicClassLoader( Key.of( "TestAddPathsClassLoader" ), new URL[] {}, parentClassLoader, false );

		// Get initial URL count
		int					initialUrlCount		= dynamicClassLoader.getURLs().length;

		// When
		dynamicClassLoader.addPaths( libPath.toString() );

		// Then
		assertThat( dynamicClassLoader.getURLs().length ).isGreaterThan( initialUrlCount );

		// Should be able to load class from added path
		try {
			String		targetClass	= "HelloWorld";
			Class<?>	loadedClass	= dynamicClassLoader.loadClass( targetClass );
			assertThat( loadedClass ).isNotNull();
			assertThat( loadedClass.getName() ).isEqualTo( targetClass );
		} finally {
			dynamicClassLoader.close();
		}
	}

	@Test
	@DisplayName( "Add Paths - Array of Paths" )
	void testAddPathsArray() throws Exception {
		// Given
		Path				libPath				= Paths.get( "src/test/resources/libs/" ).toAbsolutePath().normalize();
		ClassLoader			parentClassLoader	= getClass().getClassLoader();
		DynamicClassLoader	dynamicClassLoader	= new DynamicClassLoader( Key.of( "TestAddPathsArrayClassLoader" ), new URL[] {}, parentClassLoader, false );

		// Create Array with multiple paths
		Array				paths				= new Array();
		paths.add( libPath.toString() );

		// Get initial URL count
		int initialUrlCount = dynamicClassLoader.getURLs().length;

		// When
		dynamicClassLoader.addPaths( paths );

		// Then
		assertThat( dynamicClassLoader.getURLs().length ).isGreaterThan( initialUrlCount );

		// Should be able to load class from added path
		try {
			String		targetClass	= "HelloWorld";
			Class<?>	loadedClass	= dynamicClassLoader.loadClass( targetClass );
			assertThat( loadedClass ).isNotNull();
			assertThat( loadedClass.getName() ).isEqualTo( targetClass );
		} finally {
			dynamicClassLoader.close();
		}
	}

	@Test
	@DisplayName( "Add Paths - Invalid Path Throws Exception" )
	void testAddPathsInvalidPath() throws Exception {
		// Given
		ClassLoader			parentClassLoader	= getClass().getClassLoader();
		DynamicClassLoader	dynamicClassLoader	= new DynamicClassLoader( Key.of( "TestInvalidPathClassLoader" ), new URL[] {}, parentClassLoader, false );

		try {
			// When/Then
			BoxIOException exception = assertThrows( BoxIOException.class, () -> {
				dynamicClassLoader.addPaths( "/non/existent/path/that/should/not/exist" );
			} );

			assertThat( exception.getMessage() ).contains( "Failed to add path" );
			assertThat( exception.getMessage() ).contains( "non/existent/path" );
		} finally {
			dynamicClassLoader.close();
		}
	}

	@Test
	@DisplayName( "Add Paths - Empty Array" )
	void testAddPathsEmptyArray() throws Exception {
		// Given
		ClassLoader			parentClassLoader	= getClass().getClassLoader();
		DynamicClassLoader	dynamicClassLoader	= new DynamicClassLoader( Key.of( "TestEmptyArrayClassLoader" ), new URL[] {}, parentClassLoader, false );

		// Create empty Array
		Array				emptyPaths			= new Array();

		// Get initial URL count
		int					initialUrlCount		= dynamicClassLoader.getURLs().length;

		// When
		dynamicClassLoader.addPaths( emptyPaths );

		// Then
		assertThat( dynamicClassLoader.getURLs().length ).isEqualTo( initialUrlCount );

		dynamicClassLoader.close();
	}

	// ---- Temp File Tests ----

	@Test
	@DisplayName( "Constructor creates temp copies of JAR files" )
	void testConstructorCreatesTempJars() throws Exception {
		Path				libPath				= Paths.get( "src/test/resources/libs/" ).toAbsolutePath().normalize();
		URL[]				urls				= DynamicClassLoader.getJarURLs( libPath );
		ClassLoader			parentClassLoader	= getClass().getClassLoader();
		DynamicClassLoader	dynamicClassLoader	= new DynamicClassLoader( Key.of( "TempJarTest" ), urls, parentClassLoader, false );

		try {
			URL[] clURLs = dynamicClassLoader.getURLs();

			// All JAR URLs should point to temp files in boxlang-jars directory
			for ( URL url : clURLs ) {
				String urlStr = url.toString();
				if ( urlStr.endsWith( ".jar" ) ) {
					assertThat( urlStr ).contains( "boxlang-jars" );
					// Temp naming: {originalName}-{pathHash}-{lastModified}.jar
				}
			}
			// Non-jar files (like config.properties) should remain at their original path
		} finally {
			dynamicClassLoader.close();
		}
	}

	@Test
	@DisplayName( "Temp files exist on disk and ORPHANS are deleted on close" )
	void testTempFilesExistAndOrphansAreDeletedOnClose() throws Exception {
		Path				libPath				= Paths.get( "src/test/resources/libs/" ).toAbsolutePath().normalize();
		URL[]				urls				= DynamicClassLoader.getJarURLs( libPath );
		ClassLoader			parentClassLoader	= getClass().getClassLoader();
		DynamicClassLoader	dynamicClassLoader	= new DynamicClassLoader( Key.of( "TempFileCleanup" ), urls, parentClassLoader, false );

		// Collect temp file paths before close
		List<File>			tempFilesBefore		= new ArrayList<>();
		for ( URL url : dynamicClassLoader.getURLs() ) {
			String urlStr = url.toString();
			if ( urlStr.endsWith( ".jar" ) ) {
				tempFilesBefore.add( new File( url.toURI() ) );
			}
		}

		// There should be at least some temp files for this CL
		assertThat( tempFilesBefore ).isNotEmpty();

		// Close — orphans (source gone/changed) are deleted, but valid files are kept
		dynamicClassLoader.close();

		// Source jars still exist with the same lastModified, so these temp files are
		// NOT orphans and must survive close (they're shared across processes).
		for ( File f : tempFilesBefore ) {
			assertThat( f.exists() ).isTrue();
		}
	}

	@Test
	@DisplayName( "addURL creates temp copies of JARs" )
	void testAddURLCreatesTempJar() throws Exception {
		String				jarPath				= Paths.get( "src/test/resources/libs/helloworld.jar" ).toAbsolutePath().toString();
		ClassLoader			parentClassLoader	= getClass().getClassLoader();
		DynamicClassLoader	dynamicClassLoader	= new DynamicClassLoader( Key.of( "AddURLTempTest" ), new URL[] {}, parentClassLoader, false );

		try {
			dynamicClassLoader.addURL( Paths.get( jarPath ).toUri().toURL() );

			URL[] clURLs = dynamicClassLoader.getURLs();
			assertThat( clURLs ).hasLength( 1 );

			String urlStr = clURLs[ 0 ].toString();
			// Should point to a temp location, not the original
			assertThat( urlStr ).contains( "boxlang-jars" );
			// Temp naming: {originalName}-{pathHash}-{lastModified}.jar
		} finally {
			dynamicClassLoader.close();
		}
	}

	@Test
	@DisplayName( "Config properties are NOT copied to temp (not a .jar file)" )
	void testNonJarFilesNotCopiedToTemp() throws Exception {
		URL[]				urls				= DynamicClassLoader.getJarURLs(
		    Paths.get( "src/test/resources/libs/" ).toAbsolutePath().normalize()
		);
		ClassLoader			parentClassLoader	= getClass().getClassLoader();
		DynamicClassLoader	dynamicClassLoader	= new DynamicClassLoader( Key.of( "NonJarTest" ), urls, parentClassLoader, false );

		try {
			for ( URL url : dynamicClassLoader.getURLs() ) {
				String urlStr = url.toString();
				// Only .jar files should be temp-copied
				if ( urlStr.endsWith( ".properties" ) || urlStr.endsWith( ".class" ) ) {
					assertThat( urlStr ).doesNotContain( "boxlang-jars" );
				}
			}
		} finally {
			dynamicClassLoader.close();
		}
	}

	@Test
	@DisplayName( "Close purges cached classes from global ClassLocator resolver cache" )
	void testClosePurgesGlobalResolverCache() throws Exception {
		Path				libPath	= Paths.get( "src/test/resources/libs/" ).toAbsolutePath().normalize();
		URL[]				urls	= DynamicClassLoader.getJarURLs( libPath );
		DynamicClassLoader	dcl		= new DynamicClassLoader( Key.of( "closePurgeTest" ), urls, getClass().getClassLoader(), false );
		ClassLocator		locator	= runtime.getClassLocator();

		try {
			// Load a class through the DCL
			Class<?> helloWorld = dcl.loadClass( "HelloWorld" );
			assertThat( helloWorld.getClassLoader() ).isEqualTo( dcl );

			// Put a ClassLocation referencing that DCL-loaded class into the resolver cache
			ClassLocation location = new ClassLocation(
			    "HelloWorld",
			    "HelloWorld.class",
			    "com.example",
			    ClassLocator.TYPE_JAVA,
			    helloWorld,
			    null,
			    true,
			    "testApp",
			    null
			);
			locator.getResolverCache().put( "purge:HelloWorld", location );
			assertThat( locator.getResolverCache() ).containsKey( "purge:HelloWorld" );

			// Close the DCL — this should call clearForClassLoader() and remove the entry
			dcl.close();

			assertThat( locator.getResolverCache() ).doesNotContainKey( "purge:HelloWorld" );
		} finally {
			// Ensure it's closed (double-close is guarded in close())
			dcl.close();
		}
	}

	@Test
	@DisplayName( "When jarTempFileCaching is false, JARs load from original paths" )
	void testJarCachingDisabledUsesOriginalURLs() throws Exception {
		Path	libPath		= Paths.get( "src/test/resources/libs/" ).toAbsolutePath().normalize();
		URL[]	urls		= DynamicClassLoader.getJarURLs( libPath );

		// Save old state, set caching to false
		boolean	original	= runtime.getConfiguration().jarTempFileCaching;
		runtime.getConfiguration().jarTempFileCaching = false;

		try {
			DynamicClassLoader dcl = new DynamicClassLoader( Key.of( "NoCacheTest" ), urls, getClass().getClassLoader(), false );

			try {
				// JAR URLs should point to the original paths, not temp boxlang-jars
				for ( URL url : dcl.getURLs() ) {
					String urlStr = url.toString();
					if ( urlStr.endsWith( ".jar" ) ) {
						assertThat( urlStr ).doesNotContain( "boxlang-jars" );
					}
				}
				// Class loading still works
				Class<?> helloWorld = dcl.loadClass( "HelloWorld" );
				assertThat( helloWorld ).isNotNull();
			} finally {
				dcl.close();
			}
		} finally {
			runtime.getConfiguration().jarTempFileCaching = original;
		}
	}

	@Test
	@DisplayName( "When jarTempFileCaching is false, no sidecar .origin files are written" )
	void testJarCachingDisabledNoSidecarFiles() throws Exception {
		Path	libPath		= Paths.get( "src/test/resources/libs/" ).toAbsolutePath().normalize();
		URL[]	urls		= DynamicClassLoader.getJarURLs( libPath );

		boolean	original	= runtime.getConfiguration().jarTempFileCaching;
		runtime.getConfiguration().jarTempFileCaching = false;

		try {
			DynamicClassLoader dcl = new DynamicClassLoader( Key.of( "NoSidecarTest" ), urls, getClass().getClassLoader(), false );

			try {
				// No .origin files should exist since no temp copies were made
				File tempDir = new File( System.getProperty( "java.io.tmpdir" ), "boxlang-jars" );
				if ( tempDir.isDirectory() ) {
					File[] sidecars = tempDir.listFiles( ( dir, name ) -> name.endsWith( ".origin" ) && name.contains( "NoSidecarTest" ) );
					assertThat( sidecars ).isEmpty();
				}
			} finally {
				dcl.close();
			}
		} finally {
			runtime.getConfiguration().jarTempFileCaching = original;
		}
	}

}
