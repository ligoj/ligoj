/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.Arrays;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Test class of {@link WeakValue}
 */
class WeakValueTest {

	@Test
	void rules() {
		// Known values, short ones, digits only, lower case only, upper case only
		for (final var v : Arrays.asList("admin", "ChangeMe", " Public ", "abc12", "123456789", "abcdefgh", "ABCDEFGH")) {
			Assertions.assertTrue(WeakValue.isWeak(v), v);
		}
		for (final var v : Arrays.asList("S7rong!Value", "abcdef1", "AbcdefGh", "", "  ", null)) {
			Assertions.assertFalse(WeakValue.isWeak(v), String.valueOf(v));
		}
	}
}
