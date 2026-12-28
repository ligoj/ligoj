/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import javax.sql.DataSource;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Test class of {@link DatabaseMetrics}.
 */
class DatabaseMetricsTest {

	/**
	 * Build the metrics over a data source answering each query with rows.
	 */
	private DatabaseMetrics metrics(final String product, final Map<String, Supplier<Object[][]>> answers)
			throws SQLException {
		final var dataSource = Mockito.mock(DataSource.class);
		final var connection = Mockito.mock(Connection.class);
		final var metadata = Mockito.mock(DatabaseMetaData.class);
		Mockito.when(dataSource.getConnection()).thenReturn(connection);
		Mockito.when(connection.getMetaData()).thenReturn(metadata);
		Mockito.when(metadata.getDatabaseProductName()).thenReturn(product);
		Mockito.when(metadata.getDatabaseProductVersion()).thenReturn("17.12 (Debian 17.12-1.pgdg13+1)");
		final var statement = Mockito.mock(Statement.class);
		Mockito.when(connection.createStatement()).thenReturn(statement);
		Mockito.when(statement.executeQuery(Mockito.anyString())).thenAnswer(i -> {
			final var rows = answers.get((String) i.getArgument(0)).get();
			final var rs = Mockito.mock(ResultSet.class);
			final var index = new int[] { -1 };
			Mockito.when(rs.next()).thenAnswer(n -> ++index[0] < rows.length);
			Mockito.when(rs.getString(Mockito.anyInt())).thenAnswer(g -> rows[index[0]][(Integer) g.getArgument(0) - 1]);
			Mockito.when(rs.getLong(Mockito.anyInt())).thenAnswer(g -> rows[index[0]][(Integer) g.getArgument(0) - 1]);
			return rs;
		});
		final var metrics = new DatabaseMetrics();
		metrics.setDataSource(dataSource);
		return metrics;
	}

	private static Supplier<Object[][]> rows(final Object[]... rows) {
		return () -> rows;
	}

	@Test
	void postgresql() throws SQLException {
		final var vo = metrics("PostgreSQL",
				Map.of(DatabaseMetrics.POSTGRESQL.size(), rows(new Object[] { 9000L }), DatabaseMetrics.POSTGRESQL.tables(),
						rows(new Object[] { "ligoj_event", 5000L, 442L }, new Object[] { "ligoj_new", 100L, -1L })))
				.compute();
		Assertions.assertEquals(new DatabaseMetricsVo("PostgreSQL", "17.12", 9000L,
				List.of(new DatabaseMetricsVo.Table("ligoj_event", 5000, 442L),
						new DatabaseMetricsVo.Table("ligoj_new", 100, null))),
				vo, "A table never analyzed has an unknown number of rows");
	}

	@Test
	void mysql() throws SQLException {
		for (final var product : List.of("MySQL", "MariaDB")) {
			final var vo = metrics(product, Map.of(DatabaseMetrics.MYSQL.size(), rows(new Object[] { 10L }),
					DatabaseMetrics.MYSQL.tables(), rows())).compute();
			Assertions.assertEquals(new DatabaseMetricsVo(product, "17.12", 10L, List.of()), vo);
		}
	}

	@Test
	void otherVendor() throws SQLException {
		final var metrics = metrics("HSQL Database Engine", Map.of());
		Assertions.assertEquals(new DatabaseMetricsVo("HSQL Database Engine", "17.12", null, List.of()),
				metrics.compute());
		Assertions.assertNull(metrics.clock());
	}

	/**
	 * The offset is the one of the fastest answer.
	 */
	@Test
	void clock() throws SQLException {
		final var calls = new int[1];
		final Supplier<Object[][]> clock = () -> {
			final var slow = ++calls[0] != 2;
			if (slow) {
				try {
					Thread.sleep(60);
				} catch (final InterruptedException e) {
					throw new IllegalStateException(e);
				}
			}
			return new Object[][] { { System.currentTimeMillis() + (slow ? 90000 : 5000) } };
		};
		final var vo = metrics("PostgreSQL", Map.of(DatabaseMetrics.POSTGRESQL.clock(), clock)).clock();
		Assertions.assertEquals(3, calls[0]);
		Assertions.assertEquals(5000, vo.offset(), 25);
		Assertions.assertTrue(vo.precision() >= 1 && vo.precision() < 30);
	}
}
