/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

/**
 * Metrics of Ligoj itself. A part is <code>null</code> when it could not be read.
 *
 * @param users    The activity of the accounts.
 * @param database The size of the database.
 * @param identity The identity data.
 */
public record MetricsVo(UserMetricsVo users, DatabaseMetricsVo database, IdentityMetricsVo identity) {
}
