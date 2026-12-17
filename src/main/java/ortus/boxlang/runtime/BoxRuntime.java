/**
 * [BoxLang]
 *
 * Copyright [2023] [Ortus Solutions, Corp]
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http: //www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ortus.boxlang.runtime;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.Strings;
import org.slf4j.Logger;

import ortus.boxlang.compiler.ClassInfo;
import ortus.boxlang.compiler.IBoxpiler;
import ortus.boxlang.compiler.ast.BoxExpression;
import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.parser.Parser;
import ortus.boxlang.compiler.parser.ParsingResult;
import ortus.boxlang.debug.DebuggerExternalConnectionUtil;
import ortus.boxlang.runtime.application.BaseApplicationListener;
import ortus.boxlang.runtime.config.CLIOptions;
import ortus.boxlang.runtime.config.ConfigLoader;
import ortus.boxlang.runtime.config.Configuration;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.RequestBoxContext;
import ortus.boxlang.runtime.context.RuntimeBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.dynamic.casters.CastAttempt;
import ortus.boxlang.runtime.dynamic.casters.StringCaster;
import ortus.boxlang.runtime.events.BoxEvent;
import ortus.boxlang.runtime.interop.DynamicObject;
import ortus.boxlang.runtime.loader.ClassLocator;
import ortus.boxlang.runtime.loader.DynamicClassLoader;
import ortus.boxlang.runtime.loader.DynamicClassLoaderFactory;
import ortus.boxlang.runtime.loader.IClassLoaderFactory;
import ortus.boxlang.runtime.logging.LoggingService;
import ortus.boxlang.runtime.runnables.BoxScript;
import ortus.boxlang.runtime.runnables.BoxTemplate;
import ortus.boxlang.runtime.runnables.IBoxRunnable;
import ortus.boxlang.runtime.runnables.IClassRunnable;
import ortus.boxlang.runtime.runnables.RunnableLoader;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.ApplicationService;
import ortus.boxlang.runtime.services.AsyncService;
import ortus.boxlang.runtime.services.CacheService;
import ortus.boxlang.runtime.services.ClusterService;
import ortus.boxlang.runtime.services.CodeProfilerService;
import ortus.boxlang.runtime.services.ComponentService;
import ortus.boxlang.runtime.services.DatasourceService;
import ortus.boxlang.runtime.services.FunctionService;
import ortus.boxlang.runtime.services.HttpService;
import ortus.boxlang.runtime.services.IService;
import ortus.boxlang.runtime.services.InterceptorService;
import ortus.boxlang.runtime.services.ModuleService;
import ortus.boxlang.runtime.services.SchedulerService;
import ortus.boxlang.runtime.services.WatcherService;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.exceptions.AbortException;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.types.exceptions.ExceptionUtil;
import ortus.boxlang.runtime.types.exceptions.MissingIncludeException;
import ortus.boxlang.runtime.types.util.MathUtil;
import ortus.boxlang.runtime.util.EncryptionUtil;
import ortus.boxlang.runtime.util.FileSystemUtil;
import ortus.boxlang.runtime.util.ResolvedFilePath;
import ortus.boxlang.runtime.util.Timer;

/**
 * Represents the top level runtime container for box lang. Config, global
 * scopes, mappings, threadpools, etc all go here.
 * All threads, requests, invocations, etc share this.
 */
public class BoxRuntime implements java.io.Closeable {

	/**
	 * --------------------------------------------------------------------------
	 * Private Constants
	 * --------------------------------------------------------------------------
	 */

	/***
	 * The default runtime home directory
	 */
	private static final Path					DEFAULT_RUNTIME_HOME	= Paths.get( System.getProperty( "user.home" ), ".boxlang" );

	/**
	 * --------------------------------------------------------------------------
	 * Private Properties
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Singleton instance
	 */
	private static BoxRuntime					instance;

	/**
	 * Logger for the runtime
	 */
	private Logger								logger;

	/**
	 * The timestamp when the runtime was started
	 */
	private Instant								startTime				= null;

	/**
	 * Debug mode; defaults to false
	 */
	private Boolean								debugMode				= false;

	/**
	 * The runtime context
	 */
	private IBoxContext							runtimeContext;

	/**
	 * The BoxLang configuration class
	 */
	private Configuration						configuration;

	/**
	 * The path to the configuration file to load as overrides
	 */
	private String								configPath;

	/**
	 * The runtime home directory.
	 * This is where the runtime can store logs, modules, configurations, etc.
	 * By default this is the user's home directory + {@code .boxlang}
	 */
	private Path								runtimeHome;

	/**
	 * Runtime global services.
	 * This can be used to store ANY service and make it available to the entire
	 * runtime as a singleton.
	 */
	private ConcurrentHashMap<Key, IService>	globalServices			= new ConcurrentHashMap<>();

	/**
	 * Version information about the runtime: Lazy Loaded
	 */
	private IStruct								versionInfo;

	/**
	 * A set of the allowed file extensions the runtime can execute
	 */
	private Set<String>							runtimeFileExtensions	= new HashSet<>( Arrays.asList( ".bx", ".bxm", ".bxs" ) );

	/**
	 * The runtime class loader. Typed as {@link ClassLoader} so deployment targets can supply
	 * a non-{@code URLClassLoader} implementation via {@link #setClassLoaderFactory}.
	 */
	private ClassLoader							runtimeLoader;

	/**
	 * The factory used to build the runtime + module class loaders. Defaults to the standard
	 * JVM {@link DynamicClassLoaderFactory}. Must be set BEFORE the runtime is booted
	 * ({@code getInstance(...)}); alternative targets (e.g. Android) swap it to avoid the
	 * JVM-only {@code URLClassLoader}.
	 */
	private static volatile IClassLoaderFactory	classLoaderFactory		= new DynamicClassLoaderFactory();

	/**
	 * The CLI Options that where used to start the runtime, if any.
	 * This can be null if not in a CLI environment
	 */
	private CLIOptions							cliOptions;

	/**
	 * --------------------------------------------------------------------------
	 * Services
	 * --------------------------------------------------------------------------
	 */

	/**
	 * The interceptor service in charge of core runtime events
	 */
	private InterceptorService					interceptorService;

	/**
	 * The function service in charge of all BIFS
	 */
	private FunctionService						functionService;

	/**
	 * The function service in charge of all BIFS
	 */
	private ComponentService					componentService;

	/**
	 * The application service in charge of all applications
	 */
	private ApplicationService					applicationService;

	/**
	 * The async service in charge of all async operations and executors
	 */
	private AsyncService						asyncService;

	/**
	 * The Cache service in charge of all cache managers and providers
	 */
	private CacheService						cacheService;

	/**
	 * The Module service in charge of all modules
	 */
	private ModuleService						moduleService;

	/**
	 * The Scheduler service in charge of all schedulers
	 */
	private SchedulerService					schedulerService;

	/**
	 * The Cluster service in charge of cluster membership and this node's record
	 */
	private ClusterService						clusterService;

	/**
	 * The Watcher service in charge of all filesystem watchers
	 */
	private WatcherService						watcherService;

	/**
	 * The datasource manager which stores a registry of configured datasources.
	 */
	private DatasourceService					dataSourceService;

	/**
	 * The global class locator service
	 */
	private ClassLocator						classLocator;

	/**
	 * Singleton Logging Service that manages all logging events, appenders and more
	 * Please note that it does not adhere to the IService to avoid chicken-and-egg issues
	 */
	private LoggingService						loggingService;

	/**
	 * The HTTP Service that manages all HTTP clients and operations
	 */
	private HttpService							httpService;

	/**
	 * The Code Profiler service in charge of collecting per-source-range execution
	 * data (coverage + timing) from instrumented bytecode
	 */
	private CodeProfilerService					codeProfilerService;

	/**
	 * Startup Exception. Used to track a startup failure so this instance knows it failed to start.
	 * This will prevent threads who are waiting for the instance to finish starting to not wait forever.
	 */
	Throwable									startupException		= null;

	/**
	 * --------------------------------------------------------------------------
	 * Public Fields
	 * --------------------------------------------------------------------------
	 */

	/**
	 * The timer utility class
	 */
	public static final Timer					timerUtil				= new Timer();

	/**
	 * --------------------------------------------------------------------------
	 * Constructor
	 * --------------------------------------------------------------------------
	 */

	protected BoxRuntime() {
		// Used for testing ONLY
	}

	/**
	 * Static constructor for the runtime
	 *
	 * @param debugMode   true if the runtime should be started in debug mode
	 * @param configPath  The path to the configuration file to load as overrides
	 * @param runtimeHome The path to the runtime home directory
	 * @param options     The CLI Options that were used to start the runtime or
	 *                    null if not started via CLI
	 */
	private BoxRuntime( Boolean debugMode, String configPath, String runtimeHome, CLIOptions options ) {
		Map<String, String> envVars = System.getenv();

		// Seed the CLI Options (This can be null)
		this.cliOptions = options;

		// Debug mode 1st check via ENV vars
		if ( debugMode == null ) {
			String debugModeEnv = envVars.get( "BOXLANG_DEBUG" );
			if ( debugModeEnv != null ) {
				debugMode = Boolean.parseBoolean( debugModeEnv );
			}
		}

		// Seed if passed, arguements override ENV vars
		if ( debugMode != null ) {
			this.debugMode = debugMode;
		}

		// Seed the runtime home
		if ( runtimeHome != null && runtimeHome.length() > 0 ) {
			this.runtimeHome = Paths.get( runtimeHome );
		} else {
			this.runtimeHome = DEFAULT_RUNTIME_HOME;
		}

		// Seed the override config path, it can be null
		this.configPath = configPath;
	}

	/**
	 * Hierarchical loading of the configuration
	 *
	 * @param debugMode  The debug mode to load in the configuration
	 * @param configPath The path to the configuration file to load as overrides,
	 *                   this can be null
	 */
	private void loadConfiguration( String configPath ) {
		ConfigLoader loader = ConfigLoader.getInstance();

		// Load our core configuration first - otherwise mapped paths in the configuration may not be loaded properly
		// And our compilation directories need to be expanded from the environment
		this.configuration = loader.loadCore();

		boolean	overridesApplied		= false;
		IStruct	overrideConfig			= new Struct();
		Array	overrideFiles			= new Array();

		// 2. Runtime Home Override? Check runtime home for a
		// ${boxlang-home}/config/boxlang.json
		String	runtimeHomeConfigPath	= Paths.get( getRuntimeHome().toString(), "config", "boxlang.json" ).toString();
		if ( Files.exists( Path.of( runtimeHomeConfigPath ) ) ) {
			overridesApplied = true;
			overrideFiles.add( runtimeHomeConfigPath );
			overrideConfig.addAll( loader.deserializeConfig( runtimeHomeConfigPath ) );
			this.loggingService.getRootLogger().debug( "+ Loaded configuration overrides from runtime home config file at [{}]", runtimeHomeConfigPath );

		}

		// 3. CLI or ENV Config Path Override, which comes via the arguments
		if ( configPath != null ) {
			overridesApplied = true;
			overrideFiles.add( configPath );
			overrideConfig.addAll( loader.deserializeConfig( configPath ) );
			this.loggingService.getRootLogger().debug( "+ Loaded configuration overrides from config path at [{}]", configPath );
		}

		if ( overridesApplied ) {
			this.interceptorService.announce(
			    BoxEvent.ON_CONFIGURATION_OVERRIDE_LOAD,
			    Struct.of( "config", this.configuration, "overrides", overrideConfig, "configOverrides", overrideFiles )
			);
		}

		this.configuration.process( loader.mergeEnvironmentOverrides( overrideConfig ) );

		// This is a temp workaround for the bx-plus module which needs the seed to be on disk
		this.configuration.security.ensureSeedFile();
		// Materialize the seed after all overrides are applied so legacy integrations can read the runtime-home seed file during startup.
		this.configuration.security.getSecretSeed();

		// Announce so any runtime additions - after all configuration settings have been applied
		this.interceptorService.announce(
		    BoxEvent.ON_CONFIGURATION_LOAD,
		    Struct.of( "config", this.configuration ) );

		// Finally verify if we overwrote the debugmode in one of the configs above
		if ( this.debugMode == null ) {
			this.debugMode = this.configuration.debugMode;
			this.loggingService.getRootLogger().debug( "+ DebugMode detected in config, overriding to {}", this.debugMode );
		} else {
			// Make sure our runtime debug mode propagates or the logging service reconfiguration will reset the log levels to the defaults
			this.configuration.debugMode = debugMode;
		}

		// Reconfigure the logging services
		this.loggingService.reconfigure();
	}

	/**
	 * Ensure the BoxLang Home is created and ready for use
	 */
	private void ensureHomeAssets() {
		// Ensure the runtime home directory exists
		FileSystemUtil.createDirectoryIfMissing( this.runtimeHome );

		// Add the following directories to the runtime home if they don't exist
		// Common directories to ensure
		List<String> directories = Arrays.asList( "bin", "classes", "config", "global", "logs", "lib", "modules" );
		directories.forEach( dir -> FileSystemUtil.createDirectoryIfMissing( this.runtimeHome.resolve( dir ) ) );

		// If we're starting a version of BoxLang with a different bytecode version, we need to clear the classes folder IF it exists.
		var propertiesPath = this.runtimeHome.resolve( "version.properties" );
		if ( Files.exists( propertiesPath ) ) {
			Properties properties = new Properties();
			try ( InputStream inputStream = new FileInputStream( propertiesPath.toFile() ) ) {
				properties.load( inputStream );
				String homeBytecodeVersion = properties.getProperty( "bytecodeVersion" );
				if ( homeBytecodeVersion == null || Integer.parseInt( homeBytecodeVersion ) != IBoxpiler.BYTECODE_VERSION ) {
					// Different bytecode version, clear classes folder
					var classesPath = Paths.get( getConfiguration().classGenerationDirectory ).toFile();
					if ( classesPath.exists() ) {
						FileUtils.cleanDirectory( classesPath );
						this.logger.info( "Cleared BoxLang runtime classes folder due to bytecode version change ({} -> {})", homeBytecodeVersion,
						    IBoxpiler.BYTECODE_VERSION );
					}
				}
			} catch ( Exception e ) {
				this.logger.error( "Error checking bytecode version in Boxlang home", e );
			}
		}

		// Global Directories to ensure
		List<String> globalDirectories = Arrays.asList( "classes", "components", "schedulers" );
		globalDirectories.forEach( dir -> FileSystemUtil.createDirectoryIfMissing( this.runtimeHome.resolve( "global" ).resolve( dir ) ) );

		// Copy config/boxlang.json if missing
		FileSystemUtil.copyResourceToPath(
		    "/config/boxlang.json",
		    this.runtimeHome.resolve( "config" ).resolve( "boxlang.json" ),
		    false
		);
		// Always copy version.properties from META-INF
		FileSystemUtil.copyResourceToPath(
		    "/META-INF/boxlang/version.properties",
		    propertiesPath,
		    true
		);
		// Copy Maven-related files
		FileSystemUtil.copyResourceToPath(
		    "/maven/maven.md",
		    this.runtimeHome.resolve( "maven.md" ),
		    true
		);
		FileSystemUtil.copyResourceToPath(
		    "/maven/pom.xml",
		    this.runtimeHome.resolve( "pom.xml" ),
		    false
		);
	}

	/**
	 * This is the startup of the runtime called internally by the constructor
	 * once the instance is set in order to avoid circular dependencies.
	 *
	 * Any logic that requires any services or operations to be seeded first, then
	 * go here.
	 *
	 * @param debugMode True if the runtime should be started in debug mode
	 */
	private void startup() {
		// Internal timer
		timerUtil.start( "runtime-startup" );

		// Startup the Logging Service: Unique as it's not an IService
		this.loggingService = LoggingService.getInstance( this ).configureBasic( this.debugMode );

		// Startup basic logging
		// Here is where LogBack looks via ServiceLoader for a `Configurator` class
		// Which in our case is our {@link LoggingConfigurator} class.
		// We can now log the startup
		this.loggingService.getRootLogger().info( "+ Starting up BoxLang Runtime" );

		// Create the Runtime Services
		this.interceptorService		= new InterceptorService( this );
		this.asyncService			= new AsyncService( this );
		this.cacheService			= new CacheService( this );
		this.functionService		= new FunctionService( this );
		this.componentService		= new ComponentService( this );
		this.applicationService		= new ApplicationService( this );
		this.moduleService			= new ModuleService( this );
		this.schedulerService		= new SchedulerService( this );
		this.clusterService			= new ClusterService( this );
		this.watcherService			= new WatcherService( this );
		this.dataSourceService		= new DatasourceService( this );
		this.httpService			= new HttpService( this );
		this.codeProfilerService	= new CodeProfilerService( this );

		// Initiate the Class Locator Service in charge of doing all the class
		// resolutions
		this.classLocator			= ClassLocator.getInstance( this );

		// Load the configurations and overrides
		loadConfiguration( this.configPath );
		// Anythying below might use configuration items

		// Assign the logger now that we have a configuration and directory paths to create new loggers
		this.logger = this.loggingService.getRuntimeLogger();

		// Ensure home assets
		ensureHomeAssets();

		// Build the runtime class loader via the configured factory (default = DynamicClassLoader).
		// Targets that cannot use URLClassLoader (e.g. Android) install a factory before boot.
		this.runtimeLoader = classLoaderFactory.createRuntimeClassLoader( this, this.getClass().getClassLoader() );

		// Announce it to the services
		this.interceptorService.onConfigurationLoad();
		this.asyncService.onConfigurationLoad();
		this.cacheService.onConfigurationLoad();
		this.functionService.onConfigurationLoad();
		this.componentService.onConfigurationLoad();
		this.applicationService.onConfigurationLoad();
		this.moduleService.onConfigurationLoad();
		this.schedulerService.onConfigurationLoad();
		this.clusterService.onConfigurationLoad();
		this.watcherService.onConfigurationLoad();
		this.dataSourceService.onConfigurationLoad();
		this.httpService.onConfigurationLoad();
		this.codeProfilerService.onConfigurationLoad();

		// Install the BoxLang trust store as the JVM default before any module loads, so a bundled
		// library that asks for the default context still has a chance to pick it up. This is a
		// no-op when security.ssl.setJVMDefaultSSLContext is false.
		this.httpService.getTrustStoreManager().applyJvmDefault();

		// Seed Mathematical Precision for the runtime
		MathUtil.setHighPrecisionMath( getConfiguration().useHighPrecisionMath );

		// Announce Startup to Services only
		this.asyncService.onStartup();
		this.interceptorService.onStartup();
		this.functionService.onStartup();
		this.componentService.onStartup();
		this.applicationService.onStartup();

		// Create our runtime context that will be the granddaddy of all contexts that
		// execute inside this runtime
		this.runtimeContext = new RuntimeBoxContext();
		// Now startup the modules so we can have a runtime context available to them
		this.moduleService.onStartup();
		// Now the datasource manager can be started, this allows for modules to
		// register datasources
		this.dataSourceService.onStartup();
		// Now the cache service can be started, this allows for modules to register
		// caches
		this.cacheService.onStartup();
		// Now the cluster service can be started, since it needs the coordination cache to exist
		this.clusterService.onStartup();
		// Now the HTTP service can be started, this allows for modules to register
		// HTTP clients or settings. It only needs the cache service, and it must run before
		// the schedulers: a persisted URL task (cfschedule) can fire right away and needs
		// the HTTP client cache.
		this.httpService.onStartup();
		// Now all schedulers can be started, this allows for modules to register
		// schedulers
		this.schedulerService.onStartup();
		// Now all watchers can be started
		this.watcherService.onStartup();
		// Now the Code Profiler Service can be started
		this.codeProfilerService.onStartup();

		// Global Services are now available, start them up
		this.globalServices.values()
		    .parallelStream()
		    .forEach( IService::onStartup );

		// Initialize the Runtime Context for operation.
		// This is done in order to avoid chicken-and-egg issues with modules
		this.runtimeContext.startup();

		// Runtime Started log it
		this.logger.debug(
		    "+ BoxLang Runtime Started at [{}] in [{}]ms",
		    Instant.now(),
		    timerUtil.stopAndGetMillis( "runtime-startup" ) );

		// Start the DebuggerExternalConnectionUtil when debugMode is enabled.
		// This starts the invoker and worker threads that the debugger uses
		// for expression evaluation and method invocations via JDI.
		if ( Boolean.TRUE.equals( this.debugMode ) ) {
			DebuggerExternalConnectionUtil.start();
			this.logger.debug( "+ DebuggerExternalConnectionUtil started for debug mode" );
		}

		// Announce it baby! Runtime is up
		this.interceptorService.announce(
		    BoxEvent.ON_RUNTIME_START );

		// One-shot, fire-and-forget cleanup of stale temp JAR files in the shared
		// temp directory. Deferred to a virtual thread so it never blocks startup, and
		// only runs now - after the runtime, its services, modules, and global services
		// have fully started - so it cannot race against any JARs they load.
		// Only runs when JAR temp file caching is enabled; when disabled there are no
		// temp JAR files to clean up.
		if ( DynamicClassLoader.isJarTempFileCachingEnabled() ) {
			Thread.ofVirtual()
			    .name( "dynamic-classloader-cleanup" )
			    .start( () -> DynamicClassLoader.cleanupStaleJarTempFiles() );
		}

		// Setting this to a non-null value is the flag that lets everyone know the instance is fully started
		this.startTime = Instant.now();
	}

	/**
	 * --------------------------------------------------------------------------
	 * getInstance() methods
	 * --------------------------------------------------------------------------
	 * The entry point into the runtime
	 */

	/**
	 * Get or startup a BoxLang Runtime instance.
	 * <p>
	 * A very simple variation for NON CLI applications using just the debug mode.
	 *
	 * @param debugMode True if the runtime should be started in debug mode
	 *
	 * @return A BoxRuntime instance
	 *
	 */
	public static BoxRuntime getInstance( Boolean debugMode ) {
		return getInstance( debugMode, null );
	}

	/**
	 * Get or startup a BoxLang Runtime instance.
	 * <p>
	 * Another variation for NON-cli applications using just the debug mode and a
	 * config override.
	 *
	 * @param debugMode  True if the runtime should be started in debug mode
	 * @param configPath The path to the configuration file to load as overrides
	 *
	 * @return A BoxRuntime instance
	 *
	 */
	public static BoxRuntime getInstance( Boolean debugMode, String configPath ) {
		return getInstance( debugMode, configPath, DEFAULT_RUNTIME_HOME.toString() );
	}

	/**
	 * Get or startup a BoxLang Runtime instance.
	 * <p>
	 * This is for NON-cli applications using just a runtime home directory and
	 * config path.
	 * The debug mode will be identified by ENV or configuration.
	 *
	 * @param configPath  The path to the configuration file to load as overrides
	 * @param runtimeHome The path to the runtime home directory where all the
	 *                    runtime assets are stored
	 *
	 * @return A BoxRuntime instance
	 *
	 */
	public static BoxRuntime getInstance( String configPath, String runtimeHome ) {
		return getInstance( null, configPath, runtimeHome );
	}

	/**
	 * Get or startup a BoxLang Runtime instance.
	 * <p>
	 * This method is used exclusively to start a CLI runtime instance.
	 *
	 * @param options The CLI Options that were used to start the runtime or null if
	 *                not started via CLI
	 *
	 * @return A BoxRuntime instance
	 */
	public static BoxRuntime getInstance( CLIOptions options ) {
		return getInstance( options.debug(), options.configFile(), options.runtimeHome(), options );
	}

	/**
	 * Get or startup a BoxLang Runtime instance.
	 * <p>
	 * This variation doesn't use the CLIOptions as most likely this method is used
	 * by NON-CLI applications.
	 *
	 * @param debugMode   True if the runtime should be started in debug mode
	 * @param configPath  The path to the configuration file to load as overrides
	 * @param runtimeHome The path to the runtime home directory where all the
	 *                    runtime assets are stored
	 *
	 * @return A BoxRuntime instance
	 */
	public static BoxRuntime getInstance( Boolean debugMode, String configPath, String runtimeHome ) {
		return getInstance( debugMode, configPath, runtimeHome, null );
	}

	/**
	 * Get or startup a BoxLang Runtime instance.
	 * <p>
	 * This method uses all the possible parameters to start the runtime.
	 *
	 * @param debugMode   True if the runtime should be started in debug mode
	 * @param configPath  The path to the configuration file to load as overrides
	 * @param runtimeHome The path to the runtime home directory where all the
	 *                    runtime assets are stored
	 * @param options     The CLI Options that were used to start the runtime or
	 *                    null if not started via CLI
	 *
	 * @return A BoxRuntime instance
	 */
	public static BoxRuntime getInstance( Boolean debugMode, String configPath, String runtimeHome, CLIOptions options ) {
		boolean startupNeeded = false;

		if ( instance == null ) {
			synchronized ( BoxRuntime.class ) {
				if ( instance == null ) {
					instance		= new BoxRuntime( debugMode, configPath, runtimeHome, options );
					startupNeeded	= true;
				}
			}
			// We split in order to avoid circular dependencies on the runtime. When we loaded parts of the runtime asynchronously,
			// those threads would get blocked by this main thread, so the startup was moved outside of the synchronized block.
			// Only let the thread who actually created the runtime start it up
			if ( startupNeeded ) {
				try {
					instance.startup();
				} catch ( Throwable t ) {
					// Allow bx-plus commands like activation and info to pass through so that an expired license or trial doesn't block registration or info
					if ( !ExceptionUtil.isValidLicenseAction( instance, t ) ) {
						// Capture the startup exception for any other threads waiting for the instance to be available
						instance.startupException = t;
						throw t;
					} else {
						instance.getLoggingService().getRootLogger()
						    .warn( "License module action detected during startup failure, allowing it to continue: " + t.getMessage() );
					}
				}
			}
		}

		return instance;
	}

	/**
	 * Get the singleton instance. This can be null if the runtime has not been
	 * started yet.
	 *
	 * @return BoxRuntime instance or null if not started
	 */
	public static BoxRuntime getInstance() {
		return getInstance( ( Boolean ) null );
	}

	/**
	 * Check if the runtime has been started
	 *
	 * @return true if the runtime has been started
	 */
	public static Boolean hasInstance() {
		return instance != null;
	}

	/**
	 * --------------------------------------------------------------------------
	 * Service Access Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Get the global class locator service
	 */
	public ClassLocator getClassLocator() {
		return this.classLocator;
	}

	/**
	 * Get the async service
	 *
	 * @return {@link AsyncService} or null if the runtime has not started
	 */
	public AsyncService getAsyncService() {
		return asyncService;
	}

	/**
	 * Get the cache service
	 *
	 * @return {@link CacheService} or null if the runtime has not started
	 */
	public CacheService getCacheService() {
		return cacheService;
	}

	/**
	 * Get the scheduler service
	 *
	 * @return {@link SchedulerService} or null if the runtime has not started
	 */
	public SchedulerService getSchedulerService() {
		return schedulerService;
	}

	/**
	 * Get the cluster service
	 *
	 * @return {@link ClusterService} or null if the runtime has not started
	 */
	public ClusterService getClusterService() {
		return clusterService;
	}

	/**
	 * Get the watcher service
	 *
	 * @return {@link WatcherService} or null if the runtime has not started
	 */
	public WatcherService getWatcherService() {
		return watcherService;
	}

	/**
	 * Get the function service
	 *
	 * @return {@link FunctionService} or null if the runtime has not started
	 */
	public FunctionService getFunctionService() {
		return functionService;
	}

	/**
	 * Get the component service
	 *
	 * @return {@link ComponentService} or null if the runtime has not started
	 */
	public ComponentService getComponentService() {
		return componentService;
	}

	/**
	 * Get the interceptor service
	 *
	 * @return {@link InterceptorService} or null if the runtime has not started
	 */
	public InterceptorService getInterceptorService() {
		return interceptorService;
	}

	/**
	 * Get the application service
	 *
	 * @return {@link ApplicationService} or null if the runtime has not started
	 */
	public ApplicationService getApplicationService() {
		return applicationService;
	}

	/**
	 * Get the module service
	 *
	 * @return {@link ModuleService} or null if the runtime has not started
	 */
	public ModuleService getModuleService() {
		return moduleService;
	}

	/**
	 * Get the datasource manager for this runtime.
	 *
	 * @return {@link DatasourceService} or null if the runtime has not started
	 */
	public DatasourceService getDataSourceService() {
		return dataSourceService;
	}

	/**
	 * Get the logging service
	 */
	public LoggingService getLoggingService() {
		return loggingService;
	}

	/**
	 * Get the HTTP service
	 *
	 * @return {@link HttpService} or null if the runtime has not started
	 */
	public HttpService getHttpService() {
		return httpService;
	}

	/**
	 * Get the code profiler service
	 *
	 * @return {@link CodeProfilerService} or null if the runtime has not started
	 */
	public CodeProfilerService getCodeProfilerService() {
		return codeProfilerService;
	}

	/**
	 * --------------------------------------------------------------------------
	 * Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Get runtime class loader
	 *
	 * @return The runtime {@link ClassLoader} or null if the runtime has not started
	 */
	public ClassLoader getRuntimeLoader() {
		return instance.runtimeLoader;
	}

	/**
	 * Get the factory used to build the runtime + module class loaders.
	 *
	 * @return the class loader factory
	 */
	public IClassLoaderFactory getClassLoaderFactory() {
		return classLoaderFactory;
	}

	/**
	 * Set the factory used to build the runtime + module class loaders. MUST be called BEFORE
	 * the runtime is booted ({@code getInstance(...)}) for the runtime loader to honor it; it
	 * has no effect on an already-built runtime loader. Alternative deployment targets (e.g.
	 * Android) install their own factory here at boot to avoid the JVM-only
	 * {@code URLClassLoader}.
	 *
	 * @param factory the factory to use
	 */
	public static void setClassLoaderFactory( IClassLoaderFactory factory ) {
		classLoaderFactory = java.util.Objects.requireNonNull( factory, "ClassLoaderFactory cannot be null" );
	}

	/**
	 * Get the runtime file extensions registered in the runtime
	 *
	 * @return A set of file extensions
	 */
	public Set<String> getRuntimeFileExtensions() {
		return instance.runtimeFileExtensions;
	}

	/**
	 * Register new file extensions with the runtime
	 *
	 * @param extensions A list of extensions to incorporate into the runtime
	 *
	 */
	public void registerFileExtensions( String... extensions ) {
		instance.runtimeFileExtensions.addAll( Arrays.asList( extensions ) );
	}

	/**
	 * Get the runtime context
	 *
	 * @return The runtime context
	 */
	public IBoxContext getRuntimeContext() {
		return this.runtimeContext;
	}

	/**
	 * Get the configuration
	 *
	 * @return {@link Configuration} or null if the runtime has not started
	 */
	public Configuration getConfiguration() {
		return configuration;
	}

	/**
	 * Get the start time of the runtime
	 *
	 * @return the runtime start time, or null if not started
	 */
	public Instant getStartTime() {
		return startTime;
	}

	/**
	 * Check if this instance is started. After obtaining a runtime instance, call this method if there
	 * are other competing threads which are also attemtping to get the instance. The instance you have may
	 * not be fully started yet as another thread may still be starting it. This method will wait until the
	 * instance starts, or throw a propagated exception if the startup failed.
	 *
	 * @return The started BoxRuntime instance
	 */
	public BoxRuntime waitForStart() {
		// We need to loop until starttime is not-null or we have a startup exception
		while ( startTime == null ) {
			// Check if we had a startup exception
			if ( startupException != null ) {
				ExceptionUtil.throwException( startupException );
			}
			// Sleep a bit
			try {
				Thread.sleep( 10 );
			} catch ( InterruptedException ie ) {
				Thread.currentThread().interrupt();
				throw new BoxRuntimeException( "Thread was interrupted while waiting for BoxLang Runtime to start", ie );
			}
		}
		return this;
	}

	/**
	 * Get the runtime home directory
	 *
	 * @return the runtime home directory, or null if not started
	 */
	public Path getRuntimeHome() {
		return instance.runtimeHome;
	}

	/**
	 * Verifies if the runtime is in debug mode
	 *
	 * @return true if the runtime is in debug mode, false if not started
	 */
	public Boolean inDebugMode() {
		BoxRuntime currentRuntime = instance;
		// This can get called from error handling before/after the runtime starts or shuts down.
		return currentRuntime == null ? false : currentRuntime.debugMode;
	}

	/**
	 * Get the CLI Options that were used to start the runtime. This can be null if
	 * not started via CLI
	 *
	 * @return The CLI Options or null if not started via CLI
	 */
	public CLIOptions getCliOptions() {
		return instance.cliOptions;
	}

	/**
	 * Check if the runtime is in CLI mode or not
	 *
	 * @return true if in CLI mode, false otherwise
	 */
	public boolean inCLIMode() {
		return instance.cliOptions != null;
	}

	/**
	 * Check if the runtime is in jar mode or not
	 *
	 * @return true if in jar mode, false otherwise
	 */
	public boolean inJarMode() {
		return BoxRuntime.class.getResource( "BoxRuntime.class" ).getProtocol().equals( "jar" );
	}

	/**
	 * Check if the runtime has web support loaded (boxlang-web-support on classpath)
	 *
	 * @return true if web support is available, false otherwise
	 */
	public boolean inWebMode() {
		try {
			Class.forName( "ortus.boxlang.web.WebRequestExecutor", false, instance.runtimeLoader );
			return true;
		} catch ( ClassNotFoundException e ) {
			return false;
		}
	}

	/**
	 * Announce an event with the provided {@link IStruct} of data short-hand for
	 * {@link #getInterceptorService()}.announce()
	 *
	 * @param state The Key state to announce
	 * @param data  The data to announce
	 */
	public void announce( Key state, IStruct data ) {
		getInterceptorService().announce( state, data );
	}

	/**
	 * Announce an event with the provided {@link IStruct} of data short-hand for
	 * {@link #getInterceptorService()}.announce()
	 *
	 * @param state The state to announce
	 * @param data  The data to announce
	 */
	public void announce( String state, IStruct data ) {
		getInterceptorService().announce( state, data );
	}

	/**
	 * Announce an event with the provided {@link IStruct} of data short-hand for
	 * {@link #getInterceptorService()}.announce()
	 *
	 * @param state The Key state to announce
	 * @param data  The data to announce
	 */
	public void announce( BoxEvent state, IStruct data ) {
		getInterceptorService().announce( state, data );
	}

	/**
	 * Announce an event with the provided {@link IStruct} supplier of data short-hand for
	 * {@link #getInterceptorService()}.announce()
	 *
	 * @param state        The Key state to announce
	 * @param dataProvider A Supplier that provides the data to announce
	 */
	public void announce( BoxEvent state, Supplier<IStruct> dataProvider ) {
		getInterceptorService().announce( state, dataProvider );
	}

	/**
	 * Announce an event with the provided {@link IStruct} supplier of data short-hand for
	 * {@link #getInterceptorService()}.announce()
	 *
	 * @param state        The Key state to announce
	 * @param dataProvider A Supplier that provides the data to announce
	 */
	public void announce( Key state, Supplier<IStruct> dataProvider ) {
		getInterceptorService().announce( state, dataProvider );
	}

	/**
	 * Shut down the runtime gracefully
	 */
	public synchronized void shutdown() {
		shutdown( false );
	}

	/**
	 * Closeable interface method
	 */
	public void close() {
		shutdown();
	}

	/**
	 * Run shutdown work concurrently and wait for all of it.
	 * <p>
	 * Used so independent services stop at the same time instead of one after another. A dedicated
	 * daemon pool is used rather than {@code parallelStream()}, because shutdown blocks and the common
	 * pool must not be a dependency of the work being shut down.
	 *
	 * @param tasks The shutdown tasks to run
	 */
	private void runShutdownTasksInParallel( List<Runnable> tasks ) {
		if ( tasks.isEmpty() ) {
			return;
		}

		try ( var pool = java.util.concurrent.Executors.newFixedThreadPool( tasks.size(), runnable -> {
			Thread thread = new Thread( runnable, "boxlang-shutdown" );
			thread.setDaemon( true );
			return thread;
		} ) ) {
			List<java.util.concurrent.Future<?>> futures = new ArrayList<>( tasks.size() );
			for ( Runnable task : tasks ) {
				futures.add( pool.submit( () -> {
					try {
						task.run();
					} catch ( Throwable e ) {
						instance.logger.error( "Error during parallel shutdown: {}", e.getMessage(), e );
					}
				} ) );
			}
			for ( java.util.concurrent.Future<?> future : futures ) {
				try {
					future.get();
				} catch ( InterruptedException e ) {
					Thread.currentThread().interrupt();
					return;
				} catch ( Throwable ignored ) {
					// already logged
				}
			}
		}
	}

	/**
	 * Shut down the runtime with the option to force it
	 *
	 * @force If true, forces the shutdown of the runtime, nothing will be
	 *        gracefully shutdown
	 */
	public synchronized void shutdown( Boolean force ) {
		if ( instance == null ) {
			return;
		}
		instance.logger.debug( "Shutting down BoxLang Runtime..." );

		// Announce it globally!
		instance.interceptorService.announce(
		    BoxEvent.ON_RUNTIME_SHUTDOWN,
		    Struct.of( "runtime", this, "force", force ) );

		// Shutdown the global services first
		this.globalServices.values()
		    .parallelStream()
		    .forEach( service -> service.onShutdown( force ) );

		// Shutdown the services
		instance.applicationService.onShutdown( force );
		instance.moduleService.onShutdown( force );

		// Phase 1: stop every producer of new work, concurrently. These only signal - nothing is drained
		// here - so the whole stop takes as long as the slowest signaler, not the sum.
		instance.runShutdownTasksInParallel( List.of(
		    () -> instance.watcherService.onShutdown( force ),
		    // Signalling the schedulers closes their gate and cancels their futures. Their pools are
		    // drained together with every other pool in phase 2, instead of one wait after another.
		    () -> instance.schedulerService.shutdownSignal( Boolean.TRUE.equals( force ) )
		) );

		// The cluster service must stop its threads before the cache it writes to goes away, but both
		// must outlive the pool drain: a clustered run that finishes during the drain still needs to
		// record its outcome. So the drain comes first, then the cluster service, then the cache.
		// Parser DFA cache eviction must shut down BEFORE asyncService so no
		// unmanaged virtual threads block shutdown
		Parser.shutdown();

		// Phase 2: drain every executor pool concurrently. Each pool has its own graceful timeout, and
		// they all run at the same time, so the wall clock is the slowest pool rather than their sum.
		instance.asyncService.onShutdown( force );

		// Schedulers finish their own bookkeeping (records cleared, started=false) after the drain
		instance.schedulerService.completeShutdown( Boolean.TRUE.equals( force ) );

		// Now that nothing is running, the cluster record and the cache can go
		instance.clusterService.onShutdown( force );
		instance.cacheService.onShutdown( force );

		instance.functionService.onShutdown( force );
		instance.componentService.onShutdown( force );
		instance.interceptorService.onShutdown( force );
		instance.dataSourceService.onShutdown( force );
		instance.codeProfilerService.onShutdown( force );

		// Shutdown logging
		instance.logger.debug( "+ BoxLang Runtime has been shutdown" );
		instance.loggingService.shutdown();

		// Shutdown the runtime
		instance = null;
	}

	/**
	 * --------------------------------------------------------------------------
	 * Global Service Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Get a global service from the runtime
	 *
	 * @param name The name of the service to get
	 *
	 * @return The service or null if not found
	 */
	public IService getGlobalService( Key name ) {
		return this.globalServices.get( name );
	}

	/**
	 * Alias to use strings
	 */
	public IService getGlobalService( String name ) {
		return getGlobalService( Key.of( name ) );
	}

	/**
	 * Has a global service been set
	 *
	 * @param name The name of the service to check
	 *
	 * @return true if the service exists
	 */
	public boolean hasGlobalService( Key name ) {
		return this.globalServices.containsKey( name );
	}

	/**
	 * Alias to use strings
	 */
	public boolean hasGlobalService( String name ) {
		return hasGlobalService( Key.of( name ) );
	}

	/**
	 * Put a global service into the runtime
	 * If a service for this key was already set, return the original value.
	 *
	 * @param name    The name of the service to set
	 * @param service The service to set
	 */
	public IService putGlobalService( Key name, IService service ) {
		return this.globalServices.put( name, service );
	}

	/***
	 * Alias to use strings
	 */
	public IService putGlobalService( String name, IService service ) {
		return putGlobalService( Key.of( name ), service );
	}

	/**
	 * Remove a global service from the runtime
	 *
	 * @param name The name of the service to remove
	 *
	 * @return The service that was removed, or null if it was not found
	 */
	public IService removeGlobalService( Key name ) {
		return this.globalServices.remove( name );
	}

	/**
	 * Alias to use strings
	 */
	public IService removeGlobalService( String name ) {
		return removeGlobalService( Key.of( name ) );
	}

	/**
	 * Get the keys of all loaded global services
	 */
	public Key[] getGlobalServiceKeys() {
		return this.globalServices.keySet().toArray( new Key[ 0 ] );
	}

	/**
	 * --------------------------------------------------------------------------
	 * Utility Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Get a Struct of version information from the version.properties
	 */
	public IStruct getVersionInfo() {
		// Lazy Load the version info
		if ( this.versionInfo == null ) {
			Properties properties = new Properties();
			try ( InputStream inputStream = BoxRunner.class
			    .getResourceAsStream( "/META-INF/boxlang/version.properties" ) ) {
				properties.load( inputStream );
			} catch ( IOException e ) {
				e.printStackTrace();
			}
			this.versionInfo = Struct.fromMap( properties );
			// Generate a hash of the version info as the unique boxlang runtime id
			this.versionInfo.put( "boxlangId", EncryptionUtil.hash( this.versionInfo ) );
		}
		return this.versionInfo;
	}

	/**
	 * --------------------------------------------------------------------------
	 * Template Execution
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Execute a single template in its own context
	 *
	 * @param templatePath The absolute path to the template to execute
	 */
	public void executeTemplate( String templatePath ) {
		executeTemplate( templatePath, this.runtimeContext, null );
	}

	/**
	 * Execute a single template in its own context
	 *
	 * @param templatePath The absolute path to the template to execute
	 * @param args         The arguments to pass to the template
	 */
	public void executeTemplate( String templatePath, String[] args ) {
		executeTemplate( templatePath, this.runtimeContext, args );
	}

	/**
	 * Execute a single template in an existing context.
	 * This can be a template or a class accoding to its extension
	 * <p>
	 * If it's a template the args will be stored in the request scope
	 * If it's a class the args will be passed to the main method
	 * <p>
	 *
	 * @param templatePath The absolute path to the template to execute
	 * @param context      The context to execute the template in
	 */
	public void executeTemplate( String templatePath, IBoxContext context ) {
		executeTemplate( templatePath, context, null );
	}

	/**
	 * Execute a single template in an existing context.
	 * This can be a template or a class accoding to its extension
	 * <p>
	 * If it's a template the args will be stored in the request scope
	 * If it's a class the args will be passed to the main method
	 * <p>
	 *
	 * @param templatePath The absolute or relative path to the template to execute
	 * @param context      The context to execute the template in
	 * @param args         The arguments to pass to the template
	 */
	public void executeTemplate( String templatePath, IBoxContext context, String[] args ) {
		// Signal to debugger that user code is about to start (only in debug mode)
		// This must be called BEFORE loading the class so the debugger can set up
		// ClassPrepareRequest with SUSPEND_EVENT_THREAD before the class loads
		if ( Boolean.TRUE.equals( instance.debugMode ) ) {
			DebuggerExternalConnectionUtil.signalUserCodeStart( templatePath );
		}

		// If the templatePath is a .cfs, .cfm then use the loadTemplateAbsolute, if
		// it's a .cfc, .bx then use the loadClass
		if ( Strings.CI.endsWithAny( templatePath, ".cfc", ".bx" ) ) {
			// Load the class
			Class<IBoxRunnable> targetClass = RunnableLoader.getInstance().loadClass(
			    ResolvedFilePath.of( Paths.get( templatePath ) ),
			    context );
			executeClass( targetClass, templatePath, context, args );
		} else {
			// Load the template
			BoxTemplate targetTemplate = RunnableLoader.getInstance().loadTemplateAbsolute(
			    context,
			    FileSystemUtil.expandPath( context, templatePath )
			);
			executeTemplate( targetTemplate, templatePath, context );
		}
	}

	/**
	 * Execute a single template in an existing context using a {@see URL} of the
	 * template to execution
	 *
	 * @param templateURL A URL location to execution
	 * @param context     The context to execute the template in
	 *
	 */
	public void executeTemplate( URL templateURL, IBoxContext context ) {
		String path;
		try {
			path = Path.of( templateURL.toURI() ).toAbsolutePath().toString();
		} catch ( URISyntaxException e ) {
			throw new MissingIncludeException( "Invalid template path to execute.", "", templateURL.toString(), e );
		}
		executeTemplate( path, context, null );
	}

	/**
	 * Execute a single template in its own context using a {@see URL} of the
	 * template to execution
	 *
	 * @param templateURL A URL location to execution
	 *
	 */
	public void executeTemplate( URL templateURL ) {
		executeTemplate( templateURL, this.runtimeContext );
	}

	/**
	 * Execute a single template in its own context using an already-loaded template
	 * runnable
	 *
	 * @param template A template to execute
	 *
	 */
	public void executeTemplate( BoxTemplate template ) {
		executeTemplate( template, this.runtimeContext );
	}

	/**
	 * Execute a target module main method
	 *
	 * @param module The module to execute
	 * @param args   The arguments to pass to the module
	 *
	 * @return The status code the module's {@code main()} method wants the CLI to exit
	 *         with; {@code 0} when it returns nothing coercible
	 *
	 * @throws BoxRuntimeException if the module does not exist
	 * @throws BoxRuntimeException If the module is not executable, meaning it
	 *                             doesn't have a main method
	 */
	public int executeModule( String module, String[] args ) {
		// Verify module exists or throw an exception
		Key moduleName = Key.of( module );
		if ( !getModuleService().hasModule( moduleName ) ) {
			throw new BoxRuntimeException(
			    "Can't execute module [" + module + "] as it does not exist. Runtime home is [" + getRuntimeHome() + "]. Loaded modules are: "
			        + getModuleService().getModuleNames() );
		}

		// Signal to debugger that user code is about to start (only in debug mode)
		// This must be called BEFORE loading the class so the debugger can set up
		// ClassPrepareRequest with SUSPEND_EVENT_THREAD before the class loads
		if ( instance.inDebugMode() ) {
			DebuggerExternalConnectionUtil.signalUserCodeStart( null );
		}

		// Execute it
		ScriptingRequestBoxContext scriptingContext = new ScriptingRequestBoxContext( getRuntimeContext() );
		try {
			RequestBoxContext.setCurrent( scriptingContext );
			return getModuleService()
			    .getModuleRecord( moduleName )
			    .execute( scriptingContext, args );
		} finally {
			RequestBoxContext.removeCurrent();
			scriptingContext.shutdown();
		}
	}

	/**
	 * Execute a single class by executing it's main method, else throw an exception
	 *
	 * @param targetClass  The class to execute
	 * @param templatePath The path to the template
	 * @param context      The context to execute the class in
	 * @param args         The array of arguments to pass to the main method
	 */
	public void executeClass( Class<IBoxRunnable> targetClass, String templatePath, IBoxContext context, String[] args ) {
		// Signal to debugger that user code is about to start (only in debug mode)
		// This must be called BEFORE loading the class so the debugger can set up
		// ClassPrepareRequest with SUSPEND_EVENT_THREAD before the class loads
		if ( instance.inDebugMode() ) {
			DebuggerExternalConnectionUtil.signalUserCodeStart( templatePath );
		}

		IBoxContext				scriptingContext	= ensureRequestTypeContext( context, Paths.get( templatePath ).toUri() );
		boolean					shutdownContext		= context != scriptingContext;
		BaseApplicationListener	listener			= scriptingContext.getRequestContext()
		    .getApplicationListener();
		Throwable				errorToHandle		= null;
		IClassRunnable			target				= ( IClassRunnable ) DynamicObject.of( targetClass )
		    .invokeConstructor( scriptingContext )
		    .getTargetInstance();

		// Does it have a main method?
		if ( target.getThisScope().containsKey( Key.main ) ) {
			ClassLoader oldClassLoader = Thread.currentThread().getContextClassLoader();
			// Fire!!!
			try {
				boolean result = listener.onRequestStart( scriptingContext, new Object[] { templatePath } );
				if ( result ) {
					// Note: signalUserCodeStart is called in executeTemplate(String, IBoxContext, String[])
					// before the class is loaded, so we don't need to call it here
					target.dereferenceAndInvoke( scriptingContext, Key.main, new Object[] { Array.fromArray( args ) },
					    false );
				}
			} catch ( AbortException e ) {
				try {
					listener.onAbort( scriptingContext, new Object[] { templatePath } );
				} catch ( Throwable ae ) {
					// Opps, an error while handling onAbort
					errorToHandle = ae;
				}
				scriptingContext.flushBuffer( false );
				if ( e.getCause() != null ) {
					// This will always be an instance of CustomException
					throw ( RuntimeException ) e.getCause();
				}
			} catch ( MissingIncludeException e ) {
				try {
					// Not sure this is reachable since this method is probably only reached if the
					// template existed. But just in case.
					if ( !listener.onMissingTemplate( scriptingContext, new Object[] { e.getMissingFileName() } ) ) {
						errorToHandle = e;
					}
				} catch ( Throwable t ) {
					// Opps, an error while handling the missing template error
					errorToHandle = t;
				}
			} catch ( Exception e ) {
				errorToHandle = e;
			} finally {
				try {
					listener.onRequestEnd( scriptingContext, new Object[] { templatePath } );
				} catch ( AbortException e ) {
					try {
						listener.onAbort( scriptingContext, new Object[] { templatePath } );
					} catch ( Throwable ae ) {
						// Opps, an error while handling onAbort
						errorToHandle = ae;
					}
				} catch ( Throwable e ) {
					// Opps, an error while handling onRequestEnd
					errorToHandle = e;
				}
				scriptingContext.flushBuffer( false );

				if ( errorToHandle != null ) {
					// Log it
					instance.getLoggingService().getExceptionLogger().error( errorToHandle.getMessage(), errorToHandle );

					try {
						if ( !listener.onError( scriptingContext, new Object[] { errorToHandle, "" } ) ) {
							throw errorToHandle;
						}
						// This is a failsafe in case the onError blows up.
					} catch ( Throwable t ) {
						errorToHandle.printStackTrace();
						ExceptionUtil.throwException( t );
					}
				}
				scriptingContext.flushBuffer( shutdownContext );
				RequestBoxContext.removeCurrent();
				Thread.currentThread().setContextClassLoader( oldClassLoader );
				if ( shutdownContext ) {
					scriptingContext.getRequestContext().shutdown();
				}
			}
		} else {
			scriptingContext.flushBuffer( shutdownContext );
			RequestBoxContext.removeCurrent();
			if ( shutdownContext ) {
				scriptingContext.getRequestContext().shutdown();
			}
			throw new BoxRuntimeException(
			    "Class [" + targetClass.getName() + "] does not have a main method to execute." );
		}

	}

	/**
	 * Execute a single template in an existing context using an already-loaded
	 * template runnable
	 *
	 * @param template A template to execute
	 * @param context  The context to execute the template in
	 */
	public void executeTemplate( BoxTemplate template, IBoxContext context ) {
		executeTemplate( template, template.getRunnablePath().absolutePath().toString(), context );
	}

	/**
	 * Execute a single template in an existing context using an already-loaded
	 * template runnable
	 *
	 * @param template A template to execute
	 * @param context  The context to execute the template in
	 */
	public void executeTemplate( BoxTemplate template, String templatePath, IBoxContext context ) {
		if ( instance.logger.isDebugEnabled() ) {
			instance.logger.debug( "Executing template [{}]", template.getRunnablePath() );
		}

		IBoxContext scriptingContext;
		scriptingContext = ensureRequestTypeContext( context, FileSystemUtil.createFileUri( templatePath ) );
		boolean					shutdownContext	= context != scriptingContext;
		BaseApplicationListener	listener		= scriptingContext
		    .getRequestContext()
		    .getApplicationListener();
		Throwable				errorToHandle	= null;
		ClassLoader				oldClassLoader	= Thread.currentThread().getContextClassLoader();
		try {
			boolean result = listener.onRequestStart( scriptingContext, new Object[] { templatePath } );
			if ( result ) {
				// Note: signalUserCodeStart is called in executeTemplate(String, IBoxContext, String[])
				// before the template is loaded, so we don't need to call it here
				template.invoke( scriptingContext );
			}
		} catch ( AbortException e ) {
			try {
				listener.onAbort( scriptingContext, new Object[] { templatePath } );
			} catch ( Throwable ae ) {
				// Opps, an error while handling onAbort
				errorToHandle = ae;
			}
			scriptingContext.flushBuffer( false );
			if ( e.getCause() != null ) {
				// This will always be an instance of CustomException
				throw ( RuntimeException ) e.getCause();
			}
		} catch ( MissingIncludeException e ) {
			try {
				// Not sure this is reachable since this method is probably only reached if the
				// template existed. But just in case.
				if ( !listener.onMissingTemplate( scriptingContext, new Object[] { e.getMissingFileName() } ) ) {
					errorToHandle = e;
				}
			} catch ( Throwable t ) {
				// Opps, an error while handling the missing template error
				errorToHandle = t;
			}
		} catch ( Throwable e ) {
			errorToHandle = e;
		} finally {

			try {
				listener.onRequestEnd( scriptingContext, new Object[] { templatePath } );
			} catch ( AbortException e ) {
				try {
					listener.onAbort( scriptingContext, new Object[] { templatePath } );
				} catch ( Throwable ae ) {
					// Opps, an error while handling onAbort
					errorToHandle = ae;
				}
			} catch ( Throwable e ) {
				// Opps, an error while handling onRequestEnd
				errorToHandle = e;
			}
			scriptingContext.flushBuffer( false );

			if ( errorToHandle != null ) {
				// Log it
				instance.getLoggingService().getExceptionLogger().error( errorToHandle.getMessage(), errorToHandle );

				try {
					if ( !listener.onError( scriptingContext, new Object[] { errorToHandle, "" } ) ) {
						throw errorToHandle;
					}
					// This is a failsafe in case the onError blows up.
				} catch ( Throwable t ) {
					errorToHandle.printStackTrace();
					ExceptionUtil.throwException( t );
				}
			}
			scriptingContext.flushBuffer( shutdownContext );
			RequestBoxContext.removeCurrent();
			Thread.currentThread().setContextClassLoader( oldClassLoader );
			if ( shutdownContext ) {
				scriptingContext.getRequestContext().shutdown();
			}
		}
	}

	/**
	 * --------------------------------------------------------------------------
	 * Statement + Source Executions
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Execute a single statement
	 *
	 * @param source A string of the statement to execute
	 *
	 */
	public Object executeStatement( String source ) {
		return executeStatement( source, this.runtimeContext );
	}

	/**
	 * Execute a single statement in a specific context
	 *
	 * @param source  A string of the statement to execute
	 * @param context The context to execute the source in
	 * @param type    The type of source to execute
	 *
	 */
	public Object executeStatement( String source, IBoxContext context, BoxSourceType type ) {
		BoxScript scriptRunnable = RunnableLoader.getInstance().loadStatement( context, source, type );
		return executeStatement( scriptRunnable, context );
	}

	/**
	 * Execute a single statement in a specific context
	 *
	 * @param source  A string of the statement to execute
	 * @param context The context to execute the source in
	 *
	 */
	public Object executeStatement( String source, IBoxContext context ) {
		return executeStatement( source, context, BoxSourceType.BOXSCRIPT );
	}

	/**
	 * Execute a single statement in a specific context
	 *
	 * @param scriptRunnable A runnable boxlang script to execute
	 * @param context        The context to execute the source in
	 *
	 * @return The result of the execution, if any, or null
	 */
	public Object executeStatement( BoxScript scriptRunnable, IBoxContext context ) {
		IBoxContext	scriptingContext	= ensureRequestTypeContext( context );
		boolean		shutdownContext		= context != scriptingContext;
		ClassLoader	oldClassLoader		= Thread.currentThread().getContextClassLoader();
		try {
			// Note: signalUserCodeStart should be called before compiling the script.
			// Since this method receives an already-compiled BoxScript, the caller
			// is responsible for signaling if needed.
			return scriptRunnable.invoke( scriptingContext );
		} catch ( AbortException e ) {
			scriptingContext.flushBuffer( false );
			if ( e.getCause() != null ) {
				// This will always be an instance of CustomException
				throw ( RuntimeException ) e.getCause();
			}
			return null;
		} finally {
			scriptingContext.flushBuffer( shutdownContext );
			RequestBoxContext.removeCurrent();
			Thread.currentThread().setContextClassLoader( oldClassLoader );
			if ( shutdownContext ) {
				scriptingContext.getRequestContext().shutdown();
			}
		}

	}

	/**
	 * Execute a source string
	 *
	 * @param source A string of source to execute
	 *
	 * @return The result of the execution
	 */
	public Object executeSource( String source ) {
		return executeSource( source, this.runtimeContext );
	}

	/**
	 * Execute a source string
	 *
	 * @param source  A string of source to execute
	 * @param context The context to execute the source in
	 *
	 * @return The result of the execution
	 */
	public Object executeSource( String source, IBoxContext context ) {
		return executeSource( source, context, BoxSourceType.BOXSCRIPT );
	}

	/**
	 * Execute a source strings from an input stream
	 *
	 * @param sourceStream An input stream to read
	 *
	 * @return The result of the execution
	 */
	public Object executeSource( InputStream sourceStream ) {
		return executeSource( sourceStream, this.runtimeContext );
	}

	/**
	 * Execute a source string
	 *
	 * @param source  A string of source to execute
	 * @param context The context to execute the source in
	 * @param type    The type of source to execute. Available options are: BOXSCRIPT, BOXTEMPLATE, CFSCRIPT, CFTEMPLATE
	 *
	 * @return The result of the execution, if any, or null
	 */
	public Object executeSource( String source, IBoxContext context, BoxSourceType type ) {
		// Debugging Timers
		/* timerUtil.start( "execute-" + source.hashCode() ); */
		IBoxContext	scriptingContext	= ensureRequestTypeContext( context );
		boolean		shutdownContext		= context != scriptingContext;

		// Signal to debugger that user code is about to start (only in debug mode)
		// This must be called BEFORE loading the source so the debugger can set up
		// ClassPrepareRequest with SUSPEND_EVENT_THREAD before the class loads
		if ( Boolean.TRUE.equals( instance.debugMode ) ) {
			DebuggerExternalConnectionUtil.signalUserCodeStart( null );
		}

		BoxScript	scriptRunnable	= RunnableLoader.getInstance().loadSource( scriptingContext, source, type );
		Object		results			= null;

		ClassLoader	oldClassLoader	= Thread.currentThread().getContextClassLoader();
		try {
			// Fire!!!
			results = scriptRunnable.invoke( scriptingContext );
		} catch ( AbortException e ) {
			scriptingContext.flushBuffer( false );
			if ( e.getCause() != null ) {
				// This will always be an instance of CustomException
				throw ( RuntimeException ) e.getCause();
			}
		} finally {
			scriptingContext.flushBuffer( shutdownContext );
			RequestBoxContext.removeCurrent();
			Thread.currentThread().setContextClassLoader( oldClassLoader );
			if ( shutdownContext ) {
				scriptingContext.getRequestContext().shutdown();
			}
		}

		return results;
	}

	/**
	 * This is our REPL (Read-Eval-Print-Loop) method that allows for interactive
	 * BoxLang execution
	 *
	 * @param sourceStream An input stream to read
	 * @param context      The context to execute the source in
	 */
	public Object executeSource( InputStream sourceStream, IBoxContext context ) {
		IBoxContext		scriptingContext	= ensureRequestTypeContext( context );
		boolean			shutdownContext		= context != scriptingContext;
		BufferedReader	reader				= new BufferedReader( new InputStreamReader( sourceStream ) );
		String			source;
		ClassLoader		oldClassLoader		= Thread.currentThread().getContextClassLoader();

		try {
			while ( ( source = reader.readLine() ) != null ) {

				if ( source.toLowerCase().equals( "exit" ) || source.toLowerCase().equals( "quit" ) ) {
					break;
				}

				try {

					BoxScript	scriptRunnable		= RunnableLoader.getInstance().loadStatement( scriptingContext, source,
					    BoxSourceType.BOXSCRIPT );

					// Fire!!!
					Object		result				= scriptRunnable.invoke( scriptingContext );
					boolean		hadBufferContent	= scriptingContext.getBuffer().length() > 0;
					scriptingContext.flushBuffer( false );
					if ( !hadBufferContent && result != null ) {
						CastAttempt<String> stringAttempt = StringCaster.attempt( result );
						if ( stringAttempt.wasSuccessful() ) {
							System.out.println( stringAttempt.get() );
						} else {
							if ( result.getClass().isArray() ) {
								result = Array.fromArray( ( Object[] ) result );
							}
							System.out.println( result );
						}
					} else {
						System.out.println();
					}
				} catch ( AbortException e ) {
					scriptingContext.flushBuffer( false );
					if ( e.getCause() != null ) {
						System.out.println( "Abort: " + e.getCause().getMessage() );
					}
				} catch ( Exception e ) {
					e.printStackTrace();
				}
			}
		} catch ( IOException e ) {
			throw new BoxRuntimeException( "Error reading source stream", e );
		} finally {
			RequestBoxContext.removeCurrent();
			Thread.currentThread().setContextClassLoader( oldClassLoader );
			scriptingContext.flushBuffer( shutdownContext );
			if ( shutdownContext ) {
				scriptingContext.shutdown();
			}
		}

		return null;
	}

	/**
	 * Print the transpiled Java code for a given source file.
	 * This is useful for debugging and understanding how the BoxLang code is
	 * transpiled to Java.
	 *
	 * @param filePath The path to the source file
	 */
	public void printTranspiledJavaCode( String filePath ) {
		IBoxpiler		boxpiler	= RunnableLoader.getInstance().getBoxpiler();
		ClassInfo		classInfo	= ClassInfo.forTemplate(
		    ResolvedFilePath.of( "", "", Path.of( filePath ).getParent().toString(), filePath ),
		    BoxSourceType.BOXSCRIPT,
		    boxpiler
		);
		ParsingResult	result		= boxpiler.parseOrFail( Path.of( filePath ).toFile() );
		boxpiler.printTranspiledCode( result, classInfo, System.out );
	}

	/**
	 * Parse source string and print AST as JSON, defaulting to BoxScript source type.
	 *
	 * @param source A string of source to parse and print AST for
	 *
	 */
	public void printSourceAST( String source ) {
		printSourceAST( source, BoxSourceType.BOXSCRIPT );
	}

	/**
	 * Parse source string and print AST as JSON using the given source type.
	 *
	 * @param source     A string of source to parse and print AST for
	 * @param sourceType The BoxSourceType of the source (BOXSCRIPT, BOXTEMPLATE, CFSCRIPT, CFTEMPLATE, etc.)
	 *
	 */
	public void printSourceAST( String source, BoxSourceType sourceType ) {
		ParsingResult result = RunnableLoader.getInstance().getBoxpiler().parseOrFail( source, sourceType, false );
		System.out.println( result.getRoot().toJSON() );
	}

	/**
	 * Parse a script file
	 * This is a passthrough to the Boxpiler parse method
	 *
	 * @param file source file to parse
	 *
	 * @return a ParsingResult containing the AST with a BoxScript as root and the list of errors (if any)
	 *
	 * @throws IOException
	 *
	 * @see BoxScript
	 * @see ParsingResult
	 */
	public ParsingResult parse( File file ) {
		return new Parser().parse( file );
	}

	/**
	 * Parse a script string
	 * This is a passthrough to the Boxpiler parse method
	 *
	 * @param code       source of the expression to parse
	 * @param sourceType the type of source to parse. Available options are: BOXSCRIPT, BOXTEMPLATE, CFSCRIPT, CFTEMPLATE
	 *
	 * @return a ParsingResult containing the AST with a BoxExpr as root and the list of errors (if any)
	 *
	 * @throws IOException
	 *
	 * @see ParsingResult
	 * @see BoxExpression
	 */
	public ParsingResult parse( String code, BoxSourceType sourceType ) {
		try {
			return new Parser().parse( code, sourceType );
		} catch ( IOException e ) {
			throw new BoxRuntimeException( "Error parsing code", e );
		}
	}

	/**
	 * Parse a script string expression
	 * This is a passthrough to the Boxpiler parse method
	 * Defaults to BoxScript source type. If you want to parse another type, use the other method
	 *
	 * @param code source of the expression to parse
	 *
	 * @return a ParsingResult containing the AST with a BoxExpr as root and the list of errors (if any)
	 *
	 * @throws IOException
	 *
	 * @see ParsingResult
	 * @see BoxExpression
	 */
	public ParsingResult parse( String code ) {
		return parse( code, BoxSourceType.BOXSCRIPT );
	}

	/**
	 * Check the given context to see if it has a variables scope. If not, create a
	 * new scripting
	 * context that has a variables scope and return that with the original context
	 * as the parent.
	 *
	 * @param context The context to check
	 *
	 * @return The context with a variables scope
	 */
	private IBoxContext ensureRequestTypeContext( IBoxContext context ) {
		return ensureRequestTypeContext( context, null );
	}

	/**
	 * Check the given context to see if it has a request scope. If not, create a
	 * new scripting
	 * context that has a request scope and return that with the original context as
	 * the parent.
	 * This will set the request context into the thread local. Be sure to remove it when you are finished!
	 *
	 * @param context  The context to check
	 * @param template The template to use for the context if needed
	 *
	 * @return The context which is guaranteed to have a request context visible
	 */
	@SuppressWarnings( "unused" )
	private IBoxContext ensureRequestTypeContext( IBoxContext context, URI template ) {
		RequestBoxContext currentRequestContext = context.getRequestContext();
		if ( currentRequestContext != null ) {
			RequestBoxContext.setCurrent( currentRequestContext );
			return context;
		} else if ( template != null ) {
			currentRequestContext = new ScriptingRequestBoxContext( context, false );
			RequestBoxContext.setCurrent( currentRequestContext );
			currentRequestContext.loadApplicationDescriptor( template );
			return currentRequestContext;
		} else {
			currentRequestContext = new ScriptingRequestBoxContext( context );
			RequestBoxContext.setCurrent( currentRequestContext );
			return currentRequestContext;
		}
	}

	/**
	 * Get the path to the config file used to initialize the runtime
	 * Null if using defaults
	 */
	public String getConfigPath() {
		return this.configPath;
	}

}
