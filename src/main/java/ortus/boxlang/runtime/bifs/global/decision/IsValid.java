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
package ortus.boxlang.runtime.bifs.global.decision;

import ortus.boxlang.runtime.bifs.BIF;
import ortus.boxlang.runtime.bifs.BoxBIF;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Argument;
import ortus.boxlang.runtime.util.ValidationUtil;

@BoxBIF( description = "Validate data against specified criteria" )
public class IsValid extends BIF {

	/**
	 * Constructor
	 */
	public IsValid() {
		super();
		declaredArguments = new Argument[] {
		    new Argument( true, "string", Key.type ),
		    new Argument( true, "any", Key.value ),
		    new Argument( false, "any", Key.min ),
		    new Argument( false, "any", Key.max ),
		    new Argument( false, "any", Key.pattern, "" ),
		};
	}

	/**
	 * Validates a value against a named type, using the type's own rules. Some types take extra arguments:
	 * <ul>
	 * <li><code>range</code> checks that the value is numeric and between <code>min</code> and <code>max</code></li>
	 * <li><code>regex</code> / <code>regular_expression</code> checks the value against <code>pattern</code> (or <code>min</code> if no pattern
	 * is given)</li>
	 * </ul>
	 * <p>
	 * Valid types: any, array, binary, boolean, class, closure, component, creditcard, date, email, eurodate, float, function, guid, hex, integer,
	 * lambda, number, numeric, query, range, regex, regular_expression, social_security_number, ssn, string, struct, telephone, time, udf, url,
	 * usdate, uuid, variablename, xml and zipcode. An unknown type throws an IllegalArgumentException, as does the regex type with no pattern.
	 *
	 * @argument.type The type to validate the value against (case-insensitive).
	 *
	 * @argument.value The value to validate.
	 *
	 * @argument.min Optional. The minimum value for the range type, or the pattern for the regex types when no pattern argument is given.
	 *
	 * @argument.max Optional. The maximum value for the range type.
	 *
	 * @argument.pattern Optional. The regular expression used by the regex and regular_expression types. Defaults to an empty string.
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param arguments Argument scope for the BIF.
	 *
	 * @return True if the value is valid for the type, false otherwise.
	 */
	@Override
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		return ValidationUtil.isValid(
		    context,
		    arguments.getAsString( Key.type ),
		    arguments.get( Key.value ),
		    arguments.get( Key.min ),
		    arguments.get( Key.max ),
		    arguments.get( Key.pattern )
		);
	}
}