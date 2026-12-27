/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.model.system.SystemAuthorization;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * A role granted the <code>.*</code> pattern of a type, API or UI, holds no other authorization of this type that the
 * wildcard already covers: same method, or any method when the wildcard has none. Such an authorization is either
 * redundant or a typo for an intended restriction.
 */
@Component
public class MixedPermissionsCheck extends AbstractSecurityCheck {

	private static final String WILDCARD = ".*";

	@PersistenceContext(unitName = "pu")
	private EntityManager em;

	/**
	 * Build the check.
	 */
	public MixedPermissionsCheck() {
		super("mixed-permissions", CheckCategory.AUTHENTICATION, 1, null);
	}

	private static boolean covers(final SystemAuthorization wildcard, final SystemAuthorization other) {
		return wildcard != other && WILDCARD.equals(wildcard.getPattern())
				&& wildcard.getRole().getId().equals(other.getRole().getId()) && wildcard.getType() == other.getType()
				&& (wildcard.getMethod() == null || wildcard.getMethod().equals(other.getMethod()));
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final List<SystemAuthorization> all = em
				.createQuery("FROM SystemAuthorization a JOIN FETCH a.role", SystemAuthorization.class).getResultList();
		final var redundant = all.stream().filter(a -> all.stream().anyMatch(w -> covers(w, a))).toList();
		final var mixedRoles = redundant.stream().map(a -> a.getRole().getName()).collect(Collectors.toSet());
		final var wildcardRoles = all.stream().filter(a -> WILDCARD.equals(a.getPattern()))
				.map(a -> a.getRole().getName()).collect(Collectors.toSet());
		return CheckResult.ratio(this, wildcardRoles.size() - mixedRoles.size(), wildcardRoles.size())
				.withItems(redundant.stream().map(a -> a.getRole().getName() + " "
						+ a.getType().name().toLowerCase(Locale.ROOT) + " " + Objects.toString(a.getMethod(), "ALL") + " "
						+ a.getPattern()).toList());
	}
}
