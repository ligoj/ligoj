/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.Optional;

import javax.sql.DataSource;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Test class of {@link DatabaseProbe}.
 */
class DatabaseProbeTest {

	/**
	 * Build a probe over a data source answering each query with one-row results.
	 *
	 * @param product The database product name.
	 * @param answers The column values by query.
	 */
	private DatabaseProbe probe(final String product, final Map<String, String[]> answers) throws SQLException {
		final var dataSource = Mockito.mock(DataSource.class);
		final var connection = Mockito.mock(Connection.class);
		final var metadata = Mockito.mock(DatabaseMetaData.class);
		Mockito.when(dataSource.getConnection()).thenReturn(connection);
		Mockito.when(connection.getMetaData()).thenReturn(metadata);
		Mockito.when(metadata.getDatabaseProductName()).thenReturn(product);
		Mockito.when(metadata.getURL()).thenReturn("jdbc:test://db/ligoj");
		final var statement = Mockito.mock(Statement.class);
		Mockito.when(connection.createStatement()).thenReturn(statement);
		Mockito.when(statement.executeQuery(Mockito.anyString())).thenAnswer(i -> {
			final var rows = answers.get((String) i.getArgument(0));
			final var rs = Mockito.mock(ResultSet.class);
			final var index = new int[] { -1 };
			Mockito.when(rs.next()).thenAnswer(n -> rows != null && ++index[0] < rows.length);
			Mockito.when(rs.getString(Mockito.anyInt())).thenAnswer(g -> rows[index[0]]);
			Mockito.when(rs.getBoolean(1)).thenAnswer(g -> Boolean.parseBoolean(rows[index[0]]));
			return rs;
		});
		final var probe = new DatabaseProbe();
		probe.setDataSource(dataSource);
		return probe;
	}

	@Test
	void postgresql() throws SQLException {
		final var probe = probe("PostgreSQL", Map.of(DatabaseProbe.PG_TLS, new String[] { "true" }, DatabaseProbe.PG_SUPERUSER,
				new String[] { "false" }));
		Assertions.assertEquals(Optional.of(true), probe.tls());
		Assertions.assertEquals(Optional.of(false), probe.superuser());
		Assertions.assertEquals("jdbc:test://db/ligoj", probe.url());
	}

	@Test
	void postgresqlNoRow() throws SQLException {
		final var probe = probe("PostgreSQL", Map.of());
		Assertions.assertEquals(Optional.empty(), probe.tls());
		Assertions.assertEquals(Optional.empty(), probe.superuser());
	}

	@Test
	void mysql() throws SQLException {
		final var probe = probe("MySQL", Map.of(DatabaseProbe.MYSQL_TLS, new String[] { "TLS_AES_256_GCM_SHA384" },
				DatabaseProbe.MYSQL_GRANTS, new String[] { "GRANT USAGE ON *.* TO `ligoj`@`%`",
						"GRANT ALL PRIVILEGES ON *.* TO `ligoj`@`%`" }));
		Assertions.assertEquals(Optional.of(true), probe.tls());
		Assertions.assertEquals(Optional.of(true), probe.superuser());
	}

	@Test
	void mysqlPlain() throws SQLException {
		final var probe = probe("MariaDB", Map.of(DatabaseProbe.MYSQL_TLS, new String[] { "" }, DatabaseProbe.MYSQL_GRANTS,
				new String[] { "GRANT SELECT, INSERT ON `ligoj`.* TO `ligoj`@`%`" }));
		Assertions.assertEquals(Optional.of(false), probe.tls());
		Assertions.assertEquals(Optional.of(false), probe.superuser());
	}

	@Test
	void mysqlSuper() throws SQLException {
		final var probe = probe("MySQL", Map.of(DatabaseProbe.MYSQL_GRANTS,
				new String[] { "GRANT RELOAD, SUPER ON *.* TO `ligoj`@`%`" }));
		Assertions.assertEquals(Optional.of(true), probe.superuser());
		Assertions.assertEquals(Optional.empty(), probe.tls());
	}

	@Test
	void otherVendor() throws SQLException {
		final var probe = probe("HSQL Database Engine", Map.of());
		Assertions.assertEquals(Optional.empty(), probe.tls());
		Assertions.assertEquals(Optional.empty(), probe.superuser());
	}

	@Test
	void queryError() throws SQLException {
		final var dataSource = Mockito.mock(DataSource.class);
		final var connection = Mockito.mock(Connection.class);
		final var metadata = Mockito.mock(DatabaseMetaData.class);
		final var statement = Mockito.mock(Statement.class);
		Mockito.when(dataSource.getConnection()).thenReturn(connection);
		Mockito.when(connection.getMetaData()).thenReturn(metadata);
		Mockito.when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
		Mockito.when(connection.createStatement()).thenReturn(statement);
		Mockito.when(statement.executeQuery(Mockito.anyString())).thenThrow(new SQLException("permission denied"));
		final var probe = new DatabaseProbe();
		probe.setDataSource(dataSource);
		Assertions.assertEquals(Optional.empty(), probe.tls());
	}

	@Test
	void sqlError() throws SQLException {
		final var dataSource = Mockito.mock(DataSource.class);
		Mockito.when(dataSource.getConnection()).thenThrow(new SQLException("down"));
		final var probe = new DatabaseProbe();
		probe.setDataSource(dataSource);
		Assertions.assertEquals(Optional.empty(), probe.tls());
		Assertions.assertEquals(Optional.empty(), probe.superuser());
		Assertions.assertNull(probe.url());
	}
}
