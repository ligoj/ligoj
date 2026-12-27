/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Result of a security check. Carries counts and identifiers only, never a secret value.
 *
 * @param id       The check identifier.
 * @param category The check category.
 * @param weight   The check weight.
 * @param status   The status.
 * @param ratio    The satisfied fraction, from 0 to 1. <code>null</code> for <code>unknown</code> and <code>na</code>.
 * @param cap      The cap of the check, applied when it fails.
 * @param details  The counts explaining the result.
 * @param items    Up to {@value #MAX_ITEMS} identifiers to fix, sorted.
 * @param total    The number of identifiers to fix, may exceed the listed items.
 */
public record CheckResult(String id, CheckCategory category, int weight, CheckStatus status, Double ratio, Integer cap,
		Map<String, Object> details, List<String> items, int total) {

	/**
	 * Maximum listed items.
	 */
	public static final int MAX_ITEMS = 20;

	private static CheckResult of(final SecurityCheck check, final CheckStatus status, final Double ratio) {
		return new CheckResult(check.id(), check.category(), check.weight(), status, ratio, check.cap(), Map.of(),
				List.of(), 0);
	}

	/**
	 * Return a passing result.
	 *
	 * @param check The check.
	 * @return The result.
	 */
	public static CheckResult pass(final SecurityCheck check) {
		return of(check, CheckStatus.PASS, 1d);
	}

	/**
	 * Return a failing result.
	 *
	 * @param check The check.
	 * @return The result.
	 */
	public static CheckResult fail(final SecurityCheck check) {
		return of(check, CheckStatus.FAIL, 0d);
	}

	/**
	 * Return a partial result.
	 *
	 * @param check The check.
	 * @param ratio The satisfied fraction.
	 * @return The result.
	 */
	public static CheckResult partial(final SecurityCheck check, final double ratio) {
		return of(check, CheckStatus.PARTIAL, ratio);
	}

	/**
	 * Return a result for a check that could not be measured.
	 *
	 * @param check The check.
	 * @return The result.
	 */
	public static CheckResult unknown(final SecurityCheck check) {
		return of(check, CheckStatus.UNKNOWN, null);
	}

	/**
	 * Return a result for a check that does not apply.
	 *
	 * @param check The check.
	 * @return The result.
	 */
	public static CheckResult na(final SecurityCheck check) {
		return of(check, CheckStatus.NA, null);
	}

	/**
	 * Return a result from a count of compliant elements.
	 *
	 * @param check The check.
	 * @param good  The compliant elements.
	 * @param all   All elements.
	 * @return <code>na</code> when there is no element, <code>pass</code> when all are compliant, <code>fail</code>
	 *         when none is, <code>partial</code> otherwise.
	 */
	public static CheckResult ratio(final SecurityCheck check, final long good, final long all) {
		if (all == 0) {
			return na(check);
		}
		if (good == all) {
			return pass(check);
		}
		return good == 0 ? fail(check) : partial(check, (double) good / all);
	}

	/**
	 * Return a copy with these details.
	 *
	 * @param newDetails The counts explaining the result.
	 * @return The new result.
	 */
	public CheckResult withDetails(final Map<String, Object> newDetails) {
		return new CheckResult(id, category, weight, status, ratio, cap, newDetails, items, total);
	}

	/**
	 * Return a copy with these items: sorted, the first {@value #MAX_ITEMS} kept.
	 *
	 * @param all All identifiers to fix.
	 * @return The new result.
	 */
	public CheckResult withItems(final Collection<String> all) {
		return new CheckResult(id, category, weight, status, ratio, cap, details,
				all.stream().sorted().limit(MAX_ITEMS).toList(), all.size());
	}
}
