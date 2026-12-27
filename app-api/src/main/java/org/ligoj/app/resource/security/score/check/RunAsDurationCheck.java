/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.Map;

import org.ligoj.app.resource.security.runas.RunAsPolicy;
import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The browser run-as lasts at most {@value #MAX_MINUTES} minutes: a longer window leaves an unattended administrator
 * browser acting as another user for longer. Disabled passes.
 */
@Component
public class RunAsDurationCheck extends AbstractSecurityCheck {

	/**
	 * Longest browser run-as not lowering the score, in minutes.
	 */
	static final int MAX_MINUTES = 20;

	@Autowired
	RunAsPolicy policy;

	/**
	 * Build the check.
	 */
	public RunAsDurationCheck() {
		super("run-as-duration", CheckCategory.AUTHENTICATION, 1, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var minutes = policy.getMaxMinutes();
		final var result = minutes <= MAX_MINUTES ? CheckResult.pass(this)
				: CheckResult.partial(this, (double) MAX_MINUTES / minutes);
		return result.withDetails(Map.of("minutes", minutes));
	}
}
