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
 * The browser reaches Ligoj over HTTPS. The page tells its own scheme; without it, the scheme received by the UI is
 * used. Plain HTTP on the local machine is partial. <code>forwardedProto</code> is <code>false</code> when the browser
 * uses HTTPS but the UI receives HTTP: the TLS proxy does not send <code>X-Forwarded-Proto</code>.
 */
@Component
public class BrowserHttpsCheck extends AbstractSecurityCheck {

	/**
	 * Constructor with the check identity.
	 */
	public BrowserHttpsCheck() {
		super("browser-https", CheckCategory.TRANSPORT, 3, 50);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var browser = context.browser();
		final var ui = context.ui();
		final var uiScheme = ui == null ? null : ui.scheme();
		if (browser == null) {
			if (uiScheme == null) {
				return CheckResult.unknown(this);
			}
			if ("https".equals(uiScheme)) {
				return CheckResult.pass(this);
			}
			return "loopback".equals(ui.client()) ? CheckResult.partial(this, 0.5) : CheckResult.fail(this);
		}
		return switch (browser) {
			case "https" -> uiScheme == null ? CheckResult.pass(this)
					: CheckResult.pass(this).withDetails(Map.of("forwardedProto", "https".equals(uiScheme)));
			case "http-loopback" -> CheckResult.partial(this, 0.5);
			case "http" -> CheckResult.fail(this);
			default -> CheckResult.unknown(this);
		};
	}
}
