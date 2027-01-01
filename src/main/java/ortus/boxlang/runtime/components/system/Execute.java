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

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import ortus.boxlang.runtime.components.Attribute;
import ortus.boxlang.runtime.components.BoxComponent;
import ortus.boxlang.runtime.components.Component;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.dynamic.ExpressionInterpreter;
import ortus.boxlang.runtime.dynamic.casters.StructCaster;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.validation.Validator;

// The component permits a body for compatibility.
@BoxComponent( description = "Execute external programs and capture their output", allowsBody = true )
public class Execute extends Component {

	/**
	 * --------------------------------------------------------------------------
	 * Constructor(s)
	 * --------------------------------------------------------------------------
	 */

	public Execute() {
		super();
		declaredAttributes = new Attribute[] {
		    new Attribute( Key.variable, "string" ),
		    new Attribute( Key._name, "string", Set.of( Validator.REQUIRED ) ),
		    new Attribute( Key.arguments, "any" ),
		    new Attribute( Key.timeout, "long" ),
		    new Attribute( Key.terminateOnTimeout, "boolean", false ),
		    new Attribute( Key.directory, "string" ),
		    new Attribute( Key.outputFile, "string" ),
		    new Attribute( Key.errorFile, "string" ),
		    new Attribute( Key.errorVariable, "string" ),
		    new Attribute( Key.exitCode, "string" ),
		    new Attribute( Key.inheritEnvironment, "boolean", true ),
		    new Attribute( Key.environment, "struct", new Struct() )
		};
	}

	/**
	 * Component variation of Execute function
	 *
	 * @param context        The context in which the Component is being invoked
	 * @param attributes     The attributes to the Component
	 * @param body           The body of the Component
	 * @param executionState The execution state of the Component
	 *
	 * @attribute.variable The variable name to produce
	 *
	 * @attribute.errorVariable Optional variable to produce for error output
	 *
	 * @attribute.name The process name or binary path ( e.g. bash or /bin/sh ). When arguments are omitted or empty,
	 *                 this may also contain the arguments, with single or double quotes around values containing spaces.
	 *
	 * @attribute.arguments The process arguments ( e.g. for `java --version` this would be `--version` )
	 *
	 * @attribute.timeout The timeout to wait for the command, in seconds ( default unlimited )
	 *
	 * @attribute.terminateOnTimeout Whether to terminate the process/command if a timeout is reached
	 *
	 * @attribute.directory A working directory to execute the command from
	 *
	 * @attribute.ouptutFile An optional file path to write the command output to
	 *
	 * @attribute.errorFile An optional file path to write errors to
	 *
	 * @attribute.exitCode An optional variable to set the exit code into
	 *
	 * @attribute.inheritEnvironment Whether to inherit the parent process environment variables. Defaults to true.
	 *
	 * @attribute.environment A struct of environment variables to pass to the process. Merged in after the inherit decision.
	 *
	 */
	public BodyResult _invoke( IBoxContext context, IStruct attributes, ComponentBody body, IStruct executionState ) {
		Object arguments = attributes.get( Key.arguments );
		if ( arguments == null || arguments instanceof String text && parseCommand( text ).isEmpty()
		    || arguments instanceof List<?> list && list.isEmpty() ) {
			List<String> command = parseCommand( attributes.getAsString( Key._name ) );
			if ( !command.isEmpty() ) {
				attributes.put( Key._name, command.get( 0 ) );
				attributes.put( Key.arguments, new Array( command.subList( 1, command.size() ) ) );
			}
		}

		if ( attributes.containsKey( Key.outputFile ) ) {
			attributes.put( Key.output, attributes.get( Key.outputFile ) );
		}
		if ( attributes.containsKey( Key.errorFile ) ) {
			attributes.put( Key.error, attributes.get( Key.errorFile ) );
		}

		IStruct response = StructCaster
		    .cast( runtime.getFunctionService().getGlobalFunction( Key.systemExecute ).invoke( context, attributes, false, Key.execute ) );

		if ( attributes.getAsString( Key.exitCode ) != null ) {
			ExpressionInterpreter.setVariable( context, attributes.getAsString( Key.exitCode ), response.getAsInteger( Key.exitCode ) );
		}

		if ( attributes.getAsString( Key.variable ) != null ) {
			// Set the result(s) back into the page
			ExpressionInterpreter.setVariable( context, attributes.getAsString( Key.variable ), response.getAsString( Key.output ) );
		}

		if ( attributes.containsKey( Key.errorVariable ) ) {
			ExpressionInterpreter.setVariable( context, attributes.getAsString( Key.errorVariable ), response.getAsString( Key.error ) );
		}

		return DEFAULT_RETURN;
	}

	/**
	 * Split a command into its executable and arguments using quoting and whitespace rules.
	 * Matching single and double quotes group text and are removed; empty and whitespace-only tokens are discarded.
	 *
	 * @param command The command string to split.
	 *
	 * @return The executable and arguments in order.
	 */
	static List<String> parseCommand( String command ) {
		List<String>	tokens	= new ArrayList<>();
		StringBuilder	token	= new StringBuilder();
		char			quote	= 0;

		for ( int i = 0; i < command.length(); i++ ) {
			char current = command.charAt( i );
			if ( quote != 0 ) {
				if ( current == quote ) {
					quote = 0;
				} else {
					token.append( current );
				}
			} else if ( ( current == '"' || current == '\'' ) && command.indexOf( current, i + 1 ) >= 0 ) {
				quote = current;
			} else if ( current == ' ' || current == '\b' || current == '\t' || current == '\n' || current == '\r' || current == '\f' ) {
				addToken( tokens, token );
			} else {
				token.append( current );
			}
		}
		addToken( tokens, token );
		return tokens;
	}

	/**
	 * Add a trimmed, non-empty token to the command and clear the token buffer.
	 *
	 * @param tokens The command tokens collected so far.
	 * @param token  The buffer containing the next token.
	 */
	private static void addToken( List<String> tokens, StringBuilder token ) {
		String value = token.toString().trim();
		if ( !value.isEmpty() ) {
			tokens.add( value );
		}
		token.setLength( 0 );
	}
}
