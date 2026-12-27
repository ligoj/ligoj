/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import lombok.Setter;

/**
 * The database password is not the default <code>ligoj</code> of the application properties.
 */
@Component
public class DatabasePasswordCheck extends AbstractSecurityCheck {

	@Autowired
	@Setter
	private Environment environment;

	/**
	 * Constructor with the check identity.
	 */
	public DatabasePasswordCheck() {
		super("database-password", CheckCategory.SECRETS, 2, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var password = environment.getProperty("jdbc.password");
		if (password == null) {
			return CheckResult.unknown(this);
		}
		return "ligoj".equals(password) ? CheckResult.fail(this) : CheckResult.pass(this);
	}
}
