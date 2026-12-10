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
 * The content of {@code pre} and {@code textarea} elements is whitespace sensitive: formatting must print it exactly as written,
 * in BoxLang and CFML templates, with and without {@code indent_content}. Every case is synthetic.
 */
public class PreformattedContentTest {

	/** Source type of the BoxLang template cases. */
	private static final BoxSourceType	BX	= BoxSourceType.BOXTEMPLATE;
	/** Source type of the CFML template cases. */
	private static final BoxSourceType	CF	= BoxSourceType.CFTEMPLATE;

	/**
	 * Synthetic {@code pre} and {@code textarea} sources, each in a BoxLang and a CFML variant: indentation, trailing blanks, blank
	 * lines, attributes, nesting in {@code div}, {@code if}, {@code loop} and {@code form}, inner tags, expressions, {@code set} inside,
	 * comments before and inside, script-looking text, an empty {@code textarea}, an upper case tag and text after the element.
	 *
	 * @return the cases as {@code name, source type, element name, source}
	 */
	static Stream<Arguments> cases() {
		return Stream.of(
		    Arguments.of( "pre with indentation bx", BX, "pre", """
		                                                        <pre>
		                                                            indented
		                                                        		tabbed
		                                                          two
		                                                        </pre>
		                                                        """ ),
		    Arguments.of( "pre with indentation cf", CF, "pre", """
		                                                        <pre>
		                                                            indented
		                                                        		tabbed
		                                                          two
		                                                        </pre>
		                                                        """ ),
		    Arguments.of( "pre with trailing blanks bx", BX, "pre", """
		                                                            <pre>line one
		                                                            line two
		                                                            </pre>
		                                                            """ ),
		    Arguments.of( "pre with trailing blanks cf", CF, "pre", """
		                                                            <pre>line one
		                                                            line two
		                                                            </pre>
		                                                            """ ),
		    Arguments.of( "pre with blank lines bx", BX, "pre", """
		                                                        <pre>


		                                                        after blanks

		                                                        </pre>
		                                                        """ ),
		    Arguments.of( "pre with blank lines cf", CF, "pre", """
		                                                        <pre>


		                                                        after blanks

		                                                        </pre>
		                                                        """ ),
		    Arguments.of( "pre inline text bx", BX, "pre", """
		                                                   <pre>x   y</pre>
		                                                   """ ),
		    Arguments.of( "pre inline text cf", CF, "pre", """
		                                                   <pre>x   y</pre>
		                                                   """ ),
		    Arguments.of( "pre with attributes bx", BX, "pre", """
		                                                       <pre class="code" id="a">
		                                                         body
		                                                       </pre>
		                                                       """ ),
		    Arguments.of( "pre with attributes cf", CF, "pre", """
		                                                       <pre class="code" id="a">
		                                                         body
		                                                       </pre>
		                                                       """ ),
		    Arguments.of( "pre inside div bx", BX, "pre", """
		                                                  <div>
		                                                  	<pre>
		                                                    keep   me
		                                                      please
		                                                  </pre>
		                                                  </div>
		                                                  """ ),
		    Arguments.of( "pre inside div cf", CF, "pre", """
		                                                  <div>
		                                                  	<pre>
		                                                    keep   me
		                                                      please
		                                                  </pre>
		                                                  </div>
		                                                  """ ),
		    Arguments.of( "pre inside nested divs bx", BX, "pre", """
		                                                          <div>
		                                                          	<div>
		                                                          		<pre>a
		                                                           b
		                                                            c</pre>
		                                                          	</div>
		                                                          </div>
		                                                          """ ),
		    Arguments.of( "pre inside nested divs cf", CF, "pre", """
		                                                          <div>
		                                                          	<div>
		                                                          		<pre>a
		                                                           b
		                                                            c</pre>
		                                                          	</div>
		                                                          </div>
		                                                          """ ),
		    Arguments.of( "pre with inner tags bx", BX, "pre", """
		                                                       <pre>
		                                                         <code>x  = 1</code>
		                                                           <b>bold</b>
		                                                       </pre>
		                                                       """ ),
		    Arguments.of( "pre with inner tags cf", CF, "pre", """
		                                                       <pre>
		                                                         <code>x  = 1</code>
		                                                           <b>bold</b>
		                                                       </pre>
		                                                       """ ),
		    Arguments.of( "pre with expression bx", BX, "pre", """
		                                                       <pre>
		                                                         <bx:output>#x#</bx:output>
		                                                           more
		                                                       </pre>
		                                                       """ ),
		    Arguments.of( "pre with expression cf", CF, "pre", """
		                                                       <pre>
		                                                         <cfoutput>#x#</cfoutput>
		                                                           more
		                                                       </pre>
		                                                       """ ),
		    Arguments.of( "pre with set inside bx", BX, "pre", """
		                                                       <pre>
		                                                         <bx:set x = 1>
		                                                           after
		                                                       </pre>
		                                                       """ ),
		    Arguments.of( "pre with set inside cf", CF, "pre", """
		                                                       <pre>
		                                                         <cfset x = 1>
		                                                           after
		                                                       </pre>
		                                                       """ ),
		    Arguments.of( "textarea with indentation bx", BX, "textarea", """
		                                                                  <textarea name="t">
		                                                                      indented
		                                                                  		tabbed
		                                                                  </textarea>
		                                                                  """ ),
		    Arguments.of( "textarea with indentation cf", CF, "textarea", """
		                                                                  <textarea name="t">
		                                                                      indented
		                                                                  		tabbed
		                                                                  </textarea>
		                                                                  """ ),
		    Arguments.of( "textarea with trailing blanks bx", BX, "textarea", """
		                                                                      <textarea>text
		                                                                      more
		                                                                      </textarea>
		                                                                      """ ),
		    Arguments.of( "textarea with trailing blanks cf", CF, "textarea", """
		                                                                      <textarea>text
		                                                                      more
		                                                                      </textarea>
		                                                                      """ ),
		    Arguments.of( "textarea with blank lines bx", BX, "textarea", """
		                                                                  <textarea>


		                                                                  body


		                                                                  </textarea>
		                                                                  """ ),
		    Arguments.of( "textarea with blank lines cf", CF, "textarea", """
		                                                                  <textarea>


		                                                                  body


		                                                                  </textarea>
		                                                                  """ ),
		    Arguments.of( "textarea in form bx", BX, "textarea", """
		                                                         <form>
		                                                         	<label>Name</label>
		                                                         	<textarea name="n">  a
		                                                            b</textarea>
		                                                         </form>
		                                                         """ ),
		    Arguments.of( "textarea in form cf", CF, "textarea", """
		                                                         <form>
		                                                         	<label>Name</label>
		                                                         	<textarea name="n">  a
		                                                            b</textarea>
		                                                         </form>
		                                                         """ ),
		    Arguments.of( "textarea with expression bx", BX, "textarea", """
		                                                                 <textarea name="n"><bx:output>#x#</bx:output></textarea>
		                                                                 """ ),
		    Arguments.of( "textarea with expression cf", CF, "textarea", """
		                                                                 <textarea name="n"><cfoutput>#x#</cfoutput></textarea>
		                                                                 """ ),
		    Arguments.of( "textarea empty bx", BX, "textarea", """
		                                                       <textarea name="n"></textarea>
		                                                       """ ),
		    Arguments.of( "textarea empty cf", CF, "textarea", """
		                                                       <textarea name="n"></textarea>
		                                                       """ ),
		    Arguments.of( "textarea next to input bx", BX, "textarea", """
		                                                               <div>
		                                                               	<input type="text">
		                                                               	<textarea>
		                                                                 keep
		                                                               </textarea>
		                                                               </div>
		                                                               """ ),
		    Arguments.of( "textarea next to input cf", CF, "textarea", """
		                                                               <div>
		                                                               	<input type="text">
		                                                               	<textarea>
		                                                                 keep
		                                                               </textarea>
		                                                               </div>
		                                                               """ ),
		    Arguments.of( "pre uppercase tag bx", BX, "pre", """
		                                                     <PRE>
		                                                        upper
		                                                     </PRE>
		                                                     """ ),
		    Arguments.of( "pre uppercase tag cf", CF, "pre", """
		                                                     <PRE>
		                                                        upper
		                                                     </PRE>
		                                                     """ ),
		    Arguments.of( "pre after if bx", BX, "pre", """
		                                                <bx:if condition="x">
		                                                	<pre>
		                                                  inside if
		                                                </pre>
		                                                </bx:if>
		                                                """ ),
		    Arguments.of( "pre after if cf", CF, "pre", """
		                                                <cfif condition="x">
		                                                	<pre>
		                                                  inside if
		                                                </pre>
		                                                </cfif>
		                                                """ ),
		    Arguments.of( "pre in loop bx", BX, "pre", """
		                                               <bx:loop array="#a#" item="i">
		                                               	<pre>
		                                                 #i#
		                                               </pre>
		                                               </bx:loop>
		                                               """ ),
		    Arguments.of( "pre in loop cf", CF, "pre", """
		                                               <cfloop array="#a#" item="i">
		                                               	<pre>
		                                                 #i#
		                                               </pre>
		                                               </cfloop>
		                                               """ ),
		    Arguments.of( "pre followed by text bx", BX, "pre", """
		                                                        <pre>
		                                                          a
		                                                        </pre>
		                                                        <p>after</p>
		                                                        """ ),
		    Arguments.of( "pre followed by text cf", CF, "pre", """
		                                                        <pre>
		                                                          a
		                                                        </pre>
		                                                        <p>after</p>
		                                                        """ ),
		    Arguments.of( "textarea followed by text bx", BX, "textarea", """
		                                                                  <textarea>
		                                                                    a
		                                                                  </textarea>
		                                                                  <p>after</p>
		                                                                  """ ),
		    Arguments.of( "textarea followed by text cf", CF, "textarea", """
		                                                                  <textarea>
		                                                                    a
		                                                                  </textarea>
		                                                                  <p>after</p>
		                                                                  """ ),
		    Arguments.of( "two pres bx", BX, "pre", """
		                                            <pre>
		                                              one
		                                            </pre>
		                                            <pre>
		                                                two
		                                            </pre>
		                                            """ ),
		    Arguments.of( "two pres cf", CF, "pre", """
		                                            <pre>
		                                              one
		                                            </pre>
		                                            <pre>
		                                                two
		                                            </pre>
		                                            """ ),
		    Arguments.of( "pre with comment before bx", BX, "pre", """
		                                                           <!--- KEEP1 --->
		                                                           <pre>
		                                                             one
		                                                           </pre>
		                                                           """ ),
		    Arguments.of( "pre with comment before cf", CF, "pre", """
		                                                           <!--- KEEP1 --->
		                                                           <pre>
		                                                             one
		                                                           </pre>
		                                                           """ ),
		    Arguments.of( "pre with comment inside bx", BX, "pre", """
		                                                           <pre>
		                                                             one
		                                                           <!--- KEEP2 --->
		                                                             two
		                                                           </pre>
		                                                           """ ),
		    Arguments.of( "pre with comment inside cf", CF, "pre", """
		                                                           <pre>
		                                                             one
		                                                           <!--- KEEP2 --->
		                                                             two
		                                                           </pre>
		                                                           """ ),
		    Arguments.of( "pre with script-looking text bx", BX, "pre", """
		                                                                <pre>
		                                                                if ( a ) {
		                                                                    b();
		                                                                }
		                                                                </pre>
		                                                                """ ),
		    Arguments.of( "pre with script-looking text cf", CF, "pre", """
		                                                                <pre>
		                                                                if ( a ) {
		                                                                    b();
		                                                                }
		                                                                </pre>
		                                                                """ )
		);
	}

	/**
	 * Verifies the content of a {@code pre} or {@code textarea} element is printed exactly as written by the default config, and the
	 * shared round-trip checks hold (BL-2859: template whitespace must not change what the page renders).
	 *
	 * @param name   the case name, shown in the test report
	 * @param type   the source type
	 * @param tag    the verbatim element, {@code pre} or {@code textarea}
	 * @param source the template source
	 *
	 * @throws IOException if the formatter fails
	 */
	@ParameterizedTest( name = "{0} (default config)" )
	@MethodSource( "cases" )
	void verbatimWithDefaultConfig( String name, BoxSourceType type, String tag, String source ) throws IOException {
		assertVerbatim( type, tag, source, new Config() );
	}

	/**
	 * Verifies the same verbatim guarantee when {@code indent_content} re-indents template text, the mode where a re-indenting printer
	 * is most tempted to touch whitespace inside the element (BL-2859).
	 *
	 * @param name   the case name, shown in the test report
	 * @param type   the source type
	 * @param tag    the verbatim element, {@code pre} or {@code textarea}
	 * @param source the template source
	 *
	 * @throws IOException if the formatter fails
	 */
	@ParameterizedTest( name = "{0} (indent_content)" )
	@MethodSource( "cases" )
	void verbatimWithIndentContent( String name, BoxSourceType type, String tag, String source ) throws IOException {
		assertVerbatim( type, tag, source, FormatterRoundTrip.indentContentConfig() );
	}

	/**
	 * Formats the source with the shared checks and asserts the verbatim element is identical to the one in the input.
	 *
	 * @param type   the source type
	 * @param tag    the verbatim element, {@code pre} or {@code textarea}
	 * @param source the template source
	 * @param config the formatter config
	 *
	 * @throws IOException if the formatter fails
	 */
	private static void assertVerbatim( BoxSourceType type, String tag, String source, Config config ) throws IOException {
		String output = FormatterRoundTrip.check( type, false, source, config );
		assertThat( FormatterRoundTrip.element( output, tag ) ).isEqualTo( FormatterRoundTrip.element( source, tag ) );
	}
}
