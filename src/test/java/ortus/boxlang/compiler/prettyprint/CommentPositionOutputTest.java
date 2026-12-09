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

import static com.google.common.truth.Truth.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.parser.ParsingResult;
import ortus.boxlang.compiler.prettyprint.config.Config;

/**
 * The exact output for the comment positions the formatter used to drop, move or print differently on every pass. Each
 * test also formats the output again and expects the same text.
 */
@DisplayName( "Comment positions print exactly" )
public class CommentPositionOutputTest extends PrettyPrintTest {

	private String format( String source ) throws IOException {
		Config			config	= new Config();
		ParsingResult	parsed	= parser.parse( source, BoxSourceType.BOXSCRIPT, true, false );
		assertThat( parsed.isCorrect() ).isTrue();
		String			once	= PrettyPrint.prettyPrint( parsed.getRoot(), config );
		ParsingResult	again	= parser.parse( once, BoxSourceType.BOXSCRIPT, true, false );
		assertThat( again.isCorrect() ).isTrue();
		assertThat( normalizeLineEndings( PrettyPrint.prettyPrint( again.getRoot(), config ) ) ).isEqualTo( normalizeLineEndings( once ) );
		return stripFinalNewline( normalizeLineEndings( once ) );
	}

	/** Whether the output ends with a newline is a separate option; the expected text here never does */
	private static String stripFinalNewline( String text ) {
		return text.endsWith( "\n" ) ? text.substring( 0, text.length() - 1 ) : text;
	}

	private static String lines( String... lines ) {
		return String.join( "\n", lines );
	}

	@Test
	@DisplayName( "a comment after the last case of a switch stays before the closing brace (the printer dropped it)" )
	public void testSwitchEndComment() throws IOException {
		String out = format( lines(
		    "class {",
		    "\tfunction f() {",
		    "\t\tswitch ( x ) {",
		    "\t\t\tcase 1:",
		    "\t\t\t\tfoo()",
		    "\t\t\t\tbreak",
		    "\t\t\t// nothing else to do",
		    "\t\t}",
		    "\t}",
		    "}" ) );
		assertThat( out ).isEqualTo( lines(
		    "class {",
		    "",
		    "\tfunction f() {",
		    "\t\tswitch ( x ) {",
		    "\t\t\tcase 1:",
		    "\t\t\t\tfoo();",
		    "\t\t\t\tbreak;",
		    "\t\t\t// nothing else to do",
		    "\t\t}",
		    "\t}",
		    "}" ) );
	}

	@Test
	@DisplayName( "a comment inside an arrow function body passed as a named argument is kept (the name literal spanned the whole argument)" )
	public void testArrowBodyInNamedArgument() throws IOException {
		String out = format( lines(
		    "class {",
		    "\tfunction f() {",
		    "\t\trun(",
		    "\t\t\ttitle: \"x\",",
		    "\t\t\tbody: () => {",
		    "\t\t\t\tfoo()",
		    "\t\t\t\t// then bar",
		    "\t\t\t\tbar()",
		    "\t\t\t}",
		    "\t\t)",
		    "\t}",
		    "}" ) );
		assertThat( out ).isEqualTo( lines(
		    "class {",
		    "",
		    "\tfunction f() {",
		    "\t\trun(",
		    "\t\t\ttitle = \"x\",",
		    "\t\t\tbody  = () => {",
		    "\t\t\t\tfoo();",
		    "\t\t\t\t// then bar",
		    "\t\t\t\tbar();",
		    "\t\t\t}",
		    "\t\t);",
		    "\t}",
		    "}" ) );
	}

	@Test
	@DisplayName( "comments before the first and after the last operand of a multi-line condition are kept" )
	public void testComparisonOperandComments() throws IOException {
		String out = format( lines(
		    "class {",
		    "\tfunction f() {",
		    "\t\tif (",
		    "\t\t\t// the first operand",
		    "\t\t\ta &&",
		    "\t\t\tb // the last operand",
		    "\t\t) {",
		    "\t\t\tfoo()",
		    "\t\t}",
		    "\t}",
		    "}" ) );
		assertThat( out ).isEqualTo( lines(
		    "class {",
		    "",
		    "\tfunction f() {",
		    "\t\tif (",
		    "\t\t\t// the first operand",
		    "\t\t\ta && b // the last operand",
		    "\t\t) {",
		    "\t\t\tfoo();",
		    "\t\t}",
		    "\t}",
		    "}" ) );
	}

	@Test
	@DisplayName( "a comment between the equals sign and the value is printed above the assignment, where a second pass keeps it" )
	public void testCommentBetweenAssignmentAndValue() throws IOException {
		String out = format( lines(
		    "class {",
		    "\tfunction f() {",
		    "\t\tx =",
		    "\t\t\t// about the value",
		    "\t\t\tfoo( 1 )",
		    "\t}",
		    "}" ) );
		assertThat( out ).isEqualTo( lines(
		    "class {",
		    "",
		    "\tfunction f() {",
		    "\t\t// about the value",
		    "\t\tx = foo( 1 );",
		    "\t}",
		    "}" ) );
	}

	@Test
	@DisplayName( "a comment inside the arguments of the first call of a chain is not moved behind the chain" )
	public void testCommentInArgumentOfChainHead() throws IOException {
		String out = format( lines(
		    "class {",
		    "\tfunction f() {",
		    "\t\tfoo( {",
		    "\t\t\ta: 1,",
		    "\t\t\t// inside the struct",
		    "\t\t\tb: 2",
		    "\t\t} )",
		    "\t\t.bar()",
		    "\t\t.baz()",
		    "\t}",
		    "}" ) );
		assertThat( out ).isEqualTo( lines(
		    "class {",
		    "",
		    "\tfunction f() {",
		    "\t\tfoo( {",
		    "\t\t\ta : 1,",
		    "\t\t\t// inside the struct",
		    "\t\t\tb : 2",
		    "\t\t} ).bar().baz();",
		    "\t}",
		    "}" ) );
	}

	@Test
	@DisplayName( "a comment above a dotted access in an array is not printed inside the dotted name" )
	public void testCommentBeforeDottedElement() throws IOException {
		String out = format( lines(
		    "class {",
		    "\tfunction f() {",
		    "\t\tvar locations = [",
		    "\t\t\t\"a\",",
		    "\t\t\t// the dotted one",
		    "\t\t\targuments.view",
		    "\t\t]",
		    "\t}",
		    "}" ) );
		assertThat( out ).isEqualTo( lines(
		    "class {",
		    "",
		    "\tfunction f() {",
		    "\t\tvar locations = [",
		    "\t\t\t\"a\",",
		    "\t\t\t// the dotted one",
		    "\t\t\targuments.view",
		    "\t\t];",
		    "\t}",
		    "}" ) );
	}

	@Test
	@DisplayName( "a comment in a for loop header is printed inside the block, where a second pass keeps it" )
	public void testCommentInLoopHeader() throws IOException {
		String out = format( lines(
		    "class {",
		    "\tfunction f() {",
		    "\t\tfor ( var i = 0; // header note",
		    "\t\t\ti < 3; i++ ) {",
		    "\t\t\tfoo()",
		    "\t\t}",
		    "\t}",
		    "}" ) );
		assertThat( out ).isEqualTo( lines(
		    "class {",
		    "",
		    "\tfunction f() {",
		    "\t\tfor ( var i = 0; i < 3; i++ ) {",
		    "\t\t\t// header note",
		    "\t\t\tfoo();",
		    "\t\t}",
		    "\t}",
		    "}" ) );
	}

	@Test
	@DisplayName( "comments after an operand in parentheses and after an operator are kept" )
	public void testCommentsInOperationsAndParens() throws IOException {
		String out = format( lines(
		    "class {",
		    "\tfunction f() {",
		    "\t\tx = ( a + b // note",
		    "\t\t)",
		    "\t\ty = a == // compare",
		    "\t\t\tb",
		    "\t}",
		    "}" ) );
		assertThat( out ).isEqualTo( lines(
		    "class {",
		    "",
		    "\tfunction f() {",
		    "\t\tx = (",
		    "\t\t\ta + b // note",
		    "\t\t);",
		    "\t\ty = a == // compare",
		    "\t\t\tb;",
		    "\t}",
		    "}" ) );
	}
}
