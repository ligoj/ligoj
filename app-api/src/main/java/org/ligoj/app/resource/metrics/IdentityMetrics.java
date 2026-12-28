/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.time.Instant;

import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.Setter;

/**
 * Identity data known by the API: the shared cache tables, and the state of their last full read written by the
 * identity plug-in.
 */
@Component
public class IdentityMetrics {

	/**
	 * Entity of the identity plug-in, not mapped without it: this module does not depend on this plug-in.
	 */
	private static final String STATE_ENTITY = "CacheCopyState";

	@PersistenceContext
	@Setter
	private EntityManager em;

	/**
	 * Read the state of the identity data.
	 *
	 * @return The state of the identity data.
	 */
	public IdentityMetricsVo compute() {
		return new IdentityMetricsVo(lastFullRead(), count("CacheUser"), count("CacheGroup"));
	}

	private long count(final String entity) {
		return em.createQuery("SELECT COUNT(c) FROM " + entity + " c", Long.class).getSingleResult();
	}

	private Instant lastFullRead() {
		if (em.getMetamodel().getEntities().stream().noneMatch(e -> STATE_ENTITY.equals(e.getName()))) {
			return null;
		}
		return em.createQuery("SELECT MAX(s.lastFullRead) FROM " + STATE_ENTITY + " s", Instant.class).getSingleResult();
	}
}
