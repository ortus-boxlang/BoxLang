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
import java.util.Optional;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.jr.ob.api.ValueWriter;
import com.fasterxml.jackson.jr.ob.impl.JSONWriter;

/**
 * Serializes a Java Optional as the value it holds, or null when it is empty. Without this an Optional was written
 * as a bean, {"":42}, which is what a scheduled task's lastResult looked like in its stats.
 */
public class OptionalSerializer implements ValueWriter {

	@Override
	public void writeValue( JSONWriter context, JsonGenerator g, Object value ) throws IOException {
		Optional<?> optional = ( Optional<?> ) value;
		if ( optional.isPresent() ) {
			context.writeValue( optional.get() );
		} else {
			g.writeNull();
		}
	}

	@Override
	public Class<?> valueType() {
		return Optional.class;
	}

}
