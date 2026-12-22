/**
 * [BoxLang]
 *
 * Copyright [2023] [Ortus Solutions, Corp]
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http:// //www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ortus.boxlang.compiler;

import static com.google.common.truth.Truth.assertThat;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import ortus.boxlang.compiler.asmboxpiler.ASMBoxpiler;
import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;
import ortus.boxlang.runtime.runnables.RunnableLoader;
import ortus.boxlang.runtime.services.Blueprint;
import ortus.boxlang.runtime.services.CodeProfilerService;
import ortus.boxlang.runtime.util.ResolvedFilePath;

/**
 * Tag-based CFML mirror of {@link CodeProfilerTemplateTest}: same boxpiler
 * code-profiling assertions, but the source is written as CFML template tags
 * ({@code <cfset>}, {@code <cfif>}, {@code <cfwhile>}, ...) and run through
 * {@code BoxRuntime.executeSource(source, context, BoxSourceType.CFTEMPLATE)}.
 * Everything else works the same; only the position-based span assertions
 * differ because the CF tag text moves the code relative to the Box tags.
 */
// Profiling instrumentation is ASM-boxpiler-specific; skip under the Java boxpiler.
@EnabledIf( "tools.CompilerUtils#isASMBoxpiler" )
class CodeProfilerCFTemplateTest {

	static BoxRuntime	runtime;
	CodeProfilerService	service;
	IBoxContext			context;
	boolean				prevProfiler;

	@BeforeAll
	static void setUp() {
		runtime = BoxRuntime.getInstance( true );
	}

	@BeforeEach
	void setup() {
		service											= runtime.getCodeProfilerService();
		context											= new ScriptingRequestBoxContext( runtime.getRuntimeContext() );
		prevProfiler									= runtime.getConfiguration().codeProfilerEnabled;
		runtime.getConfiguration().codeProfilerEnabled	= true;
		RunnableLoader.getInstance().getBoxpiler().clearPagePool();
		RunnableLoader.getInstance().getBoxpiler().clearClassFiles();
		service.setActive( true );
		service.reset();
	}

	@AfterEach
	void teardown() {
		runtime.getConfiguration().codeProfilerEnabled = prevProfiler;
		service.setActive( false );
		service.reset();
	}

	/**
	 * Build the normalized lowercase absolute-path blueprint key for a test resource.
	 *
	 * @param relativePath the class file path relative to the repo root
	 *
	 * @return the file-path key used to register the on-disk blueprint
	 */
	private String keyFor( String relativePath ) {
		Path absolute = Paths.get( relativePath ).toAbsolutePath().normalize();
		return absolute.toString();
	}

	@DisplayName( "It profiles the expression statement (tag)" )
	@Test
	void testExpressionStatement() {
		String source = """
		                <cfset x = 2 + 2>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String key = IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for ExpressionStatement
		// System.out.println( "=== dump ExpressionStatement" );
		// System.out.print( service.dumpSpans( key, source ) );

		assertThat( service.trackedBlueprints() ).containsKey( key );

		// Span 0 = the whole <cfset x = 2 + 2> statement (cols 0-17). Both operands
		// of + are literals (cannot throw), so they stay in ONE span — matching the
		// script form "2 + 2;". The trailing newline's static text buffer output is
		// NOT tracked as a span. So exactly one span.
		var spanDefs = service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 1 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 17, true ) );

		var spans = service.spansOnLine( key, 1 );
		assertThat( spans ).hasSize( 1 );
		assertThat( spans.get( 0 ).stats().count() ).isEqualTo( 1 );

		assertThat( service.lineAt( key, 1 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 1 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It profiles plain statements, one per line (tag)" )
	@Test
	void testPlainStatements() {
		String source = """
		                <cfset x = 1>
		                <cfset y = 2>
		                <cfset z = x + y>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for PlainStatements
		// System.out.println( "=== dump PlainStatements" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Three <cfset> statements; the binary z = x + y splits left/right around
		// the RHS, and the tag's closing ">" is its own span grouped with the head
		// (always GREEN). Static newline buffer outputs are not tracked.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 5 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 13, true ) );  // <cfset x = 1>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 13, true ) );  // <cfset y = 2>
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 15, true ) );  // <cfset z = x + >
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 3, 15, 3, 16, true ) ); // y (RHS)
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 3, 16, 3, 17, true ) ); // > (tag close)

		assertThat( service.spansOnLine( key, 1 ) ).hasSize( 1 );
		assertThat( service.spansOnLine( key, 1 ).get( 0 ).stats().count() ).isEqualTo( 1 );
		assertThat( service.spansOnLine( key, 2 ) ).hasSize( 1 );
		assertThat( service.spansOnLine( key, 2 ).get( 0 ).stats().count() ).isEqualTo( 1 );
		assertThat( service.spansOnLine( key, 3 ) ).hasSize( 3 );
		assertThat( service.spansOnLine( key, 3 ).get( 0 ).stats().count() ).isEqualTo( 1 );
		assertThat( service.spansOnLine( key, 3 ).get( 1 ).stats().count() ).isEqualTo( 1 );
		assertThat( service.spansOnLine( key, 3 ).get( 2 ).stats().count() ).isEqualTo( 1 );

		assertThat( service.lineAt( key, 1 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 1 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 2 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 2 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 3 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 3 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It profiles each ternary operand as its own span (tag)" )
	@Test
	void testTernary() {
		String source = """
		                <cfset bar = true>
		                <cfset baz = 1>
		                <cfset bum = 2>
		                <cfset x = bar ? baz : bum>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for Ternary
		// System.out.println( "=== dump Ternary" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: 3 <cfset> assignments (one span each) + the ternary statement
		// splits into 4 spans: "<cfset x = bar ? " | "baz : " | "bum" | ">".
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 7 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 18, true ) );  // <cfset bar = true>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 15, true ) );  // <cfset baz = 1>
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 15, true ) );  // <cfset bum = 2>
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 4, 0, 4, 17, true ) );  // <cfset x = bar ? >
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 4, 17, 4, 23, true ) ); // baz : (whenTrue)
		assertThat( spanDefs.get( 5 ) ).isEqualTo( new Blueprint.SpanDef( 4, 23, 4, 26, true ) ); // bum (whenFalse)
		assertThat( spanDefs.get( 6 ) ).isEqualTo( new Blueprint.SpanDef( 4, 26, 4, 27, true ) ); // > (tag close)

		// Pass B: bar=true so the whenTrue branch (baz) ran once; whenFalse (bum)
		// is MISSED (count 0). The tag's closing ">" ran with the tag (GREEN).
		assertThat( service.spanAt( key, 1, 1 ).stats().count() ).isEqualTo( 1 );
		assertThat( service.spanAt( key, 4, 1 ).stats().count() ).isEqualTo( 1 );   // x = bar ? cond
		assertThat( service.spanAt( key, 4, 18 ).stats().count() ).isEqualTo( 1 );  // baz ran
		assertThat( service.spanAt( key, 4, 24 ).stats().count() ).isEqualTo( 0 );  // bum missed
		assertThat( service.spanAt( key, 4, 26 ).stats().count() ).isEqualTo( 1 );  // > ran

		// Line-based: lines 1-4 covered once.
		for ( int line : new int[] { 1, 2, 3, 4 } ) {
			assertThat( service.lineAt( key, line ).covered() ).isTrue();
			assertThat( service.lineAt( key, line ).count() ).isEqualTo( 1 );
		}
	}

	@DisplayName( "It tracks rendered text and interpolation but skips blank buffer output (tag)" )
	@Test
	void testBufferOutputTextAndInterpolation() {
		String source = """
		                <cfoutput>
		                foo
		                #now()#
		                bar
		                </cfoutput>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for BufferOutputTextAndInterpolation
		// System.out.println( "=== dump BufferOutputTextAndInterpolation" );
		// System.out.print( service.dumpSpans( key, source ) );

		// The <cfoutput> body produces five spans:
		// 0: (1,0)-(1,10) the <cfoutput> open tag
		// 1: (1,10)-(3,0) the "\nfoo\n" text buffer (foo rendered output)
		// 2: (3,0)-(3,7) the #now()# interpolation (real expression)
		// 3: (3,7)-(5,0) the "\nbar\n" text buffer (bar rendered output)
		// 4: (5,0)-(5,11) the </cfoutput> close tag
		// The blank "\n" buffer after </cfoutput> is NOT tracked.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 5 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 10, true ) ); // <cfoutput>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 1, 10, 3, 0, true ) ); // "\nfoo\n"
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 7, true ) );    // #now()#
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 3, 7, 5, 0, true ) );   // "\nbar\n"
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 5, 0, 5, 11, true ) );   // </cfoutput>

		// Pass B: foo text, the interpolation, and bar text all executed once; the
		// <cfoutput> open/close tags each ran once.
		assertThat( service.spanAt( key, 1, 0 ).stats().count() ).isEqualTo( 1 );   // <cfoutput>
		assertThat( service.spanAt( key, 1, 10 ).stats().count() ).isEqualTo( 1 );  // foo
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 1 );   // #now()#
		assertThat( service.spanAt( key, 3, 7 ).stats().count() ).isEqualTo( 1 );   // bar
		assertThat( service.spanAt( key, 5, 0 ).stats().count() ).isEqualTo( 1 );   // </cfoutput>

		// Line-based: the interpolation line 3 is covered once. The text buffers' spans
		// are attributed to their source-line coordinates (line 1 for "\nfoo\n", line
		// 3 for "\nbar\n"), so they do not create separate coverage entries on the
		// visual foo/bar lines.
		assertThat( service.lineAt( key, 1 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 1 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 3 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 3 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It only marks statements that ran before a throw (tag)" )
	@Test
	void testThrow() {
		String source = """
		                <cfset i = 5>
		                <cfset i++>
		                <cfset i++>
		                <cfset i++>
		                <cfthrow message="boom">
		                <cfset i++>
		                <cfset i++>
		                <cfset i++>
		                <cfset i++>
		                <cfset i++>
		                """;
		try {
			runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );
		} catch ( RuntimeException e ) {
			// expected — the template throws mid-way
		}

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for Throw
		// System.out.println( "=== dump Throw" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: 10 executable spans — 4 <cfset> before the throw (lines 1-4), the
		// throw itself (line 5), and 5 after (lines 6-10).
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 10 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 13, true ) );  // <cfset i = 5>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 11, true ) );  // <cfset i++>
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 11, true ) );  // <cfset i++>
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 4, 0, 4, 11, true ) );  // <cfset i++>
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 5, 0, 5, 24, true ) );  // <cfthrow message="boom">
		assertThat( spanDefs.get( 5 ) ).isEqualTo( new Blueprint.SpanDef( 6, 0, 6, 11, true ) );  // <cfset i++>
		assertThat( spanDefs.get( 6 ) ).isEqualTo( new Blueprint.SpanDef( 7, 0, 7, 11, true ) );  // <cfset i++>
		assertThat( spanDefs.get( 7 ) ).isEqualTo( new Blueprint.SpanDef( 8, 0, 8, 11, true ) );  // <cfset i++>
		assertThat( spanDefs.get( 8 ) ).isEqualTo( new Blueprint.SpanDef( 9, 0, 9, 11, true ) );  // <cfset i++>
		assertThat( spanDefs.get( 9 ) ).isEqualTo( new Blueprint.SpanDef( 10, 0, 10, 11, true ) ); // <cfset i++>

		// Lines 1-5 ran (i=5 + three i++ + the throw); lines 6-10 never ran.
		for ( int line = 1; line <= 5; line++ ) {
			assertThat( service.lineAt( key, line ).covered() ).isTrue();
			assertThat( service.spanAt( key, line, 0 ).stats().count() ).isEqualTo( 1 );
		}
		for ( int line = 6; line <= 10; line++ ) {
			assertThat( service.lineAt( key, line ).covered() ).isFalse();
			assertThat( service.spanAt( key, line, 0 ).stats().count() ).isEqualTo( 0 );
		}
	}

	@DisplayName( "It splits each binary operand into its own span (tag)" )
	@Test
	void testBinaryChain() {
		String source = """
		                <cfset foo = "a">
		                <cfset bar = "b">
		                <cfset bum = "c">
		                <cfset quz = "d">
		                <cfset result = foo & bar & bum & quz>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for BinaryChain
		// System.out.println( "=== dump BinaryChain" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: 4 <cfset> assignments (one span each) + the chain statement splits
		// into 4 operands: "result = foo & " | "bar & " | "bum & " | "quz>".
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 8 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 17, true ) );  // <cfset foo = "a">
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 17, true ) );  // <cfset bar = "b">
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 17, true ) );  // <cfset bum = "c">
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 4, 0, 4, 17, true ) );  // <cfset quz = "d">
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 5, 0, 5, 22, true ) );  // result = foo &
		assertThat( spanDefs.get( 5 ) ).isEqualTo( new Blueprint.SpanDef( 5, 22, 5, 28, true ) ); // bar &
		assertThat( spanDefs.get( 6 ) ).isEqualTo( new Blueprint.SpanDef( 5, 28, 5, 34, true ) ); // bum &
		assertThat( spanDefs.get( 7 ) ).isEqualTo( new Blueprint.SpanDef( 5, 34, 5, 38, true ) ); // quz>

		// Pass B: the whole chain ran, every operand exactly once.
		assertThat( service.spanAt( key, 5, 0 ).stats().count() ).isEqualTo( 1 );   // result = foo
		assertThat( service.spanAt( key, 5, 22 ).stats().count() ).isEqualTo( 1 );  // bar
		assertThat( service.spanAt( key, 5, 28 ).stats().count() ).isEqualTo( 1 );  // bum
		assertThat( service.spanAt( key, 5, 34 ).stats().count() ).isEqualTo( 1 );  // quz

		assertThat( service.lineAt( key, 5 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 5 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It stops covering spans after a mid-statement throw (tag)" )
	@Test
	void testBinaryChainWithThrow() {
		String source = """
		                <cfset foo = "a">
		                <cfset bar = "b">
		                <cfset result = foo & ( function() { throw( "boom" ); } )() & bar>
		                """;
		try {
			runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );
		} catch ( RuntimeException e ) {
			// expected — the IIFE throws mid-chain
		}

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for BinaryChainWithThrow
		// System.out.println( "=== dump BinaryChainWithThrow" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: 2 <cfset> assignments + the chain splits into foo / the IIFE
		// (whose body throw is its own span) / bar. 8 spans in source order.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 8 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 17, true ) ); // <cfset foo = "a">
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 17, true ) ); // <cfset bar = "b">
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 22, true ) ); // head + foo + " & ("
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 3, 22, 3, 35, true ) ); // closure shell
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 3, 37, 3, 52, true ) ); // throw body
		assertThat( spanDefs.get( 5 ) ).isEqualTo( new Blueprint.SpanDef( 3, 35, 3, 36, true ) ); // ")"
		assertThat( spanDefs.get( 6 ) ).isEqualTo( new Blueprint.SpanDef( 3, 54, 3, 55, true ) ); // "&"
		assertThat( spanDefs.get( 7 ) ).isEqualTo( new Blueprint.SpanDef( 3, 62, 3, 66, true ) ); // bar>

		// Pass B: foo ran, the IIFE threw (so it counts as started), bar never ran.
		assertThat( service.spanAt( key, 3, 18 ).stats().count() ).isEqualTo( 1 );  // "foo" ran
		assertThat( service.spanAt( key, 3, 23 ).stats().count() ).isEqualTo( 1 );  // IIFE started
		assertThat( service.spanAt( key, 3, 63 ).stats().count() ).isEqualTo( 0 );  // "bar" never ran

		// Line-based: line 3 covered (foo + the started IIFE).
		assertThat( service.lineAt( key, 3 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 3 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It splits a multi-line if into condition, then spans (tag)" )
	@Test
	void testIfBlock() {
		String source = """
		                <cfif true>
		                <cfset a = 1>
		                </cfif>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for IfBlock
		// System.out.println( "=== dump IfBlock" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: the <cfif> head, the then-body <cfset a = 1>, the </cfif> close
		// tag, plus the \r newline buffer spans after each line.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 5 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 11, true ) ); // <cfif true>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 1, 11, 1, 12, true ) ); // \r
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 13, true ) ); // <cfset a = 1>
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 2, 13, 2, 14, true ) ); // \r
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 7, true ) );  // </cfif>

		// Pass B: condition true, so the then-body ran once; the </cfif> close
		// tag also ran.
		assertThat( service.spanAt( key, 1, 0 ).stats().count() ).isEqualTo( 1 ); // if head
		assertThat( service.spanAt( key, 2, 0 ).stats().count() ).isEqualTo( 1 ); // a = 1
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 1 ); // </cfif>

		// Line-based: lines 1-3 covered once.
		assertThat( service.lineAt( key, 1 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 1 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 2 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 2 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 3 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 3 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It marks the tag if close tag for every condition shape (tag)" )
	@ParameterizedTest( name = "[{index}] {0}" )
	@MethodSource( "ifConditionShapes" )
	void testCloseTagMarkedForEveryConditionShape( String condition ) {
		// Regression: the </cfif> span was grouped on the if's running HEADER span,
		// which only begins where an AST node does when the condition's last
		// sub-expression happens to end there. A condition ending in a call or a
		// short-circuit leaves the header starting at the tag's ">" (or a " && "
		// run) — a position no node starts at — so Pass B never consumed the group
		// and the closing tag reported as never executed even though the if ran
		// (exactly the red </cfif> lines in real-world CFML report partials).
		String source = "<cfset arr = [ 1, 2, 3 ]>\n<cfif " + condition + ">\n\t<cfset a = 1>\n</cfif>\n";
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String key = IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );

		// The <cfif> entry span (the condition's own head) and the </cfif> span both
		// start at column 0 of their line and must be marked exactly once.
		assertThat( service.spanAt( key, 2, 0 ).stats().count() ).isEqualTo( 1 );
		assertThat( service.spanAt( key, 4, 0 ).stats().count() ).isEqualTo( 1 );

		// No fragment of the construct may be counted twice (both the entry span and
		// the condition's tail span live on line 2).
		service.spansOnLine( key, 2 ).forEach( span -> assertThat( span.stats().count() ).isAtMost( 1 ) );
		service.spansOnLine( key, 4 ).forEach( span -> assertThat( span.stats().count() ).isAtMost( 1 ) );

		// Line-based: the </cfif> line is covered.
		assertThat( service.lineAt( key, 4 ).covered() ).isTrue();
	}

	/**
	 * Condition shapes that used to leave a tag {@code </cfif>} unmarked: bare
	 * calls, method calls, short-circuits, member access and parentheses all move
	 * the running header away from the construct's start position.
	 *
	 * @return the condition expressions to test
	 */
	static Stream<String> ifConditionShapes() {
		return Stream.of(
		    "true",
		    "arrayLen( arr )",
		    "len( arr ) GT 0",
		    "arr.len()",
		    "arr[ 1 ] EQ 1",
		    "arrayLen( arr ) && len( arr )",
		    "!arrayLen( arr ) || true",
		    "isNull( variables.zzz ) || arrayLen( arr )"
		);
	}

	@DisplayName( "It marks the </cfswitch> close tag when the expression is a call (tag)" )
	@Test
	void testSwitchCloseTagWithCallExpression() {
		// Regression: the same anchoring gap as </cfif>. A call-shaped expression
		// leaves the switch HEADER span starting at a position no node begins at, so
		// the </cfswitch> close-tag group was never consumed and the close tag
		// reported as never executed.
		String source = "<cfset arr = [ 1, 2, 3 ]>\n<cfswitch expression=\"#arrayLen( arr )#\">\n<cfcase value=\"3\">\n<cfset a = 1>\n</cfcase>\n</cfswitch>\n";
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String key = IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );

		assertThat( service.spanAt( key, 2, 0 ).stats().count() ).isEqualTo( 1 ); // switch entry
		assertThat( service.spanAt( key, 5, 0 ).stats().count() ).isEqualTo( 1 ); // </cfcase> (matched)
		assertThat( service.spanAt( key, 6, 0 ).stats().count() ).isEqualTo( 1 ); // </cfswitch>

		// The switch header line must not be double counted.
		service.spansOnLine( key, 2 ).forEach( span -> assertThat( span.stats().count() ).isAtMost( 1 ) );
		assertThat( service.lineAt( key, 6 ).covered() ).isTrue();
	}

	@DisplayName( "It marks the <cfelse> tag span when the else branch runs (tag)" )
	@Test
	void testElseTagMarkedWhenElseRuns() {
		// Regression: the else keyword locator in BoxIfElseTransformer scans back
		// for the WORD "else". In CF tag form the source word is "cfelse", so the
		// scan never matched and the registered <cfelse> tag span stayed MISSED
		// even though the else branch executed.
		String source = """
		                <cfif false>
		                <cfset a = 1>
		                <cfelse>
		                <cfset b = 2>
		                </cfif>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for ElseTagMarkedWhenElseRuns
		// System.out.println( "=== dump ElseTagMarkedWhenElseRuns" );
		// System.out.print( service.dumpSpans( key, source ) );

		// The <cfif> head, the </cfif> close tag, and each branch body are spans.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 12, true ) ); // <cfif false>
		assertThat( spanDefs.stream().anyMatch( d -> d.startLine() == 3 && d.startCol() == 0 ) ).isTrue(); // <cfelse>

		// The condition is FALSE, so the else branch runs — the FULL <cfelse> tag
		// (registered at the "<" on line 3) must be marked GREEN.
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 1 );

		// The then body never ran (missed); the else body ran once.
		assertThat( service.spanAt( key, 2, 0 ).stats().count() ).isEqualTo( 0 );
		assertThat( service.spanAt( key, 4, 0 ).stats().count() ).isEqualTo( 1 );
	}

	@DisplayName( "It profiles a SINGLE-LINE cfif/cfelseif/cfelse chain (no crash, correct spans)" )
	@Test
	void testSingleLineElseIfChain() {
		// Regression: a nested <cfelseif>'s OWN source text stopped at its then body
		// while its attached <cfelse> branch started BEYOND that text. The else-keyword
		// scan then ran off the end and threw StringIndexOutOfBoundsException during
		// profiled compilation. The parser now extends each elseif's extent over the
		// else chain it owns.
		String source = "<cfif false><cfset a=1><cfelseif false><cfset a=2><cfelse><cfset a=3></cfif>";
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String key = IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );

		// if false → elseif false → else runs.
		assertThat( service.spanAt( key, 1, 12 ).stats().count() ).isEqualTo( 0 ); // <cfset a=1> skipped
		assertThat( service.spanAt( key, 1, 23 ).stats().count() ).isEqualTo( 0 ); // <cfelseif false> skipped
		assertThat( service.spanAt( key, 1, 39 ).stats().count() ).isEqualTo( 0 ); // <cfset a=2> skipped
		assertThat( service.spanAt( key, 1, 50 ).stats().count() ).isEqualTo( 1 ); // <cfelse> reached
		assertThat( service.spanAt( key, 1, 58 ).stats().count() ).isEqualTo( 1 ); // <cfset a=3> ran
	}

	@DisplayName( "It profiles a SINGLE-LINE cfif/cfelseif/cfelseif/cfelse chain (no crash)" )
	@Test
	void testSingleLineMultipleElseIfChain() {
		// Same regression with MORE than one cfelseif on one line.
		String source = "<cfif false><cfset a=1><cfelseif true><cfset a=2><cfelseif false><cfset a=3><cfelse><cfset a=4></cfif>";
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String key = IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );

		// if false → first cfelseif true → its body runs; the rest are skipped.
		assertThat( service.spanAt( key, 1, 23 ).stats().count() ).isEqualTo( 1 ); // <cfelseif true> reached
		assertThat( service.spanAt( key, 1, 38 ).stats().count() ).isEqualTo( 1 ); // <cfset a=2> ran
		assertThat( service.spanAt( key, 1, 49 ).stats().count() ).isEqualTo( 0 ); // <cfelseif false> skipped
		assertThat( service.spanAt( key, 1, 76 ).stats().count() ).isEqualTo( 0 ); // <cfelse> skipped
		assertThat( service.spanAt( key, 1, 84 ).stats().count() ).isEqualTo( 0 ); // <cfset a=4> skipped
	}

	@DisplayName( "It splits a while loop into condition and body spans (tag)" )
	@Test
	void testWhile() {
		String source = """
		                <cfset i = 0>
		                <cfwhile condition="i < 3">
		                <cfset i++>
		                </cfwhile>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for While
		// System.out.println( "=== dump While" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: i=0, the while HEADER (up to the condition), the CONDITION (its
		// own span so it can be marked per-iteration), the body i++, the </cfwhile>
		// close tag, plus the \r newline buffer spans after each tag.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 7 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 13, true ) ); // <cfset i = 0>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 19, true ) ); // <cfwhile condition= (header)
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 2, 19, 2, 27, true ) );// "i < 3"> (condition)
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 2, 27, 2, 28, true ) );// \r
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 11, true ) ); // <cfset i++>
		assertThat( spanDefs.get( 5 ) ).isEqualTo( new Blueprint.SpanDef( 3, 11, 3, 12, true ) );// \r
		assertThat( spanDefs.get( 6 ) ).isEqualTo( new Blueprint.SpanDef( 4, 0, 4, 10, true ) ); // </cfwhile>

		// Pass B: the while header ran once (open tag entry); the CONDITION ran 4
		// times (i:0->1->2 true, then i=3 false to exit); body i++ ran 3 times.
		assertThat( service.spanAt( key, 1, 0 ).stats().count() ).isEqualTo( 1 ); // i = 0
		assertThat( service.spanAt( key, 2, 0 ).stats().count() ).isEqualTo( 1 ); // while header
		assertThat( service.spanAt( key, 2, 19 ).stats().count() ).isEqualTo( 4 ); // condition per iteration
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 3 ); // i++ ran 3x
		assertThat( service.spanAt( key, 4, 0 ).stats().count() ).isEqualTo( 1 ); // </cfwhile> close

		// Line-based: lines 1-4 covered; line 1 header 1, condition line 2, body 3.
		assertThat( service.lineAt( key, 1 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 1 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 2 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 2 ).count() ).isEqualTo( 1 ); // header is FIRST span on line 2
		assertThat( service.lineAt( key, 3 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 3 ).count() ).isEqualTo( 3 );
		assertThat( service.lineAt( key, 4 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 4 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It accumulates per-iteration timing inside a loop body (tag)" )
	@Test
	void testWhileTiming() {
		String source = """
		                <cfset i = 0>
		                <cfwhile condition="i < 3">
		                <cfset sleep( 100 )>
		                <cfset i++>
		                </cfwhile>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for WhileTiming
		// System.out.println( "=== dump WhileTiming" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: i=0, the while header, the condition, sleep(100), i++, the
		// </cfwhile> close tag, plus \r newline buffer spans after each tag.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 9 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 13, true ) ); // <cfset i = 0>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 19, true ) ); // <cfwhile condition= (header)
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 2, 19, 2, 27, true ) );// "i < 3"> (condition)
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 2, 27, 2, 28, true ) );// \r
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 20, true ) ); // <cfset sleep( 100 )>
		assertThat( spanDefs.get( 5 ) ).isEqualTo( new Blueprint.SpanDef( 3, 20, 3, 21, true ) );// \r
		assertThat( spanDefs.get( 6 ) ).isEqualTo( new Blueprint.SpanDef( 4, 0, 4, 11, true ) ); // <cfset i++>
		assertThat( spanDefs.get( 7 ) ).isEqualTo( new Blueprint.SpanDef( 4, 11, 4, 12, true ) );// \r
		assertThat( spanDefs.get( 8 ) ).isEqualTo( new Blueprint.SpanDef( 5, 0, 5, 10, true ) ); // </cfwhile>

		// Pass B: body ran 3x — sleep and i++ each 3 times.
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 3 );
		assertThat( service.spanAt( key, 4, 0 ).stats().count() ).isEqualTo( 3 );

		// Timing: 3 x 100ms sleeps accumulated into the sleep span (~300ms).
		long sleepNanos = service.spanAt( key, 3, 0 ).stats().totalNanos();
		assertThat( sleepNanos ).isAtLeast( 300L * 1_000_000L );
		assertThat( sleepNanos ).isAtMost( 900L * 1_000_000L );

		// Line-based: lines 1-4 covered; line 5 (close tag) covered.
		assertThat( service.lineAt( key, 1 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 1 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 2 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 2 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 3 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 3 ).count() ).isEqualTo( 3 );
		assertThat( service.lineAt( key, 4 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 4 ).count() ).isEqualTo( 3 );
		assertThat( service.lineAt( key, 5 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 5 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It splits a switch into condition, case, and body spans (tag)" )
	@Test
	void testSwitch() {
		String source = """
		                <cfset x = 2>
		                <cfswitch expression="#x#">
		                <cfcase value="1">
		                <cfset a = 10>
		                </cfcase>
		                <cfcase value="2">
		                <cfset a = 20>
		                </cfcase>
		                <cfdefaultcase>
		                <cfset a = 30>
		                </cfdefaultcase>
		                </cfswitch>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for Switch
		// System.out.println( "=== dump Switch" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: x=2, the switch head (which runs into the first case label), each
		// case/default label, each body span, the </cfcase>/</cfdefaultcase>
		// close tags, the </cfswitch> close, plus the \r newline buffer spans.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 18 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 13, true ) );   // <cfset x = 2>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 3, 14, true ) );   // switch head + case 1 label start
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 18, true ) );   // <cfcase value="1">
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 3, 18, 3, 19, true ) );  // \r
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 4, 0, 4, 14, true ) );   // a = 10 (case 1 body)
		assertThat( spanDefs.get( 5 ) ).isEqualTo( new Blueprint.SpanDef( 4, 14, 4, 15, true ) );  // \r
		assertThat( spanDefs.get( 6 ) ).isEqualTo( new Blueprint.SpanDef( 5, 0, 5, 9, true ) );    // </cfcase> (case 1 close)
		assertThat( spanDefs.get( 7 ) ).isEqualTo( new Blueprint.SpanDef( 6, 0, 6, 18, true ) );   // <cfcase value="2">
		assertThat( spanDefs.get( 8 ) ).isEqualTo( new Blueprint.SpanDef( 6, 18, 6, 19, true ) );  // \r
		assertThat( spanDefs.get( 9 ) ).isEqualTo( new Blueprint.SpanDef( 7, 0, 7, 14, true ) );   // a = 20 (case 2 body)
		assertThat( spanDefs.get( 10 ) ).isEqualTo( new Blueprint.SpanDef( 7, 14, 7, 15, true ) ); // \r
		assertThat( spanDefs.get( 11 ) ).isEqualTo( new Blueprint.SpanDef( 8, 0, 8, 9, true ) );   // </cfcase> (case 2 close)
		assertThat( spanDefs.get( 12 ) ).isEqualTo( new Blueprint.SpanDef( 9, 0, 9, 15, true ) );  // <cfdefaultcase>
		assertThat( spanDefs.get( 13 ) ).isEqualTo( new Blueprint.SpanDef( 9, 15, 9, 16, true ) ); // \r
		assertThat( spanDefs.get( 14 ) ).isEqualTo( new Blueprint.SpanDef( 10, 0, 10, 14, true ) );// a = 30 (default body)
		assertThat( spanDefs.get( 15 ) ).isEqualTo( new Blueprint.SpanDef( 10, 14, 10, 15, true ) );// \r
		assertThat( spanDefs.get( 16 ) ).isEqualTo( new Blueprint.SpanDef( 11, 0, 11, 16, true ) );// </cfdefaultcase>
		assertThat( spanDefs.get( 17 ) ).isEqualTo( new Blueprint.SpanDef( 12, 0, 12, 11, true ) );// </cfswitch>

		// Pass B: x=2 matches case 2, so case 2 ran (a=20); case 1 and default did
		// not. a=10 (case 1) and a=30 (default) stayed missed.
		assertThat( service.spanAt( key, 1, 0 ).stats().count() ).isEqualTo( 1 );    // x = 2
		assertThat( service.spanAt( key, 2, 0 ).stats().count() ).isEqualTo( 1 );    // switch head (reached)
		assertThat( service.spanAt( key, 4, 0 ).stats().count() ).isEqualTo( 0 );    // a = 10 missed (case 1)
		assertThat( service.spanAt( key, 7, 0 ).stats().count() ).isEqualTo( 1 );    // a = 20 ran (case 2)
		assertThat( service.spanAt( key, 10, 0 ).stats().count() ).isEqualTo( 0 );   // a = 30 missed (default)

		// Case labels are entered (probe-charged) as the switch scans for a match,
		// but only the matched case's BODY runs. Case 1 body and default body missed.
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 1 );    // case 1 label (probed, body missed)
		assertThat( service.spanAt( key, 6, 0 ).stats().count() ).isEqualTo( 1 );    // case 2 label (matched)
		assertThat( service.spanAt( key, 5, 0 ).stats().count() ).isEqualTo( 1 );    // </cfcase> (case 1 close, entered via probe)
		assertThat( service.spanAt( key, 8, 0 ).stats().count() ).isEqualTo( 1 );    // </cfcase> (case 2 close)
		assertThat( service.spanAt( key, 11, 0 ).stats().count() ).isEqualTo( 0 );   // </cfdefaultcase> (auto-broke before it)
		assertThat( service.spanAt( key, 12, 0 ).stats().count() ).isEqualTo( 1 );   // </cfswitch>

		// Line-based: x=2 (line 1) and switch head (line 2) covered once; the
		// matched case 2 body (line 7) covered once. Case 1 body (line 4), default
		// body (line 10) are not covered.
		assertThat( service.lineAt( key, 1 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 1 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 2 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 2 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 4 ).covered() ).isFalse();  // case 1 body (a=10) missed
		assertThat( service.lineAt( key, 7 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 7 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 10 ).covered() ).isFalse(); // default body (a=30) missed
		assertThat( service.lineAt( key, 12 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 12 ).count() ).isEqualTo( 1 ); // </cfswitch> reached
	}

	@DisplayName( "It marks an EMPTY <cfdefaultcase> when the switch reaches it (tag)" )
	@Test
	void testEmptyDefaultCaseTag() {
		String source = """
		                <cfset x = 1>
		                <cfswitch expression="#x#">
		                <cfdefaultcase>
		                </cfdefaultcase>
		                </cfswitch>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String key = IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );

		// No case matches, so the switch reaches the EMPTY default — its open tag
		// executed and must be marked (it has no body statement to carry the mark).
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 1 );   // <cfdefaultcase>
	}

	@DisplayName( "It profiles try/catch/finally block statements (tag)" )
	@Test
	void testTry() {
		String source = """
		                <cftry>
		                <cfset a = 1>
		                <cfset sleep( 100 )>
		                <cfset b = 2>
		                <cfcatch>
		                <cfset c = 3>
		                </cfcatch>
		                <cffinally>
		                <cfset d = 4>
		                </cffinally>
		                </cftry>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for Try
		// System.out.println( "=== dump Try" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: the try tag, the try body's three statements, the catch tag+body,
		// the finally tag+body, the </cfcatch>/</cffinally>/</cftry> close tags,
		// plus the \r newline buffer spans after each tag/statement.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 21 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 7, true ) );    // <cftry>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 1, 7, 1, 8, true ) );    // \r
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 13, true ) );   // a = 1
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 2, 13, 2, 14, true ) );  // \r
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 20, true ) );   // sleep( 100 )
		assertThat( spanDefs.get( 5 ) ).isEqualTo( new Blueprint.SpanDef( 3, 20, 3, 21, true ) );  // \r
		assertThat( spanDefs.get( 6 ) ).isEqualTo( new Blueprint.SpanDef( 4, 0, 4, 13, true ) );   // b = 2
		assertThat( spanDefs.get( 7 ) ).isEqualTo( new Blueprint.SpanDef( 4, 13, 4, 14, true ) );  // \r
		assertThat( spanDefs.get( 8 ) ).isEqualTo( new Blueprint.SpanDef( 7, 10, 7, 11, true ) );  // \r after </cfcatch>
		assertThat( spanDefs.get( 9 ) ).isEqualTo( new Blueprint.SpanDef( 10, 12, 10, 13, true ) );// \r after </cffinally>
		assertThat( spanDefs.get( 10 ) ).isEqualTo( new Blueprint.SpanDef( 11, 0, 11, 8, true ) ); // </cftry>
		assertThat( spanDefs.get( 11 ) ).isEqualTo( new Blueprint.SpanDef( 5, 0, 7, 10, true ) );  // <cfcatch> through </cfcatch> (open tag span)
		assertThat( spanDefs.get( 12 ) ).isEqualTo( new Blueprint.SpanDef( 5, 9, 5, 10, true ) );  // \r after <cfcatch>
		assertThat( spanDefs.get( 13 ) ).isEqualTo( new Blueprint.SpanDef( 6, 0, 6, 13, true ) );  // c = 3 catch
		assertThat( spanDefs.get( 14 ) ).isEqualTo( new Blueprint.SpanDef( 6, 13, 6, 14, true ) ); // \r
		assertThat( spanDefs.get( 15 ) ).isEqualTo( new Blueprint.SpanDef( 7, 0, 7, 10, true ) );  // </cfcatch>
		assertThat( spanDefs.get( 16 ) ).isEqualTo( new Blueprint.SpanDef( 8, 0, 8, 11, true ) );  // <cffinally>
		assertThat( spanDefs.get( 17 ) ).isEqualTo( new Blueprint.SpanDef( 8, 11, 8, 12, true ) ); // \r
		assertThat( spanDefs.get( 18 ) ).isEqualTo( new Blueprint.SpanDef( 9, 0, 9, 13, true ) );  // d = 4 finally
		assertThat( spanDefs.get( 19 ) ).isEqualTo( new Blueprint.SpanDef( 9, 13, 9, 14, true ) ); // \r
		assertThat( spanDefs.get( 20 ) ).isEqualTo( new Blueprint.SpanDef( 10, 0, 10, 12, true ) );// </cffinally>

		// Pass B: try body ran (a=1, sleep, b=2); catch did NOT (no throw); finally
		// ALWAYS ran (d=4). The sleep span was charged ~100ms.
		assertThat( service.spanAt( key, 2, 0 ).stats().count() ).isEqualTo( 1 );  // a = 1
		assertThat( service.spanAt( key, 4, 0 ).stats().count() ).isEqualTo( 1 );  // b = 2
		assertThat( service.spanAt( key, 6, 0 ).stats().count() ).isEqualTo( 0 );  // c = 3 missed
		assertThat( service.spanAt( key, 9, 0 ).stats().count() ).isEqualTo( 1 );  // d = 4 ran

		// Timing: the sleep(100) span was charged at least the 100ms.
		assertThat( service.spanAt( key, 3, 0 ).stats().totalNanos() ).isAtLeast( 100L * 1_000_000L );
		assertThat( service.spanAt( key, 3, 0 ).stats().totalNanos() ).isAtMost( 400L * 1_000_000L );

		// Line-based: try + finally covered; catch not covered.
		assertThat( service.lineAt( key, 2 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 2 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 6 ).covered() ).isFalse();
		assertThat( service.lineAt( key, 9 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 9 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It marks the open/close tags of an empty finally (tag)" )
	@Test
	void testEmptyFinallyTag() {
		String source = """
		                <cftry>
		                <cfset a = 1>
		                <cffinally>
		                </cffinally>
		                </cftry>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String key = IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );

		// The empty <cffinally> still runs — both its open and close tags must be
		// covered (regression: previously the whole empty-finally block was absent,
		// leaving line 3/4 uncovered).
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 1 );   // <cffinally>
		assertThat( service.spanAt( key, 4, 0 ).stats().count() ).isEqualTo( 1 );   // </cffinally>
		assertThat( service.lineAt( key, 3 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 4 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 2 ).covered() ).isTrue();                  // a = 1
	}

	@DisplayName( "It splits a for-in loop into collection and body spans (tag)" )
	@Test
	void testForIn() {
		String source = """
		                <cfset arr = [ 10, 20, 30 ]>
		                <cfloop array="#arr#" item="x">
		                <cfset y = x>
		                </cfloop>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for ForIn
		// System.out.println( "=== dump ForIn" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: the array splits per element (like struct values) inside the
		// <cfset>: "<cfset arr = [ " | 10 | ", " | 20 | ", " | 30 | " ]" | ">"
		// (8 spans on line 1), then the <cfloop> header + \r, the body y = x + \r,
		// and the </cfloop> close tag.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 13 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 15, true ) ); // "<cfset arr = [ "
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 1, 15, 1, 17, true ) ); // "10"
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 1, 17, 1, 19, true ) ); // ", "
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 1, 19, 1, 21, true ) ); // "20"
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 1, 21, 1, 23, true ) ); // ", "
		assertThat( spanDefs.get( 5 ) ).isEqualTo( new Blueprint.SpanDef( 1, 23, 1, 25, true ) ); // "30"
		assertThat( spanDefs.get( 6 ) ).isEqualTo( new Blueprint.SpanDef( 1, 25, 1, 27, true ) ); // " ]"
		assertThat( spanDefs.get( 7 ) ).isEqualTo( new Blueprint.SpanDef( 1, 27, 1, 28, true ) ); // ">"
		assertThat( spanDefs.get( 8 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 31, true ) ); // <cfloop array="#arr#" item="x">
		assertThat( spanDefs.get( 9 ) ).isEqualTo( new Blueprint.SpanDef( 2, 31, 2, 32, true ) ); // \r
		assertThat( spanDefs.get( 10 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 13, true ) ); // <cfset y = x>
		assertThat( spanDefs.get( 11 ) ).isEqualTo( new Blueprint.SpanDef( 3, 13, 3, 14, true ) ); // \r
		assertThat( spanDefs.get( 12 ) ).isEqualTo( new Blueprint.SpanDef( 4, 0, 4, 9, true ) ); // </cfloop>

		// Pass B: header ran once (arr set); body y = x ran 3 times (10, 20, 30).
		assertThat( service.spanAt( key, 1, 0 ).stats().count() ).isEqualTo( 1 );  // arr = [...]
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 3 );  // y = x ran 3x

		// Line-based: line 1 covered once; line 3 covered 3 times.
		assertThat( service.lineAt( key, 1 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 1 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 3 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 3 ).count() ).isEqualTo( 3 );
	}

	@DisplayName( "It splits a numeric for loop into header and body spans (tag)" )
	@Test
	void testForIndex() {
		String source = """
		                <cfset j = 0>
		                <cfloop from="0" to="2" index="i">
		                <cfset j = j + i>
		                </cfloop>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for ForIndex
		// System.out.println( "=== dump ForIndex" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: j=0, the <cfloop> header, then the body j = j + i splits into
		// left+right spans (the + right operand i may throw) plus the tag's ">"
		// (grouped with the head), the </cfloop> close, and the \r buffer spans.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 8 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 13, true ) ); // <cfset j = 0>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 34, true ) ); // <cfloop from="0" to="2" index="i">
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 2, 34, 2, 35, true ) ); // \r
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 15, true ) ); // j = j +
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 3, 15, 3, 16, true ) ); // i (right operand)
		assertThat( spanDefs.get( 5 ) ).isEqualTo( new Blueprint.SpanDef( 3, 16, 3, 17, true ) ); // > (tag close)
		assertThat( spanDefs.get( 6 ) ).isEqualTo( new Blueprint.SpanDef( 3, 17, 3, 18, true ) ); // \r
		assertThat( spanDefs.get( 7 ) ).isEqualTo( new Blueprint.SpanDef( 4, 0, 4, 9, true ) );  // </cfloop>

		// Pass B: header ran once; body ran 3 times (i: 0,1,2) — both parts of j+j+i.
		assertThat( service.spanAt( key, 1, 0 ).stats().count() ).isEqualTo( 1 );  // j = 0
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 3 );  // j = j + ran 3x
		assertThat( service.spanAt( key, 3, 15 ).stats().count() ).isEqualTo( 3 ); // i ran 3x
		assertThat( service.spanAt( key, 3, 16 ).stats().count() ).isEqualTo( 3 ); // > ran 3x

		// Line-based: line 1 covered once; line 3 covered 3 times.
		assertThat( service.lineAt( key, 1 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 1 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 3 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 3 ).count() ).isEqualTo( 3 );
	}

	@DisplayName( "It short-circuits && so the right span is missed (tag)" )
	@Test
	void testAndShortCircuit() {
		String source = """
		                <cfset a = false>
		                <cfset b = 1>
		                <cfset x = a && b>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for AndShortCircuit
		// System.out.println( "=== dump AndShortCircuit" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: a=false, b=1, and the x = a && b statement splits into left
		// ("x = a && "), right ("b"), and the tag's closing ">" (grouped with the
		// always-run head).
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 5 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 17, true ) ); // <cfset a = false>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 13, true ) ); // <cfset b = 1>
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 16, true ) ); // x = a &&
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 3, 16, 3, 17, true ) ); // b (right operand)
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 3, 17, 3, 18, true ) ); // > (tag close)

		// Pass B: a is false so b never ran (MISSED); the left side and the ">"
		// ran once (GREEN).
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 1 );  // left ran
		assertThat( service.spanAt( key, 3, 16 ).stats().count() ).isEqualTo( 0 ); // b never ran
		assertThat( service.spanAt( key, 3, 17 ).stats().count() ).isEqualTo( 1 ); // > ran

		// Line-based: lines 1-3 covered (line 3 via the left span).
		assertThat( service.lineAt( key, 1 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 1 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 2 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 2 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 3 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 3 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It marks both && operands when both run (tag)" )
	@Test
	void testAndBothRun() {
		String source = """
		                <cfset a = true>
		                <cfset b = 1>
		                <cfset x = a && b>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for AndBothRun
		// System.out.println( "=== dump AndBothRun" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: same span layout as testAndShortCircuit; a=true so both run.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 5 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 16, true ) ); // <cfset a = true>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 13, true ) ); // <cfset b = 1>
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 16, true ) ); // x = a &&
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 3, 16, 3, 17, true ) ); // b (right operand)
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 3, 17, 3, 18, true ) ); // > (tag close)

		// Pass B: a=true so BOTH operands ran, plus the ">" (GREEN).
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 1 );  // left ran
		assertThat( service.spanAt( key, 3, 16 ).stats().count() ).isEqualTo( 1 ); // b ran
		assertThat( service.spanAt( key, 3, 17 ).stats().count() ).isEqualTo( 1 ); // > ran

		assertThat( service.lineAt( key, 3 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 3 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It short-circuits || so the right span is missed (tag)" )
	@Test
	void testOrShortCircuit() {
		String source = """
		                <cfset a = true>
		                <cfset b = 1>
		                <cfset x = a || b>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for OrShortCircuit
		// System.out.println( "=== dump OrShortCircuit" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: same span layout; a=true so b short-circuits.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 5 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 16, true ) ); // <cfset a = true>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 13, true ) ); // <cfset b = 1>
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 16, true ) ); // x = a ||
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 3, 16, 3, 17, true ) ); // b (right operand)
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 3, 17, 3, 18, true ) ); // > (tag close)

		// Pass B: a=true (truthy) so b never ran (MISSED); the ">" ran (GREEN).
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 1 );  // left ran
		assertThat( service.spanAt( key, 3, 16 ).stats().count() ).isEqualTo( 0 ); // b never ran
		assertThat( service.spanAt( key, 3, 17 ).stats().count() ).isEqualTo( 1 ); // > ran

		assertThat( service.lineAt( key, 3 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 3 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It profiles a string interpolation as one span (tag)" )
	@Test
	void testStringInterpolation() {
		String source = """
		                <cfset a = 1>
		                <cfset x = "val #a# now">
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for StringInterpolation
		// System.out.println( "=== dump StringInterpolation" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: a=1 and the interpolated string are each one span.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 2 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 13, true ) ); // <cfset a = 1>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 25, true ) ); // <cfset x = "val #a# now">

		// Pass B: both ran once.
		assertThat( service.spanAt( key, 2, 0 ).stats().count() ).isEqualTo( 1 );

		assertThat( service.lineAt( key, 2 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 2 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It profiles unary not, negation, and parens as single spans (tag)" )
	@Test
	void testUnaryNegateParen() {
		String source = """
		                <cfset a = false>
		                <cfset b = 5>
		                <cfset c = 1>
		                <cfset d = 2>
		                <cfset x = !a>
		                <cfset y = -b>
		                <cfset z = ( c + d )>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for UnaryNegateParen
		// System.out.println( "=== dump UnaryNegateParen" );
		// System.out.print( service.dumpSpans( key, source ) );

		// Pass A: each assignment is a single span, EXCEPT the paren binary
		// ( c + d ) which splits at the + right operand d (could throw).
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 8 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 17, true ) ); // a = false
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 13, true ) ); // b = 5
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 13, true ) ); // c = 1
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 4, 0, 4, 13, true ) ); // d = 2
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 5, 0, 5, 14, true ) ); // x = !a
		assertThat( spanDefs.get( 5 ) ).isEqualTo( new Blueprint.SpanDef( 6, 0, 6, 14, true ) ); // y = -b
		assertThat( spanDefs.get( 6 ) ).isEqualTo( new Blueprint.SpanDef( 7, 0, 7, 17, true ) ); // z = ( c +
		assertThat( spanDefs.get( 7 ) ).isEqualTo( new Blueprint.SpanDef( 7, 17, 7, 21, true ) );// d )>

		// Pass B: each ran once (both parts of the paren binary ran).
		for ( int line = 5; line <= 6; line++ ) {
			assertThat( service.spanAt( key, line, 0 ).stats().count() ).isEqualTo( 1 );
		}
		assertThat( service.spanAt( key, 7, 0 ).stats().count() ).isEqualTo( 1 );
		assertThat( service.spanAt( key, 7, 17 ).stats().count() ).isEqualTo( 1 );

		// Line-based: all covered once.
		for ( int line = 1; line <= 7; line++ ) {
			assertThat( service.lineAt( key, line ).covered() ).isTrue();
			assertThat( service.lineAt( key, line ).count() ).isEqualTo( 1 );
		}
	}

	@DisplayName( "It splits a function declaration shell from its body span (tag)" )
	@Test
	void testFunctionShellAndBody() {
		String source = """
		                <cffunction name="foo">
		                <cfset x = 1>
		                <cfreturn x>
		                </cffunction>
		                <cfset result = foo()>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );
		// // DEBUG dump for FunctionShellAndBody
		// System.out.println( "=== dump FunctionShellAndBody" );
		// System.out.print( service.dumpSpans( key, source ) );

		// tag lengths:
		// L1 <cffunction name="foo"> 23
		// L2 <cfset x = 1> 14
		// L3 <cfreturn x> 13
		// L4 </cffunction> 14
		// L5 <cfset result = foo()> 23

		// Pass A: the function shell (line 1, ending at its ">" — it must NOT
		// swallow the whitespace onto line 2's body), the body x = 1 (line 2), the
		// return (line 3), the </cffunction> close tag (line 4), the foo() call
		// site (line 5), plus the \r newline buffer spans.
		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 7 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 23, true ) );  // function shell (open tag)
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 13, true ) );  // x = 1 body
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 2, 13, 2, 14, true ) ); // \r
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 3, 0, 3, 12, true ) );  // return x
		assertThat( spanDefs.get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 3, 12, 3, 13, true ) ); // \r
		assertThat( spanDefs.get( 5 ) ).isEqualTo( new Blueprint.SpanDef( 4, 0, 4, 13, true ) );  // </cffunction>
		assertThat( spanDefs.get( 6 ) ).isEqualTo( new Blueprint.SpanDef( 5, 0, 5, 22, true ) ); // foo() call

		// Pass B: the shell ran at declaration; the body x=1 ran on invocation; the
		// return ran; the call site ran.
		assertThat( service.spanAt( key, 1, 0 ).stats().count() ).isEqualTo( 1 );  // shell
		assertThat( service.spanAt( key, 2, 0 ).stats().count() ).isEqualTo( 1 );  // x = 1 body
		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 1 );  // return
		assertThat( service.spanAt( key, 5, 0 ).stats().count() ).isEqualTo( 1 );  // foo() call site

		// Line-based: line 2 (body) covered once, line 5 (call site) covered.
		assertThat( service.lineAt( key, 2 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 2 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 5 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 5 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It profiles a CFML tag file on disk keyed by its file path" )
	@Test
	void testDiskFile() {
		String relativePath = "src/test/resources/profiler/ProfilerSample.cfm";
		runtime.executeTemplate( relativePath );

		// The blueprint is keyed by the NORMALIZED absolute file path (what
		// registerBlueprintForFile stores), not a source hash.
		Path	absolute	= Paths.get( relativePath ).toAbsolutePath().normalize();
		String	fileKey		= absolute.toString();
		assertThat( service.trackedBlueprints() ).containsKey( fileKey );

		var blueprint = service.trackedBlueprints().get( fileKey );
		assertThat( blueprint.spans() ).isNotEmpty();

		// High-level line coverage of the CFML tag file (see ProfilerSample.cfm):
		// 2 : i = 0 (ran once)
		// 3 : j = 0 (ran once)
		// 7 : i++ (ran 3x, inside cfwhile i<3)
		// 32 : doubled = 100 (ran once)
		// 34 : j = 1 (if taken, doubled GT 40) (ran once)
		// 37 : j = 2 (else, not taken) (MISSED)
		assertThat( service.lineAt( fileKey, 2 ).covered() ).isTrue();
		assertThat( service.lineAt( fileKey, 2 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( fileKey, 3 ).covered() ).isTrue();
		assertThat( service.lineAt( fileKey, 3 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( fileKey, 7 ).covered() ).isTrue();
		assertThat( service.lineAt( fileKey, 7 ).count() ).isEqualTo( 3 );   // i++ ran 3x
		assertThat( service.lineAt( fileKey, 32 ).covered() ).isTrue();
		assertThat( service.lineAt( fileKey, 32 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( fileKey, 34 ).covered() ).isTrue();
		assertThat( service.lineAt( fileKey, 34 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( fileKey, 36 ).covered() ).isFalse();     // else branch (j = 2) missed
	}

	@DisplayName( "It profiles a CFML tag class file on disk keyed by its file path" )
	@Test
	void testDiskClassFile() {
		String relativePath = "src/test/resources/profiler/ProfilerComplexTag.cfc";

		// The shared request context (from setup) keeps the SAME variables scope —
		// and therefore the SAME class instance — across incremental executeSource calls.

		// Instantiate the on-disk tag class via a CFSCRIPT new. Compiling registers
		// the blueprint (Pass A); instantiation runs the pseudo-constructor.
		runtime.executeSource( "pc = new src.test.resources.profiler.ProfilerComplexTag();", context, BoxSourceType.CFSCRIPT );

		// Same file-path keying: normalized absolute path.
		Path	absolute	= Paths.get( relativePath ).toAbsolutePath().normalize();
		String	fileKey		= absolute.toString();
		assertThat( service.trackedBlueprints() ).containsKey( fileKey );

		var blueprint = service.trackedBlueprints().get( fileKey );
		assertThat( blueprint.spans() ).isNotEmpty();

		// High-level line coverage of the tag class file (see ProfilerComplexTag.cfc):
		// 3 : <cfproperty name="threshold" default="#throw("boom")#"> — SKIPPED
		// because ProfilerSuper presets `threshold` (its default never runs,
		// so the throw never fires → count 0, RED).
		// 4 : <cfproperty name="other" default="#( 40 + 2 )#"> — applied (GREEN).
		// 12 : instanceInit = 0 (pseudo-constructor body ran at instantiation)
		assertThat( service.lineAt( fileKey, 12 ).covered() ).isTrue();  // pseudo-constructor body
		assertThat( service.lineAt( fileKey, 12 ).count() ).isEqualTo( 1 );
		// The SKIPPED threshold default (line 3, value at col 38) — never ran
		// (the throw inside it would have fired otherwise). Count 0 = RED.
		assertThat( service.spanAt( fileKey, 3, 38 ).stats().count() ).isEqualTo( 0 );  // property default SKIPPED
		// The APPLIED other default (line 4, value at col 34) ran once = GREEN.
		assertThat( service.spanAt( fileKey, 4, 34 ).stats().count() ).isEqualTo( 1 );  // property default USED

		// No method has been invoked yet, so the member function body's sleep/return
		// statements have NOT run (count 0). The function SHELL span overlaps line 20
		// (it ends at the body start col 2), so lineAt(20) is covered by the shell;
		// the sleep/return SPANS themselves are missed.
		assertThat( service.spanAt( fileKey, 21, 2 ).stats().count() ).isEqualTo( 0 );  // sleep( 100 ) missed
		assertThat( service.spanAt( fileKey, 22, 2 ).stats().count() ).isEqualTo( 0 );  // return x * 3 missed

		// Now invoke the member method on the SAME instance in a second script (the
		// shared context keeps pc in the variables scope); its body should run.
		runtime.executeSource( "result = pc.member( 5 );", context, BoxSourceType.CFSCRIPT );

		// The member body slept ~100ms, so its span is covered with the sleep charged.
		assertThat( service.spanAt( fileKey, 21, 2 ).stats().count() ).isEqualTo( 1 );  // sleep ran
		assertThat( service.spanAt( fileKey, 21, 2 ).stats().totalNanos() ).isAtLeast( 100L * 1_000_000L );
		assertThat( service.spanAt( fileKey, 21, 2 ).stats().totalNanos() ).isAtMost( 400L * 1_000_000L );
		assertThat( service.lineAt( fileKey, 21 ).covered() ).isTrue();
		assertThat( service.lineAt( fileKey, 21 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It registers the full span model for the CFML tag disk class files" )
	@Test
	void testDiskClassSpanDefs() {
		// The shared context (from setup) keeps the SAME instance/variables scope.

		// Instantiate ProfilerComplexTag; reference ProfilerStaticOnlyTag statically
		// (load + static init, NO instance); compile GhostTag without running it.
		runtime.executeSource( "pc = new src.test.resources.profiler.ProfilerComplexTag();", context, BoxSourceType.CFSCRIPT );
		runtime.executeSource( "result = src.test.resources.profiler.ProfilerStaticOnlyTag::staticMethod();", context, BoxSourceType.CFSCRIPT );
		Path ghostPath = Paths.get( "src/test/resources/profiler/ProfilerGhostTag.cfc" ).toAbsolutePath().normalize();
		RunnableLoader.getInstance().getBoxpiler().compileClass( ResolvedFilePath.of( ghostPath ) );

		// ---- ProfilerComplexTag.cfc : full span model (26 exec spans) ----
		String	complexKey	= keyFor( "src/test/resources/profiler/ProfilerComplexTag.cfc" );
		var		complexBlue	= service.trackedBlueprints().get( complexKey );
		assertThat( complexBlue.spans().stream().filter( Blueprint.SpanDef::executable ).count() ).isEqualTo( 26 );
		assertThat( complexBlue.spans().get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 71, true ) );  // "<cfcomponent extends=\"ProfilerSuper\" implements=...>"
		assertThat( complexBlue.spans().get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 29, 0, 29, 14, true ) );// "</cfcomponent>"
		assertThat( complexBlue.spans().get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 6, 1, 6, 11, true ) );  // "<cfscript>"
		assertThat( complexBlue.spans().get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 7, 8, 7, 16, true ) );  // "static {"
		assertThat( complexBlue.spans().get( 4 ) ).isEqualTo( new Blueprint.SpanDef( 8, 12, 8, 39, true ) ); // "myStaticVar = \"initialized\""
		assertThat( complexBlue.spans().get( 5 ) ).isEqualTo( new Blueprint.SpanDef( 9, 8, 9, 9, true ) );   // static "}"
		assertThat( complexBlue.spans().get( 6 ) ).isEqualTo( new Blueprint.SpanDef( 10, 4, 10, 15, true ) );// "</cfscript>"
		assertThat( complexBlue.spans().get( 7 ) ).isEqualTo( new Blueprint.SpanDef( 12, 1, 12, 25, true ) );// "<cfset instanceInit = 0>"
		assertThat( complexBlue.spans().get( 8 ) ).isEqualTo( new Blueprint.SpanDef( 14, 1, 14, 29, true ) );// "<cffunction name=\"doubleIt\">"
		assertThat( complexBlue.spans().get( 9 ) ).isEqualTo( new Blueprint.SpanDef( 15, 2, 15, 23, true ) );// "<cfargument name=\"n\">"
		assertThat( complexBlue.spans().get( 10 ) ).isEqualTo( new Blueprint.SpanDef( 16, 2, 16, 18, true ) );// "<cfreturn n * 2>"
		assertThat( complexBlue.spans().get( 11 ) ).isEqualTo( new Blueprint.SpanDef( 17, 1, 17, 14, true ) );// "</cffunction>"
		assertThat( complexBlue.spans().get( 12 ) ).isEqualTo( new Blueprint.SpanDef( 19, 1, 19, 27, true ) );// "<cffunction name=\"member\">"
		assertThat( complexBlue.spans().get( 13 ) ).isEqualTo( new Blueprint.SpanDef( 20, 2, 20, 23, true ) );// "<cfargument name=\"x\">"
		assertThat( complexBlue.spans().get( 14 ) ).isEqualTo( new Blueprint.SpanDef( 21, 2, 21, 22, true ) );// "<cfset sleep( 100 )>"
		assertThat( complexBlue.spans().get( 15 ) ).isEqualTo( new Blueprint.SpanDef( 22, 2, 22, 18, true ) );// "<cfreturn x * 3>"
		assertThat( complexBlue.spans().get( 16 ) ).isEqualTo( new Blueprint.SpanDef( 23, 1, 23, 14, true ) );// "</cffunction>"
		// abstractOnly() — the interface abstract method impl
		assertThat( complexBlue.spans().get( 17 ) ).isEqualTo( new Blueprint.SpanDef( 25, 1, 25, 53, true ) );// "<cffunction name=\"abstractOnly\" ...>"
		assertThat( complexBlue.spans().get( 18 ) ).isEqualTo( new Blueprint.SpanDef( 26, 2, 26, 35, true ) );// "<cfreturn \"abstract implemented\">"
		assertThat( complexBlue.spans().get( 19 ) ).isEqualTo( new Blueprint.SpanDef( 27, 1, 27, 14, true ) );// "</cffunction>"
		assertThat( complexBlue.spans().get( 20 ) ).isEqualTo( new Blueprint.SpanDef( 3, 1, 3, 38, true ) );  // threshold property head
		assertThat( complexBlue.spans().get( 21 ) ).isEqualTo( new Blueprint.SpanDef( 3, 38, 3, 55, true ) );// '"#throw("boom")#"' (SKIPPED)
		assertThat( complexBlue.spans().get( 22 ) ).isEqualTo( new Blueprint.SpanDef( 3, 55, 3, 56, true ) );// threshold ">"
		assertThat( complexBlue.spans().get( 23 ) ).isEqualTo( new Blueprint.SpanDef( 4, 1, 4, 34, true ) );  // other property head
		assertThat( complexBlue.spans().get( 24 ) ).isEqualTo( new Blueprint.SpanDef( 4, 34, 4, 48, true ) );// '"#( 40 + 2 )#"' (USED)
		assertThat( complexBlue.spans().get( 25 ) ).isEqualTo( new Blueprint.SpanDef( 4, 48, 4, 49, true ) );// other ">"

		assertThat( service.spanAt( complexKey, 8, 12 ).stats().count() ).isEqualTo( 1 );  // static myStaticVar
		assertThat( service.spanAt( complexKey, 12, 1 ).stats().count() ).isEqualTo( 1 );  // instanceInit
		assertThat( service.spanAt( complexKey, 3, 38 ).stats().count() ).isEqualTo( 0 );  // threshold default SKIPPED
		assertThat( service.spanAt( complexKey, 4, 34 ).stats().count() ).isEqualTo( 1 );  // other default USED
		assertThat( service.spanAt( complexKey, 15, 2 ).stats().count() ).isEqualTo( 1 );  // <cfargument name="n"> registered with instance
		assertThat( service.spanAt( complexKey, 20, 2 ).stats().count() ).isEqualTo( 1 );  // <cfargument name="x"> registered with instance
		assertThat( service.spanAt( complexKey, 21, 2 ).stats().count() ).isEqualTo( 0 );  // sleep NOT yet run
		assertThat( service.lineAt( complexKey, 8 ).covered() ).isTrue();
		assertThat( service.lineAt( complexKey, 8 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( complexKey, 21 ).covered() ).isFalse(); // member body line missed
		assertThat( service.lineAt( complexKey, 3 ).covered() ).isTrue();   // property head RUNS

		// ---- ProfilerStaticOnlyTag.cfc : static ran, instance + members RED ----
		String	staticKey	= keyFor( "src/test/resources/profiler/ProfilerStaticOnlyTag.cfc" );
		var		staticBlue	= service.trackedBlueprints().get( staticKey );
		assertThat( staticBlue.spans().stream().filter( Blueprint.SpanDef::executable ).count() ).isEqualTo( 26 );
		assertThat( service.spanAt( staticKey, 7, 12 ).stats().count() ).isEqualTo( 1 );  // static myStaticVar
		assertThat( service.spanAt( staticKey, 25, 2 ).stats().count() ).isEqualTo( 1 );  // staticMethod <cfreturn 42> ran
		assertThat( service.spanAt( staticKey, 29, 2 ).stats().count() ).isEqualTo( 0 );  // uncalledStaticMethod <cfreturn 9001> missed
		assertThat( service.spanAt( staticKey, 11, 1 ).stats().count() ).isEqualTo( 0 );  // instanceInit (no instance)
		assertThat( service.spanAt( staticKey, 13, 1 ).stats().count() ).isEqualTo( 0 );  // doubleIt shell (no instance)
		assertThat( service.spanAt( staticKey, 14, 2 ).stats().count() ).isEqualTo( 0 );  // <cfargument name="n"> (no instance)
		assertThat( service.spanAt( staticKey, 19, 2 ).stats().count() ).isEqualTo( 0 );  // <cfargument name="x"> (no instance)
		assertThat( service.spanAt( staticKey, 20, 2 ).stats().count() ).isEqualTo( 0 );  // member sleep
		assertThat( service.spanAt( staticKey, 3, 38 ).stats().count() ).isEqualTo( 0 );  // threshold default RED
		assertThat( service.lineAt( staticKey, 7 ).covered() ).isTrue();
		assertThat( service.lineAt( staticKey, 7 ).count() ).isEqualTo( 1 );
		assertThat( service.lineAt( staticKey, 11 ).covered() ).isFalse();
		assertThat( service.lineAt( staticKey, 14 ).covered() ).isFalse();
		assertThat( service.lineAt( staticKey, 19 ).covered() ).isFalse();
		assertThat( service.lineAt( staticKey, 20 ).covered() ).isFalse();

		// ---- ProfilerGhostTag.cfc : compiled but NEVER run -> ALL spans RED ----
		String	ghostKey	= keyFor( "src/test/resources/profiler/ProfilerGhostTag.cfc" );
		var		ghostBlue	= service.trackedBlueprints().get( ghostKey );
		assertThat( ghostBlue.spans().stream().filter( Blueprint.SpanDef::executable ).count() ).isEqualTo( 15 );
		for ( Blueprint.SpanDef def : ghostBlue.spans() ) {
			if ( def.executable() ) {
				assertThat( service.spanAt( ghostKey, def.startLine(), def.startCol() ).stats().count() ).isEqualTo( 0 );
			}
		}
		assertThat( service.lineAt( ghostKey, 5 ).covered() ).isFalse();  // instanceInit
		assertThat( service.lineAt( ghostKey, 9 ).covered() ).isFalse();  // cfreturn n * 2
		assertThat( service.lineAt( ghostKey, 3 ).covered() ).isFalse();  // property head
	}

	@DisplayName( "It profiles the <cfparam> tag (CFTEMPLATE)" )
	@Test
	void testParamTag() {
		// Variable does NOT exist — the param runs and sets the default.
		// The default is a COMPLEX expression (#now()#), so it breaks into its own
		// span (deferred closure, evaluated only when the variable is missing).
		String source = "<cfparam name=\"foo\" default=#now()#>";
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );
		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );

		// DEBUG
		// System.out.println( "=== testParamTag dump" );
		// System.out.print( service.dumpSpans( key, source ) );

		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 3 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 28, true ) );  // tag head incl. "default="
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 1, 28, 1, 35, true ) ); // #now()# default (pounds included)
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 1, 35, 1, 36, true ) ); // > tag close
		assertThat( service.spanAt( key, 1, 0 ).stats().count() ).isEqualTo( 1 );
		// foo is missing, so the deferred default ran.
		assertThat( service.spanAt( key, 1, 28 ).stats().count() ).isEqualTo( 1 );
		assertThat( service.lineAt( key, 1 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 1 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It profiles the <cfparam> tag when the variable already exists (CFTEMPLATE)" )
	@Test
	void testParamTagExists() {
		// The variable EXISTS, so the param statement still executes (skips the
		// default) — the DEFAULT EXPRESSION is NOT evaluated (count 0, RED).
		String source = "<cfset foo = 1>\n<cfparam name=\"foo\" default=#now()#>";
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );
		String	key			= IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );

		// DEBUG
		// System.out.println( "=== testParamTagExists dump" );
		// System.out.print( service.dumpSpans( key, source ) );

		var		spanDefs	= service.trackedBlueprints().get( key ).spans();
		assertThat( spanDefs ).hasSize( 4 );
		assertThat( spanDefs.get( 0 ) ).isEqualTo( new Blueprint.SpanDef( 1, 0, 1, 15, true ) );  // <cfset foo = 1>
		assertThat( spanDefs.get( 1 ) ).isEqualTo( new Blueprint.SpanDef( 2, 0, 2, 28, true ) );  // param tag head
		assertThat( spanDefs.get( 2 ) ).isEqualTo( new Blueprint.SpanDef( 2, 28, 2, 35, true ) ); // #now()# default (pounds included)
		assertThat( spanDefs.get( 3 ) ).isEqualTo( new Blueprint.SpanDef( 2, 35, 2, 36, true ) ); // > tag close
		assertThat( service.spanAt( key, 2, 0 ).stats().count() ).isEqualTo( 1 );
		// foo exists — the default expression was NEVER evaluated (count 0, RED).
		assertThat( service.spanAt( key, 2, 28 ).stats().count() ).isEqualTo( 0 );
		assertThat( service.lineAt( key, 2 ).covered() ).isTrue();
		assertThat( service.lineAt( key, 2 ).count() ).isEqualTo( 1 );
	}

	@DisplayName( "It locates a catch/finally written in different case (tag)" )
	@Test
	void testUppercaseCatchFinallyTags() {
		// CFML tags are case-insensitive. The catch/finally open-tag locators scan
		// the source for a lowercase "<cfcatch"/"<cffinally"; uppercase
		// "<CFCATCH>"/"<CFFINALLY>" must still be found, or those tag spans are
		// never registered (reported missed though they ran).
		String source = """
		                <cftry>
		                <cfset a = 1>
		                <CFCATCH>
		                <cfset b = 2>
		                </CFCATCH>
		                <CFFINALLY>
		                <cfset c = 3>
		                </CFFINALLY>
		                </cftry>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String key = IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );

		// DEBUG
		// System.out.println( "=== testUppercaseCatchFinallyTags dump" );
		// System.out.print( service.dumpSpans( key, source ) );

		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 0 ); // <CFCATCH> not reached
		assertThat( service.spanAt( key, 6, 0 ).stats().count() ).isEqualTo( 1 ); // <CFFINALLY>
	}

	@DisplayName( "It locates a reached catch tag written in different case (tag)" )
	@Test
	void testUppercaseCatchReachedOnThrow() {
		// The catch open-tag locator (scanning BACK from the first catch body
		// statement) must find an uppercase "<CFCATCH>" when the catch actually
		// runs; otherwise the catch tag span is registered nowhere (reported missed).
		String source = """
		                <cftry>
		                <cfthrow message="boom">
		                <CFCATCH>
		                <cfset b = 2>
		                </CFCATCH>
		                </cftry>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String key = IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );

		assertThat( service.spanAt( key, 3, 0 ).stats().count() ).isEqualTo( 1 ); // <CFCATCH> ran
	}

	@DisplayName( "It locates a backward-scanned try close tag written in different case (tag)" )
	@Test
	void testUppercaseTryCloseTagBackward() {
		// The try close tag sits AFTER the finally body, so it is located by scanning
		// BACKWARD for "</cftry". An uppercase "</CFTRY>" must still be found, or the
		// close-tag span is never registered.
		String source = """
		                <cftry>
		                <cfset a = 1>
		                <cffinally>
		                <cfset b = 2>
		                </cffinally>
		                </CFTRY>
		                """;
		runtime.executeSource( source, context, BoxSourceType.CFTEMPLATE );

		String key = IBoxpiler.MD5( BoxSourceType.CFTEMPLATE.toString() + source );

		assertThat( service.spanAt( key, 6, 0 ).stats().count() ).isEqualTo( 1 ); // </CFTRY>
	}

	@DisplayName( "It does not NPE on a synthetic attributeCollection struct with no source position (tag)" )
	@Test
	void testAttributeCollectionSyntheticStructWithoutPositions() {
		// CF tag transpilation rewrites an `attributeCollection` attribute into a
		// transpileCollectionKeySwap( ..., { ... } ) call whose synthetic struct
		// literal — and every key/value string literal inside it — carries NO source
		// position (see CFTranspilerVisitor). Span collection must tolerate that
		// instead of dereferencing the null start (which used to NPE).
		String		source		= """
		                          <cfinvoke attributeCollection="#{ method = 'foo' }#">
		                          """;

		ASMBoxpiler	boxpiler	= ( ASMBoxpiler ) RunnableLoader.getInstance().getBoxpiler();
		ClassInfo	classInfo	= ClassInfo.forScript( source, BoxSourceType.CFTEMPLATE, boxpiler );
		boxpiler.getClassPool( classInfo.classPoolName() ).put( classInfo.fqn().toString(), classInfo );

		assertThat( boxpiler.compileClassInfo( classInfo.classPoolName(), classInfo.fqn().toString() ) ).isNotEmpty();
	}
}
