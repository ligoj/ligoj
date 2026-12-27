/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.Arrays;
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
 * The API does not expose its heap dump: a dump holds the master password and every decrypted secret.
 */
@Component
public class ActuatorHeapdumpCheck extends AbstractSecurityCheck {

	private static final String HEAPDUMP = "heapdump";

	private static final String NONE = "none";

	@Autowired
	@Setter
	private Environment environment;

	/**
	 * Build the check.
	 */
	public ActuatorHeapdumpCheck() {
		super("actuator-heapdump", CheckCategory.SECRETS, 1, null);
	}

	private List<String> list(final String name, final String defaultValue) {
		return Arrays.stream(environment.getProperty(name, defaultValue).split(","))
				.map(v -> v.trim().toLowerCase(Locale.ROOT)).toList();
	}

	private boolean isAccessible() {
		final var defaultAccess = environment.getProperty("management.endpoints.enabled-by-default", Boolean.class,
				true) ? "unrestricted" : NONE;
		final var access = environment.getProperty("management.endpoint.heapdump.access",
				environment.getProperty("management.endpoints.access.default", defaultAccess));
		return !NONE.equalsIgnoreCase(access)
				&& environment.getProperty("management.endpoint.heapdump.enabled", Boolean.class, true);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var include = list("management.endpoints.web.exposure.include", "health");
		final var exposed = (include.contains("*") || include.contains(HEAPDUMP))
				&& !list("management.endpoints.web.exposure.exclude", "").contains(HEAPDUMP) && isAccessible();
		return exposed ? CheckResult.partial(this, 0.5).withItems(List.of(HEAPDUMP)) : CheckResult.pass(this);
	}
}
