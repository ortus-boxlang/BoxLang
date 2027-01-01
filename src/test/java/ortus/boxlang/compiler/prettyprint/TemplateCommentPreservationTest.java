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

/**
 * Template comments (<code>&lt;!--- ---&gt;</code>) must survive formatting wherever they sit, in BoxLang templates, CFML
 * templates and CF tag components. Every case is synthetic, and every comment carries a KEEPnn marker the test looks for.
 */
public class TemplateCommentPreservationTest {

	/** Source type of the BoxLang template cases. */
	private static final BoxSourceType	BX	= BoxSourceType.BOXTEMPLATE;
	/** Source type of the CFML template cases. */
	private static final BoxSourceType	CF	= BoxSourceType.CFTEMPLATE;

	/**
	 * Synthetic cases with a {@code KEEPnn} comment in each position: around {@code set}, in {@code if}/{@code else}/{@code elseif}, loops,
	 * output, text, {@code try}, {@code switch}, {@code savecontent}, {@code silent}, functions, queries, nested and multi-line comments, and
	 * before, inside and between the members of a CF tag component or interface.
	 *
	 * @return the cases as {@code name, source type, classOrInterface, source}
	 */
	static Stream<Arguments> cases() {
		return Stream.of(
		    Arguments.of( "comment before set bx", BX, false, """
		                                                      <!--- KEEP1 --->
		                                                      <bx:set x = 1>
		                                                      """ ),
		    Arguments.of( "comment before set cf", CF, false, """
		                                                      <!--- KEEP1 --->
		                                                      <cfset x = 1>
		                                                      """ ),
		    Arguments.of( "comment after set bx", BX, false, """
		                                                     <bx:set x = 1>
		                                                     <!--- KEEP2 --->
		                                                     """ ),
		    Arguments.of( "comment after set cf", CF, false, """
		                                                     <cfset x = 1>
		                                                     <!--- KEEP2 --->
		                                                     """ ),
		    Arguments.of( "comment between sets bx", BX, false, """
		                                                        <bx:set x = 1>
		                                                        <!--- KEEP3 --->
		                                                        <bx:set y = 2>
		                                                        """ ),
		    Arguments.of( "comment between sets cf", CF, false, """
		                                                        <cfset x = 1>
		                                                        <!--- KEEP3 --->
		                                                        <cfset y = 2>
		                                                        """ ),
		    Arguments.of( "comment only bx", BX, false, """
		                                                <!--- KEEP4 --->
		                                                """ ),
		    Arguments.of( "comment only cf", CF, false, """
		                                                <!--- KEEP4 --->
		                                                """ ),
		    Arguments.of( "two comments in a row bx", BX, false, """
		                                                         <!--- KEEP5 --->
		                                                         <!--- KEEP6 --->
		                                                         <bx:set x = 1>
		                                                         """ ),
		    Arguments.of( "two comments in a row cf", CF, false, """
		                                                         <!--- KEEP5 --->
		                                                         <!--- KEEP6 --->
		                                                         <cfset x = 1>
		                                                         """ ),
		    Arguments.of( "multi-line comment bx", BX, false, """
		                                                      <!---
		                                                      	KEEP7 first
		                                                      	KEEP8 second
		                                                      --->
		                                                      <bx:set x = 1>
		                                                      """ ),
		    Arguments.of( "multi-line comment cf", CF, false, """
		                                                      <!---
		                                                      	KEEP7 first
		                                                      	KEEP8 second
		                                                      --->
		                                                      <cfset x = 1>
		                                                      """ ),
		    Arguments.of( "comment inside if bx", BX, false, """
		                                                     <bx:if condition="x">
		                                                     	<!--- KEEP9 --->
		                                                     	<bx:set y = 1>
		                                                     </bx:if>
		                                                     """ ),
		    Arguments.of( "comment inside if cf", CF, false, """
		                                                     <cfif condition="x">
		                                                     	<!--- KEEP9 --->
		                                                     	<cfset y = 1>
		                                                     </cfif>
		                                                     """ ),
		    Arguments.of( "comment only in if bx", BX, false, """
		                                                      <bx:if condition="x">
		                                                      	<!--- KEEP10 --->
		                                                      </bx:if>
		                                                      """ ),
		    Arguments.of( "comment only in if cf", CF, false, """
		                                                      <cfif condition="x">
		                                                      	<!--- KEEP10 --->
		                                                      </cfif>
		                                                      """ ),
		    Arguments.of( "comment before else bx", BX, false, """
		                                                       <bx:if condition="x">
		                                                       	<bx:set y = 1>
		                                                       	<!--- KEEP11 --->
		                                                       <bx:else>
		                                                       	<bx:set y = 2>
		                                                       </bx:if>
		                                                       """ ),
		    Arguments.of( "comment before else cf", CF, false, """
		                                                       <cfif condition="x">
		                                                       	<cfset y = 1>
		                                                       	<!--- KEEP11 --->
		                                                       <cfelse>
		                                                       	<cfset y = 2>
		                                                       </cfif>
		                                                       """ ),
		    Arguments.of( "comment after else bx", BX, false, """
		                                                      <bx:if condition="x">
		                                                      	<bx:set y = 1>
		                                                      <bx:else>
		                                                      	<!--- KEEP12 --->
		                                                      	<bx:set y = 2>
		                                                      </bx:if>
		                                                      """ ),
		    Arguments.of( "comment after else cf", CF, false, """
		                                                      <cfif condition="x">
		                                                      	<cfset y = 1>
		                                                      <cfelse>
		                                                      	<!--- KEEP12 --->
		                                                      	<cfset y = 2>
		                                                      </cfif>
		                                                      """ ),
		    Arguments.of( "comment around elseif bx", BX, false, """
		                                                         <bx:if condition="x">
		                                                         	<bx:set y = 1>
		                                                         <bx:elseif condition="z">
		                                                         	<!--- KEEP13 --->
		                                                         	<bx:set y = 3>
		                                                         <bx:else>
		                                                         	<bx:set y = 2>
		                                                         </bx:if>
		                                                         """ ),
		    Arguments.of( "comment around elseif cf", CF, false, """
		                                                         <cfif condition="x">
		                                                         	<cfset y = 1>
		                                                         <cfelseif condition="z">
		                                                         	<!--- KEEP13 --->
		                                                         	<cfset y = 3>
		                                                         <cfelse>
		                                                         	<cfset y = 2>
		                                                         </cfif>
		                                                         """ ),
		    Arguments.of( "comment in loop bx", BX, false, """
		                                                   <bx:loop array="#a#" item="i">
		                                                   	<!--- KEEP14 --->
		                                                   	<bx:output>#i#</bx:output>
		                                                   </bx:loop>
		                                                   """ ),
		    Arguments.of( "comment in loop cf", CF, false, """
		                                                   <cfloop array="#a#" item="i">
		                                                   	<!--- KEEP14 --->
		                                                   	<cfoutput>#i#</cfoutput>
		                                                   </cfloop>
		                                                   """ ),
		    Arguments.of( "comment after loop body bx", BX, false, """
		                                                           <bx:loop array="#a#" item="i">
		                                                           	<bx:output>#i#</bx:output>
		                                                           	<!--- KEEP15 --->
		                                                           </bx:loop>
		                                                           """ ),
		    Arguments.of( "comment after loop body cf", CF, false, """
		                                                           <cfloop array="#a#" item="i">
		                                                           	<cfoutput>#i#</cfoutput>
		                                                           	<!--- KEEP15 --->
		                                                           </cfloop>
		                                                           """ ),
		    Arguments.of( "comment in output bx", BX, false, """
		                                                     <bx:output>
		                                                     	<!--- KEEP16 --->
		                                                     	#x#
		                                                     </bx:output>
		                                                     """ ),
		    Arguments.of( "comment in output cf", CF, false, """
		                                                     <cfoutput>
		                                                     	<!--- KEEP16 --->
		                                                     	#x#
		                                                     </cfoutput>
		                                                     """ ),
		    Arguments.of( "comment next to text bx", BX, false, """
		                                                        <p>hello</p>
		                                                        <!--- KEEP17 --->
		                                                        <p>world</p>
		                                                        """ ),
		    Arguments.of( "comment next to text cf", CF, false, """
		                                                        <p>hello</p>
		                                                        <!--- KEEP17 --->
		                                                        <p>world</p>
		                                                        """ ),
		    Arguments.of( "comment inline in text bx", BX, false, """
		                                                          <p>hello <!--- KEEP18 ---> world</p>
		                                                          """ ),
		    Arguments.of( "comment inline in text cf", CF, false, """
		                                                          <p>hello <!--- KEEP18 ---> world</p>
		                                                          """ ),
		    Arguments.of( "comment before html bx", BX, false, """
		                                                       <!--- KEEP19 --->
		                                                       <div>
		                                                       	<p>text</p>
		                                                       </div>
		                                                       """ ),
		    Arguments.of( "comment before html cf", CF, false, """
		                                                       <!--- KEEP19 --->
		                                                       <div>
		                                                       	<p>text</p>
		                                                       </div>
		                                                       """ ),
		    Arguments.of( "comment in try bx", BX, false, """
		                                                  <bx:try>
		                                                  	<!--- KEEP20 --->
		                                                  	<bx:set x = 1>
		                                                  <bx:catch type="any">
		                                                  	<!--- KEEP21 --->
		                                                  	<bx:set x = 2>
		                                                  </bx:catch>
		                                                  </bx:try>
		                                                  """ ),
		    Arguments.of( "comment in try cf", CF, false, """
		                                                  <cftry>
		                                                  	<!--- KEEP20 --->
		                                                  	<cfset x = 1>
		                                                  <cfcatch type="any">
		                                                  	<!--- KEEP21 --->
		                                                  	<cfset x = 2>
		                                                  </cfcatch>
		                                                  </cftry>
		                                                  """ ),
		    Arguments.of( "comment in script tag bx", BX, false, """
		                                                         <bx:script>
		                                                         	// KEEP22
		                                                         	x = 1;
		                                                         </bx:script>
		                                                         """ ),
		    Arguments.of( "comment in script tag cf", CF, false, """
		                                                         <cfscript>
		                                                         	// KEEP22
		                                                         	x = 1;
		                                                         </cfscript>
		                                                         """ ),
		    Arguments.of( "comment in switch bx", BX, false, """
		                                                     <bx:switch expression="#x#">
		                                                     	<!--- KEEP23 --->
		                                                     	<bx:case value="1">
		                                                     		<!--- KEEP24 --->
		                                                     		<bx:set y = 1>
		                                                     	</bx:case>
		                                                     </bx:switch>
		                                                     """ ),
		    Arguments.of( "comment in switch cf", CF, false, """
		                                                     <cfswitch expression="#x#">
		                                                     	<!--- KEEP23 --->
		                                                     	<cfcase value="1">
		                                                     		<!--- KEEP24 --->
		                                                     		<cfset y = 1>
		                                                     	</cfcase>
		                                                     </cfswitch>
		                                                     """ ),
		    Arguments.of( "nested comments bx", BX, false, """
		                                                   <!--- KEEP25 outer <!--- KEEP26 inner ---> still outer --->
		                                                   <bx:set x = 1>
		                                                   """ ),
		    Arguments.of( "nested comments cf", CF, false, """
		                                                   <!--- KEEP25 outer <!--- KEEP26 inner ---> still outer --->
		                                                   <cfset x = 1>
		                                                   """ ),
		    Arguments.of( "comment with tag in it bx", BX, false, """
		                                                          <!--- KEEP27 <bx:set x = 1> --->
		                                                          <bx:set y = 2>
		                                                          """ ),
		    Arguments.of( "comment with tag in it cf", CF, false, """
		                                                          <!--- KEEP27 <cfset x = 1> --->
		                                                          <cfset y = 2>
		                                                          """ ),
		    Arguments.of( "comment before output bx", BX, false, """
		                                                         <!--- KEEP28 --->
		                                                         <bx:output>#x#</bx:output>
		                                                         """ ),
		    Arguments.of( "comment before output cf", CF, false, """
		                                                         <!--- KEEP28 --->
		                                                         <cfoutput>#x#</cfoutput>
		                                                         """ ),
		    Arguments.of( "comment with blank lines around bx", BX, false, """
		                                                                   <bx:set x = 1>

		                                                                   <!--- KEEP29 --->

		                                                                   <bx:set y = 2>
		                                                                   """ ),
		    Arguments.of( "comment with blank lines around cf", CF, false, """
		                                                                   <cfset x = 1>

		                                                                   <!--- KEEP29 --->

		                                                                   <cfset y = 2>
		                                                                   """ ),
		    Arguments.of( "comment in function bx", BX, false, """
		                                                       <bx:function name="f">
		                                                       	<!--- KEEP30 --->
		                                                       	<bx:return 1>
		                                                       </bx:function>
		                                                       """ ),
		    Arguments.of( "comment in cffunction cf", CF, false, """
		                                                         <cffunction name="f">
		                                                         	<!--- KEEP31 --->
		                                                         	<cfreturn 1>
		                                                         </cffunction>
		                                                         """ ),
		    Arguments.of( "comment between args cf", CF, false, """
		                                                        <cffunction name="f">
		                                                        	<cfargument name="a">
		                                                        	<!--- KEEP32 --->
		                                                        	<cfreturn a>
		                                                        </cffunction>
		                                                        """ ),
		    Arguments.of( "comment in query bx", BX, false, """
		                                                    <bx:query name="q" datasource="d">
		                                                    	<!--- KEEP33 --->
		                                                    	SELECT 1
		                                                    </bx:query>
		                                                    """ ),
		    Arguments.of( "comment in query cf", CF, false, """
		                                                    <cfquery name="q" datasource="d">
		                                                    	<!--- KEEP33 --->
		                                                    	SELECT 1
		                                                    </cfquery>
		                                                    """ ),
		    Arguments.of( "comment in savecontent bx", BX, false, """
		                                                          <bx:savecontent variable="v">
		                                                          	<!--- KEEP34 --->
		                                                          	<p>hi</p>
		                                                          </bx:savecontent>
		                                                          """ ),
		    Arguments.of( "comment in savecontent cf", CF, false, """
		                                                          <cfsavecontent variable="v">
		                                                          	<!--- KEEP34 --->
		                                                          	<p>hi</p>
		                                                          </cfsavecontent>
		                                                          """ ),
		    Arguments.of( "comment in silent bx", BX, false, """
		                                                     <bx:silent>
		                                                     	<!--- KEEP35 --->
		                                                     	<bx:set x = 1>
		                                                     </bx:silent>
		                                                     """ ),
		    Arguments.of( "comment in silent cf", CF, false, """
		                                                     <cfsilent>
		                                                     	<!--- KEEP35 --->
		                                                     	<cfset x = 1>
		                                                     </cfsilent>
		                                                     """ ),
		    Arguments.of( "license header before component", CF, true, """
		                                                               <!--- KEEP40 license header --->
		                                                               <cfcomponent>
		                                                               	<cffunction name="f">
		                                                               		<cfreturn 1>
		                                                               	</cffunction>
		                                                               </cfcomponent>
		                                                               """ ),
		    Arguments.of( "multi-line header before component", CF, true, """
		                                                                  <!---
		                                                                  	KEEP41 copyright
		                                                                  	KEEP42 more
		                                                                  --->
		                                                                  <cfcomponent displayname="x">
		                                                                  	<cfset this.a = 1>
		                                                                  </cfcomponent>
		                                                                  """ ),
		    Arguments.of( "header before interface", CF, true, """
		                                                       <!--- KEEP43 --->
		                                                       <cfinterface>
		                                                       	<cffunction name="f" returntype="any">
		                                                       	</cffunction>
		                                                       </cfinterface>
		                                                       """ ),
		    Arguments.of( "comment inside component", CF, true, """
		                                                        <cfcomponent>
		                                                        	<!--- KEEP44 --->
		                                                        	<cfset this.a = 1>
		                                                        	<!--- KEEP45 --->
		                                                        	<cffunction name="f">
		                                                        		<cfreturn 1>
		                                                        	</cffunction>
		                                                        </cfcomponent>
		                                                        """ ),
		    Arguments.of( "comment between functions", CF, true, """
		                                                         <cfcomponent>
		                                                         	<cffunction name="f">
		                                                         		<cfreturn 1>
		                                                         	</cffunction>

		                                                         	<!--- KEEP46 --->
		                                                         	<cffunction name="g">
		                                                         		<cfreturn 2>
		                                                         	</cffunction>
		                                                         </cfcomponent>
		                                                         """ ),
		    Arguments.of( "comment in property area", CF, true, """
		                                                        <cfcomponent>
		                                                        	<!--- KEEP47 --->
		                                                        	<cfproperty name="a" type="string">
		                                                        </cfcomponent>
		                                                        """ )
		);
	}

	/**
	 * Verifies no template comment is lost, moved out of its code or made unstable by the default config (BL-2859).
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
		FormatterRoundTrip.check( type, classOrInterface, source, new ortus.boxlang.compiler.prettyprint.config.Config() );
	}

	/**
	 * Verifies the same comment guarantees when {@code indent_content} re-indents template text (BL-2859).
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
