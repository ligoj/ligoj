/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.boot.web;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.apache.commons.lang3.reflect.FieldUtils;
import org.junit.jupiter.api.Test;
import org.ligoj.app.http.security.mfa.MfaVerifyFilter;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.error.ErrorPageRegistry;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.StringUtils;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Test class of {@link Application}
 */
class ApplicationTest {

	private static final String OLD_CLASSPATH = System.getProperty("java.class.path");

	@AfterAll
	static void resetTestEnv() {
		System.clearProperty("app-env");
		System.clearProperty("security.pre-auth-principal");
		System.clearProperty("security.pre-auth-credentials");
		System.clearProperty("security.pre-auth-logout");
		System.clearProperty("security.mfa.enabled");
		if (OLD_CLASSPATH == null) {
			System.clearProperty("java.class.path");
		} else {
			System.setProperty("java.class.path", OLD_CLASSPATH);
		}
	}

	@Test
	void configClassContext() {
		Application.main(getArgs(getClass().getName()));
		Assertions.assertEquals(0, SpringApplication.exit(Application.lastContext));
	}

	@Test
	void runAsServlet() throws IllegalAccessException {
		final var application = new Application();
		FieldUtils.writeField(application, "endpointApi", "http://ligoj-api:8081/ligoj-api/rest", true);
		FieldUtils.writeField(application, "usernameOAuth2Attribute", "email", true);
		final var registration = application.runAsServlet();
		Assertions.assertEquals(java.util.Set.of("/rest/security/run-as"), java.util.Set.copyOf(registration.getUrlMappings()));
		Assertions.assertEquals("http://ligoj-api:8081/ligoj-api/rest", registration.getInitParameters().get("apiEndpoint"));
		Assertions.assertEquals("email", registration.getInitParameters().get("usernameOAuth2Attribute"));
	}

	@Test
	void apiProxyUiFacts() throws IllegalAccessException {
		final var application = new Application();
		FieldUtils.writeField(application, "endpointApi", "http://ligoj-api:8081/ligoj-api/rest", true);
		FieldUtils.writeField(application, "environment",
				new MockEnvironment().withProperty("ligoj.endpoint.api.url", "https://api.example.com/rest"), true);
		try {
			Assertions.assertEquals(
					"mode=Rest;preauth=false;preauthcred=false;mfa=true;endpoint=https;cookie=true;httponly=true;samesite=unset;sessions=1;apikeylogin=false;prod=false",
					application.apiProxyServlet().getInitParameters().get("uiFacts"));
		} finally {
			System.clearProperty("ligoj.endpoint.api.url");
		}
	}

	@Test
	void configure() {
		final var builder = mock(SpringApplicationBuilder.class);
		new Application().configure(builder);
		verify(builder).sources(Application.class);
		new Application().containerCustomizer().registerErrorPages(mock(ErrorPageRegistry.class));
	}

	@Test
	void configurePreAuthHeader() {
		System.setProperty("security.pre-auth-principal", "HEADER");
		System.setProperty("security.pre-auth-credentials", "CREDENTIALS");
		Application.main(getArgs(getClass().getName()));
		Assertions.assertEquals(0, SpringApplication.exit(Application.lastContext));
	}

	@Test
	void configurePreAuthLogout() {
		System.setProperty("security.pre-auth-principal", "HEADER");
		System.setProperty("security.pre-auth-credentials", "CREDENTIALS");
		System.setProperty("security.pre-auth-logout", "https://signin.sample.com");
		Application.main(getArgs(getClass().getName()));
		Assertions.assertEquals(0, SpringApplication.exit(Application.lastContext));
	}

	@Test
	void configureMfa() {
		// The verification endpoint is only there when the second factor is enabled
		Assertions.assertTrue(hasMfaFilter("true"));
		Assertions.assertFalse(hasMfaFilter("false"));
	}

	private boolean hasMfaFilter(final String enabled) {
		System.setProperty("security.mfa.enabled", enabled);
		try {
			Application.main(getArgs(getClass().getName()));
			final var chain = Application.lastContext.getBean("filterChain", SecurityFilterChain.class);
			return chain.getFilters().stream().anyMatch(MfaVerifyFilter.class::isInstance);
		} finally {
			System.clearProperty("security.mfa.enabled");
			SpringApplication.exit(Application.lastContext);
		}
	}

	@Test
	void getEnvironment() {
		final var application = new Application();
		application.environmentCode = "auto";
		Assertions.assertEquals("", application.getEnvironment());
		application.environmentCode = "any";
		Assertions.assertEquals("any", application.getEnvironment());
		application.environmentCode = "auto";
		System.setProperty("java.class.path", "any.war");
		Assertions.assertEquals("-prod", application.getEnvironment());
	}

	protected String[] getArgs(String... args) {
		return new String[] { "--spring.main.webEnvironment=false", "--spring.main.showBanner=OFF", "--spring.main.registerShutdownHook=false",
				"--server.port=0", "--spring.main.sources=" + StringUtils.arrayToCommaDelimitedString(args) };
	}

}
