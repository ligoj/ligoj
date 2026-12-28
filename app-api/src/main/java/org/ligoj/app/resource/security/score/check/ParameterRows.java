/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.List;

import org.ligoj.app.resource.security.score.ScoreContext;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * All parameter values, loaded once per request.
 */
@Component
public class ParameterRows {

	@PersistenceContext(unitName = "pu")
	private EntityManager em;

	/**
	 * Return all parameter values.
	 *
	 * @param context The request context.
	 * @return All parameter values with their definition.
	 */
	public List<ParameterRow> all(final ScoreContext context) {
		return context.memo("parameter-rows", () -> em.createQuery("SELECT new " + ParameterRow.class.getName()
				+ "(p.id, p.secured, p.type, v.data, v.external, n.id, s.id, s.project.id) FROM ParameterValue v JOIN v.parameter p"
				+ " LEFT JOIN v.node n LEFT JOIN v.subscription s", ParameterRow.class).getResultList());
	}
}
