/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.runas;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.ServletException;
import jakarta.ws.rs.ForbiddenException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.ligoj.app.iam.IUserRepository;
import org.ligoj.app.iam.IamConfiguration;
import org.ligoj.app.iam.IamProvider;
import org.ligoj.app.iam.UserOrg;
import org.ligoj.bootstrap.core.security.SecurityHelper;
import org.ligoj.bootstrap.core.validation.ValidationJsonException;
import org.ligoj.bootstrap.resource.system.configuration.ConfigurationResource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Test of the run-as policy, resource and restriction filter.
 */
class RunAsTest {

	private ConfigurationResource configuration;

	private RunAsPolicy policy;

	private SecurityHelper securityHelper;

	private IUserRepository users;

	private RunAsResource resource;

	@BeforeEach
	void prepare() {
		configuration = mock(ConfigurationResource.class);
		policy = new RunAsPolicy();
		policy.configuration = configuration;
		securityHelper = mock(SecurityHelper.class);
		when(securityHelper.getLogin()).thenReturn("junit");
		when(securityHelper.isAdmin()).thenReturn(true);
		final var provider = mock(IamProvider.class);
		final var iam = mock(IamConfiguration.class);
		users = mock(IUserRepository.class);
		when(provider.getConfiguration()).thenReturn(iam);
		when(iam.getUserRepository()).thenReturn(users);
		final var alice = new UserOrg();
		alice.setId("alice");
		when(users.findById("alice")).thenReturn(alice);
		resource = new RunAsResource();
		resource.policy = policy;
		resource.securityHelper = securityHelper;
		resource.iamProvider = new IamProvider[] { provider };
	}

	private void max(final String value) {
		when(configuration.get(RunAsPolicy.MAX_MINUTES)).thenReturn(value);
	}

	private void restricted(final String value) {
		when(configuration.get(RunAsPolicy.RESTRICTED_METHODS)).thenReturn(value);
	}

	@Test
	void policyDefault() {
		Assertions.assertEquals(20, policy.getMaxMinutes());
		Assertions.assertEquals(List.of(5, 10, 20), policy.getDurations());
		Assertions.assertEquals(Set.of(), policy.getRestrictedMethods());
		Assertions.assertFalse(policy.isRestricted("DELETE"));
		max(" ");
		Assertions.assertEquals(20, policy.getMaxMinutes());
	}

	@Test
	void policyMaxMinutes() {
		max(" 30 ");
		Assertions.assertEquals(30, policy.getMaxMinutes());
		Assertions.assertEquals(List.of(5, 10, 20, 30), policy.getDurations());
		max("7");
		Assertions.assertEquals(List.of(5, 7), policy.getDurations());
		max("3");
		Assertions.assertEquals(List.of(3), policy.getDurations());
		max("10");
		Assertions.assertEquals(List.of(5, 10), policy.getDurations());
	}

	@Test
	void policyDisabled() {
		// Zero, negative and invalid values disable the browser run-as: an invalid value fails closed
		for (final var value : List.of("0", "-5", "abc", "1.5")) {
			max(value);
			Assertions.assertEquals(0, policy.getMaxMinutes(), value);
			Assertions.assertEquals(List.of(), policy.getDurations(), value);
		}
	}

	@Test
	void policyRestrictedMethods() {
		restricted(" delete, put  post,,x-1;get");
		Assertions.assertEquals(List.of("DELETE", "POST", "PUT"), List.copyOf(policy.getRestrictedMethods()));
		Assertions.assertTrue(policy.isRestricted("delete"));
		Assertions.assertTrue(policy.isRestricted("PUT"));
		Assertions.assertFalse(policy.isRestricted("GET"));
		Assertions.assertFalse(policy.isRestricted(null));
	}

	@Test
	void getPolicy() {
		max("10");
		restricted("DELETE");
		final var vo = resource.getPolicy();
		Assertions.assertEquals(10, vo.maxMinutes());
		Assertions.assertEquals(List.of(5, 10), vo.durations());
		Assertions.assertEquals(Set.of("DELETE"), vo.restrictedMethods());
	}

	@Test
	void start() {
		restricted("DELETE,PUT");
		final var grant = resource.start(null, new RunAsVo("alice", 10));
		Assertions.assertEquals("alice", grant.user());
		Assertions.assertEquals("junit", grant.by());
		Assertions.assertEquals(10, grant.minutes());
		Assertions.assertEquals(List.of("DELETE", "PUT"), List.copyOf(grant.restrictedMethods()));
		Assertions.assertEquals(20, resource.start(null, new RunAsVo("alice", 20)).minutes());
		Assertions.assertEquals(1, resource.start(" ", new RunAsVo("alice", 1)).minutes());
	}

	@Test
	void startNotAdmin() {
		when(securityHelper.isAdmin()).thenReturn(false);
		final var request = new RunAsVo("alice", 10);
		Assertions.assertThrows(ForbiddenException.class, () -> resource.start(null, request));
	}

	@Test
	void startDisabled() {
		max("0");
		final var request = new RunAsVo("alice", 10);
		Assertions.assertThrows(ForbiddenException.class, () -> resource.start(null, request));
	}

	@Test
	void startNested() {
		// A request already running as another user cannot start a new run-as
		final var request = new RunAsVo("alice", 10);
		Assertions.assertThrows(ForbiddenException.class, () -> resource.start("admin", request));
	}

	private Map<String, Object> error(final RunAsVo request) {
		final var e = Assertions.assertThrows(ValidationJsonException.class, () -> resource.start(null, request));
		Assertions.assertEquals(1, e.getErrors().size());
		final var entry = e.getErrors().entrySet().iterator().next();
		return Map.of("field", entry.getKey(), "rule", entry.getValue().getFirst().get("rule"), "parameters",
				String.valueOf(entry.getValue().getFirst().get("parameters")));
	}

	@Test
	void startInvalidMinutes() {
		Assertions.assertEquals(Map.of("field", "minutes", "rule", "Min", "parameters", "{value=1}"),
				error(new RunAsVo("alice", 0)));
		Assertions.assertEquals(Map.of("field", "minutes", "rule", "Max", "parameters", "{value=20}"),
				error(new RunAsVo("alice", 21)));
	}

	@Test
	void startInvalidUser() {
		Assertions.assertEquals("NotBlank", error(new RunAsVo(" ", 10)).get("rule"));
		Assertions.assertEquals("NotBlank", error(new RunAsVo(null, 10)).get("rule"));
		Assertions.assertEquals("run-as-self", error(new RunAsVo("JUnit", 10)).get("rule"));
		Assertions.assertEquals("unknown-id", error(new RunAsVo("bob", 10)).get("rule"));
		final var e = Assertions.assertThrows(ValidationJsonException.class, () -> resource.start(null, null));
		Assertions.assertTrue(e.getErrors().containsKey("user"));
	}

	private MockHttpServletResponse filter(final String method, final String viaUser, final MockFilterChain chain)
			throws IOException, ServletException {
		final var request = new MockHttpServletRequest(method, "/rest/project");
		if (viaUser != null) {
			request.addHeader(RunAsPolicy.VIA_USER_HEADER, viaUser);
		}
		final var response = new MockHttpServletResponse();
		new RunAsRestrictionFilter(policy).doFilter(request, response, chain);
		return response;
	}

	@Test
	void filterNotRunAs() throws IOException, ServletException {
		restricted("DELETE");
		final var chain = new MockFilterChain();
		Assertions.assertEquals(200, filter("DELETE", null, chain).getStatus());
		Assertions.assertNotNull(chain.getRequest());
		final var chain2 = new MockFilterChain();
		filter("DELETE", " ", chain2);
		Assertions.assertNotNull(chain2.getRequest());
	}

	@Test
	void filterAllowed() throws IOException, ServletException {
		restricted("DELETE");
		final var chain = new MockFilterChain();
		Assertions.assertEquals(200, filter("GET", "admin", chain).getStatus());
		Assertions.assertNotNull(chain.getRequest());
	}

	@Test
	void filterRestricted() throws IOException, ServletException {
		restricted("DELETE");
		final var chain = new MockFilterChain();
		final var response = filter("DELETE", "admin", chain);
		Assertions.assertNull(chain.getRequest());
		Assertions.assertEquals(403, response.getStatus());
		Assertions.assertTrue(response.getContentType().startsWith("application/json"));
		Assertions.assertEquals("{\"code\":\"run-as-restricted\",\"parameters\":{\"method\":\"DELETE\"}}",
				response.getContentAsString());
	}
}
