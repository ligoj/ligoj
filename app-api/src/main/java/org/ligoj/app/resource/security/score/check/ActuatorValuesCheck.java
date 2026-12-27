/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import lombok.Setter;

/**
 * The actuator <code>env</code> and <code>configprops</code> endpoints mask the property values. <code>ALWAYS</code>
 * shows every value, secrets included, and fails; <code>WHEN_AUTHORIZED</code> is partial.
 */
@Component
public class ActuatorValuesCheck extends AbstractSecurityCheck {

	private static final List<String> ENDPOINTS = List.of("configprops", "env");

	@Autowired
	@Setter
	private Environment environment;

	/**
	 * Constructor with the check identity.
	 */
	public ActuatorValuesCheck() {
		super("actuator-values", CheckCategory.SECRETS, 1, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var always = new ArrayList<String>();
		final var authorized = new ArrayList<String>();
		for (final var endpoint : ENDPOINTS) {
			final var show = environment.getProperty("management.endpoint." + endpoint + ".show-values", "NEVER")
					.toUpperCase(Locale.ROOT).replace('-', '_');
			if ("ALWAYS".equals(show)) {
				always.add(endpoint);
			} else if ("WHEN_AUTHORIZED".equals(show)) {
				authorized.add(endpoint);
			}
		}
		final var shown = new ArrayList<>(always);
		shown.addAll(authorized);
		final CheckResult result;
		if (!always.isEmpty()) {
			result = CheckResult.fail(this);
		} else if (authorized.isEmpty()) {
			return CheckResult.pass(this);
		} else {
			result = CheckResult.partial(this, 0.5);
		}
		return result.withItems(shown);
	}
}
