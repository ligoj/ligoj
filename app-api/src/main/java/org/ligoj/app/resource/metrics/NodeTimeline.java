/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.ligoj.app.resource.metrics.AvailabilityVo.Availability;

/**
 * Status changes of a node, in the order of their registration. Only the changes are stored: a status lasts until the next
 * one, and nothing is known before the first one.
 */
class NodeTimeline {

	/**
	 * Precision of the ratios: 4 decimals, so 0.01 %.
	 */
	private static final double PRECISION = 10000d;

	/**
	 * A status change.
	 */
	private record Change(Instant date, boolean up) {
	}

	private final List<Change> changes = new ArrayList<>();

	/**
	 * Add the next status, in the order of registration. A repeated status is not a change. A date may precede the
	 * previous one, when the time zone of the API changed between two checks: the previous status has then no known
	 * duration, and is replaced.
	 *
	 * @param date The date of the status.
	 * @param up   <code>true</code> for the up status.
	 */
	void add(final Instant date, final boolean up) {
		var from = date;
		if (!changes.isEmpty() && !date.isAfter(changes.getLast().date())) {
			from = changes.removeLast().date();
		}
		if (changes.isEmpty() || changes.getLast().up() != up) {
			changes.add(new Change(from, up));
		}
	}

	/**
	 * Compute the availability within a window. At least one status is required.
	 *
	 * @param bounds The bounds of the consecutive periods of the window, the last one being the current time.
	 * @return The availability.
	 */
	Availability compute(final List<Instant> bounds) {
		final var start = bounds.getFirst();
		final var end = bounds.getLast();
		final var known = new long[bounds.size() - 1];
		final var down = new long[known.length];
		var incidents = 0;
		var longest = 0L;
		for (var i = 0; i < changes.size(); i++) {
			final var change = changes.get(i);
			final var to = i + 1 < changes.size() ? changes.get(i + 1).date() : end;
			if (to.isAfter(start)) {
				final var from = max(change.date(), start);
				spread(from, to, bounds, known);
				if (!change.up()) {
					spread(from, to, bounds, down);
					incidents++;
					longest = Math.max(longest, Duration.between(from, to).toMillis());
				}
			}
		}
		final var history = new ArrayList<Double>(known.length);
		var totalKnown = 0L;
		var totalDown = 0L;
		for (var i = 0; i < known.length; i++) {
			history.add(ratio(known[i], down[i]));
			totalKnown += known[i];
			totalDown += down[i];
		}
		final var last = changes.getLast();
		return new Availability(last.up(), last.date(), max(changes.getFirst().date(), start),
				ratio(totalKnown, totalDown), incidents, totalDown / 1000, longest / 1000, history);
	}

	private static Instant max(final Instant a, final Instant b) {
		return a.isAfter(b) ? a : b;
	}

	private static Instant min(final Instant a, final Instant b) {
		return a.isBefore(b) ? a : b;
	}

	/**
	 * Add a time range to the periods it crosses, in milliseconds.
	 */
	private static void spread(final Instant from, final Instant to, final List<Instant> bounds, final long[] periods) {
		for (var i = 0; i < periods.length; i++) {
			periods[i] += Math.max(0, Duration.between(max(from, bounds.get(i)), min(to, bounds.get(i + 1))).toMillis());
		}
	}

	/**
	 * Return the up ratio, rounded down: a short outage is never a perfect availability.
	 */
	private static Double ratio(final long known, final long down) {
		return known == 0 ? null : (Double) (Math.floor((known - down) * PRECISION / known) / PRECISION);
	}
}
