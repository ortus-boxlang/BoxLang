package ortus.boxlang.compiler.asmboxpiler;

import java.io.File;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodTooLargeException;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.util.CheckClassAdapter;
import org.objectweb.asm.util.TraceClassVisitor;

import ortus.boxlang.compiler.Boxpiler;
import ortus.boxlang.compiler.ClassInfo;
import ortus.boxlang.compiler.DiskClassUtil;
import ortus.boxlang.compiler.IBoxpiler;
import ortus.boxlang.compiler.ast.BoxClass;
import ortus.boxlang.compiler.ast.BoxInterface;
import ortus.boxlang.compiler.ast.BoxNode;
import ortus.boxlang.compiler.ast.BoxScript;
import ortus.boxlang.compiler.ast.statement.BoxExpressionStatement;
import ortus.boxlang.compiler.ast.visitor.QueryEscapeSingleQuoteVisitor;
import ortus.boxlang.compiler.parser.ParsingResult;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.AsyncService.ExecutorType;
import ortus.boxlang.runtime.services.Blueprint;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;
import ortus.boxlang.runtime.util.Timer;

public class ASMBoxpiler extends Boxpiler {

	public static final boolean DEBUG = Boolean.getBoolean( "asmboxpiler.debug" );

	/**
	 * --------------------------------------------------------------------------
	 * Private Properties
	 * --------------------------------------------------------------------------
	 */

	/**
	 * --------------------------------------------------------------------------
	 * Constructors
	 * --------------------------------------------------------------------------
	 */

	/**
	 * Private constructor
	 */
	public ASMBoxpiler() {
		super();
	}

	@Override
	public Key getName() {
		return Key.asm;
	}

	@Override
	public void printTranspiledCode( ParsingResult result, ClassInfo classInfo, PrintStream target ) {
		try ( PrintWriter writer = new PrintWriter( target ) ) {
			doCompileClassInfo( transpiler( classInfo ), classInfo, parseClassInfo( classInfo ).getRoot(),
			    ( fqn, node ) -> node.accept( new TraceClassVisitor( null, writer ) ) );
		}
	}

	@Override
	public List<byte[]> compileClassInfo( String classPoolName, String FQN ) {
		Timer timer = null;
		if ( runtime.inDebugMode() ) {
			timer = new Timer();
			timer.start( FQN );
		}
		// logger.debug( "ASM BoxPiler Compiling " + FQN );
		ClassInfo classInfo = getClassPool( classPoolName ).get( FQN );
		if ( classInfo == null ) {
			throw new BoxRuntimeException( "ClassInfo not found for " + FQN );
		}

		List<byte[]> classes;
		if ( classInfo.resolvedFilePath() != null ) {
			File sourceFile = classInfo.resolvedFilePath().absolutePath().toFile();
			// Check if the source file contains Java bytecode by reading the first few bytes
			if ( DiskClassUtil.isJavaByteCode( sourceFile ) ) {
				return classInfo.getDiskClassLoader().defineClasses( FQN, sourceFile, classInfo );
			}
			ParsingResult result = parseOrFail( sourceFile );
			classes = doWriteClassInfo( result.getRoot(), classInfo );
		} else if ( classInfo.source() != null ) {
			ParsingResult result = parseOrFail( classInfo.source(), classInfo.sourceType(), classInfo.isClass() );
			classes = doWriteClassInfo( result.getRoot(), classInfo );
		} else if ( classInfo.interfaceProxyDefinition() != null ) {
			if ( timer != null )
				timer.stop( FQN );
			throw new UnsupportedOperationException();
		} else {
			if ( timer != null )
				timer.stop( FQN );
			throw new BoxRuntimeException( "Unknown class info type: " + classInfo.toString() );
		}

		if ( timer != null ) {
			logger.trace( "ASM BoxPiler Compiled " + FQN + " in " + timer.stop( FQN ) );
		}
		return classes;
	}

	private List<byte[]> doWriteClassInfo( BoxNode node, ClassInfo classInfo ) {
		node.accept( new QueryEscapeSingleQuoteVisitor( classInfo.sourceType() ) );
		final List<byte[]>					classes		= new ArrayList<>();
		final Map<String, ClassNode>		allClasses	= new LinkedHashMap<>();
		final BiConsumer<String, ClassNode>	collector	= ( fqn, classNode ) -> allClasses.put( fqn, classNode );

		// First, collect all ClassNodes (main + auxiliaries) from the transpiler
		doCompileClassInfo( transpiler( classInfo ), classInfo, node, collector );

		// Process auxiliary classes first (define without init), then the main class.
		// Auxiliaries are defined so the JVM can resolve class references (e.g., Person.class in imports)
		// but initialization is deferred until first use (e.g., new Person()).
		String mainClassFqn = classInfo.fqn().toString();
		for ( Map.Entry<String, ClassNode> entry : allClasses.entrySet() ) {
			String		fqn			= entry.getKey();
			ClassNode	classNode	= entry.getValue();

			// Skip the main class in this phase
			if ( fqn.equals( mainClassFqn ) ) {
				continue;
			}

			// Define auxiliary class (no initialization - will be initialized on first use)
			byte[] bytes = convertClassNodeToBytes( fqn, classNode, classInfo );
			classes.addFirst( bytes );
			classInfo.getDiskClassLoader().defineClassWithoutInit( fqn, bytes );

			// Store on disk if configured
			if ( runtime.getConfiguration().storeClassFilesOnDisk ) {
				runtime.getAsyncService().newExecutor( "ASM-disk-class-writer", ExecutorType.VIRTUAL, 0 ).submit( () -> {
					diskClassUtil.writeBytes( classInfo.classPoolName(), fqn, "class", bytes, classInfo.lastModified() );
				} );
			}
		}

		// Now process the main class (auxiliaries are already defined and loadable)
		ClassNode mainClassNode = allClasses.get( mainClassFqn );
		if ( mainClassNode != null ) {
			byte[] bytes = convertClassNodeToBytes( mainClassFqn, mainClassNode, classInfo );
			classes.addFirst( bytes );
			classInfo.getDiskClassLoader().defineClass( mainClassFqn, bytes );

			// Store on disk if configured
			if ( runtime.getConfiguration().storeClassFilesOnDisk ) {
				runtime.getAsyncService().newExecutor( "ASM-disk-class-writer", ExecutorType.VIRTUAL, 0 ).submit( () -> {
					diskClassUtil.writeBytes( classInfo.classPoolName(), mainClassFqn, "class", bytes, classInfo.lastModified() );
				} );
			}
		}

		// Add the FQN as the first element
		classes.addFirst( classInfo.fqn().toString().getBytes() );
		return classes;
	}

	/**
	 * Convert a ClassNode to bytecode using ASM ClassWriter
	 *
	 * @param fqn       Fully qualified name of the class
	 * @param classNode ASM ClassNode to convert
	 * @param classInfo The ClassInfo containing the ClassLoader to use
	 *
	 * @return Bytecode as byte array
	 */
	private byte[] convertClassNodeToBytes( String fqn, ClassNode classNode, ClassInfo classInfo ) {
		// Capture classInfo's ClassLoader in a local variable so it can be used in the anonymous inner class
		final ClassLoader	boxLangClassLoader	= classInfo.getClassLoader();

		// Use a custom ClassWriter that uses our ClassLoader instead of the system ClassLoader
		// This is critical for finding auxiliary classes (closures) that have been defined in our ClassLoader
		ClassWriter			classWriter			= new ClassWriter( ClassWriter.COMPUTE_FRAMES ) {

													@Override
													protected String getCommonSuperClass( String type1, String type2 ) {
														// Only use custom ClassLoader for classes in the boxgenerated package (closures, etc)
														// For all other classes, use the default implementation to avoid class loading issues
														String	dotType1	= type1.replace( '/', '.' );
														String	dotType2	= type2.replace( '/', '.' );

														if ( dotType1.startsWith( "boxgenerated." ) || dotType2.startsWith( "boxgenerated." ) ) {
															try {
																Class<?>	class1	= Class.forName( dotType1, false, boxLangClassLoader );
																Class<?>	class2	= Class.forName( dotType2, false, boxLangClassLoader );

																if ( class1.isAssignableFrom( class2 ) ) {
																	return type1;
																}
																if ( class2.isAssignableFrom( class1 ) ) {
																	return type2;
																}
																if ( class1.isInterface() || class2.isInterface() ) {
																	return "java/lang/Object";
																}

																do {
																	class1 = class1.getSuperclass();
																} while ( !class1.isAssignableFrom( class2 ) );

																return class1.getName().replace( '.', '/' );
															} catch ( ClassNotFoundException e ) {
																// Fall back to the default implementation if classes can't be loaded
																logger
																    .warn( "ClassNotFoundException in getCommonSuperClass for " + type1 + " and " + type2 + ": "
																        + e.getMessage() );
																return "java/lang/Object";
															}
														} else {
															// Use the default implementation for non-boxgenerated classes
															return super.getCommonSuperClass( type1, type2 );
														}
													}
												};

		// Generated methods can exceed ASM's default frame-computation budgets.
		classWriter.setComputeLimits( Integer.MAX_VALUE, Long.MAX_VALUE );

		try {
			if ( DEBUG ) {
				classNode.accept( new CheckClassAdapter( new TraceClassVisitor( classWriter, new PrintWriter( System.out ) ) ) );
			} else {
				classNode.accept( classWriter );
			}
			return classWriter.toByteArray();
		} catch ( MethodTooLargeException e ) {
			// A method that is STILL larger than the JVM's 64KB per-method limit after
			// every split the splitter could make. Report it against the SOURCE and what
			// has to change, rather than letting the class writer's exception (and the
			// enormous traced-class dump the generic handler below produces) reach the
			// user. Also catches the estimate-vs-reality gap: our size estimates are
			// approximations, so the post-split check can pass while the writer still
			// refuses the method.
			String source = classInfo == null || classInfo.resolvedFilePath() == null
			    ? null
			    : classInfo.resolvedFilePath().absolutePath().toString();
			throw AsmHelper.oversizedMethodException( source, String.format(
			    "The generated method \"%s\" is about %d bytes of bytecode, over the 65535 byte limit, and it cannot be "
			        + "split any further.",
			    e.getMethodName(), e.getCodeSize() ) );
		} catch ( Exception e ) {
			StringWriter out = new StringWriter();
			try {
				classNode.accept( new TraceClassVisitor( null, new PrintWriter( out ) ) );
			} catch ( Exception traceException ) {
				if ( traceException != e ) {
					e.addSuppressed( traceException );
				}
			}
			logger.error(
			    "Unable to generate bytecode for [{}] (source: [{}]). ASM trace:\n{}",
			    fqn,
			    classInfo.resolvedFilePath() == null ? "<inline>" : classInfo.resolvedFilePath().absolutePath(),
			    out.toString(),
			    e
			);
			throw e;
		}
	}

	private static Transpiler transpiler( ClassInfo classInfo ) {
		Transpiler transpiler = Transpiler.getTranspiler();
		transpiler.setProperty( "classname", classInfo.className() );
		transpiler.setProperty( "packageName", classInfo.packageName().toString() );
		transpiler.setProperty( "boxFQN", classInfo.boxFqn().toString() );
		transpiler.setProperty( "baseclass", classInfo.baseclass() );
		transpiler.setProperty( "returnType", classInfo.returnType() );
		transpiler.setProperty( "sourceType", classInfo.sourceType().name() );
		transpiler.setProperty( "mappingName", classInfo.resolvedFilePath() == null ? null : classInfo.resolvedFilePath().mappingName() );
		transpiler.setProperty( "mappingPath", classInfo.resolvedFilePath() == null ? null : classInfo.resolvedFilePath().mappingPath() );
		transpiler.setProperty( "relativePath", classInfo.resolvedFilePath() == null ? null : classInfo.resolvedFilePath().relativePath() );
		transpiler.setProperty( "sourceKey", sourceKey( classInfo ) );
		return transpiler;
	}

	/**
	 * The identity of the source being compiled, used to build cache keys for components which cache
	 * their own body.
	 * <p>
	 * The value is always hashed so that a deep or long file path cannot bloat a cache key. For a real
	 * file that is the MD5 of the absolute path -- hashing the path rather than the source means two
	 * identical files in different directories still get distinct keys. For ad-hoc source it is the
	 * MD5 of the source, the same hash the boxpiler derives the class FQN from.
	 *
	 * @param classInfo the class being compiled
	 *
	 * @return the hashed source identity
	 */
	private static String sourceKey( ClassInfo classInfo ) {
		if ( classInfo.resolvedFilePath() != null ) {
			return IBoxpiler.MD5( classInfo.resolvedFilePath().absolutePath().toString() );
		}
		return IBoxpiler.MD5( classInfo.sourceType().toString() + classInfo.source() );
	}

	private void doCompileClassInfo( Transpiler transpiler, ClassInfo classInfo, BoxNode node, BiConsumer<String, ClassNode> consumer ) {
		// Pass A: if coverage is enabled, build the span registry + blueprint up-front
		// (before transpiling), so Pass B can look up span ids during transform.
		if ( runtime.getConfiguration().codeProfilerEnabled ) {
			setupCoverage( transpiler, classInfo, node );
		}

		ClassNode classNode;
		if ( node instanceof BoxScript boxScript ) {
			classNode = transpiler.transpile( boxScript );
		} else if ( node instanceof BoxClass boxClass ) {
			classNode = transpiler.transpile( boxClass );
		} else if ( node instanceof BoxInterface boxInterface ) {
			classNode = transpiler.transpile( boxInterface );
		} else {
			throw new IllegalStateException( "Unexpected root type: " + node.getClass() + ": " + node );
		}
		transpiler.getAuxiliary().forEach( consumer );
		consumer.accept( classInfo.fqn().toString(), classNode );
	}

	/**
	 * Pass A of code-coverage instrumentation: walk the AST once, assign a span id
	 * to every instrumentable statement's start position, and register a file
	 * blueprint with the code profiler so the runtime has the executable-map ahead
	 * of execution.
	 * <p>
	 * For this first vertical slice we only instrument {@link BoxExpressionStatement}
	 * (a single expression statement like {@code 2 + 2}); each gets one executable span.
	 *
	 * @param transpiler the active transpiler (span registry + fileId live here)
	 * @param classInfo  the compiled class info (source path)
	 * @param node       the AST root
	 */
	private void setupCoverage( Transpiler transpiler, ClassInfo classInfo, BoxNode node ) {
		if ( !transpiler.isProfilingEnabled() ) {
			transpiler.setProfilingEnabled( true );
		}

		// First pass (Pass A): walk the AST once with the span-collector visitor to
		// discover every executable span and register it with the transpiler.
		SpanCollectorVisitor collector = new SpanCollectorVisitor( transpiler );
		node.accept( collector );
		List<Blueprint.SpanDef>	spanDefs		= collector.spanDefs();

		// The source file's last-modified time, used to detect when a NEWER blueprint
		// (recompiled file) should replace stale span data. 0 for adhoc source.
		long					lastModified	= 0L;
		if ( classInfo.resolvedFilePath() != null && classInfo.resolvedFilePath().absolutePath() != null ) {
			try {
				lastModified = java.nio.file.Files.getLastModifiedTime( classInfo.resolvedFilePath().absolutePath() ).toMillis();
			} catch ( Exception e ) {
				// ignore — lastModified stays 0
			}
		}
		Blueprint blueprint = new Blueprint( spanDefs, Blueprint.Kind.FILE, lastModified );

		// Carry the span data + lastModified onto the transpiler so Pass B can embed
		// them into the class's <clinit> for self-registration on load.
		transpiler.setSpanDefs( spanDefs );
		transpiler.setLastModified( lastModified );

		// Resolve the file key: real path for files, source hash for adhoc source.
		String fileKey;
		if ( classInfo.resolvedFilePath() != null ) {
			fileKey = classInfo.resolvedFilePath().absolutePath().toString();
			transpiler.setFileId( runtime.getCodeProfilerService().registerBlueprintForFile( fileKey, blueprint ) );
			transpiler.setBlueprintKind( Blueprint.Kind.FILE );
		} else if ( classInfo.source() != null ) {
			// Adhoc source: key the blueprint by the same MD5 the boxpiler derives the
			// FQN from (IBoxpiler.MD5( sourceType + source )), so runtime lookups align.
			fileKey = IBoxpiler.MD5( classInfo.sourceType().toString() + classInfo.source() );
			Blueprint sourceBp = new Blueprint( spanDefs, Blueprint.Kind.SOURCE );
			transpiler.setFileId( runtime.getCodeProfilerService().registerBlueprintForSource( fileKey, sourceBp ) );
			transpiler.setBlueprintKind( Blueprint.Kind.SOURCE );
		}
	}

	private ParsingResult parseClassInfo( ClassInfo info ) {
		if ( info.resolvedFilePath() != null ) {
			return parseOrFail( info.resolvedFilePath().absolutePath().toFile() );
		} else if ( info.source() != null ) {
			return parseOrFail( info.source(), info.sourceType(), info.isClass() );
		}
		return null;
	}

}
