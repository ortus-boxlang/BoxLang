# Trust store and SSL certificate installation

A certificate is trusted if any of four sources accepts it: the store you supply, the store BoxLang
manages, the JVM's own default store, and your OS trust store. BoxLang writes only to its own managed
store, so a file you supply is read and never modified. Certificates can also be pulled from a host and
added to the managed store, which is how it gets filled without anyone handling a certificate by hand.

## Scenarios

**1. Corporate trust store file.** IT hands over `corp-ca.p12` (or a `.jks`), and the user points
BoxLang at it.

```json
"security": {
    "ssl": {
        "trust": {
            "externalStore": {
                "path": "/etc/boxlang/corp-ca.p12",
                "password": "changeit"
            }
        }
    }
}
```

BoxLang now trusts every certificate in that store, so HTTPS calls to anything signed by that
CA succeed. The file is only ever read: an install or an import lands in the store BoxLang manages,
never in `corp-ca.p12`.

**1b. A single certificate instead of a store.** IT hands over one certificate — a `.cer`, `.crt` or
`.pem` — rather than a keystore. That is a reasonable thing to be given, so it works: the certificate
is read into memory and trusted, and BoxLang logs that it did this and that a store is preferred when
more than one certificate is involved.

```json
"security": {
    "ssl": {
        "trust": {
            "externalStore": {
                "path": "/etc/boxlang/corp-ca.cer"
            }
        }
    }
}
```

A certificate file holds public certificates, so its `password` is not used and need not be set. A
file that is neither a keystore nor a certificate is reported as such, naming both possibilities
rather than only blaming the password.

**2. Intranet domain, no cert file.** `myintranetsite.com` errors on an HTTP request and
there is no certificate file available. Either declare the host, or call the BIF.

```json
"security": {
    "ssl": {
        "trust": {
            "importCertsFromHosts": [ "myintranetsite.com" ]
        }
    }
}
```

```boxlang
sslCertificateInstall( "myintranetsite.com" )
```

A self-signed service on a custom port works the same way:

```boxlang
sslCertificateInstall( "dev.internal", 8443 )
```

Trust-on-first-use: whatever the host presents at that moment is what gets trusted (section
4, section 5). A configured host is imported once and then recorded, so it is not fetched again on
later starts.

**3. MITM security appliance.** An org-wide appliance injects its own CA into every HTTPS
connection, and that CA is in the OS trust store. Java does not read the OS trust store, so
*every* external HTTPS call from Java fails. Turning on the OS layer covers it.

```json
"security": {
    "ssl": {
        "trust": {
            "includeOSStore": true
        }
    }
}
```

**4. Bundled third-party JAR.** A module JAR makes its own HTTPS calls without going through
BoxLang's HTTP stack.

```json
"security": {
    "ssl": {
        "setJVMDefaultSSLContext": true
    }
}
```

**5. Embedded BoxLang in a shared container.** Embedded setups — Spring Boot, CommandBox, JSR-223 —
share a JVM with other applications. Set `setJVMDefaultSSLContext` to `false`, which turns the
JVM-wide behaviour off so only BoxLang's HTTP calls are affected and the host application's trust
settings are left alone.

```json
"security": {
    "ssl": {
        "trust": {
            "includeOSStore": false
        },
        "setJVMDefaultSSLContext": false
    }
}
```

## 1. Design — composite trust manager

Trust resolves through a composite `X509TrustManager` that consults sources in order:

```
Supplied store (read-only)  ->  BoxLang managed store  ->  JRE default  ->  OS trust store (gated, loaded on demand)
```

The semantics are union — any source trusting the chain is enough — so lookup order does not
change the outcome. The JRE default layer comes from
`TrustManagerFactory.init( (KeyStore) null )`, which resolves the *effective* default and
honours `javax.net.ssl.trustStore` / `trustStoreType` / `trustStorePassword` when set. The
layers stay physically separate; nothing is copied into the JRE store.

BoxLang writes to exactly one of these layers: the store it manages. A store you supply is
opened read-only, and the JRE default and the OS store are not ours to write at all.

The OS layer is not loaded until the supplied store, the managed store and the JRE default have
all failed to match a chain, so a deployment whose certificates are covered by the others never
touches the OS store.

No third-party dependency: `SSLContext`, `X509TrustManager`, `TrustManagerFactory`, `KeyStore`,
`X509Certificate` and `CertificateFactory` are all JDK.

## 2. Scope of effect

| Layer | Coverage | Mechanism |
|---|---|---|
| BoxLang HTTP stack (list below) | Guaranteed | Explicit `SSLContext` injection into the `HttpClient` builder |
| Bundled third-party JARs that ask for the default context | Best-effort | `SSLContext.setDefault()` + `HttpsURLConnection.setDefaultSSLSocketFactory()` |
| Everything else | Not covered | See section 10 |

Every internal path that reaches the network through `HttpService`:

| Entry point | Location |
|---|---|
| `http()` BIF | `bifs/global/net/HTTP.java:181` |
| `bx:http` component | `components/net/HTTP.java:519` |
| `soap()` BIF | `bifs/global/net/SOAP.java:78` |
| `createObject( "webservice", url )` | `bifs/global/system/CreateObject.java:321` |
| `bx:invoke` webservice | `components/system/Invoke.java:141` |
| SOAP WSDL fetch | `net/soap/WsdlParser.java` (parse), `net/soap/BoxSoapClient.java:495` (operation) |
| `bx:schedule` task URL | `components/async/Schedule.java:902`, `:1009` |
| Remote file content type (`getRemoteFileContentType()`, HEAD request) | `util/FileSystemUtil.java` |

There are no bypasses. Every network path in the runtime goes through `HttpService`, including the
WSDL document fetch and the remote content-type HEAD request, so the trust store applies to all of them
whatever `setJVMDefaultSSLContext` is set to. A raw `HttpURLConnection` is never used for this: it would
consult only the JVM-wide default, so a certificate installed with `sslCertificateInstall` would not be
trusted for that request.

The JVM default is set **early in runtime startup, before module loading**, which is the
widest window available: TLS initialization is once-and-cached. It is process-wide, and is
disabled with `setJVMDefaultSSLContext` in section 3. Its only remaining job is third-party
code: libraries BoxLang does not drive, which build their own connections and ask for the default
context.

## 3. Configuration

New `ssl` block under `security` in `boxlang.json`. Every setting that shapes the TLS trust chain
lives inside it, so none of them can be read as applying to something else. Under `trust`, the store
you supply keeps its own `externalStore` block, apart from the switches that govern the chain as a
whole. The context-wide switch sits one level up, next to `trust`, because it replaces the whole SSL
context.

| Setting | Type | Default | Meaning |
|---|---|---|---|
| `security.ssl.trust.externalStore.path` | path | none | A trust store you supply. A keystore (`.p12`, `.jks`) or a single certificate (`.cer`, `.crt`, `.pem`). **Read-only:** BoxLang never writes to it. When unset, this source contributes nothing. |
| `security.ssl.trust.externalStore.password` | string | `changeit` | Password for the store you supply. Unused when it holds a plain certificate. |
| `security.ssl.trust.storePassword` | string | `changeit` | Password for the store BoxLang manages. |
| `security.ssl.trust.includeOSStore` | boolean | `true` | Layer the OS trust store into the lookup chain. |
| `security.ssl.trust.importCertsFromHosts` | array of strings | `[]` | Hosts to auto-import certificates from on first use. Trust-on-first-use — see section 4. |
| `security.ssl.setJVMDefaultSSLContext` | boolean | `true` | Install the SSL context as the JVM-wide default (`SSLContext.setDefault()` + `HttpsURLConnection`). `false` = BoxLang's HTTP stack only. |

```json
"security": {
    "ssl": {
        "trust": {
            "externalStore": {
                "path": "${boxlang-home}/config/corp-ca.p12",
                "password": "changeit"
            },
            "storePassword": "changeit",
            "includeOSStore": true,
            "importCertsFromHosts": []
        },
        "setJVMDefaultSSLContext": true
    }
}
```

`externalStore` is shown here as an example. It is absent by default, because a store you supply is
optional and most deployments do not have one.

Notes:

- There are two stores, and they have different roles. The store you supply is yours: read, never
  written. The store BoxLang manages holds everything BoxLang adds, whether from an install or an
  import. Installs and imports therefore never modify a file you own, and never collide with it.
- `setJVMDefaultSSLContext` turns the process-wide behaviour off, so other applications in the same JVM
  are unaffected. Leave it `true` for standalone use; embedded setups (Spring Boot, CommandBox,
  JSR-223) should set it to `false`.
- An `importCertsFromHosts` entry is the declarative form of the install BIF: same import path, driven
  by config instead of a call. Each host is imported once and then recorded, so this is not repeated
  on every start — see section 4.

### The store BoxLang manages

| Concern | Value |
|---|---|
| Location | `<boxlangHome>/security/boxlang-truststore.p12` |
| Format | Always a PKCS12 keystore |
| When it exists | Only once something has been written to it. A runtime that never installs or imports a certificate never has this file, and it never takes part in the lookup chain. |
| Who writes it | BoxLang only, through `sslCertificateInstall` or `importCertsFromHosts` |
| Password | `security.ssl.trust.storePassword`, default `changeit` |

The location is deliberately not configurable. It is a managed file — one per runtime home, with no
path to get wrong. Use `externalStore` to have an existing file of your own trusted, and the per-call
`path`/`password` override to write a certificate into a file you own.

A trust store holds only public certificates, so its password guards against tampering rather than
disclosure, which is why the default is the conventional `changeit`.

`sslCertificateInstall( host, port, path, password )` still accepts an explicit path. That path is
written to, but unlike the managed store it is not part of the runtime's trust chain, so writing to it
does not change trust until it is supplied as `externalStore`. Two paths are refused instead of written:
the supplied store itself, because it is read-only, and any file that holds a certificate rather than a
keystore, because a keystore written over it would destroy the certificate.

## 4. `importCertsFromHosts` — parsing and semantics

Each entry is parsed for **host and optional port only**. Everything else is discarded
silently.

| Input | Result |
|---|---|
| `internal.corp` | host `internal.corp`, port 443 |
| `internal.corp:8443` | host `internal.corp`, port 8443 |
| `https://internal.corp/some/path` | host `internal.corp`, port 443 |
| `http://internal.corp` | host `internal.corp`, port **443** |
| `[::1]:8443` | host `::1`, port 8443 |

- Scheme is stripped and ignored. `http://` still yields port 443, not 80.
- Path, query, and fragment are stripped; they are never sent, because the TLS handshake
  precedes any HTTP request. Which certificate is presented depends on the TCP endpoint and
  the SNI hostname.
- IPv6 literals must be parsed bracket-aware, or the colon split breaks.
- An IP and a hostname can receive *different* certificates from the same server, because SNI
  is the mechanism the server chooses by.

### Import happens once

Each configured host is imported **once, ever** — not on every start, and not again after the
store is re-read.

Completed imports are recorded in `<boxlangHome>/security/imported-hosts.txt`, one host per
line, using the entry exactly as written in the configuration. A host already listed there is
skipped without any network access. The file is plain text and can be edited: removing a line
makes that host import again the next time the configuration is applied, and deleting the file makes
every host import again. A byte order mark at the start of the file is ignored, so an editor that
writes one does not cause every host to be imported again.

A host is recorded only after its import succeeds, so an unreachable host is retried on the
next start rather than being skipped forever. One failing host never stops the others and never
fails startup.

Every host that needs importing is fetched **in parallel**, each with a short 2-second deadline, so one
slow or dead host cannot hold up the others or the build. That one deadline covers **name resolution,
the connection, the handshake and reading the chain**, so a host that stalls in any of them costs one
timeout rather than the sum of the phases. The work runs on a separate thread, and whatever it does
after the deadline is ignored. What was fetched is then written to the managed store in a single read
and write. A supplied store is never written to. An automatic import never throws: an offline host, or
a record that cannot be written, is logged and skipped.

Nothing is logged as trusted until it is actually in the store.

A manual call is not bound by the 2-second import deadline. `sslCertificateInstall` and
`sslCertificateList` use a 10-second default, since an explicit call can afford to wait.

`systemCacheClear( "ssltruststore" )` — and `systemCacheClear( "http" )` — deletes the record and then
re-reads the stores and runs the imports, so every configured host is fetched again **there and then**.
That is how a rotated certificate is picked up without a restart, and it means this call can take up to
the import deadline on a host that is dead.

**An automatic import never throws.** A host that is offline, or a record that cannot be written, is
logged and skipped, so a missing host can never stop the engine from starting.

### Trust on first use is only as good as the network at that moment

Nothing verifies what a host presents. An import trusts whatever answers, so an active
man-in-the-middle at the moment of the first import becomes a **permanent** trust anchor, and it will
keep being trusted long after the attack is over. That is inherent to trust-on-first-use.

What that means in practice:

- Import on a network you trust, or at a moment you control, rather than letting a first start on a
  hostile network decide.
- For anything that matters, take the SHA-256 fingerprint `sslCertificateList` returns and check it
  against the fingerprint the CA publishes. The fingerprint is the certificate's identity; the host
  name in it is not evidence of anything.
- Once imported, the certificate is trusted regardless of who presents it and under what name, so
  revoking it means removing it from the store (section 6) rather than waiting for an expiry.

**Trust is certificate-scoped, not host- or port-scoped.** Anything imported from
`internal.corp:8443` is subsequently trusted for *every* host and port presenting that same
certificate. The port only selects which chain is fetched.

## 5. Certificate import (BIFs)

The `host` argument of both BIFs accepts the same forms as `importCertsFromHosts`, so a URL can be
pasted in directly. A port in the host wins over the `port` argument, since it is unambiguous
about what was typed.

The handshake carries the host as **server name indication (SNI)**, so a host behind SNI-based virtual
hosting presents its own certificate rather than the server's default. An address is not advertised,
since SNI must carry a name.

### `sslCertificateInstall( host, port=443, [path], [password] )`

Connects to `host:port` over TLS, captures the chain the server presents, and writes each
certificate into the store BoxLang manages.

Returns a query describing the certificates that were stored, with the same columns
`sslCertificateList` uses.

- The target is the store BoxLang manages. A supplied store is never written to, so an install cannot
  change a file you own; naming it explicitly is refused rather than quietly honoured.
- `path` / `password` are per-call overrides for when the certificate should go somewhere else
  entirely. The path is made absolute and its relative segments are resolved, but its **spelling is kept
  exactly as given** — case is never rewritten, because a case-sensitive volume would turn it into a
  different file. Whether a path names the supplied store or the managed store is decided by asking the
  filesystem, so a symlink, a hard link or a Windows short name that reaches one of them is recognised as
  that store.
- Naming the managed store in `path` is the same as omitting it, so the certificate still takes effect
  without a restart. Any other file is written but not trusted, because it is not part of the lookup
  chain until it is supplied as `externalStore`.
- The password is honoured only for a file other than the managed store. The managed store always uses
  `security.ssl.trust.storePassword`, and a password that disagrees with it is refused with the same
  wrong-password error the store gives — whether or not it has been written yet. The certificate is never
  stored under a password the runtime does not read it back with.
- A file that holds a certificate rather than a keystore is refused too, since writing a keystore over
  it would destroy the certificate. A supplied store may be a single certificate, but it stays
  read-only either way.
- Installing into the managed store **refreshes the live trust manager in place**, so no restart is
  needed and already-created clients use the new certificate on their next handshake.
- The whole presented chain is stored, so a chain that omits the root still keeps its intermediates.
- Alias by fingerprint, so a reinstall is idempotent and entries are addressable.
- Log the SHA-256 fingerprint of every imported certificate.
- Writes are atomic: temp file plus move, so a crashed install cannot corrupt the store.
- The store file, and the directory holding it, are created by the first write. Nothing is created
  before that.
- Concurrent installs in the same JVM are serialized, so no entry is lost to a lost update. Other
  processes are not coordinated with.

### `sslCertificateList( [host], [port=443] )`

- With a `host`: returns the chain the host presents. These rows are not read from a store, so `type`
  and `path` are empty.
- Without a `host`: returns every certificate in every store that takes part in the trust chain, and
  the result says which store each certificate came from:

  | `type` | Store | `path` |
  |---|---|---|
  | `external` | the store you supplied, if configured | that store's file |
  | `managed` | the store BoxLang manages | `<boxlang-home>/security/boxlang-truststore.p12` |
  | `jvm` | the effective JVM default trust store | `javax.net.ssl.trustStore` when set, otherwise the JDK's `cacerts` |
  | `os` | the operating system trust store, when `includeOSStore` is on | the Linux CA bundle or directory; empty on Windows and macOS, which have no file behind them |

  A certificate present in more than one store is reported once per store, so every place it is
  trusted from is visible. `jvm` and `os` rows carry no `alias`, since those stores are read through
  their trust managers rather than as named keystore entries. `host` is optional, by design.

Listing and install build their result through one shared route, so their columns cannot drift apart.
Both are explicit calls, so **both fail** if a store cannot be opened, rather than reporting an empty
result. That is the difference from the automatic import path, which only logs.

Every row carries its provenance and the full certificate detail:

| Column | Value |
|---|---|
| `alias` | Keystore alias. Empty for a host chain, the JVM default and the OS store. |
| `type` | Store the row came from: `external`, `managed`, `jvm` or `os`. Empty for a host chain. |
| `path` | File or directory behind the store, where there is one. Empty for a host chain, and for platforms with no file behind the OS store. |
| `subject` | `getSubjectX500Principal().getName()` |
| `issuer` | `getIssuerX500Principal().getName()` |
| `serialNumber` | Space-separated hex bytes, big-endian as DER-encoded |
| `notBefore` | `getNotBefore()` |
| `notAfter` | `getNotAfter()` |
| `sigAlgName` | `getSigAlgName()` |
| `version` | `getVersion()` |
| `isCA` | `getBasicConstraints() >= 0` |
| `keyUsage` | `getKeyUsage()` |
| `extendedKeyUsage` | `getExtendedKeyUsage()` |
| `subjectAltNames` | `getSubjectAlternativeNames()` |
| `publicKeyAlgorithm` | `getPublicKey().getAlgorithm()` |
| `fingerprintSHA256` | SHA-256 over `getEncoded()`, uppercase hex pairs, space-separated |
| `fingerprintSHA1` | SHA-1 over `getEncoded()`, uppercase hex pairs, space-separated |
| `certificate` | The `X509Certificate` object |

### `sslCertificateRemove( alias, [path], [password] )`

Removes one certificate from the store BoxLang manages, or from the store named by `path`. Returns
`true` when a certificate was removed, `false` when the store does not exist or nothing matches.

- The certificate is named by its alias, or by any of its fingerprints — SHA-256 or SHA-1 — in any
  case, with or without the spaces or colons they are usually displayed with. In the store BoxLang
  manages the alias is the SHA-256 fingerprint, so the `alias`, `fingerprintSHA256` or
  `fingerprintSHA1` column from `sslCertificateList` all work.
- `path` / `password` follow the same rules as `sslCertificateInstall`: the default is the store
  BoxLang manages, naming it is the same as omitting it, and the supplied store is refused because it is
  read-only.
- Removing from the managed store refreshes the live trust manager in place, so trust is withdrawn
  immediately, with no restart.
- The store is a plain file, so it can also be edited or replaced directly.

## 6. What the store file can be

This applies to the store you supply, which may be any of the forms below. The store BoxLang manages
is always PKCS12, because BoxLang is the one that created it.

The type is detected on every load, from the file's contents rather than its name. A JKS store begins
with the `0xFEEDFEED` magic number and anything else is read as PKCS12. The result is held for that one
load/store operation and never persisted.

If the file is neither, it is read as one or more certificates, which is what a `.cer`, `.crt` or
`.pem` holds. Those are trusted from memory, and such a file is never written to: an add against it is
refused, because writing a keystore over it would replace the operator's certificate. A file that is
neither a keystore nor a certificate is reported with both possibilities named, rather than only blaming
the password.

Saving names the same type the store was loaded as. `KeyStore.getDefaultType()` is PKCS12, so
omitting it would convert a JKS file to PKCS12.

A store that opens but holds no certificates contributes nothing, and is treated as absent rather than
as a source that rejects everything. That matters: the JDK will build a trust manager for an empty store,
but its first validation fails with a plain `RuntimeException` rather than the `CertificateException` the
lookup chain expects, which would take the JVM default and the OS store down with it.

## 7. Lifecycle and performance

- **First use.** The trust manager is built when the first HTTP client is created, at
  `HttpService.getOrBuildClient()`, and cached with it. With `setJVMDefaultSSLContext` on it is built
  during runtime startup instead, before module loading, so a bundled library can still pick the
  default up. The expensive source, the OS store, is in neither.
- **One trust manager, refreshed in place.** The composite instance is stable for the life of the
  runtime. It is never replaced, only refreshed, because SSL contexts built earlier hold the instance
  they were handed: replacing it would strand those clients on stale trust, and a certificate installed
  afterwards would never reach them. This is what makes an install visible to clients that already
  exist, and it is why the chain has exactly one answer at any moment.
- **Install is immediate.** The composite reads each store through a swappable in-memory holder, so an
  install applies to already-created clients on their next handshake. No restart.
- **Manual reload.** `systemCacheClear( "ssltruststore" )` refreshes every source from disk and runs the
  imports again, so configured hosts are re-fetched immediately. Clearing the HTTP clients with
  `systemCacheClear( "httpclients" )` touches no trust state; the umbrella `systemCacheClear( "http" )`
  does both.
- **A store that cannot be read degrades.** A wrong password or a corrupt file is reported once, at
  error level, and that source then contributes nothing, so the other sources still apply. Ordinary
  HTTP is unaffected. The message is not repeated on every read, but clearing the trust store cache
  (`systemCacheClear( "ssltruststore" )`) lets it be reported again, so a problem that persists is not
  left silent. This holds for the supplied store and the managed store independently, so a mistake in one
  cannot take trust away from the other.
- **Every source is optional.** The same holds for the JVM default trust store: if it cannot be read it
  is reported once and skipped, rather than failing every request. The BoxLang stores and the OS store
  then carry on.
- **The accepted issuers are computed once.** JSSE asks for them on every handshake that requests a
  client certificate, so the union is cached and discarded whenever a source is swapped. The array
  handed to JSSE is a copy, so nothing a caller does to it can change the cached answer.
- **Reading.** Both stores are read from disk when the manager is built, when the configuration is
  applied, and whenever it is refreshed. The OS layer is read at most once per refresh, and only when it
  is actually needed. Hosts named by `importCertsFromHosts` are fetched at most once ever, because
  completed imports are recorded (section 4).
- **Nothing is created until something is written.** Resolving the managed store path does not create
  `<boxlangHome>/security`, and the store file itself does not exist until an install or an import
  writes to it. A runtime that never adds a certificate therefore has no managed store at all, and it
  takes no part in the lookup chain. A failed write removes its temporary file rather than leaving it in
  that directory.
- **OS layer is on demand.** The OS trust store is built only when the supplied store, the managed
  store and the JRE default have all failed to match a chain, or when `getAcceptedIssuers()` is called.
  Neither happens for ordinary traffic, so most deployments never load it. The cost is almost entirely
  `KeyStore.load()`, and it is paid at most once per refresh.
  Measured on Windows 11 25H2 / Temurin JDK 21.0.3 / 32 cores, **67 root certificates**, machine not
  joined to a domain: **56–59 ms cold** (first load in a JVM) and **16–26 ms warm** (median 22 ms),
  `getAcceptedIssuers()` adding nothing measurable. `getInstance`, `TrustManagerFactory.init` and the
  issuer walk are each around 1 ms, so essentially all of it is the single `load()` call.
  A domain-joined machine with policy-injected enterprise roots holds more certificates and will cost
  more; that case is not measured, and the only reason to expect a large figure is a much larger store.
- **Certificates are keyed by fingerprint.** Each one is stored under the lowercase, unseparated SHA-256
  of its own encoding, in the managed store and when parsing a Linux certificate directory. Two
  spellings of the same certificate are therefore one entry, and a directory of PEM files cannot have
  one file's certificates overwrite another's.

## 8. OS trust store

Loaded as a further layer, gated by `includeOSStore`, and loaded on demand — only
when the supplied store, the managed store and the JRE default have all failed to match a chain,
or when `getAcceptedIssuers()` is called. Every platform failure must degrade to the next layer and
must never break startup.

| Platform | Source | Caveats |
|---|---|---|
| Windows | `KeyStore.getInstance( "Windows-ROOT" )` via the `SunMSCAPI` provider | Provider is present in Oracle / Temurin / Microsoft builds but absent in native-image and some exotic builds. 56–59 ms cold for a 67-certificate store, almost all of it `load()`. Catch, log, fall back. |
| macOS | `KeychainStore` | Can prompt or be inaccessible to a daemon / `launchd` process running headless. |
| Linux | System CA bundle | No provider exists; parse the file directly — see below. |

Linux candidate list, first hit wins:

1. `/etc/ssl/certs/ca-certificates.crt` — Debian / Ubuntu
2. `/etc/pki/tls/certs/ca-bundle.crt` — RHEL / Fedora
3. `/etc/ssl/certs/` — directory of hash-named PEMs (`c_rehash` convention), as a fallback

`CertificateFactory.generateCertificates()` handles multi-certificate PEM and DER streams
natively. In a minimal container image with no `ca-certificates` package, no bundle exists at
all and this layer is skipped.

## 9. Interaction with existing JVM overrides

`javax.net.ssl.trustStore` overrides *Java's* default store only. It does not touch the
BoxLang layers:

- `-Djavax.net.ssl.trustStore=/path/corp.jks` becomes the JRE default layer, and the BoxLang
  layers sit on top of it. Note this is the JVM property, not the `security.ssl` block.
- `-Djavax.net.ssl.trustStoreType=Windows-ROOT` makes the OS layer redundant, which is harmless.
- `security.ssl.trust.includeOSStore` is what turns the OS layer off; a JVM arg cannot.

BoxLang never sets those properties itself.

If an operator narrowed trust with that property, adding the OS layer widens it back out.

## 10. Not covered

- Libraries that build and cache their own `SSLContext` before the default is set, and
  libraries that pin their own trust store. Setting the default before module loading widens
  the window but does not guarantee coverage.
- Native / JNI HTTP stacks that use OS TLS, bypassing Java entirely.
- In a shared servlet container, BoxLang's global default also applies to every other
  application in the JVM. Embedded setups (Spring Boot, CommandBox, JSR-223) should set
  `setJVMDefaultSSLContext` to `false` to avoid that.

## 11. Where it lives

How everything fits together, and where it lives.

| Concern | Location |
|---|---|
| Single HTTP funnel to hook first-use init into | [HttpService.getOrBuildClient](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/services/HttpService.java:335) |
| SSL context assembly: composite trust manager plus any client key managers | [HttpService.getOrBuildClient](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/services/HttpService.java:450) |
| Store paths, passwords, SSL context, install, list, and the managed store's location | [TrustStoreManager.java](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/net/ssl/TrustStoreManager.java) |
| Composite trust manager, and the lazy OS layer | [CompositeX509TrustManager.java](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/net/ssl/CompositeX509TrustManager.java) |
| The store file: type detection, atomic write, locking | [ExternalTrustStore.java](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/net/ssl/ExternalTrustStore.java) |
| Platform trust stores | [OSTrustStore.java](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/net/ssl/OSTrustStore.java) |
| Chain reading, including SNI | [CertificateFetcher.java](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/net/ssl/CertificateFetcher.java) |
| The record of imported hosts | [ImportedHosts.java](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/net/ssl/ImportedHosts.java) |
| Fingerprints, serial numbers, aliases | [CertificateUtil.java](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/net/ssl/CertificateUtil.java) |
| The BIFs | [SSLCertificateInstall.java](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/bifs/global/net/SSLCertificateInstall.java), [SSLCertificateList.java](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/bifs/global/net/SSLCertificateList.java), [SSLCertificateRemove.java](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/bifs/global/net/SSLCertificateRemove.java) |
| Config segment | [SecurityConfig.java](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/config/segments/SecurityConfig.java) |
| Config defaults | [boxlang.json](C:/Users/brad/Documents/GitHub/boxlang/src/main/resources/config/boxlang.json) under `security.ssl` |
| Static keys for the config and the listing columns | [Key.java](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/scopes/Key.java) |
| Cache names that clear trust state | [SystemCacheClear.java](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/bifs/global/system/SystemCacheClear.java) |
| Reusable keystore loader | [EncryptionUtil.loadPKCS12KeyStore](C:/Users/brad/Documents/GitHub/boxlang/src/main/java/ortus/boxlang/runtime/util/EncryptionUtil.java:1260) |

## 12. Debugging SSL errors with TRACE

Set the `http` logger to TRACE in `logging.loggers` in `boxlang.json` (normally `INFO`) to see trust
decisions in `logs/http.log`. (At DEBUG that logger already records each HTTP request and its outcome,
which is enough for most cases and shows the URL being called; the TRACE report adds what the server
presented and why it was or was not trusted.)

The trust manager writes **one** report per handshake. It is a single log event, built only when
TRACE is on, so reports from concurrent connections cannot interleave. It is written in plain words,
with no SSL jargon, and the raw JVM message appears only as the last line. Reporting is best-effort:
if a detail cannot be read it is left out, and no failure while building or writing the report can
affect the trust decision or the handshake.

```
SSL: checking the certificate the server presented
  Server's own certificate
    Valid for      : internal.corp, *.internal.corp, 10.0.0.5
    Expiry         : 11/05/2026 to 02/03/2027 - valid (expires in 17 days)
    Fingerprint    : 4eb2ea5c51456c1a45f28d17e06f61ae9575e3531077ffdcff7df8c2e50fa922
  Intermediate Cert
    Issued to      : CN=Acme Issuing CA, O=Acme Corp
    Expiry         : 01/01/2024 to 01/01/2034 - valid (expires in 3017 days)
    Fingerprint    : e6fe22bf45e4f0d3b85c59e02c0f495418e1eb8d3210f788d48cd5e1cb547cd4
  Root Certificate
    Issued to      : CN=Acme Root CA, O=Acme Corp
    Expiry         : 01/01/2020 to 06/01/2025 - EXPIRED on 06/01/2025 (198 days ago)
    Fingerprint    : 3ee0278df71fa3c125c4cd487f01d774694e6fc57e0cd94c24efd769133918e5
  Not trusted by Your external store [/etc/boxlang/corp-ca.p12]
  Not trusted by BoxLang's managed store [C:\Users\me\.boxlang\security\boxlang-truststore.p12]
  Not trusted by Java's own trust store [C:\...\lib\security\cacerts]
  Not trusted by The OS trust store
  Result: NOT TRUSTED
  Why: another certificate that came with it has EXPIRED
  Java's message: PKIX path building failed: ...
```

On success the report ends with `Result: TRUSTED by <store>`.

What the report tells you:

- each certificate the other side sent, called by its role: the server's (or client's) own certificate
  first, then `Intermediate Cert`, `Intermediate Cert 2`, `Intermediate Cert 3` and so on, and a
  `Root Certificate` for a certificate authority that is either self-signed or the same subject and
  public key as a trusted root in one of the stores (a cross-signed copy of a root). A server often
  leaves the root out, so the list may end at an intermediate certificate;
- the other side's own certificate shows `Valid for`: every name it is valid for in one list — its
  common name plus any DNS names, IP addresses, URIs and email addresses recorded on it, with no
  distinction between where each came from and duplicates shown once (if it names nothing this way, its
  full subject is shown). It is the only certificate the host being called is matched against, so it is
  the only one listed this way; the certificates above it show `Issued to` as their full subject;
- there is normally no `Issued by` line: the certificate that issued one is the next certificate in the
  list, and that next certificate's `Issued to` already names it. `Issued by` appears only when the
  issuer is not the next certificate (the order differs, or something is missing between them), or for
  the topmost certificate when it is not self-signed (the server left the root out), whose issuer would
  otherwise not be named at all. A self-signed certificate never has an `Issued by` line;
- a self-signed certificate that is not a certificate authority (its basic constraints do not say it is
  a CA) is not called a root: it is marked `(self-signed, not a CA)` on its `Valid for` or `Issued to`
  line. Only a self-signed certificate that is a CA is a `Root Certificate`. A self-signed certificate
  that is a CA and is the other side's own says `(self-signed)` in its heading;
- for each certificate: its `Expiry` — the dates it is valid between, as `mm/dd/yyyy` with no time, and
  whether it is valid now (with how long ago it expired or how long until it does); and its
  `Fingerprint`: the SHA-256 fingerprint of the whole certificate, lowercase hexadecimal with no
  separators — the same value as the `alias` in `sslCertificateList`, and what a browser shows as the
  certificate's SHA-256 fingerprint (the "Thumbprint" in Windows' certificate viewer is a SHA-1, so it
  will differ);
- for each store that took part, one line starting with `Trusted by` or `Not trusted by`, in this order:
  your external store, BoxLang's managed store, Java's own trust store, the OS store. The store's file
  or directory follows in brackets where it has one (the OS store reports one on Linux only). A store
  that is not configured, not enabled, or has no file yet has no line at all;
- on failure, the reason in plain terms (expired, not valid yet, self-signed and not in any store,
  or not trusted by any store and none trusting whoever issued it), then the raw JVM message.

Two things the report cannot cover, because they happen outside the trust manager: the hostname check
runs after it, in JSSE — compare the host called against the "Valid for" names — and a resumed TLS
session sends no certificate, so nothing is reported for it.
