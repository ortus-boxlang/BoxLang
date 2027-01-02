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
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.bifs.MemberDescriptor;
import ortus.boxlang.runtime.context.ClassBoxContext;
import ortus.boxlang.runtime.context.FunctionBoxContext;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.RequestBoxContext;
import ortus.boxlang.runtime.interop.DynamicInteropService;
import ortus.boxlang.runtime.interop.DynamicObject;
import ortus.boxlang.runtime.runnables.BoxInterface;
import ortus.boxlang.runtime.runnables.IClassRunnable;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.types.exceptions.KeyNotFoundException;
import ortus.boxlang.runtime.types.exceptions.NoFieldException;
import ortus.boxlang.runtime.types.meta.BoxMeta;
import ortus.boxlang.runtime.types.meta.StructMeta;
import ortus.boxlang.runtime.types.util.TypeUtil;

/**
 * I present a Java object (or Class) as a Struct without copying it. Reading a single key touches only the
 * public field or no-argument getter that owns that key, so unrelated getters never run — for a
 * {@code DataSource}, {@code obj.hikariDataSource} does not borrow connections for every other getter.
 * Asking for the whole set of keys (keySet, values, entrySet, size, getWrapped, toString, ...) gathers the
 * complete view once; from then on every read answers from that view.
 * <p>
 * The keys are resolved once, in the constructor, from an up-front reflection scan that reads member
 * metadata only — no getter is invoked by the scan, and no reflection is repeated per lookup. Key
 * matching is case-insensitive, with one entry per key and the field preferred over a getter, which is the
 * shape Lucee uses (deduped, lowercased) rather than Adobe's duplicated mixed-case list.
 * <p>
 * A write assigns the matching public field or calls the matching {@code setXxx} — the two ways Adobe and
 * Lucee both write to a Java object. When neither exists the write is rejected with the key, the object and
 * the expected type; a key can never be invented, and keys cannot be removed, matching Adobe's
 * {@code UnsupportedOperationException} for {@code structDelete}.
 */
public class StructObjectWrapper implements IStruct, Serializable {

	/**
	 * Serializable
	 */
	private static final long				serialVersionUID	= 1L;

	/**
	 * Metadata object
	 */
	public transient BoxMeta<?>				$bx;

	/**
	 * The Java object, or the {@code Class<?>} whose static members are exposed
	 */
	private final Object					targetObject;

	/**
	 * True when the target is a {@code Class<?>} rather than an instance
	 */
	private final boolean					targetIsClass;

	/**
	 * True when this view is built for serialization, which hides static members and getters inherited from
	 * {@code Object}, {@code Enum} and {@code Class}, and stringifies Enum and Class values
	 */
	private final boolean					limited;

	/**
	 * The wrapped object's name for error messages, computed once from {@link TypeUtil#getObjectName}
	 */
	private final String					objectName;

	/**
	 * The fields this object exposes, keyed by lowercase name, built the first time a key is resolved
	 */
	private transient Map<String, Member>	fieldIndex;

	/**
	 * The getters and setters this object exposes, keyed by lowercase name, built only when a key is not a
	 * field or when every key is requested
	 */
	private transient Map<String, Member>	methodIndex;

	/**
	 * The complete view, built the first time all keys are requested
	 */
	private transient IStruct				gathered;

	/**
	 * Describes the members that back one key of the wrapped object. A key can expose a readable member, a
	 * writable member, or both; any of the three slots may be null.
	 *
	 * @param name           The key name as the member declares it, used to invoke the member
	 * @param field          The public field backing the key, or null
	 * @param getter         The public no-argument getter backing the key, or null
	 * @param setter         The public single-argument setter backing the key, or null
	 * @param fieldIsStatic  True when the field is static
	 * @param getterIsStatic True when the getter is static
	 * @param setterIsStatic True when the setter is static
	 * @param valueType      The type of the value for error messages: the field type when there is a field,
	 *                       otherwise the getter's return type or the setter's parameter type
	 * @param onClassObject  True when the member belongs to the Class object itself rather than to the class
	 *                       it represents, so it is read and written on the Class object
	 */
	private record Member(
	    String name,
	    Field field,
	    Method getter,
	    Method setter,
	    boolean fieldIsStatic,
	    boolean getterIsStatic,
	    boolean setterIsStatic,
	    Class<?> valueType,
	    boolean onClassObject ) {

		/**
		 * Whether this key can be read.
		 *
		 * @return True when a field or getter backs the key
		 */
		boolean isReadable() {
			return this.field != null || this.getter != null;
		}

		/**
		 * Whether this key can be written.
		 *
		 * @return True when a field or setter backs the key
		 */
		boolean isWritable() {
			return this.field != null || this.setter != null;
		}
	}

	/**
	 * Creates a struct view over a Java object or class. Nothing about the object is read and no context is
	 * retained: the field index is built on the first key lookup, the method index only when a key turns out
	 * not to be a field, and each operation uses the context its caller passes in (or the runtime context).
	 *
	 * @param targetObject The object, or the {@code Class<?>} whose static members are exposed
	 * @param limited      True to hide static members and getters declared on Object, Enum or Class, and to
	 *                     stringify Enum and Class values, matching the JSON serializer's view
	 */
	public StructObjectWrapper( Object targetObject, boolean limited ) {
		this.targetObject	= targetObject;
		this.targetIsClass	= targetObject instanceof Class<?>;
		this.limited		= limited;
		this.objectName		= TypeUtil.getObjectName( targetObject );
	}

	/**
	 * The class whose members are exposed: the target itself when it is a Class, otherwise the object's class.
	 *
	 * @return The class to read members from
	 */
	private Class<?> targetClass() {
		return this.targetIsClass ? ( Class<?> ) this.targetObject : this.targetObject.getClass();
	}

	/**
	 * Returns the field index, building it on first use. Only member metadata is read — no getter is invoked,
	 * so building an index has no side effects.
	 *
	 * @return The fields this object exposes, keyed by lowercase name
	 */
	private Map<String, Member> fieldIndex() {
		if ( this.fieldIndex == null ) {
			this.fieldIndex = resolveFields( targetClass(), this.targetIsClass, this.limited );
		}
		return this.fieldIndex;
	}

	/**
	 * Returns the getter and setter index, building it on first use. For a Class target the members of the
	 * Class object itself are merged in behind the represented class's own members, so keys like
	 * {{name}} and {{simpleName}} keep working on a Class value the way they always have.
	 *
	 * @return The getters and setters this object exposes, keyed by lowercase name
	 */
	private Map<String, Member> methodIndex() {
		if ( this.methodIndex == null ) {
			Map<String, Member> resolved = resolveMethods( targetClass(), this.targetIsClass, this.limited );
			if ( this.targetIsClass ) {
				resolveClassObjectMethods( this.limited ).forEach( resolved::putIfAbsent );
			}
			this.methodIndex = resolved;
		}
		return this.methodIndex;
	}

	/**
	 * Resolves the member that backs a key, preferring a field so that a field and a getter of the same name
	 * resolve to the field.
	 *
	 * @param key The key to resolve
	 *
	 * @return The member backing the key, or null when the object exposes no member for it
	 */
	private Member member( Key key ) {
		String	keyName	= key.getName().toLowerCase();
		Member	field	= fieldIndex().get( keyName );
		if ( field == null ) {
			return methodIndex().get( keyName );
		}
		// A Class target has no instance to read a non-static field from, so a getter of the same name wins,
		// which keeps the long-standing behavior of reading an instance property off a Class object
		if ( this.targetIsClass && !field.fieldIsStatic() ) {
			Member method = methodIndex().get( keyName );
			if ( method != null && method.getter() != null ) {
				return method;
			}
		}
		return field;
	}

	/**
	 * Returns every key name this object exposes, from both indexes. Used by the bulk view and by error
	 * messages, which need the full list.
	 *
	 * @return The key names, sorted
	 */
	private Set<String> memberNames() {
		Set<String> names = new TreeSet<>( fieldIndex().keySet() );
		names.addAll( methodIndex().keySet() );
		return names;
	}

	/**
	 * Scans the target class and maps every public field to a member. Only member metadata is read here — no
	 * getter is invoked, so building the index has no side effects.
	 *
	 * @param targetClass   The class to scan
	 * @param targetIsClass True when the target is a Class, so static fields are exposed
	 * @param limited       True to hide static fields
	 *
	 * @return The fields, keyed by lowercase name and ordered by name
	 */
	private static Map<String, Member> resolveFields( Class<?> targetClass, boolean targetIsClass, boolean limited ) {
		Map<String, Member> result = new TreeMap<>();

		// For a Class target the static fields are preferred, for an instance the instance fields
		for ( Field field : DynamicInteropService.getFields( targetClass ) ) {
			if ( !Modifier.isPublic( field.getModifiers() ) ) {
				continue;
			}
			boolean isStatic = Modifier.isStatic( field.getModifiers() );
			if ( isStatic && ( limited || !targetIsClass ) ) {
				continue;
			}
			String	key			= field.getName().toLowerCase();
			Member	existing	= result.get( key );
			if ( existing == null || ( !existing.fieldIsStatic() && isStatic ) ) {
				result.put( key, new Member( field.getName(), field, null, null, isStatic, false, false, field.getType(), false ) );
			}
		}

		return result;
	}

	/**
	 * Scans the target class and maps every public no-argument getter and single-argument setter to a member.
	 * Only member metadata is read here — no getter is invoked, so building the index has no side effects.
	 *
	 * @param targetClass   The class to scan
	 * @param targetIsClass True when the target is a Class, so static methods are exposed
	 * @param limited       True to hide static members and getters declared on Object, Enum and Class
	 *
	 * @return The getters and setters, keyed by lowercase name and ordered by name
	 */
	private static Map<String, Member> resolveMethods( Class<?> targetClass, boolean targetIsClass, boolean limited ) {
		Map<String, Member> result = new TreeMap<>();

		for ( Method method : DynamicInteropService.getMethodsAsStream( targetClass, true )
		    .filter( Method.class::isInstance )
		    .map( Method.class::cast )
		    .toList() ) {
			if ( !Modifier.isPublic( method.getModifiers() ) || method.getName().length() < 4 ) {
				continue;
			}
			String	name	= method.getName();
			boolean	isGet	= name.startsWith( "get" ) && method.getParameterCount() == 0;
			boolean	isSet	= name.startsWith( "set" ) && method.getParameterCount() == 1;
			if ( !isGet && !isSet ) {
				continue;
			}
			boolean isStatic = Modifier.isStatic( method.getModifiers() );
			if ( isStatic && ( limited || !targetIsClass ) ) {
				continue;
			}
			if ( limited && isGet && ( method.getDeclaringClass() == Object.class || method.getDeclaringClass() == Enum.class
			    || method.getDeclaringClass() == Class.class ) ) {
				continue;
			}
			String	key			= name.substring( 3 ).toLowerCase();
			Member	existing	= result.get( key );
			if ( isGet ) {
				if ( existing == null || ( !existing.getterIsStatic() && isStatic ) ) {
					result.put( key, new Member( name, null, method, null, false, isStatic, false, method.getReturnType(), false ) );
				}
			} else {
				if ( existing == null ) {
					result.put( key, new Member( name, null, null, method, false, false, isStatic, method.getParameterTypes()[ 0 ], false ) );
				} else if ( existing.setter() == null || ( !existing.setterIsStatic() && isStatic ) ) {
					result.put( key, new Member( existing.name(), existing.field(), existing.getter(), method, existing.fieldIsStatic(),
					    existing.getterIsStatic(), isStatic, existing.valueType(), false ) );
				}
			}
		}

		return result;
	}

	/**
	 * Scans the members of the Class object itself, which is what a Class value exposes beyond the static
	 * members of the class it represents: getName, getSimpleName, getPackage and so on. These are invoked on
	 * the Class object, not on the represented class.
	 *
	 * @param limited True to hide getters declared on Object, Enum and Class, which hides all of them
	 *
	 * @return The Class object's getters, keyed by lowercase name and ordered by name
	 */
	private static Map<String, Member> resolveClassObjectMethods( boolean limited ) {
		Map<String, Member> result = new TreeMap<>();

		for ( Method method : DynamicInteropService.getMethodsAsStream( Class.class, true )
		    .filter( Method.class::isInstance )
		    .map( Method.class::cast )
		    .toList() ) {
			if ( !Modifier.isPublic( method.getModifiers() ) || Modifier.isStatic( method.getModifiers() ) || method.getName().length() < 4 ) {
				continue;
			}
			String	name	= method.getName();
			boolean	isGet	= name.startsWith( "get" ) && method.getParameterCount() == 0;
			if ( !isGet ) {
				continue;
			}
			if ( limited && ( method.getDeclaringClass() == Object.class || method.getDeclaringClass() == Enum.class
			    || method.getDeclaringClass() == Class.class ) ) {
				continue;
			}
			String key = name.substring( 3 ).toLowerCase();
			result.putIfAbsent( key, new Member( name, null, method, null, false, false, false, method.getReturnType(), true ) );
		}

		return result;
	}

	/**
	 * Resolves the context to invoke a member with. The wrapper never retains a context, so a caller context
	 * is used when one is passed in, otherwise the current thread's request context, and the runtime context
	 * only when the thread has none.
	 *
	 * @param context The context supplied by the caller, or null
	 *
	 * @return The context to invoke members with
	 */
	private static IBoxContext contextOrDefault( IBoxContext context ) {
		if ( context != null ) {
			return context;
		}
		return RequestBoxContext.getCurrent( BoxRuntime.getInstance().getRuntimeContext() );
	}

	/**
	 * Gathers every key of the object into a struct, once, by reading the same members a single-key access
	 * would. Later reads answer from this view, so a getter never runs twice and the bulk view always agrees
	 * with the single-key view (the field wins over a getter of the same name). A member that errors out is
	 * skipped, as StructUtil.objectToStruct does.
	 *
	 * @return The gathered struct
	 */
	private IStruct gather() {
		if ( this.gathered == null ) {
			IStruct result = new Struct();
			for ( String keyName : memberNames() ) {
				Member member = member( Key.of( keyName ) );
				if ( member == null || !member.isReadable() ) {
					continue;
				}
				try {
					ortus.boxlang.runtime.dynamic.Attempt<Object> value = readMember( Key.of( keyName ), null );
					if ( value.isPresent() ) {
						result.put( keyName, value.get() );
					}
				} catch ( Exception e ) {
					// Ignore members that error out, matching objectToStruct
				}
			}
			this.gathered = result;
		}
		return this.gathered;
	}

	/**
	 * Reads a key, touching only the member that owns it.
	 *
	 * @param key     The key to read
	 * @param context The context to invoke a getter with, or null to use the wrapper's context
	 *
	 * @return An attempt that is present (holding a {@link NullValue} when the value is null) when the key
	 *         exists, or empty when it does not
	 *
	 * @throws RuntimeException If the getter or field read throws; an explicit key access surfaces failures
	 */
	private ortus.boxlang.runtime.dynamic.Attempt<Object> readMember( Key key, IBoxContext context ) {
		if ( this.gathered != null ) {
			return this.gathered.containsKey( key )
			    ? ortus.boxlang.runtime.dynamic.Attempt.of( this.gathered.getRaw( key ) )
			    : ortus.boxlang.runtime.dynamic.Attempt.empty();
		}

		Member member = member( key );
		if ( member == null || !member.isReadable() ) {
			return ortus.boxlang.runtime.dynamic.Attempt.empty();
		}

		Object value;
		// Prefer the field for an instance target and the getter for a Class target, matching both the
		// struct shape CFML users expect and the existing static-member precedence for classes
		if ( member.field() != null && !this.targetIsClass ) {
			value = readFieldValue( member );
		} else if ( member.getter() != null ) {
			value = invokeGetter( member, context );
		} else {
			value = readFieldValue( member );
		}
		return ortus.boxlang.runtime.dynamic.Attempt.of( this.limited ? coerce( value ) : value );
	}

	/**
	 * Reads the value of the field backing a key.
	 *
	 * @param member The member to read
	 *
	 * @return The field value, or a {@link NullValue} when it is null
	 */
	private Object readFieldValue( Member member ) {
		Object value = DynamicInteropService.getField(
		    this.targetIsClass ? ( Class<?> ) this.targetObject : this.targetObject.getClass(),
		    this.targetIsClass ? null : this.targetObject,
		    member.field().getName()
		).orElse( null );
		return value == null ? new NullValue() : value;
	}

	/**
	 * Returns a dynamic object over the wrapped target: over the represented class when the target is a
	 * Class, otherwise over the instance. Wrapping the Class object itself would look for members on
	 * java.lang.Class instead of on the class it represents, which breaks static getters and setters.
	 *
	 * @return The dynamic object to invoke members through
	 */
	private DynamicObject dynamicObject() {
		return this.targetIsClass ? DynamicObject.of( ( Class<?> ) this.targetObject ) : DynamicObject.of( this.targetObject );
	}

	/**
	 * Invokes the no-argument getter backing a key.
	 *
	 * @param member  The member to read
	 * @param context The context to invoke with
	 *
	 * @return The getter's value, or a {@link NullValue} when it returns null
	 */
	private Object invokeGetter( Member member, IBoxContext context ) {
		IBoxContext	ctx			= contextOrDefault( context );
		Object		value;
		if ( member.onClassObject() ) {
			// A Class object member, such as getName(), is an instance method on the Class value itself
			value = DynamicObject.of( this.targetObject ).invoke( ctx, member.getter().getName() );
		} else if ( member.getterIsStatic() ) {
			value = dynamicObject().invokeStatic( ctx, member.getter().getName() );
		} else {
			value = dynamicObject().invoke( ctx, member.getter().getName() );
		}
		return value == null ? new NullValue() : value;
	}

	/**
	 * Applies the limited representation: Enum to its name and Class to a string.
	 *
	 * @param value The value to coerce
	 *
	 * @return The coerced value
	 */
	private Object coerce( Object value ) {
		if ( value instanceof Enum<?> e ) {
			return e.name();
		}
		if ( value instanceof Class<?> c ) {
			return "class " + c.getName();
		}
		return value;
	}

	/**
	 * Writes a key by assigning the matching field, or by calling the matching setter when there is no field.
	 *
	 * @param key     The key to write
	 * @param value   The value to write
	 * @param context The context to use for the write
	 *
	 * @throws NoFieldException    If the object exposes no member for the key
	 * @throws BoxRuntimeException If the key is readable but has no field or setter, or the value does not fit
	 */
	private void writeMember( Key key, Object value, IBoxContext context ) {
		IBoxContext	ctx		= contextOrDefault( context );
		Member		member	= member( key );

		if ( member == null ) {
			throw new NoFieldException(
			    String.format( "No such field or setter [%s] found on [%s]. The available keys are [%s]",
			        key.getName(), this.objectName, String.join( ", ", memberNames() ) )
			);
		}
		if ( !member.isWritable() ) {
			throw new BoxRuntimeException(
			    String.format( "The key [%s] on [%s] is read only. It has a getter, but no field or setter to write it with.",
			        key.getName(), this.objectName )
			);
		}

		if ( member.field() != null ) {
			try {
				DynamicInteropService.setField(
				    this.targetIsClass ? ( Class<?> ) this.targetObject : this.targetObject.getClass(),
				    this.targetIsClass ? null : this.targetObject,
				    member.field(),
				    value
				);
			} catch ( Exception e ) {
				throw new BoxRuntimeException(
				    String.format( "Cannot assign [%s] to the field [%s] of [%s]. The field expects [%s]. %s",
				        value == null ? "null" : TypeUtil.getObjectName( value ), member.field().getName(),
				        this.objectName, member.field().getType().getName(), e.getMessage() ),
				    e
				);
			}
			return;
		}

		Class<?>	expectedType	= member.setter().getParameterTypes()[ 0 ];
		Object		coercedValue;
		try {
			coercedValue = DynamicInteropService.coerceValue( ctx, value, expectedType );
		} catch ( Exception e ) {
			throw new BoxRuntimeException(
			    String.format( "Cannot assign [%s] to the setter [%s] of [%s]. The setter expects [%s]. %s",
			        value == null ? "null" : TypeUtil.getObjectName( value ), member.setter().getName(),
			        this.objectName, expectedType.getName(), e.getMessage() ),
			    e
			);
		}

		DynamicObject dynObject = member.onClassObject() ? DynamicObject.of( this.targetObject ) : dynamicObject();
		try {
			if ( member.setterIsStatic() ) {
				dynObject.invokeStatic( ctx, member.setter().getName(), coercedValue );
			} else {
				dynObject.invoke( ctx, member.setter().getName(), coercedValue );
			}
		} catch ( Exception e ) {
			throw new BoxRuntimeException(
			    String.format( "Cannot assign [%s] to the setter [%s] of [%s]. The setter expects [%s]. %s",
			        value == null ? "null" : TypeUtil.getObjectName( value ), member.setter().getName(),
			        this.objectName, expectedType.getName(), e.getMessage() ),
			    e
			);
		}
	}

	/**
	 * Builds the exception used when a key cannot be removed.
	 *
	 * @param operation The operation that was attempted
	 *
	 * @return The exception to throw
	 */
	private BoxRuntimeException cannotRemove( String operation ) {
		return new BoxRuntimeException(
		    String.format( "Cannot [%s] on [%s]: properties cannot be removed from a Java object.", operation, this.objectName )
		);
	}

	/**
	 * --------------------------------------------------------------------------
	 * Single key access
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Returns true when the object exposes a member for this key. No getter is invoked.
	 *
	 * @param key The key to test
	 *
	 * @return True if the key exists
	 */
	@Override
	public boolean containsKey( Key key ) {
		return member( key ) != null || ( this.gathered != null && this.gathered.containsKey( key ) );
	}

	/**
	 * Returns true when the object exposes a member for this key. No getter is invoked.
	 *
	 * @param key The string key to test
	 *
	 * @return True if the key exists
	 */
	@Override
	public boolean containsKey( String key ) {
		return containsKey( Key.of( key ) );
	}

	/**
	 * Returns true when the object exposes a member for this key. No getter is invoked.
	 *
	 * @param key The key to test
	 *
	 * @return True if the key exists
	 */
	@Override
	public boolean containsKey( Object key ) {
		if ( key instanceof Key keyKey ) {
			return containsKey( keyKey );
		}
		if ( key instanceof String stringKey ) {
			return containsKey( stringKey );
		}
		return containsKey( Key.of( String.valueOf( key ) ) );
	}

	/**
	 * Returns the value for a key, reading only that key's member. Null values come back as null.
	 *
	 * @param key The key to read
	 *
	 * @return The value, or null when the key does not exist or holds null
	 */
	public Object get( Key key ) {
		ortus.boxlang.runtime.dynamic.Attempt<Object> value = readMember( key, null );
		return value.isPresent() ? Struct.unWrapNull( value.get() ) : null;
	}

	/**
	 * Returns the value for a key, reading only that key's member.
	 *
	 * @param key The key to read
	 *
	 * @return The value, or null when the key does not exist or holds null
	 */
	@Override
	public Object get( String key ) {
		return get( Key.of( key ) );
	}

	/**
	 * Returns the value for a key, reading only that key's member.
	 *
	 * @param key The key to read
	 *
	 * @return The value, or null when the key does not exist or holds null
	 */
	@Override
	public Object get( Object key ) {
		if ( key instanceof Key keyKey ) {
			return get( keyKey );
		}
		if ( key instanceof String stringKey ) {
			return get( stringKey );
		}
		return get( Key.of( String.valueOf( key ) ) );
	}

	/**
	 * Returns the value for a key, or the default value when the key is absent.
	 *
	 * @param key          The key to read
	 * @param defaultValue The value to return when the key is absent
	 *
	 * @return The value, or the default value when the key is absent
	 */
	public Object getOrDefault( Key key, Object defaultValue ) {
		ortus.boxlang.runtime.dynamic.Attempt<Object> value = readMember( key, null );
		return value.isPresent() ? Struct.unWrapNull( value.get() ) : defaultValue;
	}

	/**
	 * Returns the value for a string key, or the default value when the key is absent.
	 *
	 * @param key          The key to read
	 * @param defaultValue The value to return when the key is absent
	 *
	 * @return The value, or the default value when the key is absent
	 */
	public Object getOrDefault( String key, Object defaultValue ) {
		return getOrDefault( Key.of( key ), defaultValue );
	}

	/**
	 * Returns the value for a key with nulls left wrapped in a {@link NullValue}.
	 *
	 * @param key The key to read
	 *
	 * @return The value, a {@link NullValue} when the key holds null, or null when the key does not exist
	 */
	public Object getRaw( Key key ) {
		ortus.boxlang.runtime.dynamic.Attempt<Object> value = readMember( key, null );
		return value.isPresent() ? value.get() : null;
	}

	/**
	 * Dereferences a key, reading only that key's member.
	 *
	 * @param context The context we are executing inside of
	 * @param key     The key to dereference
	 * @param safe    Whether to return null instead of throwing when the key is absent
	 *
	 * @throws KeyNotFoundException If the key is absent and safe is false
	 *
	 * @return The requested value, or null when absent and safe
	 */
	@Override
	public Object dereference( IBoxContext context, Key key, Boolean safe ) {
		if ( key.equals( BoxMeta.key ) ) {
			return getBoxMeta();
		}

		ortus.boxlang.runtime.dynamic.Attempt<Object> value = readMember( key, context );
		if ( value.isPresent() ) {
			return Struct.unWrapNull( value.get() );
		}
		if ( safe ) {
			return null;
		}
		throw new KeyNotFoundException(
		    String.format( "The key [%s] was not found in [%s]. The allowed keys are [%s]", key.getName(), this.objectName,
		        String.join( ", ", memberNames() ) ),
		    this
		);
	}

	/**
	 * --------------------------------------------------------------------------
	 * Writes
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Writes a key by assigning the matching field, or by calling the matching setter when there is no field.
	 *
	 * @param key   The key to write
	 * @param value The value to write
	 *
	 * @return The previous value of the key, or null when it had none
	 */
	@Override
	public Object put( Key key, Object value ) {
		Object previous = get( key );
		writeMember( key, value, null );
		if ( this.gathered != null ) {
			this.gathered.put( key, value );
		}
		return previous;
	}

	/**
	 * Writes a key by assigning the matching field, or by calling the matching setter when there is no field.
	 *
	 * @param key   The key to write
	 * @param value The value to write
	 *
	 * @return The previous value of the key, or null when it had none
	 */
	@Override
	public Object put( String key, Object value ) {
		return put( Key.of( key ), value );
	}

	/**
	 * Writes a key only when it is absent.
	 *
	 * @param key   The key to write
	 * @param value The value to write
	 *
	 * @return The existing value when the key was present, otherwise null
	 */
	@Override
	public Object putIfAbsent( Key key, Object value ) {
		if ( containsKey( key ) ) {
			return get( key );
		}
		put( key, value );
		return null;
	}

	/**
	 * Writes a key only when it is absent.
	 *
	 * @param key   The key to write
	 * @param value The value to write
	 *
	 * @return The existing value when the key was present, otherwise null
	 */
	public Object putIfAbsent( String key, Object value ) {
		return putIfAbsent( Key.of( key ), value );
	}

	/**
	 * Copies every entry of the given map onto the object.
	 *
	 * @param map The entries to write
	 */
	@Override
	public void putAll( Map<? extends Key, ? extends Object> map ) {
		map.forEach( this::put );
	}

	/**
	 * Copies every entry of the given map onto the object, converting each key to a {@link Key}.
	 *
	 * @param map The entries to write
	 */
	public void addAll( Map<? extends Object, ? extends Object> map ) {
		map.keySet().forEach( keyObj -> put( keyObj instanceof Key key ? key : Key.of( String.valueOf( keyObj ) ), map.get( keyObj ) ) );
	}

	/**
	 * Assigns a value to a key on the Java object.
	 *
	 * @param context The context we are executing inside of
	 * @param key     The key to assign
	 * @param value   The value to assign
	 *
	 * @return The value that was assigned
	 */
	@Override
	public Object assign( IBoxContext context, Key key, Object value ) {
		writeMember( key, value, context );
		if ( this.gathered != null ) {
			this.gathered.put( key, value );
		}
		return value;
	}

	/**
	 * Removes a key. Java object members cannot be removed, so this is rejected.
	 *
	 * @param key The key to remove
	 *
	 * @throws BoxRuntimeException Always; members cannot be removed from a Java object
	 *
	 * @return Never returns
	 */
	@Override
	public Object remove( Object key ) {
		throw cannotRemove( "remove the key [" + key + "]" );
	}

	/**
	 * Removes a key. Java object members cannot be removed, so this is rejected.
	 *
	 * @param key The key to remove
	 *
	 * @throws BoxRuntimeException Always; members cannot be removed from a Java object
	 *
	 * @return Never returns
	 */
	public Object remove( String key ) {
		throw cannotRemove( "remove the key [" + key + "]" );
	}

	/**
	 * Removes a key. Java object members cannot be removed, so this is rejected.
	 *
	 * @param key The key to remove
	 *
	 * @throws BoxRuntimeException Always; members cannot be removed from a Java object
	 *
	 * @return Never returns
	 */
	public Object remove( Key key ) {
		throw cannotRemove( "remove the key [" + key.getName() + "]" );
	}

	/**
	 * Removes every key. Java object members cannot be removed, so this is rejected.
	 *
	 * @throws BoxRuntimeException Always; members cannot be removed from a Java object
	 */
	@Override
	public void clear() {
		throw cannotRemove( "clear" );
	}

	/**
	 * --------------------------------------------------------------------------
	 * Bulk access
	 * Every method here gathers the complete view of the object.
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Returns the number of keys on the object.
	 *
	 * @return The number of keys
	 */
	@Override
	public int size() {
		return gather().size();
	}

	/**
	 * Returns true when the object exposes no keys.
	 *
	 * @return True when no keys are exposed
	 */
	@Override
	public boolean isEmpty() {
		return gather().isEmpty();
	}

	/**
	 * Returns true when any key holds the given value.
	 *
	 * @param value The value to test
	 *
	 * @return True when some key holds the value
	 */
	@Override
	public boolean containsValue( Object value ) {
		return gather().containsValue( value );
	}

	/**
	 * Returns every key on the object.
	 *
	 * @return The keys
	 */
	@Override
	public Set<Key> keySet() {
		return gather().keySet();
	}

	/**
	 * Returns every value on the object.
	 *
	 * @return The values
	 */
	@Override
	public Collection<Object> values() {
		return gather().values();
	}

	/**
	 * Returns every entry on the object.
	 *
	 * @return The entries
	 */
	@Override
	public Set<Entry<Key, Object>> entrySet() {
		return gather().entrySet();
	}

	/**
	 * Returns every key as a list.
	 *
	 * @return The keys
	 */
	public List<Key> getKeys() {
		return keySet().stream().collect( Collectors.toList() );
	}

	/**
	 * Returns every key name as a list.
	 *
	 * @return The key names
	 */
	public List<String> getKeysAsStrings() {
		return keySet().stream().map( key -> key.getName() ).collect( Collectors.toList() );
	}

	/**
	 * Returns the gathered struct behind this view.
	 *
	 * @return The gathered struct
	 */
	public Map<? extends Object, Object> getWrapped() {
		return gather().getWrapped();
	}

	/**
	 * Returns the struct type of the gathered view.
	 *
	 * @return The struct type
	 */
	public TYPES getType() {
		return gather().getType();
	}

	/**
	 * Returns whether this view is case sensitive. It follows default struct semantics.
	 *
	 * @return Always false; keys are matched case-insensitively
	 */
	public Boolean isCaseSensitive() {
		return false;
	}

	/**
	 * Returns whether this view is soft referenced.
	 *
	 * @return Always false; the view holds a strong reference to the object
	 */
	public Boolean isSoftReferenced() {
		return false;
	}

	/**
	 * Returns the metadata for this struct view.
	 *
	 * @return The {@link BoxMeta} for this struct
	 */
	public BoxMeta<?> getBoxMeta() {
		if ( this.$bx == null ) {
			this.$bx = new StructMeta( this );
		}
		return this.$bx;
	}

	/**
	 * {@inheritDoc}
	 *
	 * @param visited The set of types already visited, used to break cycles
	 *
	 * @return The hash code of the gathered view
	 */
	@Override
	public int computeHashCode( Set<IType> visited ) {
		return gather().computeHashCode( visited );
	}

	/**
	 * Compares this view with another object using the gathered view.
	 *
	 * @param obj The object to compare with
	 *
	 * @return True when the gathered view equals the other object
	 */
	@Override
	public boolean equals( Object obj ) {
		if ( obj == this ) {
			return true;
		}
		if ( obj instanceof StructObjectWrapper other ) {
			return gather().equals( other.gather() );
		}
		return gather().equals( obj );
	}

	/**
	 * Hashes the gathered view.
	 *
	 * @return The hash code of the gathered view
	 */
	@Override
	public int hashCode() {
		return gather().hashCode();
	}

	/**
	 * Renders the gathered view as a string.
	 *
	 * @return The string form of the gathered view
	 */
	@Override
	public String toString() {
		return gather().toString();
	}

	/**
	 * Renders the gathered view as a string.
	 *
	 * @return The string form of the gathered view
	 */
	@Override
	public String asString() {
		return gather().asString();
	}

	/**
	 * --------------------------------------------------------------------------
	 * Member functions
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Invokes a member function or a function stored under the key.
	 *
	 * @param context             The context we are executing inside of
	 * @param name                The key to dereference, which becomes the method name
	 * @param positionalArguments The positional arguments to pass
	 * @param safe                Whether to return null instead of throwing when the method is absent
	 *
	 * @throws BoxRuntimeException When the key holds a value that is not a function
	 *
	 * @return The result of the invocation, or null
	 */
	@Override
	public Object dereferenceAndInvoke( IBoxContext context, Key name, Object[] positionalArguments, Boolean safe ) {
		return invokeOnView( context, name, safe, positionalArguments, null );
	}

	/**
	 * Invokes a member function or a function stored under the key.
	 *
	 * @param context        The context we are executing inside of
	 * @param name           The key to dereference, which becomes the method name
	 * @param namedArguments The named arguments to pass
	 * @param safe           Whether to return null instead of throwing when the method is absent
	 *
	 * @throws BoxRuntimeException When the key holds a value that is not a function
	 *
	 * @return The result of the invocation, or null
	 */
	@Override
	public Object dereferenceAndInvoke( IBoxContext context, Key name, Map<Key, Object> namedArguments, Boolean safe ) {
		return invokeOnView( context, name, safe, null, namedArguments );
	}

	/**
	 * Shared implementation of both dereferenceAndInvoke overloads.
	 *
	 * @param context             The context we are executing inside of
	 * @param name                The key to dereference, which becomes the method name
	 * @param safe                Whether to return null instead of throwing when the method is absent
	 * @param positionalArguments The positional arguments, or null for the named-argument overload
	 * @param namedArguments      The named arguments, or null for the positional-argument overload
	 *
	 * @throws BoxRuntimeException When the key holds a value that is not a function
	 *
	 * @return The result of the invocation, or null
	 */
	private Object invokeOnView( IBoxContext context, Key name, Boolean safe, Object[] positionalArguments, Map<Key, Object> namedArguments ) {
		MemberDescriptor	memberDescriptor	= BoxRuntime.getInstance().getFunctionService().getMemberMethod( name, BoxLangType.STRUCT );
		Object				value				= get( name );

		if ( value != null ) {
			if ( value instanceof Function function ) {
				FunctionBoxContext fContext = positionalArguments != null
				    ? Function.generateFunctionContext(
				        function,
				        context.getFunctionParentContext(),
				        name,
				        positionalArguments,
				        getFunctionContextThisClassForInvoke( context ),
				        getFunctionContextThisStaticClassForInvoke( context ),
				        getFunctionContextThisInterfaceForInvoke()
				    )
				    : Function.generateFunctionContext(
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
			return positionalArguments != null
			    ? memberDescriptor.invoke( context, this, positionalArguments )
			    : memberDescriptor.invoke( context, this, namedArguments );
		}

		return positionalArguments != null
		    ? DynamicInteropService.invoke( context, this, name.getName(), safe, positionalArguments )
		    : DynamicInteropService.invoke( context, this, name.getName(), safe, namedArguments );
	}

	/**
	 * Resolves the Box class to use as "this" when invoking a function stored in this view.
	 *
	 * @param context The context we are executing inside of
	 *
	 * @return The class, or null when there is none
	 */
	public IClassRunnable getFunctionContextThisClassForInvoke( IBoxContext context ) {
		if ( context instanceof ClassBoxContext cContext ) {
			return cContext.getThisClass();
		} else if ( context instanceof FunctionBoxContext fContext ) {
			return fContext.getThisClass();
		}
		return null;
	}

	/**
	 * Resolves the static class to use when invoking a function stored in this view.
	 *
	 * @param context The context we are executing inside of
	 *
	 * @return The static class, or null when there is none
	 */
	public DynamicObject getFunctionContextThisStaticClassForInvoke( IBoxContext context ) {
		if ( context instanceof ClassBoxContext cContext ) {
			return DynamicObject.of( cContext.getThisClass().getClass() );
		} else if ( context instanceof FunctionBoxContext fContext ) {
			return fContext.getThisStaticClass();
		}
		return null;
	}

	/**
	 * Resolves the interface to use when invoking a function stored in this view.
	 *
	 * @return Always null; the wrapped object is not a Box interface
	 */
	public BoxInterface getFunctionContextThisInterfaceForInvoke() {
		return null;
	}
}
