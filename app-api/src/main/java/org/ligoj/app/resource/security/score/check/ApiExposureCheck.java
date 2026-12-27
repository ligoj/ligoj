/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.net.InetAddress;
import java.util.List;
import java.util.Objects;

import org.apache.commons.lang3.Strings;
import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import lombok.Setter;

/**
 * The API listens on the loopback interface only: it trusts the user identity header sent by the UI, so whoever
 * reaches its port acts as any user. A wider address needs network rules restricting the port to the UI.
 */
@Component
public class ApiExposureCheck extends AbstractSecurityCheck {

	@Autowired
	@Setter
	private Environment environment;

	/**
	 * Build the check.
	 */
	public ApiExposureCheck() {
		super("api-exposure", CheckCategory.TRANSPORT, 2, null);
	}

	private static boolean isLoopback(final String address) {
		if ("localhost".equalsIgnoreCase(address)) {
			return true;
		}
		try {
			return InetAddress.ofLiteral(Strings.CS.removeEnd(Strings.CS.removeStart(address, "["), "]"))
					.isLoopbackAddress();
		} catch (final IllegalArgumentException e) {
			// A host name
			return false;
		}
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var address = environment.getProperty("server.address");
		if (address != null && isLoopback(address)) {
			return CheckResult.pass(this);
		}
		return CheckResult.partial(this, 0.5).withItems(List.of(Objects.toString(address, "*")));
	}
}
