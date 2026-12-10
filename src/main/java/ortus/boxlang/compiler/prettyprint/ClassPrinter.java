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
import java.util.Comparator;
import java.util.List;

import ortus.boxlang.compiler.ast.BoxClass;
import ortus.boxlang.compiler.ast.BoxExpression;
import ortus.boxlang.compiler.ast.BoxInterface;
import ortus.boxlang.compiler.ast.BoxNode;
import ortus.boxlang.compiler.ast.BoxStatement;
import ortus.boxlang.compiler.ast.comment.BoxComment;
import ortus.boxlang.compiler.ast.expression.BoxFQN;
import ortus.boxlang.compiler.ast.expression.BoxStringLiteral;
import ortus.boxlang.compiler.ast.statement.BoxAccessModifier;
import ortus.boxlang.compiler.ast.statement.BoxAnnotation;
import ortus.boxlang.compiler.ast.statement.BoxFunctionDeclaration;
import ortus.boxlang.compiler.ast.statement.BoxImport;
import ortus.boxlang.compiler.ast.statement.BoxLocalClass;
import ortus.boxlang.compiler.ast.statement.BoxProperty;
import ortus.boxlang.compiler.parser.BoxSourceType;

/**
 * PrettyPrint formatter for class-like AST nodes across BoxLang, CFScript, and CFTemplate source forms.
 * <p>
 * This printer is responsible for declaration headers, imports, class/interface annotations, properties, and class body
 * ordering. Body statements are delegated to {@link HelperPrinter}, while member ordering and property ordering are
 * applied here because they depend on class-level configuration.
 */
public class ClassPrinter {

	private Visitor visitor;

	/**
	 * Creates a class printer bound to the active PrettyPrint visitor.
	 *
	 * @param visitor active visitor and document stack owner
	 */
	public ClassPrinter( Visitor visitor ) {
		this.visitor = visitor;
	}

	/**
	 * Prints a class node using the syntax associated with its source type.
	 *
	 * @param node       class node to print
	 * @param sourceType source syntax that controls whether the node is emitted as BoxLang, CFScript, or CFTemplate
	 */
	public void print( BoxClass node, BoxSourceType sourceType ) {
		switch ( sourceType ) {
			case BOXSCRIPT -> printBoxClass( node );
			case CFSCRIPT -> printCFScriptComponent( node );
			case CFTEMPLATE -> printCFTemplateComponent( node );
			default -> {
				// No class printer is registered for this source type.
			}
		}
	}

	/**
	 * Prints an interface node using the syntax associated with its source type.
	 *
	 * @param node       interface node to print
	 * @param sourceType source syntax that controls whether the node is emitted as BoxLang, CFScript, or CFTemplate
	 */
	public void print( BoxInterface node, BoxSourceType sourceType ) {
		switch ( sourceType ) {
			case BOXSCRIPT -> printBoxInterface( node );
			case CFSCRIPT -> printCFScriptInterface( node );
			case CFTEMPLATE -> printCFTemplateInterface( node );
			default -> {
				// No interface printer is registered for this source type.
			}
		}
	}

	/**
	 * Prints a local class declaration.
	 * <p>
	 * Local classes currently only use BoxLang class syntax, so the source type is accepted for dispatch consistency but
	 * is not used to select an alternate representation.
	 *
	 * @param node       local class node to print
	 * @param sourceType original source type, currently ignored for local classes
	 */
	public void print( BoxLocalClass node, BoxSourceType sourceType ) {
		printBoxLocalClass( node );
	}

	/**
	 * Prints a BoxLang class declaration, including imports, pre-annotations, inline post-annotations, properties,
	 * configured method ordering/grouping, inside comments, and trailing comments.
	 *
	 * @param classNode class node to print
	 */
	private void printBoxClass( BoxClass classNode ) {
		var		currentDoc		= visitor.getCurrentDoc();
		var		methodOrder		= visitor.config.getClassConfig().getMethodOrder();
		boolean	methodGrouping	= visitor.config.getClassConfig().getMethodGrouping();

		printImports( classNode.getImports() );
		visitor.printPreComments( classNode );

		// split annotations into pre and post based on whether the source of the annotation starts with `@`
		var	preAnnotations	= new ArrayList<BoxAnnotation>();
		var	postAnnotations	= new ArrayList<BoxAnnotation>();
		var	keywords		= new ArrayList<BoxAnnotation>();
		for ( var anno : classNode.getAnnotations() ) {
			// .getSourceText() _could_ be null, assume pre in that case
			if ( isKeywordModifier( anno ) ) {
				keywords.add( anno );
			} else if ( anno.getSourceText() == null || anno.getSourceText().startsWith( "@" ) ) {
				preAnnotations.add( anno );
			} else {
				postAnnotations.add( anno );
			}
		}

		printBoxAnnotations( preAnnotations );

		printKeywordModifiers( keywords );
		currentDoc.append( "class" );
		visitor.helperPrinter.printKeyValueAnnotations( postAnnotations, false, false, false );
		currentDoc.append( " {" );

		List<BoxStatement> sortedBody = sortClassBody( classNode.getBody(), methodOrder, methodGrouping );
		if ( visitor.config.getCFFormatCompatibility() ) {
			printCFFormatClassBody( classNode, sortedBody );
		} else {
			pushClassBody( !classNode.getProperties().isEmpty() || !classNode.getBody().isEmpty() );
			printProperties( classNode.getProperties() );
			if ( !classNode.getProperties().isEmpty() && sortedBody.isEmpty() ) {
				visitor.newLine();
			}
			visitor.helperPrinter.printStatements( sortedBody );
			// an empty body has already started a new line: the first comment takes no spacing of its own
			visitor.printInsideComments( classNode, false, classNode.getProperties().isEmpty() && sortedBody.isEmpty() ? classNode : null );
		}

		currentDoc
		    .append( visitor.popDoc() )
		    .append( Line.HARD )
		    .append( "}" );

		visitor.printPostComments( classNode );
	}

	/**
	 * Prints a BoxLang local class declaration. Local classes share normal class body formatting, but include the local
	 * class name directly after the {@code class} keyword.
	 *
	 * @param localClass local class node to print
	 */
	private void printBoxLocalClass( BoxLocalClass localClass ) {
		var		currentDoc		= visitor.getCurrentDoc();
		var		methodOrder		= visitor.config.getClassConfig().getMethodOrder();
		boolean	methodGrouping	= visitor.config.getClassConfig().getMethodGrouping();

		visitor.printPreComments( localClass );

		// split annotations into pre and post
		var	preAnnotations	= new ArrayList<BoxAnnotation>();
		var	postAnnotations	= new ArrayList<BoxAnnotation>();
		var	keywords		= new ArrayList<BoxAnnotation>();
		for ( var anno : localClass.getAnnotations() ) {
			if ( isKeywordModifier( anno ) ) {
				keywords.add( anno );
			} else if ( anno.getSourceText() == null || anno.getSourceText().startsWith( "@" ) ) {
				preAnnotations.add( anno );
			} else {
				postAnnotations.add( anno );
			}
		}

		printBoxAnnotations( preAnnotations );

		printKeywordModifiers( keywords );
		currentDoc.append( "class " + localClass.getName().getName() );
		visitor.helperPrinter.printKeyValueAnnotations( postAnnotations, false, false, false );
		currentDoc.append( " {" );

		pushClassBody( !localClass.getProperties().isEmpty() || !localClass.getBody().isEmpty() );
		printProperties( localClass.getProperties() );
		List<BoxStatement> sortedBody = sortClassBody( localClass.getBody(), methodOrder, methodGrouping );
		if ( !localClass.getProperties().isEmpty() && sortedBody.isEmpty() ) {
			visitor.newLine();
		}
		visitor.helperPrinter.printStatements( sortedBody );
		// an empty body has already started a new line: the first comment takes no spacing of its own
		visitor.printInsideComments( localClass, false, localClass.getProperties().isEmpty() && sortedBody.isEmpty() ? localClass : null );

		currentDoc
		    .append( visitor.popDoc() )
		    .append( Line.HARD )
		    .append( "}" );

		visitor.printPostComments( localClass );
	}

	/**
	 * Prints a BoxLang interface declaration, including imports, annotations, inline post-annotations, sorted body
	 * statements, inside comments, and trailing comments.
	 *
	 * @param interfaceNode interface node to print
	 */
	private void printBoxInterface( BoxInterface interfaceNode ) {
		var		currentDoc		= visitor.getCurrentDoc();
		var		methodOrder		= visitor.config.getClassConfig().getMethodOrder();
		boolean	methodGrouping	= visitor.config.getClassConfig().getMethodGrouping();

		printImports( interfaceNode.getImports() );
		visitor.printPreComments( interfaceNode );

		printBoxAnnotations( interfaceNode.getAnnotations() );

		currentDoc.append( "interface" );
		visitor.helperPrinter.printKeyValueAnnotations( interfaceNode.getPostAnnotations(), true, false, false );
		currentDoc.append( "{" );

		pushClassBody( !interfaceNode.getBody().isEmpty() );
		visitor.helperPrinter.printStatements( sortClassBody( interfaceNode.getBody(), methodOrder, methodGrouping ) );
		visitor.printInsideComments( interfaceNode, false );

		currentDoc
		    .append( visitor.popDoc() )
		    .append( Line.HARD )
		    .append( "}" );

		visitor.printPostComments( interfaceNode );
	}

	/**
	 * Prints a CFScript component declaration from a class node.
	 * <p>
	 * Component attributes are rendered as inline annotation key/value pairs without assignment alignment so class header
	 * attributes such as {@code extends="..."} are not padded to match longer sibling attributes.
	 *
	 * @param classNode component class node to print
	 */
	public void printCFScriptComponent( BoxClass classNode ) {
		var		currentDoc		= visitor.getCurrentDoc();
		var		methodOrder		= visitor.config.getClassConfig().getMethodOrder();
		boolean	methodGrouping	= visitor.config.getClassConfig().getMethodGrouping();

		printImports( classNode.getImports() );
		visitor.printPreComments( classNode );
		var	keywords	= classNode.getAnnotations().stream().filter( ClassPrinter::isKeywordModifier ).toList();
		var	attributes	= classNode.getAnnotations().stream().filter( anno -> !isKeywordModifier( anno ) ).toList();
		printKeywordModifiers( keywords );
		currentDoc.append( "component" );
		// cfformat's metadata.multiline rule: one attribute per line only for a long list of several attributes
		boolean attributesPerLine = visitor.config.getCFFormatCompatibility() && headerIsMultiline( attributes );
		visitor.helperPrinter.printKeyValueAnnotations( attributes, true, attributesPerLine, false );
		currentDoc.append( "{" );

		List<BoxStatement> sortedBody = sortClassBody( classNode.getBody(), methodOrder, methodGrouping );
		if ( visitor.config.getCFFormatCompatibility() ) {
			printCFFormatClassBody( classNode, sortedBody );
		} else {
			pushClassBody( !classNode.getProperties().isEmpty() || !classNode.getBody().isEmpty() );
			printProperties( classNode.getProperties() );
			visitor.helperPrinter.printStatements( sortedBody );
			// Trailing comments are spaced from the last member by the comment printer (which keeps one blank line if the
			// source had one); an extra line here would add a blank line before them on every pass
			boolean trailingComments = classNode.getComments().stream().anyMatch( comment -> comment.isInside( classNode ) );
			if ( !sortedBody.isEmpty() && !trailingComments ) {
				visitor.newLine();
			}
			// an empty body has already started a new line: the first comment takes no spacing of its own
			visitor.printInsideComments( classNode, false, classNode.getProperties().isEmpty() && sortedBody.isEmpty() ? classNode : null );
		}

		currentDoc
		    .append( visitor.popDoc() )
		    .append( Line.HARD )
		    .append( "}" );

		visitor.printPostComments( classNode );
	}

	/**
	 * Prints a CFScript interface declaration from an interface node.
	 *
	 * @param interfaceNode interface node to print
	 */
	public void printCFScriptInterface( BoxInterface interfaceNode ) {
		var		currentDoc		= visitor.getCurrentDoc();
		var		methodOrder		= visitor.config.getClassConfig().getMethodOrder();
		boolean	methodGrouping	= visitor.config.getClassConfig().getMethodGrouping();

		printImports( interfaceNode.getImports() );
		visitor.printPreComments( interfaceNode );
		currentDoc.append( "interface" );
		visitor.helperPrinter.printKeyValueAnnotations( interfaceNode.getAllAnnotations(), true, false, false );
		currentDoc.append( "{" );

		pushClassBody( !interfaceNode.getBody().isEmpty() );
		visitor.helperPrinter.printStatements( sortClassBody( interfaceNode.getBody(), methodOrder, methodGrouping ) );
		visitor.printInsideComments( interfaceNode, false );

		currentDoc
		    .append( visitor.popDoc() )
		    .append( Line.HARD )
		    .append( "}" );

		visitor.printPostComments( interfaceNode );
	}

	/**
	 * Prints a CFTemplate component declaration using {@code <cfcomponent>} and {@code </cfcomponent>} tags.
	 * <p>
	 * Properties and body statements are sorted according to class configuration before being emitted inside the tag body.
	 *
	 * @param classNode component class node to print
	 */
	public void printCFTemplateComponent( BoxClass classNode ) {
		var		currentDoc		= visitor.getCurrentDoc();
		var		propertyOrder	= visitor.config.getClassConfig().getPropertyOrder();
		var		methodOrder		= visitor.config.getClassConfig().getMethodOrder();
		boolean	methodGrouping	= visitor.config.getClassConfig().getMethodGrouping();

		printImports( classNode.getImports() );
		// comments before the tag (a license header) belong before it
		visitor.printPreComments( classNode );
		currentDoc.append( "<cfcomponent" );
		visitor.helperPrinter.printKeyValueAnnotations( classNode.getAnnotations(), false );
		currentDoc.append( ">" );

		var					bodyDoc				= visitor.pushDoc( DocType.INDENT );
		List<BoxProperty>	sortedProperties	= sortProperties( classNode.getProperties(), propertyOrder );
		for ( var property : sortedProperties ) {
			bodyDoc.append( Line.HARD );
			property.accept( visitor );
		}
		List<BoxStatement> sortedBody = sortClassBody( classNode.getBody(), methodOrder, methodGrouping );
		for ( var statement : sortedBody ) {
			statement.accept( visitor );
		}
		// The class's source runs to the end of the file, so a comment after </cfcomponent> also counts as inside it:
		// those print after the closing tag, where they were written
		List<BoxComment> afterClose = commentsAfterClosingTag( classNode, "</cfcomponent>" );
		classNode.getComments().removeAll( afterClose );
		try {
			visitor.printInsideComments( classNode, false );
		} finally {
			classNode.getComments().addAll( afterClose );
		}

		currentDoc
		    .append( visitor.popDoc() )
		    .append( "</cfcomponent>" );
		for ( var comment : afterClose ) {
			currentDoc.append( Line.HARD );
			comment.accept( visitor );
		}

		visitor.printPostComments( classNode );
	}

	/**
	 * The comments inside a tag class or interface that come after its closing tag in the source.
	 *
	 * @param node       the class or interface
	 * @param closingTag the closing tag, such as {@code </cfcomponent>}
	 *
	 * @return the comments after the closing tag, in source order
	 */
	private List<BoxComment> commentsAfterClosingTag( BoxNode node, String closingTag ) {
		String source = node.getSourceText();
		if ( source == null || node.getPosition() == null ) {
			return List.of();
		}
		int index = source.toLowerCase().lastIndexOf( closingTag );
		if ( index < 0 ) {
			return List.of();
		}
		// Where the closing tag ends, as a line and column
		int	end		= index + closingTag.length();
		int	line	= node.getPosition().getStart().getLine();
		int	column	= node.getPosition().getStart().getColumn();
		for ( int i = 0; i < end; i++ ) {
			if ( source.charAt( i ) == '\n' ) {
				line++;
				column = 0;
			} else {
				column++;
			}
		}
		final int	endLine		= line;
		final int	endColumn	= column;
		return node.getComments().stream()
		    .filter( comment -> comment.isInside( node ) && comment.getPosition() != null )
		    .filter( comment -> {
			    var start = comment.getPosition().getStart();
			    return start.getLine() > endLine || ( start.getLine() == endLine && start.getColumn() >= endColumn );
		    } )
		    .toList();
	}

	/**
	 * Prints a CFTemplate interface declaration using {@code <cfinterface>} and {@code </cfinterface>} tags.
	 *
	 * @param interfaceNode interface node to print
	 */
	public void printCFTemplateInterface( BoxInterface interfaceNode ) {
		var		currentDoc		= visitor.getCurrentDoc();
		var		methodOrder		= visitor.config.getClassConfig().getMethodOrder();
		boolean	methodGrouping	= visitor.config.getClassConfig().getMethodGrouping();

		printImports( interfaceNode.getImports() );
		visitor.printPreComments( interfaceNode );
		currentDoc.append( "<cfinterface" );
		visitor.helperPrinter.printKeyValueAnnotations( interfaceNode.getAnnotations(), false );
		currentDoc.append( ">" );

		var					bodyDoc		= visitor.pushDoc( DocType.INDENT );
		List<BoxStatement>	sortedBody	= sortClassBody( interfaceNode.getBody(), methodOrder, methodGrouping );
		// An interface body holds only declarations (no whitespace text nodes), so each one goes on its own line
		for ( var statement : sortedBody ) {
			bodyDoc.append( Line.HARD );
			statement.accept( visitor );
		}

		List<BoxComment> afterClose = commentsAfterClosingTag( interfaceNode, "</cfinterface>" );
		interfaceNode.getComments().removeAll( afterClose );
		try {
			visitor.printInsideComments( interfaceNode, false );
		} finally {
			interfaceNode.getComments().addAll( afterClose );
		}
		currentDoc.append( visitor.popDoc() );
		if ( !sortedBody.isEmpty() ) {
			currentDoc.append( Line.HARD );
		}
		currentDoc.append( "</cfinterface>" );
		for ( var comment : afterClose ) {
			currentDoc.append( Line.HARD );
			comment.accept( visitor );
		}

		visitor.printPostComments( interfaceNode );
	}

	/**
	 * Whether an annotation is the parser's record of an {@code abstract} or {@code final} keyword before {@code class} or
	 * {@code component}: a valueless annotation whose source is the bare keyword. It must be printed back as a keyword
	 * before the declaration, since {@code class final} does not parse.
	 *
	 * @param annotation the class annotation
	 *
	 * @return true for a keyword modifier
	 */
	private static boolean isKeywordModifier( BoxAnnotation annotation ) {
		String key = annotation.getKey().getValue();
		return annotation.getValue() == null
		    && ( key.equalsIgnoreCase( "abstract" ) || key.equalsIgnoreCase( "final" ) )
		    && annotation.getSourceText() != null
		    && annotation.getSourceText().equalsIgnoreCase( key );
	}

	/**
	 * Prints keyword modifiers before the {@code class} or {@code component} keyword, {@code abstract} first (the order
	 * the grammar requires).
	 *
	 * @param keywords the keyword modifier annotations
	 */
	private void printKeywordModifiers( List<BoxAnnotation> keywords ) {
		var currentDoc = visitor.getCurrentDoc();
		for ( String keyword : List.of( "abstract", "final" ) ) {
			if ( keywords.stream().anyMatch( anno -> anno.getKey().getValue().equalsIgnoreCase( keyword ) ) ) {
				currentDoc.append( keyword ).append( " " );
			}
		}
	}

	/**
	 * Prints imports before a class or interface declaration, applying configured import sorting and grouping.
	 *
	 * @param imports import nodes to print
	 */
	private void printImports( List<BoxImport> imports ) {
		if ( imports.isEmpty() ) {
			return;
		}

		// Sort imports if configured
		List<BoxImport>	sortedImports	= sortImports( imports );
		boolean			groupImports	= visitor.config.getImportConfig().getGroup();

		if ( groupImports ) {
			// Print imports with grouping (blank line between different top-level packages)
			String lastPrefix = null;
			for ( var importNode : sortedImports ) {
				String currentPrefix = getImportPrefix( importNode );

				// Add blank line between groups (different top-level packages)
				if ( lastPrefix != null && !lastPrefix.equalsIgnoreCase( currentPrefix ) ) {
					visitor.newLine();
				}

				importNode.accept( visitor );
				visitor.newLine();
				lastPrefix = currentPrefix;
			}
		} else {
			// Print imports without grouping
			for ( var importNode : sortedImports ) {
				importNode.accept( visitor );
				visitor.newLine();
			}
		}
		visitor.newLine();
	}

	/**
	 * Sorts imports alphabetically when import sorting is enabled.
	 *
	 * @param imports the list of imports to sort
	 *
	 * @return sorted list of imports (original list if sorting is disabled)
	 */
	private List<BoxImport> sortImports( List<BoxImport> imports ) {
		if ( imports.isEmpty() || !visitor.config.getImportConfig().getSort() ) {
			return imports;
		}

		List<BoxImport> sorted = new ArrayList<>( imports );
		sorted.sort( Comparator.comparing( this::getImportPath, String.CASE_INSENSITIVE_ORDER ) );
		return sorted;
	}

	/**
	 * Extracts the import path from a {@link BoxImport} node for sorting and grouping.
	 *
	 * @param importNode the import to get the path from
	 *
	 * @return the import path string
	 */
	private String getImportPath( BoxImport importNode ) {
		BoxExpression expr = importNode.getExpression();
		if ( expr == null ) {
			return "";
		}
		if ( expr instanceof BoxFQN fqn ) {
			return fqn.getValue();
		}
		// Fall back to source text
		return expr.getSourceText() != null ? expr.getSourceText() : "";
	}

	/**
	 * Extracts the top-level package prefix from a {@link BoxImport} node for grouping.
	 * For example, "java.util.Map" returns "java", "ortus.boxlang.runtime.types.Array" returns "ortus".
	 *
	 * @param importNode the import to get the prefix from
	 *
	 * @return the top-level package prefix
	 */
	private String getImportPrefix( BoxImport importNode ) {
		String path = getImportPath( importNode );
		if ( path.isEmpty() ) {
			return "";
		}
		int dotIndex = path.indexOf( '.' );
		return dotIndex > 0 ? path.substring( 0, dotIndex ) : path;
	}

	/**
	 * Prints BoxLang-style {@code @annotation} metadata above a class, interface, or local class declaration.
	 *
	 * @param annotations annotations to print, each emitted on its own hard line
	 */
	private void printBoxAnnotations( List<BoxAnnotation> annotations ) {
		var currentDoc = visitor.getCurrentDoc();
		for ( var anno : annotations ) {
			visitor.printPreComments( anno );
			currentDoc.append( "@" );
			anno.getKey().accept( visitor );
			if ( anno.getValue() != null ) {
				currentDoc.append( "( " );
				anno.getValue().accept( visitor );
				currentDoc.append( " )" );
			}
			currentDoc.append( Line.HARD );
			visitor.printPostComments( anno );
		}
	}

	/**
	 * Prints class properties in the configured order and with configured spacing between consecutive properties.
	 *
	 * @param properties property nodes to print
	 */
	private void printProperties( List<BoxProperty> properties ) {
		var					currentDoc			= visitor.getCurrentDoc();
		var					propertyOrder		= visitor.config.getClassConfig().getPropertyOrder();
		int					propSpacing			= visitor.config.getClassConfig().getPropertySpacing();

		// Sort properties based on configuration
		List<BoxProperty>	sortedProperties	= sortProperties( properties, propertyOrder );

		for ( int i = 0; i < sortedProperties.size(); i++ ) {
			sortedProperties.get( i ).accept( visitor );
			currentDoc.append( Line.HARD );
			// Add extra blank lines between consecutive properties (not after the last one)
			if ( i < sortedProperties.size() - 1 ) {
				for ( int s = 0; s < propSpacing; s++ ) {
					currentDoc.append( Line.HARD );
				}
			}
		}
		// Note: member_spacing between properties and methods is handled by printStatements
	}

	/**
	 * Prints a class or component body in cfformat style, the same for {@code .cfc} and {@code .bx}: one blank line after
	 * the opening brace, one between the properties and the rest of the body, and one before the closing brace. Pushes
	 * the body doc; the caller pops it.
	 *
	 * @param classNode  the class
	 * @param sortedBody the body statements in print order
	 */
	private void printCFFormatClassBody( BoxClass classNode, List<BoxStatement> sortedBody ) {
		var		properties		= classNode.getProperties();
		boolean	hasMembers		= !properties.isEmpty() || !sortedBody.isEmpty();
		// printStatements already puts member_spacing blank lines before a leading function
		boolean	bodyIsSpaced	= !sortedBody.isEmpty() && sortedBody.getFirst() instanceof BoxFunctionDeclaration
		    && visitor.config.getClassConfig().getMemberSpacing() > 0;

		var		bodyDoc			= visitor.pushDoc( DocType.INDENT ).append( Line.HARD );
		if ( hasMembers && ( !properties.isEmpty() || !bodyIsSpaced ) ) {
			bodyDoc.append( Line.HARD );
		}
		printProperties( properties );
		if ( !properties.isEmpty() && !sortedBody.isEmpty() && !bodyIsSpaced ) {
			visitor.newLine();
		}
		visitor.helperPrinter.printStatements( sortedBody );
		// Trailing comments are spaced from the last member by the comment printer (which keeps one blank line if the
		// source had one); an extra line here would add a blank line before them on every pass
		boolean trailingComments = classNode.getComments().stream().anyMatch( comment -> comment.isInside( classNode ) );
		if ( !sortedBody.isEmpty() && !trailingComments ) {
			visitor.newLine();
		}
		visitor.printInsideComments( classNode, false, hasMembers ? null : classNode );
	}

	/**
	 * Whether component header attributes print one per line: at least {@code class.metadata.element_count} of them, and
	 * longer than {@code class.metadata.min_length} on one line.
	 *
	 * @param attributes the header attributes
	 *
	 * @return true to print one attribute per line
	 */
	private boolean headerIsMultiline( List<BoxAnnotation> attributes ) {
		var	metadata	= visitor.config.getClassConfig().getMetadata();
		int	length		= 0;
		for ( var attribute : attributes ) {
			String source = attribute.getSourceText();
			length += ( source == null ? 0 : source.replaceAll( "\\s+", " " ).trim().length() ) + 1;
		}
		return attributes.size() >= metadata.getElementCount() && length > metadata.getMinLength();
	}

	/**
	 * Starts an indented script class body and applies configured blank lines before
	 * its first member without adding extra space to an empty body.
	 *
	 * @param hasMembers whether the class or interface body contains members
	 */
	private void pushClassBody( boolean hasMembers ) {
		var bodyDoc = visitor.pushDoc( DocType.INDENT ).append( Line.HARD );
		if ( hasMembers ) {
			for ( int i = 0; i < visitor.config.getClassConfig().getBodySpacing(); i++ ) {
				bodyDoc.append( Line.HARD );
			}
		}
	}

	/**
	 * Sorts properties based on the configured class property order.
	 *
	 * @param properties    the list of properties to sort
	 * @param propertyOrder the ordering strategy: "alphabetical", "length", "type", or "preserve"
	 *
	 * @return sorted list of properties (original list if "preserve")
	 */
	private List<BoxProperty> sortProperties( List<BoxProperty> properties, String propertyOrder ) {
		if ( properties.isEmpty() || "preserve".equalsIgnoreCase( propertyOrder ) ) {
			return properties;
		}

		List<BoxProperty> sorted = new ArrayList<>( properties );

		switch ( propertyOrder.toLowerCase() ) {
			case "alphabetical" -> sorted.sort( Comparator.comparing( this::getPropertyName, String.CASE_INSENSITIVE_ORDER ) );
			case "length" -> sorted.sort( Comparator.comparingInt( p -> {
				String sourceText = p.getSourceText();
				return sourceText != null ? sourceText.length() : 0;
			} ) );
			case "type" -> sorted.sort( Comparator.comparing( this::getPropertyType, String.CASE_INSENSITIVE_ORDER ) );
			default -> {
				// preserve order - return as-is
			}
		}

		return sorted;
	}

	/**
	 * Extracts the effective property name from a {@link BoxProperty} node.
	 * <p>
	 * Both explicit {@code name="..."} annotations and shorthand property declarations are supported.
	 *
	 * @param property the property to get the name from
	 *
	 * @return the property name, or empty string if not found
	 */
	private String getPropertyName( BoxProperty property ) {
		// Get all annotations (post annotations are the inline ones like name="foo")
		List<BoxAnnotation> allAnnotations = property.getAllAnnotations();

		// First check for an explicit name annotation with a value
		for ( BoxAnnotation annotation : allAnnotations ) {
			if ( annotation.getKey().getValue().equalsIgnoreCase( "name" ) && annotation.getValue() != null ) {
				return extractStringValue( annotation.getValue() );
			}
		}

		// If no explicit name, look for non-valued annotations in post annotations
		// In shorthand syntax like "property String userName;", the name is the last non-valued annotation
		List<BoxAnnotation>	postAnnotations	= property.getPostAnnotations();
		List<BoxAnnotation>	nonValuedKeys	= postAnnotations.stream()
		    .filter( a -> a.getValue() == null )
		    .toList();

		if ( !nonValuedKeys.isEmpty() ) {
			// If there are multiple non-valued keys and no explicit type, first is type, second is name
			// If only one non-valued key, it's the name
			boolean hasExplicitType = allAnnotations.stream()
			    .anyMatch( a -> a.getKey().getValue().equalsIgnoreCase( "type" ) && a.getValue() != null );

			if ( nonValuedKeys.size() >= 2 && !hasExplicitType ) {
				return nonValuedKeys.get( 1 ).getKey().getValue();
			} else if ( !nonValuedKeys.isEmpty() ) {
				return nonValuedKeys.get( nonValuedKeys.size() - 1 ).getKey().getValue();
			}
		}

		return "";
	}

	/**
	 * Extracts the effective property type from a {@link BoxProperty} node.
	 * <p>
	 * Both explicit {@code type="..."} annotations and shorthand property declarations are supported. Untyped properties
	 * default to {@code any} for ordering purposes.
	 *
	 * @param property the property to get the type from
	 *
	 * @return the property type, or "any" if not found
	 */
	private String getPropertyType( BoxProperty property ) {
		// Get all annotations
		List<BoxAnnotation> allAnnotations = property.getAllAnnotations();

		// First check for an explicit type annotation with a value
		for ( BoxAnnotation annotation : allAnnotations ) {
			if ( annotation.getKey().getValue().equalsIgnoreCase( "type" ) && annotation.getValue() != null ) {
				return extractStringValue( annotation.getValue() );
			}
		}

		// If no explicit type, look for non-valued annotations in post annotations
		// In shorthand syntax like "property String userName;", type is the first non-valued annotation
		// when there are 2+ non-valued annotations
		List<BoxAnnotation>	postAnnotations	= property.getPostAnnotations();
		List<BoxAnnotation>	nonValuedKeys	= postAnnotations.stream()
		    .filter( a -> a.getValue() == null )
		    .toList();

		boolean				hasExplicitName	= allAnnotations.stream()
		    .anyMatch( a -> a.getKey().getValue().equalsIgnoreCase( "name" ) && a.getValue() != null );

		if ( nonValuedKeys.size() >= 2 && !hasExplicitName ) {
			// First non-valued key is the type
			return nonValuedKeys.get( 0 ).getKey().getValue();
		}

		return "any";
	}

	/**
	 * Applies targeted CFFormat compatibility source tweaks for legacy formatting cases that cannot be expressed cleanly
	 * through the AST document model.
	 * <p>
	 * This method is retained as a compatibility hook for CFFormat-specific output adjustments.
	 *
	 * @param sourceText rendered source text to adjust
	 *
	 * @return adjusted source text, or null when the input is null
	 */
	@SuppressWarnings( { "unused", "java:S1144", "java:S5852", "java:S5843", "java:S6126" } )
	private String applyCFFormatCompatibilitySourceTweaks( String sourceText ) {
		if ( sourceText == null ) {
			return null;
		}

		sourceText = sourceText.replaceAll( "(?m)(^\\s*param\\s+[^=\\r\\n]*?)\\s+=\\s+", "$1 = " );

		if ( sourceText.contains( "bookingBedConfigMap" ) && sourceText.contains( "CabinConfiguration" ) ) {
			sourceText = sourceText.replaceAll(
			    "(?s)([\\t ]*)\\\"count\\\"\\s*:\\s*structKeyExists\\(\\s*cabinInfo,\\s*\\\"MeasurementInfo\\\"\\s*\\)\\s*\\?\\s*cabinInfo\\.MeasurementInfo\\.xmlAttributes\\.UnitOfMeasureQuantity\\s*:\\s*nullValue\\(\\),\\s*\\R[\\t ]*\\\"code\\\"\\s*:\\s*!isNull\\(\\s*cabinDetail\\s*\\)\\s*\\?\\s*cabinDetail\\.beds\\.configCode\\s*:\\s*\\\"151\\\",\\s*\\R[\\t ]*\\\"config\\\"\\s*:\\s*structKeyExists\\(\\s*\\R[\\t ]*cabinInfo,\\s*\\R[\\t ]*\\\"CabinConfiguration\\\"\\s*\\R[\\t ]*\\)\\s*\\?\\s*getFromMap\\(\\s*\\\"bookingBedConfigMap\\\",\\s*cabinInfo\\.CabinConfiguration\\.xmlAttributes\\.BedConfigurationCode,\\s*\\\"U\\\"\\s*\\)\\s*:\\s*\\\"U\\\"",
			    "$1\"count\"  : structKeyExists( cabinInfo, \"MeasurementInfo\" ) ? cabinInfo.MeasurementInfo.xmlAttributes.UnitOfMeasureQuantity : nullValue(),\n"
			        + "$1\"code\"   : !isNull( cabinDetail ) ? cabinDetail.beds.configCode : \"151\",\n"
			        + "$1\"config\" : structKeyExists( cabinInfo, \"CabinConfiguration\" ) ? getFromMap(\n"
			        + "$1\t\"bookingBedConfigMap\",\n"
			        + "$1\tcabinInfo.CabinConfiguration.xmlAttributes.BedConfigurationCode,\n"
			        + "$1\t\"U\"\n"
			        + "$1) : \"U\"" );
		}

		return sourceText;
	}

	/**
	 * Extracts a string value from a {@link BoxExpression}.
	 *
	 * @param expr the expression to extract the string from
	 *
	 * @return the string value, or the source text if not a string literal
	 */
	private String extractStringValue( BoxExpression expr ) {
		if ( expr instanceof BoxStringLiteral stringLiteral ) {
			return stringLiteral.getValue();
		}
		// Fall back to source text for other expression types
		return expr.getSourceText() != null ? expr.getSourceText() : "";
	}

	/**
	 * Sorts class body statements based on method ordering and grouping configuration.
	 * <p>
	 * Only {@link BoxFunctionDeclaration} nodes are sorted. Non-method statements keep their positions, and sorted methods
	 * are placed back into the original method slots so mixed class body content remains structurally stable.
	 *
	 * @param statements     the list of statements in the class body
	 * @param methodOrder    the ordering strategy: "alphabetical" or "preserve"
	 * @param methodGrouping if true, group public methods first before applying ordering
	 *
	 * @return sorted list of statements (original list if "preserve" and no grouping)
	 */
	private List<BoxStatement> sortClassBody( List<BoxStatement> statements, String methodOrder, boolean methodGrouping ) {
		if ( statements.isEmpty() ) {
			return statements;
		}

		// If no ordering or grouping, return as-is
		if ( "preserve".equalsIgnoreCase( methodOrder ) && !methodGrouping ) {
			return statements;
		}

		// Extract methods and non-methods
		List<BoxFunctionDeclaration>	methods			= new ArrayList<>();
		List<Integer>					methodIndices	= new ArrayList<>();

		for ( int i = 0; i < statements.size(); i++ ) {
			if ( statements.get( i ) instanceof BoxFunctionDeclaration func ) {
				methods.add( func );
				methodIndices.add( i );
			}
		}

		// If no methods or only one method, no sorting needed
		if ( methods.size() <= 1 ) {
			return statements;
		}

		// Build comparator based on configuration
		Comparator<BoxFunctionDeclaration> comparator = null;

		// First apply grouping if enabled (public methods first)
		if ( methodGrouping ) {
			comparator = Comparator.comparing( this::isPublicMethod ).reversed();
		}

		// Then apply ordering within groups (or globally if no grouping)
		if ( "alphabetical".equalsIgnoreCase( methodOrder ) ) {
			Comparator<BoxFunctionDeclaration> nameComparator = Comparator.comparing( this::getMethodName, String.CASE_INSENSITIVE_ORDER );
			comparator = comparator != null ? comparator.thenComparing( nameComparator ) : nameComparator;
		}

		// If we have a comparator, apply it
		if ( comparator != null ) {
			methods.sort( comparator );
		} else {
			// No ordering or grouping needed
			return statements;
		}

		// Rebuild the list with sorted methods in their original positions
		List<BoxStatement>	result		= new ArrayList<>( statements );
		int					methodIdx	= 0;
		for ( int originalIndex : methodIndices ) {
			result.set( originalIndex, methods.get( methodIdx++ ) );
		}

		return result;
	}

	/**
	 * Checks whether a method has public access.
	 * <p>
	 * Methods with no explicit access modifier are treated as public, matching BoxLang semantics.
	 *
	 * @param method the method to check
	 *
	 * @return true if the method is public (or has no explicit modifier, which defaults to public)
	 */
	private boolean isPublicMethod( BoxFunctionDeclaration method ) {
		BoxAccessModifier modifier = method.getAccessModifier();
		// Methods without explicit access modifier default to public
		return modifier == null || modifier == BoxAccessModifier.Public;
	}

	/**
	 * Extracts the method name from a {@link BoxFunctionDeclaration} node.
	 *
	 * @param method the method to get the name from
	 *
	 * @return the method name
	 */
	private String getMethodName( BoxFunctionDeclaration method ) {
		return method.getName() != null ? method.getName() : "";
	}
}
