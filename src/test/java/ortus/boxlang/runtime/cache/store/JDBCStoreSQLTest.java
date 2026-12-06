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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.cache.store.JDBCStore.DatabaseVendor;

public class JDBCStoreSQLTest {

	private static final String ORDER = "lastAccessed ASC";

	@DisplayName( "SQLite eviction uses LIMIT, not FETCH FIRST (BL-2852)" )
	@Test
	void testSQLiteEvictionUsesLimit() {
		String sql = JDBCStore.buildEvictionSQL( DatabaseVendor.SQLITE, "cache_a", 5, ORDER );
		assertThat( sql ).contains( "LIMIT 5" );
		assertThat( sql ).doesNotContain( "FETCH FIRST" );
		assertThat( sql ).isEqualTo(
		    "DELETE FROM cache_a WHERE objectKey IN (SELECT objectKey FROM cache_a"
		        + " WHERE NOT (timeout = 0 AND lastAccessTimeout = 0) ORDER BY lastAccessed ASC LIMIT 5)"
		);
	}

	@DisplayName( "Other vendors keep their eviction syntax" )
	@Test
	void testOtherVendorsUnchanged() {
		assertThat( JDBCStore.buildEvictionSQL( DatabaseVendor.DERBY, "t", 2, ORDER ) ).contains( "FETCH FIRST 2 ROWS ONLY" );
		assertThat( JDBCStore.buildEvictionSQL( DatabaseVendor.HSQLDB, "t", 2, ORDER ) ).contains( "FETCH FIRST 2 ROWS ONLY" );
		assertThat( JDBCStore.buildEvictionSQL( DatabaseVendor.ORACLE, "t", 2, ORDER ) ).contains( "FETCH FIRST 2 ROWS ONLY" );
		assertThat( JDBCStore.buildEvictionSQL( DatabaseVendor.POSTGRESQL, "t", 2, ORDER ) ).contains( "LIMIT 2" );
		assertThat( JDBCStore.buildEvictionSQL( DatabaseVendor.MYSQL, "t", 2, ORDER ) ).contains( "LIMIT 2" );
		assertThat( JDBCStore.buildEvictionSQL( DatabaseVendor.SQLSERVER, "t", 2, ORDER ) ).startsWith( "DELETE TOP (2)" );
	}
}
