/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.http.proxy;

import java.io.Serializable;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import lombok.extern.slf4j.Slf4j;

/**
 * Browser run-as granted to an administrator by the API. Held in the HTTP session until it expires, is stopped, or
 * the session ends.
 *
 * @param user              The user to run as.
 * @param by                The administrator, as the API knows them.
 * @param expires           The end of the run-as, epoch milliseconds.
 * @param restrictedMethods The HTTP methods the API refuses during a run-as, when granted.
 */
@Slf4j
public record RunAs(String user, String by, long expires, List<String> restrictedMethods) implements Serializable {

	/**
	 * Session attribute holding the run-as.
	 */
	public static final String SESSION_ATTRIBUTE = "ligoj.run-as";

	/**
	 * Response header telling the browser a run-as is active, valued with its end, epoch milliseconds.
	 */
	public static final String HEADER = "X-Ligoj-Run-As";

	/**
	 * API request header naming the administrator running as the authenticated user.
	 */
	public static final String VIA_USER_HEADER = "x-api-via-user";

	/**
	 * Request header of the front end, valued with the end of the run-as its tab shows, or {@link #NONE}.
	 */
	public static final String EXPECT_HEADER = "X-Ligoj-Run-As-Expect";

	/**
	 * {@link #EXPECT_HEADER} value of a tab showing no run-as.
	 */
	public static final String NONE = "none";

	/**
	 * Return the remaining time.
	 *
	 * @return The remaining milliseconds, <code>0</code> once expired.
	 */
	public long remaining() {
		return Math.max(0, expires - System.currentTimeMillis());
	}

	/**
	 * Return the active run-as of the request session. An expired run-as is removed from the session.
	 *
	 * @param request The request.
	 * @return The active run-as, or <code>null</code>.
	 */
	public static RunAs active(final HttpServletRequest request) {
		final var session = request.getSession(false);
		if (session == null || !(session.getAttribute(SESSION_ATTRIBUTE) instanceof RunAs runAs)) {
			return null;
		}
		if (runAs.remaining() == 0) {
			session.removeAttribute(SESSION_ATTRIBUTE);
			log.info("Run-as {} by {} expired", runAs.user(), runAs.by());
			return null;
		}
		return runAs;
	}
}
