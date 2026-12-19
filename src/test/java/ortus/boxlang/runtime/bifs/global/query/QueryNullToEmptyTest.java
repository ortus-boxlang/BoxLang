/**
 * [BoxLang]
 *
 * Copyright [2023] [Ortus Solutions, Corp]
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the
 * License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS"
 * BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the specific language
 * governing permissions and limitations under the License.
 */
package ortus.boxlang.runtime.bifs.global.query;

import static com.google.common.truth.Truth.assertThat;

import java.sql.Types;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.scopes.IScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.scopes.VariablesScope;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.Query;
import ortus.boxlang.runtime.types.QueryColumnType;
import ortus.boxlang.runtime.types.Struct;

public class QueryNullToEmptyTest {

	/**
	 * Shared runtime instance used by every test in this class.
	 */
	static BoxRuntime	instance;

	/**
	 * Context used to execute BoxLang source in each test.
	 */
	IBoxContext			context;

	/**
	 * Variables scope for the current test context.
	 */
	IScope				variables;

	/**
	 * Key of the variable holding the query result in test scripts.
	 */
	static Key			result	= new Key( "result" );

	/**
	 * Initializes the shared runtime before any tests run.
	 */
	@BeforeAll
	public static void setUp() {
		instance = BoxRuntime.getInstance( true );
	}

	/**
	 * Creates a fresh context and variables scope before each test.
	 */
	@BeforeEach
	public void setupEach() {
		context		= new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		variables	= context.getScopeNearby( VariablesScope.name );
	}

	/**
	 * Verifies that empty strings in non-string columns are normalized to null when rows are passed to queryNew.
	 */
	@DisplayName( "queryNew coerces empty strings to null for non-string columns when queryNullToEmpty is enabled" )
	@Test
	public void testQueryNewCoercesEmptyStrings() {
		try {
			Query.queryNullToEmpty = true;
			instance.executeSource(
			    """
			    result = queryNew( "name,num,created", "string,integer,date", [ [ "", "", "" ] ] );
			    result2 = queryNew( "name,num,created", "string,integer,date", { name: "", num: "", created: "" } );
			    """,
			    context
			);
			Query		qry	= variables.getAsQuery( result );
			Object[]	row	= qry.getData().get( 0 );
			assertThat( row[ 0 ] ).isEqualTo( "" );
			assertThat( row[ 1 ] ).isNull();
			assertThat( row[ 2 ] ).isNull();

			Query		qry2	= variables.getAsQuery( Key.of( "result2" ) );
			Object[]	row2	= qry2.getData().get( 0 );
			assertThat( row2[ 0 ] ).isEqualTo( "" );
			assertThat( row2[ 1 ] ).isNull();
			assertThat( row2[ 2 ] ).isNull();
		} finally {
			Query.queryNullToEmpty = false;
		}
	}

	/**
	 * Verifies that empty strings passed to queryAddRow as an array or struct become null on non-string columns.
	 */
	@DisplayName( "queryAddRow coerces empty strings to null for non-string columns when queryNullToEmpty is enabled" )
	@Test
	public void testQueryAddRowCoercesEmptyStrings() {
		try {
			Query.queryNullToEmpty = true;
			instance.executeSource(
			    """
			    q = queryNew( "name,num", "string,integer" );
			    queryAddRow( q, [ "", "" ] );
			    queryAddRow( q, { name: "", num: "" } );
			    result = q;
			    """,
			    context
			);
			Query		qry		= variables.getAsQuery( result );
			Object[]	row1	= qry.getData().get( 0 );
			Object[]	row2	= qry.getData().get( 1 );
			assertThat( row1[ 0 ] ).isEqualTo( "" );
			assertThat( row1[ 1 ] ).isNull();
			assertThat( row2[ 0 ] ).isEqualTo( "" );
			assertThat( row2[ 1 ] ).isNull();
		} finally {
			Query.queryNullToEmpty = false;
		}
	}

	/**
	 * Verifies that empty strings passed to queryAddRow as arrays of arrays or arrays of structs become null on
	 * non-string columns.
	 */
	@DisplayName( "queryAddRow coerces empty strings for multiple rows when queryNullToEmpty is enabled" )
	@Test
	public void testQueryAddRowMultipleRowsCoercesEmptyStrings() {
		try {
			Query.queryNullToEmpty = true;
			instance.executeSource(
			    """
			    q = queryNew( "name,num", "string,integer" );
			    queryAddRow( q, [ [ "", "" ], [ "", "" ] ] );
			    queryAddRow( q, [ { name: "", num: "" }, { name: "", num: "" } ] );
			    result = q;
			    """,
			    context
			);
			Query qry = variables.getAsQuery( result );
			assertThat( qry.size() ).isEqualTo( 4 );
			for ( int i = 0; i < 4; i++ ) {
				Object[] row = qry.getData().get( i );
				assertThat( row[ 0 ] ).isEqualTo( "" );
				assertThat( row[ 1 ] ).isNull();
			}
		} finally {
			Query.queryNullToEmpty = false;
		}
	}

	/**
	 * Verifies that querySetCell coerces empty strings to null for non-string columns.
	 */
	@DisplayName( "querySetCell coerces empty strings to null for non-string columns when queryNullToEmpty is enabled" )
	@Test
	public void testQuerySetCellCoercesEmptyStrings() {
		try {
			Query.queryNullToEmpty = true;
			instance.executeSource(
			    """
			    q = queryNew( "name,num", "string,integer", [ [ "John", 1 ] ] );
			    querySetCell( q, "name", "", 1 );
			    querySetCell( q, "num", "", 1 );
			    result = q;
			    """,
			    context
			);
			Query		qry	= variables.getAsQuery( result );
			Object[]	row	= qry.getData().get( 0 );
			assertThat( row[ 0 ] ).isEqualTo( "" );
			assertThat( row[ 1 ] ).isNull();
		} finally {
			Query.queryNullToEmpty = false;
		}
	}

	/**
	 * Verifies that querySetRow coerces empty strings to null for non-string columns for both array and struct input.
	 */
	@DisplayName( "querySetRow coerces empty strings to null for non-string columns when queryNullToEmpty is enabled" )
	@Test
	public void testQuerySetRowCoercesEmptyStrings() {
		try {
			Query.queryNullToEmpty = true;
			instance.executeSource(
			    """
			    q = queryNew( "name,num", "string,integer" );
			    queryAddRow( q, [ "John", 1 ] );
			    queryAddRow( q, [ "Jane", 2 ] );
			    querySetRow( q, 1, [ "", "" ] );
			    querySetRow( q, 1, { name: "", num: "" } );
			    result = q;
			    """,
			    context
			);
			Query		qry	= variables.getAsQuery( result );
			Object[]	row	= qry.getData().get( 0 );
			assertThat( row[ 0 ] ).isEqualTo( "" );
			assertThat( row[ 1 ] ).isNull();
		} finally {
			Query.queryNullToEmpty = false;
		}
	}

	/**
	 * Verifies that queryAddColumn coerces empty strings to null for non-string columns for both explicit and default
	 * column data.
	 */
	@DisplayName( "queryAddColumn coerces empty strings to null for non-string columns when queryNullToEmpty is enabled" )
	@Test
	public void testQueryAddColumnCoercesEmptyStrings() {
		try {
			Query.queryNullToEmpty = true;
			instance.executeSource(
			    """
			    q = queryNew( "name", "string" );
			    queryAddRow( q, [ "John" ] );
			    queryAddRow( q, [ "Jane" ] );
			    queryAddColumn( q, "explicitNum", "integer", [ "", "" ] );
			    queryAddColumn( q, "defaultNum", "integer" );
			    result = q;
			    """,
			    context
			);
			Query		qry		= variables.getAsQuery( result );
			Object[]	row1	= qry.getData().get( 0 );
			Object[]	row2	= qry.getData().get( 1 );
			assertThat( row1[ 1 ] ).isNull();
			assertThat( row1[ 2 ] ).isNull();
			assertThat( row2[ 1 ] ).isNull();
			assertThat( row2[ 2 ] ).isNull();
		} finally {
			Query.queryNullToEmpty = false;
		}
	}

	/**
	 * Verifies that direct column and row assignments coerce empty strings to null for non-string columns.
	 */
	@DisplayName( "Direct assignments coerce empty strings to null for non-string columns when queryNullToEmpty is enabled" )
	@Test
	public void testDirectAssignmentsCoerceEmptyStrings() {
		try {
			Query.queryNullToEmpty = true;
			instance.executeSource(
			    """
			    q = queryNew( "name,num", "string,integer", [ [ "John", 1 ] ] );
			    q.name[ 1 ] = "";
			    q.num[ 1 ] = "";
			    q.name = "";
			    q.num = "";
			    result = q;
			    """,
			    context
			);
			Query		qry	= variables.getAsQuery( result );
			Object[]	row	= qry.getData().get( 0 );
			assertThat( row[ 0 ] ).isEqualTo( "" );
			assertThat( row[ 1 ] ).isNull();
		} finally {
			Query.queryNullToEmpty = false;
		}
	}

	/**
	 * Verifies that query append, prepend, insertAt, and slice preserve normalized values without altering them.
	 */
	@DisplayName( "Query copy operations preserve normalized values when queryNullToEmpty is enabled" )
	@Test
	public void testCopyOperationsPreserveNormalizedValues() {
		try {
			Query.queryNullToEmpty = true;
			instance.executeSource(
			    """
			    src = queryNew( "name,num", "string,integer", [ [ "", "" ] ] );
			    tgt = queryNew( "name,num", "string,integer", [ [ "John", 1 ] ] );
			    queryAppend( tgt, src );
			    sliced = querySlice( src, 1, 1 );
			    inserted = queryNew( "name,num", "string,integer", [ [ "Jane", 2 ] ] );
			    queryInsertAt( inserted, src, 0 );
			    prepended = queryNew( "name,num", "string,integer", [ [ "Bob", 3 ] ] );
			    queryPrepend( prepended, src );
			    """,
			    context
			);

			Query tgt = variables.getAsQuery( Key.of( "tgt" ) );
			assertThat( tgt.size() ).isEqualTo( 2 );
			assertThat( tgt.getData().get( 0 )[ 0 ] ).isEqualTo( "John" );
			assertThat( tgt.getData().get( 0 )[ 1 ] ).isEqualTo( 1 );
			assertThat( tgt.getData().get( 1 )[ 0 ] ).isEqualTo( "" );
			assertThat( tgt.getData().get( 1 )[ 1 ] ).isNull();

			Query sliced = variables.getAsQuery( Key.of( "sliced" ) );
			assertThat( sliced.size() ).isEqualTo( 1 );
			assertThat( sliced.getData().get( 0 )[ 0 ] ).isEqualTo( "" );
			assertThat( sliced.getData().get( 0 )[ 1 ] ).isNull();

			Query inserted = variables.getAsQuery( Key.of( "inserted" ) );
			assertThat( inserted.size() ).isEqualTo( 2 );
			assertThat( inserted.getData().get( 0 )[ 0 ] ).isEqualTo( "" );
			assertThat( inserted.getData().get( 0 )[ 1 ] ).isNull();
			assertThat( inserted.getData().get( 1 )[ 0 ] ).isEqualTo( "Jane" );
			assertThat( inserted.getData().get( 1 )[ 1 ] ).isEqualTo( 2 );

			Query src = variables.getAsQuery( Key.of( "src" ) );
			assertThat( src.size() ).isEqualTo( 2 );
			assertThat( src.getData().get( 0 )[ 0 ] ).isEqualTo( "" );
			assertThat( src.getData().get( 0 )[ 1 ] ).isNull();
			assertThat( src.getData().get( 1 )[ 0 ] ).isEqualTo( "Bob" );
			assertThat( src.getData().get( 1 )[ 1 ] ).isEqualTo( 3 );
		} finally {
			Query.queryNullToEmpty = false;
		}
	}

	/**
	 * Verifies that the Java query mutation methods coerce empty strings to null for non-string columns.
	 */
	@DisplayName( "Java query mutation methods coerce empty strings to null for non-string columns" )
	@Test
	public void testJavaMutationMethodsCoerceEmptyStrings() {
		try {
			Query.queryNullToEmpty = true;
			Query qry = new Query();
			qry.addColumn( Key.of( "num" ), QueryColumnType.INTEGER );
			qry.addRow( new Object[] { 1 } );
			qry.setCell( Key.of( "num" ), 0, "" );
			assertThat( qry.getData().get( 0 )[ 0 ] ).isNull();

			qry.getData().get( 0 )[ 0 ] = 1;
			qry.setCell( Key.of( "num" ), 0, "", context );
			assertThat( qry.getData().get( 0 )[ 0 ] ).isNull();

			qry.getData().get( 0 )[ 0 ] = 1;
			qry.getColumn( Key.of( "num" ) ).setCell( 0, "" );
			assertThat( qry.getData().get( 0 )[ 0 ] ).isNull();

			qry.getData().get( 0 )[ 0 ] = 1;
			qry.getColumn( Key.of( "num" ) ).setCell( 0, "", context );
			assertThat( qry.getData().get( 0 )[ 0 ] ).isNull();

			qry.addColumn( Key.of( "num2" ), QueryColumnType.INTEGER, new Object[] { "" } );
			assertThat( qry.getData().get( 0 )[ 1 ] ).isNull();

			qry.addColumn( Key.of( "num3" ), QueryColumnType.INTEGER, new Object[] { "" }, Types.INTEGER );
			assertThat( qry.getData().get( 0 )[ 2 ] ).isNull();

			qry.addRowDefaultMissing( new Object[] { "" } );
			assertThat( qry.getData().get( 1 )[ 0 ] ).isNull();

			Array row = new Array();
			row.add( "" );
			qry.addRow( row, null );
			assertThat( qry.getData().get( 2 )[ 0 ] ).isNull();

			qry.add( Struct.of( Key.of( "num" ), "", Key.of( "num2" ), "", Key.of( "num3" ), "" ) );
			Object[] addedRow = qry.getData().get( 3 );
			assertThat( addedRow[ 0 ] ).isNull();
			assertThat( addedRow[ 1 ] ).isNull();
			assertThat( addedRow[ 2 ] ).isNull();
		} finally {
			Query.queryNullToEmpty = false;
		}
	}
}
