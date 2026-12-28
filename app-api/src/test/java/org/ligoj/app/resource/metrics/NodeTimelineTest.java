/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Test class of {@link NodeTimeline}.
 */
class NodeTimelineTest {

	private static final Instant START = Instant.parse("2026-12-01T00:00:00Z");

	/**
	 * Four periods of one day, the last one still running: the window ends at noon of the 4th.
	 */
	private static final List<Instant> BOUNDS = List.of(START, START.plus(1, ChronoUnit.DAYS),
			START.plus(2, ChronoUnit.DAYS), START.plus(3, ChronoUnit.DAYS), at(84));

	private static Instant at(final long hours) {
		return START.plus(hours, ChronoUnit.HOURS);
	}

	private static NodeTimeline timeline(final Object... changes) {
		final var timeline = new NodeTimeline();
		for (var i = 0; i < changes.length; i += 2) {
			timeline.add(at((Integer) changes[i]), "UP".equals(changes[i + 1]));
		}
		return timeline;
	}

	@Test
	void upBeforeTheWindow() {
		final var result = timeline(-100, "UP").compute(BOUNDS);
		Assertions.assertTrue(result.up());
		Assertions.assertEquals(at(-100), result.since());
		Assertions.assertEquals(START, result.from());
		Assertions.assertEquals(1d, result.uptime());
		Assertions.assertEquals(0, result.incidents());
		Assertions.assertEquals(0, result.downtime());
		Assertions.assertEquals(0, result.longest());
		Assertions.assertEquals(List.of(1d, 1d, 1d, 1d), result.history());
	}

	/**
	 * Only the last status before the window counts.
	 */
	@Test
	void downBeforeTheWindow() {
		final var result = timeline(-100, "UP", -10, "DOWN", 12, "UP").compute(BOUNDS);
		Assertions.assertTrue(result.up());
		Assertions.assertEquals(at(12), result.since());
		Assertions.assertEquals(1, result.incidents());
		Assertions.assertEquals(12 * 3600, result.downtime());
		Assertions.assertEquals(12 * 3600, result.longest(), "Clipped to the window");
		Assertions.assertEquals(List.of(0.5, 1d, 1d, 1d), result.history());
		Assertions.assertEquals(72d / 84, result.uptime(), 1e-4);
	}

	/**
	 * Nothing is known before the first check: neither up nor down.
	 */
	@Test
	void discoveredInTheWindow() {
		final var result = timeline(36, "UP", 48, "DOWN", 54, "UP", 72, "DOWN").compute(BOUNDS);
		Assertions.assertFalse(result.up());
		Assertions.assertEquals(at(72), result.since());
		Assertions.assertEquals(at(36), result.from());
		Assertions.assertEquals(2, result.incidents());
		Assertions.assertEquals(18 * 3600, result.downtime());
		Assertions.assertEquals(12 * 3600, result.longest());
		Assertions.assertEquals(java.util.Arrays.asList(null, 1d, 0.75, 0d), result.history());
		Assertions.assertEquals(30d / 48, result.uptime(), 1e-4);
	}

	/**
	 * An outage over several periods is one incident, and a repeated status is not a change.
	 */
	@Test
	void repeatedStatus() {
		final var result = timeline(-1, "UP", 12, "DOWN", 30, "DOWN", 60, "UP", 61, "UP").compute(BOUNDS);
		Assertions.assertEquals(1, result.incidents());
		Assertions.assertEquals(48 * 3600, result.downtime());
		Assertions.assertEquals(48 * 3600, result.longest());
		Assertions.assertEquals(at(60), result.since());
		Assertions.assertEquals(List.of(0.5, 0d, 0.5, 1d), result.history());
	}

	/**
	 * The dates may go back, when the time zone of the API changed between two checks: the order of the changes is
	 * right, and the previous status has no known duration.
	 */
	@Test
	void dateBeforeThePreviousOne() {
		final var result = timeline(-1, "UP", 20, "DOWN", 5, "UP").compute(BOUNDS);
		Assertions.assertTrue(result.up());
		Assertions.assertEquals(at(-1), result.since());
		Assertions.assertEquals(0, result.incidents());
		Assertions.assertEquals(1d, result.uptime());

		final var down = timeline(20, "UP", 5, "DOWN").compute(BOUNDS);
		Assertions.assertFalse(down.up());
		Assertions.assertEquals(at(20), down.since(), "Not before the previous change");
		Assertions.assertEquals(at(20), down.from());
		Assertions.assertEquals(1, down.incidents());
		Assertions.assertEquals(0d, down.uptime());
	}

	/**
	 * A short outage is never rounded to a perfect availability.
	 */
	@Test
	void shortOutage() {
		final var timeline = new NodeTimeline();
		timeline.add(at(-1), true);
		timeline.add(at(1), false);
		timeline.add(at(1).plusSeconds(1), true);
		final var result = timeline.compute(BOUNDS);
		Assertions.assertEquals(1, result.downtime());
		Assertions.assertEquals(0.9999, result.uptime());
		Assertions.assertEquals(0.9999, result.history().getFirst());
	}

	/**
	 * A change at the very end of the window: the status is known, with no duration yet.
	 */
	@Test
	void discoveredNow() {
		final var result = timeline(84, "DOWN").compute(BOUNDS);
		Assertions.assertFalse(result.up());
		Assertions.assertNull(result.uptime());
		Assertions.assertEquals(1, result.incidents());
		Assertions.assertEquals(java.util.Arrays.asList(null, null, null, null), result.history());
	}
}
