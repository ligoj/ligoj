/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Compute the score from the check results: weighted average of the scored checks, lowered to the smallest cap among
 * the failing checks.
 */
public final class ScoreCalculator {

	private static final Set<CheckStatus> SCORED = Set.of(CheckStatus.PASS, CheckStatus.PARTIAL, CheckStatus.FAIL);

	private ScoreCalculator() {
		// Utility class
	}

	/**
	 * Compute the score.
	 *
	 * @param results The check results.
	 * @param uiFacts The UI container facts were received.
	 * @return The score with the ordered results.
	 */
	public static SecurityScoreVo compute(final List<CheckResult> results, final boolean uiFacts) {
		final var checks = results.stream()
				.sorted(Comparator.comparing(CheckResult::category).thenComparing(CheckResult::id)).toList();
		final var scored = checks.stream().filter(r -> SCORED.contains(r.status())).toList();
		final var weights = scored.stream().mapToDouble(CheckResult::weight).sum();
		if (weights == 0) {
			return new SecurityScoreVo(null, null, null, null, uiFacts, checks);
		}
		final var uncapped = (int) Math.round(100 * scored.stream().mapToDouble(r -> r.weight() * r.ratio()).sum() / weights);
		final var capping = scored.stream().filter(r -> r.status() == CheckStatus.FAIL && r.cap() != null)
				.filter(r -> r.cap() < uncapped).min(Comparator.comparing(CheckResult::cap));
		final var score = capping.map(CheckResult::cap).orElse(uncapped);
		return new SecurityScoreVo(score, uncapped, grade(score), capping.map(CheckResult::id).orElse(null), uiFacts,
				checks);
	}

	private static String grade(final int score) {
		if (score >= 80) {
			return "good";
		}
		return score >= 50 ? "check" : "bad";
	}
}
