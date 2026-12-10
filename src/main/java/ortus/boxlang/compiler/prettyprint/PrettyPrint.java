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
import java.io.PrintStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import ortus.boxlang.compiler.ast.BoxClass;
import ortus.boxlang.compiler.ast.BoxInterface;
import ortus.boxlang.compiler.ast.BoxNode;
import ortus.boxlang.compiler.ast.BoxScript;
import ortus.boxlang.compiler.parser.BoxSourceType;
import ortus.boxlang.compiler.parser.Parser;
import ortus.boxlang.compiler.parser.ParsingResult;
import ortus.boxlang.compiler.prettyprint.config.CFFormatConfigLoader;
import ortus.boxlang.compiler.prettyprint.config.Config;
import ortus.boxlang.runtime.BoxRuntime;

public final class PrettyPrint {

	// @formatter:off
	private static final String DEFAULT_CONFIG = """
	{
		"indentSize" : 4,
		"tabIndent" : true,
		"maxLineLength" : 120,
		"newLine" : "os",
		"singleQuote" : false,
		"bracketPadding" : true,
		"parensPadding" : true,
		"binaryOperatorsPadding" : true,
		"semicolons" : true,
		"insertFinalNewline" : false,
		"struct" : {
			"padding" : true,
			"empty_padding" : false,
			"quote_keys" : false,
			"separator" : ": ",
			"multiline" : {
				"element_count" : 2,
				"comma_dangle" : false,
				"leading_comma" : {
				"enabled" : false,
				"padding" : true
				},
				"min_length" : 40
			}
		},
		"property" : {
			"multiline" : {
				"element_count" : 4,
				"comma_dangle" : false,
				"leading_comma" : {
				"enabled" : false,
				"padding" : true
				},
				"min_length" : 40
			},
			"key_value" : {
				"padding" : false
			}
		},
		"array" : {
			"padding" : true,
			"empty_padding" : false,
			"multiline" : {
				"element_count" : 2,
				"comma_dangle" : false,
				"leading_comma" : {
				"enabled" : false,
				"padding" : true
				},
				"min_length" : 40
			}
		},
		"for_loop_semicolons" : {
			"padding" : true
		},
		"function" : {
			"style" : "preserve",
			"parameters" : {
				"comma_dangle" : false,
				"multiline_count" : 3,
				"multiline_length" : 40
			},
			"arrow" : {
				"parens" : "always"
			}
		},
		"arguments" : {
			"comma_dangle" : false,
			"multiline_count" : 3,
			"multiline_length" : 40,
			"separator" : " = "
		},
		"braces" : {
			"style" : "same-line",
			"require_for_single_statement" : true,
			"else" : {
				"style" : "same-line"
			}
		},
		"operators" : {
			"position" : "end",
			"ternary" : {
				"style" : "flat",
				"question_position" : "start"
			}
		},
		"chain" : {
			"break_count" : 3,
			"break_length" : 60,
			"keep_receiver_count" : 0,
			"length_strategy" : "inner-first"
		},
		"template" : {
			"enabled" : true,
			"component_prefix" : "bx",
			"indent_content" : false,
			"single_attribute_per_line" : false,
			"self_closing" : true
		},
		"import" : {
			"sort" : false,
			"group" : false
		},
		"comments" : {
			"preserve_blank_lines" : true,
			"wrap" : false
		},
		"class" : {
			"member_order" : "preserve",
			"member_spacing" : 1,
			"body_spacing" : 0,
			"property_order" : "preserve",
			"method_order" : "preserve",
			"method_grouping" : false,
			"property_spacing" : 1
		},
		"sql" : {
			"uppercase_keywords" : true,
			"indent_clauses" : true
		}
	}
	""";
	// @formatter:on

	/**
	 * Prevents instantiation of this utility class.
	 */
	private PrettyPrint() {
		// Prevent instantiation
	}

	/**
	 * Executes the formatter CLI and exits the JVM with the resulting status code.
	 *
	 * @param args command-line arguments
	 */
	public static void main( String[] args ) {
		System.exit( run( args, System.out, System.err ) );
	}

	/**
	 * The parsed command line of the formatter CLI.
	 */
	private static final class CliOptions {

		/** Whether {@code --help} / {@code -h} was given: print the usage and exit. */
		boolean			help			= false;
		/** Whether {@code --initconfig} was given: write a default {@code .bxformat.json} and exit. */
		boolean			initConfig		= false;
		/** Whether {@code --convertconfig} was given: convert a CFML formatter config instead of formatting. */
		boolean			convertConfig	= false;
		/** Whether {@code --check} was given: report files that need formatting without writing anything. */
		boolean			check			= false;
		/** Whether the formatted output is verified (re-parse, AST, comments, idempotency) before it is written; {@code --no-verify} turns it off. */
		boolean			verify			= true;
		/** Whether formatted files are written back ({@code --overwrite true}, the default) or printed to the output ({@code false}). */
		boolean			overwrite		= true;
		/** The {@code --config} path, or null to auto-detect the {@code .bxformat.json} file. */
		String			configPath		= null;
		/** The {@code --target} path that receives the output instead of the source files, or null to write in place. */
		String			targetPath		= null;
		/** The {@code --source} files and folders to format; defaults to the current working directory. */
		List<String>	sourcePaths		= new ArrayList<>( List.of( System.getProperty( "user.dir" ) ) );
		/** The {@code --excludes} paths and patterns to skip. */
		List<String>	excludePaths	= new ArrayList<>();

		/**
		 * Creates the options with their defaults: format the current working directory in place, with verification on.
		 */
		private CliOptions() {
		}
	}

	/**
	 * What happened to a single file.
	 */
	private enum FileOutcome {
		/** The file was formatted and written (or printed) and its content changed */
		FORMATTED,
		/** The file is already formatted */
		UNCHANGED,
		/** Check mode only: the file is not formatted */
		NEEDS_FORMATTING,
		/** The file could not be formatted, it was not touched */
		FAILED
	}

	/**
	 * Runs the formatter CLI against the provided arguments and streams.
	 * <p>
	 * Options can be written {@code --name value} or {@code --name=value}. Unknown options and options without their value are
	 * errors and are reported before any file is touched. Every file is processed on its own: a file that cannot be parsed, or whose
	 * formatted output cannot be verified, is reported and left untouched while the remaining files are still processed.
	 *
	 * @param args command-line arguments; {@code --source} and {@code --excludes} both accept comma-delimited values
	 * @param out  standard output stream for user-facing messages
	 * @param err  standard error stream for error messages
	 *
	 * @return {@code 0} on success, otherwise a non-zero exit code
	 */
	static int run( String[] args, PrintStream out, PrintStream err ) {
		// initialize BoxRuntime if not already done
		BoxRuntime.getInstance();

		CliOptions options = parseArguments( args, err );
		if ( options == null ) {
			return 1;
		}
		if ( options.help ) {
			printHelp( out );
			return 0;
		}
		if ( options.initConfig ) {
			initConfig( out, err );
			return 0;
		}

		try {
			if ( options.convertConfig ) {
				for ( String sourcePath : options.sourcePaths ) {
					int result = convertCFFormatConfig( sourcePath, out, err );
					if ( result != 0 ) {
						return result;
					}
				}
				return 0;
			}

			if ( !options.overwrite && options.targetPath != null ) {
				err.println( "Error: --target cannot be used when --overwrite=false" );
				return 1;
			}

			// Load config with fallback logic if no explicit path provided
			Config config;
			if ( options.configPath != null ) {
				// Explicit config path provided - auto-detect format
				config = Config.loadConfigAutoDetect( options.configPath );
			} else {
				// Use fallback logic: .bxformat.json -> .cfformat.json -> default
				config = Config.loadConfigWithFallback( System.getProperty( "user.dir" ) );
			}

			for ( String sourcePath : options.sourcePaths ) {
				if ( !Files.exists( Paths.get( sourcePath ) ) ) {
					err.println( "Error: source path does not exist: " + sourcePath );
					return 1;
				}
			}

			Set<Path> pathsToProcess = new LinkedHashSet<>();
			for ( String sourcePath : options.sourcePaths ) {
				Stream<Path> filesToProcess;

				if ( Files.isDirectory( Paths.get( sourcePath ) ) ) {
					filesToProcess = Files.walk( Paths.get( sourcePath ) )
					    .filter( p -> !Files.isDirectory( p ) )
					    .filter( p -> {
						    String fileName = p.getFileName().toString().toLowerCase();
						    return fileName.endsWith( ".bx" ) || fileName.endsWith( ".bxs" ) || fileName.endsWith( ".bxm" )
						        || fileName.endsWith( ".cfm" ) || fileName.endsWith( ".cfc" ) || fileName.endsWith( ".cfs" );
					    } );
				} else {
					filesToProcess = Stream.of( Paths.get( sourcePath ) );
				}

				try ( filesToProcess ) {
					filesToProcess.forEach( pathsToProcess::add );
				}
			}

			if ( !options.excludePaths.isEmpty() ) {
				List<Path> resolvedExcludePaths = new ArrayList<>();
				for ( String excludePath : options.excludePaths ) {
					resolvedExcludePaths.add( Paths.get( excludePath ).toAbsolutePath().normalize() );
				}
				pathsToProcess.removeIf( candidatePath -> {
					Path normalizedCandidatePath = candidatePath.toAbsolutePath().normalize();
					for ( Path resolvedExcludePath : resolvedExcludePaths ) {
						if ( normalizedCandidatePath.startsWith( resolvedExcludePath ) ) {
							return true;
						}
					}
					return false;
				} );
			}

			if ( options.targetPath != null && pathsToProcess.size() > 1 && !Files.isDirectory( Paths.get( options.targetPath ) ) ) {
				err.println( "Error: --target must be a directory when multiple source files are being processed" );
				return 1;
			}

			if ( pathsToProcess.isEmpty() ) {
				( options.overwrite ? out : err ).println( "No files to format." );
				return 0;
			}

			int	formatted		= 0;
			int	unchanged		= 0;
			int	needsFormatting	= 0;
			int	failed			= 0;

			for ( Path path : pathsToProcess ) {
				switch ( processFile( path, config, options, out, err ) ) {
					case FORMATTED -> formatted++;
					case UNCHANGED -> unchanged++;
					case NEEDS_FORMATTING -> needsFormatting++;
					case FAILED -> failed++;
				}
			}

			int total = pathsToProcess.size();
			if ( options.check ) {
				out.println( "Checked " + total + " file(s): " + needsFormatting + " need formatting, " + unchanged + " already formatted, " + failed
				    + " failed" );
			} else if ( options.overwrite ) {
				out.println( "Processed " + total + " file(s): " + formatted + " formatted, " + unchanged + " unchanged, " + failed + " failed" );
			} else if ( failed > 0 ) {
				// stdout carries the formatted code in this mode, so only problems are summarized, on stderr
				err.println( "Processed " + total + " file(s): " + failed + " failed" );
			}

			return failed > 0 || needsFormatting > 0 ? 1 : 0;

		} catch ( Exception e ) {
			err.println( "Error: " + e.getMessage() );
			return 1;
		}
	}

	/**
	 * Parses the command line. Prints the problem and returns {@code null} when it is not valid.
	 *
	 * @param args the raw arguments
	 * @param err  stream for error messages
	 *
	 * @return the parsed options, or {@code null} if the arguments are invalid
	 */
	private static CliOptions parseArguments( String[] args, PrintStream err ) {
		CliOptions options = new CliOptions();
		try {
			for ( int i = 0; i < args.length; i++ ) {
				String	raw			= args[ i ];
				String	name		= raw;
				String	inlineValue	= null;
				if ( !raw.startsWith( "-" ) ) {
					throw new IllegalArgumentException( "unexpected argument [" + raw + "], pass files and folders with --source" );
				}
				int equals = raw.indexOf( '=' );
				if ( equals > 0 ) {
					name		= raw.substring( 0, equals );
					inlineValue	= raw.substring( equals + 1 );
				}
				switch ( name.toLowerCase() ) {
					case "--help", "-h" -> options.help = booleanFlag( name, inlineValue );
					case "--initconfig" -> options.initConfig = booleanFlag( name, inlineValue );
					case "--convertconfig" -> options.convertConfig = booleanFlag( name, inlineValue );
					case "--check" -> options.check = booleanFlag( name, inlineValue );
					case "--no-verify" -> options.verify = !booleanFlag( name, inlineValue );
					case "--overwrite" -> {
						String value = inlineValue != null ? inlineValue : optionValue( args, ++i, name );
						if ( !value.equalsIgnoreCase( "true" ) && !value.equalsIgnoreCase( "false" ) ) {
							throw new IllegalArgumentException( "--overwrite must be true or false, not [" + value + "]" );
						}
						options.overwrite = Boolean.parseBoolean( value );
					}
					case "--config", "-c" -> options.configPath = inlineValue != null ? inlineValue : optionValue( args, ++i, name );
					case "--target" -> options.targetPath = inlineValue != null ? inlineValue : optionValue( args, ++i, name );
					case "--source" -> {
						String value = inlineValue != null ? inlineValue : optionValue( args, ++i, name );
						options.sourcePaths.clear();
						for ( String sourcePart : value.split( "," ) ) {
							String trimmedSource = sourcePart.trim();
							if ( !trimmedSource.isEmpty() ) {
								options.sourcePaths.add( trimmedSource );
							}
						}
						if ( options.sourcePaths.isEmpty() ) {
							throw new IllegalArgumentException( "--source requires at least one file or directory" );
						}
					}
					case "--excludes" -> {
						String value = inlineValue != null ? inlineValue : optionValue( args, ++i, name );
						for ( String excludePart : value.split( "," ) ) {
							String trimmedExclude = excludePart.trim();
							if ( !trimmedExclude.isEmpty() ) {
								options.excludePaths.add( trimmedExclude );
							}
						}
					}
					default -> throw new IllegalArgumentException( "unknown option [" + name + "]" );
				}
			}
		} catch ( IllegalArgumentException e ) {
			err.println( "Error: " + e.getMessage() );
			err.println( "Run with --help to see the available options." );
			return null;
		}
		return options;
	}

	/**
	 * Reads the value of an option that was written as {@code --name value}.
	 *
	 * @param args  the raw arguments
	 * @param index the index the value should be at
	 * @param name  the option name, for the error message
	 *
	 * @return the value
	 */
	private static String optionValue( String[] args, int index, String name ) {
		if ( index >= args.length || args[ index ].startsWith( "--" ) ) {
			throw new IllegalArgumentException( "option " + name + " requires a value" );
		}
		return args[ index ];
	}

	/**
	 * Reads a flag that takes no value, but also accepts {@code --flag=true} and {@code --flag=false}.
	 *
	 * @param name        the option name, for the error message
	 * @param inlineValue the text after {@code =}, or {@code null} when the flag stands alone
	 *
	 * @return the value of the flag
	 */
	private static boolean booleanFlag( String name, String inlineValue ) {
		if ( inlineValue == null || inlineValue.equalsIgnoreCase( "true" ) ) {
			return true;
		}
		if ( inlineValue.equalsIgnoreCase( "false" ) ) {
			return false;
		}
		throw new IllegalArgumentException( "option " + name + " accepts true or false, not [" + inlineValue + "]" );
	}

	/**
	 * Formats a single file according to the options. Never throws: every problem is reported and returned as {@link FileOutcome#FAILED}.
	 *
	 * @param path    the file to format
	 * @param config  the formatter configuration
	 * @param options the command line options
	 * @param out     stream for user-facing messages
	 * @param err     stream for error messages
	 *
	 * @return what happened to the file
	 */
	private static FileOutcome processFile( Path path, Config config, CliOptions options, PrintStream out, PrintStream err ) {
		try {
			ParsingResult parsingResult = new Parser().parse( path.toFile(), false );
			if ( !parsingResult.isCorrect() ) {
				// Formatting a partial AST would silently rewrite the file into different code, so a file with errors is never touched
				err.println( "Error processing file " + path + ": " + parsingResult.getIssues().size() + " syntax error(s), the file was not changed" );
				parsingResult.getIssues().stream().limit( 10 ).forEach( issue -> err.println( "  " + issue ) );
				if ( parsingResult.getIssues().size() > 10 ) {
					err.println( "  ... and " + ( parsingResult.getIssues().size() - 10 ) + " more" );
				}
				return FileOutcome.FAILED;
			}

			String formattedCode = PrettyPrint.prettyPrint( parsingResult.getRoot(), config );

			if ( options.verify ) {
				Optional<String> problem = FormatVerifier.verify( parsingResult, formattedCode, Parser.detectFile( path.toFile() ), true );
				if ( problem.isPresent() ) {
					err.println( "Error processing file " + path + ": " + problem.get() + ", the file was not changed" );
					return FileOutcome.FAILED;
				}
			}

			String originalCode = Files.readString( path );
			if ( options.check ) {
				if ( !originalCode.equals( formattedCode ) ) {
					out.println( "File needs formatting: " + path );
					return FileOutcome.NEEDS_FORMATTING;
				}
				return FileOutcome.UNCHANGED;
			}

			if ( !options.overwrite ) {
				out.println( "=== " + path + " ===" );
				out.print( formattedCode );
				if ( !formattedCode.endsWith( config.lineSeparator() ) ) {
					out.println();
				}
				return originalCode.equals( formattedCode ) ? FileOutcome.UNCHANGED : FileOutcome.FORMATTED;
			}

			Path outputFilePath;
			if ( options.targetPath != null ) {
				outputFilePath = Paths.get( options.targetPath );
				if ( Files.isDirectory( outputFilePath ) ) {
					outputFilePath = outputFilePath.resolve( path.getFileName() );
				}
			} else {
				outputFilePath = path;
			}

			boolean changed = !originalCode.equals( formattedCode );
			if ( !changed && options.targetPath == null ) {
				return FileOutcome.UNCHANGED;
			}
			writeAtomically( outputFilePath, formattedCode );
			out.println( "Formatted file: " + outputFilePath );
			return changed ? FileOutcome.FORMATTED : FileOutcome.UNCHANGED;
		} catch ( Exception | StackOverflowError e ) {
			err.println( "Error processing file " + path + ": " + e.getMessage() );
			return FileOutcome.FAILED;
		}
	}

	/**
	 * Writes a file without ever leaving a half-written file behind: the content goes to a temporary file in the same directory, which then
	 * replaces the target in one move. The permissions of an existing target are kept.
	 *
	 * @param target  the file to write
	 * @param content the new content
	 *
	 * @throws IOException if the file cannot be written
	 */
	private static void writeAtomically( Path target, String content ) throws IOException {
		Path real = Files.exists( target ) ? target.toRealPath() : target.toAbsolutePath();
		Files.createDirectories( real.getParent() );
		Path temp = Files.createTempFile( real.getParent(), "." + real.getFileName() + ".", ".bxfmt.tmp" );
		try {
			Files.writeString( temp, content );
			if ( Files.exists( real ) ) {
				try {
					Files.setPosixFilePermissions( temp, Files.getPosixFilePermissions( real ) );
				} catch ( UnsupportedOperationException e ) {
					// not a POSIX file system, nothing to copy
				}
			}
			try {
				Files.move( temp, real, StandardCopyOption.ATOMIC_MOVE );
			} catch ( AtomicMoveNotSupportedException e ) {
				Files.move( temp, real, StandardCopyOption.REPLACE_EXISTING );
			}
		} finally {
			Files.deleteIfExists( temp );
		}
	}

	/**
	 * Creates a default formatter configuration file in the current working directory.
	 *
	 * @param out standard output stream for success messages
	 * @param err standard error stream for error messages
	 */
	private static void initConfig( PrintStream out, PrintStream err ) {
		// check if file exists
		java.io.File configFile = new java.io.File( System.getProperty( "user.dir" ) + "/.bxformat.json" );
		if ( configFile.exists() ) {
			err.println( "Configuration file already exists at " + configFile.getAbsolutePath() );
			return;
		}

		try ( java.io.FileWriter writer = new java.io.FileWriter( configFile ) ) {
			writer.write( DEFAULT_CONFIG );
			out.println( "Default configuration file created at " + configFile.getAbsolutePath() );
		} catch ( java.io.IOException e ) {
			err.println( "Error creating configuration file: " + e.getMessage() );
		}
	}

	/**
	 * Convert a .cfformat.json file to .bxformat.json
	 *
	 * @param directory The directory containing the .cfformat.json file (or path to the file itself)
	 * @param out       standard output stream for status messages
	 * @param err       standard error stream for error messages
	 *
	 * @return {@code 0} when conversion succeeds, otherwise a non-zero exit code
	 */
	private static int convertCFFormatConfig( String directory, PrintStream out, PrintStream err ) {
		java.io.File	inputFile;
		java.io.File	outputFile;

		// Check if the input is a file or directory
		java.io.File	input	= new java.io.File( directory );
		if ( input.isFile() && directory.toLowerCase().endsWith( ".cfformat.json" ) ) {
			inputFile	= input;
			outputFile	= new java.io.File( input.getParentFile(), ".bxformat.json" );
		} else {
			// It's a directory, look for .cfformat.json
			inputFile	= new java.io.File( directory, ".cfformat.json" );
			outputFile	= new java.io.File( directory, ".bxformat.json" );
		}

		if ( !inputFile.exists() ) {
			err.println( "CFFormat configuration file not found: " + inputFile.getAbsolutePath() );
			return 1;
		}

		if ( outputFile.exists() ) {
			err.println( "BoxLang format configuration already exists: " + outputFile.getAbsolutePath() );
			err.println( "Please remove or rename it before converting." );
			return 1;
		}

		try {
			CFFormatConfigLoader.convertAndWriteBoxFormatFile( inputFile.getAbsolutePath(), outputFile.getAbsolutePath() );
			out.println( "Successfully converted CFFormat configuration!" );
			out.println( "  From: " + inputFile.getAbsolutePath() );
			out.println( "  To:   " + outputFile.getAbsolutePath() );
			return 0;
		} catch ( java.io.IOException e ) {
			err.println( "Error converting configuration: " + e.getMessage() );
			return 1;
		}
	}

	/**
	 * Pretty-prints an AST node using the default formatter configuration.
	 *
	 * @param node the AST node to format
	 *
	 * @return the formatted source
	 */
	public static String prettyPrint( BoxNode node ) {
		return prettyPrint( node, new Config() );
	}

	/**
	 * Pretty-prints an AST node using the provided formatter configuration.
	 *
	 * @param node   the AST node to format
	 * @param config the formatter configuration to apply
	 *
	 * @return the formatted source
	 */
	public static String prettyPrint( BoxNode node, Config config ) {
		BoxSourceType sourceType = config.getSourceType() != null ? config.getSourceType() : resolveSourceType( node );
		if ( ( sourceType == BoxSourceType.BOXTEMPLATE || sourceType == BoxSourceType.CFTEMPLATE ) && !config.getTemplate().getEnabled() ) {
			String sourceText = node.getSourceText();
			if ( sourceText != null ) {
				return sourceText;
			}
		}

		var		doc		= generateDoc( node, config );
		String	output	= printDoc( doc, config );

		if ( config.getInsertFinalNewline() ) {
			output = withSingleFinalNewline( output, config );
		} else if ( config.getCFFormatCompatibility() && !output.endsWith( "\n" ) ) {
			// cfformat always produces a trailing newline; match this behaviour in CF compat mode
			output = output + "\n";
		}
		return output;
	}

	/**
	 * Makes the output end with exactly one line separator: trailing blank lines are removed and a missing final newline is added.
	 * Output with nothing but whitespace becomes empty.
	 *
	 * @param output the printed source
	 * @param config the formatter configuration, which says what a line separator is
	 *
	 * @return the output with a single final newline
	 */
	private static String withSingleFinalNewline( String output, Config config ) {
		int end = output.length();
		while ( end > 0 ) {
			char c = output.charAt( end - 1 );
			if ( c != ' ' && c != '\t' && c != '\r' && c != '\n' ) {
				break;
			}
			end--;
		}
		return end == 0 ? "" : output.substring( 0, end ) + config.lineSeparator();
	}

	/**
	 * Builds the intermediate document model used by the printer for a given AST node.
	 *
	 * @param node   the AST node to convert
	 * @param config the formatter configuration to apply
	 *
	 * @return the generated document tree
	 */
	public static Doc generateDoc( BoxNode node, Config config ) {
		BoxSourceType	sourceType	= config.getSourceType() != null ? config.getSourceType() : resolveSourceType( node );
		Visitor			visitor		= new Visitor( sourceType, config );
		node.accept( visitor );
		var doc = visitor.getRoot();
		doc.condense();
		doc.propagateWillBreak();
		return doc;
	}

	/**
	 * Walk up the node's parent chain to find a root node that carries source type
	 * information. Falls back to BOXSCRIPT when called on a detached sub-node.
	 */
	private static BoxSourceType resolveSourceType( BoxNode node ) {
		BoxNode current = node;
		while ( current != null ) {
			if ( current instanceof BoxScript s )
				return s.getBoxSourceType();
			if ( current instanceof BoxClass c )
				return c.getBoxSourceType();
			if ( current instanceof BoxInterface i )
				return i.getBoxSourceType();
			current = current.getParent();
		}
		return BoxSourceType.BOXSCRIPT;
	}

	/**
	 * Renders a generated document tree into formatted source text.
	 *
	 * @param doc    the document tree to print
	 * @param config the formatter configuration to apply
	 *
	 * @return the formatted source text
	 */
	public static String printDoc( Doc doc, Config config ) {
		var printer = new Printer( config );
		return printer.print( doc );
	}

	/**
	 * Prints the help message for the BoxLang Formatter tool.
	 */
	private static void printHelp( PrintStream out ) {
		out.println( "🎨 BoxLang Formatter - A CLI tool for formatting BoxLang code" );
		out.println();
		out.println( "📋 USAGE:" );
		out.println( "  boxlang format [OPTIONS]  # 🔧 Using OS binary" );
		out.println( "  java -jar boxlang.jar ortus.boxlang.compiler.PrettyPrint [OPTIONS] # 🐍 Using Java JAR" );
		out.println();
		out.println( "⚙️  OPTIONS:" );
		out.println( "  -h, --help                  ❓ Show this help message and exit" );
		out.println( "  -c, --config <PATH>         📄 Path to configuration file (default: .bxformat.json or .cfformat.json)" );
		out.println( "      --source <PATH[,PATH,...]> 📁 Comma-delimited list of source files/directories to format (default: current directory)" );
		out.println( "      --excludes <PATH[,PATH,...]> 🚫 Comma-delimited list of files/directories to skip" );
		out.println( "      --target <PATH>         🎯 Path to target directory or file (default: overwrite source files)" );
		out.println( "      --overwrite <true|false> 📝 Overwrite files (default: true). false prints formatted output to stdout" );
		out.println( "      --check                 🔍 Only check if files need formatting (exit code 1 if changes are needed)" );
		out.println( "      --no-verify             ⚠️  Skip the safety check that re-parses the formatted code and compares it with the original" );
		out.println( "      --initConfig            ⚙️  Create a default .bxformat.json configuration file" );
		out.println( "      --convertConfig         🔄 Convert .cfformat.json to .bxformat.json" );
		out.println();
		out.println( "🧾 CONFIGURATION:" );
		out.println( "  • The formatter looks for configuration files in this order:" );
		out.println( "    1. .bxformat.json (preferred)" );
		out.println( "    2. .cfformat.json (CFFormat compatibility)" );
		out.println( "    3. Default settings" );
		out.println( "  • You can also specify a config file explicitly with -c/--config" );
		out.println( "  • Both .bxformat.json and .cfformat.json formats are supported" );
		out.println();
		out.println( "🔧 SUPPORTED SOURCE FILES:" );
		out.println( "  .cfm  - ColdFusion markup pages" );
		out.println( "  .cfc  - ColdFusion components" );
		out.println( "  .cfs  - ColdFusion script files" );
		out.println( "  .bx   - BoxLang class files" );
		out.println( "  .bxs  - BoxLang script files" );
		out.println( "  .bxm  - BoxLang module files" );
		out.println();
		out.println( "📂 BEHAVIOR:" );
		out.println( "  • Options accept both '--name value' and '--name=value'; unknown options are an error" );
		out.println( "  • A file with syntax errors is reported and never changed; the other files are still processed" );
		out.println( "  • Formatted code is parsed again and compared with the original before it is written; a file whose" );
		out.println( "    formatted code is invalid or means something different is reported and left unchanged" );
		out.println( "  • Files are replaced atomically, so an interrupted run cannot leave a half-written file" );
		out.println( "  • The exit code is 1 if any file failed (or, with --check, needs formatting)" );
		out.println( "  • Directory formatting processes supported files recursively" );
		out.println( "  • Multiple sources can be passed as a comma-delimited list" );
		out.println( "  • Excluded files and directories are removed before formatting begins" );
		out.println( "  • Single file targets are only valid when formatting one source file" );
		out.println( "  • Missing configuration falls back to default formatter settings" );
		out.println();
		out.println( "💡 EXAMPLES:" );
		out.println( "  # 🎨 Format all BoxLang files in the current directory" );
		out.println( "  boxlang format" );
		out.println();
		out.println( "  # 🔍 Check files for formatting needs" );
		out.println( "  boxlang format --check" );
		out.println();
		out.println( "  # 📁 Format multiple directories in one pass" );
		out.println( "  boxlang format --source commands,models,services" );
		out.println();
		out.println( "  # 🚫 Skip generated and vendor directories" );
		out.println( "  boxlang format --source . --excludes generated,vendor" );
		out.println();
		out.println( "  # 📝 Print formatted output to stdout without overwriting files" );
		out.println( "  boxlang format --overwrite false --source /path/to/file.cfc" );
		out.println();
		out.println( "  # 📄 Use a specific config file" );
		out.println( "  boxlang format --config /path/to/.bxformat.json" );
		out.println();
		out.println( "  # 🔄 Convert CFFormat config to BoxLang format" );
		out.println( "  boxlang format --convertConfig" );
		out.println();
		out.println( "📖 More Information:" );
		out.println( "  📖 Documentation: https://boxlang.ortusbooks.com/" );
		out.println( "  💬 Community: https://community.ortussolutions.com/c/boxlang/42" );
		out.println( "  💾 GitHub: https://github.com/ortus-boxlang" );
		out.println();
	}

}
