/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import static org.ligoj.app.resource.security.score.CheckStatus.FAIL;
import static org.ligoj.app.resource.security.score.CheckStatus.NA;
import static org.ligoj.app.resource.security.score.CheckStatus.PARTIAL;
import static org.ligoj.app.resource.security.score.CheckStatus.PASS;
import static org.ligoj.app.resource.security.score.CheckStatus.UNKNOWN;
import static org.ligoj.app.resource.security.score.TestChecks.result;

import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Test class of {@link ScoreCalculator}.
 */
class ScoreCalculatorTest {

	@Test
	void weightedAverage() {
		final var s = ScoreCalculator.compute(List.of(result("a", 3, PASS, 1d, null), result("b", 1, PARTIAL, .5, null),
				result("c", 2, UNKNOWN, null, null)), true);
		Assertions.assertEquals(88, s.score());
		Assertions.assertEquals(88, s.uncapped());
		Assertions.assertEquals("good", s.grade());
		Assertions.assertNull(s.cappedBy());
		Assertions.assertTrue(s.uiFacts());
		Assertions.assertEquals(3, s.checks().size());
	}

	@Test
	void smallestCap() {
		final var s = ScoreCalculator.compute(List.of(result("a", 3, PASS, 1d, null), result("m", 3, FAIL, 0d, 30),
				result("t", 3, FAIL, 0d, 20), result("x", 1, PASS, 1d, 50)), true);
		Assertions.assertEquals(20, s.score());
		Assertions.assertEquals(40, s.uncapped());
		Assertions.assertEquals("t", s.cappedBy());
		Assertions.assertEquals("bad", s.grade());
	}

	@Test
	void capAboveScore() {
		final var s = ScoreCalculator.compute(List.of(result("a", 1, FAIL, 0d, 50)), false);
		Assertions.assertEquals(0, s.score());
		Assertions.assertNull(s.cappedBy());
	}

	@Test
	void grades() {
		Assertions.assertEquals("good", grade(80));
		Assertions.assertEquals("check", grade(79));
		Assertions.assertEquals("check", grade(50));
		Assertions.assertEquals("bad", grade(49));
	}

	private String grade(final int percent) {
		return ScoreCalculator.compute(List.of(result("a", 100, PARTIAL, percent / 100d, null)), true).grade();
	}

	@Test
	void nothingScored() {
		final var s = ScoreCalculator.compute(List.of(result("a", 1, NA, null, null)), false);
		Assertions.assertNull(s.score());
		Assertions.assertNull(s.uncapped());
		Assertions.assertNull(s.grade());
		Assertions.assertFalse(s.uiFacts());
	}

	@Test
	void ordered() {
		final var s = ScoreCalculator.compute(List.of(result("b", CheckCategory.TRANSPORT, 1, PASS, 1d, null),
				result("z", CheckCategory.AUTHENTICATION, 1, PASS, 1d, null),
				result("a", CheckCategory.TRANSPORT, 1, PASS, 1d, null)), true);
		Assertions.assertEquals(List.of("z", "a", "b"), s.checks().stream().map(CheckResult::id).toList());
	}
}
