/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.time.Instant;
import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.ligoj.app.AbstractServerTest;
import org.ligoj.app.iam.model.CacheGroup;
import org.ligoj.app.iam.model.CacheUser;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.Metamodel;

/**
 * Test class of {@link IdentityMetrics}.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/META-INF/spring/application-context-test.xml")
@Transactional
@Rollback
class IdentityMetricsTest extends AbstractServerTest {

	@Autowired
	private IdentityMetrics metrics;

	/**
	 * Without the identity plug-in, its entity is not mapped.
	 */
	@Test
	void noCopy() {
		final var user = new CacheUser();
		user.setId("jdoe");
		em.persist(user);
		final var group = new CacheGroup();
		group.setId("sample");
		group.setName("Sample");
		group.setDescription("cn=sample");
		em.persist(group);
		Assertions.assertEquals(new IdentityMetricsVo(null, 1, 1), metrics.compute());
	}

	@Test
	void copy() {
		final var date = Instant.parse("2026-12-28T04:00:00Z");
		final var manager = Mockito.mock(EntityManager.class);
		final var metamodel = Mockito.mock(Metamodel.class);
		final var entity = Mockito.mock(EntityType.class);
		Mockito.when(entity.getName()).thenReturn("CacheCopyState");
		Mockito.doReturn(Set.of(entity)).when(metamodel).getEntities();
		Mockito.when(manager.getMetamodel()).thenReturn(metamodel);
		final var count = Mockito.mock(TypedQuery.class);
		Mockito.when(count.getSingleResult()).thenReturn(12L);
		Mockito.doReturn(count).when(manager).createQuery(Mockito.anyString(), Mockito.eq(Long.class));
		final var read = Mockito.mock(TypedQuery.class);
		Mockito.when(read.getSingleResult()).thenReturn(date);
		Mockito.doReturn(read).when(manager).createQuery("SELECT MAX(s.lastFullRead) FROM CacheCopyState s",
				Instant.class);
		final var copy = new IdentityMetrics();
		copy.setEm(manager);
		Assertions.assertEquals(new IdentityMetricsVo(date, 12, 12), copy.compute());
	}
}
