/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.util.List;

/**
 * Size of the database.
 *
 * @param product The database product.
 * @param version The database version.
 * @param size    The size in bytes, <code>null</code> when unknown.
 * @param tables  The largest tables, the largest first.
 */
public record DatabaseMetricsVo(String product, String version, Long size, List<Table> tables) {

	/**
	 * A table.
	 *
	 * @param name The table name.
	 * @param size The size in bytes, with its indexes.
	 * @param rows The number of rows estimated by the database, <code>null</code> when unknown.
	 */
	public record Table(String name, long size, Long rows) {
	}
}
