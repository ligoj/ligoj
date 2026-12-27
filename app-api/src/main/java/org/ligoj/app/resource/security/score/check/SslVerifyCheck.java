/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.function.Function;

import org.apache.commons.lang3.StringUtils;
import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.stereotype.Component;

/**
 * The TLS certificates of the tools are verified: the system property <code>ligoj.sslVerify</code> set to any value
 * other than <code>true</code>, such as <code>false</code>, turns off the verification of every HTTP connection made by
 * the API and its plug-ins.
 */
@Component
public class SslVerifyCheck extends AbstractSecurityCheck {

	/**
	 * System property resolver.
	 */
	Function<String, String> systemProperty = System::getProperty;

	/**
	 * Build the check.
	 */
	public SslVerifyCheck() {
		super("ssl-verify", CheckCategory.TRANSPORT, 2, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		// As bootstrap reads it: a defined value other than "true" disables the verification
		final var value = systemProperty.apply("ligoj.sslVerify");
		return StringUtils.isBlank(value) || Boolean.parseBoolean(value) ? CheckResult.pass(this)
				: CheckResult.fail(this);
	}
}
