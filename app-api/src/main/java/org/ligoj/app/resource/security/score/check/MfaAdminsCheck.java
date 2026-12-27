/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.dao.system.SystemMfaDeviceRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Every administrator has registered an MFA device. MFA is opt-in per user: the switch alone protects nobody.
 */
@Component
public class MfaAdminsCheck extends AbstractSecurityCheck {

	@Autowired
	private Admins admins;

	@Autowired
	private SystemMfaDeviceRepository deviceRepository;

	/**
	 * Constructor with the check identity.
	 */
	public MfaAdminsCheck() {
		super("mfa-admins", CheckCategory.AUTHENTICATION, 3, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var ui = context.ui();
		if (ui != null && (ui.external() || Boolean.FALSE.equals(ui.mfa()))) {
			return CheckResult.na(this);
		}
		if (ui == null || ui.mfa() == null) {
			return CheckResult.unknown(this);
		}
		final var logins = admins.logins(context);
		final var without = logins.stream().filter(l -> deviceRepository.countByUser(l) == 0).toList();
		return CheckResult.ratio(this, logins.size() - without.size(), logins.size()).withItems(without);
	}
}
