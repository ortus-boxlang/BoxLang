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
package ortus.boxlang.compiler.parser;

import static com.google.common.truth.Truth.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.compiler.ast.BoxNode;
import ortus.boxlang.compiler.ast.expression.BoxArgument;
import ortus.boxlang.compiler.ast.expression.BoxMethodInvocation;
import ortus.boxlang.compiler.ast.expression.BoxStringLiteral;
import ortus.boxlang.compiler.ast.expression.BoxStructLiteral;

/**
 * Where the parser puts a comment, and the positions that decision rests on.
 */
@DisplayName( "Comment association and argument name positions" )
public class CommentAssociationTest {

	/**
	 * Parses source text and asserts that it parsed without issues.
	 *
	 * @param code the source text to parse
	 * @param type the source type to parse it as
	 *
	 * @return the root node of the parsed tree
	 *
	 * @throws IOException if the parser cannot read the source
	 */
	private BoxNode parse( String code, BoxSourceType type ) throws IOException {
		ParsingResult result = new Parser().parse( code, type, false, false );
		assertThat( result.isCorrect() ).isTrue();
		return result.getRoot();
	}

	/**
	 * Checks the position of a named argument's name in BoxLang source: it spans only the name, so a comment inside the argument's value is not
	 * attributed to the name (BL-2859).
	 *
	 * @throws IOException if the parser cannot read the source
	 */
	@Test
	@DisplayName( "the name of a named argument covers only the name, not the whole argument (BoxLang)" )
	public void testNamedArgumentNamePositionBoxLang() throws IOException {
		assertNamedArgumentNamePosition( BoxSourceType.BOXSCRIPT );
	}

	/**
	 * Checks the position of a named argument's name in CFScript source: it spans only the name, so a comment inside the argument's value is not
	 * attributed to the name (BL-2859).
	 *
	 * @throws IOException if the parser cannot read the source
	 */
	@Test
	@DisplayName( "the name of a named argument covers only the name, not the whole argument (CFML)" )
	public void testNamedArgumentNamePositionCF() throws IOException {
		assertNamedArgumentNamePosition( BoxSourceType.CFSCRIPT );
	}

	/**
	 * Parses a call whose second argument is a multi-line arrow function and asserts that the name node of that argument is one line and four
	 * columns wide, while the argument itself still ends on a later line.
	 *
	 * @param type the source type to parse the call as
	 *
	 * @throws IOException if the parser cannot read the source
	 */
	private void assertNamedArgumentNamePosition( BoxSourceType type ) throws IOException {
		BoxNode				root		= parse( "foo(\n\ttitle: \"x\",\n\tbody: () => {\n\t\tbar()\n\t}\n)", type );
		List<BoxArgument>	arguments	= root.getDescendantsOfType( BoxArgument.class );
		assertThat( arguments ).hasSize( 2 );

		BoxArgument body = arguments.get( 1 );
		assertThat( body.getName() ).isInstanceOf( BoxStringLiteral.class );
		var	name	= body.getName();
		var	range	= name.getPosition();
		assertThat( name.getSourceText() ).isEqualTo( "body" );
		assertThat( range.getStart().getLine() ).isEqualTo( range.getEnd().getLine() );
		assertThat( range.getEnd().getColumn() - range.getStart().getColumn() ).isEqualTo( 4 );
		// the argument itself still spans its value
		assertThat( body.getPosition().getEnd().getLine() ).isGreaterThan( range.getEnd().getLine() );
	}

	/**
	 * Checks that a comment written inside the struct argument of the first call of a method chain stays with that struct and is not attached to any
	 * call of the chain, in both BoxLang and CFScript (BL-2859). A comment attached to the chain would be printed after the whole chain.
	 *
	 * @throws IOException if the parser cannot read the source
	 */
	@Test
	@DisplayName( "a comment inside the first call of a method chain belongs to that call, not to the chain" )
	public void testCommentInsideChainReceiver() throws IOException {
		String code = """
		              foo( {
		              	a: 1,
		              	// inside the struct
		              	b: 2
		              } )
		              .bar()
		              .baz()
		              """;
		for ( BoxSourceType type : List.of( BoxSourceType.BOXSCRIPT, BoxSourceType.CFSCRIPT ) ) {
			BoxNode						root	= parse( code, type );
			List<BoxMethodInvocation>	chain	= root.getDescendantsOfType( BoxMethodInvocation.class );
			assertThat( chain ).hasSize( 2 );
			for ( BoxMethodInvocation call : chain ) {
				assertThat( call.getComments() ).isEmpty();
			}
			BoxStructLiteral	struct	= root.getDescendantsOfType( BoxStructLiteral.class ).get( 0 );
			long				inside	= struct.getDescendantsOfType( BoxNode.class ).stream().mapToLong( node -> node.getComments().size() ).sum()
			    + struct.getComments().size();
			assertThat( inside ).isEqualTo( 1L );
		}
	}

	/**
	 * Checks that a comment written before a method chain is attached to exactly one node of the tree, so no comment is dropped or duplicated when
	 * the chain is parsed (BL-2859).
	 *
	 * @throws IOException if the parser cannot read the source
	 */
	@Test
	@DisplayName( "a comment before a whole method chain is not lost" )
	public void testCommentBeforeChain() throws IOException {
		BoxNode	root	= parse( """
		                         // before it all
		                         foo( 1 )
		                         .bar()
		                         .baz()
		                         """, BoxSourceType.BOXSCRIPT );
		long	total	= root.getDescendantsOfType( BoxNode.class ).stream().mapToLong( node -> node.getComments().size() ).sum() + root.getComments().size();
		assertThat( total ).isEqualTo( 1L );
	}
}
