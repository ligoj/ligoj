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
 * A pre-authentication principal header comes with a credentials header the UI verifies, see
 * <code>security.pre-auth-credentials</code>. Without it, the principal header is trusted as is, and only network
 * rules forcing every request through the authenticating proxy protect the UI.
 */
@Component
public class PreauthCredentialsCheck extends AbstractSecurityCheck {

	/**
	 * Build the check.
	 */
	public PreauthCredentialsCheck() {
		super("preauth-credentials", CheckCategory.AUTHENTICATION, 1, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var ui = context.ui();
		if (ui == null || ui.preauth() == null) {
			return CheckResult.unknown(this);
		}
		if (!ui.preauth()) {
			return CheckResult.na(this);
		}
		if (ui.preauthcred() == null) {
			return CheckResult.unknown(this);
		}
		return ui.preauthcred() ? CheckResult.pass(this) : CheckResult.partial(this, 0.5);
	}
}
