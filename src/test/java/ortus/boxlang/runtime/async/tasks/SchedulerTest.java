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
package ortus.boxlang.runtime.async.tasks;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;

import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Spy;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.config.segments.ExecutorConfig;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;

class SchedulerTest {

	BaseScheduler				scheduler;

	@Spy
	private static BoxRuntime	instance;

	@BeforeAll
	public static void setupBeforeAll() {
		instance = BoxRuntime.getInstance( true );
	}

	@BeforeEach
	public void setupBeforeEach() {
		scheduler = new BaseScheduler( "bdd", new ScriptingRequestBoxContext( instance.getRuntimeContext() ) );
	}

	@DisplayName( "It can create the scheduler" )
	@Test
	void testItCanCreateIt() {
		assertThat( scheduler ).isNotNull();
		assertThat( scheduler.getSchedulerName() ).isEqualTo( "bdd" );
		assertThat( scheduler.getAsyncService() ).isNotNull();
		assertThat( scheduler.getExecutor() ).isNull();
		scheduler.startup();
		assertThat( scheduler.getExecutor() ).isNotNull();
		assertThat( scheduler.getExecutor().name() ).isEqualTo( "bdd-scheduler" );
	}

	@DisplayName( "a task needs a name" )
	@Test
	void testTaskNeedsAName() {
		for ( String name : new String[] { null, "", "   " } ) {
			var e = assertThrows( ortus.boxlang.runtime.types.exceptions.BoxRuntimeException.class, () -> scheduler.task( name ) );
			assertThat( e.getMessage() ).contains( "needs a name" );
			assertThat( e.getMessage() ).contains( "bdd" );
		}
		assertThat( scheduler.getRegisteredTasks() ).isEmpty();
	}

	@DisplayName( "a task registered under an existing name replaces it and stops the one it replaced" )
	@Test
	void testDuplicateTaskNameReplacesAndStopsTheOldTask() {
		scheduler.startup();
		scheduler.task( "same" ).call( () -> {
		} ).every( 1, java.util.concurrent.TimeUnit.HOURS );
		var firstFuture = scheduler.startupTask( "same" ).future;
		assertThat( firstFuture ).isNotNull();

		var second = scheduler.task( "same" ).call( () -> {
		} ).every( 2, java.util.concurrent.TimeUnit.HOURS );

		assertThat( scheduler.getRegisteredTasks() ).containsExactly( "same" );
		assertThat( scheduler.getTaskRecord( "same" ).task ).isSameInstanceAs( second );
		// The replaced task must not keep running unreferenced
		assertThat( firstFuture.isCancelled() ).isTrue();
	}

	@DisplayName( "a task without a callable fails to start with a clear message, and the scheduler carries on" )
	@Test
	void testTaskWithoutACallable() {
		scheduler.startup();
		scheduler.task( "empty" ).every( 1, java.util.concurrent.TimeUnit.HOURS );
		scheduler.task( "fine" ).call( () -> {
		} ).every( 1, java.util.concurrent.TimeUnit.HOURS );

		var record = scheduler.startupTask( "empty" );
		assertThat( record.error ).isTrue();
		assertThat( record.errorMessage ).contains( "Task [empty] has no callable" );
		assertThat( record.scheduledAt ).isNull();

		// another task still starts
		assertThat( scheduler.startupTask( "fine" ).scheduledAt ).isNotNull();
	}

	@DisplayName( "It sizes its executor from the executor named by scheduler.executor" )
	@Test
	void testExecutorIsSizedFromConfig() {
		var		config		= instance.getConfiguration();

		Key		executorKey	= Key.of( config.scheduler.executor );

		Object	previous	= config.executors.get( executorKey );

		// "threads" is the property name used in boxlang.json
		config.executors.put( executorKey, new ExecutorConfig( config.scheduler.executor ).process( Struct.of( "type", "scheduled", "threads", 7 ) ) );

		BaseScheduler sizedScheduler = new BaseScheduler( "sizedScheduler", new ScriptingRequestBoxContext( instance.getRuntimeContext() ) );
		try {
			sizedScheduler.startup();
			assertThat( sizedScheduler.getExecutor().maxThreads() ).isEqualTo( 7 );
		} finally {
			sizedScheduler.shutdown();
			if ( previous == null ) {
				config.executors.remove( executorKey );
			} else {
				config.executors.put( executorKey, previous );
			}
		}
	}

	@DisplayName( "It can set a new timezone" )
	@Test
	void testItCanSetANewTimezone() {
		scheduler.setTimezone( "America/Los_Angeles" );
		assertThat( scheduler.getTimezone().getId() ).isNotEqualTo( "America/New_York" );
		scheduler.setTimezone( "America/New_York" );
		assertThat( scheduler.getTimezone().getId() ).isEqualTo( "America/New_York" );
	}

	@DisplayName( "It can register a new task with no group and get it's record" )
	@Test
	void testItCanRegisterANewTaskAndGetItsRecord() {
		var task = scheduler.task( "bddtest" );
		assertThat( task ).isNotNull();
		assertThat( scheduler.hasTask( "bddtest" ) ).isTrue();

		var taskRecord = scheduler.getTaskRecord( "bddtest" );
		assertThat( taskRecord ).isNotNull();
		assertThat( taskRecord.disabled ).isFalse();
		assertThat( taskRecord.name ).isEqualTo( "bddtest" );
		assertThat( taskRecord.group ).isEqualTo( "" );
		assertThat( taskRecord.task ).isEqualTo( task );
		assertThat( taskRecord.future ).isNull();
		assertThat( taskRecord.registeredAt ).isNotNull();
		assertThat( taskRecord.scheduledAt ).isNull();
		assertThat( taskRecord.error ).isFalse();
		assertThat( taskRecord.errorMessage ).isEmpty();
		assertThat( taskRecord.stacktrace ).isEmpty();
	}

	@DisplayName( "It can register a new task with a group and get it's record" )
	@Test
	void testItCanRegisterANewTaskWithGroupAndGetItsRecord() {
		var task = scheduler.task( "bddtest", "admin" );
		assertThat( task ).isNotNull();
		assertThat( scheduler.hasTask( "bddtest" ) ).isTrue();

		var taskRecord = scheduler.getTaskRecord( "bddtest" );
		assertThat( taskRecord ).isNotNull();
		assertThat( taskRecord.disabled ).isFalse();
		assertThat( taskRecord.name ).isEqualTo( "bddtest" );
		assertThat( taskRecord.group ).isEqualTo( "admin" );
		assertThat( taskRecord.task ).isEqualTo( task );
		assertThat( taskRecord.future ).isNull();
		assertThat( taskRecord.registeredAt ).isNotNull();
		assertThat( taskRecord.scheduledAt ).isNull();
		assertThat( taskRecord.error ).isFalse();
		assertThat( taskRecord.errorMessage ).isEmpty();
		assertThat( taskRecord.stacktrace ).isEmpty();
	}

	@DisplayName( "It can throw an exception on getting a bogus task " )
	@Test
	void testItCanThrowAnExceptionOnGettingABogusTask() {
		assertThat( scheduler.hasTask( "bogus" ) ).isFalse();
		assertThrows( RuntimeException.class, () -> scheduler.getTaskRecord( "bogus" ) );
	}

	@DisplayName( "can remove a task" )
	@Test
	void testCanRemoveATask() {
		var task = scheduler.task( "bddtest" );
		assertThat( task ).isNotNull();
		assertThat( scheduler.hasTask( "bddtest" ) ).isTrue();

		scheduler.removeTask( "bddtest" );
		assertThat( scheduler.hasTask( "bddtest" ) ).isFalse();
	}

	@DisplayName( "can throw can exception on removing a bogus task" )
	@Test
	void testCanThrowAnExceptionOnRemovingABogusTask() {
		assertThat( scheduler.hasTask( "bogus" ) ).isFalse();
		assertThrows( RuntimeException.class, () -> scheduler.removeTask( "bogus" ) );
	}

	@DisplayName( "It can register and run a task with life-cycle methods" )
	@Test
	void testItCanRegisterAndRunATaskWithLifeCycleMethods() throws InterruptedException {
		AtomicLong counter = new AtomicLong( 0 );

		scheduler
		    .task( "test1" )
		    .call( () -> {
			    var count = counter.incrementAndGet();
			    System.out.println( "test1: " + count );
			    return count;
		    } )
		    .before( ( task ) -> {
			    System.out.println( "before test1" );
			    assertThat( task ).isNotNull();
			    assertThat( task.getName() ).isEqualTo( "test1" );
		    } )
		    .after( ( task, results ) -> {
			    System.out.println( "after test1" );
			    assertThat( task ).isNotNull();
			    assertThat( task.getName() ).isEqualTo( "test1" );
			    assertThat( results.isPresent() ).isTrue();
			    assertThat( results.get() ).isEqualTo( 1L );
		    } )
		    .onSuccess( ( task, results ) -> {
			    System.out.println( "onSuccess test1" );
			    assertThat( task ).isNotNull();
			    assertThat( task.getName() ).isEqualTo( "test1" );
			    assertThat( results.isPresent() ).isTrue();
			    assertThat( results.get() ).isEqualTo( 1L );
		    } );

		scheduler
		    .task( "test3" )
		    .call( () -> {
			    var results = counter.incrementAndGet();
			    System.out.println( "Running test3 (#results#) from:#getThreadName()#" );
			    return results;
		    } )
		    .disable();

		// Startup the scheduler
		try {
			// Wait for them to execute
			Thread.sleep( 2000 );
			assertThat( scheduler.hasStarted() ).isFalse();
			scheduler.startup();
			assertThat( scheduler.hasStarted() ).isTrue();

			var record = scheduler.getTaskRecord( "test1" );
			assertThat( record.future ).isNotNull();
			assertThat( record.scheduledAt ).isInstanceOf( LocalDateTime.class );

			record = scheduler.getTaskRecord( "test3" );
			assertThat( record.disabled ).isTrue();
			assertThat( record.future ).isNull();
			assertThat( record.scheduledAt ).isNull();

			// The task runs asynchronously, so wait for its first run instead of assuming it already happened
			IStruct stats = awaitTaskRan( scheduler, "test1", 10_000L );

			System.out.println( stats );

			assertThat( ( Boolean ) ( ( IStruct ) stats.get( "test1" ) ).get( "neverRun" ) ).isFalse();
			assertThat( ( Boolean ) ( ( IStruct ) stats.get( "test3" ) ).get( "neverRun" ) ).isTrue();
		} finally {
			// Sleep for 1000 ms to allow the scheduler to run
			Thread.sleep( 1000 );
			scheduler.shutdown();
			assertThat( scheduler.hasStarted() ).isFalse();
		}
	}

	// @Test
	// void testFullSchedulerLifecycle() {
	// IScheduler scheduler = new modules.test.config.Scheduler();
	// scheduler.configure();
	// assertThat( scheduler.hasStarted() ).isFalse();

	// // Startup the scheduler and wait a bit
	// scheduler.startup();
	// assertThat( scheduler.hasStarted() ).isTrue();

	// try {
	// System.out.println( "Sleeping for 3 seconds....." );
	// Thread.sleep( 3000 );
	// } catch ( InterruptedException e ) {
	// e.printStackTrace();
	// }

	// // Shutdown the scheduler
	// scheduler.shutdown( true );
	// assertThat( scheduler.hasStarted() ).isFalse();
	// }

	/**
	 * Polls the scheduler's task stats until the named task has run at least once, or the timeout elapses.
	 * Scheduled tasks run on executor threads, so their stats are not guaranteed to be updated right after startup.
	 *
	 * @param theScheduler The started scheduler to read stats from.
	 * @param taskName     The name of the task whose first run is awaited.
	 * @param timeoutMs    The maximum time to wait, in milliseconds.
	 *
	 * @return The latest stats of all tasks, whether or not the task ran before the timeout.
	 *
	 * @throws InterruptedException If the polling sleep is interrupted.
	 */
	private static IStruct awaitTaskRan( BaseScheduler theScheduler, String taskName, long timeoutMs ) throws InterruptedException {
		long	deadline	= System.nanoTime() + timeoutMs * 1_000_000L;
		IStruct	stats		= theScheduler.getTaskStats();
		while ( ( Boolean ) ( ( IStruct ) stats.get( taskName ) ).get( "neverRun" ) && System.nanoTime() < deadline ) {
			Thread.sleep( 50 );
			stats = theScheduler.getTaskStats();
		}
		return stats;
	}

}
