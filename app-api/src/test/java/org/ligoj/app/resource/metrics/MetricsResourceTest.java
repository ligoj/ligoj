/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.ligoj.app.AbstractServerTest;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;

/**
 * Test class of {@link MetricsResource}.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/META-INF/spring/application-context-test.xml")
@Transactional
@Rollback
class MetricsResourceTest extends AbstractServerTest {

	@Autowired
	private MetricsResource registered;

	private MetricsResource resource;

	private DatabaseMetrics database;

	private UserMetrics users;

	@BeforeEach
	void prepare() {
		resource = new MetricsResource();
		applicationContext.getAutowireCapableBeanFactory().autowireBean(resource);
		database = Mockito.mock(DatabaseMetrics.class);
		users = Mockito.mock(UserMetrics.class);
		resource.setDatabase(database);
		resource.setUsers(users);
	}

	/**
	 * All the queries of the page on a real database.
	 */
	@Test
	void registered() {
		final var vo = registered.get();
		Assertions.assertNotNull(vo.users());
		Assertions.assertNotNull(vo.identity());
		Assertions.assertEquals("HSQL Database Engine", vo.database().product());
		Assertions.assertNull(registered.clock().database());
		Assertions.assertNotNull(registered.availability(90, null).nodes());
	}

	/**
	 * A failing part is unknown, and the others are still there.
	 */
	@Test
	void failingPart() {
		final var expected = new DatabaseMetricsVo("PostgreSQL", "17", 1L, List.of());
		Mockito.when(users.compute()).thenAnswer(i -> em.createQuery("SELECT x.unknown FROM SystemUser x").getResultList());
		Mockito.when(database.compute()).thenReturn(expected);
		final var vo = resource.get();
		Assertions.assertNull(vo.users());
		Assertions.assertEquals(expected, vo.database());
		Assertions.assertNotNull(vo.identity());
	}

	@Test
	void clock() {
		Mockito.when(database.clock()).thenReturn(new ClockVo.Offset(-250, 2));
		final var before = System.currentTimeMillis();
		final var vo = resource.clock();
		Assertions.assertTrue(before <= vo.received() && vo.received() <= vo.sent());
		Assertions.assertTrue(vo.sent() <= System.currentTimeMillis());
		Assertions.assertEquals(new ClockVo.Offset(-250, 2), vo.database());
	}

	@Test
	void clockDatabaseError() {
		Mockito.when(database.clock()).thenThrow(new IllegalStateException("never logged"));
		Assertions.assertNull(resource.clock().database());
	}

	/**
	 * An unknown time zone never hides the availability.
	 */
	@Test
	void zone() {
		Assertions.assertEquals("Europe/Paris", MetricsResource.toZone("Europe/Paris").getId());
		Assertions.assertEquals("Z", MetricsResource.toZone("Mars/Olympus").getId());
		Assertions.assertEquals("Z", MetricsResource.toZone(null).getId());
	}
}
