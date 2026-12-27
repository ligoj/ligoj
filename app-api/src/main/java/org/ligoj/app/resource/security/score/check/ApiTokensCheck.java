/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.model.system.SystemApiToken;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * API tokens expire within a year. A token without expiration is not compliant.
 */
@Component
public class ApiTokensCheck extends AbstractSecurityCheck {

	@PersistenceContext(unitName = "pu")
	private EntityManager em;

	/**
	 * Constructor with the check identity.
	 */
	public ApiTokensCheck() {
		super("api-tokens", CheckCategory.AUTHENTICATION, 1, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var limit = Instant.now().plus(365, ChronoUnit.DAYS);
		final var tokens = em.createQuery("FROM SystemApiToken", SystemApiToken.class).getResultList();
		final var lasting = tokens.stream().filter(t -> t.getExpiration() == null || t.getExpiration().isAfter(limit))
				.map(t -> t.getUser() + ":" + t.getName()).toList();
		return CheckResult.ratio(this, tokens.size() - lasting.size(), tokens.size()).withItems(lasting);
	}
}
