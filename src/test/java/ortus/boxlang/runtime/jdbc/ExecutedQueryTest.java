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

package ortus.boxlang.runtime.jdbc;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.SQLException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.types.exceptions.DatabaseException;

public class ExecutedQueryTest {

	@DisplayName( "A driver NPE from getResultSet() after a failed execute surfaces the original SQLException as a DatabaseException (BL-2850)" )
	@Test
	void testNullPointerFromGetResultSetAfterFailedExecute() throws SQLException {
		BoxStatement statement = mock( BoxStatement.class, RETURNS_DEEP_STUBS );
		// SQLite throws an NPE here because the failed statement has no native pointer
		when( statement.getResultSet() ).thenThrow( new NullPointerException( "this.pointer is null" ) );
		when( statement.getConnection().getMetaData().getDriverName() ).thenReturn( "SQLite JDBC" );
		when( statement.getUpdateCount() ).thenReturn( -1 );
		when( statement.isClosed() ).thenReturn( true );

		SQLException		initial	= new SQLException( "no such table: nope" );
		DatabaseException	thrown	= assertThrows(
		    DatabaseException.class,
		    () -> ExecutedQuery.fromPendingQuery( mock( PendingQuery.class ), statement, 0L, true, initial, mock( IBoxContext.class ) )
		);
		assertThat( thrown.getMessage() ).contains( "no such table" );
	}

	@DisplayName( "A NullPointerException with no prior execution error is not swallowed" )
	@Test
	void testNullPointerWithoutPriorErrorPropagates() throws SQLException {
		BoxStatement statement = mock( BoxStatement.class, RETURNS_DEEP_STUBS );
		when( statement.getResultSet() ).thenThrow( new NullPointerException( "boom" ) );
		when( statement.getConnection().getMetaData().getDriverName() ).thenReturn( "SQLite JDBC" );

		assertThrows(
		    NullPointerException.class,
		    () -> ExecutedQuery.fromPendingQuery( mock( PendingQuery.class ), statement, 0L, true, null, mock( IBoxContext.class ) )
		);
	}
}
