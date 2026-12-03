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
package ortus.boxlang.runtime.bifs.global.string;

import ortus.boxlang.runtime.bifs.BIF;
import ortus.boxlang.runtime.bifs.BoxBIF;
import ortus.boxlang.runtime.bifs.BoxMember;
import ortus.boxlang.runtime.config.util.PlaceholderHelper;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Argument;
import ortus.boxlang.runtime.types.BoxLangType;

@BoxBIF( description = "Bind values to placeholders in a string template" )
@BoxMember( type = BoxLangType.STRING_STRICT, name = "bind" )
public class StringBind extends BIF {

	/**
	 * Constructor
	 */
	public StringBind() {
		super();
		declaredArguments = new Argument[] {
		    new Argument( true, Argument.STRING, Key.string ),
		    new Argument( true, Argument.STRUCT_LOOSE, Key.placeholders )
		};
	}

	/**
	 * Bind a set of values to the placeholders of a string. Each placeholder is written as <code>${placeholder-name}</code>, and can be used
	 * anywhere and multiple times in the string.
	 * A default value can be provided with <code>${placeholder-name:default}</code>. Placeholders with no value and no default are left
	 * untouched.
	 * Also available as the string member function <code>bind()</code>.
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param arguments Argument scope for the BIF.
	 *
	 * @argument.string The string with the placeholders.
	 *
	 * @argument.placeholders A struct with the values of the placeholders, keyed by placeholder name.
	 *
	 * @return The string with the placeholders replaced by their values.
	 */
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		String input = arguments.getAsString( Key.string );
		return PlaceholderHelper.resolvePreservingUnresolved( input, arguments.getAsStruct( Key.placeholders ) );
	}
}
