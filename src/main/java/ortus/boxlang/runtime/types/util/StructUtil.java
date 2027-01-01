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
package ortus.boxlang.runtime.types.util;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import ortus.boxlang.runtime.context.RequestBoxContext;
import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.async.executors.BoxExecutor;
import ortus.boxlang.runtime.bifs.global.decision.IsArray;
import ortus.boxlang.runtime.bifs.global.decision.IsObject;
import ortus.boxlang.runtime.bifs.global.decision.IsSimpleValue;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ThreadBoxContext;
import ortus.boxlang.runtime.dynamic.Attempt;
import ortus.boxlang.runtime.dynamic.casters.ArrayCaster;
import ortus.boxlang.runtime.dynamic.casters.BooleanCaster;
import ortus.boxlang.runtime.dynamic.casters.CastAttempt;
import ortus.boxlang.runtime.dynamic.casters.NumberCaster;
import ortus.boxlang.runtime.dynamic.casters.StringCaster;
import ortus.boxlang.runtime.dynamic.casters.StructCaster;
import ortus.boxlang.runtime.dynamic.casters.StructCasterLoose;
import ortus.boxlang.runtime.interop.DynamicInteropService;
import ortus.boxlang.runtime.interop.DynamicObject;
import ortus.boxlang.runtime.operators.Compare;
import ortus.boxlang.runtime.operators.StringCompare;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.AsyncService;
import ortus.boxlang.runtime.types.Array;
import ortus.boxlang.runtime.types.Function;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.NullValue;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.util.EncryptionUtil;
import ortus.boxlang.runtime.util.LocalizationUtil;

/**
 * StructUtil is a comprehensive utility class providing static methods for advanced struct operations in BoxLang.
 * This class offers functional programming capabilities, data manipulation, sorting, searching, and conversion utilities
 * for IStruct implementations.
 *
 * <h2>Core Features:</h2>
 * <ul>
 * <li><strong>Functional Operations:</strong> each, some, every, filter, map, reduce with parallel processing support</li>
 * <li><strong>Data Manipulation:</strong> deep merge, flatten/unflatten operations</li>
 * <li><strong>Sorting:</strong> Multi-type sorting (text, numeric, case-insensitive) with custom callback support</li>
 * <li><strong>Search Operations:</strong> Find keys and values with nested path support</li>
 * <li><strong>Conversion Utilities:</strong> Query string conversion, flat map operations</li>
 * </ul>
 *
 * <h2>Parallel Processing:</h2>
 * Many methods support parallel execution with configurable thread pools for improved performance
 * on large datasets. When parallel is enabled, operations can optionally maintain order for
 * LinkedHashMap-based structs.
 *
 * <h2>Thread Safety:</h2>
 * This utility class is stateless and thread-safe. However, the struct instances passed to methods
 * should be properly synchronized if accessed concurrently.
 *
 * <h2>Usage Examples:</h2>
 *
 * <pre>
 * // Functional operations
 * StructUtil.each( myStruct, callback, context, false, 0, true );
 * IStruct filtered = StructUtil.filter( myStruct, predicate, context, true, 4 );
 *
 * // Data manipulation
 * IStruct merged = StructUtil.deepMerge( struct1, struct2, true );
 * IStruct flattened = StructUtil.toFlatMap( nestedStruct );
 *
 * // Search operations
 * Stream&lt;IStruct&gt; keyResults = StructUtil.findKey( myStruct, "targetKey" );
 * Stream&lt;IStruct&gt; valueResults = StructUtil.findValue( myStruct, "targetValue" );
 *
 * // Conversion
 * String queryString = StructUtil.toQueryString( myStruct );
 * IStruct fromQuery = StructUtil.fromQueryString( "foo=bar&amp;baz=qux" );
 * </pre>
 *
 * @author BoxLang Development Team
 *
 * @since 1.3.0
 */
public class StructUtil {

	public static final Key scopeAll = Key.of( "all" );

	/**
	 * Create a linked map from a list of key-value pairs with a specific value type.
	 * The values must be in pairs: key, value, key, value, etc.
	 * This allows for proper generic typing without unchecked casts.
	 *
	 * @param <V>    The value type
	 * @param values The key-value pairs
	 *
	 * @return A LinkedHashMap with the specified key-value pairs
	 */
	@SuppressWarnings( "unchecked" )
	public static <V> Map<Key, V> linkedMapOf( Object... values ) {
		if ( values.length % 2 != 0 ) {
			throw new BoxRuntimeException( "Invalid number of arguments.  Must be an even number." );
		}
		Map<Key, V> map = new LinkedHashMap<>();
		for ( int i = 0; i < values.length; i += 2 ) {
			map.put( Key.of( values[ i ].toString() ), ( V ) values[ i + 1 ] );
		}
		return map;
	}

	/**
	 * Method to invoke a function for every item in a struct
	 *
	 * @param struct          The struct to iterate
	 * @param callback        The callback Function object
	 * @param callbackContext The context in which to execute the callback
	 * @param parallel        Whether to process the filter in parallel
	 * @param maxThreads      Optional max threads for parallel execution
	 * @param ordered         Boolean as to whether to maintain order in parallel execution
	 *
	 * @Deprecated since 1.5.0, use {@link #each(IStruct, Function, IBoxContext, Boolean, Integer, Boolean, Boolean)} instead
	 */
	public static void each(
	    IStruct struct,
	    Function callback,
	    IBoxContext callbackContext,
	    Boolean parallel,
	    Integer maxThreads,
	    Boolean ordered ) {
		each(
		    struct,
		    callback,
		    callbackContext,
		    parallel,
		    maxThreads,
		    ordered,
		    false
		);
	}

	/**
	 * Method to invoke a function for every item in a struct
	 *
	 * @param struct          The struct to iterate
	 * @param callback        The callback Function object
	 * @param callbackContext The context in which to execute the callback
	 * @param parallel        Whether to process the filter in parallel
	 * @param maxThreads      Optional max threads for parallel execution
	 * @param ordered         Boolean as to whether to maintain order in parallel execution
	 */
	public static void each(
	    IStruct struct,
	    Function callback,
	    IBoxContext callbackContext,
	    Boolean parallel,
	    Integer maxThreads,
	    Boolean ordered,
	    boolean virtual ) {

		// Parameter validation
		Objects.requireNonNull( struct, "Struct cannot be null" );
		Objects.requireNonNull( callback, "Callback cannot be null" );
		Objects.requireNonNull( callbackContext, "Callback context cannot be null" );
		if ( maxThreads == null ) {
			maxThreads = 0; // Default to 0 if not provided
		}

		// Build the consumer based on whether the callback requires strict arguments
		// or not. This is Java vs BoxLang predicate compatibility.
		Consumer<Map.Entry<Key, Object>> consumer;
		if ( callback.requiresStrictArguments() ) {
			consumer = item -> ThreadBoxContext.runInContext( callbackContext, parallel, ctx -> ctx.invokeFunction(
			    callback,
			    new Object[] { item.getKey().getName(), item.getValue() }
			) );
		} else {
			consumer = item -> ThreadBoxContext.runInContext( callbackContext, parallel, ctx -> ctx.invokeFunction(
			    callback,
			    new Object[] { item.getKey().getName(), item.getValue(), struct }
			) );
		}

		Stream<Map.Entry<Key, Object>> entryStream = struct
		    .entrySet()
		    .stream();
		if ( !parallel ) {
			entryStream.forEach( consumer );
			return;
		}

		// If maxThreads is null or 0, then use just the ForkJoinPool default parallelism level
		if ( !virtual && maxThreads <= 0 ) {
			if ( ordered || struct.getType().equals( IStruct.TYPES.LINKED ) ) {
				entryStream.parallel().forEachOrdered( consumer );
			} else {
				entryStream.parallel().forEach( consumer );
			}
			return;
		}

		BoxExecutor executor = AsyncService.chooseParallelExecutor( "StructEach_", maxThreads, virtual );

		// Otherwise, create a new ForkJoinPool with the specified number of threads
		executor.submitAndGet( () -> {
			if ( ordered || struct.getType().equals( IStruct.TYPES.LINKED ) ) {
				entryStream.parallel().forEachOrdered( consumer );
			} else {
				entryStream.parallel().forEach( consumer );
			}
		} );
	}

	/**
	 * Method to test if any item in the struct meets the criteria in the callback
	 *
	 * @param struct          The struct to test
	 * @param callback        The callback test to apply
	 * @param callbackContext The context in which to execute the callback
	 * @param parallel        Whether to process the filter in parallel
	 * @param maxThreads      Optional max threads for parallel execution
	 *
	 * @Deprecated since 1.5.0, use {@link #some(IStruct, Function, IBoxContext, Boolean, Integer, Boolean)} instead
	 *
	 * @return The boolean value as to whether the test is met
	 */
	public static Boolean some(
	    IStruct struct,
	    Function callback,
	    IBoxContext callbackContext,
	    Boolean parallel,
	    Integer maxThreads ) {

		return some( struct, callback, callbackContext, parallel, maxThreads, false );
	}

	/**
	 * Method to test if any item in the struct meets the criteria in the callback
	 *
	 * @param struct          The struct to test
	 * @param callback        The callback test to apply
	 * @param callbackContext The context in which to execute the callback
	 * @param parallel        Whether to process the filter in parallel
	 * @param maxThreads      Optional max threads for parallel execution
	 * @param virtual         Whether to use virtual threads for parallel execution
	 *
	 * @return The boolean value as to whether the test is met
	 */
	public static Boolean some(
	    IStruct struct,
	    Function callback,
	    IBoxContext callbackContext,
	    Boolean parallel,
	    Integer maxThreads,
	    boolean virtual ) {

		// Parameter validation
		Objects.requireNonNull( struct, "Struct cannot be null" );
		Objects.requireNonNull( callback, "Callback cannot be null" );
		Objects.requireNonNull( callbackContext, "Callback context cannot be null" );
		if ( maxThreads == null ) {
			maxThreads = 0; // Default to 0 if not provided
		}

		Predicate<Map.Entry<Key, Object>> test;
		if ( callback.requiresStrictArguments() ) {
			test = item -> BooleanCaster.cast( ThreadBoxContext.runInContext( callbackContext, parallel, ctx -> ctx.invokeFunction(
			    callback,
			    new Object[] { item.getKey().getName(), item.getValue() }
			) ) );
		} else {
			test = item -> BooleanCaster.cast( ThreadBoxContext.runInContext( callbackContext, parallel, ctx -> ctx.invokeFunction(
			    callback,
			    new Object[] { item.getKey().getName(), item.getValue(), struct }
			) ) );
		}

		// Create a stream of what we want, usage is determined internally by the terminators
		Stream<Map.Entry<Key, Object>> entryStream = struct.entrySet().stream();

		if ( parallel ) {
			// If maxThreads is null or 0, then use just the ForkJoinPool default parallelism level
			if ( !virtual && maxThreads <= 0 ) {
				return entryStream
				    .parallel()
				    .anyMatch( test );
			}

			BoxExecutor executor = AsyncService.chooseParallelExecutor( "StructSome_", maxThreads, virtual );

			return BooleanCaster.cast( executor.submitAndGet( () -> {
				return entryStream
				    .parallel()
				    .anyMatch( test );
			} ) );
		}

		// Non-parallel execution
		return entryStream.anyMatch( test );
	}

	/**
	 * Method to test if any item in the struct meets the criteria in the callback
	 *
	 * @param struct          The struct object to filter
	 * @param callback        The callback Function object
	 * @param callbackContext The context in which to execute the callback
	 * @param parallel        Whether to process the filter in parallel
	 * @param maxThreads      Optional max threads for parallel execution
	 *
	 * @Deprecated since 1.5.0, use {@link #every(IStruct, Function, IBoxContext, Boolean, Integer, Boolean)} instead
	 *
	 * @return The boolean value as to whether the test is met
	 */
	public static Boolean every(
	    IStruct struct,
	    Function callback,
	    IBoxContext callbackContext,
	    Boolean parallel,
	    Integer maxThreads ) {
		return every( struct, callback, callbackContext, parallel, maxThreads, false );
	}

	/**
	 * Method to test if any item in the struct meets the criteria in the callback
	 *
	 * @param struct          The struct object to filter
	 * @param callback        The callback Function object
	 * @param callbackContext The context in which to execute the callback
	 * @param parallel        Whether to process the filter in parallel
	 * @param maxThreads      Optional max threads for parallel execution
	 * @param virtual         Whether to use virtual threads for parallel execution
	 *
	 * @return The boolean value as to whether the test is met
	 */
	public static Boolean every(
	    IStruct struct,
	    Function callback,
	    IBoxContext callbackContext,
	    Boolean parallel,
	    Integer maxThreads,
	    boolean virtual ) {

		// Parameter validation
		Objects.requireNonNull( struct, "Struct cannot be null" );
		Objects.requireNonNull( callback, "Callback cannot be null" );
		Objects.requireNonNull( callbackContext, "Callback context cannot be null" );
		if ( maxThreads == null ) {
			maxThreads = 0; // Default to 0 if not provided
		}

		Predicate<Map.Entry<Key, Object>> test;
		if ( callback.requiresStrictArguments() ) {
			test = item -> BooleanCaster.cast( ThreadBoxContext.runInContext( callbackContext, parallel, ctx -> ctx.invokeFunction(
			    callback,
			    new Object[] { item.getKey().getName(), item.getValue() }
			) ) );
		} else {
			test = item -> BooleanCaster.cast( ThreadBoxContext.runInContext( callbackContext, parallel, ctx -> ctx.invokeFunction(
			    callback,
			    new Object[] { item.getKey().getName(), item.getValue(), struct }
			) ) );
		}

		// Create a stream of what we want, usage is determined internally by the terminators
		Stream<Map.Entry<Key, Object>> entryStream = struct.entrySet().stream();
		if ( parallel ) {
			// If maxThreads is null or 0, then use just the ForkJoinPool default parallelism level
			if ( !virtual && maxThreads <= 0 ) {
				return entryStream
				    .parallel()
				    .allMatch( test );
			}
			// Otherwise, create a new ForkJoinPool with the specified number of threads
			BoxExecutor executor = AsyncService.chooseParallelExecutor( "StructEvery_", maxThreads, virtual );
			return BooleanCaster.cast( executor.submitAndGet( () -> {
				return entryStream
				    .parallel()
				    .allMatch( test );
			} ) );
		}

		// Non-parallel execution
		return entryStream.allMatch( test );
	}

	/**
	 * Method to filter a struct with a function callback and context
	 *
	 * @param struct          The struct object to filter
	 * @param callback        The callback Function object
	 * @param callbackContext The context in which to execute the callback
	 * @param parallel        Whether to process the filter in parallel
	 * @param maxThreads      Optional max threads for parallel execution
	 *
	 * @Deprecated since 1.5.0, use {@link #filter(IStruct, Function, IBoxContext, Boolean, Integer, Boolean)} instead
	 *
	 * @return A filtered array
	 */
	public static IStruct filter(
	    IStruct struct,
	    Function callback,
	    IBoxContext callbackContext,
	    Boolean parallel,
	    Integer maxThreads ) {
		return filter( struct, callback, callbackContext, parallel, maxThreads, false );
	}

	/**
	 * Method to filter a struct with a function callback and context
	 *
	 * @param struct          The struct object to filter
	 * @param callback        The callback Function object
	 * @param callbackContext The context in which to execute the callback
	 * @param parallel        Whether to process the filter in parallel
	 * @param maxThreads      Optional max threads for parallel execution
	 * @param virtual         Whether to use virtual threads for parallel execution
	 *
	 * @return A filtered array
	 */
	public static IStruct filter(
	    IStruct struct,
	    Function callback,
	    IBoxContext callbackContext,
	    Boolean parallel,
	    Integer maxThreads,
	    boolean virtual ) {

		// Parameter validation
		Objects.requireNonNull( struct, "Struct cannot be null" );
		Objects.requireNonNull( callback, "Callback cannot be null" );
		Objects.requireNonNull( callbackContext, "Callback context cannot be null" );
		if ( maxThreads == null ) {
			maxThreads = 0; // Default to 0 if not provided
		}

		// Build the test predicate based on whether the callback requires strict arguments
		// or not. This is Java vs BoxLang predicate compatibility.
		Predicate<Map.Entry<Key, Object>> test;
		if ( callback.requiresStrictArguments() ) {
			test = item -> BooleanCaster.cast( ThreadBoxContext.runInContext( callbackContext, parallel, ctx -> ctx.invokeFunction(
			    callback,
			    new Object[] { item.getKey().getName(), item.getValue() }
			) ) );
		} else {
			test = item -> BooleanCaster.cast( ThreadBoxContext.runInContext( callbackContext, parallel, ctx -> ctx.invokeFunction(
			    callback,
			    new Object[] { item.getKey().getName(), item.getValue(), struct }
			) ) );
		}

		Stream<Map.Entry<Key, Object>> entryStream = struct
		    .entrySet()
		    .stream()
		    .filter( test );

		if ( parallel ) {
			// If maxThreads is null or 0, then use just the ForkJoinPool default parallelism level
			if ( !virtual && maxThreads <= 0 ) {
				return entryStream.parallel().collect( BLCollector.toStruct( struct.getType() ) );
			}

			BoxExecutor executor = AsyncService.chooseParallelExecutor( "StructFilter_", maxThreads, virtual );

			// Otherwise, create a new ForkJoinPool with the specified number of threads
			return StructCaster.cast( executor.submitAndGet( () -> {
				return entryStream
				    .parallel()
				    .collect( BLCollector.toStruct( struct.getType() ) );
			} ) );
		}

		// Non-parallel execution
		return entryStream.collect( BLCollector.toStruct( struct.getType() ) );
	}

	/**
	 * Method to map a struct to a new struct
	 *
	 * @param struct          The struct object to filter
	 * @param callback        The callback Function object
	 * @param callbackContext The context in which to execute the callback
	 * @param parallel        Whether to process the filter in parallel
	 * @param maxThreads      Optional max threads for parallel execution
	 *
	 * @Deprecated since 1.5.0, use {@link #map(IStruct, Function, IBoxContext, Boolean, Integer, Boolean)} instead
	 *
	 * @return A filtered array
	 */
	public static Struct map(
	    IStruct struct,
	    Function callback,
	    IBoxContext callbackContext,
	    Boolean parallel,
	    Integer maxThreads ) {

		return map( struct, callback, callbackContext, parallel, maxThreads, false );
	}

	/**
	 * Method to map a struct to a new struct
	 *
	 * @param struct          The struct object to filter
	 * @param callback        The callback Function object
	 * @param callbackContext The context in which to execute the callback
	 * @param parallel        Whether to process the filter in parallel
	 * @param maxThreads      Optional max threads for parallel execution
	 * @param virtual         Whether to use virtual threads for parallel execution
	 *
	 * @return A filtered array
	 */
	public static Struct map(
	    IStruct struct,
	    Function callback,
	    IBoxContext callbackContext,
	    Boolean parallel,
	    Integer maxThreads,
	    boolean virtual ) {

		// Parameter validation
		Objects.requireNonNull( struct, "Struct cannot be null" );
		Objects.requireNonNull( callback, "Callback cannot be null" );
		Objects.requireNonNull( callbackContext, "Callback context cannot be null" );
		if ( maxThreads == null ) {
			maxThreads = 0; // Default to 0 if not provided
		}

		// Build out the result
		Struct								result	= new Struct( struct.getType() );
		Boolean								ordered	= struct.getType().equals( IStruct.TYPES.LINKED )
		    || struct.getType().equals( IStruct.TYPES.SORTED );

		// Build the test predicate based on whether the callback requires strict arguments
		// or not. This is Java vs BoxLang predicate compatibility.
		Consumer<Map.Entry<Key, Object>>	consumer;
		if ( callback.requiresStrictArguments() ) {
			consumer = item -> result.put(
			    item.getKey(),
			    ThreadBoxContext.runInContext( callbackContext, parallel, ctx -> ctx.invokeFunction(
			        callback,
			        new Object[] { item.getKey().getName(), item.getValue() }
			    ) )
			);
		} else {
			consumer = item -> result.put(
			    item.getKey(),
			    ThreadBoxContext.runInContext( callbackContext, parallel, ctx -> ctx.invokeFunction(
			        callback,
			        new Object[] { item.getKey().getName(), item.getValue(), struct }
			    ) )
			);
		}

		Stream<Map.Entry<Key, Object>> entryStream = struct
		    .entrySet()
		    .stream();

		if ( !parallel ) {
			entryStream.forEach( consumer );
			return result;
		}

		// If maxThreads is null or 0, then use just the ForkJoinPool default parallelism level
		if ( !virtual && maxThreads <= 0 ) {
			if ( ordered || struct.getType().equals( IStruct.TYPES.LINKED ) ) {
				entryStream.parallel().forEachOrdered( consumer );
			} else {
				entryStream.parallel().forEach( consumer );
			}
			return result;
		}

		BoxExecutor executor = AsyncService.chooseParallelExecutor( "StructMap_", maxThreads, virtual );

		// Otherwise, create a new ForkJoinPool with the specified number of threads
		executor.submitAndGet( () -> {
			if ( ordered || struct.getType().equals( IStruct.TYPES.LINKED ) ) {
				entryStream.parallel().forEachOrdered( consumer );
			} else {
				entryStream.parallel().forEach( consumer );
			}
		} );

		return result;

	}

	/**
	 * Method to reduce a struct to an accumulated object
	 *
	 * @param struct          The struct object to reduce
	 * @param callback        The callback Function object
	 * @param callbackContext The context in which to execute the callback
	 * @param initialValue    The initial value of the accumulation
	 *
	 * @return the new object reduction
	 */
	public static Object reduce(
	    IStruct struct,
	    Function callback,
	    IBoxContext callbackContext,
	    Object initialValue ) {
		// Parameter validation
		Objects.requireNonNull( struct, "Struct cannot be null" );
		Objects.requireNonNull( callback, "Callback cannot be null" );
		Objects.requireNonNull( callbackContext, "Callback context cannot be null" );

		BiFunction<Object, Map.Entry<Key, Object>, Object> reduction;
		if ( callback.requiresStrictArguments() ) {
			reduction = ( acc, item ) -> callbackContext.invokeFunction( callback,
			    new Object[] { acc, item.getKey().getName(), item.getValue() } );
		} else {
			reduction = ( acc, item ) -> callbackContext.invokeFunction( callback,
			    new Object[] { acc, item.getKey().getName(), item.getValue(), struct } );
		}

		return struct.entrySet().stream()
		    .reduce(
		        initialValue,
		        reduction,
		        ( acc, intermediate ) -> acc
		    );

	}

	/**
	 * Performs a stort of a struct and returns the top-level keys in the sorted order
	 *
	 * @param struct    the struct to sort
	 * @param sortType  the textual sort directive ( numeric, text, textNoCase )
	 * @param sortOrder the sort order (asc, desc)
	 * @param path      An optional nested string path to perform the sort on
	 *
	 * @return an array containing the sorted keys
	 *
	 * @deprecated Use {@link #sort(IBoxContext, IStruct, String, String, String)} so the caller's context is used
	 */
	@Deprecated
	public static Array sort(
	    IStruct struct,
	    String sortType,
	    String sortOrder,
	    String path ) {
		return sort( RequestBoxContext.getCurrent( BoxRuntime.getInstance().getRuntimeContext() ), struct, sortType, sortOrder, path );
	}

	/**
	 * Performs a sort of a struct and returns the top-level keys in the sorted order
	 *
	 * @param context   The context of the caller, used to resolve settings such as the timezone for dates
	 * @param struct    the struct to sort
	 * @param sortType  the textual sort directive ( numeric, text, textNoCase )
	 * @param sortOrder the sort order (asc, desc)
	 * @param path      An optional nested string path to perform the sort on
	 *
	 * @return an array containing the sorted keys
	 */
	public static Array sort(
	    IBoxContext context,
	    IStruct struct,
	    String sortType,
	    String sortOrder,
	    String path ) {
		if ( path == null ) {
			Key typeKey = Key.of( sortType + sortOrder );
			if ( !getCommonKeyComparators().containsKey( typeKey ) ) {
				throw new BoxRuntimeException(
				    String.format(
				        "The sort directive [%s,%s] is not a valid struct sorting directive",
				        sortType,
				        sortOrder
				    )
				);
			}

			return new Array(
			    struct.entrySet()
			        .stream()
			        .sorted( getCommonEntryComparators( Locale.US ).get( typeKey ) )
			        .map( k -> k.getKey().getName() )
			        .toArray()
			);
		} else {
			Boolean	isDescending	= Key.of( sortOrder ).equals( Key.of( "desc" ) );
			boolean	caseSensitive	= !sortType.toLowerCase().contains( "nocase" );
			return new Array(
			    struct.entrySet()
			        .stream()
			        // Convert the values now so that we don't have repeated getAtPath calls during sorting
			        .map( entry -> new AbstractMap.SimpleEntry<>( entry.getKey(), StructUtil.getAtPath( StructCaster.cast( entry.getValue() ), path ) ) )
			        .sorted(
			            ( a, b ) -> {
				            Object leftValue = isDescending ? b.getValue() : a.getValue();
				            Object rightValue = isDescending ? a.getValue() : b.getValue();
				            Integer result = Compare.attempt( context, leftValue, rightValue, caseSensitive );
				            // If comparison fails (returns null), treat values as equal to maintain comparator contract consistency
				            return result != null ? result : 0;
			            }
			        ).map( e -> e.getKey().getName() ).toArray()
			);
		}

	}

	/**
	 * Performs a stort of a struct with a callback funciton and returns the ordered struct keys
	 *
	 * @param struct          the struct to sort
	 * @param callback        the callback sort function which is passed the arguments (k1,k2) for comparison
	 * @param callbackContext the IBoxContext to execute the callback within
	 *
	 * @return an array containing the sorted keys
	 */
	public static Array sort(
	    IStruct struct,
	    Function callback,
	    IBoxContext callbackContext ) {

		return new Array(
		    struct.keySet()
		        .stream()
		        .map( k -> k.getName() )
		        .sorted(
		            ( a, b ) -> Compare.convertCompareResultToInteger( callbackContext.invokeFunction(
		                callback,
		                new Object[] { a, b }
		            ) )
		        )
		        .toArray()
		);
	}

	/**
	 * Retreives the final value of a nested string path within a struct
	 *
	 * @param struct the struct to search within
	 * @param path   the string path representation ( e.g. foo.bar.baz )
	 *
	 * @return The found object or null
	 */
	public static Object getAtPath(
	    IStruct struct,
	    String path ) {
		String[]	parts	= path.split( "\\." );
		Object		ref		= null;
		Key			refName	= Key.of( parts[ 0 ] );
		if ( struct.containsKey( refName ) ) {
			ref = struct.get( refName );
			for ( int i = 1; i < parts.length - 1; i++ ) {
				ref = StructCaster.cast( ref ).get( Key.of( parts[ i ] ) );
				if ( ref == null )
					break;
			}
			return ref;
		} else {
			return null;
		}
	}

	/**
	 * Finds all instances of a key in a struct and returns a stream of structs
	 *
	 * @param struct the struct to get the keys from
	 * @param key    the key to search for
	 *
	 * @return a stream of structs containing the owner, path, and value of the found key
	 */
	public static Stream<IStruct> findKey( IStruct struct, String key ) {
		String				searchKey	= key.toLowerCase();
		ArrayList<IStruct>	results		= new ArrayList<IStruct>();

		// Check if the key contains dots - indicating a path search
		if ( searchKey.contains( "." ) ) {
			// Use the toFlatMap approach for dot notation searches
			IStruct flatMap = toFlatMap( struct );
			results.addAll(
			    flatMap.entrySet()
			        .stream()
			        .filter( entry -> entry.getKey().getName().toLowerCase().equals( searchKey ) )
			        .map( entry -> {
				        Struct returnStruct	= new Struct( Struct.TYPES.LINKED );
				        String keyName		= entry.getKey().getName();
				        String[] pathParts	= keyName.split( "\\." );

				        // Find the immediate parent struct that contains the target key
				        IStruct ownerStruct	= struct;
				        if ( pathParts.length > 1 ) {
					        // Navigate to the parent struct
					        for ( int i = 0; i < pathParts.length - 1; i++ ) {
						        ownerStruct = ownerStruct.getAsStruct( Key.of( pathParts[ i ] ) );
					        }
				        }

				        returnStruct.put(
				            Key.owner,
				            ownerStruct
				        );
				        returnStruct.put(
				            Key.path,
				            "." + keyName
				        );
				        returnStruct.put(
				            Key.value,
				            entry.getValue()
				        );
				        return returnStruct;
			        } )
			        .collect( Collectors.toList() )
			);
		} else {
			// Use recursive search for simple key searches (supports intermediate structs)
			findKeyRecursive( struct, struct, searchKey, "", results );
		}

		return results.stream();
	}

	/**
	 * Helper method to recursively find keys in nested structures
	 *
	 * @param rootStruct    the original root struct for reference
	 * @param currentStruct the current struct being searched
	 * @param searchKey     the key to search for (lowercase)
	 * @param currentPath   the current path from root (for building result paths)
	 * @param results       the list to collect matching results
	 */
	private static void findKeyRecursive( IStruct rootStruct, IStruct currentStruct, String searchKey, String currentPath, ArrayList<IStruct> results ) {
		for ( Map.Entry<Key, Object> entry : currentStruct.entrySet() ) {
			String	keyName		= entry.getKey().getName();
			String	fullPath	= currentPath.isEmpty() ? keyName : currentPath + "." + keyName;
			Object	value		= entry.getValue();

			// Check if this key matches what we're looking for
			if ( keyName.toLowerCase().equals( searchKey ) ) {
				// Find the immediate parent struct that contains this key
				IStruct ownerStruct = currentStruct;

				results.add( Struct.of(
				    Key.owner, ownerStruct,
				    Key.path, "." + fullPath.toLowerCase(),
				    Key.value, value
				) );
			}

			// If the value is a struct, recursively search it
			if ( value instanceof IStruct nestedStruct ) {
				findKeyRecursive( rootStruct, nestedStruct, searchKey, fullPath, results );
			} else if ( value instanceof List<?> list ) {
				// Structs nested inside an array are part of the same object graph, so descend into them too.
				// Paths carry a 1-based array index, matching findValue().
				int index = 1;
				for ( Object item : list ) {
					if ( item instanceof Map ) {
						findKeyRecursive( rootStruct, StructCaster.cast( item ), searchKey, fullPath + "[" + index + "]", results );
					}
					index++;
				}
			}
		}
	}

	/**
	 * Finds all instances of a value in a struct and returns a stream of structs
	 * containing the owner struct, the path to the value, and the key of the value.
	 *
	 * @param struct the struct to search within
	 * @param value  the value to search for
	 *
	 * @return a stream of structs containing the owner, path, and key of the found value
	 *
	 * @deprecated Use {@link #findValue(IBoxContext, IStruct, Object)} so the caller's context is used
	 */
	@Deprecated
	public static Stream<IStruct> findValue( IStruct struct, Object value ) {
		return findValue( RequestBoxContext.getCurrent( BoxRuntime.getInstance().getRuntimeContext() ), struct, value );
	}

	/**
	 * Finds all instances of a value in a struct and returns a stream of structs
	 * containing the owner struct, the path to the value, and the key of the value.
	 *
	 * @param context The context of the caller, used to resolve settings such as the timezone for dates
	 * @param struct  the struct to search within
	 * @param value   the value to search for
	 *
	 * @return a stream of structs containing the owner, path, and key of the found value
	 */
	public static Stream<IStruct> findValue( IBoxContext context, IStruct struct, Object value ) {
		IStruct			flatMap			= toFlatMap( struct );

		// First get regular struct matches (non-List values)
		Stream<IStruct>	regularMatches	= flatMap.entrySet()
		    .stream()
		    .filter( entry -> ! ( entry.getValue() instanceof List ) && Compare.invoke( context, value, entry.getValue() ) == 0 )
		    .map( entry -> extractValueResult( entry, flatMap, struct ) );

		// Then get matches from within arrays/lists
		Stream<IStruct>	arrayMatches	= extractValuesFromArrays( flatMap, struct, value );

		// Combine both streams
		return Stream.concat( regularMatches, arrayMatches );
	}

	/***
	 * Helper method to find values within arrays/lists in a flattened struct
	 *
	 * @param flatMap        the flattened map to search within
	 * @param originalStruct the original struct for context
	 * @param value          the value to search for
	 *
	 * @return a stream of structs containing matches found within arrays
	 */
	private static Stream<IStruct> extractValuesFromArrays( IStruct flatMap, IStruct originalStruct, Object value ) {
		return flatMap.entrySet()
		    .stream()
		    .filter( entry -> entry.getValue() instanceof List )
		    .flatMap( entry -> {
			    List<?> list	= ( List<?> ) entry.getValue();
			    Array array		= ArrayCaster.cast( list );
			    String basePath	= entry.getKey().getName();

			    return array.stream()
			        .filter( item -> item instanceof Map )
			        .map( item -> StructCaster.cast( item ) )
			        .flatMap( structItem -> {
				        // Find values recursively in this struct
				        return findValue( structItem, value )
				            .map( result -> {
					            // Modify the path to include array index
					            String originalPath = result.getAsString( Key.path );
					            int arrayIndex = array.indexOf( structItem ) + 1; // 1-based index
					            String newPath = "." + basePath + "[" + arrayIndex + "]" + originalPath;

					            // Create new result with corrected path
					            Struct newResult = new Struct( Struct.TYPES.LINKED );
					            newResult.put( Key.owner, result.get( Key.owner ) );
					            newResult.put( Key.path, newPath );
					            newResult.put( Key.key, result.get( Key.key ) );

					            return newResult;
				            } );
			        } );
		    } );
	}

	/**
	 * Helper method to create a findValue result struct from a map entry
	 *
	 * @param entry          the map entry containing the found value
	 * @param flatMap        the complete flattened map for context
	 * @param originalStruct the original struct
	 *
	 * @return a struct containing owner, path, and key information
	 */
	private static IStruct extractValueResult( Map.Entry<Key, Object> entry, IStruct flatMap, IStruct originalStruct ) {
		Struct		returnStruct	= new Struct( Struct.TYPES.LINKED );
		String		keyName			= entry.getKey().getName();
		String[]	keyParts		= entry.getKey().getName().split( "\\." );
		String		parentName		= keyName;
		if ( keyParts.length > 1 ) {
			parentName = keyName.substring( 0, keyName.lastIndexOf( "." ) );
		}
		final String finalParent = parentName;
		returnStruct.put(
		    Key.owner,
		    keyParts.length > 1
		        ? unFlattenKeys(
		            flatMap.entrySet().stream()
		                .filter( mapEntry -> mapEntry.getKey().getName().contains( finalParent )
		                ).map(
		                    mapEntry -> new AbstractMap.SimpleEntry<Key, Object>(
		                        Key.of( mapEntry.getKey().getName().replace( finalParent + ".", "" ) ), mapEntry.getValue() )
		                )
		                .collect( BLCollector.toStruct() ),
		            true,
		            false
		        )
		        : originalStruct
		);
		// TODO: This dot prefix is silly given the context this function operates in. Deprecate the dot prefix in a future release.
		returnStruct.put(
		    Key.path,
		    "." + keyName
		);
		returnStruct.put(
		    Key.key,
		    keyParts[ keyParts.length - 1 ]
		);
		return returnStruct;
	}

	/**
	 * Performs a deep merge on two structs and will only add top level and deep values not present in the recipient
	 *
	 * @param recipient The struct to merge into
	 * @param merge     The struct to merge from
	 *
	 * @return the recipient struct merged
	 */
	public static IStruct deepMerge( IStruct recipient, IStruct merge ) {
		return deepMerge( recipient, merge, false );
	}

	/**
	 * Performs a deep merge on two structs. If override is set to true, it will override all keys in the recipeient with keys from the merge struct.
	 * If set to false, it will only add top level and deep values not present in the recipient
	 *
	 * @param recipient The struct to merge into
	 * @param merge     The struct to merge from
	 * @param override  Whether to override the recipient keys with the merge keys
	 *
	 * @return the recipient struct merged
	 */
	public static IStruct deepMerge( IStruct recipient, IStruct merge, boolean override ) {
		merge.entrySet().forEach(
		    entry -> {
			    if ( entry.getValue() instanceof IStruct mergeStruct && recipient.get( entry.getKey() ) instanceof IStruct recipStruct ) {
				    StructUtil.deepMerge( recipStruct, mergeStruct, override );
			    } else if ( entry.getValue() instanceof Array mergeArray && recipient.get( entry.getKey() ) instanceof Array recipArray ) {
				    mergeArray.stream().forEach( item -> {
					    if ( !recipArray.contains( item ) ) {
						    recipArray.add( item );
					    }
				    } );
			    } else {
				    if ( override ) {
					    recipient.put( entry.getKey(), entry.getValue() );
				    } else {
					    recipient.putIfAbsent( entry.getKey(), entry.getValue() );
				    }
			    }
		    }
		);
		return recipient;
	}

	/**
	 * Flattens a struct in to a struct containing dot-delmited keys for nested structs
	 *
	 * @param struct the struct to flatten
	 *
	 * @return a flattened map of the struct
	 */
	public static IStruct toFlatMap( IStruct struct ) {
		return new Struct(
		    struct.getType(),
		    struct.entrySet().stream()
		        .filter( entry -> entry.getValue() != null )
		        .flatMap( StructUtil::flattenEntry )
		        .collect( LinkedHashMap<Key, Object>::new, ( m, entry ) -> m.put( entry.getKey(), entry.getValue() ), LinkedHashMap::putAll )
		);
	}

	/**
	 * Method to recursively flatten an entry set containing structs
	 *
	 * @param entry the individual entry set from the stream
	 *
	 * @return the stream object for further operations
	 */
	public static Stream<Map.Entry<Key, Object>> flattenEntry( Map.Entry<Key, Object> entry ) {

		java.util.function.Function<Map.Entry<Key, Object>, AbstractMap.SimpleEntry<Key, Object>> flattener = e -> new AbstractMap.SimpleEntry<Key, Object>(
		    Key.of(
		        entry.getKey().getName() + "." + e.getKey().getName()
		    ),
		    e.getValue()
		);

		if ( entry.getValue() instanceof Map ) {
			IStruct nested = StructCaster.cast( entry.getValue() );
			return nested.entrySet().stream()
			    .map( flattener )
			    .flatMap( StructUtil::flattenEntry );
		}
		return Stream.of( entry );
	}

	/**
	 * Translates a struct with dot-delimited keys in to nested struct
	 *
	 * @param struct     The struct to de-flatten
	 * @param deep       Whether to recurse in to nested keys to unflatten
	 * @param retainKeys Whether to retain the original keys
	 *
	 * @return a flattened map of the struct
	 */
	public static IStruct unFlattenKeys( IStruct struct, boolean deep, boolean retainKeys ) {
		String		key;
		Object		value;
		int			index;

		// Pass 1: Determine which keys should be unflattened
		Set<String>	keysToUnflatten	= determineKeysToUnflatten( struct );

		// Pass 2: Create a copy of keys to iterate over since we'll be modifying the struct
		Key[]		keys			= struct.getKeys().toArray( new Key[ 0 ] );
		for ( Key k : keys ) {
			key		= k.getName();
			value	= struct.get( k );
			if ( deep && value instanceof IStruct )
				unFlattenKeys( StructCaster.cast( value ), deep, retainKeys );

			if ( ( index = key.indexOf( '.' ) ) != -1 ) {
				// Only unflatten if this key was marked for unflattening
				if ( keysToUnflatten.contains( key ) ) {
					unFlattenKey( index, k, key, struct, retainKeys );
				}
			}
		}

		return struct;
	}

	/**
	 * Analyzes all keys in the struct to determine which dotted keys should be unflattened.
	 * Uses heuristics to distinguish between original dotted keys and flattened keys.
	 *
	 * @param struct the struct to analyze
	 *
	 * @return a set of key names that should be unflattened
	 */
	private static Set<String> determineKeysToUnflatten( IStruct struct ) {
		Set<String>					result		= new HashSet<>();
		Map<String, List<String>>	keysByRoot	= new HashMap<>();

		// Group all dotted keys by their root (first part before first dot)
		for ( Key k : struct.getKeys() ) {
			String	keyName		= k.getName();
			int		dotIndex	= keyName.indexOf( '.' );
			if ( dotIndex != -1 ) {
				String root = keyName.substring( 0, dotIndex );
				keysByRoot.computeIfAbsent( root, unused -> new ArrayList<>() ).add( keyName );
			}
		}

		// For each root, decide if its keys should be unflattened
		for ( Map.Entry<String, List<String>> entry : keysByRoot.entrySet() ) {
			String			root	= entry.getKey();
			List<String>	keys	= entry.getValue();

			// If there are multiple keys with the same root, they likely represent
			// a flattened object structure
			if ( keys.size() > 1 ) {
				result.addAll( keys );
			}
			// Single key with simple structure might be flattened from single-property object
			// vs multi-dot keys are likely original configuration keys
			else if ( keys.size() == 1 ) {
				String	singleKey	= keys.get( 0 );
				String	remainder	= singleKey.substring( root.length() + 1 );
				// Simple keys like "nested.subkey" are likely flattened
				// Complex keys like "oracle.net.disableOob" are likely original
				if ( !remainder.contains( "." ) ) {
					result.add( singleKey );
				}
			}
		}

		return result;
	}

	/**
	 * Determines if a dotted key should be unflattened based on evidence that it represents
	 * a flattened nested structure rather than an original dotted key name.
	 *
	 * @param keyName the dotted key to evaluate
	 * @param struct  the struct containing all keys
	 *
	 * @return true if the key should be unflattened, false if it should be preserved as-is
	 */
	/**
	 * Method to recursively un-flatten a struct with keys in dot-notation
	 *
	 * @param index      the initial key index
	 * @param key        the struct key to de-flatten
	 * @param keyValue   the string representation of the key
	 * @param original   the original struct to start the deflattening
	 * @param retainKeys whether to retain the original flattened keys
	 */
	public static void unFlattenKey( int index, Key key, String keyValue, IStruct original, boolean retainKeys ) {
		String	left;
		Object	value		= original.get( key );
		IStruct	destination	= original;
		if ( !retainKeys )
			original.remove( key );
		do {
			left		= keyValue.substring( 0, index );
			keyValue	= keyValue.substring( index + 1 );
			Key destinationKey = Key.of( left );
			if ( !destination.containsKey( destinationKey ) ) {
				destination.put( destinationKey, new Struct() );
			}
			Object tmpDestination = destination.get( destinationKey );
			if ( tmpDestination instanceof IStruct ) {
				destination = ( IStruct ) tmpDestination;
			} else {
				// If we're trying to unflatting a struct, but the key already exists and is not a struct, throw an error. These are basically invalid env vars.
				throw new BoxRuntimeException(
				    String.format( "While importing BOXLANG_XXX env vars, error un-flattening key [%s] because [%s] is not a struct, but instead [%s]",
				        key.getName(), destinationKey.getName(), TypeUtil.getObjectName( tmpDestination ) ) );
			}
		} while ( ( index = keyValue.indexOf( '.' ) ) != -1 );
		// final put of the last key in the delimited string
		destination.put( Key.of( keyValue ), value );
	}

	/**
	 * Convert a struct to a query string
	 * Example:
	 *
	 * <pre>
	 * { foo: "bar", baz: "qux" } -> "foo=bar&amp;baz=qux"
	 * </pre>
	 *
	 * @param struct    The struct to convert
	 * @param delimiter The delimiter to use between key-value pairs
	 *
	 * @return The query string
	 */
	public static String toQueryString( IStruct struct, String delimiter ) {
		return struct.entrySet()
		    .stream()
		    .map( entry -> EncryptionUtil.urlEncode( entry.getKey().getName().trim() ) + "=" + EncryptionUtil.urlEncode( entry.getValue().toString().trim() ) )
		    .collect( Collectors.joining( delimiter ) );
	}

	/**
	 * Convert a struct to a query string using the default delimiter of {@code "&"}
	 *
	 * @param struct The struct to convert
	 *
	 * @return The query string
	 */
	public static String toQueryString( IStruct struct ) {
		return toQueryString( struct, "&" );
	}

	/**
	 * Convert a query string to a struct
	 * Example:
	 *
	 * <pre>
	 * "foo=bar&amp;baz=qux" -> { foo: "bar", baz: "qux" }
	 * </pre>
	 *
	 * @param target    The query string to convert
	 * @param delimiter The delimiter to use between key-value pairs
	 *
	 * @return The struct
	 */
	public static IStruct fromQueryString( String target, String delimiter ) {
		target = target.trim();

		// Empty string should return an empty struct
		if ( target.length() == 0 ) {
			return new Struct( Struct.TYPES.LINKED );
		}

		// If the string starts with ? remove it
		if ( target.startsWith( "?" ) ) {
			target = target.substring( 1 );
		}

		// parse the string into a struct: Example: "foo=bar&amp;baz=qux" -> { foo: "bar", baz: "qux" }
		return new Struct(
		    Struct.TYPES.LINKED,
		    Stream.of( target.split( delimiter ) )
		        .map( pair -> pair.split( "=" ) )
		        .collect(
		            Collectors.toMap(
		                pair -> Key.of( EncryptionUtil.urlDecode( pair[ 0 ] ).trim() ),
		                pair -> pair.length > 1 ? EncryptionUtil.urlDecode( pair[ 1 ] ).trim() : ""
		            )
		        )
		);
	}

	/**
	 * Convert a query string to a struct using the default delimiter of {@code "&"}.
	 * Example:
	 *
	 * <pre>
	 * "foo=bar&amp;baz=qux" -> { foo: "bar", baz: "qux" }
	 * </pre>
	 *
	 * @param target The query string to convert.
	 *
	 * @return The struct representing the parsed query string.
	 */
	public static IStruct fromQueryString( String target ) {
		return fromQueryString( target, "&" );
	}

	/**
	 * Get a map of common comparators for sorting structs.
	 * This map contains comparators for text, numeric, and case-insensitive text sorting.
	 *
	 * @return A HashMap of Key to Comparator for common sorting operations.
	 */
	public static HashMap<Key, Comparator<Key>> getCommonKeyComparators() {
		return getCommonKeyComparators( LocalizationUtil.COMMON_LOCALES.get( Key.of( "US" ) ) );
	}

	/**
	 * Get a map of common comparators for sorting structs with a specific locale.
	 * This map contains comparators for text, numeric, and case-insensitive text sorting,
	 * localized according to the provided Locale.
	 *
	 * @param locale The Locale to use for text comparisons.
	 *
	 * @return A HashMap of Key to Comparator for common sorting operations.
	 */
	public static HashMap<Key, Comparator<Key>> getCommonKeyComparators( Locale locale ) {
		return new HashMap<Key, Comparator<Key>>() {

			{
				put( Key.of( "textAsc" ), ( a, b ) -> StringCompare
				    .invoke( StringCaster.cast( a ), StringCaster.cast( b ), true, locale ) );
				put( Key.of( "textDesc" ), ( b, a ) -> StringCompare
				    .invoke( StringCaster.cast( a ), StringCaster.cast( b ), true, locale ) );
				put( Key.of( "textNoCaseAsc" ),
				    ( a, b ) -> StringCompare.invoke( StringCaster.cast( a ),
				        StringCaster.cast( b ), false, locale ) );
				put( Key.of( "textNoCaseDesc" ),
				    ( b, a ) -> StringCompare.invoke( StringCaster.cast( a ),
				        StringCaster.cast( b ), false, locale ) );
				put( Key.of( "numericAsc" ),
				    ( a, b ) -> {
					    CastAttempt<Number> aNum = NumberCaster.attempt( a.getOriginalValue() );
					    CastAttempt<Number> bNum = null;
					    return aNum.wasSuccessful()
					        // lazy cast second value if first is a number
					        && ( bNum = NumberCaster.attempt( b.getOriginalValue() ) ).wasSuccessful()
					            ? Compare.invoke(
					                RequestBoxContext.getCurrent( BoxRuntime.getInstance().getRuntimeContext() ),
					                aNum.get(),
					                bNum.get()
					            )
					            : Compare.invoke( RequestBoxContext.getCurrent( BoxRuntime.getInstance().getRuntimeContext() ), a.toString(), b.toString(),
					                true );
				    }
				);
				put( Key.of( "numericDesc" ),
				    ( b, a ) -> {
					    CastAttempt<Number> aNum = NumberCaster.attempt( a.getOriginalValue() );
					    CastAttempt<Number> bNum = null;
					    return aNum.wasSuccessful()
					        // lazy cast second value if first is a number
					        && ( bNum = NumberCaster.attempt( b.getOriginalValue() ) ).wasSuccessful()
					            ? Compare.invoke(
					                RequestBoxContext.getCurrent( BoxRuntime.getInstance().getRuntimeContext() ),
					                aNum.get(),
					                bNum.get()
					            )
					            : Compare.invoke( RequestBoxContext.getCurrent( BoxRuntime.getInstance().getRuntimeContext() ), a.toString(), b.toString(),
					                true );
				    }
				);
			}
		};
	}

	/**
	 * Get a map of common comparators for sorting structs with a specific locale.
	 * This map contains comparators for text, numeric, and case-insensitive text sorting,
	 * localized according to the provided Locale.
	 * This method sorts on a struct's entries, which are {@code Map.Entry<Key, Object>} pairs.
	 *
	 * @param locale The Locale to use for text comparisons.
	 *
	 * @return A HashMap of Key to Comparator for common sorting operations.
	 */
	public static HashMap<Key, Comparator<Map.Entry<Key, Object>>> getCommonEntryComparators( Locale locale ) {
		return new HashMap<Key, Comparator<Map.Entry<Key, Object>>>() {

			{
				put( Key.of( "textAsc" ), ( a, b ) -> StringCompare
				    .invoke( StringCaster.cast( a.getValue() ), StringCaster.cast( b.getValue() ), true, locale ) );
				put( Key.of( "textDesc" ), ( b, a ) -> StringCompare
				    .invoke( StringCaster.cast( a.getValue() ), StringCaster.cast( b.getValue() ), true, locale ) );
				put( Key.of( "textNoCaseAsc" ),
				    ( a, b ) -> StringCompare.invoke( StringCaster.cast( a.getValue() ),
				        StringCaster.cast( b.getValue() ), false, locale ) );
				put( Key.of( "textNoCaseDesc" ),
				    ( b, a ) -> StringCompare.invoke( StringCaster.cast( a.getValue() ),
				        StringCaster.cast( b.getValue() ), false, locale ) );
				put( Key.of( "numericAsc" ),
				    ( a, b ) -> {
					    CastAttempt<Number> aNum = NumberCaster.attempt( a.getValue() );
					    CastAttempt<Number> bNum = null;
					    return aNum.wasSuccessful()
					        // lazy cast second value if first is a number
					        && ( bNum = NumberCaster.attempt( b.getValue() ) ).wasSuccessful()
					            ? Compare.invoke(
					                RequestBoxContext.getCurrent( BoxRuntime.getInstance().getRuntimeContext() ),
					                aNum.get(),
					                bNum.get()
					            )
					            : Compare.invoke( RequestBoxContext.getCurrent( BoxRuntime.getInstance().getRuntimeContext() ), a.toString(), b.toString(),
					                true );
				    }
				);
				put( Key.of( "numericDesc" ),
				    ( b, a ) -> {
					    CastAttempt<Number> aNum = NumberCaster.attempt( a.getValue() );
					    CastAttempt<Number> bNum = null;
					    return aNum.wasSuccessful()
					        // lazy cast second value if first is a number
					        && ( bNum = NumberCaster.attempt( b.getValue() ) ).wasSuccessful()
					            ? Compare.invoke(
					                RequestBoxContext.getCurrent( BoxRuntime.getInstance().getRuntimeContext() ),
					                aNum.get(),
					                bNum.get()
					            )
					            : Compare.invoke( RequestBoxContext.getCurrent( BoxRuntime.getInstance().getRuntimeContext() ), a.toString(), b.toString(),
					                true );
				    }
				);
			}
		};
	}

	/**
	 * Converts any object to a struct
	 * 
	 * @param object  The object to convert
	 * @param context The context to use
	 */
	public static IStruct objectToStruct( Object object, IBoxContext context ) {
		return objectToStruct( object, context, false );
	}

	/**
	 * Converts any object to a struct
	 * 
	 * @param object  The object to convert
	 * @param context The context to use
	 * @param limited When true, skip static methods, enums, object methods, and class methods
	 */
	public static IStruct objectToStruct( Object object, IBoxContext context, boolean limited ) {

		IStruct thisResult = new Struct();

		if ( object == null ) {
			return thisResult;
		}

		DynamicObject dynObject;

		// Get the fields and methods of the class
		dynObject = DynamicObject.of( object );
		dynObject.getFieldsAsStream()
		    .filter( field -> Modifier.isPublic( field.getModifiers() ) && !Modifier.isStatic( field.getModifiers() ) )
		    .forEach( field -> {
			    try {
				    Object value = coerceValue( dynObject.getField( field.getName() ).orElse( null ), limited );
				    thisResult.put( field.getName(), value );
			    } catch ( Exception e ) {
				    // We're gonna ignore any invalid fields that error out. Some times public fields cannot be accessed
			    }
		    } );
		// also add fields for all public methods starting with "get" that take no arguments

		dynObject.getMethodNames( true ).forEach( methodName -> {
			Method m;
			// Look for getXXX() methods that are public, non-static, take no parameters.
			// When limited, skip methods declared on Object, Enum, or Class to avoid crazy recursion.
			if ( methodName.startsWith( "get" ) && Modifier.isPublic( ( m = dynObject.getMethod( methodName, true ) ).getModifiers() )
			    && !Modifier.isStatic( m.getModifiers() )
			    && m.getParameterCount() == 0
			    && ( !limited || ( m.getDeclaringClass() != Object.class && m.getDeclaringClass() != Enum.class
			        && m.getDeclaringClass() != Class.class ) ) ) {
				try {
					Object value = coerceValue( dynObject.invoke( context, methodName ), limited );
					thisResult.put( methodName.substring( 3 ), value );
				} catch ( Exception e ) {
					// We're gonna ignore any invalid methods that error out.
				}
			}
		} );

		// Force the overloaded method expecting a class.
		// Get the static methods and fields of the Class that the Class represents
		if ( !limited && object instanceof Class clazz ) {
			DynamicObject dynObject2 = DynamicObject.of( clazz );
			dynObject2.getFieldsAsStream()
			    // get public, static fields
			    .filter( field -> Modifier.isPublic( field.getModifiers() ) && Modifier.isStatic( field.getModifiers() ) )
			    .forEach( field -> {
				    Object value = coerceValue( dynObject2.getField( field.getName() ).orElse( null ), false );
				    thisResult.put( field.getName(), value );
			    } );
			// also add fields for all public methods starting with "get" that take no arguments
			dynObject2.getMethodNames( true ).forEach( methodName -> {
				if ( methodName.startsWith( "get" ) ) {
					Method	m			= dynObject2.getMethod( methodName, true );
					int		modifiers	= m.getModifiers();
					if ( Modifier.isPublic( modifiers ) && Modifier.isStatic( modifiers ) && m.getParameterCount() == 0 ) {
						try {
							Object value = coerceValue( dynObject2.invokeStatic( context, methodName ), false );
							thisResult.put( methodName.substring( 3 ), value );
						} catch ( Exception e ) {
							// We're gonna ignore any invalid methods that error out.
						}
					}
				}
			} );
		}

		return thisResult;
	}

	/**
	 * Looks up a single key on an object without converting the whole object to a struct.
	 * Only the matching public field or no-argument getter is read, so unrelated getters never run.
	 * Key matching is case-insensitive to mirror struct key lookup. Found null values are wrapped
	 * in {@link NullValue}, so use {@link Struct#unWrapNull(Object)} to unwrap them.
	 *
	 * <p>
	 * A found null value is returned as a present attempt holding a {@link NullValue}, so callers must
	 * check {@code isPresent()} to tell "key missing" apart from "key present with null" and then call
	 * {@link Struct#unWrapNull(Object)} on a present value before returning it. Never wrap the raw value
	 * with {@code Attempt.of(value)} without that null check, or a null-valued key will look missing.
	 *
	 * @param object  The object to inspect
	 * @param key     The key to look up
	 * @param context The context to use for invoking a getter
	 *
	 * @return An attempt that is present (possibly holding a {@link NullValue} when the value is null) if the key was found,
	 *         or empty if it was not
	 */
	public static Attempt<Object> lookupObjectKey( Object object, Key key, IBoxContext context ) {
		if ( object == null ) {
			return Attempt.empty();
		}
		object = DynamicObject.unWrap( object );

		// Struct caster calls Exception Util, which calls us, so avoid a stack overflow here
		if ( object instanceof Throwable ) {
			return Attempt.empty();
		}

		// Only objects that the loose struct caster would convert are eligible
		boolean eligible = StructCasterLoose.extraLooseStructCasting
		    ? ! ( IsArray.isNativeArrayOrList( object ) || IsSimpleValue.isSimpleValue( object ) )
		    : IsObject.isObject( object );
		if ( !eligible ) {
			return Attempt.empty();
		}

		String			keyName		= key.getName();
		DynamicObject	dynObject	= DynamicObject.of( object );

		// Static getters and fields take precedence when the object is a Class, matching objectToStruct()
		if ( object instanceof Class<?> clazz ) {
			DynamicObject	classObject		= DynamicObject.of( clazz );
			Attempt<Object>	getterLookup	= invokeGetter( classObject, keyName, context, true );
			if ( getterLookup.isPresent() ) {
				return getterLookup;
			}
			Attempt<Object> fieldLookup = readField( classObject, keyName, true );
			if ( fieldLookup.isPresent() ) {
				return fieldLookup;
			}
		}

		Attempt<Object> getterLookup = invokeGetter( dynObject, keyName, context, false );
		if ( getterLookup.isPresent() ) {
			return getterLookup;
		}

		return readField( dynObject, keyName, false );
	}

	/**
	 * Invokes the public, zero-argument getter that matches the requested key, if one exists.
	 *
	 * @param dynObject The dynamic object whose target class is searched for the getter
	 * @param keyName   The struct key to match against a getter's property suffix
	 * @param context   The context to use for invoking the getter
	 * @param isStatic  True to look for a static getter, false for an instance getter
	 *
	 * @return An attempt containing the getter's return value (a {@link NullValue} when the getter returns null, so check for null before unwrapping), or empty if no matching getter exists
	 *
	 * @throws RuntimeException If invoking the getter throws; explicit key access surfaces getter failures
	 */
	private static Attempt<Object> invokeGetter( DynamicObject dynObject, String keyName, IBoxContext context, boolean isStatic ) {
		String				getterName	= "get" + keyName;
		Optional<Method>	getter		= DynamicInteropService.getMethodsAsStream( dynObject.getTargetClass(), true )
		    .filter( Method.class::isInstance )
		    .map( Method.class::cast )
		    .filter( method -> Modifier.isPublic( method.getModifiers() )
		        && Modifier.isStatic( method.getModifiers() ) == isStatic
		        && method.getParameterCount() == 0
		        && method.getName().startsWith( "get" )
		        && method.getName().equalsIgnoreCase( getterName ) )
		    .findFirst();
		if ( getter.isEmpty() ) {
			return Attempt.empty();
		}
		Object value = isStatic
		    ? dynObject.invokeStatic( context, getter.get().getName() )
		    : dynObject.invoke( context, getter.get().getName() );
		return Attempt.of( value == null ? new NullValue() : value );
	}

	/**
	 * Reads a public field that matches the requested key, if one exists.
	 *
	 * @param dynObject The dynamic object whose target class is searched for the field
	 * @param keyName   The struct key to match against the field name
	 * @param isStatic  True to look for a static field, false for an instance field
	 *
	 * @return An attempt containing the field's value (a {@link NullValue} when the field is null, so check for null before unwrapping), or empty if no matching field exists
	 *
	 * @throws RuntimeException If reading the field throws; explicit key access surfaces field read failures
	 */
	private static Attempt<Object> readField( DynamicObject dynObject, String keyName, boolean isStatic ) {
		Optional<Field> field = dynObject.getFieldsAsStream()
		    .filter( candidate -> Modifier.isPublic( candidate.getModifiers() )
		        && Modifier.isStatic( candidate.getModifiers() ) == isStatic
		        && candidate.getName().equalsIgnoreCase( keyName ) )
		    .findFirst();
		if ( field.isEmpty() ) {
			return Attempt.empty();
		}
		Object value = dynObject.getField( field.get().getName() ).orElse( null );
		return Attempt.of( value == null ? new NullValue() : value );
	}

	/**
	 * Coerces a value for struct representation. When limited, converts Enums to their name
	 * and Classes to a string representation. When not limited, returns the value as-is.
	 *
	 * @param value   The value to coerce
	 * @param limited Whether to return simplified representations.
	 *
	 * @return The coerced value
	 */
	private static Object coerceValue( Object value, boolean limited ) {
		if ( !limited ) {
			return value;
		}
		if ( value instanceof Enum<?> e ) {
			return e.name();
		} else if ( value instanceof Class<?> c ) {
			return "class " + c.getName();
		}
		return value;
	}

}
