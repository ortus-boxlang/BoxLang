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
package ortus.boxlang.runtime.types.unmodifiable;

import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Query;
import ortus.boxlang.runtime.types.QueryColumn;
import ortus.boxlang.runtime.types.QueryColumnType;
import ortus.boxlang.runtime.types.exceptions.UnmodifiableException;

public class UnmodifiableQueryColumn extends QueryColumn {

	/**
	 * Serial version UID
	 */
	private static final long serialVersionUID = 1L;

	/**
	 * Add new column to query
	 *
	 * @param name  column name
	 * @param type  column type
	 * @param query query
	 * @param index column index (0-based)
	 */
	public UnmodifiableQueryColumn( Key name, QueryColumnType type, Query query, int index ) {
		super( name, type, query, index );
	}

	/**
	 * Add new column to query
	 *
	 * @param name    column name
	 * @param type    column type
	 * @param query   query
	 * @param index   column index (0-based)
	 * @param SQLType original SQL type of the column
	 */
	public UnmodifiableQueryColumn( Key name, QueryColumnType type, Query query, int index, Integer SQLType ) {
		super( name, type, query, index, SQLType );
	}

	// Convenience methods

	/**
	 * Set the value of a cell in this column
	 *
	 * @param row   The row to set, 0-based index
	 * @param value The value to set
	 *
	 * @return This QueryColumn
	 */
	public QueryColumn setCell( int row, Object value ) {
		throw new UnmodifiableException( "Cannot set cell in Unmodifiable Query column" );
	}

	/**
	 * Set the value of a cell in this column, casting the value using the provided context.
	 *
	 * @param row     The row to set, 0-based index
	 * @param value   The value to set
	 * @param context The context to use for type casting, or null to skip casting
	 *
	 * @return This QueryColumn
	 *
	 * @throws UnmodifiableException always, since this column is unmodifiable
	 */
	@Override
	public QueryColumn setCell( int row, Object value, IBoxContext context ) {
		throw new UnmodifiableException( "Cannot set cell in Unmodifiable Query column" );
	}

	/**
	 * Set the column type.
	 *
	 * @param type the column type
	 *
	 * @return this column
	 *
	 * @throws UnmodifiableException always, since this column is unmodifiable
	 */
	@Override
	public QueryColumn setType( QueryColumnType type ) {
		throw new UnmodifiableException( "Cannot modify Unmodifiable Query column" );
	}

	/**
	 * Set whether the column is nullable.
	 *
	 * @param nullable whether the column is nullable
	 *
	 * @return this column
	 *
	 * @throws UnmodifiableException always, since this column is unmodifiable
	 */
	@Override
	public QueryColumn setNullable( Boolean nullable ) {
		throw new UnmodifiableException( "Cannot modify Unmodifiable Query column" );
	}

	/**
	 * Set whether the column is read-only.
	 *
	 * @param readOnly whether the column is read-only
	 *
	 * @return this column
	 *
	 * @throws UnmodifiableException always, since this column is unmodifiable
	 */
	@Override
	public QueryColumn setReadOnly( Boolean readOnly ) {
		throw new UnmodifiableException( "Cannot modify Unmodifiable Query column" );
	}

	/**
	 * Set the number of decimal digits for the column.
	 *
	 * @param decimals number of decimal digits
	 *
	 * @return this column
	 *
	 * @throws UnmodifiableException always, since this column is unmodifiable
	 */
	@Override
	public QueryColumn setDecimals( Integer decimals ) {
		throw new UnmodifiableException( "Cannot modify Unmodifiable Query column" );
	}

	/**
	 * Set the maximum length of the column.
	 *
	 * @param maxLength maximum column length
	 *
	 * @return this column
	 *
	 * @throws UnmodifiableException always, since this column is unmodifiable
	 */
	@Override
	public QueryColumn setMaxLength( Integer maxLength ) {
		throw new UnmodifiableException( "Cannot modify Unmodifiable Query column" );
	}

	/**
	 * Set the column index.
	 *
	 * @param index column index
	 *
	 * @throws UnmodifiableException always, since this column is unmodifiable
	 */
	@Override
	public void setIndex( int index ) {
		throw new UnmodifiableException( "Cannot modify Unmodifiable Query column" );
	}

	/**
	 * Set the query this column belongs to.
	 *
	 * @param query parent query
	 *
	 * @throws UnmodifiableException always, since this column is unmodifiable
	 */
	@Override
	public void setQuery( Query query ) {
		throw new UnmodifiableException( "Cannot modify Unmodifiable Query column" );
	}

	/***************************
	 * IReferencable implementation
	 ****************************/

	@Override
	public Object assign( IBoxContext context, Key name, Object value ) {
		throw new UnmodifiableException( "Cannot assign to Unmodifiable Query column" );
	}

	/**
	 * Clone this QueryColumn, overriding the query reference, index
	 * Passing null for either parameter will keep the existing value
	 */
	@Override
	public UnmodifiableQueryColumn clone( Query query, Integer index ) {
		return new UnmodifiableQueryColumn(
		    getName(),
		    getType(),
		    query == null ? getQuery() : query,
		    index == null ? getIndex() : index,
		    getSQLType()
		);
	}

}
