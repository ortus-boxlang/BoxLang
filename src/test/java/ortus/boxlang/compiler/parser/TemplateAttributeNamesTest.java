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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ortus.boxlang.runtime.BoxRuntime;
import ortus.boxlang.runtime.context.IBoxContext;
import ortus.boxlang.runtime.context.ScriptingRequestBoxContext;

/**
 * Template component attribute names may start with {@code @} or {@code :} and contain {@code .},
 * so Alpine/Vue style attributes such as {@code @click}, {@code :rows} and {@code x-on:keydown.enter} parse.
 */
public class TemplateAttributeNamesTest {

	static BoxRuntime	instance;
	IBoxContext			context;
	StringBuffer		buffer;

	@BeforeAll
	public static void setUp() {
		instance = BoxRuntime.getInstance( true );
	}

	@BeforeEach
	public void setupEach() {
		this.context	= new ScriptingRequestBoxContext( instance.getRuntimeContext() );
		this.buffer		= new StringBuffer();
		this.context.pushBuffer( this.buffer );
	}

	@AfterEach
	public void teardownEach() {
		this.context.popBuffer();
	}

	@Test
	public void testAtColonAndDotAttributeNames() {
		instance.executeSource(
		    """
		    <bx:set items = [ "a", "b" ]>
		    <bx:component template="src/test/java/ortus/boxlang/compiler/parser/templateattributes/echo.bxm" @click="go" :rows="items" x-on:keydown.enter="submit" title="t" />
		    """,
		    this.context, BoxSourceType.BOXTEMPLATE );
		assertThat( this.buffer.toString() ).contains( ":rows|@click|title|x-on:keydown.enter;" );
	}

	@Test
	public void testPlainAttributesStillWork() {
		instance.executeSource(
		    """
		    <bx:component template="src/test/java/ortus/boxlang/compiler/parser/templateattributes/echo.bxm" title="t" data-x="1" />
		    """,
		    this.context, BoxSourceType.BOXTEMPLATE );
		assertThat( this.buffer.toString() ).contains( "data-x|title;" );
	}
}
