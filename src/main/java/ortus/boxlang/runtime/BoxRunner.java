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
package ortus.boxlang.runtime;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.commons.lang3.Strings;

import com.fasterxml.jackson.jr.ob.JSONObjectException;

import ortus.boxlang.compiler.BXCompiler;
import ortus.boxlang.compiler.CFTranspiler;
import ortus.boxlang.compiler.DiskClassUtil;
import ortus.boxlang.compiler.FeatureAudit;
import ortus.boxlang.compiler.SyntaxCheck;
import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.parser.Parser;
import ortus.boxlang.compiler.prettyprint.PrettyPrint;
import ortus.boxlang.runtime.application.BaseApplicationListener;
import ortus.boxlang.runtime.async.tasks.BaseScheduler;
import ortus.boxlang.runtime.async.tasks.BoxScheduler;
import ortus.boxlang.runtime.async.tasks.IScheduler;
import ortus.boxlang.runtime.async.tasks.TaskRecord;
import ortus.boxlang.runtime.cli.BoxRepl;
import ortus.boxlang.runtime.config.CLIOptions;
import ortus.boxlang.runtime.config.segments.SchedulerConfig;
import ortus.boxlang.runtime.config.util.PlaceholderHelper;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.RequestBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.dynamic.casters.BooleanCaster;
import ortus.boxlang.runtime.interop.DynamicObject;
import ortus.boxlang.runtime.runnables.IBoxRunnable;
import ortus.boxlang.runtime.runnables.IClassRunnable;
import ortus.boxlang.runtime.runnables.RunnableLoader;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.SchedulerService;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.exceptions.AbortException;
import ortus.boxlang.runtime.types.exceptions.BoxIOException;
import ortus.boxlang.runtime.types.exceptions.BoxLicenseException;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.types.exceptions.ExceptionUtil;
import ortus.boxlang.runtime.types.util.JSONUtil;
import ortus.boxlang.runtime.util.ConfigSecretUtil;
import ortus.boxlang.runtime.util.ResolvedFilePath;
import ortus.boxlang.runtime.util.Timer;

/**
 * This class is in charge of executing templates/classes with a
 * BoxLang runtime. There are several CLI options that can be passed
 * to this class to control the runtime and execution.
 *
 * <p>
 * <strong>CLI Flags and Options</strong>
 * </p>
 *
 * <ul>
 * <li><code>--debug</code> - Enables debug mode</li>
 * <li><code>-c</code> - Executes the code passed as the next argument. Mutually
 * exclusive with a template execution.</li>
 * <li><code>-config</code> - Path to the config file to use for overrides.</li>
 * </ul>
 *
 * Here are some examples of how to use the BoxLang runtime:
 *
 * <pre>
 * // Execute a template using an absolute path
 * boxlang /path/to/template
 * // Execute a template using a relative path from the working directory of the process
 * // It can be a script or a cfc with a `main()` method
 * boxlang mytemplate.bxs
 * boxlang mycfc.bx
 * // Execute a template in debug mode
 * boxlang --bx-debug /path/to/template
 * // Execute code inline
 * boxlang --bx-code "2+2"
 * // Execute with a custom config file
 * boxlang --bx-config /path/to/boxlang.json /path/to/template
 * </pre>
 */
public class BoxRunner {

	/**
	 * A list of action commands that can be executed by the BoxRunner:
	 * check, compile, cftranspile, featureaudit, format, generatesecret, schedule
	 */
	private static final List<String>	ACTION_COMMANDS				= List.of(
	    "check",
	    "compile",
	    "cftranspile",
	    "featureaudit",
	    "format",
	    "generatesecret",
	    "schedule" );

	/**
	 * The allowed template extensions that can be executed by the BoxRunner
	 */
	private static final List<String>	ALLOWED_TEMPLATE_EXECUTIONS	= List.of( ".cfm", ".cfs", ".cfc", ".bxm", ".bx", ".bxs" );

	/**
	 * An exit code indicator for the BoxRunner
	 */
	public static int					exitCode					= 0;

	/**
	 * Execute the BoxLang runtime with the passed arguments and exit the JVM with
	 * the resulting exit code.
	 *
	 * @param args The command-line arguments
	 *
	 * @throws IOException
	 * @throws JSONObjectException
	 */
	public static void main( String[] args ) {
		System.exit( _main( args ) );
	}

	/**
	 * Execute the BoxLang runtime with the passed arguments without exiting the
	 * JVM.
	 * <p>
	 * This is the testable entry point. {@link #main} delegates to this method and
	 * exits the JVM with the returned exit code. It is package-private so tests in
	 * this package can invoke it directly, and so it can be called reflectively
	 * from an isolated class loader.
	 *
	 * @param args The command-line arguments
	 *
	 * @return The exit code to use for the process (0 on success, non-zero on
	 *         failure)
	 *
	 * @throws IOException
	 * @throws JSONObjectException
	 */
	static int _main( String[] args ) {
		Timer		timer	= new Timer();

		// Parse CLI options with Env Overrides
		CLIOptions	options	= parseEnvironmentVariables( parseCommandLineOptions( args ) );

		// Show help? Handle this BEFORE starting the runtime so we never spin one up
		// just to print usage.
		if ( Boolean.TRUE.equals( options.showHelp() ) ) {
			printHelp();
			return 0;
		}

		// Debug mode?
		if ( options.isDebugMode() ) {
			System.out.println( "+++ Debug mode enabled!" );
			timer.start( "BoxRunner" );
		}

		BoxRuntime		boxRuntime				= null;

		final String	licenseExceptionMessage	= "BoxLang License Exception: [{}]%n%n"
		    + "💡 It looks like you're trying to use BoxLang+ features or modules (https://boxlang.ortusbooks.com/boxlang-framework/boxlang-plus/modules) without a valid license.%n"
		    + "Please visit https://boxlang.io to learn more about BoxLang+ and how to obtain, activate or renew a license.%n";

		// Get a runtime going using the CLI options
		try {
			boxRuntime = BoxRuntime.getInstance( options );
		} catch ( BoxLicenseException le ) {
			System.out.println( String.format( licenseExceptionMessage, le.getMessage() ) );
			ExceptionUtil.printBoxLangStackTrace( le, System.err );
			return 1;
		} catch ( Throwable e ) {
			String message = "An exception ocurred while initializing the BoxLang runtime: " + e.getMessage();
			if ( message.contains( ExceptionUtil.LICENSE_MODULE_NAME ) || message.contains( ExceptionUtil.LICENSE_SUBSCRIPTION_NAME ) ) {
				message = String.format( licenseExceptionMessage, e.getMessage() );
			}
			ExceptionUtil.printBoxLangStackTrace( e, System.err );
			return 1;
		}
		int exitCode = 0;

		try {
			// Now that the runtime is loaded, resolve the first positional argument to
			// its execution target: registered module > template > shebang script >
			// module failsafe. The module registry is only available after startup, so
			// this can't happen during arg parsing.
			final BoxRuntime resolvedRuntime = boxRuntime;
			options = resolveExecutionTarget( options, name -> resolvedRuntime.getModuleService().hasModule( Key.of( name ) ) );

			// Execute a Module — modules trump ALL other execution modes
			if ( options.targetModule() != null ) {
				System.setProperty( "boxlang.cliModule", options.targetModule() );
				// The module's main() return value becomes the process exit code
				exitCode = boxRuntime.executeModule( options.targetModule(), options.cliArgs().toArray( new String[ 0 ] ) );
			}
			// Show version
			else if ( Boolean.TRUE.equals( options.showVersion() ) ) {
				var versionInfo = boxRuntime.getVersionInfo();
				System.out.println( "Ortus BoxLang™ v" + versionInfo.get( "version" ) );
				System.out.println( "BoxLang™ ID: " + versionInfo.get( "boxlangId" ) );
				System.out.println( "Codename: " + versionInfo.get( "codename" ) );
				System.out.println( "Built On: " + versionInfo.get( "buildDate" ) );
				System.out.println( "Copyright Ortus Solutions, Corp™" );
				System.out.println( "https://boxlang.io" );
			}
			// Print AST
			else if ( options.printAST() ) {
				// If --bx-code is present, use inline code
				if ( options.code() != null ) {
					boxRuntime.printSourceAST( options.code() );
				}
				// If a file path argument is present, detect the source type from the extension
				else if ( options.templatePath() != null ) {
					File			templateFile	= new File( options.templatePath() );
					BoxSourceType	sourceType		= Parser.detectFile( templateFile );
					try {
						boxRuntime.printSourceAST( Files.readString( templateFile.toPath() ), sourceType );
					} catch ( IOException e ) {
						throw new BoxRuntimeException( "Failed to read file: " + options.templatePath(), e );
					}
				}
				// Otherwise, read from STDIN
				else {
					try {
						boxRuntime.printSourceAST( new String( System.in.readAllBytes() ) );
					} catch ( IOException e ) {
						throw new BoxRuntimeException( "Failed to read from STDIN", e );
					}
				}
			}
			// Transpile to Java
			else if ( options.transpile() ) {
				boxRuntime.printTranspiledJavaCode( options.templatePath() );
			}
			// Execute a template or a class' main() method
			else if ( options.templatePath() != null ) {
				System.setProperty( "boxlang.cliTemplate", options.templatePath() );
				boxRuntime.executeTemplate( options.templatePath(), options.cliArgs().toArray( new String[ 0 ] ) );
			}
			// Execute incoming code
			else if ( options.code() != null ) {
				// Execute a string of code
				boxRuntime.executeSource( new ByteArrayInputStream( options.code().getBytes() ) );
			}
			// Action Command
			else if ( options.actionCommand() != null ) {
				exitCode = runActionCommand( options, boxRuntime );
			}
			// REPL Mode: Execute code as read from the standard input of the process
			else {
				// Start the interactive REPL
				new BoxRepl( boxRuntime ).start();
			}
		} catch ( Throwable e ) {
			ExceptionUtil.printBoxLangStackTrace( e, System.err );
			exitCode = 1;
		} finally {
			// Shutdown the runtime
			boxRuntime.shutdown();
		}

		// Debug mode tracing
		if ( options.isDebugMode() ) {
			System.out.println( "+++ BoxRunner executed in " + timer.stop( "BoxRunner" ) );
		}

		BoxRunner.exitCode = exitCode;
		return exitCode;
	}

	/**
	 * Prints the help message for the schedule command.
	 */
	private static void printScheduleHelp() {
		System.out.println( "⏰ BoxLang Scheduler - Run and manage BoxLang scheduler files" );
		System.out.println();
		System.out.println( "📋 USAGE:" );
		System.out.println( "  boxlang schedule                                 # 📊 Print a report of configured/loaded schedulers and tasks" );
		System.out.println( "  boxlang schedule --json                          # 🤖 Print that same report as JSON" );
		System.out.println( "  boxlang schedule <SCHEDULER_FILE>                # 🔧 Using OS binary" );
		System.out.println( "  java -jar boxlang.jar schedule <SCHEDULER_FILE>  # 🐍 Using Java JAR" );
		System.out.println();
		System.out.println( "⚙️  OPTIONS:" );
		System.out.println( "  -h, --help                      ❓ Show this help message and exit" );
		System.out.println( "  --json                          🤖 Print the scheduler report as JSON instead of text" );
		System.out.println();
		System.out.println( "📂 SCHEDULER FILE REQUIREMENTS:" );
		System.out.println( "  • Must be a .bx (BoxLang) file" );
		System.out.println( "  • File should contain a BoxLang component with scheduler definitions" );
		System.out.println( "  • Scheduler will run continuously until Ctrl+C is pressed" );
		System.out.println( "  • File path can be absolute or relative to current directory" );
		System.out.println();
		System.out.println( "🔄 SCHEDULER LIFECYCLE:" );
		System.out.println( "  1. File is compiled and validated" );
		System.out.println( "  2. Scheduler component is instantiated" );
		System.out.println( "  3. Scheduler is registered with BoxLang runtime" );
		System.out.println( "  4. Scheduler tasks begin execution" );
		System.out.println( "  5. Press Ctrl+C to gracefully shutdown" );
		System.out.println();
		System.out.println( "💡 EXAMPLES:" );
		System.out.println( "  # ⏰ Run a basic scheduler" );
		System.out.println( "  boxlang schedule ./schedulers/MainScheduler.bx" );
		System.out.println();
		System.out.println( "  # 📁 Run scheduler with absolute path" );
		System.out.println( "  boxlang schedule /opt/myapp/schedulers/TaskRunner.bx" );
		System.out.println();
		System.out.println( "  # 🔧 Run scheduler in project directory" );
		System.out.println( "  cd /my/project && boxlang schedule schedulers/CronJobs.bx" );
		System.out.println();
		System.out.println( "📖 More Information:" );
		System.out.println( "  📖 Documentation: https://boxlang.ortusbooks.com/" );
		System.out.println( "  💬 Community: https://community.ortussolutions.com/c/boxlang/42" );
		System.out.println( "  💾 GitHub: https://github.com/ortus-boxlang" );
		System.out.println();
	}

	/**
	 * Prints a report of the current scheduling landscape when {@code boxlang schedule} is run with no arguments:
	 * how scheduling is configured in {@code boxlang.json}, which schedulers are already loaded/running in this
	 * runtime along with their registered tasks, which tasks are persisted in {@code tasks.json}, and how to run
	 * a scheduler file à la carte.
	 *
	 * @param runtime The BoxRuntime object
	 */
	private static void printScheduleReport( BoxRuntime runtime ) {
		SchedulerService	schedulerService	= runtime.getSchedulerService();
		SchedulerConfig		config				= runtime.getConfiguration().scheduler;
		Path				resolvedTasksFile	= Paths.get( PlaceholderHelper.resolve( config.tasksFile ) ).normalize().toAbsolutePath();

		System.out.println( "⏰ BoxLang Scheduler Report" );
		System.out.println( "=========================================" );
		System.out.println();

		// --- Configuration -----------------------------------------------------
		System.out.println( "⚙️  SCHEDULER CONFIGURATION (boxlang.json → \"scheduler\")" );
		System.out.println( "  • Executor          : " + config.executor );
		System.out.println( "  • Cache             : " + config.cacheName );
		System.out.println( "  • Tasks File        : " + config.tasksFile );
		System.out.println( "                        → resolved: " + resolvedTasksFile );
		System.out.println( "  • Reload On Change  : " + config.reloadOnChange );
		if ( config.schedulers.isEmpty() ) {
			System.out.println( "  • Boot Schedulers   : (none configured)" );
		} else {
			System.out.println( "  • Boot Schedulers   : " + config.schedulers.size() + " configured" );
			config.schedulers.forEach( schedulerPath -> System.out.println( "      - " + schedulerPath ) );
		}
		System.out.println();

		// --- Loaded/running schedulers ------------------------------------------
		Map<Key, IScheduler> schedulers = schedulerService.getSchedulers();
		System.out.println( "📡 LOADED SCHEDULERS (" + schedulers.size() + ")" );
		if ( schedulers.isEmpty() ) {
			System.out.println( "  No schedulers are currently loaded in this runtime." );
		} else {
			schedulers.values()
			    .stream()
			    .sorted( ( a, b ) -> a.getSchedulerName().compareToIgnoreCase( b.getSchedulerName() ) )
			    .forEach( scheduler -> {
				    System.out.println();
				    System.out.println(
				        "  ▸ " + scheduler.getSchedulerName()
				            + "  [started: " + scheduler.hasStarted() + "]"
				            + "  [timezone: " + scheduler.getTimezone() + "]"
				    );
				    if ( scheduler instanceof BaseScheduler baseScheduler ) {
					    List<String> taskNames = baseScheduler.getRegisteredTasks();
					    if ( taskNames.isEmpty() ) {
						    System.out.println( "      (no tasks registered)" );
					    } else {
						    taskNames.forEach( taskName -> printLoadedTask( baseScheduler.getTaskRecord( taskName ) ) );
					    }
				    }
			    } );
		}
		System.out.println();

		// --- Persisted tasks.json -----------------------------------------------
		System.out.println( "📋 TASKS CONFIGURED IN tasks.json" );
		System.out.println( "  File: " + resolvedTasksFile );
		if ( !Files.exists( resolvedTasksFile ) ) {
			System.out.println( "  (file not found — no persisted tasks configured yet)" );
		} else {
			Array tasks;
			try {
				tasks = schedulerService.loadTasksFromDisk();
			} catch ( Exception e ) {
				tasks = new Array();
				System.out.println( "  ⚠ Unable to read tasks.json: " + e.getMessage() );
			}
			if ( tasks.isEmpty() ) {
				System.out.println( "  (no tasks defined)" );
			} else {
				System.out.println( "  " + tasks.size() + " task(s) defined:" );
				for ( Object entry : tasks ) {
					if ( entry instanceof IStruct taskDef ) {
						printPersistedTask( taskDef );
					}
				}
			}
		}
		System.out.println();

		// --- À la carte usage -----------------------------------------------------
		System.out.println( "💡 RUN AN À LA CARTE SCHEDULER" );
		System.out.println( "  boxlang schedule <SCHEDULER_FILE.bx>" );
		System.out.println();
		System.out.println( "  Example:" );
		System.out.println( "    boxlang schedule ./schedulers/MainScheduler.bx" );
		System.out.println();
		System.out.println( "  Full usage & options:" );
		System.out.println( "    boxlang schedule --help" );
		System.out.println();
	}

	/**
	 * Prints a single line describing a live, registered task belonging to an already-loaded scheduler.
	 *
	 * @param record The task record to print
	 */
	private static void printLoadedTask( TaskRecord record ) {
		IStruct	stats	= record.task.getStats();
		String	group	= ( record.group == null || record.group.isBlank() ) ? "default" : record.group;

		System.out.println(
		    "      - " + record.name
		        + "  [group: " + group + "]"
		        + "  [disabled: " + record.disabled + "]"
		        + "  [next: " + formatScheduleDate( stats.get( "nextRun" ) ) + "]"
		        + "  [last: " + formatScheduleDate( stats.get( "lastRun" ) ) + "]"
		        + "  [runs: " + stats.get( "totalRuns" ) + ", ok: " + stats.get( "totalSuccess" ) + ", fail: " + stats.get( "totalFailures" ) + "]"
		);
		if ( Boolean.TRUE.equals( record.error ) ) {
			System.out.println( "        ⚠ scheduling error: " + record.errorMessage );
		}
	}

	/**
	 * Prints a single line describing a task definition persisted in {@code tasks.json}. Credential fields
	 * (username/password/proxy credentials) are intentionally never printed.
	 *
	 * @param taskDef The persisted task definition struct
	 */
	private static void printPersistedTask( IStruct taskDef ) {
		Object	schedulerField	= taskDef.get( Key.scheduler );
		String	schedulerName	= schedulerField != null && !schedulerField.toString().isBlank()
		    ? schedulerField.toString()
		    : SchedulerService.DEFAULT_SCHEDULER_NAME;
		boolean	paused			= BooleanCaster.cast( taskDef.getOrDefault( Key.paused, false ) );

		System.out.println(
		    "  ▸ " + taskDef.get( Key.task )
		        + "  [scheduler: " + schedulerName + "]"
		        + "  [schedule: " + describeTaskSchedule( taskDef ) + "]"
		        + "  [target: " + describeTaskTarget( taskDef ) + "]"
		        + "  [paused: " + paused + "]"
		);
	}

	/**
	 * Builds a human-readable description of a persisted task's schedule (cron expression or interval).
	 *
	 * @param taskDef The persisted task definition struct
	 *
	 * @return A human-readable schedule description
	 */
	private static String describeTaskSchedule( IStruct taskDef ) {
		Object cronTime = taskDef.get( Key.cronTime );
		if ( cronTime != null && !cronTime.toString().isBlank() ) {
			return "cron(" + cronTime + ")";
		}
		Object interval = taskDef.get( Key.interval );
		if ( interval != null && !interval.toString().isBlank() ) {
			return "interval(" + interval + ")";
		}
		if ( BooleanCaster.cast( taskDef.getOrDefault( Key.isDaily, false ) ) ) {
			return "interval(daily)";
		}
		return "n/a";
	}

	/**
	 * Builds a human-readable description of a persisted task's execution target (URL or class/method).
	 *
	 * @param taskDef The persisted task definition struct
	 *
	 * @return A human-readable target description
	 */
	private static String describeTaskTarget( IStruct taskDef ) {
		Object url = taskDef.get( Key.url );
		if ( url != null && !url.toString().isBlank() ) {
			return "URL " + url;
		}
		Object targetClass = taskDef.get( Key._CLASS );
		if ( targetClass != null && !targetClass.toString().isBlank() ) {
			Object method = taskDef.get( Key.method );
			return "Class " + targetClass + ( method != null && !method.toString().isBlank() ? "::" + method : "" );
		}
		return "n/a";
	}

	/**
	 * Formats a stat value that is expected to be a {@link LocalDateTime}, or returns a friendly placeholder.
	 *
	 * @param value The raw stat value
	 *
	 * @return The formatted date, or "never" if not present
	 */
	private static String formatScheduleDate( Object value ) {
		if ( value instanceof LocalDateTime dateTime ) {
			return dateTime.format( DateTimeFormatter.ofPattern( "yyyy-MM-dd HH:mm:ss" ) );
		}
		return "never";
	}

	/**
	 * Prints the same scheduling landscape as {@link #printScheduleReport(BoxRuntime)}, but as a single JSON
	 * document on stdout so it can be piped into tools like {@code jq} or consumed by other processes.
	 *
	 * @param runtime The BoxRuntime object
	 */
	private static void printScheduleReportAsJSON( BoxRuntime runtime ) {
		SchedulerService	schedulerService	= runtime.getSchedulerService();
		SchedulerConfig		config				= runtime.getConfiguration().scheduler;
		Path				resolvedTasksFile	= Paths.get( PlaceholderHelper.resolve( config.tasksFile ) ).normalize().toAbsolutePath();
		boolean				tasksFileExists		= Files.exists( resolvedTasksFile );

		IStruct				configStruct		= Struct.ofNonConcurrent(
		    "executor", config.executor,
		    "cacheName", config.cacheName,
		    "tasksFile", config.tasksFile,
		    "tasksFileResolved", resolvedTasksFile.toString(),
		    "reloadOnChange", config.reloadOnChange,
		    "bootSchedulers", Array.fromList( config.schedulers )
		);

		Array				loadedSchedulers	= schedulerService.getSchedulers()
		    .values()
		    .stream()
		    .sorted( ( a, b ) -> a.getSchedulerName().compareToIgnoreCase( b.getSchedulerName() ) )
		    .map( BoxRunner::buildSchedulerJSON )
		    .collect( Collectors.toCollection( Array::new ) );

		Array				persistedTasks		= new Array();
		String				tasksFileError		= null;
		if ( tasksFileExists ) {
			try {
				for ( Object entry : schedulerService.loadTasksFromDisk() ) {
					if ( entry instanceof IStruct taskDef ) {
						persistedTasks.add( sanitizeTaskDef( taskDef ) );
					}
				}
			} catch ( Exception e ) {
				tasksFileError = e.getMessage();
			}
		}

		IStruct report = Struct.ofNonConcurrent(
		    "configuration", configStruct,
		    "loadedSchedulers", loadedSchedulers,
		    "tasksFile", Struct.ofNonConcurrent(
		        "path", resolvedTasksFile.toString(),
		        "exists", tasksFileExists,
		        "error", tasksFileError,
		        "tasks", persistedTasks
		    )
		);

		try {
			System.out.println( JSONUtil.getJSONBuilder( true ).asString( report ) );
		} catch ( Exception e ) {
			throw new BoxRuntimeException( "Failed to render schedule report as JSON: " + e.getMessage(), e );
		}
	}

	/**
	 * Builds a JSON-safe struct describing a single loaded scheduler and its registered tasks.
	 *
	 * @param scheduler The scheduler to describe
	 *
	 * @return A struct with the scheduler's name, running state, timezone, and tasks
	 */
	private static IStruct buildSchedulerJSON( IScheduler scheduler ) {
		Array tasks = new Array();
		if ( scheduler instanceof BaseScheduler baseScheduler ) {
			baseScheduler.getRegisteredTasks().forEach( taskName -> tasks.add( buildTaskJSON( baseScheduler.getTaskRecord( taskName ) ) ) );
		}
		return Struct.ofNonConcurrent(
		    "name", scheduler.getSchedulerName(),
		    "started", scheduler.hasStarted(),
		    "timezone", scheduler.getTimezone().toString(),
		    "tasks", tasks
		);
	}

	/**
	 * Builds a JSON-safe struct describing a single live task registered in an already-loaded scheduler.
	 *
	 * @param record The task record to describe
	 *
	 * @return A struct with the task's identity, state, and run stats
	 */
	private static IStruct buildTaskJSON( TaskRecord record ) {
		IStruct	stats	= record.task.getStats();
		String	group	= ( record.group == null || record.group.isBlank() ) ? "default" : record.group;

		return Struct.ofNonConcurrent(
		    "name", record.name,
		    "group", group,
		    "disabled", record.disabled,
		    "error", record.error,
		    "errorMessage", record.errorMessage,
		    "nextRun", stats.get( "nextRun" ),
		    "lastRun", stats.get( "lastRun" ),
		    "totalRuns", statAsInt( stats.get( "totalRuns" ) ),
		    "totalSuccess", statAsInt( stats.get( "totalSuccess" ) ),
		    "totalFailures", statAsInt( stats.get( "totalFailures" ) )
		);
	}

	/**
	 * Unwraps an {@link AtomicInteger} task stat into a plain JSON-serializable {@link Integer}.
	 *
	 * @param value The raw stat value, expected to be an {@link AtomicInteger}
	 *
	 * @return The unwrapped integer value, or 0 if the value is not an {@link AtomicInteger}
	 */
	private static int statAsInt( Object value ) {
		return ( value instanceof AtomicInteger atomicInteger ) ? atomicInteger.get() : 0;
	}

	/**
	 * Returns a copy of a persisted task definition with credential fields (username/password/proxy
	 * credentials) stripped out, so a JSON report never leaks secrets even though
	 * {@link SchedulerService#loadTasksFromDisk()} decrypts them for internal use.
	 *
	 * @param taskDef The persisted task definition struct
	 *
	 * @return A sanitized copy of the task definition
	 */
	private static IStruct sanitizeTaskDef( IStruct taskDef ) {
		IStruct safe = new Struct( taskDef );
		safe.remove( Key.username );
		safe.remove( Key.password );
		safe.remove( Key.proxyUser );
		safe.remove( Key.proxyPassword );
		return safe;
	}

	/**
	 * Run an action command based on the options passed.
	 *
	 * @param options The CLIOptions object with the parsed options
	 * @param runtime The BoxRuntime object
	 *
	 * @return The exit code for the action command (0 on success)
	 */
	static int runActionCommand( CLIOptions options, BoxRuntime runtime ) {
		switch ( options.actionCommand().toLowerCase() ) {
			case "check" :
				SyntaxCheck.main( options.cliArgs().toArray( new String[ 0 ] ) );
				break;
			case "compile" :
				BXCompiler.main( options.cliArgs().toArray( new String[ 0 ] ) );
				break;
			case "cftranspile" :
				CFTranspiler.main( options.cliArgs().toArray( new String[ 0 ] ) );
				break;
			case "featureaudit" :
				FeatureAudit.main( options.cliArgs().toArray( new String[ 0 ] ) );
				break;
			case "format" :
				PrettyPrint.main( options.cliArgs().toArray( new String[ 0 ] ) );
				break;
			case "generatesecret" :
				generateSecret( options.cliArgs() );
				break;
			case "schedule" :
				// Check for help first
				if ( !options.cliArgs().isEmpty() &&
				    ( options.cliArgs().getFirst().equalsIgnoreCase( "--help" ) ||
				        options.cliArgs().getFirst().equalsIgnoreCase( "-h" ) ) ) {
					printScheduleHelp();
					return 0;
				}
				// Check for the report in JSON format: `boxlang schedule --json`
				if ( !options.cliArgs().isEmpty() && options.cliArgs().getFirst().equalsIgnoreCase( "--json" ) ) {
					printScheduleReportAsJSON( runtime );
					return 0;
				}
				if ( options.cliArgs().isEmpty() ) {
					printScheduleReport( runtime );
					return 0;
				}
				return runScheduler( options.cliArgs().getFirst(), runtime );
			default :
				throw new BoxRuntimeException( "Unknown action command: " + options.actionCommand() );
		}
		return 0;
	}

	/**
	 * Encrypts plaintext with the active runtime's configured secret and prints the resulting {@code bxsecret:} value.
	 *
	 * @param plaintextParts The command-line arguments that form the plaintext value.
	 */
	private static void generateSecret( List<String> plaintextParts ) {
		if ( plaintextParts.isEmpty() ) {
			throw new BoxRuntimeException( "generatesecret command requires plaintext. Use: boxlang generatesecret <PLAINTEXT>" );
		}

		System.out.print( ConfigSecretUtil.encryptWithPrefix( String.join( " ", plaintextParts ) ) );
	}

	/**
	 * Stops the scheduler when the process is asked to exit (Ctrl+C or SIGTERM). The shutdown is graceful, so tasks that are
	 * running get {@code scheduler.shutdownGraceSeconds} to finish before they are interrupted. A forced shutdown skipped
	 * that wait and cut every running task off at once.
	 *
	 * @param scheduler The scheduler to stop
	 */
	static void stopSchedulerForExit( IScheduler scheduler ) {
		scheduler.shutdown();
	}

	/**
	 * Run the passed in scheduler path. Block, show a message and wait for the
	 * user to ctrl+c to exit.
	 *
	 * @param schedulerPath The path to the scheduler to run
	 * @param runtime       The BoxRuntime object
	 *
	 * @return 0 when the scheduler ran and was stopped, 1 when it could not be started
	 */
	static int runScheduler( String schedulerPath, BoxRuntime runtime ) {
		// Check if the scheduler path is valid. These are usage mistakes: say so in one line, with no stack trace
		if ( !Strings.CI.endsWithAny( schedulerPath, ".bx" ) ) {
			System.err.println( "Scheduler must be a .bx file, found: " + schedulerPath );
			return 1;
		}

		// Prep the execution
		Path targetSchedulerPath = Paths.get( schedulerPath ).normalize().toAbsolutePath();
		if ( !Files.isRegularFile( targetSchedulerPath ) ) {
			System.err.println( "Scheduler file not found: " + targetSchedulerPath );
			return 1;
		}
		IBoxContext			runtimeContext		= runtime.getRuntimeContext();
		RequestBoxContext	scriptingContext	= new ScriptingRequestBoxContext( runtimeContext, false );
		RequestBoxContext.setCurrent( scriptingContext );
		scriptingContext.loadApplicationDescriptor( targetSchedulerPath.toUri() );
		BaseApplicationListener	listener			= scriptingContext.getApplicationListener();
		Throwable				errorToHandle		= null;
		boolean					failed				= false;
		SchedulerService		schedulerService	= runtime.getSchedulerService();

		// FIRE!
		try {
			System.out.println( "- Starting scheduler from file: [" + schedulerPath + "]" );

			// Compile the scheduler
			Class<IBoxRunnable>	targetSchedulerClass	= RunnableLoader.getInstance()
			    .loadClass(
			        ResolvedFilePath.of( targetSchedulerPath ),
			        scriptingContext );
			// Construct the scheduler
			IClassRunnable		targetScheduler			= ( IClassRunnable ) DynamicObject.of( targetSchedulerClass )
			    .invokeConstructor( scriptingContext )
			    .getTargetInstance();
			// Create the proxy
			IScheduler			boxScheduler			= new BoxScheduler( targetScheduler, scriptingContext );

			// Startup the listener
			boolean				result					= listener.onRequestStart( scriptingContext, new Object[] { schedulerPath } );
			if ( result ) {
				// Register the requested scheduler
				schedulerService.loadScheduler( Key.of( boxScheduler.getSchedulerName() ), boxScheduler );

				// Show the message
				System.out.println( "√ Scheduler registered successfully" );
				System.out.println( "Press Ctrl+C to stop the scheduler and exit." );
				System.out.println( "=========================================" );
				System.out.println( "" );
				CountDownLatch stopLatch = new CountDownLatch( 1 );

				// Start the scheduler
				boxScheduler.startup();

				// Add a shutdown hook to gracefully stop the scheduler
				Runtime.getRuntime().addShutdownHook( new Thread( () -> {
					System.out.println( "- Shutting down scheduler..." );
					try {
						stopSchedulerForExit( boxScheduler );
					} catch ( Exception e ) {
						e.printStackTrace();
					} finally {
						stopLatch.countDown(); // release the latch so the main thread can exit
					}
				} ) );

				// Block the main thread
				stopLatch.await();
			}
		} catch ( AbortException e ) {
			try {
				listener.onAbort( scriptingContext, new Object[] { schedulerPath } );
			} catch ( Throwable ae ) {
				// Opps, an error while handling onAbort
				errorToHandle = ae;
			}
			scriptingContext.flushBuffer( true );
			if ( e.getCause() != null ) {
				// This will always be an instance of CustomException
				throw ( RuntimeException ) e.getCause();
			}
		} catch ( Exception e ) {
			errorToHandle = e;
		} finally {
			try {
				listener.onRequestEnd( scriptingContext, new Object[] { schedulerPath } );
			} catch ( AbortException e ) {
				try {
					listener.onAbort( scriptingContext, new Object[] { schedulerPath } );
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
				failed = true;
				// Log it
				runtime.getLoggingService().getExceptionLogger().error( errorToHandle.getMessage(), errorToHandle );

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
			scriptingContext.flushBuffer( false );
			RequestBoxContext.removeCurrent();
		}
		// A failure the application listener handled is still a failure: do not report success to the shell
		return failed ? 1 : 0;
	}

	/**
	 * Helper method to parse environment variables and set options accordingly.
	 * <p>
	 * Package-private so it can be unit tested directly.
	 *
	 * @param options The CLIOptions object with the parsed options
	 *
	 * @return A new CLIOptions object with the parsed options + environment
	 *         overrides
	 */
	static CLIOptions parseEnvironmentVariables( CLIOptions options ) {
		Map<String, String>	envVars		= System.getenv();
		Boolean				debug		= options.debug();
		Boolean				printAST	= options.printAST();
		Boolean				transpile	= options.transpile();

		// Check for Debug mode
		if ( envVars.containsKey( "BOXLANG_DEBUG" ) ) {
			debug = Boolean.parseBoolean( envVars.get( "BOXLANG_DEBUG" ) );
		}

		// Transpile mode
		if ( envVars.containsKey( "BOXLANG_TRANSPILE" ) ) {
			transpile = Boolean.parseBoolean( envVars.get( "BOXLANG_TRANSPILE" ) );
		}

		// AST Mode
		if ( envVars.containsKey( "BOXLANG_PRINTAST" ) ) {
			printAST = Boolean.parseBoolean( envVars.get( "BOXLANG_PRINTAST" ) );
		}
		// Custom Config File
		String configFile = envVars.containsKey( "BOXLANG_CONFIG" ) ? envVars.get( "BOXLANG_CONFIG" )
		    : options.configFile();

		// Convention: auto-detect a .boxlang.json in the current working directory.
		// Only applies if no config file was already supplied via BOXLANG_CONFIG or --bx-config,
		// so an explicit override always wins over the cwd convention.
		if ( configFile == null ) {
			Path cwdConfig = Paths.get( System.getProperty( "user.dir" ), ".boxlang.json" );
			if ( Files.exists( cwdConfig ) ) {
				configFile = cwdConfig.toAbsolutePath().toString();
			}
		}

		// Runtime Home
		String runtimeHome = envVars.containsKey( "BOXLANG_HOME" ) ? envVars.get( "BOXLANG_HOME" ) : options.runtimeHome();

		return new CLIOptions(
		    options.templatePath(),
		    debug,
		    options.code(),
		    configFile,
		    printAST,
		    transpile,
		    runtimeHome,
		    options.showVersion(),
		    options.showHelp(),
		    options.cliArgs(),
		    options.cliArgsRaw(),
		    options.targetModule(),
		    options.actionCommand() );
	}

	/**
	 * Helper method to parse command-line arguments and set options accordingly.
	 * <p>
	 * Runtime startup flags (--bx-debug, --bx-config, --bx-home) are extracted in
	 * a pre-pass from ANYWHERE in the argument list so they are always honored for
	 * runtime startup and are never passed through to a module or template,
	 * regardless of their position relative to other arguments.
	 * <p>
	 * Package-private so it can be unit tested directly.
	 *
	 * @param args The cli arguments used
	 *
	 * @return The CLIOptions object with the parsed options
	 */
	static CLIOptions parseCommandLineOptions( String[] args ) {
		// Initialize options with defaults
		Boolean			debug			= null;
		Boolean			printAST		= false;
		String			currentArgument	= null;
		String			file			= null;
		String			targetModule	= null;
		String			configFile		= null;
		String			runtimeHome		= null;
		String			code			= null;
		Boolean			transpile		= false;
		Boolean			showVersion		= false;
		Boolean			showHelp		= false;
		List<String>	cliArgs			= new ArrayList<>();
		String			actionCommand	= null;

		// Pre-parse pass: extract the runtime startup flags (--bx-debug, --bx-config,
		// --bx-home) from ANYWHERE in the argument list, including after a module: or
		// template argument. These flags must ALWAYS be honored for runtime startup
		// and must NEVER be passed through to a module or template as arguments.
		// Once extracted, they are removed from the list so the main parse loop below
		// never sees them. Both the space-separated (--bx-config /path) and equals
		// (--bx-config=/path) forms are supported.
		List<String>	argsList		= new ArrayList<>();
		for ( int i = 0; i < args.length; i++ ) {
			String arg = args[ i ];

			// Debug mode Flag
			if ( arg.equalsIgnoreCase( "--bx-debug" ) ) {
				debug = true;
				continue;
			}

			// Config File Flag
			if ( arg.equalsIgnoreCase( "--bx-config" ) || arg.toLowerCase().startsWith( "--bx-config=" ) ) {
				if ( arg.indexOf( '=' ) > -1 ) {
					configFile = arg.substring( arg.indexOf( '=' ) + 1 );
				} else {
					if ( i + 1 >= args.length ) {
						throw new BoxRuntimeException(
						    "Missing config file path with --config flag, it must be the next argument. [--config /path/boxlang.json]" );
					}
					configFile = args[ ++i ];
				}
				continue;
			}

			// Runtime Home Flag
			if ( arg.equalsIgnoreCase( "--bx-home" ) || arg.toLowerCase().startsWith( "--bx-home=" ) ) {
				if ( arg.indexOf( '=' ) > -1 ) {
					runtimeHome = arg.substring( arg.indexOf( '=' ) + 1 );
				} else {
					if ( i + 1 >= args.length ) {
						throw new BoxRuntimeException(
						    "Missing runtime home path with --home flag, it must be the next argument. [--home /path/to/boxlang-home]" );
					}
					runtimeHome = args[ ++i ];
				}
				continue;
			}

			// Environment File Flag
			// The launchers read this flag to load a .env file BEFORE the JVM starts,
			// because environment variables cannot be injected into an already running
			// process. There is nothing left for the runtime to do with it, so it is
			// discarded here. That is what allows the launchers to hand their arguments
			// over untouched, and it keeps the flag from reaching a module or template.
			// Only the equals form is recognized, matching what the launchers support.
			if ( arg.toLowerCase().startsWith( "--envfile=" ) ) {
				continue;
			}

			argsList.add( arg );
		}

		// Consume args in order via the `current` variable
		while ( !argsList.isEmpty() ) {
			currentArgument = argsList.remove( 0 );

			// Is this a module execution? Checked BEFORE all
			// other flag/file/script/code processing so a module trumps all of those
			if ( currentArgument.startsWith( "module:" ) ) {
				// Remove the prefix
				targetModule = currentArgument.substring( 7 );
				cliArgs.addAll( argsList );
				break;
			}

			// NOTE: -h/--help/-v/--version are intentionally NOT special-cased here.
			// They fall through to the generic positional-argument branch below like
			// any other unrecognized token. Whether they end up meaning "show global
			// help/version" is decided AFTER this loop finishes (see below), once every
			// recognized flag (--bx-printAST, --bx-transpile, etc., not just the
			// pre-parse startup flags) has had a chance to consume its own tokens.

			// Print AST Flag, we find and continue to the next argument
			if ( currentArgument.equalsIgnoreCase( "--bx-printAST" ) ) {
				printAST = true;
				continue;
			}

			// Transpile Flag, we find and continue to the next argument
			if ( currentArgument.equalsIgnoreCase( "--bx-transpile" ) ) {
				transpile = true;
				continue;
			}

			// Code to execute?
			// Mutually exclusive with template
			if ( currentArgument.equalsIgnoreCase( "--bx-code" ) ) {
				if ( argsList.isEmpty() ) {
					throw new BoxRuntimeException( "Missing inline code to execute with --bx-code flag." );
				}
				code = argsList.remove( 0 );
				break;
			}

			// Is this an action command?
			if ( ACTION_COMMANDS.contains( currentArgument.toLowerCase() ) ) {
				actionCommand = currentArgument;
				cliArgs.addAll( argsList );
				break;
			}

			// Positional argument: classification is deferred until the runtime is
			// loaded (see resolveExecutionTarget in main()). We can't know if this is
			// a registered module name until the runtime and its module registry are
			// up, and the runtime can't be started until all args are parsed (config
			// file, runtime home, etc.), so deferring is the only correct option.
			cliArgs.add( currentArgument );
		}

		// Global help/version: only recognized when they are the SOLE token left over
		// after every other recognized flag (--bx-debug, --bx-config, --bx-home,
		// --bx-printAST, --bx-transpile, etc.) has consumed its own tokens above, and
		// nothing else has already claimed this invocation (a module:, action command,
		// or --bx-code). This is checked here - after the loop - rather than against
		// the raw args, so ANY recognized flag can precede help/version and it still
		// resolves as global (e.g. `boxlang --bx-printAST --help` still shows help).
		// If a real positional remains (e.g. `boxlang bxSites --help`), the flag is
		// left alone in cliArgs so the module/script/action command it belongs to can
		// interpret it itself.
		if ( targetModule == null && actionCommand == null && code == null && cliArgs.size() == 1 ) {
			String onlyArgument = cliArgs.get( 0 );
			if ( onlyArgument.equalsIgnoreCase( "--help" ) || onlyArgument.equalsIgnoreCase( "-h" ) ) {
				showHelp = true;
			} else if ( onlyArgument.equalsIgnoreCase( "--version" ) || onlyArgument.equalsIgnoreCase( "-v" ) ) {
				showVersion = true;
			}
		}

		return new CLIOptions(
		    file,
		    debug,
		    code,
		    configFile,
		    printAST,
		    transpile,
		    runtimeHome,
		    showVersion,
		    showHelp,
		    cliArgs,
		    args,
		    targetModule,
		    actionCommand );
	}

	/**
	 * Resolve the first positional CLI argument to its execution target now that
	 * the runtime (and therefore its module registry) is loaded.
	 * <p>
	 * During {@link #parseCommandLineOptions} we cannot know if the first
	 * positional argument is a registered module name: the module registry only
	 * exists once the runtime has started, and the runtime cannot be started until
	 * all arguments (config file, runtime home, debug, etc.) have been parsed.
	 * This catch-22 is why the classification is deferred to here, after startup.
	 * <p>
	 * Priority:
	 * <ol>
	 * <li><strong>Registered module</strong> — the predicate reports this name
	 * exists, so it's a module execution. This prevents the shebang and template
	 * checks from hijacking a module execution.</li>
	 * <li><strong>Executable template</strong> — a valid template file on disk.</li>
	 * <li><strong>Shebang script</strong> — a file whose first line starts with
	 * {@code #!}.</li>
	 * <li><strong>Module failsafe</strong> — nothing matched, so assume it's a
	 * module name anyway. Preserves the historical end-of-parse behavior.</li>
	 * </ol>
	 * Package-private so it can be unit tested directly.
	 * <p>
	 * The module existence check is injected as a {@link Predicate} so this method
	 * can be tested in a vacuum, without starting a BoxLang runtime. The real
	 * caller passes a predicate backed by the runtime's module service.
	 *
	 * @param options      The parsed CLI options
	 * @param isModuleName Predicate that returns true if the given name is a
	 *                     registered module
	 *
	 * @return A new CLIOptions with the first positional argument resolved to its
	 *         target
	 */
	static CLIOptions resolveExecutionTarget( CLIOptions options, Predicate<String> isModuleName ) {
		// Nothing to do if a target/mode was already established during parsing
		// (an explicit module: prefix, --bx-code, an action command, or global
		// help/version), if templatePath is already set (only ever set by a prior
		// call to this method, never during parsing itself), or if there are no
		// positional arguments left to classify.
		if ( options.targetModule() != null
		    || options.templatePath() != null
		    || options.code() != null
		    || options.actionCommand() != null
		    || options.cliArgs().isEmpty()
		    || Boolean.TRUE.equals( options.showHelp() )
		    || Boolean.TRUE.equals( options.showVersion() ) ) {
			return options;
		}

		String			firstArg	= options.cliArgs().getFirst();
		List<String>	rest		= new ArrayList<>( options.cliArgs().subList( 1, options.cliArgs().size() ) );

		// 1. Is the first arg a registered module name?
		if ( isModuleName.test( firstArg ) ) {
			return withTargetModule( options, firstArg, rest );
		}

		// 2. Is it an executable template?
		String targetPath = getExecutableTemplate( firstArg );
		if ( targetPath != null ) {
			return withTarget( options, targetPath, rest );
		}

		// 3. Is it a shebang script?
		if ( isShebangScript( firstArg ) ) {
			return withTarget( options, getSheBangScript( firstArg ), rest );
		}

		// 4. Failsafe: treat the first arg as a module name
		return withTargetModule( options, firstArg, rest );
	}

	/**
	 * Build a new CLIOptions with a template path set and the module cleared.
	 *
	 * @param options The options to base the new options on
	 * @param file    The template path to execute
	 * @param cliArgs The arguments to pass to the template
	 *
	 * @return A new CLIOptions instance
	 */
	private static CLIOptions withTarget( CLIOptions options, String file, List<String> cliArgs ) {
		return new CLIOptions(
		    file,
		    options.debug(),
		    options.code(),
		    options.configFile(),
		    options.printAST(),
		    options.transpile(),
		    options.runtimeHome(),
		    options.showVersion(),
		    options.showHelp(),
		    cliArgs,
		    options.cliArgsRaw(),
		    null,
		    options.actionCommand() );
	}

	/**
	 * Build a new CLIOptions with a target module set and the template path cleared.
	 *
	 * @param options The options to base the new options on
	 * @param module  The module to execute
	 * @param cliArgs The arguments to pass to the module
	 *
	 * @return A new CLIOptions instance
	 */
	private static CLIOptions withTargetModule( CLIOptions options, String module, List<String> cliArgs ) {
		return new CLIOptions(
		    null,
		    options.debug(),
		    options.code(),
		    options.configFile(),
		    options.printAST(),
		    options.transpile(),
		    options.runtimeHome(),
		    options.showVersion(),
		    options.showHelp(),
		    cliArgs,
		    options.cliArgsRaw(),
		    module,
		    options.actionCommand() );
	}

	/**
	 * Verifies if the passed in path is a valid template for execution
	 *
	 * @param path Possible path to the template
	 *
	 * @return The absolute path if it's valid and exists, null otherwise
	 */
	private static String getExecutableTemplate( String path ) {
		String[]	currentParts	= path.split( "\\." );
		String		currentExt		= "";

		if ( currentParts.length > 0 ) {
			currentExt = "." + currentParts[ currentParts.length - 1 ].toLowerCase();
		}
		// Do we have the extension? If not, let's assume it's a class
		boolean presumptiveExtension = false;
		if ( currentExt.isEmpty() ) {
			currentExt				= "bx";
			path					+= ".bx";
			presumptiveExtension	= true;
		}

		// Check if the extension is allowed or not
		if ( !ALLOWED_TEMPLATE_EXECUTIONS.contains( currentExt ) ) {
			return null;
		}

		// Check if the file exists
		String absPath = templateToAbsolute( path );
		try {
			Path templatePath = Paths.get( absPath );

			if ( !Files.exists( templatePath ) ) {
				if ( !presumptiveExtension ) {
					throw new BoxRuntimeException( "The template [" + path + "] does not exist." );
				}
				return null;
			}
		} catch ( InvalidPathException e ) {
			return null;
		}
		return absPath;
	}

	/**
	 * Convert a template path to an absolute path from the currently executing
	 * directory.
	 * If the passed string is not a valid path, the original string is returned
	 * unchanged.
	 *
	 * @param path The path to the template
	 *
	 * @return The absolute path to the template, or the original path if it was
	 *         already absolute
	 */
	private static String templateToAbsolute( String path ) {
		try {
			Path templatePath = Path.of( path );
			// If path is not already absolute, make it absolute relative to the working
			// directory of our process
			if ( ! ( templatePath.toFile().isAbsolute() ) ) {
				templatePath = Path.of( System.getProperty( "user.dir" ), templatePath.toString() );
			}
			return templatePath.toString();
		} catch ( InvalidPathException e ) {
			return path;
		}
	}

	/**
	 * Verify if a file is a shebang script.
	 *
	 * @param path The path to the file
	 *
	 * @return Whether or not the file is a shebang script
	 */
	private static boolean isShebangScript( String path ) {
		Path templatePath;
		try {
			templatePath = Path.of( templateToAbsolute( path ) );
		} catch ( InvalidPathException e ) {
			return false;
		}
		// return false if the file doesn't exist
		if ( !Files.exists( templatePath ) ) {
			return false;
		}

		if ( Files.isDirectory( templatePath ) ) {
			return false;
		}

		if ( DiskClassUtil.isJavaByteCode( templatePath.toFile() ) ) {
			return false;
		}

		try ( Stream<String> lines = Files.lines( templatePath ) ) {
			String firstLine = lines.findFirst().orElse( "" );
			return firstLine.startsWith( "#!" );
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	/**
	 * Remove the shebang line from a file and prep a new one to execute.
	 *
	 * @param path The path to the file
	 *
	 * @return The path to the file without the shebang line to execute
	 */
	private static String getSheBangScript( String path ) {
		Path templatePath = Path.of( templateToAbsolute( path ) );

		try ( Stream<String> lines = Files.lines( templatePath ) ) {
			Path temp = Files.createTempFile( "blscript", ".bxs" );
			Files.write(
			    temp,
			    lines.skip( 1 ).collect( Collectors.joining( System.lineSeparator() ) ).getBytes() );
			return temp.toString();
		} catch ( IOException e ) {
			throw new BoxIOException( e );
		}
	}

	/**
	 * Prints the help message for the BoxRunner CLI tool.
	 */
	private static void printHelp() {
		System.out.println( "⚡ BoxLang Runtime - Execute templates, components, and manage your BoxLang projects" );
		System.out.println();
		System.out.println( "📋 USAGE:" );
		System.out.println( "  boxlang [OPTIONS] [COMMAND] [ARGS...]         # 🔧 Using OS binary" );
		System.out.println( "  java -jar boxlang.jar [OPTIONS] [FILE]        # 🐍 Using Java JAR" );
		System.out.println();
		System.out.println( "🔧 GLOBAL OPTIONS:" );
		System.out.println( "  -h, --help                      ❓ Show this help message and exit (unless a module/template/script is also given)" );
		System.out.println( "  -v, --version                   📋 Show version information and exit (unless a module/template/script is also given)" );
		System.out.println( "      --bx-debug                  🐛 Enable debug mode with timing information" );
		System.out.println( "      --bx-config <PATH>          ⚙️  Use custom configuration file" );
		System.out.println( "      --bx-home <PATH>           🏠 Set BoxLang runtime home directory" );
		System.out.println( "      --bx-code <CODE>           💻 Execute inline BoxLang code" );
		System.out.println( "      --bx-printAST              🌳 Print Abstract Syntax Tree for code" );
		System.out.println( "      --bx-transpile             🔄 Transpile BoxLang code to Java" );
		System.out.println();
		System.out.println( "🚀 ACTION COMMANDS:" );
		System.out.println( "  check                            ✅ Check source files for syntax errors without executing them" );
		System.out.println( "                                     Use: boxlang check --help" );
		System.out.println( "  compile                         📦 Pre-compile BoxLang templates to class files" );
		System.out.println( "                                     Use: boxlang compile --help" );
		System.out.println( "  cftranspile                     🔄 Transpile ColdFusion code to BoxLang" );
		System.out.println( "                                     Use: boxlang cftranspile --help" );
		System.out.println( "  featureaudit                    🔍 Audit code for BoxLang feature compatibility" );
		System.out.println( "                                     Use: boxlang featureaudit --help" );
		System.out.println( "  generatesecret <PLAINTEXT>      🔐 Generate a bxsecret value using the active runtime configuration" );
		System.out.println( "  schedule <SCHEDULER_FILE>       ⏰ Run a BoxLang scheduler from file" );
		System.out.println( "                                     Use: boxlang schedule --help" );
		System.out.println();
		System.out.println( "📂 FILE EXECUTION:" );
		System.out.println( "  • Execute BoxLang templates directly by providing a file path" );
		System.out.println( "  • Supported extensions: .cfm, .cfs, .bxm, .bx, .bxs" );
		System.out.println( "  • Shebang scripts are automatically detected and executed" );
		System.out.println( "  • Components with main() methods can be executed as entry points" );
		System.out.println();
		System.out.println( "🧩 MODULE EXECUTION:" );
		System.out.println( "  • Execute BoxLang modules using the module: prefix" );
		System.out.println( "  • Example: boxlang module:myModule arg1 arg2" );
		System.out.println();
		System.out.println( "💡 EXAMPLES:" );
		System.out.println( "  # ⚡ Execute a BoxLang template" );
		System.out.println( "  boxlang myapp.bx" );
		System.out.println();
		System.out.println( "  # 💻 Execute inline code" );
		System.out.println( "  boxlang --bx-code \"println('Hello BoxLang!')\"" );
		System.out.println();
		System.out.println( "  # 🐛 Execute with debug mode and custom config" );
		System.out.println( "  boxlang --bx-debug --bx-config ./custom.json myapp.bx" );
		System.out.println();
		System.out.println( "  # ✅ Check files for syntax errors" );
		System.out.println( "  boxlang check myapp.bx" );
		System.out.println( "  boxlang check --source ./src" );
		System.out.println();
		System.out.println( "  # 📦 Pre-compile templates" );
		System.out.println( "  boxlang compile --source ./src --target ./compiled" );
		System.out.println();
		System.out.println( "  # 🔄 Transpile ColdFusion to BoxLang" );
		System.out.println( "  boxlang cftranspile --source ./legacy --target ./modern" );
		System.out.println();
		System.out.println( "  # 🔍 Audit code features" );
		System.out.println( "  boxlang featureaudit --source ./myapp --output report.json" );
		System.out.println();
		System.out.println( "  # 🔐 Generate an encrypted configuration value" );
		System.out.println( "  boxlang generatesecret \"my-sensitive-value\"" );
		System.out.println();
		System.out.println( "  # 🔍 Format Code" );
		System.out.println( "  boxlang format ./" );
		System.out.println();
		System.out.println( "  # ⏰ Run a scheduler" );
		System.out.println( "  boxlang schedule ./schedulers/MyScheduler.bx" );
		System.out.println();
		System.out.println( "  # 🧩 Execute a module" );
		System.out.println( "  boxlang module:myModule arg1 arg2" );
		System.out.println();
		System.out.println( "  # 🌳 Print AST for code analysis" );
		System.out.println( "  boxlang --bx-printAST --bx-code \"x = 1 + 2\"" );
		System.out.println( "  boxlang --bx-printAST myfile.bx" );
		System.out.println( "  echo \"x = 1 + 2\" | boxlang --bx-printAST" );
		System.out.println();
		System.out.println( "🔄 REPL MODE:" );
		System.out.println( "  • When no arguments are provided, BoxLang starts in REPL mode" );
		System.out.println( "  • Interactive environment for testing and development" );
		System.out.println( "  • Type expressions and see results immediately" );
		System.out.println( "  • Press Ctrl+C to exit REPL mode" );
		System.out.println();
		System.out.println( "🌍 ENVIRONMENT VARIABLES:" );
		System.out.println( "  BOXLANG_DEBUG=true              🐛 Enable debug mode" );
		System.out.println( "  BOXLANG_CONFIG=/path/config.json ⚙️  Override configuration file" );
		System.out.println( "  BOXLANG_HOME=/path/to/home      🏠 Set runtime home directory" );
		System.out.println( "  BOXLANG_TRANSPILE=true          🔄 Enable transpile mode" );
		System.out.println( "  BOXLANG_PRINTAST=true           🌳 Enable AST printing" );
		System.out.println();
		System.out.println( "📖 More Information:" );
		System.out.println( "  📖 Documentation: https://boxlang.ortusbooks.com/" );
		System.out.println( "  💬 Community: https://community.ortussolutions.com/c/boxlang/42" );
		System.out.println( "  💾 GitHub: https://github.com/ortus-boxlang" );
		System.out.println( "  🌐 Website: https://boxlang.io" );
		System.out.println();
	}

	/**
	 * An exit code indicator for the BoxRunner
	 */
	public static int getExitCode() {
		return exitCode;
	}

	/**
	 * Sets the exit code for the BoxRunner
	 *
	 * @param exitCode The exit code to set
	 */
	public static void setExitCode( int exitCode ) {
		BoxRunner.exitCode = exitCode;
	}

}
