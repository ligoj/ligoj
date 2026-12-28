/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.time.Instant;
import java.util.List;

/**
 * Availability of the nodes, from their status changes.
 *
 * @param start The start of the window: the first day at midnight, in the requested time zone.
 * @param end   The end of the window: the current time.
 * @param days  The number of days of the window, today included.
 * @param step  The number of days of each period of the history.
 * @param nodes The node instances checked at least once, by identifier.
 */
public record AvailabilityVo(Instant start, Instant end, int days, int step, List<Node> nodes) {

	/**
	 * Availability of a node.
	 *
	 * @param id           The node identifier.
	 * @param name         The node name.
	 * @param tool         The name of its tool.
	 * @param availability The availability.
	 */
	public record Node(String id, String name, String tool, Availability availability) {
	}

	/**
	 * Availability of a node within the window.
	 *
	 * @param up        The current status.
	 * @param since     The date of the last status change.
	 * @param from      The start of the known part of the window.
	 * @param uptime    The up ratio of the known part, <code>null</code> without duration.
	 * @param incidents The number of outages, a single one when it lasts over several periods.
	 * @param downtime  The total duration of the outages, in seconds.
	 * @param longest   The duration of the longest outage within the window, in seconds.
	 * @param history   The up ratio of each period of the window, <code>null</code> when nothing is known.
	 */
	public record Availability(boolean up, Instant since, Instant from, Double uptime, int incidents, long downtime,
			long longest, List<Double> history) {
	}
}
