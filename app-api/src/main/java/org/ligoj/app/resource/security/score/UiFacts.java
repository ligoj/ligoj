/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.HashMap;

import org.apache.commons.lang3.StringUtils;

/**
 * Facts about the UI container, sent by the UI proxy in the {@value SecurityScoreResource#UI_FACTS_HEADER} header on
 * the score path only. Parsed leniently: an unreadable field is <code>null</code>.
 *
 * @param mode     The UI login mode: <code>Rest</code>, <code>Trusted</code> or <code>OAuth2Bff</code>.
 * @param preauth  The pre-authentication header is configured.
 * @param mfa      The MFA switch of the UI.
 * @param endpoint The class of the API URL used by the UI: <code>https</code>, <code>http-private</code> or
 *                 <code>http-public</code>.
 * @param cookie   The session cookie is marked secure.
 * @param scheme   The scheme of the request received by the UI.
 * @param client   The client address class: <code>loopback</code> or <code>remote</code>.
 * @param debug       Security or HTTP logs of the UI are at debug level.
 * @param root        The UI process runs as root.
 * @param prod        The UI runs with the <code>prod</code> Spring profile.
 * @param sessions    The maximum sessions of a user, not positive when unlimited.
 * @param httponly    The session cookie is HTTP only.
 * @param samesite    The <code>SameSite</code> attribute of the session cookie: <code>lax</code>, <code>strict</code>,
 *                    <code>none</code> or <code>unset</code>.
 * @param apikeylogin The login by API key from the URL is enabled.
 * @param preauthcred The pre-authentication credentials header is configured.
 */
public record UiFacts(String mode, Boolean preauth, Boolean mfa, String endpoint, Boolean cookie, String scheme,
		String client, Boolean debug, Boolean root, Boolean prod, Integer sessions, Boolean httponly, String samesite,
		Boolean apikeylogin, Boolean preauthcred) {

	/**
	 * Parse the header value.
	 *
	 * @param header The header value, such as <code>mode=Rest;preauth=false;mfa=true</code>.
	 * @return The facts, <code>null</code> when the header is blank.
	 */
	public static UiFacts parse(final String header) {
		if (StringUtils.isBlank(header)) {
			return null;
		}
		final var values = new HashMap<String, String>();
		for (final var pair : header.split(";")) {
			final var index = pair.indexOf('=');
			if (index > 0) {
				values.put(pair.substring(0, index).trim(), StringUtils.trimToNull(pair.substring(index + 1)));
			}
		}
		return new UiFacts(values.get("mode"), bool(values.get("preauth")), bool(values.get("mfa")),
				values.get("endpoint"), bool(values.get("cookie")), values.get("scheme"), values.get("client"),
				bool(values.get("debug")), bool(values.get("root")), bool(values.get("prod")),
				integer(values.get("sessions")), bool(values.get("httponly")), values.get("samesite"),
				bool(values.get("apikeylogin")), bool(values.get("preauthcred")));
	}

	private static Integer integer(final String value) {
		try {
			return value == null ? null : Integer.valueOf(value);
		} catch (final NumberFormatException e) {
			return null;
		}
	}

	private static Boolean bool(final String value) {
		if ("true".equalsIgnoreCase(value)) {
			return Boolean.TRUE;
		}
		return "false".equalsIgnoreCase(value) ? Boolean.FALSE : null;
	}

	/**
	 * Indicate the login is delegated to an external identity provider: OIDC through the UI, or a pre-authentication
	 * header set by a proxy.
	 *
	 * @return <code>true</code> when the login is external.
	 */
	public boolean external() {
		return "OAuth2Bff".equals(mode) || Boolean.TRUE.equals(preauth);
	}
}
