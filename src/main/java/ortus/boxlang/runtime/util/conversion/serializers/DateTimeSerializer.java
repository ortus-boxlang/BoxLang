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
package ortus.boxlang.runtime.util.conversion.serializers;

import java.io.IOException;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.jr.ob.api.ValueWriter;
import com.fasterxml.jackson.jr.ob.impl.JSONWriter;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.dynamic.casters.DateTimeCaster;
import ortus.boxlang.runtime.types.DateTime;

/**
 * This class provides JSON Serialization of a BoxLang DateTime and any other known date class.
 * <p>
 * Dates are serialized using the runtime {@code serializationDateTimeMask} setting when it is set,
 * otherwise they fall back to the default ISO-8601 offset representation.
 */
public class DateTimeSerializer implements ValueWriter {

	/**
	 * The BoxLang runtime instance used to read the {@code serializationDateTimeMask} setting.
	 */
	private static final BoxRuntime runtime = BoxRuntime.getInstance();

	/**
	 * Serializes a date value as a JSON string, applying the configured date time mask when present.
	 */
	@Override
	public void writeValue( JSONWriter context, JsonGenerator g, Object value ) throws IOException {
		DateTime	dateTime	= DateTimeCaster.cast( value );
		String		mask		= runtime.getConfiguration().serializationDateTimeMask;
		if ( mask == null || mask.isEmpty() ) {
			g.writeString( dateTime.toISOString() );
		} else {
			g.writeString( dateTime.format( mask ) );
		}
	}

	/**
	 * The BoxLang DateTime type this serializer handles.
	 */
	@Override
	public Class<?> valueType() {
		return DateTime.class;
	}

}
