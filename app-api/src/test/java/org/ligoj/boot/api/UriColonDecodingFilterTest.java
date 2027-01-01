/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.boot.api;

import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.mockito.Mockito.mock;

/**
 * Test class of {@link UriColonDecodingFilter}
 */
class UriColonDecodingFilterTest {

	private HttpServletRequest filter(final MockHttpServletRequest request) throws ServletException, IOException {
		final var chain = new MockFilterChain();
		final var response = new MockHttpServletResponse();
		new UriColonDecodingFilter().doFilter(request, response, chain);
		Assertions.assertSame(response, chain.getResponse());
		return Assertions.assertInstanceOf(HttpServletRequest.class, chain.getRequest());
	}

	@Test
	void doFilterEncodedColon() throws ServletException, IOException {
		// Both cases of the encoding
		final var request = new MockHttpServletRequest("GET", "/ligoj-api/rest/node/service%3Aid%3aldap/parameter");
		request.setServletPath("/rest/node/service%3Aid");
		request.setPathInfo("/service%3aid%3Aldap/parameter");
		final var filtered = filter(request);
		Assertions.assertEquals("/ligoj-api/rest/node/service:id:ldap/parameter", filtered.getRequestURI());
		Assertions.assertEquals("http://localhost/ligoj-api/rest/node/service:id:ldap/parameter", filtered.getRequestURL().toString());
		Assertions.assertEquals("/rest/node/service:id", filtered.getServletPath());
		Assertions.assertEquals("/service:id:ldap/parameter", filtered.getPathInfo());
	}

	@Test
	void doFilterOtherEncodingsAreKept() throws ServletException, IOException {
		// The structure of the path and the query are not altered, and a double encoding is not decoded
		final var request = new MockHttpServletRequest("GET", "/rest/node/a%2Fb%20c%253Ad");
		request.setQueryString("q=service%3Aid");
		final var filtered = filter(request);
		Assertions.assertEquals("/rest/node/a%2Fb%20c%253Ad", filtered.getRequestURI());
		Assertions.assertEquals("q=service%3Aid", filtered.getQueryString());
	}

	@Test
	void doFilterNothingToDecode() throws ServletException, IOException {
		final var request = new MockHttpServletRequest("GET", "/rest/node/service:id");
		request.setPathInfo(null);
		final var filtered = filter(request);
		Assertions.assertEquals("/rest/node/service:id", filtered.getRequestURI());
		Assertions.assertNull(filtered.getPathInfo());
	}

	@Test
	void doFilterNotHttp() throws ServletException, IOException {
		// Nothing to decode in another protocol: same request
		final var request = mock(ServletRequest.class);
		final var chain = new MockFilterChain();
		new UriColonDecodingFilter().doFilter(request, mock(ServletResponse.class), chain);
		Assertions.assertSame(request, chain.getRequest());
	}
}
