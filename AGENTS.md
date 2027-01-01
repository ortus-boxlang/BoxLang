# Copilot Instructions for BoxLang

## Project Overview

- **BoxLang** is a dynamic JVM language and runtime, supporting multiple deployment targets (CLI, web, lambda, etc.).
- The main entry point is `ortus.boxlang.runtime.BoxRunner` (see `build.gradle: mainClass`) for the CLI.
- The runtime is modular, allowing for extensible components, functions, and services.
- Core runtime logic is in `src/main/java/ortus/boxlang/runtime/`.
- Language parsing uses ANTLR v4 with **multi-parser capabilities** supporting BoxLang, CFML, SQL, and DocBlock grammars.
- Built-in services (e.g., `ComponentService`, `FunctionService`) are in `runtime/services/` and auto-registered via the `IService` interface.
- Components and functions are extensible via annotations (`@BoxComponent`) and service registration.
- Modules (see `modules/`) can provide BIFs, interceptors, tags, and Java libs, and are loaded with their own classloader.

## Project Structure

### Source Organization (`src/main/`)

- **`antlr/`** - ANTLR v4 grammar definitions for multi-parser support:
  - `BoxGrammar.g4` / `BoxLexer.g4` - BoxLang syntax parser
  - `CFGrammar.g4` / `CFLexer.g4` - CFML compatibility parser
  - `SQLGrammar.g4` / `SQLLexer.g4` - SQL query parser
  - `DocGrammar.g4` / `DocLexer.g4` - Documentation/JavaDoc parser
  - Custom lexer extensions in `compiler/parser/` (e.g., `BoxLexerCustom.java`)

- **`java/ortus/boxlang/compiler/`** - Compilation and transpilation layer:
  - `parser/` - Parser implementations wrapping ANTLR-generated code
  - `ast/` - Abstract Syntax Tree node definitions
  - `asmboxpiler/` - ASM-based bytecode compilation
  - `javaboxpiler/` - Java source code generation
  - `noopboxpiler/` - No-op compiler for interpretation mode

- **`java/ortus/boxlang/runtime/`** - Core runtime implementation:
  - `BoxRuntime.java` / `BoxRunner.java` - Runtime initialization and CLI entry point
  - `bifs/global/{category}/` - Built-In Functions organized by category (system, string, array, etc.)
  - `components/` - Core BoxLang components with `@BoxComponent` annotations
  - `services/` - Runtime services implementing `IService` (auto-registered)
  - `context/` - Execution contexts (ApplicationContext, RequestContext, etc.)
  - `scopes/` - Scope implementations (variables, local, arguments, etc.)
  - `types/` - BoxLang type system (Array, Struct, Query, etc.)
  - `loader/` - ClassLocator and dynamic class loading
  - `interop/` - Java interoperability layer (DynamicObject, proxies)
  - `async/` - Asynchronous execution and threading
  - `jdbc/` - Database connectivity
  - `modules/` - Module system and loading
  - `cli/` - Command-line interface components (REPL, console, utilities)
  - `cache/`, `config/`, `events/`, `interceptors/`, `operators/`, `validation/`, etc.

- **`java/ortus/boxlang/runtime/cli/`** - CLI and REPL infrastructure:
  - `BoxRepl.java` - Interactive Read-Eval-Print-Loop implementation
  - `MiniConsole.java` - Lightweight cross-platform terminal input handler with history, tab completion, and color support
  - `BoxInputStreamReader.java` - Specialized stream reader for minimal byte reading (UTF-8 support, character-by-character input)
  - `CLIUtil.java` - CLI argument parsing utilities (supports --flags, -shorthand, --!negation, --key=value)
  - `ColorPrint.java` - Fluent API for ANSI color printing with method chaining
  - `ISyntaxHighlighter.java` - Interface for syntax highlighting implementations
  - `TabCompletion.java` - Represents a single tab completion suggestion
  - `TabCompletionState.java` - Manages tab completion cycling state
  - `providers/` - Tab completion providers (BIF, Component, extensible)

- **`java/ortus/boxlang/debugger/`** - Debugging support and tools

- **`resources/`** - Configuration files, metadata, and resource templates

### Test Organization (`src/test/`)

- **`java/`** - JUnit 5 test cases mirroring the main source structure
- **`bx/`** - BoxLang-based test files and scripts
- **`resources/`** - Test fixtures and resources

## Code Standards & Formatting

- **Formatter:** All Java code MUST follow the Eclipse formatter configuration in `workbench/ortus-java-style.xml`
  - Import this profile into your IDE (IntelliJ IDEA, Eclipse, VS Code with Java extensions)
  - Tabs for indentation (size: 1 tab = 4 spaces for display)
  - Continuation indentation: 1 tab
  - Max line length: 150 characters
  - Space after commas, colons in specific contexts
  - Javadoc formatting enabled

- **File Headers:** All new Java files MUST include the standard BoxLang header comment found in `workbench/CodeHeader.txt`:

  ```java
  /**
   * [BoxLang]
   *
   * Copyright [2023] [Ortus Solutions, Corp]
   *
   * Licensed under the Apache License, Version 2.0 (the "License");
   * ...
   */
  ```

- **Naming Conventions:**
  - Classes: PascalCase
  - Methods/Variables: camelCase
  - Constants: UPPER_SNAKE_CASE
  - Packages: lowercase dot-separated

- **Javadoc (REQUIRED on everything):** Every Java type (class, interface, enum, record, annotation), enum constant, constructor, method, field and constant MUST have a complete Javadoc comment. This applies to **private and package-private members as well as public ones**, and to test classes, test methods and test helpers. "Complete" means:
  - a summary sentence that ends with a period and says what the member is or does (and why, when that is not obvious from the name);
  - an `@param name description` for **every** parameter, and `@param <T> description` for every type parameter;
  - an `@return description` for every non-void method;
  - an `@throws Type description` for every checked exception a method declares and every unchecked exception it throws on purpose;
  - on an override, either `{@inheritDoc}` (plus anything it adds) or a full comment of its own;
  - on a field or constant, a `/** ... */` comment that says what it holds, and its units, null-ness or thread-safety when that matters;
  - on a test method, what behavior it verifies and, for a regression test, the Jira ticket (for example `BL-2859`) and the failure it guards against.

  Write comments that explain the member, not ones that repeat its name (`/** Gets the name. */` above `getName()` does not count). Keep a comment accurate when you change the code under it.

  Exceptions: the `workbench/CodeHeader.txt` license header (a block comment above `package`), generated code, lambda parameters, local variables, and the implicit default constructor of a test class. Any other constructor, including a private constructor of a utility class, is documented.

  Check before you commit (this reports `no comment`, `no @param`, `no @return` and `no @throws`; fix every one on the lines you added or changed):

  ```bash
  javac -proc:none -Xdoclint:all/private -d /tmp/doclint -sourcepath src/main/java:src/test/java -cp "<runtime classpath>" <the files you changed>
  ```
- **Instance Field Access:** ALWAYS use the `this` prefix when accessing instance fields/properties
  - Use `this.fieldName` instead of just `fieldName`
  - This clearly distinguishes instance fields from local variables and parameters
  - Example: `this.runtime = runtime;` not `runtime = runtime;`
  - Example: `this.config.get(key)` not `config.get(key)`
  - Makes code more readable and prevents ambiguity

## Agent Skills

BoxLang has a collection of domain-specific agent skills located in `.agents/skills/`. These skills contain detailed instructions and best practices for specific development tasks. **Always read the relevant skill file before working in that domain.**

### Core Development Skills

- **`boxlang-core-dev-async-tasks`** — BoxLang asynchronous programming: BoxFuture, AsyncService, executor types, BaseScheduler, ScheduledTask fluent API, scheduling, task lifecycle
- **`boxlang-core-dev-bif-development`** — Creating custom BIFs: @BoxBIF annotation, invoke() method, argument handling, accessing services, member functions, module registration
- **`boxlang-core-dev-component-development`** — Creating custom components (tags): file structure, attribute declarations, body/output handling, registering component paths
- **`boxlang-core-dev-interceptors`** — Creating interceptors: Observer/Intercepting Filter patterns, interceptor pools, BoxLang vs Java interceptors, registration, interception points
- **`boxlang-core-dev-logging`** — BoxLang logging: LoggingService, BoxLangLogger, pre-configured loggers, named loggers, parameterized messages, context-based logging
- **`boxlang-core-dev-performance`** — Performance patterns for core Java code: substring() allocation, startsWith/regionMatches, regex precompiling, Key allocation, StringBuilder, boxing, virtual-thread pinning, JMH and profiling, hot-path review checklist
- **`boxlang-core-dev-module-development`** — Creating modules: ModuleConfig.bx structure, lifecycle methods, metadata, registering interceptors and BIFs, Gradle setup, publishing
- **`boxlang-core-dev-runtime-architecture`** — Understanding internals: BoxRuntime services, IBoxContext hierarchy, scope chain, DynamicObject, type system, parsing pipeline, class loader isolation

### Language & Programming Skills

- **`boxlang-application-descriptor`** — Application.bx behavior: app discovery and nesting, multi-application isolation, lifecycle events, pseudo-constructor settings, session management, mappings/javaSettings resolution
- **`boxlang-async-programming`** — BoxLang async code: BoxFuture, futureNew, asyncRun, asyncAll, asyncAny, asyncAllApply, executors, schedulers, thread components, parallel pipelines, file watchers, distributed locking
- **`boxlang-best-practices`** — BoxLang community best practices for naming, structure, scoping, error handling, performance, and maintainability
- **`boxlang-classes-and-oop`** — BoxLang classes, components, interfaces, inheritance hierarchies, annotations, properties, constructors, OOP design patterns
- **`boxlang-functional-programming`** — BoxLang lambdas, closures, arrow functions, higher-order functions, functional array/struct pipelines (map, filter, reduce, flatMap, groupBy), destructuring, spread syntax
- **`boxlang-language-fundamentals`** — BoxLang syntax, file types, variables, scopes, operators, control flow, exception handling, type system, destructuring, spread syntax

### Runtime & Deployment Skills

- **`boxlang-configuration`** — BoxLang runtime settings via boxlang.json, environment variables, datasources, caches, executors, modules, logging, security, schedulers
- **`boxlang-deployment`** — Deploying BoxLang applications: CommandBox server, Docker containers, AWS Lambda, GitHub Actions CI/CD, BVM, boxlang.json runtime config, Spring Boot integration
- **`boxlang-runtime-aws-lambda`** — Building/deploying BoxLang on AWS Lambda: Lambda.bx structure, handler conventions, environment variables, SAM CLI testing, performance optimization, multi-function routing
- **`boxlang-runtime-chromebook`** — Setting up BoxLang on Chromebook: Linux dev environment, Java 21, BoxLang installation, VS Code with BoxLang extension
- **`boxlang-runtime-cli-scripting`** — BoxLang CLI scripts and classes: command-line arguments, REPL, action commands (compile, cftranspile, featureaudit), runtime context detection, CLI-specific BIFs
- **`boxlang-runtime-commandbox`** — Deploying BoxLang as enterprise Java servlet with CommandBox: server.json configuration, BoxLang modules, SSL, rewrites, CommandBox PRO features
- **`boxlang-runtime-compiled-native-binaries`** — Compiling BoxLang scripts to native executables with MatchBox: --target native flag, cross-compiling, binary size optimization, Native Fusion for Rust BIFs
- **`boxlang-runtime-desktop-electron`** — Building BoxLang desktop apps with Electron and MiniServer: process lifecycle, miniserver.json, runtime/Package.bx packaging, cross-platform constraints
- **`boxlang-runtime-digitalocean-app`** — Deploying BoxLang applications to DigitalOcean App Platform
- **`boxlang-runtime-docker`** — Containerizing BoxLang applications with Docker
- **`boxlang-runtime-esp32`** — Running BoxLang on ESP32 microcontrollers
- **`boxlang-runtime-github-actions`** — CI/CD workflows for BoxLang with GitHub Actions
- **`boxlang-runtime-google-cloud-functions`** — Deploying BoxLang to Google Cloud Functions
- **`boxlang-runtime-jsr-223`** — Using BoxLang as a JSR-223 scripting engine in Java
- **`boxlang-runtime-matchbox`** — MatchBox runtime for BoxLang applications
- **`boxlang-runtime-miniserver`** — BoxLang MiniServer for lightweight web serving
- **`boxlang-runtime-spring-boot`** — Integrating BoxLang with Spring Boot applications
- **`boxlang-runtime-wasm-container`** — Running BoxLang in WebAssembly containers
- **`boxlang-runtime-wasm-in-the-browser`** — Running BoxLang in the browser via WebAssembly

### Data & Storage Skills

- **`boxlang-caching`** — BoxLang caching: cache providers, cachePut/cacheGet BIFs, output caching, cache regions, distributed caching with Redis/Couchbase, TTL policies, distributed locking
- **`boxlang-database-access`** — BoxLang database code: queryExecute, bx:query, datasource configuration, parameterized queries, transactions, stored procedures, query manipulation, SQL injection prevention
- **`boxlang-file-handling`** — File operations in BoxLang: fileRead, fileWrite, fileCopy, fileMove, directoryList, directoryCreate, fileUpload, streaming large files, CSV/JSON processing
- **`boxlang-file-watchers`** — BoxLang filesystem watchers: watcherNew/watcherStart/watcherStop lifecycle BIFs, WatcherInstance APIs, event payload handling, recursive directory monitoring, debounce/throttle tuning
- **`boxlang-zip`** — Working with ZIP archives in BoxLang

### Web & Templating Skills

- **`boxlang-interceptors`** — BoxLang interceptor/event system: creating interceptors, registering announcement points, announce()/announceAsync(), pre/post operation hooks, validation interceptors, security guards
- **`boxlang-java-integration`** — BoxLang/Java integration: createObject, static method calls, type conversion, importing classes, passing closures as functional interfaces, including JARs, JSR-223 scripting
- **`boxlang-modules-and-packages`** — BoxLang modules: box install, boxlang.json module settings, BoxLang+ premium modules (bx-pdf, bx-redis, bx-csv, bx-spreadsheet), CFML compatibility, ORM, mail
- **`boxlang-scheduled-tasks`** — BoxLang scheduled tasks and cron jobs
- **`boxlang-security`** — BoxLang security best practices and implementation
- **`boxlang-templating`** — BoxLang templating engine and view rendering
- **`boxlang-web-development`** — Building web applications with BoxLang

### Migration & Compatibility Skills

- **`boxlang-cfml-migration`** — Migrating from CFML (Adobe ColdFusion/Lucee) to BoxLang: syntax/behavioral differences, bx-compat-cfml module, converting CFML file types, common migration fixes

### Testing & Documentation Skills

- **`boxlang-code-documenter`** — Developer-facing documentation, API references, onboarding guides, consistency audits, DocBox-compatible comments
- **`boxlang-code-reviewer`** — BoxLang code review: quality, correctness, security vulnerabilities, performance, style violations, structured feedback
- **`boxlang-docbox`** — Generating API documentation with DocBox: CLI usage, programmatic configuration, HTML/JSON/UML/CommandBox output, HTML themes, custom strategies
- **`boxlang-testing`** — Testing BoxLang applications: unit tests, integration tests, TestBox BDD framework, mocking, test fixtures

### Expert Skills

- **`code-documenter`** — Producing developer-facing documentation, API references, onboarding guides, consistency audits
- **`code-reviewer`** — Code review focused on correctness, security, maintainability, performance, and test coverage risk
- **`java-expert`** — Modern Java services, libraries, backend systems, API design, concurrency, performance profiling, production hardening
- **`junit-expert`** — JUnit 5 testing: test lifecycle, parameterized tests, test extensions, assertions, parallel execution, test suites
- **`mockito-expert`** — Mockito mocking, stubbing, spying, verification, argument captors, strict stubbing, JUnit 5 integration
- **`ortus-java-coding-standards`** — Ortus coding standards: indentation, spacing, brace placement, naming, alignment, comments, structural conventions
- **`testcontainers-expert`** — Integration tests with real infrastructure: container lifecycle, reusable containers, network configuration, wait strategies

## Key Developer Workflows

- **Development:** Use IntelliJ IDEA or VSCode with the BoxLang extension for code editing and navigation.
- **Build & Test:** Use Gradle for building and testing. The project is structured with a `build.gradle` file in the root directory.
- **Run:** Use the CLI binary (`boxlang`) or run `BoxRunner` directly for scripts/classes.
- **Build:** Use Gradle (`./gradlew build`) to compile, test, and package. The project targets JDK 21.
- **Test:** JUnit 5 is used for tests in `src/test/java/`. Run with `./gradlew test`.
- **Assertions:** Uses Google Truth for assertions in tests.
- **Testing Requirement:** All new features and bug fixes MUST include corresponding tests (JUnit 5 for Java, TestBox for BoxLang).
- **Format:** ALWAYS run `./gradlew spotlessApply` before every commit to auto-format all Java code. Commits that skip this step will fail CI. This is required whenever ANY Java file is changed.
- **Run:** Use the CLI binary (`boxlang`) or run `BoxRunner` directly for scripts/classes.
- **Debug:** The BoxLang VSCode extension provides debugging, code navigation, and language tooling.

## Project Conventions & Patterns

- **Code Formatting:** CRITICAL - All Java code MUST be formatted using `workbench/ortus-java-style.xml`
  - This is the Eclipse formatter profile that defines Ortus coding standards
  - Configure your IDE (IntelliJ IDEA, Eclipse, VS Code) to use this formatter
  - Use tabs (not spaces) for indentation
  - Max line length: 150 characters
  - Non-negotiable for all contributions and changes

- **Performance Patterns:**
  - **Pre-compute hashCode for immutable objects:** If a class is immutable (all fields are final and never change), pre-compute the hashCode in the constructor and store it in a `final int hashCode` field. This avoids repeated computation when the object is used in hash-based collections (HashMap, HashSet, etc.). The `hashCode()` method should simply return this cached field.
    - When: All immutable value objects (classes with only final fields)
    - How: Add `private final int hashCode;` field, create `computeHashCode()` private method using standard pattern (`31 * result + field.hashCode()`), call in constructor
    - Example: See `ortus.boxlang.runtime.types.NameValuePair` for reference implementation
    - Performance rationale: Avoids O(n) hashCode computation on every HashMap/HashSet operation, especially beneficial for objects frequently used as keys

  - **`String.substring()` is not free:** It allocates a new `String` and copies characters. Do not use it just to compare or search, especially in loops or on large inputs.
    - Instead of `s.substring( n ).startsWith( p )` use `s.startsWith( p, n )`
    - Instead of `s.substring( a, b ).equals( p )` use `s.regionMatches( a, p, 0, p.length() )`
    - Instead of `s.substring( n ).indexOf( x )` use `s.indexOf( x, n )`
    - Instead of `s.substring( i, i + 1 )` use `s.charAt( i )`
  - **Avoid `Key.of()` in hot paths:** It allocates a new `Key` per call. Use `Key.xxx` constants or `static final Key` fields.
  - **Precompile regex:** Do not call `split()`, `replaceAll()`, or `matches()` with a regex per invocation. Use a `static final Pattern`.
  - **Avoid repeated case conversion and string concatenation in loops:** Hoist `toLowerCase()` out of loops and use a presized `StringBuilder`.
  - **Measure first:** Use JMH or a profiler before optimizing. See the `boxlang-core-dev-performance` skill for details.

- **Services:** Implement `IService` and register in `BoxRuntime` for global services.
- **Components:** Annotate with `@BoxComponent` and place in `runtime/components/` for auto-discovery.
- **Functions (BIFs):** Register via `FunctionService` and use `BIFDescriptor`/`BoxBIF` patterns.
  - BIFs are organized under `src/main/java/ortus/boxlang/runtime/bifs/global/` by category (e.g., `system/`, `java/`, `string/`, etc.)
  - Each BIF extends `BIF` class and is annotated with `@BoxBIF`
  - Constructor declares arguments using `Argument[]` array
  - Main logic goes in `_invoke(IBoxContext context, ArgumentsScope arguments)` method
  - Use Javadoc with `@argument.*` tags to document each parameter
- **Modules:** Each module has a `ModuleConfig.bx` and `box.json` for metadata/configuration.
- **Configuration:** Runtime config is loaded via CLI flags or config files (see `BoxRunner` docs).
- **Testing Modules:** Example: `modules/bx-derby` is used for DB testing in CI.
- **New Files**: Must have the workbench header comment at the top of the file (see `workbench/CodeHeader.txt`).
- **Documentation:** Every member needs a complete Javadoc comment, private ones included (see the Javadoc rule under Code Standards & Formatting). Use inline comments for complex logic on top of that, not instead of it.
- **Error Handling:** Use `BoxRuntimeException` for runtime errors, and `BoxParseException` for parsing errors.

## Integration Points

- **ANTLR Multi-Parser Architecture:** BoxLang uses ANTLR v4 with multiple grammar parsers for different syntaxes:
  - **BoxParser** - Native BoxLang syntax (primary)
  - **CFParser** - CFML/ColdFusion compatibility mode
  - **SQLParser** - SQL query parsing for query manipulation
  - **DocParser** - JavaDoc-style documentation parsing
  - All parsers share common infrastructure via `AbstractParser` and custom lexer extensions
  - Parser selection is automatic based on file extension and source type detection
  - Generated parsers are in `build/generated-src/antlr/` and extended in `compiler/parser/`

- **Java Interop:** 100% Java interop; Java classes can be used directly in BoxLang code.
  - Use `createObject("java", "fully.qualified.ClassName")` to load Java classes
  - Use `createDynamicProxy()` to create Java interface proxies from BoxLang classes
  - Custom ClassLoaders can be provided to both `createObject()` and `createDynamicProxy()` for advanced class loading scenarios
  - The `classLoader` argument defaults to the request class loader if not specified

- **ServiceLoader:** Used for dynamic service/component/function discovery via Java's ServiceLoader mechanism.

- **VSCode Extension:** See [marketplace](https://marketplace.visualstudio.com/items?itemName=ortus-solutions.vscode-boxlang) for IDE integration.

## Outbound HTTP Must Go Through `HttpService`

**Never open a raw connection to make an HTTP or HTTPS request from runtime code.** This is a hard
rule, not a preference.

Runtime code must never use:

- `new URL(...).openConnection()`, `HttpURLConnection`, `HttpsURLConnection`
- `new Socket(...)`, `SSLSocketFactory` used directly to speak HTTP
- a JDK `HttpClient.newHttpClient()` / `HttpClient.newBuilder()` built outside the service

All of those consult **only the JVM-wide default** trust configuration. They do not see the BoxLang
trust store, so a certificate a user installed with `sslCertificateInstall()` — or that was imported
from `importCertsFromHosts` — is silently **not** trusted for that request. On a network with an internal
CA or a TLS-inspecting appliance, that shows up as a bare handshake failure on one code path while the
rest of the runtime works, which is a miserable bug to track down. Raw connections also bypass proxy
configuration, redirect handling, timeouts, the client cache and HTTP event logging.

Always get a client from the service, which injects the SSL context built from the trust store:

```java
BoxHttpClient httpClient = runtime.getHttpService().getOrBuildClient(
    "HTTP/1.1",                              // or "HTTP/2"
    true,                                    // follow redirects
    BoxHttpClient.DEFAULT_CONNECTION_TIMEOUT,
    null, null, null, null,                  // no proxy
    null, null                               // no client certificate
);

IStruct result = ( IStruct ) httpClient
    .newRequest( url, context )
    .get()                                   // .post(), .head(), .method( "PUT" ), ...
    .timeout( BoxHttpClient.DEFAULT_READ_TIMEOUT )
    .send();
```

When no `IBoxContext` is at hand, use `BoxRuntime.getInstance().getRuntimeContext()`.

Reading the response: the result is a struct keyed by `Key.statusCode`, `Key.statusText`,
`Key.fileContent` (the body), `Key.mimetype`, and `Key.responseHeader`, whose values are read with
`HttpResponseHelper.extractFirstHeaderByName( result.getAsStruct( Key.responseHeader ), Key.contentType )`.
To make a failure loud, check `Key.statusCode` for a 4xx/5xx value yourself, or use the request's
`throwOnError` behaviour.

**In review: a raw connection for an HTTP(S) request is a defect.** Both of the following were real bugs
of exactly this kind, and both broke trust for internal hosts under `setJVMDefaultSSLContext=false`:

- the WSDL document fetch in `net/soap/WsdlParser.java` (now on `HttpService`)
- the remote content-type `HEAD` request in `util/FileSystemUtil.getRemoteFileContentType()` (now on `HttpService`)

See [docs/ssl-trust-store.md](docs/ssl-trust-store.md) for the trust model itself: the supplied store,
the managed store, the JVM default and the OS store, and which of them BoxLang writes.

## CLI and REPL Architecture

BoxLang includes a sophisticated command-line interface (CLI) and Read-Eval-Print-Loop (REPL) implementation for interactive development.

### Core CLI Components

- **`BoxRepl`** - Main REPL implementation providing interactive code execution
  - Multi-line input support with automatic brace balancing
  - Magic commands (`:history`, `:clear`, `:dark`, `:light`)
  - History shortcuts (`!!` for last command, `!n` for command n)
  - Syntax highlighting integration
  - Color theme support (dark/light palettes)

- **`MiniConsole`** - Zero-dependency terminal input handler
  - Cross-platform support (Windows, macOS, Linux)
  - Arrow key navigation through command history
  - Tab completion with provider-based extensibility
  - SHIFT+TAB for backward cycling through completions
  - Control sequences (Ctrl+C, Ctrl+D, Ctrl+L for clear)
  - 256-color ANSI support via `CODES` enum
  - UTF-8 and multi-byte character support
  - Automatic history management (no duplicates, configurable max size)

- **`BoxInputStreamReader`** - Specialized input stream reader
  - Minimal byte reading (only reads what's needed for character decoding)
  - Proper UTF-8 and charset support
  - Non-blocking ready checks
  - Essential for character-by-character terminal input without read-ahead buffering

- **`CLIUtil`** - Command-line argument parsing
  - Supports `--long-option` and `-short` flags
  - Value assignment with `--key=value` or `-k=value`
  - Boolean negation with `--!flag` or `--no-flag`
  - Quoted value support (`--path="/some/path"`)
  - Returns structured data: `{ options: {}, positionals: [] }`

- **`ColorPrint`** - Fluent API for colored output
  - Method chaining: `ColorPrint.red().bold().println("Error!")`
  - Named colors (red, green, blue, yellow, magenta, cyan, white, black)
  - Bright color variants (brightRed, brightGreen, etc.)
  - ANSI 256-color support by code number
  - Styles: bold, italic, underline, dim, strikethrough
  - Background colors
  - Convenient static methods: `printError()`, `printSuccess()`, `printWarning()`, `printInfo()`, `printDebug()`

### Tab Completion System

Extensible tab completion via provider pattern:

- **`ITabProvider`** - Interface for completion providers
  - `canProvideCompletions(input, cursorPosition)` - determines if provider handles this context
  - `getCompletions(input, cursorPosition)` - returns list of `TabCompletion` objects
  - `getPriority()` - for provider ordering (higher = higher priority)

- **`AbstractTabProvider`** - Base class with common utilities
  - Word boundary detection
  - Character classification for completion contexts
  - Completion sorting and formatting

- **Built-in Providers:**
  - `BifTabProvider` - Completes Built-In Function names
  - `ComponentTabProvider` - Completes `bx:` component names

- **`TabCompletion`** - Represents a single suggestion
  - `text` - the text to insert
  - `displayText` - what to show in menu (can include ANSI colors)
  - `description` - optional documentation string
  - `replaceStart`/`replaceEnd` - precise replacement boundaries

- **`TabCompletionState`** - Manages completion cycling
  - Tracks original input, current selection index
  - Handles forward (TAB) and backward (SHIFT+TAB) cycling
  - Preview of selected completion in input line

### REPL Features

- **Multi-line Input:** Automatic detection of unbalanced braces
  - Prompt changes to `...` for continuation lines
  - Executes when braces are balanced

- **Command History:**
  - UP/DOWN arrows navigate history
  - `!!` repeats last command
  - `!n` repeats command number n
  - `:history` shows all command history

- **Magic Commands:**
  - `:clear` - clears console screen
  - `:dark` - switches to dark color theme
  - `:light` - switches to light color theme
  - `:history` - displays command history

- **Input Controls:**
  - ENTER - executes line (or accepts selected completion)
  - BACKSPACE - deletes character
  - TAB - cycles forward through completions
  - SHIFT+TAB - cycles backward through completions
  - Ctrl+C - exits REPL
  - Ctrl+D - clears current line (or exits on empty line)
  - Ctrl+L - clears screen

### Terminal Compatibility

- **Cross-Platform Input Handling:**
  - Uses `BoxInputStreamReader` for all platforms
  - Handles CSI escape sequences (ESC[...): arrow keys, shift+tab
  - Handles SS3 escape sequences (ESC O...): function keys
  - Proper UTF-8 decoding for international characters

- **ANSI Color Support:**
  - Full 256-color palette via `MiniConsole.CODES` enum
  - Graceful degradation on terminals without color support
  - Helper methods for common formatting patterns

### Development Guidelines

- **Extending Tab Completion:**
  1. Implement `ITabProvider` or extend `AbstractTabProvider`
  2. Register with `console.registerTabProvider(yourProvider)`
  3. Providers checked in priority order
  4. Return empty list if no completions available

- **Adding REPL Magic Commands:**
  1. Check for command prefix in `BoxRepl.start()` method
  2. Add handling before the execution block
  3. Use `continue` to skip normal execution
  4. Update help text/banner as needed

- **Custom Syntax Highlighting:**
  1. Implement `ISyntaxHighlighter` interface
  2. Apply ANSI codes in `highlight()` method
  3. Pass to `MiniConsole` constructor
  4. Called automatically during input redraw

## Logging in BoxLang

BoxLang uses a centralized logging system built on top of **Logback** (SLF4J implementation). All core runtime logging MUST go through the `LoggingService` and use `BoxLangLogger` instances.

### Core Logging Architecture

- **`LoggingService`** (`ortus.boxlang.runtime.logging.LoggingService`) - Centralized logging service managing all loggers
  - Singleton service accessible via `LoggingService.getInstance()`
  - Manages logger creation, configuration, and lifecycle
  - Provides pre-configured common loggers for runtime components
  - Supports named loggers, file-based loggers, and custom destinations

- **`BoxLangLogger`** (`ortus.boxlang.runtime.logging.BoxLangLogger`) - Wrapper around SLF4J Logger
  - Implements SLF4J `LocationAwareLogger` interface
  - Provides standard logging methods: `trace()`, `debug()`, `info()`, `warn()`, `error()`
  - Supports parameterized messages for performance
  - Can be configured with custom appenders and log levels

### Getting a Logger

**CRITICAL:** Never use `System.out.println()` or create SLF4J loggers directly in core runtime code. Always obtain loggers through the `LoggingService`.

#### Pre-configured Common Loggers

The `LoggingService` provides pre-loaded loggers for common runtime components:

```java
// Access via LoggingService singleton
LoggingService loggingService = LoggingService.getInstance();

// Common loggers (already initialized and ready to use)
BoxLangLogger logger = loggingService.APPLICATION_LOGGER;   // Application-level events
BoxLangLogger logger = loggingService.ASYNC_LOGGER;         // Async operations
BoxLangLogger logger = loggingService.CACHE_LOGGER;         // Cache operations
BoxLangLogger logger = loggingService.EXCEPTION_LOGGER;     // Exception tracking
BoxLangLogger logger = loggingService.DATASOURCE_LOGGER;    // Database operations
BoxLangLogger logger = loggingService.MODULES_LOGGER;       // Module loading/lifecycle
BoxLangLogger logger = loggingService.RUNTIME_LOGGER;       // Core runtime events
BoxLangLogger logger = loggingService.SCHEDULER_LOGGER;     // Scheduled tasks
```

#### Creating Custom/Named Loggers

For component-specific or feature-specific logging:

```java
LoggingService loggingService = LoggingService.getInstance();

// Get or create a named logger (logs to logs/myfeature.log)
BoxLangLogger logger = loggingService.getLogger( "myfeature" );

// Get logger with specific file path (relative to logs directory)
BoxLangLogger logger = loggingService.getLogger( "subsystem/component.log" );

// Get logger with absolute path
BoxLangLogger logger = loggingService.getLogger( "/var/log/boxlang/custom.log" );
```

The `getLogger()` method:

- Automatically appends `.log` extension if not present
- Creates the logger if it doesn't exist (lazy initialization)
- Caches loggers for reuse (case-insensitive)
- Supports relative paths (relative to configured logs directory) or absolute paths

#### Accessing Logger from Context

Many BoxLang components have direct access to loggers via their context:

```java
// From any IBoxContext
BoxLangLogger logger = context.getLogger();

// From BaseInterceptor
BoxLangLogger logger = this.getLogger();

// From BaseScheduler
BoxLangLogger logger = this.getLogger();

// From BoxExecutor
BoxLangLogger logger = this.getLogger();
```

### Logging Best Practices

1. **Use appropriate log levels:**

   ```java
   logger.trace( "Entering method with params: {}", params );      // Very detailed tracing
   logger.debug( "Processing {} items", items.size() );            // Debug information
   logger.info( "Server started on port {}", port );               // Important events
   logger.warn( "Cache size exceeded threshold: {}", size );       // Warning conditions
   logger.error( "Failed to connect to database: {}", e.getMessage() ); // Errors
   ```

2. **Use parameterized messages for performance:**

   ```java
   // GOOD - message only constructed if logging level is enabled
   logger.debug( "User {} logged in from {}", username, ipAddress );

   // BAD - string concatenation happens even if debug is disabled
   logger.debug( "User " + username + " logged in from " + ipAddress );
   ```

3. **Include exceptions when logging errors:**

   ```java
   try {
       // ... some operation
   } catch ( Exception e ) {
       logger.error( "Failed to process request", e );  // Includes full stack trace
   }
   ```

4. **Choose the right logger:**
   - Use common loggers (`RUNTIME_LOGGER`, `CACHE_LOGGER`, etc.) for standard components
   - Create named loggers for new features or subsystems
   - Use component-specific loggers for isolation and easier filtering

5. **Log at appropriate points:**
   - Service/component initialization and shutdown
   - Important state changes
   - Error conditions and exceptions
   - Performance-critical operations (at debug level)
   - Configuration changes

### Log Configuration

Logging is configured via `boxlang.json`:

```json
{
  "logging": {
    "logsDirectory": "./logs",
    "level": "INFO",
    "loggers": {
      "scheduler": { "level": "DEBUG", "async": true },
      "cache": { "level": "WARN", "appenders": ["FILE", "CONSOLE"] }
    }
  }
}
```

### Common Logging Patterns

**Service initialization:**

```java
public class MyService implements IService {
    private BoxLangLogger logger;

    @Override
    public void onStartup( BoxRuntime runtime ) {
        this.logger = LoggingService.getInstance().getLogger( "myservice" );
        logger.info( "MyService starting up..." );
    }
}
```

**Component with logging:**

```java
@BoxComponent
public class MyComponent {
    private static final BoxLangLogger logger =
        LoggingService.getInstance().getLogger( "components.mycomponent" );

    public void execute() {
        logger.debug( "Executing component logic" );
        try {
            // ... component logic
        } catch ( Exception e ) {
            logger.error( "Component execution failed", e );
            throw new BoxRuntimeException( "Execution error", e );
        }
    }
}
```

**Context-aware logging:**

```java
public void processRequest( IBoxContext context ) {
    BoxLangLogger logger = context.getLogger();
    logger.info( "Processing request for application: {}",
                 context.getApplicationName() );
}
```

### Avoid These Common Mistakes

- ❌ Don't use `System.out.println()` or `System.err.println()` in core runtime code
- ❌ Don't create SLF4J `Logger` instances directly (use `LoggingService`)
- ❌ Don't concatenate strings in log messages (use parameterized messages)
- ❌ Don't log sensitive data (passwords, tokens, PII) unless in trace mode
- ❌ Don't over-log in hot code paths (use appropriate levels)

## Set Type

BoxLang ships a first-class `Set` type (Java class: `ortus.boxlang.runtime.types.BoxSet`)
that wraps `java.util.Set` and supports three backing variants:

- `DEFAULT` — `HashSet`, fastest, no ordering
- `LINKED` — `LinkedHashSet`, preserves insertion order
- `SORTED` — `TreeSet` ordered via `Compare.invoke`

### Creating a Set

```
// BIF construction
s = setNew();                                  // empty default (hash)
s = setNew( type="linked", values=[1,2,3] );   // ordered, deduped
s = setOf( 1, 2, 2, 3 );                       // varargs, deduped

// Literal syntax (soft-keyword "set", parser-gated)
s = set{ 1, 2, 3 };                            // default (hash)
s = set{};                                     // empty

// From an Array
s = [1, 2, 3].toSet();
s = [1, 2, 3].toSet( "linked" );

// castAs is strict (must already be a Set); use .toSet() for arrays.
s = anotherSet castAs "Set";
```

### Member functions

Rich superset of Java + CF + array-style:

- Mutation: `.add(x)` (alias `.append(x)`), `.addAll(coll)`, `.remove(x)` (alias `.delete(x)`),
  `.removeAll(coll)`, `.retainAll(coll)`, `.clear()`
- Query: `.contains(x)` (alias `.has(x)`), `.containsAll(coll)`, `.size()` (aliases `.len()`,
  `.length()`), `.isEmpty()`, `.equals(other)`, `.isSubsetOf(other)`, `.isSupersetOf(other)`,
  `.isDisjointFrom(other)`
- Algebra: `.union(other)`, `.intersection(other)`, `.difference(other)`,
  `.symmetricDifference(other)`
- Functional: `.each(cb)`, `.map(cb)`, `.filter(cb)`, `.reject(cb)`, `.reduce(cb,init)`,
  `.every(cb)`, `.some(cb)` (alias `.any`), `.none(cb)`, `.find(cb)`
- Conversion: `.toArray()`, `.toList(delim)`

### Operators

Set algebra is also exposed via overloaded operators:

```
union     = a + b      // setUnion
diff      = a - b      // setDifference
intersect = a * b      // setIntersection
symdiff   = a ^ b      // setSymmetricDifference
```

The right-hand operand is accepted "loose" (Array, list-delimited string, Range, etc.)
when either operand is a Set.

### Java interop

A `java.util.Set` passed to a Set-typed BIF argument is **wrapped** (not copied) so that
mutations propagate back to the underlying Java object — same contract as `Array`
wrapping a Java `List`.

### Pattern for new Set BIFs

```java
@BoxBIF
@BoxMember( type = BoxLangType.SET )
public class SetSomething extends BIF {
    public SetSomething() {
        declaredArguments = new Argument[] {
            new Argument( true, Argument.MODIFIABLE_SET, Key.set ),   // for mutators
            new Argument( true, Argument.ANY, Key.value )
        };
    }
    public Object _invoke( IBoxContext context, ArgumentsScope arguments ) {
        BoxSet set = arguments.getAsSet( Key.set );
        // ... operate on set ...
        return set;
    }
}
```

The member function name is auto-derived from the class name by stripping the `Set`
prefix (`SetAdd` → `add`). Add explicit `name=` aliases for CF-compat names
(`has`, `delete`) and for class names that contain the type prefix twice
(e.g. `SetIsSubsetOf` needs `name="isSubsetOf"` because the auto-strip would mangle
both occurrences of "set" / "subset").

## Examples

- To add a new component: create a class in `runtime/components/`, annotate with `@BoxComponent`, and implement logic.
- To add a new service: implement `IService`, place in `runtime/services/`, and register in `BoxRuntime`.
- To add a new BIF: create a class in `runtime/bifs/global/{category}/`, annotate with `@BoxBIF`, extend `BIF`, and implement `_invoke()`.
  - Example: `CreateObject` BIF demonstrates optional arguments, ClassLoader support, and static helper methods
  - Example: `CreateDynamicProxy` BIF shows how to accept and use custom ClassLoaders for Java interop
- To add a module: create a folder in `modules/` with `ModuleConfig.bx` and `box.json`.
- To add arguments to existing BIFs:
  - Add to `declaredArguments` array in constructor
  - Extract the argument in `_invoke()` using `arguments.get()`, `arguments.getAsString()`, etc.
  - Use `arguments.getAsAttempt(Key, Class)` for optional type-safe conversions with defaults via `.orElse()`
  - Document with `@argument.{name}` Javadoc tags
- For Java interop BIFs:
  - Import `RequestBoxContext` and use `context.getParentOfType(RequestBoxContext.class).getRequestClassLoader()` for default ClassLoader
  - Use `DynamicObject.of(Class<?>, IBoxContext)` to wrap Java classes for BoxLang use
  - Use `ClassLocator.load()` for standard class loading or `loadFromClassPaths()` for custom paths

## References

- [README.md](../../README.md) for high-level project info
- [BoxLang Docs](https://boxlang.ortusbooks.com/) for language and runtime details

---
If any conventions or workflows are unclear, please ask for clarification or examples from the codebase.
