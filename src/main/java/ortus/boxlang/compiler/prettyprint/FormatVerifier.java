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

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import ortus.boxlang.compiler.ast.BoxClass;
import ortus.boxlang.compiler.ast.BoxInterface;
import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.parser.Parser;
import ortus.boxlang.compiler.parser.ParsingResult;

/**
 * Checks that formatted source is still valid code that means the same as the original. The formatter CLI runs it
 * before it writes a file, so a formatter bug can never silently replace a source file with broken or different code.
 * <p>
 * The formatted text is parsed again and, optionally, its AST is compared with the AST of the original. The comparison
 * ignores what formatting is allowed to change: positions, source text, comments, structural template whitespace, the
 * empty body of a self-closed component, and statement blocks that wrap a single statement (the formatter can add or
 * remove those braces).
 */
public final class FormatVerifier {

	/**
	 * Prevents instantiation of this utility class.
	 */
	private FormatVerifier() {
	}

	/**
	 * Verifies formatted source against the parse of the original.
	 *
	 * @param original   the successful parse of the original source
	 * @param formatted  the formatted source
	 * @param sourceType the source type the original was parsed as
	 * @param compareAst true to also compare the normalized ASTs, false to only require that the output parses
	 *
	 * @return empty when the output is valid, otherwise a message that says what is wrong
	 */
	public static Optional<String> verify( ParsingResult original, String formatted, BoxSourceType sourceType, boolean compareAst ) {
		boolean			classOrInterface	= original.getRoot() instanceof BoxClass || original.getRoot() instanceof BoxInterface;
		ParsingResult	reparsed;
		try {
			reparsed = new Parser().parse( formatted, sourceType, classOrInterface, false );
		} catch ( IOException | RuntimeException e ) {
			return Optional.of( "the formatter produced code that cannot be parsed: " + e.getMessage() );
		}
		if ( !reparsed.isCorrect() ) {
			return Optional.of( "the formatter produced invalid code: " + reparsed.getIssues().get( 0 ) );
		}
		if ( compareAst ) {
			Object	before	= normalize( original.getRoot().toMap() );
			Object	after	= normalize( reparsed.getRoot().toMap() );
			if ( !before.equals( after ) ) {
				return Optional.of( "the formatter changed the meaning of the code at " + firstDifference( before, after, "" ) );
			}
		}
		return Optional.empty();
	}

	/**
	 * An AST map without what formatting is allowed to change.
	 *
	 * @param value an AST map, list or leaf value
	 *
	 * @return the normalized value
	 */
	@SuppressWarnings( "unchecked" )
	static Object normalize( Object value ) {
		if ( value instanceof Map<?, ?> map ) {
			Object type = map.get( "ASTType" );
			if ( "BoxStatementBlock".equals( type ) && map.get( "body" ) instanceof List<?> body ) {
				List<?> significant = body.stream().filter( item -> !isStructuralWhitespace( item ) ).toList();
				if ( significant.size() == 1 ) {
					return normalize( significant.get( 0 ) );
				}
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
					result.put( key, normalizeText( entry.getValue(), false ) );
					continue;
				}
				if ( "BoxBufferOutput".equals( type ) && key.equals( "expression" ) ) {
					result.put( key, normalizeText( entry.getValue(), true ) );
					continue;
				}
				result.put( key, normalize( entry.getValue() ) );
			}
			return result;
		}
		if ( value instanceof List<?> list ) {
			List<Object> result = new ArrayList<>();
			for ( Object item : list ) {
				if ( !isStructuralWhitespace( item ) ) {
					result.add( normalize( item ) );
				}
			}
			return result;
		}
		return value;
	}

	/**
	 * Normalizes the string values of a subtree. Doc text is re-flowed by design, so all its whitespace is collapsed.
	 * Template text is re-indented, so only line indentation, blank lines and the whitespace around it are ignored: a
	 * change to the text on a line still counts.
	 *
	 * @param value       the subtree
	 * @param indentation true to ignore only indentation (template text), false to collapse all whitespace (doc text)
	 *
	 * @return the normalized subtree
	 */
	@SuppressWarnings( "unchecked" )
	private static Object normalizeText( Object value, boolean indentation ) {
		Object normalized = normalize( value );
		if ( normalized instanceof Map<?, ?> map ) {
			Map<String, Object> copy = new TreeMap<>( ( Map<String, Object> ) map );
			copy.replaceAll( ( k, v ) -> v instanceof String s && k.equals( "value" )
			    ? ( indentation ? s.replaceAll( "[ \\t]*(\\r\\n|\\r|\\n)[ \\t\\r\\n]*", "\n" ) : s.replaceAll( "\\s+", " " ) ).strip()
			    : normalizeText( v, indentation ) );
			return copy;
		}
		if ( normalized instanceof List<?> list ) {
			return list.stream().map( item -> normalizeText( item, indentation ) ).toList();
		}
		return normalized;
	}

	/**
	 * Whether a template statement is only the whitespace between two tags.
	 *
	 * @param item a statement of a template body
	 *
	 * @return true for whitespace-only template output
	 */
	private static boolean isStructuralWhitespace( Object item ) {
		return item instanceof Map<?, ?> map
		    && "BoxBufferOutput".equals( map.get( "ASTType" ) )
		    && map.get( "expression" ) instanceof Map<?, ?> expression
		    && "BoxStringLiteral".equals( expression.get( "ASTType" ) )
		    && String.valueOf( expression.get( "value" ) ).isBlank()
		    && ( String.valueOf( expression.get( "value" ) ).isEmpty() || String.valueOf( expression.get( "value" ) ).contains( "\n" ) );
	}

	/**
	 * Describes the first place where two normalized ASTs differ, to make a failure actionable.
	 *
	 * @param before the original normalized AST
	 * @param after  the formatted normalized AST
	 * @param path   the path to the current node
	 *
	 * @return a short description such as {@code /BoxScript/BoxIfElse.condition}
	 */
	private static String firstDifference( Object before, Object after, String path ) {
		if ( before instanceof Map<?, ?> beforeMap && after instanceof Map<?, ?> afterMap ) {
			for ( Object key : beforeMap.keySet() ) {
				if ( !afterMap.containsKey( key ) ) {
					return path + "/" + key + " (missing after formatting)";
				}
				if ( !String.valueOf( beforeMap.get( key ) ).equals( String.valueOf( afterMap.get( key ) ) ) ) {
					Object	type	= beforeMap.get( "ASTType" );
					String	prefix	= type != null ? type + "." : "";
					return firstDifference( beforeMap.get( key ), afterMap.get( key ), path + "/" + prefix + key );
				}
			}
			for ( Object key : afterMap.keySet() ) {
				if ( !beforeMap.containsKey( key ) ) {
					return path + "/" + key + " (new after formatting)";
				}
			}
		} else if ( before instanceof List<?> beforeList && after instanceof List<?> afterList ) {
			if ( beforeList.size() != afterList.size() ) {
				return path + " (" + beforeList.size() + " items became " + afterList.size() + ")";
			}
			for ( int i = 0; i < beforeList.size(); i++ ) {
				if ( !String.valueOf( beforeList.get( i ) ).equals( String.valueOf( afterList.get( i ) ) ) ) {
					return firstDifference( beforeList.get( i ), afterList.get( i ), path + "[" + i + "]" );
				}
			}
		}
		return path;
	}
}
