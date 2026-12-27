/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Test class of {@link SecretNames}.
 */
class SecretNamesTest {

	@Test
	void names() {
		for (final var n : List.of("service:bt:jira:password", "service:build:jenkins:api-token",
				"service:prov:aws:secret-access-key", "service:prov:azure:key", "service:prov:ovh:app-secret",
				"mail.smtp.password", "service:prov:digitalocean:access-token", "app.token", "service:x:api-key",
				"service:x:private-key", "service:x:credential", "service:bt:jira:jdbc-password")) {
			Assertions.assertTrue(SecretNames.matches(n), n);
		}
		for (final var n : List.of("service:prov:aws:access-key-id", "service:bt:jira:pkey", "service:id:sql:key-length",
				"service:bt:jira:url", "app.title", "service:x:keyboard")) {
			Assertions.assertFalse(SecretNames.matches(n), n);
		}
		Assertions.assertFalse(SecretNames.matches(null));
	}

	/**
	 * The plugin-password settings, such as its mail templates and strength rules, are named after the passwords they
	 * manage without holding any secret.
	 */
	@Test
	void configurationNames() {
		for (final var n : List.of("mail.smtp.password", "app.token", "ldap.password.encrypted", "api-key")) {
			Assertions.assertTrue(SecretNames.matchesConfiguration(n), n);
		}
		for (final var n : List.of("password.mail.reset.content", "password.mail.new.subject", "password.mail.node",
				"password.strength.gen.length", "password.strength.validation", "app.title")) {
			Assertions.assertFalse(SecretNames.matchesConfiguration(n), n);
		}
		Assertions.assertFalse(SecretNames.matchesConfiguration(null));
	}
}
