/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.http.proxy;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/**
 * Test class of {@link UiSecurityFacts}
 */
class UiSecurityFactsTest {

	@Test
	void staticPart() {
		// The application defaults
		Assertions.assertEquals(
				"mode=Rest;preauth=false;preauthcred=false;mfa=true;endpoint=http-private;cookie=true;httponly=true;samesite=unset;sessions=1;apikeylogin=false;prod=false",
				new UiSecurityFacts(new MockEnvironment()).staticPart());
		final var environment = new MockEnvironment().withProperty("security", "OAuth2Bff")
				.withProperty("security.pre-auth-principal", "SM_USER")
				.withProperty("security.pre-auth-credentials", "X-Token").withProperty("security.mfa.enabled", "false")
				.withProperty("ligoj.endpoint.api.url", "https://x.example.com")
				.withProperty("server.servlet.session.cookie.secure", "false")
				.withProperty("server.servlet.session.cookie.http-only", "false")
				.withProperty("server.servlet.session.cookie.same-site", "None")
				.withProperty("security.max-sessions", "-1").withProperty("ligoj.security.login-by-api-key", "true");
		environment.setActiveProfiles("prod");
		Assertions.assertEquals(
				"mode=OAuth2Bff;preauth=true;preauthcred=true;mfa=false;endpoint=https;cookie=false;httponly=false;samesite=none;sessions=-1;apikeylogin=true;prod=true",
				new UiSecurityFacts(environment).staticPart());
		Assertions.assertTrue(new UiSecurityFacts(new MockEnvironment().withProperty("security.pre-auth-principal", " "))
				.staticPart().contains("preauth=false;"));
	}

	@Test
	void endpointClass() {
		Assertions.assertEquals("https", UiSecurityFacts.endpointClass("https://api.example.com/rest"));
		Assertions.assertEquals("https", UiSecurityFacts.endpointClass("HTTPS://api.example.com/rest"));
		Assertions.assertEquals("http-private", UiSecurityFacts.endpointClass("http://10.0.0.5:8081/rest"));
		Assertions.assertEquals("http-private", UiSecurityFacts.endpointClass("http://172.20.0.5:8081/rest"));
		Assertions.assertEquals("http-private", UiSecurityFacts.endpointClass("http://192.168.1.5/rest"));
		Assertions.assertEquals("http-private", UiSecurityFacts.endpointClass("http://169.254.1.5/rest"));
		Assertions.assertEquals("http-private", UiSecurityFacts.endpointClass("http://localhost:8081/ligoj-api/rest"));
		Assertions.assertEquals("http-private", UiSecurityFacts.endpointClass("http://127.0.0.1:8081/rest"));
		Assertions.assertEquals("http-private", UiSecurityFacts.endpointClass("http://[::1]:8081/rest"));
		Assertions.assertEquals("http-private", UiSecurityFacts.endpointClass("http://[fd12::5]:8081/rest"));
		Assertions.assertEquals("http-private", UiSecurityFacts.endpointClass("http://ligoj-api:8081/rest"));
		Assertions.assertEquals("http-public", UiSecurityFacts.endpointClass("http://api.example.com/rest"));
		Assertions.assertEquals("http-public", UiSecurityFacts.endpointClass("http://172.32.0.5/rest"));
		Assertions.assertEquals("http-public", UiSecurityFacts.endpointClass("http://[2001:db8::5]/rest"));
		// Not a valid host for java.net.URI
		Assertions.assertEquals("unknown", UiSecurityFacts.endpointClass("http://999.1.1.1/rest"));
		Assertions.assertEquals("unknown", UiSecurityFacts.endpointClass("not a url"));
		Assertions.assertEquals("unknown", UiSecurityFacts.endpointClass("file:/no/host"));
		Assertions.assertEquals("unknown", UiSecurityFacts.endpointClass(null));
	}

	@Test
	void isPrivate() {
		// An invalid literal is never resolved
		Assertions.assertFalse(UiSecurityFacts.isPrivate("999.1.1.1"));
		Assertions.assertFalse(UiSecurityFacts.isPrivate("fe80::zz"));
		Assertions.assertTrue(UiSecurityFacts.isPrivate("LocalHost"));
	}

	@Test
	void loopback() {
		Assertions.assertTrue(UiSecurityFacts.isLoopback("127.0.0.1"));
		Assertions.assertTrue(UiSecurityFacts.isLoopback("127.1.2.3"));
		Assertions.assertTrue(UiSecurityFacts.isLoopback("::1"));
		Assertions.assertTrue(UiSecurityFacts.isLoopback("0:0:0:0:0:0:0:1"));
		Assertions.assertTrue(UiSecurityFacts.isLoopback("[::1]"));
		Assertions.assertFalse(UiSecurityFacts.isLoopback("10.0.0.1"));
		Assertions.assertFalse(UiSecurityFacts.isLoopback(null));
	}
}
