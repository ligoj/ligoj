/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

/**
 * Weak secret values, shared by the parameter, configuration and master password checks.
 */
public final class WeakValue {

	/**
	 * Well known values, compared in lower case.
	 */
	public static final Set<String> WEAK = Set.of("admin", "password", "changeme", "secret", "123456", "ligoj",
			"public");

	/**
	 * Minimal length of a strong value.
	 */
	public static final int MIN_LENGTH = 6;

	/**
	 * Values made of a single class of characters: digits, lower case letters or upper case letters.
	 */
	private static final Pattern SINGLE_CLASS = Pattern.compile("\\d+|\\p{Lower}+|\\p{Upper}+");

	private WeakValue() {
		// Utility class
	}

	/**
	 * Indicate the value is weak: a well known value, fewer than {@value #MIN_LENGTH} characters, digits only, lower
	 * case letters only or upper case letters only. A blank value is not weak: it is a missing value.
	 *
	 * @param value The clear value.
	 * @return <code>true</code> when weak.
	 */
	public static boolean isWeak(final String value) {
		final var trimmed = StringUtils.trimToEmpty(value);
		if (trimmed.isEmpty()) {
			return false;
		}
		return WEAK.contains(trimmed.toLowerCase(Locale.ROOT)) || trimmed.length() < MIN_LENGTH
				|| SINGLE_CLASS.matcher(trimmed).matches();
	}
}
