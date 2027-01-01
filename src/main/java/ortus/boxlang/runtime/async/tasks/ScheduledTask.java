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
package ortus.boxlang.runtime.async.tasks;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.MonthDay;
import java.time.Month;
import java.time.ZoneId;
import java.time.temporal.ChronoField;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.management.InvalidAttributeValueException;

import org.slf4j.Logger;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.async.executors.BoxExecutor;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.IJDBCCapableContext;
import ortus.boxlang.runtime.context.RequestBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.context.ThreadBoxContext;
import ortus.boxlang.runtime.dynamic.IReferenceable;
import ortus.boxlang.runtime.events.BoxEvent;
import ortus.boxlang.runtime.interop.DynamicObject;
import ortus.boxlang.runtime.interop.proxies.BaseProxy;
import ortus.boxlang.runtime.net.NetworkUtil;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.InterceptorService;
import ortus.boxlang.runtime.types.Function;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.util.DateTimeHelper;
import ortus.boxlang.runtime.types.exceptions.AbortException;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.util.Timer;

/**
 * The ScheduledTask class is a {@link Runnable} that is used by the schedulers
 * to execute tasks
 * in a more human and fluent approach.
 *
 * A task can be represented either by a {@link DynamicObject} or a Java
 * {@link Callable} Lambda.
 *
 * You can use this class to create scheduled tasks in a human and friendly way!
 */
public class ScheduledTask implements Runnable {

	/**
	 * --------------------------------------------------------------------------
	 * Static Constants
	 * --------------------------------------------------------------------------
	 */

	/**
	 * --------------------------------------------------------------------------
	 * Private Properties
	 * --------------------------------------------------------------------------
	 */

	/**
	 * The human name of this task
	 */
	private String									name;

	/**
	 * The human group name of this task
	 */
	private String									group;

	/**
	 * The executor to use for this task
	 */
	private BoxExecutor								executor							= null;

	/**
	 * The task as a {@link DynamicObject} or a
	 * {@link java.util.concurrent.Callable} Lambda that will be executed by the
	 * task
	 * Must implement the run() method or use the {@code method} property
	 */
	private Object									task;

	/**
	 * The method to execute in the DynamicObject, by default it is run()
	 */
	private String									method								= "run";

	/**
	 * The delay or time to wait before we execute the task in the scheduler
	 */
	private long									initialDelay						= 0L;

	/**
	 * The time unit string used when there is a delay requested for the task
	 */
	private TimeUnit								initialDelayTimeUnit;

	/**
	 * A fixed time period of execution of the tasks in this schedule. It does not
	 * wait for tasks to finish,
	 * tasks are fired exactly at that time period.
	 */
	private long									period								= 0L;

	/**
	 * The delay to use when using scheduleWithFixedDelay(), so tasks execute after
	 * this delay once completed
	 */
	private long									spacedDelay							= 0L;

	/**
	 * The time unit used to schedule the task
	 */
	private TimeUnit								timeUnit							= TimeUnit.MILLISECONDS;

	/**
	 * A handy boolean that is set when the task is annually scheduled
	 */
	private Boolean									annually							= false;

	/**
	 * The month and day an annually scheduled task runs on, null if it is not annual. The task ticks daily and
	 * this date is the constraint: a fixed 365 day period drifts a day after every leap year and can never repeat Feb 29.
	 */
	private MonthDay								annualDate							= null;

	/**
	 * A handy boolean that disables the scheduling of this task
	 */
	private Boolean									disabled							= false;

	/**
	 * A lambda, that if registered, determines if this task will be sent for
	 * scheduling or not.
	 * It is both evaluated at scheduling and at runtime.
	 */
	private Predicate<ScheduledTask>				whenPredicate;

	/**
	 * Constraint of what day of the month we need to run on: 1-31
	 */
	private int										dayOfTheMonth						= 0;

	/**
	 * Constraint of what day of the week this runs on: 1-7
	 */
	private int										dayOfTheWeek						= 0;

	/**
	 * Constraint to run only on weekends
	 */
	private Boolean									weekends							= false;

	/**
	 * Constraint to run only on weekdays
	 */
	private Boolean									weekdays							= false;

	/**
	 * Constraint to run only on the first business day of the month
	 */
	private Boolean									firstBusinessDay					= false;

	/**
	 * Constraint to run only on the last business day of the month
	 */
	private Boolean									lastBusinessDay						= false;

	/**
	 * Whether this task takes part in cluster coordination.
	 * <p>
	 * This is a tri-state on purpose: {@code null} inherits the scheduler's own default,
	 * {@code scheduler.clusterTasks} (itself only meaningful on a node that is clustered), {@code true} opts
	 * the task in, and {@code false} opts a single task out of an otherwise clustered deployment. A task left
	 * with this set to {@code false} while other cluster settings remain in place is a normal configuration -
	 * those settings are simply dormant.
	 */
	private Boolean									cluster								= null;

	/**
	 * What to do when a previous occurrence of this task is still running.
	 * <p>
	 * {@code "skip"} (default) does not claim the next occurrence while one is live, matching today's
	 * behavior where a periodic task never runs concurrently with itself. {@code "run"} allows a long
	 * job to overlap its own next occurrence. {@code null} inherits the scheduler default.
	 * <p>
	 * This is enforced when a claim is arbitrated, so it governs a <b>clustered</b> task. An unclustered
	 * task never reaches that code and keeps its existing local dispatch, where a period makes runs
	 * serial - {@code overlap="run"} does not make an unclustered task overlap itself.
	 */
	private String									overlap								= null;

	/**
	 * By default tasks execute in an interval frequency which can cause tasks to
	 * stack if they take longer than their periods ( fire immediately after
	 * completion ).
	 * With this boolean flag turned on, the schedulers don't kick off the
	 * intervals until the tasks finish executing. Meaning no stacking.
	 */
	private Boolean									noOverlaps							= false;

	/**
	 * Used by first and last business day constraints to
	 * log the time of day for use in setNextRunTime()
	 */
	private String									taskTime							= "";

	/**
	 * Constraint of when the task can start execution.
	 */
	private LocalDateTime							startOnDateTime						= null;

	/**
	 * Constraint of when the task must not continue to execute
	 */
	private LocalDateTime							endOnDateTime						= null;

	/**
	 * Constraint to limit the task to run after a specified time of day.
	 */
	private String									startTime							= "";

	/**
	 * Constraint to limit the task to run before a specified time of day.
	 */
	private String									endTime								= "";

	/**
	 * The boolean value that lets us know if this task has been scheduled
	 */
	private Boolean									scheduled							= false;

	/**
	 * This task can be assigned to a task scheduler or be executed on its own at
	 * runtime
	 */
	private BaseScheduler							scheduler							= null;

	/**
	 * A struct for the task that can be used to store any metadata
	 */
	private IStruct									meta								= new Struct();

	/**
	 * The collection of stats for the task: { name, created, lastRun, nextRun,
	 * totalRuns, totalFailures, totalSuccess, lastResult, neverRun,
	 * lastExecutionTime }
	 */
	private IStruct									stats;

	/**
	 * The timezone this task runs under, by default we use the timezone defined in
	 * the schedulers
	 */
	private ZoneId									timezone							= ZoneId.systemDefault();

	/**
	 * The before task lambda
	 */
	private Consumer<ScheduledTask>					beforeTask;

	/**
	 * The after task lambda
	 */
	private BiConsumer<ScheduledTask, Optional<?>>	afterTask;

	/**
	 * The task success lambda
	 */
	private BiConsumer<ScheduledTask, Optional<?>>	onTaskSuccess;

	/**
	 * The task failure lambda
	 */
	private BiConsumer<ScheduledTask, Exception>	onTaskFailure;

	/**
	 * Logger
	 */
	private final Logger							logger;

	/**
	 * Whether this task still accepts new executions being scheduled.
	 * <p>
	 * Set to false when its scheduler starts shutting down, so nothing can slip a new execution into an
	 * executor that is being torn down.
	 */
	private volatile boolean						acceptingSubmissions				= true;

	/**
	 * How many executions of this task are in flight right now
	 */
	private final AtomicInteger						runningCount						= new AtomicInteger( 0 );

	/**
	 * The threads currently executing this task.
	 * <p>
	 * A shutdown must be able to interrupt exactly this task's runs. When the task runs on a shared
	 * executor it is not ours to shut down, so instead of reaching into the pool we interrupt the
	 * threads we started through this task.
	 */
	private final java.util.Set<Thread>				runningThreads						= java.util.concurrent.ConcurrentHashMap.newKeySet();

	/**
	 * A cron fire or periodic tick running at least this many seconds after it was due is logged as a warning
	 */
	private static final long						CRON_LATE_WARNING_SECONDS			= 2;

	/**
	 * Minimum time between late-fire warnings for the same task
	 */
	private static final long						CRON_LATE_WARNING_THROTTLE_MILLIS	= 60_000;

	/**
	 * When we last logged a late cron fire warning for this task
	 */
	private final AtomicLong						lastLateWarningMillis				= new AtomicLong( 0 );

	/**
	 * The instant the next periodic tick is due. Constraints (day of week, month, time windows, etc.) are judged against
	 * when a tick was due, not when it ran, so a tick that runs late (e.g. queued on a saturated executor) is never
	 * pushed across midnight or past a window edge and skipped. Null when the task was not started by an executor.
	 */
	private Instant									nextDueInstant						= null;

	/**
	 * The last time the cron gate was evaluated. Cron fire times after it are due. Reset when the task starts or
	 * while it is disabled, so a pause is never replayed as a missed fire. Null for tasks that are not cron based.
	 */
	private volatile Instant						cronCheckpoint						= null;

	/**
	 * The date/time the constraints are being judged against. Only set while a constraint check runs.
	 */
	private volatile LocalDateTime					constraintTime						= null;

	/**
	 * The cron fire instant matched by the most recent gate evaluation, or null.
	 * <p>
	 * A cron task's occurrence is the fire time it matched, not the poll slot that discovered it. If claim
	 * arbitration used the poll slot, two nodes whose polls were delayed by different amounts would compute
	 * different occurrence ids for the same fire and both run it. Consumed by the claim and cleared per tick.
	 */
	private volatile Instant						cronFireInstant						= null;

	/**
	 * BoxLang Timer utility
	 */
	private final Timer								timer								= new Timer();

	/**
	 * Interceptor Service
	 */
	private InterceptorService						interceptorService					= BoxRuntime.getInstance().getInterceptorService();

	/**
	 * The initial request context for this task
	 */
	private IBoxContext								taskContext;

	/**
	 * --------------------------------------------------------------------------
	 * Constructors
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Creates a new ScheduledTask with all appropriate properties
	 *
	 * @param name      The name of the task
	 * @param group     The group of the task
	 * @param executor  The executor we are bound to (Optional) can be null
	 * @param scheduler The scheduler we are bound to (Optional) can be null
	 */
	public ScheduledTask( String name, String group, BoxExecutor executor, BaseScheduler scheduler ) {
		// Seed it
		this.name		= name;
		this.group		= group;
		this.executor	= executor;
		this.scheduler	= scheduler;
		this.logger		= BoxRuntime.getInstance().getLoggingService().SCHEDULER_LOGGER;

		// Determine the context to use for this task
		// - If we have a scheduler, use the scheduler context
		// - If we have a request context on the ThreadLocal use that
		// - Else use the default runtime context
		if ( this.scheduler != null ) {
			this.taskContext = new ThreadBoxContext( this.scheduler.getContext() );
		} else if ( RequestBoxContext.getCurrent() != null ) {
			this.taskContext = new ThreadBoxContext( RequestBoxContext.getCurrent() );
		} else {
			this.taskContext = new ScriptingRequestBoxContext( BoxRuntime.getInstance().getRuntimeContext() );
		}

		// Init the stats
		this.stats = Struct.ofNonConcurrent(
		    // Save name just in case
		    "name", name,
		    // Save group just in case
		    "group", group,
		    // When task got created
		    "created", LocalDateTime.now(),
		    // The last execution run timestamp
		    "lastRun", null,
		    // The next execution run timestamp
		    "nextRun", null,
		    // Total runs
		    "totalRuns", new AtomicInteger( 0 ),
		    // Total failures
		    "totalFailures", new AtomicInteger( 0 ),
		    // Total successful task executions
		    "totalSuccess", new AtomicInteger( 0 ),
		    // How long the last execution took
		    "lastExecutionTime", new AtomicLong( 0 ),
		    // The latest result if any
		    "lastResult", Optional.empty(),
		    // If the task has never ran or not
		    "neverRun", true,
		    // Server Host
		    "inetHost", NetworkUtil.getLocalHostname(),
		    // Server IP
		    "localIp", NetworkUtil.getLocalIPAddress()
		);

		debugLog( "constructor", () -> Struct.ofNonConcurrent( "name", name, "group", group ) );
	}

	/**
	 * Creates a new ScheduledTask with a name and an empty group
	 *
	 * @param name The name of the task
	 */
	public ScheduledTask( String name ) {
		this( name, "", null, null );
	}

	/**
	 * Creates a new ScheduledTask with a name and a named group
	 *
	 * @param name  The name of the task
	 * @param group The group of the task
	 *
	 */
	public ScheduledTask( String name, String group ) {
		this( name, group, null, null );
	}

	/**
	 * Creates a new ScheduledTask with a name and the default "empty" group
	 *
	 * @param name     The name of the task
	 * @param executor The executor we are bound to
	 */
	public ScheduledTask( String name, BoxExecutor executor ) {
		this( name, "", executor, null );
	}

	/**
	 * Creates a new ScheduledTask with a name and the default "empty" group and a
	 * scheduler
	 *
	 * @param name      The name of the task
	 * @param scheduler The scheduler we are bound to
	 */
	public ScheduledTask( String name, BaseScheduler scheduler ) {
		this( name, "", null, scheduler );
	}

	/**
	 * --------------------------------------------------------------------------
	 * Startup and Runnable Proxy
	 * --------------------------------------------------------------------------
	 * These are the methods that are used to start the task and execute it.
	 */

	/**
	 * This method verifies if the running task is constrained to run on specific
	 * valid constraints:
	 *
	 * - when
	 * - dayOfTheMonth
	 * - dayOfTheWeek
	 * - firstBusinessDay
	 * - lastBusinessDay
	 * - weekdays
	 * - weekends
	 * - startOnDateTime
	 * - endOnDateTime
	 * - startTime and/or endTime
	 *
	 * This method is called by the `run()` method at runtime to determine if the
	 * task can be ran at that point in time
	 */

	/**
	 * This is the runnable proxy method that executes your code by the executors
	 */
	@Override
	public void run() {
		run( false );
	}

	/**
	 * This is a convenience method to execute the task manually if needed by
	 * forcing execution.
	 *
	 * @param force Whether to force execution or not. It ignores if the task is
	 *              disabled or constrained
	 */
	public void run( Boolean force ) {
		// The executor can still fire a fixed-rate tick after its scheduler has begun shutting down: the gate
		// closes the moment shutdown is signalled, but the pool is only shut down once the drain starts. Without
		// this check a periodic task keeps starting new occurrences during the drain - which is exactly the work
		// shutdown is trying to stop, and what made nodes in the soak appear to schedule tasks after shutdown.
		// A forced run is an explicit caller request (a manual run), so it is still honoured.
		if ( !Boolean.TRUE.equals( force ) && !this.acceptingSubmissions ) {
			debugLog( "run refused: its scheduler is shutting down" );
			return;
		}

		Thread current = Thread.currentThread();
		this.runningCount.incrementAndGet();
		// Registration, deregistration and interruption all take this lock. Deregistering on its own would leave a
		// window in which a run has finished but its worker thread is still registered: a shared executor can hand
		// that thread to another scheduler's task, and intervening here while it was busy would interrupt unrelated
		// work. While this lock is held the run cannot finish, so the thread it holds cannot be reused.
		synchronized ( this.runningThreads ) {
			this.runningThreads.add( current );
		}
		try {
			runInternal( force );
		} finally {
			synchronized ( this.runningThreads ) {
				this.runningThreads.remove( current );
			}
			this.runningCount.decrementAndGet();
		}
	}

	/**
	 * Stop accepting new executions for this task. Called when its scheduler begins shutting down.
	 *
	 * @return This task
	 */
	public ScheduledTask stopAcceptingSubmissions() {
		this.acceptingSubmissions = false;
		return this;
	}

	/**
	 * Start accepting new executions again. Called when its scheduler starts up.
	 *
	 * @return This task
	 */
	public ScheduledTask resumeAcceptingSubmissions() {
		this.acceptingSubmissions = true;
		return this;
	}

	/**
	 * Is this task still allowed to schedule new executions?
	 *
	 * @return true when new executions may be scheduled
	 */
	public boolean isAcceptingSubmissions() {
		return this.acceptingSubmissions;
	}

	/**
	 * Interrupt every run of this task that is currently executing.
	 * <p>
	 * This is what lets a shutdown enforce its timeout: a graceful shutdown waits for in-flight runs,
	 * and once the wait expires the runs are interrupted and given a further grace period before the
	 * executor is forced down. Interrupting per task is deliberate - the executor may be shared with
	 * other schedulers, whose runs must not be touched.
	 *
	 * @return The number of runs that were interrupted
	 */
	public int interruptRunningTasks() {
		int interrupted = 0;
		// Held while interrupting so that a run cannot deregister - and its worker thread cannot be handed to
		// another task - between the liveness check and the interrupt.
		synchronized ( this.runningThreads ) {
			for ( Thread thread : this.runningThreads ) {
				if ( thread.isAlive() ) {
					thread.interrupt();
					interrupted++;
				}
			}
		}
		if ( interrupted > 0 ) {
			logger.warn(
			    "Task [{}] was interrupted mid-run by shutdown after the graceful wait expired ({} run(s))",
			    this.name,
			    interrupted
			);
		}
		return interrupted;
	}

	/**
	 * Wait for this task's in-flight runs to finish, up to the given deadline.
	 *
	 * @param timeout The maximum time to wait
	 * @param unit    The time unit
	 *
	 * @return true when nothing is running any more, false when the wait timed out
	 */
	public boolean awaitRunning( long timeout, TimeUnit unit ) {
		long deadline = System.nanoTime() + unit.toNanos( timeout );
		while ( this.runningCount.get() > 0 ) {
			if ( System.nanoTime() >= deadline ) {
				return false;
			}
			try {
				Thread.sleep( 25 );
			} catch ( InterruptedException e ) {
				Thread.currentThread().interrupt();
				return this.runningCount.get() == 0;
			}
		}
		return true;
	}

	/**
	 * The number of executions of this task running right now
	 *
	 * @return The in-flight execution count
	 */
	public int getRunningCount() {
		return this.runningCount.get();
	}

	/**
	 * The actual task execution, see {@link #run(Boolean)}
	 *
	 * @param force Whether to force execution or not
	 */
	private void runInternal( Boolean force ) {

		debugLog( String.format( "run( force: %b )", force ) );
		// Measure this run locally rather than through the shared timer map: the same task can run
		// concurrently (overlap=run, or a manual run alongside a scheduled one), and two runs sharing
		// a millisecond-resolution label would collide in that map.
		long	runStartNanos	= System.nanoTime();

		// When this tick was due, null if forced or not started by an executor. Consumed first so every tick advances it.
		Instant	dueInstant		= force ? null : consumeDueInstant();
		if ( dueInstant != null ) {
			warnIfRanLate( dueInstant );
		}

		// If disabled or paused
		if ( !force && isDisabled() ) {
			// A disabled task is paused, not delayed: do not replay its cron fires when it is enabled again
			if ( this.cronCheckpoint != null ) {
				this.cronCheckpoint = Instant.now();
			}
			setNextRunTime();
			return;
		}

		// Check for constraints of execution
		if ( !force && ( dueInstant == null ? isConstrained() : isConstrained( dueLocalDateTime( dueInstant ) ) ) ) {
			setNextRunTime();
			return;
		}

		// Cluster coordination: claim this occurrence before running it. A forced (manual) run is not
		// claimed - "run now" is an operator action, not a scheduled occurrence.
		// A cron task claims the fire time it matched rather than the poll slot that found it; the value is
		// consumed here so a later tick can never inherit it.
		Instant claimAnchor = this.cronFireInstant != null ? this.cronFireInstant : dueInstant;
		this.cronFireInstant = null;

		TaskClusterClaim.Claim clusterClaim = null;
		if ( !force ) {
			try {
				clusterClaim = TaskClusterClaim.attempt( this, claimAnchor );
			} catch ( Throwable t ) {
				// A coordination-store failure must not escape. An exception thrown out of a periodic Runnable
				// cancels every future execution of the task, so one transient cache error would silently stop
				// this schedule for good. Skip the occurrence and let the next tick try again.
				logger.error(
				    "Task [{}] could not be claimed from the cluster and will be skipped for this occurrence: {}",
				    name,
				    t.getMessage(),
				    t
				);
				setNextRunTime();
				return;
			}
			if ( clusterClaim == null && TaskClusterClaim.isClustered( this ) ) {
				// Clustered, but another node owns this occurrence or it is already handled
				setNextRunTime();
				return;
			}
		}

		// Mark the task as it will run now for the first time
		this.stats.put( "neverRun", false );
		boolean		clusterRunFailed		= false;
		boolean		clusterRunInterrupted	= false;
		ClassLoader	oldClassLoader			= Thread.currentThread().getContextClassLoader();
		try {
			if ( clusterClaim != null ) {
				// Keep the claim alive for as long as the job runs, and detect a lost claim while it runs
				clusterClaim.startHeartbeat();
			}
			RequestBoxContext.setCurrent( this.taskContext );
			if ( this.taskContext.getRequestContext() != null ) {
				Thread.currentThread().setContextClassLoader( this.taskContext.getRequestContext().getRequestClassLoader() );
			} else {
				Thread.currentThread().setContextClassLoader( BoxRuntime.getInstance().getRuntimeLoader() );
			}

			// Before Interceptors : From global to local
			this.interceptorService.announce(
			    BoxEvent.SCHEDULER_BEFORE_ANY_TASK,
			    () -> Struct.ofNonConcurrent( Key.task, this )
			);
			if ( hasScheduler() ) {
				getScheduler().beforeAnyTask( this );
			}
			if ( beforeTask != null ) {
				beforeTask.accept( this );
			}

			// Execution by type
			switch ( task ) {
				case DynamicObject castedTask -> {
					Object	targetInstance	= castedTask.getTargetInstance();
					Object	result;
					// BoxLang classes/objects dispatch UDFs dynamically (this scope), not via JVM reflection
					if ( targetInstance instanceof IReferenceable referenceable ) {
						result = referenceable.dereferenceAndInvoke( this.taskContext, Key.of( method ), DynamicObject.EMPTY_ARGS, false );
					} else {
						result = castedTask.invoke( this.taskContext, method );
					}
					this.stats.put( "lastResult", Optional.ofNullable( result ) );
				}
				case Callable<?> castedTask -> {
					this.stats.put( "lastResult", Optional.ofNullable( castedTask.call() ) );
				}
				case Runnable castedTask -> {
					castedTask.run();
					this.stats.put( "lastResult", Optional.empty() );
				}
				case Function castedTask -> {
					Object result = castedTask.invoke(
					    Function.generateFunctionContext(
					        castedTask,
					        this.taskContext,
					        castedTask.getName(),
					        new Object[] {},
					        null,
					        null,
					        null
					    )
					);
					// Record it like the other kinds of task, or lastResult keeps the previous run's value
					this.stats.put( "lastResult", Optional.ofNullable( result ) );
				}
				default -> {
					throw new IllegalArgumentException( "Task is not a DynamicObject or a Callable or a Runnable" );
				}
			}

			// Get the last result
			var result = ( Optional<?> ) this.stats.get( "lastResult" );

			// After Interceptors : From local to global
			if ( afterTask != null ) {
				afterTask.accept( this, result );
			}
			if ( hasScheduler() ) {
				getScheduler().afterAnyTask( this, result );
			}
			this.interceptorService.announce(
			    BoxEvent.SCHEDULER_AFTER_ANY_TASK,
			    () -> Struct.ofNonConcurrent( Key.task, this, Key.result, result )
			);

			// Store successes and call success interceptor : From global to local
			( ( AtomicInteger ) this.stats.get( "totalSuccess" ) ).incrementAndGet();
			if ( onTaskSuccess != null ) {
				onTaskSuccess.accept( this, result );
			}
			if ( hasScheduler() ) {
				getScheduler().onAnyTaskSuccess( this, result );
			}
			this.interceptorService.announce(
			    BoxEvent.SCHEDULER_ON_ANY_TASK_SUCCESS,
			    () -> Struct.ofNonConcurrent( Key.task, this, Key.result, result )
			);

		} catch ( AbortException e ) {
			// Abort exceptions will be logged as successes since the user chose to interrupt the task
			var result = ( Optional<?> ) this.stats.get( "lastResult" );
			( ( AtomicInteger ) this.stats.get( "totalSuccess" ) ).incrementAndGet();
			if ( onTaskSuccess != null ) {
				onTaskSuccess.accept( this, result );
			}
			if ( hasScheduler() ) {
				getScheduler().onAnyTaskSuccess( this, result );
			}
			this.interceptorService.announce(
			    BoxEvent.SCHEDULER_ON_ANY_TASK_SUCCESS,
			    () -> Struct.ofNonConcurrent( Key.task, this, Key.result, result )
			);

		} catch ( Throwable t ) {
			Exception e = null;
			if ( t instanceof Exception exceptionObject ) {
				// A BoxLang task runs through a Java proxy that wraps what it throws: report the real exception
				e = BaseProxy.unwrap( exceptionObject );
			} else {
				e = new BoxRuntimeException( "A low level exception occurred when running the scheduled task: " + t.getMessage(), t );
			}

			clusterRunFailed		= true;
			clusterRunInterrupted	= isInterruption( t );
			final Exception exception = e;
			// store failures
			( ( AtomicInteger ) this.stats.get( "totalFailures" ) ).incrementAndGet();

			logger.error( "Error running task (" + name + ") failed: " + exception.getMessage(), exception );

			// Try to execute the error handlers. Try try try just in case.
			try {
				// Life Cycle onTaskFailure call : From global to local
				if ( onTaskFailure != null ) {
					onTaskFailure.accept( this, exception );
				}
				// If we have a scheduler attached, called the schedulers life-cycle
				if ( hasScheduler() ) {
					getScheduler().onAnyTaskError( this, exception );
				}
				this.interceptorService.announce(
				    BoxEvent.SCHEDULER_ON_ANY_TASK_ERROR,
				    () -> Struct.ofNonConcurrent( Key.task, this, Key.exception, exception ) );

				// After Tasks Interceptor with the exception as the last result : From global
				// to local
				if ( afterTask != null ) {
					afterTask.accept( this, Optional.of( exception ) );
				}
				if ( hasScheduler() ) {
					getScheduler().afterAnyTask( this, Optional.of( exception ) );
				}
				this.interceptorService.announce(
				    BoxEvent.SCHEDULER_AFTER_ANY_TASK,
				    () -> Struct.ofNonConcurrent( Key.task, this, Key.result, Optional.of( exception ) )
				);
			} catch ( Throwable afterException ) {
				// Log it, so it doesn't go to ether and executor doesn't die.
				logger.error( "Error running task " + name + " after/error handlers: " + afterException.getMessage(), afterException );
			}
		} finally {
			// Record the cluster outcome first, so the claim is released as soon as the job is done.
			// An interrupted run is recorded as abandoned rather than failed: the job did not finish,
			// so nobody may treat the occurrence as completed, and nobody may re-run it either.
			// Guarded on its own: this reads the coordination store, and a failure there must not skip the
			// local cleanup below (request context, class loader, JDBC connections).
			if ( clusterClaim != null ) {
				// A task that catches InterruptedException, restores the flag and returns normally was still cut
				// short by shutdown, so the thread's interrupt status counts as an interruption too.
				boolean	interrupted	= clusterRunInterrupted || Thread.currentThread().isInterrupted();
				// `interrupted` is its own status, not `abandoned`. The two mean different things:
				// interrupted - this node was told to stop and cut its own run short. A deliberate shutdown.
				// abandoned - the runner disappeared and a peer had to pronounce the run dead.
				// Collapsing them conflated an orderly shutdown with a crash in both the logs and the metrics.
				String	outcome		= interrupted ? "interrupted" : ( clusterRunFailed ? "failed" : "success" );
				try {
					clusterClaim.finish( outcome, null );
				} catch ( Throwable t ) {
					logger.error( "Task [{}] could not record its cluster outcome [{}]: {}", name, outcome, t.getMessage(), t );
				}
			}

			// Store finalization stats
			this.stats.put( "lastRun", getNow() );
			( ( AtomicLong ) this.stats.get( "lastExecutionTime" ) ).set( ( System.nanoTime() - runStartNanos ) / 1_000_000L );
			( ( AtomicInteger ) this.stats.get( "totalRuns" ) ).incrementAndGet();
			try {
				// Call internal cleanups event
				cleanupTaskRun();
				// set next run time based on timeUnit and period
				setNextRunTime();
				// This cleanup is done by the runtime once a thread is done processing a request
				RequestBoxContext.removeCurrent();
				Thread.currentThread().setContextClassLoader( oldClassLoader );
			} catch ( Throwable e ) {
				logger.error( "Error running task (" + name + ") finalization: " + e.getMessage(), e );
			}

			// Clean up an open connections from this run
			if ( this.taskContext instanceof IJDBCCapableContext jdbcContext ) {
				try {
					jdbcContext.shutdownConnections();
				} catch ( Throwable e ) {
					logger.error( "Error shutting down JDBC connections for task (" + name + "): " + e.getMessage(), e );
				}
			}
		}
	}

	/**
	 * Is this throwable an interruption, directly or anywhere in its cause chain? Used so a run cut
	 * short by shutdown is recorded as abandoned rather than failed.
	 *
	 * @param throwable The throwable to inspect
	 *
	 * @return true when an InterruptedException is involved
	 */
	private static boolean isInterruption( Throwable throwable ) {
		Throwable current = throwable;
		while ( current != null ) {
			if ( current instanceof InterruptedException ) {
				return true;
			}
			current = current.getCause();
		}
		return Thread.currentThread().isInterrupted();
	}

	/**
	 * Get the last result of the task
	 *
	 * @return The last result of the task as an Optional
	 */
	public Optional<?> getLastResult() {
		return ( Optional<?> ) this.stats.get( "lastResult" );
	}

	/**
	 * This method registers the task into the executor and sends it for execution
	 * and scheduling.
	 * This will not register the task for execution if the disabled flag or the
	 * constraints allow it.
	 *
	 * @return A ScheduledFuture from where you can monitor the task, an empty
	 *         ScheduledFuture if the task was not registered
	 */
	public ScheduledFuture<?> start() {
		// Once a shutdown has begun nothing may be submitted into a pool that is being torn down
		if ( !this.acceptingSubmissions ) {
			logger.warn( "Task [{}] refused to schedule: its scheduler is shutting down", this.name );
			return null;
		}

		// A task built straight off an executor (executor.newTask(...).start()) never passes through
		// BaseScheduler.startupTask(), which is where the cluster policy is enforced. Without this it would be
		// accepted here and only fail later, inside the claim path, where the error is logged and the occurrence
		// silently skipped.
		BaseScheduler.validateClusterPeriod( this, hasScheduler() ? getScheduler().getSchedulerName() : null );

		// If we have overlaps and the spaced delay is 0 then grab it from the period
		if ( this.noOverlaps && this.spacedDelay == 0 ) {
			this.spacedDelay = this.period;
		}

		// If this is an interval-based (every()) task with an explicit daily start time and no
		// initial delay was set some other way, align the first execution to the next period
		// boundary counted from that start time instead of firing immediately on registration.
		if ( this.period > 0 && this.initialDelay == 0 && this.startTime.length() > 0 ) {
			calculateStartTimeAlignedDelay();
		}

		// The delay has its own unit and the executor takes one unit for the delay and the period, so express all of
		// them in the finer of the two. Converting the delay to the period's unit, or dropping it, lost it whenever
		// the units differed (a one-off delay( 90, "seconds" ) ran at once).
		final TimeUnit	delayUnit		= this.initialDelayTimeUnit != null ? this.initialDelayTimeUnit : this.timeUnit;
		final TimeUnit	executorUnit	= delayUnit.toNanos( 1 ) <= this.timeUnit.toNanos( 1 ) ? delayUnit : this.timeUnit;
		final long		executorDelay	= executorUnit.convert( this.initialDelay, delayUnit );
		final long		executorPeriod	= executorUnit.convert( this.period, this.timeUnit );
		final long		executorSpaced	= executorUnit.convert( this.spacedDelay, this.timeUnit );

		// Remember when the first tick is due. Fixed-delay tasks have no backlog, so they are judged by the time they run.
		this.nextDueInstant = this.spacedDelay > 0
		    ? null
		    : Instant.now().plus( Duration.of( this.initialDelay, delayUnit.toChronoUnit() ) );

		// Starting (or restarting) a cron task begins a fresh window, downtime is not replayed as missed fires
		if ( this.cronCheckpoint != null ) {
			this.cronCheckpoint = Instant.now();
		}

		// Log it
		debugLog(
		    "start",
		    () -> Struct.ofNonConcurrent(
		        "initialDelay", this.initialDelay,
		        "delayTimeUnit", this.initialDelayTimeUnit,
		        "period", this.period,
		        "spacedDelay", this.spacedDelay,
		        "timeUnit", this.timeUnit,
		        "type", this.spacedDelay > 0 ? "scheduleWithFixedDelay"
		            : this.period > 0 ? "scheduleAtFixedRate" : "runOnce" ) );

		try {
			// Startup a spaced frequency task: no overlaps
			if ( this.spacedDelay > 0 ) {
				return getExecutor().scheduledExecutor().scheduleWithFixedDelay(
				    this,
				    executorDelay,
				    executorSpaced,
				    executorUnit );
			}

			// Startup a task with a frequency period
			if ( period > 0 ) {
				return getExecutor().scheduledExecutor().scheduleAtFixedRate(
				    this,
				    executorDelay,
				    executorPeriod,
				    executorUnit );
			}

			// Start off a one-off task
			return getExecutor().scheduledExecutor().schedule(
			    this,
			    executorDelay,
			    executorUnit );
		} finally {
			this.scheduled = true;
		}
	}

	/**
	 * --------------------------------------------------------------------------
	 * Life - Cycle Methods
	 * --------------------------------------------------------------------------
	 * You can register lambda callbacks to execute before and after the task is
	 * executed
	 * and also register a lambda to execute when the task is successful or fails.
	 */

	/**
	 * Store the closure to execute before the task is executed
	 *
	 * @param target The closure to execute
	 */
	public ScheduledTask before( Consumer<ScheduledTask> target ) {
		debugLog( "before" );
		beforeTask = target;
		return this;
	}

	/**
	 * Store the closure to execute after the task is executed
	 *
	 * @param target The closure to execute
	 */
	public ScheduledTask after( BiConsumer<ScheduledTask, Optional<?>> target ) {
		debugLog( "after" );
		afterTask = target;
		return this;
	}

	/**
	 * Store the closure to execute after the task is executed successfully
	 *
	 * @param target The closure to execute
	 */
	public ScheduledTask onSuccess( BiConsumer<ScheduledTask, Optional<?>> target ) {
		debugLog( "onSuccess" );
		onTaskSuccess = target;
		return this;
	}

	/**
	 * Store the closure to execute after the task is executed successfully
	 *
	 * @param target The closure to execute
	 */
	public ScheduledTask onFailure( BiConsumer<ScheduledTask, Exception> target ) {
		debugLog( "onFailure" );
		onTaskFailure = target;
		return this;
	}

	/**
	 * --------------------------------------------------------------------------
	 * Task Registration Methods
	 * --------------------------------------------------------------------------
	 * A task can be represented either by many approved types:
	 * - DynamicObject
	 * - Java Lambda (Callable, Runnable)
	 * - BoxLang Function
	 * - BoxLang Object + method
	 * Here is where you can register the task to be executed.
	 */

	/**
	 * This method is used to register the callable DynamicObject on this scheduled
	 * task.
	 *
	 * @param task The DynamicObject to register with a run() method
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask call( DynamicObject task ) {
		return call( task, "run" );
	}

	/**
	 * This method is used to register the callable DynamicObject/Callable lambda on
	 * this scheduled task.
	 *
	 * @param task   The DynamicObject/Functional Lambda to register
	 * @param method The method to execute in the DynamicObject/Functional Lambda,
	 *               by default it is run()
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask call( DynamicObject task, String method ) {
		debugLog( "call" );
		setTask( task );
		setMethod( method == null || method.isBlank() ? "run" : method );
		return this;
	}

	/**
	 * This method is used to register the callable Callable Lambda on this
	 * scheduled task.
	 *
	 * @param task The Callable Lambda to register
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask call( Callable<?> task ) {
		return call( task, null );
	}

	/**
	 * This method is used to register the Runnable Lambda on this scheduled task.
	 *
	 * @param task The {@link Runnable} Lambda to register
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask call( Runnable task ) {
		return call( task, null );
	}

	/**
	 * This method is used to register any executable as a scheduled task.
	 *
	 * @param task The object to register as an executable task
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask call( Object task ) {
		return call( task, null );
	}

	/**
	 * This method is used to register any object that is either:
	 * - DynamicObject
	 * - IReferenceable
	 * - Callable
	 * - Runnable
	 * as a scheduled task.
	 *
	 * @param task   The object to register as an executable task
	 * @param method The method to execute in the object, by default it is run()
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask call( Object task, String method ) {
		debugLog( "call" );

		// If the task is an IReferenceable then wrap them in a DynamicObject
		if ( task instanceof IReferenceable castedTask ) {
			task = DynamicObject.of( castedTask );
			setMethod( method == null ? "run" : method );
		} else if ( task instanceof Function func ) {
			task = func;
		}

		// Store them up!
		setTask( task );
		// setMethod( method == null ? "run" : method );

		return this;
	}

	/**
	 * --------------------------------------------------------------------------
	 * Restrictions and Constraints
	 * --------------------------------------------------------------------------
	 */

	/**
	 * This method verifies if the running task is constrained to run on specific
	 * valid constraints:
	 *
	 * - when
	 * - dayOfTheMonth
	 * - dayOfTheWeek
	 * - firstBusinessDay
	 * - lastBusinessDay
	 * - weekdays
	 * - weekends
	 * - startOnDateTime
	 * - endOnDateTime
	 * - startTime and/or endTime
	 *
	 * This method is called by the `run()` method at runtime to determine if the
	 * task can be ran at that point in time
	 */
	public boolean isConstrained() {
		return isConstrained( getNow() );
	}

	/**
	 * Same as {@link #isConstrained()}, but judges the constraints against the given date/time instead of now.
	 * The runtime passes the time a tick was due, so a tick that runs late is not skipped by crossing midnight
	 * or a time window.
	 *
	 * @param at The date/time to evaluate the constraints against
	 */
	public boolean isConstrained( LocalDateTime at ) {
		this.constraintTime = at;
		try {
			return checkConstraints();
		} finally {
			this.constraintTime = null;
		}
	}

	/**
	 * The date/time the constraints are being judged against: the tick's due time, or the matched cron fire time.
	 * Outside of a constraint check this is now.
	 *
	 * @return The constraint date/time
	 */
	public LocalDateTime getConstraintTime() {
		LocalDateTime time = this.constraintTime;
		return time != null ? time : getNow();
	}

	/**
	 * Sets the cron checkpoint. Used by tests.
	 */
	ScheduledTask setCronCheckpoint( Instant cronCheckpoint ) {
		this.cronCheckpoint = cronCheckpoint;
		return this;
	}

	private boolean checkConstraints() {
		debugLog( "isConstrained" );

		// When lambda that dictates if the task can be scheduled/ran: true => yes,
		// false => no
		if ( whenPredicate != null && whenPredicate.test( this ) == false ) {
			return true;
		}

		// The when predicate (e.g. the cron gate) can move the constraint time to the matched fire time
		LocalDateTime now = getConstraintTime();

		// Do we have a day of the month constraint? and the same as the running
		// date/time? Else skip it
		// If the day assigned is greater than the days in the month, then we clamp it
		// to the last day of the month, as the user intended to run it at the end of
		// the month
		if ( dayOfTheMonth > 0 &&
		    now.getDayOfMonth() != Math.min( dayOfTheMonth, DateTimeHelper.daysInMonth( now ) ) ) {
			return true;
		}

		// An annual task only runs on its own month and day. An exact match: a leap day never runs in other years
		if ( this.annualDate != null &&
		    ( now.getMonth() != this.annualDate.getMonth() || now.getDayOfMonth() != this.annualDate.getDayOfMonth() ) ) {
			return true;
		}

		// Do we have day of the week?
		if ( dayOfTheWeek > 0 &&
		    now.getDayOfWeek().getValue() != dayOfTheWeek ) {
			return true;
		}

		// Do we have a first business day constraint
		if ( firstBusinessDay &&
		    now.getDayOfMonth() != DateTimeHelper.getFirstBusinessDayOfTheMonth( "00:00", false, now ).getDayOfMonth() ) {
			return true;
		}

		// Do we have a last business day constraint
		if ( lastBusinessDay &&
		    now.getDayOfMonth() != DateTimeHelper.getLastBusinessDayOfTheMonth( "00:00", false, now ).getDayOfMonth() ) {
			return true;
		}

		// Do we have weekdays?
		if ( weekdays &&
		    now.getDayOfWeek().getValue() > 5 ) {
			return true;
		}

		// Do we have weekends?
		if ( weekends &&
		    now.getDayOfWeek().getValue() <= 5 ) {
			return true;
		}

		// Do we have a start on constraint
		if ( startOnDateTime != null &&
		    now.isBefore( startOnDateTime ) ) {
			return true;
		}

		// Do we have an end on constraint
		if ( endOnDateTime != null &&
		    now.isAfter( endOnDateTime ) ) {
			return true;
		}

		// Do we have we have a start time and / or end time constraint
		if ( startTime.length() > 0 || endTime.length() > 0 ) {
			// Build the window on the date being judged: `now` carries a time of day, so it must not be concatenated as is
			LocalDate		day				= now.toLocalDate();
			LocalDateTime	targetStartTime	= DateTimeHelper
			    .parse( day + "T" + ( startTime.length() > 0 ? startTime : "00:00:00" ) );
			LocalDateTime	targetEndTime	= DateTimeHelper
			    .parse( day + "T" + ( endTime.length() > 0 ? endTime : "23:59:59" ) );

			if ( now.isBefore( targetStartTime ) || now.isAfter( targetEndTime ) ) {
				return true;
			}
		}

		// Cluster coordination is deliberately NOT evaluated here. This method is a side-effect free
		// predicate, while claiming an occurrence writes records and waits through settle rounds. The
		// claim lives in runInternal(), after the constraints pass and before the job executes.

		return false;
	}

	/**
	 * Register a when lambda that will be executed to verify if the task can run.
	 * If the lambda returns true we execute it, else we don't.
	 *
	 * @param target The lambda to execute
	 */
	public ScheduledTask when( Predicate<ScheduledTask> target ) {
		debugLog( "when" );
		this.whenPredicate = target;
		return this;
	}

	/**
	 * Opt this task into cluster coordination: when the same scheduler configuration runs on every
	 * node of a cluster, the task will normally execute on one node per occurrence, spread across the
	 * nodes, instead of firing redundantly everywhere.
	 * <p>
	 * <b>Coordination is best effort.</b> The cache offers no atomic create, so two nodes racing for the same
	 * occurrence can, in a narrow window, both run it. A lost claim is detected and logged, but the duplicate's
	 * side effects cannot be undone - so a clustered task should be safe to run more than once.
	 * <p>
	 * This is the public switch for clustered coordination. It sets the task's participation to
	 * {@code true}; the deployment-wide {@code scheduler.clusterMode} decides how nodes coordinate (eager or
	 * balanced). See {@link TaskClusterClaim} for the protocol.
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask onOneServer() {
		debugLog( "onOneServer" );
		return setCluster( true );
	}

	/**
	 * Set when this task should start execution on. By default it starts
	 * automatically.
	 *
	 * @param date The date when this task should start execution on => yyyy-mm-dd
	 *             format is preferred.
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             00:00
	 */
	public ScheduledTask startOn( String date, String time ) {
		debugLog( "startOn", () -> Struct.ofNonConcurrent( "date", date, "time", time ) );

		this.startOnDateTime = DateTimeHelper.parse( date + "T" + time );

		return this;
	}

	/**
	 * Set when this task should start execution on. By default it starts
	 * automatically.
	 *
	 * @param date The date when this task should start execution on => yyyy-mm-dd
	 *             format is preferred.
	 */
	public ScheduledTask startOn( String date ) {
		return startOn( date, "00:00" );
	}

	/**
	 * Sets a daily start time restriction for this task.
	 *
	 * @param time The specific time using 24 hour format => HH:mm
	 *
	 * @throws InvalidAttributeValueException
	 */
	public ScheduledTask startOnTime( String time ) throws InvalidAttributeValueException {
		debugLog( "startOnTime" );
		// Validate time format
		String validated = DateTimeHelper.validateTime( time );
		validateTimeWindow( validated, this.endTime );
		this.startTime = validated;
		return this;
	}

	/**
	 * Set when this task should stop execution on. By default it never ends.
	 *
	 * @param date The date when this task should stop execution on => yyyy-mm-dd
	 *             format is preferred.
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             00:00
	 */
	public ScheduledTask endOn( String date, String time ) {
		debugLog( "endOn", () -> Struct.ofNonConcurrent( "date", date, "time", time ) );

		this.endOnDateTime = DateTimeHelper.parse( date + "T" + time );

		return this;
	}

	/**
	 * Set when this task should stop execution on. By default it never ends.
	 *
	 * @param date The date when this task should stop execution on => yyyy-mm-dd
	 *             format is preferred.
	 */
	public ScheduledTask endOn( String date ) {
		return endOn( date, "00:00" );
	}

	/**
	 * Sets a daily end time restriction for this task.
	 *
	 * @param time The specific time using 24 hour format => HH:mm
	 *
	 * @throws InvalidAttributeValueException
	 */
	public ScheduledTask endOnTime( String time ) throws InvalidAttributeValueException {
		debugLog( "endOnTime" );
		// Validate time format
		String validated = DateTimeHelper.validateTime( time );
		validateTimeWindow( this.startTime, validated );
		this.endTime = validated;
		return this;
	}

	/**
	 * A time window runs from its start to its end on the same day. A window that ends before it starts could never
	 * match, so the task would silently never run: reject it when it is configured.
	 *
	 * @param start The validated start time (HH:mm), empty if there is none
	 * @param end   The validated end time (HH:mm), empty if there is none
	 *
	 * @throws BoxRuntimeException If both times are set and the end is before the start
	 */
	private void validateTimeWindow( String start, String end ) {
		if ( start.isEmpty() || end.isEmpty() ) {
			return;
		}
		if ( java.time.LocalTime.parse( end ).isBefore( java.time.LocalTime.parse( start ) ) ) {
			throw new BoxRuntimeException(
			    "The start time [" + start + "] must be before the end time [" + end + "]. Overnight windows are not supported; use two tasks or cron()" );
		}
	}

	/**
	 * Sets a daily time range restriction where this task can run on.
	 *
	 * @param startTime The specific time using 24 hour format => HH:mm
	 * @param endTime   The specific time using 24 hour format => HH:mm
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask between( String startTime, String endTime ) throws InvalidAttributeValueException {
		debugLog( "between" );
		startOnTime( startTime );
		endOnTime( endTime );
		return this;
	}

	/**
	 * --------------------------------------------------------------------------
	 * Frequency Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Set an initial delay in the running of the task that will be registered with
	 * this schedule
	 *
	 * @param delay      The delay that will be used before executing the task
	 * @param timeUnit   The time unit to use, available units are: days, hours,
	 *                   microseconds, milliseconds, minutes, nanoseconds, and
	 *                   seconds. The
	 *                   default is milliseconds
	 * @param overwrites Boolean to overwrite delay and delayTimeUnit even if value
	 *                   is already set, this is helpful if the delay is set later
	 *                   in the
	 *                   chain when creating the task - defaults to false
	 */
	public ScheduledTask delay(
	    long delay,
	    TimeUnit timeUnit,
	    Boolean overwrites ) {

		debugLog(
		    "delay",
		    () -> Struct.ofNonConcurrent(
		        "delay", delay,
		        "timeUnit", timeUnit,
		        "overwrites", overwrites ) );

		if ( overwrites || this.initialDelay == 0 ) {
			this.initialDelay			= delay;
			this.initialDelayTimeUnit	= timeUnit;
		}

		if ( this.initialDelay > 0 ) {
			setFirstRunTime();
		}

		return this;
	}

	/**
	 * Alias with string time unit for BoxLang
	 *
	 * @param delay      The delay that will be used before executing the task
	 * @param timeUnit   The time unit to use, available units are: days, hours,
	 *                   microseconds, milliseconds, minutes, nanoseconds, and
	 *                   seconds. The default is milliseconds
	 * @param overwrites Boolean to overwrite delay and delayTimeUnit even if value is already set, this is helpful if the delay is set later in the chain when creating the task - defaults to false
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask delay(
	    long delay,
	    String timeUnit,
	    Boolean overwrites ) {
		return delay( delay, DateTimeHelper.parseTimeUnit( timeUnit ), overwrites );
	}

	/**
	 * Set an initial delay in the running of the task that will be registered with
	 * this schedule in milliseconds
	 *
	 * @param delay    The delay that will be used before executing the task
	 * @param timeunit The time unit to use, available units are: days, hours,
	 *                 microseconds, milliseconds, minutes, nanoseconds, and
	 *                 seconds. The default
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask delay( long delay, TimeUnit timeunit ) {
		return delay( delay, timeunit, false );
	}

	/**
	 * BoxLang proxy
	 *
	 * @param delay    The delay that will be used before executing the task
	 * @param timeunit The time unit to use, available units are: days, hours,
	 *                 microseconds, milliseconds, minutes, nanoseconds, and
	 *                 seconds. The default
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask delay( long delay, String timeunit ) {
		return delay( delay, DateTimeHelper.parseTimeUnit( timeunit ), false );
	}

	/**
	 * Set an initial delay in the running of the task that will be registered with
	 * this schedule in milliseconds
	 *
	 * @param delay The delay that will be used before executing the task
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask delay( long delay ) {
		return delay( delay, TimeUnit.MILLISECONDS, false );
	}

	/**
	 * Run the task every custom spaced delay of execution, meaning no overlaps
	 *
	 * @param spacedDelay The delay that will be used before executing the task with
	 *                    no overlaps
	 * @param timeUnit    The time unit to use, available units are: days, hours,
	 *                    microseconds, milliseconds, minutes, nanoseconds, and
	 *                    seconds.
	 *                    The default is milliseconds
	 */
	public ScheduledTask spacedDelay( long spacedDelay, TimeUnit timeUnit ) {
		debugLog(
		    "spacedDelay",
		    () -> Struct.ofNonConcurrent( "spacedDelay", spacedDelay, "timeUnit", timeUnit ) );
		this.spacedDelay	= spacedDelay;
		this.timeUnit		= timeUnit;
		return this;
	}

	public ScheduledTask spacedDelay( long spacedDelay ) {
		return spacedDelay( spacedDelay, TimeUnit.MILLISECONDS );
	}

	/**
	 * Calling this method prevents task frequencies to overlap. By default all
	 * tasks are executed with an
	 * interval but could potentially overlap if they take longer to execute than
	 * the period.
	 */
	public ScheduledTask withNoOverlaps() {
		debugLog( "withNoOverlaps" );
		this.noOverlaps = true;
		return this;
	}

	/**
	 * BoxLang proxy
	 *
	 * @param period   The period of execution
	 * @param timeUnit The time unit to use, available units are: days, hours,
	 *                 microseconds, milliseconds, minutes, nanoseconds, and
	 *                 seconds. The default
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask every( Double period, String timeUnit ) {
		return every( period.longValue(), DateTimeHelper.parseTimeUnit( timeUnit ) );
	}

	/**
	 * Run the task every custom period of execution
	 *
	 * @param period   The period of execution
	 * @param timeUnit The time unit to use, available units are: days, hours,
	 *                 microseconds, milliseconds, minutes, nanoseconds, and
	 *                 seconds. The default
	 *                 is milliseconds
	 */
	public ScheduledTask every( long period, TimeUnit timeUnit ) {
		debugLog( "every", () -> Struct.ofNonConcurrent( "period", period, "timeUnit", timeUnit ) );

		// A period of zero or less used to be accepted and the task silently ran once
		if ( period <= 0 ) {
			throw new BoxRuntimeException( "every() needs a period greater than zero, but was given [" + period + "]" );
		}

		this.period		= period;
		this.timeUnit	= timeUnit;

		setFirstRunTime();

		return this;
	}

	/**
	 * Run the task every custom period of execution
	 * The default time unit is milliseconds
	 *
	 * @param period The period of execution
	 */
	public ScheduledTask every( long period ) {
		return every( period, TimeUnit.MILLISECONDS );
	}

	/**
	 * Run the task every second from the time it get's scheduled
	 */
	public ScheduledTask everySecond() {
		debugLog( "everySecond" );
		return every( 1, TimeUnit.SECONDS );
	}

	/**
	 * Run the task every minute from the time it get's scheduled
	 */
	public ScheduledTask everyMinute() {
		debugLog( "everyMinute" );
		return every( 1, TimeUnit.MINUTES );
	}

	/**
	 * Run the task every hour from the time it get's scheduled
	 */
	public ScheduledTask everyHour() {
		debugLog( "everyHour" );
		return every( 1, TimeUnit.HOURS );
	}

	/**
	 * Set the period to be hourly at a specific minute mark and 00 seconds
	 *
	 * @param minutes The minutes past the hour mark
	 */
	public ScheduledTask everyHourAt( int minutes ) {
		debugLog( "everyHourAt", () -> Struct.ofNonConcurrent( "minutes", minutes ) );

		// Get times
		var	now		= getNow();
		var	nextRun	= now.withMinute( minutes ).withSecond( 0 );

		// If we passed it, then move to the next hour
		if ( now.compareTo( nextRun ) > 0 ) {
			nextRun = nextRun.plusHours( 1 );
		}

		// Set the initial delay, period, and time unit
		setInitialDelayPeriodAndTimeUnit( now, nextRun, TimeUnit.HOURS, 1 );

		return this;
	}

	/**
	 * Daily task that runs at midnight
	 *
	 * @throws InvalidAttributeValueException
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask everyDay() throws InvalidAttributeValueException {
		debugLog( "everyDay" );
		return everyDayAt( "00:00" );
	}

	/**
	 * Run the task daily with a specific time in 24 hour format: HH:mm
	 * We will always add 0 seconds for you.
	 *
	 * @param time The specific time using 24 hour format => HH:mm
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask everyDayAt( String time ) throws InvalidAttributeValueException {
		debugLog( "everyDayAt", () -> Struct.ofNonConcurrent( "time", time ) );

		// Validate time format
		String	validatedTime	= DateTimeHelper.validateTime( time );

		// Get times
		var		now				= getNow();
		var		nextRun			= now
		    .withHour( Integer.parseInt( validatedTime.split( ":" )[ 0 ] ) )
		    .withMinute( Integer.parseInt( validatedTime.split( ":" )[ 1 ] ) )
		    .withSecond( 0 );

		// If we passed it, then move to the next day
		if ( now.compareTo( nextRun ) > 0 ) {
			nextRun = nextRun.plusDays( 1 );
		}

		// Set the initial delay, period, and time unit
		setInitialDelayPeriodAndTimeUnit( now, nextRun );

		return this;
	}

	/**
	 * Run the every Sunday at midnight
	 *
	 * @return The ScheduledTask instance
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask everyWeek() throws InvalidAttributeValueException {
		return everyWeekOn( 7 );
	}

	/**
	 * Run the task weekly on the given day of the week at midnight
	 *
	 * @param dayOfWeek The day of the week from 1 (Monday) -> 7 (Sunday)
	 *
	 * @return The ScheduledTask instance
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask everyWeekOn( int dayOfWeek ) throws InvalidAttributeValueException {
		return everyWeekOn( dayOfWeek, "00:00" );
	}

	/**
	 * Run the task weekly on the given day of the week and time
	 *
	 * @param dayOfWeek The day of the week from 1 (Monday) -> 7 (Sunday)
	 * @param time      The specific time using 24 hour format => HH:mm, defaults to
	 *                  midnight
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask everyWeekOn( int dayOfWeek, String time ) throws InvalidAttributeValueException {
		debugLog( "everyWeekOn", () -> Struct.ofNonConcurrent( "dayOfWeek", dayOfWeek, "time", time ) );

		// Validate time format
		String	validatedTime	= DateTimeHelper.validateTime( time );

		// Get times
		var		now				= getNow();
		var		nextRun			= now
		    // Given day
		    .with( ChronoField.DAY_OF_WEEK, dayOfWeek )
		    // Given time
		    .withHour( Integer.parseInt( validatedTime.split( ":" )[ 0 ] ) )
		    .withMinute( Integer.parseInt( validatedTime.split( ":" )[ 1 ] ) )
		    .withSecond( 0 );

		// If we passed it, then move to the next week
		if ( now.compareTo( nextRun ) > 0 ) {
			nextRun = nextRun.plusWeeks( 1 );
		}

		// Set the initial delay, period, and time unit
		setInitialDelayPeriodAndTimeUnit( now, nextRun, TimeUnit.DAYS, 7 );

		// set constraints
		this.dayOfTheWeek = dayOfWeek;

		return this;
	}

	/**
	 * Run the task on the first day of every month at midnight
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask everyMonth() throws InvalidAttributeValueException {
		debugLog( "everyMonth" );
		return everyMonthOn( 1 );
	}

	/**
	 * Run the task every month on a specific day at midnight
	 *
	 * @param day Which day of the month
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask everyMonthOn( int day ) throws InvalidAttributeValueException {
		return everyMonthOn( day, "00:00" );
	}

	/**
	 * Run the task every month on a specific day and time
	 *
	 * @param day  Which day of the month
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             midnight
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask everyMonthOn( int day, String time ) throws InvalidAttributeValueException {
		debugLog( "everyMonthOn", () -> Struct.ofNonConcurrent( "day", day, "time", time ) );

		// Validate time format
		String	validatedTime	= DateTimeHelper.validateTime( time );

		// Get times
		var		now				= getNow();
		var		nextRun			= now
		    // First day of the month
		    .with( ChronoField.DAY_OF_MONTH, day )
		    // Specific Time
		    .withHour( Integer.parseInt( validatedTime.split( ":" )[ 0 ] ) )
		    .withMinute( Integer.parseInt( validatedTime.split( ":" )[ 1 ] ) )
		    .withSecond( 0 );

		// If we passed it, then move to the next month
		if ( now.compareTo( nextRun ) > 0 ) {
			nextRun = nextRun.plusMonths( 1 );
		}

		// Set the initial delay, period, and time unit
		setInitialDelayPeriodAndTimeUnit( now, nextRun );

		// Set constraints
		this.dayOfTheMonth	= day;
		this.taskTime		= validatedTime;

		return this;
	}

	/**
	 * Run the task on the first Monday of every month at midnight
	 *
	 * @throws InvalidAttributeValueException
	 */
	public ScheduledTask onFirstBusinessDayOfTheMonth() throws InvalidAttributeValueException {
		return onFirstBusinessDayOfTheMonth( "00:00" );
	}

	/**
	 * Run the task on the first Monday of every month
	 *
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             midnight
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask onFirstBusinessDayOfTheMonth( String time ) throws InvalidAttributeValueException {
		debugLog( "onFirstBusinessDayOfTheMonth", () -> Struct.ofNonConcurrent( "time", time ) );

		// Validate time format
		String	validatedTime	= DateTimeHelper.validateTime( time );

		// Get times
		var		now				= getNow();
		var		nextRun			= DateTimeHelper.getFirstBusinessDayOfTheMonth( validatedTime, false, getTimezone() );

		// If we passed it, then move to the first business day of next month
		if ( now.compareTo( nextRun ) > 0 ) {
			nextRun = DateTimeHelper.getFirstBusinessDayOfTheMonth( validatedTime, true, getTimezone() );
		}

		// Set the initial delay, period, and time unit
		setInitialDelayPeriodAndTimeUnit( now, nextRun );

		// Set constraints
		this.firstBusinessDay	= true;
		this.taskTime			= validatedTime;

		return this;
	}

	/**
	 * Run the task on the last business day of the month at midnight
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask onLastBusinessDayOfTheMonth() throws InvalidAttributeValueException {
		return onLastBusinessDayOfTheMonth( "00:00" );
	}

	/**
	 * Run the task on the last business day of the month
	 *
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             midnight
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask onLastBusinessDayOfTheMonth( String time ) throws InvalidAttributeValueException {
		debugLog( "onLastBusinessDayOfTheMonth", () -> Struct.ofNonConcurrent( "time", time ) );

		// Validate time format
		String	validatedTime	= DateTimeHelper.validateTime( time );

		// Get times
		var		now				= getNow();
		var		nextRun			= DateTimeHelper.getLastBusinessDayOfTheMonth( validatedTime, false, getTimezone() );

		// If we passed it, then move to the last business day of next month
		if ( now.compareTo( nextRun ) > 0 ) {
			nextRun = DateTimeHelper.getLastBusinessDayOfTheMonth( validatedTime, true, getTimezone() );
		}

		// Set the initial delay, period, and time unit
		setInitialDelayPeriodAndTimeUnit( now, nextRun );

		// Set constraints
		this.lastBusinessDay	= true;
		this.taskTime			= validatedTime;

		return this;
	}

	/**
	 * Run the task on the first day of the year at midnight
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask everyYear() throws InvalidAttributeValueException {
		debugLog( "everyYear" );
		return everyYearOn( 1, 1, "00:00" );
	}

	/**
	 * Set the period to be weekly at a specific time at a specific day of the week
	 *
	 * @param month The month in numeric format 1-12
	 * @param day   Which day of the month
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask everyYearOn( int month, int day ) throws InvalidAttributeValueException {
		return everyYearOn( month, day, "00:00" );
	}

	/**
	 * Set the period to be weekly at a specific time at a specific day of the week
	 *
	 * @param month The month in numeric format 1-12
	 * @param day   Which day of the month
	 * @param time  The specific time using 24 hour format => HH:mm, defaults to
	 *              00:00
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask everyYearOn( int month, int day, String time ) throws InvalidAttributeValueException {
		debugLog( "everyYearOn", () -> Struct.ofNonConcurrent( "month", month, "day", day, "time", time ) );

		// Validate time format
		String validatedTime = DateTimeHelper.validateTime( time );

		// Validate the date. Feb 29 is valid: it runs on leap years only
		if ( month < 1 || month > 12 ) {
			throw new BoxRuntimeException( "Invalid month [" + month + "] for everyYearOn(). The month must be between 1 and 12" );
		}
		if ( day < 1 || day > Month.of( month ).maxLength() ) {
			throw new BoxRuntimeException(
			    "Invalid day [" + day + "] for month [" + month + "] in everyYearOn(). That month has at most " + Month.of( month ).maxLength() + " days" );
		}
		MonthDay		date	= MonthDay.of( month, day );
		int				hour	= Integer.parseInt( validatedTime.split( ":" )[ 0 ] );
		int				minute	= Integer.parseInt( validatedTime.split( ":" )[ 1 ] );

		// The first run is the next year the date exists in at that time. A leap day waits for a leap year,
		// which can be eight years away over a non leap century year
		LocalDateTime	now		= getNow();
		LocalDateTime	nextRun	= null;
		for ( int year = now.getYear(); nextRun == null && year <= now.getYear() + 8; year++ ) {
			if ( date.isValidYear( year ) ) {
				LocalDateTime candidate = date.atYear( year ).atTime( hour, minute );
				if ( !candidate.isBefore( now ) ) {
					nextRun = candidate;
				}
			}
		}

		// Tick daily, the date constraint picks the day. Set the initial delay, period, and time unit
		setInitialDelayPeriodAndTimeUnit( now, nextRun, TimeUnit.DAYS, 1 );
		// Set constraints
		this.annually	= true;
		this.annualDate	= date;
		this.taskTime	= validatedTime;

		return this;
	}

	/**
	 * Schedule this task using a cron expression.
	 * Supports both 5-field Unix (min hour dom mon dow) and 6-field Quartz (sec min hour dom mon dow) formats.
	 *
	 * @param expression The cron expression string
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask cron( String expression ) {
		debugLog( "cron", () -> Struct.ofNonConcurrent( "expression", expression ) );

		ortus.boxlang.runtime.async.CronExpression	cronExpr		= ortus.boxlang.runtime.async.CronExpression.parse( expression );

		// Poll every 1 s for second-level crons, every 60 s (1 min) for minute-level crons.
		// Both use SECONDS so the when-predicate is evaluated at the correct granularity.
		long										pollPeriod		= cronExpr.isSecondsField() ? 1L : 60L;
		TimeUnit									pollUnit		= TimeUnit.SECONDS;
		long										initialDelayMs	= cronExpr.nextFireDelayMillis( this.getTimezone() );

		// Track when the cron gate was last evaluated, so a tick that runs late (e.g. queued behind other tasks on a
		// saturated executor) still fires for the cron time it has already passed, instead of being silently skipped.
		this.cronCheckpoint = Instant.now();

		this.setMetaKey( "cronExpression", expression );
		this.delay( initialDelayMs, TimeUnit.MILLISECONDS )
		    .every( pollPeriod, pollUnit )
		    .when( task -> task.isCronDue( cronExpr, pollPeriod ) );

		return this;
	}

	/**
	 * Decides if a cron-scheduled tick should run. It fires if any cron fire time falls between the previous evaluation
	 * and now, so late ticks still run. Several fire times missed in one window collapse into a single run.
	 *
	 * @param cron        The cron expression
	 * @param pollSeconds The polling period in seconds
	 *
	 * @return true if the task is due
	 */
	private boolean isCronDue( ortus.boxlang.runtime.async.CronExpression cron, long pollSeconds ) {
		Instant			nowInstant	= Instant.now();
		LocalDateTime	now			= LocalDateTime.ofInstant( nowInstant, getTimezone() );
		LocalDateTime	start		= LocalDateTime.ofInstant( this.cronCheckpoint == null ? nowInstant : this.cronCheckpoint, getTimezone() );

		// One clock read for both the checkpoint and the window end, so a fire on the boundary is never counted twice
		this.cronCheckpoint = nowInstant;

		// The wall clock moved backwards (e.g. a DST change): evaluate just the last poll period, like a plain wall-clock match
		if ( !start.isBefore( now ) ) {
			start = now.minusSeconds( pollSeconds );
		}

		var window = cron.fireTimesBetween( start, now );
		if ( window.isEmpty() ) {
			return false;
		}

		// Judge the calendar constraints and exclusions against the matched fire time, not the polling slot that found it
		this.constraintTime		= window.get().last();
		// Remember it for claim arbitration: the occurrence this tick represents is that fire, not this poll
		this.cronFireInstant	= window.get().last().atZone( getTimezone() ).toInstant();
		warnIfLate( cron, window.get(), now );
		return true;
	}

	/**
	 * Logs a warning when a cron fire ran noticeably late or fire times were collapsed, with a hint to
	 * increase the executor's threads when it is saturated. Throttled per task so a busy pool does not flood the log.
	 */
	private void warnIfLate( ortus.boxlang.runtime.async.CronExpression cron, ortus.boxlang.runtime.async.CronExpression.FireWindow window,
	    LocalDateTime now ) {
		long lateSeconds = Duration.between( window.last(), now ).getSeconds();
		if ( lateSeconds < CRON_LATE_WARNING_SECONDS && window.count() == 1 ) {
			return;
		}

		StringBuilder message = new StringBuilder()
		    .append( "Scheduled task [" ).append( this.name ).append( "] with cron [" ).append( cron.getExpression() )
		    .append( "] ran " ).append( lateSeconds ).append( "s late (due " ).append( window.last() )
		    .append( ", ran " ).append( now ).append( ")." );
		if ( window.count() > 1 ) {
			message.append( " " ).append( window.count() ).append( " due times were collapsed into a single run." );
		}
		logLateWarning( message );
	}

	/**
	 * Logs a warning when a periodic tick ran noticeably after the time it was due.
	 *
	 * @param dueInstant The instant the tick was due
	 */
	private void warnIfRanLate( Instant dueInstant ) {
		long lateSeconds = Duration.between( dueInstant, Instant.now() ).getSeconds();
		if ( lateSeconds >= CRON_LATE_WARNING_SECONDS ) {
			logLateWarning( new StringBuilder()
			    .append( "Scheduled task [" ).append( this.name ).append( "] ran " ).append( lateSeconds )
			    .append( "s late (due " ).append( dueLocalDateTime( dueInstant ) ).append( ")." ) );
		}
	}

	/**
	 * Logs a late-run warning, with a hint to increase the executor's threads when it is saturated.
	 * Throttled per task so a busy pool does not flood the log.
	 *
	 * @param message The warning message
	 */
	private void logLateWarning( StringBuilder message ) {
		long	nowMillis	= System.currentTimeMillis();
		long	lastWarned	= this.lastLateWarningMillis.get();
		if ( nowMillis - lastWarned < CRON_LATE_WARNING_THROTTLE_MILLIS
		    || !this.lastLateWarningMillis.compareAndSet( lastWarned, nowMillis ) ) {
			return;
		}

		try {
			BoxExecutor	exec		= getExecutor();
			int			poolSize	= exec.getPoolSize();
			int			active		= exec.getActiveCount();
			int			queued		= exec.getQueue() == null ? 0 : exec.getQueue().size();
			if ( queued > 0 || ( poolSize > 0 && active >= poolSize ) ) {
				message.append( " Executor [" ).append( exec.name() ).append( "] is saturated (" )
				    .append( active ).append( " of " ).append( poolSize ).append( " threads busy, " )
				    .append( queued ).append( " queued). Consider increasing its thread count to at least " )
				    .append( poolSize + queued ).append( "." );
				if ( this.scheduler != null ) {
					message.append( " The pool size comes from the [" )
					    .append( BoxRuntime.getInstance().getConfiguration().scheduler.executor )
					    .append( "] executor's threads setting in boxlang.json (scheduler [" )
					    .append( this.scheduler.getSchedulerName() )
					    .append( "], executor [" ).append( exec.name() ).append( "])." );
				}
			}
		} catch ( Exception e ) {
			// The executor details are only a diagnostic hint, never fail the run because of them
		}

		this.logger.warn( message.toString() );
	}

	/**
	 * Returns the instant the current periodic tick was due and advances to the next one.
	 * Executors run a fixed-rate task's ticks in order, so each run consumes exactly one due slot.
	 *
	 * @return The due instant, or null if this task was not started by an executor or has no schedule slots
	 */
	synchronized Instant consumeDueInstant() {
		Instant due = this.nextDueInstant;
		if ( due == null ) {
			return null;
		}
		this.nextDueInstant = this.period > 0 && this.spacedDelay <= 0
		    ? due.plus( Duration.of( this.period, this.timeUnit.toChronoUnit() ) )
		    : null;
		return due;
	}

	/**
	 * Sets when the next tick is due. Used by tests.
	 */
	synchronized ScheduledTask setNextDueInstant( Instant nextDueInstant ) {
		this.nextDueInstant = nextDueInstant;
		return this;
	}

	/**
	 * Converts a tick's due instant to a local date/time in the task's timezone. A due time can never be
	 * in the future, so one that is (e.g. the executor ran a tick early) is clamped to now.
	 */
	private LocalDateTime dueLocalDateTime( Instant dueInstant ) {
		Instant now = Instant.now();
		return LocalDateTime.ofInstant( dueInstant.isAfter( now ) ? now : dueInstant, getTimezone() );
	}

	/**
	 * Run the task on saturday and sundays at midnight
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask onWeekends() throws InvalidAttributeValueException {
		return onWeekends( "00:00" );
	}

	/**
	 * Run the task on saturday and sundays
	 *
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             00:00
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask onWeekends( String time ) throws InvalidAttributeValueException {
		debugLog( "onWeekends", () -> Struct.ofNonConcurrent( "time", time ) );

		// Validate time format
		String	validatedTime	= DateTimeHelper.validateTime( time );

		// Get times
		var		now				= getNow();
		var		nextRun			= now
		    .withHour( Integer.parseInt( validatedTime.split( ":" )[ 0 ] ) )
		    .withMinute( Integer.parseInt( validatedTime.split( ":" )[ 1 ] ) )
		    .withSecond( 0 );

		// If we passed it, then move to the next day
		if ( now.compareTo( nextRun ) > 0 ) {
			nextRun = nextRun.plusDays( 1 );
		}

		// Set the initial delay, period, and time unit
		setInitialDelayPeriodAndTimeUnit( now, nextRun );

		// Set constraints
		this.weekends	= true;
		this.weekdays	= false;

		return this;
	}

	/**
	 * Set the period to be from Monday - Friday at midnight
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask onWeekdays() throws InvalidAttributeValueException {
		return onWeekdays( "00:00" );
	}

	/**
	 * Set the period to be from Monday - Friday
	 *
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             00:00
	 *
	 * @throws InvalidAttributeValueException When the time format is invalid
	 */
	public ScheduledTask onWeekdays( String time ) throws InvalidAttributeValueException {
		debugLog( "onWeekdays", () -> Struct.ofNonConcurrent( "time", time ) );

		// Validate time format
		String	validatedTime	= DateTimeHelper.validateTime( time );

		// Get times
		var		now				= getNow();
		var		nextRun			= now
		    .withHour( Integer.parseInt( validatedTime.split( ":" )[ 0 ] ) )
		    .withMinute( Integer.parseInt( validatedTime.split( ":" )[ 1 ] ) )
		    .withSecond( 0 );

		// If we passed it, then move to the next day
		if ( now.compareTo( nextRun ) > 0 ) {
			nextRun = nextRun.plusDays( 1 );
		}

		// Set the initial delay, period, and time unit
		setInitialDelayPeriodAndTimeUnit( now, nextRun );

		// Set constraints
		this.weekdays	= true;
		this.weekends	= false;

		return this;
	}

	/**
	 * Set the period to be on Mondays
	 *
	 * @throws InvalidAttributeValueException
	 */
	public ScheduledTask onMondays() throws InvalidAttributeValueException {
		return everyWeekOn( 1 );
	}

	/**
	 * Set the period to be on Mondays
	 *
	 * @throws InvalidAttributeValueException
	 *
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             00:00
	 */
	public ScheduledTask onMondays( String time ) throws InvalidAttributeValueException {
		debugLog( "onMondays", () -> Struct.ofNonConcurrent( "time", time ) );
		return everyWeekOn( 1, time );
	}

	/**
	 * Set the period to be on Tuesdays
	 */
	public ScheduledTask onTuesdays() throws InvalidAttributeValueException {
		return everyWeekOn( 2 );
	}

	/**
	 * Set the period to be on Tuesdays
	 *
	 * @throws InvalidAttributeValueException
	 *
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             00:00
	 */
	public ScheduledTask onTuesdays( String time ) throws InvalidAttributeValueException {
		debugLog( "onTuesdays", () -> Struct.ofNonConcurrent( "time", time ) );
		return everyWeekOn( 2, time );
	}

	/**
	 * Set the period to be on Wednesdays
	 *
	 * @throws InvalidAttributeValueException
	 */
	public ScheduledTask onWednesdays() throws InvalidAttributeValueException {
		return everyWeekOn( 3 );
	}

	/**
	 * Set the period to be on Wednesdays
	 *
	 * @throws InvalidAttributeValueException
	 *
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             00:00
	 */
	public ScheduledTask onWednesdays( String time ) throws InvalidAttributeValueException {
		debugLog( "onWednesdays", () -> Struct.ofNonConcurrent( "time", time ) );
		return everyWeekOn( 3, time );
	}

	/**
	 * Set the period to be on Thursdays
	 *
	 * @throws InvalidAttributeValueException
	 */
	public ScheduledTask onThursdays() throws InvalidAttributeValueException {
		return everyWeekOn( 4 );
	}

	/**
	 * Set the period to be on Thursdays
	 *
	 * @throws InvalidAttributeValueException
	 *
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             00:00
	 */
	public ScheduledTask onThursdays( String time ) throws InvalidAttributeValueException {
		debugLog( "onThursdays", () -> Struct.ofNonConcurrent( "time", time ) );
		return everyWeekOn( 4, time );
	}

	/**
	 * Set the period to be on Fridays
	 *
	 * @throws InvalidAttributeValueException
	 */
	public ScheduledTask onFridays() throws InvalidAttributeValueException {
		return everyWeekOn( 5 );
	}

	/**
	 * Set the period to be on Fridays
	 *
	 * @throws InvalidAttributeValueException
	 *
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             00:00
	 */
	public ScheduledTask onFridays( String time ) throws InvalidAttributeValueException {
		debugLog( "onFridays", () -> Struct.ofNonConcurrent( "time", time ) );
		return everyWeekOn( 5, time );
	}

	/**
	 * Set the period to be on Saturdays
	 *
	 * @throws InvalidAttributeValueException
	 */
	public ScheduledTask onSaturdays() throws InvalidAttributeValueException {
		return everyWeekOn( 6 );
	}

	/**
	 * Set the period to be on Saturdays
	 *
	 * @throws InvalidAttributeValueException
	 *
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             00:00
	 */
	public ScheduledTask onSaturdays( String time ) throws InvalidAttributeValueException {
		debugLog( "onSaturdays", () -> Struct.ofNonConcurrent( "time", time ) );
		return everyWeekOn( 6, time );
	}

	/**
	 * Set the period to be on Sundays
	 *
	 * @throws InvalidAttributeValueException
	 */
	public ScheduledTask onSundays() throws InvalidAttributeValueException {
		return everyWeekOn( 7 );
	}

	/**
	 * Set the period to be on Sundays
	 *
	 * @throws InvalidAttributeValueException
	 *
	 * @param time The specific time using 24 hour format => HH:mm, defaults to
	 *             00:00
	 */
	public ScheduledTask onSundays( String time ) throws InvalidAttributeValueException {
		debugLog( "onSundays", () -> Struct.ofNonConcurrent( "time", time ) );
		return everyWeekOn( 7, time );
	}

	/**
	 * --------------------------------------------------------------------------
	 * TimeUnit Methods
	 * --------------------------------------------------------------------------
	 * These methods are used to set the time unit of the interval or periods.
	 * Last one called wins!
	 */

	/**
	 * Set the time unit in days
	 */
	public ScheduledTask inDays() {
		debugLog( "inDays" );
		this.timeUnit = TimeUnit.DAYS;
		return this;
	}

	/**
	 * Set the time unit in hours
	 */
	public ScheduledTask inHours() {
		debugLog( "inHours" );
		this.timeUnit = TimeUnit.HOURS;
		return this;
	}

	/**
	 * Set the time unit in microseconds
	 */
	public ScheduledTask inMicroseconds() {
		debugLog( "inMicroseconds" );
		this.timeUnit = TimeUnit.MICROSECONDS;
		return this;
	}

	/**
	 * Set the time unit in milliseconds
	 */
	public ScheduledTask inMilliseconds() {
		debugLog( "inMilliseconds" );
		this.timeUnit = TimeUnit.MILLISECONDS;
		return this;
	}

	/**
	 * Set the time unit in minutes
	 */
	public ScheduledTask inMinutes() {
		debugLog( "inMinutes" );
		this.timeUnit = TimeUnit.MINUTES;
		return this;
	}

	/**
	 * Set the time unit in nanoseconds
	 */
	public ScheduledTask inNanoseconds() {
		debugLog( "inNanoseconds" );
		this.timeUnit = TimeUnit.NANOSECONDS;
		return this;
	}

	/**
	 * Set the time unit in seconds
	 */
	public ScheduledTask inSeconds() {
		debugLog( "inSeconds" );
		this.timeUnit = TimeUnit.SECONDS;
		return this;
	}

	/**
	 * --------------------------------------------------------------------------
	 * Helpers
	 * --------------------------------------------------------------------------
	 */

	/**
	 * This method is called to set the next run time of the task
	 * so it can process start/end times to calculate the next run on the passed
	 * initial date-time
	 *
	 * @param now The initial next run date time
	 *
	 * @return The calculated next run date time accouting start/end times
	 */
	private LocalDateTime startEndTimeNextRun( LocalDateTime now ) {
		LocalDateTime	sTime	= this.startTime.length() > 0
		    ? now
		        .withHour( Integer.valueOf( this.startTime.split( ":" )[ 0 ] ) )
		        .withMinute( Integer.valueOf( this.startTime.split( ":" )[ 1 ] ) )
		        .withSecond( 0 )
		    : now
		        .withHour( 0 )
		        .withMinute( 0 )
		        .withSecond( 0 );
		LocalDateTime	eTime	= this.endTime.length() > 0
		    ? now
		        .withHour( Integer.valueOf( this.endTime.split( ":" )[ 0 ] ) )
		        .withMinute( Integer.valueOf( this.endTime.split( ":" )[ 1 ] ) )
		        .withSecond( 0 )
		    : now
		        .withHour( 23 )
		        .withMinute( 59 )
		        .withSecond( 59 );

		if ( now.compareTo( sTime ) < 0 ) {
			return sTime;
		} else if ( now.compareTo( eTime ) > 0 ) {
			return sTime.plusDays( 1 );
		} else {
			return now;
		}
	}

	/**
	 * This method is called ALWAYS after a task runs, wether in failure or success
	 * but used internally for
	 * any type of cleanups
	 */
	public void cleanupTaskRun() {
		debugLog( "cleanupTaskRun" );
		// This cleanup is done by the runtime once a thread is done processing a request
	}

	/**
	 * Calculates the first run time while the task is being configured. Unlike {@link #setNextRunTime()}, which
	 * moves a run time that already exists forward by one period after a run, this starts over from now. Without it,
	 * a delay() followed by every() added the period to the delay, and so did every cron() task.
	 */
	private synchronized void setFirstRunTime() {
		this.stats.put( "nextRun", null );
		setNextRunTime();
	}

	/**
	 * This method calculates the next run date according to initial and recurrent
	 * scenarios.
	 */
	private synchronized void setNextRunTime() {
		// Prep vars
		LocalDateTime	initialNextRun	= null;
		LocalDateTime	nextRun			= getNow();

		if ( this.stats.get( "nextRun" ) instanceof LocalDateTime castedNextRun ) {
			initialNextRun = castedNextRun;
		}

		// Capture values for debug logging
		final LocalDateTime finalInitialNextRun = initialNextRun;

		// Debug
		debugLog(
		    "setNextRunTime-start",
		    () -> Struct.ofNonConcurrent(
		        "delay", this.initialDelay,
		        "delayTimeUnit", this.initialDelayTimeUnit,
		        "period", this.period,
		        "spacedDelay", this.spacedDelay,
		        "timeUnit", this.timeUnit,
		        "startTime", this.startTime,
		        "endTime", this.endTime,
		        "firstBusinessDay", this.firstBusinessDay,
		        "lastBusinessDay", this.lastBusinessDay,
		        "taskTime", this.taskTime,
		        "initialNextRun", finalInitialNextRun == null ? "null" : finalInitialNextRun.toString() ) );

		// First and Last business days are special cases
		// It overrides the incoming next run date time to be the first or last business
		// day of the month
		if ( this.firstBusinessDay ) {
			nextRun = DateTimeHelper.getFirstBusinessDayOfTheMonth( this.taskTime, true, getTimezone() );
		} else if ( this.lastBusinessDay ) {
			nextRun = DateTimeHelper.getLastBusinessDayOfTheMonth( this.taskTime, true, getTimezone() );
		}
		// If we have start/end times, we need to modify this
		else if ( this.startTime.length() > 0 || this.endTime.length() > 0 ) {
			nextRun = startEndTimeNextRun( nextRun );
		}

		// Add in the delay ONLY if it's the initial next run
		if ( this.initialDelay > 0 && initialNextRun == null ) {
			nextRun = DateTimeHelper.dateTimeAdd( nextRun, this.initialDelay, this.initialDelayTimeUnit );
		}
		// If we have run this task already and have already a task run
		// then calculate it via the period and timeUnit
		else if ( initialNextRun != null ) {
			// Calculate the amount of time to add to the next run time based on period or
			// the spaced delay
			// Which is what the task operates on, either one.
			var amount = this.spacedDelay != 0 ? this.spacedDelay : this.period;
			// if overlaps are allowed task is immediately scheduled
			if ( this.spacedDelay == 0
			    && ( ( AtomicLong ) this.stats.get( "lastExecutionTime" ) ).get() / 1000 > this.period ) {
				amount = 0;
			}
			nextRun = DateTimeHelper.dateTimeAdd( nextRun, amount, this.timeUnit );
		}

		// Capture final value for debug logging
		final LocalDateTime finalNextRun = nextRun;

		// Store it
		debugLog( "setNextRunTime-end", () -> Struct.ofNonConcurrent( "nextRun", finalNextRun ) );
		this.stats.put( "nextRun", nextRun );
	}

	/**
	 * This method is called to set the initial delay period which
	 * calls setInitialNextRunTime, then sets the timeUnit to seconds
	 * and the period based on a value to convert to seconds.
	 *
	 * @param now              The current time to use for calculating the initial
	 *                         delay
	 * @param nextRun          The first run time to use for calculating the initial
	 *                         delay
	 * @param periodValue      The value to use when calculating the period to
	 *                         seconds
	 * @param periodMultiplier The multiplier to use when calculating the period to
	 *                         seconds
	 */
	private void setInitialDelayPeriodAndTimeUnit(
	    LocalDateTime now,
	    LocalDateTime nextRun,
	    TimeUnit periodValue,
	    int periodMultiplier ) {
		debugLog(
		    "setInitialDelayPeriodAndTimeUnit",
		    () -> Struct.ofNonConcurrent(
		        "now", now,
		        "nextRun", nextRun,
		        "periodValue", periodValue,
		        "periodMultiplier", periodMultiplier ) );

		// Get the duration time for the next run and delay accordingly
		this.delay(
		    Duration
		        .between( now, nextRun )
		        .getSeconds(),
		    TimeUnit.SECONDS,
		    true );

		// Set the period to be every hour in seconds
		this.period		= periodValue.toSeconds( periodMultiplier );
		this.timeUnit	= TimeUnit.SECONDS;
	}

	/**
	 * Shortcut using the default of DAYS and 1 for the multiplier
	 *
	 * @param now     The current time to use for calculating the initial delay
	 * @param nextRun The first run time to use for calculating the initial delay
	 */
	private void setInitialDelayPeriodAndTimeUnit( LocalDateTime now, LocalDateTime nextRun ) {
		setInitialDelayPeriodAndTimeUnit( now, nextRun, TimeUnit.DAYS, 1 );
	}

	/**
	 * When an interval-based task ( every() ) has an explicit daily start time
	 * ( startOnTime() / between() ) but no initial delay was set some other way, this
	 * calculates an initial delay that aligns the first execution to the next period
	 * boundary counted from that start time, instead of firing immediately on registration.
	 */
	private void calculateStartTimeAlignedDelay() {
		LocalDateTime	now				= getNow();
		LocalDateTime	anchor			= now
		    .withHour( Integer.parseInt( this.startTime.split( ":" )[ 0 ] ) )
		    .withMinute( Integer.parseInt( this.startTime.split( ":" )[ 1 ] ) )
		    .withSecond( 0 )
		    .withNano( 0 );
		long			periodSeconds	= this.timeUnit.toSeconds( this.period );

		if ( periodSeconds <= 0 ) {
			return;
		}

		long elapsedSeconds = Duration.between( anchor, now ).getSeconds();
		if ( elapsedSeconds > 0 ) {
			long periodsElapsed = ( elapsedSeconds / periodSeconds ) + 1;
			anchor = anchor.plusSeconds( periodsElapsed * periodSeconds );
		}

		this.initialDelay			= this.timeUnit.convert( Duration.between( now, anchor ) );
		this.initialDelayTimeUnit	= this.timeUnit;
		this.stats.put( "nextRun", anchor );
	}

	/**
	 * Get the date time now in the timezone of the task
	 *
	 * @return The date time now in the timezone of the task
	 */
	public LocalDateTime getNow() {
		return DateTimeHelper.now( getTimezone() );
	}

	/**
	 * Call this method periodically in a long-running task to check to see if the
	 * thread has been interrupted.
	 *
	 * @throws InterruptedException - When the thread has been interrupted
	 */
	public void checkInterrupted() throws InterruptedException {
		debugLog( "checkInterrupted" );
		if ( Thread.currentThread().isInterrupted() ) {
			Thread.interrupted();
			throw new InterruptedException( "Task Thread has been interrupted" );
		}
	}

	/**
	 * Debug output to the console, this is only used for hard-core debugging
	 *
	 * @param caller       The name of the method calling this
	 * @param argsSupplier The lambda that produces the arguments struct
	 */
	private void debugLog( String caller, Supplier<IStruct> argsSupplier ) {
		if ( logger.isTraceEnabled() ) {
			IStruct			args	= argsSupplier != null ? argsSupplier.get() : null;
			List<String>	message	= List.of(
			    "+ ScheduledTask",
			    "group: ", getGroup(),
			    "name: ", getName(),
			    "caller: ", caller,
			    "args", args == null ? "<no args>" : args.toString() );

			logger.trace( message.toString() );
		}
	}

	/**
	 * Debug output to the console, this is only used for hard-core debugging
	 *
	 * @param caller The name of the method calling this
	 */
	private void debugLog( String caller ) {
		debugLog( caller, null );
	}

	/**
	 * --------------------------------------------------------------------------
	 * Glorious Getters and Setters!
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Get the human name of this task.
	 */
	public String getName() {
		return name;
	}

	/**
	 * Set the human name of this task.
	 */
	public ScheduledTask setName( String name ) {
		this.name = name;
		return this;
	}

	/**
	 * Set the human group name of this task.
	 *
	 * @param group the group to set
	 */
	public ScheduledTask setGroup( String group ) {
		this.group = group;
		return this;
	}

	/**
	 * Get the human group name of this task.
	 *
	 * @return the group
	 */
	public String getGroup() {
		return this.group;
	}

	/**
	 * Get the task dynamic object that will be executed by the task.
	 * Must implement the run() method or use the {@code method} property.
	 */
	public Object getTask() {
		return this.task;
	}

	/**
	 * Set the task dynamic object that will be executed by the task.
	 * Must implement the run() method or use the {@code method} property.
	 *
	 * @param task the task to set
	 *
	 * @throws IllegalArgumentException When the task is not a DynamicObject or a
	 *                                  Callable Lambda
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask setTask( Object task ) {
		if ( task instanceof DynamicObject || task instanceof Callable || task instanceof Runnable
		    || task instanceof Function ) {
			this.task = task;
		} else {
			throw new IllegalArgumentException(
			    "Task must be a DynamicObject or a Callable or Runnable Lambda or BoxLang Function" );
		}
		return this;
	}

	/**
	 * Get the method to execute in the DynamicObject, by default it is run().
	 */
	public String getMethod() {
		return method;
	}

	/**
	 * Set the method to execute in the DynamicObject, by default it is run().
	 */
	public ScheduledTask setMethod( String method ) {
		this.method = method;
		return this;
	}

	/**
	 * Get the task stats
	 *
	 * @return the stats
	 */
	public IStruct getStats() {
		return this.stats;
	}

	/**
	 * Get the delay or time to wait before we execute the task in the scheduler.
	 */
	public long getInitialDelay() {
		return this.initialDelay;
	}

	/**
	 * Set the delay or time to wait before we execute the task in the scheduler.
	 */
	public ScheduledTask setInitialDelay( long delay ) {
		this.initialDelay = delay;
		return this;
	}

	/**
	 * Get the time unit string used when there is a delay requested for the task.
	 */
	public TimeUnit getInitialDelayTimeUnit() {
		return this.initialDelayTimeUnit;
	}

	/**
	 * Set the time unit string used when there is a delay requested for the task.
	 */
	public ScheduledTask setInitialDelayTimeUnit( TimeUnit delayTimeUnit ) {
		this.initialDelayTimeUnit = delayTimeUnit;
		return this;
	}

	/**
	 * Get a fixed time period of execution of the tasks in this schedule.
	 * It does not wait for tasks to finish; tasks are fired exactly at that time
	 * period.
	 */
	public long getPeriod() {
		return this.period;
	}

	/**
	 * Set a fixed time period of execution of the tasks in this schedule.
	 * It does not wait for tasks to finish; tasks are fired exactly at that time
	 * period.
	 */
	public ScheduledTask setPeriod( long period ) {
		this.period = period;
		return this;
	}

	/**
	 * Get the delay to use when using scheduleWithFixedDelay(), so tasks execute
	 * after this delay once completed.
	 */
	public long getSpacedDelay() {
		return this.spacedDelay;
	}

	/**
	 * Set the delay to use when using scheduleWithFixedDelay(), so tasks execute
	 * after this delay once completed.
	 */
	public ScheduledTask setSpacedDelay( long spacedDelay ) {
		this.spacedDelay = spacedDelay;
		return this;
	}

	/**
	 * Get the time unit used to schedule the task.
	 */
	public TimeUnit getTimeUnit() {
		return this.timeUnit;
	}

	/**
	 * Set the time unit used to schedule the task.
	 */
	public ScheduledTask setTimeUnit( TimeUnit timeUnit ) {
		this.timeUnit = timeUnit;
		return this;
	}

	/**
	 * Get the month and day an annual task runs on.
	 *
	 * @return The date, or null if the task is not annual
	 */
	public MonthDay getAnnualDate() {
		return this.annualDate;
	}

	/**
	 * Get a handy boolean that is set when the task is annually scheduled.
	 */
	public Boolean isAnnually() {
		return this.annually;
	}

	/**
	 * Set a handy boolean that is set when the task is annually scheduled.
	 */
	public ScheduledTask setAnnually( Boolean annually ) {
		this.annually = annually;
		return this;
	}

	/**
	 * Is the task disabled
	 */
	public Boolean isDisabled() {
		return this.disabled;
	}

	/**
	 * Is the task enabled
	 */
	public Boolean isEnabled() {
		return !isDisabled();
	}

	/**
	 * Set a handy boolean that disables the scheduling of this task.
	 *
	 * @param disabled The disabled to set
	 */
	public ScheduledTask setDisabled( Boolean disabled ) {
		this.disabled = disabled;
		return this;
	}

	/**
	 * Disable this task, the human way
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask disable() {
		debugLog( "disable" );
		return setDisabled( true );
	}

	/**
	 * Enable this task, the human way
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask enable() {
		debugLog( "enable" );
		return setDisabled( false );
	}

	/**
	 * Get a lambda that determines if this task will be sent for scheduling or not.
	 * It is both evaluated at scheduling and at runtime.
	 */
	public Predicate<ScheduledTask> getWhenPredicate() {
		return this.whenPredicate;
	}

	/**
	 * Set a lambda that determines if this task will be sent for scheduling or not.
	 * It is both evaluated at scheduling and at runtime.
	 */
	public ScheduledTask setWhenPredicate( Predicate<ScheduledTask> whenPredicate ) {
		this.whenPredicate = whenPredicate;
		return this;
	}

	/**
	 * Get the constraint of what day of the month we need to run on: 1-31.
	 */
	public int getDayOfTheMonth() {
		return this.dayOfTheMonth;
	}

	/**
	 * Set the constraint of what day of the month we need to run on: 1-31.
	 */
	public ScheduledTask setDayOfTheMonth( int dayOfTheMonth ) {
		this.dayOfTheMonth = dayOfTheMonth;
		return this;
	}

	/**
	 * Get the constraint of what day of the week this runs on: 1-7.
	 */
	public int getDayOfTheWeek() {
		return this.dayOfTheWeek;
	}

	/**
	 * Set the constraint of what day of the week this runs on: 1-7.
	 */
	public ScheduledTask setDayOfTheWeek( int dayOfTheWeek ) {
		this.dayOfTheWeek = dayOfTheWeek;
		return this;
	}

	/**
	 * Get the constraint to run only on weekends.
	 */
	public Boolean getWeekends() {
		return this.weekends;
	}

	/**
	 * Set the constraint to run only on weekends.
	 */
	public ScheduledTask setWeekends( Boolean weekends ) {
		this.weekends = weekends;
		return this;
	}

	/**
	 * Get the constraint to run only on weekdays.
	 */
	public Boolean getWeekdays() {
		return this.weekdays;
	}

	/**
	 * Set the constraint to run only on weekdays.
	 */
	public ScheduledTask setWeekdays( Boolean weekdays ) {
		this.weekdays = weekdays;
		return this;
	}

	/**
	 * @return the firstBusinessDay
	 */
	public Boolean getFirstBusinessDay() {
		return this.firstBusinessDay;
	}

	/**
	 * Set the constraint to run only on the first business day of the month.
	 */
	public ScheduledTask setFirstBusinessDay( Boolean firstBusinessDay ) {
		this.firstBusinessDay = firstBusinessDay;
		return this;
	}

	/**
	 * Get the constraint to run only on the last business day of the month.
	 */
	public Boolean getLastBusinessDay() {
		return this.lastBusinessDay;
	}

	/**
	 * Set the constraint to run only on the last business day of the month.
	 */
	public ScheduledTask setLastBusinessDay( Boolean lastBusinessDay ) {
		this.lastBusinessDay = lastBusinessDay;
		return this;
	}

	/**
	 * Get whether this task takes part in cluster coordination.
	 * <p>
	 * Tri-state: {@code null} inherits {@code cluster.enabled}, {@code true} opts in, {@code false}
	 * opts this one task out of an otherwise clustered deployment.
	 *
	 * @return The participation flag, or null to inherit
	 */
	public Boolean getCluster() {
		return this.cluster;
	}

	/**
	 * Set whether this task takes part in cluster coordination.
	 *
	 * @param cluster true to opt in, false to opt out, null to inherit the deployment default
	 *
	 * @return This task
	 */
	public ScheduledTask setCluster( Boolean cluster ) {
		this.cluster = cluster;
		return this;
	}

	/**
	 * Get whether this task is clustered. Retained as an alias for {@link #getCluster()} so existing
	 * callers keep working; a task that has not opted in or out is not considered clustered.
	 *
	 * @return true when this task is explicitly clustered
	 */
	public Boolean getServerFixation() {
		return Boolean.TRUE.equals( this.cluster );
	}

	/**
	 * Set whether this task is clustered. Retained as an alias for {@link #setCluster(Boolean)}.
	 *
	 * @param serverFixation true to cluster this task
	 *
	 * @return This task
	 */
	public ScheduledTask setServerFixation( Boolean serverFixation ) {
		return setCluster( Boolean.TRUE.equals( serverFixation ) );
	}

	/**
	 * Get the overlap policy for this task: what to do when the previous occurrence is still running.
	 *
	 * @return "skip", "run", or null to inherit the scheduler default
	 */
	public String getOverlap() {
		return this.overlap;
	}

	/**
	 * Set the overlap policy for this task.
	 *
	 * @param overlap "skip" to drop an occurrence while one is live, "run" to overlap, null to inherit
	 *
	 * @return This task
	 */
	public ScheduledTask setOverlap( String overlap ) {
		this.overlap = overlap;
		return this;
	}

	/**
	 * Get a boolean flag that turns off task stacking.
	 * By default, tasks execute in an interval frequency which can cause tasks to
	 * stack if they take longer than their periods (fire immediately after
	 * completion).
	 * With this flag turned on, the schedulers don't kick off the intervals until
	 * the tasks finish executing, meaning no stacking.
	 */
	public Boolean isNoOverlaps() {
		return this.noOverlaps;
	}

	/**
	 * Get the NoOverlaps flag
	 *
	 * @return the noOverlaps
	 */
	public Boolean getNoOverlaps() {
		return this.noOverlaps;
	}

	/**
	 * Set a boolean flag that turns off task stacking.
	 * By default, tasks execute in an interval frequency which can cause tasks to
	 * stack if they take longer than their periods (fire immediately after
	 * completion).
	 * With this flag turned on, the schedulers don't kick off the intervals until
	 * the tasks finish executing, meaning no stacking.
	 */
	public ScheduledTask setNoOverlaps( Boolean noOverlaps ) {
		this.noOverlaps = noOverlaps;
		return this;
	}

	/**
	 * Get the time of day for use in setNextRunTime().
	 */
	public String getTaskTime() {
		return this.taskTime;
	}

	/**
	 * Set the time of day for use in setNextRunTime().
	 */
	public ScheduledTask setTaskTime( String taskTime ) {
		this.taskTime = taskTime;
		return this;
	}

	/**
	 * Get the constraint of when the task can start execution.
	 */
	public LocalDateTime getStartOnDateTime() {
		return this.startOnDateTime;
	}

	/**
	 * Set the constraint of when the task can start execution.
	 */
	public ScheduledTask setStartOnDateTime( LocalDateTime startOnDateTime ) {
		this.startOnDateTime = startOnDateTime;
		return this;
	}

	/**
	 * Get the constraint of when the task must not continue to execute.
	 */
	public LocalDateTime getEndOnDateTime() {
		return this.endOnDateTime;
	}

	/**
	 * Set the constraint of when the task must not continue to execute.
	 */
	public ScheduledTask setEndOnDateTime( LocalDateTime endOnDateTime ) {
		this.endOnDateTime = endOnDateTime;
		return this;
	}

	/**
	 * Get the constraint to limit the task to run after a specified time of day.
	 */
	public String getStartTime() {
		return this.startTime;
	}

	/**
	 * Set the constraint to limit the task to run after a specified time of day.
	 */
	public ScheduledTask setStartTime( String startTime ) {
		this.startTime = startTime;
		return this;
	}

	/**
	 * Get the constraint to limit the task to run before a specified time of day.
	 */
	public String getEndTime() {
		return this.endTime;
	}

	/**
	 * Set the constraint to limit the task to run before a specified time of day.
	 */
	public ScheduledTask setEndTime( String endTime ) {
		this.endTime = endTime;
		return this;
	}

	/**
	 * Get a boolean value that lets us know if this task has been scheduled.
	 */
	public Boolean isScheduled() {
		return this.scheduled;
	}

	/**
	 * Set a boolean value that lets us know if this task has been scheduled.
	 */
	public ScheduledTask setScheduled( Boolean scheduled ) {
		this.scheduled = scheduled;
		return this;
	}

	/**
	 * Get the Meta struct for the task that can be used to store any metadata.
	 *
	 * @return the meta
	 */
	public IStruct getMeta() {
		return this.meta;
	}

	/**
	 * Set the Meta struct for the task that can be used to store any metadata.
	 *
	 * @param meta the meta to set
	 */
	public ScheduledTask setMeta( IStruct meta ) {
		this.meta = meta;
		return this;
	}

	/**
	 * Set a meta key/value pair in the meta struct.
	 *
	 * @param key   The key to set
	 * @param value The value to set
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask setMetaKey( String key, Object value ) {
		this.meta.put( Key.of( key ), value );
		return this;
	}

	/**
	 * Get a meta value by key.
	 *
	 * @param key The key to read
	 *
	 * @return The value, or null when absent
	 */
	public Object getMetaKey( String key ) {
		return this.meta.get( Key.of( key ) );
	}

	/**
	 * The cron expression this task was configured with, if any.
	 * <p>
	 * Read from the task metadata, where {@code cron()} records it, so claim arbitration can identify
	 * which cron fire time an occurrence belongs to.
	 *
	 * @return The cron expression, or null when this is not a cron task
	 */
	public String getCronExpression() {
		Object expression = getMetaKey( "cronExpression" );
		return expression == null ? null : expression.toString();
	}

	/**
	 * The task's period expressed in milliseconds, which is what occurrence bucketing needs.
	 *
	 * @return The period in milliseconds, or 0 when the task has no fixed period
	 */
	public long getPeriodMillis() {
		if ( this.period <= 0 || this.timeUnit == null ) {
			return 0;
		}
		return this.timeUnit.toMillis( this.period );
	}

	/**
	 * Delete a meta key/value pair in the meta struct.
	 *
	 * @param key The key to delete
	 *
	 * @return The ScheduledTask instance
	 */
	public ScheduledTask deleteMetaKey( String key ) {
		this.meta.remove( Key.of( key ) );
		return this;
	}

	/**
	 * Get the timezone this task runs under. By default, we use the timezone
	 * defined in the schedulers.
	 */
	public ZoneId getTimezone() {
		return this.timezone;
	}

	/**
	 * Set the timezone this task runs under. By default, we use the timezone
	 * defined in the schedulers.
	 *
	 * @param timezone The timezone to set as a ZoneId
	 */
	public ScheduledTask setTimezone( ZoneId timezone ) {
		this.timezone = timezone;
		return this;
	}

	/**
	 * Set the timezone this task runs under using a timezone string representation
	 *
	 * @param timezone The timezone to set as a string
	 */
	public ScheduledTask setTimezone( String timezone ) {
		return setTimezone( ZoneId.of( timezone ) );
	}

	/**
	 * Get the bound scheduler for this task or null if none.
	 *
	 * @return the scheduler or null if not bound
	 */
	public BaseScheduler getScheduler() {
		return this.scheduler;
	}

	/**
	 * Check if this task has a scheduler bound to it.
	 *
	 * @return true if it has a scheduler, false otherwise
	 */
	public Boolean hasScheduler() {
		return this.scheduler != null;
	}

	/**
	 * Set the bound scheduler for this task.
	 *
	 * @param scheduler the scheduler to set
	 */
	public ScheduledTask setScheduler( BaseScheduler scheduler ) {
		this.scheduler = scheduler;
		return this;
	}

	/**
	 * Get the before task lambda.
	 */
	public Consumer<ScheduledTask> getBeforeTask() {
		return this.beforeTask;
	}

	/**
	 * Set the before task lambda.
	 */
	public ScheduledTask setBeforeTask( Consumer<ScheduledTask> beforeTask ) {
		this.beforeTask = beforeTask;
		return this;
	}

	/**
	 * Get the after task lambda.
	 */
	public BiConsumer<ScheduledTask, Optional<?>> getAfterTask() {
		return this.afterTask;
	}

	/**
	 * Set the after task lambda.
	 */
	public ScheduledTask setAfterTask( BiConsumer<ScheduledTask, Optional<?>> afterTask ) {
		this.afterTask = afterTask;
		return this;
	}

	/**
	 * Get the task success lambda.
	 */
	public BiConsumer<ScheduledTask, Optional<?>> getOnTaskSuccess() {
		return this.onTaskSuccess;
	}

	/**
	 * Set the task success lambda.
	 */
	public ScheduledTask setOnTaskSuccess( BiConsumer<ScheduledTask, Optional<?>> onTaskSuccess ) {
		this.onTaskSuccess = onTaskSuccess;
		return this;
	}

	/**
	 * Get the task failure lambda.
	 */
	public BiConsumer<ScheduledTask, Exception> getOnTaskFailure() {
		return this.onTaskFailure;
	}

	/**
	 * Set the task failure lambda.
	 */
	public ScheduledTask setOnTaskFailure( BiConsumer<ScheduledTask, Exception> onTaskFailure ) {
		this.onTaskFailure = onTaskFailure;
		return this;
	}

	/**
	 * Run this task on a specific named executor instead of its scheduler's. The executor must exist and be a scheduled executor,
	 * otherwise a warning is logged and the scheduler's executor is used.
	 *
	 * @param executorName The name of the executor
	 *
	 * @return This task
	 */
	public ScheduledTask useExecutor( String executorName ) {
		var asyncService = BoxRuntime.getInstance().getAsyncService();
		if ( !asyncService.hasExecutor( executorName ) ) {
			this.logger.warn( "Task [{}] executor [{}] does not exist, using the scheduler's executor", this.name, executorName );
		} else if ( ! ( asyncService.getExecutor( executorName ).executor() instanceof ortus.boxlang.runtime.async.executors.BoxScheduledExecutor ) ) {
			this.logger.warn( "Task [{}] executor [{}] is not a scheduled executor, using the scheduler's executor", this.name, executorName );
		} else {
			this.executor = asyncService.getExecutor( executorName );
		}
		return this;
	}

	/**
	 * The executor this task will run on, resolving to its scheduler's executor when it has none of its own. Visible for testing.
	 *
	 * @return The executor
	 */
	public BoxExecutor getExecutorForTest() {
		return getExecutor();
	}

	/**
	 * Lazy getter for the executor
	 *
	 * @return The executor
	 */
	private BoxExecutor getExecutor() {
		if ( this.executor == null ) {
			this.executor = this.scheduler.getExecutor();
		}
		return this.executor;
	}

}
