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
package ortus.boxlang.runtime.bifs.global.string;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ortus.boxlang.runtime.bifs.BIF;
import ortus.boxlang.runtime.bifs.BoxBIF;
import ortus.boxlang.runtime.bifs.BoxMember;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Argument;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.BoxLangType;
import ortus.boxlang.runtime.types.util.RegexUtil;
import ortus.boxlang.runtime.util.RegexBuilder;

@BoxBIF( description = "Find all matches of a regular expression in a string" )
@BoxBIF( alias = "reMatchNoCase" )
@BoxMember( type = BoxLangType.STRING_STRICT, name = "reMatch", objectArgument = "string" )
@BoxMember( type = BoxLangType.STRING_STRICT, name = "reMatchNoCase", objectArgument = "string" )
public class ReMatch extends BIF {

	private static final Key reMatchNoCase = Key.of( "reMatchNoCase" );

	/**
	 * Constructor
	 */
	public ReMatch() {
		super();
		declaredArguments = new Argument[] {
		    new Argument( true, "string", Key.reg_expression ),
		    new Argument( true, "string", Key.string )
		};
	}

	/**
	 * Uses a regular expression (RE) to find every match in a string. <code>ReMatch</code> is case-sensitive and its alias
	 * <code>ReMatchNoCase</code> is case-insensitive.
	 * Both are also available as string member functions. Zero-length matches are skipped, but matches
	 * consisting only of whitespace are returned like any other match.
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param arguments Argument scope for the BIF.
	 *
	 * @argument.reg_expression The regular expression to search for.
	 *
	 * @argument.string The string to search in.
	 *
	 * @return An array with every non-empty match, in order. The array is empty if nothing matches.
	 */
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		String	reg_expression	= arguments.getAsString( Key.reg_expression );
		String	string			= arguments.getAsString( Key.string );
		boolean	noCase			= arguments.get( BIF.__functionName ).equals( reMatchNoCase );

		if ( string == null ) {
			return new Array();
		}

		// Posix replacement for character classes
		reg_expression	= RegexUtil.posixReplace( reg_expression, noCase );
		// Ignore non-quantifier curly braces like PERL
		reg_expression	= RegexUtil.replaceNonQuantiferCurlyBraces( reg_expression );

		Matcher	matcher	= RegexBuilder.of( string, reg_expression, noCase, Pattern.DOTALL ).matcher();
		Array	result	= new Array();

		while ( matcher.find() ) {
			String match = matcher.group();
			// Only skip zero-length matches. Whitespace-only matches are legitimate results,
			// for example the last line of a string that contains only indentation.
			if ( !match.isEmpty() ) {
				result.add( match );
			}
		}

		return result;
	}

}
