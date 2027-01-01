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
package ortus.boxlang.runtime.bifs.global.system;

import java.io.UnsupportedEncodingException;

import ortus.boxlang.runtime.bifs.BIF;
import ortus.boxlang.runtime.bifs.BoxBIF;
import ortus.boxlang.runtime.bifs.BoxMember;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.scopes.ArgumentsScope;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Argument;
import ortus.boxlang.runtime.types.BoxLangType;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

@BoxBIF( description = "Decode a URL-encoded string" )
@BoxMember( type = BoxLangType.STRING_STRICT )
public class URLDecode extends BIF {

	/**
	 * Constructor
	 */
	public URLDecode() {
		super();
		declaredArguments = new Argument[] {
		    new Argument( true, "string", Key.string ),
		    new Argument( false, "string", Key.charset, "UTF-8" )
		};
	}

	/**
	 * Decodes a URL-encoded string.
	 *
	 * @param context   The context in which the BIF is being invoked.
	 * @param arguments Argument scope for the BIF.
	 *
	 * @argument.string The URL-encoded string to decode.
	 * 
	 * @argument.charset The charset to use when decoding the string. Defaults to UTF-8.
	 *
	 * @return The decoded string. A plus sign is decoded as a space.
	 */
	public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
		// TODO: Just stubbing this out to make TestBox work. We're going to look into transpiling this to use ESAPI's encodeForURL().
		String	str		= arguments.getAsString( Key.string );
		String	charset	= arguments.getAsString( Key.charset );
		try {
			return java.net.URLDecoder.decode( str, charset );
		} catch ( UnsupportedEncodingException e ) {
			throw new BoxRuntimeException( "Error URL decoding string", e );
		}
	}
}
