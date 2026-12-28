/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.http.proxy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Browser run-as state of the HTTP session: <code>GET</code> returns the active run-as, <code>POST</code> asks the API
 * to check and audit a new one then holds it in the session, <code>DELETE</code> stops it. The API proxy then sends the
 * session requests as the user, via the administrator, until the run-as ends.
 */
@Slf4j
public class RunAsServlet extends HttpServlet {

	private static final long serialVersionUID = 1L;

	/**
	 * Largest accepted request body, in bytes.
	 */
	static final int MAX_BODY = 4096;

	private static final String JSON = "application/json";

	private String apiEndpoint; // NOSONAR - Initialized once, from #init()

	private String usernameOAuth2Attribute; // NOSONAR - Initialized once, from #init()

	/**
	 * Client of the API. The transport is explicit: the default one depends on the classpath.
	 */
	@Setter
	private transient RestClient restClient = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory()).build();

	private final transient ObjectMapper mapper = new ObjectMapper();

	@Override
	public void init() {
		apiEndpoint = getInitParameter("apiEndpoint");
		usernameOAuth2Attribute = getInitParameter("usernameOAuth2Attribute");
	}

	@Override
	protected void doGet(final HttpServletRequest request, final HttpServletResponse response) throws IOException {
		response.setHeader("Cache-Control", "no-store");
		if (request.getUserPrincipal() == null) {
			response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
			return;
		}
		final var runAs = RunAs.active(request);
		if (runAs == null) {
			response.setStatus(HttpServletResponse.SC_NO_CONTENT);
		} else {
			writeState(response, runAs);
		}
	}

	@Override
	protected void doPost(final HttpServletRequest request, final HttpServletResponse response) throws IOException {
		response.setHeader("Cache-Control", "no-store");
		final var principal = request.getUserPrincipal();
		if (principal == null) {
			response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
			return;
		}
		// No cross-site form can send JSON: the browser asks first, and the UI never allows it
		if (!Strings.CI.startsWith(StringUtils.trim(request.getContentType()), JSON)) {
			response.setStatus(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
			return;
		}
		if (RunAs.active(request) != null) {
			response.setStatus(HttpServletResponse.SC_CONFLICT);
			return;
		}
		final var body = request.getInputStream().readNBytes(MAX_BODY + 1);
		if (body.length > MAX_BODY) {
			response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
			return;
		}
		final var session = request.getSession(true);
		final var username = BackendProxyServlet.toUsername(principal, usernameOAuth2Attribute);
		try {
			final var grant = restClient.post().uri(apiEndpoint + "/system/security/run-as")
					.contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
					.header(BackendProxyServlet.HEADER_USER, username).header("SM_SESSIONID", session.getId())
					.body(new String(body, StandardCharsets.UTF_8)).retrieve().body(String.class);
			final var runAs = toRunAs(grant);
			session.setAttribute(RunAs.SESSION_ATTRIBUTE, runAs);
			log.info("Run-as {} by {} started until {}", runAs.user(), runAs.by(), runAs.expires());
			writeState(response, runAs);
		} catch (final HttpStatusCodeException e) {
			// Refused by the API: validation errors and forbidden reach the browser as they are
			response.setStatus(e.getStatusCode().value());
			response.setContentType(JSON);
			response.setCharacterEncoding(StandardCharsets.UTF_8.name());
			response.getWriter().write(e.getResponseBodyAsString());
		} catch (final RestClientException | IllegalArgumentException | ClassCastException | JacksonException e) {
			log.error("Run-as unavailable", e);
			response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
			write(response, Map.of("code", "run-as-unavailable"));
		}
	}

	@Override
	protected void doDelete(final HttpServletRequest request, final HttpServletResponse response) {
		response.setHeader("Cache-Control", "no-store");
		if (request.getUserPrincipal() == null) {
			response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
			return;
		}
		final var runAs = RunAs.active(request);
		if (runAs != null) {
			request.getSession(false).removeAttribute(RunAs.SESSION_ATTRIBUTE);
			log.info("Run-as {} by {} stopped", runAs.user(), runAs.by());
		}
		response.setStatus(HttpServletResponse.SC_NO_CONTENT);
	}

	@SuppressWarnings("unchecked")
	private RunAs toRunAs(final String body) {
		final var grant = (Map<String, Object>) mapper.readValue(Objects.requireNonNullElse(body, "{}"), Map.class);
		final var user = (String) grant.get("user");
		final var by = (String) grant.get("by");
		final var minutes = (Number) grant.get("minutes");
		if (user == null || by == null || minutes == null) {
			throw new IllegalArgumentException("Incomplete run-as grant");
		}
		final var methods = (List<String>) grant.getOrDefault("restrictedMethods", List.of());
		return new RunAs(user, by, System.currentTimeMillis() + minutes.longValue() * 60_000, List.copyOf(methods));
	}

	private void writeState(final HttpServletResponse response, final RunAs runAs) throws IOException {
		final var state = new LinkedHashMap<String, Object>();
		state.put("user", runAs.user());
		state.put("by", runAs.by());
		state.put("expires", runAs.expires());
		state.put("remaining", runAs.remaining());
		state.put("restrictedMethods", runAs.restrictedMethods());
		response.setStatus(HttpServletResponse.SC_OK);
		write(response, state);
	}

	private void write(final HttpServletResponse response, final Map<String, Object> json) throws IOException {
		response.setContentType(JSON);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.getWriter().write(mapper.writeValueAsString(json));
	}
}
