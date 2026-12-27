/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Test class of {@link UiFacts}.
 */
class UiFactsTest {

	@Test
	void parse() {
		final var f = UiFacts.parse(
				"mode=Rest;preauth=false;mfa=true;endpoint=http-private;cookie=true;scheme=https;client=remote;debug=false;root=false");
		Assertions.assertEquals("Rest", f.mode());
		Assertions.assertEquals(Boolean.FALSE, f.preauth());
		Assertions.assertEquals(Boolean.TRUE, f.mfa());
		Assertions.assertEquals("http-private", f.endpoint());
		Assertions.assertEquals(Boolean.TRUE, f.cookie());
		Assertions.assertEquals("https", f.scheme());
		Assertions.assertEquals("remote", f.client());
		Assertions.assertEquals(Boolean.FALSE, f.debug());
		Assertions.assertEquals(Boolean.FALSE, f.root());
		Assertions.assertFalse(f.external());
	}

	@Test
	void parseSecondBatch() {
		final var f = UiFacts.parse("prod=true;sessions=-1;httponly=false;samesite=none;apikeylogin=true;preauthcred=false");
		Assertions.assertEquals(Boolean.TRUE, f.prod());
		Assertions.assertEquals(-1, f.sessions());
		Assertions.assertEquals(Boolean.FALSE, f.httponly());
		Assertions.assertEquals("none", f.samesite());
		Assertions.assertEquals(Boolean.TRUE, f.apikeylogin());
		Assertions.assertEquals(Boolean.FALSE, f.preauthcred());
		final var old = UiFacts.parse("mode=Rest;sessions=many");
		Assertions.assertNull(old.sessions());
		Assertions.assertNull(old.prod());
		Assertions.assertNull(old.samesite());
	}

	@Test
	void external() {
		Assertions.assertTrue(UiFacts.parse("mode=OAuth2Bff").external());
		Assertions.assertTrue(UiFacts.parse("mode=Rest;preauth=true").external());
		Assertions.assertFalse(UiFacts.parse("mode=Rest").external());
	}

	@Test
	void lenient() {
		Assertions.assertNull(UiFacts.parse(null));
		Assertions.assertNull(UiFacts.parse("  "));
		final var f = UiFacts.parse("garbage;mode=;mfa=maybe;other=1;=x;cookie=FALSE");
		Assertions.assertNull(f.mode());
		Assertions.assertNull(f.mfa());
		Assertions.assertEquals(Boolean.FALSE, f.cookie());
	}
}
