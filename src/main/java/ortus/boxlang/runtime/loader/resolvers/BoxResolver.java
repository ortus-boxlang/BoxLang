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
package ortus.boxlang.runtime.loader.resolvers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.commons.lang3.Strings;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.RequestBoxContext;
import ortus.boxlang.runtime.interop.DynamicObject;
import ortus.boxlang.runtime.loader.ClassLocation;
import ortus.boxlang.runtime.loader.ClassLocator;
import ortus.boxlang.runtime.loader.ImportDefinition;
import ortus.boxlang.runtime.modules.ModuleRecord;
import ortus.boxlang.runtime.runnables.IClassRunnable;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.ModuleService;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.util.FileSystemUtil;
import ortus.boxlang.runtime.util.Mapping;
import ortus.boxlang.runtime.util.ResolvedFilePath;

/**
 * This resolver is in charge of resolving and returning BoxLang classes. It will follow the
 * rules of checking runtime mappings and the current template directory for the class requesting
 * resolution.
 * <p>
 * In order to access it you must go via the @{link ClassLocator} class, as the ClassLocator
 * controls all the resolvers in the runtime.
 * <p>
 * Example:
 *
 * <pre>
 * ClassLocator.getJavaResolver();
 * or
 * ClassLocator.getResolver( ClassLocator.JAVA_PREFIX );
 * </pre>
 */
public class BoxResolver extends BaseResolver {

	/**
	 * Empty list of imports
	 */
	private static final List<ImportDefinition> EMPTY_IMPORTS = List.of();

	/**
	 * --------------------------------------------------------------------------
	 * Constructor
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Constructor
	 *
	 * @param classLocator The class locator to use
	 */
	public BoxResolver( ClassLocator classLocator ) {
		super( "BoxResolver", "bx", classLocator );
	}

	/**
	 * --------------------------------------------------------------------------
	 * Resolvers
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Get all the valid extensions we can process.
	 * This list does NOT include the dot.
	 */
	public Set<String> getValidExtensions() {
		return BoxRuntime.getInstance().getConfiguration().validClassExtensions;
	}

	/**
	 * Each resolver has a way to resolve the class it represents.
	 * This method will be called by the {@link ClassLocator} class
	 * to resolve the class if the prefix matches.
	 *
	 * @param context   The current context of execution
	 * @param name      The name of the class to resolve
	 * @param loadClass When false, the class location is returned with informatino about where the class was found, but the class is not loaded and will be null.
	 *
	 * @return An optional class object representing the class if found
	 */
	public Optional<ClassLocation> resolve( IBoxContext context, String name, boolean loadClass ) {
		return resolve( context, name, EMPTY_IMPORTS, loadClass, Struct.EMPTY );
	}

	/**
	 * Each resolver has a way to resolve the class it represents.
	 * This method will be called by the {@link ClassLocator} class
	 * to resolve the class if the prefix matches.
	 *
	 * @param context The current context of execution
	 * @param name    The name of the class to resolve
	 *
	 * @return An optional class object representing the class if found
	 */
	@Override
	public Optional<ClassLocation> resolve( IBoxContext context, String name ) {
		return resolve( context, name, EMPTY_IMPORTS, true, Struct.EMPTY );
	}

	/**
	 * Each resolver has a way to resolve the class it represents.
	 * This method will be called by the {@link ClassLocator} class
	 * to resolve the class if the prefix matches with imports.
	 *
	 * @param context    The current context of execution
	 * @param name       The name of the class to resolve
	 * @param imports    The list of imports to use
	 * @param properties The properties to use
	 *
	 * @return An optional class object representing the class if found
	 */
	@Override
	public Optional<ClassLocation> resolve( IBoxContext context, String name, List<ImportDefinition> imports, IStruct properties ) {
		return resolve( context, name, imports, true, properties );
	}

	/**
	 * Each resolver has a way to resolve the class it represents.
	 * This method will be called by the {@link ClassLocator} class
	 * to resolve the class if the prefix matches with imports.
	 *
	 * @param context The current context of execution
	 * @param name    The name of the class to resolve
	 * @param imports The list of imports to use
	 *
	 * @return An optional class object representing the class if found
	 */
	public Optional<ClassLocation> resolve( IBoxContext context, String name, List<ImportDefinition> imports ) {
		return resolve( context, name, imports, true, Struct.EMPTY );
	}

	/**
	 * Each resolver has a way to resolve the class it represents.
	 * This method will be called by the {@link ClassLocator} class
	 * to resolve the class if the prefix matches with imports.
	 *
	 * @param context   The current context of execution
	 * @param name      The name of the class to resolve
	 * @param imports   The list of imports to use
	 * @param loadClass When false, the class location is returned with informatino about where the class was found, but the class is not loaded and will be null.
	 *
	 * @return An optional class object representing the class if found
	 */
	public Optional<ClassLocation> resolve( IBoxContext context, String name, List<ImportDefinition> imports, boolean loadClass, IStruct properties ) {
		// turn / into .
		name	= name.replace( "../", "DOT_DOT_SLASH" )
		    .replace( "/", "." )
		    .replace( "DOT_DOT_SLASH", "../" ).trim();

		// and trim leading and trailing dots
		name	= name.startsWith( "." ) && !name.startsWith( "../" ) ? name.substring( 1 ) : name;
		name	= name.endsWith( "." ) ? name.substring( 0, name.length() - 1 ) : name;

		final String fullyQualifiedName = expandFromImport( context, name, imports );

		return findFromClassRef( context, fullyQualifiedName, imports )
		    .or( () -> findInnerClassByDollarSign( context, fullyQualifiedName, imports, loadClass, properties ) )
		    .or( () -> findFromModules( context, fullyQualifiedName, imports, loadClass )
		        .or( () -> findFromLocal( context, fullyQualifiedName, imports, loadClass, properties ) ) );
	}

	/**
	 * Resolve a class name from an import that has a direct class reference (e.g., inner/local classes).
	 * 
	 * @param context            The current context of execution
	 * @param fullyQualifiedName The fully qualified name of the class to find
	 * @param imports            The list of imports to use
	 * 
	 * @return An optional ClassLocation if a matching import with class reference is found, empty otherwise
	 */
	public Optional<ClassLocation> findFromClassRef( IBoxContext context, String fullyQualifiedName, List<ImportDefinition> imports ) {
		return imports
		    .stream()
		    .filter( this::importApplies )
		    .filter( ImportDefinition::hasClassRef )
		    .filter( imp -> imp.alias().equalsIgnoreCase( fullyQualifiedName ) )
		    .findFirst()
		    .map( imp -> new ClassLocation(
		        fullyQualifiedName,
		        null,
		        "",
		        ClassLocator.TYPE_BX,
		        imp.classRef(),
		        null,
		        true,
		        context.getApplicationName(),
		        null
		    ) );
	}

	/**
	 * Resolve an inner class via the {@code $} separator syntax.
	 * For example, {@code path.to.Outer$Inner} resolves the outer class {@code path.to.Outer}
	 * and then looks up the inner class named {@code Inner} from the outer class's inner class map.
	 *
	 * @param context            The current context of execution
	 * @param fullyQualifiedName The fully qualified name containing a $ separator
	 * @param imports            The list of imports to use
	 * @param loadClass          Whether to load the class
	 * @param properties         Additional properties
	 *
	 * @return An optional ClassLocation if the inner class is found, empty otherwise
	 */
	@SuppressWarnings( "null" )
	private Optional<ClassLocation> findInnerClassByDollarSign(
	    IBoxContext context,
	    String fullyQualifiedName,
	    List<ImportDefinition> imports,
	    boolean loadClass,
	    IStruct properties ) {

		// Only applies if the name contains a $ separator
		int dollarIndex = fullyQualifiedName.lastIndexOf( '$' );
		if ( dollarIndex < 0 ) {
			return Optional.empty();
		}

		String					outerName		= fullyQualifiedName.substring( 0, dollarIndex );
		String					innerName		= fullyQualifiedName.substring( dollarIndex + 1 );

		// Recursively resolve the outer name — this handles nested inner classes like Class$Inner$InnerAgain
		Optional<ClassLocation>	outerLocation	= resolve( context, outerName, imports, true, properties );

		if ( outerLocation.isEmpty() ) {
			return Optional.empty();
		}

		// Load the outer class to trigger compilation of inner classes
		Class<?> outerClass = outerLocation.get().clazz( context );
		if ( outerClass == null || !IClassRunnable.class.isAssignableFrom( outerClass ) ) {
			return Optional.empty();
		}

		// Look up the inner class directly from the outer class's static innerBoxClasses field
		@SuppressWarnings( "unchecked" )
		Map<Key, Class<?>> innerClassMap = ( Map<Key, Class<?>> ) DynamicObject.of( outerClass ).getField( "innerBoxClasses" ).orElse( null );
		if ( innerClassMap == null ) {
			return Optional.empty();
		}
		Class<?> innerClass = innerClassMap.get( Key.of( innerName ) );

		if ( innerClass != null ) {
			return Optional.of( new ClassLocation(
			    fullyQualifiedName,
			    null,
			    "",
			    ClassLocator.TYPE_BX,
			    innerClass,
			    outerLocation.get().module(),
			    true,
			    context.getApplicationName(),
			    outerLocation.get().resolvedFilePath()
			) );
		}

		return Optional.empty();
	}

	/**
	 * Load a class from the registered runtime module class loaders
	 *
	 * @param context            The current context of execution
	 * @param fullyQualifiedName The fully qualified path of the class to load
	 * @param imports            The list of imports to use
	 *
	 * @return The loaded class or null if not found
	 */
	public Optional<ClassLocation> findFromModules( IBoxContext context, String fullyQualifiedName, List<ImportDefinition> imports ) {
		return findFromModules( context, fullyQualifiedName, imports, true );
	}

	/**
	 * This tries to load a BoxLang class from registered modules using the {@code fullyQualifiedName@moduleName} provided.
	 * If the class is not found, it will return an empty Optional.
	 * <p>
	 * If there is no module name, then we return an empty Optional, because it will delegate to the {@link #findFromLocal} method,
	 * which will look for the class in the current template directory, or using module mappings.
	 *
	 *
	 * @param context            The current context of execution
	 * @param fullyQualifiedName The fully qualified path of the class to load
	 * @param imports            The list of imports to use
	 * @param loadClass          When false, the class location is returned with informatino about where the class was found, but the class is not loaded and will be null.
	 *
	 * @return The loaded class or null if not found
	 */
	public Optional<ClassLocation> findFromModules( IBoxContext context, String fullyQualifiedName, List<ImportDefinition> imports, boolean loadClass ) {
		// Do we have a explicit module name? path.to.Class@moduleName
		String[] parts = fullyQualifiedName.split( "@" );

		// If we have a module name, then we need to load the class from the module explicitly
		if ( parts.length == 2 ) {
			// fullyQualifiedName = parts[ 0 ];
			// moduleName = parts[ 1 ];
			return findFromModule( parts[ 0 ], Key.of( parts[ 1 ] ), imports, context );
		}

		return Optional.ofNullable( null );
	}

	/**
	 * Find a class from a specific module explicitly.
	 *
	 * @param fullyQualifiedName The fully qualified path of the class to load in the module root
	 * @param moduleName         The name of the module to look in
	 * @param imports            The list of imports to use
	 * @param context            The current context of execution
	 *
	 * @throws BoxRuntimeException If the module is not found
	 *
	 * @return The ClassLocation record wrapped in an optional if found, empty otherwise
	 */
	@SuppressWarnings( "null" )
	public Optional<ClassLocation> findFromModule( String fullyQualifiedName, Key moduleName, List<ImportDefinition> imports, IBoxContext context ) {
		ModuleService moduleService = BoxRuntime.getInstance().getModuleService();

		// Verify the module exists, if not, it could be an actual file called foo@bar.bx
		if ( !moduleService.hasModule( moduleName ) ) {
			return Optional.empty();
		}

		// Get the module record and the physical path
		ModuleRecord	moduleRecord	= moduleService.getModuleRecord( moduleName );
		String			finalSlashName	= getFullyQualifiedSlashName( fullyQualifiedName );

		// See if path exists in this parent directory with a valid extension
		Path			targetPath		= findExistingPathWithValidExtension( moduleRecord.physicalPath, finalSlashName );
		if ( targetPath != null ) {
			ResolvedFilePath resolvedFilePath = ResolvedFilePath.of( targetPath );
			return Optional.of( new ClassLocation(
			    resolvedFilePath.getBoxFQN().getClassName(),
			    targetPath.toAbsolutePath().toString(),
			    resolvedFilePath.getBoxFQN().getPackageString(),
			    ClassLocator.TYPE_BX,
			    null,
			    moduleName.getName(),
			    true,
			    context.getApplicationName(),
			    resolvedFilePath
			) );
		}

		return Optional.empty();
	}

	/**
	 * Load a class from the configured directory byte code
	 *
	 * @param context            The current context of execution
	 * @param fullyQualifiedName The fully qualified path of the class to load
	 * @param imports            The list of imports to use
	 *
	 * @return The loaded class or null if not found
	 */
	public Optional<ClassLocation> findFromLocal( IBoxContext context, String fullyQualifiedName, List<ImportDefinition> imports ) {
		return findFromLocal( context, fullyQualifiedName, imports, true, Struct.EMPTY );
	}

	/**
	 * Load a class from the configured directory byte code
	 *
	 * @param context            The current context of execution
	 * @param fullyQualifiedName The fully qualified path of the class to load
	 * @param imports            The list of imports to use
	 * @param loadClass          When false, the class location is returned with informatino about where the class was found, but the class is not loaded and will be null.
	 *
	 * @return The loaded class or null if not found
	 */
	public Optional<ClassLocation> findFromLocal( IBoxContext context, String fullyQualifiedName, List<ImportDefinition> imports, boolean loadClass,
	    IStruct properties ) {
		final String finalSlashName = getFullyQualifiedSlashName( fullyQualifiedName );
		// Try to find the class using:
		// 1. Relative to the current template
		// 2. A mapping
		// 3. Custom tag directory or component/class path
		return findByRelativeLocation( context, finalSlashName, name, imports, loadClass )
		    // TODO: both of these method call context.getConfig(), but ideally we just call it once
		    // For classes found in a lookup directory, it will result in getConfig() being called twice.
		    .or( () -> findByMapping( context, finalSlashName, name, imports, loadClass, properties ) )
		    .or( () -> findByLookupDirectory( context, finalSlashName, name, imports, loadClass ) );
	}

	/**
	 * Find a class by mapping resolution
	 *
	 * @param context    The current context of execution
	 * @param slashName  The name of the class to find using slahes instead of dots
	 * @param name       The original dot notation name of the class to find
	 * @param imports    The list of imports to use
	 * @param loadClass  When false, the class location is returned with informatino about where the class was found, but the class is not loaded and will be null.
	 * @param properties The properties to use
	 *
	 * @return An Optional of {@link ClassLocation} if found, {@link Optional#empty()} otherwise
	 */
	@SuppressWarnings( "null" )
	private Optional<ClassLocation> findByMapping(
	    IBoxContext context,
	    String slashName,
	    String name,
	    List<ImportDefinition> imports,
	    boolean loadClass,
	    IStruct properties ) {

		boolean	externalOnly	= ( Boolean ) properties.getOrDefault( Key.externalOnly, false );

		// Look for a mapping that matches the start of the path
		IStruct	mappings		= context.getConfig().getAsStruct( Key.mappings );

		// System.out.println( "mappings: " + mappings );
		// System.out.println( "slashName: " + slashName );
		// getLogger().trace( "Resolving [{}] against mappings: [{}]", slashName, mappings );

		// Maybe if we have > 20 mappings we should use parallel streams

		return mappings
		    .entrySet()
		    .stream()
		    // Filter out mappings that don't match the start of the mapping path
		    // Also, filter out external mappings if externalOnly is true
		    .filter( entry -> ( !externalOnly || ( ( Mapping ) entry.getValue() ).external() )
		        && Strings.CI.startsWith( slashName, entry.getKey().getName() ) )
		    // Map it to a Stream<Path> object representing the paths to the classes
		    .flatMap( entry -> {
			    // Generate one candidate path per valid extension, in extension precedence order
			    List<ResolvedFilePath> paths	= new ArrayList<>();
			    String				basePath	= Strings.CI.replaceOnce( slashName, entry.getKey().getName(), entry.getValue() + "/" );
			    List<Path>			candidates	= new ArrayList<>();
			    for ( String extension : getValidExtensions() ) {
				    candidates.add( Path.of( basePath + "." + extension ).normalize() );
			    }

			    // Verify that a file exists for one of them
			    Path absolutePath = findFirstExistingPath( candidates );
			    if ( absolutePath != null ) {
				    String mappingName		= entry.getKey().getName();
				    // Normalize the mapping directory the same way FileSystemUtil.contractPath() does. The boxpiler keys its
				    // class pools by this path, so a class reached by its full name here and by its short name (relative
				    // lookup, which goes through contractPath()) must land in the same pool, or it is compiled and loaded
				    // twice and ends up with two static scopes. Ex: a module under "./modules" gives "/x/./modules/foo".
				    String mappingDirectory	= Paths.get( entry.getValue().toString() ).normalize().toString().replace( "\\", "/" );
				    String relativePath;

				    // Java not smart enough to ignore a path part of just / and it will wind up with \\ in windows
				    if ( mappingName.equals( "/" ) || mappingName.equals( "\\" ) ) {
					    relativePath = Paths.get( mappingDirectory ).relativize( absolutePath ).toString();
				    } else {
					    relativePath = Paths
					        .get( mappingName, Paths.get( mappingDirectory ).relativize( absolutePath ).toString() )
					        .toString();
				    }

				    paths.add(
				        ResolvedFilePath.of(
				            mappingName,
				            mappingDirectory,
				            relativePath,
				            absolutePath
				        )
				    );
			    }

			    return paths.stream();
		    } )
		    // Map it to a ClassLocation object
		    .map( possibleMatch -> {
			    // System.out.println( "found package: " + possibleMatch.getPackage().toString() );
			    return new ClassLocation(
			        possibleMatch.getBoxFQN().getClassName(),
			        possibleMatch.absolutePath().toAbsolutePath().toString(),
			        possibleMatch.getBoxFQN().getPackageString(),
			        ClassLocator.TYPE_BX,
			        null,
			        "",
			        true,
			        context.getApplicationName(),
			        possibleMatch
			    );
		    } )
		    // Find the first one or return empty
		    .findFirst();
	}

	/**
	 * Find a class by relative location resolution
	 *
	 * @param context   The current context of execution
	 * @param slashName The name of the class to find using slahes instead of dots
	 * @param name      The original dot notation name of the class to find
	 * @param imports   The list of imports to use
	 * @param loadClass When false, the class location is returned with informatino about where the class was found, but the class is not loaded and will be null.
	 *
	 * @return An Optional of {@link ClassLocation} if found, {@link Optional#empty()} otherwise
	 */
	@SuppressWarnings( "null" )
	private Optional<ClassLocation> findByRelativeLocation(
	    IBoxContext context,
	    String slashName,
	    String name,
	    List<ImportDefinition> imports,
	    boolean loadClass ) {
		// Check if the class exists in the directory of the currently-executing template
		ResolvedFilePath	resolvedFilePath	= context.findClosestTemplate();
		Path				parentPath			= null;
		if ( resolvedFilePath != null ) {
			Path template = resolvedFilePath.absolutePath();

			if ( template != null && !template.toString().equalsIgnoreCase( "unknown" ) ) {
				// Get the parent directory of the template, verify it exists, else we are done
				parentPath = template.getParent();
				if ( parentPath != null ) {
					// See if path exists in this parent directory with a valid extension
					Path targetPath = findExistingPathWithValidExtension( parentPath, slashName );
					if ( targetPath != null ) {
						ResolvedFilePath newResolvedFilePath = FileSystemUtil.contractPath(
						    context,
						    targetPath.toString(),
						    resolvedFilePath.mappingName()
						);
						return Optional.of( new ClassLocation(
						    newResolvedFilePath.getBoxFQN().getClassName(),
						    targetPath.toAbsolutePath().toString(),
						    newResolvedFilePath.getBoxFQN().getPackageString(),
						    ClassLocator.TYPE_BX,
						    null,
						    "",
						    true,
						    context.getApplicationName(),
						    newResolvedFilePath
						) );
					}
				}
			}
		}

		// We're not done yet! Now we check if the class exists relative to the base template path
		RequestBoxContext requestContext = context.getRequestContext();
		// If we have a request context...
		if ( requestContext != null ) {
			ResolvedFilePath baseTemplatePath = requestContext.getApplicationListener().getBaseTemplatePath();
			// and it has a base template path...
			if ( baseTemplatePath != null && baseTemplatePath.absolutePath() != null ) {
				Path thisParentPath = baseTemplatePath.absolutePath().getParent();
				// which is different from where we've already looked....
				if ( parentPath == null || !thisParentPath.equals( parentPath ) ) {
					// Then searchy serachy...
					Path targetPath = findExistingPathWithValidExtension( thisParentPath, slashName );
					if ( targetPath != null ) {
						ResolvedFilePath newResolvedFilePath = FileSystemUtil.contractPath(
						    context,
						    targetPath.toString(),
						    baseTemplatePath.mappingName()
						);
						return Optional.of( new ClassLocation(
						    newResolvedFilePath.getBoxFQN().getClassName(),
						    targetPath.toAbsolutePath().toString(),
						    newResolvedFilePath.getBoxFQN().getPackageString(),
						    ClassLocator.TYPE_BX,
						    null,
						    "",
						    true,
						    context.getApplicationName(),
						    newResolvedFilePath
						) );
					}
				}

			}
		}
		return Optional.empty();
	}

	/**
	 * Find a class in lookup directories. This includes custom component paths and class paths
	 *
	 * @param context   The current context of execution
	 * @param slashName The name of the class to find using slahes instead of dots
	 * @param name      The original dot notation name of the class to find
	 * @param imports   The list of imports to use
	 * @param loadClass When false, the class location is returned with informatino about where the class was found, but the class is not loaded and will be null.
	 *
	 * @return An Optional of {@link ClassLocation} if found, {@link Optional#empty()} otherwise
	 */
	@SuppressWarnings( "null" )
	private Optional<ClassLocation> findByLookupDirectory(
	    IBoxContext context,
	    String slashName,
	    String name,
	    List<ImportDefinition> imports,
	    boolean loadClass ) {

		return Stream.concat(
		    context.getConfig().getAsArray( Key.customComponentsDirectory ).stream(),
		    context.getConfig().getAsArray( Key.classPaths ).stream()
		).map( String::valueOf )
		    .map( Path::of )
		    .map( cp -> findExistingPathWithValidExtension( cp, slashName ) )
		    .filter( Objects::nonNull )
		    // Short circuit to the first found path
		    .findFirst()
		    .map( foundPath -> {
			    ResolvedFilePath resolved = ResolvedFilePath.of( "", "", slashName, foundPath );
			    return new ClassLocation(
			        resolved.getBoxFQN().getClassName(),
			        foundPath.toAbsolutePath().toString(),
			        resolved.getBoxFQN().getPackageString(),
			        ClassLocator.TYPE_BX,
			        null,
			        "",
			        true,
			        context.getApplicationName(),
			        resolved
			    );
		    } );
	}

	/**
	 * Find an existing path with a valid extension
	 *
	 * @param parentPath The parent path to search in
	 * @param slashName  The name of the class to find using slahes instead of dots
	 *
	 * @return The path if found, null otherwise
	 */
	private Path findExistingPathWithValidExtension( Path parentPath, String slashName ) {
		String		baseName	= slashName.substring( 1 );
		Set<String>	extensions	= getValidExtensions(); // avoid calling repeatedly
		List<Path>	candidates	= new ArrayList<>( extensions.size() );

		for ( String extension : extensions ) {
			candidates.add( parentPath.resolve( baseName + "." + extension ).normalize() );
		}
		return findFirstExistingPath( candidates );
	}

	/**
	 * Returns the first candidate that exists, matching case insensitively, in candidate order.
	 * <p>
	 * The result is the same as calling {@link FileSystemUtil#pathExistsCaseInsensitive(Path)} on each candidate in
	 * order and returning the first non-null result, but it is cheaper: every candidate is first checked with an
	 * exact {@link Files#exists(Path, java.nio.file.LinkOption...)}, and the case-insensitive lookup only runs for the
	 * candidates that come before the first exact hit (or for all of them when there is no exact hit). When the first
	 * candidate exists as spelled, no case-insensitive lookup runs at all; otherwise that lookup reuses the cached
	 * directory listings of {@link FileSystemUtil#findCaseInsensitiveMatch(Path)}.
	 *
	 * @param candidates The candidate paths, in precedence order (usually one per valid class extension)
	 *
	 * @return The first existing path, possibly differing in case from its candidate, or null if none exists
	 */
	public static Path findFirstExistingPath( List<Path> candidates ) {
		int exactIndex = -1;
		for ( int i = 0; i < candidates.size(); i++ ) {
			if ( Files.exists( candidates.get( i ) ) ) {
				exactIndex = i;
				break;
			}
		}

		// A candidate earlier than the exact hit could still exist with a different case, and it takes precedence
		int limit = exactIndex < 0 ? candidates.size() : exactIndex;
		for ( int i = 0; i < limit; i++ ) {
			Path match = FileSystemUtil.findCaseInsensitiveMatch( candidates.get( i ) );
			if ( match != null ) {
				return match;
			}
		}
		return exactIndex < 0 ? null : candidates.get( exactIndex );
	}

	/**
	 * This method will take the fully qualified class name and convert all
	 * periods (.) to (/) slashes. It will also prepend a slash (/) if it is not,
	 * already present.
	 *
	 * This is useful for converting a fully qualified class name to a path that
	 * can be used to look up a class in the file system.
	 *
	 * @param fullyQualifiedName The fully qualified class name to convert
	 *
	 * @return The fully qualified class name with periods converted to slashes
	 */
	private String getFullyQualifiedSlashName( String fullyQualifiedName ) {
		// Convert package dot name to a lookup path
		String slashName = fullyQualifiedName.replace( "../", "DOT_DOT_SLASH" )
		    .replace( ".", "/" )
		    .replace( "DOT_DOT_SLASH", "../" );

		// prepend / if not already present
		if ( !slashName.startsWith( "/" ) ) {
			slashName = "/" + slashName;
		}

		return slashName;
	}

	/**
	 * Checks if the import has the given class name as a multi-import
	 *
	 * @param context    The current context of execution
	 * @param thisImport The import to check
	 * @param className  The class name to check
	 *
	 * @return True if the import has the class name, false otherwise
	 */
	@Override
	public boolean importHasMulti( IBoxContext context, ImportDefinition thisImport, String className ) {
		String packageSlashName = getFullyQualifiedSlashName( thisImport.getPackageName() );

		// This verifies that the package exists, else we need to expand it
		if ( !FileSystemUtil.exists( packageSlashName ) ) {
			packageSlashName = FileSystemUtil.expandPath( context, packageSlashName ).absolutePath().toString();
		}

		// Get the stream of class files in the package
		// If it finds a class that matches the class name, then it returns true, else false
		return FileSystemUtil.listDirectory(
		    packageSlashName,
		    false,
		    null,
		    "name",
		    "file"
		)
		    .anyMatch( path -> path.getFileName().toString().startsWith( className + "." ) );

	}

}
