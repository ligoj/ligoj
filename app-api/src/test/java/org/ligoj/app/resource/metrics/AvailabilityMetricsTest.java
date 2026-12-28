/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.ligoj.app.AbstractServerTest;
import org.ligoj.app.model.Event;
import org.ligoj.app.model.EventType;
import org.ligoj.app.model.Node;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;

/**
 * Test class of {@link AvailabilityMetrics}.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/META-INF/spring/application-context-test.xml")
@Transactional
@Rollback
class AvailabilityMetricsTest extends AbstractServerTest {

	@Autowired
	private AvailabilityMetrics metrics;

	private Node jenkins;

	private Node tool;

	@BeforeEach
	void prepare() {
		em.createQuery("DELETE FROM Event").executeUpdate();
		final var service = node("service:sample", "Sample", null);
		tool = node("service:sample:jenkins", "Jenkins", service);
		jenkins = node("service:sample:jenkins:main", "Jenkins main", tool);
		node("service:sample:jenkins:never", "Never checked", tool);
	}

	private Node node(final String id, final String name, final Node parent) {
		final var node = new Node();
		node.setId(id);
		node.setName(name);
		node.setRefined(parent);
		em.persist(node);
		return node;
	}

	private void event(final Node node, final EventType type, final String value, final Instant date) {
		final var event = new Event();
		event.setNode(node);
		event.setType(type);
		event.setValue(value);
		event.setDate(date);
		em.persist(event);
	}

	private static Instant daysAgo(final int days) {
		return Instant.now().minus(days, ChronoUnit.DAYS);
	}

	@Test
	void compute() {
		event(jenkins, EventType.STATUS, "UP", daysAgo(300));
		event(jenkins, EventType.STATUS, "DOWN", daysAgo(200));
		event(jenkins, EventType.STATUS, "UP", daysAgo(100));
		event(jenkins, EventType.STATUS, "DOWN", daysAgo(10));
		event(jenkins, EventType.STATUS, "UP", daysAgo(8));
		// A manual check of the tool itself: never checked again by the scheduler
		event(tool, EventType.STATUS, "DOWN", daysAgo(20));
		em.flush();
		em.clear();

		final var vo = metrics.compute(90, ZoneOffset.UTC);
		Assertions.assertEquals(90, vo.days());
		Assertions.assertEquals(1, vo.step());
		Assertions.assertEquals(1, vo.nodes().size(), "Only the checked instances");
		final var node = vo.nodes().getFirst();
		Assertions.assertEquals("service:sample:jenkins:main", node.id());
		Assertions.assertEquals("Jenkins main", node.name());
		Assertions.assertEquals("Jenkins", node.tool());
		Assertions.assertTrue(node.availability().up());
		Assertions.assertEquals(1, node.availability().incidents(), "The outage before the window does not count");
		Assertions.assertEquals(2 * 24 * 3600, node.availability().downtime(), 5);
		Assertions.assertEquals(90, node.availability().history().size());
		Assertions.assertEquals(1d, node.availability().history().getFirst());

		final var year = metrics.compute(365, ZoneOffset.UTC);
		Assertions.assertEquals(365, year.days());
		Assertions.assertEquals(5, year.step());
		Assertions.assertEquals(2, year.nodes().getFirst().availability().incidents());
		Assertions.assertEquals(73, year.nodes().getFirst().availability().history().size());
		Assertions.assertNull(year.nodes().getFirst().availability().history().getFirst());
	}

	/**
	 * The current status is the last registered one, whatever its date and the window.
	 */
	@Test
	void registrationOrder() {
		event(jenkins, EventType.STATUS, "UP", daysAgo(120));
		event(jenkins, EventType.STATUS, "DOWN", daysAgo(100));
		event(jenkins, EventType.STATUS, "UP", daysAgo(101));
		for (final var days : List.of(90, 180, 365)) {
			final var availability = metrics.compute(days, ZoneOffset.UTC).nodes().getFirst().availability();
			Assertions.assertTrue(availability.up(), days + " days");
			Assertions.assertEquals(1d, availability.uptime());
			Assertions.assertEquals(0, availability.incidents());
		}
	}

	/**
	 * The window is made of whole days of the given zone, today included.
	 */
	@Test
	void bounds() {
		final var paris = java.time.ZoneId.of("Europe/Paris");
		final var now = Instant.parse("2026-12-28T22:30:00Z");
		final var bounds = AvailabilityMetrics.bounds(now, paris, 90, 1);
		Assertions.assertEquals(91, bounds.size());
		Assertions.assertEquals(now, bounds.getLast());
		Assertions.assertEquals(Instant.parse("2026-12-27T23:00:00Z"), bounds.get(89), "Today at midnight");
		Assertions.assertEquals(Instant.parse("2026-09-29T22:00:00Z"), bounds.getFirst(), "Summer time");

		final var half = AvailabilityMetrics.bounds(now, paris, 180, 2);
		Assertions.assertEquals(91, half.size());
		Assertions.assertEquals(Instant.parse("2026-12-26T23:00:00Z"), half.get(89), "Yesterday and today");
	}

	/**
	 * The span is limited, and rounded up to whole periods.
	 */
	@Test
	void days() {
		Assertions.assertEquals(90, metrics.compute(1, ZoneOffset.UTC).days());
		Assertions.assertEquals(365, metrics.compute(5000, ZoneOffset.UTC).days());
		final var vo = metrics.compute(181, ZoneOffset.UTC);
		Assertions.assertEquals(183, vo.days());
		Assertions.assertEquals(3, vo.step());
		Assertions.assertEquals(List.of(), vo.nodes());
	}
}
