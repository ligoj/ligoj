/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.Locale;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;

/**
 * Detect the names of values holding a secret: parameter identifiers and configuration names.
 */
public final class SecretNames {

	/**
	 * Prefix of the plugin-password settings.
	 */
	private static final String PLUGIN_PASSWORD_PREFIX = "password.";

	private static final Set<String> WORDS = Set.of("password", "secret", "token", "key", "credential", "private");

	private SecretNames() {
		// Utility class
	}

	/**
	 * Indicate the name looks like a secret holder: a whole word of the last <code>:</code> segment, words being
	 * separated by <code>-</code> or <code>.</code>, is <code>password</code>, <code>secret</code>, <code>token</code>,
	 * <code>key</code>, <code>credential</code> or <code>private</code>. Names ending with <code>-id</code> or
	 * <code>-length</code> describe a secret without holding one.
	 *
	 * @param name The parameter identifier or configuration name.
	 * @return <code>true</code> when the name holds a secret.
	 */
	public static boolean matches(final String name) {
		if (name == null) {
			return false;
		}
		final var segment = StringUtils.substringAfterLast(":" + name, ":").toLowerCase(Locale.ROOT);
		if (segment.endsWith("-id") || segment.endsWith("-length")) {
			return false;
		}
		for (final var word : segment.split("[-.]")) {
			if (WORDS.contains(word)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Indicate the configuration name looks like a secret holder, as {@link #matches(String)} does, the settings of
	 * plugin-password excepted: named <code>password.*</code>, such as its mail templates and strength rules, they
	 * describe the managed passwords without holding any.
	 *
	 * @param name The configuration name.
	 * @return <code>true</code> when the name holds a secret.
	 */
	public static boolean matchesConfiguration(final String name) {
		return matches(name) && !name.startsWith(PLUGIN_PASSWORD_PREFIX);
	}
}
