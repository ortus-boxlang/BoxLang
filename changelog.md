# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

* * *

## [Unreleased]

- [BL-2885](https://ortussolutions.atlassian.net/browse/BL-2885) `hash()` gains an `isFile` argument: `hash( input = path, algorithm = "SHA-256", isFile = true )` hashes the file at `path`, reading it in 64 KB chunks so memory stays flat for a file of any size (a multi-GB disk image no longer has to go through `fileReadBinary()`). `encoding` is ignored, `quick` is not allowed, and a missing path or a folder throws. `Hash40` and `numIterations` work with it. Fixed: `EncryptionUtil.checksum( path, algorithm )` ignored `algorithm` and always returned MD5. MatchBox gets the same argument in BL-2886
- [BL-2883](https://ortussolutions.atlassian.net/browse/BL-2883) New `signatureCreate()` and `signatureVerify()` BIFs sign data and check signatures with the keys `generateKeyPair()` makes. `signatureCreate( data, privateKey, [algorithm], [encoding] )` returns the signature as binary (default), `base64` or `hex`; `signatureVerify( data, signature, publicKey, [algorithm] )` returns `true` or `false`. Ed25519 (default) and Ed448 are supported. Keys are PEM or Base64 DER (the `privatePem`/`privateKey` and `publicPem`/`publicKey` values), so OpenSSL key files work as they are, and signatures match `openssl pkeyutl -sign -rawin` byte for byte. Data is a string (its UTF-8 bytes) or binary; a signature is binary, hex or Base64. A wrong, changed or malformed signature returns `false`; a key that cannot be read throws `InvalidKey`, an unsupported algorithm `UnsupportedAlgorithm`, and an unknown encoding `InvalidArgument`. MatchBox gets the same functions in BL-2884, so one script runs on both
- [BL-2866](https://ortussolutions.atlassian.net/browse/BL-2866) New `socketNew()` BIF: one fluent socket API for Unix domain, TCP and UDP sockets, with TLS for TCP. `socketNew( type, [options] )` (or `socketNew( { type, ...options } )`) returns an unopened socket whose setup methods chain: `socketNew( "unix" ).bind( path ).mode( "0600" ).listen()` is a server, `socketNew( "tcp" ).connect( host, port )` a client. Methods: `bind`, `listen`, `connect`, `accept`, `readLine`, `read`, `write`, `writeLine`, `flush`, `send`, `receive` (UDP), `startTls`, `timeout`, `mode`, `isOpen`, `isConnected`, `isListening`, `isEncrypted`, `type`, `address`, `remoteAddress` and `close`. A blocking call blocks only its own thread, `close()` from another thread ends a blocked call, and timeouts throw `BoxSocketTimeoutException` (every other failure is a `BoxSocketException`). The `tls` option is `true` (verify against the default trust store) or a struct: `verify`, `trust` (extra CA certificates, PEM), `clientCert` and `clientCertPassword` (a PKCS12 identity, the same names `bx:http` uses), `serverName` and `clientAuth: "required"`. `startTls()` upgrades a connected TCP socket in place for protocols such as SMTP and IMAP. MatchBox implements the same API, and both run the same conformance scripts Sockets take handlers: `listen( fn )` and `onAccept()` give each client to a function, and `onOpen()`, `onClose()`, `onError()`, `onLine()`, `onData()` and `onDatagram()` run on a thread of their own. They log to the new `socket` logger (`socket.log`).
- [BL-2859](https://ortussolutions.atlassian.net/browse/BL-2859) `boxlang format` no longer deletes comments, rewrites files that do not parse, or alters template content. Found by formatting a 440 file application and the ColdBox, TestBox and cborm sources (1,223 files) and checking that the ordered words, numbers and comment text survive, not only the AST. Comments were deleted at the end of a `switch`, inside arrow functions passed as named arguments, before the first operand or after the last operand of a multi-line condition, before `#expr#` output in templates, and before or inside CFML tag components (license headers); a comment between `=` and a value moved on every pass. `<pre>` and `<textarea>` content is kept as written, whitespace between an expression and a tag is kept, multi-line template comments no longer drift, and formatting is idempotent. The CLI no longer formats a file that fails to parse (the file is reported and left alone), accepts `--flag=value` as well as `--flag value` and rejects unknown options (`--overwrite=false` used to be ignored and overwrote the file), keeps going after a failing file and prints a summary, writes files atomically, and re-parses and compares the AST of every formatted file before writing it (`--no-verify` turns this off). New `insertFinalNewline` option (default `false`). Lexer: a variable named like an operator word can be declared, `var gt = 1`, `final lt = 2` and `for ( var is in data )` (they were read as `var` compared with `gt`).
- [BL-2780](https://ortussolutions.atlassian.net/browse/BL-2780) `boxlang format` no longer changes what code does. Brings the fixes from PR #690 (merged into a branch that never reached `development`) onto the current formatter, alongside the BL-2840 changes. **Code changes the formatter no longer makes:** `static`, `final` and `abstract` dropped from functions; `final class {}` printed as `class final {`; a `;` inside a single-expression lambda (`( item ) -> item.id;`); a boolean or number class or component attribute (`component output=true`) printed as `"#true#"`; spread lost (`[ ...a ]` became `[ a ]`) and a struct spread (`{ ...a }`) crashing the formatter; destructuring patterns lost; `<cfargument>`, `<cfimport>` and closing tags dropped from tag components and empty `<cffunction>`s self-closed; a body-less custom tag self-closed (which runs it twice); `thread ... {}` printed as `thread ...;`; `<cfwhile condition>` printed as an interpolation; text such as `param x = y` inside a multi-line string or comment rewritten. **Stable output:** argument, parameter, array, struct and statement widths are measured as printed rather than from the source, so a second pass no longer breaks them differently. New `RoundTripTest` checks that formatted code parses back to the same AST and that a second pass changes nothing
- BoxLang template component attribute names can now start with `@` or `:` and contain `.`, so Alpine and Vue style attributes such as `@click="go"`, `:rows="items"` and `x-on:keydown.enter="submit"` parse in `<bx:...>` tags. Previously the lexer rejected `@` and a leading `:` with a token recognition error

## [1.20.1] - 2026-12-08

## [1.20.0] - 2026-12-04

- [BL-2841](https://ortussolutions.atlassian.net/browse/BL-2841) Retry for the `bx:http` component and the `http()` BIF. `withRetry( 3 )` retries a request up to 3 times, and `withRetry( { times, delay, on, backoff, maxDelay, when, onRetry } )` sets every option in one struct. Both mix with `withRetryDelay()`, `withRetryOn()`, `withRetryBackoff()`, `withRetryMaxDelay()`, `withRetryWhen()` and `onRetry()`, and the last call wins per setting. The component has the matching `retry`, `retryDelay`, `retryOn`, `retryBackoff`, `retryMaxDelay`, `retryWhen` and `onRetry` attributes. By default a request is retried on 408, 429, 502, 503 and 504 (timeouts are reported as 408 and connection failures as 502), waiting 1 second, with `fixed` or `exponential` backoff capped by `maxDelay` (60 seconds). A `Retry-After` header (seconds or an HTTP date) sets the wait, and if it is longer than `maxDelay` retrying stops and that response is returned. `retryWhen( httpResult )` can retry on other conditions. `onError`, `onComplete` and `throwOnError` apply to the final result only, the result has a `retryCount` key, and a streaming request is not retried once a chunk callback has fired. Retry is off unless a retry count is set
- [BL-2820](https://ortussolutions.atlassian.net/browse/BL-2820) Symbolic link support. New BIFs `fileCreateSymlink( link, target, overwrite )`, `fileIsSymlink( path )` and `fileReadSymlink( path, resolve )`. `fileInfo()` and `getFileInfo()` return `isLink` and `linkTarget`, and the `directoryList()` query has `isLink` and `linkTarget` columns. `directoryList()`, `directoryCopy()` and `directoryDelete()` (and `bx:directory`) gain a `followLinks` argument that defaults to false. **Behavior change:** `directoryDelete( path, true )` no longer follows symbolic links, so it no longer empties the folders they point to (a link is removed as a link). `directoryCopy()` now copies links as links instead of copying their content or creating an empty folder
- Scheduled tasks can now run once across a cluster of BoxLang servers instead of on every server. A task that opts in (`cluster: true`, or `onOneServer()`) coordinates through a cache backed by a store every node can see, so a scheduled run normally happens on one node, work is spread across the nodes, and a node that goes down has its work picked up by the others. **Coordination is best effort, not a hard guarantee:** the cache offers no atomic create, so a contender paused between reading and writing its claim can overwrite a claim another node has already started. In that narrow window an occurrence can run twice. Duplicate detection reports it, but it cannot undo the side effects, so **clustered jobs should be idempotent**. New top-level `cluster` block in `boxlang.json` (`enabled`, `nodeId`, `name`, `cacheName`, `heartbeatSeconds`); whether this node is in a cluster is separate from whether tasks cluster, so `scheduler.clusterTasks` (default true) is the deployment default a task with no `cluster` flag inherits - set it to false on a clustered node to keep every task local unless it opts in - and `scheduler.clusterMode` selects `eager` (first writer wins) or `balanced` (busier nodes wait longer, ranked by a rolling task-seconds window). Clustered tasks whose period is too short to complete a claim are rejected at startup with an actionable message rather than running late or twice. Each occurrence gets its own cache record, so one occurrence can never overwrite another's claim. A run ended by its own node's shutdown is recorded `interrupted`; a run whose node disappeared is reported `abandoned` by a peer. Every node keeps a full track record of every clustered run in its `scheduler.log`, with a peer-observation thread reporting started and terminal states for all nodes. **Breaking:** a task marked as clustered now refuses to start when clustering is not enabled on that node, instead of silently running on every node; `scheduler.cacheName` is deprecated but still honoured as an upgrade bridge (the old `"default"` value is ignored so upgrading does not switch clustering on)
- [BL-2809](https://ortussolutions.atlassian.net/browse/BL-2809) `systemExecute()` gains three optional arguments for interactive CLI jobs. `onLine( line, stream )` is called on the calling thread as each output line arrives, before the process exits, with `stream` set to `"stdout"` or `"stderr"`, and output is still captured in the result. `isCancelled()` is polled while the process runs and, when it returns true, terminates the process tree and returns the output captured so far with `cancelled = true` (and `terminated = true`), distinct from a timeout. `mergeErrors = true` folds stderr into stdout for a single live log. Streams are read character by character so a line that stalls before its newline is still captured. The result struct gains a `cancelled` key. Existing calls behave the same when the new arguments are omitted
- [BL-2808](https://ortussolutions.atlassian.net/browse/BL-2808) `Struct.putIfAbsent` is now atomic and follows the `Map` contract: it returns the existing value when the key is present (it used to return `null`) and `null` only when the key was absent. Change listeners fire only for the call that inserts. `structInsert( struct, key, value, false )` now claims the key atomically, so concurrent callers can no longer both succeed. Adds `IStruct.tryPutIfAbsent`, and `StructMapWrapper.putIfAbsent` now returns the existing value too
- [BL-2717](https://ortussolutions.atlassian.net/browse/BL-2717) Queries with more than 1,048,576 rows no longer lose rows or throw a NullPointerException when read. `ChunkedArrayList.trimToSize()` released top-level chunks that still held live rows once a list had grown past its first layer of chunks, which chunked query storage reaches at 1,048,576 rows with the default chunk size
- Cron scheduled tasks no longer silently skip a day when a tick runs late, e.g. when it is queued behind other tasks on a saturated scheduler executor. A tick now fires if a cron time was due since the previous check, runs late rather than never, and logs a warning (with a thread-count hint when the executor is saturated). Scheduled task constraints (weekdays, day of the week or month, first/last business day, time windows, start/end dates) are now judged against the time a tick was due, so a late tick is not skipped by crossing midnight. Scheduler executors are now sized from the `threads` of the executor named by `scheduler.executor` in `boxlang.json` (they were always 10), and the documented `threads` property of `executors` entries is now honored. Also fixes `exclude` replacing the cron gate on `bx:schedule` tasks that set both `cronTime` and `exclude`
- [BL-2840](https://ortussolutions.atlassian.net/browse/BL-2840) `boxlang format` fixes, found by formatting a real module (cborm) with its cfformat rules converted by `--convertConfig`. **Code changes the formatter no longer makes:** a variable as a script component attribute (`transaction datasource=dsn`) was written as the string `"dsn"`; a quoted named-argument key that is not an identifier (`"strategy-outputDir" = x`) lost its quotes and no longer compiled; a CF script component such as `setting` became `cfsetting`, which the next pass split into two statements; a comment before `else` moved after it and the next pass read an empty `else`; comments inside call arguments, closures passed to methods and chained calls were dropped or moved; a banner `/* ***` comment became a doc comment; `a & "/#b#"` was merged into one interpolated string. **Stable output:** a second pass no longer changes the result (blank lines before trailing comments, spaces after template comments, alignment). **Settings honored:** `cfFormatCompatibility` in a `.bxformat.json` is now read; cfformat's `element_count`/`min_length` rules for arguments, parameters, arrays and structs, measured as printed; alignment of consecutive assignments; `comparison_style: preserve` keeps `eq`, `AND`, `NOT` and `&&` as written; compact `function(){` for closures; new `class.metadata` multiline setting for component header attributes (converted from cfformat's `metadata.multiline`); parentheses padding in `catch`. **Layout:** closures passed to a call hug its parentheses; chains split by method calls, or when a call in the chain spans lines; expressions and quotes inside `#...#` are kept as written; block, doc and template comments keep their text and inner indentation; the same class body spacing for `.cfc` and `.bx`
- [BL-2840](https://ortussolutions.atlassian.net/browse/BL-2840) In BoxLang script, `else` followed by a comment (`} else // note` or `} else /* note */ {`) was read as a variable named `else`. A chained method name's source position now ends on its own line instead of the call's last line

## [1.19.0] - 2026-11-03

- Release builds now generate a CycloneDX 1.6 SBOM (`boxlang-{version}.cdx.json` plus checksums) from the runtime classpath. It is published next to the binaries on downloads.ortussolutions.com, attached to the GitHub release, and published to Maven with the `cyclonedx` classifier
- [BL-2753](https://ortussolutions.atlassian.net/browse/BL-2753) New `generateKeyPair()` BIF for Ed25519, Ed448, X25519, X448, RSA and EC key pairs
- [BL-2758](https://ortussolutions.atlassian.net/browse/BL-2758) Comparisons now pass the caller's context down to the date caster, so date compares no longer rebuild the whole runtime config struct, and a date string compared inside a request is read in the request timezone. `Compare` and the comparison operators gain context-taking overloads; the old ones are deprecated
- [BL-2759](https://ortussolutions.atlassian.net/browse/BL-2759) Interceptors announced without a context (BIF, query and transaction events) now run on the current request when there is one, so they see its settings and no longer rebuild the runtime config on every read

## [1.18.0] - 2026-10-02

- <https://boxlang.ortusbooks.com/readme/release-history/1.18.0>

## [1.17.6] - 2026-09-25

- <https://boxlang.ortusbooks.com/readme/release-history/1.17.0#patch-releases>

## [1.17.5] - 2026-09-14

- <https://boxlang.ortusbooks.com/readme/release-history/1.17.0#patch-releases>

## [1.17.4] - 2026-09-11

- <https://boxlang.ortusbooks.com/readme/release-history/1.17.0#patch-releases>

## [1.17.3] - 2026-09-05

- <https://boxlang.ortusbooks.com/readme/release-history/1.17.0#patch-releases>

## [1.17.2] - 2026-09-04

- <https://boxlang.ortusbooks.com/readme/release-history/1.17.0#patch-releases>

## [1.17.1] - 2026-09-01

- <https://boxlang.ortusbooks.com/readme/release-history/1.17.0#patch-releases>

## [1.17.0] - 2026-08-28

- <https://boxlang.ortusbooks.com/readme/release-history/1.17.0>

## [1.16.0] - 2026-07-30

- <https://boxlang.ortusbooks.com/readme/release-history/1.16.0>

## [1.15.0] - 2026-07-08

- <https://boxlang.ortusbooks.com/readme/release-history/1.15.0>

## [1.14.0] - 2026-06-03

- <https://boxlang.ortusbooks.com/readme/release-history/1.14.0>

## [1.13.0] - 2026-05-01

- <https://boxlang.ortusbooks.com/readme/release-history/1.13.0>

## [1.12.0] - 2026-04-08

- <https://boxlang.ortusbooks.com/readme/release-history/1.12.0>

## [1.11.0] - 2026-03-04

- <https://boxlang.ortusbooks.com/readme/release-history/1.11.0>

## [1.10.1] - 2026-02-04

- <https://boxlang.ortusbooks.com/readme/release-history/1.10.0>

## [1.10.0] - 2026-02-02

- <https://boxlang.ortusbooks.com/readme/release-history/1.10.0>

## [1.9.0] - 2026-01-08

- <https://boxlang.ortusbooks.com/readme/release-history/1.9.0>

## [1.8.0] - 2025-12-05

- <https://boxlang.ortusbooks.com/readme/release-history/1.8.0>

## [1.7.0] - 2025-11-04

- <https://boxlang.ortusbooks.com/readme/release-history/1.7.0>

## [1.6.0] - 2025-10-03

- <https://boxlang.ortusbooks.com/readme/release-history/1.6.0>

## [1.5.0] - 2025-08-30

- <https://boxlang.ortusbooks.com/readme/release-history/1.5.0>

## [1.4.0] - 2025-08-02

- <https://boxlang.ortusbooks.com/readme/release-history/1.4.0>

## [1.3.0] - 2025-06-23

- <https://boxlang.ortusbooks.com/readme/release-history/1.3.0>

## [1.2.0] - 2025-05-29

- <https://boxlang.ortusbooks.com/readme/release-history/1.2.0>

## [1.1.0] - 2025-05-12

- <https://boxlang.ortusbooks.com/readme/release-history/1.1.0>

## [1.0.1] - 2025-05-01

- <https://boxlang.ortusbooks.com/readme/release-history/1.0.1>

## [1.0.0] - 2025-04-30

- <https://boxlang.ortusbooks.com/readme/release-history/1.0.0>

[unreleased]: https://github.com/ortus-boxlang/BoxLang/compare/v1.20.1...HEAD
[1.20.1]: https://github.com/ortus-boxlang/BoxLang/compare/v1.20.0...v1.20.1
[1.20.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.19.0...v1.20.0
[1.19.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.18.0...v1.19.0
[1.18.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.17.6...v1.18.0
[1.17.6]: https://github.com/ortus-boxlang/BoxLang/compare/v1.17.5...v1.17.6
[1.17.5]: https://github.com/ortus-boxlang/BoxLang/compare/v1.17.4...v1.17.5
[1.17.4]: https://github.com/ortus-boxlang/BoxLang/compare/v1.17.3...v1.17.4
[1.17.3]: https://github.com/ortus-boxlang/BoxLang/compare/v1.17.2...v1.17.3
[1.17.2]: https://github.com/ortus-boxlang/BoxLang/compare/v1.17.1...v1.17.2
[1.17.1]: https://github.com/ortus-boxlang/BoxLang/compare/v1.17.0...v1.17.1
[1.17.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.16.0...v1.17.0
[1.16.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.15.0...v1.16.0
[1.15.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.14.0...v1.15.0
[1.14.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.13.0...v1.14.0
[1.13.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.12.0...v1.13.0
[1.12.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.11.0...v1.12.0
[1.11.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.10.1...v1.11.0
[1.10.1]: https://github.com/ortus-boxlang/BoxLang/compare/v1.10.0...v1.10.1
[1.10.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.9.0...v1.10.0
[1.9.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.8.0...v1.9.0
[1.8.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.7.0...v1.8.0
[1.7.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.6.0...v1.7.0
[1.6.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.5.0...v1.6.0
[1.5.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.4.0...v1.5.0
[1.4.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.3.0...v1.4.0
[1.3.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.2.0...v1.3.0
[1.2.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.1.0...v1.2.0
[1.1.0]: https://github.com/ortus-boxlang/BoxLang/compare/v1.0.1...v1.1.0
[1.0.1]: https://github.com/ortus-boxlang/BoxLang/compare/v1.0.0...v1.0.1
[1.0.0]: https://github.com/ortus-boxlang/BoxLang/compare/aa8064a2aecbc79fbff9b31c56e0c5c6be71063f...v1.0.0
