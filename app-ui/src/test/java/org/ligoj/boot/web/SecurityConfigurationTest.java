/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.boot.web;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.ligoj.app.http.security.AbstractAuthenticationProvider;
import org.ligoj.app.http.security.SilentRequestHeaderAuthenticationFilter;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.oauth2.client.OAuth2LoginConfigurer;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

import static org.mockito.Mockito.*;

/**
 * Test class of {@link SecurityConfiguration}
 */
@SpringBootTest
class SecurityConfigurationTest {

	@Test
	void getWhiteListPages() {
		var configuration = new SecurityConfiguration();
		configuration.setSecurityProvider("Rest");
		Assertions.assertEquals(SilentRequestHeaderAuthenticationFilter.WHITE_LIST_PAGES_LOGIN, configuration.getWhiteListPages());
		configuration.setSecurityProvider("OAuth2Bff");
		Assertions.assertEquals(SilentRequestHeaderAuthenticationFilter.WHITE_LIST_PAGES, configuration.getWhiteListPages());
		configuration.setSecurityProvider("Rest");
		configuration.setSecurityPreAuthPrincipal("SIMPLE");
		Assertions.assertEquals(SilentRequestHeaderAuthenticationFilter.WHITE_LIST_PAGES, configuration.getWhiteListPages());
		configuration.setSecurityProvider("OAuth2Bff");
		Assertions.assertEquals(SilentRequestHeaderAuthenticationFilter.WHITE_LIST_PAGES, configuration.getWhiteListPages());
	}

	@Test
	@SuppressWarnings("unchecked")
	void configureLoginHandlerOAuthBff() throws Exception {
		var configuration = new SecurityConfiguration();
		configuration.setSecurityProvider("OAuth2Bff");
		var http = mock(HttpSecurity.class);
		var provider = mock(AbstractAuthenticationProvider.class);
		configuration.configureLoginHandler(http, provider, null, null);
		final ArgumentCaptor<Customizer<OAuth2LoginConfigurer<HttpSecurity>>> customizer = ArgumentCaptor.forClass(Customizer.class);
		verify(http, times(1)).oauth2Login(customizer.capture());
		verify(provider, times(0)).configureLogin(any(), any(), any(), any(), any());

		// A failure goes to the login page, a success always goes to the root
		final OAuth2LoginConfigurer<HttpSecurity> login = mock(OAuth2LoginConfigurer.class, RETURNS_SELF);
		customizer.getValue().customize(login);
		verify(login).failureUrl("/login.html?denied");
		final var success = ArgumentCaptor.forClass(AuthenticationSuccessHandler.class);
		verify(login).successHandler(success.capture());
		final var request = new MockHttpServletRequest("GET", "/ligoj/login/oauth2/code/keycloak");
		request.setContextPath("/ligoj");
		final var response = new MockHttpServletResponse();
		success.getValue().onAuthenticationSuccess(request, response, mock(Authentication.class));
		Assertions.assertEquals("/ligoj/", response.getRedirectedUrl());
	}

	@Test
	void configureLoginHandlerRest() {
		var configuration = new SecurityConfiguration();
		configuration.setSecurityProvider("Rest");
		var http = mock(HttpSecurity.class);
		var provider = mock(AbstractAuthenticationProvider.class);
		configuration.configureLoginHandler(http, provider, null, null);
		verify(http, times(0)).oauth2Login(any());
		verify(provider, times(1)).configureLogin(any(), any(), any(), any(), any());
	}

}
