/**
 * [BoxLang]
 *
 * Copyright [2023] [Ortus Solutions, Corp]
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the
 * License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS"
 * BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the specific language
 * governing permissions and limitations under the License.
 */
package ortus.boxlang.compiler.asmboxpiler.transformer.statement;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

import ortus.boxlang.compiler.IBoxpiler;
import ortus.boxlang.compiler.asmboxpiler.AsmHelper;
import ortus.boxlang.compiler.asmboxpiler.AsmTranspiler;
import ortus.boxlang.compiler.asmboxpiler.transformer.AbstractTransformer;
import ortus.boxlang.compiler.asmboxpiler.transformer.ReturnValueContext;
import ortus.boxlang.compiler.asmboxpiler.transformer.TransformerContext;
import ortus.boxlang.compiler.ast.BoxExpression;
import ortus.boxlang.compiler.ast.BoxNode;
import ortus.boxlang.compiler.ast.BoxScript;
import ortus.boxlang.compiler.ast.BoxTemplate;
import ortus.boxlang.compiler.ast.Point;
import ortus.boxlang.compiler.ast.statement.BoxAccessModifier;
import ortus.boxlang.compiler.ast.statement.BoxFunctionDeclaration;
import ortus.boxlang.compiler.ast.statement.BoxMethodDeclarationModifier;
import ortus.boxlang.compiler.ast.statement.BoxReturnType;
import ortus.boxlang.compiler.ast.statement.BoxScriptIsland;
import ortus.boxlang.compiler.ast.statement.BoxType;
import ortus.boxlang.compiler.ast.statement.component.BoxTemplateIsland;
import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.runtime.context.FunctionBoxContext;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.scopes.Key;
import ortus.boxlang.runtime.types.Argument;
import ortus.boxlang.runtime.types.Function;
import ortus.boxlang.runtime.types.IStruct;
import ortus.boxlang.runtime.types.UDF;
import ortus.boxlang.runtime.types.exceptions.ExpressionException;
import ortus.boxlang.runtime.util.ResolvedFilePath;

/**
 * Transform a Function Declaration using the static method + method handle pattern.
 * Instead of generating a separate inner class per function, this generates:
 * 1. A static invoker method on the enclosing class
 * 2. An instantiation of UDF with a method reference to the static invoker
 */
public class BoxFunctionDeclarationTransformer extends AbstractTransformer {

	public BoxFunctionDeclarationTransformer( AsmTranspiler transpiler ) {
		super( transpiler );
	}

	// @formatter:on
	@Override
	public List<AbstractInsnNode> transform( BoxNode node, TransformerContext context, ReturnValueContext returnContext ) throws IllegalStateException {
		BoxFunctionDeclaration	function	= ( BoxFunctionDeclaration ) node;
		TransformerContext		safe		= function.getName().equalsIgnoreCase( "isnull" ) ? TransformerContext.SAFE : context;

		if ( transpiler.hasCompiledFunction( function.getName() ) ) {
			if ( transpiler.getProperty( "sourceType" ).equals( BoxSourceType.BOXSCRIPT.name() )
			    || transpiler.getProperty( "sourceType" ).equals( BoxSourceType.BOXTEMPLATE.name() ) ) {
				throw new IllegalStateException( "Cannot define multiple functions with the same name: " + function.getName() );
			} else {
				ArrayList<AbstractInsnNode> blankResult = new ArrayList<>();

				if ( returnContext == ReturnValueContext.VALUE || returnContext == ReturnValueContext.VALUE_OR_NULL ) {
					blankResult.add( new InsnNode( Opcodes.ACONST_NULL ) );
				}

				return blankResult;
			}

		}

		BoxReturnType	boxReturnType	= function.getType();
		BoxType			returnType		= BoxType.Any;
		String			fqn				= null;
		if ( boxReturnType != null ) {
			returnType = boxReturnType.getType();
			if ( returnType.equals( BoxType.Fqn ) ) {
				fqn = boxReturnType.getFqn();
			}
		}
		String				returnTypeName		= returnType.equals( BoxType.Fqn ) ? fqn : returnType.name();

		BoxAccessModifier	access				= function.getAccessModifier() == null ? BoxAccessModifier.Public : function.getAccessModifier();

		String				invokerMethodName	= IBoxpiler.INVOKE_FUNCTION_PREFIX + IBoxpiler.sanitizeForJavaIdentifier( function.getName() );

		Type				declaringType		= Type.getType( "L" + transpiler.getProperty( "packageName" ).replace( '.', '/' )
		    + "/" + transpiler.getProperty( "classname" )
		    + ";" );

		// Generate the static invoker method on the owning class
		ClassNode			owningClass			= transpiler.getOwningClass();

		// Mark this function as compiled to prevent duplicate method generation
		// (e.g., when the same function is encountered via multiple AST traversal paths in tag-based CFCs with cfscript blocks)
		transpiler.markFunctionCompiled( function.getName() );
		// A function body starts outside of any component, even when the function is declared inside one (e.g. a tag-based CFC
		// wrapping its functions in <cfprocessingdirective>), as the closure and lambda transformers and the Java boxpiler do it.
		// Otherwise a return inside a loop of the function would hand the component BodyResult back as the return value.
		int componentCounter = transpiler.getComponentCounter();
		transpiler.setComponentCounter( 0 );
		transpiler.incrementfunctionBodyCounter();
		AsmHelper.methodWithContextAndClassLocator( owningClass, invokerMethodName, Type.getType( FunctionBoxContext.class ), Type.getType( Object.class ),
		    true,
		    transpiler, true,
		    () -> {

			    if ( function.getBody() == null ) {
				    return new ArrayList<AbstractInsnNode>();
			    }

			    List<AbstractInsnNode> bodyNodes = new ArrayList<>();

			    // The body's "{" + "}" braces are batch-marked when the body executes
			    // (Pass A registered them as a span group keyed by the "{"). Emit the
			    // group mark at body entry — only when the function is actually invoked.
			    emitBodyBraceMark( bodyNodes, function );

			    bodyNodes.addAll( function.getBody()
			        .stream()
			        .flatMap( statement -> transpiler.transform( statement, safe, ReturnValueContext.EMPTY ).stream() )
			        .collect( Collectors.toList() ) );

			    // Close the probe-charging interval after the UDF body's last
			    // statement so the final body span's self-time is charged (mirrors
			    // the script-body markEnd in the AsmTranspiler).
			    if ( transpiler.hasProfilerId() ) {
				    bodyNodes.addAll( transpiler.emitMarkEnd() );
			    }

			    return bodyNodes;
		    } );
		transpiler.decrementfunctionBodyCounter();
		transpiler.setComponentCounter( componentCounter );

		// Generate the UDF instantiation bytecode: new UDF(name, arguments, returnType, access, annotations, documentation, modifiers, defaultOutput,
		// imports, sourceType, path, ClassName::invokerMethodName)
		List<AbstractInsnNode> instantiation = new ArrayList<>();

		// NEW UDF
		instantiation.add( new TypeInsnNode( Opcodes.NEW, Type.getInternalName( UDF.class ) ) );
		instantiation.add( new InsnNode( Opcodes.DUP ) );

		// Validate function parameter names against imports and register them as keys
		boolean isBoxSyntax = transpiler.getProperty( "sourceType" ).toLowerCase().startsWith( "box" );
		function.getArgs().forEach( arg -> {
			if ( isBoxSyntax && transpiler.matchesImport( arg.getName() ) ) {
				throw new ExpressionException(
				    "You cannot use a function parameter with the same name as an import: [" + arg.getName() + "]",
				    arg.getPosition(),
				    arg.getSourceText()
				);
			}
			transpiler.createKey( arg.getName() );
		} );

		// Arg 1: name (Key)
		instantiation.addAll( transpiler.createKey( function.getName() ) );

		// Arg 2: arguments (Argument[]). The Argument objects are built in clinit, but
		// their declaration spans belong to the function declaration's registration
		// (pseudo-constructor for instance methods, static init for static methods),
		// not to class load, so suppress their own marks here and re-emit them when
		// the declaration is registered.
		List<AbstractInsnNode> argDeclarationMarks = new ArrayList<>();
		instantiation.addAll(
		    AsmHelper.array( Type.getType( Argument.class ), function.getArgs(), ( arg, i ) -> {
			    List<AbstractInsnNode> argNodes = transpiler.transformWithoutOwnSpanMark( arg, safe );
			    argDeclarationMarks.addAll( transpiler.emitOwnSpanMark( arg ) );
			    return argNodes;
		    } )
		);

		// Arg 3: returnType (String)
		instantiation.add( new LdcInsnNode( returnTypeName ) );

		// Arg 4: access (Function.Access)
		instantiation.add( new FieldInsnNode( Opcodes.GETSTATIC,
		    Type.getInternalName( Function.Access.class ),
		    access.name().toUpperCase(),
		    Type.getDescriptor( Function.Access.class ) ) );

		// Arg 5: annotations (IStruct)
		instantiation.addAll( transpiler.transformAnnotations( function.getAnnotations() ) );

		// Arg 6: documentation (IStruct)
		instantiation.addAll( transpiler.transformDocumentation( function.getDocumentation() ) );

		// Arg 7: modifiers (List)
		instantiation.addAll(
		    AsmHelper.array(
		        Type.getType( BoxMethodDeclarationModifier.class ),
		        function.getModifiers(),
		        ( bmdm, i ) -> List.of(
		            new FieldInsnNode(
		                Opcodes.GETSTATIC,
		                Type.getInternalName( BoxMethodDeclarationModifier.class ),
		                bmdm.toString().toUpperCase(),
		                Type.getDescriptor( BoxMethodDeclarationModifier.class )
		            )
		        )
		    )
		);
		instantiation.add( new MethodInsnNode( Opcodes.INVOKESTATIC,
		    Type.getInternalName( List.class ),
		    "of",
		    Type.getMethodDescriptor( Type.getType( List.class ), Type.getType( Object[].class ) ),
		    true ) );

		// Arg 8: defaultOutput (boolean)
		instantiation.add( new InsnNode( shouldDefaultOutput( function ) ? Opcodes.ICONST_1 : Opcodes.ICONST_0 ) );

		// Arg 9: imports (List) - from enclosing class static field
		instantiation.add( new FieldInsnNode( Opcodes.GETSTATIC,
		    declaringType.getInternalName(),
		    "imports",
		    Type.getDescriptor( List.class ) ) );

		// Arg 10: sourceType (BoxSourceType) - from enclosing class static field
		instantiation.add( new FieldInsnNode( Opcodes.GETSTATIC,
		    declaringType.getInternalName(),
		    "sourceType",
		    Type.getDescriptor( BoxSourceType.class ) ) );

		// Arg 11: path (ResolvedFilePath) - from enclosing class static field
		instantiation.add( new FieldInsnNode( Opcodes.GETSTATIC,
		    declaringType.getInternalName(),
		    "path",
		    Type.getDescriptor( ResolvedFilePath.class ) ) );

		// Arg 12: method reference - ClassName::invokerMethodName as Function<FunctionBoxContext, Object>
		instantiation.add( new InvokeDynamicInsnNode(
		    "apply",
		    "()Ljava/util/function/Function;",
		    new Handle(
		        Opcodes.H_INVOKESTATIC,
		        "java/lang/invoke/LambdaMetafactory",
		        "metafactory",
		        "(Ljava/lang/invoke/MethodHandles$Lookup;"
		            + "Ljava/lang/String;"
		            + "Ljava/lang/invoke/MethodType;"
		            + "Ljava/lang/invoke/MethodType;"
		            + "Ljava/lang/invoke/MethodHandle;"
		            + "Ljava/lang/invoke/MethodType;)"
		            + "Ljava/lang/invoke/CallSite;",
		        false
		    ),
		    Type.getMethodType( "(Ljava/lang/Object;)Ljava/lang/Object;" ),
		    new Handle(
		        Opcodes.H_INVOKESTATIC,
		        declaringType.getInternalName(),
		        invokerMethodName,
		        "(Lortus/boxlang/runtime/context/FunctionBoxContext;)Ljava/lang/Object;",
		        false
		    ),
		    Type.getMethodType( "(Lortus/boxlang/runtime/context/FunctionBoxContext;)Ljava/lang/Object;" )
		) );

		// INVOKESPECIAL UDF.<init>(Key, Argument[], String, Access, IStruct, IStruct, List, boolean, List, BoxSourceType, ResolvedFilePath, Function)V
		instantiation.add( new MethodInsnNode( Opcodes.INVOKESPECIAL,
		    Type.getInternalName( UDF.class ),
		    "<init>",
		    Type.getMethodDescriptor(
		        Type.VOID_TYPE,
		        Type.getType( Key.class ),
		        Type.getType( Argument[].class ),
		        Type.getType( String.class ),
		        Type.getType( Function.Access.class ),
		        Type.getType( IStruct.class ),
		        Type.getType( IStruct.class ),
		        Type.getType( List.class ),
		        Type.BOOLEAN_TYPE,
		        Type.getType( List.class ),
		        Type.getType( BoxSourceType.class ),
		        Type.getType( ResolvedFilePath.class ),
		        Type.getType( java.util.function.Function.class )
		    ),
		    false ) );

		// Store the UDF instantiation bytecode in the transpiler for later clinit population
		transpiler.getUDFInstantiations().put( Key.of( function.getName() ), instantiation );

		// Generate registration bytecode: context.registerUDF( udfs.get( Key.of("name") ) )
		// NOTE: Do NOT add loadCurrentContext() here. The registration nodes may be generated inside a
		// static component body method (e.g., componentBody_N) but consumed inside the non-static _invoke method,
		// which has a different context slot. The context loading is deferred to getUDFRegistrations().
		List<AbstractInsnNode> registrationNodes = new ArrayList<>();
		registrationNodes.addAll( argDeclarationMarks );

		// udfs.get( Key.of("name") )
		registrationNodes.add( new FieldInsnNode( Opcodes.GETSTATIC,
		    declaringType.getInternalName(),
		    "udfs",
		    Type.getDescriptor( Map.class ) ) );
		registrationNodes.addAll( transpiler.createKey( function.getName() ) );
		registrationNodes.add( new MethodInsnNode( Opcodes.INVOKEINTERFACE,
		    Type.getInternalName( Map.class ),
		    "get",
		    Type.getMethodDescriptor( Type.getType( Object.class ), Type.getType( Object.class ) ),
		    true ) );
		registrationNodes.add( new TypeInsnNode( Opcodes.CHECKCAST, Type.getInternalName( UDF.class ) ) );

		// context.registerUDF( udf )
		registrationNodes.add(
		    new MethodInsnNode( Opcodes.INVOKEINTERFACE,
		        Type.getInternalName( IBoxContext.class ),
		        "registerUDF",
		        Type.getMethodDescriptor( Type.VOID_TYPE, Type.getType( UDF.class ) ),
		        true )
		);

		if ( !function.getModifiers().contains( BoxMethodDeclarationModifier.STATIC )
		    && !function.getModifiers().contains( BoxMethodDeclarationModifier.ABSTRACT ) ) {
			transpiler.addUDFRegistration( function.getName(), registrationNodes );
		}

		if ( function.getModifiers().contains( BoxMethodDeclarationModifier.STATIC ) ) {
			// Static UDF registrations are returned inline (not deferred), so they need
			// context loading from the current (correct) tracker right here.
			List<AbstractInsnNode> staticResult = new ArrayList<>();
			staticResult.addAll( transpiler.getCurrentMethodContextTracker().get().loadCurrentContext() );
			staticResult.addAll( registrationNodes );
			return staticResult;
		}

		ArrayList<AbstractInsnNode> blankResult = new ArrayList<>();

		if ( returnContext == ReturnValueContext.VALUE || returnContext == ReturnValueContext.VALUE_OR_NULL ) {
			blankResult.add( new InsnNode( Opcodes.ACONST_NULL ) );
		}

		return blankResult;
	}

	/**
	 * Emit the {@code mark(fileId, ...bodyBraces)} for a function's body braces
	 * ("{" + "}") at body entry — Pass A registered them as a span group keyed by
	 * the opening brace. This fires only when the function body actually executes
	 * (the braces are NOT marked at declaration).
	 *
	 * @param bodyNodes the instruction list to append to
	 * @param function  the function declaration
	 */
	private void emitBodyBraceMark( List<AbstractInsnNode> bodyNodes, BoxFunctionDeclaration function ) {
		// No-op when profiling is disabled — never emit mark instructions otherwise.
		if ( !transpiler.hasProfilerId() ) {
			return;
		}
		// The opening "{" is anchored after the FIRST body statement when there is
		// one; for an EMPTY body (`function foo() {}`) there is no statement, so
		// anchor from the function's own end. Either way, the body braces must be
		// marked when the function is INVOKED — empty or not, if the function runs
		// the braces run, so they must be covered (GREEN), never left missed.
		Point openBrace = function.getBody() != null && !function.getBody().isEmpty()
		    ? findOpenBrace( function, function.getBody().get( 0 ).getStart() )
		    : findOpenBraceBeforeEnd( function );
		if ( openBrace == null ) {
			return;
		}
		long	packed	= ( ( long ) openBrace.getLine() << 32 ) | ( openBrace.getColumn() & 0xFFFFFFFFL );
		int		spanId	= transpiler.getSpanId( packed );
		int[]	group	= spanId < 0 ? null : transpiler.takeSpanGroup( spanId );
		if ( group != null ) {
			for ( int member : group ) {
				transpiler.claimSpanMark( member );
			}
			bodyNodes.addAll( transpiler.emitMarkVarargs( group ) );
		}
	}

	/**
	 * Locate the opening {@code {} of an EMPTY-BODY function ({@code function
	 * foo(){} }), whose node end points at/past the CLOSING {@code }}. Scans
	 * backward past the single closing {@code }} to the matching {@code {
	 * (mirroring the Pass-A helper of the same purpose in SpanCollectorVisitor).
	 *
	 * @param function the empty-body function
	 *
	 * @return the opening brace point, or null
	 */
	private Point findOpenBraceBeforeEnd( BoxFunctionDeclaration function ) {
		Point	before	= function.getEnd();
		// Use the node's OWN source text (no whole-file read / disk I/O).
		String	source	= function.getSourceText();
		if ( before == null || source == null ) {
			return null;
		}
		int offset = offsetOf( function, before );
		if ( offset < 0 ) {
			return null;
		}
		boolean seenClose = false;
		for ( int i = offset - 1; i >= 0; i-- ) {
			char c = source.charAt( i );
			if ( c == '}' ) {
				seenClose = true;
				continue;
			}
			if ( seenClose ) {
				if ( c == '{' ) {
					return pointAt( function, i );
				}
				if ( c == ';' ) {
					return null;
				}
				if ( !Character.isWhitespace( c ) ) {
					return null;
				}
			} else if ( c == '{' || c == ';' ) {
				return null;
			}
		}
		return null;
	}

	/**
	 * Locate the function body's opening {@code {} by scanning the source back from
	 * the first body statement.
	 *
	 * @param function the function declaration
	 * 
	 * @param after the first body statement start
	 *
	 * @return the opening brace point, or null
	 */
	private Point findOpenBrace( BoxFunctionDeclaration function, Point after ) {
		// Use the node's OWN source text (no whole-file read / disk I/O).
		String source = function.getSourceText();
		if ( after == null || source == null ) {
			return null;
		}
		int offset = offsetOf( function, after );
		if ( offset < 0 ) {
			return null;
		}
		for ( int i = offset - 1; i >= 0; i-- ) {
			char c = source.charAt( i );
			if ( c == '{' ) {
				return pointAt( function, i );
			}
			if ( c == ';' || c == '}' ) {
				return null;
			}
		}
		return null;
	}

	/**
	 * Convert a Point to a character offset within the given node's OWN source text
	 * ({@link BoxNode#getSourceText()}) — no whole-file read. Returns -1 when the
	 * node has no source text/position or the point precedes the node start.
	 *
	 * @param node the node whose own source text defines the coordinate space
	 * @param p    the point to convert
	 *
	 * @return the offset within the node's text, or -1
	 */
	private int offsetOf( BoxNode node, Point p ) {
		String	source	= node.getSourceText();
		Point	origin	= node.getStart();
		if ( p == null || source == null || origin == null ) {
			return -1;
		}
		int	line	= origin.getLine();
		int	offset	= 0;
		while ( line < p.getLine() && offset < source.length() ) {
			if ( source.charAt( offset ) == '\n' ) {
				line++;
			}
			offset++;
		}
		if ( line != p.getLine() ) {
			return -1;
		}
		// On the node's own start line the column is relative to the node's start
		// column; on any later line the text's line starts at column 0.
		return line == origin.getLine() ? offset + ( p.getColumn() - origin.getColumn() ) : offset + p.getColumn();
	}

	/**
	 * Convert a character offset within the given node's OWN source text
	 * ({@link BoxNode#getSourceText()}) back to an absolute Point.
	 *
	 * @param node   the node whose own source text defines the coordinate space
	 * @param offset the offset within the node's text
	 *
	 * @return the absolute point
	 */
	private Point pointAt( BoxNode node, int offset ) {
		Point	origin	= node.getStart();
		String	source	= node.getSourceText();
		if ( origin == null || source == null ) {
			return null;
		}
		int	line	= origin.getLine();
		int	col		= origin.getColumn();
		for ( int i = 0; i < offset && i < source.length(); i++ ) {
			if ( source.charAt( i ) == '\n' ) {
				line++;
				col = 0;
			} else {
				col++;
			}
		}
		return new Point( line, col );
	}

	private boolean shouldDefaultOutput( BoxFunctionDeclaration function ) {
		// If the closest ancestor is a script, then the default output is true
		@SuppressWarnings( "unchecked" )
		BoxNode	ancestor		= function.getFirstNodeOfTypes( BoxTemplate.class, BoxScript.class, BoxExpression.class, BoxScriptIsland.class,
		    BoxTemplateIsland.class );
		boolean	defaultOutput	= ancestor == null || !Set.of( BoxTemplate.class, BoxTemplateIsland.class ).contains( ancestor.getClass() );

		return defaultOutput;
	}
}
