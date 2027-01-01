### Remove a certificate from the managed store

Removes the certificate by its alias or by its SHA-256 fingerprint. Trust is withdrawn immediately, with no restart.

```java
removed = sslCertificateRemove( "48cf0ee3cd09374716ae7074770872f962f4f96f9051c6d5b18203ec590f243a" )
writeOutput( removed )
```

Result: `true` when a certificate was removed, `false` when nothing matched

### Use a fingerprint as sslCertificateList reports it

Fingerprints are accepted in any case, with or without the spaces or colons they are usually shown with.

```java
sslCertificateRemove( "48 CF 0E E3 CD 09 37 47 16 AE 70 74 77 08 72 F9 62 F4 F9 6F 90 51 C6 D5 B1 82 03 EC 59 0F 24 3A" )
```

Result: the same certificate is removed; no output

### Remove using a row from sslCertificateList

```java
certs = sslCertificateList( "myintranetsite.com" )
removed = sslCertificateRemove( certs.fingerprintSHA256[ 1 ] )
writeOutput( removed )
```

Result: `true` if that certificate was installed in the managed store and has been removed

### Remove from another trust store file

```java
sslCertificateRemove( "48cf0ee3cd09374716ae7074770872f962f4f96f9051c6d5b18203ec590f243a", "/etc/boxlang/other.p12", "changeit" )
```

Result: the certificate is removed from `/etc/boxlang/other.p12`; trust changes only if that file is the configured `externalStore`
