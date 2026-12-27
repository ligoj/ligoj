/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.ArrayUtils;
import org.ligoj.app.iam.IamProvider;

import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.dao.system.AuthorizationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.Getter;
import lombok.Setter;

/**
 * The users holding an administrator role: a role with the API pattern <code>.*</code> for every method, assigned in
 * the database, or granted by an identity group having its name. Such a group role mirrors plugin-id, which grants
 * each group of a user as a role, in its exact, upper and lower case forms.
 */
@Component
public class Admins {

	@Autowired
	private AuthorizationRepository authorizationRepository;

	@PersistenceContext(unitName = "pu")
	private EntityManager em;

	/**
	 * The identity providers, the first one holds the groups.
	 */
	@Autowired(required = false)
	@Getter
	@Setter
	private IamProvider[] iamProvider;

	/**
	 * Return the administrator logins, loaded once per request.
	 *
	 * @param context The request context.
	 * @return The sorted administrator logins.
	 */
	public List<String> logins(final ScoreContext context) {
		return context.memo("admins", () -> {
			final var roles = authorizationRepository.findAdminApiRoles();
			if (roles.isEmpty()) {
				return List.of();
			}
			final var logins = new TreeSet<>(em.createQuery("SELECT DISTINCT ra.user.login FROM SystemRoleAssignment ra"
					+ " WHERE ra.role.name IN :roles", String.class).setParameter("roles", roles).getResultList());
			logins.addAll(groupMembers(roles));
			return List.copyOf(logins);
		});
	}

	/**
	 * Return the members of the identity groups granting one of the given roles.
	 */
	private List<String> groupMembers(final Collection<String> roles) {
		if (ArrayUtils.isEmpty(iamProvider)) {
			return List.of();
		}
		return iamProvider[0].getConfiguration().getGroupRepository().findAll().values().stream()
				.filter(g -> Stream.of(g.getId(), g.getId().toUpperCase(Locale.ROOT), g.getId().toLowerCase(Locale.ROOT))
						.anyMatch(roles::contains))
				.flatMap(g -> CollectionUtils.emptyIfNull(g.getMembers()).stream()).toList();
	}
}
