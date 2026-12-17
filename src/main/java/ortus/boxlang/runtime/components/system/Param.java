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
package ortus.boxlang.runtime.components.system;

import java.util.Set;

import ortus.boxlang.runtime.components.Attribute;
import ortus.boxlang.runtime.components.BoxComponent;
import ortus.boxlang.runtime.components.Component;
import ortus.boxlang.runtime.context.FunctionBoxContext;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.dynamic.ExpressionInterpreter;
import ortus.boxlang.runtime.scopes.IScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Function;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.exceptions.BoxValidationException;
import ortus.boxlang.runtime.util.ValidationUtil;
import ortus.boxlang.runtime.validation.Validator;

@BoxComponent( description = "Define and validate parameters with default values" )
public class Param extends Component {

	/**
	 * --------------------------------------------------------------------------
	 * Constructor(s)
	 * --------------------------------------------------------------------------
	 */

	public Param() {
		super();
		this.declaredAttributes = new Attribute[] {
		    new Attribute( Key._NAME, "string", Set.of( Validator.REQUIRED ) ),
		    new Attribute( Key.type, "string" ),
		    new Attribute( Key._DEFAULT, "function" ),
		    new Attribute( Key.max, "numeric" ),
		    new Attribute( Key.min, "numeric" ),
		    new Attribute( Key.pattern, "string" )
		};
	}

	/**
	 * Tests for a parameter's existence, tests its data type, and, if a default value is not assigned, optionally provides one.
	 *
	 * @param context        The context in which the Component is being invoked
	 * @param attributes     The attributes to the Component
	 * @param body           The body of the Component
	 * @param executionState The execution state of the Component
	 *
	 * @attribute.name The name of the parameter
	 *
	 * @attribute.type The data type of the parameter
	 *
	 * @attribute.default The default value of the parameter. Compiled expressions are deferred until the variable is missing.
	 *
	 * @attribute.max The maximum value of the parameter
	 *
	 * @attribute.min The minimum value of the parameter
	 *
	 * @attribute.pattern The pattern of the parameter
	 *
	 */
	public BodyResult _invoke( IBoxContext context, IStruct attributes, ComponentBody body, IStruct executionState ) {
		String		varName			= attributes.getAsString( Key._NAME );
		Function	defaultValue	= attributes.getAsFunction( Key._DEFAULT );
		Object		existingValue	= ExpressionInterpreter.getVariable( context, varName, defaultValue != null );
		String		type			= attributes.getAsString( Key.type );
		Object		min				= attributes.get( Key.min );
		Object		max				= attributes.get( Key.max );
		Object		pattern			= attributes.get( Key.pattern );

		if ( existingValue == null && defaultValue != null ) {
			// The generated closure defers an expression, not a new user function scope.
			// Preserve explicit local/arguments references and assignment targets from the caller.
			Object value = defaultValue.invoke( new FunctionBoxContext( context, defaultValue ) {

				@Override
				public IScope getScopeNearby( Key name, boolean shallow ) {
					return context.getScopeNearby( name, shallow );
				}

				@Override
				public ScopeSearchResult scopeFindNearby( Key key, IScope defaultScope, boolean shallow, boolean forAssign ) {
					return context.scopeFindNearby( key, defaultScope, shallow, forAssign );
				}

				@Override
				public IScope getDefaultAssignmentScope() {
					return context.getDefaultAssignmentScope();
				}
			} );
			validateValue( context, varName, type, value, min, max, pattern );
			ExpressionInterpreter.setVariable( context, varName, value );
		} else if ( existingValue != null ) {
			validateValue( context, varName, type, existingValue, min, max, pattern );
		}

		return DEFAULT_RETURN;
	}

	/**
	 * Validates a parameter value against the requested type and optional constraints before it is used.
	 *
	 * @param context The context in which the component is being invoked
	 * @param varName The name of the parameter being validated
	 * @param type    The requested type, or null/blank for any value
	 * @param value   The value to validate
	 * @param min     The optional minimum value for range or fallback pattern for regex types
	 * @param max     The optional maximum value for range types
	 * @param pattern The optional regular expression pattern for regex types
	 *
	 * @throws BoxValidationException When the value is not valid for the requested type
	 */
	private void validateValue( IBoxContext context, String varName, String type, Object value, Object min, Object max, Object pattern ) {
		if ( type == null || type.isBlank() || type.trim().equalsIgnoreCase( "any" ) ) {
			return;
		}
		if ( !ValidationUtil.isValid( context, type, value, min, max, pattern ) ) {
			throw new BoxValidationException(
			    "The parameter [" + varName + "] with value [" + value + "] is not a valid [" + type + "] value." );
		}
	}

}
