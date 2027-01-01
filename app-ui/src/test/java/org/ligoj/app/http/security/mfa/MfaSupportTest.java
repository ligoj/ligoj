package org.ligoj.app.http.security.mfa;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Test class of {@link MfaSupport}.
 */
class MfaSupportTest {

	private MockHttpServletRequest request(final Object pending, final Object devices) {
		final var request = new MockHttpServletRequest("GET", "/ligoj/index.html");
		request.getSession(true).setAttribute(MfaSupport.ATTRIBUTE_PENDING, pending);
		request.getSession().setAttribute(MfaSupport.ATTRIBUTE_DEVICES, devices);
		return request;
	}

	@Test
	void isPending() {
		Assertions.assertTrue(MfaSupport.isPending(request(Boolean.TRUE, "[{\"id\":1}]")));
	}

	@Test
	void isPendingNoSession() {
		final var request = new MockHttpServletRequest("GET", "/ligoj/index.html");
		Assertions.assertFalse(MfaSupport.isPending(request));
		Assertions.assertNull(request.getSession(false));
	}

	@Test
	void isPendingNotFlagged() {
		// The session exists, the second factor is not expected: the other attributes are left untouched
		final var request = request(null, "[{\"id\":1}]");
		Assertions.assertFalse(MfaSupport.isPending(request));
		Assertions.assertEquals("[{\"id\":1}]", request.getSession().getAttribute(MfaSupport.ATTRIBUTE_DEVICES));
	}

	@Test
	void isPendingWithoutDevicesIsStale() {
		// Nothing to verify against: the flag is dropped
		for (final var devices : new Object[] { null, 1, "", " ", "[]", " [] " }) {
			final var request = request(Boolean.TRUE, devices);
			Assertions.assertFalse(MfaSupport.isPending(request), () -> "devices: " + devices);
			Assertions.assertNull(request.getSession().getAttribute(MfaSupport.ATTRIBUTE_PENDING));
			Assertions.assertNull(request.getSession().getAttribute(MfaSupport.ATTRIBUTE_DEVICES));
		}
	}
}
