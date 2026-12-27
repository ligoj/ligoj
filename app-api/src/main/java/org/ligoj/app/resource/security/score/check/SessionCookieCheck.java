/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.ArrayList;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.stereotype.Component;

/**
 * The UI session cookie is protected: <code>Secure</code>, <code>HttpOnly</code>, and not sent along cross-site
 * requests (<code>SameSite</code> other than <code>None</code>). The attributes an older UI does not tell are not
 * judged.
 */
@Component
public class SessionCookieCheck extends AbstractSecurityCheck {

	/**
	 * Build the check.
	 */
	public SessionCookieCheck() {
		super("session-cookie", CheckCategory.AUTHENTICATION, 1, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var ui = context.ui();
		if (ui == null || ui.cookie() == null) {
			return CheckResult.unknown(this);
		}
		final var weak = new ArrayList<String>();
		if (!ui.cookie()) {
			weak.add("secure");
		}
		if (Boolean.FALSE.equals(ui.httponly())) {
			weak.add("http-only");
		}
		if ("none".equalsIgnoreCase(ui.samesite())) {
			weak.add("same-site");
		}
		return (weak.isEmpty() ? CheckResult.pass(this) : CheckResult.fail(this)).withItems(weak);
	}
}
