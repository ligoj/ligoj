/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Status of a security check.
 */
public enum CheckStatus {
	/**
	 * The check is satisfied.
	 */
	PASS,
	/**
	 * The check is partly satisfied, see the ratio.
	 */
	PARTIAL,
	/**
	 * The check fails.
	 */
	FAIL,
	/**
	 * The check could not be measured. It does not count in the score.
	 */
	UNKNOWN,
	/**
	 * The check does not apply. It does not count in the score.
	 */
	NA;

	/**
	 * Return the JSON value.
	 *
	 * @return The lower-case name.
	 */
	@JsonValue
	public String value() {
		return name().toLowerCase(Locale.ROOT);
	}
}
