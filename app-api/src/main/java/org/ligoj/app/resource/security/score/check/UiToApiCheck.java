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
 * The UI calls the API over HTTPS. Plain HTTP on a private network is partial.
 */
@Component
public class UiToApiCheck extends AbstractSecurityCheck {

	/**
	 * Constructor with the check identity.
	 */
	public UiToApiCheck() {
		super("ui-to-api", CheckCategory.TRANSPORT, 2, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var endpoint = context.ui() == null ? "" : String.valueOf(context.ui().endpoint());
		return switch (endpoint) {
			case "https" -> CheckResult.pass(this);
			case "http-private" -> CheckResult.partial(this, 0.5);
			case "http-public" -> CheckResult.fail(this);
			default -> CheckResult.unknown(this);
		};
	}
}
