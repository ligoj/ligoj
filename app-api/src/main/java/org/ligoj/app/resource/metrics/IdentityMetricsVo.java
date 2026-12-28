/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.time.Instant;

/**
 * Identity data known by the API.
 *
 * @param lastFullRead The last full read of the identity server, <code>null</code> when unknown: an identity provider
 *                     without copy in the database.
 * @param users        The number of users.
 * @param groups       The number of groups.
 */
public record IdentityMetricsVo(Instant lastFullRead, long users, long groups) {
}
