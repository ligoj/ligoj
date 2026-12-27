/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.regex.Pattern;

import javax.sql.DataSource;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * Read the TLS state and the privileges of the database session of the API. PostgreSQL and MySQL only: other
 * databases give no answer.
 */
@Component
@Slf4j
public class DatabaseProbe {

	/**
	 * PostgreSQL TLS state of the current session.
	 */
	public static final String PG_TLS = "SELECT ssl FROM pg_stat_ssl WHERE pid = pg_backend_pid()";

	/**
	 * PostgreSQL superuser flag of the current user.
	 */
	public static final String PG_SUPERUSER = "SELECT rolsuper FROM pg_roles WHERE rolname = current_user";

	/**
	 * MySQL cipher of the current session, empty without TLS.
	 */
	public static final String MYSQL_TLS = "SHOW SESSION STATUS LIKE 'Ssl_cipher'";

	/**
	 * MySQL grants of the current user.
	 */
	public static final String MYSQL_GRANTS = "SHOW GRANTS";

	private static final Pattern MYSQL_ADMIN = Pattern
			.compile("(?i)^GRANT (ALL PRIVILEGES|.*\\bSUPER\\b.*) ON \\*\\.\\* .*");

	@Autowired
	@Setter
	private DataSource dataSource;

	@FunctionalInterface
	private interface Reader {
		Optional<Boolean> read(ResultSet rs) throws SQLException;
	}

	private static Optional<Boolean> firstBoolean(final ResultSet rs) throws SQLException {
		return rs.next() ? Optional.of(rs.getBoolean(1)) : Optional.empty();
	}

	private static Optional<Boolean> cipher(final ResultSet rs) throws SQLException {
		return rs.next() ? Optional.of(StringUtils.isNotBlank(rs.getString(2))) : Optional.empty();
	}

	private static Optional<Boolean> admin(final ResultSet rs) throws SQLException {
		var admin = false;
		while (rs.next()) {
			admin |= MYSQL_ADMIN.matcher(rs.getString(1)).matches();
		}
		return Optional.of(admin);
	}

	private Optional<Boolean> query(final String pg, final Reader pgReader, final String mysql,
			final Reader mysqlReader) {
		try (var connection = dataSource.getConnection()) {
			return query(connection, pg, pgReader, mysql, mysqlReader);
		} catch (final SQLException e) {
			log.info("Database probe failed: {}", e.getClass().getName());
			return Optional.empty();
		}
	}

	private Optional<Boolean> query(final Connection connection, final String pg, final Reader pgReader,
			final String mysql, final Reader mysqlReader) throws SQLException {
		final var product = connection.getMetaData().getDatabaseProductName();
		if ("PostgreSQL".equals(product)) {
			return read(connection, pg, pgReader);
		}
		if ("MySQL".equals(product) || "MariaDB".equals(product)) {
			return read(connection, mysql, mysqlReader);
		}
		return Optional.empty();
	}

	private Optional<Boolean> read(final Connection connection, final String sql, final Reader reader)
			throws SQLException {
		try (var statement = connection.createStatement(); var rs = statement.executeQuery(sql)) {
			return reader.read(rs);
		}
	}

	/**
	 * Indicate the database session of the API is encrypted.
	 *
	 * @return The TLS state, empty when unknown.
	 */
	public Optional<Boolean> tls() {
		return query(PG_TLS, DatabaseProbe::firstBoolean, MYSQL_TLS, DatabaseProbe::cipher);
	}

	/**
	 * Indicate the database user of the API is a superuser.
	 *
	 * @return The superuser state, empty when unknown.
	 */
	public Optional<Boolean> superuser() {
		return query(PG_SUPERUSER, DatabaseProbe::firstBoolean, MYSQL_GRANTS, DatabaseProbe::admin);
	}

	/**
	 * Return the JDBC URL of the API database.
	 *
	 * @return The JDBC URL, <code>null</code> when unknown.
	 */
	public String url() {
		try (var connection = dataSource.getConnection()) {
			return connection.getMetaData().getURL();
		} catch (final SQLException e) {
			return null;
		}
	}
}
