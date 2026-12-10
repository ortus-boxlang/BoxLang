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
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ortus.boxlang.compiler.ast.BoxNode;
import ortus.boxlang.compiler.ast.expression.BoxStringLiteral;
import ortus.boxlang.compiler.ast.statement.BoxBufferOutput;

/**
 * Finds the parts of a template whose whitespace is content: the inside of {@code <pre>} and {@code <textarea>}
 * elements. Re-indenting a line there changes what the page renders (or what a form submits), so the template printer
 * emits those parts exactly as written.
 * <p>
 * Template text is a sequence of text nodes between tags and expressions, and an element can span several of them
 * ({@code <pre>#name#</pre>}). The analysis walks the text nodes in source order, tracking whether an element is open,
 * and records which nodes touch such an element.
 */
final class TemplateVerbatim {

	/** An opening or closing {@code pre} or {@code textarea} tag; an opening tag may be cut short by an expression in its attributes. */
	private static final Pattern	ELEMENT	= Pattern.compile( "<(/?)(pre|textarea)(?![\\w:-])", Pattern.CASE_INSENSITIVE );

	/** The text nodes in source order, with whether an element is open after each */
	private final List<Text>		texts	= new ArrayList<>();
	/** Text nodes that open, close or sit inside a verbatim element */
	private final Set<BoxNode>		verbatimTexts	= Collections.newSetFromMap( new IdentityHashMap<>() );

	/**
	 * One template text node in source order.
	 *
	 * @param node      the text node
	 * @param openAfter whether a {@code pre} or {@code textarea} element is still open after this node
	 */
	private record Text( BoxNode node, boolean openAfter ) {
	}

	/**
	 * Creates an empty analysis; {@link #of(BoxNode)} is the only caller and fills it in.
	 */
	private TemplateVerbatim() {
	}

	/**
	 * Analyzes the template a node belongs to.
	 *
	 * @param any any node of the template
	 *
	 * @return the analysis, or null when the template has no {@code pre} or {@code textarea} at all
	 */
	static TemplateVerbatim of( BoxNode any ) {
		BoxNode root = any;
		while ( root.getParent() != null ) {
			root = root.getParent();
		}
		List<BoxBufferOutput> buffers = new ArrayList<>( root.getDescendantsOfType( BoxBufferOutput.class ) );
		buffers.sort( Comparator.comparingInt( ( BoxBufferOutput b ) -> b.getPosition() == null ? 0 : b.getPosition().getStart().getLine() )
		    .thenComparingInt( b -> b.getPosition() == null ? 0 : b.getPosition().getStart().getColumn() ) );

		TemplateVerbatim	result	= new TemplateVerbatim();
		boolean				open	= false;
		String				name	= null;
		boolean				any2	= false;
		for ( BoxBufferOutput buffer : buffers ) {
			boolean	startsOpen	= open;
			boolean	touches		= startsOpen;
			if ( buffer.getExpression() instanceof BoxStringLiteral text ) {
				Matcher matcher = ELEMENT.matcher( text.getValue() );
				while ( matcher.find() ) {
					boolean	closing	= !matcher.group( 1 ).isEmpty();
					String	tag		= matcher.group( 2 ).toLowerCase();
					if ( !open && !closing ) {
						open	= true;
						name	= tag;
						touches	= true;
					} else if ( open && closing && tag.equals( name ) ) {
						open	= false;
						touches	= true;
					}
				}
			}
			if ( touches ) {
				any2 = true;
				if ( buffer.getExpression() instanceof BoxStringLiteral ) {
					result.verbatimTexts.add( buffer );
				}
			}
			result.texts.add( new Text( buffer, open ) );
		}
		return any2 ? result : null;
	}

	/**
	 * Whether a statement must be printed as written: text that opens, closes or sits inside a {@code pre}/{@code textarea},
	 * or any other node (an expression or a tag) that sits inside one.
	 *
	 * @param node the statement
	 *
	 * @return true when its whitespace is content
	 */
	boolean isVerbatim( BoxNode node ) {
		if ( this.verbatimTexts.contains( node ) ) {
			return true;
		}
		if ( node.getPosition() == null ) {
			return false;
		}
		boolean	open	= false;
		int		line	= node.getPosition().getStart().getLine();
		int		column	= node.getPosition().getStart().getColumn();
		for ( Text text : this.texts ) {
			if ( text.node() == node || text.node().getPosition() == null ) {
				continue;
			}
			var end = text.node().getPosition().getEnd();
			if ( end.getLine() < line || ( end.getLine() == line && end.getColumn() <= column ) ) {
				open = text.openAfter();
			} else if ( text.node().getPosition().getStart().getLine() > line ) {
				break;
			}
		}
		return open;
	}
}
