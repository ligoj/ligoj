/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.model.system.SystemApiToken;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * The API tokens of the administrators expire: such a token acts with all the rights of its owner.
 */
@Component
public class AdminApiTokensCheck extends AbstractSecurityCheck {

	@PersistenceContext(unitName = "pu")
	private EntityManager em;

	@Autowired
	private Admins admins;

	/**
	 * Build the check.
	 */
	public AdminApiTokensCheck() {
		super("admin-api-tokens", CheckCategory.AUTHENTICATION, 2, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var logins = admins.logins(context);
		if (logins.isEmpty()) {
			return CheckResult.na(this);
		}
		final var tokens = em.createQuery("FROM SystemApiToken WHERE user IN :logins", SystemApiToken.class)
				.setParameter("logins", logins).getResultList();
		final var lasting = tokens.stream().filter(t -> t.getExpiration() == null)
				.map(t -> t.getUser() + ":" + t.getName()).toList();
		return CheckResult.ratio(this, tokens.size() - lasting.size(), tokens.size()).withItems(lasting);
	}
}
