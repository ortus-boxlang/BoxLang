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

import java.io.IOException;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.prettyprint.config.Config;

/**
 * A matrix of synthetic BoxLang template, CFML template and CF tag component shapes, each formatted with the default
 * config and with {@code indent_content}. Formatting must keep the code, lose no comment, be idempotent and leave no
 * trailing whitespace.
 */
public class TemplateRoundTripMatrixTest {

	/** Source type of the BoxLang template cases. */
	private static final BoxSourceType	BX	= BoxSourceType.BOXTEMPLATE;
	/** Source type of the CFML template cases. */
	private static final BoxSourceType	CF	= BoxSourceType.CFTEMPLATE;

	/**
	 * Synthetic template shapes: plain HTML, inline elements, outputs, {@code set}, {@code if}/{@code elseif}/{@code else}, loops, {@code output},
	 * script, style and HTML comments, doctype, attributes, {@code try}/{@code catch}/{@code finally}, {@code savecontent}, queries, {@code switch}, functions,
	 * includes, whitespace oddities (trailing blanks, tab-only lines, Windows line endings, no final newline), hash escapes, stray angle brackets
	 * and CF tag components and an interface.
	 *
	 * @return the cases as {@code name, source type, classOrInterface, source}
	 */
	static Stream<Arguments> cases() {
		return Stream.of(
		    Arguments.of( "plain html bx", BX, false, """
		                                              <div>
		                                              	<p>hello</p>
		                                              </div>
		                                              """ ),
		    Arguments.of( "plain html cf", CF, false, """
		                                              <div>
		                                              	<p>hello</p>
		                                              </div>
		                                              """ ),
		    Arguments.of( "inline elements bx", BX, false, """
		                                                   <p>some <b>bold</b> and <i>italic</i> text</p>
		                                                   """ ),
		    Arguments.of( "inline elements cf", CF, false, """
		                                                   <p>some <b>bold</b> and <i>italic</i> text</p>
		                                                   """ ),
		    Arguments.of( "inline elements with output bx", BX, false, """
		                                                               <p>Hello <bx:output>#name#</bx:output>, welcome back</p>
		                                                               """ ),
		    Arguments.of( "inline elements with output cf", CF, false, """
		                                                               <p>Hello <cfoutput>#name#</cfoutput>, welcome back</p>
		                                                               """ ),
		    Arguments.of( "space between outputs bx", BX, false, """
		                                                         <bx:output>#a#</bx:output> <bx:output>#b#</bx:output>
		                                                         """ ),
		    Arguments.of( "space between outputs cf", CF, false, """
		                                                         <cfoutput>#a#</cfoutput> <cfoutput>#b#</cfoutput>
		                                                         """ ),
		    Arguments.of( "space between inline tags bx", BX, false, """
		                                                             <span>a</span> <span>b</span> <span>c</span>
		                                                             """ ),
		    Arguments.of( "space between inline tags cf", CF, false, """
		                                                             <span>a</span> <span>b</span> <span>c</span>
		                                                             """ ),
		    Arguments.of( "text after newline bx", BX, false, """
		                                                      <p>first line
		                                                      second line
		                                                          third line</p>
		                                                      """ ),
		    Arguments.of( "text after newline cf", CF, false, """
		                                                      <p>first line
		                                                      second line
		                                                          third line</p>
		                                                      """ ),
		    Arguments.of( "text then set bx", BX, false, """
		                                                 text
		                                                 <bx:set x = 1>
		                                                 more text
		                                                 """ ),
		    Arguments.of( "text then set cf", CF, false, """
		                                                 text
		                                                 <cfset x = 1>
		                                                 more text
		                                                 """ ),
		    Arguments.of( "set then text bx", BX, false, """
		                                                 <bx:set x = 1>
		                                                 text after
		                                                 """ ),
		    Arguments.of( "set then text cf", CF, false, """
		                                                 <cfset x = 1>
		                                                 text after
		                                                 """ ),
		    Arguments.of( "adjacent sets bx", BX, false, """
		                                                 <bx:set x = 1><bx:set y = 2>
		                                                 """ ),
		    Arguments.of( "adjacent sets cf", CF, false, """
		                                                 <cfset x = 1><cfset y = 2>
		                                                 """ ),
		    Arguments.of( "sets on lines bx", BX, false, """
		                                                 <bx:set x = 1>
		                                                 <bx:set y = 2>
		                                                 <bx:set z = 3>
		                                                 """ ),
		    Arguments.of( "sets on lines cf", CF, false, """
		                                                 <cfset x = 1>
		                                                 <cfset y = 2>
		                                                 <cfset z = 3>
		                                                 """ ),
		    Arguments.of( "blank lines between bx", BX, false, """
		                                                       <bx:set x = 1>



		                                                       <bx:set y = 2>
		                                                       """ ),
		    Arguments.of( "blank lines between cf", CF, false, """
		                                                       <cfset x = 1>



		                                                       <cfset y = 2>
		                                                       """ ),
		    Arguments.of( "if inline body bx", BX, false, """
		                                                  <bx:if condition="x">yes</bx:if>
		                                                  """ ),
		    Arguments.of( "if inline body cf", CF, false, """
		                                                  <cfif condition="x">yes</cfif>
		                                                  """ ),
		    Arguments.of( "if else inline bx", BX, false, """
		                                                  <bx:if condition="x">yes<bx:else>no</bx:if>
		                                                  """ ),
		    Arguments.of( "if else inline cf", CF, false, """
		                                                  <cfif condition="x">yes<cfelse>no</cfif>
		                                                  """ ),
		    Arguments.of( "if multi-line bx", BX, false, """
		                                                 <bx:if condition="x">
		                                                 	<p>yes</p>
		                                                 <bx:else>
		                                                 	<p>no</p>
		                                                 </bx:if>
		                                                 """ ),
		    Arguments.of( "if multi-line cf", CF, false, """
		                                                 <cfif condition="x">
		                                                 	<p>yes</p>
		                                                 <cfelse>
		                                                 	<p>no</p>
		                                                 </cfif>
		                                                 """ ),
		    Arguments.of( "if elseif else bx", BX, false, """
		                                                  <bx:if condition="a">
		                                                  	A
		                                                  <bx:elseif condition="b">
		                                                  	B
		                                                  <bx:else>
		                                                  	C
		                                                  </bx:if>
		                                                  """ ),
		    Arguments.of( "if elseif else cf", CF, false, """
		                                                  <cfif condition="a">
		                                                  	A
		                                                  <cfelseif condition="b">
		                                                  	B
		                                                  <cfelse>
		                                                  	C
		                                                  </cfif>
		                                                  """ ),
		    Arguments.of( "nested if bx", BX, false, """
		                                             <bx:if condition="a">
		                                             	<bx:if condition="b">
		                                             		<p>both</p>
		                                             	</bx:if>
		                                             </bx:if>
		                                             """ ),
		    Arguments.of( "nested if cf", CF, false, """
		                                             <cfif condition="a">
		                                             	<cfif condition="b">
		                                             		<p>both</p>
		                                             	</cfif>
		                                             </cfif>
		                                             """ ),
		    Arguments.of( "if in attribute bx", BX, false, """
		                                                   <a href="#url#" class="<bx:if condition="x">on</bx:if>">link</a>
		                                                   """ ),
		    Arguments.of( "if in attribute cf", CF, false, """
		                                                   <a href="#url#" class="<cfif condition="x">on</cfif>">link</a>
		                                                   """ ),
		    Arguments.of( "loop array bx", BX, false, """
		                                              <ul>
		                                              <bx:loop array="#items#" item="i">
		                                              	<li>#i#</li>
		                                              </bx:loop>
		                                              </ul>
		                                              """ ),
		    Arguments.of( "loop array cf", CF, false, """
		                                              <ul>
		                                              <cfloop array="#items#" item="i">
		                                              	<li>#i#</li>
		                                              </cfloop>
		                                              </ul>
		                                              """ ),
		    Arguments.of( "loop index bx", BX, false, """
		                                              <bx:loop from="1" to="3" index="i">#i# </bx:loop>
		                                              """ ),
		    Arguments.of( "loop index cf", CF, false, """
		                                              <cfloop from="1" to="3" index="i">#i# </cfloop>
		                                              """ ),
		    Arguments.of( "loop in table bx", BX, false, """
		                                                 <table>
		                                                 	<bx:loop array="#rows#" item="r">
		                                                 		<tr><td>#r.a#</td><td>#r.b#</td></tr>
		                                                 	</bx:loop>
		                                                 </table>
		                                                 """ ),
		    Arguments.of( "loop in table cf", CF, false, """
		                                                 <table>
		                                                 	<cfloop array="#rows#" item="r">
		                                                 		<tr><td>#r.a#</td><td>#r.b#</td></tr>
		                                                 	</cfloop>
		                                                 </table>
		                                                 """ ),
		    Arguments.of( "nested loops bx", BX, false, """
		                                                <bx:loop array="#a#" item="x">
		                                                	<bx:loop array="#b#" item="y">
		                                                		#x##y#
		                                                	</bx:loop>
		                                                </bx:loop>
		                                                """ ),
		    Arguments.of( "nested loops cf", CF, false, """
		                                                <cfloop array="#a#" item="x">
		                                                	<cfloop array="#b#" item="y">
		                                                		#x##y#
		                                                	</cfloop>
		                                                </cfloop>
		                                                """ ),
		    Arguments.of( "output with text bx", BX, false, """
		                                                    <bx:output>
		                                                    	total: #total#
		                                                    </bx:output>
		                                                    """ ),
		    Arguments.of( "output with text cf", CF, false, """
		                                                    <cfoutput>
		                                                    	total: #total#
		                                                    </cfoutput>
		                                                    """ ),
		    Arguments.of( "output group bx", BX, false, """
		                                                <bx:output query="q">
		                                                	#q.name#
		                                                </bx:output>
		                                                """ ),
		    Arguments.of( "output group cf", CF, false, """
		                                                <cfoutput query="q">
		                                                	#q.name#
		                                                </cfoutput>
		                                                """ ),
		    Arguments.of( "script block bx", BX, false, """
		                                                <bx:script>
		                                                	x = 1;
		                                                	y = x + 1;
		                                                </bx:script>
		                                                """ ),
		    Arguments.of( "script block cf", CF, false, """
		                                                <cfscript>
		                                                	x = 1;
		                                                	y = x + 1;
		                                                </cfscript>
		                                                """ ),
		    Arguments.of( "script then html bx", BX, false, """
		                                                    <bx:script>
		                                                    	x = 1;
		                                                    </bx:script>
		                                                    <p>#x#</p>
		                                                    """ ),
		    Arguments.of( "script then html cf", CF, false, """
		                                                    <cfscript>
		                                                    	x = 1;
		                                                    </cfscript>
		                                                    <p>#x#</p>
		                                                    """ ),
		    Arguments.of( "html comment bx", BX, false, """
		                                                <!-- html comment -->
		                                                <p>x</p>
		                                                """ ),
		    Arguments.of( "html comment cf", CF, false, """
		                                                <!-- html comment -->
		                                                <p>x</p>
		                                                """ ),
		    Arguments.of( "doctype bx", BX, false, """
		                                           <!DOCTYPE html>
		                                           <html>
		                                           <head>
		                                           	<title>t</title>
		                                           </head>
		                                           <body>
		                                           	<p>x</p>
		                                           </body>
		                                           </html>
		                                           """ ),
		    Arguments.of( "doctype cf", CF, false, """
		                                           <!DOCTYPE html>
		                                           <html>
		                                           <head>
		                                           	<title>t</title>
		                                           </head>
		                                           <body>
		                                           	<p>x</p>
		                                           </body>
		                                           </html>
		                                           """ ),
		    Arguments.of( "style block bx", BX, false, """
		                                               <style>
		                                               	.a { color: red; }
		                                               </style>
		                                               <p>x</p>
		                                               """ ),
		    Arguments.of( "style block cf", CF, false, """
		                                               <style>
		                                               	.a { color: red; }
		                                               </style>
		                                               <p>x</p>
		                                               """ ),
		    Arguments.of( "script html tag bx", BX, false, """
		                                                   <script>
		                                                   	var a = 1;
		                                                   </script>
		                                                   """ ),
		    Arguments.of( "script html tag cf", CF, false, """
		                                                   <script>
		                                                   	var a = 1;
		                                                   </script>
		                                                   """ ),
		    Arguments.of( "attributes with expressions bx", BX, false, """
		                                                               <a href="#url#?id=#id#" title="#title#">#label#</a>
		                                                               """ ),
		    Arguments.of( "attributes with expressions cf", CF, false, """
		                                                               <a href="#url#?id=#id#" title="#title#">#label#</a>
		                                                               """ ),
		    Arguments.of( "multi-line attributes bx", BX, false, """
		                                                         <bx:set
		                                                         	x = 1>
		                                                         """ ),
		    Arguments.of( "multi-line attributes cf", CF, false, """
		                                                         <cfset
		                                                         	x = 1>
		                                                         """ ),
		    Arguments.of( "self closing tags bx", BX, false, """
		                                                     <br>
		                                                     <hr/>
		                                                     <img src="a.png"/>
		                                                     """ ),
		    Arguments.of( "self closing tags cf", CF, false, """
		                                                     <br>
		                                                     <hr/>
		                                                     <img src="a.png"/>
		                                                     """ ),
		    Arguments.of( "try catch bx", BX, false, """
		                                             <bx:try>
		                                             	<bx:set x = 1>
		                                             <bx:catch type="any">
		                                             	<bx:set x = 2>
		                                             </bx:catch>
		                                             </bx:try>
		                                             """ ),
		    Arguments.of( "try catch cf", CF, false, """
		                                             <cftry>
		                                             	<cfset x = 1>
		                                             <cfcatch type="any">
		                                             	<cfset x = 2>
		                                             </cfcatch>
		                                             </cftry>
		                                             """ ),
		    Arguments.of( "try catch finally bx", BX, false, """
		                                                     <bx:try>
		                                                     	<bx:set x = 1>
		                                                     <bx:catch type="any">
		                                                     	<bx:set x = 2>
		                                                     </bx:catch>
		                                                     <bx:finally>
		                                                     	<bx:set x = 3>
		                                                     </bx:finally>
		                                                     </bx:try>
		                                                     """ ),
		    Arguments.of( "try catch finally cf", CF, false, """
		                                                     <cftry>
		                                                     	<cfset x = 1>
		                                                     <cfcatch type="any">
		                                                     	<cfset x = 2>
		                                                     </cfcatch>
		                                                     <cffinally>
		                                                     	<cfset x = 3>
		                                                     </cffinally>
		                                                     </cftry>
		                                                     """ ),
		    Arguments.of( "savecontent bx", BX, false, """
		                                               <bx:savecontent variable="v">
		                                               	<p>hi #x#</p>
		                                               </bx:savecontent>
		                                               """ ),
		    Arguments.of( "savecontent cf", CF, false, """
		                                               <cfsavecontent variable="v">
		                                               	<p>hi #x#</p>
		                                               </cfsavecontent>
		                                               """ ),
		    Arguments.of( "query body bx", BX, false, """
		                                              <bx:query name="q" datasource="d">
		                                              	SELECT * FROM t WHERE id = <bx:queryparam value="#id#">
		                                              </bx:query>
		                                              """ ),
		    Arguments.of( "query body cf", CF, false, """
		                                              <cfquery name="q" datasource="d">
		                                              	SELECT * FROM t WHERE id = <cfqueryparam value="#id#">
		                                              </cfquery>
		                                              """ ),
		    Arguments.of( "switch bx", BX, false, """
		                                          <bx:switch expression="#x#">
		                                          	<bx:case value="1">
		                                          		one
		                                          	</bx:case>
		                                          	<bx:defaultcase>
		                                          		other
		                                          	</bx:defaultcase>
		                                          </bx:switch>
		                                          """ ),
		    Arguments.of( "switch cf", CF, false, """
		                                          <cfswitch expression="#x#">
		                                          	<cfcase value="1">
		                                          		one
		                                          	</cfcase>
		                                          	<cfdefaultcase>
		                                          		other
		                                          	</cfdefaultcase>
		                                          </cfswitch>
		                                          """ ),
		    Arguments.of( "function bx", BX, false, """
		                                            <bx:function name="f">
		                                            	<bx:argument name="a">
		                                            	<bx:return a>
		                                            </bx:function>
		                                            """ ),
		    Arguments.of( "cffunction cf", CF, false, """
		                                              <cffunction name="f" returntype="any">
		                                              	<cfargument name="a">
		                                              	<cfreturn a>
		                                              </cffunction>
		                                              """ ),
		    Arguments.of( "include bx", BX, false, """
		                                           <bx:include template="a.bxm">
		                                           <p>after</p>
		                                           """ ),
		    Arguments.of( "cfinclude cf", CF, false, """
		                                             <cfinclude template="a.cfm">
		                                             <p>after</p>
		                                             """ ),
		    Arguments.of( "trailing spaces in source bx", BX, false, """
		                                                             <div>
		                                                             	<p>text</p>
		                                                             </div>
		                                                             """ ),
		    Arguments.of( "trailing spaces in source cf", CF, false, """
		                                                             <div>
		                                                             	<p>text</p>
		                                                             </div>
		                                                             """ ),
		    Arguments.of( "tab only lines bx", BX, false, """
		                                                  <div>

		                                                  	<p>x</p>

		                                                  </div>
		                                                  """ ),
		    Arguments.of( "tab only lines cf", CF, false, """
		                                                  <div>

		                                                  	<p>x</p>

		                                                  </div>
		                                                  """ ),
		    Arguments.of( "windows line endings bx", BX, false, """
		                                                        <div>
		                                                        	<p>x</p>
		                                                        	<bx:set a = 1>
		                                                        </div>
		                                                        """ ),
		    Arguments.of( "windows line endings cf", CF, false, """
		                                                        <div>
		                                                        	<p>x</p>
		                                                        	<cfset a = 1>
		                                                        </div>
		                                                        """ ),
		    Arguments.of( "no trailing newline bx", BX, false, """
		                                                       <div><p>x</p></div>""" ),
		    Arguments.of( "no trailing newline cf", CF, false, """
		                                                       <div><p>x</p></div>""" ),
		    Arguments.of( "only text bx", BX, false, """
		                                             just text
		                                             """ ),
		    Arguments.of( "only text cf", CF, false, """
		                                             just text
		                                             """ ),
		    Arguments.of( "only whitespace between tags bx", BX, false, """
		                                                                <bx:set a = 1>   <bx:set b = 2>
		                                                                """ ),
		    Arguments.of( "only whitespace between tags cf", CF, false, """
		                                                                <cfset a = 1>   <cfset b = 2>
		                                                                """ ),
		    Arguments.of( "output inside pre-like inline code bx", BX, false, """
		                                                                      <code>#x#</code> and <code>#y#</code>
		                                                                      """ ),
		    Arguments.of( "output inside pre-like inline code cf", CF, false, """
		                                                                      <code>#x#</code> and <code>#y#</code>
		                                                                      """ ),
		    Arguments.of( "hash escapes bx", BX, false, """
		                                                <p>## not an expression ##</p>
		                                                <bx:output>###x#</bx:output>
		                                                """ ),
		    Arguments.of( "hash escapes cf", CF, false, """
		                                                <p>## not an expression ##</p>
		                                                <cfoutput>###x#</cfoutput>
		                                                """ ),
		    Arguments.of( "lonely angle brackets bx", BX, false, """
		                                                         <p>1 < 2 and 3 > 2</p>
		                                                         """ ),
		    Arguments.of( "lonely angle brackets cf", CF, false, """
		                                                         <p>1 < 2 and 3 > 2</p>
		                                                         """ ),
		    Arguments.of( "cdata like text bx", BX, false, """
		                                                   <p><![CDATA[ text ]]></p>
		                                                   """ ),
		    Arguments.of( "cdata like text cf", CF, false, """
		                                                   <p><![CDATA[ text ]]></p>
		                                                   """ ),
		    Arguments.of( "abort and exit tags bx", BX, false, """
		                                                       <bx:set x = 1>
		                                                       <bx:abort>
		                                                       """ ),
		    Arguments.of( "cfabort cf", CF, false, """
		                                           <cfset x = 1>
		                                           <cfabort>
		                                           """ ),
		    Arguments.of( "cfscript in template cf", CF, false, """
		                                                        <cfscript>
		                                                        	x = 1;
		                                                        	y = 2;
		                                                        </cfscript>
		                                                        <p>#x#</p>
		                                                        """ ),
		    Arguments.of( "cfloop query cf", CF, false, """
		                                                <cfloop query="q">
		                                                	<p>#q.name#</p>
		                                                </cfloop>
		                                                """ ),
		    Arguments.of( "cfif inline in text cf", CF, false, """
		                                                       <p>a <cfif x>b</cfif> c</p>
		                                                       """ ),
		    Arguments.of( "cfoutput text cf", CF, false, """
		                                                 <cfoutput>
		                                                 	<p>#x#</p>
		                                                 </cfoutput>
		                                                 """ ),
		    Arguments.of( "cfsavecontent cf", CF, false, """
		                                                 <cfsavecontent variable="v">
		                                                 	<p>x</p>
		                                                 </cfsavecontent>
		                                                 """ ),
		    Arguments.of( "cfquery cf", CF, false, """
		                                           <cfquery name="q" datasource="d">
		                                           	SELECT 1
		                                           </cfquery>
		                                           """ ),
		    Arguments.of( "component with function", CF, true, """
		                                                       <cfcomponent output="false">
		                                                       	<cffunction name="f" access="public" returntype="string">
		                                                       		<cfargument name="a" type="string" required="true">
		                                                       		<cfreturn a>
		                                                       	</cffunction>
		                                                       </cfcomponent>
		                                                       """ ),
		    Arguments.of( "component with properties and init", CF, true, """
		                                                                  <cfcomponent>
		                                                                  	<cfproperty name="a" type="string">
		                                                                  	<cfset this.x = 1>
		                                                                  	<cffunction name="init">
		                                                                  		<cfreturn this>
		                                                                  	</cffunction>
		                                                                  </cfcomponent>
		                                                                  """ ),
		    Arguments.of( "component with output text", CF, true, """
		                                                          <cfcomponent>
		                                                          	<cffunction name="render">
		                                                          		<cfsavecontent variable="h">
		                                                          			<div>
		                                                          				<p>x</p>
		                                                          			</div>
		                                                          		</cfsavecontent>
		                                                          		<cfreturn h>
		                                                          	</cffunction>
		                                                          </cfcomponent>
		                                                          """ ),
		    Arguments.of( "interface", CF, true, """
		                                         <cfinterface>
		                                         	<cffunction name="f" returntype="any">
		                                         	</cffunction>
		                                         </cfinterface>
		                                         """ ),
		    Arguments.of( "text between tags in if bx", BX, false, """
		                                                           <bx:if condition="a">
		                                                             text
		                                                             <bx:if condition="b">
		                                                              inner
		                                                             </bx:if>
		                                                             tail
		                                                           </bx:if>
		                                                           """ ),
		    Arguments.of( "text between tags in if cf", CF, false, """
		                                                           <cfif condition="a">
		                                                             text
		                                                             <cfif condition="b">
		                                                              inner
		                                                             </cfif>
		                                                             tail
		                                                           </cfif>
		                                                           """ ),
		    Arguments.of( "trailing blanks in text inside if bx", BX, false, """
		                                                                     <bx:if condition="x">
		                                                                       text
		                                                                       more
		                                                                     </bx:if>
		                                                                     """ ),
		    Arguments.of( "trailing blanks in text inside if cf", CF, false, """
		                                                                     <cfif condition="x">
		                                                                       text
		                                                                       more
		                                                                     </cfif>
		                                                                     """ ),
		    Arguments.of( "blank lines at start and end of body bx", BX, false, """
		                                                                        <bx:if condition="x">


		                                                                          text


		                                                                        </bx:if>
		                                                                        """ ),
		    Arguments.of( "blank lines at start and end of body cf", CF, false, """
		                                                                        <cfif condition="x">


		                                                                          text


		                                                                        </cfif>
		                                                                        """ ),
		    Arguments.of( "html around if bx", BX, false, """
		                                                  <p>a</p>
		                                                  <bx:if condition="x">
		                                                  <p>b</p>
		                                                  </bx:if>
		                                                  <p>c</p>
		                                                  """ ),
		    Arguments.of( "html around if cf", CF, false, """
		                                                  <p>a</p>
		                                                  <cfif condition="x">
		                                                  <p>b</p>
		                                                  </cfif>
		                                                  <p>c</p>
		                                                  """ ),
		    Arguments.of( "inline if in cell bx", BX, false, """
		                                                     <td><bx:if condition="x">#a#<bx:else>&nbsp;</bx:if></td>
		                                                     """ ),
		    Arguments.of( "inline if in cell cf", CF, false, """
		                                                     <td><cfif condition="x">#a#<cfelse>&nbsp;</cfif></td>
		                                                     """ ),
		    Arguments.of( "inline if with set bx", BX, false, """
		                                                      <bx:if condition="x"><bx:set a = 1><bx:else>text</bx:if>
		                                                      """ ),
		    Arguments.of( "inline if with set cf", CF, false, """
		                                                      <cfif condition="x"><cfset a = 1><cfelse>text</cfif>
		                                                      """ ),
		    Arguments.of( "output text then tag on next line bx", BX, false, """
		                                                                     <bx:output>
		                                                                       Hello
		                                                                       <bx:if condition="x">there</bx:if>
		                                                                       friend
		                                                                     </bx:output>
		                                                                     """ ),
		    Arguments.of( "output text then tag on next line cf", CF, false, """
		                                                                     <cfoutput>
		                                                                       Hello
		                                                                       <cfif condition="x">there</cfif>
		                                                                       friend
		                                                                     </cfoutput>
		                                                                     """ ),
		    Arguments.of( "text ending with newline then tag bx", BX, false, """
		                                                                     line one
		                                                                     <bx:set x = 1>line two
		                                                                     """ ),
		    Arguments.of( "text ending with newline then tag cf", CF, false, """
		                                                                     line one
		                                                                     <cfset x = 1>line two
		                                                                     """ ),
		    Arguments.of( "loop with text and trailing blanks bx", BX, false, """
		                                                                      <bx:loop array="#a#" item="i">
		                                                                        #i#,
		                                                                      </bx:loop>
		                                                                      """ ),
		    Arguments.of( "loop with text and trailing blanks cf", CF, false, """
		                                                                      <cfloop array="#a#" item="i">
		                                                                        #i#,
		                                                                      </cfloop>
		                                                                      """ ),
		    Arguments.of( "deeply nested bodies bx", BX, false, """
		                                                        <bx:if condition="a">
		                                                        <bx:loop array="#b#" item="i">
		                                                        <bx:if condition="c">
		                                                          #i#
		                                                        </bx:if>
		                                                        </bx:loop>
		                                                        </bx:if>
		                                                        """ ),
		    Arguments.of( "deeply nested bodies cf", CF, false, """
		                                                        <cfif condition="a">
		                                                        <cfloop array="#b#" item="i">
		                                                        <cfif condition="c">
		                                                          #i#
		                                                        </cfif>
		                                                        </cfloop>
		                                                        </cfif>
		                                                        """ ),
		    Arguments.of( "mixed tabs and spaces bx", BX, false, """
		                                                         <div>
		                                                         	  <p>x</p>
		                                                           	<p>y</p>
		                                                         </div>
		                                                         """ ),
		    Arguments.of( "mixed tabs and spaces cf", CF, false, """
		                                                         <div>
		                                                         	  <p>x</p>
		                                                           	<p>y</p>
		                                                         </div>
		                                                         """ ),
		    Arguments.of( "blank line with spaces bx", BX, false, """
		                                                          <p>a</p>

		                                                          <p>b</p>
		                                                          """ ),
		    Arguments.of( "blank line with spaces cf", CF, false, """
		                                                          <p>a</p>

		                                                          <p>b</p>
		                                                          """ ),
		    Arguments.of( "else with text bx", BX, false, """
		                                                  <bx:if condition="a">
		                                                    yes
		                                                  <bx:else>
		                                                    no
		                                                  </bx:if>
		                                                  """ ),
		    Arguments.of( "else with text cf", CF, false, """
		                                                  <cfif condition="a">
		                                                    yes
		                                                  <cfelse>
		                                                    no
		                                                  </cfif>
		                                                  """ ),
		    Arguments.of( "text before and after loop bx", BX, false, """
		                                                              before
		                                                              <bx:loop from="1" to="2" index="i">
		                                                                #i#
		                                                              </bx:loop>
		                                                              after
		                                                              """ ),
		    Arguments.of( "text before and after loop cf", CF, false, """
		                                                              before
		                                                              <cfloop from="1" to="2" index="i">
		                                                                #i#
		                                                              </cfloop>
		                                                              after
		                                                              """ ),
		    Arguments.of( "output with trailing newline text bx", BX, false, """
		                                                                     <bx:output>#a#
		                                                                     </bx:output>
		                                                                     """ ),
		    Arguments.of( "output with trailing newline text cf", CF, false, """
		                                                                     <cfoutput>#a#
		                                                                     </cfoutput>
		                                                                     """ ),
		    Arguments.of( "multi-line self-closing tag in else cf", CF, false, """
		                                                                       <table>
		                                                                       	<tr>
		                                                                       		<td>
		                                                                       		<cfif isSimpleValue( x )>
		                                                                       			<cfif not len(x)>[N/A]<cfelse>#encodeForHTML( x )#</cfif>
		                                                                       		<cfelse>
		                                                                       			<cfdump
		                                                                       				var="#x#"
		                                                                       				expand="false"
		                                                                       			>
		                                                                       		</cfif>
		                                                                       		</td>
		                                                                       	</tr>
		                                                                       </table>
		                                                                       """ ),
		    Arguments.of( "catch without type cf", CF, false, """
		                                                      <cftry>
		                                                      	<cfset x = 1>
		                                                      <cfcatch>
		                                                      	<cfset x = 2>
		                                                      </cfcatch>
		                                                      </cftry>
		                                                      """ ),
		    Arguments.of( "catch without type bx", BX, false, """
		                                                      <bx:try>
		                                                      	<bx:set x = 1>
		                                                      <bx:catch>
		                                                      	<bx:set x = 2>
		                                                      </bx:catch>
		                                                      </bx:try>
		                                                      """ )
		);
	}

	/**
	 * Runs the shared round-trip checks (parse, same AST, no comment lost, idempotent, no trailing whitespace) with the default config.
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
		FormatterRoundTrip.check( type, classOrInterface, source, new Config() );
	}

	/**
	 * Runs the shared round-trip checks with {@code indent_content}, the mode that re-indents template text.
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

	/**
	 * Verifies the formatter does not add a {@code type} attribute to a {@code catch} that had none, which would change which exceptions it
	 * catches (BL-2859).
	 *
	 * @param name   the case name, shown in the test report
	 * @param type   the source type
	 * @param source the template source
	 *
	 * @throws IOException if the formatter fails
	 */
	@ParameterizedTest( name = "untyped catch stays untyped ({0})" )
	@MethodSource( "untypedCatches" )
	void untypedCatchStaysUntyped( String name, BoxSourceType type, String source ) throws IOException {
		String output = FormatterRoundTrip.check( type, false, source, new Config() );
		org.junit.jupiter.api.Assertions.assertFalse( output.contains( "type=" ), "the formatter added a catch type:\n" + output );
	}

	/**
	 * Untyped {@code catch} blocks in a CFML and a BoxLang template.
	 *
	 * @return the cases as {@code name, source type, source}
	 */
	static Stream<Arguments> untypedCatches() {
		return Stream.of(
		    Arguments.of( "cf", CF, "<cftry>\n\t<cfset x = 1>\n<cfcatch>\n\t<cfset x = 2>\n</cfcatch>\n</cftry>\n" ),
		    Arguments.of( "bx", BX, "<bx:try>\n\t<bx:set x = 1>\n<bx:catch>\n\t<bx:set x = 2>\n</bx:catch>\n</bx:try>\n" )
		);
	}
}
