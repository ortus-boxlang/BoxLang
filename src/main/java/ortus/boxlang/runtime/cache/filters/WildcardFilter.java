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
package ortus.boxlang.runtime.cache.filters;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.exceptions.BoxValidationException;

/**
 * A filter that uses globbing style wildcards to filter cache keys case-sensitive or not.
 * Ex: hello*world, hello?world, hello[abc]world, hello[^abc]world, lui?, lui*, lui[abc]world, lui[^abc]world
 * Ex: box:* will match all keys that start with box:
 */
public class WildcardFilter implements ICacheKeyFilter {

	/**
	 * The pattern to use for the wildcard
	 */
	protected final Pattern regexPattern;

	/**
	 * Create a new widlcard filter with a case-insensitive widlcard
	 *
	 * @param wildcard The widlcard to use
	 */
	public WildcardFilter( String wildcard ) {
		this( wildcard, true );
	}

	/**
	 * Create a new wildcard filter
	 *
	 * @param wildcard   The wildcard to use
	 * @param ignoreCase Whether the wildcard should be case-sensitive
	 */
	public WildcardFilter( String wildcard, boolean ignoreCase ) {
		try {
			regexPattern = Pattern.compile( toRegex( wildcard ), ignoreCase ? Pattern.CASE_INSENSITIVE : 0 );
		} catch ( PatternSyntaxException e ) {
			throw new BoxValidationException( "Invalid wildcard: " + wildcard, e );
		}
	}

	/**
	 * Translate a wildcard into a regular expression in one pass, so a character is never escaped twice.
	 * <ul>
	 * <li>{@code *} and {@code **} match any run of characters</li>
	 * <li>{@code ?} matches one character</li>
	 * <li>{@code [abc]} and {@code [a-c]} match one character of the set; {@code [!abc]} and {@code [^abc]} match one character that is not in it.
	 * A {@code [} with no closing {@code ]} is a plain bracket</li>
	 * <li>a backslash makes the next character literal, such as {@code \*} or {@code \[}</li>
	 * <li>every other character matches itself, so {@code x.y}, {@code a(b)} and {@code a+b} match exactly those keys</li>
	 * </ul>
	 *
	 * @param wildcard The wildcard
	 *
	 * @return The regular expression
	 */
	private static String toRegex( String wildcard ) {
		StringBuilder	regex	= new StringBuilder();
		int				length	= wildcard.length();
		for ( int i = 0; i < length; i++ ) {
			char c = wildcard.charAt( i );
			switch ( c ) {
				case '*' :
					// A run of stars is one star
					while ( i + 1 < length && wildcard.charAt( i + 1 ) == '*' ) {
						i++;
					}
					regex.append( ".*" );
					break;
				case '?' :
					regex.append( '.' );
					break;
				case '\\' :
					// Escape: the next character is literal. A trailing backslash is a literal backslash
					if ( i + 1 < length ) {
						appendLiteral( regex, wildcard.charAt( ++i ) );
					} else {
						appendLiteral( regex, c );
					}
					break;
				case '[' :
					int close = findSetEnd( wildcard, i );
					if ( close < 0 ) {
						appendLiteral( regex, c );
					} else {
						appendSet( regex, wildcard.substring( i + 1, close ) );
						i = close;
					}
					break;
				default :
					appendLiteral( regex, c );
			}
		}
		return regex.toString();
	}

	/**
	 * Find the {@code ]} that closes the character set opened at {@code open}.
	 * A {@code ]} right after the opening (or after its {@code !} or {@code ^}) is a member of the set, as in shell globs.
	 *
	 * @param wildcard The wildcard
	 * @param open     The index of the {@code [}
	 *
	 * @return The index of the closing bracket, or -1 when the set is not closed
	 */
	private static int findSetEnd( String wildcard, int open ) {
		int start = open + 1;
		if ( start < wildcard.length() && ( wildcard.charAt( start ) == '!' || wildcard.charAt( start ) == '^' ) ) {
			start++;
		}
		// The first character of the set is never the end
		return wildcard.indexOf( ']', start + 1 );
	}

	/**
	 * Add a character set to the regular expression
	 *
	 * @param regex The regular expression being built
	 * @param set   What is between the brackets
	 */
	private static void appendSet( StringBuilder regex, String set ) {
		regex.append( '[' );
		int start = 0;
		if ( !set.isEmpty() && ( set.charAt( 0 ) == '!' || set.charAt( 0 ) == '^' ) ) {
			regex.append( '^' );
			start = 1;
		}
		for ( int i = start; i < set.length(); i++ ) {
			char c = set.charAt( i );
			// Only the characters that mean something inside a Java character class need a backslash. A dash stays: it makes a range
			if ( c == '\\' || c == '[' || c == ']' || c == '&' || c == '^' ) {
				regex.append( '\\' );
			}
			regex.append( c );
		}
		regex.append( ']' );
	}

	/**
	 * Add a character that has to match itself
	 *
	 * @param regex The regular expression being built
	 * @param c     The character
	 */
	private static void appendLiteral( StringBuilder regex, char c ) {
		if ( ".[]{}()*+-?^$|\\".indexOf( c ) >= 0 ) {
			regex.append( '\\' );
		}
		regex.append( c );
	}

	/**
	 * Apply the regex to the key
	 */
	@Override
	public boolean test( Key input ) {
		return regexPattern.matcher( input.toString() ).matches();
	}
}
