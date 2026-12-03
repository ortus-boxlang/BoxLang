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

import ortus.boxlang.compiler.ast.expression.BoxArrayLiteral;

public class ArrayLiteralPrinter {

	private Visitor visitor;

	public ArrayLiteralPrinter( Visitor visitor ) {
		this.visitor = visitor;
	}

	/**
	 * Whether an array prints one element per line. Natively, when it has more than {@code element_count} elements. With
	 * cfformat compatibility, cfformat's rule: at least {@code element_count} elements and at least {@code min_length}
	 * long ("No matter how many elements an array has, if it is shorter than this length, keep it on one line").
	 *
	 * @param arrayNode the array literal
	 *
	 * @return true to print one element per line
	 */
	boolean isMultiline( BoxArrayLiteral arrayNode ) {
		var	multiline	= visitor.config.getArray().getMultiline();
		int	size		= arrayNode.getValues().size();
		if ( visitor.config.getCFFormatCompatibility() ) {
			int length = visitor.helperPrinter.literalWidth( arrayNode.getValues(), false, visitor.config.getArray().getPadding(), "" );
			return size > 0 && size >= multiline.getElementCount() && length >= multiline.getMinLength();
		}
		return multiline.getElementCount() < size;
	}

	public void print( BoxArrayLiteral arrayNode ) {
		visitor.printPreComments( arrayNode );

		var	currentDoc	= visitor.getCurrentDoc();

		var	arrayDoc	= visitor.pushDoc( DocType.GROUP );
		arrayDoc.append( "[" );

		var	values		= arrayNode.getValues();
		var	size		= values.size();
		var	multiline	= isMultiline( arrayNode );

		if ( size > 0 ) {
			var contentsDoc = visitor.pushDoc( DocType.INDENT );
			contentsDoc.append( multiline || visitor.config.getArray().getPadding() ? Line.LINE : Line.SOFT );

			for ( int i = 0; i < size; i++ ) {

				values.get( i ).accept( visitor );

				if ( i < size - 1 ) {
					contentsDoc.append( "," );
					contentsDoc.append( Line.LINE );
				}
			}

			visitor.printInsideComments( arrayNode, false );

			if ( multiline ) {
				contentsDoc.append( Line.BREAK_PARENT );
			}

			arrayDoc.append( visitor.popDoc() );
			arrayDoc.append( visitor.config.getArray().getPadding() ? Line.LINE : Line.SOFT );
		} else {
			// Check if there are inside comments — if so, force multiline to avoid collapsing
			boolean hasInsideComments = false;
			for ( var comment : arrayNode.getComments() ) {
				if ( comment.isInside( arrayNode ) ) {
					hasInsideComments = true;
					break;
				}
			}

			if ( hasInsideComments ) {
				var contentsDoc = visitor.pushDoc( DocType.INDENT );
				contentsDoc.append( Line.HARD );
				visitor.printInsideComments( arrayNode, false );
				arrayDoc.append( visitor.popDoc() ).append( Line.HARD );
			} else {
				visitor.printInsideComments( arrayNode, false );
				arrayDoc.append( visitor.config.getArray().getEmptyPadding() ? Line.LINE : Line.SOFT );
			}
		}

		arrayDoc.append( "]" );
		currentDoc.append( visitor.structLiteralPrinter.keepInlineForCFFormat( visitor.popDoc(), multiline ) );

		visitor.printPostComments( arrayNode );
	}

}
