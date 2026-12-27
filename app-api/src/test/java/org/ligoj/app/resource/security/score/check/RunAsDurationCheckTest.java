/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import static org.ligoj.app.resource.security.score.CheckStatus.PARTIAL;
import static org.ligoj.app.resource.security.score.CheckStatus.PASS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.ligoj.app.resource.security.runas.RunAsPolicy;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;

/**
 * Test of {@link RunAsDurationCheck}.
 */
class RunAsDurationCheckTest {

	private CheckResult evaluate(final int max) {
		final var policy = mock(RunAsPolicy.class);
		when(policy.getMaxMinutes()).thenReturn(max);
		final var check = new RunAsDurationCheck();
		check.policy = policy;
		return check.evaluate(new ScoreContext(null, "https"));
	}

	@Test
	void identity() {
		final var check = new RunAsDurationCheck();
		Assertions.assertEquals("run-as-duration", check.id());
		Assertions.assertEquals(CheckCategory.AUTHENTICATION, check.category());
		Assertions.assertEquals(1, check.weight());
		Assertions.assertNull(check.cap());
	}

	@Test
	void evaluate() {
		final var defaults = evaluate(20);
		Assertions.assertEquals(PASS, defaults.status());
		Assertions.assertEquals(Map.of("minutes", 20), defaults.details());
		Assertions.assertEquals(PASS, evaluate(10).status());
		final var disabled = evaluate(0);
		Assertions.assertEquals(PASS, disabled.status());
		Assertions.assertEquals(Map.of("minutes", 0), disabled.details());
		final var longer = evaluate(40);
		Assertions.assertEquals(PARTIAL, longer.status());
		Assertions.assertEquals(0.5, longer.ratio());
		Assertions.assertEquals(Map.of("minutes", 40), longer.details());
		Assertions.assertEquals(PARTIAL, evaluate(21).status());
	}
}
