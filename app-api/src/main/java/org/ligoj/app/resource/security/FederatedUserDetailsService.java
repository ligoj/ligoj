/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security;

import java.util.Objects;
import java.util.Optional;

import org.ligoj.app.iam.IamProvider;
import org.ligoj.app.iam.UserOrg;
import org.ligoj.bootstrap.core.security.RbacUserDetailsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Federated user details service resolving the right username corresponding the authenticated local ID.
 */
@Component
public class FederatedUserDetailsService implements UserDetailsService {

	/**
	 * Cache of the user details, shared with {@link RbacUserDetailsService}.
	 */
	private static final String CACHE = "user-details";

	/**
	 * Request header asking for the roles stored in the database only, without the identity provider ones.
	 */
	public static final String LOCAL_ROLES_HEADER = "x-api-local-roles";

	/**
	 * Federated user details service
	 */
	@Autowired
	protected RbacUserDetailsService federated;

	/**
	 * Resolved IAM providers
	 */
	@Autowired
	protected IamProvider[] iamProvider;

	@Autowired
	protected CacheManager cacheManager;

	/**
	 * Return the user details. The details with all the roles are cached by user name. Those resolved for a request
	 * holding the <code>x-api-local-roles: true</code> header are never cached, nor read from the cache: they would
	 * replace the full ones for every other request of this user.
	 *
	 * @param username The user name.
	 * @return The user details.
	 */
	@Override
	public UserDetails loadUserByUsername(final String username) {
		final var cache = Objects.requireNonNull(cacheManager.getCache(CACHE));
		if (isLocalRoles()) {
			return loadLocal(cache, username);
		}
		final var cached = cache.get(username, UserDetails.class);
		if (cached != null) {
			return cached;
		}
		final var details = load(username);
		cache.put(username, details);
		return details;
	}

	private UserDetails load(final String username) {
		return federated.loadUserByUsername(toId(username));
	}

	/**
	 * Resolve the details with the local roles only, never cached. Bootstrap before 5.0.8 caches them under the user
	 * identifier like the full ones: an entry created by this call is dropped.
	 */
	private UserDetails loadLocal(final Cache cache, final String username) {
		final var id = toId(username);
		final var cached = cache.get(id) != null;
		final var details = federated.loadUserByUsername(id);
		if (!cached) {
			cache.evict(id);
		}
		return details;
	}

	private String toId(final String username) {
		return Optional.ofNullable(iamProvider[0].getConfiguration().getUserRepository().findByIdNoCache(username))
				.map(UserOrg::getId).orElse(username);
	}

	private static boolean isLocalRoles() {
		return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
				&& "true".equalsIgnoreCase(attributes.getRequest().getHeader(LOCAL_ROLES_HEADER));
	}

}
