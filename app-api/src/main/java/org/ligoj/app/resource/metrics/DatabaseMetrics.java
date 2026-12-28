/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.util.List;

import javax.sql.DataSource;

import org.apache.commons.lang3.StringUtils;
import org.ligoj.app.resource.metrics.DatabaseMetricsVo.Table;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import lombok.Setter;

/**
 * Size and clock of the database of the API. PostgreSQL and MySQL only: nothing but the version is known for the other
 * products. The numbers of rows are the estimates of the database, without reading the tables.
 */
@Component
public class DatabaseMetrics {

	/**
	 * Number of clock measures, the fastest one is kept.
	 */
	private static final int CLOCK_MEASURES = 3;

	/**
	 * Queries of a database product.
	 *
	 * @param size   The size of the database, in bytes.
	 * @param tables The name, size and estimated rows of the largest tables.
	 * @param clock  The current time, in milliseconds.
	 */
	record Queries(String size, String tables, String clock) {
	}

	/**
	 * PostgreSQL queries.
	 */
	static final Queries POSTGRESQL = new Queries("SELECT pg_database_size(current_database())",
			"SELECT c.relname, pg_total_relation_size(c.oid), CAST(c.reltuples AS BIGINT) FROM pg_class c"
					+ " JOIN pg_namespace n ON n.oid = c.relnamespace"
					+ " WHERE c.relkind IN ('r', 'm') AND n.nspname = current_schema() ORDER BY 2 DESC, 1 LIMIT 6",
			"SELECT CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)");

	/**
	 * MySQL and MariaDB queries.
	 */
	static final Queries MYSQL = new Queries(
			"SELECT SUM(data_length + index_length) FROM information_schema.tables WHERE table_schema = DATABASE()",
			"SELECT table_name, data_length + index_length, table_rows FROM information_schema.tables"
					+ " WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE' ORDER BY 2 DESC, 1 LIMIT 6",
			"SELECT CAST(UNIX_TIMESTAMP(NOW(3)) * 1000 AS SIGNED)");

	@Autowired
	@Setter
	private DataSource dataSource;

	/**
	 * Return the queries of a product, <code>null</code> when not supported.
	 */
	private static Queries queries(final String product) {
		return switch (product) {
		case "PostgreSQL" -> POSTGRESQL;
		case "MySQL", "MariaDB" -> MYSQL;
		default -> null;
		};
	}

	private static String product(final JdbcTemplate jdbc) {
		return jdbc.execute((ConnectionCallback<String>) c -> c.getMetaData().getDatabaseProductName());
	}

	/**
	 * Read the size of the database and of its largest tables.
	 *
	 * @return The size of the database.
	 */
	public DatabaseMetricsVo compute() {
		final var jdbc = new JdbcTemplate(dataSource);
		final var product = product(jdbc);
		// Without the packaging details: 17.12 (Debian 17.12-1.pgdg13+1)
		final var version = StringUtils.substringBefore(
				jdbc.execute((ConnectionCallback<String>) c -> c.getMetaData().getDatabaseProductVersion()), " (");
		final var queries = queries(product);
		if (queries == null) {
			return new DatabaseMetricsVo(product, version, null, List.of());
		}
		return new DatabaseMetricsVo(product, version, jdbc.query(queries.size(), (rs, i) -> rs.getLong(1)).getFirst(),
				jdbc.query(queries.tables(), (rs, i) -> new Table(rs.getString(1), rs.getLong(2), toRows(rs.getLong(3)))));
	}

	/**
	 * PostgreSQL answers <code>-1</code> for a table never analyzed.
	 */
	private static Long toRows(final long rows) {
		return rows < 0 ? null : (Long) rows;
	}

	/**
	 * Compare the database clock to the API one. The database time is read between two API times: it is compared to the
	 * middle, and the error is half of this duration.
	 *
	 * @return The database clock, <code>null</code> when unknown.
	 */
	public ClockVo.Offset clock() {
		final var jdbc = new JdbcTemplate(dataSource);
		final var queries = queries(product(jdbc));
		ClockVo.Offset best = null;
		for (var i = 0; queries != null && i < CLOCK_MEASURES; i++) {
			final var before = System.currentTimeMillis();
			final var time = jdbc.query(queries.clock(), (rs, row) -> rs.getLong(1)).getFirst();
			final var after = System.currentTimeMillis();
			final var precision = Math.max(1, (after - before + 1) / 2);
			if (best == null || precision < best.precision()) {
				best = new ClockVo.Offset(time - (before + after) / 2, precision);
			}
		}
		return best;
	}
}
