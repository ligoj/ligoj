/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.util.List;

/**
 * Activity of the accounts.
 *
 * @param total        The number of accounts: an account is created at the first sign-in, or by an administrator.
 * @param active       The accounts used in the last 30 days.
 * @param dormant      The accounts unused for 180 days, the oldest first.
 * @param never        The accounts created by an administrator, never used.
 * @param admins       The number of administrators, with an account or not.
 * @param absentAdmins The administrators who never signed in, with an account or not.
 */
public record UserMetricsVo(long total, long active, Logins dormant, Logins never, int admins, Logins absentAdmins) {

	/**
	 * A limited list of logins.
	 *
	 * @param count  The number of all logins.
	 * @param logins The first ones.
	 */
	public record Logins(long count, List<String> logins) {
	}
}
