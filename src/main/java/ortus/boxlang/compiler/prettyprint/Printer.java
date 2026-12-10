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
 *
 * Implementation based on the printer implementation in the prettier project:
 * https://github.com/prettier/prettier/blob/main/src/document/printer.js
 * 
 */
package ortus.boxlang.compiler.prettyprint;

import java.util.ArrayList;
import java.util.List;
import java.util.Stack;

import ortus.boxlang.compiler.prettyprint.config.Config;

public class Printer {

	/** A marker command: the next lone space is not printed */
	private static final Object	SUPPRESS_SPACE	= new Object();

	/** The formatter configuration that controls line width, indentation and line separators. */
	private final Config		config;

	/**
	 * Creates a printer that renders documents according to a configuration.
	 *
	 * @param config the formatter configuration
	 */
	public Printer( Config config ) {
		this.config = config;
	}

	public int trim( final StringBuilder sb ) {
		int	originalLength	= sb.length();
		int	newLength		= originalLength;
		while ( newLength > 0 && ( sb.charAt( newLength - 1 ) == ' ' || sb.charAt( newLength - 1 ) == '\t' ) ) {
			newLength--;
		}
		sb.setLength( newLength );
		return originalLength - newLength;
	}

	public boolean fits( PrintCmd nextCmd, Stack<PrintCmd> restCmds, int remainingSpace, boolean hasLineSuffix ) {
		Stack<PrintCmd>	cmdStack	= new Stack<>();
		int				restCmdsIdx	= restCmds.size();
		cmdStack.push( nextCmd );

		while ( remainingSpace >= 0 ) {
			if ( cmdStack.isEmpty() ) {
				if ( restCmdsIdx == 0 ) {
					return true;
				}
				cmdStack.push( restCmds.get( --restCmdsIdx ) );
			}

			PrintCmd	cmd		= cmdStack.pop();
			var			content	= cmd.getContent();

			if ( content instanceof String str ) {
				// Raw strings containing newlines end the current line — treat like Line.HARD
				if ( str.indexOf( '\n' ) >= 0 || str.indexOf( '\r' ) >= 0 ) {
					return true;
				}
				remainingSpace -= str.length();
			} else if ( content instanceof List<?> listContent ) {
				for ( int i = listContent.size() - 1; i >= 0; i-- ) {
					cmdStack.push( new PrintCmd( cmd.getMode(), cmd.getIndent(), listContent.get( i ) ) );
				}
			} else if ( content instanceof Doc docContent ) {
				switch ( docContent.getDocType() ) {
					case ARRAY, INDENT -> {
						var indent = docContent.getDocType() == DocType.INDENT ? cmd.getIndent() + 1 : cmd.getIndent();
						cmdStack.push( new PrintCmd( cmd.getMode(), indent, docContent.getContents() ) );
					}
					case GROUP -> {
						var groupMode = docContent.willBreak() ? PrintCmd.Mode.BREAK : cmd.getMode();
						cmdStack.push( new PrintCmd( groupMode, cmd.getIndent(), docContent.getContents() ) );
					}
					case LINE_SUFFIX -> hasLineSuffix = true; // might be important later
					default -> {
						// do nothing for other doc types
					}
				}
			} else if ( content instanceof Line lineContent ) {
				if ( cmd.getMode() == PrintCmd.Mode.BREAK || lineContent == Line.HARD || lineContent == Line.BLOCK_START ) {
					return true;
				} else if ( lineContent == Line.LINE ) {
					remainingSpace--;
				}
			}
		}
		return false;
	}

	public String print( Doc doc ) {
		StringBuilder	sb				= new StringBuilder();
		int				currentColumn	= 0;
		// set by a SUPPRESS_SPACE marker: the next string loses its leading space
		boolean			suppressSpace	= false;
		Stack<PrintCmd>	cmdStack		= new Stack<>();
		List<PrintCmd>	lineSuffix		= new ArrayList<>();

		// doc.propagateWillBreak();

		cmdStack.push( new PrintCmd( PrintCmd.Mode.BREAK, 0, doc ) );

		while ( !cmdStack.isEmpty() ) {
			PrintCmd	cmd		= cmdStack.pop();
			var			content	= cmd.getContent();

			if ( content == SUPPRESS_SPACE ) {
				suppressSpace = true;
			} else if ( content instanceof String original ) {
				String str = original;
				if ( suppressSpace && !str.isEmpty() ) {
					// the space that separates a comment from the code before it, but the comment starts a line here
					suppressSpace = false;
					if ( str.charAt( 0 ) == ' ' ) {
						str = str.substring( 1 );
					}
				}
				// Raw text that begins with a line break ends the current line: indentation printed for it would be left
				// behind as trailing whitespace
				if ( !str.isEmpty() && ( str.charAt( 0 ) == '\n' || str.charAt( 0 ) == '\r' ) ) {
					trim( sb );
				}
				sb.append( str );
				// Track newlines in raw strings (e.g., template HTML content) so currentColumn
				// reflects the actual position on the last line, not total string length.
				int lastNewline = Math.max( str.lastIndexOf( '\n' ), str.lastIndexOf( '\r' ) );
				if ( lastNewline >= 0 ) {
					currentColumn = str.length() - lastNewline - 1;
				} else {
					currentColumn += str.length();
				}
			} else if ( content instanceof List<?> listContent ) {
				// iterate in reverse order to maintain order in the stack
				for ( int i = listContent.size() - 1; i >= 0; i-- ) {
					cmdStack.push( new PrintCmd( cmd.getMode(), cmd.getIndent(), listContent.get( i ) ) );
				}
			} else if ( content instanceof Doc docContent ) {
				var docType = docContent.getDocType();
				switch ( docType ) {
					case ARRAY, INDENT -> {
						var indent = docType == DocType.INDENT ? cmd.getIndent() + 1 : cmd.getIndent();
						cmdStack.push( new PrintCmd( cmd.getMode(), indent, docContent.getContents() ) );
					}
					case GROUP -> {
						switch ( cmd.getMode() ) {
							case FLAT -> {
								var mode = docContent.willBreak() ? PrintCmd.Mode.BREAK : PrintCmd.Mode.FLAT;
								cmdStack.push( new PrintCmd( mode, cmd.getIndent(), docContent.getContents() ) );
							}
							case BREAK -> {
								var	nextCmd			= new PrintCmd( PrintCmd.Mode.FLAT, cmd.getIndent(), docContent.getContents() );
								var	remainingSpace	= config.getMaxLineLength() - currentColumn;
								var	hasLineSuffix	= lineSuffix.size() > 0;
								if ( !docContent.willBreak() && fits( nextCmd, cmdStack, remainingSpace, hasLineSuffix ) ) {
									cmdStack.push( nextCmd );
								} else {
									cmdStack.push( new PrintCmd( PrintCmd.Mode.BREAK, cmd.getIndent(), docContent.getContents() ) );
								}
							}
						}
					}
					case LINE_SUFFIX -> {
						lineSuffix.add( new PrintCmd( cmd.getMode(), cmd.getIndent(), docContent.getContents() ) );
					}
					default -> {
						// do nothing for other doc types
					}
				}
			} else if ( content instanceof Line lineContent ) {
				if ( lineContent != Line.BREAK_PARENT ) {
					switch ( cmd.getMode() ) {
						case FLAT -> {
							if ( lineContent == Line.LINE ) {
								sb.append( " " );
								currentColumn++;
							}
						}
						case BREAK -> {
							if ( !lineSuffix.isEmpty() && lineContent == Line.BLOCK_START ) {
								// trailing comments still waiting for the end of the line belong inside the block, each on its own line
								var	lineBreak	= new PrintCmd( cmd.getMode(), cmd.getIndent(), Line.HARD );
								var	pending		= new ArrayList<>( lineSuffix );
								lineSuffix.clear();
								cmdStack.push( new PrintCmd( cmd.getMode(), cmd.getIndent(), Line.HARD ) );
								for ( int i = pending.size() - 1; i >= 0; i-- ) {
									cmdStack.push( pending.get( i ) );
									cmdStack.push( new PrintCmd( cmd.getMode(), cmd.getIndent(), SUPPRESS_SPACE ) );
									cmdStack.push( lineBreak );
								}
							} else if ( !lineSuffix.isEmpty() ) {
								cmdStack.push( cmd );
								for ( int i = lineSuffix.size() - 1; i >= 0; i-- ) {
									cmdStack.push( lineSuffix.get( i ) );
								}
								lineSuffix.clear();
							} else {
								trim( sb ); // trim the current line
								// print a new line, followed by indent
								sb.append( config.lineSeparator() );
								sb.append( config.indentToLevel( cmd.getIndent() ) );
								currentColumn = cmd.getIndent() * config.getIndentSize();
							}
						}
					}
				}
			}

			// Flush remaining line-suffix contents at the end of the document
			if ( cmdStack.isEmpty() && !lineSuffix.isEmpty() ) {
				for ( int i = lineSuffix.size() - 1; i >= 0; i-- ) {
					cmdStack.push( lineSuffix.get( i ) );
				}
				lineSuffix.clear();
			}
		}

		return sb.toString();
	}

}
