/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.Map;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Few administrators: up to 3 passes, up to 10 is partial, more fails.
 */
@Component
public class AdminsCheck extends AbstractSecurityCheck {

	@Autowired
	private Admins admins;

	/**
	 * Constructor with the check identity.
	 */
	public AdminsCheck() {
		super("admins", CheckCategory.AUTHENTICATION, 1, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var logins = admins.logins(context);
		final var count = logins.size();
		final CheckResult result;
		if (count == 0) {
			return CheckResult.na(this);
		} else if (count <= 3) {
			result = CheckResult.pass(this);
		} else if (count <= 10) {
			result = CheckResult.partial(this, 0.5);
		} else {
			result = CheckResult.fail(this);
		}
		return result.withDetails(Map.of("admins", count)).withItems(logins);
	}
}
