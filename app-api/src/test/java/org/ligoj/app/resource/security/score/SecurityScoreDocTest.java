/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.ligoj.app.AbstractServerTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The documentation of the security checks: a complete section by check, telling its real weight and cap, and local
 * links that resolve. The check dialog of the UI links each check to its section, and to the same references.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/META-INF/spring/application-context-test.xml")
class SecurityScoreDocTest extends AbstractServerTest {

	private static final Path ROOT = Path.of("..");
	private static final Pattern FENCE = Pattern.compile("^\\s*(```|~~~)");
	private static final Pattern HEADING = Pattern.compile("^#{1,6} +(.+?) *#*$");
	private static final Pattern LINK = Pattern.compile("\\[[^\\]]*]\\(([^)\\s]+)\\)");

	@Autowired
	private List<SecurityCheck> checks;

	@Test
	void everyCheckDocumented() throws IOException {
		final var doc = Files.readString(ROOT.resolve("docs/security-score.md"));
		Assertions.assertEquals(43, checks.size());
		// Removed check: its documentation section goes with it
		Assertions.assertTrue(checks.stream().noneMatch(c -> "master-rotation".equals(c.id())));
		Assertions.assertFalse(doc.contains("master-rotation"));
		for (final var check : checks) {
			// The heading gives the anchor of the link: https://github.com/ligoj/ligoj/blob/master/docs/security-score.md#<id>
			final var section = StringUtils.substringBefore(StringUtils.substringAfter(doc, "\n### `" + check.id() + "`\n"), "\n##");
			for (final var part : List.of("Objective", "Measure", "Why it matters", "How to fix", "References")) {
				Assertions.assertTrue(section.contains("\n- **" + part + ".** "), check.id() + ": " + part);
			}
			final var impact = section.lines().filter(l -> l.startsWith("**")).findFirst().orElse("");
			Assertions.assertTrue((impact + " ·").contains(" · weight " + check.weight() + " ·"), check.id() + ": " + impact);
			Assertions.assertEquals(check.cap() == null ? "" : String.valueOf(check.cap()),
					StringUtils.substringAfter(impact, " · caps the score at "), check.id() + ": " + impact);
			// The section is listed in the index of its category
			Assertions.assertTrue(doc.contains("[`" + check.id() + "`](#" + check.id() + ")"), check.id() + ": index");
		}
	}

	@ParameterizedTest
	@ValueSource(strings = { "docs/security-score.md", "DOC.md", "README.md", "charts/ligoj/README.md" })
	void localLinksResolve(final String file) throws IOException {
		final var source = ROOT.resolve(file);
		final var broken = new ArrayList<String>();
		for (final var line : text(source)) {
			final var matcher = LINK.matcher(line);
			while (matcher.find()) {
				final var link = matcher.group(1);
				if (link.matches("[a-z]+:.*")) {
					// External
					continue;
				}
				final var path = StringUtils.substringBefore(link, "#");
				final var target = path.isEmpty() ? source : source.resolveSibling(path);
				final var anchor = StringUtils.substringAfter(link, "#");
				if (!Files.exists(target) || !anchor.isEmpty() && !anchors(target).contains(anchor)) {
					broken.add(link);
				}
			}
		}
		Assertions.assertEquals(List.of(), broken, file);
	}

	/**
	 * Return the lines of a Markdown file, without its code blocks.
	 */
	private List<String> text(final Path file) throws IOException {
		final var result = new ArrayList<String>();
		var code = false;
		for (final var line : Files.readAllLines(file)) {
			if (FENCE.matcher(line).find()) {
				code = !code;
			} else if (!code) {
				result.add(line);
			}
		}
		return result;
	}

	/**
	 * Return the anchors GitHub gives to the headings of a Markdown file.
	 */
	private Set<String> anchors(final Path file) throws IOException {
		final var counts = new HashMap<String, Integer>();
		final var result = new HashSet<String>();
		for (final var line : text(file)) {
			final var matcher = HEADING.matcher(line);
			if (matcher.find()) {
				final var slug = matcher.group(1).toLowerCase(Locale.ENGLISH).replaceAll("[^\\p{L}\\p{N}\\p{M} _-]", "").replace(' ', '-');
				final var count = counts.merge(slug, 1, Integer::sum);
				result.add(count == 1 ? slug : slug + "-" + (count - 1));
			}
		}
		return result;
	}
}
