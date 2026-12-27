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
 * The login by API key from the URL is off, see the UI setting <code>ligoj.security.login-by-api-key</code>: the
 * keys would end in the browser history, the proxy logs and the referrer headers.
 */
@Component
public class ApiKeyLoginCheck extends AbstractSecurityCheck {

	/**
	 * Build the check.
	 */
	public ApiKeyLoginCheck() {
		super("api-key-login", CheckCategory.AUTHENTICATION, 1, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var enabled = context.ui() == null ? null : context.ui().apikeylogin();
		if (enabled == null) {
			return CheckResult.unknown(this);
		}
		return enabled ? CheckResult.fail(this) : CheckResult.pass(this);
	}
}
