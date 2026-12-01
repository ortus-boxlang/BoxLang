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
package ortus.boxlang.runtime.logging;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.config.segments.LoggerConfig;
import ortus.boxlang.runtime.scopes.Key;

public class LoggingServiceTest {

	static BoxRuntime		runtime;
	static LoggingService	loggingService;

	@BeforeAll
	public static void setup() {
		// This tests loading and configuration
		runtime			= BoxRuntime.getInstance( true );
		loggingService	= LoggingService.getInstance();
	}

	@DisplayName( "Logging service loads, configures, and re-configures the logging" )
	@Test
	public void testLoggingService() {
		assertThat( LoggingService.getInstance() ).isEqualTo( runtime.getLoggingService() );
		assertThat( loggingService.getDefaultEncoder() ).isNotNull();
		assertThat( loggingService.getRootLogger() ).isNotNull();
		assertThat( loggingService.getLoggerContext() ).isInstanceOf( LoggerContext.class );
		assertThat( loggingService.getLogsDirectory() ).isNotNull();
	}

	@DisplayName( "Try logging a message to the default log file" )
	@Test
	public void testLoggingServiceLog() {
		// assert it doesn't fail
		assertDoesNotThrow( () -> loggingService.logMessage( "This is a test message" ) );
	}

	@DisplayName( "Logging events include the SLF4J diagnostic context" )
	@Test
	public void testLoggingEventIncludesMdc() {
		var	logger		= loggingService.getLoggerContext().getLogger( "test.mdc" );
		var	appender	= new ListAppender<ILoggingEvent>();
		appender.setContext( loggingService.getLoggerContext() );
		appender.start();
		logger.addAppender( appender );
		String previousValue = MDC.get( "boxlang-test" );
		try {
			MDC.put( "boxlang-test", "request-123" );
			logger.info( "MDC test" );
			assertThat( appender.list ).hasSize( 1 );
			assertThat( appender.list.get( 0 ).getMDCPropertyMap() ).containsEntry( "boxlang-test", "request-123" );
		} finally {
			if ( previousValue == null ) {
				MDC.remove( "boxlang-test" );
			} else {
				MDC.put( "boxlang-test", previousValue );
			}
			logger.detachAppender( appender );
			appender.stop();
		}
	}

	@DisplayName( "Blackhole logger is initialized and has level OFF" )
	@Test
	public void testBlackholeLoggerIsOff() {
		assertThat( loggingService.BLACKHOLE_LOGGER ).isNotNull();
		ch.qos.logback.classic.Logger backingLogger = loggingService.getLoggerContext().getLogger( "BLACKHOLE" );
		assertThat( backingLogger.getLevel() ).isEqualTo( Level.OFF );
	}

	@DisplayName( "Categories in a logger config are wired to the same appender" )
	@Test
	public void testLoggerCategoriesWiring() {
		// Register a test logger config with a category before requesting the logger
		var				loggingConfig	= runtime.getConfiguration().logging;
		Key				loggerKey		= Key.of( "testcategorylogger" );
		LoggerConfig	loggerConfig	= new LoggerConfig( loggerKey, loggingConfig );
		loggerConfig.categories.add( "com.test.category.package" );
		LoggerConfig previousConfig = ( LoggerConfig ) loggingConfig.loggers.get( loggerKey );
		loggingConfig.loggers.put( loggerKey, loggerConfig );

		try {
			// Requesting the logger triggers createLogger() which wires the categories
			loggingService.getLogger( "testcategorylogger" );

			// The Logback logger for the category should now have the named logger's appender attached
			ch.qos.logback.classic.Logger categoryLogger = loggingService.getLoggerContext().getLogger( "com.test.category.package" );
			assertThat( categoryLogger ).isNotNull();
			assertThat( categoryLogger.getAppender( "testcategorylogger" ) ).isNotNull();
			assertThat( categoryLogger.isAdditive() ).isFalse();
		} finally {
			if ( previousConfig != null ) {
				loggingConfig.loggers.put( loggerKey, previousConfig );
			} else {
				loggingConfig.loggers.remove( loggerKey );
			}
		}
	}

	@DisplayName( "User-defined loggers with categories in config are wired up during reconfigure, not just on first getLogger() call" )
	@Test
	public void testUserDefinedLoggerCategoriesWiredOnReconfigure() {
		// Simulate a user adding a custom logger (e.g. "hikari") with categories to logging.loggers
		// BEFORE reconfigure is called — the runtime startup must wire it automatically.
		var				loggingConfig	= runtime.getConfiguration().logging;
		Key				loggerKey		= Key.of( "reconfigtestlogger" );
		LoggerConfig	loggerConfig	= new LoggerConfig( loggerKey, loggingConfig );
		loggerConfig.categories.add( "com.example.noisy.Library" );
		loggerConfig.additive = false;
		LoggerConfig previousConfig = ( LoggerConfig ) loggingConfig.loggers.get( loggerKey );
		loggingConfig.loggers.put( loggerKey, loggerConfig );

		try {
			// reconfigure() must initialize user-defined loggers and wire their categories
			loggingService.reconfigure();

			// The category logger must now be wired — even though we never called getLogger("reconfigtestlogger") directly
			ch.qos.logback.classic.Logger categoryLogger = loggingService.getLoggerContext().getLogger( "com.example.noisy.Library" );
			assertThat( categoryLogger ).isNotNull();
			assertThat( categoryLogger.isAdditive() ).isFalse();
		} finally {
			if ( previousConfig != null ) {
				loggingConfig.loggers.put( loggerKey, previousConfig );
			} else {
				loggingConfig.loggers.remove( loggerKey );
			}
		}
	}

}
