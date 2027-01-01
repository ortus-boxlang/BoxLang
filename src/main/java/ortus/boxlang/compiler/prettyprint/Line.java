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

public enum Line {
	LINE,
	SOFT,
	HARD,
	/**
	 * A hard line break right after the opening brace of a block. Like {@link #HARD}, except that a trailing comment still
	 * waiting for the end of the line is printed on its own line inside the block: after the brace the next pass would
	 * read it as the first comment of the block and move it there, so the output would change on every pass.
	 */
	BLOCK_START,
	BREAK_PARENT,
}
