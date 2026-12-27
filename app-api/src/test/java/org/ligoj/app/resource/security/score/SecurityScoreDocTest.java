/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.ligoj.app.AbstractServerTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * The documentation linked by the check dialog of the Information page has a section for each check.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/META-INF/spring/application-context-test.xml")
class SecurityScoreDocTest extends AbstractServerTest {

	@Autowired
	private List<SecurityCheck> checks;

	@Test
	void everyCheckDocumented() throws IOException {
		final var doc = Files.readString(Path.of("..", "docs", "security-score.md"));
		Assertions.assertEquals(43, checks.size());
		// Removed check: its documentation section goes with it
		Assertions.assertTrue(checks.stream().noneMatch(c -> "master-rotation".equals(c.id())));
		Assertions.assertFalse(doc.contains("master-rotation"));
		for (final var check : checks) {
			// The heading gives the anchor of the link: https://github.com/ligoj/ligoj/blob/master/docs/security-score.md#<id>
			Assertions.assertTrue(doc.contains("\n## `" + check.id() + "`\n"), check.id());
		}
	}
}
