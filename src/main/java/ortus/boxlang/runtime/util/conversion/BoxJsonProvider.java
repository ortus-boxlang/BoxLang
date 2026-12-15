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
package ortus.boxlang.runtime.util.conversion;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.jr.ob.api.ReaderWriterProvider;
import com.fasterxml.jackson.jr.ob.api.ValueReader;
import com.fasterxml.jackson.jr.ob.api.ValueWriter;
import com.fasterxml.jackson.jr.ob.impl.JSONReader;
import com.fasterxml.jackson.jr.ob.impl.JSONWriter;

import ortus.boxlang.runtime.dynamic.casters.DateTimeCaster;
import ortus.boxlang.runtime.runnables.IClassRunnable;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.DateTime;
import ortus.boxlang.runtime.types.Function;
import ortus.boxlang.runtime.types.Query;
import ortus.boxlang.runtime.util.conversion.deserializers.ArrayDeserializer;
import ortus.boxlang.runtime.util.conversion.deserializers.DateTimeDeserializer;
import ortus.boxlang.runtime.util.conversion.deserializers.LocalDateDeserializer;
import ortus.boxlang.runtime.util.conversion.deserializers.LocalDateTimeDeserializer;
import ortus.boxlang.runtime.util.conversion.deserializers.StructDeserializer;
import ortus.boxlang.runtime.util.conversion.serializers.BoxArraySerializer;
import ortus.boxlang.runtime.util.conversion.serializers.BoxClassSerializer;
import ortus.boxlang.runtime.util.conversion.serializers.BoxFunctionSerializer;
import ortus.boxlang.runtime.util.conversion.serializers.BoxQuerySerializer;
import ortus.boxlang.runtime.util.conversion.serializers.BoxSetSerializer;
import ortus.boxlang.runtime.util.conversion.serializers.BoxStructSerializer;
import ortus.boxlang.runtime.util.conversion.serializers.DateTimeSerializer;
import ortus.boxlang.runtime.util.conversion.serializers.DurationSerializer;
import ortus.boxlang.runtime.util.conversion.serializers.DynamicObjectSerializer;
import ortus.boxlang.runtime.util.conversion.serializers.ExceptionSerializer;
import ortus.boxlang.runtime.util.conversion.serializers.JavaArraySerializer;
import ortus.boxlang.runtime.util.conversion.serializers.KeySerializer;
import ortus.boxlang.runtime.util.conversion.serializers.NumberSerializer;
import ortus.boxlang.runtime.util.conversion.serializers.OptionalSerializer;

/**
 * This class provides a JSON provider for BoxLang using our lib: Jackson JR
 */
public class BoxJsonProvider extends ReaderWriterProvider {

	/**
	 * Custom BoxLang Serializers by type. Note the selected serializer is cached inside Jackson
	 * based on the Class of the object. This also means each of the serializers are essentially
	 * singletons as Jackson will reuse the same instance for all objects of the same class.
	 * 
	 * Never put any instance-related checks here, as they will
	 * only be run against the first instance of that class encountered by Jackson.
	 * Any instance-related branching would need to happen inside the serializer itself.
	 */
	@Override
	public ValueWriter findValueWriter( JSONWriter writeContext, Class<?> type ) {

		if ( Duration.class.isAssignableFrom( type ) ) {
			return new DurationSerializer();
		}

		if ( java.util.Optional.class.isAssignableFrom( type ) ) {
			return new OptionalSerializer();
		}

		if ( DateTimeCaster.isKnownDateClass( type ) ) {
			return new DateTimeSerializer();
		}

		if ( IClassRunnable.class.isAssignableFrom( type ) ) {
			return new BoxClassSerializer();
		}

		if ( Query.class.isAssignableFrom( type ) ) {
			return new BoxQuerySerializer();
		}

		if ( List.class.isAssignableFrom( type ) ) {
			return new BoxArraySerializer();
		}

		// Place Set BEFORE Map so a BoxSet (which is a Set) doesn't get routed
		// through the Map/Struct serializer.
		if ( Set.class.isAssignableFrom( type ) ) {
			return new BoxSetSerializer();
		}

		if ( Function.class.isAssignableFrom( type ) ) {
			return new BoxFunctionSerializer();
		}

		if ( Map.class.isAssignableFrom( type ) ) {
			return new BoxStructSerializer();
		}

		if ( Throwable.class.isAssignableFrom( type ) ) {
			return new ExceptionSerializer();
		}

		if ( type.isArray() ) {
			return new JavaArraySerializer();
		}

		if ( Key.class.isAssignableFrom( type ) ) {
			return new KeySerializer();
		}

		// Use our strict string caster for all numbers to strip trailing zeros and avoid scientific notation
		if ( Number.class.isAssignableFrom( type ) ) {
			return new NumberSerializer();
		}

		// Fall back for all other objects that aren't "simple"
		if ( !String.class.isAssignableFrom( type ) && !Boolean.class.isAssignableFrom( type ) && !UUID.class.isAssignableFrom( type ) ) {
			return new DynamicObjectSerializer();
		}

		// Let Jackson decide
		return null;
	}

	/**
	 * Custom BoxLang Deserializers by type
	 */
	@Override
	public ValueReader findValueReader( JSONReader readContext, Class<?> type ) {

		// DateTime Objects
		if ( type.equals( DateTime.class ) ) {
			return new DateTimeDeserializer();
		}

		// Java Date Objects
		if ( type.equals( LocalDate.class ) ) {
			return new LocalDateDeserializer();
		}

		// Java DateTime Objects
		if ( type.equals( java.time.LocalDateTime.class ) ) {
			return new LocalDateTimeDeserializer();
		}

		// All Map types funneled through Struct
		if ( type.isAssignableFrom( Map.class ) ) {
			return new StructDeserializer();
		}

		// All Lists funneled through Array
		if ( type.isAssignableFrom( List.class ) ) {
			return new ArrayDeserializer();
		}

		return null;
	}

}
