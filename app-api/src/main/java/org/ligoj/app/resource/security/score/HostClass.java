/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.net.InetAddress;
import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

/**
 * Classify a host name without any DNS lookup.
 */
public final class HostClass {

	private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");

	private HostClass() {
		// Utility class
	}

	/**
	 * Return the address of an IP literal, never resolving a name.
	 */
	private static InetAddress literal(final String host) {
		final var bare = Strings.CS.removeEnd(Strings.CS.removeStart(host, "["), "]");
		if (!IPV4.matcher(bare).matches() && !bare.contains(":")) {
			return null;
		}
		try {
			// Parses a literal only, never resolves a name
			return InetAddress.ofLiteral(bare);
		} catch (final IllegalArgumentException e) {
			// Not a valid literal, such as 999.1.1.1
			return null;
		}
	}

	/**
	 * Indicate the host is the local machine.
	 *
	 * @param host The host name or IP literal.
	 * @return <code>true</code> for <code>localhost</code> and loopback addresses.
	 */
	public static boolean isLoopback(final String host) {
		if (StringUtils.isBlank(host)) {
			return false;
		}
		if ("localhost".equals(host.toLowerCase(Locale.ROOT))) {
			return true;
		}
		final var address = literal(host);
		return address != null && address.isLoopbackAddress();
	}

	/**
	 * Indicate the host is on a private network: loopback, private IPv4, link-local, IPv6 unique-local, or a name
	 * without a dot, such as a container name.
	 *
	 * @param host The host name or IP literal.
	 * @return <code>true</code> when the host is private.
	 */
	public static boolean isPrivate(final String host) {
		if (StringUtils.isBlank(host)) {
			return false;
		}
		final var address = literal(host);
		if (address == null) {
			// A name without a dot, such as a container name
			return !host.contains(".");
		}
		return address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
				|| (address.getAddress().length == 16 && (address.getAddress()[0] & 0xfe) == 0xfc);
	}

	/**
	 * Return the host of a URL, JDBC URLs included.
	 *
	 * @param url The URL, such as <code>jdbc:postgresql://ligoj-db:5432/ligoj</code>.
	 * @return The host, <code>null</code> when the URL cannot be read.
	 */
	public static String hostOf(final String url) {
		if (url == null) {
			return null;
		}
		try {
			final var host = URI.create(Strings.CS.removeStart(url.trim(), "jdbc:")).getHost();
			return host == null ? null : Strings.CS.removeEnd(Strings.CS.removeStart(host, "["), "]");
		} catch (final IllegalArgumentException e) {
			return null;
		}
	}
}
