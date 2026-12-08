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
package ortus.boxlang.compiler.prettyprint;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import ortus.boxlang.compiler.ast.expression.BoxAssignment;
import ortus.boxlang.compiler.ast.expression.BoxClosure;
import ortus.boxlang.compiler.ast.expression.BoxStringLiteral;
import ortus.boxlang.compiler.ast.statement.BoxAnnotation;
import ortus.boxlang.compiler.ast.statement.BoxReturn;
import ortus.boxlang.compiler.ast.statement.component.BoxComponent;
import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.components.ComponentDescriptor;

public class ComponentPrinter {

	/**
	 * Components BoxLang script accepts without the component prefix (grammar keywords).
	 */
	private static final Set<String>	BARE_SCRIPT_COMPONENTS	= Set.of( "include", "lock", "param", "thread", "transaction", "abort", "exit" );

	private Visitor						visitor;

	public ComponentPrinter( Visitor visitor ) {
		this.visitor = visitor;
	}

	public void print( BoxComponent node ) {
		visitor.printPreComments( node );
		if ( visitor.isTemplate() ) {
			printTemplate( node );
		} else if ( visitor.isCF() && isCFScriptCallSyntax( node ) ) {
			printCFScriptCall( node );
		} else {
			printScript( node );
		}
		visitor.printPostComments( node );
	}

	private void printTemplate( BoxComponent node ) {
		var currentDoc = visitor.getCurrentDoc();

		currentDoc
		    .append( "<" )
		    .append( writtenTagName( node ) );

		// Unwrap condition closures: the CF parser wraps cfloop condition expressions
		// in a BoxClosure(BoxReturn(expr)). For pretty printing, we want to output
		// just the original expression text, not the closure wrapper.
		List<BoxAnnotation>	attributes				= unwrapConditionClosures( node );

		// Check if single_attribute_per_line is enabled for templates
		boolean				singleAttributePerLine	= visitor.config.getTemplate().getSingleAttributePerLine();
		visitor.helperPrinter.printKeyValueAnnotations( attributes, false, singleAttributePerLine );

		if ( node.getBody() != null ) {
			if ( node.getBody().isEmpty() ) {
				// existing, but empty body gives us <bx:componentName />
				// This is important for custom tags that expect to execute twice-- start and end.
				// A tag written as `<x:tag/>` keeps having no space before the slash.
				String source = node.getSourceText();
				currentDoc.append( source != null && source.stripTrailing().endsWith( "/>" ) && !source.stripTrailing().endsWith( " />" ) ? "/>" : " />" );
			} else {
				// existing body with statements gives us <bx:componentName> statements... </bx:componentName>
				currentDoc.append( ">" );
				visitor.helperPrinter.printTemplateBody( node.getBody() );
				currentDoc.append( "</" );
				currentDoc.append( writtenTagName( node ) );
				currentDoc.append( ">" );
			}
		} else {
			// not existing body gives us <bx:componentName>, or <bx:componentName /> based on config. A self-closed tag
			// parses back with an empty body, which a custom tag runs twice (start and end), so only self-close a
			// registered component that cannot have a body, for which the two forms are equivalent.
			if ( visitor.config.getTemplate().getSelfClosing() && cannotHaveBody( node ) ) {
				currentDoc.append( " />" );
			} else {
				currentDoc.append( ">" );
			}
		}
	}

	/**
	 * The tag name as written in a template: prefix:tagName for a tag of an imported tag library, else the component prefix
	 * followed by the component name
	 */
	private String writtenTagName( BoxComponent node ) {
		if ( node.isTaglibTag() ) {
			return node.getTaglibPrefix() + ":" + node.getTaglibTagName();
		}
		return visitor.componentPrefix + node.getName();
	}

	/**
	 * Whether a component is registered with the runtime and declares that it does not allow a body.
	 *
	 * @param node the component
	 *
	 * @return true when the component cannot have a body
	 */
	private boolean cannotHaveBody( BoxComponent node ) {
		ComponentDescriptor descriptor = BoxRuntime.getInstance().getComponentService().getComponent( node.getName() );
		return descriptor != null && !descriptor.allowsBody();
	}

	private void printCFScriptCall( BoxComponent node ) {
		visitor.print( getCFScriptCallHeader( node ) );

		// An empty body ({}) is kept: it parses differently from no body (;)
		if ( node.getBody() != null ) {
			visitor.helperPrinter.printBlock( node, node.getBody() );
		} else {
			visitor.print( ";" );
		}
	}

	private void printScript( BoxComponent node ) {
		printScriptComponentName( node );

		// An empty body ({}) is kept: it parses differently from no body (;)
		var hasBody = node.getBody() != null;

		// The shorthand `include "path"` form is parsed with a synthesized `template` attribute
		// whose key source text is the path expression source (not "template"). Detect this case
		// and print the value directly (e.g. `include "path"`) to preserve the original form.
		if ( isIncludeShorthand( node ) ) {
			visitor.print( " " );
			node.getAttributes().get( 0 ).getValue().accept( visitor );
		} else {
			// Script component attribute values are expressions: `transaction datasource=dsn` reads the variable dsn.
			visitor.helperPrinter.printKeyValueAnnotations( node.getAttributes(), hasBody, false, false );
		}

		if ( hasBody ) {
			visitor.helperPrinter.printBlock( node, node.getBody() );
		} else {
			visitor.print( ";" );
		}
	}

	private void printScriptComponentName( BoxComponent node ) {
		// Use the component prefix when the original source used it, or when the component is not a bare keyword.
		// "include" can appear both as a bare keyword (`include template="..."`) and as
		// a prefixed component (`bx:include template="..."`), so we check the source
		// text for the bare keywords. CFML script has no prefix at all (`savecontent ...`),
		// but BoxLang script requires it for everything that is not a keyword.
		String	sourceText	= node.getSourceText();
		boolean	hadPrefix	= sourceText != null && sourceText.toLowerCase().startsWith( visitor.componentPrefix.toLowerCase() );
		boolean	needsPrefix	= !visitor.isCF() && !BARE_SCRIPT_COMPONENTS.contains( node.getName().toLowerCase() );
		if ( hadPrefix || needsPrefix ) {
			visitor.print( visitor.componentPrefix );
		}
		visitor.print( node.getName() );
	}

	private boolean isCFScriptCallSyntax( BoxComponent node ) {
		String sourceText = node.getSourceText();
		if ( sourceText == null ) {
			return false;
		}
		int parenIndex = sourceText.indexOf( '(' );
		if ( parenIndex < 0 ) {
			return false;
		}
		int	braceIndex		= sourceText.indexOf( '{' );
		int	semicolonIndex	= sourceText.indexOf( ';' );
		int	terminatorIndex	= firstPositiveIndex( braceIndex, semicolonIndex );
		return terminatorIndex < 0 || parenIndex < terminatorIndex;
	}

	private String getCFScriptCallHeader( BoxComponent node ) {
		String sourceText = node.getSourceText();
		if ( sourceText == null ) {
			return node.getName() + "()";
		}
		int		braceIndex		= sourceText.indexOf( '{' );
		int		semicolonIndex	= sourceText.indexOf( ';' );
		int		terminatorIndex	= firstPositiveIndex( braceIndex, semicolonIndex );
		String	headerText		= terminatorIndex >= 0 ? sourceText.substring( 0, terminatorIndex ) : sourceText;
		return headerText.stripTrailing();
	}

	private int firstPositiveIndex( int first, int second ) {
		if ( first < 0 ) {
			return second;
		}
		if ( second < 0 ) {
			return first;
		}
		return Math.min( first, second );
	}

	/**
	 * Returns true if the component is the shorthand {@code include "path"} form.
	 * <p>
	 * Three forms of {@code include} exist in script mode:
	 * <ol>
	 * <li>{@code include "path"} — shorthand; value is a plain string/interpolation,
	 * key source text is the path expression (not {@code "template"})</li>
	 * <li>{@code include template="path"} — explicit via {@code visitInclude}; the entire
	 * {@code template="path"} is parsed as a {@code BoxAssignment} expression</li>
	 * <li>{@code bx:include template="path"} — component form via {@code visitComponent};
	 * key source text is {@code "template"}, value is a plain string/interpolation</li>
	 * </ol>
	 * Only form 1 should be printed without the {@code template=} key name.
	 *
	 * @param node the BoxComponent node to test
	 *
	 * @return true if this was written as {@code include "path"} without the key name
	 */
	private boolean isIncludeShorthand( BoxComponent node ) {
		if ( !node.getName().equalsIgnoreCase( "include" ) ) {
			return false;
		}
		if ( node.getAttributes() == null || node.getAttributes().size() != 1 ) {
			return false;
		}
		var attr = node.getAttributes().get( 0 );
		// Form 2: explicit `include template="path"` — value is a BoxAssignment expression.
		if ( attr.getValue() instanceof BoxAssignment ) {
			return false;
		}
		// Form 3: `bx:include template="path"` — key source text is literally "template".
		String keySrc = attr.getKey() != null ? attr.getKey().getSourceText() : null;
		// Form 1: shorthand `include "path"` — value is plain string/interpolation,
		// key source text is the path expression source (not "template").
		return keySrc == null || !keySrc.equalsIgnoreCase( "template" );
	}

	/**
	 * Unwrap the condition closure on a loop component. The CF parser wraps
	 * cfloop condition expressions in a BoxClosure(BoxReturn(expr)) for runtime
	 * evaluation. For pretty printing, we replace the closure with a BoxStringLiteral
	 * containing the original expression text so it prints as a plain attribute value.
	 * This ONLY applies to the "condition" attribute of the "loop" component.
	 */
	private List<BoxAnnotation> unwrapConditionClosures( BoxComponent node ) {
		if ( !node.getName().equalsIgnoreCase( "loop" ) && !node.getName().equalsIgnoreCase( "while" ) ) {
			return node.getAttributes();
		}
		// Built as a copy: printing must not change the AST it prints
		List<BoxAnnotation> attributes = new ArrayList<>();
		for ( var attr : node.getAttributes() ) {
			if ( attr.getKey().getSourceText() != null
			    && attr.getKey().getSourceText().equalsIgnoreCase( "condition" )
			    && attr.getValue() instanceof BoxClosure closure
			    && closure.getArgs().isEmpty()
			    && closure.getBody() instanceof BoxReturn retStmt ) {
				// Use the closure's source text (original condition expression) if available,
				// otherwise toString() the return expression
				String conditionText;
				if ( closure.getSourceText() != null ) {
					conditionText = closure.getSourceText();
				} else if ( retStmt.getExpression() != null ) {
					conditionText = retStmt.getExpression().toString();
				} else {
					attributes.add( attr );
					continue;
				}
				attributes.add( new BoxAnnotation( attr.getKey(), new BoxStringLiteral( conditionText, null, null ), attr.getPosition(),
				    attr.getSourceText() ) );
			} else {
				attributes.add( attr );
			}
		}
		return attributes;
	}
}
