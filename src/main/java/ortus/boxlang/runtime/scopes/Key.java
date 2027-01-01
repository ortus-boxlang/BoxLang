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
package ortus.boxlang.runtime.scopes;

import java.io.Serializable;
import java.util.Arrays;

import ortus.boxlang.runtime.interop.DynamicObject;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

/**
 * Represents a case-insenstive key, while retaining the original case too.
 * Implements the Serializable interface in case duplication is requested within
 * a native HashMap or ArrayList
 */
public class Key implements Comparable<Key>, Serializable {

	// Static instances of common keys
	public static final IntKey	_0			= Key.of( 0 );
	public static final IntKey	_1			= Key.of( 1 );
	public static final IntKey	_2			= Key.of( 2 );
	public static final IntKey	_3			= Key.of( 3 );
	public static final IntKey	_4			= Key.of( 4 );
	public static final IntKey	_5			= Key.of( 5 );
	public static final IntKey	_6			= Key.of( 6 );
	public static final IntKey	_7			= Key.of( 7 );
	public static final IntKey	_8			= Key.of( 8 );
	public static final IntKey	_9			= Key.of( 9 );
	public static final IntKey	_10			= Key.of( 10 );
	public static final IntKey	_11			= Key.of( 11 );
	public static final IntKey	_12			= Key.of( 12 );
	public static final IntKey	_13			= Key.of( 13 );
	public static final IntKey	_14			= Key.of( 14 );
	public static final IntKey	_15			= Key.of( 15 );
	public static final IntKey	_16			= Key.of( 16 );
	public static final IntKey	_17			= Key.of( 17 );
	public static final IntKey	_18			= Key.of( 18 );
	public static final IntKey	_19			= Key.of( 19 );
	public static final IntKey	_20			= Key.of( 20 );
	public static final IntKey	_21			= Key.of( 21 );
	public static final IntKey	_22			= Key.of( 22 );
	public static final IntKey	_23			= Key.of( 23 );
	public static final IntKey	_24			= Key.of( 24 );
	public static final IntKey	_25			= Key.of( 25 );
	public static final IntKey	_26			= Key.of( 26 );
	public static final IntKey	_27			= Key.of( 27 );
	public static final IntKey	_28			= Key.of( 28 );
	public static final IntKey	_29			= Key.of( 29 );
	public static final IntKey	_30			= Key.of( 30 );
	public static final IntKey	_31			= Key.of( 31 );
	public static final IntKey	_32			= Key.of( 32 );
	public static final IntKey	_33			= Key.of( 33 );
	public static final IntKey	_34			= Key.of( 34 );
	public static final IntKey	_35			= Key.of( 35 );
	public static final IntKey	_36			= Key.of( 36 );
	public static final IntKey	_37			= Key.of( 37 );
	public static final IntKey	_38			= Key.of( 38 );
	public static final IntKey	_39			= Key.of( 39 );
	public static final IntKey	_40			= Key.of( 40 );
	public static final IntKey	_41			= Key.of( 41 );
	public static final IntKey	_42			= Key.of( 42 );
	public static final IntKey	_43			= Key.of( 43 );
	public static final IntKey	_44			= Key.of( 44 );
	public static final IntKey	_45			= Key.of( 45 );
	public static final IntKey	_46			= Key.of( 46 );
	public static final IntKey	_47			= Key.of( 47 );
	public static final IntKey	_48			= Key.of( 48 );
	public static final IntKey	_49			= Key.of( 49 );
	public static final IntKey	_50			= Key.of( 50 );
	public static final IntKey	_51			= Key.of( 51 );
	public static final IntKey	_52			= Key.of( 52 );
	public static final IntKey	_53			= Key.of( 53 );
	public static final IntKey	_54			= Key.of( 54 );
	public static final IntKey	_55			= Key.of( 55 );
	public static final IntKey	_56			= Key.of( 56 );
	public static final IntKey	_57			= Key.of( 57 );
	public static final IntKey	_58			= Key.of( 58 );
	public static final IntKey	_59			= Key.of( 59 );
	public static final IntKey	_60			= Key.of( 60 );
	public static final IntKey	_61			= Key.of( 61 );
	public static final IntKey	_62			= Key.of( 62 );
	public static final IntKey	_63			= Key.of( 63 );
	public static final IntKey	_64			= Key.of( 64 );
	public static final IntKey	_65			= Key.of( 65 );
	public static final IntKey	_66			= Key.of( 66 );
	public static final IntKey	_67			= Key.of( 67 );
	public static final IntKey	_68			= Key.of( 68 );
	public static final IntKey	_69			= Key.of( 69 );
	public static final IntKey	_70			= Key.of( 70 );
	public static final IntKey	_71			= Key.of( 71 );
	public static final IntKey	_72			= Key.of( 72 );
	public static final IntKey	_73			= Key.of( 73 );
	public static final IntKey	_74			= Key.of( 74 );
	public static final IntKey	_75			= Key.of( 75 );
	public static final IntKey	_76			= Key.of( 76 );
	public static final IntKey	_77			= Key.of( 77 );
	public static final IntKey	_78			= Key.of( 78 );
	public static final IntKey	_79			= Key.of( 79 );
	public static final IntKey	_80			= Key.of( 80 );
	public static final IntKey	_81			= Key.of( 81 );
	public static final IntKey	_82			= Key.of( 82 );
	public static final IntKey	_83			= Key.of( 83 );
	public static final IntKey	_84			= Key.of( 84 );
	public static final IntKey	_85			= Key.of( 85 );
	public static final IntKey	_86			= Key.of( 86 );
	public static final IntKey	_87			= Key.of( 87 );
	public static final IntKey	_88			= Key.of( 88 );
	public static final IntKey	_89			= Key.of( 89 );
	public static final IntKey	_90			= Key.of( 90 );
	public static final IntKey	_91			= Key.of( 91 );
	public static final IntKey	_92			= Key.of( 92 );
	public static final IntKey	_93			= Key.of( 93 );
	public static final IntKey	_94			= Key.of( 94 );
	public static final IntKey	_95			= Key.of( 95 );
	public static final IntKey	_96			= Key.of( 96 );
	public static final IntKey	_97			= Key.of( 97 );
	public static final IntKey	_98			= Key.of( 98 );
	public static final IntKey	_99			= Key.of( 99 );
	public static final IntKey	_100		= Key.of( 100 );
	public static final IntKey	_101		= Key.of( 101 );
	public static final IntKey	_102		= Key.of( 102 );
	public static final IntKey	_103		= Key.of( 103 );
	public static final IntKey	_104		= Key.of( 104 );
	public static final IntKey	_105		= Key.of( 105 );
	public static final IntKey	_106		= Key.of( 106 );
	public static final IntKey	_107		= Key.of( 107 );
	public static final IntKey	_108		= Key.of( 108 );
	public static final IntKey	_109		= Key.of( 109 );
	public static final IntKey	_110		= Key.of( 110 );
	public static final IntKey	_111		= Key.of( 111 );
	public static final IntKey	_112		= Key.of( 112 );
	public static final IntKey	_113		= Key.of( 113 );
	public static final IntKey	_114		= Key.of( 114 );
	public static final IntKey	_115		= Key.of( 115 );
	public static final IntKey	_116		= Key.of( 116 );
	public static final IntKey	_117		= Key.of( 117 );
	public static final IntKey	_118		= Key.of( 118 );
	public static final IntKey	_119		= Key.of( 119 );
	public static final IntKey	_120		= Key.of( 120 );
	public static final IntKey	_121		= Key.of( 121 );
	public static final IntKey	_122		= Key.of( 122 );
	public static final IntKey	_123		= Key.of( 123 );
	public static final IntKey	_124		= Key.of( 124 );
	public static final IntKey	_125		= Key.of( 125 );
	public static final IntKey	_126		= Key.of( 126 );
	public static final IntKey	_127		= Key.of( 127 );
	public static final IntKey	_128		= Key.of( 128 );
	public static final IntKey	_129		= Key.of( 129 );
	public static final IntKey	_130		= Key.of( 130 );
	public static final IntKey	_131		= Key.of( 131 );
	public static final IntKey	_132		= Key.of( 132 );
	public static final IntKey	_133		= Key.of( 133 );
	public static final IntKey	_134		= Key.of( 134 );
	public static final IntKey	_135		= Key.of( 135 );
	public static final IntKey	_136		= Key.of( 136 );
	public static final IntKey	_137		= Key.of( 137 );
	public static final IntKey	_138		= Key.of( 138 );
	public static final IntKey	_139		= Key.of( 139 );
	public static final IntKey	_140		= Key.of( 140 );
	public static final IntKey	_141		= Key.of( 141 );
	public static final IntKey	_142		= Key.of( 142 );
	public static final IntKey	_143		= Key.of( 143 );
	public static final IntKey	_144		= Key.of( 144 );
	public static final IntKey	_145		= Key.of( 145 );
	public static final IntKey	_146		= Key.of( 146 );
	public static final IntKey	_147		= Key.of( 147 );
	public static final IntKey	_148		= Key.of( 148 );
	public static final IntKey	_149		= Key.of( 149 );
	public static final IntKey	_150		= Key.of( 150 );
	public static final Key		_slash		= Key.of( "/" );

	/**
	 * Indexed lookup for the {@code _0 .. _150} IntKey constants, so hot loops can
	 * reuse a pre-made key instead of allocating/lower-casing one per iteration.
	 * Index {@code i} holds {@code _i}; {@link #cachedInt(int)} falls back to a
	 * fresh {@link IntKey} past the array.
	 */
	public static final Key[]	INT_KEYS	= buildIntKeys();

	private static Key[] buildIntKeys() {
		Key[] keys = new Key[ 151 ];
		for ( int i = 0; i < keys.length; i++ ) {
			keys[ i ] = new IntKey( i );
		}
		return keys;
	}

	/**
	 * An {@link IntKey} for the given int, reusing the pre-made {@code _0 .. _150}
	 * constants for values in range (indexing {@link #INT_KEYS}) and allocating a
	 * fresh {@link IntKey} beyond it.
	 *
	 * @param value the int to key
	 *
	 * @return the key for that int, pre-made when available
	 */
	public static Key cachedInt( int value ) {
		return value >= 0 && value < INT_KEYS.length ? INT_KEYS[ value ] : new IntKey( value );
	}

	// Global Dictionary
	public static final Key		__functionName						= Key.of( "__functionName" );
	public static final Key		__isMemberExecution					= Key.of( "__isMemberExecution" );
	public static final Key		_ABSTRACT							= Key.of( "abstract" );
	public static final Key		_ANY								= Key.of( "any" );
	public static final Key		_ARRAY								= Key.of( "array" );
	public static final Key		_BOOLEAN							= Key.of( "boolean" );
	public static final Key		_byte								= Key.of( "byte" );
	public static final Key		_char								= Key.of( "char" );
	public static final Key		_CLASS								= Key.of( "class" );
	public static final Key		_DATE								= Key.of( "date" );
	public static final Key		_DATETIME							= Key.of( "datetime" );
	public static final Key		_DEFAULT							= Key.of( "default" );
	public static final Key		_DOUBLE								= Key.of( "double" );
	public static final Key		_EMPTY								= Key.of( "" );
	public static final Key		_EXTENDS							= Key.of( "extends" );
	public static final Key		_FILE								= Key.of( "file" );
	public static final Key		_final								= Key.of( "final" );
	public static final Key		_float								= Key.of( "float" );
	public static final Key		_hashCode							= Key.of( "hashCode" );
	public static final Key		_HASHCODE							= Key.of( "hashcode" );
	public static final Key		_IMPLEMENTS							= Key.of( "implements" );
	public static final Key		_int								= Key.of( "int" );
	public static final Key		_INTEGER							= Key.of( "integer" );
	public static final Key		_key								= Key.of( "_key" );
	public static final Key		_LIST								= Key.of( "list" );
	public static final Key		_LONG								= Key.of( "long" );
	public static final Key		_name								= Key.of( "name" );
	public static final Key		_NAME								= Key.of( "name" );
	public static final Key		_NUMERIC							= Key.of( "numeric" );
	public static final Key		_PACKAGE							= Key.of( "package" );
	public static final Key		_QUERY								= Key.of( "query" );
	public static final Key		_SET								= Key.of( "set" );
	public static final Key		_short								= Key.of( "short" );
	public static final Key		_STATIC								= Key.of( "static" );
	public static final Key		_STRING								= Key.of( "string" );
	public static final Key		_STRUCT								= Key.of( "struct" );
	public static final Key		_super								= Key.of( "super" );
	public static final Key		_throw								= Key.of( "throw" );
	public static final Key		_UDF								= Key.of( "udf" );
	public static final Key		_void								= Key.of( "void" );
	public static final Key		$bx									= Key.of( "$bx" );
	public static final Key		abandonedAfterSeconds				= Key.of( "abandonedAfterSeconds" );
	public static final Key		abort								= Key.of( "abort" );
	public static final Key		accept								= Key.of( "accept" );
	public static final Key		access								= Key.of( "access" );
	public static final Key		accessors							= Key.of( "accessors" );
	public static final Key		action								= Key.of( "action" );
	public static final Key		activeConnections					= Key.of( "activeConnections" );
	public static final Key		additive							= Key.of( "additive" );
	public static final Key		addnewline							= Key.of( "addnewline" );
	public static final Key		address								= Key.of( "address" );
	public static final Key		addToken							= Key.of( "addToken" );
	public static final Key		after								= Key.of( "after" );
	public static final Key		afterAnyTask						= Key.of( "afterAnyTask" );
	public static final Key		algorithm							= Key.of( "algorithm" );
	public static final Key		alias								= Key.of( "alias" );
	public static final Key		all									= Key.of( "all" );
	public static final Key		allow								= Key.of( "allow" );
	public static final Key		allowedFileOperationExtensions		= Key.of( "allowedFileOperationExtensions" );
	public static final Key		allowExternalEntities				= Key.of( "allowExternalEntities" );
	public static final Key		allowRealPath						= Key.of( "allowRealPath" );
	public static final Key		ancestorLevels						= Key.of( "ancestorLevels" );
	public static final Key		annotations							= Key.of( "annotations" );
	public static final Key		announce							= Key.of( "announce" );
	public static final Key		ANONYMOUSCLOSURE					= Key.of( "anonymousClosure" );
	public static final Key		ANONYMOUSLAMBDA						= Key.of( "anonymousLambda" );
	public static final Key		append								= Key.of( "append" );
	public static final Key		appender							= Key.of( "appender" );
	public static final Key		appenderArguments					= Key.of( "appenderArguments" );
	public static final Key		application							= Key.of( "application" );
	public static final Key		applicationName						= Key.of( "applicationName" );
	public static final Key		applicationService					= Key.of( "applicationService" );
	public static final Key		applicationSettings					= Key.of( "applicationSettings" );
	public static final Key		applicationTimeout					= Key.of( "applicationTimeout" );
	public static final Key		appListener							= Key.of( "appListener" );
	public static final Key		args								= Key.of( "args" );
	public static final Key		argumentCollection					= Key.of( "argumentCollection" );
	public static final Key		arguments							= Key.of( "arguments" );
	public static final Key		array								= Key.of( "array" );
	public static final Key		array1								= Key.of( "array1" );
	public static final Key		array2								= Key.of( "array2" );
	public static final Key		arrayFind							= Key.of( "arrayFind" );
	public static final Key		arrayFindAll						= Key.of( "arrayFindAll" );
	public static final Key		asm									= Key.of( "asm" );
	public static final Key		asOptional							= Key.of( "asOptional" );
	public static final Key		assignableArray						= Key.of( "assignableArray" );
	public static final Key		assocAttribs						= Key.of( "assocAttribs" );
	public static final Key		asyncService						= Key.of( "asyncService" );
	public static final Key		atomicWrites						= Key.of( "atomicWrites" );
	public static final Key		attempts							= Key.of( "attempts" );
	public static final Key		attribute							= Key.of( "attribute" );
	public static final Key		attributeCollection					= Key.of( "attributeCollection" );
	public static final Key		attributes							= Key.of( "attributes" );
	public static final Key		attributesSeconds					= Key.of( "attributesSeconds" );
	public static final Key		attributesStaleAfter				= Key.of( "attributesStaleAfter" );
	public static final Key		attributesUpdatedAt					= Key.of( "attributesUpdatedAt" );
	public static final Key		auth_password						= Key.of( "auth_password" );
	public static final Key		auth_type							= Key.of( "auth_type" );
	public static final Key		auth_user							= Key.of( "auth_user" );
	public static final Key		author								= Key.of( "author" );
	public static final Key		authType							= Key.of( "authType" );
	public static final Key		autoCommit							= Key.of( "autoCommit" );
	public static final Key		autoCreate							= Key.of( "autoCreate" );
	public static final Key		averageExecutionTimeMs				= Key.of( "averageExecutionTimeMs" );
	public static final Key		base64_or_object					= Key.of( "base64_or_object" );
	public static final Key		baseTag								= Key.of( "baseTag" );
	public static final Key		before								= Key.of( "before" );
	public static final Key		beforeAnyTask						= Key.of( "beforeAnyTask" );
	public static final Key		bif									= Key.of( "bif" );
	public static final Key		bigdecimal							= Key.of( "bigdecimal" );
	public static final Key		biginteger							= Key.of( "biginteger" );
	public static final Key		binary								= Key.of( "binary" );
	public static final Key		bindings							= Key.of( "bindings" );
	public static final Key		bit									= Key.of( "bit" );
	public static final Key		blockfactor							= Key.of( "blockfactor" );
	public static final Key		body								= Key.of( "body" );
	public static final Key		boxBif								= Key.of( "BoxBif" );
	public static final Key		boxCache							= Key.of( "BoxCache" );
	public static final Key		boxCacheProvider					= Key.of( "BoxCacheProvider" );
	public static final Key		boxComponent						= Key.of( "BoxComponent" );
	public static final Key		boxfile								= Key.of( "boxfile" );
	public static final Key		boxlang								= Key.of( "boxlang" );
	public static final Key		boxMember							= Key.of( "BoxMember" );
	public static final Key		boxRuntime							= Key.of( "boxRuntime" );
	public static final Key		buffer								= Key.of( "buffer" );
	public static final Key		buffersize							= Key.of( "buffersize" );
	public static final Key		bxDefaultDatasource					= Key.of( "bxDefaultDatasource" );
	public static final Key		bxRandomSeed						= Key.of( "bxRandomSeed" );
	public static final Key		bxRegex								= Key.of( "bxRegex" );
	public static final Key		bxSessions							= Key.of( "bxSessions" );
	public static final Key		bxTracers							= Key.of( "bxTracers" );
	public static final Key		bytesReceived						= Key.of( "bytesReceived" );
	public static final Key		bytesSent							= Key.of( "bytesSent" );
	public static final Key		cache								= Key.of( "cache" );
	public static final Key		cached								= Key.of( "cached" );
	public static final Key		cachedAfter							= Key.of( "cachedAfter" );
	public static final Key		cachedwithin						= Key.of( "cachedwithin" );
	public static final Key		cachedWithin						= Key.of( "cachedWithin" );
	public static final Key		cacheID								= Key.of( "cacheID" );
	public static final Key		cacheKey							= Key.of( "cacheKey" );
	public static final Key		cacheLastAccessTimeout				= Key.of( "cacheLastAccessTimeout" );
	public static final Key		cacheName							= Key.of( "cacheName" );
	public static final Key		cacheProvider						= Key.of( "cacheProvider" );
	public static final Key		cacheRegion							= Key.of( "cacheRegion" );
	public static final Key		caches								= Key.of( "caches" );
	public static final Key		cacheService						= Key.of( "cacheService" );
	public static final Key		cacheTimeout						= Key.of( "cacheTimeout" );
	public static final Key		callback							= Key.of( "callback" );
	public static final Key		caller								= Key.of( "caller" );
	public static final Key		cancelled							= Key.of( "cancelled" );
	public static final Key		canonicalize						= Key.of( "canonicalize" );
	public static final Key		capacity							= Key.of( "capacity" );
	public static final Key		caseSensitive						= Key.of( "caseSensitive" );
	public static final Key		cast								= Key.of( "cast" );
	public static final Key		categories							= Key.of( "categories" );
	public static final Key		category							= Key.of( "category" );
	public static final Key		cause								= Key.of( "cause" );
	public static final Key		cert_cookie							= Key.of( "cert_cookie" );
	public static final Key		cert_flags							= Key.of( "cert_flags" );
	public static final Key		cert_issuer							= Key.of( "cert_issuer" );
	public static final Key		cert_keysize						= Key.of( "cert_keysize" );
	public static final Key		cert_secretkeysize					= Key.of( "cert_secretkeysize" );
	public static final Key		cert_serialnumber					= Key.of( "cert_serialnumber" );
	public static final Key		cert_server_issuer					= Key.of( "cert_server_issuer" );
	public static final Key		cert_server_subject					= Key.of( "cert_server_subject" );
	public static final Key		cert_subject						= Key.of( "cert_subject" );
	public static final Key		certificate							= Key.of( "certificate" );
	public static final Key		cf_template_path					= Key.of( "cf_template_path" );
	public static final Key		cfid								= Key.of( "cfid" );
	public static final Key		cftoken								= Key.of( "cftoken" );
	public static final Key		cfvar								= Key.of( "cfvar" );
	public static final Key		characters							= Key.of( "characters" );
	public static final Key		chars								= Key.of( "chars" );
	public static final Key		charset								= Key.of( "charset" );
	public static final Key		charsetOrBufferSize					= Key.of( "charsetOrBufferSize" );
	public static final Key		childname							= Key.of( "childname" );
	public static final Key		chunk								= Key.of( "chunk" );
	public static final Key		chunkCount							= Key.of( "chunkCount" );
	public static final Key		chunkNumber							= Key.of( "chunkNumber" );
	public static final Key		claimedAt							= Key.of( "claimedAt" );
	public static final Key		claimId								= Key.of( "claimId" );
	public static final Key		classGenerationDirectory			= Key.of( "classGenerationDirectory" );
	public static final Key		classLoader							= Key.of( "classloader" );
	public static final Key		className							= Key.of( "className" );
	public static final Key		classPaths							= Key.of( "classPaths" );
	public static final Key		classResolverCache					= Key.of( "classResolverCache" );
	public static final Key		clazz								= Key.of( "clazz" );
	public static final Key		clearClassFilesOnStartup			= Key.of( "clearClassFilesOnStartup" );
	public static final Key		cli									= Key.of( "cli" );
	public static final Key		clientAuth							= Key.of( "clientAuth" );
	public static final Key		clientCert							= Key.of( "clientCert" );
	public static final Key		clientCertEncoded					= Key.of( "clientCertEncoded" );
	public static final Key		clientCertPassword					= Key.of( "clientCertPassword" );
	public static final Key		clientInfo							= Key.of( "clientInfo" );
	public static final Key		clientManagement					= Key.of( "clientManagement" );
	public static final Key		closure								= Key.of( "closure" );
	public static final Key		cluster								= Key.of( "cluster" );
	public static final Key		clusterMode							= Key.of( "clusterMode" );
	public static final Key		clusterName							= Key.of( "clusterName" );
	public static final Key		clusterTasks						= Key.of( "clusterTasks" );
	public static final Key		codePrintHTML						= Key.of( "codePrintHTML" );
	public static final Key		codePrintPlain						= Key.of( "codePrintPlain" );
	public static final Key		codeProfilerEnabled					= Key.of( "codeProfilerEnabled" );
	public static final Key		codeProfilerService					= Key.of( "codeProfilerService" );
	public static final Key		coldfusion							= Key.of( "coldfusion" );
	public static final Key		collection							= Key.of( "collection" );
	public static final Key		column								= Key.of( "column" );
	public static final Key		column_name							= Key.of( "column_name" );
	public static final Key		columnArray							= Key.of( "columnArray" );
	public static final Key		columnKey							= Key.of( "columnKey" );
	public static final Key		columnList							= Key.of( "columnList" );
	public static final Key		columnMetadata						= Key.of( "columnMetadata" );
	public static final Key		columnName							= Key.of( "columnName" );
	public static final Key		columnNames							= Key.of( "columnNames" );
	public static final Key		columns								= Key.of( "columns" );
	public static final Key		columnType							= Key.of( "columnType" );
	public static final Key		columnTypeList						= Key.of( "columnTypeList" );
	public static final Key		compiler							= Key.of( "compiler" );
	public static final Key		component							= Key.of( "component" );
	public static final Key		componentPaths						= Key.of( "componentPaths" );
	public static final Key		componentService					= Key.of( "componentService" );
	public static final Key		compression							= Key.of( "compression" );
	public static final Key		compressionLevel					= Key.of( "compressionLevel" );
	public static final Key		condition							= Key.of( "condition" );
	public static final Key		config								= Key.of( "config" );
	public static final Key		configuration						= Key.of( "configuration" );
	public static final Key		configure							= Key.of( "configure" );
	public static final Key		connectionFailures					= Key.of( "connectionFailures" );
	public static final Key		connectionLimit						= Key.of( "connectionLimit" );
	public static final Key		connectionString					= Key.of( "connectionString" );
	public static final Key		connectionTestQuery					= Key.of( "connectionTestQuery" );
	public static final Key		connectionTimeout					= Key.of( "connectionTimeout" );
	public static final Key		consecutiveErrors					= Key.of( "consecutiveErrors" );
	public static final Key		containsNoCase						= Key.of( "containsNoCase" );
	public static final Key		content								= Key.of( "content" );
	public static final Key		content_length						= Key.of( "content_length" );
	public static final Key		content_type						= Key.of( "content_type" );
	public static final Key		contentDisposition					= Key.of( "content-disposition" );
	public static final Key		contentEncoding						= Key.of( "content-encoding" );
	public static final Key		contentType							= Key.of( "content-type" );
	public static final Key		context								= Key.of( "context" );
	public static final Key		context_path						= Key.of( "context_path" );
	public static final Key		contextual							= Key.of( "contextual" );
	public static final Key		conversionType						= Key.of( "conversionType" );
	public static final Key		convert								= Key.of( "convert" );
	public static final Key		cookies								= Key.of( "cookies" );
	public static final Key		copy								= Key.of( "copy" );
	public static final Key		count								= Key.of( "count" );
	public static final Key		country								= Key.of( "country" );
	public static final Key		covered								= Key.of( "covered" );
	public static final Key		create								= Key.of( "create" );
	public static final Key		created								= Key.of( "created" );
	public static final Key		createdAt							= Key.of( "createdAt" );
	public static final Key		createObject						= Key.of( "createObject" );
	public static final Key		createPath							= Key.of( "createPath" );
	public static final Key		cronExpression						= Key.of( "cronExpression" );
	public static final Key		cronTime							= Key.of( "cronTime" );
	public static final Key		currentRow							= Key.of( "currentRow" );
	public static final Key		curve								= Key.of( "curve" );
	public static final Key		custom								= Key.of( "custom" );
	public static final Key		custom2								= Key.of( "custom2" );
	public static final Key		custom3								= Key.of( "custom3" );
	public static final Key		customComponentName					= Key.of( "customComponentName" );
	public static final Key		customComponentPath					= Key.of( "customComponentPath" );
	public static final Key		customComponentPaths				= Key.of( "customComponentPaths" );
	public static final Key		customComponentsDirectory			= Key.of( "customComponentsDirectory" );
	public static final Key		customInterceptionPoints			= Key.of( "customInterceptionPoints" );
	public static final Key		customTagName						= Key.of( "customTagName" );
	public static final Key		customTagPath						= Key.of( "customTagPath" );
	public static final Key		customTagPaths						= Key.of( "customTagPaths" );
	public static final Key		customTagsDirectory					= Key.of( "customTagsDirectory" );
	public static final Key		daemon								= Key.of( "daemon" );
	public static final Key		data								= Key.of( "data" );
	public static final Key		database							= Key.of( "database" );
	public static final Key		dataCollection						= Key.of( "dataCollection" );
	public static final Key		datasource							= Key.of( "datasource" );
	public static final Key		datasources							= Key.of( "datasources" );
	public static final Key		datasourceService					= Key.of( "datasourceService" );
	public static final Key		datatype							= Key.of( "datatype" );
	public static final Key		date								= Key.of( "date" );
	public static final Key		date1								= Key.of( "date1" );
	public static final Key		date2								= Key.of( "date2" );
	public static final Key		dateCompare							= Key.of( "dateCompare" );
	public static final Key		dateFormat							= Key.of( "dateFormat" );
	public static final Key		dateLastModified					= Key.of( "dateLastModified" );
	public static final Key		datepart							= Key.of( "datepart" );
	public static final Key		day									= Key.of( "day" );
	public static final Key		days								= Key.of( "days" );
	public static final Key		dbdriver							= Key.of( "dbdriver" );
	public static final Key		dbname								= Key.of( "dbname" );
	public static final Key		dbtype								= Key.of( "dbtype" );
	public static final Key		DBVarName							= Key.of( "DBVarName" );
	public static final Key		debounce							= Key.of( "debounce" );
	public static final Key		debug								= Key.of( "debug" );
	public static final Key		debuggingEnabled					= Key.of( "debuggingEnabled" );
	public static final Key		debugInfo							= Key.of( "debugInfo" );
	public static final Key		debugMode							= Key.of( "debugMode" );
	public static final Key		decimal								= Key.of( "decimal" );
	public static final Key		decimals							= Key.of( "decimals" );
	public static final Key		deep								= Key.of( "deep" );
	public static final Key		defaultCache						= Key.of( "defaultCache" );
	public static final Key		defaultDatasource					= Key.of( "defaultDatasource" );
	public static final Key		defaultEncoder						= Key.of( "defaultEncoder" );
	public static final Key		defaultFunctions					= Key.of( "defaultFunctions" );
	public static final Key		defaultJSONQuerySerializationFormat	= Key.of( "defaultJSONQuerySerializationFormat" );
	public static final Key		defaultLastAccessTimeout			= Key.of( "defaultLastAccessTimeout" );
	public static final Key		defaultRemoteMethodReturnFormat		= Key.of( "defaultRemoteMethodReturnFormat" );
	public static final Key		defaultTimeout						= Key.of( "defaultTimeout" );
	public static final Key		defaultValue						= Key.of( "defaultValue" );
	public static final Key		definitions							= Key.of( "definitions" );
	public static final Key		delay								= Key.of( "delay" );
	public static final Key		delete								= Key.of( "delete" );
	public static final Key		deleteFile							= Key.of( "deleteFile" );
	public static final Key		delimiter							= Key.of( "delimiter" );
	public static final Key		delimiters							= Key.of( "delimiters" );
	public static final Key		dependencies						= Key.of( "dependencies" );
	public static final Key		dependsOn							= Key.of( "dependsOn" );
	public static final Key		depth								= Key.of( "depth" );
	public static final Key		description							= Key.of( "description" );
	public static final Key		descriptor							= Key.of( "descriptor" );
	public static final Key		destination							= Key.of( "destination" );
	public static final Key		detail								= Key.of( "detail" );
	public static final Key		dimensions							= Key.of( "dimensions" );
	public static final Key		directory							= Key.of( "directory" );
	public static final Key		directoryCopy						= Key.of( "directoryCopy" );
	public static final Key		directoryCreate						= Key.of( "directoryCreate" );
	public static final Key		directoryDelete						= Key.of( "directoryDelete" );
	public static final Key		directoryList						= Key.of( "directoryList" );
	public static final Key		directoryMove						= Key.of( "directoryMove" );
	public static final Key		disabled							= Key.of( "disabled" );
	public static final Key		disallowDoctypeDecl					= Key.of( "disallowDoctypeDecl" );
	public static final Key		disallowDoctypeDeclaration			= Key.of( "disallowDoctypeDeclaration" );
	public static final Key		disallowedBIFs						= Key.of( "disallowedBIFs" );
	public static final Key		disallowedComponents				= Key.of( "disallowedComponents" );
	public static final Key		disallowedFileOperationExtensions	= Key.of( "disallowedFileOperationExtensions" );
	public static final Key		disallowedImports					= Key.of( "disallowedImports" );
	public static final Key		display								= Key.of( "display" );
	public static final Key		doAll								= Key.of( "doAll" );
	public static final Key		documentation						= Key.of( "documentation" );
	public static final Key		dollarFormat						= Key.of( "dollarFormat" );
	public static final Key		doLowerIfAllUppercase				= Key.of( "doLowerIfAllUppercase" );
	public static final Key		domain								= Key.of( "domain" );
	public static final Key		driver								= Key.of( "driver" );
	public static final Key		dsn									= Key.of( "dsn" );
	public static final Key		dspLocale							= Key.of( "dspLocale" );
	public static final Key		dump								= Key.of( "dump" );
	public static final Key		dumpFilePath						= Key.of( "dumpFilePath" );
	public static final Key		dumpLevel							= Key.of( "dumpLevel" );
	public static final Key		dumpOutput							= Key.of( "dumpOutput" );
	public static final Key		duration							= Key.of( "duration" );
	public static final Key		elapsedNanos						= Key.of( "elapsedNanos" );
	public static final Key		elapsedTime							= Key.of( "elapsedTime" );
	public static final Key		elem								= Key.of( "elem" );
	public static final Key		element								= Key.of( "element" );
	public static final Key		elementCountForRemoval				= Key.of( "elementCountForRemoval" );
	public static final Key		elements							= Key.of( "elements" );
	public static final Key		email								= Key.of( "email" );
	public static final Key		EMPTY								= Key.of( "" );
	public static final Key		enabled								= Key.of( "enabled" );
	public static final Key		enableNestedTransactions			= Key.of( "enableNestedTransactions" );
	public static final Key		enableOutputOnly					= Key.of( "enableOutputOnly" );
	public static final Key		enclosingClass						= Key.of( "enclosingClass" );
	public static final Key		encoded								= Key.of( "encoded" );
	public static final Key		encoded_binary						= Key.of( "encoded_binary" );
	public static final Key		encodefor							= Key.of( "encodefor" );
	public static final Key		encoder								= Key.of( "encoder" );
	public static final Key		encodeUrl							= Key.of( "encodeUrl" );
	public static final Key		encoding							= Key.of( "encoding" );
	public static final Key		encodingBase64						= Key.of( "Base64" );
	public static final Key		encodingBase64Url					= Key.of( "Base64Url" );
	public static final Key		encodingHex							= Key.of( "Hex" );
	public static final Key		encodingUU							= Key.of( "UU" );
	public static final Key		encryptionAlgorithm					= Key.of( "encryptionAlgorithm" );
	public static final Key		end									= Key.of( "end" );
	public static final Key		endCol								= Key.of( "endCol" );
	public static final Key		endDate								= Key.of( "endDate" );
	public static final Key		endLine								= Key.of( "endLine" );
	public static final Key		endRow								= Key.of( "endRow" );
	public static final Key		endsWithNoCase						= Key.of( "endsWithNoCase" );
	public static final Key		endTime								= Key.of( "endTime" );
	public static final Key		enforceExplicitOutput				= Key.of( "enforceExplicitOutput" );
	public static final Key		enforceUDFTypeChecks				= Key.of( "enforceUDFTypeChecks" );
	public static final Key		entryPath							= Key.of( "entryPath" );
	public static final Key		entryPaths							= Key.of( "entryPaths" );
	public static final Key		environment							= Key.of( "environment" );
	public static final Key		equals								= Key.of( "equals" );
	public static final Key		errNumber							= Key.of( "errNumber" );
	public static final Key		error								= Key.of( "error" );
	public static final Key		errorcode							= Key.of( "errorcode" );
	public static final Key		errorDetail							= Key.of( "errorDetail" );
	public static final Key		errorFile							= Key.of( "errorFile" );
	public static final Key		errorHandler						= Key.of( "errorHandler" );
	public static final Key		errorMessage						= Key.of( "errorMessage" );
	public static final Key		errors								= Key.of( "errors" );
	public static final Key		errorThreshold						= Key.of( "errorThreshold" );
	public static final Key		errorVariable						= Key.of( "errorVariable" );
	public static final Key		escapeChars							= Key.of( "escapeChars" );
	public static final Key		event								= Key.of( "event" );
	public static final Key		eventCount							= Key.of( "eventCount" );
	public static final Key		eventHandler						= Key.of( "eventhandler" );
	public static final Key		eventType							= Key.of( "eventType" );
	public static final Key		evictCount							= Key.of( "evictCount" );
	public static final Key		evictionPolicy						= Key.of( "evictionPolicy" );
	public static final Key		exception							= Key.of( "exception" );
	public static final Key		exclude								= Key.of( "exclude" );
	public static final Key		execute								= Key.of( "execute" );
	public static final Key		executedQuery						= Key.of( "executedQuery" );
	public static final Key		executionMode						= Key.of( "executionMode" );
	public static final Key		executionState						= Key.of( "executionState" );
	public static final Key		executionTime						= Key.of( "executionTime" );
	public static final Key		executor							= Key.of( "executor" );
	public static final Key		executors							= Key.of( "executors" );
	public static final Key		exitCode							= Key.of( "exitCode" );
	public static final Key		expand								= Key.of( "expand" );
	public static final Key		experimental						= Key.of( "experimental" );
	public static final Key		expires								= Key.of( "expires" );
	public static final Key		expireURL							= Key.of( "expireURL" );
	public static final Key		explanation							= Key.of( "explanation" );
	public static final Key		expression							= Key.of( "expression" );
	public static final Key		expression1							= Key.of( "expression1" );
	public static final Key		expression2							= Key.of( "expression2" );
	public static final Key		expressions							= Key.of( "expressions" );
	public static final Key		extendedinfo						= Key.of( "extendedinfo" );
	public static final Key		extendedKeyUsage					= Key.of( "extendedKeyUsage" );
	public static final Key		external							= Key.of( "external" );
	public static final Key		externalGeneralEntities				= Key.of( "externalGeneralEntities" );
	public static final Key		externalOnly						= Key.of( "externalOnly" );
	public static final Key		extrainfo							= Key.of( "extrainfo" );
	public static final Key		failedRequests						= Key.of( "failedRequests" );
	public static final Key		fatalErrors							= Key.of( "fatalErrors" );
	public static final Key		fetchClientInfo						= Key.of( "fetchClientInfo" );
	public static final Key		fetchSize							= Key.of( "fetchsize" );
	public static final Key		file								= Key.of( "file" );
	public static final Key		fileContent							= Key.of( "fileContent" );
	public static final Key		filefield							= Key.of( "filefield" );
	public static final Key		filepath							= Key.of( "filepath" );
	public static final Key		filePath							= Key.of( "filePath" );
	public static final Key		fileread							= Key.of( "fileread" );
	public static final Key		filter								= Key.of( "filter" );
	public static final Key		filterDelimiters					= Key.of( "filterDelimiters" );
	public static final Key		find								= Key.of( "find" );
	public static final Key		findAll								= Key.of( "findAll" );
	public static final Key		findNoCase							= Key.of( "findNoCase" );
	public static final Key		fingerprintSHA1						= Key.of( "fingerprintSHA1" );
	public static final Key		fingerprintSHA256					= Key.of( "fingerprintSHA256" );
	public static final Key		finishedAt							= Key.of( "finishedAt" );
	public static final Key		firstRowAsHeaders					= Key.of( "firstRowAsHeaders" );
	public static final Key		fixnewline							= Key.of( "fixnewline" );
	public static final Key		flatList							= Key.of( "flatList" );
	public static final Key		followLinks							= Key.of( "followLinks" );
	public static final Key		force								= Key.of( "force" );
	public static final Key		format								= Key.of( "format" );
	public static final Key		freeMemoryPercentageThreshold		= Key.of( "freeMemoryPercentageThreshold" );
	public static final Key		from								= Key.of( "from" );
	public static final Key		fromKey								= Key.of( "fromKey" );
	public static final Key		fullname							= Key.of( "fullname" );
	public static final Key		function							= Key.of( "function" );
	public static final Key		functions							= Key.of( "functions" );
	public static final Key		functionService						= Key.of( "functionService" );
	public static final Key		future								= Key.of( "future" );
	public static final Key		futures								= Key.of( "futures" );
	public static final Key		gateway_interface					= Key.of( "gateway_interface" );
	public static final Key		generatedContent					= Key.of( "generatedContent" );
	public static final Key		generatedKey						= Key.of( "generatedKey" );
	public static final Key		generatedKeys						= Key.of( "generatedKeys" );
	public static final Key		generic								= Key.of( "generic" );
	public static final Key		getAsBinary							= Key.of( "getAsBinary" );
	public static final Key		getClass							= Key.of( "getClass" );
	public static final Key		getFileInfo							= Key.of( "getFileInfo" );
	public static final Key		getName								= Key.of( "getName" );
	public static final Key		global								= Key.of( "global" );
	public static final Key		globalErrorTemplate					= Key.of( "globalErrorTemplate" );
	public static final Key		graceSeconds						= Key.of( "graceSeconds" );
	public static final Key		group								= Key.of( "group" );
	public static final Key		groupCaseSensitive					= Key.of( "groupCaseSensitive" );
	public static final Key		groupData							= Key.of( "groupData" );
	public static final Key		guid								= Key.of( "guid" );
	public static final Key		has									= Key.of( "has" );
	public static final Key		hasEndTag							= Key.of( "hasEndTag" );
	public static final Key		hash								= Key.of( "hash" );
	public static final Key		hash40								= Key.of( "hash40" );
	public static final Key		header								= Key.of( "header" );
	public static final Key		headers								= Key.of( "headers" );
	public static final Key		healthCheckRegistry					= Key.of( "healthCheckRegistry" );
	public static final Key		heartbeatAt							= Key.of( "heartbeatAt" );
	public static final Key		heartbeatSeconds					= Key.of( "heartbeatSeconds" );
	public static final Key		heartbeatStaleAfter					= Key.of( "heartbeatStaleAfter" );
	public static final Key		hikariConfig						= Key.of( "hikariConfig" );
	public static final Key		hint								= Key.of( "hint" );
	public static final Key		hits								= Key.of( "hits" );
	public static final Key		host								= Key.of( "host" );
	public static final Key		hostname							= Key.of( "hostname" );
	public static final Key		hour								= Key.of( "hour" );
	public static final Key		hours								= Key.of( "hours" );
	public static final Key		HTTP								= Key.of( "http" );
	public static final Key		http_accept							= Key.of( "http_accept" );
	public static final Key		http_accept_encoding				= Key.of( "http_accept_encoding" );
	public static final Key		http_accept_language				= Key.of( "http_accept_language" );
	public static final Key		http_connection						= Key.of( "http_connection" );
	public static final Key		http_cookie							= Key.of( "http_cookie" );
	public static final Key		http_host							= Key.of( "http_host" );
	public static final Key		http_referer						= Key.of( "http_referer" );
	public static final Key		http_user_agent						= Key.of( "http_user_agent" );
	public static final Key		HTTP_Version						= Key.of( "http_version" );
	public static final Key		httpClient							= Key.of( "httpClient" );
	public static final Key		httpOnly							= Key.of( "httpOnly" );
	public static final Key		HTTPParams							= Key.of( "httpParams" );
	public static final Key		httpProtocolFailures				= Key.of( "httpProtocolFailures" );
	public static final Key		httpRequest							= Key.of( "httpRequest" );
	public static final Key		httpResult							= Key.of( "httpResult" );
	public static final Key		https								= Key.of( "https" );
	public static final Key		https_keysize						= Key.of( "https_keysize" );
	public static final Key		https_secretkeysize					= Key.of( "https_secretkeysize" );
	public static final Key		https_server_issuer					= Key.of( "https_server_issuer" );
	public static final Key		https_server_subject				= Key.of( "https_server_subject" );
	public static final Key		httpService							= Key.of( "httpService" );
	public static final Key		httpVersion							= Key.of( "httpVersion" );
	public static final Key		id									= Key.of( "id" );
	public static final Key		idleConnections						= Key.of( "idleConnections" );
	public static final Key		idleTime							= Key.of( "idleTime" );
	public static final Key		idleTimeout							= Key.of( "idleTimeout" );
	public static final Key		ignoreCase							= Key.of( "ignoreCase" );
	public static final Key		ignoreExists						= Key.of( "ignoreExists" );
	public static final Key		importCertsFromHosts				= Key.of( "importCertsFromHosts" );
	public static final Key		includeBaseFolder					= Key.of( "includeBaseFolder" );
	public static final Key		includeBody							= Key.of( "includeBody" );
	public static final Key		includeEmptyFields					= Key.of( "includeEmptyFields" );
	public static final Key		includeOSStore						= Key.of( "includeOSStore" );
	public static final Key		index								= Key.of( "index" );
	public static final Key		indicateNotExists					= Key.of( "indicateNotExists" );
	public static final Key		inFlight							= Key.of( "inFlight" );
	public static final Key		inheritEnvironment					= Key.of( "inheritEnvironment" );
	public static final Key		init								= Key.of( "init" );
	public static final Key		initializationFailTimeout			= Key.of( "initializationFailTimeout" );
	public static final Key		initialValue						= Key.of( "initialValue" );
	public static final Key		initMethod							= Key.of( "initMethod" );
	public static final Key		innerClasses						= Key.of( "innerClasses" );
	public static final Key		input								= Key.of( "input" );
	public static final Key		inserts								= Key.of( "inserts" );
	public static final Key		instance							= Key.of( "instance" );
	public static final Key		instant								= Key.of( "instant" );
	public static final Key		interceptionPoint					= Key.of( "interceptionPoint" );
	public static final Key		interceptor							= Key.of( "interceptor" );
	public static final Key		interceptors						= Key.of( "interceptors" );
	public static final Key		interceptorService					= Key.of( "interceptorService" );
	public static final Key		interfaces							= Key.of( "interfaces" );
	public static final Key		interrupted							= Key.of( "interrupted" );
	public static final Key		interruptGraceSeconds				= Key.of( "interruptGraceSeconds" );
	public static final Key		interval							= Key.of( "interval" );
	public static final Key		invoke								= Key.of( "invoke" );
	public static final Key		invokeArgs							= Key.of( "invokeArgs" );
	public static final Key		invokeImplicitAccessor				= Key.of( "invokeImplicitAccessor" );
	public static final Key		ip									= Key.of( "ip" );
	public static final Key		isBinaryNever						= Key.of( "isBinaryNever" );
	public static final Key		isBinaryRequest						= Key.of( "isBinaryRequest" );
	public static final Key		isCA								= Key.of( "isCA" );
	public static final Key		isCancelled							= Key.of( "isCancelled" );
	public static final Key		isDaily								= Key.of( "isDaily" );
	public static final Key		isFile								= Key.of( "isFile" );
	public static final Key		isGlobal							= Key.of( "isGlobal" );
	public static final Key		isLink								= Key.of( "isLink" );
	public static final Key		isNew								= Key.of( "isNew" );
	public static final Key		iso									= Key.of( "iso" );
	public static final Key		isolation							= Key.of( "isolation" );
	public static final Key		isShutdown							= Key.of( "isShutdown" );
	public static final Key		issuer								= Key.of( "issuer" );
	public static final Key		isSuper								= Key.of( "isSuper" );
	public static final Key		isSynchronized						= Key.of( "isSynchronized" );
	public static final Key		isValid								= Key.of( "isValid" );
	public static final Key		item								= Key.of( "item" );
	public static final Key		itemCount							= Key.of( "itemCount" );
	public static final Key		items								= Key.of( "items" );
	public static final Key		iterations							= Key.of( "iterations" );
	public static final Key		IVorSalt							= Key.of( "IVorSalt" );
	public static final Key		jarTempFileCaching					= Key.of( "jarTempFileCaching" );
	public static final Key		java								= Key.of( "java" );
	public static final Key		javaLangBoolean						= Key.of( "java.lang.Boolean" );
	public static final Key		javaLangByte						= Key.of( "java.lang.Byte" );
	public static final Key		javaLangCharacter					= Key.of( "java.lang.Character" );
	public static final Key		javaLangDouble						= Key.of( "java.lang.Double" );
	public static final Key		javaLangFloat						= Key.of( "java.lang.Float" );
	public static final Key		javaLangInteger						= Key.of( "java.lang.Integer" );
	public static final Key		javaLangLong						= Key.of( "java.lang.Long" );
	public static final Key		javaLangObject						= Key.of( "java.lang.Object" );
	public static final Key		javaLangShort						= Key.of( "java.lang.Short" );
	public static final Key		javaLangString						= Key.of( "java.lang.String" );
	public static final Key		javaLibraryPaths					= Key.of( "javaLibraryPaths" );
	public static final Key		javaMathBigDecimal					= Key.of( "java.math.BigDecimal" );
	public static final Key		javaMathBigInteger					= Key.of( "java.math.BigInteger" );
	public static final Key		javascriptvar						= Key.of( "javascriptvar" );
	public static final Key		javaSettings						= Key.of( "javaSettings" );
	public static final Key		javaTimeInstant						= Key.of( "java.time.Instant" );
	public static final Key		javaTimeLocalDate					= Key.of( "java.time.LocalDate" );
	public static final Key		javaTimeLocalDateTime				= Key.of( "java.time.LocalDateTime" );
	public static final Key		javaTimeLocalTime					= Key.of( "java.time.LocalTime" );
	public static final Key		jdbcURL								= Key.of( "jdbcURL" );
	public static final Key		join								= Key.of( "join" );
	public static final Key		jsessionID							= Key.of( "jsessionID" );
	public static final Key		json								= Key.of( "json" );
	public static final Key		jsonExclude							= Key.of( "jsonExclude" );
	public static final Key		jsonInclude							= Key.of( "jsonInclude" );
	public static final Key		jsonNeverInclude					= Key.of( "jsonNeverInclude" );
	public static final Key		JSONSerialize						= Key.of( "JSONSerialize" );
	public static final Key		keepaliveTime						= Key.of( "keepaliveTime" );
	public static final Key		key									= Key.of( "key" );
	public static final Key		keyMap								= Key.of( "keyMap" );
	public static final Key		keySize								= Key.of( "keySize" );
	public static final Key		keyUsage							= Key.of( "keyUsage" );
	public static final Key		kind								= Key.of( "kind" );
	public static final Key		label								= Key.of( "label" );
	public static final Key		lambda								= Key.of( "lambda" );
	public static final Key		language							= Key.of( "language" );
	public static final Key		lastAccessed						= Key.of( "lastAccessed" );
	public static final Key		lastAccessTimeout					= Key.of( "lastAccessTimeout" );
	public static final Key		lastEventId							= Key.of( "lastEventId" );
	public static final Key		lastResult							= Key.of( "lastResult" );
	public static final Key		lastUsedTimestamp					= Key.of( "lastUsedTimestamp" );
	public static final Key		lastVisit							= Key.of( "lastVisit" );
	public static final Key		lazy								= Key.of( "lazy" );
	public static final Key		leakDetectionThreshold				= Key.of( "leakDetectionThreshold" );
	public static final Key		leaveIndex							= Key.of( "leaveIndex" );
	public static final Key		len									= Key.of( "len" );
	public static final Key		length								= Key.of( "length" );
	public static final Key		lenient								= Key.of( "lenient" );
	public static final Key		lenientProcessing					= Key.of( "lenientProcessing" );
	public static final Key		level								= Key.of( "level" );
	public static final Key		lexical								= Key.of( "lexical" );
	public static final Key		limit								= Key.of( "limit" );
	public static final Key		line								= Key.of( "line" );
	public static final Key		lineNumber							= Key.of( "lineNumber" );
	public static final Key		lines								= Key.of( "lines" );
	public static final Key		link								= Key.of( "link" );
	public static final Key		linkTarget							= Key.of( "linkTarget" );
	public static final Key		list								= Key.of( "list" );
	public static final Key		listener							= Key.of( "listener" );
	public static final Key		listInfo							= Key.of( "listInfo" );
	public static final Key		listToJSON							= Key.of( "listToJSON" );
	public static final Key		lJustify							= Key.of( "lJustify" );
	public static final Key		loadPaths							= Key.of( "loadPaths" );
	public static final Key		loadSystemClassPath					= Key.of( "loadSystemClassPath" );
	public static final Key		loadWindowSeconds					= Key.of( "loadWindowSeconds" );
	public static final Key		local_addr							= Key.of( "local_addr" );
	public static final Key		local_host							= Key.of( "local_host" );
	public static final Key		localDate							= Key.of( "LocalDate" );
	public static final Key		localDateTime						= Key.of( "LocalDateTime" );
	public static final Key		locale								= Key.of( "locale" );
	public static final Key		localeSensitive						= Key.of( "localeSensitive" );
	public static final Key		localizedMessage					= Key.of( "localizedMessage" );
	public static final Key		localTime							= Key.of( "LocalTime" );
	public static final Key		lockName							= Key.of( "lockName" );
	public static final Key		lockOperation						= Key.of( "lockOperation" );
	public static final Key		log									= Key.of( "log" );
	public static final Key		logger								= Key.of( "logger" );
	public static final Key		loggers								= Key.of( "loggers" );
	public static final Key		logging								= Key.of( "logging" );
	public static final Key		loggingService						= Key.of( "loggingService" );
	public static final Key		logsDirectory						= Key.of( "logsDirectory" );
	public static final Key		loop								= Key.of( "loop" );
	public static final Key		lucee								= Key.of( "lucee" );
	public static final Key		main								= Key.of( "main" );
	public static final Key		mapper								= Key.of( "mapper" );
	public static final Key		mapping								= Key.of( "mapping" );
	public static final Key		mappings							= Key.of( "mappings" );
	public static final Key		mask								= Key.of( "mask" );
	public static final Key		match								= Key.of( "match" );
	public static final Key		max									= Key.of( "max" );
	public static final Key		maxAge								= Key.of( "max-age" );
	public static final Key		maxConnections						= Key.of( "maxConnections" );
	public static final Key		maxExecutionTimeMs					= Key.of( "maxExecutionTimeMs" );
	public static final Key		maxFileSize							= Key.of( "maxFileSize" );
	public static final Key		maxFrames							= Key.of( "maxFrames" );
	public static final Key		maximumPoolSize						= Key.of( "maximumPoolSize" );
	public static final Key		maxLength							= Key.of( "maxLength" );
	public static final Key		maxLifetime							= Key.of( "maxLifetime" );
	public static final Key		maxLogDays							= Key.of( "maxLogDays" );
	public static final Key		maxObjects							= Key.of( "maxObjects" );
	public static final Key		maxPushbackMillis					= Key.of( "maxPushbackMillis" );
	public static final Key		maxRows								= Key.of( "maxRows" );
	public static final Key		maxThreads							= Key.of( "maxThreads" );
	public static final Key		maxTrackedCompletedThreads			= Key.of( "maxTrackedCompletedThreads" );
	public static final Key		merge								= Key.of( "merge" );
	public static final Key		mergeErrors							= Key.of( "mergeErrors" );
	public static final Key		message								= Key.of( "message" );
	public static final Key		metadata							= Key.of( "metadata" );
	public static final Key		method								= Key.of( "method" );
	public static final Key		methodname							= Key.of( "methodname" );
	public static final Key		metricRegistry						= Key.of( "metricRegistry" );
	public static final Key		millisecond							= Key.of( "millisecond" );
	public static final Key		milliseconds						= Key.of( "milliseconds" );
	public static final Key		mimetype							= Key.of( "mimetype" );
	public static final Key		min									= Key.of( "min" );
	public static final Key		minConnections						= Key.of( "minConnections" );
	public static final Key		minExecutionTimeMs					= Key.of( "minExecutionTimeMs" );
	public static final Key		minimumIdle							= Key.of( "minimumIdle" );
	public static final Key		minute								= Key.of( "minute" );
	public static final Key		minutes								= Key.of( "minutes" );
	public static final Key		missingFileName						= Key.of( "missingFileName" );
	public static final Key		missingMethodArguments				= Key.of( "missingMethodArguments" );
	public static final Key		missingMethodName					= Key.of( "missingMethodName" );
	public static final Key		missingTemplate						= Key.of( "missingTemplate" );
	public static final Key		mode								= Key.of( "mode" );
	public static final Key		modifiableArray						= Key.of( "modifiableArray" );
	public static final Key		modifiableQuery						= Key.of( "modifiableQuery" );
	public static final Key		modifiableSet						= Key.of( "modifiableSet" );
	public static final Key		modifiableStruct					= Key.of( "modifiableStruct" );
	public static final Key		module								= Key.of( "module" );
	public static final Key		moduleMapping						= Key.of( "moduleMapping" );
	public static final Key		moduleName							= Key.of( "moduleName" );
	public static final Key		moduleRecord						= Key.of( "moduleRecord" );
	public static final Key		modules								= Key.of( "modules" );
	public static final Key		modulesDirectory					= Key.of( "modulesDirectory" );
	public static final Key		moduleService						= Key.of( "moduleService" );
	public static final Key		month								= Key.of( "month" );
	public static final Key		move								= Key.of( "move" );
	public static final Key		multiCharacterDelimiter				= Key.of( "multiCharacterDelimiter" );
	public static final Key		multipart							= Key.of( "multipart" );
	public static final Key		multipartType						= Key.of( "multipartType" );
	public static final Key		n									= Key.of( "n" );
	public static final Key		nameAsKey							= Key.of( "nameAsKey" );
	public static final Key		nameconflict						= Key.of( "nameconflict" );
	public static final Key		namespace							= Key.of( "namespace" );
	public static final Key		nativeErrorCode						= Key.of( "nativeErrorCode" );
	public static final Key		nested								= Key.of( "nested" );
	public static final Key		newBuffer							= Key.of( "newBuffer" );
	public static final Key		newBuilder							= Key.of( "newBuilder" );
	public static final Key		newDelimiter						= Key.of( "newDelimiter" );
	public static final Key		newDirectory						= Key.of( "newDirectory" );
	public static final Key		newPath								= Key.of( "newPath" );
	public static final Key		node								= Key.of( "node" );
	public static final Key		nodeId								= Key.of( "nodeId" );
	public static final Key		nodes								= Key.of( "nodes" );
	public static final Key		noInit								= Key.of( "noInit" );
	public static final Key		noOp								= Key.of( "noop" );
	public static final Key		notAfter							= Key.of( "notAfter" );
	public static final Key		notBefore							= Key.of( "notBefore" );
	public static final Key		notify								= Key.of( "notify" );
	public static final Key		notifyAll							= Key.of( "notifyAll" );
	public static final Key		nullable							= Key.of( "nullable" );
	public static final Key		nulls								= Key.of( "null" );
	public static final Key		nulls2								= Key.of( "nulls" );
	public static final Key		number								= Key.of( "number" );
	public static final Key		number1								= Key.of( "number1" );
	public static final Key		number2								= Key.of( "number2" );
	public static final Key		numCoveredLines						= Key.of( "numCoveredLines" );
	public static final Key		numericAsc							= Key.of( "numericAsc" );
	public static final Key		numericDesc							= Key.of( "numericDesc" );
	public static final Key		numExecutableLines					= Key.of( "numExecutableLines" );
	public static final Key		numIterations						= Key.of( "numIterations" );
	public static final Key		obj									= Key.of( "obj" );
	public static final Key		object								= Key.of( "object" );
	public static final Key		objectArgument						= Key.of( "objectArgument" );
	public static final Key		objectKey							= Key.of( "objectKey" );
	public static final Key		objectMappings						= Key.of( "objectMappings" );
	public static final Key		objectStore							= Key.of( "objectStore" );
	public static final Key		objectValue							= Key.of( "objectValue" );
	public static final Key		occurrenceId						= Key.of( "occurrenceId" );
	public static final Key		offset								= Key.of( "offset" );
	public static final Key		oldPath								= Key.of( "oldPath" );
	public static final Key		onAbort								= Key.of( "onAbort" );
	public static final Key		onAnyTaskError						= Key.of( "onAnyTaskError" );
	public static final Key		onAnyTaskSuccess					= Key.of( "onAnyTaskSuccess" );
	public static final Key		onApplicationEnd					= Key.of( "onApplicationEnd" );
	public static final Key		onApplicationRestart				= Key.of( "onApplicationRestart" );
	public static final Key		onApplicationStart					= Key.of( "onApplicationStart" );
	public static final Key		onBinaryChunk						= Key.of( "onBinaryChunk" );
	public static final Key		onChunk								= Key.of( "onChunk" );
	public static final Key		onClassRequest						= Key.of( "onClassRequest" );
	public static final Key		onComplete							= Key.of( "onComplete" );
	public static final Key		onCreate							= Key.of( "onCreate" );
	public static final Key		onDelete							= Key.of( "onDelete" );
	public static final Key		onError								= Key.of( "onError" );
	public static final Key		onEvent								= Key.of( "onEvent" );
	public static final Key		onException							= Key.of( "onException" );
	public static final Key		onLine								= Key.of( "onLine" );
	public static final Key		onLoad								= Key.of( "onLoad" );
	public static final Key		onMessage							= Key.of( "onMessage" );
	public static final Key		onMisfire							= Key.of( "onMisfire" );
	public static final Key		onMissingMethod						= Key.of( "onMissingMethod" );
	public static final Key		onMissingStaticMethod				= Key.of( "onMissingStaticMethod" );
	public static final Key		onMissingTemplate					= Key.of( "onMissingTemplate" );
	public static final Key		onModify							= Key.of( "onModify" );
	public static final Key		onOverflow							= Key.of( "onOverflow" );
	public static final Key		onParse								= Key.of( "onParse" );
	public static final Key		onRequest							= Key.of( "onRequest" );
	public static final Key		onRequestEnd						= Key.of( "onRequestEnd" );
	public static final Key		onRequestStart						= Key.of( "onRequestStart" );
	public static final Key		onRetry								= Key.of( "onRetry" );
	public static final Key		onSessionEnd						= Key.of( "onSessionEnd" );
	public static final Key		onSessionStart						= Key.of( "onSessionStart" );
	public static final Key		onShutdown							= Key.of( "onShutdown" );
	public static final Key		onStartup							= Key.of( "onStartup" );
	public static final Key		onSuccess							= Key.of( "onSuccess" );
	public static final Key		onTheFly							= Key.of( "onTheFly" );
	public static final Key		onTransactionAcquire				= Key.of( "onTransactionAcquire" );
	public static final Key		onTransactionBegin					= Key.of( "onTransactionBegin" );
	public static final Key		onTransactionCommit					= Key.of( "onTransactionCommit" );
	public static final Key		onTransactionEnd					= Key.of( "onTransactionEnd" );
	public static final Key		onTransactionRelease				= Key.of( "onTransactionRelease" );
	public static final Key		onTransactionRollback				= Key.of( "onTransactionRollback" );
	public static final Key		onTransactionSetSavepoint			= Key.of( "onTransactionSetSavepoint" );
	public static final Key		onUnload							= Key.of( "onUnload" );
	public static final Key		operation							= Key.of( "operation" );
	public static final Key		options								= Key.of( "options" );
	public static final Key		ordered								= Key.of( "ordered" );
	public static final Key		originalConfig						= Key.of( "originalConfig" );
	public static final Key		originalLine						= Key.of( "originalLine" );
	public static final Key		ormoptions							= Key.of( "ormoptions" );
	public static final Key		os									= Key.of( "os" );
	public static final Key		otherSet							= Key.of( "otherSet" );
	public static final Key		output								= Key.of( "output" );
	public static final Key		outputDirectory						= Key.of( "outputDirectory" );
	public static final Key		outputFile							= Key.of( "outputFile" );
	public static final Key		overlap								= Key.of( "overlap" );
	public static final Key		overwrite							= Key.of( "overwrite" );
	public static final Key		owner								= Key.of( "owner" );
	public static final Key		pageEncoding						= Key.of( "pageEncoding" );
	public static final Key		parallel							= Key.of( "parallel" );
	public static final Key		parameters							= Key.of( "parameters" );
	public static final Key		params								= Key.of( "params" );
	public static final Key		passphrase							= Key.of( "passphrase" );
	public static final Key		password							= Key.of( "password" );
	public static final Key		path								= Key.of( "path" );
	public static final Key		path_info							= Key.of( "path_info" );
	public static final Key		path_translated						= Key.of( "path_translated" );
	public static final Key		paths								= Key.of( "paths" );
	public static final Key		pattern								= Key.of( "pattern" );
	public static final Key		paused								= Key.of( "paused" );
	public static final Key		pendingQuery						= Key.of( "pendingQuery" );
	public static final Key		pendingThreads						= Key.of( "pendingThreads" );
	public static final Key		percCoverage						= Key.of( "percCoverage" );
	public static final Key		persisent							= Key.of( "persisent" );
	public static final Key		pid									= Key.of( "pid" );
	public static final Key		placeholders						= Key.of( "placeholders" );
	public static final Key		pollSeconds							= Key.of( "pollSeconds" );
	public static final Key		poolname							= Key.of( "poolname" );
	public static final Key		poolName							= Key.of( "poolName" );
	public static final Key		populateServerSystemScope			= Key.of( "populateServerSystemScope" );
	public static final Key		port								= Key.of( "port" );
	public static final Key		pos									= Key.of( "pos" );
	public static final Key		posInCode							= Key.of( "posInCode" );
	public static final Key		position							= Key.of( "position" );
	public static final Key		position1							= Key.of( "position1" );
	public static final Key		position2							= Key.of( "position2" );
	public static final Key		positionals							= Key.of( "positionals" );
	public static final Key		precise								= Key.of( "precise" );
	public static final Key		precision							= Key.of( "precision" );
	public static final Key		prefix								= Key.of( "prefix" );
	public static final Key		pretty								= Key.of( "pretty" );
	public static final Key		print								= Key.of( "print" );
	public static final Key		println								= Key.of( "println" );
	public static final Key		priority							= Key.of( "priority" );
	public static final Key		privateKey							= Key.of( "privateKey" );
	public static final Key		privatePem							= Key.of( "privatePem" );
	public static final Key		procedure							= Key.of( "procedure" );
	public static final Key		processBody							= Key.of( "processBody" );
	public static final Key		procResult							= Key.of( "procResult" );
	public static final Key		prompt								= Key.of( "prompt" );
	public static final Key		properties							= Key.of( "properties" );
	public static final Key		protocol							= Key.of( "protocol" );
	public static final Key		provider							= Key.of( "provider" );
	public static final Key		proxyPassword						= Key.of( "proxyPassword" );
	public static final Key		proxyPort							= Key.of( "proxyPort" );
	public static final Key		proxyServer							= Key.of( "proxyServer" );
	public static final Key		proxyUser							= Key.of( "proxyUser" );
	public static final Key		psq									= Key.of( "psq" );
	public static final Key		publicKey							= Key.of( "publicKey" );
	public static final Key		publicKeyAlgorithm					= Key.of( "publicKeyAlgorithm" );
	public static final Key		publicMapping						= Key.of( "publicMapping" );
	public static final Key		publicPem							= Key.of( "publicPem" );
	public static final Key		publish								= Key.of( "publish" );
	public static final Key		qualifier							= Key.of( "qualifier" );
	public static final Key		quarter								= Key.of( "quarter" );
	public static final Key		queries								= Key.of( "queries" );
	public static final Key		query								= Key.of( "query" );
	public static final Key		query_string						= Key.of( "query_string" );
	public static final Key		query1								= Key.of( "query1" );
	public static final Key		query2								= Key.of( "query2" );
	public static final Key		queryError							= Key.of( "queryError" );
	public static final Key		queryFormat							= Key.of( "queryFormat" );
	public static final Key		queryOptions						= Key.of( "queryOptions" );
	public static final Key		queryParams							= Key.of( "queryParams" );
	public static final Key		queryTimeout						= Key.of( "queryTimeout" );
	public static final Key		queryTransformers					= Key.of( "queryTransformers" );
	public static final Key		radix								= Key.of( "radix" );
	public static final Key		randomDelayMillis					= Key.of( "randomDelayMillis" );
	public static final Key		Raw_Trace							= Key.of( "Raw_Trace" );
	public static final Key		read								= Key.of( "read" );
	public static final Key		readBinary							= Key.of( "readBinary" );
	public static final Key		readOnly							= Key.of( "readOnly" );
	public static final Key		reapFrequency						= Key.of( "reapFrequency" );
	public static final Key		recordCount							= Key.of( "recordCount" );
	public static final Key		recurse								= Key.of( "recurse" );
	public static final Key		recursive							= Key.of( "recursive" );
	public static final Key		redirect							= Key.of( "redirect" );
	public static final Key		reFindNoCase						= Key.of( "reFindNoCase" );
	public static final Key		refresh								= Key.of( "refresh" );
	public static final Key		reg_expression						= Key.of( "reg_expression" );
	public static final Key		regex								= Key.of( "regex" );
	public static final Key		region								= Key.of( "region" );
	public static final Key		registerMbeans						= Key.of( "registerMbeans" );
	public static final Key		relativePath						= Key.of( "relativePath" );
	public static final Key		reloadOnChange						= Key.of( "reloadOnChange" );
	public static final Key		remote_addr							= Key.of( "remote_addr" );
	public static final Key		remote_host							= Key.of( "remote_host" );
	public static final Key		remote_user							= Key.of( "remote_user" );
	public static final Key		rename								= Key.of( "rename" );
	public static final Key		repeat								= Key.of( "repeat" );
	public static final Key		replacements						= Key.of( "replacements" );
	public static final Key		request								= Key.of( "request" );
	public static final Key		request_method						= Key.of( "request_method" );
	public static final Key		request_url							= Key.of( "request_url" );
	public static final Key		requestID							= Key.of( "requestID" );
	public static final Key		requestTimeout						= Key.of( "requestTimeout" );
	public static final Key		required							= Key.of( "required" );
	public static final Key		reset								= Key.of( "reset" );
	public static final Key		resetTimeoutOnAccess				= Key.of( "resetTimeoutOnAccess" );
	public static final Key		resolve								= Key.of( "resolve" );
	public static final Key		resolvedFilePath					= Key.of( "resolvedFilePath" );
	public static final Key		resolveUrl							= Key.of( "resolveUrl" );
	public static final Key		response							= Key.of( "response" );
	public static final Key		responseHeader						= Key.of( "responseHeader" );
	public static final Key		result								= Key.of( "result" );
	public static final Key		results								= Key.of( "results" );
	public static final Key		resultSet							= Key.of( "resultSet" );
	public static final Key		retainKeys							= Key.of( "retainKeys" );
	public static final Key		retry								= Key.of( "retry" );
	public static final Key		retryBackoff						= Key.of( "retryBackoff" );
	public static final Key		retryCount							= Key.of( "retryCount" );
	public static final Key		retryDelay							= Key.of( "retryDelay" );
	public static final Key		retryMaxDelay						= Key.of( "retryMaxDelay" );
	public static final Key		retryOn								= Key.of( "retryOn" );
	public static final Key		retryWhen							= Key.of( "retryWhen" );
	public static final Key		returnCode							= Key.of( "returnCode" );
	public static final Key		returnFormat						= Key.of( "returnFormat" );
	public static final Key		returnSubExpressions				= Key.of( "returnSubExpressions" );
	public static final Key		returnType							= Key.of( "returnType" );
	public static final Key		returnVariable						= Key.of( "returnVariable" );
	public static final Key		rJustify							= Key.of( "rJustify" );
	public static final Key		rootLevel							= Key.of( "rootLevel" );
	public static final Key		row									= Key.of( "row" );
	public static final Key		row_number							= Key.of( "row_number" );
	public static final Key		rowData								= Key.of( "rowData" );
	public static final Key		rowID								= Key.of( "rowID" );
	public static final Key		rowIDs								= Key.of( "rowIDs" );
	public static final Key		rowNumber							= Key.of( "rowNumber" );
	public static final Key		run									= Key.of( "run" );
	public static final Key		runnable							= Key.of( "runnable" );
	public static final Key		runtime								= Key.of( "runtime" );
	public static final Key		runtimes							= Key.of( "runtimes" );
	public static final Key		runtimeSettings						= Key.of( "runtimeSettings" );
	public static final Key		salt								= Key.of( "salt" );
	public static final Key		samesite							= Key.of( "samesite" );
	public static final Key		savepoint							= Key.of( "savepoint" );
	public static final Key		scalar								= Key.of( "scalar" );
	public static final Key		scale								= Key.of( "scale" );
	public static final Key		scheduler							= Key.of( "scheduler" );
	public static final Key		schedulers							= Key.of( "schedulers" );
	public static final Key		schedulerService					= Key.of( "schedulerService" );
	public static final Key		schedulerStart						= Key.of( "schedulerStart" );
	public static final Key		schema								= Key.of( "schema" );
	public static final Key		scope								= Key.of( "scope" );
	public static final Key		script_name							= Key.of( "script_name" );
	public static final Key		second								= Key.of( "second" );
	public static final Key		seconds								= Key.of( "seconds" );
	public static final Key		secretAlgorithm						= Key.of( "secretAlgorithm" );
	public static final Key		secretSeed							= Key.of( "secretSeed" );
	public static final Key		secure								= Key.of( "secure" );
	public static final Key		secureJson							= Key.of( "secureJson" );
	public static final Key		secureJsonPrefix					= Key.of( "secureJsonPrefix" );
	public static final Key		secureProcessing					= Key.of( "secureProcessing" );
	public static final Key		security							= Key.of( "security" );
	public static final Key		seed								= Key.of( "seed" );
	public static final Key		seekable							= Key.of( "seekable" );
	public static final Key		separator							= Key.of( "separator" );
	public static final Key		serializable						= Key.of( "serializable" );
	public static final Key		serialization						= Key.of( "serialization" );
	public static final Key		serializationDateTimeMask			= Key.of( "serializationDateTimeMask" );
	public static final Key		serializeQueryAs					= Key.of( "serializeQueryAs" );
	public static final Key		serializeQueryByColumns				= Key.of( "serializeQueryByColumns" );
	public static final Key		serialNumber						= Key.of( "serialNumber" );
	public static final Key		server								= Key.of( "server" );
	public static final Key		server_name							= Key.of( "server_name" );
	public static final Key		server_port							= Key.of( "server_port" );
	public static final Key		server_port_secure					= Key.of( "server_port_secure" );
	public static final Key		server_protocol						= Key.of( "server_protocol" );
	public static final Key		server_software						= Key.of( "server_software" );
	public static final Key		serverName							= Key.of( "serverName" );
	public static final Key		serverScope							= Key.of( "serverScope" );
	public static final Key		servlet								= Key.of( "servlet" );
	public static final Key		session								= Key.of( "session" );
	public static final Key		sessionCluster						= Key.of( "sessionCluster" );
	public static final Key		sessionId							= Key.of( "sessionId" );
	public static final Key		sessionManagement					= Key.of( "sessionManagement" );
	public static final Key		sessions							= Key.of( "sessions" );
	public static final Key		sessionScope						= Key.of( "sessionScope" );
	public static final Key		sessionStorage						= Key.of( "sessionStorage" );
	public static final Key		sessionTimeout						= Key.of( "sessionTimeout" );
	public static final Key		sessionType							= Key.of( "sessionType" );
	public static final Key		set									= Key.of( "set" );
	public static final Key		setClientCookies					= Key.of( "setClientCookies" );
	public static final Key		setCookie							= Key.of( "Set-Cookie" );
	public static final Key		setDomainCookies					= Key.of( "setDomainCookies" );
	public static final Key		setJVMDefaultSSLContext				= Key.of( "setJVMDefaultSSLContext" );
	public static final Key		settings							= Key.of( "settings" );
	public static final Key		settleMillis						= Key.of( "settleMillis" );
	public static final Key		showDebugOutput						= Key.of( "showDebugOutput" );
	public static final Key		showerror							= Key.of( "showerror" );
	public static final Key		showUDFs							= Key.of( "showUDFs" );
	public static final Key		shutdown							= Key.of( "shutdown" );
	public static final Key		shutdownGraceSeconds				= Key.of( "shutdownGraceSeconds" );
	public static final Key		shutdownInterruptGraceSeconds		= Key.of( "shutdownInterruptGraceSeconds" );
	public static final Key		sigAlgName							= Key.of( "sigAlgName" );
	public static final Key		signature							= Key.of( "signature" );
	public static final Key		simpleName							= Key.of( "simpleName" );
	public static final Key		size								= Key.of( "size" );
	public static final Key		sleep								= Key.of( "sleep" );
	public static final Key		snapshotFreshMillis					= Key.of( "snapshotFreshMillis" );
	public static final Key		snapshotTimeoutMillis				= Key.of( "snapshotTimeoutMillis" );
	public static final Key		sort								= Key.of( "sort" );
	public static final Key		sortFunc							= Key.of( "sortFunc" );
	public static final Key		sortOrder							= Key.of( "sortOrder" );
	public static final Key		sortType							= Key.of( "sortType" );
	public static final Key		source								= Key.of( "source" );
	public static final Key		sourceType							= Key.of( "sourceType" );
	public static final Key		spans								= Key.of( "spans" );
	public static final Key		sql									= Key.of( "sql" );
	public static final Key		sqlParameters						= Key.of( "sqlParameters" );
	public static final Key		SQLState							= Key.of( "SQLState" );
	public static final Key		sqltype								= Key.of( "sqltype" );
	public static final Key		sse									= Key.of( "sse" );
	public static final Key		ssl									= Key.of( "ssl" );
	public static final Key		stackTrace							= Key.of( "stackTrace" );
	public static final Key		start								= Key.of( "start" );
	public static final Key		startCol							= Key.of( "startCol" );
	public static final Key		startDate							= Key.of( "startDate" );
	public static final Key		startedAt							= Key.of( "startedAt" );
	public static final Key		startLine							= Key.of( "startLine" );
	public static final Key		startRow							= Key.of( "startRow" );
	public static final Key		startsWithNoCase					= Key.of( "startsWithNoCase" );
	public static final Key		startTicks							= Key.of( "startTicks" );
	public static final Key		startTime							= Key.of( "startTime" );
	public static final Key		state								= Key.of( "state" );
	public static final Key		states								= Key.of( "states" );
	public static final Key		status								= Key.of( "status" );
	public static final Key		status_code							= Key.of( "status_code" );
	public static final Key		status_text							= Key.of( "status_text" );
	public static final Key		statusCode							= Key.of( "statusCode" );
	public static final Key		statusPrinterOnLoad					= Key.of( "statusPrinterOnLoad" );
	public static final Key		statusText							= Key.of( "statusText" );
	public static final Key		step								= Key.of( "step" );
	public static final Key		externalStore						= Key.of( "externalStore" );
	public static final Key		storePassword						= Key.of( "storePassword" );
	public static final Key		storeClassFilesOnDisk				= Key.of( "storeClassFilesOnDisk" );
	public static final Key		storedproc							= Key.of( "storedproc" );
	public static final Key		stream								= Key.of( "stream" );
	public static final Key		strict								= Key.of( "strict" );
	public static final Key		strictMapping						= Key.of( "strictMapping" );
	public static final Key		string								= Key.of( "string" );
	public static final Key		string_or_object					= Key.of( "string_or_object" );
	public static final Key		string_strict						= Key.of( "string_strict" );
	public static final Key		string1								= Key.of( "string1" );
	public static final Key		string2								= Key.of( "string2" );
	public static final Key		stringBuilder						= Key.of( "stringBuilder" );
	public static final Key		stringBuilderStrict					= Key.of( "stringBuilderStrict" );
	public static final Key		stringEndsWithNoCase				= Key.of( "stringEndsWithNoCase" );
	public static final Key		stringStartsWithNoCase				= Key.of( "stringStartsWithNoCase" );
	public static final Key		strip								= Key.of( "strip" );
	public static final Key		stripWhitespace						= Key.of( "stripWhitespace" );
	public static final Key		struct								= Key.of( "struct" );
	public static final Key		struct1								= Key.of( "struct1" );
	public static final Key		struct2								= Key.of( "struct2" );
	public static final Key		structLoose							= Key.of( "structLoose" );
	public static final Key		structure							= Key.of( "structure" );
	public static final Key		subject								= Key.of( "subject" );
	public static final Key		subjectAltNames						= Key.of( "subjectAltNames" );
	public static final Key		substring							= Key.of( "substring" );
	public static final Key		substring1							= Key.of( "substring1" );
	public static final Key		substringMatch						= Key.of( "substringMatch" );
	public static final Key		success								= Key.of( "success" );
	public static final Key		successfulRequests					= Key.of( "successfulRequests" );
	public static final Key		suffix								= Key.of( "suffix" );
	public static final Key		suppressed							= Key.of( "suppressed" );
	public static final Key		suppressWhiteSpace					= Key.of( "suppressWhiteSpace" );
	public static final Key		system								= Key.of( "system" );
	public static final Key		systemExecute						= Key.of( "systemExecute" );
	public static final Key		table								= Key.of( "table" );
	public static final Key		tagContext							= Key.of( "tagContext" );
	public static final Key		tagLib								= Key.of( "tagLib" );
	public static final Key		tagName								= Key.of( "tagName" );
	public static final Key		tls									= Key.of( "tls" );
	public static final Key		target								= Key.of( "target" );
	public static final Key		targetThread						= Key.of( "targetThread" );
	public static final Key		targetURI							= Key.of( "targetURI" );
	public static final Key		targetURL							= Key.of( "targetURL" );
	public static final Key		task								= Key.of( "task" );
	public static final Key		taskHeartbeatSeconds				= Key.of( "taskHeartbeatSeconds" );
	public static final Key		taskOverlapPolicy					= Key.of( "taskOverlapPolicy" );
	public static final Key		tasks								= Key.of( "tasks" );
	public static final Key		taskSeconds							= Key.of( "taskSeconds" );
	public static final Key		tasksFile							= Key.of( "tasksFile" );
	public static final Key		template							= Key.of( "template" );
	public static final Key		templatePath						= Key.of( "templatePath" );
	public static final Key		terminate							= Key.of( "terminate" );
	public static final Key		terminated							= Key.of( "terminated" );
	public static final Key		terminateOnTimeout					= Key.of( "terminateOnTimeout" );
	public static final Key		text								= Key.of( "text" );
	public static final Key		textAsc								= Key.of( "textAsc" );
	public static final Key		textDesc							= Key.of( "textDesc" );
	public static final Key		textNoCaseAsc						= Key.of( "textNoCaseAsc" );
	public static final Key		textNoCaseDesc						= Key.of( "textNoCaseDesc" );
	public static final Key		textQualifier						= Key.of( "textQualifier" );
	public static final Key		thisComponent						= Key.of( "thisComponent" );
	public static final Key		thisTag								= Key.of( "thisTag" );
	public static final Key		thread								= Key.of( "thread" );
	public static final Key		threadGroup							= Key.of( "threadGroup" );
	public static final Key		threadName							= Key.of( "threadName" );
	public static final Key		throttle							= Key.of( "throttle" );
	public static final Key		throwable							= Key.of( "throwable" );
	public static final Key		throwOnError						= Key.of( "throwOnError" );
	public static final Key		throwOnTimeout						= Key.of( "throwOnTimeout" );
	public static final Key		tieJitterMillis						= Key.of( "tieJitterMillis" );
	public static final Key		time								= Key.of( "time" );
	public static final Key		timeCreated							= Key.of( "timeCreated" );
	public static final Key		timeFormat							= Key.of( "timeFormat" );
	public static final Key		timeout								= Key.of( "timeout" );
	public static final Key		timeoutFailures						= Key.of( "timeoutFailures" );
	public static final Key		times								= Key.of( "times" );
	public static final Key		timespan							= Key.of( "timespan" );
	public static final Key		timestamp							= Key.of( "timestamp" );
	public static final Key		timeUnit							= Key.of( "timeUnit" );
	public static final Key		timezone							= Key.of( "timezone" );
	public static final Key		tlsFailures							= Key.of( "tlsFailures" );
	public static final Key		to									= Key.of( "to" );
	public static final Key		toBinary							= Key.of( "toBinary" );
	public static final Key		toJSON								= Key.of( "toJSON" );
	public static final Key		token								= Key.of( "token" );
	public static final Key		toKey								= Key.of( "toKey" );
	public static final Key		top									= Key.of( "top" );
	public static final Key		toString							= Key.of( "toString" );
	public static final Key		totalBytes							= Key.of( "totalBytes" );
	public static final Key		totalCapSize						= Key.of( "totalCapSize" );
	public static final Key		totalConnections					= Key.of( "totalConnections" );
	public static final Key		totalEvents							= Key.of( "totalEvents" );
	public static final Key		totalExecutionTimeMs				= Key.of( "totalExecutionTimeMs" );
	public static final Key		totalReceived						= Key.of( "totalReceived" );
	public static final Key		totalRequests						= Key.of( "totalRequests" );
	public static final Key		trace								= Key.of( "trace" );
	public static final Key		transform							= Key.of( "transform" );
	public static final Key		transformer							= Key.of( "transformer" );
	public static final Key		trim								= Key.of( "trim" );
	public static final Key		trust								= Key.of( "trust" );
	public static final Key		trustedCache						= Key.of( "trustedCache" );
	public static final Key		type								= Key.of( "type" );
	public static final Key		typename							= Key.of( "typename" );
	public static final Key		unit								= Key.of( "unit" );
	public static final Key		updateCount							= Key.of( "updateCount" );
	public static final Key		updateCounts						= Key.of( "updateCounts" );
	public static final Key		upload								= Key.of( "upload" );
	public static final Key		uploadAll							= Key.of( "uploadAll" );
	public static final Key		url									= Key.of( "url" );
	public static final Key		URL									= Key.of( "URL" );
	public static final Key		urlToken							= Key.of( "urlToken" );
	public static final Key		US									= Key.of( "US" );
	public static final Key		useCache							= Key.of( "useCache" );
	public static final Key		useCaching							= Key.of( "useCaching" );
	public static final Key		useCustomSerializer					= Key.of( "useCustomSerializer" );
	public static final Key		useHighPrecisionMath				= Key.of( "useHighPrecisionMath" );
	public static final Key		useLastAccessTimeouts				= Key.of( "useLastAccessTimeouts" );
	public static final Key		usePrefix							= Key.of( "usePrefix" );
	public static final Key		useQueryString						= Key.of( "useQueryString" );
	public static final Key		userAgent							= Key.of( "userAgent" );
	public static final Key		useRegex							= Key.of( "useRegex" );
	public static final Key		username							= Key.of( "username" );
	public static final Key		useSecureJSONPrefix					= Key.of( "useSecureJSONPrefix" );
	public static final Key		uuid								= Key.of( "uuid" );
	public static final Key		validator							= Key.of( "validator" );
	public static final Key		validators							= Key.of( "validators" );
	public static final Key		validClassExtensions				= Key.of( "validClassExtensions" );
	public static final Key		validExtensions						= Key.of( "validExtensions" );
	public static final Key		validTemplateExtensions				= Key.of( "validTemplateExtensions" );
	public static final Key		value								= Key.of( "value" );
	public static final Key		values								= Key.of( "values" );
	public static final Key		var									= Key.of( "var" );
	public static final Key		variable							= Key.of( "variable" );
	public static final Key		variableName						= Key.of( "variableName" );
	public static final Key		variables							= Key.of( "variables" );
	public static final Key		variant								= Key.of( "variant" );
	public static final Key		verifyRounds						= Key.of( "verifyRounds" );
	public static final Key		verify								= Key.of( "verify" );
	public static final Key		version								= Key.of( "version" );
	public static final Key		virtual								= Key.of( "virtual" );
	public static final Key		wait								= Key.of( "wait" );
	public static final Key		warning								= Key.of( "warning" );
	public static final Key		watcher								= Key.of( "watcher" );
	public static final Key		watchers							= Key.of( "watchers" );
	public static final Key		watcherService						= Key.of( "watcherService" );
	public static final Key		watchRoot							= Key.of( "watchRoot" );
	public static final Key		wddx								= Key.of( "wddx" );
	public static final Key		web_server_api						= Key.of( "web_server_api" );
	public static final Key		webMode								= Key.of( "webMode" );
	public static final Key		webservice							= Key.of( "webservice" );
	public static final Key		webURL								= Key.of( "webURL" );
	public static final Key		where								= Key.of( "where" );
	public static final Key		whitespaceCompressionEnabled		= Key.of( "whitespaceCompressionEnabled" );
	public static final Key		workstation							= Key.of( "workstation" );
	public static final Key		write								= Key.of( "write" );
	public static final Key		xml									= Key.of( "xml" );
	public static final Key		XML									= Key.of( "XML" );
	public static final Key		XMLAttributes						= Key.of( "XMLAttributes" );
	public static final Key		XMLCdata							= Key.of( "XMLCdata" );
	public static final Key		XMLChildren							= Key.of( "XMLChildren" );
	public static final Key		XMLComment							= Key.of( "XMLComment" );
	public static final Key		XMLDocType							= Key.of( "XMLDocType" );
	public static final Key		XMLFeatures							= Key.of( "XMLFeatures" );
	public static final Key		XMLName								= Key.of( "XMLName" );
	public static final Key		XMLNode								= Key.of( "XMLNode" );
	public static final Key		XMLNodes							= Key.of( "XMLNodes" );
	public static final Key		XMLNsPrefix							= Key.of( "XMLNsPrefix" );
	public static final Key		XMLNsURI							= Key.of( "XMLNsURI" );
	public static final Key		XMLParent							= Key.of( "XMLParent" );
	public static final Key		XMLRoot								= Key.of( "XMLRoot" );
	public static final Key		XMLSettings							= Key.of( "XMLSettings" );
	public static final Key		XMLString							= Key.of( "XMLString" );
	public static final Key		XMLText								= Key.of( "XMLText" );
	public static final Key		XMLType								= Key.of( "XMLType" );
	public static final Key		XMLValue							= Key.of( "XMLValue" );
	public static final Key		xpath								= Key.of( "xpath" );
	public static final Key		XSL									= Key.of( "XSL" );
	public static final Key		year								= Key.of( "year" );
	public static final Key		Zip									= Key.of( "Zip" );
	public static final Key		zipParams							= Key.of( "zipParams" );

	/**
	 * --------------------------------------------------------------------------
	 * Private Properties
	 * --------------------------------------------------------------------------
	 */

	/**
	 * The original key name
	 */
	protected String			name;

	/**
	 * The key name in lower case
	 */
	protected String			nameNoCase;

	/**
	 * The original value of the key, which could be a complex object
	 * if this key was being used to dereference a native Map.
	 */
	protected Object			originalValue;

	/**
	 * Keys are Unmodifiable, so we can cache the hash code
	 */
	protected int				hashCode;

	/**
	 * Serialization version
	 */
	private static final long	serialVersionUID					= 1L;

	/**
	 * --------------------------------------------------------------------------
	 * Constructors
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Constructor
	 *
	 * @param name The target key to use, which is the original case.
	 */
	public Key( String name ) {
		this.name			= name;
		this.originalValue	= name;
		this.nameNoCase		= name.toLowerCase();
		this.hashCode		= this.nameNoCase.hashCode();
	}

	/**
	 * Constructor for a key that is not a string
	 *
	 * @param name The target key to use, which is the original case.
	 */
	public Key( String name, Object originalValue ) {
		this.name			= name;
		this.originalValue	= originalValue;
		this.nameNoCase		= name.toLowerCase();
		// For "simple" keys, we'll use the nocase name hash code as our key's hashcode
		// for complex values (like accessing a hashmap with a complex key), we'll use the original value's hashcode
		if ( originalValue instanceof String || originalValue instanceof Number ) {
			this.hashCode = this.nameNoCase.hashCode();
		} else {
			this.hashCode = originalValue.hashCode();
		}
	}

	/**
	 * --------------------------------------------------------------------------
	 * Methods
	 * --------------------------------------------------------------------------
	 */

	/**
	 * @return The key name in lower case.
	 */
	public String getNameNoCase() {
		return this.nameNoCase;
	}

	/**
	 * @return The original key case.
	 */
	public String getName() {
		return this.name;
	}

	/**
	 * @return The original value of the key, which could be a complex object
	 */
	public Object getOriginalValue() {
		return this.originalValue;
	}

	/**
	 * Verifies equality with the following rules:
	 * - Same object
	 * - Same key hash
	 *
	 * @param obj The object to compare against.
	 */
	@Override
	public boolean equals( Object obj ) {

		// Same object
		if ( this == obj ) {
			return true;
		}

		if ( obj == null ) {
			return false;
		}

		if ( obj instanceof Key castedKey ) {
			// Same key name
			return getNameNoCase().equals( castedKey.getNameNoCase() );
		}
		// This would only fire if this Key instance is being compared to a non-Key object.
		return getOriginalValue().equals( obj );
	}

	/**
	 * Verifies equality with the following rules:
	 * - Same object
	 * - Same key name (case-sensitive)
	 *
	 * @param obj The object to compare against.
	 *
	 * @return True if the objects are equal.
	 */
	public boolean equalsWithCase( Object obj ) {
		// Same object
		if ( this == obj )
			return true;
		// Null and class checks
		if ( obj == null || ! ( obj instanceof Key ) ) {
			return false;
		}
		if ( obj instanceof Key castedKey ) {
			// Same key name with case
			return getName().equals( castedKey.getName() );
		}
		// This would only fire if this Key instance is being compared to a non-Key object.
		return getOriginalValue().equals( obj );
	}

	/**
	 * @return The hash code of the key name in upper case
	 */
	@Override
	public int hashCode() {
		return this.hashCode;
	}

	/**
	 * Static builder of a case-insensitive key using the incoming key name
	 *
	 * @param name The key name to use.
	 *
	 * @return A case-insensitive key class
	 */
	public static Key of( String name ) {
		int len = name.length();
		if ( len <= 3 ) {
			byte[] bytes = name.getBytes();
			// optimization for common cases where incoming string is actually an int up to
			// 3 digits
			if ( ( len == 1 && isDigit( bytes[ 0 ] ) )
			    || ( len == 2 && isDigitOrMinus( bytes[ 0 ] ) && isDigit( bytes[ 1 ] ) )
			    || ( len == 3 && isDigitOrMinus( bytes[ 0 ] ) && isDigit( bytes[ 1 ] ) && isDigit( bytes[ 2 ] ) )
			    || ( len == 4 && isDigitOrMinus( bytes[ 0 ] ) && isDigit( bytes[ 1 ] ) && isDigit( bytes[ 2 ] ) && isDigit( bytes[ 3 ] ) ) ) {
				return new IntKey( Integer.parseInt( name ) );

			}
		}
		return new Key( name );
	}

	/**
	 * Verify if the key is empty or not
	 *
	 * @return True, if it's empty
	 */
	public boolean isEmpty() {
		return this.name.isEmpty();
	}

	/**
	 * A little helper to decide if a byte represents a digit 0-9
	 *
	 * @param b The byte to check
	 *
	 * @return True if the byte is a digit
	 */
	private static boolean isDigit( byte b ) {
		return b >= 48 && b <= 57;
	}

	/**
	 * A little helper to decide if a byte represents a digit 0-9 or a negative sign
	 *
	 * @param b The byte to check
	 *
	 * @return True if the byte is a digit
	 */
	private static boolean isDigitOrMinus( byte b ) {
		return b == 45 || isDigit( b );
	}

	/**
	 * Static builder of a case-insensitive key using the incoming key name
	 *
	 * @param obj Object value to use as the key
	 *
	 * @return A case-insensitive key class
	 */
	public static Key of( Object obj ) {
		if ( obj instanceof Double d ) {
			return Key.of( d );
		}
		if ( obj instanceof Integer i ) {
			return Key.of( i );
		}
		if ( obj instanceof Long l && l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE ) {
			return Key.of( l.intValue() );
		}
		// A BigDecimal names the key its plain number would (0.0 from x - 1 is the key 0, as a whole-number Double is),
		// not its toString(), which keeps the scale (0.0) or switches to scientific notation (1E+3)
		if ( obj instanceof java.math.BigDecimal bigDecimal ) {
			java.math.BigDecimal stripped = bigDecimal.stripTrailingZeros();
			if ( stripped.scale() <= 0 && stripped.toBigInteger().bitLength() < 32 ) {
				return Key.of( stripped.intValue() );
			}
			return new Key( stripped.toPlainString(), obj );
		}
		if ( obj instanceof java.math.BigInteger bigInteger ) {
			if ( bigInteger.bitLength() < 32 ) {
				return Key.of( bigInteger.intValue() );
			}
			return new Key( bigInteger.toString(), obj );
		}
		if ( obj instanceof String str ) {
			return Key.of( str );
		}
		// TODO: also check this higher up so we can tell the user more about what
		// was null.
		if ( obj == null ) {
			throw new BoxRuntimeException( "Cannot create a key from a null object" );
		}
		obj = DynamicObject.unWrap( obj );
		return new Key( obj.toString(), obj );
	}

	/**
	 * Static builder of an Integer key
	 *
	 * @param obj Integer value to use as the key
	 *
	 * @return A case-insensitive key class
	 */
	public static IntKey of( Integer obj ) {
		return new IntKey( obj );
	}

	/**
	 * Static builder of an int key
	 *
	 * @param obj Int value to use as the key
	 *
	 * @return A case-insensitive key class
	 */
	public static IntKey of( int obj ) {
		return new IntKey( obj );
	}

	/**
	 * Static builder of a Double key
	 *
	 * @param obj Double value to use as the key
	 *
	 * @return An IntKey instance if the Double was an integer, otherwise a Key
	 *         instance.
	 */
	public static Key of( Double obj ) {
		return Key.of( obj.doubleValue() );
	}

	/**
	 * Static builder of an int key
	 *
	 * @param obj double value to use as the key
	 *
	 * @return An IntKey instance if the Double was an integer, otherwise a Key
	 *         instance.
	 */
	public static Key of( double obj ) {
		if ( obj == ( int ) obj ) {
			return new IntKey( ( int ) obj );
		} else {
			return new Key( String.valueOf( obj ), obj );
		}
	}

	/**
	 * Static builder of case-insensitive key trackers using an incoming array of
	 * key names
	 *
	 * @param names The key names to use. This can be on or more.
	 *
	 * @return An array of case-insensitive key classes
	 */
	public static Key[] of( String... names ) {
		return Arrays.stream( names ).map( Key::of ).toArray( Key[]::new );
	}

	/**
	 * The string representation of the key which includes
	 * the original case and the upper case version.
	 *
	 * @return The string representation of the key
	 */
	@Override
	public String toString() {
		// This is currently needed for JSON serialization via Jackson Jr.
		return getName();
	}

	/**
	 * Compare keys in a case-insensitive manner.
	 *
	 * @param otherKey The key to compare to.
	 *
	 * @return A negative integer, zero, or a positive integer if this key is less
	 *         than, equal to, or greater than the specified key.
	 */
	@Override
	public int compareTo( Key otherKey ) {
		return this.nameNoCase.compareTo( otherKey.nameNoCase );
	}

	/**
	 * Compare keys in a case-sensitive manner.
	 *
	 * @param otherKey The key to compare to.
	 *
	 * @return A negative integer, zero, or a positive integer if this key is less
	 *         than, equal to, or greater than the specified key.
	 */
	public int compareToWithCase( Key otherKey ) {
		return this.name.compareTo( otherKey.name );
	}

}
