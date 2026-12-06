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
package ortus.boxlang.runtime.cache.store;

import static com.google.common.truth.Truth.assertThat;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.cache.BoxCacheEntry;
import ortus.boxlang.runtime.cache.ICacheEntry;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.jdbc.DataSource;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.DatasourceService;
import ortus.boxlang.runtime.types.Struct;
import tools.JDBCTestUtils;

class JDBCStoreTest extends BaseStoreTest {

	static String		datasourceName		= "jdbcStoreTest";
	static Key			keyDatasourceName	= Key.of( datasourceName );
	static DataSource	datasource;
	static IBoxContext	context;
	static BoxRuntime	runtime;

	@AfterAll
	public static void teardown() {
		// Shutdown the store first to close any connections
		if ( store != null ) {
			store.shutdown();
		}

		// Shutdown Derby database
		if ( datasource != null ) {
			try {
				datasource.shutdown();
			} catch ( Exception e ) {
				// Ignore shutdown errors
			}
		}
	}

	@BeforeAll
	static void setUp() {
		// Initialize BoxLang runtime
		runtime		= BoxRuntime.getInstance( true );
		context		= new ScriptingRequestBoxContext( runtime.getRuntimeContext() );

		// Build Derby in-memory database datasource using JDBCTestUtils
		datasource	= JDBCTestUtils.buildDatasource( datasourceName );

		// Register the datasource with BoxLang runtime
		runtime
		    .getDataSourceService()
		    .register(
		        keyDatasourceName,
		        datasource
		    );
		runtime.getConfiguration().datasources.put( datasourceName, datasource.getConfiguration() );

		// Drop any existing table to ensure clean schema
		try {
			datasource.execute( "DROP TABLE cacheStore", context );
		} catch ( Exception e ) {
			// Ignore if table doesn't exist
		}

		// Prep the fields to use in the base test
		mockProvider = getMockProvider( "jdbcStoreTest" );
		mockConfig.properties.put( Key.datasource, datasourceName );
		mockConfig.properties.put( Key.table, "cacheStore" );
		mockConfig.properties.put( Key.autoCreate, true );

		// Initialize the JDBC store
		store = new JDBCStore().init( mockProvider, mockConfig.properties );
	}

	@EnabledIf( "tools.JDBCTestUtils#hasMySQLModule" )
	@Test
	@DisplayName( "Can set entries in MySQL" )
	public void testGetOrSet() {
		DataSource			testDS				= DataSource.fromStruct(
		    "mysqlStoreTest",
		    Struct.of(
		        "username", "root",
		        "password", "123456Password",
		        "host", "localhost",
		        "port", "3309",
		        "driver", "mysql",
		        "database", "myDB",
		        "custom", "allowMultiQueries=true"
		    ) );
		DatasourceService	datasourceService	= runtime.getDataSourceService();
		datasourceService.register( Key.of( "mysqlStoreTest" ), testDS );
		runtime.getConfiguration().datasources.put( Key.of( "mysqlStoreTest" ), testDS.getConfiguration() );

		mockConfig.properties.put( Key.datasource, "mysqlStoreTest" );
		mockConfig.properties.put( Key.table, "cacheStore" );
		mockConfig.properties.put( Key.autoCreate, true );

		IObjectStore	mysqlStore	= new JDBCStore().init( mockProvider, mockConfig.properties );

		var				testEntry	= newTestEntry( "test" );
		mysqlStore.set( Key.of( "test" ), testEntry );
		mysqlStore.lookup( Key.of( "test" ) );
		assertThat( mysqlStore.lookup( Key.of( "test" ) ) ).isTrue();
		assertThat( mysqlStore.get( Key.of( "test" ) ) ).isEqualTo( testEntry );
		assertThat( mysqlStore.getSize() ).isEqualTo( 1 );
	}

	@Test
	@DisplayName( "get() hits, created and lastAccessed come from the table columns (BL-2851)" )
	public void testStatsAreReadFromColumns() {
		Key			key		= Key.of( "statsTest" );
		String		value	= "stats";
		ICacheEntry	entry	= new BoxCacheEntry( Key.of( "default" ), 60, 10, key, value, new Struct() );
		store.set( key, entry );
		assertThat( store.getQuiet( key ).hits() ).isEqualTo( 0L );

		store.get( key );
		store.get( key );
		store.get( key );

		ICacheEntry fromStore = store.getQuiet( key );
		assertThat( fromStore.hits() ).isEqualTo( 3L );
		assertThat( fromStore.lastAccessed() ).isAtLeast( entry.created() );
		assertThat( fromStore.value().get() ).isEqualTo( value );
	}
}
