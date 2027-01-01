package ortus.boxlang.runtime.bifs.global.scheduler;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.async.tasks.IScheduler;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.scopes.IScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.scopes.VariablesScope;
import ortus.boxlang.runtime.types.Array;

public class SchedulersTest {

	static BoxRuntime	instance;
	IBoxContext			context;
	IScope				variables;
	static Key			result	= new Key( "result" );

	@BeforeAll
	public static void setUp() {
		instance = BoxRuntime.getInstance( true );
	}

	@BeforeEach
	public void setupEach() {
		context		= new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		variables	= context.getScopeNearby( VariablesScope.name );
	}

	@Test
	public void testBasicEmptyScheduling() {
		// @formatter:off
		instance.executeSource(
		    """
		   		scheduler = schedulerStart( "src.test.bx.Scheduler" )

				list = schedulerList()
				println( list )

				all = schedulerGetAll()
				println( all )

				result = schedulerGet( "My-Scheduler" )

				schedulerRestart( "My-Scheduler" )

				allStats = schedulerStats()
				println( allStats )

				targetStats = schedulerStats( "My-Scheduler" )
				println( targetStats )

				schedulerShutdown( "My-Scheduler", true )
		    """,
		    context );
		// @formatter:on

		IScheduler	scheduler	= ( IScheduler ) variables.get( Key.of( "scheduler" ) );
		Array		list		= variables.getAsArray( Key.of( "list" ) );
		assertThat( list ).contains( "My-Scheduler" );
		assertThat( scheduler ).isEqualTo( ( IScheduler ) variables.get( result ) );
	}

	@Test
	public void testAnUnknownSchedulerGivesTheSameErrorFromEveryBIF() {
		// @formatter:off
		instance.executeSource(
		    """
				messages = [];
				for( fn in [
					() => schedulerGet( "nope" ),
					() => schedulerStats( "nope" ),
					() => schedulerShutdown( "nope" ),
					() => schedulerRestart( "nope" )
				] ){
					try {
						fn();
						messages.append( "no error" );
					} catch( any e ){
						messages.append( e.message );
					}
				}
		    """,
		    context );
		// @formatter:on

		Array messages = variables.getAsArray( Key.of( "messages" ) );
		assertThat( messages ).hasSize( 4 );
		for ( Object message : messages ) {
			assertThat( message.toString() ).startsWith( "Scheduler [nope] not registered. Registered schedulers are: " );
		}
		assertThat( messages.get( 0 ) ).isEqualTo( messages.get( 1 ) );
		assertThat( messages.get( 0 ) ).isEqualTo( messages.get( 2 ) );
		assertThat( messages.get( 0 ) ).isEqualTo( messages.get( 3 ) );
	}

	@Test
	public void testRestartAndShutdownReturnTheScheduler() {
		// @formatter:off
		instance.executeSource(
		    """
				scheduler = schedulerNew( "returns-" & createUUID() );
				name = scheduler.getSchedulerName();
				restarted = schedulerRestart( name );
				stopped = schedulerShutdown( name, true );
		    """,
		    context );
		// @formatter:on

		IScheduler scheduler = ( IScheduler ) variables.get( Key.of( "scheduler" ) );
		assertThat( ( IScheduler ) variables.get( Key.of( "restarted" ) ) ).isSameInstanceAs( scheduler );
		assertThat( ( IScheduler ) variables.get( Key.of( "stopped" ) ) ).isSameInstanceAs( scheduler );
	}

}
