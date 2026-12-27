/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.stereotype.Component;

/**
 * The MFA switch of the UI is on, when Ligoj handles the login itself.
 */
@Component
public class MfaCheck extends AbstractSecurityCheck {

	/**
	 * Constructor with the check identity.
	 */
	public MfaCheck() {
		super("mfa", CheckCategory.AUTHENTICATION, 2, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var ui = context.ui();
		if (ui != null && ui.external()) {
			return CheckResult.na(this);
		}
		if (ui == null || ui.mfa() == null) {
			return CheckResult.unknown(this);
		}
		return ui.mfa() ? CheckResult.pass(this) : CheckResult.fail(this);
	}
}
