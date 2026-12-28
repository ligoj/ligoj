package org.ligoj.app.http.security.mfa;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.ConnectException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;

/**
 * Test class of {@link MfaClient}.
 */
class MfaClientTest {

	private static final String API = "http://localhost:8081/ligoj-api/rest";

	private static final String DEVICES = "{\"required\":true,\"devices\":[{\"id\":1,\"name\":\"phone\",\"type\":\"TOTP\",\"createdDate\":1,\"defaultDevice\":true}]}";

	private static final String NOT_REQUIRED = "{\"required\":false}";

	private MockRestServiceServer server;

	private MfaClient client;

	@BeforeEach
	void init() {
		final var builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();
		client = new MfaClient(API);
		client.setRestClient(builder.build());
	}

	/**
	 * Expect a call of the API on behalf of the user, as JSON.
	 */
	private ResponseActions expect(final String path) {
		return server.expect(requestTo(API + path)).andExpect(method(HttpMethod.POST))
				.andExpect(header(MfaClient.HEADER_USER, "junit"))
				.andExpect(header("Content-Type", MediaType.APPLICATION_JSON_VALUE))
				.andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE));
	}

	/**
	 * Expect a call without body, with an explicit length: never an empty chunked body.
	 */
	private ResponseActions expectEmpty(final String path) {
		return expect(path).andExpect(header("Content-Length", "0"));
	}

	@Test
	void isRequired() {
		expectEmpty("/system/mfa/login").andRespond(withSuccess(DEVICES, MediaType.APPLICATION_JSON));
		expectEmpty("/system/mfa/login").andRespond(withSuccess(DEVICES, MediaType.APPLICATION_JSON));
		expectEmpty("/system/mfa/login").andRespond(withSuccess(NOT_REQUIRED, MediaType.APPLICATION_JSON));
		Assertions.assertTrue(client.isRequired("junit"));
		// The state keeps the public device fields only
		final var state = client.state("junit");
		Assertions.assertTrue(state.required());
		Assertions.assertTrue(state.devicesJson().contains("\"name\":\"phone\""));
		Assertions.assertTrue(state.devicesJson().contains("\"defaultDevice\":true"));
		Assertions.assertFalse(state.devicesJson().contains("createdDate"));
		Assertions.assertFalse(client.isRequired("junit"));
		server.verify();
	}

	@Test
	void isRequiredFailsClosedExceptWithoutResource() {
		// API down: required
		expectEmpty("/system/mfa/login").andRespond(withException(new ConnectException("down")));
		// Forbidden: required
		expectEmpty("/system/mfa/login").andRespond(withStatus(HttpStatus.FORBIDDEN));
		// Resource not deployed on the API: feature unavailable, not required
		expectEmpty("/system/mfa/login").andRespond(withResourceNotFound());
		// Unknown method on the API: same
		expectEmpty("/system/mfa/login").andRespond(withStatus(HttpStatus.METHOD_NOT_ALLOWED));
		Assertions.assertTrue(client.isRequired("junit"));
		Assertions.assertTrue(client.isRequired("junit"));
		Assertions.assertFalse(client.isRequired("junit"));
		Assertions.assertFalse(client.isRequired("junit"));
		server.verify();
	}

	@Test
	void passkey() {
		expectEmpty("/system/mfa/passkey/challenge").andRespond(withSuccess("{\"challenge\":\"x\"}", MediaType.APPLICATION_JSON));
		expectEmpty("/system/mfa/passkey/challenge").andRespond(withException(new ConnectException("down")));
		expect("/system/mfa/passkey/verify").andExpect(content().string("{\"id\":\"c\"}")).andRespond(withNoContent());
		expect("/system/mfa/passkey/verify").andRespond(withBadRequest());
		Assertions.assertEquals("{\"challenge\":\"x\"}", client.passkeyChallenge("junit"));
		Assertions.assertNull(client.passkeyChallenge("junit"));
		Assertions.assertTrue(client.verifyPasskey("junit", "{\"id\":\"c\"}"));
		Assertions.assertFalse(client.verifyPasskey("junit", "{\"id\":\"c\"}"));
		server.verify();
	}

	@Test
	void verify() {
		expect("/system/mfa/verify").andExpect(content().string("{\"code\":\"123456\"}")).andRespond(withNoContent());
		expect("/system/mfa/verify").andExpect(r -> {
			final var body = ((MockClientHttpRequest) r).getBodyAsString();
			Assertions.assertTrue(body.contains("\"code\":\"ABCD\""), body);
			Assertions.assertTrue(body.contains("\"device\":7"), body);
		}).andRespond(withNoContent());
		expect("/system/mfa/verify").andRespond(withBadRequest());
		Assertions.assertTrue(client.verify("junit", "123456"));
		Assertions.assertTrue(client.verify("junit", "ABCD", 7));
		Assertions.assertFalse(client.verify("junit", "000000"));
		server.verify();
	}

	@Test
	void stateReportsUnavailability() {
		// Forbidden: fail closed, and say the state is unknown
		expectEmpty("/system/mfa/login").andRespond(withStatus(HttpStatus.FORBIDDEN));
		// Unauthorized and the other client errors: same
		expectEmpty("/system/mfa/login").andRespond(withStatus(HttpStatus.UNAUTHORIZED));
		expectEmpty("/system/mfa/login").andRespond(withStatus(HttpStatus.CONFLICT));
		// API down: same
		expectEmpty("/system/mfa/login").andRespond(withException(new ConnectException("down")));
		// Resource not deployed: not required, and the state is known
		expectEmpty("/system/mfa/login").andRespond(withResourceNotFound());
		// Regular answer, also without body: known
		expectEmpty("/system/mfa/login").andRespond(withSuccess(NOT_REQUIRED, MediaType.APPLICATION_JSON));
		expectEmpty("/system/mfa/login").andRespond(withSuccess());

		var state = client.state("junit");
		Assertions.assertTrue(state.required());
		Assertions.assertTrue(state.unavailable());
		Assertions.assertTrue(client.state("junit").unavailable());
		Assertions.assertTrue(client.state("junit").unavailable());
		Assertions.assertTrue(client.state("junit").unavailable());
		state = client.state("junit");
		Assertions.assertFalse(state.required());
		Assertions.assertFalse(state.unavailable());
		state = client.state("junit");
		Assertions.assertFalse(state.required());
		Assertions.assertFalse(state.unavailable());
		state = client.state("junit");
		Assertions.assertFalse(state.required());
		Assertions.assertFalse(state.unavailable());
		server.verify();
	}
}
