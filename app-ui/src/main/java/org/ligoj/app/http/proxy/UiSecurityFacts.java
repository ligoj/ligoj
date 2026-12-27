/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.http.proxy;

import java.net.InetAddress;
import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

/**
 * Security facts of the UI container, sent to the API security score. Holds classes and switches only, never a
 * secret or a URL.
 */
public class UiSecurityFacts {

	private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");

	/**
	 * The default API URL of the UI.
	 */
	private static final String DEFAULT_API_URL = "http://localhost:8081/ligoj-api/rest";

	private final String staticPart;

	/**
	 * Build the static facts from the UI settings, with the application defaults.
	 *
	 * @param environment The UI environment.
	 */
	public UiSecurityFacts(final Environment environment) {
		final var sameSite = environment.getProperty("server.servlet.session.cookie.same-site", "unset");
		this.staticPart = "mode=" + environment.getProperty("security", "Rest")
				+ ";preauth=" + StringUtils.isNotBlank(environment.getProperty("security.pre-auth-principal"))
				+ ";preauthcred=" + StringUtils.isNotBlank(environment.getProperty("security.pre-auth-credentials"))
				+ ";mfa=" + environment.getProperty("security.mfa.enabled", Boolean.class, true)
				+ ";endpoint=" + endpointClass(environment.getProperty("ligoj.endpoint.api.url", DEFAULT_API_URL))
				+ ";cookie=" + environment.getProperty("server.servlet.session.cookie.secure", Boolean.class, true)
				+ ";httponly=" + environment.getProperty("server.servlet.session.cookie.http-only", Boolean.class, true)
				+ ";samesite=" + sameSite.toLowerCase(Locale.ROOT)
				+ ";sessions=" + environment.getProperty("security.max-sessions", Integer.class, 1)
				+ ";apikeylogin=" + environment.getProperty("ligoj.security.login-by-api-key", Boolean.class, false)
				+ ";prod=" + environment.acceptsProfiles(Profiles.of("prod"));
	}

	/**
	 * Return the facts known at startup, in the header format.
	 *
	 * @return The facts, such as <code>mode=Rest;preauth=false;mfa=true;endpoint=https;cookie=true</code>.
	 */
	public String staticPart() {
		return staticPart;
	}

	/**
	 * Return the class of the API URL, without any DNS lookup.
	 *
	 * @param url The API URL.
	 * @return <code>https</code>, <code>http-private</code> for a private host, <code>http-public</code>, or
	 *         <code>unknown</code> when the URL cannot be read.
	 */
	public static String endpointClass(final String url) {
		final String host;
		final String scheme;
		try {
			final var uri = URI.create(StringUtils.trimToEmpty(url));
			host = uri.getHost();
			scheme = StringUtils.lowerCase(uri.getScheme());
		} catch (final IllegalArgumentException e) {
			return "unknown";
		}
		if (host == null) {
			return "unknown";
		}
		if ("https".equals(scheme)) {
			return "https";
		}
		return isPrivate(Strings.CS.removeEnd(Strings.CS.removeStart(host, "["), "]")) ? "http-private" : "http-public";
	}

	/**
	 * Indicate a host is on a private network, without any DNS lookup.
	 *
	 * @param host The host name or IP literal, without brackets.
	 * @return <code>true</code> for loopback, private IPv4, link-local, IPv6 unique-local, or a name without a dot.
	 */
	static boolean isPrivate(final String host) {
		if ("localhost".equals(host.toLowerCase(Locale.ROOT))) {
			return true;
		}
		if (!IPV4.matcher(host).matches() && !host.contains(":")) {
			// A name without a dot, such as a container name
			return !host.contains(".");
		}
		try {
			// Parses a literal only, never resolves a name
			final var address = InetAddress.ofLiteral(host);
			return address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
					|| address.getAddress().length == 16 && (address.getAddress()[0] & 0xfe) == 0xfc;
		} catch (final IllegalArgumentException e) {
			// Not a valid literal, such as 999.1.1.1
			return false;
		}
	}

	/**
	 * Indicate a client address is the local machine.
	 *
	 * @param address The client IP address.
	 * @return <code>true</code> for a loopback address.
	 */
	public static boolean isLoopback(final String address) {
		return address != null && (address.startsWith("127.") || "::1".equals(address)
				|| "0:0:0:0:0:0:0:1".equals(address) || "[::1]".equals(address));
	}
}
