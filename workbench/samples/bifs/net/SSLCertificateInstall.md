### Trust the certificate chain of an internal host

Reads the certificate chain the host presents and stores it in BoxLang's managed trust store. The host is trusted immediately, with no restart.

```java
sslCertificateInstall( "myintranetsite.com" )
```

Result: the chain is stored in the managed trust store and trusted; returns a query with one row per certificate stored (see [Result columns](#result-columns))

### Use a non-standard port or paste the full URL

The scheme and path are ignored. A port in the host wins over the `port` argument.

```java
sslCertificateInstall( "dev.internal", 8443 )
sslCertificateInstall( "https://dev.internal:8443/" )
```

Result: the chain is read from port 8443 and stored in the managed trust store; returns a query with one row per certificate stored

### See what was stored

Every call returns a query with one row per certificate stored, using the same columns as `sslCertificateList`. Capturing the return value lets you inspect what was stored:

```java
certs = sslCertificateInstall( "myintranetsite.com" )
writeOutput( certs.recordCount & " certificates, first SHA-256: " & certs.fingerprintSHA256[ 1 ] )
```

Result: the number of certificates stored and the fingerprint of the first one

### Install into a different trust store file

Writes the chain to the named store instead. That file is only used for trust if it is the configured `externalStore`.

```java
sslCertificateInstall( "myintranetsite.com", 443, "/etc/boxlang/corp-ca.p12", "changeit" )
```

Result: the chain is stored in `/etc/boxlang/corp-ca.p12`; returns a query with one row per certificate stored (`type` is empty and `path` is that file); trust is unchanged

### Result columns

Every row is one certificate that was stored. The columns are the same as `sslCertificateList` returns:

| Column | Description |
| :--- | :--- |
| `alias` | Keystore alias. A certificate stored by BoxLang uses its lowercase SHA-256 fingerprint with no separators. |
| `type` | `managed` when stored in BoxLang's managed store. Empty when installed into a different store file with `path`. |
| `path` | File the certificate was stored in. |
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
