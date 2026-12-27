/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.Map;

/**
 * Test helpers building checks and results.
 */
public final class TestChecks {

	private TestChecks() {
		// Helpers only
	}

	/**
	 * Return a check with a fixed identity.
	 *
	 * @param id       The check identifier.
	 * @param category The category.
	 * @param weight   The weight.
	 * @param cap      The optional cap.
	 * @return A check returning <code>pass</code>.
	 */
	public static SecurityCheck check(final String id, final CheckCategory category, final int weight, final Integer cap) {
		return new SecurityCheck() {
			@Override
			public String id() {
				return id;
			}

			@Override
			public CheckCategory category() {
				return category;
			}

			@Override
			public int weight() {
				return weight;
			}

			@Override
			public Integer cap() {
				return cap;
			}

			@Override
			public CheckResult evaluate(final ScoreContext context) {
				return CheckResult.pass(this);
			}
		};
	}

	/**
	 * Return a result built directly.
	 *
	 * @param id     The check identifier.
	 * @param weight The weight.
	 * @param status The status.
	 * @param ratio  The ratio.
	 * @param cap    The cap.
	 * @return The result.
	 */
	public static CheckResult result(final String id, final int weight, final CheckStatus status, final Double ratio,
			final Integer cap) {
		return result(id, CheckCategory.SECRETS, weight, status, ratio, cap);
	}

	/**
	 * Return a result built directly.
	 *
	 * @param id       The check identifier.
	 * @param category The category.
	 * @param weight   The weight.
	 * @param status   The status.
	 * @param ratio    The ratio.
	 * @param cap      The cap.
	 * @return The result.
	 */
	public static CheckResult result(final String id, final CheckCategory category, final int weight,
			final CheckStatus status, final Double ratio, final Integer cap) {
		return new CheckResult(id, category, weight, status, ratio, cap, Map.of(), java.util.List.of(), 0);
	}
}
