package org.ligoj.app.http.security.mfa;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;

/**
 * Test class of {@link MfaAccessDeniedHandler}.
 */
class MfaAccessDeniedHandlerTest {

	private final MfaAccessDeniedHandler handler = new MfaAccessDeniedHandler("/login.html?denied");

	private MockHttpServletRequest request() {
		final var request = new MockHttpServletRequest("GET", "/ligoj/index.html");
		request.setContextPath("/ligoj");
		return request;
	}

	@Test
	void pendingGoesToTheMfaPage() throws Exception {
		final var request = request();
		request.getSession(true).setAttribute(MfaSupport.ATTRIBUTE_PENDING, Boolean.TRUE);
		request.getSession().setAttribute(MfaSupport.ATTRIBUTE_DEVICES, "[{\"id\":1}]");
		final var response = new MockHttpServletResponse();
		handler.handle(request, response, new AccessDeniedException("denied"));
		Assertions.assertEquals("/ligoj/mfa.html", response.getRedirectedUrl());
		Assertions.assertNull(response.getForwardedUrl());
	}

	@Test
	void notPendingGoesToTheErrorPage() throws Exception {
		final var response = new MockHttpServletResponse();
		handler.handle(request(), response, new AccessDeniedException("denied"));
		Assertions.assertEquals(403, response.getStatus());
		Assertions.assertEquals("/login.html?denied", response.getForwardedUrl());
		Assertions.assertNull(response.getRedirectedUrl());
	}
}
