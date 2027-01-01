### List every certificate in the trust stores

With no host, lists every certificate in the external store, BoxLang's managed store, Java's default trust store and the OS trust store.

```java
certs = sslCertificateList()
writeDump( certs )
```

Result: one row per certificate, with the `type` and `path` columns saying which store each came from

### See what a host presents right now

With a host, returns the certificate chain the host presents, whether or not it is trusted.

```java
chain = sslCertificateList( "myintranetsite.com" )
writeOutput( chain.len() & " certificates, first subject: " & chain[ 1 ].subject )
```

Result: the number of certificates in the chain and the subject of the first one

### Use a non-standard port or paste the full URL

```java
chain = sslCertificateList( "https://dev.internal:8443/" )
writeOutput( chain.recordCount )
```

Result: the number of certificates the host presents on port 8443

### Read the columns of a row

`sslCertificateList()` without a host returns the provenance columns, and the alias and fingerprint to use with `sslCertificateRemove()`.

```java
certs = sslCertificateList()
writeOutput( certs.type[ 1 ] & " " & certs.alias[ 1 ] & " " & certs.fingerprintSHA256[ 1 ] )
```

Result: the store type, alias and SHA-256 fingerprint of the first certificate listed

### Result columns

| Column | Description |
| :--- | :--- |
| `alias` | Keystore alias. A certificate stored by BoxLang uses its lowercase SHA-256 fingerprint with no separators. Empty for a host chain, the JVM default store and the OS store. |
| `type` | Store the row came from: `external`, `managed`, `jvm` or `os`. Empty for a host chain. |
| `path` | File or directory behind the store, where there is one. Empty for a host chain, and for the OS store on Windows and macOS. |
| `subject` | Distinguished name the certificate was issued to, such as `CN=internal.corp, O=Acme Corp`. |
| `issuer` | Distinguished name of the certificate that issued it. |
| `serialNumber` | Serial number, as uppercase hexadecimal bytes separated by spaces. |
| `notBefore` | Start of the validity period. |
| `notAfter` | End of the validity period. |
| `sigAlgName` | Signature algorithm, such as `SHA256withRSA`. |
| `version` | Certificate version, `3` for modern X.509 certificates. |
| `isCA` | `true` when the certificate is a certificate authority. |
| `keyUsage` | Key usages, as a comma-separated list of names. Empty when absent. |
| `extendedKeyUsage` | Extended key usages, as a comma-separated list. Empty when absent. |
| `subjectAltNames` | Alternative names, as a semicolon-separated list such as `DNS:internal.corp; IP:10.0.0.5`. Empty when absent. |
| `publicKeyAlgorithm` | Public key algorithm, such as `RSA` or `EC`. |
| `fingerprintSHA256` | SHA-256 fingerprint of the whole certificate, as uppercase hexadecimal pairs separated by spaces. |
| `fingerprintSHA1` | SHA-1 fingerprint of the whole certificate, as uppercase hexadecimal pairs separated by spaces. |
| `certificate` | The `X509Certificate` object. |
