/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.boot.web;

import org.eclipse.jetty.http.HttpException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * HTTP answers of the started {@link Application}: what a client reads from the redirects and from the error pages.
 * The requests are written in a raw socket: no HTTP client accepts to send the invalid ones.
 */
class ApplicationHttpTest {

	private ConfigurableApplicationContext context;

	@AfterEach
	void stop() {
		SpringApplication.exit(context);
		// Exported by the application for its proxies, and read before the configuration by the next starts
		List.of("api", "manage", "plugins").forEach(endpoint -> System.clearProperty("ligoj.endpoint." + endpoint + ".url"));
	}

	private void start(final String... args) {
		start(new SpringApplication(Application.class), args);
	}

	private void start(final SpringApplication application, final String... args) {
		final var allArgs = new ArrayList<>(List.of("--server.port=0", "--server.address=127.0.0.1", "--spring.main.register-shutdown-hook=false"));
		allArgs.addAll(List.of(args));
		context = application.run(allArgs.toArray(String[]::new));
	}

	private String send(final String methodAndTarget, final String... headers) throws IOException {
		try (var socket = new Socket(InetAddress.getLoopbackAddress(), context.getEnvironment().getRequiredProperty("local.server.port", Integer.class))) {
			socket.setSoTimeout(10000);
			final var request = methodAndTarget + " HTTP/1.1\r\nHost: internal:8080\r\nConnection: close\r\n"
					+ Arrays.stream(headers).map(h -> h + "\r\n").collect(Collectors.joining()) + "\r\n";
			socket.getOutputStream().write(request.getBytes(StandardCharsets.ISO_8859_1));
			socket.shutdownOutput();
			return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private String getLocation(final String target, final String... headers) throws IOException {
		return send("GET " + target, headers).lines().filter(l -> l.startsWith("Location: ")).map(l -> l.substring(10)).findFirst().orElse(null);
	}

	/**
	 * The host of a redirect never comes from the client: "X-Forwarded-Host" is not checked, and a shared cache could
	 * serve this redirect to the other users.
	 */
	@Test
	void redirectIgnoresForwardedHost() throws IOException {
		start();
		Assertions.assertEquals("/ligoj/login.html", getLocation("/ligoj/"));
		Assertions.assertEquals("/ligoj/login.html", getLocation("/ligoj/", "X-Forwarded-Host: evil.example"));
		Assertions.assertEquals("/ligoj/login.html", getLocation("/ligoj/", "X-Forwarded-Host: evil.example", "X-Forwarded-Proto: https"));
	}

	/**
	 * Behind a reverse proxy, the redirect to the identity provider is absolute, and the return address is the public
	 * one.
	 */
	@Test
	void redirectToIdentityProvider() throws IOException {
		final var client = "--spring.security.oauth2.client.";
		start("--security=OAuth2Bff", "--ligoj.security.login.url=/oauth2/authorization/junit",
				client + "provider.junit.authorization-uri=https://idp.example/auth", client + "provider.junit.token-uri=https://idp.example/token",
				client + "provider.junit.user-info-uri=https://idp.example/user", client + "provider.junit.user-name-attribute=sub",
				client + "registration.junit.provider=junit", client + "registration.junit.client-id=ligoj",
				client + "registration.junit.client-secret=junit", client + "registration.junit.scope=profile",
				client + "registration.junit.authorization-grant-type=authorization_code",
				client + "registration.junit.redirect-uri={baseUrl}/login/oauth2/code/{registrationId}");
		final var location = getLocation("/ligoj/oauth2/authorization/junit", "X-Forwarded-Host: ligoj.example", "X-Forwarded-Proto: https");
		Assertions.assertTrue(location.startsWith("https://idp.example/auth?"), location);
		Assertions.assertTrue(location.contains("redirect_uri=https://ligoj.example/ligoj/login/oauth2/code/junit"), location);
	}

	/**
	 * An invalid request gets the static page, not the one of Jetty.
	 */
	@Test
	void invalidRequestPage() throws IOException {
		start();
		final var response = send("GET /ligoj/login?x=%ZZ");
		Assertions.assertTrue(response.startsWith("HTTP/1.1 400 "), response);
		Assertions.assertTrue(response.contains("<h1>Invalid request</h1>"), response);
		assertNoInternals(response);
	}

	/**
	 * The form of a login cut before its end gets the static page too.
	 */
	@Test
	void incompleteLoginPage() throws IOException {
		start();
		final var response = send("POST /ligoj/login", "Content-Type: application/x-www-form-urlencoded", "Content-Length: 50");
		Assertions.assertTrue(response.startsWith("HTTP/1.1 400 "), response);
		Assertions.assertTrue(response.contains("<h1>Invalid request</h1>"), response);
		assertNoInternals(response);
	}

	/**
	 * A status without its own page gets the page of its kind, whatever the accepted type: the page of Jetty shows the
	 * Java classes, the servlet and the stack trace.
	 */
	@ParameterizedTest
	@CsvSource({ "418,text/html,Invalid request", "418,application/json,Invalid request", "418,text/plain,Invalid request",
			"502,text/html,Server error", "502,application/json,Server error" })
	void defaultErrorPage(final String status, final String accept, final String title) throws IOException {
		final var application = new SpringApplication(Application.class);
		application.addInitializers(c -> ((GenericApplicationContext) c).registerBean("failing", ServletRegistrationBean.class,
				() -> new ServletRegistrationBean<>(new FailingServlet(), "/lib/failing")));
		start(application);
		final var response = send("GET /ligoj/lib/failing?" + status, "Accept: " + accept);
		Assertions.assertTrue(response.startsWith("HTTP/1.1 " + status + " "), response);
		Assertions.assertTrue(response.contains("<h1>" + title + "</h1>"), response);
		assertNoInternals(response);
	}

	/**
	 * Servlet failing with the status given by the query.
	 */
	private static class FailingServlet extends HttpServlet {
		@Override
		protected void doGet(final HttpServletRequest request, final HttpServletResponse response) {
			throw new HttpException.RuntimeException(Integer.parseInt(request.getQueryString()), "junit", new IllegalStateException("junit"));
		}
	}

	private void assertNoInternals(final String response) {
		for (final var internal : List.of("org.", "java.", "Exception", "SERVLET", "servlet", "aused by", "AUSED")) {
			Assertions.assertFalse(response.contains(internal), () -> internal + " in " + response);
		}
	}
}
