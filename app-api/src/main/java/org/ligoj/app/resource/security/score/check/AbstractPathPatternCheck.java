/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.Supplier;

import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.Strings;
import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.core.plugin.PluginsClassLoader;
import org.ligoj.bootstrap.resource.system.configuration.ConfigurationResource;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The patterns of a comma separated regular expressions setting open directories inside the Ligoj home or its parent.
 * The literal directory of a pattern is its text after <code>^</code>, up to the first regular expression
 * metacharacter, escaped characters taken literally, cut after its last <code>/</code>, then normalized. A pattern
 * without an absolute literal directory, such as <code>.*</code>, opens everything. The default <code>^$</code>
 * disables the feature.
 */
public abstract class AbstractPathPatternCheck extends AbstractSecurityCheck {

	private static final String DISABLED = "^$";

	private static final String METACHARACTERS = ".[]{}()*+?|";

	/**
	 * The Ligoj home directory, resolved as the plug-ins class loader does.
	 */
	Supplier<Path> home = () -> Optional.ofNullable(System.getProperty(PluginsClassLoader.HOME_DIR_PROPERTY))
			.map(Path::of).orElseGet(() -> Path.of(System.getProperty("user.home"), PluginsClassLoader.HOME_DIR_FOLDER));

	@Autowired
	private ConfigurationResource configuration;

	private final String property;

	/**
	 * Build a path pattern check.
	 *
	 * @param id       The check identifier.
	 * @param weight   The weight in the score.
	 * @param property The configuration name holding the patterns.
	 */
	protected AbstractPathPatternCheck(final String id, final int weight, final String property) {
		super(id, CheckCategory.PLATFORM, weight, null);
		this.property = property;
	}

	/**
	 * Return the literal directory of the pattern.
	 *
	 * @param pattern The regular expression.
	 * @return The normalized absolute directory, or <code>null</code> when the pattern has none.
	 */
	static Path literalDirectory(final String pattern) {
		if (alternation(pattern)) {
			return null;
		}
		final var text = Strings.CS.removeStart(pattern, "^");
		final var literal = new StringBuilder();
		for (var i = 0; i < text.length(); i++) {
			final var c = text.charAt(i);
			if (c == '\\' && i + 1 < text.length() && !Character.isLetterOrDigit(text.charAt(i + 1))) {
				// An escaped character is literal
				literal.append(text.charAt(++i));
			} else if (c == '\\' || METACHARACTERS.indexOf(c) >= 0) {
				break;
			} else {
				literal.append(c);
			}
		}
		final var slash = literal.lastIndexOf("/");
		if (slash < 0 || literal.charAt(0) != '/') {
			return null;
		}
		return Path.of(literal.substring(0, slash + 1)).normalize();
	}

	/**
	 * Indicate the pattern holds an alternation outside any group and character class: its other branches allow
	 * anything, whatever the literal part of the first one.
	 *
	 * @param pattern The regular expression.
	 * @return <code>true</code> when an unescaped <code>|</code> sits outside any group and character class.
	 */
	static boolean alternation(final String pattern) {
		var depth = 0;
		var inClass = false;
		for (var i = 0; i < pattern.length(); i++) {
			final var c = pattern.charAt(i);
			if (c == '\\') {
				// The escaped character is literal
				i++;
			} else if (inClass) {
				inClass = c != ']';
			} else if (c == '[') {
				inClass = true;
			} else if (c == '(') {
				depth++;
			} else if (c == ')') {
				depth--;
			} else if (c == '|' && depth <= 0) {
				return true;
			}
		}
		return false;
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var patterns = Arrays.stream(configuration.get(property, DISABLED).split(",")).map(String::trim)
				.filter(p -> !p.isEmpty() && !DISABLED.equals(p)).toList();
		if (patterns.isEmpty()) {
			return CheckResult.pass(this);
		}
		final var normalized = home.get().toAbsolutePath().normalize();
		final var root = ObjectUtils.getIfNull(normalized.getParent(), normalized);
		final var broad = patterns.stream().filter(p -> {
			final var directory = literalDirectory(p);
			return directory == null || !directory.startsWith(root);
		}).toList();
		return CheckResult.ratio(this, patterns.size() - broad.size(), patterns.size()).withItems(broad);
	}
}
