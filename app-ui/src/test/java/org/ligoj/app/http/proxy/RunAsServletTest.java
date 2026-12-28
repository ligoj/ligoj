/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.http.proxy;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.ObjectMapper;

/**
 * Test class of {@link RunAsServlet}.
 */
class RunAsServletTest {

	private static final String API = "http://api:8081/ligoj-api/rest";

	private static final String GRANT = "{\"user\":\"alice\",\"by\":\"admin-id\",\"minutes\":10,\"restrictedMethods\":[\"DELETE\"]}";

	private RunAsServlet servlet;

	private MockRestServiceServer server;

	private MockHttpSession session;

	@BeforeEach
	void init() throws ServletException {
		servlet = new RunAsServlet();
		final var config = mock(ServletConfig.class);
		when(config.getInitParameter("apiEndpoint")).thenReturn(API);
		when(config.getInitParameter("usernameOAuth2Attribute")).thenReturn("email");
		servlet.init(config);
		final var builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		servlet.setRestClient(builder.build());
		session = new MockHttpSession();
	}

	private MockHttpServletRequest request(final String method, final boolean authenticated) {
		final var request = new MockHttpServletRequest(method, "/ligoj/rest/security/run-as");
		if (authenticated) {
			request.setUserPrincipal(() -> "admin");
			request.setSession(session);
		}
		return request;
	}

	private MockHttpServletRequest post(final String body) {
		final var request = request("POST", true);
		request.setContentType("application/json;charset=UTF-8");
		request.setContent(body.getBytes(StandardCharsets.UTF_8));
		return request;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> json(final MockHttpServletResponse response) throws Exception {
		Assertions.assertTrue(response.getContentType().startsWith("application/json"));
		return new ObjectMapper().readValue(response.getContentAsString(), Map.class);
	}

	private RunAs active(final long expires) {
		final var runAs = new RunAs("alice", "admin-id", expires, List.of("DELETE"));
		session.setAttribute(RunAs.SESSION_ATTRIBUTE, runAs);
		return runAs;
	}

	@Test
	void getAnonymous() throws Exception {
		final var response = new MockHttpServletResponse();
		servlet.service(request("GET", false), response);
		Assertions.assertEquals(401, response.getStatus());
	}

	@Test
	void getNone() throws Exception {
		final var response = new MockHttpServletResponse();
		servlet.service(request("GET", true), response);
		Assertions.assertEquals(204, response.getStatus());
	}

	@Test
	void getActive() throws Exception {
		final var expires = System.currentTimeMillis() + 60_000;
		active(expires);
		final var response = new MockHttpServletResponse();
		servlet.service(request("GET", true), response);
		Assertions.assertEquals(200, response.getStatus());
		final var json = json(response);
		Assertions.assertEquals("alice", json.get("user"));
		Assertions.assertEquals("admin-id", json.get("by"));
		Assertions.assertEquals(expires, ((Number) json.get("expires")).longValue());
		final var remaining = ((Number) json.get("remaining")).longValue();
		Assertions.assertTrue(remaining > 50_000 && remaining <= 60_000, String.valueOf(remaining));
		Assertions.assertEquals(List.of("DELETE"), json.get("restrictedMethods"));
		Assertions.assertEquals("no-store", response.getHeader("Cache-Control"));
	}

	@Test
	void getExpired() throws Exception {
		active(System.currentTimeMillis() - 1);
		final var response = new MockHttpServletResponse();
		servlet.service(request("GET", true), response);
		Assertions.assertEquals(204, response.getStatus());
		Assertions.assertNull(session.getAttribute(RunAs.SESSION_ATTRIBUTE));
	}

	@Test
	void postAnonymous() throws Exception {
		final var request = request("POST", false);
		request.setContentType("application/json");
		final var response = new MockHttpServletResponse();
		servlet.service(request, response);
		Assertions.assertEquals(401, response.getStatus());
	}

	/**
	 * A cross-site form cannot send JSON without a preflight the UI never allows.
	 */
	@Test
	void postNotJson() throws Exception {
		for (final var type : new String[] { "application/x-www-form-urlencoded", "text/plain", null }) {
			final var request = request("POST", true);
			request.setContentType(type);
			request.setContent("{}".getBytes(StandardCharsets.UTF_8));
			final var response = new MockHttpServletResponse();
			servlet.service(request, response);
			Assertions.assertEquals(415, response.getStatus(), type);
		}
	}

	@Test
	void postAlreadyActive() throws Exception {
		active(System.currentTimeMillis() + 60_000);
		final var response = new MockHttpServletResponse();
		servlet.service(post("{\"user\":\"bob\",\"minutes\":5}"), response);
		Assertions.assertEquals(409, response.getStatus());
	}

	@Test
	void postTooLarge() throws Exception {
		final var response = new MockHttpServletResponse();
		servlet.service(post("{\"user\":\"" + "a".repeat(5000) + "\"}"), response);
		Assertions.assertEquals(413, response.getStatus());
	}

	/**
	 * Expect a grant request of the API, as JSON.
	 */
	private ResponseActions expectGrant() {
		return server.expect(requestTo(API + "/system/security/run-as")).andExpect(method(HttpMethod.POST))
				.andExpect(header("Content-Type", MediaType.APPLICATION_JSON_VALUE))
				.andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE));
	}

	@Test
	void post() throws Exception {
		final var body = "{\"user\":\"alice\",\"minutes\":10}";
		expectGrant().andExpect(header("SM_UNIVERSALID", "admin")).andExpect(header("SM_SESSIONID", session.getId()))
				.andExpect(content().string(body)).andRespond(withSuccess(GRANT, MediaType.APPLICATION_JSON));
		final var response = new MockHttpServletResponse();
		servlet.service(post(body), response);
		Assertions.assertEquals(200, response.getStatus());
		server.verify();

		final var json = json(response);
		Assertions.assertEquals("alice", json.get("user"));
		Assertions.assertEquals("admin-id", json.get("by"));
		final var remaining = ((Number) json.get("remaining")).longValue();
		Assertions.assertTrue(remaining > 590_000 && remaining <= 600_000, String.valueOf(remaining));
		final var runAs = (RunAs) session.getAttribute(RunAs.SESSION_ATTRIBUTE);
		Assertions.assertEquals("alice", runAs.user());
		Assertions.assertEquals("admin-id", runAs.by());
		Assertions.assertEquals(List.of("DELETE"), runAs.restrictedMethods());
	}

	@Test
	void postOAuth2() throws Exception {
		expectGrant().andExpect(header("SM_UNIVERSALID", "admin@example.com"))
				.andRespond(withSuccess("{\"user\":\"alice\",\"by\":\"admin-id\",\"minutes\":5}", MediaType.APPLICATION_JSON));
		final var request = post("{}");
		final var principal = mock(OAuth2AuthenticationToken.class);
		final var user = mock(OAuth2User.class);
		when(principal.getPrincipal()).thenReturn(user);
		when(user.getAttribute("email")).thenReturn("admin@example.com");
		request.setUserPrincipal(principal);
		final var response = new MockHttpServletResponse();
		servlet.service(request, response);
		Assertions.assertEquals(200, response.getStatus());
		server.verify();
		Assertions.assertEquals(List.of(), ((RunAs) session.getAttribute(RunAs.SESSION_ATTRIBUTE)).restrictedMethods());
	}

	/**
	 * The API refusals reach the browser as they are: validation errors, forbidden.
	 */
	@Test
	void postRefused() throws Exception {
		final var error = "{\"errors\":{\"user\":[{\"rule\":\"unknown-id\"}]}}";
		expectGrant().andRespond(withBadRequest().body(error).contentType(MediaType.APPLICATION_JSON));
		final var response = new MockHttpServletResponse();
		servlet.service(post("{\"user\":\"bob\",\"minutes\":5}"), response);
		Assertions.assertEquals(400, response.getStatus());
		Assertions.assertEquals(error, response.getContentAsString());
		Assertions.assertTrue(response.getContentType().startsWith("application/json"));
		Assertions.assertNull(session.getAttribute(RunAs.SESSION_ATTRIBUTE));
		server.verify();
	}

	@Test
	void postApiUnavailable() throws Exception {
		expectGrant().andRespond(withException(new ConnectException("down")));
		final var response = new MockHttpServletResponse();
		servlet.service(post("{\"user\":\"bob\",\"minutes\":5}"), response);
		Assertions.assertEquals(503, response.getStatus());
		Assertions.assertEquals("run-as-unavailable", json(response).get("code"));
		Assertions.assertNull(session.getAttribute(RunAs.SESSION_ATTRIBUTE));
		server.verify();
	}

	@Test
	void postInvalidGrant() throws Exception {
		expectGrant().andRespond(withSuccess("{\"user\":\"alice\"}", MediaType.APPLICATION_JSON));
		expectGrant().andRespond(withSuccess());
		expectGrant().andRespond(withSuccess("{\"user\":\"alice\",\"by\":\"admin-id\"}", MediaType.APPLICATION_JSON));
		for (var i = 0; i < 3; i++) {
			final var response = new MockHttpServletResponse();
			servlet.service(post("{\"user\":\"bob\",\"minutes\":5}"), response);
			Assertions.assertEquals(503, response.getStatus());
			Assertions.assertNull(session.getAttribute(RunAs.SESSION_ATTRIBUTE));
		}
		server.verify();
	}

	@Test
	void deleteAnonymous() throws Exception {
		final var response = new MockHttpServletResponse();
		servlet.service(request("DELETE", false), response);
		Assertions.assertEquals(401, response.getStatus());
	}

	@Test
	void delete() throws Exception {
		active(System.currentTimeMillis() + 60_000);
		final var response = new MockHttpServletResponse();
		servlet.service(request("DELETE", true), response);
		Assertions.assertEquals(204, response.getStatus());
		Assertions.assertNull(session.getAttribute(RunAs.SESSION_ATTRIBUTE));
		final var again = new MockHttpServletResponse();
		servlet.service(request("DELETE", true), again);
		Assertions.assertEquals(204, again.getStatus());
	}

	@Test
	void runAsNoSession() {
		Assertions.assertNull(RunAs.active(new MockHttpServletRequest()));
		final var request = new MockHttpServletRequest();
		request.getSession(true).setAttribute(RunAs.SESSION_ATTRIBUTE, "other");
		Assertions.assertNull(RunAs.active(request));
	}
}
