package com.freerdp.freerdpcore.services;

import android.content.Context;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * Certificates of RDP and VNC servers. A certificate that Android itself trusts for the
 * server's name is accepted; any other one (self-signed, as on most Windows servers) is
 * remembered by its fingerprint once the user accepted it, and a different one later is
 * reported as changed. One "host:port fingerprint" line each, in private storage.
 */
public final class ServerCertificates
{
	public enum Check
	{
		TRUSTED,
		UNKNOWN,
		CHANGED
	}

	private static final String FILE = "known_certificates";
	private static final Object LOCK = new Object();

	private ServerCertificates()
	{
	}

	/** The key a server is remembered under. */
	public static String endpoint(String host, long port)
	{
		return host.toLowerCase(Locale.ROOT) + ":" + port;
	}

	/**
	 * The key of a server reached through the SSH server {@code jumpHost}. "localhost" is a
	 * different computer behind each of them, so there the SSH server is part of the key.
	 */
	public static String endpointVia(String jumpHost, String host, long port)
	{
		boolean loopback = host.equalsIgnoreCase("localhost") || host.equals("::1") ||
		                   host.matches("127\\.[0-9.]+");
		return endpoint(loopback ? jumpHost + "/" + host : host, port);
	}

	/** Certificates of a PEM text, the server's own first; empty if there are none. */
	public static X509Certificate[] parsePem(String pem)
	{
		try
		{
			Collection<? extends java.security.cert.Certificate> all =
			    CertificateFactory.getInstance("X.509").generateCertificates(
			        new ByteArrayInputStream(pem.getBytes(StandardCharsets.US_ASCII)));
			List<X509Certificate> result = new ArrayList<>();
			for (java.security.cert.Certificate c : all)
				result.add((X509Certificate)c);
			return result.toArray(new X509Certificate[0]);
		}
		catch (Exception e)
		{
			return new X509Certificate[0];
		}
	}

	/** SHA-256 as "AB:CD:…", the form Windows and browsers show. */
	public static String fingerprint(X509Certificate certificate)
	{
		try
		{
			byte[] digest =
			    MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded());
			StringBuilder sb = new StringBuilder();
			for (byte b : digest)
			{
				if (sb.length() > 0)
					sb.append(':');
				sb.append(String.format(Locale.ROOT, "%02X", b));
			}
			return sb.toString();
		}
		catch (Exception e)
		{
			throw new IllegalStateException(e);
		}
	}

	public static Check check(Context context, String endpoint, String fingerprint)
	{
		return check(file(context), endpoint, fingerprint);
	}

	static Check check(File file, String endpoint, String fingerprint)
	{
		String known;
		synchronized (LOCK)
		{
			known = read(file).get(endpoint);
		}
		if (known == null)
			return Check.UNKNOWN;
		return known.equalsIgnoreCase(fingerprint) ? Check.TRUSTED : Check.CHANGED;
	}

	/** Remembers the certificate, replacing an older one of the same server. */
	public static void trust(Context context, String endpoint, String fingerprint)
	{
		trust(file(context), endpoint, fingerprint);
	}

	static void trust(File file, String endpoint, String fingerprint)
	{
		synchronized (LOCK)
		{
			Map<String, String> all = read(file);
			all.put(endpoint, fingerprint);
			write(file, all);
		}
	}

	private static String format(Map<String, String> all)
	{
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<String, String> e : all.entrySet())
			sb.append(e.getKey()).append(' ').append(e.getValue()).append('\n');
		return sb.toString();
	}

	private static void write(File file, Map<String, String> all)
	{
		try (FileOutputStream out = new FileOutputStream(file))
		{
			out.write(format(all).getBytes(StandardCharsets.UTF_8));
		}
		catch (IOException e)
		{
			// not remembered: the user is asked again next time
		}
	}

	/** All remembered certificates, for a backup. */
	public static String exportText(Context context)
	{
		synchronized (LOCK)
		{
			return format(read(file(context)));
		}
	}

	/** Replaces the remembered certificates with those of a backup. */
	public static void importText(Context context, String text)
	{
		synchronized (LOCK)
		{
			write(file(context), parse(Arrays.asList(text.split("\n"))));
		}
	}

	private static File file(Context context)
	{
		return new File(context.getFilesDir(), FILE);
	}

	private static Map<String, String> read(File file)
	{
		try
		{
			if (file.exists())
				return parse(Files.readAllLines(file.toPath(), StandardCharsets.UTF_8));
		}
		catch (IOException e)
		{
			// unreadable: treated as empty, so the user is asked
		}
		return new LinkedHashMap<>();
	}

	private static Map<String, String> parse(List<String> lines)
	{
		Map<String, String> all = new LinkedHashMap<>();
		for (String line : lines)
		{
			int space = line.lastIndexOf(' ');
			if (space > 0)
				all.put(line.substring(0, space), line.substring(space + 1).trim());
		}
		return all;
	}

	/** Whether Android's own authorities vouch for this certificate and it names the host. */
	public static boolean isPubliclyTrusted(X509Certificate[] chain, String host)
	{
		if (chain.length == 0 || !matchesHost(chain[0], host))
			return false;
		try
		{
			TrustManagerFactory factory =
			    TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
			factory.init((KeyStore)null);
			for (TrustManager manager : factory.getTrustManagers())
			{
				if (manager instanceof X509TrustManager)
				{
					((X509TrustManager)manager)
					    .checkServerTrusted(chain, chain[0].getPublicKey().getAlgorithm());
					return true;
				}
			}
		}
		catch (Exception e)
		{
			// not trusted
		}
		return false;
	}

	static boolean matchesHost(X509Certificate certificate, String host)
	{
		try
		{
			Collection<List<?>> names = certificate.getSubjectAlternativeNames();
			if (names == null)
				return false;
			for (List<?> name : names)
			{
				int type = (Integer)name.get(0);
				if (type == 2 && matchesName((String)name.get(1), host))
					return true;
				// only a literal address: never look a name up here
				if (type == 7 && host.matches("[0-9.]+|.*:.*") &&
				    InetAddress.getByName((String)name.get(1)).equals(InetAddress.getByName(host)))
					return true;
			}
		}
		catch (Exception e)
		{
			// no usable names
		}
		return false;
	}

	/** "*.example.com" covers exactly one label. */
	static boolean matchesName(String pattern, String host)
	{
		String p = pattern.toLowerCase(Locale.ROOT);
		String h = host.toLowerCase(Locale.ROOT);
		if (!p.startsWith("*."))
			return p.equals(h);
		int dot = h.indexOf('.');
		return dot > 0 && h.substring(dot).equals(p.substring(1));
	}
}
