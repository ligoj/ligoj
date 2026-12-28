/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.ligoj.app.resource.metrics.UserMetricsVo.Logins;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.app.resource.security.score.check.Admins;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.Setter;

/**
 * Activity of the accounts, from their last connection: it is updated at most once a day.
 */
@Component
public class UserMetrics {

	/**
	 * Accounts used within this number of days are active.
	 */
	private static final int ACTIVE_DAYS = 30;

	/**
	 * Accounts unused for this number of days are dormant.
	 */
	private static final int DORMANT_DAYS = 180;

	/**
	 * Maximal number of listed logins.
	 */
	private static final int MAX_LOGINS = 20;

	@PersistenceContext
	private EntityManager em;

	@Autowired
	@Setter
	private Admins admins;

	/**
	 * Compute the activity of the accounts.
	 *
	 * @return The activity of the accounts.
	 */
	public UserMetricsVo compute() {
		final var now = Instant.now();
		final var dormantDate = now.minus(DORMANT_DAYS, ChronoUnit.DAYS);
		final var active = em.createQuery("SELECT COUNT(u) FROM SystemUser u WHERE u.lastConnection >= :date", Long.class)
				.setParameter("date", now.minus(ACTIVE_DAYS, ChronoUnit.DAYS)).getSingleResult();
		final var dormant = em
				.createQuery("SELECT u.login FROM SystemUser u WHERE u.lastConnection < :date"
						+ " ORDER BY u.lastConnection, u.login", String.class)
				.setParameter("date", dormantDate).getResultList();
		final var never = em.createQuery("SELECT u.login FROM SystemUser u WHERE u.lastConnection IS NULL ORDER BY u.login",
				String.class).getResultList();
		final var logins = admins.logins(new ScoreContext(null, null));
		return new UserMetricsVo(em.createQuery("SELECT COUNT(u) FROM SystemUser u", Long.class).getSingleResult(), active,
				limit(dormant), limit(never), logins.size(), limit(absent(logins)));
	}

	/**
	 * Return the logins without any connection.
	 */
	private List<String> absent(final List<String> logins) {
		if (logins.isEmpty()) {
			return logins;
		}
		final var connected = em.createQuery(
				"SELECT u.login FROM SystemUser u WHERE u.login IN :logins AND u.lastConnection IS NOT NULL", String.class)
				.setParameter("logins", logins).getResultList();
		return logins.stream().filter(l -> !connected.contains(l)).toList();
	}

	private static Logins limit(final List<String> logins) {
		return new Logins(logins.size(), logins.stream().limit(MAX_LOGINS).toList());
	}
}
