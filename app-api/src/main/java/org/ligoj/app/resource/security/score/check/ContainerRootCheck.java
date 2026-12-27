/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.ArrayList;
import java.util.function.Supplier;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.stereotype.Component;

/**
 * The API and UI processes do not run as <code>root</code>.
 */
@Component
public class ContainerRootCheck extends AbstractSecurityCheck {

	/**
	 * Process user provider.
	 */
	Supplier<String> user = () -> System.getProperty("user.name");

	/**
	 * Constructor with the check identity.
	 */
	public ContainerRootCheck() {
		super("container-root", CheckCategory.PLATFORM, 1, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var root = new ArrayList<String>();
		if ("root".equals(user.get())) {
			root.add("api");
		}
		if (context.ui() != null && Boolean.TRUE.equals(context.ui().root())) {
			root.add("ui");
		}
		return (root.isEmpty() ? CheckResult.pass(this) : CheckResult.fail(this)).withItems(root);
	}
}
