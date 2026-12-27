/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.dao.system.AuthorizationRepository;
import org.ligoj.bootstrap.model.system.SystemRole;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The default role, granted to every user, is not an administrator role.
 */
@Component
public class UserRoleAdminCheck extends AbstractSecurityCheck {

	@Autowired
	private AuthorizationRepository authorizationRepository;

	/**
	 * Build the check.
	 */
	public UserRoleAdminCheck() {
		super("user-role-admin", CheckCategory.AUTHENTICATION, 3, 20);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		return authorizationRepository.findAdminApiRoles().contains(SystemRole.DEFAULT_ROLE) ? CheckResult.fail(this)
				: CheckResult.pass(this);
	}
}
