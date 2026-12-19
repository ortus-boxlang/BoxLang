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
package ortus.boxlang.runtime.types;

import java.io.Serializable;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.bifs.BoxMemberExpose;
import ortus.boxlang.runtime.bifs.MemberDescriptor;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.RequestBoxContext;
import ortus.boxlang.runtime.dynamic.IReferenceable;
import ortus.boxlang.runtime.dynamic.casters.ArrayCaster;
import ortus.boxlang.runtime.dynamic.casters.CastAttempt;
import ortus.boxlang.runtime.dynamic.casters.StructCaster;
import ortus.boxlang.runtime.events.BoxEvent;
import ortus.boxlang.runtime.interop.DynamicInteropService;
import ortus.boxlang.runtime.jdbc.BoxStatement;
import ortus.boxlang.runtime.jdbc.drivers.GenericJDBCDriver;
import ortus.boxlang.runtime.jdbc.drivers.IJDBCDriver;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.FunctionService;
import ortus.boxlang.runtime.services.InterceptorService;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.types.exceptions.DatabaseException;
import ortus.boxlang.runtime.types.meta.BoxMeta;
import ortus.boxlang.runtime.types.meta.QueryMeta;
import ortus.boxlang.runtime.types.unmodifiable.UnmodifiableQuery;
import ortus.boxlang.runtime.util.DuplicationUtil;

/**
 * Represents a BoxLang Query object that stores tabular data.
 *
 * This class implements multiple interfaces:
 * - IType: for BoxLang type system integration
 * - IReferenceable: for dynamic property/method access
 * - Collection<IStruct>: for Java collection operations
 * - Serializable: for persistence support
 *
 * The Query object stores data as a list of row arrays, with column metadata maintained
 * separately. It provides thread-safe operations for manipulating the data and
 * supports JDBC ResultSet integration.
 *
 * Key features:
 * - Dynamic column addition/removal
 * - Row manipulation (add, delete, swap)
 * - Conversion to/from other data structures
 * - Query metadata support
 * - Collection interface implementation
 * - Optimized data storage with lazy initialization
 *
 * @since 1.0.0
 */
public class Query implements IType, IReferenceable, Collection<IStruct>, Serializable {

	/**
	 * -----------------------------------------------------------
	 * Static Constants
	 * -----------------------------------------------------------
	 */

	private static final InterceptorService	interceptorService							= BoxRuntime.getInstance().getInterceptorService();

	private static final FunctionService	functionService								= BoxRuntime.getInstance().getFunctionService();

	private static final long				serialVersionUID							= 1L;

	/**
	 * Flag to allow compat to influence the empty-string-to-null coercion when setting cell values to an empty string on a non-string-typed column.
	 */
	public static boolean					queryNullToEmpty							= false;

	/**
	 * Flag to allow compat to permit reading from row indexes beyond the current record count,
	 * returning an empty string instead of throwing an exception. Row indexes below 1 (0-based negative)
	 * still throw regardless of this flag. This mirrors the relaxed behavior of certain CFML engines.
	 * 
	 * TODO: Disable this and enable with compat, but we have bugs related to safe access that need fixed first
	 */
	public static boolean					allowAccessToNonExistentRows				= true;

	/**
	 * This is usedin the compat module. We don't enforce this when building a query from JDBC since we already have a JSON interceptor in the
	 * compat module that takes care of that. But we also need to enforce this when getting a query row as a struct and I don't want to fire a potentially
	 * large number of interceptor calls, so adding this flag here specifically for that. This behavior is very specific to Adobe's handling of JDBC queries.
	 * It affects
	 * - row to struct logic
	 * - only on Adobe
	 * - only when compat’s transpiler.upperCaseKeys module setting is true  (this is what drives the JSON serialization interceptor logic)
	 * - only when the query was populated from JDBC
	 * 
	 * The compat module is responsible for flipping this flag when the conditions described above are met.
	 */
	public static boolean					upperCaseColumnNamesInStructForJDBCQueries	= false;

	/**
	 * -----------------------------------------------------------
	 * Properties
	 * -----------------------------------------------------------
	 */

	/**
	 * Query data as List of arrays
	 */
	private volatile List<Object[]>			data;

	/**
	 * Size of the query, used for collection methods
	 * This is an AtomicInteger so that it can be modified from multiple threads
	 * safely.
	 */
	protected AtomicInteger					size										= new AtomicInteger( 0 );

	/**
	 * Actual size of the data list, used to track how many rows have been added
	 * This is volatile so that it can be updated from multiple threads
	 * safely.
	 */
	private volatile int					actualSize									= 0;

	/**
	 * Map of column definitions
	 */
	private volatile Map<Key, QueryColumn>	columns										= Collections.synchronizedMap( new LinkedHashMap<Key, QueryColumn>() );

	/**
	 * Metadata object
	 */
	public transient QueryMeta				$bx;

	/**
	 * Denormalized list of column names for fast access. Initialized on first use.
	 */
	private transient String				columnNameList								= null;

	/**
	 * Denormalized array of column names for fast access. Initialized on first use.
	 */
	private transient Array					columnNameArray								= null;

	/**
	 * This is to be used in conjunction with the upperCaseColumnNamesInStructForJDBCQueries flag
	 * to determine if column names should be uppercased when populating structs from JDBC queries.
	 * We can use it for other things if we need, but that's the only original reason for it.
	 */
	private boolean							fromJDBC									= false;

	/**
	 * Create a new query with additional metadata
	 *
	 * @param meta Struct of metadata, most likely JDBC metadata such as sql, cache parameters, etc.
	 */
	public Query( IStruct meta, int initialSize ) {
		initialSize		= Math.max( initialSize, ChunkedArrayList.DEFAULT_CHUNK_SIZE );
		this.data		= ChunkedArrayList.ofNulls( initialSize );
		this.actualSize	= initialSize;
	}

	/**
	 * Create a new query with additional metadata
	 *
	 * @param meta Struct of metadata, most likely JDBC metadata such as sql, cache parameters, etc.
	 */
	public Query( IStruct meta ) {
		this( meta, 0 );
	}

	/**
	 * Create a new query with a default (empty) metadata struct
	 */
	public Query() {
		this( new Struct( IStruct.TYPES.SORTED ), 0 );
	}

	/**
	 * Create a new query with a default (empty) metadata struct
	 */
	public Query( int initialSize ) {
		this( new Struct( IStruct.TYPES.SORTED ), initialSize );
	}

	/**
	 * Create a new query with a pre-defined map of columns
	 * This will not add any data to the query, just the columns.
	 * The columns are cloned and indexed based on the order in the map.
	 *
	 * @param columns Map of column names to QueryColumn objects
	 */
	public Query( Map<Key, QueryColumn> columns ) {
		this();
		int index = 0;
		for ( Map.Entry<Key, QueryColumn> entry : columns.entrySet() ) {
			this.columns.put( entry.getKey(), entry.getValue().clone( this, index++ ) );
		}
	}

	/**
	 * Create a new query and populate it from the given JDBC ResultSet.
	 *
	 * @param statement BoxStatement instance.
	 * @param resultSet JDBC result set.
	 */
	public static Query fromResultSet( BoxStatement statement, ResultSet resultSet ) {
		return fromResultSet( statement, resultSet, -1 );
	}

	/**
	 * Create a new query and populate it from the given JDBC ResultSet.
	 *
	 * @param statement BoxStatement instance.
	 * @param resultSet JDBC result set.
	 * @param maxRows   Maximum number of rows to fetch, -1 for all rows.
	 */
	public static Query fromResultSet( BoxStatement statement, ResultSet resultSet, int maxRows ) {
		Query query = new Query().setFromJDBC( true );

		if ( resultSet == null ) {
			return query;
		}

		try {
			IJDBCDriver			driver				= statement.getBoxConnection().getDataSource()
			    .getConfiguration()
			    .getDriver();
			ResultSetMetaData	resultSetMetaData	= resultSet.getMetaData();
			int					columnCount			= resultSetMetaData.getColumnCount();
			// This will map which column in the JDBC result corresponds with the ordinal position of each query column
			List<Integer>		columnMapList		= new ArrayList<>();
			// This will store the SQL types for each column in the order they are added to the query
			int[]				columnSQLTypes		= new int[ columnCount ];

			int					emptyCounter		= 0;
			// The column count starts from 1
			for ( int i = 1; i <= columnCount; i++ ) {
				String label = resultSetMetaData.getColumnLabel( i );
				if ( label.isBlank() ) {
					label = "column_" + ( emptyCounter++ );
				}
				Key colName = Key.of( label );
				// If we haven't hit this column name before....
				if ( !query.hasColumn( colName ) ) {
					// Add it
					query.addColumn(
					    colName,
					    driver.mapSQLTypeToQueryColumnType( resultSetMetaData.getColumnType( i ) ),
					    resultSetMetaData.getColumnType( i ) );
					// And remember this col possition as where the data will come from
					columnMapList.add( i );
					// Store the SQL type for this column (columnMapList.size() - 1 is the current column index)
					columnSQLTypes[ i - 1 ] = resultSetMetaData.getColumnType( i );

					// Capture rich JDBC metadata on the column
					QueryColumn col = query.getColumn( colName );
					try {
						col.setNullable( resultSetMetaData.isNullable( i ) != ResultSetMetaData.columnNoNulls );
						col.setReadOnly( resultSetMetaData.isReadOnly( i ) || resultSetMetaData.isAutoIncrement( i ) );
						int scale = resultSetMetaData.getScale( i );
						col.setDecimals( scale > 0 ? scale : null );
						col.setMaxLength( resultSetMetaData.getColumnDisplaySize( i ) );
					} catch ( SQLException e ) {
						// Some JDBC drivers don't support all metadata methods — leave as null
					}
				}
			}

			// Native array for super fast access
			int[] columnMap = columnMapList.stream().mapToInt( i -> i ).toArray();
			// Update, may be smaller now if there were duplicate column names
			columnCount = columnMap.length;
			QueryColumn[]	queryColumns	= query.getColumns().values().toArray( QueryColumn[]::new );
			int				rowCount		= 0;
			while ( resultSet.next() && ( maxRows == -1 || rowCount < maxRows ) ) {
				rowCount++;
				Object[] row = new Object[ columnCount ];
				for ( int i = 0; i < columnCount; i++ ) {
					// Get the data in the JDBC column based on our column map and use the corresponding SQL type
					// columnSQLTypes is indexed by JDBC column position (0-based), so we use columnMap[i] - 1
					// to look up the type for the correct JDBC column, even when duplicate column labels
					// caused columnMap to be smaller than the original column count.
					row[ i ] = driver.transformValue( columnSQLTypes[ columnMap[ i ] - 1 ], resultSet.getObject( columnMap[ i ] ), statement );
				}
				query.addRow( row );
			}
		} catch ( SQLException e ) {
			throw new DatabaseException( e );
		}

		query.truncateInternal();
		return query;
	}

	/**
	 * Create a new query with columns and data
	 *
	 * @param columnNames List of column names
	 * @param columnTypes List of column types
	 * @param rowData     List of row data
	 *
	 * @return Query object
	 */
	/**
	 * @deprecated Use {@link #fromArray(Array, Array, Object, IBoxContext)} instead.
	 */
	@Deprecated
	public static Query fromArray( Array columnNames, Array columnTypes, Object rowData ) {
		return fromArray( columnNames, columnTypes, rowData, null );
	}

	/**
	 * Create a new query with columns and data, casting values to the appropriate column types
	 * if a context is provided.
	 *
	 * @param columnNames List of column names
	 * @param columnTypes List of column types
	 * @param rowData     List of row data
	 * @param context     The context to use for type casting, or null to skip casting
	 *
	 * @return Query object
	 */
	public static Query fromArray( Array columnNames, Array columnTypes, Object rowData, IBoxContext context ) {
		Query	q	= new Query();
		int		i	= 0;
		for ( var columnName : columnNames ) {
			q.addColumn( Key.of( columnName ), QueryColumnType.fromString( ( String ) columnTypes.get( i ) ) );
			i++;
		}
		if ( rowData == null ) {
			return q;
		}
		q.addData( rowData, context );
		return q;
	}

	/**
	 * Get the list of column definitions for this query
	 *
	 * @return map of columns
	 */
	public Map<Key, QueryColumn> getColumns() {
		return this.columns;
	}

	/**
	 * Here for CF compat. Returns the 1-based index of the given column name
	 * 
	 * @param name column name
	 * 
	 * @return 1-based index of the column, or 0 if not found
	 */
	public int findColumn( String name ) {
		Key	keyName	= Key.of( name );
		int	index	= 1; // 1-based index
		for ( Key key : columns.keySet() ) {
			if ( key.equals( keyName ) ) {
				return index;
			}
			index++;
		}
		return 0;
	}

	/**
	 * Clone the columns of this query and return a new QueryColumn map.
	 * Note, the columns will STILL point to the original query object and will have the original indexes.
	 */
	public Map<Key, QueryColumn> cloneColumns() {
		var newColumns = Collections.synchronizedMap( new LinkedHashMap<Key, QueryColumn>() );
		for ( Map.Entry<Key, QueryColumn> entry : this.columns.entrySet() ) {
			newColumns.put( entry.getKey(), entry.getValue().clone() );
		}
		return newColumns;
	}

	/**
	 * Set the columns for this query. This will overwrite any existing index and query target.
	 */
	public Query setColumns( Map<Key, QueryColumn> columns ) {
		this.columns = columns;
		// Re-index the columns
		int index = 0;
		for ( QueryColumn column : columns.values() ) {
			column.setIndex( index++ );
			column.setQuery( this );
		}
		return this;
	}

	/**
	 * Does this query have columns?
	 *
	 * @return true if query has columns
	 */
	public boolean hasColumns() {
		return !columns.isEmpty();
	}

	/**
	 * Does this query have a specific column?
	 *
	 * @return true if query has column
	 */
	public boolean hasColumn( Key name ) {
		return columns.containsKey( name );
	}

	/**
	 * Get the data for this query
	 * This method is really only for debugging and the underlying List you get will
	 * not be synchronized with the query.
	 *
	 * @return list of arrays of data
	 */
	public List<Object[]> getData() {
		truncateInternal();
		return data;
	}

	/**
	 * Set the data for this query
	 *
	 * @param data List of arrays representing the row data
	 */
	public void setData( List<Object[]> data ) {
		this.data = data;
		size.set( data.size() );
		actualSize = data.size();
	}

	/**
	 * Add a column to the query, populated with nulls
	 *
	 * @param name column name
	 * @param type column type
	 *
	 * @return this query
	 */
	public Query addColumn( Key name, QueryColumnType type ) {
		return addColumn( name, type, null, ( Integer ) null );
	}

	/**
	 * Add a column to the query, populated with nulls
	 *
	 * @param name column name
	 * @param type column type
	 *
	 * @return this query
	 */
	public Query addColumn( Key name, QueryColumnType type, Integer SQLType ) {
		return addColumn( name, type, null, SQLType );
	}

	/**
	 * Add a column to the query, populated with provided data. If the data array is
	 * shorter than the current number of rows, the remaining rows will be
	 * populated with nulls.
	 *
	 * @param name       column name
	 * @param type       column type
	 * @param columnData array of data to populate the column with, can be null
	 *
	 * @return this query
	 */
	public Query addColumn( Key name, QueryColumnType type, Object[] columnData ) {
		return addColumn( name, type, columnData, ( Integer ) null );
	}

	/**
	 * Add a column to the query, populated with provided data. If the data array is
	 * shorter than the current number of rows, the remaining rows will be
	 * populated with nulls.
	 *
	 * @param name       column name
	 * @param type       column type
	 * @param columnData array of data to populate the column with, can be null
	 * @param SQLType    original SQL type of the column, can be null
	 *
	 * @return this query
	 */
	public Query addColumn( Key name, QueryColumnType type, Object[] columnData, Integer SQLType ) {
		return addColumn( name, type, columnData, SQLType, null );
	}

	/**
	 * Add a column to the query, populated with provided data, casting values using the provided context.
	 *
	 * @param name       column name
	 * @param type       column type
	 * @param columnData array of data to populate the column with, can be null
	 * @param context    the context to use for type casting, or null to skip casting
	 *
	 * @return this query
	 */
	public Query addColumn( Key name, QueryColumnType type, Object[] columnData, IBoxContext context ) {
		return addColumn( name, type, columnData, null, context );
	}

	/**
	 * Add a column to the query, populated with provided data. If the data array is
	 * shorter than the current number of rows, the remaining rows will be
	 * populated with nulls.
	 *
	 * @param name       column name
	 * @param type       column type
	 * @param columnData array of data to populate the column with, can be null
	 * @param SQLType    original SQL type of the column, can be null
	 * @param context    the context to use for type casting, or null to skip casting
	 *
	 * @return this query
	 */
	public synchronized Query addColumn( Key name, QueryColumnType type, Object[] columnData, Integer SQLType, IBoxContext context ) {
		// check if column name already exists
		int	index		= -1;
		int	newColIndex	= getColumns().size();
		// Get index from linked map of where the key exists already
		for ( Key key : columns.keySet() ) {
			index++;
			if ( key.equals( name ) ) {
				newColIndex = index;
				break;
			}
		}
		columns.put( name, createQueryColumn( name, type, newColIndex, SQLType ) );
		Object[] normalizedColumnData = columnData;
		if ( columnData != null ) {
			normalizedColumnData = new Object[ columnData.length ];
			for ( int i = 0; i < columnData.length; i++ ) {
				normalizedColumnData[ i ] = transformValue( context, type, columnData[ i ] );
			}
		}
		if ( size.get() > 0 ) {
			// loop over data and replace each array with a new array having an additional
			// null at the end
			for ( int i = 0; i < size.get(); i++ ) {
				Object[]	row		= data.get( i );
				Object[]	newRow	= new Object[ row.length + 1 ];
				System.arraycopy( row, 0, newRow, 0, row.length );
				if ( normalizedColumnData != null && i < normalizedColumnData.length ) {
					newRow[ newColIndex ] = normalizedColumnData[ i ];
				}
				data.set( i, newRow );
			}
		} else if ( normalizedColumnData != null ) {
			// loop over column data and add that many rows with an array as big as their
			// are columns
			for ( Object columnDatum : normalizedColumnData ) {
				Object[] row = new Object[ columns.size() ];
				row[ newColIndex ] = columnDatum;
				addRow( row );
			}
		}
		invalidateColumnCaches();
		return this;
	}

	/**
	 * Invalidate cached column name data. Called when columns are added, removed, or renamed.
	 */
	void invalidateColumnCaches() {
		this.columnNameList		= null;
		this.columnNameArray	= null;
		if ( this.$bx != null ) {
			this.$bx.buildColumnsMeta();
		}
	}

	/**
	 * Abstraction for creating a new column so we can re-use logic easier between normal and Unmodifiable queries
	 *
	 * @param name  column name
	 * @param type  column type
	 * @param index column index
	 *
	 * @return QueryColumn object
	 */
	protected QueryColumn createQueryColumn( Key name, QueryColumnType type, int index ) {
		return new QueryColumn( name, type, this, index );
	}

	/**
	 * Abstraction for creating a new column so we can re-use logic easier between normal and Unmodifiable queries
	 *
	 * @param name    column name
	 * @param type    column type
	 * @param index   column index
	 * @param SQLType original SQL type
	 *
	 * @return QueryColumn object
	 */
	protected QueryColumn createQueryColumn( Key name, QueryColumnType type, int index, Integer SQLType ) {
		return new QueryColumn( name, type, this, index, SQLType );
	}

	/**
	 * Get all data in a column as a Java Object[]
	 * Data is copied, so re-assignments into the array will not be reflected in the
	 * query.
	 * Mutating a complex object in the array will be reflected in the query.
	 *
	 * @param name column name
	 *
	 * @return array of column data
	 */
	public Object[] getColumnData( Key name ) {
		int			index		= getColumn( name ).getIndex();
		Object[]	columnData	= new Object[ size.get() ];
		for ( int i = 0; i < size.get(); i++ ) {
			Object value = data.get( i )[ index ];
			if ( queryNullToEmpty && value == null ) {
				value = "";
			}
			columnData[ i ] = value;
		}
		return columnData;
	}

	/**
	 * Get all data in a column as an BoxLang Array
	 * Data is copied, so re-assignments into the array will not be reflected in the
	 * query.
	 * Mutating a complex object in the array will be reflected in the query.
	 *
	 * @param name column name
	 *
	 * @return array of column data
	 */
	public Array getColumnDataAsArray( Key name ) {
		return Array.fromArray( getColumnData( name ) );
	}

	/**
	 * Get the index of a column
	 *
	 * @param name column name
	 *
	 * @return index of column, or -1 if not found
	 */
	public int getColumnIndex( Key name ) {
		int index = 0;
		for ( QueryColumn column : columns.values() ) {
			if ( column.getName().equals( name ) ) {
				return index;
			}
			index++;
		}
		return -1;
	}

	/**
	 * Get the QueryColumn object for a column
	 * Throws an exception if the column doesn't exist
	 *
	 * @param name column name
	 *
	 * @return QueryColumn object
	 */
	public QueryColumn getColumn( Key name ) {
		QueryColumn column = columns.get( name );
		if ( column == null ) {
			throw new BoxRuntimeException( "Column '" + name + "' does not exist in query" );
		}
		return column;
	}

	/**
	 * Get the QueryColumn meta object for a column
	 *
	 * Same as getBoxMeta().getColumnsMeta().get( name )
	 *
	 * @param name column name
	 *
	 * @return QueryColumn meta object
	 */
	public IStruct getColumnMeta( Key name ) {
		IStruct columnMeta = ( IStruct ) getBoxMeta().getColumnsMeta().get( name );
		if ( columnMeta == null ) {
			throw new BoxRuntimeException( "Column '" + name + "' does not exist in query" );
		}
		return columnMeta;
	}

	/**
	 * Get the meta for all columns
	 *
	 * Same as getBoxMeta().getColumnsMeta()
	 *
	 * @return Struct of column meta
	 */
	public IStruct getColumnMeta() {
		return getBoxMeta().getColumnsMeta();
	}

	/**
	 * Get the QueryColumn object for a column
	 * Throws an exception if the column doesn't exist
	 *
	 * This method for CF/Lucee compat
	 *
	 * @param name column name
	 *
	 * @return QueryColumn object
	 */
	public QueryColumn getColumn( String name ) {
		return getColumn( Key.of( name ) );
	}

	/**
	 * Get data for a row as an array. 0-based index!
	 * Array is passed by reference and changes made to it will be reflected in the
	 * query.
	 *
	 * @param index row index, starting at 0
	 *
	 * @return array of row data
	 */
	public Object[] getRow( int index ) {
		validateRow( index );
		return data.get( index );
	}

	/**
	 * Insert a query into this query at a specific position
	 *
	 * @param position position to insert at
	 * @param target   query to insert
	 *
	 * @throws BoxRuntimeException if the query columns do not match
	 *
	 * @return this query
	 */
	public Query insertQueryAt( int position, Query target ) {
		// Validate that the incoming query has the same columns as this query
		if ( !target.getColumns().keySet().equals( this.getColumns().keySet() ) ) {
			throw new BoxRuntimeException( "Query columns do not match" );
		}

		// It must have size, else skip and return
		if ( target.size() == 0 ) {
			return this;
		}

		// Insert the rows
		synchronized ( data ) {
			for ( int i = 0; i < target.size(); i++ ) {
				final int finalI = i;
				interceptorService.announce(
				    BoxEvent.QUERY_ADD_ROW,
				    () -> Struct.ofNonConcurrent(
				        Key.query, this,
				        Key.row, target.getRow( finalI )
				    )
				);
				data.add( position + i, target.getRow( i ) );
				size.incrementAndGet();
			}
		}

		return this;
	}

	/**
	 * Add a row to the query. If the array has fewer items than columns in the query, add nulls for the missing values.
	 *
	 * @param row row data as array of objects
	 *
	 * @return the row number that was added (1-based)
	 */
	public int addRowDefaultMissing( Object[] row ) {
		if ( row.length < columns.size() ) {
			Object[] newRow = new Object[ columns.size() ];
			System.arraycopy( row, 0, newRow, 0, row.length );
			for ( int i = row.length; i < columns.size(); i++ ) {
				newRow[ i ] = null;
			}
			row = newRow;
		}
		return addRow( row, null );
	}

	/**
	 * Swap a row with another row in the query
	 *
	 * @param sourceRow      The row to swap from
	 * @param destinationRow The row to swap to
	 *
	 * @return this query
	 */
	public Query swapRow( int sourceRow, int destinationRow ) {
		validateRow( sourceRow );
		validateRow( destinationRow );
		synchronized ( data ) {
			Object[] temp = data.get( sourceRow );
			data.set( sourceRow, data.get( destinationRow ) );
			data.set( destinationRow, temp );
		}
		return this;
	}

	/**
	 * Add a row to the query
	 *
	 * @param row row data as a BoxLang array
	 *
	 * @return the row number that was added (1-based)
	 */
	/**
	 * Add a row to the query
	 *
	 * @deprecated Use {@link #addRow(Array, IBoxContext)} instead.
	 *
	 * @param row row data as a BoxLang array
	 *
	 * @return the row number that was added (1-based)
	 */
	@Deprecated
	public int addRow( Array row ) {
		return addRow( row, null );
	}

	/**
	 * Add an empty row to the query
	 *
	 * @return the row number that was added (1-based)
	 */
	public int addEmptyRow() {
		return addRow( columns.keySet().stream().map( key -> null ).toArray() );
	}

	/**
	 * Add a row to the query
	 *
	 * @param row row data as Struct
	 *
	 * @return the row number that was added (1-based)
	 */
	/**
	 * Add a row to the query
	 *
	 * @deprecated Use {@link #addRow(IStruct, IBoxContext)} instead.
	 *
	 * @param row row data as Struct
	 *
	 * @return the row number that was added (1-based)
	 */
	@Deprecated
	public int addRow( IStruct row ) {
		return addRow( row, null );
	}

	/**
	 * Add a row to the query. I do NOT cast incoming values to the column types; they are added as-is.
	 * Only call this if you have trusted data.
	 *
	 * @param row row data as array of objects
	 *
	 * @return the row number that was added (1-based)
	 */
	public int addRow( Object[] row ) {
		interceptorService.announce(
		    BoxEvent.QUERY_ADD_ROW,
		    () -> Struct.ofNonConcurrent(
		        Key.query, this,
		        Key.row, row
		    )
		);
		int newRow = size.incrementAndGet();
		if ( actualSize < newRow + 50 ) {
			synchronized ( data ) {
				if ( actualSize < newRow + 50 ) {
					// Add 200 more rows with nulls
					for ( int i = 0; i < 200; i++ ) {
						data.add( null );
					}
					actualSize = actualSize + 200;
				}
			}
		}
		data.set( newRow - 1, row );
		return newRow;
	}

	/**
	 * Add empty rows to the query
	 *
	 * @param rows Number of rows to add
	 *
	 * @return Last row added
	 */
	public int addRows( int rows ) {
		int lastRow = 0;
		for ( int i = 0; i < rows; i++ ) {
			lastRow = addRow( ( Object[] ) new Object[ columns.size() ] );
		}
		return lastRow;
	}

	/**
	 * Deletes a column from the query.
	 *
	 * @param name the name of the column to delete
	 */
	public void deleteColumn( Key name ) {
		truncateInternal();
		QueryColumn	column	= getColumn( name );
		int			index	= column.getIndex();
		columns.remove( name );
		// Decrement index of subsequent columns
		for ( QueryColumn qc : columns.values() ) {
			if ( qc.getIndex() > index ) {
				qc.setIndex( qc.getIndex() - 1 );
			}
		}
		// Remove column data from each row
		for ( int i = 0; i < data.size(); i++ ) {
			Object[]	row		= data.get( i );
			Object[]	newRow	= new Object[ row.length - 1 ];
			System.arraycopy( row, 0, newRow, 0, index );
			System.arraycopy( row, index + 1, newRow, index, row.length - index - 1 );
			data.set( i, newRow );
		}
		invalidateColumnCaches();
	}

	/**
	 * Delete a row from the query
	 *
	 * @param index row index, starting at 0
	 *
	 * @return this query
	 */
	public Query deleteRow( int index ) {
		synchronized ( data ) {
			validateRow( index );
			size.decrementAndGet();
			data.remove( index );
			actualSize = data.size();
			return this;
		}
	}

	/**
	 * Helper method for queryNew() and queryAddRow() to handle the different
	 * scenarios for adding data to a query
	 *
	 * @param rowData Data to populate the query. Can be a struct (with keys
	 *                matching column names), an array of structs, or an array of
	 *                arrays (in
	 *                same order as columnList)
	 *
	 * @return index of last row added
	 */
	/**
	 * Helper method for queryNew() and queryAddRow() to handle the different
	 * scenarios for adding data to a query
	 *
	 * @deprecated Use {@link #addData(Object, IBoxContext)} instead.
	 *
	 * @param rowData Data to populate the query. Can be a struct (with keys
	 *                matching column names), an array of structs, or an array of
	 *                arrays (in
	 *                same order as columnList)
	 *
	 * @return index of last row added
	 */
	@Deprecated
	public int addData( Object rowData ) {
		return addData( rowData, null );
	}

	/**
	 * Helper method for queryNew() and queryAddRow() to handle the different
	 * scenarios for adding data to a query, casting values to the appropriate column types
	 * if a context is provided.
	 *
	 * @param rowData Data to populate the query. Can be a struct (with keys
	 *                matching column names), an array of structs, or an array of
	 *                arrays (in same order as columnList)
	 * @param context The context to use for type casting, or null to skip casting
	 *
	 * @return index of last row added
	 */
	public int addData( Object rowData, IBoxContext context ) {
		CastAttempt<IStruct> structCastAttempt = StructCaster.attempt( rowData );
		// Add a single row as a struct
		if ( structCastAttempt.wasSuccessful() ) {
			return addRow( structCastAttempt.get(), context );
		}
		// Add multiple rows as an array of structs
		CastAttempt<Array> arrayCastAttempt = ArrayCaster.attempt( rowData );
		if ( arrayCastAttempt.wasSuccessful() ) {
			Array arrData = arrayCastAttempt.get();
			if ( arrData.isEmpty() ) {
				return 0;
			}
			// Test the first row to see if we have an array of arrays or an array of
			// structs
			Boolean	isArray		= ArrayCaster.attempt( arrData.getFirst() ).wasSuccessful();
			Boolean	isStruct	= StructCaster.attempt( arrData.getFirst() ).wasSuccessful();
			if ( isArray || isStruct ) {
				int lastRow = 0;
				for ( Object row : arrData ) {
					if ( isArray ) {
						lastRow = addRow( ArrayCaster.cast( row ), context );
					} else {
						lastRow = addRow( StructCaster.cast( row ), context );
					}
				}
				return lastRow;
			} else {
				// A single array of simple values to be set into the cells of the first row
				return addRow( arrData, context );
			}
		}
		throw new BoxRuntimeException(
		    "rowData must be a struct, an array of structs, or an array of arrays.  " + rowData.getClass().getName()
		        + " was passed." );
	}

	/**
	 * Add a row to the query, casting values to the appropriate column types
	 * if a context is provided.
	 *
	 * @param row     row data as a BoxLang array
	 * @param context The context to use for type casting, or null to skip casting
	 *
	 * @return the row number that was added (1-based)
	 */
	public int addRow( Array row, IBoxContext context ) {
		return addRow( row.toArray(), context );
	}

	/**
	 * Add a row to the query, casting values to the appropriate column types
	 * if a context is provided.
	 *
	 * @param row     row data as Struct
	 * @param context The context to use for type casting, or null to skip casting
	 *
	 * @return the row number that was added (1-based)
	 */
	public int addRow( IStruct row, IBoxContext context ) {
		Object[]	rowData	= new Object[ columns.size() ];
		int			i		= 0;
		for ( QueryColumn column : columns.values() ) {
			// Missing values are null
			Object value = row.containsKey( column.getName() ) ? row.get( column.getName() ) : null;
			rowData[ i ] = transformValue( context, column.getType(), value );
			i++;
		}
		// We're ignoring extra keys in the struct that aren't query columns.
		return addRow( rowData );
	}

	/**
	 * Add a row to the query, casting values to the appropriate column types
	 * if a context is provided. Always defaults missing values to null.
	 *
	 * @param row     row data as array of objects
	 * @param context The context to use for type casting, or null to skip casting
	 *
	 * @return the row number that was added (1-based)
	 */
	public int addRow( Object[] row, IBoxContext context ) {
		// Always default missing values
		if ( row.length < columns.size() ) {
			Object[] newRow = new Object[ columns.size() ];
			System.arraycopy( row, 0, newRow, 0, row.length );
			row = newRow;
		}
		QueryColumn[] colArray = columns.values().toArray( new QueryColumn[ 0 ] );
		// Cast if context is provided; otherwise still normalize empty strings on non-string columns
		if ( context != null ) {
			Object[] castRow = new Object[ columns.size() ];
			for ( int i = 0; i < castRow.length; i++ ) {
				castRow[ i ] = transformValue( context, colArray[ i ].getType(), row[ i ] );
			}
			return addRow( castRow );
		}
		Object[] normalizedRow = row.clone();
		for ( int i = 0; i < Math.min( normalizedRow.length, colArray.length ); i++ ) {
			normalizedRow[ i ] = transformValue( null, colArray[ i ].getType(), normalizedRow[ i ] );
		}
		return addRow( normalizedRow );
	}

	/**
	 * Get data for a row as a Struct. 0-based index!
	 * Data is copied, so re-assignments into the struct will not be reflected in
	 * the query.
	 * Mutating a complex object in the array will be reflected in the query.
	 *
	 * @param index row index, starting at 0
	 *
	 * @return array of row data
	 */
	public IStruct getRowAsStruct( int index ) {
		validateRow( index );
		IStruct		struct	= new Struct( IStruct.TYPES.LINKED );
		Object[]	row		= data.get( index );
		int			i		= 0;
		for ( QueryColumn column : columns.values() ) {
			Object value = row[ i ];
			if ( queryNullToEmpty && value == null ) {
				value = "";
			}
			struct.put(
			    ( upperCaseColumnNamesInStructForJDBCQueries && this.fromJDBC ) ? Key.of( column.getName().getName().toUpperCase() ) : column.getName(),
			    value
			);
			i++;
		}
		return struct;
	}

	/**
	 * Get data for a row as a Struct. 0-based index!
	 * Data is copied, so re-assignments into the struct will not be reflected in
	 * the query.
	 * Mutating a complex object in the array will be reflected in the query.
	 * This method does not convert null values to empty strings.
	 *
	 * @param index row index, starting at 0
	 *
	 * @return array of row data
	 */
	public IStruct getRowAsStructRaw( int index ) {
		validateRow( index );
		IStruct		struct	= new Struct( IStruct.TYPES.LINKED );
		Object[]	row		= data.get( index );
		int			i		= 0;
		for ( QueryColumn column : columns.values() ) {
			Object value = row[ i ];
			// Do not convert null to empty string for raw access
			struct.put( column.getName(), value );
			i++;
		}
		return struct;
	}

	/**
	 * Normalizes and converts a value for storage in a query column.
	 *
	 * @param context    The context to use for type casting, or null to skip casting
	 * @param columnType The query column type
	 * @param value      The value to normalize and convert
	 *
	 * @return The normalized and converted value
	 */
	public static Object transformValue(
	    IBoxContext context,
	    QueryColumnType columnType,
	    Object value ) {
		if ( queryNullToEmpty
		    && !QueryColumnType.isStringType( columnType )
		    && value instanceof String castValue
		    && castValue.isEmpty() ) {
			value = null;
		}

		return value != null && context != null
		    ? GenericJDBCDriver.transformValueStatic(
		        columnType.sqlType,
		        QueryColumnType.toSQLType( columnType, value, context, null ),
		        null
		    )
		    : value;
	}

	/**
	 * Get data for a single cell. 0-based index!
	 *
	 * @param columnName column name
	 * @param rowIndex   row index, starting at 0
	 *
	 * @return cell data
	 */
	public Object getCell( Key columnName, int rowIndex ) {
		validateRow( rowIndex );
		int		columnIndex	= getColumn( columnName ).getIndex();
		Object	value		= data.get( rowIndex )[ columnIndex ];
		if ( queryNullToEmpty && value == null ) {
			return "";
		}
		return value;
	}

	/**
	 * Set data for a single cell. 0-based index!
	 *
	 * @param columnName column name
	 * @param rowIndex   row index, starting at 0
	 * @param value      the value to set in the cell
	 *
	 * @return this query
	 */
	public Query setCell( Key columnName, int rowIndex, Object value ) {
		return setCell( columnName, rowIndex, value, null );
	}

	/**
	 * Set data for a single cell, casting the value using the provided context. 0-based index!
	 *
	 * @param columnName column name
	 * @param rowIndex   row index, starting at 0
	 * @param value      the value to set in the cell
	 * @param context    the context to use for type casting, or null to skip casting
	 *
	 * @return this query
	 */
	public Query setCell( Key columnName, int rowIndex, Object value, IBoxContext context ) {
		validateRow( rowIndex );
		QueryColumn column = getColumn( columnName );
		// TODO: validate column type
		data.get( rowIndex )[ column.getIndex() ] = transformValue( context, column.getType(), value );
		return this;
	}

	/**
	 * Validate that a row index is within bounds
	 * Throw exception if not
	 *
	 * @param index row index, 0-based
	 */
	public void validateRow( int index ) {
		if ( index < 0 || index >= size.get() ) {
			throw new BoxRuntimeException( "Row index " + index + " is out of bounds for query of size " + size.get() );
		}
	}

	/**
	 * Validate that a row index is within bounds
	 * Throw exception if not
	 *
	 * @param context context to get row from
	 *
	 * @return row index, 0-based
	 */
	public int getRowFromContext( IBoxContext context ) {
		return context.getQueryRow( this );
	}

	/**
	 * Get the list of column names as a comma-separated string
	 *
	 * @return column names as string
	 */
	public String getColumnList() {
		if ( columnNameList == null ) {
			synchronized ( this ) {
				if ( columnNameList == null ) {
					columnNameList = getColumns().keySet().stream().map( Key::getName ).collect( Collectors.joining( "," ) );
				}
			}
		}

		return columnNameList;
	}

	/**
	 * Get the list of column names as an array
	 *
	 * @return column names as array
	 */
	public Array getColumnArray() {
		if ( columnNameArray == null ) {
			synchronized ( this ) {
				if ( columnNameArray == null ) {
					columnNameArray = Array.fromArray( getColumns().keySet().stream().map( Key::getName ).toArray( String[]::new ) );
				}
			}
		}
		return columnNameArray;
	}

	/**
	 * Sort the query
	 *
	 * @param compareFunc function to use for sorting
	 */
	public void sort( Comparator<IStruct> compareFunc ) {
		// data.sort( compareFunc );
		Stream<IStruct> sorted = intStream()
		    .mapToObj( index -> getRowAsStruct( index ) )
		    .sorted( compareFunc );

		data = sorted.map( row -> row.getWrapped().entrySet().stream().map( entry -> entry.getValue() ).toArray() )
		    .collect( Collectors.toList() );
	}

	/**
	 * Sort the query data directly using a comparator
	 *
	 * @param comparator The comparator to use for sorting the row arrays
	 */
	public void sortData( Comparator<? super Object[]> comparator ) {
		Stream<Object[]> stream;
		truncateInternal();
		if ( size() > 50 ) {
			stream = getData().parallelStream();
		} else {
			stream = getData().stream();
		}
		this.data = stream.sorted( comparator ).collect( Collectors.toList() );
	}

	/**
	 * Truncate the query to a specific number of rows
	 * This method does not lock the query and would allow other modifications or access while trimming the rows, which is not an atomic operation.
	 *
	 * @param rows The maximum number of rows to keep in the query
	 *
	 * @return this query
	 */
	public Query truncate( long rows ) {
		synchronized ( data ) {
			truncateInternal();
			rows = Math.max( 0, rows );
			// loop and remove all rows over the count
			while ( size.get() > rows ) {
				data.remove( size.decrementAndGet() );
				actualSize--;
			}
			return this;
		}
	}

	/**
	 * Internal method to truncate the query to the current size.
	 * We eagerly allocate additional rows when adding data to optimize for performance, so this method is used to trim those extra rows when needed.
	 */
	public void truncateInternal() {
		int targetSize = size.get();

		// Fast path for chunked storage: truncate logical size and trim backing chunks in one operation
		if ( data instanceof ChunkedArrayList<?> cal ) {
			cal.truncateToSize( targetSize );
			actualSize = cal.size();
			return;
		}

		// loop and remove all rows over the count
		while ( data.size() > targetSize ) {
			data.remove( data.size() - 1 );
		}
		actualSize = data.size();

		if ( data instanceof ArrayList<?> al ) {
			al.trimToSize();
		}
	}

	/***************************
	 * Collection implementation
	 ****************************/
	@Override
	public int size() {
		return size.get();
	}

	@Override
	public boolean isEmpty() {
		return size.get() == 0;
	}

	/**
	 * Check if the query contains a specific row data object
	 *
	 * @param o The object to check for
	 *
	 * @return true if the object is found, false otherwise
	 */
	@Override
	public boolean contains( Object o ) {
		return data.contains( o );
	}

	@Override
	public Iterator<IStruct> iterator() {
		return new Iterator<IStruct>() {

			private int index = 0;

			@Override
			public boolean hasNext() {
				return index < size.get();
			}

			@Override
			public IStruct next() {
				IStruct rowData = getRowAsStruct( index );
				index++;
				return rowData;
			}
		};
	}

	@Override
	public Object[] toArray() {
		// return data as an array, but limit this to size.get
		return data.subList( 0, size.get() ).toArray();
	}

	/**
	 * Convert the query to an array with the specified array type
	 *
	 * @param <T> The type of the array elements
	 * @param a   The array to fill, or a new array if this one is too small
	 *
	 * @return An array containing all query rows as structs
	 */
	@Override
	public <T> T[] toArray( T[] a ) {
		// same as toArray
		return data.subList( 0, size.get() ).toArray( a );
	}

	/**
	 * Convert this query to an array of structs.
	 *
	 * @return Array of structs representing the query data
	 */
	@BoxMemberExpose
	public Array toArrayOfStructs() {
		Array arr = new Array();
		for ( int i = 0; i < size.get(); i++ ) {
			arr.add( getRowAsStruct( i ) );
		}
		return arr;
	}

	/**
	 * Add a row to the query as part of the Collection interface
	 *
	 * @param row The struct representing the row data to add
	 *
	 * @return Always returns true (as specified by Collection.add)
	 */
	@Override
	public boolean add( IStruct row ) {
		addRow( row, null );
		return true;
	}

	/**
	 * Remove a specific row data object from the query
	 *
	 * @param o The object to remove
	 *
	 * @return true if the object was removed, false otherwise
	 */
	@Override
	public boolean remove( Object o ) {
		synchronized ( data ) {
			size.decrementAndGet();
			var result = data.remove( o );
			actualSize = data.size();
			return result;
		}
	}

	/**
	 * Check if the query contains all elements in the specified collection
	 *
	 * @param c The collection of elements to check for
	 *
	 * @return true if all elements are contained in the query, false otherwise
	 */
	@Override
	public boolean containsAll( Collection<?> c ) {
		return data.containsAll( c );
	}

	/**
	 * Add all rows from a collection to the query
	 *
	 * @param rows The collection of struct rows to add
	 *
	 * @return Always returns true (as specified by Collection.addAll)
	 */
	@Override
	public boolean addAll( Collection<? extends IStruct> rows ) {
		for ( IStruct row : rows ) {
			addRow( row, null );
		}
		return true;
	}

	/**
	 * Remove all elements contained in the specified collection from the query
	 *
	 * @param c The collection of elements to remove
	 *
	 * @return true if the query was modified, false otherwise
	 */
	@Override
	public boolean removeAll( Collection<?> c ) {
		synchronized ( data ) {
			truncateInternal();
			boolean result = data.removeAll( c );
			size.set( data.size() );
			actualSize = data.size();
			return result;
		}
	}

	/**
	 * Retain only the elements contained in the specified collection
	 *
	 * @param c The collection of elements to retain
	 *
	 * @return true if the query was modified, false otherwise
	 */
	@Override
	public boolean retainAll( Collection<?> c ) {
		synchronized ( data ) {
			truncateInternal();
			boolean result = data.retainAll( c );
			size.set( data.size() );
			actualSize = data.size();
			return result;
		}
	}

	@Override
	public void clear() {
		synchronized ( data ) {
			size.set( 0 );
			actualSize = 0;
			data.clear();
		}
	}

	/***************************
	 * IReferencable implementation
	 ****************************/

	@Override
	public Object dereference( IBoxContext context, Key name, Boolean safe ) {

		// Special check for $bx
		if ( name.equals( BoxMeta.key ) ) {
			return getBoxMeta();
		}
		if ( name.equals( Key.recordCount ) ) {
			return size();
		}
		if ( name.equals( Key.columnList ) ) {
			return getColumnList();
		}
		if ( name.equals( Key.columnArray ) || name.equals( Key.columnNames ) ) {
			return getColumnArray();
		}
		if ( name.equals( Key.currentRow ) ) {
			return getRowFromContext( context ) + 1;
		}
		if ( !hasColumn( name ) && safe ) {
			return null;
		}
		// qry.col returns a column reference
		return getColumn( name );
	}

	@Override
	public Object dereferenceAndInvoke( IBoxContext context, Key name, Object[] positionalArguments, Boolean safe ) {
		MemberDescriptor memberDescriptor = functionService.getMemberMethod( name, BoxLangType.QUERY );
		if ( memberDescriptor != null ) {
			return memberDescriptor.invoke( context, this, positionalArguments );
		}

		return DynamicInteropService.invoke( context, this, name.getName(), safe, positionalArguments );
	}

	@Override
	public Object dereferenceAndInvoke( IBoxContext context, Key name, Map<Key, Object> namedArguments, Boolean safe ) {
		MemberDescriptor memberDescriptor = functionService.getMemberMethod( name, BoxLangType.QUERY );
		if ( memberDescriptor != null ) {
			return memberDescriptor.invoke( context, this, namedArguments );
		}

		return DynamicInteropService.invoke( context, this, name.getName(), safe, namedArguments );
	}

	@Override
	public Object assign( IBoxContext context, Key name, Object value ) {
		QueryColumn		column		= getColumn( name );
		QueryColumnType	columnType	= column.getType();
		value = transformValue( context, columnType, value );
		column.setCellRaw( getRowFromContext( context ), value );
		return value;
	}

	/***************************
	 * IType implementation
	 ****************************/

	@Override
	public String asString() {
		StringBuilder sb = new StringBuilder();
		sb.append( "[\n" );
		for ( int i = 0; i < size.get(); i++ ) {
			if ( i > 0 ) {
				sb.append( ",\n" );
			}
			sb.append( "  " );
			sb.append( getRowAsStruct( i ).asString() );
		}
		sb.append( "\n]" );
		return sb.toString();
	}

	/**
	 * Get the BoxLang type name for this type
	 *
	 * @return The BoxLang type name
	 */
	@Override
	public String getBoxTypeName() {
		return "Query";
	}

	@Override
	public QueryMeta getBoxMeta() {
		if ( this.$bx == null ) {
			this.$bx = new QueryMeta( this );
		}
		return this.$bx;
	}

	/**
	 * Returns an IntStream of the row indexes
	 *
	 * @return IntStream containing indexes from 0 to size-1
	 */
	public IntStream intStream() {
		return IntStream.range( 0, size.get() );
	}

	/**
	 * Retrieve query metadata as a struct. Used to populate QueryMeta.
	 *
	 * Will populate the following keys if they don't already exist:
	 * - recordCount: Number of rows in the query
	 * - columns : List of column names
	 * - _HASHCODE : Hashcode of the query
	 *
	 * @return The metadata as a struct
	 */
	public IStruct getMetaData() {
		return getBoxMeta().getMeta();
	}

	/**
	 * Override Query metadata - used for setting custom query meta on cached queries.
	 *
	 * @param meta The metadata struct to set
	 *
	 * @return this query
	 */
	public Query setMetadata( IStruct meta ) {
		getBoxMeta().mergeMeta( meta );
		return this;
	}

	/**
	 * Duplicate the current query.
	 *
	 * @deprecated Use {@link #duplicate(IBoxContext)} instead.
	 *
	 * @return A copy of the current query.
	 */
	@Deprecated( forRemoval = true )
	public Query duplicate() {
		return duplicate( RequestBoxContext.getCurrent() );
	}

	/**
	 * Duplicate the current query.
	 *
	 * @param context The context to use for duplication of nested objects
	 *
	 * @return A copy of the current query.
	 */
	public Query duplicate( IBoxContext context ) {
		return duplicate( false, context );
	}

	/**
	 * Duplicate the current query.
	 *
	 * @deprecated Use {@link #duplicate(boolean, IBoxContext)} instead.
	 *
	 * @param deep If true, nested objects will be duplicated as well.
	 *
	 * @return A copy of the current query.
	 */
	@Deprecated( forRemoval = true )
	public Query duplicate( boolean deep ) {
		return duplicate( deep, RequestBoxContext.getCurrent() );
	}

	/**
	 * Duplicate the current query.
	 *
	 * @param newQuery The query object to duplicate into
	 * @param deep     If true, nested objects will be duplicated as well.
	 * @param context  The context to use for duplication of nested objects
	 *
	 * @return A copy of the current query.
	 */
	public Query duplicate( Query newQuery, boolean deep, IBoxContext context ) {

		this.getColumns().entrySet().stream().forEach( entry -> {
			newQuery.addColumn( entry.getKey(), entry.getValue().getType(), null, entry.getValue().getSQLType() );
		} );

		if ( deep ) {
			newQuery.addData( DuplicationUtil.duplicate( this.getData(), deep, context ), null );
		} else {
			newQuery.addData( this.getData(), null );
		}
		return newQuery;
	}

	/**
	 * Duplicate the current query.
	 *
	 * @param deep    If true, nested objects will be duplicated as well.
	 * @param context The context to use for duplication of nested objects
	 *
	 * @return A copy of the current query.
	 */
	public Query duplicate( boolean deep, IBoxContext context ) {
		Query newQuery = new Query();
		return duplicate( newQuery, deep, context );
	}

	@Override
	public int hashCode() {
		return super.hashCode();
		// return computeHashCode( IType.createIdentitySetForType() );
	}

	@Override
	public int computeHashCode( Set<IType> visited ) {
		if ( visited.contains( this ) ) {
			return 0;
		}
		visited.add( this );
		int	result	= 1;
		int	row		= 1;
		for ( Object value : data.toArray() ) {
			if ( row > size.get() ) {
				break;
			}
			if ( value instanceof IType ) {
				result = 31 * result + ( ( IType ) value ).computeHashCode( visited );
			} else {
				result = 31 * result + ( value == null ? 0 : value.hashCode() );
			}
			row++;
		}
		return result;
	}

	/**
	 * Convert this query to an Unmodifiable one. The new query will be a copy of this query and
	 * changes to this query will not be reflected in the new query with the exception of complex objects, which are passed by reference.
	 *
	 * @return an UnmodifiableQuery containing the same data as this query
	 */
	public UnmodifiableQuery toUnmodifiable() {
		return new UnmodifiableQuery( this );
	}

	/**
	 * Convert the query to a string representation
	 *
	 * @return String representation of the query
	 */
	@Override
	public String toString() {
		return asString();
	}

	/**
	 * Get the column names as an array
	 *
	 * @return Array containing all column names
	 */
	public Array getColumnNames() {
		return getColumnArray();
	}

	/**
	 * Set the column names from an array. The array values are mapped positionally to the existing columns.
	 * If the array has fewer names than columns, only the first N columns are renamed.
	 * If the array has more names than columns, the extra names are ignored.
	 *
	 * @param names Array of new column names
	 *
	 * @return this query
	 */
	public synchronized Query setColumnNames( Array names ) {
		List<QueryColumn> cols = new ArrayList<>( this.columns.values() );
		for ( int i = 0; i < cols.size() && i < names.size(); i++ ) {
			cols.get( i ).setName( Key.of( names.get( i ) ) );
		}
		this.columns.clear();
		for ( QueryColumn col : cols ) {
			this.columns.put( col.getName(), col );
		}
		return this;
	}

	/**
	 * Set whether this query is from a JDBC source. This affects how column names are handled when populating structs.
	 * 
	 * @param fromJDBC true if the query is from a JDBC source, false otherwise
	 * 
	 * @return this query instance for chaining
	 */
	public Query setFromJDBC( boolean fromJDBC ) {
		this.fromJDBC = fromJDBC;
		return this;
	}

}