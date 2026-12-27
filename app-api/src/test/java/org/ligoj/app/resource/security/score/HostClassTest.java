/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Test class of {@link HostClass}.
 */
class HostClassTest {

	@Test
	void classes() {
		for (final var h : List.of("localhost", "LOCALHOST", "127.0.0.1", "127.1.2.3", "::1", "[::1]")) {
			Assertions.assertTrue(HostClass.isLoopback(h), h);
		}
		for (final var h : List.of("10.0.0.1", "ligoj-db", "8.8.8.8", "db.example.com")) {
			Assertions.assertFalse(HostClass.isLoopback(h), h);
		}
		for (final var h : List.of("10.1.2.3", "172.16.0.1", "172.31.255.1", "192.168.1.1", "169.254.1.1", "fd00::1",
				"fe80::1", "ligoj-db", "localhost", "127.0.0.1")) {
			Assertions.assertTrue(HostClass.isPrivate(h), h);
		}
		for (final var h : List.of("8.8.8.8", "db.example.com", "172.32.0.1", "2001:db8::1", "999.1.1.1")) {
			Assertions.assertFalse(HostClass.isPrivate(h), h);
		}
		Assertions.assertFalse(HostClass.isPrivate(null));
		Assertions.assertFalse(HostClass.isLoopback(null));
		Assertions.assertFalse(HostClass.isPrivate(""));
	}

	@Test
	void hostOf() {
		Assertions.assertEquals("ligoj-db", HostClass.hostOf("jdbc:postgresql://ligoj-db:5432/ligoj?ssl=true"));
		Assertions.assertEquals("h", HostClass.hostOf("jdbc:mysql://h/db"));
		Assertions.assertEquals("h", HostClass.hostOf("https://h/x"));
		Assertions.assertEquals("::1", HostClass.hostOf("http://[::1]:8080/x"));
		Assertions.assertNull(HostClass.hostOf("not a url"));
		Assertions.assertNull(HostClass.hostOf("file:/no/host"));
		Assertions.assertNull(HostClass.hostOf(null));
	}
}
