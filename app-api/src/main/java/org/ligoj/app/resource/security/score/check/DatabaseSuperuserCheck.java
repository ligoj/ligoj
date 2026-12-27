/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import lombok.Setter;

/**
 * The database user of the API is not a superuser: Ligoj needs its own schema only.
 */
@Component
public class DatabaseSuperuserCheck extends AbstractSecurityCheck {

	@Autowired
	@Setter
	private DatabaseProbe probe;

	/**
	 * Constructor with the check identity.
	 */
	public DatabaseSuperuserCheck() {
		super("database-superuser", CheckCategory.TRANSPORT, 2, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		return probe.superuser().map(s -> s ? CheckResult.fail(this) : CheckResult.pass(this))
				.orElseGet(() -> CheckResult.unknown(this));
	}
}
