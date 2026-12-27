/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.Map;

import org.ligoj.app.model.ParameterType;
import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.app.resource.security.score.SecretNames;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Text parameters named like a secret, and holding a value, are declared secured by their plugin. A parameter that is
 * not secured is stored in clear text whatever the administrator does.
 */
@Component
public class SecretNotSecuredCheck extends AbstractSecurityCheck {

	@Autowired
	private ParameterRows rows;

	/**
	 * Constructor with the check identity.
	 */
	public SecretNotSecuredCheck() {
		super("secret-not-secured", CheckCategory.SECRETS, 2, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var secrets = rows.all(context).stream()
				.filter(r -> r.type() == ParameterType.TEXT && SecretNames.matches(r.parameter())).toList();
		final var all = secrets.stream().map(ParameterRow::parameter).distinct().toList();
		final var notSecured = secrets.stream().filter(r -> !r.secured()).map(ParameterRow::parameter).distinct()
				.toList();
		return CheckResult.ratio(this, all.size() - notSecured.size(), all.size())
				.withDetails(Map.of("parameters", all.size())).withItems(notSecured);
	}
}
