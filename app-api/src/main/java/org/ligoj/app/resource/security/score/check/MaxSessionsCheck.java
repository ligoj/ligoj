/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.Map;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.stereotype.Component;

/**
 * A user holds one session at a time, see the UI setting <code>security.max-sessions</code>: a stolen session then
 * ends when its owner logs in again.
 */
@Component
public class MaxSessionsCheck extends AbstractSecurityCheck {

	/**
	 * Build the check.
	 */
	public MaxSessionsCheck() {
		super("max-sessions", CheckCategory.AUTHENTICATION, 1, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var sessions = context.ui() == null ? null : context.ui().sessions();
		if (sessions == null) {
			return CheckResult.unknown(this);
		}
		final CheckResult result;
		if (sessions == 1) {
			result = CheckResult.pass(this);
		} else if (sessions > 1) {
			result = CheckResult.partial(this, 0.5);
		} else {
			// Unlimited
			result = CheckResult.fail(this);
		}
		return result.withDetails(Map.of("sessions", sessions));
	}
}
