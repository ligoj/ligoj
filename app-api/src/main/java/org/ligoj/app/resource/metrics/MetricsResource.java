/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * Metrics of Ligoj itself, for administrators: accounts, identity data, database, clocks and availability of the nodes.
 * Computed at each request, never cached. Only the administrator role has access, through its <code>.*</code>
 * authorization. The metrics of the JVM are the ones of the actuator.
 */
@Path("/system/metrics")
@Component
@Produces(MediaType.APPLICATION_JSON)
@Slf4j
public class MetricsResource {

	@Autowired
	@Setter
	private UserMetrics users;

	@Autowired
	@Setter
	private DatabaseMetrics database;

	@Autowired
	private IdentityMetrics identity;

	@Autowired
	private AvailabilityMetrics availability;

	@Autowired
	private PlatformTransactionManager transactionManager;

	/**
	 * Return the accounts, database and identity metrics.
	 *
	 * @return The metrics. A part is <code>null</code> when it could not be read.
	 */
	@GET
	public MetricsVo get() {
		return new MetricsVo(read("users", users::compute), read("database", database::compute),
				read("identity", identity::compute));
	}

	/**
	 * Return the time of the API and of the database.
	 *
	 * @return The times.
	 */
	@GET
	@Path("clock")
	public ClockVo clock() {
		final var received = System.currentTimeMillis();
		final var offset = read("clock", database::clock);
		return new ClockVo(received, System.currentTimeMillis(), offset);
	}

	/**
	 * Return the availability of the nodes.
	 *
	 * @param days The number of days, from 90 to 365.
	 * @param zone The identifier of the time zone of the days, such as <code>Europe/Paris</code>. UTC by default.
	 * @return The availability of the node instances checked at least once.
	 */
	@GET
	@Path("availability")
	public AvailabilityVo availability(@QueryParam("days") @DefaultValue("90") final int days,
			@QueryParam("zone") final String zone) {
		return template().execute(status -> availability.compute(days, toZone(zone)));
	}

	/**
	 * Return the time zone, UTC when unknown.
	 */
	static ZoneId toZone(final String zone) {
		try {
			return zone == null ? ZoneOffset.UTC : ZoneId.of(zone);
		} catch (final DateTimeException e) {
			log.info("Unknown time zone, UTC is used");
			return ZoneOffset.UTC;
		}
	}

	private TransactionTemplate template() {
		final var template = new TransactionTemplate(transactionManager);
		template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		template.setReadOnly(true);
		return template;
	}

	/**
	 * Read a part in its own read-only transaction: a failure does not affect the others.
	 */
	private <T> T read(final String part, final Supplier<T> supplier) {
		try {
			return template().execute(status -> supplier.get());
		} catch (final RuntimeException e) {
			// The message may quote a value: only the class is logged
			log.warn("Metrics of {} failed: {}", part, e.getClass().getName());
			return null;
		}
	}
}
