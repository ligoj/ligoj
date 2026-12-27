/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.http.proxy;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import tools.jackson.databind.ObjectMapper;

/**
 * Test class of {@link RunAsServlet}.
 */
class RunAsServletTest {

	private static final String API = "http://api:8081/ligoj-api/rest";

	private static final String GRANT = "{\"user\":\"alice\",\"by\":\"admin-id\",\"minutes\":10,\"restrictedMethods\":[\"DELETE\"]}";

	private RunAsServlet servlet;

	private RestTemplate restTemplate;

	private MockHttpSession session;

	@BeforeEach
	void init() throws ServletException {
		servlet = new RunAsServlet();
		final var config = mock(ServletConfig.class);
		when(config.getInitParameter("apiEndpoint")).thenReturn(API);
		when(config.getInitParameter("usernameOAuth2Attribute")).thenReturn("email");
		servlet.init(config);
		restTemplate = mock(RestTemplate.class);
		servlet.setRestTemplate(restTemplate);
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

	@SuppressWarnings({ "unchecked", "rawtypes" })
	@Test
	void post() throws Exception {
		final var entity = ArgumentCaptor.forClass(HttpEntity.class);
		when(restTemplate.exchange(eq(API + "/system/security/run-as"), eq(HttpMethod.POST), entity.capture(),
				eq(String.class))).thenReturn(ResponseEntity.ok(GRANT));
		final var response = new MockHttpServletResponse();
		final var body = "{\"user\":\"alice\",\"minutes\":10}";
		servlet.service(post(body), response);
		Assertions.assertEquals(200, response.getStatus());
		final var headers = entity.getValue().getHeaders();
		Assertions.assertEquals("admin", headers.getFirst("SM_UNIVERSALID"));
		Assertions.assertEquals(session.getId(), headers.getFirst("SM_SESSIONID"));
		Assertions.assertEquals(MediaType.APPLICATION_JSON, headers.getContentType());
		Assertions.assertEquals(body, entity.getValue().getBody());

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

	@SuppressWarnings({ "unchecked", "rawtypes" })
	@Test
	void postOAuth2() throws Exception {
		final var entity = ArgumentCaptor.forClass(HttpEntity.class);
		when(restTemplate.exchange(any(String.class), eq(HttpMethod.POST), entity.capture(), eq(String.class)))
				.thenReturn(ResponseEntity.ok("{\"user\":\"alice\",\"by\":\"admin-id\",\"minutes\":5}"));
		final var request = post("{}");
		final var principal = mock(OAuth2AuthenticationToken.class);
		final var user = mock(OAuth2User.class);
		when(principal.getPrincipal()).thenReturn(user);
		when(user.getAttribute("email")).thenReturn("admin@example.com");
		request.setUserPrincipal(principal);
		final var response = new MockHttpServletResponse();
		servlet.service(request, response);
		Assertions.assertEquals(200, response.getStatus());
		Assertions.assertEquals("admin@example.com", entity.getValue().getHeaders().getFirst("SM_UNIVERSALID"));
		Assertions.assertEquals(List.of(), ((RunAs) session.getAttribute(RunAs.SESSION_ATTRIBUTE)).restrictedMethods());
	}

	/**
	 * The API refusals reach the browser as they are: validation errors, forbidden.
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	@Test
	void postRefused() throws Exception {
		final var error = "{\"errors\":{\"user\":[{\"rule\":\"unknown-id\"}]}}";
		when(restTemplate.exchange(any(String.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
				.thenThrow(HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "Bad Request", HttpHeaders.EMPTY,
						error.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8));
		final var response = new MockHttpServletResponse();
		servlet.service(post("{\"user\":\"bob\",\"minutes\":5}"), response);
		Assertions.assertEquals(400, response.getStatus());
		Assertions.assertEquals(error, response.getContentAsString());
		Assertions.assertTrue(response.getContentType().startsWith("application/json"));
		Assertions.assertNull(session.getAttribute(RunAs.SESSION_ATTRIBUTE));
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	@Test
	void postApiUnavailable() throws Exception {
		when(restTemplate.exchange(any(String.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
				.thenThrow(new ResourceAccessException("down"));
		final var response = new MockHttpServletResponse();
		servlet.service(post("{\"user\":\"bob\",\"minutes\":5}"), response);
		Assertions.assertEquals(503, response.getStatus());
		Assertions.assertEquals("run-as-unavailable", json(response).get("code"));
		Assertions.assertNull(session.getAttribute(RunAs.SESSION_ATTRIBUTE));
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	@Test
	void postInvalidGrant() throws Exception {
		when(restTemplate.exchange(any(String.class), eq(HttpMethod.POST), any(HttpEntity.class), eq(String.class)))
				.thenReturn(ResponseEntity.ok("{\"user\":\"alice\"}"), ResponseEntity.ok(null),
						ResponseEntity.ok("{\"user\":\"alice\",\"by\":\"admin-id\"}"));
		for (var i = 0; i < 3; i++) {
			final var response = new MockHttpServletResponse();
			servlet.service(post("{\"user\":\"bob\",\"minutes\":5}"), response);
			Assertions.assertEquals(503, response.getStatus());
			Assertions.assertNull(session.getAttribute(RunAs.SESSION_ATTRIBUTE));
		}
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
