/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import static org.ligoj.app.resource.security.score.CheckStatus.FAIL;
import static org.ligoj.app.resource.security.score.CheckStatus.PARTIAL;
import static org.ligoj.app.resource.security.score.CheckStatus.PASS;
import static org.ligoj.app.resource.security.score.CheckStatus.UNKNOWN;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.config.Configurator;
import org.jasypt.encryption.StringEncryptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.ligoj.app.AbstractServerTest;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.app.resource.security.score.UiFacts;
import org.ligoj.bootstrap.core.crypto.CryptoHelper;
import org.ligoj.bootstrap.core.crypto.RotatableStringEncryptor;
import org.ligoj.bootstrap.core.crypto.VaultPasswordStore;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;

/**
 * Test class of the master secret and settings checks.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/META-INF/spring/application-context-test.xml")
@Transactional
@Rollback
class SettingsChecksTest extends AbstractServerTest {

	private static final String BIND = "org.hibernate.orm.jdbc.bind";

	private static final String WEAK_PROPERTY = "ligoj.test.master-weak";

	@Autowired
	private MasterDefaultCheck masterDefault;

	@Autowired
	private MasterWeakCheck masterWeak;

	@Autowired
	private CryptoHelper cryptoHelper;

	@Autowired
	private DebugLoggingCheck debug;

	@Autowired
	private RotatableStringEncryptor encryptor;

	private Level bindLevel;

	@BeforeEach
	void saveLevel() {
		bindLevel = LogManager.getLogger(BIND).getLevel();
	}

	@AfterEach
	void restoreLevel() {
		Configurator.setLevel(BIND, bindLevel);
		System.clearProperty(WEAK_PROPERTY);
	}

	private ScoreContext ctx() {
		return ctx(null);
	}

	private ScoreContext ctx(final String header) {
		return new ScoreContext(UiFacts.parse(header), null);
	}

	@Test
	void identity() {
		Assertions.assertEquals("master-default", masterDefault.id());
		Assertions.assertEquals(3, masterDefault.weight());
		Assertions.assertEquals(30, masterDefault.cap());
		Assertions.assertEquals(CheckCategory.SECRETS, masterDefault.category());
		final var store = new MasterStoreCheck();
		Assertions.assertEquals("master-store", store.id());
		Assertions.assertEquals(2, store.weight());
		final var database = new DatabasePasswordCheck();
		Assertions.assertEquals("database-password", database.id());
		Assertions.assertEquals(2, database.weight());
		final var actuator = new ActuatorValuesCheck();
		Assertions.assertEquals("actuator-values", actuator.id());
		Assertions.assertEquals(1, actuator.weight());
		Assertions.assertEquals("debug-logging", debug.id());
		Assertions.assertEquals(1, debug.weight());
		for (final var check : List.of(store, database, actuator, debug)) {
			Assertions.assertEquals(CheckCategory.SECRETS, check.category());
			Assertions.assertNull(check.cap());
		}
	}

	@Test
	void masterDefault() {
		Assertions.assertEquals(PASS, masterDefault.evaluate(ctx()).status());
		final var check = new MasterDefaultCheck();
		applicationContext.getAutowireCapableBeanFactory().autowireBean(check);
		final var helper = new CryptoHelper();
		helper.setEncryptor(encryptor.newEncryptor("public"));
		check.setCryptoHelper(helper);
		final var r = check.evaluate(ctx());
		Assertions.assertEquals(FAIL, r.status());
		Assertions.assertEquals(30, r.cap());

		// A decryption succeeding by chance with another password gives another text
		final var lucky = Mockito.mock(StringEncryptor.class);
		Mockito.when(lucky.decrypt(Mockito.anyString())).thenReturn("garbage");
		final var luckyHelper = new CryptoHelper();
		luckyHelper.setEncryptor(lucky);
		check.setCryptoHelper(luckyHelper);
		Assertions.assertEquals(PASS, check.evaluate(ctx()).status());
	}

	/**
	 * A check reading the given master password from a system property only.
	 */
	private MasterWeakCheck weak(final String password) {
		if (password == null) {
			System.clearProperty(WEAK_PROPERTY);
		} else {
			System.setProperty(WEAK_PROPERTY, password);
		}
		final var check = new MasterWeakCheck();
		check.sources = () -> {
			final var sources = new MasterWeakCheck.Sources();
			sources.setPasswordSysPropertyName(WEAK_PROPERTY);
			sources.setPasswordEnvName(null);
			sources.setPasswordFilePropertyName(null);
			sources.setPasswordFileEnvName(null);
			return sources;
		};
		return check;
	}

	@Test
	void masterWeak() {
		final var check = weak("abcdefgh");
		Assertions.assertEquals("master-weak", check.id());
		Assertions.assertEquals(CheckCategory.SECRETS, check.category());
		Assertions.assertEquals(3, check.weight());
		Assertions.assertEquals(30, check.cap());
		final var r = check.evaluate(ctx());
		Assertions.assertEquals(FAIL, r.status());
		// Never the value
		Assertions.assertEquals(Map.of(), r.details());
		Assertions.assertEquals(List.of(), r.items());
		Assertions.assertEquals(PASS, weak("S7rong!Value").evaluate(ctx()).status());
		Assertions.assertEquals(UNKNOWN, weak(null).evaluate(ctx()).status());
	}

	@Test
	void masterWeakVault() {
		final var store = Mockito.mock(VaultPasswordStore.class);
		Mockito.when(store.isEnabled()).thenReturn(true);
		Mockito.when(store.read()).thenReturn("ADMIN");
		final var check = weak("S7rong!Value");
		check.vault = () -> store;
		Assertions.assertEquals(FAIL, check.evaluate(ctx()).status());
	}

	/**
	 * The check reads the password from its source, never from the shared configuration: jasypt cleans this password
	 * once the encryptor is built, and a second read breaks the encryptor.
	 */
	@Test
	void masterWeakRealSource() {
		Assertions.assertEquals("x", cryptoHelper.decrypt(cryptoHelper.encrypt("x")));
		final var status = masterWeak.evaluate(ctx()).status();
		Assertions.assertTrue(status == PASS || status == FAIL, status::name);
		Assertions.assertEquals("y", cryptoHelper.decrypt(cryptoHelper.encrypt("y")));
		Assertions.assertEquals(status, masterWeak.evaluate(ctx()).status());
	}

	private MasterStoreCheck store(final Map<String, String> system, final Map<String, String> loaded,
			final Map<String, String> env, final boolean vault) {
		final var check = new MasterStoreCheck();
		check.systemProperty = system::get;
		check.loadedProperty = loaded::get;
		check.environment = env::get;
		check.vault = () -> vault;
		return check;
	}

	private Map<String, String> one(final String name) {
		return Map.of(name, "value-never-shown");
	}

	@Test
	void masterStore() {
		final var none = Map.<String, String>of();
		final var vault = store(one("app.crypto.password"), none, none, true).evaluate(ctx());
		Assertions.assertEquals(PASS, vault.status());
		Assertions.assertEquals(Map.of("source", "external"), vault.details());
		final var system = store(one("app.crypto.password"), none, none, false).evaluate(ctx());
		Assertions.assertEquals(FAIL, system.status());
		Assertions.assertEquals(Map.of("source", "system-property"), system.details());
		final var loaded = store(none, one("app.crypto.password"), one("APP_CRYPTO_PASSWORD"), false).evaluate(ctx());
		Assertions.assertEquals(FAIL, loaded.status());
		Assertions.assertEquals(Map.of("source", "properties"), loaded.details());
		final var env = store(none, one("app.crypto.file"), one("APP_CRYPTO_PASSWORD"), false).evaluate(ctx());
		Assertions.assertEquals(PARTIAL, env.status());
		Assertions.assertEquals(0.5, env.ratio());
		Assertions.assertEquals(Map.of("source", "environment"), env.details());
		Assertions.assertEquals(Map.of("source", "file"),
				store(one("app.crypto.file"), none, none, false).evaluate(ctx()).details());
		Assertions.assertEquals(PARTIAL, store(none, one("app.crypto.file"), none, false).evaluate(ctx()).status());
		Assertions.assertEquals(PARTIAL, store(none, none, one("APP_CRYPTO_FILE"), false).evaluate(ctx()).status());
		Assertions.assertEquals(UNKNOWN, store(none, none, none, false).evaluate(ctx()).status());
		final var blank = new HashMap<String, String>();
		blank.put("app.crypto.file", " ");
		Assertions.assertEquals(UNKNOWN, store(blank, none, none, false).evaluate(ctx()).status());
		Assertions.assertFalse(env.toString().contains("value-never-shown"));
	}

	@Test
	void masterStoreDefaults() {
		// The default readers are the real sources: the test JVM uses a key file
		final var check = new MasterStoreCheck();
		check.vault = () -> false;
		Assertions.assertNotEquals(UNKNOWN, check.evaluate(ctx()).status());
		Assertions.assertFalse(new MasterStoreCheck().vault.getAsBoolean());
	}

	private DatabasePasswordCheck database(final MockEnvironment environment) {
		final var check = new DatabasePasswordCheck();
		check.setEnvironment(environment);
		return check;
	}

	@Test
	void databasePassword() {
		Assertions.assertEquals(FAIL,
				database(new MockEnvironment().withProperty("jdbc.password", "ligoj")).evaluate(ctx()).status());
		Assertions.assertEquals(PASS,
				database(new MockEnvironment().withProperty("jdbc.password", "x")).evaluate(ctx()).status());
		Assertions.assertEquals(UNKNOWN, database(new MockEnvironment()).evaluate(ctx()).status());
	}

	private ActuatorValuesCheck actuator(final String env, final String configprops) {
		final var environment = new MockEnvironment();
		if (env != null) {
			environment.setProperty("management.endpoint.env.show-values", env);
		}
		if (configprops != null) {
			environment.setProperty("management.endpoint.configprops.show-values", configprops);
		}
		final var check = new ActuatorValuesCheck();
		check.setEnvironment(environment);
		return check;
	}

	@Test
	void actuatorValues() {
		Assertions.assertEquals(PASS, actuator(null, null).evaluate(ctx()).status());
		Assertions.assertEquals(PASS, actuator("NEVER", "never").evaluate(ctx()).status());
		final var partial = actuator("WHEN_AUTHORIZED", "NEVER").evaluate(ctx());
		Assertions.assertEquals(PARTIAL, partial.status());
		Assertions.assertEquals(0.5, partial.ratio());
		final var fail = actuator("NEVER", "always").evaluate(ctx());
		Assertions.assertEquals(FAIL, fail.status());
		Assertions.assertEquals(List.of("configprops"), fail.items());
		Assertions.assertEquals(List.of("configprops", "env"), actuator("ALWAYS", "when-authorized").evaluate(ctx()).items());
	}

	@Test
	void debugLogging() {
		Configurator.setLevel(BIND, Level.INFO);
		Assertions.assertEquals(PASS, debug.evaluate(ctx()).status());
		Assertions.assertEquals(PASS, debug.evaluate(ctx("debug=false")).status());
		Configurator.setLevel(BIND, Level.TRACE);
		final var r = debug.evaluate(ctx());
		Assertions.assertEquals(FAIL, r.status());
		Assertions.assertEquals(List.of(BIND), r.items());
		Configurator.setLevel(BIND, Level.INFO);
		Assertions.assertEquals(List.of("ui"), debug.evaluate(ctx("debug=true")).items());
	}
}
