/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

/**
 * Time of the API and of the database. With the two times of the API, the caller removes the duration of the work from
 * the round trip.
 *
 * @param received The API time when the request was received, in milliseconds.
 * @param sent     The API time when the answer was sent, in milliseconds.
 * @param database The database time compared to the API one, <code>null</code> when unknown.
 */
public record ClockVo(long received, long sent, Offset database) {

	/**
	 * A clock compared to the API one.
	 *
	 * @param offset    The difference in milliseconds, positive when this clock is ahead of the API one.
	 * @param precision The maximal error of this difference, in milliseconds.
	 */
	public record Offset(long offset, long precision) {
	}
}
