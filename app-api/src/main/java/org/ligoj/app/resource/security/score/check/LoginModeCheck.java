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
 * The UI does not run in <code>Trusted</code> mode, where any login is accepted without a password.
 */
@Component
public class LoginModeCheck extends AbstractSecurityCheck {

	/**
	 * Constructor with the check identity.
	 */
	public LoginModeCheck() {
		super("login-mode", CheckCategory.AUTHENTICATION, 3, 20);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		if (context.ui() == null || context.ui().mode() == null) {
			return CheckResult.unknown(this);
		}
		final var mode = context.ui().mode();
		return ("Trusted".equals(mode) ? CheckResult.fail(this) : CheckResult.pass(this))
				.withDetails(Map.of("mode", mode));
	}
}
