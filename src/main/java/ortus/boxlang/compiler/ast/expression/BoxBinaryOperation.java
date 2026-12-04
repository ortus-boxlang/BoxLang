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
package ortus.boxlang.compiler.ast.expression;

import java.util.Map;

import ortus.boxlang.compiler.ast.BoxExpression;
import ortus.boxlang.compiler.ast.BoxNode;
import ortus.boxlang.compiler.ast.Position;
import ortus.boxlang.compiler.ast.visitor.ReplacingBoxVisitor;
import ortus.boxlang.compiler.ast.visitor.VoidBoxVisitor;

/**
 * AST Node representing access binary operation
 */
public class BoxBinaryOperation extends BoxExpression {

	private BoxExpression		left;
	private BoxExpression		right;
	private BoxBinaryOperator	operator;
	/**
	 * The operator as written in the source (`and`, `AND`, `&&`, `eq`, `NOT`, ...), or null when the node was not parsed
	 * from source. Only the formatter reads it, to keep the written style.
	 */
	private String				operatorText;

	/**
	 * Creates the AST node
	 *
	 * @param left       left expression of binary operation
	 * @param operator   operator
	 * @param right      left expression of binary operation
	 * @param position   position of the statement in the source code
	 * @param sourceText source code that originated the Node
	 *
	 * @see BoxBinaryOperator for the supported operators
	 */
	public BoxBinaryOperation( BoxExpression left, BoxBinaryOperator operator, BoxExpression right, Position position, String sourceText ) {
		super( position, sourceText );
		setLeft( left );
		setRight( right );
		setOperator( operator );
	}

	public BoxExpression getLeft() {
		return left;
	}

	public BoxExpression getRight() {
		return right;
	}

	public BoxBinaryOperator getOperator() {
		return operator;
	}

	public void setLeft( BoxExpression left ) {
		replaceChildren( this.left, left );
		this.left = left;
		if ( this.left != null ) {
			this.left.setParent( this );
		}
	}

	public void setRight( BoxExpression right ) {
		replaceChildren( this.right, right );
		this.right = right;
		if ( this.right != null ) {
			this.right.setParent( this );
		}
	}

	/**
	 * @return the operator as written in the source, or null when not known
	 */
	public String getOperatorText() {
		return this.operatorText;
	}

	/**
	 * @param operatorText the operator as written in the source
	 *
	 * @return this node
	 */
	public BoxBinaryOperation setOperatorText( String operatorText ) {
		this.operatorText = operatorText;
		return this;
	}

	public void setOperator( BoxBinaryOperator operator ) {
		this.operator = operator;
	}

	@Override
	public Map<String, Object> toMap() {
		Map<String, Object> map = super.toMap();

		map.put( "left", left != null ? left.toMap() : null );
		map.put( "operator", enumToMap( operator ) );
		map.put( "right", right != null ? right.toMap() : null );
		return map;
	}

	public void accept( VoidBoxVisitor v ) {
		v.visit( this );
	}

	public BoxNode accept( ReplacingBoxVisitor v ) {
		return v.visit( this );
	}

	@Override
	public boolean returnsBoolean() {
		return this.operator.isBoolean();
	}

	@Override
	public boolean returnsNumber() {
		// Operators that ALWAYS return a number (division, modulus, bitwise, etc.)
		if ( this.operator.isNumeric() ) {
			return true;
		}
		// Set-aware operators (Plus, Minus, Star, Power) return Number only when
		// both operands are known to be numeric — otherwise the result may be a BoxSet.
		return switch ( this.operator ) {
			case Plus, Minus, Star, Power -> this.left.returnsNumber() && this.right.returnsNumber();
			default -> false;
		};
	}

}
