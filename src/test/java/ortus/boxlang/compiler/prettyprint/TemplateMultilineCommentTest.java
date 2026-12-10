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
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.prettyprint.config.Config;

/**
 * A multi-line template comment keeps its text. Formatting it twice must give the same result: the indentation of its
 * continuation lines must not shrink (or grow) on every pass. Every case is synthetic.
 */
public class TemplateMultilineCommentTest {

	/** Source type of the BoxLang template cases. */
	private static final BoxSourceType	BX	= BoxSourceType.BOXTEMPLATE;
	/** Source type of the CFML template cases. */
	private static final BoxSourceType	CF	= BoxSourceType.CFTEMPLATE;

	/**
	 * Synthetic multi-line comments: deeper or shallower continuation lines than the comment start, column zero, between tags, in {@code if}
	 * and {@code loop} bodies, banners, blank lines, trailing blanks, commented-out markup, consecutive comments, after text and in a component.
	 *
	 * @return the cases as {@code name, source type, classOrInterface, source}
	 */
	static Stream<Arguments> cases() {
		return Stream.of(
		    Arguments.of( "indented comment with deeper lines bx", BX, false, """
		                                                                      <div>
		                                                                          <!--- KEEP1 banner
		                                                                                KEEP2 deeper line
		                                                                                  KEEP3 deepest
		                                                                          --->
		                                                                          <p>x</p>
		                                                                      </div>
		                                                                      """ ),
		    Arguments.of( "indented comment with deeper lines cf", CF, false, """
		                                                                      <div>
		                                                                          <!--- KEEP1 banner
		                                                                                KEEP2 deeper line
		                                                                                  KEEP3 deepest
		                                                                          --->
		                                                                          <p>x</p>
		                                                                      </div>
		                                                                      """ ),
		    Arguments.of( "comment at column zero with indented lines bx", BX, false, """
		                                                                              <!--- KEEP4
		                                                                              		KEEP5 indented
		                                                                              --->
		                                                                              <p>x</p>
		                                                                              """ ),
		    Arguments.of( "comment at column zero with indented lines cf", CF, false, """
		                                                                              <!--- KEEP4
		                                                                              		KEEP5 indented
		                                                                              --->
		                                                                              <p>x</p>
		                                                                              """ ),
		    Arguments.of( "deep comment shallow lines bx", BX, false, """
		                                                              <div>
		                                                              			<!--- KEEP6
		                                                                KEEP7 less indented than the comment
		                                                              			--->
		                                                              </div>
		                                                              """ ),
		    Arguments.of( "deep comment shallow lines cf", CF, false, """
		                                                              <div>
		                                                              			<!--- KEEP6
		                                                                KEEP7 less indented than the comment
		                                                              			--->
		                                                              </div>
		                                                              """ ),
		    Arguments.of( "comment between tags bx", BX, false, """
		                                                        <bx:set x = 1>
		                                                                <!--- KEEP8
		                                                                        KEEP9 far right
		                                                                --->
		                                                        <bx:set y = 2>
		                                                        """ ),
		    Arguments.of( "comment between tags cf", CF, false, """
		                                                        <cfset x = 1>
		                                                                <!--- KEEP8
		                                                                        KEEP9 far right
		                                                                --->
		                                                        <cfset y = 2>
		                                                        """ ),
		    Arguments.of( "comment in if body bx", BX, false, """
		                                                      <bx:if condition="x">
		                                                          <!--- KEEP10 note
		                                                                  KEEP11 continued
		                                                          --->
		                                                          <p>y</p>
		                                                      </bx:if>
		                                                      """ ),
		    Arguments.of( "comment in if body cf", CF, false, """
		                                                      <cfif condition="x">
		                                                          <!--- KEEP10 note
		                                                                  KEEP11 continued
		                                                          --->
		                                                          <p>y</p>
		                                                      </cfif>
		                                                      """ ),
		    Arguments.of( "comment in loop body bx", BX, false, """
		                                                        <bx:loop array="#a#" item="i">
		                                                                <!--- KEEP12
		                                                                      KEEP13
		                                                                --->
		                                                        </bx:loop>
		                                                        """ ),
		    Arguments.of( "comment in loop body cf", CF, false, """
		                                                        <cfloop array="#a#" item="i">
		                                                                <!--- KEEP12
		                                                                      KEEP13
		                                                                --->
		                                                        </cfloop>
		                                                        """ ),
		    Arguments.of( "banner comment bx", BX, false, """
		                                                  <!--- ==========
		                                                        KEEP14 SECTION
		                                                        ========== --->
		                                                  <p>x</p>
		                                                  """ ),
		    Arguments.of( "banner comment cf", CF, false, """
		                                                  <!--- ==========
		                                                        KEEP14 SECTION
		                                                        ========== --->
		                                                  <p>x</p>
		                                                  """ ),
		    Arguments.of( "blank lines in comment bx", BX, false, """
		                                                          <div>
		                                                              <!--- KEEP15

		                                                                    KEEP16 after blank

		                                                              --->
		                                                          </div>
		                                                          """ ),
		    Arguments.of( "blank lines in comment cf", CF, false, """
		                                                          <div>
		                                                              <!--- KEEP15

		                                                                    KEEP16 after blank

		                                                              --->
		                                                          </div>
		                                                          """ ),
		    Arguments.of( "comment with trailing blanks bx", BX, false, """
		                                                                <div>
		                                                                    <!--- KEEP17
		                                                                          KEEP18
		                                                                    --->
		                                                                </div>
		                                                                """ ),
		    Arguments.of( "comment with trailing blanks cf", CF, false, """
		                                                                <div>
		                                                                    <!--- KEEP17
		                                                                          KEEP18
		                                                                    --->
		                                                                </div>
		                                                                """ ),
		    Arguments.of( "commented out markup bx", BX, false, """
		                                                        <div>
		                                                            <!---
		                                                                  <p>KEEP19</p>
		                                                                    <span>KEEP20</span>
		                                                            --->
		                                                        </div>
		                                                        """ ),
		    Arguments.of( "commented out markup cf", CF, false, """
		                                                        <div>
		                                                            <!---
		                                                                  <p>KEEP19</p>
		                                                                    <span>KEEP20</span>
		                                                            --->
		                                                        </div>
		                                                        """ ),
		    Arguments.of( "two comments in a row bx", BX, false, """
		                                                         <div>
		                                                               <!--- KEEP21
		                                                                     more --->
		                                                               <!--- KEEP22
		                                                                     more --->
		                                                         </div>
		                                                         """ ),
		    Arguments.of( "two comments in a row cf", CF, false, """
		                                                         <div>
		                                                               <!--- KEEP21
		                                                                     more --->
		                                                               <!--- KEEP22
		                                                                     more --->
		                                                         </div>
		                                                         """ ),
		    Arguments.of( "comment after text bx", BX, false, """
		                                                      text <!--- KEEP23
		                                                            continued --->
		                                                      more
		                                                      """ ),
		    Arguments.of( "comment after text cf", CF, false, """
		                                                      text <!--- KEEP23
		                                                            continued --->
		                                                      more
		                                                      """ ),
		    Arguments.of( "component comment", CF, true, """
		                                                 <cfcomponent>
		                                                     <!--- KEEP24 header
		                                                           KEEP25 more
		                                                     --->
		                                                     <cffunction name="f">
		                                                         <cfreturn 1>
		                                                     </cffunction>
		                                                 </cfcomponent>
		                                                 """ )
		);
	}

	/**
	 * Verifies every {@code KEEP} line of a multi-line comment is printed exactly as written by the default config, so continuation line
	 * indentation neither shrinks nor grows, and the shared round-trip checks (including idempotency) hold (BL-2859).
	 *
	 * @param name             the case name, shown in the test report
	 * @param type             the source type
	 * @param classOrInterface whether the source is a class or an interface
	 * @param source           the template source
	 *
	 * @throws IOException if the formatter fails
	 */
	@ParameterizedTest( name = "{0} (default config)" )
	@MethodSource( "cases" )
	void defaultConfig( String name, BoxSourceType type, boolean classOrInterface, String source ) throws IOException {
		String output = FormatterRoundTrip.check( type, classOrInterface, source, new Config() );
		// the text of the comment is printed as written: every line of it, in order, with its indentation
		for ( String line : source.split( "\n" ) ) {
			if ( line.contains( "KEEP" ) ) {
				assertThat( output ).contains( line.stripTrailing() );
			}
		}
	}

	/**
	 * Verifies a multi-line comment survives the shared round-trip checks, idempotency included, with {@code indent_content} (BL-2859).
	 *
	 * @param name             the case name, shown in the test report
	 * @param type             the source type
	 * @param classOrInterface whether the source is a class or an interface
	 * @param source           the template source
	 *
	 * @throws IOException if the formatter fails
	 */
	@ParameterizedTest( name = "{0} (indent_content)" )
	@MethodSource( "cases" )
	void indentContent( String name, BoxSourceType type, boolean classOrInterface, String source ) throws IOException {
		FormatterRoundTrip.check( type, classOrInterface, source, FormatterRoundTrip.indentContentConfig() );
	}
}
