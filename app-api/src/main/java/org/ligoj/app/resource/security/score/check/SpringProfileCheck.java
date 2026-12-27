/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.ArrayList;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import lombok.Setter;

/**
 * The API and the UI run with the <code>prod</code> Spring profile: their security configurations are only loaded
 * with it.
 */
@Component
public class SpringProfileCheck extends AbstractSecurityCheck {

	@Autowired
	@Setter
	private Environment environment;

	/**
	 * Build the check.
	 */
	public SpringProfileCheck() {
		super("spring-profile", CheckCategory.PLATFORM, 3, 20);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var items = new ArrayList<String>();
		if (!environment.acceptsProfiles(Profiles.of("prod"))) {
			items.add("api");
		}
		final var ui = context.ui();
		final var uiProd = ui == null ? null : ui.prod();
		if (Boolean.FALSE.equals(uiProd)) {
			items.add("ui");
		}
		if (!items.isEmpty()) {
			return CheckResult.fail(this).withItems(items);
		}
		return uiProd == null ? CheckResult.unknown(this) : CheckResult.pass(this);
	}
}
