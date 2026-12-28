/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.model.system.SystemAuthorization;
import org.ligoj.bootstrap.model.system.SystemAuthorization.AuthorizationType;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * A role granted the <code>.*</code> pattern of a type, API or UI, holds no other authorization of this type that the
 * wildcard already covers: same method, or any method when the wildcard has none. Such an authorization is either
 * redundant or a typo for an intended restriction. The same authorization stored several times counts once, as in the
 * role administration.
 */
@Component
public class MixedPermissionsCheck extends AbstractSecurityCheck {

	private static final String WILDCARD = ".*";

	@PersistenceContext(unitName = "pu")
	private EntityManager em;

	/**
	 * What an authorization grants, whatever its stored row.
	 */
	private record Grant(String role, AuthorizationType type, String method, String pattern) {

		private boolean isWildcard() {
			return WILDCARD.equals(pattern);
		}

		/**
		 * Indicate this wildcard already grants the other authorization.
		 */
		private boolean covers(final Grant other) {
			return !equals(other) && role.equals(other.role) && type == other.type
					&& (method == null || method.equals(other.method));
		}

		private String item() {
			return role + " " + type.name().toLowerCase(Locale.ROOT) + " " + Objects.toString(method, "ALL") + " "
					+ pattern;
		}
	}

	/**
	 * Build the check.
	 */
	public MixedPermissionsCheck() {
		super("mixed-permissions", CheckCategory.AUTHENTICATION, 1, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var grants = em
				.createQuery("FROM SystemAuthorization a JOIN FETCH a.role", SystemAuthorization.class).getResultStream()
				.map(a -> new Grant(a.getRole().getName(), a.getType(), a.getMethod(), a.getPattern()))
				.collect(Collectors.toSet());
		final var wildcards = grants.stream().filter(Grant::isWildcard).toList();
		final var redundant = grants.stream().filter(g -> wildcards.stream().anyMatch(w -> w.covers(g))).toList();
		final var wildcardRoles = wildcards.stream().map(Grant::role).distinct().count();
		final var mixedRoles = redundant.stream().map(Grant::role).distinct().count();
		return CheckResult.ratio(this, wildcardRoles - mixedRoles, wildcardRoles)
				.withItems(redundant.stream().map(Grant::item).toList());
	}
}
