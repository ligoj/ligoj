/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.ligoj.app.iam.IUserRepository;
import org.ligoj.app.iam.IamConfiguration;
import org.ligoj.app.iam.IamProvider;
import org.ligoj.app.iam.UserOrg;
import org.ligoj.bootstrap.core.security.RbacUserDetailsService;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Test of {@link FederatedUserDetailsService}
 */
class FederatedUserDetailsServiceTest {

	@Test
	void loadUserByUsername() {
		final var service = newService();
		final var federated = mock(RbacUserDetailsService.class);
		service.federated = federated;
		final var provider = mock(IamProvider.class);
		service.iamProvider = new IamProvider[] { provider };
		var configuration = mock(IamConfiguration.class);
		when(provider.getConfiguration()).thenReturn(configuration);
		var repository = mock(IUserRepository.class);
		when(configuration.getUserRepository()).thenReturn(repository);
		var userOrg = new UserOrg();
		userOrg.setName("federated");
		when(repository.findByIdNoCache("jdoe")).thenReturn(userOrg);
		var details = mock(UserDetails.class);
		when(federated.loadUserByUsername("federated")).thenReturn(details);
		Assertions.assertSame(details, service.loadUserByUsername("jdoe"));
	}

	@Test
	void loadUserByUsernameNotFederated() {
		final var service = newService();
		final var federated = mock(RbacUserDetailsService.class);
		service.federated = federated;
		final var provider = mock(IamProvider.class);
		service.iamProvider = new IamProvider[] { provider };
		var configuration = mock(IamConfiguration.class);
		when(provider.getConfiguration()).thenReturn(configuration);
		var repository = mock(IUserRepository.class);
		when(configuration.getUserRepository()).thenReturn(repository);
		var details = mock(UserDetails.class);
		when(federated.loadUserByUsername("jdoe")).thenReturn(details);
		Assertions.assertSame(details, service.loadUserByUsername("jdoe"));
	}

	@AfterEach
	void reset() {
		RequestContextHolder.resetRequestAttributes();
	}

	private FederatedUserDetailsService newService() {
		final var service = new FederatedUserDetailsService();
		service.cacheManager = new ConcurrentMapCacheManager("user-details");
		return service;
	}

	private FederatedUserDetailsService newService(final RbacUserDetailsService federated) {
		final var service = newService();
		service.federated = federated;
		final var provider = mock(IamProvider.class);
		service.iamProvider = new IamProvider[] { provider };
		final var configuration = mock(IamConfiguration.class);
		when(provider.getConfiguration()).thenReturn(configuration);
		when(configuration.getUserRepository()).thenReturn(mock(IUserRepository.class));
		return service;
	}

	private void request(final String localRoles) {
		final var request = new MockHttpServletRequest();
		if (localRoles != null) {
			request.addHeader("x-api-local-roles", localRoles);
		}
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
	}

	/**
	 * The full details are cached by user name: the next requests do not resolve them again.
	 */
	@Test
	void loadUserByUsernameCached() {
		final var federated = mock(RbacUserDetailsService.class);
		final var service = newService(federated);
		final var details = mock(UserDetails.class);
		when(federated.loadUserByUsername("jdoe")).thenReturn(details);
		request(null);
		Assertions.assertSame(details, service.loadUserByUsername("jdoe"));
		request("false");
		Assertions.assertSame(details, service.loadUserByUsername("jdoe"));
		RequestContextHolder.resetRequestAttributes();
		Assertions.assertSame(details, service.loadUserByUsername("jdoe"));
		verify(federated, times(1)).loadUserByUsername("jdoe");
		Assertions.assertSame(details, service.cacheManager.getCache("user-details").get("jdoe", UserDetails.class));
	}

	/**
	 * Details resolved for a request asking for the local roles only are never cached: they would replace the full
	 * ones for all the other requests of this user.
	 */
	@Test
	void loadUserByUsernameLocalRolesNotCached() {
		final var federated = mock(RbacUserDetailsService.class);
		final var service = newService(federated);
		final var local = mock(UserDetails.class);
		final var full = mock(UserDetails.class);
		when(federated.loadUserByUsername("jdoe")).thenReturn(local, full);
		request("TRUE");
		Assertions.assertSame(local, service.loadUserByUsername("jdoe"));
		Assertions.assertNull(service.cacheManager.getCache("user-details").get("jdoe"));
		request(null);
		Assertions.assertSame(full, service.loadUserByUsername("jdoe"));
		Assertions.assertSame(full, service.cacheManager.getCache("user-details").get("jdoe", UserDetails.class));
	}

	/**
	 * A request asking for the local roles only does not use the cached full details either.
	 */
	@Test
	void loadUserByUsernameLocalRolesBypassCache() {
		final var federated = mock(RbacUserDetailsService.class);
		final var service = newService(federated);
		final var local = mock(UserDetails.class);
		service.cacheManager.getCache("user-details").put("jdoe", mock(UserDetails.class));
		when(federated.loadUserByUsername("jdoe")).thenReturn(local);
		request("true");
		Assertions.assertSame(local, service.loadUserByUsername("jdoe"));
		// The entry cached before holds the full details: kept
		Assertions.assertNotNull(service.cacheManager.getCache("user-details").get("jdoe"));
	}

	/**
	 * Bootstrap before 5.0.8 caches what it resolves under the user identifier, even for a request asking for the local
	 * roles only: such an entry is dropped, so the next requests of this user get the full details.
	 */
	@Test
	void loadUserByUsernameLocalRolesCachedByBootstrap() {
		final var federated = mock(RbacUserDetailsService.class);
		final var service = newService(federated);
		final var cache = service.cacheManager.getCache("user-details");
		final var local = mock(UserDetails.class);
		when(federated.loadUserByUsername("jdoe")).thenAnswer(i -> {
			cache.put("jdoe", local);
			return local;
		});
		request("true");
		Assertions.assertSame(local, service.loadUserByUsername("jdoe"));
		Assertions.assertNull(cache.get("jdoe"));
	}
}
