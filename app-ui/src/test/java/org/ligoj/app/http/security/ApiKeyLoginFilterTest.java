/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.http.security;

import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.reflect.FieldUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

/**
 * Test class of {@link ApiKeyLoginFilter}
 */
class ApiKeyLoginFilterTest {

    private ApiKeyLoginFilter filter;
    private AuthenticationManager authenticationManager;
    private MockRestServiceServer server;

    /**
     * The session resource of the API, on the local port and the context path of the request.
     */
    private static final String SESSION = "http://localhost:8080/ligoj/rest/session";

    @Test
    void defaultAuthenticationManager() throws IllegalAccessException {
        // The API checks the credentials: the manager has nothing to add
        final var authentication = mock(Authentication.class);
        final var manager = (AuthenticationManager) FieldUtils.readField(new ApiKeyLoginFilter("/login-by-api-key", true), "authenticationManager", true);
        Assertions.assertSame(authentication, manager.authenticate(authentication));
        verifyNoInteractions(authentication);
    }

    @Test
    void authenticateWithParameters() {
        final var request = newRequest("myApiKey", "myUser", null, null);
        mockSessionResponseAdmin("myApiKey", "myUser", HttpStatus.OK, "myUser");

        final var result = filter.attemptAuthentication(request, null);

        Assertions.assertNotNull(result);
        Assertions.assertEquals("myUser", result.getPrincipal());
        Assertions.assertEquals("myApiKey", result.getCredentials());
        Assertions.assertTrue(result.isAuthenticated());
        server.verify();
    }

    @Test
    void authenticateWithHeaders() {
        final var request = newRequest(null, null, "myApiKey", "myUser");
        mockSessionResponseAdmin("myApiKey", "myUser", HttpStatus.OK, "myUser");

        final var result = filter.attemptAuthentication(request, null);

        Assertions.assertNotNull(result);
        Assertions.assertEquals("myUser", result.getPrincipal());
        Assertions.assertEquals("myApiKey", result.getCredentials());
        Assertions.assertTrue(result.isAuthenticated());
        server.verify();
    }

    @Test
    void authenticateWithHeadersNotAdmin() {
        final var request = newRequest(null, null, "myApiKey", "myUser");
        mockSessionResponse(HttpStatus.OK, "{\"apiAuthorizations\": [{\"method\": \"DELETE\", \"pattern\": \"somePattern\"}]}");
        final var result = filter.attemptAuthentication(request, null);
        Assertions.assertNull(result);
        server.verify();
    }

    @Test
    void authenticateWithHeadersNotAdminGET() {
        final var request = newRequest(null, null, "myApiKey", "myUser");
        mockSessionResponse(HttpStatus.OK, "{\"apiAuthorizations\": [{\"method\": \"GET\", \"pattern\": \".*\"}]}");
        final var result = filter.attemptAuthentication(request, null);
        Assertions.assertNull(result);
        server.verify();
    }

    @Test
    void authenticateMissingApiKey() {
        final var request = newRequest(null, "myUser", null, null);
        Assertions.assertNull(filter.attemptAuthentication(request, null));
    }

    @Test
    void authenticateMissingApiUser() {
        final var request = newRequest("myApiKey", null, null, null);
        Assertions.assertNull(filter.attemptAuthentication(request, null));
    }

    @Test
    void authenticateMissingBoth() {
        final var request = newRequest(null, null, null, null);
        Assertions.assertNull(filter.attemptAuthentication(request, null));
    }

    @Test
    void authenticateFailure() {
        final var request = newRequest("myApiKey", "myUser", null, null);
        mockSessionResponseAdmin("myApiKey", "myUser", HttpStatus.UNAUTHORIZED, null);
        Assertions.assertNull(filter.attemptAuthentication(request, null));
        server.verify();
    }

    @Test
    void authenticateForbidden() {
        final var request = newRequest("myApiKey", "myUser", null, null);
        mockSessionResponseAdmin("myApiKey", "myUser", HttpStatus.FORBIDDEN, null);
        Assertions.assertNull(filter.attemptAuthentication(request, null));
        server.verify();
    }

    /**
     * A status neither successful nor an error, such as a redirection to a login page: not authenticated.
     */
    @Test
    void authenticateRedirected() {
        final var request = newRequest("myApiKey", "myUser", null, null);
        mockSessionResponseAdmin("myApiKey", "myUser", HttpStatus.FOUND, null);
        Assertions.assertNull(filter.attemptAuthentication(request, null));
        server.verify();
    }

    @Test
    void authenticateWithMixedParametersAndHeaders() {
        // Parameter takes precedence over header
        final var request = newRequest("paramApiKey", "paramUser", "headerApiKey", "headerUser");
        mockSessionResponseAdmin("paramApiKey", "paramUser", HttpStatus.OK, "paramUser");

        final var result = filter.attemptAuthentication(request, null);

        Assertions.assertNotNull(result);
        Assertions.assertEquals("paramUser", result.getPrincipal());
        Assertions.assertEquals("paramApiKey", result.getCredentials());
        Assertions.assertTrue(result.isAuthenticated());
        server.verify();
    }

    @Test
    void authenticateDisabled() {
        filter = new ApiKeyLoginFilter("/login-by-api-key", false);
        final var request = newRequest("myApiKey", "myUser", null, null);
        Assertions.assertNull(filter.attemptAuthentication(request, null));
    }

    /**
     * Generate a mock request with api-key and api-user
     */
    private HttpServletRequest newRequest(String apiKeyParam, String apiUserParam, String apiKeyHeader, String apiUserHeader) {
        final var request = mock(HttpServletRequest.class);
        when(request.getParameter("api-key")).thenReturn(apiKeyParam);
        when(request.getParameter("api-user")).thenReturn(apiUserParam);
        when(request.getHeader("x-api-key")).thenReturn(apiKeyHeader);
        when(request.getHeader("x-api-user")).thenReturn(apiUserHeader);
        when(request.getRequestURI()).thenReturn("/login-by-api-key");
        when(request.getLocalPort()).thenReturn(8080);
        when(request.getContextPath()).thenReturn("/ligoj");
        return request;
    }

    private void mockSessionResponseAdmin(String apiKey, String apiUser, HttpStatus status, String realUser) {
        String body = null;
        if (realUser != null) {
            body = "{\"userName\": \"" + realUser + "\", \"apiAuthorizations\": [{\"method\": \"DELETE\", \"pattern\": \".*\"}]}";
        }
        final var response = withStatus(status);
        if (body != null) {
            response.body(body).contentType(MediaType.APPLICATION_JSON);
        }
        server.expect(requestTo(SESSION)).andExpect(method(HttpMethod.GET))
                .andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE)).andExpect(header("x-api-key", apiKey))
                .andExpect(header("x-api-user", apiUser)).andRespond(response);
    }

    private void mockSessionResponse(HttpStatus status, String body) {
        server.expect(requestTo(SESSION)).andExpect(method(HttpMethod.GET))
                .andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withStatus(status).body(body).contentType(MediaType.APPLICATION_JSON));
    }

    /**
     * Initialize the test.
     */
    @BeforeEach
    void init() {
        filter = new ApiKeyLoginFilter("/login-by-api-key", true);
        authenticationManager = mock(AuthenticationManager.class);
        final var builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        filter.setAuthenticationManager(authenticationManager);
        filter.setRestClient(builder.build());
    }
}
