/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.Locale;

import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Category of a security check, in display order.
 */
public enum CheckCategory {
	/**
	 * Login and access.
	 */
	AUTHENTICATION,
	/**
	 * Master password and stored secrets.
	 */
	SECRETS,
	/**
	 * Encryption of each network hop.
	 */
	TRANSPORT,
	/**
	 * Installed plugins.
	 */
	PLUGINS,
	/**
	 * Runtime environment.
	 */
	PLATFORM;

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
