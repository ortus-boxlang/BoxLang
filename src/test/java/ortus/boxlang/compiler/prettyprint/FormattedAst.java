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
package ortus.boxlang.compiler.prettyprint;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What formatting is allowed to change in an AST, so two parses can be compared: positions, source text, comments,
 * structural template whitespace, a self-closed body-less component's empty body and, unless the comparison is strict,
 * the braces around a single statement.
 */
final class FormattedAst {

	/**
	 * Not instantiable: this class only holds static helpers.
	 */
	private FormattedAst() {
	}

	/**
	 * Normalizes an AST map so two parses of the same code compare equal even when formatting moved positions, comments or whitespace.
	 *
	 * @param value  an AST map ({@code toMap()})
	 * @param strict true to keep the braces around a single statement, false to treat a block holding one statement as that statement
	 *
	 * @return the normalized tree
	 */
	@SuppressWarnings( "unchecked" )
	static Object normalize( Object value, boolean strict ) {
		if ( !strict ) {
			// the lenient form is the one the CLI verifier uses
			return FormatVerifier.normalize( value );
		}
		if ( value instanceof Map<?, ?> map ) {
			Object type = map.get( "ASTType" );
			if ( !strict && "BoxStatementBlock".equals( type ) && map.get( "body" ) instanceof List<?> body && body.size() == 1 ) {
				return normalize( body.get( 0 ), strict );
			}
			Map<String, Object> copy = new LinkedHashMap<>( ( Map<String, Object> ) map );
			if ( "BoxComponent".equals( type ) && copy.get( "body" ) instanceof List<?> body && body.isEmpty() ) {
				copy.put( "body", null );
			}
			// a catch type is a name either way: <bx:catch> (any) prints as type="any"
			if ( "BoxTryCatch".equals( type ) && copy.get( "catchTypes" ) instanceof List<?> types ) {
				copy.put( "catchTypes", types.stream().map( t -> t instanceof Map<?, ?> m ? String.valueOf( m.get( "value" ) ).toLowerCase() : t ).toList() );
			}
			boolean				node	= copy.containsKey( "position" ) || copy.containsKey( "comments" );
			Map<String, Object>	result	= new TreeMap<>();
			for ( var entry : copy.entrySet() ) {
				String key = entry.getKey();
				if ( key.equals( "position" ) || key.equals( "comments" ) || ( node && key.equals( "sourceText" ) ) ) {
					continue;
				}
				if ( key.equals( "documentation" ) ) {
					result.put( key, normalizeText( entry.getValue(), false, strict ) );
					continue;
				}
				if ( "BoxBufferOutput".equals( type ) && key.equals( "expression" ) ) {
					result.put( key, normalizeText( entry.getValue(), true, strict ) );
					continue;
				}
				result.put( key, normalize( entry.getValue(), strict ) );
			}
			return result;
		}
		if ( value instanceof List<?> list ) {
			List<Object> result = new ArrayList<>();
			for ( Object item : list ) {
				if ( !isStructuralWhitespace( item ) ) {
					result.add( normalize( item, strict ) );
				}
			}
			return result;
		}
		return value;
	}

	/**
	 * Normalizes the text inside a documentation or buffer output node so that whitespace differences the formatter may introduce are ignored.
	 *
	 * @param value       the AST value holding the text, normalized recursively
	 * @param indentation true to collapse only the indentation around line breaks (buffer output), false to collapse every whitespace run to one
	 *                     space (documentation)
	 * @param strict      whether the strict comparison is in effect, passed through to {@link #normalize(Object, boolean)}
	 *
	 * @return the value with the text of every {@code value} entry normalized
	 */
	@SuppressWarnings( "unchecked" )
	private static Object normalizeText( Object value, boolean indentation, boolean strict ) {
		Object normalized = normalize( value, strict );
		if ( normalized instanceof Map<?, ?> map ) {
			Map<String, Object> copy = new TreeMap<>( ( Map<String, Object> ) map );
			copy.replaceAll( ( k, v ) -> v instanceof String s && k.equals( "value" )
			    ? ( indentation ? s.replaceAll( "[ \\t]*(\\r\\n|\\r|\\n)[ \\t\\r\\n]*", "\n" ) : s.replaceAll( "\\s+", " " ) ).strip()
			    : normalizeText( v, indentation, strict ) );
			return copy;
		}
		if ( normalized instanceof List<?> list ) {
			return list.stream().map( item -> normalizeText( item, indentation, strict ) ).toList();
		}
		return normalized;
	}

	/**
	 * Tells whether a template body item is only whitespace that separates statements: a buffer output of an empty or blank string literal that is
	 * empty or contains a line break. Such items carry no meaning and the formatter may add or remove them.
	 *
	 * @param item an item of an AST list
	 *
	 * @return true if the item is structural whitespace
	 */
	private static boolean isStructuralWhitespace( Object item ) {
		return item instanceof Map<?, ?> map
		    && "BoxBufferOutput".equals( map.get( "ASTType" ) )
		    && map.get( "expression" ) instanceof Map<?, ?> expression
		    && "BoxStringLiteral".equals( expression.get( "ASTType" ) )
		    && String.valueOf( expression.get( "value" ) ).isBlank()
		    && ( String.valueOf( expression.get( "value" ) ).isEmpty() || String.valueOf( expression.get( "value" ) ).contains( "\n" ) );
	}
}
