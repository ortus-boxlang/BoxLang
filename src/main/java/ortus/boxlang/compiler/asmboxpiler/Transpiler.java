package ortus.boxlang.compiler.asmboxpiler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;

import ortus.boxlang.compiler.asmboxpiler.transformer.ReturnValueContext;
import ortus.boxlang.compiler.asmboxpiler.transformer.TransformerContext;
import ortus.boxlang.compiler.asmboxpiler.transformer.statement.BoxInterfaceTransformer;
import ortus.boxlang.compiler.ast.BoxExpression;
import ortus.boxlang.compiler.ast.BoxInterface;
import ortus.boxlang.compiler.ast.BoxNode;
import ortus.boxlang.compiler.ast.BoxStaticInitializer;
import ortus.boxlang.compiler.ast.Point;
import ortus.boxlang.compiler.ast.expression.BoxIdentifier;
import ortus.boxlang.compiler.ast.expression.BoxIntegerLiteral;
import ortus.boxlang.compiler.ast.expression.BoxStringInterpolation;
import ortus.boxlang.compiler.ast.expression.BoxStringLiteral;
import ortus.boxlang.compiler.ast.statement.BoxAnnotation;
import ortus.boxlang.compiler.ast.statement.BoxDocumentationAnnotation;
import ortus.boxlang.compiler.ast.statement.BoxProperty;
import ortus.boxlang.runtime.loader.ClassLocator;
import ortus.boxlang.runtime.loader.ImportDefinition;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.services.Blueprint;
import ortus.boxlang.runtime.services.CodeProfilerService;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.Struct;
import ortus.boxlang.runtime.types.exceptions.BoxRuntimeException;

public abstract class Transpiler implements ITranspiler {

	private final HashMap<String, String>					properties				= new HashMap<String, String>();
	private final HashMap<String, List<AbstractInsnNode>>	udfs					= new HashMap<String, List<AbstractInsnNode>>();
	private Map<String, BoxExpression>						keys					= new LinkedHashMap<String, BoxExpression>();
	private Map<String, ClassNode>							auxiliaries				= new LinkedHashMap<String, ClassNode>();
	/**
	 * Registry of named local classes defined inside a script or template.
	 * Maps the simple class name (alias) to the Java class name of the compiled auxiliary class.
	 * e.g. "Person" -&gt; "boxgenerated/scripts/MyScript$LocalClass$Person"
	 */
	private Map<String, String>								localClasses			= new LinkedHashMap<String, String>();
	private List<TryCatchBlockNode>							tryCatchBlockNodes		= new ArrayList<TryCatchBlockNode>();
	private int												lambdaCounter			= 0;
	private int												closureCounter			= 0;
	private int												componentCounter		= 0;
	private int												functionBodyCounter		= 0;
	private List<ImportDefinition>							imports					= new ArrayList<>();
	/**
	 * Stores local-class imports that carry a resolved {@code Class<?>} reference.
	 * Each entry is {@code {alias, internalClassName}}. At code-generation time these
	 * are emitted as {@link ImportDefinition#fromClassRef(String, String, Class)} calls.
	 */
	private List<String[]>									localClassRefImports	= new ArrayList<>();
	private List<MethodContextTracker>						methodContextTrackers	= new ArrayList<MethodContextTracker>();
	private List<BoxStaticInitializer>						staticInitializers		= new ArrayList<>();
	private ClassNode										owningClassNode			= null;
	/**
	 * Tracks all function names for which an invokeFunction_* static method has been generated,
	 * including static functions. This prevents duplicate method generation when the same function
	 * is encountered through multiple AST traversal paths (e.g., tag-based CFC with cfscript blocks).
	 */
	private Set<String>										compiledFunctionNames	= new HashSet<>();
	/**
	 * Storage for UDF implementations: maps function name (Key) to the instantiation bytecode
	 * that creates a new UDF instance with a method reference to the static invoker.
	 */
	private Map<Key, List<AbstractInsnNode>>				udfInstantiations		= new LinkedHashMap<>();

	/**
	 * Storage for Lambda implementations: list of instantiation bytecodes
	 * that create new Lambda instances with method references to the static invokers.
	 */
	private List<List<AbstractInsnNode>>					lambdaInstantiations	= new ArrayList<>();

	/**
	 * Storage for Closure implementations: list of instantiation bytecodes
	 * that create new ClosureDefinition instances with method references to the static invokers.
	 */
	private List<List<AbstractInsnNode>>					closureInstantiations	= new ArrayList<>();
	/**
	 * Manually debugging properties
	 */
	private Map<String, LabelNode>							breaks					= new LinkedHashMap<>();
	private Map<String, LabelNode>							continues				= new LinkedHashMap<>();

	/**
	 * Whether code-profiling instrumentation is enabled for this compilation.
	 * Set by the boxpiler from {@code Configuration.codeProfilerEnabled}. When false,
	 * no span registry is built and no {@code mark} instructions are emitted.
	 */
	private boolean											profilingEnabled		= false;

	/**
	 * Whether INCLUSIVE call-site timing (the additive {@code markEnter}/{@code markExit}
	 * brackets around BoxLang invocations) is emitted. Purely additive to the base
	 * span marks; toggling it lets benchmarks compare the base instrumentation against
	 * the inclusive-timing instrumentation. Static so a harness can flip it before a
	 * fresh compile. Only meaningful when {@link #profilingEnabled} is true.
	 */
	private static volatile boolean							inclusiveTimingEnabled	= true;

	/**
	 * Enable/disable emission of the inclusive call-timing brackets. Static: set
	 * before compiling so a benchmark can A/B the base vs inclusive instrumentation.
	 *
	 * @param enabled whether to emit the inclusive call-site brackets
	 */
	public static void setInclusiveTimingEnabled( boolean enabled ) {
		inclusiveTimingEnabled = enabled;
	}

	/**
	 * Whether inclusive call-timing brackets are currently enabled for compilation.
	 *
	 * @return true when inclusive call timing is emitted
	 */
	public static boolean isInclusiveTimingEnabled() {
		return inclusiveTimingEnabled;
	}

	/**
	 * The code profiler blueprint KEY for this compilation — the normalized file
	 * path (or source hash for adhoc source). This String IS the blueprint's id;
	 * it is stored as a static field on the instrumented class and passed as the
	 * first arg of every {@code mark(id, spanId)} instruction.
	 */
	private String				fileId			= null;

	/**
	 * Source-position -> span id map, built during Pass A (span detection).
	 * Keyed by packed start position (line/col). Pass B looks up a node's span id
	 * from its start position to emit the matching mark.
	 */
	private Map<Long, Integer>	spanIds			= new HashMap<>();

	/**
	 * Span ids already given a {@code mark} instruction in this compilation. Several
	 * AST nodes can share a span's start position (e.g. a statement and the call
	 * inside it), so we emit at most one mark per span to keep counts exact.
	 */
	private Set<Integer>		emittedMarks	= new HashSet<>();

	/**
	 * Set a property
	 *
	 * @param key   key of the Property
	 * @param value value of the Property
	 */
	public void setProperty( String key, String value ) {
		properties.put( key, value );
	}

	public void setOwningClass( ClassNode node ) {
		owningClassNode = node;
	}

	public ClassNode getOwningClass() {
		return owningClassNode;
	}

	/**
	 * Whether profiling instrumentation is enabled for this compilation.
	 *
	 * @return {@code true} if instrumentation is on
	 */
	public boolean isProfilingEnabled() {
		return profilingEnabled;
	}

	/**
	 * Set whether profiling instrumentation is enabled for this compilation.
	 *
	 * @param profilingEnabled enable/disable
	 */
	public void setProfilingEnabled( boolean profilingEnabled ) {
		this.profilingEnabled = profilingEnabled;
	}

	/**
	 * The code profiler blueprint KEY for this compilation's blueprint.
	 *
	 * @return the blueprint key (file path or source hash), or null if not registered
	 */
	public String getFileId() {
		return fileId;
	}

	/**
	 * Set the code profiler blueprint KEY for this compilation's blueprint.
	 *
	 * @param fileId the blueprint key (file path or source hash) returned by the
	 *               code profiler service registration
	 */
	public void setFileId( String fileId ) {
		this.fileId = fileId;
	}

	/**
	 * The name of the static field that holds this class's profiler blueprint key
	 * (id). Added to every instrumented class so the {@code mark} bytecode can
	 * load the id WITHOUT a per-file LDC — the field is the single, canonical store.
	 */
	public static final String	PROFILER_ID_FIELD			= "codeProfilerId";

	/**
	 * The name of the static field holding this class's {@link Blueprint}. Added to
	 * every instrumented class (set at {@code <clinit>} from the blueprint the
	 * registration call returns). Each {@code mark}/{@code markEnd} passes this
	 * reference so a blueprint cleared by {@link CodeProfilerService#reset()} is
	 * RE-REGISTERED on demand by the class's own marks — the class does not need to
	 * re-run {@code <clinit>}.
	 */
	public static final String	PROFILER_BLUEPRINT_FIELD	= "codeProfilerBlueprint";

	/**
	 * Whether this compilation currently has a registered blueprint key (profiling on).
	 *
	 * @return true if profiling is enabled AND a blueprint key is set
	 */
	public boolean hasProfilerId() {
		return profilingEnabled && fileId != null;
	}

	/**
	 * Emit a single-span {@code mark}: {@code CodeProfilerService.mark(id, spanId)}
	 * where {@code id} is this class's {@link #PROFILER_ID_FIELD} static field.
	 *
	 * @param spanId the span id within this blueprint
	 *
	 * @return the instructions, or an empty list when profiling is off
	 */
	public List<AbstractInsnNode> emitMark( int spanId ) {
		if ( !hasProfilerId() ) {
			return List.of();
		}
		return AsmHelper.invokeStaticMark( getProperty( "classTypeInternal" ), PROFILER_ID_FIELD, PROFILER_BLUEPRINT_FIELD, spanId );
	}

	/**
	 * Emit the markEnd close-interval instruction:
	 * {@code CodeProfilerService.markEnd(id)}.
	 *
	 * @return the instructions, or an empty list when profiling is off
	 */
	public List<AbstractInsnNode> emitMarkEnd() {
		if ( !hasProfilerId() ) {
			return List.of();
		}
		return AsmHelper.invokeStaticMarkEnd( getProperty( "classTypeInternal" ), PROFILER_ID_FIELD, PROFILER_BLUEPRINT_FIELD );
	}

	/**
	 * Emit a call-site bracket OPEN for INCLUSIVE timing:
	 * {@code CodeProfilerService.markEnter(id, spanId, blueprint)}. Emitted just
	 * before a BoxLang invocation so the call's whole elapsed time (including the
	 * called subtree) is charged to the call-site span's {@code inclusiveNanos}.
	 *
	 * @param spanId the call-site span id within this blueprint
	 *
	 * @return the instructions, or an empty list when profiling is off
	 */
	public List<AbstractInsnNode> emitMarkEnter( int spanId ) {
		return emitMarkEnter( spanId, null );
	}

	/**
	 * Emit a call-site bracket OPEN for INCLUSIVE timing WITH its atomic shell members
	 * (the {@code callee(} head and the {@code )} tail): {@code markEnter(id, spanId,
	 * blueprint, shellSpans)}. On exit each shell member is charged the call-site
	 * span's inclusive time, so the {@code )} span reports the SAME on-stack time as
	 * the head. Trailing/duplicate members are passed straight through; a group of
	 * one (or none) is treated as no shell.
	 *
	 * @param spanId     the call-site span id within this blueprint
	 * @param shellSpans the call's atomic shell span ids, or null
	 *
	 * @return the instructions, or an empty list when profiling is off
	 */
	public List<AbstractInsnNode> emitMarkEnter( int spanId, int[] shellSpans ) {
		if ( !hasProfilerId() || spanId < 0 || !inclusiveTimingEnabled ) {
			return List.of();
		}
		// Only a real SHELL (head + at least one more member) is worth batching.
		int[] shell = shellSpans != null && shellSpans.length > 1 ? shellSpans : null;
		return AsmHelper.invokeStaticMarkEnter( getProperty( "classTypeInternal" ), PROFILER_ID_FIELD, PROFILER_BLUEPRINT_FIELD, spanId, shell );
	}

	/**
	 * Resolve the span id whose start position matches the given node's start, or -1
	 * when profiling is off, the node has no position, or no span starts there. Used
	 * to bracket BoxLang invocations for inclusive timing.
	 *
	 * @param node the node whose start position identifies the span
	 *
	 * @return the span id, or -1
	 */
	public int spanIdOf( BoxNode node ) {
		if ( !hasProfilerId() || node == null || node.getPosition() == null || node.getPosition().getStart() == null ) {
			return -1;
		}
		Point	p		= node.getPosition().getStart();
		long	packed	= ( ( long ) p.getLine() << 32 ) | ( p.getColumn() & 0xFFFFFFFFL );
		return getSpanId( packed );
	}

	/**
	 * Resolve the span id to bracket a CALL at the given node: the span STARTING at
	 * the node when one exists, otherwise the INNERMOST span CONTAINING the node's
	 * start. Invocations embedded in a larger expression — e.g. the FIRST call in
	 * {@code a = tick() + tick() + tick() + tick()}, which sits inside the leading
	 * span {@code a = tick() + } (starting at {@code a}, not at the call) — do not
	 * start a span, so without this fallback they get NO inclusive bracket and the
	 * line under-counts its calls. The enclosing span's bracket still measures just
	 * the one call (markEnter is immediately before the invoke, markExit immediately
	 * after), so charging it there is correct.
	 *
	 * @param node the node whose position identifies the call span
	 *
	 * @return the span id to bracket, or -1 when profiling is off / no span contains it
	 */
	public int callSpanIdOf( BoxNode node ) {
		if ( !hasProfilerId() || node == null || node.getPosition() == null || node.getPosition().getStart() == null ) {
			return -1;
		}
		int exact = spanIdOf( node );
		if ( exact >= 0 ) {
			return exact;
		}
		Point	p		= node.getPosition().getStart();
		long	packed	= ( ( long ) p.getLine() << 32 ) | ( p.getColumn() & 0xFFFFFFFFL );
		return getContainingSpanId( packed );
	}

	/**
	 * The id of the INNERMOST registered executable span that CONTAINS the given
	 * packed source position, or -1 when none does. "Innermost" = the containing span
	 * with the latest start position (a nested body span beats the shell that holds
	 * it). Used by {@link #callSpanIdOf} to bracket a call that does not itself start
	 * a span.
	 *
	 * @param packedStart the packed (line, col) position to locate
	 *
	 * @return the containing span id, or -1
	 */
	public int getContainingSpanId( long packedStart ) {
		int		line	= ( int ) ( packedStart >> 32 );
		int		col		= ( int ) packedStart;
		long	bestKey	= -1L;
		for ( int i = 0; i < this.spanDefs.size(); i++ ) {
			Blueprint.SpanDef s = this.spanDefs.get( i );
			if ( !s.executable() ) {
				continue;
			}
			boolean	afterStart	= line > s.startLine() || ( line == s.startLine() && col >= s.startCol() );
			boolean	beforeEnd	= line < s.endLine() || ( line == s.endLine() && col <= s.endCol() );
			if ( !afterStart || !beforeEnd ) {
				continue;
			}
			long key = ( ( long ) s.startLine() << 32 ) | ( s.startCol() & 0xFFFFFFFFL );
			if ( key > bestKey ) {
				bestKey = key;
			}
		}
		return bestKey < 0 ? -1 : getSpanId( bestKey );
	}

	/**
	 * Emit a call-site bracket CLOSE for inclusive timing:
	 * {@code CodeProfilerService.markExit(id, blueprint)}.
	 *
	 * @return the instructions, or an empty list when profiling is off
	 */
	public List<AbstractInsnNode> emitMarkExit() {
		if ( !hasProfilerId() ) {
			return List.of();
		}
		return AsmHelper.invokeStaticMarkExit( getProperty( "classTypeInternal" ), PROFILER_ID_FIELD, PROFILER_BLUEPRINT_FIELD );
	}

	/**
	 * Emit {@code CodeProfilerService.markDepth()} — the current call-bracket depth,
	 * captured at a method's entry for its catch-all unwinder.
	 *
	 * @return the instructions, or an empty list when profiling is off
	 */
	public List<AbstractInsnNode> emitMarkDepth() {
		if ( !hasProfilerId() ) {
			return List.of();
		}
		return AsmHelper.invokeStaticMarkDepth();
	}

	/**
	 * Emit an atomic shell mark covering several spans:
	 * {@code CodeProfilerService.mark(id, int... spanIds)}.
	 *
	 * @param spanIds the shell spans to batch, in source order
	 *
	 * @return the instructions, or an empty list when profiling is off
	 */
	public List<AbstractInsnNode> emitMarkVarargs( int[] spanIds ) {
		if ( !hasProfilerId() ) {
			return List.of();
		}
		return AsmHelper.invokeStaticMarkVarargs( getProperty( "classTypeInternal" ), PROFILER_ID_FIELD, PROFILER_BLUEPRINT_FIELD, spanIds );
	}

	/**
	 * Emit a {@code mark(fileId, ...braceGroup)} for a construct's braces. Pass A
	 * registers a construct's header + closing brace as a span GROUP keyed by the
	 * construct keyword position.
	 * <p>
	 * The {@code consume} flag matters when the SAME group is compiled into
	 * multiple bytecode copies of which only one runs at runtime:
	 * <ul>
	 * <li>{@code catch} braces are CONSUMED ({@code true}) — each catch handler runs
	 * at most once, so the group is removed on first emission.</li>
	 * <li>{@code finally} braces are PEEKED ({@code false}) — the finally body (and
	 * thus its brace mark) is compiled into EVERY duplicated copy (return path,
	 * try-inline, each catch-inline, no-catch-matched and exception-handler), and
	 * only one runs at runtime, so every copy must be able to re-emit the group.</li>
	 * </ul>
	 * Emits nothing when profiling is disabled or no group exists at the position.
	 *
	 * @param nodes      the instruction list to append to
	 * @param keywordPos the construct keyword start position (group key)
	 * @param consume    whether to consume the group (catch) or peek (finally)
	 */
	public void emitBraceGroupMark( List<AbstractInsnNode> nodes, Point keywordPos, boolean consume ) {
		// No-op when profiling is disabled — never emit mark instructions otherwise.
		if ( !hasProfilerId() ) {
			return;
		}
		if ( keywordPos == null ) {
			return;
		}
		long	packed	= ( ( long ) keywordPos.getLine() << 32 ) | ( keywordPos.getColumn() & 0xFFFFFFFFL );
		int		spanId	= getSpanId( packed );
		int[]	group	= spanId < 0 ? null : ( consume ? takeSpanGroup( spanId ) : peekSpanGroup( spanId ) );
		if ( group != null ) {
			// Only emit if no member has been claimed yet (dedup across copies).
			boolean anyClaimed = false;
			for ( int member : group ) {
				if ( claimSpanMark( member ) ) {
					anyClaimed = true;
				}
			}
			if ( anyClaimed ) {
				nodes.addAll( emitMarkVarargs( group ) );
			}
		}
	}

	/**
	 * The {@link Blueprint.SpanDef} list discovered in Pass A (span detection).
	 * Embedded into the generated class's {@code <clinit>} so the class can
	 * self-register its blueprint on first LOAD (not just at compile time),
	 * surviving a runtime restart where in-memory blueprints are cleared.
	 */
	private List<Blueprint.SpanDef> spanDefs = List.of();

	/**
	 * Store the Pass A span definitions for embedding into {@code <clinit>}.
	 *
	 * @param spanDefs the ordered list of executable span definitions
	 */
	public void setSpanDefs( List<Blueprint.SpanDef> spanDefs ) {
		this.spanDefs = spanDefs != null ? spanDefs : List.of();
	}

	/**
	 * The Pass A span definitions to embed into the compiled class's {@code <clinit>}.
	 *
	 * @return the ordered executable span definitions
	 */
	public List<Blueprint.SpanDef> getSpanDefs() {
		return this.spanDefs;
	}

	/**
	 * The source file's last-modified time for this compilation, used to detect a
	 * newer blueprint (recompiled file) and replace stale span data on load.
	 */
	private long lastModified = 0L;

	/**
	 * Store the source file's last-modified time for embedding into {@code <clinit>}.
	 *
	 * @param lastModified the file mtime (0 for adhoc/source-hash blueprints)
	 */
	public void setLastModified( long lastModified ) {
		this.lastModified = lastModified;
	}

	/**
	 * The source file's last-modified time to embed with the blueprint.
	 *
	 * @return the file mtime
	 */
	public long getLastModified() {
		return this.lastModified;
	}

	/**
	 * The blueprint kind for this compilation (FILE path vs SOURCE hash). Carried
	 * onto the class's {@code <clinit>} self-registration so a SOURCE blueprint
	 * reloaded from disk is NOT re-registered as a bogus FILE path.
	 */
	private Blueprint.Kind blueprintKind = Blueprint.Kind.FILE;

	/**
	 * Store the blueprint kind for embedding into {@code <clinit>}.
	 *
	 * @param kind the blueprint kind (FILE or SOURCE)
	 */
	public void setBlueprintKind( Blueprint.Kind kind ) {
		this.blueprintKind = kind != null ? kind : Blueprint.Kind.FILE;
	}

	/**
	 * The blueprint kind to embed with the self-registration.
	 *
	 * @return the blueprint kind
	 */
	public Blueprint.Kind getBlueprintKind() {
		return this.blueprintKind;
	}

	/**
	 * Register a source span (by its packed start position) for this compilation.
	 * Assigns the next sequential span id.
	 *
	 * @param packedStart packed (line, col) start position
	 *
	 * @return the assigned span id
	 */
	public int registerSpan( long packedStart ) {
		int spanId = spanIds.size();
		spanIds.put( packedStart, spanId );
		return spanId;
	}

	/**
	 * Look up the span id for a node's source start position.
	 *
	 * @param packedStart packed (line, col) start position
	 *
	 * @return the span id, or -1 if the position is not a span start
	 */
	public int getSpanId( long packedStart ) {
		return spanIds.getOrDefault( packedStart, -1 );
	}

	/**
	 * Claim a span for mark emission. Returns {@code true} the first time a span's
	 * mark is emitted for this compilation, {@code false} for every later request.
	 * Several AST nodes can share a span's start position (e.g. a statement and the
	 * call inside it), so only the first gets a mark instruction — keeping counts exact.
	 *
	 * @param spanId the span id
	 *
	 * @return true if this compilation has not yet emitted a mark for the span
	 */
	public boolean claimSpanMark( int spanId ) {
		return emittedMarks.add( spanId );
	}

	/**
	 * Span ids grouped into an atomic shell unit. The identified group — the head +
	 * interstitial + tail span fragments of a declaration shell split at lazy
	 * defaults — runs all-or-nothing at declaration, so the transformer emits a
	 * single varargs {@code mark(fileId, ...group)} instead of N marks. Keyed by the
	 * first (head) span id.
	 */
	private Map<Integer, int[]> spanGroups = new java.util.HashMap<>();

	/**
	 * Register an atomic shell span group. The group's first span id becomes the key
	 * so the transform hook for the statement (whose start lands on the head shell
	 * span) can look it up and batch the whole group.
	 *
	 * @param spanIds the shell span ids, in source order (head first)
	 */
	public void registerSpanGroup( int[] spanIds ) {
		if ( spanIds != null && spanIds.length > 0 ) {
			this.spanGroups.put( spanIds[ 0 ], spanIds );
		}
	}

	/**
	 * Look up and consume an atomic shell span group whose first span is the given id.
	 * Returns the full group (or null if the id is not a group head).
	 *
	 * @param spanId the first span id of the group
	 *
	 * @return the full group, or null if not a group head
	 */
	public int[] takeSpanGroup( int spanId ) {
		return this.spanGroups.remove( spanId );
	}

	/**
	 * The CALL SHELL members keyed by the call's head span id — the atomic shell
	 * fragments ({@code callee(} head + {@code )} tail) of a call, used to charge the
	 * call-site bracket's INCLUSIVE time to the WHOLE shell, so the {@code )} span
	 * reports the SAME on-stack time as the head. Unlike {@link #spanGroups}, this is
	 * NEVER consumed (the flat mark path consumes the group for colouring), so the
	 * transformer can always read it.
	 */
	private Map<Integer, int[]> callShells = new java.util.HashMap<>();

	/**
	 * Register a call's atomic shell members, keyed by the head span id. Idempotent;
	 * see {@link #peekCallShell}.
	 *
	 * @param headSpanId the call head span id (the {@code callee(} span)
	 * @param shellSpans the shell member span ids, in source order (head first)
	 */
	public void registerCallShell( int headSpanId, int[] shellSpans ) {
		if ( shellSpans != null && shellSpans.length > 1 ) {
			this.callShells.put( headSpanId, shellSpans );
		}
	}

	/**
	 * The call's atomic shell members for a head span id, WITHOUT consuming them (see
	 * {@link #registerCallShell}).
	 *
	 * @param headSpanId the call head span id (or the call-site span id used by the bracket)
	 *
	 * @return the shell member span ids, or null when the call has no distinct shell
	 */
	public int[] peekCallShell( int headSpanId ) {
		return this.callShells.get( headSpanId );
	}

	/**
	 * Span ids that head a call shell whose OWN transformer emits the shell mark (a
	 * tag/component), or that head a CLASS/INTERFACE shell whose mark is emitted by
	 * the class/interface transformer's {@code <clinit>} emitter, so the generic
	 * statement-start mark hook must SKIP them — otherwise the shell head is marked
	 * twice, or (worse) the shell group is consumed at a statement site that merely
	 * shares the shell's start position. Function-call shells are NOT in this set
	 * (the generic hook marks them normally).
	 */
	private final java.util.Set<Integer> selfMarkedShellHeads = new java.util.HashSet<>();

	/**
	 * Mark a shell head as SELF-MARKED: its construct's transformer emits the shell
	 * mark itself, so the generic statement-start hook must not also mark it.
	 *
	 * @param headSpanId the shell head span id
	 */
	public void markShellSelfMarked( int headSpanId ) {
		this.selfMarkedShellHeads.add( headSpanId );
	}

	/**
	 * Whether a span heads a shell whose transform self-marks (see
	 * {@link #markShellSelfMarked}).
	 *
	 * @param headSpanId the span id to test
	 *
	 * @return true when the generic mark hook must skip this span
	 */
	public boolean isShellSelfMarked( int headSpanId ) {
		return this.selfMarkedShellHeads.contains( headSpanId );
	}

	/**
	 * Look up an atomic span group WITHOUT consuming it. Used when the same group
	 * must be emitted in MULTIPLE bytecode copies (e.g. a finally block compiled
	 * both inline and in the exception handler — only one runs at runtime, so both
	 * copies need the mark).
	 *
	 * @param spanId the first span id of the group
	 *
	 * @return the full group, or null if not a group head
	 */
	public int[] peekSpanGroup( int spanId ) {
		return this.spanGroups.get( spanId );
	}

	/**
	 * Node whose own generic span mark is currently suppressed during a scoped
	 * transform (see {@link #transformWithoutOwnSpanMark}). Null when no
	 * transform is currently suppressing its own mark.
	 */
	private BoxNode suppressOwnSpanMarkFor = null;

	/**
	 * Transform a node while suppressing the generic span mark that would
	 * normally be emitted for the node itself. Nested nodes (for example a
	 * lazily compiled default expression) still emit their own marks.
	 *
	 * @param node    the node to transform
	 * @param context the transformer context
	 *
	 * @return the transformed bytecode without the node's own span mark
	 */
	public List<AbstractInsnNode> transformWithoutOwnSpanMark( BoxNode node, TransformerContext context ) {
		BoxNode previous = this.suppressOwnSpanMarkFor;
		this.suppressOwnSpanMarkFor = node;
		try {
			return transform( node, context );
		} finally {
			this.suppressOwnSpanMarkFor = previous;
		}
	}

	/**
	 * Whether the generic span mark hook is suppressed for the given node.
	 *
	 * @param node the node being transformed
	 *
	 * @return true when this node's own span mark must be skipped
	 */
	public boolean isOwnSpanMarkSuppressed( BoxNode node ) {
		return node == this.suppressOwnSpanMarkFor;
	}

	/**
	 * Claim and emit the profiler mark for a node's own span, including an
	 * atomic shell group headed by that span. Emits nothing when profiling is
	 * disabled, the node has no mapped span, or its span was already claimed.
	 *
	 * @param node the node whose own span should be marked
	 *
	 * @return the mark instructions, or an empty list when nothing is emitted
	 */
	public List<AbstractInsnNode> emitOwnSpanMark( BoxNode node ) {
		if ( !isProfilingEnabled() || node == null || node.getPosition() == null || node instanceof BoxStaticInitializer ) {
			return List.of();
		}
		long	packed	= ( ( long ) node.getPosition().getStart().getLine() << 32 )
		    | ( node.getPosition().getStart().getColumn() & 0xFFFFFFFFL );
		int		spanId	= getSpanId( packed );
		if ( spanId < 0 || isShellSelfMarked( spanId ) ) {
			return List.of();
		}
		int[] group = takeSpanGroup( spanId );
		if ( group != null ) {
			List<Integer> fresh = new ArrayList<>();
			for ( int member : group ) {
				if ( claimSpanMark( member ) ) {
					fresh.add( member );
				}
			}
			if ( !fresh.isEmpty() ) {
				return emitMarkVarargs( fresh.stream().mapToInt( Integer::intValue ).toArray() );
			}
			return List.of();
		}
		if ( claimSpanMark( spanId ) ) {
			return emitMark( spanId );
		}
		return List.of();
	}

	/**
	 * The property-DEFAULT span ids of the current class, collected in Pass A.
	 * Property defaults are HOISTED — {@code BoxClassSupport.defaultProperties()}
	 * applies them in the pseudo-constructor — so the class transformer emits ONE
	 * varargs {@code mark(fileId, ...propertyDefaults)} at that call site.
	 */
	private int[] propertyDefaultSpans;

	/**
	 * Register the class's property-default span ids (atomic hoisted group).
	 *
	 * @param spanIds the property default span ids, in source order
	 */
	public void registerPropertyDefaultSpans( int[] spanIds ) {
		this.propertyDefaultSpans = spanIds;
	}

	/**
	 * The registered property-default span ids (or null if none).
	 *
	 * @return the property default span ids
	 */
	public int[] getPropertyDefaultSpans() {
		return this.propertyDefaultSpans;
	}

	/**
	 * An immutable snapshot of the profiler mark-emission state, taken before
	 * transforming a DUPLICATED AST body (e.g. a {@code finally} body compiled
	 * into several bytecode copies). It captures BOTH the claimed-mark set AND the
	 * span-GROUP map, because transforming one copy both CLAIMS marks
	 * ({@link #claimSpanMark}) AND CONSUMES span groups ({@link #takeSpanGroup});
	 * restoring only the marks leaves groups consumed, so later copies emit only
	 * the group HEAD and leave the rest missed on the path that actually runs.
	 *
	 * @param emittedMarks the claimed span-mark ids at snapshot time
	 * @param spanGroups   the registered span groups (id → member ids) at snapshot time
	 */
	public record SpanMarkSnapshot( Set<Integer> emittedMarks, Map<Integer, int[]> spanGroups ) {
	}

	/**
	 * Snapshot the profiler mark-emission state claimed so far in this compilation.
	 * Used by transformers that duplicate the same AST (e.g. a {@code finally} body,
	 * which is compiled both inline and in the exception handler) so the duplicated
	 * copy can reclaim the marks AND re-consume the span groups, emitting the full
	 * set on its own execution path.
	 *
	 * @return a defensive snapshot of the claimed-mark ids and span groups
	 */
	public SpanMarkSnapshot snapshotEmittedMarks() {
		return new SpanMarkSnapshot( new HashSet<>( this.emittedMarks ), new java.util.HashMap<>( this.spanGroups ) );
	}

	/**
	 * Restore the profiler mark-emission state to a prior snapshot, releasing any
	 * marks claimed AND any span groups consumed since. Call with the snapshot
	 * taken before transforming a duplicated AST body so the duplicate copy's marks
	 * and groups can be re-claimed/re-consumed and emitted.
	 *
	 * @param snapshot the snapshot previously returned by {@link #snapshotEmittedMarks()}
	 */
	public void restoreEmittedMarks( SpanMarkSnapshot snapshot ) {
		this.emittedMarks.clear();
		this.emittedMarks.addAll( snapshot.emittedMarks() );
		// Restore the group map IN PLACE (it may be SHARED with child transpilers
		// via adoptProfilingContext — reassigning would detach them) so consumed
		// groups become re-consumable by the duplicate copy.
		this.spanGroups.clear();
		this.spanGroups.putAll( snapshot.spanGroups() );
	}

	/**
	 * Adopt the profiling context of another transpiler (the OUTER script/class).
	 * A local class compiles as a separate auxiliary JVM class, but from the
	 * USER's perspective its code is part of the container script — so its marks
	 * must land on the SAME fileId and span-id mapping as the outer source, not a
	 * synthetic per-class blueprint.
	 * <p>
	 * After this call, the child's {@code mark} emission targets the outer file's
	 * counters: {@link #getFileId()} returns the outer fileId, and
	 * {@link #getSpanId(long)} resolves positions through the OUTER span registry
	 * (which already includes the local class's spans from the parent's Pass A).
	 *
	 * @param outer the transpiler whose profiling context to share
	 */
	public void adoptProfilingContext( Transpiler outer ) {
		this.fileId					= outer.fileId;
		this.spanIds				= outer.spanIds;
		this.profilingEnabled		= outer.profilingEnabled;
		// Marks claimed by the outer compilation already cover the class's spans
		// (the parent's Pass A walked the whole tree). Share the dedup set so the
		// child doesn't emit duplicate marks for the same span positions.
		this.emittedMarks			= outer.emittedMarks;
		// Property defaults are hoisted into the class's pseudo-constructor; the
		// child transforms that method, so it needs the span group the parent's
		// Pass A collected.
		this.propertyDefaultSpans	= outer.propertyDefaultSpans;
		// Span GROUPS (atomic shell/brace units) are also registered by the
		// parent's Pass A (e.g. the class shell + closing "}" group keyed by the
		// first annotation). The child's clinit emits those marks, so share the
		// group map too.
		this.spanGroups				= outer.spanGroups;
	}

	public boolean canReturn() {
		String returnType = getProperty( "returnType" );
		if ( returnType != null && !returnType.equals( "void" ) ) {
			return true;
		}
		return functionBodyCounter > 0;
	}

	public void incrementfunctionBodyCounter() {
		functionBodyCounter++;
	}

	public void decrementfunctionBodyCounter() {
		functionBodyCounter--;
	}

	public boolean isInsideComponent() {
		return componentCounter > 0;
	}

	public int getComponentCounter() {
		return componentCounter;
	}

	public void setComponentCounter( int counter ) {
		componentCounter = counter;
	}

	public void incrementComponentCounter() {
		componentCounter++;
	}

	public void decrementComponentCounter() {
		componentCounter--;
	}

	public ClassNode transpile( BoxInterface boxClass ) throws BoxRuntimeException {
		return BoxInterfaceTransformer.transpile( this, boxClass );
	}

	/**
	 * Get a Propoerty
	 *
	 * @param key key of the Property
	 *
	 * @return the value of the property or null if not defined
	 */
	public String getProperty( String key ) {
		return ( String ) properties.get( key );
	}

	public static Transpiler getTranspiler() {
		return new AsmTranspiler();
	}

	public List<AbstractInsnNode> transform( BoxNode node, TransformerContext context ) {
		return transform( node, context, ReturnValueContext.EMPTY );
	}

	public void addUDFRegistration( String name, List<AbstractInsnNode> nodes ) {
		this.udfs.put( name, nodes );
	}

	public boolean hasCompiledFunction( String name ) {
		return this.compiledFunctionNames.contains( name.toLowerCase() );
	}

	public void markFunctionCompiled( String name ) {
		this.compiledFunctionNames.add( name.toLowerCase() );
	}

	public List<AbstractInsnNode> getUDFRegistrations() {
		Optional<MethodContextTracker> tracker = getCurrentMethodContextTracker();
		return this.udfs.values().stream().flatMap( l -> {
			List<AbstractInsnNode> result = new ArrayList<>();
			if ( tracker.isPresent() ) {
				result.addAll( tracker.get().loadCurrentContext() );
			}
			result.addAll( l );
			return result.stream();
		} ).collect( Collectors.toList() );
	}

	public abstract List<AbstractInsnNode> transform( BoxNode node, TransformerContext context, ReturnValueContext returnValueContext );

	public int registerKey( BoxExpression key ) {
		String name;
		if ( key instanceof BoxStringLiteral str ) {
			name = str.getValue();
		} else if ( key instanceof BoxIntegerLiteral intr ) {
			name = intr.getValue();
		} else {
			throw new IllegalStateException( "Key must be a string or integer literal" );
		}
		// check if exists
		if ( keys.containsKey( name ) ) {
			return new ArrayList<>( keys.keySet() ).indexOf( name );
		}
		keys.put( name, key );
		return keys.size() - 1;
	}

	public Map<String, BoxExpression> getKeys() {
		return keys;
	}

	// TODO I don't think this actually needs to be optional I think I only ran into issues because I hadn't updated all the method visitor
	// areas to create a MethodContextTracker - this should be revisited
	public Optional<MethodContextTracker> getCurrentMethodContextTracker() {
		return methodContextTrackers.size() > 0 ? Optional.of( methodContextTrackers.getLast() ) : Optional.empty();
	}

	public void addMethodContextTracker( MethodContextTracker methodContextTracker ) {
		methodContextTrackers.add( methodContextTracker );
	}

	public void popMethodContextTracker() {
		methodContextTrackers.removeLast();
	}

	public List<TryCatchBlockNode> getTryCatchStack() {
		return tryCatchBlockNodes;
	}

	public void addTryCatchBlock( TryCatchBlockNode tryCatchBlockNode ) {
		tryCatchBlockNodes.add( tryCatchBlockNode );
	}

	public void clearTryCatchStack() {
		tryCatchBlockNodes = new ArrayList<TryCatchBlockNode>();
	}

	public void addBoxStaticInitializer( BoxStaticInitializer staticInitializer ) {
		this.staticInitializers.add( staticInitializer );
	}

	public List<BoxStaticInitializer> getBoxStaticInitializers() {
		return this.staticInitializers;
	}

	public Map<String, ClassNode> getAuxiliary() {
		return auxiliaries;
	}

	/**
	 * Register a named local class for the current compilation unit.
	 * Called during script/template transpilation, before the body is compiled.
	 *
	 * @param alias         the simple name as written in source (e.g. {@code "Person"})
	 * @param javaClassName the Java class name of the generated class
	 *                      (e.g. {@code "boxgenerated/scripts/MyScript$LocalClass$Person"})
	 */
	public void registerLocalClass( String alias, String javaClassName ) {
		this.localClasses.put( alias, javaClassName );
	}

	/**
	 * Returns the Java class name of a local class if the given alias refers to one, or
	 * {@code null} if it is not a local class.
	 *
	 * @param alias the simple name as written in source (e.g. {@code "Person"})
	 *
	 * @return the Java class name, or {@code null}
	 */
	public String getLocalClassName( String alias ) {
		return this.localClasses.get( alias );
	}

	/**
	 * Returns the map of all registered local classes.
	 *
	 * @return map of alias to Java internal class name
	 */
	public Map<String, String> getLocalClasses() {
		return this.localClasses;
	}

	public void setAuxiliary( String name, ClassNode classNode ) {
		auxiliaries.put( name, classNode );
		// if ( auxiliaries.putIfAbsent( name, classNode ) != null ) {
		// throw new IllegalArgumentException( "Auxiliary already registered: " + name );
		// }
	}

	public int incrementAndGetLambdaCounter() {
		return ++lambdaCounter;
	}

	public int incrementAndGetClosureCounter() {
		return ++closureCounter;
	}

	/**
	 * Get the map of UDF instantiation bytecodes keyed by function name.
	 */
	public Map<Key, List<AbstractInsnNode>> getUDFInstantiations() {
		return udfInstantiations;
	}

	/**
	 * Get the list of Lambda instantiation bytecodes.
	 */
	public List<List<AbstractInsnNode>> getLambdaInstantiations() {
		return lambdaInstantiations;
	}

	/**
	 * Get the list of Closure instantiation bytecodes.
	 */
	public List<List<AbstractInsnNode>> getClosureInstantiations() {
		return closureInstantiations;
	}

	public abstract List<List<AbstractInsnNode>> transformProperties( Type declaringType, List<BoxProperty> properties, String sourceType );

	/**
	 * Create a key and register it in the list compiled array of pre-calculated keys.
	 *
	 * @param expr the string name of the key
	 *
	 * @return a list of instructions that will create the key
	 */
	public List<AbstractInsnNode> createKey( String expr ) {
		return createKey( new BoxStringLiteral( expr, null, expr ) );
	}

	/**
	 * Create a key and register it in the list compiled array of pre-calculated keys.
	 *
	 * @param expr the Box expression name of the key
	 *
	 * @return a list of instructions that will create the key
	 */
	public List<AbstractInsnNode> createKey( BoxExpression expr ) {
		// If this key is a literal, we can optimize it
		if ( expr instanceof BoxStringLiteral || expr instanceof BoxIntegerLiteral ) {
			int pos = registerKey( expr );
			// Instead of Key.of(), we'll reference a static array of pre-created keys on the class
			return List.of( new FieldInsnNode(
			    Opcodes.GETSTATIC,
			    getProperty( "packageName" ).replace( '.', '/' )
			        + "/"
			        + getProperty( "classname" ),
			    "keys",
			    Type.getDescriptor( Key[].class ) ), new LdcInsnNode( pos ), new InsnNode( Opcodes.AALOAD ) );
		} else {
			// TODO: likely needs to retain return type info on transformed expression or extract from "expr"
			// Dynamic values will be created at runtime
			List<AbstractInsnNode> nodes = new ArrayList<>();
			nodes.addAll( transform( expr, TransformerContext.NONE, ReturnValueContext.VALUE ) );
			nodes.add( new MethodInsnNode( Opcodes.INVOKESTATIC,
			    Type.getInternalName( Key.class ),
			    "of",
			    Type.getMethodDescriptor( Type.getType( Key.class ), Type.getType( Object.class ) ),
			    false ) );
			return nodes;
		}
	}

	/**
	 * Create a key ad-hoc, without registering it in the list of pre-calculated keys.
	 *
	 * @param name the name of the key
	 *
	 * @return a list of instructions that will create the key
	 */
	public List<AbstractInsnNode> createKeyAdHoc( String name ) {
		return createKeyAdHoc( new BoxStringLiteral( name, null, name ) );
	}

	/**
	 * Create a key ad-hoc, without registering it in the list of pre-calculated keys.
	 *
	 * @param expr the Box expression name of the key
	 *
	 * @return a list of instructions that will create the key
	 */
	public List<AbstractInsnNode> createKeyAdHoc( BoxExpression expr ) {
		List<AbstractInsnNode> nodes = new ArrayList<>();
		nodes.addAll( transform(
		    expr,
		    TransformerContext.NONE,
		    ReturnValueContext.VALUE
		) );
		nodes.add( new MethodInsnNode( Opcodes.INVOKESTATIC,
		    Type.getInternalName( Key.class ),
		    "of",
		    Type.getMethodDescriptor( Type.getType( Key.class ), Type.getType( Object.class ) ),
		    false ) );
		return nodes;
	}

	public List<AbstractInsnNode> transformDocumentation( List<BoxDocumentationAnnotation> documentation ) {
		List<List<AbstractInsnNode>> members = new ArrayList<>();
		documentation.forEach( doc -> {
			List<AbstractInsnNode> annotationKey = createKey( doc.getKey().getValue() );
			members.add( annotationKey );
			List<AbstractInsnNode> value = transform( doc.getValue(), TransformerContext.NONE, ReturnValueContext.VALUE );
			members.add( value );
		} );
		if ( members.isEmpty() ) {
			return List.of( new FieldInsnNode( Opcodes.GETSTATIC,
			    Type.getInternalName( Struct.class ),
			    "EMPTY",
			    Type.getDescriptor( IStruct.class ) ) );
		} else {
			List<AbstractInsnNode> nodes = new ArrayList<>();
			nodes.addAll( AsmHelper.array( Type.getType( Object.class ), members ) );
			nodes.add( new MethodInsnNode( Opcodes.INVOKESTATIC,
			    Type.getInternalName( Struct.class ),
			    "linkedOfNonConcurrent",
			    Type.getMethodDescriptor( Type.getType( IStruct.class ), Type.getType( Object[].class ) ),
			    false ) );
			return nodes;
		}
	}

	public List<AbstractInsnNode> transformAnnotations( List<BoxAnnotation> annotations, Boolean defaultTrue, boolean onlyLiteralValues ) {
		List<List<AbstractInsnNode>> members = new ArrayList<>();

		annotations.forEach( annotation -> {
			List<AbstractInsnNode> annotationKey = createKey( annotation.getKey().getValue() );
			members.add( annotationKey );
			BoxExpression			thisValue	= annotation.getValue();
			List<AbstractInsnNode>	value;
			if ( thisValue != null ) {
				// Literal values are transformed directly
				if ( thisValue.isLiteral() ) {
					value = transform( thisValue, TransformerContext.NONE, ReturnValueContext.VALUE );
				}
				// gonna try commenting this out
				else if ( onlyLiteralValues ) {
					// Runtime expressions we just put this place holder text in for
					value = List.of( new LdcInsnNode( "<Runtime Expression>" ) );
				} else if ( thisValue instanceof BoxStringInterpolation bsi && bsi.getValues().size() == 1 ) {
					// A quoted attribute value with a single interpolation element isn't forced to a string.
					// Ex: <bx:myComponent foo="#complexValue#">
					// It's represented as a BoxStringInterpolation, but we DON'T want to use the actual string transformer
					// as it will force the output to be a string!!
					value = transform( bsi.getValues().get( 0 ), TransformerContext.NONE, ReturnValueContext.VALUE );
				} else {
					value = transform( thisValue, TransformerContext.NONE, ReturnValueContext.VALUE );
				}
			} else if ( defaultTrue ) {
				// Annotations in tags with no value default to true string (CF compat)
				value = List.of( new FieldInsnNode( Opcodes.GETSTATIC,
				    Type.getInternalName( Boolean.class ),
				    "TRUE",
				    Type.getDescriptor( Boolean.class ) ) );
			} else {
				// Annotations in script with no value default to empty string (CF compat)
				value = List.of( new LdcInsnNode( "" ) );
			}
			members.add( value );
		} );

		if ( annotations.isEmpty() ) {
			return List.of(
			    new TypeInsnNode( Opcodes.NEW, Type.getInternalName( Struct.class ) ),
			    new InsnNode( Opcodes.DUP ),
			    new MethodInsnNode( Opcodes.INVOKESPECIAL,
			        Type.getInternalName( Struct.class ),
			        "<init>",
			        Type.getMethodDescriptor( Type.VOID_TYPE ),
			        false )
			);
		} else {
			List<AbstractInsnNode> nodes = new ArrayList<>();
			nodes.addAll( AsmHelper.array( Type.getType( Object.class ), members ) );
			nodes.add( new MethodInsnNode( Opcodes.INVOKESTATIC,
			    Type.getInternalName( Struct.class ),
			    "linkedOfNonConcurrent",
			    Type.getMethodDescriptor( Type.getType( IStruct.class ), Type.getType( Object[].class ) ),
			    false ) );
			return nodes;
		}
	}

	public List<AbstractInsnNode> transformAnnotations( List<BoxAnnotation> annotations ) {
		return transformAnnotations( annotations, false, true );
	}

	// public LabelNode getCurrentBreak( String label ) {
	// return breaks.get( label == null ? "" : label );
	// }

	// public void setCurrentBreak( String label, LabelNode labelNode ) {
	// this.breaks.put( label == null ? "" : label, labelNode );
	// }

	// public void removeCurrentBreak( String label ) {
	// this.breaks.remove( label == null ? "" : label );
	// }

	// public LabelNode getCurrentContinue( String label ) {
	// return continues.get( label == null ? "" : label );
	// }

	// public void setCurrentContinue( String label, LabelNode labelNode ) {
	// this.continues.put( label == null ? "" : label, labelNode );
	// }

	// public void removeCurrentContinue( String label ) {
	// this.continues.remove( label == null ? "" : label );
	// }

	public void addImport( BoxExpression expression, BoxIdentifier alias ) {
		imports.add( ImportDefinition.parse( alias == null
		    ? expression.toString()
		    : ( expression + " as " + alias.getName() ) ) );
	}

	public List<List<AbstractInsnNode>> getImports() {
		return imports.stream().map( anImport -> {
			String importStr = anImport.resolverPrefix() != null
			    ? anImport.resolverPrefix() + ":" + anImport.className()
			    : anImport.className();
			if ( anImport.isModuleImport() ) {
				importStr += "@" + anImport.moduleName();
			}
			importStr += " as " + anImport.alias();
			return List.<AbstractInsnNode>of( new LdcInsnNode( importStr ) );
		} ).toList();
	}

	public boolean matchesImport( String token ) {
		/*
		 * Not supporting
		 * - java:System
		 * - java:java.lang.System
		 * - java.lang.System
		 *
		 * right now, just
		 *
		 * - System
		 *
		 * as all the other options require grammar changes or are more complicated to recognize
		 */
		return imports.stream().anyMatch( i -> token.equalsIgnoreCase( i.alias() ) || token.equalsIgnoreCase( i.className() ) )
		    || localClassRefImports.stream().anyMatch( entry -> token.equalsIgnoreCase( entry[ 0 ] ) );
	}

	/**
	 * Register a local-class import that should be emitted at runtime with a resolved {@code Class<?>}
	 * reference via {@link ImportDefinition#fromClassRef(String, String, Class)}.
	 *
	 * @param alias             the simple name of the local class (e.g. "Config")
	 * @param internalClassName the JVM internal name of the compiled class
	 */
	public void addLocalClassRefImport( String alias, String internalClassName ) {
		this.localClassRefImports.add( new String[] { alias, internalClassName } );
	}

	/**
	 * Returns bytecode instruction lists that each create an {@link ImportDefinition} via
	 * {@link ImportDefinition#fromClassRef(String, String, Class)} for every registered local-class import.
	 * Each inner list leaves one {@code ImportDefinition} on the stack.
	 *
	 * @return a list of instruction lists, one per local-class import
	 */
	public List<List<AbstractInsnNode>> getLocalClassRefImportNodes() {
		return this.localClassRefImports.stream().map( entry -> {
			String	alias				= entry[ 0 ];
			String	internalClassName	= entry[ 1 ];
			return List.<AbstractInsnNode>of(
			    new LdcInsnNode( ClassLocator.BX_PREFIX ),
			    new LdcInsnNode( alias ),
			    new LdcInsnNode( Type.getObjectType( internalClassName ) ),
			    new MethodInsnNode( Opcodes.INVOKESTATIC,
			        Type.getInternalName( ImportDefinition.class ),
			        "fromClassRef",
			        Type.getMethodDescriptor( Type.getType( ImportDefinition.class ),
			            Type.getType( String.class ), Type.getType( String.class ), Type.getType( Class.class ) ),
			        false )
			);
		} ).toList();
	}
}
