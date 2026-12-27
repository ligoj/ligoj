/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import org.apache.commons.lang3.ArrayUtils;
import org.ligoj.app.iam.IamProvider;
import org.ligoj.app.iam.empty.EmptyUserRepository;
import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import lombok.Setter;

/**
 * A password login is checked by a real identity provider: the fail-safe empty one accepts any password. It is used
 * without any identity plug-in, and by plugin-iam-node when no primary node is usable.
 */
@Component
public class IamProviderCheck extends AbstractSecurityCheck {

	@Autowired(required = false)
	@Setter
	private IamProvider[] iamProvider;

	/**
	 * Build the check.
	 */
	public IamProviderCheck() {
		super("iam-provider", CheckCategory.AUTHENTICATION, 3, 20);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var ui = context.ui();
		if (ui == null || ui.mode() == null) {
			return CheckResult.unknown(this);
		}
		if ("Trusted".equals(ui.mode()) || ui.external()) {
			// No password checked by the API
			return CheckResult.na(this);
		}
		if (ArrayUtils.isEmpty(iamProvider)) {
			return CheckResult.unknown(this);
		}
		return iamProvider[0].getConfiguration().getUserRepository() instanceof EmptyUserRepository
				? CheckResult.fail(this)
				: CheckResult.pass(this);
	}
}
