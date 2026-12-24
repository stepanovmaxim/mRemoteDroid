package com.freerdp.freerdpcore.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.freerdp.freerdpcore.services.ServerCertificates.Check;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.cert.X509Certificate;

public class ServerCertificatesTest
{
	/** Self-signed for rdp.example.com, *.lab.example.com and 192.0.2.10. */
	private static final String PEM =
	    "-----BEGIN CERTIFICATE-----\n" +
	    "MIIBgjCCASigAwIBAgIIGthcg2/DRbcwCgYIKoZIzj0EAwMwGjEYMBYGA1UEAxMP\n" +
	    "cmRwLmV4YW1wbGUuY29tMCAXDTI2MTIyNDA4NDA0MVoYDzIxMjYxMTMwMDg0MDQx\n" +
	    "WjAaMRgwFgYDVQQDEw9yZHAuZXhhbXBsZS5jb20wWTATBgcqhkjOPQIBBggqhkjO\n" +
	    "PQMBBwNCAATJ7NiM52K8APpVZTfYxQbYqHhe6jqfTyC6e16iZgKBtuJIHS2wMJ4k\n" +
	    "nLfEndc9BhGu8QmA8nQjWKTXHzbNJmH0o1YwVDAdBgNVHQ4EFgQUq1+6zusmKC4I\n" +
	    "w7TK0e8CZdCGf7wwMwYDVR0RBCwwKoIPcmRwLmV4YW1wbGUuY29tghEqLmxhYi5l\n" +
	    "eGFtcGxlLmNvbYcEwAACCjAKBggqhkjOPQQDAwNIADBFAiBWp8WdwAMfWMuAu6Ge\n" +
	    "UXNS/GgCo7TbU5zQghiF8Cy+GAIhAOBJVGjqIqS7LBSq7A7wapyPH33+RNmRBHX7\n" +
	    "G66M6oFU\n" +
	    "-----END CERTIFICATE-----\n";
	private static final String FINGERPRINT =
	    "01:F5:F2:34:AC:33:C1:C3:06:4D:12:BF:01:FF:8E:D7" +
	    ":96:76:84:5D:B7:FB:8F:2C:72:3D:3A:4E:5F:B5:70:A7";

	@Rule public final TemporaryFolder folder = new TemporaryFolder();

	@Test public void remembersOneCertificatePerServer() throws Exception
	{
		File file = new File(folder.getRoot(), "known");
		String a = ServerCertificates.endpoint("SRV.Example.com", 3389);
		String b = ServerCertificates.endpoint("srv.example.com", 3390);
		assertEquals(Check.UNKNOWN, ServerCertificates.check(file, a, "AA:01"));

		ServerCertificates.trust(file, a, "AA:01");
		assertEquals(Check.TRUSTED, ServerCertificates.check(file, a, "aa:01"));
		assertEquals(Check.CHANGED, ServerCertificates.check(file, a, "AA:02"));
		assertEquals("another port is another server", Check.UNKNOWN,
		             ServerCertificates.check(file, b, "AA:01"));

		ServerCertificates.trust(file, b, "BB:01");
		ServerCertificates.trust(file, a, "AA:02");
		assertEquals(Check.TRUSTED, ServerCertificates.check(file, a, "AA:02"));
		assertEquals(Check.CHANGED, ServerCertificates.check(file, a, "AA:01"));
		assertEquals(Check.TRUSTED, ServerCertificates.check(file, b, "BB:01"));
	}

	@Test public void localhostBehindEachSshServerIsAnotherServer()
	{
		assertEquals("jump1/127.0.0.1:3389", ServerCertificates.endpointVia("Jump1", "127.0.0.1", 3389));
		assertEquals("jump2/localhost:3389", ServerCertificates.endpointVia("jump2", "localhost", 3389));
		assertEquals("10.0.0.5:3389", ServerCertificates.endpointVia("jump1", "10.0.0.5", 3389));
		assertEquals("127.example.com:3389", ServerCertificates.endpointVia("jump1", "127.example.com", 3389));
	}

	@Test public void damagedFileMeansAskingAgain() throws Exception
	{
		File file = folder.newFile();
		Files.write(file.toPath(), "garbage\n\n[::1]:3389 CC:01\n".getBytes(StandardCharsets.UTF_8));
		assertEquals(Check.UNKNOWN, ServerCertificates.check(file, "garbage", "CC:01"));
		assertEquals(Check.TRUSTED, ServerCertificates.check(file, "[::1]:3389", "CC:01"));

		Files.write(file.toPath(), new byte[] { (byte)0xFF, (byte)0xFE, 0 });
		assertEquals(Check.UNKNOWN, ServerCertificates.check(file, "[::1]:3389", "CC:01"));
	}

	@Test public void readsPemAndFingerprint()
	{
		X509Certificate[] chain = ServerCertificates.parsePem(PEM + PEM);
		assertEquals(2, chain.length);
		assertEquals(FINGERPRINT, ServerCertificates.fingerprint(chain[0]));
		assertEquals(0, ServerCertificates.parsePem("not a certificate").length);
		assertEquals(0, ServerCertificates.parsePem("").length);
	}

	@Test public void hostMustBeNamedByTheCertificate()
	{
		X509Certificate c = ServerCertificates.parsePem(PEM)[0];
		assertTrue(ServerCertificates.matchesHost(c, "RDP.example.com"));
		assertTrue(ServerCertificates.matchesHost(c, "pc1.lab.example.com"));
		assertTrue(ServerCertificates.matchesHost(c, "192.0.2.10"));
		assertFalse(ServerCertificates.matchesHost(c, "192.0.2.11"));
		assertFalse(ServerCertificates.matchesHost(c, "example.com"));
		assertFalse(ServerCertificates.matchesHost(c, "rdp.example.com.evil.test"));
	}

	@Test public void wildcardCoversOneLabel()
	{
		assertTrue(ServerCertificates.matchesName("*.example.com", "a.example.com"));
		assertFalse(ServerCertificates.matchesName("*.example.com", "a.b.example.com"));
		assertFalse(ServerCertificates.matchesName("*.example.com", "example.com"));
		assertFalse(ServerCertificates.matchesName("*.example.com", ".example.com"));
	}

	@Test public void selfSignedIsNotPubliclyTrusted()
	{
		X509Certificate[] chain = ServerCertificates.parsePem(PEM);
		assertFalse(ServerCertificates.isPubliclyTrusted(chain, "rdp.example.com"));
		assertFalse(ServerCertificates.isPubliclyTrusted(new X509Certificate[0], "rdp.example.com"));
	}
}
