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
package ortus.boxlang.runtime.bifs.global.conversion;

import java.util.Set;

import ortus.boxlang.runtime.bifs.BIF;
import ortus.boxlang.runtime.bifs.BoxBIF;
import ortus.boxlang.runtime.bifs.BoxMember;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.dynamic.casters.StringCaster;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Argument;
import ortus.boxlang.runtime.types.BoxLangType;
import ortus.boxlang.runtime.types.DateTime;
import ortus.boxlang.runtime.types.QueryColumn;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.types.util.JSONUtil;
import ortus.boxlang.runtime.types.util.ListUtil;
import ortus.boxlang.runtime.util.conversion.serializers.BoxQuerySerializer;
import ortus.boxlang.runtime.validation.Validator;

@BoxBIF( description = "Convert BoxLang data to JSON string" )
@BoxMember( type = BoxLangType.CUSTOM, customType = java.lang.Boolean.class, name = "toJSON" )
@BoxMember( type = BoxLangType.CUSTOM2, customType = java.lang.Number.class, name = "toJSON" )
@BoxMember( type = BoxLangType.ARRAY, name = "toJSON" )
@BoxMember( type = BoxLangType.CLASS, name = "toJSON" )
@BoxMember( type = BoxLangType.QUERY, name = "toJSON" )
@BoxMember( type = BoxLangType.STRUCT, name = "toJSON" )
@BoxMember( type = BoxLangType.SET, name = "toJSON" )
@BoxMember( type = BoxLangType.STRING_STRICT, name = "listToJSON" )
@BoxMember( type = BoxLangType.STRING_STRICT, name = "toJSON" )
public class JSONSerialize extends BIF {

	/**
	 * Constructor
	 */
	public JSONSerialize() {
		super();
		declaredArguments = new Argument[] {
		    new Argument( true, Argument.ANY, Key.data ),
		    // NOT A BOOLEAN! Can be true, false, row, column, or struct
		    new Argument( false, Argument.STRING, Key.queryFormat, Set.of(
		        Validator.valueOneOf( "true", "false", "row", "column", "struct" )
		    ) ),
		    // Don't set this to a boolean, Lucee accepts a charset here which ColdBox passes
		    new Argument( false, Argument.STRING, Key.useSecureJSONPrefix, false ),
		    new Argument( false, Argument.BOOLEAN, Key.useCustomSerializer ),
		    new Argument( false, Argument.BOOLEAN, Key.pretty, false )
		};
	}

	/**
	 * Converts a BoxLang value (struct, array, query, set, class, string, number, boolean or null) into a JSON (JavaScript Object Notation)
	 * string.
	 * <p>
	 * Also available as the <code>toJSON()</code> member function on arrays, structs, queries, sets, classes, strings, numbers and booleans.
	 * The <code>listToJSON()</code> member function on a string first splits the string as a comma-delimited list and serializes it as a JSON
	 * array.
	 *
	 * <pre>
	 * jsonSerialize( { name: "BoxLang", tags: [ "jvm" ] } ) // {"name":"BoxLang","tags":["jvm"]}
	 * "foo,bar,baz".listToJSON() // ["foo","bar","baz"]
	 * </pre>
	 *
	 * <h2>Query Format Options</h2>
	 * The <code>queryFormat</code> argument determines how queries are serialized:
	 * <ul>
	 * <li><code>row</code> or <code>false</code>: Serializes the query as a struct with two keys:
	 * <code>columns</code> (an array of column names) and <code>data</code> (an array of arrays representing
	 * each row's data).</li>
	 * <li><code>column</code> or <code>true</code>: Serializes the query as a struct with three keys:
	 * <code>rowCount</code> (the number of rows), <code>columns</code> (an array of column names), and
	 * <code>data</code> (a struct where each key is a column name and the value is an array of values for that column).</li>
	 * <li><code>struct</code>: Serializes the query as an array of structs, where each struct represents a row of data.</li>
	 * </ul>
	 * If queryFormat is not passed, the runtime setting <code>defaultJSONQuerySerializationFormat</code> is used, which is <code>struct</code>
	 * when not configured.
	 * A query column is serialized as an array of its values.
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param arguments Argument scope for the BIF.
	 *
	 * @argument.data The value to convert to a JSON string.
	 *
	 * @argument.queryFormat How to serialize a query. Valid values are: true, false, row, column, struct. Defaults to the runtime configured
	 *                       format, which is "struct" if not configured.
	 *
	 * @argument.useSecureJSONPrefix If true, the JSON string is prefixed with a secure JSON prefix. Not implemented yet.
	 *
	 * @argument.useCustomSerializer If true, the JSON string is serialized using a custom serializer. Not implemented yet.
	 *
	 * @argument.pretty If true, the JSON string is formatted with indentation and line breaks for readability. Defaults to false.
	 *
	 * @throws BoxRuntimeException                                           If the value cannot be serialized.
	 *
	 * @throws ortus.boxlang.runtime.types.exceptions.BoxValidationException If queryFormat is not one of the valid values.
	 *
	 * @return The JSON string representation of the value.
	 */
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		// TODO useSecureJSONPrefix - Don't assume this is a boolean, Lucee accepts a charset here which ColdBox passes

		Object	obj			= arguments.get( Key.data );
		String	queryFormat	= arguments.getAsString( Key.queryFormat );

		// If queryFormat wasn't provided (null), use the runtime default
		if ( queryFormat == null ) {
			queryFormat = JSONUtil.getDefaultQuerySerializationFormat( context );
		} else {
			queryFormat = queryFormat.toLowerCase();
		}

		// Normalize Params
		if ( queryFormat.equals( "yes" ) ) {
			queryFormat = "true";
		}
		if ( queryFormat.equals( "no" ) ) {
			queryFormat = "false";
		}

		// If we called "foo,bar".listToJSON(), then we need to convert the string to a list
		if ( arguments.get( BIF.__functionName ).equals( Key.listToJSON ) ) {
			obj = ListUtil.asList( StringCaster.cast( arguments.get( Key.data ) ), "," );
		}

		// A query column is serialized as an array of the column values, not as the value of the current row
		if ( obj instanceof QueryColumn column ) {
			obj = column.getColumnDataAsArray();
		}

		// Serialize the object to JSON
		String dateTimeMask = JSONUtil.getSerializationDateTimeMask( context );
		try {
			// Jackson Jr doesn't have any sort of extendable feature or context I can use, so I have to use thread local to
			// inform the query serializer what format to use if it encounters a query.
			BoxQuerySerializer.currentQueryFormat.set( queryFormat );
			// Same approach for the date time mask used when serializing dates
			if ( dateTimeMask != null ) {
				DateTime.serializationDateTimeMask.set( dateTimeMask );
			}
			return JSONUtil.getJSONBuilder( arguments.getAsBoolean( Key.pretty ) ).asString( obj );
		} catch ( Exception e ) {
			throw new BoxRuntimeException( "Error serializing to JSON", e );
		} finally {
			BoxQuerySerializer.currentQueryFormat.remove();
			DateTime.serializationDateTimeMask.remove();
		}
	}
}
