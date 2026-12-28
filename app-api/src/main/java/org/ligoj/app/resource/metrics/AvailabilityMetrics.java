/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import org.ligoj.app.api.NodeStatus;
import org.ligoj.app.model.EventType;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;

/**
 * Availability of the nodes, from the status changes registered by the scheduled check. Only the instances are checked
 * by the scheduler: a tool or a service has at most the status of a manual check, so it is ignored.
 */
@Component
public class AvailabilityMetrics {

	private static final int MIN_DAYS = 90;

	private static final int MAX_DAYS = 365;

	/**
	 * Maximal number of periods of the history.
	 */
	private static final int MAX_PERIODS = 90;

	@PersistenceContext
	private EntityManager em;

	/**
	 * A node, with its status changes.
	 */
	private record Checked(String id, String name, String tool, NodeTimeline timeline) {
	}

	/**
	 * Compute the availability of all nodes.
	 *
	 * @param days The number of days, today included. Limited to 90 up to 365 days, and rounded up to whole periods.
	 * @param zone The time zone of the days.
	 * @return The availability of the nodes.
	 */
	public AvailabilityVo compute(final int days, final ZoneId zone) {
		final var limited = Math.clamp(days, MIN_DAYS, MAX_DAYS);
		final var step = Math.ceilDiv(limited, MAX_PERIODS);
		final var length = Math.ceilDiv(limited, step) * step;
		final var bounds = bounds(Instant.now(), zone, length, step);
		final var nodes = new LinkedHashMap<String, Checked>();
		// The changes of the window, and the last one before for the initial status. In the order of registration, as the
		// last status elsewhere: a date may precede the one of an older event
		em.createQuery("SELECT n.id AS id, n.name AS name, t.name AS tool, e.date AS date, e.value AS value"
				+ " FROM Event e INNER JOIN e.node n INNER JOIN n.refined t"
				+ " WHERE t.refined IS NOT NULL AND e.type = :type AND (e.date >= :start OR e.id ="
				+ " (SELECT MAX(x.id) FROM Event x WHERE x.node = n AND x.type = :type AND x.date < :start))"
				+ " ORDER BY n.id, e.id", Tuple.class).setParameter("type", EventType.STATUS)
				.setParameter("start", bounds.getFirst()).getResultList()
				.forEach(r -> nodes
						.computeIfAbsent(r.get("id", String.class),
								id -> new Checked(id, r.get("name", String.class), r.get("tool", String.class),
										new NodeTimeline()))
						.timeline().add(r.get("date", Instant.class), NodeStatus.UP.name().equals(r.get("value", String.class))));
		return new AvailabilityVo(bounds.getFirst(), bounds.getLast(), length, step, nodes.values().stream()
				.map(n -> new AvailabilityVo.Node(n.id(), n.name(), n.tool(), n.timeline().compute(bounds))).toList());
	}

	/**
	 * Return the bounds of the periods: whole days of the zone, the last period ending now.
	 *
	 * @param now  The current time.
	 * @param zone The time zone of the days.
	 * @param days The number of days, a multiple of the step.
	 * @param step The number of days of each period.
	 * @return The bounds, one more than the periods.
	 */
	static List<Instant> bounds(final Instant now, final ZoneId zone, final int days, final int step) {
		final var first = now.atZone(zone).toLocalDate().minusDays(days - 1L);
		final var bounds = new ArrayList<Instant>();
		for (var day = 0; day < days; day += step) {
			bounds.add(first.plusDays(day).atStartOfDay(zone).toInstant());
		}
		bounds.add(now);
		return bounds;
	}
}
