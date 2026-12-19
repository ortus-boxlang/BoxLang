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
package ortus.boxlang.runtime.types;

import java.io.Serializable;
import java.util.Map;

import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.dynamic.IReferenceable;
import ortus.boxlang.runtime.dynamic.Referencer;
import ortus.boxlang.runtime.dynamic.casters.CastAttempt;
import ortus.boxlang.runtime.dynamic.casters.NumberCaster;
import ortus.boxlang.runtime.interop.DynamicInteropService;
import ortus.boxlang.runtime.scopes.IntKey;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * Represents a column within a BoxLang Query object.
 *
 * A QueryColumn provides access to column metadata and data manipulation methods.
 * It implements IReferenceable to support dynamic property access and method invocation
 * on column values within the current query context.
 *
 * <p>
 * Key features:
 * </p>
 * <ul>
 * <li>Column metadata access (name, type, index)</li>
 * <li>Cell-level data manipulation (get/set individual cells)</li>
 * <li>Bulk column data retrieval</li>
 * <li>Dynamic property dereferencing with context-aware row resolution</li>
 * <li>Method invocation on cell values</li>
 * </ul>
 *
 * <p>
 * Usage examples:
 * </p>
 *
 * <pre>
 * // Access cell by row index (1-based)
 * Object value = queryColumn.getCell( 0 );
 *
 * // Set cell value with type casting
 * queryColumn.setCell( 0, "new value" );
 *
 * // Get all column data as array
 * Object[] columnData = queryColumn.getColumnData();
 *
 * // Dynamic access via dereferencing
 * // qry.col[1] - gets value from row 1
 * // qry.col.property - gets property from current row's cell value
 * </pre>
 *
 * <p>
 * The column maintains a reference to its parent Query and tracks its position
 * within the query structure. All data access operations respect the query's
 * current row context when applicable.
 * </p>
 *
 * @see Query
 * @see QueryColumnType
 * @see IReferenceable
 *
 * @author Ortus Solutions, Corp
 *
 * @since 1.0.0
 */
public class QueryColumn implements IReferenceable, Serializable {

	/**
	 * The name of the column
	 */
	private Key					name;

	/**
	 * The type of the column
	 */
	private QueryColumnType		type;

	/**
	 * The original SQL type of the column (as reported by JDBC)
	 * Will be null if not applicable
	 */
	private Integer				SQLType;

	/**
	 * Whether the column is nullable (from JDBC ResultSetMetaData)
	 * Will be null if not applicable
	 */
	private Boolean				nullable;

	/**
	 * Whether the column is read-only (from JDBC ResultSetMetaData)
	 * Will be null if not applicable
	 */
	private Boolean				readOnly;

	/**
	 * The number of decimal digits for numeric types (from JDBC ResultSetMetaData.getScale())
	 * Will be null if not applicable
	 */
	private Integer				decimals;

	/**
	 * The maximum length of the column (from JDBC ResultSetMetaData.getColumnDisplaySize())
	 * Will be null if not applicable
	 */
	private Integer				maxLength;

	/**
	 * The query this column is a part of
	 */
	private Query				query;

	/**
	 * 0-based index of column in the
	 * Keep in sync if columns are added or removed
	 */
	private int					index;

	/**
	 * Serial version UID
	 */
	private static final long	serialVersionUID	= 1L;

	/**
	 * Add new column to query
	 *
	 * @param name    column name
	 * @param type    column type
	 * @param query   query
	 * @param index   column index (0-based)
	 * @param SQLType original SQL type of the column
	 */
	public QueryColumn( Key name, QueryColumnType type, Query query, int index, Integer SQLType ) {
		this.name		= name;
		this.type		= type;
		this.query		= query;
		this.index		= index;
		this.SQLType	= SQLType;
	}

	/**
	 * Add new column to query
	 *
	 * @param name  column name
	 * @param type  column type
	 * @param query query
	 * @param index column index (0-based)
	 */
	public QueryColumn( Key name, QueryColumnType type, Query query, int index ) {
		this( name, type, query, index, null );
	}

	/**
	 * Get the name of this column
	 *
	 * @return The name of the column
	 */
	public Key getName() {
		return name;
	}

	/**
	 * Set the name of this column
	 *
	 * @param name The new name for the column
	 */
	void setName( Key name ) {
		if ( name.equals( this.name ) ) {
			return;
		}
		this.name = name;
		if ( this.query != null ) {
			this.query.invalidateColumnCaches();
		}
	}

	/**
	 * Get the type of this column
	 *
	 * @return The type of the column
	 */
	public QueryColumnType getType() {
		return type;
	}

	/**
	 * Set the type of this column
	 *
	 * @param type The new type of the column
	 *
	 * @return This column, for chaining
	 */
	public QueryColumn setType( QueryColumnType type ) {
		this.type = type;
		return this;
	}

	/**
	 * Get the original SQL type of this column
	 *
	 * @return The original SQL type of the column, or null if not applicable
	 */
	public Integer getSQLType() {
		return SQLType;
	}

	/**
	 * Get whether the column is nullable
	 *
	 * @return Whether the column is nullable, or null if not applicable
	 */
	public Boolean getNullable() {
		return nullable;
	}

	/**
	 * Set whether the column is nullable
	 *
	 * @param nullable Whether the column is nullable
	 *
	 * @return This column, for chaining
	 */
	public QueryColumn setNullable( Boolean nullable ) {
		this.nullable = nullable;
		return this;
	}

	/**
	 * Get whether the column is read-only
	 *
	 * @return Whether the column is read-only, or null if not applicable
	 */
	public Boolean getReadOnly() {
		return readOnly;
	}

	/**
	 * Set whether the column is read-only
	 *
	 * @param readOnly Whether the column is read-only
	 *
	 * @return This column, for chaining
	 */
	public QueryColumn setReadOnly( Boolean readOnly ) {
		this.readOnly = readOnly;
		return this;
	}

	/**
	 * Get the number of decimal digits for numeric types
	 *
	 * @return The number of decimal digits, or null if not applicable
	 */
	public Integer getDecimals() {
		return decimals;
	}

	/**
	 * Set the number of decimal digits for numeric types
	 *
	 * @param decimals The number of decimal digits
	 *
	 * @return This column, for chaining
	 */
	public QueryColumn setDecimals( Integer decimals ) {
		this.decimals = decimals;
		return this;
	}

	/**
	 * Get the maximum length of the column
	 *
	 * @return The maximum length of the column, or null if not applicable
	 */
	public Integer getMaxLength() {
		return maxLength;
	}

	/**
	 * Set the maximum length of the column
	 *
	 * @param maxLength The maximum length of the column
	 *
	 * @return This column, for chaining
	 */
	public QueryColumn setMaxLength( Integer maxLength ) {
		this.maxLength = maxLength;
		return this;
	}

	/**
	 * Get the query this column belongs to
	 *
	 * @return The parent query of this column
	 */
	public Query getQuery() {
		return query;
	}

	/**
	 * Get the index of this column in the query
	 *
	 * @return The index of this column, 0-based
	 */
	public int getIndex() {
		return index;
	}

	/**
	 * Set the index of this column in the query
	 *
	 * @param index The new index of this column, 0-based
	 */
	public void setIndex( int index ) {
		if ( index < 0 ) {
			throw new BoxRuntimeException( "Query column index cannot be negative" );
		}
		this.index = index;
	}

	/**
	 * Set the target query of this column
	 *
	 * @param query The new target query
	 */
	public void setQuery( Query query ) {
		this.query = query;
	}

	/**
	 * Set the value of a cell in this column
	 *
	 * @param row   The row to set, 0-based index
	 * @param value The value to set
	 *
	 * @return This QueryColumn
	 */
	public QueryColumn setCell( int row, Object value ) {
		return setCell( row, value, null );
	}

	/**
	 * Set the value of a cell in this column, casting the value using the provided context.
	 *
	 * @param row     The row to set, 0-based index
	 * @param value   The value to set
	 * @param context The context to use for type casting, or null to skip casting
	 *
	 * @return This QueryColumn
	 */
	public QueryColumn setCell( int row, Object value, IBoxContext context ) {
		setCellRaw( row, Query.transformValue( context, getType(), value ) );
		return this;
	}

	/**
	 * Set the raw cell value without any type conversion or normalization.
	 *
	 * @param row   The row to set, 0-based index
	 * @param value The already-normalized value to set
	 */
	void setCellRaw( int row, Object value ) {
		query.validateRow( row );
		query.getData().get( row )[ index ] = value;
	}

	/**
	 * Get the value of a cell in this column
	 *
	 * @param row The row to get, 0-based index
	 *
	 * @return The value of the cell
	 */
	public Object getCell( int row ) {
		// If row is invalid...
		if ( row < 0 || row >= this.query.size() ) {
			// Compat mode: return empty string
			if ( Query.allowAccessToNonExistentRows ) {
				return "";
			}
			query.validateRow( row );
		}
		Object value = this.query.getData().get( row )[ index ];

		if ( Query.queryNullToEmpty && value == null ) {
			return "";
		}
		return value;
	}

	/**
	 * Get the value of a cell in this column
	 *
	 * This method for CF/Lucee compat
	 *
	 * @param row The row to get, 0-based index
	 *
	 * @return The value of the cell
	 */
	public Object get( int row, Object defaultValue ) {
		return getCell( row );
	}

	/**
	 * Get all data in a column as a Java Object[]
	 * Data is copied, so re-assignments into the array will not be reflected in the query.
	 * Mutating a complex object in the array will be reflected in the query.
	 *
	 * @return array of column data
	 */
	public Object[] getColumnData() {
		return query.getColumnData( name );
	}

	/**
	 * Get all data in a column as an BoxLang Array
	 * Data is copied, so re-assignments into the array will not be reflected in the query.
	 * Mutating a complex object in the array will be reflected in the query.
	 *
	 * @return array of column data
	 */
	public Array getColumnDataAsArray() {
		return query.getColumnDataAsArray( name );
	}

	/**
	 * Get the index of this column in the query
	 *
	 * @param key  The key to get the index from
	 * @param safe If true, will return -1 if the key is not a valid index, otherwise will throw an exception
	 *
	 * @return The index of this column
	 */
	public static int getIntFromKey( Key key, boolean safe ) {
		Integer index;

		// If key is int, use it directly
		if ( key instanceof IntKey intKey ) {
			index = intKey.getIntValue();
		} else {
			// If key is not an int, we must attempt to cast it
			CastAttempt<Number> indexAtt = NumberCaster.attempt( key.getName() );
			if ( !indexAtt.wasSuccessful() ) {
				if ( safe ) {
					return -1;
				}
				throw new BoxRuntimeException( String.format(
				    "Query column cannot be assigned with key %s", key.getName()
				) );
			}
			Number dIndex = indexAtt.get();
			index = dIndex.intValue();
			// Disallow non-integer indexes foo[1.5]
			if ( index.doubleValue() != dIndex.doubleValue() ) {
				if ( safe ) {
					return -1;
				}
				throw new BoxRuntimeException( String.format(
				    "Query column index [%s] is invalid.  Index must be an integer.", dIndex
				) );
			}
		}
		return index;
	}

	/***************************
	 * IReferencable implementation
	 ****************************/

	@Override
	public Object dereference( IBoxContext context, Key name, Boolean safe ) {

		// Check if the key is numeric
		int index = getIntFromKey( name, true );
		// If dereferencing a query column with a number like qry.col[1], then we ALWAYS get the value from that row
		if ( index > 0 ) {
			return getCell( index - 1 );
		}

		// If dereferencing a query column with a NON number like qry.col["key"], then we get the value at the "current" row and dererence it
		int		row			= query.getRowFromContext( context );
		Object	cellValue	= getCell( row );
		if ( cellValue == null ) {
			throw new BoxRuntimeException(
			    "Cannot dereference the key [" + name.getName() + "()] on the null value in row " + ( row + 1 ) + " of column [" + this.name.getName() + "]" );
		}
		return Referencer.get( context, cellValue, name, safe );

	}

	@Override
	public Object dereferenceAndInvoke( IBoxContext context, Key name, Object[] positionalArguments, Boolean safe ) {
		// qry.col.method() will ALWAYS get the value from the current row and call the method on that cell value
		// Unlike Lucee/Adobe, we'll never call the method on the query column itself
		int		row			= query.getRowFromContext( context );
		Object	cellValue	= getCell( row );
		if ( cellValue == null ) {
			throw new BoxRuntimeException(
			    "Cannot invoke method [" + name.getName() + "()] on the null value in row " + ( row + 1 ) + " of column [" + this.name.getName() + "]" );
		}
		return DynamicInteropService.invoke( context, cellValue, name.getName(), safe, positionalArguments );
	}

	@Override
	public Object dereferenceAndInvoke( IBoxContext context, Key name, Map<Key, Object> namedArguments, Boolean safe ) {
		// qry.col.method() will ALWAYS get the value from the current row and call the method on that cell value
		// Unlike Lucee/Adobe, we'll never call the method on the query column itself
		int		row			= query.getRowFromContext( context );
		Object	cellValue	= getCell( row );
		if ( cellValue == null ) {
			throw new BoxRuntimeException(
			    "Cannot invoke method [" + name.getName() + "()] on the null value in row " + ( row + 1 ) + " of column [" + this.name.getName() + "]" );
		}
		return DynamicInteropService.invoke( context, cellValue, name.getName(), safe, namedArguments );
	}

	@Override
	public Object assign( IBoxContext context, Key name, Object value ) {

		// Check if the key is numeric
		int				index		= getIntFromKey( name, true );
		QueryColumnType	columnType	= getType();
		value = Query.transformValue( context, columnType, value );
		// If assign a query column with a number like qry.col[1]='new value', then we ALWAYS get the value from that row
		if ( index > 0 ) {
			setCellRaw( index - 1, value );
			return value;
		}

		// If dereferencing a query column with a NON number like qry.col["key"]="new value",
		// then we get the value at the "current" row and assign it (perhaps it's struct etc)
		Referencer.set( context, getCell( query.getRowFromContext( context ) ), name, value );
		return value;
	}

	/**
	 * Clone this QueryColumn
	 */
	public QueryColumn clone() {
		return clone( null, null );
	}

	/**
	 * Clone this QueryColumn, overriding the query reference
	 */
	public QueryColumn clone( Query query ) {
		return clone( query, null );
	}

	/**
	 * Clone this QueryColumn, overriding the query reference, index
	 * Passing null for either parameter will keep the existing value
	 */
	public QueryColumn clone( Query query, Integer index ) {
		return new QueryColumn(
		    this.name,
		    this.type,
		    query == null ? this.query : query,
		    index == null ? this.index : index,
		    this.SQLType
		);
	}

}
