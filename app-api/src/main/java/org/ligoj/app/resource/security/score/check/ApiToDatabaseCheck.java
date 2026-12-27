/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.app.resource.security.score.HostClass;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import lombok.Setter;

/**
 * The API connects to its database over TLS. A plain connection on a private network is partial.
 */
@Component
public class ApiToDatabaseCheck extends AbstractSecurityCheck {

	@Autowired
	@Setter
	private DatabaseProbe probe;

	/**
	 * Constructor with the check identity.
	 */
	public ApiToDatabaseCheck() {
		super("api-to-database", CheckCategory.TRANSPORT, 2, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		return probe.tls().map(tls -> {
			if (tls) {
				return CheckResult.pass(this);
			}
			return HostClass.isPrivate(HostClass.hostOf(probe.url())) ? CheckResult.partial(this, 0.5)
					: CheckResult.fail(this);
		}).orElseGet(() -> CheckResult.unknown(this));
	}
}
