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
package ortus.boxlang.runtime.net.socket;

import java.io.IOException;
import java.io.OutputStream;
import java.io.Writer;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Date;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

/**
 * Generates a throwaway certificate authority and a certificate for <code>localhost</code> and <code>127.0.0.1</code> for the TLS tests, so no
 * key material is kept in the repository. {@link #writeTo(Path)} writes <code>ca.pem</code> and <code>identity.p12</code> (password
 * {@value #PASSWORD}).
 */
public final class SocketTlsFixtures {

	/**
	 * The password of the generated PKCS12 file. It protects a key that exists only for the length of a test run.
	 */
	public static final String PASSWORD = "changeit";

	/**
	 * Utility class, not instantiated.
	 */
	private SocketTlsFixtures() {
	}

	/**
	 * Generates the authority and the certificate and writes them into a folder.
	 *
	 * @param directory An existing folder that receives <code>ca.pem</code> and <code>identity.p12</code>.
	 *
	 * @throws Exception when the keys or the files cannot be created.
	 */
	public static void writeTo( Path directory ) throws Exception {
		KeyPairGenerator generator = KeyPairGenerator.getInstance( "RSA" );
		generator.initialize( 2048 );
		KeyPair						caKeys		= generator.generateKeyPair();
		KeyPair						leafKeys	= generator.generateKeyPair();
		long						now			= System.currentTimeMillis();
		Date						from		= new Date( now - 60_000L );
		Date						until		= new Date( now + 24L * 3600_000L );
		X500Name					caName		= new X500Name( "CN=BoxLang socket test CA" );

		X509v3CertificateBuilder	caBuilder	= new JcaX509v3CertificateBuilder( caName, BigInteger.valueOf( now ), from, until, caName, caKeys.getPublic() );
		caBuilder.addExtension( Extension.basicConstraints, true, new BasicConstraints( true ) );
		caBuilder.addExtension( Extension.keyUsage, true, new KeyUsage( KeyUsage.keyCertSign | KeyUsage.cRLSign ) );
		X509Certificate				ca			= new JcaX509CertificateConverter().getCertificate(
		    caBuilder.build( new JcaContentSignerBuilder( "SHA256withRSA" ).build( caKeys.getPrivate() ) )
		);

		X509v3CertificateBuilder	leafBuilder	= new JcaX509v3CertificateBuilder(
		    caName, BigInteger.valueOf( now + 1 ), from, until, new X500Name( "CN=localhost" ), leafKeys.getPublic()
		);
		leafBuilder.addExtension( Extension.basicConstraints, true, new BasicConstraints( false ) );
		leafBuilder.addExtension( Extension.keyUsage, true, new KeyUsage( KeyUsage.digitalSignature | KeyUsage.keyEncipherment ) );
		leafBuilder.addExtension( Extension.extendedKeyUsage, false,
		    new ExtendedKeyUsage( new KeyPurposeId[] { KeyPurposeId.id_kp_serverAuth, KeyPurposeId.id_kp_clientAuth } ) );
		leafBuilder.addExtension( Extension.subjectAlternativeName, false, new GeneralNames( new GeneralName[] {
		    new GeneralName( GeneralName.dNSName, "localhost" ),
		    new GeneralName( GeneralName.iPAddress, "127.0.0.1" )
		} ) );
		X509Certificate leaf = new JcaX509CertificateConverter().getCertificate(
		    leafBuilder.build( new JcaContentSignerBuilder( "SHA256withRSA" ).build( caKeys.getPrivate() ) )
		);

		try ( Writer writer = Files.newBufferedWriter( directory.resolve( "ca.pem" ) ); JcaPEMWriter pem = new JcaPEMWriter( writer ) ) {
			pem.writeObject( ca );
		}
		KeyStore store = KeyStore.getInstance( "PKCS12" );
		store.load( null, null );
		store.setKeyEntry( "identity", leafKeys.getPrivate(), PASSWORD.toCharArray(), new Certificate[] { leaf, ca } );
		try ( OutputStream out = Files.newOutputStream( directory.resolve( "identity.p12" ) ) ) {
			store.store( out, PASSWORD.toCharArray() );
		} catch ( IOException e ) {
			throw e;
		}
	}

}
