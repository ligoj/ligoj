/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.ObjectMapper;

/**
 * Test class of {@link CheckResult}.
 */
class CheckResultTest {

	private final SecurityCheck check = TestChecks.check("c", CheckCategory.SECRETS, 2, 30);

	@Test
	void ratioStatuses() {
		Assertions.assertEquals(CheckStatus.NA, CheckResult.ratio(check, 0, 0).status());
		Assertions.assertEquals(CheckStatus.PASS, CheckResult.ratio(check, 3, 3).status());
		Assertions.assertEquals(CheckStatus.FAIL, CheckResult.ratio(check, 0, 3).status());
		final var partial = CheckResult.ratio(check, 1, 4);
		Assertions.assertEquals(CheckStatus.PARTIAL, partial.status());
		Assertions.assertEquals(0.25, partial.ratio());
		Assertions.assertNull(CheckResult.unknown(check).ratio());
		Assertions.assertNull(CheckResult.na(check).ratio());
		Assertions.assertEquals(1d, CheckResult.pass(check).ratio());
		Assertions.assertEquals(0d, CheckResult.fail(check).ratio());
		Assertions.assertEquals(0.5, CheckResult.partial(check, 0.5).ratio());
		Assertions.assertEquals("c", partial.id());
		Assertions.assertEquals(CheckCategory.SECRETS, partial.category());
		Assertions.assertEquals(2, partial.weight());
		Assertions.assertEquals(30, partial.cap());
	}

	@Test
	void itemsTruncated() {
		final var r = CheckResult.pass(check)
				.withItems(IntStream.range(0, 25).mapToObj(i -> String.format("i%02d", 24 - i)).toList());
		Assertions.assertEquals(20, r.items().size());
		Assertions.assertEquals("i00", r.items().getFirst());
		Assertions.assertEquals(25, r.total());
		final var d = r.withDetails(Map.of("k", 1));
		Assertions.assertEquals(Map.of("k", 1), d.details());
		Assertions.assertEquals(r.items(), d.items());
		Assertions.assertEquals(List.of(), CheckResult.pass(check).items());
	}

	@Test
	void jsonLowerCase() {
		final var json = new ObjectMapper().writeValueAsString(CheckResult.na(check));
		Assertions.assertTrue(json.contains("\"status\":\"na\""), json);
		Assertions.assertTrue(json.contains("\"category\":\"secrets\""), json);
	}
}
