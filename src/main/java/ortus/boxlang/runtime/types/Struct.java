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
package ortus.boxlang.runtime.types;

import java.io.Serializable;
import java.lang.ref.SoftReference;
import java.util.AbstractMap.SimpleEntry;
import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.stream.Collectors;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.bifs.MemberDescriptor;
import ortus.boxlang.runtime.context.ClassBoxContext;
import ortus.boxlang.runtime.context.FunctionBoxContext;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.dynamic.casters.KeyCaster;
import ortus.boxlang.runtime.dynamic.casters.StringCaster;
import ortus.boxlang.runtime.interop.DynamicInteropService;
import ortus.boxlang.runtime.interop.DynamicObject;
import ortus.boxlang.runtime.runnables.BoxInterface;
import ortus.boxlang.runtime.runnables.IClassRunnable;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.scopes.KeyCased;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.types.exceptions.KeyNotFoundException;
import ortus.boxlang.runtime.types.meta.BoxMeta;
import ortus.boxlang.runtime.types.meta.IChangeListener;
import ortus.boxlang.runtime.types.meta.IListenable;
import ortus.boxlang.runtime.types.meta.StructMeta;
import ortus.boxlang.runtime.types.unmodifiable.UnmodifiableStruct;
import ortus.boxlang.runtime.util.RegexBuilder;

/**
 * This type provides the core map class for Boxlang. Structs are highly versatile and are used for organizing and managing related data.
 *
 * Types of Structs in BoxLang: <code>DEFAULT, CASE_SENSITIVE, LINKED, LINKED_CASE_SENSITIVE, SORTED, WEAK, SOFT</code>
 *
 * - DEFAULT: These are the basic structures where each key is associated with a single value. Keys are case-insensitive and can be strings or symbols.
 * - Nested Structs: Structs can contain other structs as values, allowing for a hierarchical organization of data.
 * - CASE_SENSITIVE: By default, BoxLang structs are case-insensitive. However, you can create case-sensitive structs if needed.
 * - LINKED, LINKED_CASE_SENSITIVE (Ordered Structs): This implementation of a Struct maintains keys in the order they were added.
 * - SORTED: This implementation of a Struct maintains keys in specified sorted order.
 * - WEAK: This implementation of a Struct uses weak references for keys.
 * - SOFT: This implementation of a Struct uses a default struct with values wrapped in a SoftReference.
 */
public class Struct implements IStruct, IListenable<IStruct>, Serializable {

	/**
	 * Maximum number of keys to show in key-not-found error messages.
	 */
	public static final int							KEYS_ERROR_DISPLAY_LIMIT			= 20;

	/**
	 * This is to help prevent endless recursion when converting a struct to a string. Technically, this approach only applies to structs
	 * and would not prevent two arrays with circular references. If we run into that, we can probably move this static field to the
	 * IType interface and add the same logic to the Array class and any other type that might have circular references like query.
	 */
	private static final ThreadLocal<Set<Integer>>	toStringObjects						= ThreadLocal.withInitial( HashSet::new );

	/**
	 * --------------------------------------------------------------------------
	 * Public Properties
	 * --------------------------------------------------------------------------
	 */

	/**
	 * A pre-made comparator to use with a sorted struct to sort longest keys first, and shortest last
	 */
	public static final Comparator<Key>				KEY_LENGTH_LONGEST_FIRST_COMPARATOR	= ( k1, k2 ) -> {
																							int lengthCompare = Integer.compare( k2.getName().length(),
																							    k1.getName().length() );
																							if ( lengthCompare != 0 ) {
																								return lengthCompare;
																							} else {
																								return k1.getName().compareTo( k2.getName() );
																							}
																						};

	/**
	 * An Unmodifiable singleton empty struct
	 */
	public static final IStruct						EMPTY								= new UnmodifiableStruct();

	/**
	 * Metadata object
	 */
	public transient BoxMeta<?>						$bx;

	/**
	 * The type of struct ( private so that the interface method `getType` will be used )
	 */
	private final TYPES								type;

	/**
	 * --------------------------------------------------------------------------
	 * Private Properties
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Serial version UID
	 */
	private static final long						serialVersionUID					= 1L;

	/**
	 * The wrapped map used in the implementation
	 */
	protected final Map<Key, Object>				wrapped;

	/**
	 * Used to track change listeners. Intitialized on-demand
	 */
	private Map<Key, IChangeListener<IStruct>>		listeners;

	/**
	 * In general, a common approach is to choose an initial capacity that is a power of two.
	 * For example, 16, 32, 64, etc. This is because ConcurrentHashMap uses power-of-two-sized hash tables,
	 * and using a power-of-two capacity can lead to better distribution of elements in the table.
	 */
	protected static final int						INITIAL_CAPACITY					= 32;

	/**
	 * If this struct will only have simple values, we can cache the hashcode
	 */
	protected boolean								cacheableHashCode					= false;

	protected int									cachedHashCode						= 0;

	/**
	 * --------------------------------------------------------------------------
	 * Constructors
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Constructor
	 *
	 * @param type The type of struct to create: DEFAULT, CASE_SENSITIVE, LINKED, LINKED_CASE_SENSITIVE, SORTED, WEAK, SOFT
	 *
	 * @throws BoxRuntimeException If an invalid type is specified: DEFAULT, CASE_SENSITIVE, LINKED, LINKED_CASE_SENSITIVE, SORTED, WEAK, SOFT
	 */
	public Struct( TYPES type ) {
		this( type, true );
	}

	/**
	 * Constructor
	 *
	 * @param type       The type of struct to create: DEFAULT, CASE_SENSITIVE, LINKED, LINKED_CASE_SENSITIVE, SORTED, WEAK, SOFT
	 * @param concurrent Whether to use a concurrent map implementation
	 *
	 * @throws BoxRuntimeException If an invalid type is specified: DEFAULT, CASE_SENSITIVE, LINKED, LINKED_CASE_SENSITIVE, SORTED, WEAK, SOFT
	 */
	public Struct( TYPES type, boolean concurrent ) {
		this( type, concurrent, INITIAL_CAPACITY );
	}

	/**
	 * Constructor
	 *
	 * @param type       The type of struct to create: DEFAULT, CASE_SENSITIVE, LINKED, LINKED_CASE_SENSITIVE, SORTED, WEAK, SOFT
	 * @param concurrent Whether to use a concurrent map implementation
	 * @param capacity   The initial capacity to pre-size the backing map with. A
	 *                   larger value avoids rehashing when the number of entries is
	 *                   known ahead of time.
	 *
	 * @throws BoxRuntimeException If an invalid type is specified: DEFAULT, CASE_SENSITIVE, LINKED, LINKED_CASE_SENSITIVE, SORTED, WEAK, SOFT
	 */
	public Struct( TYPES type, boolean concurrent, int capacity ) {
		this.type		= type;

		// Initialize the wrapped map, pre-sized to the caller's expected entry count
		// so large structs (coverage reports, bulk conversions) don't repeatedly rehash.
		this.wrapped	= switch ( type ) {
							case DEFAULT, CASE_SENSITIVE, SOFT -> concurrent ? new ConcurrentHashMap<>( capacity ) : new HashMap<>( capacity );
							case LINKED, LINKED_CASE_SENSITIVE -> concurrent ? Collections.synchronizedMap( LinkedHashMap.newLinkedHashMap( capacity ) )
							    : LinkedHashMap.newLinkedHashMap( capacity );
							case SORTED -> concurrent ? new ConcurrentSkipListMap<>() : new TreeMap<>();
							case WEAK -> concurrent ? Collections.synchronizedMap( WeakHashMap.newWeakHashMap( capacity ) )
							    : WeakHashMap.newWeakHashMap( capacity );
							default -> throw new BoxRuntimeException( "Invalid struct type [" + type.name() + "]" );
						};
	}

	/**
	 * Create a default struct
	 *
	 * @param concurrent Whether to use a concurrent map implementation
	 */
	public Struct( boolean concurrent ) {
		this( TYPES.DEFAULT, concurrent );
	}

	/**
	 * Create a default struct
	 */
	public Struct() {
		this( TYPES.DEFAULT );
	}

	/**
	 * Create a sorted struct with the passed {@Link Comparator} object
	 * This always creates a concurrent map.
	 *
	 * @param comparator The comparator to use
	 */
	public Struct( Comparator<Key> comparator ) {
		this.type		= TYPES.SORTED;
		this.wrapped	= new ConcurrentSkipListMap<>( comparator );
	}

	/**
	 * Construct a struct from a map. This wraps the original map.
	 * Use the {@code Struct( Type type, Map<? extends Object, ? extends Object> map )} method and
	 * supply an explicit type to have this struct created with a copy of all the
	 * keys/values in your map.
	 *
	 * @param map  The map to create the struct from
	 * @param type The type of struct to create: DEFAULT, LINKED, SORTED
	 */
	public Struct( Map<Key, Object> map, TYPES type ) {
		this.type		= type;
		this.wrapped	= map;
	}

	/**
	 * Construct a struct from the keys/values in your map.
	 *
	 * @param map The map to create the struct from
	 */
	public Struct( Map<? extends Object, ? extends Object> map ) {
		this( TYPES.DEFAULT, map );
	}

	/**
	 * Construct a struct of a specific type from an existing map
	 *
	 * @param type       The type of struct to create: DEFAULT, LINKED, SORTED
	 * @param map        The map to create the struct from
	 * @param concurrent Whether to use a concurrent map implementation
	 */
	public Struct( TYPES type, Map<? extends Object, ? extends Object> map, boolean concurrent ) {
		this( type, concurrent );
		addAll( map );
	}

	/**
	 * Construct a struct of a specific type from an existing map
	 *
	 * @param type The type of struct to create: DEFAULT, LINKED, SORTED
	 * @param map  The map to create the struct from
	 */
	public Struct( TYPES type, Map<? extends Object, ? extends Object> map ) {
		this( type, map, true );
	}

	/**
	 * --------------------------------------------------------------------------
	 * Static Creation from Maps
	 * --------------------------------------------------------------------------
	 * These methods are used to create structs from existing maps
	 */

	/**
	 * Static helper to create a struct from an existing map
	 *
	 * @param map The map to create the struct from
	 *
	 * @return The struct created from the map
	 */
	public static IStruct fromMap( Map<? extends Object, ? extends Object> map ) {
		return new Struct( map );
	}

	/**
	 * Static helper to construct a struct of a specific type and an existing map
	 *
	 * @param type The type of struct to create: DEFAULT, LINKED, SORTED
	 * @param map  The map to create the struct from
	 *
	 * @return The struct created from the map with the specified type
	 */
	public static IStruct fromMap( TYPES type, Map<Object, Object> map ) {
		return new Struct( type, map );
	}

	/**
	 * --------------------------------------------------------------------------
	 * Static builders from name value pairs
	 * --------------------------------------------------------------------------
	 * These methods are used to create structs from name value pairs
	 */

	/**
	 * Create a struct from a list of values. The values must be in pairs, key, value, key, value, etc.
	 *
	 * @param values The values to create the struct from
	 *
	 * @return The struct
	 */
	public static IStruct of( Object... values ) {
		if ( values.length % 2 != 0 ) {
			throw new BoxRuntimeException( "Invalid number of arguments.  Must be an even number." );
		}
		IStruct struct = new Struct();
		for ( int i = 0; i < values.length; i += 2 ) {
			struct.put( KeyCaster.cast( values[ i ] ), values[ i + 1 ] );
		}
		return struct;
	}

	/**
	 * Create a struct from a list of values. The values must be in pairs, key, value, key, value, etc.
	 *
	 * @param values The values to create the struct from
	 *
	 * @return The struct
	 */
	public static IStruct ofNonConcurrent( Object... values ) {
		if ( values.length % 2 != 0 ) {
			throw new BoxRuntimeException( "Invalid number of arguments.  Must be an even number." );
		}
		IStruct struct = new Struct( TYPES.DEFAULT, false );
		for ( int i = 0; i < values.length; i += 2 ) {
			struct.put( KeyCaster.cast( values[ i ] ), values[ i + 1 ] );
		}
		return struct;
	}

	/**
	 * Create a linked struct from a list of values. The values must be in pairs, key, value, key, value, etc.
	 *
	 * @param values The values to create the struct from
	 *
	 * @return The linked struct
	 */
	public static IStruct linkedOf( Object... values ) {
		if ( values.length % 2 != 0 ) {
			throw new BoxRuntimeException( "Invalid number of arguments.  Must be an even number." );
		}
		IStruct struct = new Struct( TYPES.LINKED );
		for ( int i = 0; i < values.length; i += 2 ) {
			struct.put( KeyCaster.cast( values[ i ] ), values[ i + 1 ] );
		}
		return struct;
	}

	/**
	 * Create a linked struct from a list of values. The values must be in pairs, key, value, key, value, etc.
	 *
	 * @param values The values to create the struct from
	 *
	 * @return The linked struct
	 */
	public static IStruct linkedOfNonConcurrent( Object... values ) {
		if ( values.length % 2 != 0 ) {
			throw new BoxRuntimeException( "Invalid number of arguments.  Must be an even number." );
		}
		IStruct struct = new Struct( TYPES.LINKED, false );
		for ( int i = 0; i < values.length; i += 2 ) {
			struct.put( KeyCaster.cast( values[ i ] ), values[ i + 1 ] );
		}
		return struct;
	}

	/**
	 * Create a sorted struct from a list of values and the passed comparator.
	 * The values must be in pairs, key, value, key, value, etc.
	 *
	 * @param comparator The comparator to use
	 * @param values     The values to create the struct from
	 *
	 * @return The sorted struct
	 */
	public static IStruct sortedOf( Comparator<Key> comparator, Object... values ) {

		if ( values.length % 2 != 0 ) {
			throw new BoxRuntimeException( "Invalid number of arguments.  Must be an even number." );
		}

		IStruct struct = ( comparator == null ? new Struct( TYPES.SORTED ) : new Struct( comparator ) );

		for ( int i = 0; i < values.length; i += 2 ) {
			struct.put( KeyCaster.cast( values[ i ] ), values[ i + 1 ] );
		}

		return struct;
	}

	/**
	 * Create a sorted struct from an existing map.
	 *
	 * @param comparator The comparator to use
	 * @param map        An existing map to create the sorted struct from
	 *
	 * @return The sorted struct
	 */
	public static IStruct sortedOf( Comparator<Key> comparator, Map<Key, Object> map ) {

		IStruct struct = ( comparator == null ? new Struct( TYPES.SORTED ) : new Struct( comparator ) );

		struct.putAll( map );

		return struct;
	}

	/**
	 * --------------------------------------------------------------------------
	 * Map Interface Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Returns the number of key-value mappings in this map. If the
	 * map contains more than {@code Integer.MAX_VALUE} elements, returns
	 * {@code Integer.MAX_VALUE}.
	 *
	 * @return the number of key-value mappings in this map
	 */
	@Override
	public int size() {
		return wrapped.size();
	}

	/**
	 * Returns {@code true} if this map contains no key-value mappings.
	 */
	@Override
	public boolean isEmpty() {
		return wrapped.isEmpty();
	}

	/**
	 * Returns {@code true} if this map contains a mapping for the specified {@code Key}
	 *
	 * @param key key whose presence in this map is to be tested
	 *
	 * @return {@code true} if this map contains a mapping for the specified
	 */
	public boolean containsKey( Key key ) {
		return isCaseSensitive()
		    ? keySet().stream().anyMatch( match -> match.equalsWithCase( key ) )
		    : wrapped.containsKey( key );

	}

	/**
	 * Returns {@code true} if this map contains a mapping for the specified {@code Key}
	 *
	 * @param key key whose presence in this map is to be tested
	 *
	 * @return {@code true} if this map contains a mapping for the specified
	 */
	public boolean containsKey( Object key ) {
		if ( key instanceof Key keyKey ) {
			return containsKey( keyKey );
		}
		if ( key instanceof String stringKey ) {
			return containsKey( stringKey );
		}
		return containsKey( Key.of( StringCaster.cast( key ) ) );
	}

	/**
	 * Returns {@code true} if this map maps one or more keys using a String key
	 *
	 * @param key The string key to look for. Automatically converted to Key object
	 *
	 * @return {@code true} if this map contains a mapping for the specified
	 */
	public boolean containsKey( String key ) {
		return containsKey( Key.of( key ) );
	}

	/**
	 * Returns {@code true} if this map maps has the specified value
	 *
	 * @param value value whose presence in this map is to be tested
	 *
	 * @return {@code true} if this map contains a mapping for the specified value
	 */
	@Override
	public boolean containsValue( Object value ) {
		return wrapped.containsValue( value );
	}

	/**
	 * Returns the value to which the specified Key is mapped
	 *
	 * @param key the key whose associated value is to be returned
	 *
	 * @return the value to which the specified key is mapped or null if not found
	 */
	@Override
	public Object get( Object key ) {
		if ( key instanceof Key keyKey ) {
			return unWrapNullInternal(
			    isCaseSensitive()
			        ? wrapped.get( keySet().stream().filter( k -> KeyCaster.cast( k ).equalsWithCase( keyKey ) ).findFirst().orElse( Key.EMPTY ) )
			        : wrapped.get( keyKey )
			);
		}
		if ( key instanceof String stringKey ) {
			return get( stringKey );
		}
		return get( StringCaster.cast( key ) );
	}

	/**
	 * Returns the value to which the specified Key is mapped
	 *
	 * @param key the key whose associated value is to be returned
	 *
	 * @return the value to which the specified key is mapped or null if not found
	 */
	public Object get( String key ) {
		Key keyObj = Key.of( key );
		return unWrapNullInternal(
		    isCaseSensitive()
		        ? wrapped.get( keySet().stream().filter( k -> KeyCaster.cast( k ).equalsWithCase( keyObj ) ).findFirst().orElse( Key.EMPTY ) )
		        : wrapped.get( keyObj )
		);
	}

	/**
	 * Get key, with default value if not found
	 *
	 * @param key          The key to look for
	 * @param defaultValue The default value to return if the key is not found
	 *
	 * @return The value of the key
	 */
	public Object getOrDefault( Key key, Object defaultValue ) {
		return isCaseSensitive()
		    ? unWrapNullInternal(
		        wrapped.getOrDefault( keySet().stream().filter( k -> KeyCaster.cast( k ).equalsWithCase( key ) ).findFirst().orElse( Key.EMPTY ), defaultValue )
		    )
		    : unWrapNullInternal( wrapped.getOrDefault( key, defaultValue ) );

	}

	/**
	 * Get key, with default value if not found
	 *
	 * @param key          The key to look for
	 * @param defaultValue The default value to return if the key is not found
	 *
	 * @return The value of the key
	 */
	public Object getOrDefault( String key, Object defaultValue ) {
		return getOrDefault( Key.of( key ), defaultValue );
	}

	/**
	 * Returns the value of the key safely, nulls will be wrapped in a NullValue still.
	 *
	 * @param key The key to look for
	 *
	 * @return The value of the key or a NullValue object, null means the key didn't exist *
	 */
	public Object getRaw( Key key ) {
		return isCaseSensitive()
		    ? wrapped.get( keySet().stream().filter( k -> KeyCaster.cast( k ).equalsWithCase( key ) ).findFirst().orElse( Key.EMPTY ) )
		    : wrapped.get( key );

	}

	/**
	 * Set a value in the struct by a Key object
	 *
	 * @param key   The key to set
	 * @param value The value to set
	 *
	 * @return The previous value of the key, or null if not found
	 */
	@Override
	public Object put( Key key, Object value ) {
		return putInternal( key, value );
	}

	/**
	 * Set a value in the struct by a Key object.
	 *
	 * I exist since I can be used internally to bypass overridden put() methods in subclasses
	 * such as ArgumentScope, which have undesirable behaviors in scenarios such as putAll().
	 *
	 * @param key   The key to set
	 * @param value The value to set
	 *
	 * @return The previous value of the key, or null if not found
	 */
	protected Object putInternal( Key key, Object value ) {
		value = notifyListeners( key, wrapNull( value ) );
		// return of null means don't insert
		if ( value == null ) {
			return null;
		}
		Object result = wrapped.put(
		    isCaseSensitive() && ! ( key instanceof KeyCased ) ? new KeyCased( key.getName() ) : key,
		    value
		);
		this.cachedHashCode = 0;
		return result;
	}

	/**
	 * Set a value in the struct by a string key, which we auto-convert to a Key object
	 *
	 * @param key   The string key to set
	 * @param value The value to set
	 *
	 * @return The previous value of the key, or null if not found
	 */
	@Override
	public Object put( String key, Object value ) {
		return put( isCaseSensitive() ? KeyCased.of( key ) : Key.of( key ), value );
	}

	/**
	 * Put a value in the struct if the key doesn't exist, following the {@link java.util.Map#putIfAbsent} contract.
	 * Delegates to the wrapped map, so it is atomic for ConcurrentHashMap (default, case sensitive and soft),
	 * ConcurrentSkipListMap (sorted) and the synchronized linked and weak maps (concurrent structs).
	 * Non-concurrent structs are backed by plain maps and are not thread safe, as with every other operation.
	 * Change listeners are notified only when a value is inserted.
	 *
	 * @param key   The key to set
	 * @param value The value to set
	 *
	 * @return The existing value of the key, or null if the key was absent (or holds a null value)
	 */
	@Override
	public Object putIfAbsent( Key key, Object value ) {
		return unWrapNullInternal( putIfAbsentRaw( key, value ) );
	}

	/**
	 * Put a value in the struct only if the key is absent, and report whether this call inserted it.
	 * Unlike {@link #putIfAbsent(Key, Object)}, this distinguishes an absent key from a key holding a null value.
	 *
	 * @param key   The key to set
	 * @param value The value to set
	 *
	 * @return true if the key was absent (the value was offered for insertion), false if it already existed
	 */
	@Override
	public boolean tryPutIfAbsent( Key key, Object value ) {
		return putIfAbsentRaw( key, value ) == null;
	}

	/**
	 * Shared implementation for putIfAbsent: returns the raw stored value (still null wrapped) of an existing key, or null if
	 * the key was absent. The change listener runs inside the wrapped map's computeIfAbsent, so it is invoked only by the
	 * caller that wins the insert, never for an existing key. A listener returning null vetoes the insert, as in put().
	 * Listeners must not modify this struct from inside the notification (ConcurrentHashMap forbids it).
	 * ConcurrentSkipListMap does not guarantee computeIfAbsent runs the function once under contention.
	 */
	private Object putIfAbsentRaw( Key key, Object value ) {
		Key		wrappedKey	= isCaseSensitive() && ! ( key instanceof KeyCased ) ? new KeyCased( key.getName() ) : key;
		// Cheap read first so the common "already there" path takes no lock and runs no listener
		Object	existing	= wrapped.get( wrappedKey );
		if ( existing != null ) {
			return existing;
		}
		boolean[]	inserted	= new boolean[ 1 ];
		Object		current		= wrapped.computeIfAbsent( wrappedKey, k -> {
									Object v = notifyListeners( key, wrapNull( value ) );
									inserted[ 0 ] = v != null;
									return v;
								} );
		if ( inserted[ 0 ] ) {
			this.cachedHashCode = 0;
			return null;
		}
		// Lost the race (existing value) or a listener vetoed the insert (null)
		return current;
	}

	/**
	 * Put a value in the struct if the key doesn't exist
	 *
	 * @param key   The String key to set
	 * @param value The value to set
	 *
	 * @return The existing value of the key, or null if the key was absent
	 */
	public Object putIfAbsent( String key, Object value ) {
		return putIfAbsent( isCaseSensitive() ? KeyCased.of( key ) : Key.of( key ), value );
	}

	/**
	 * Remove a value from the struct by a Key object
	 *
	 * @param key The key to remove
	 */
	@Override
	public Object remove( Object key ) {
		this.cachedHashCode = 0;
		if ( key instanceof Key keyKey ) {
			return remove( keyKey );
		}
		if ( key instanceof String stringKey ) {
			return remove( stringKey );
		}
		return remove( Key.of( StringCaster.cast( key ) ) );
	}

	/**
	 * Remove a value from the struct by a Key object
	 *
	 * @param key The String key to remove
	 */
	public Object remove( String key ) {
		return remove( Key.of( key ) );
	}

	/**
	 * Remove a value from the struct by a Key object
	 *
	 * @param key The String key to remove
	 */
	public Object remove( Key key ) {
		this.cachedHashCode = 0;
		notifyListeners( key, null );
		return isCaseSensitive()
		    ? wrapped.remove( keySet().stream().filter( k -> KeyCaster.cast( k ).equalsWithCase( key ) ).findFirst().orElse( Key.EMPTY ) )
		    : wrapped.remove( key );
	}

	/**
	 * Copies all of the mappings from the specified map to this map
	 * (optional operation). It expects the specific key and object generics.
	 */
	@Override
	public void putAll( Map<? extends Key, ? extends Object> map ) {
		addAll( map );
	}

	/**
	 * Copies all of the mappings from the specified map to this map (optional operation).
	 * This method will automatically convert the keys to Key objects
	 *
	 * @param map
	 */
	public void addAll( Map<? extends Object, ? extends Object> map ) {
		map
		    .keySet()
		    .forEach( keyObj -> {
			    Key key;
			    if ( keyObj instanceof Key entryKey ) {
				    key = entryKey;
			    } else {
				    key = Key.of( keyObj.toString() );
			    }
			    putInternal( key, map.get( keyObj ) );
		    } );
	}

	/**
	 * Removes all of the mappings from this map (optional operation).
	 */
	@Override
	public void clear() {
		if ( listeners != null ) {
			keySet().forEach( key -> notifyListeners( key, null ) );
		}
		wrapped.clear();
		this.cachedHashCode = 0;
	}

	/**
	 * Returns a {@link Set} view of the keys contained in this map.
	 */
	@Override
	public Set<Key> keySet() {
		return wrapped.keySet();
	}

	/**
	 * Returns a {@link Collection} view of the values contained in this map.
	 */
	@Override
	public Collection<Object> values() {
		return wrapped.values().stream()
		    .map( this::unWrapNullInternal )
		    .collect( Collectors.toList() );
	}

	/**
	 * Returns a {@link Set} view of the mappings contained in this map.
	 */
	@Override
	@SuppressWarnings( "unchecked" )
	public Set<Entry<Key, Object>> entrySet() {
		Map.Entry<Key, Object>[]		snapshot	= wrapped.entrySet().toArray( new Map.Entry[ 0 ] );
		ArrayList<Entry<Key, Object>>	entries		= new ArrayList<>( snapshot.length );
		for ( Map.Entry<Key, Object> entry : snapshot ) {
			entries.add( new SimpleEntry<>( entry.getKey(), unWrapNullInternal( entry.getValue() ) ) );
		}
		return new ListBackedSet<>( entries );
	}

	/**
	 * Verifies equality with the rules of {@link Map#equals(Object)}: the other object is a struct or a map with the same keys,
	 * and each value is equal by {@link java.util.Objects#equals(Object, Object)}. A struct is compared with the map it wraps.
	 * <p>
	 * Two hash-backed structs are compared in one pass over this struct's entries after a size check, where
	 * {@link ConcurrentHashMap#equals(Object)} walks both maps and every bin of both tables. Other pairs (sorted, linked or weak
	 * structs, and wrappers of Java maps) compare their maps with {@link Map#equals(Object)}, which keeps the result symmetric and
	 * holds the lock of a synchronized map while it iterates.
	 *
	 * @param obj The object to compare
	 *
	 * @return Whether the objects are equal
	 */
	@Override
	public boolean equals( Object obj ) {
		if ( obj == this ) {
			return true;
		}
		if ( obj instanceof Struct other && isHashBacked( this.wrapped ) && isHashBacked( other.wrapped ) ) {
			return entriesEqual( other.wrapped );
		}
		return obj instanceof IStruct struct
		    ? wrapped.equals( struct.getWrapped() )
		    : wrapped.equals( obj );
	}

	/**
	 * Tells whether a backing map looks keys up by hash and can be iterated without a lock, so {@link #entriesEqual(Map)} gives the
	 * same answer as {@link Map#equals(Object)} in both directions.
	 *
	 * @param map The backing map of a struct
	 *
	 * @return True for a {@link HashMap} or a {@link ConcurrentHashMap}
	 */
	private static boolean isHashBacked( Map<?, ?> map ) {
		Class<?> type = map.getClass();
		return type == ConcurrentHashMap.class || type == HashMap.class;
	}

	/**
	 * Compares this struct's entries with a map, with the semantics of {@link java.util.AbstractMap#equals(Object)}.
	 *
	 * @param theirs The map to compare with
	 *
	 * @return True if both have the same size and every entry of this struct has an equal value under the same key in the map
	 */
	private boolean entriesEqual( Map<?, ?> theirs ) {
		if ( theirs == this.wrapped ) {
			return true;
		}
		if ( theirs == null || theirs.size() != this.wrapped.size() ) {
			return false;
		}
		for ( Map.Entry<Key, Object> entry : this.wrapped.entrySet() ) {
			Object	mine	= entry.getValue();
			Object	other	= theirs.get( entry.getKey() );
			if ( mine == other ) {
				// The same value, or no value here and none there: check that the key exists in the other map
				if ( other == null && !theirs.containsKey( entry.getKey() ) ) {
					return false;
				}
				continue;
			}
			if ( mine == null || !mine.equals( other ) ) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Struct Hashcode
	 */
	@Override
	public int hashCode() {
		return computeHashCode( IType.createIdentitySetForType() );
	}

	@Override
	public int computeHashCode( Set<IType> visited ) {
		if ( this.cacheableHashCode && this.cachedHashCode != 0 ) {
			return this.cachedHashCode;
		}
		if ( visited.contains( this ) ) {
			return 0;
		}
		visited.add( this );
		int result = 1;
		for ( Map.Entry<Key, Object> entry : wrapped.entrySet() ) {
			result = 31 * result + ( entry.getKey() == null ? 0 : entry.getKey().hashCode() );
			Object value = entry.getValue();
			if ( value instanceof IType ) {
				result = 31 * result + ( ( IType ) value ).computeHashCode( visited );
			} else {
				result = 31 * result + ( value == null ? 0 : value.hashCode() );
			}
		}
		if ( this.cacheableHashCode ) {
			this.cachedHashCode = result;
		}
		return result;
	}

	/**
	 * Convert the struct to a human-readable string, usually great for debugging
	 * Remember structs have no order except their internal hash code
	 *
	 * @return The string representation of the struct using the format {key=value, key=value}
	 */
	@Override
	public String toString() {
		return asString();
	}

	/**
	 * --------------------------------------------------------------------------
	 * IType Interface Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Represent as string, or throw exception if not possible
	 *
	 * @return The string representation
	 */
	@Override
	public String asString() {
		// Get the set of stringed structs for this thread, so it doesn't recurse forever
		Set<Integer>	stringed		= toStringObjects.get();
		Integer			thisHashCode	= System.identityHashCode( this );
		if ( !stringed.add( thisHashCode ) ) {
			// The target object has already been stringed in this thread, so return to prevent recursion
			return "<recursive reference " + thisHashCode + ">";
		}
		try {
			StringBuilder sb = new StringBuilder();
			sb.append( size() > 0 ? "{\n" : "{" );
			sb.append(
			    wrapped.entrySet().stream()
			        .map( entry -> {
				        String line = entry.getKey().getName() + " : ";
				        Object value = entry.getValue();
				        if ( value == null ) {
					        line += "[null]";
				        } else {
					        Class<?> clazz = value.getClass();
					        if ( clazz.isArray() ) {
						        value = Array.copyOf( value );
					        }

					        if ( value instanceof IType t ) {
						        line += t.asString();
					        } else if ( value instanceof String s ) {
						        line += "\"" + s.replace( "\"", "\\\"" ) + "\"";
					        } else {
						        line += value.toString();
					        }
				        }
				        return line;
			        } )
			        .map( line -> RegexBuilder.of( line, RegexBuilder.MULTILINE_START_OF_LINE ).replaceAllAndGet( "  " ) ) // Add an indent to the start of each line
			        .collect( java.util.stream.Collectors.joining( ",\n" ) )
			);
			sb.append( size() > 0 ? "\n}" : "}" );
			return sb.toString();
		} finally {
			stringed.remove( thisHashCode );
		}
	}

	/**
	 * Get the BoxLang type name for this type
	 *
	 * @return The BoxLang type name
	 */
	@Override
	public String getBoxTypeName() {
		if ( getType() != TYPES.DEFAULT ) {
			return "Struct<" + getType().getHumanReadableName() + ">";
		}
		return "Struct";
	}

	/**
	 * Get the BoxMetadata object for this struct
	 *
	 * @return The {@Link BoxMeta} object for this struct
	 */
	@Override
	public BoxMeta<?> getBoxMeta() {
		if ( this.$bx == null ) {
			this.$bx = new StructMeta( this );
		}
		return this.$bx;
	}

	/**
	 * Get the type of struct
	 *
	 * @return The type of struct according to the {@Link Type} enum
	 */
	public TYPES getType() {
		return type;
	}

	/**
	 * Returns a boolean as to whether the struct instance is case sensitive
	 */
	public Boolean isCaseSensitive() {
		return type.equals( TYPES.CASE_SENSITIVE ) || type.equals( TYPES.LINKED_CASE_SENSITIVE );
	}

	/**
	 * Returns a boolean as to whether this is a soft-referenced struct
	 */
	public Boolean isSoftReferenced() {
		return type.equals( TYPES.SOFT );
	}

	/**
	 * Helper to make the struct Unmodifiable
	 */
	public UnmodifiableStruct toUnmodifiable() {
		return new UnmodifiableStruct( this );
	}

	/**
	 * --------------------------------------------------------------------------
	 * IReferenceable Interface Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Assign a value to a key
	 *
	 * @param key   The key to assign
	 * @param value The value to assign
	 */
	@Override
	public Object assign( IBoxContext context, Key key, Object value ) {
		put( key, value );
		return value;
	}

	/**
	 * Dereference this object by a key and return the value, or throw exception
	 *
	 * @param key  The key to dereference
	 * @param safe Whether to throw an exception if the key is not found
	 *
	 * @return The requested object
	 */
	@Override
	public Object dereference( IBoxContext context, Key key, Boolean safe ) {
		// Special check for $bx
		if ( key.equals( BoxMeta.key ) ) {
			return getBoxMeta();
		}

		Object value = getRaw( key );
		if ( value == null && !safe ) {
			throw new KeyNotFoundException(
			    String.format( "The key [%s] was not found in the struct. Valid keys are (%s)", key.getName(), formatKeysForError( getKeysAsStrings() ) ), this
			);
		}
		return unWrapNullInternal( value );
	}

	/**
	 * Format keys for inclusion in error messages, truncating when the list is large.
	 *
	 * @param keys The key names to format
	 *
	 * @return A string representation of the key list with overflow marker when truncated
	 */
	public static String formatKeysForError( List<String> keys ) {
		if ( keys == null || keys.isEmpty() ) {
			return "[]";
		}

		if ( keys.size() <= KEYS_ERROR_DISPLAY_LIMIT ) {
			return keys.toString();
		}

		int				overflow	= keys.size() - KEYS_ERROR_DISPLAY_LIMIT;
		List<String>	displayKeys	= keys.subList( 0, KEYS_ERROR_DISPLAY_LIMIT );
		return displayKeys.toString() + " ... +" + overflow + " more";
	}

	/**
	 * Dereference this object by a key and invoke the result as an invokable (UDF, java method) using positional arguments
	 *
	 * @param name                The key to dereference
	 * @param positionalArguments The positional arguments to pass to the invokable
	 * @param safe                Whether to throw an exception if the key is not found
	 *
	 * @return The requested object
	 */
	public Object dereferenceAndInvoke( IBoxContext context, Key name, Object[] positionalArguments, Boolean safe ) {

		MemberDescriptor	memberDescriptor	= BoxRuntime.getInstance().getFunctionService().getMemberMethod( name, BoxLangType.STRUCT );

		Object				value				= get( name );
		if ( value != null ) {

			if ( value instanceof Function function ) {
				FunctionBoxContext fContext = Function.generateFunctionContext(
				    function,
				    context.getFunctionParentContext(),
				    name,
				    positionalArguments,
				    getFunctionContextThisClassForInvoke( context ),
				    getFunctionContextThisStaticClassForInvoke( context ),
				    getFunctionContextThisInterfaceForInvoke()
				);
				return function.invoke( fContext );
			} else if ( memberDescriptor == null && !DynamicInteropService.hasMethodNoCase( this.getClass(), name.getName() ) ) {
				throw new BoxRuntimeException(
				    "key '" + name.getName() + "' of type  '" + value.getClass().getName() + "'  is not a function " );
			}
		}

		if ( memberDescriptor != null ) {
			return memberDescriptor.invoke( context, this, positionalArguments );
		}

		return DynamicInteropService.invoke( context, this, name.getName(), safe, positionalArguments );
	}

	/**
	 * Dereference this object by a key and invoke the result as an invokable (UDF, java method)
	 *
	 * @param name           The name of the key to dereference, which becomes the method name
	 * @param namedArguments The arguments to pass to the invokable
	 * @param safe           If true, return null if the method is not found, otherwise throw an exception
	 *
	 * @return The requested return value or null
	 */
	public Object dereferenceAndInvoke( IBoxContext context, Key name, Map<Key, Object> namedArguments, Boolean safe ) {

		MemberDescriptor	memberDescriptor	= BoxRuntime.getInstance().getFunctionService().getMemberMethod( name, BoxLangType.STRUCT );

		Object				value				= get( name );
		if ( value != null ) {
			if ( value instanceof Function function ) {
				FunctionBoxContext fContext = Function.generateFunctionContext(
				    function,
				    context.getFunctionParentContext(),
				    name,
				    namedArguments,
				    getFunctionContextThisClassForInvoke( context ),
				    getFunctionContextThisStaticClassForInvoke( context ),
				    getFunctionContextThisInterfaceForInvoke()
				);
				return function.invoke( fContext );
			} else if ( memberDescriptor == null ) {
				throw new BoxRuntimeException(
				    "key '" + name.getName() + "' of type  '" + value.getClass().getName() + "'  is not a function "
				);
			}
		}
		if ( memberDescriptor != null ) {
			return memberDescriptor.invoke( context, this, namedArguments );
		}

		return DynamicInteropService.invoke( context, this, name.getName(), safe, namedArguments );
	}

	public IClassRunnable getFunctionContextThisClassForInvoke( IBoxContext context ) {
		if ( context instanceof ClassBoxContext cContext ) {
			return cContext.getThisClass();
		} else if ( context instanceof FunctionBoxContext fContext ) {
			return fContext.getThisClass();
		}
		return null;
	}

	public DynamicObject getFunctionContextThisStaticClassForInvoke( IBoxContext context ) {
		if ( context instanceof ClassBoxContext cContext ) {
			return DynamicObject.of( cContext.getThisClass().getClass() );
		} else if ( context instanceof FunctionBoxContext fContext ) {
			return fContext.getThisStaticClass();
		}
		return null;
	}

	public BoxInterface getFunctionContextThisInterfaceForInvoke() {
		return null;
	}

	/**
	 * Wrap null values in an instance of the NullValue class
	 *
	 * @param value The value to wrap
	 *
	 * @return The wrapped value
	 */
	public Object wrapNull( Object value ) {
		if ( value == null ) {
			return new NullValue();
		}
		return wrapAssignment( value );
	}

	/**
	 * Wraps the assignment value
	 *
	 * @param value The object to wrap ( or not )
	 */
	public Object wrapAssignment( Object value ) {
		return isSoftReferenced()
		    ? new SoftReference<Object>( value )
		    : value;
	}

	/**
	 * Get an array list of all the keys in the struct
	 *
	 * @return An array list of all the keys in the struct
	 */
	public List<Key> getKeys() {
		return keySet().stream().collect( java.util.stream.Collectors.toList() );
	}

	/**
	 * Get an array list of all the keys in the struct
	 *
	 * @return An array list of all the keys in the struct
	 */
	public List<String> getKeysAsStrings() {
		return keySet().stream().map( Key::getName ).collect( java.util.stream.Collectors.toList() );
	}

	/**
	 * Unwrap null values from the NullValue class
	 *
	 * @param value The value to unwrap
	 *
	 * @return The unwrapped value which can be null
	 */
	public static Object unWrapNull( Object value ) {
		if ( value instanceof NullValue ) {
			return null;
		}
		return value;
	}

	/**
	 * Unwrap null values from the NullValue class
	 *
	 * @param value The value to unwrap
	 *
	 * @return The unwrapped value which can be null
	 */
	protected Object unWrapNullInternal( Object value ) {
		if ( value instanceof NullValue ) {
			return null;
		}
		return isSoftReferenced() && value instanceof SoftReference sr ? sr.get() : value;
	}

	/**
	 * Get the wrapped map used in the implementation
	 */
	public Map<? extends Object, Object> getWrapped() {
		return wrapped;
	}

	/**
	 * Set whether hashcode is cachable. Only set to true if storing simple/immutable values
	 */
	public Struct setCacheableHashCode( boolean cachable ) {
		this.cacheableHashCode = cachable;
		return this;
	}

	/**
	 * --------------------------------------------------------------------------
	 * IListenable Interface Methods
	 * --------------------------------------------------------------------------
	 */

	@Override
	public IStruct registerChangeListener( IChangeListener<IStruct> listener ) {
		initListeners();
		listeners.put( IListenable.ALL_KEYS, listener );
		return this;
	}

	@Override
	public IStruct registerChangeListener( Key key, IChangeListener<IStruct> listener ) {
		initListeners();
		listeners.put( key, listener );
		return this;
	}

	@Override
	public IStruct removeChangeListener( Key key ) {
		initListeners();
		listeners.remove( key );
		return this;
	}

	private Object notifyListeners( Key key, Object value ) {
		if ( listeners == null ) {
			return value;
		}
		IChangeListener<IStruct> listener = listeners.get( key );
		if ( listener == null ) {
			listener = listeners.get( IListenable.ALL_KEYS );
		}
		if ( listener == null ) {
			return value;
		}
		return listener.notify( key, value, wrapped.get( key ), this );

	}

	private void initListeners() {
		if ( listeners == null ) {
			listeners = new ConcurrentHashMap<Key, IChangeListener<IStruct>>();
		}
	}

	/**
	 * A Set backed by a List that avoids hashCode computation on elements.
	 * Used for entrySet() to prevent expensive value hashCode calls.
	 */
	public static class ListBackedSet<E> extends AbstractSet<E> {

		private final List<E> list;

		public ListBackedSet( List<E> list ) {
			this.list = list;
		}

		@Override
		public Iterator<E> iterator() {
			return this.list.iterator();
		}

		@Override
		public int size() {
			return this.list.size();
		}
	}

}
