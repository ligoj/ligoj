/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import static org.ligoj.app.resource.security.score.CheckStatus.FAIL;
import static org.ligoj.app.resource.security.score.CheckStatus.NA;
import static org.ligoj.app.resource.security.score.CheckStatus.PARTIAL;
import static org.ligoj.app.resource.security.score.CheckStatus.PASS;

import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.ligoj.app.AbstractServerTest;
import org.ligoj.app.model.Node;
import org.ligoj.app.model.Parameter;
import org.ligoj.app.model.ParameterType;
import org.ligoj.app.model.ParameterValue;
import org.ligoj.app.model.Project;
import org.ligoj.app.model.Subscription;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.core.crypto.CryptoHelper;
import org.ligoj.bootstrap.core.crypto.RotatableStringEncryptor;
import org.ligoj.bootstrap.model.system.SystemConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.ObjectMapper;

/**
 * Test class of the stored secret checks.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/META-INF/spring/application-context-test.xml")
@Transactional
@Rollback
class SecretValueChecksTest extends AbstractServerTest {

	private static final String PASSWORD = "service:test:password";

	@Autowired
	private SecuredValuesCheck securedValues;

	@Autowired
	private SecretNotSecuredCheck secretNotSecured;

	@Autowired
	private WeakSecretsCheck weakSecrets;

	@Autowired
	private SecuredConfigurationCheck securedConfiguration;

	@Autowired
	private CryptoHelper cryptoHelper;

	@Autowired
	private RotatableStringEncryptor encryptor;

	private Node service;

	@BeforeEach
	void prepare() {
		em.createQuery("DELETE FROM ParameterValue").executeUpdate();
		em.createQuery("DELETE FROM SystemConfiguration").executeUpdate();
		service = node("service:test", null);
		for (final var i : List.of("n1", "n2", "n3")) {
			node("service:test:" + i, service);
		}
	}

	private Node node(final String id, final Node parent) {
		var node = em.find(Node.class, id);
		if (node == null) {
			node = new Node();
			node.setId(id);
			node.setName(id);
			node.setRefined(parent);
			em.persist(node);
		}
		return node;
	}

	private Parameter parameter(final String id, final ParameterType type, final boolean secured) {
		var parameter = em.find(Parameter.class, id);
		if (parameter == null) {
			parameter = new Parameter();
			parameter.setId(id);
			parameter.setOwner(service);
			parameter.setType(type);
			parameter.setSecured(secured);
			em.persist(parameter);
		}
		return parameter;
	}

	private void value(final String node, final Parameter parameter, final String data, final String external) {
		final var value = new ParameterValue();
		value.setNode(em.find(Node.class, "service:test:" + node));
		value.setParameter(parameter);
		value.setData(data);
		value.setExternal(external);
		em.persist(value);
	}

	private Parameter password() {
		return parameter(PASSWORD, ParameterType.TEXT, true);
	}

	private void configuration(final String name, final String value) {
		final var entity = new SystemConfiguration();
		entity.setName(name);
		entity.setValue(value);
		em.persist(entity);
	}

	private ScoreContext ctx() {
		em.flush();
		return new ScoreContext(null, null);
	}

	@Test
	void identity() {
		Assertions.assertEquals("secured-values", securedValues.id());
		Assertions.assertEquals(3, securedValues.weight());
		Assertions.assertEquals("secret-not-secured", secretNotSecured.id());
		Assertions.assertEquals(2, secretNotSecured.weight());
		Assertions.assertEquals("weak-secrets", weakSecrets.id());
		Assertions.assertEquals(2, weakSecrets.weight());
		Assertions.assertEquals("secured-configuration", securedConfiguration.id());
		Assertions.assertEquals(2, securedConfiguration.weight());
		for (final var check : List.of(securedValues, secretNotSecured, weakSecrets, securedConfiguration)) {
			Assertions.assertEquals(CheckCategory.SECRETS, check.category());
			Assertions.assertNull(check.cap());
		}
	}

	@Test
	void owner() {
		Assertions.assertEquals("service:test:n1", new ParameterRow("p", true, ParameterType.TEXT, "d", null, "service:test:n1", null, null).owner());
		Assertions.assertEquals("project/3/subscription/5",
				new ParameterRow("p", true, ParameterType.TEXT, "d", null, null, 5, 3).owner());
	}

	@Test
	void securedValues() {
		value("n1", password(), "plain-secret-1", null);
		value("n2", password(), cryptoHelper.encrypt("x2"), null);
		value("n3", password(), cryptoHelper.encrypt("x3"), null);
		final var r = securedValues.evaluate(ctx());
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(2d / 3, r.ratio(), 1e-9);
		Assertions.assertEquals(List.of("service:test:n1 service:test:password"), r.items());
	}

	@Test
	void securedValueOfSubscription() {
		final var project = new Project();
		project.setName("Score project");
		project.setPkey("score-project");
		project.setTeamLeader(DEFAULT_USER);
		em.persist(project);
		final var subscription = new Subscription();
		subscription.setProject(project);
		subscription.setNode(em.find(Node.class, "service:test:n1"));
		em.persist(subscription);
		final var value = new ParameterValue();
		value.setSubscription(subscription);
		value.setParameter(password());
		value.setData("plain-secret-1");
		em.persist(value);
		// The project tells where to find the subscription
		Assertions.assertEquals(List.of("project/" + project.getId() + "/subscription/" + subscription.getId() + " " + PASSWORD),
				securedValues.evaluate(ctx()).items());
	}

	@Test
	void securedValueOtherKey() {
		value("n1", password(), encryptor.newEncryptor("other").encrypt("x1"), null);
		Assertions.assertEquals(FAIL, securedValues.evaluate(ctx()).status());
	}

	@Test
	void blankAndExternal() {
		value("n1", password(), "", null);
		value("n2", password(), "admin", "master");
		value("n3", password(), cryptoHelper.encrypt("S7rong!Value"), null);
		final var r = securedValues.evaluate(ctx());
		Assertions.assertEquals(PASS, r.status());
		Assertions.assertEquals(2, r.details().get("values"));
		final var weak = weakSecrets.evaluate(ctx());
		Assertions.assertEquals(PASS, weak.status());
		Assertions.assertEquals(1, weak.details().get("values"));
	}

	@Test
	void secretNotSecured() {
		value("n1", parameter("service:test:api-token", ParameterType.TEXT, false), "plain-token-value", null);
		value("n2", parameter("service:test:api-token", ParameterType.TEXT, false), "other-token-value", null);
		value("n1", password(), cryptoHelper.encrypt("x"), null);
		value("n1", parameter("service:test:clear-password", ParameterType.BOOL, false), "true", null);
		value("n1", parameter("service:test:access-key-id", ParameterType.TEXT, false), "AKIA", null);
		value("n1", parameter("service:test:url", ParameterType.TEXT, false), "https://x", null);
		final var r = secretNotSecured.evaluate(ctx());
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(0.5, r.ratio());
		Assertions.assertEquals(List.of("service:test:api-token"), r.items());
	}

	@Test
	void weakSecrets() {
		final var user = parameter("service:test:user", ParameterType.TEXT, false);
		value("n1", user, "jdoe", null);
		value("n1", password(), cryptoHelper.encrypt("ChangeMe"), null);
		value("n2", user, "bob", null);
		value("n2", password(), cryptoHelper.encrypt("bob"), null);
		value("n3", user, "carol", null);
		value("n3", password(), cryptoHelper.encrypt("S7rong!Value"), null);
		configuration("mail.smtp.password", "admin");
		configuration("app.title", "admin");
		final var r = weakSecrets.evaluate(ctx());
		Assertions.assertEquals(List.of("mail.smtp.password", "service:test:n1 service:test:password",
				"service:test:n2 service:test:password"), r.items());
		Assertions.assertEquals(1d / 4, r.ratio(), 1e-9);
	}

	@Test
	void weakSecretsRules() {
		value("n1", password(), cryptoHelper.encrypt("abcdefgh"), null);
		value("n2", password(), cryptoHelper.encrypt("S7rong!Value"), null);
		configuration("smtp.password", "1234567");
		final var r = weakSecrets.evaluate(ctx());
		Assertions.assertEquals(List.of("service:test:n1 service:test:password", "smtp.password"), r.items());
		Assertions.assertEquals(3, r.details().get("values"));
	}

	@Test
	void weakSecretsUsername() {
		// Strong values, but equal to the user name ignoring the case
		value("n1", parameter("service:test:username", ParameterType.TEXT, false), "Alice-2026", null);
		value("n1", password(), cryptoHelper.encrypt("alice-2026"), null);
		value("n2", password(), cryptoHelper.encrypt("Alice-2026"), null);
		// A strong value, different from its user name
		value("n3", parameter("service:test:username", ParameterType.TEXT, false), "Bob-2026", null);
		value("n3", password(), cryptoHelper.encrypt("S7rong!Value"), null);
		value("n1", parameter("service:test:api-token", ParameterType.TEXT, false), "PUBLIC", null);
		// An external user name is a reference, never compared
		value("n2", parameter("service:test:user", ParameterType.TEXT, false), "Alice-2026", "master");
		// A boolean named like a secret is not a secret
		value("n3", parameter("service:test:clear-password", ParameterType.BOOL, false), "admin", null);
		final var r = weakSecrets.evaluate(ctx());
		Assertions.assertEquals(List.of("service:test:n1 service:test:api-token", "service:test:n1 service:test:password"), r.items());
	}

	@Test
	void securedConfiguration() {
		configuration("app.token", "plain-token");
		configuration("smtp.password", cryptoHelper.encrypt("S7rong!Value"));
		configuration("app.title", "Ligoj");
		final var r = securedConfiguration.evaluate(ctx());
		Assertions.assertEquals(0.5, r.ratio());
		Assertions.assertEquals(List.of("app.token"), r.items());
	}

	/**
	 * plugin-password settings hold mail templates and strength rules: neither in clear text nor weak.
	 */
	@Test
	void pluginPasswordSettings() {
		configuration("password.mail.reset.content", "Your new password is $password");
		configuration("password.strength.gen.length", "12");
		configuration("password.mail.node", "admin");
		configuration("app.token", "plain-token");
		final var r = securedConfiguration.evaluate(ctx());
		Assertions.assertEquals(List.of("app.token"), r.items());
		Assertions.assertEquals(1, r.details().get("values"));
		Assertions.assertEquals(List.of(), weakSecrets.evaluate(ctx()).items());
	}

	@Test
	void noneIsNa() {
		final var context = ctx();
		for (final var check : List.of(securedValues, secretNotSecured, weakSecrets, securedConfiguration)) {
			Assertions.assertEquals(NA, check.evaluate(context).status(), check.id());
		}
	}

	@Test
	void neverValues() {
		final var user = parameter("service:test:user", ParameterType.TEXT, false);
		value("n1", user, "jdoe", null);
		value("n1", password(), "plain-secret-1", null);
		value("n2", password(), cryptoHelper.encrypt("ChangeMe"), null);
		value("n3", parameter("service:test:api-token", ParameterType.TEXT, false), "plain-token-value", null);
		configuration("app.token", "plain-token");
		final var mapper = new ObjectMapper();
		final var context = ctx();
		for (final var check : List.of(securedValues, secretNotSecured, weakSecrets, securedConfiguration)) {
			final var json = mapper.writeValueAsString(check.evaluate(context));
			for (final var secret : List.of("plain-secret-1", "ChangeMe", "plain-token", "jdoe")) {
				Assertions.assertFalse(json.contains(secret), check.id() + " " + json);
			}
		}
	}
}
