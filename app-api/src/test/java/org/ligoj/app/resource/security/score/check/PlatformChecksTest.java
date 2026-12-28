/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import static org.ligoj.app.resource.security.score.CheckStatus.FAIL;
import static org.ligoj.app.resource.security.score.CheckStatus.NA;
import static org.ligoj.app.resource.security.score.CheckStatus.PARTIAL;
import static org.ligoj.app.resource.security.score.CheckStatus.PASS;
import static org.ligoj.app.resource.security.score.CheckStatus.UNKNOWN;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.ligoj.app.AbstractServerTest;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.app.resource.security.score.SecurityCheck;
import org.ligoj.app.resource.security.score.UiFacts;
import org.ligoj.bootstrap.core.crypto.CryptoHelper;
import org.ligoj.bootstrap.model.system.SystemApiToken;
import org.ligoj.bootstrap.resource.system.configuration.ConfigurationResource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;

import com.hazelcast.config.Config;
import com.hazelcast.config.XmlConfigBuilder;
import com.hazelcast.core.HazelcastInstance;

/**
 * Test class of the API side checks of the second batch: tokens, actuator, transport, plugins and platform.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/META-INF/spring/application-context-test.xml")
@Transactional
@Rollback
class PlatformChecksTest extends AbstractServerTest {

	private static final List<String> CONFIGURATIONS = List.of("ligoj.hook.path", "ligoj.file.path",
			"plugins.repository-manager.central.search.url", "plugins.repository-manager.central.artifact.url");

	@Autowired
	private ApiTokenSecretCheck apiTokenSecret;

	@Autowired
	private PluginRepositoryCheck pluginRepository;

	@Autowired
	private HookPathCheck hookPath;

	@Autowired
	private FilePathCheck filePath;

	@Autowired
	private CryptoHelper cryptoHelper;

	@Autowired
	private ConfigurationResource configuration;

	@BeforeEach
	void prepare() {
		// Other test classes leave their configuration values in the cache
		clearAllCache();
		em.createQuery("DELETE FROM SystemApiToken").executeUpdate();
	}

	@AfterEach
	void cleanConfiguration() {
		// The configuration cache survives the rollback
		CONFIGURATIONS.forEach(configuration::delete);
	}

	private ScoreContext ctx(final String header) {
		return new ScoreContext(UiFacts.parse(header), null);
	}

	private void identity(final SecurityCheck check, final String id, final CheckCategory category, final int weight,
			final Integer cap) {
		Assertions.assertEquals(id, check.id());
		Assertions.assertEquals(category, check.category(), id);
		Assertions.assertEquals(weight, check.weight(), id);
		Assertions.assertEquals(cap, check.cap(), id);
	}

	@Test
	void identities() {
		identity(apiTokenSecret, "api-token-secret", CheckCategory.SECRETS, 2, null);
		identity(new ActuatorHeapdumpCheck(), "actuator-heapdump", CheckCategory.SECRETS, 1, null);
		identity(new SslVerifyCheck(), "ssl-verify", CheckCategory.TRANSPORT, 2, null);
		identity(new ApiExposureCheck(), "api-exposure", CheckCategory.TRANSPORT, 2, null);
		identity(pluginRepository, "plugin-repository", CheckCategory.PLUGINS, 2, null);
		identity(hookPath, "hook-path", CheckCategory.PLATFORM, 3, null);
		identity(filePath, "file-path", CheckCategory.PLATFORM, 2, null);
		identity(new CacheNetworkCheck(), "cache-network", CheckCategory.PLATFORM, 3, null);
		identity(new SpringProfileCheck(), "spring-profile", CheckCategory.PLATFORM, 3, 20);
	}

	private void token(final String name, final String hash, final String token) {
		token("alice", name, hash, token);
	}

	private void token(final String user, final String name, final String hash, final String token) {
		final var entity = new SystemApiToken();
		entity.setUser(user);
		entity.setName(name);
		entity.setHash(hash);
		entity.setToken(token);
		em.persist(entity);
	}

	/**
	 * A token of the bootstrap tests, encrypted for the user <code>junit</code> and the name <code>name</code> with the
	 * public default <code>api.token.secret</code>.
	 */
	private static final String LEGACY_TOKEN = "GJqYHFWnnH3Dp9XMVdDV3QkFbjltP2jxodtlvUQXnlLAFvN5pR45WysikOng8nI7A8HS55MhsDS0w6h4UvgnNh3oLb6RpaUI2luzhtC3VhziP03wbMkkZNNfiL3L5wE3";
	private static final String LEGACY_CRYPT = "+CdhL/qhnLv9xLjuTeoJfQN6B+TXBnpjNPu3y6lKWQxIJrVw2qMNyQOKRZ6eUVbvZpuBkgHdIT/Te9Olc5WQVsPsQ2ym9VdvMKH/7MJdElit37yxTlQVjHXmZL4dB83DDGOUs7W1CS2pjgddQT/EkkrDKwL1W4m9ktGdG7h6MVim9xugsGho7A==";
	private static final String LEGACY_HASH = "FBG9Cn/dvk4okgV2svVhGJOQ1ozHgf8SzlaoMt7A6nfJVjsdSv6fRny9dHPW1VNH1JRH6lPeRewvwNMPN45TAQ==";

	/**
	 * A token is exposed when a dump reveals it: stored in clear text, or readable with the public default key,
	 * whatever the current <code>api.token.secret</code>.
	 */
	@Test
	void apiTokenSecret() {
		Assertions.assertEquals(NA, apiTokenSecret.evaluate(ctx(null)).status());
		token("plain", "_plain_", "_plain_value");
		token("master", "hash-master", cryptoHelper.encrypt(LEGACY_TOKEN));
		token("junit", "name", LEGACY_HASH, LEGACY_CRYPT);
		// Decrypted with the default key, but not matching its hash: a chance decryption
		token("junit", "other", LEGACY_HASH, LEGACY_CRYPT);
		token("garbage", "hash-garbage", "bGVnYWN5LXRva2VuLWVuY3J5cHRlZA==");
		apiTokenSecret.setEnvironment(new MockEnvironment());
		final var r = apiTokenSecret.evaluate(ctx(null));
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(3d / 5, r.ratio(), 1e-9);
		Assertions.assertEquals(List.of("alice:plain", "junit:name"), r.items());

		// A custom secret set after the token creation does not protect it
		apiTokenSecret.setEnvironment(new MockEnvironment().withProperty("api.token.secret", "my-own-secret"));
		Assertions.assertEquals(List.of("alice:plain", "junit:name"), apiTokenSecret.evaluate(ctx(null)).items());

		// A misconfigured digest reads nothing
		apiTokenSecret.setEnvironment(new MockEnvironment().withProperty("api.token.digest", "any"));
		Assertions.assertEquals(List.of("alice:plain"), apiTokenSecret.evaluate(ctx(null)).items());
	}

	private ActuatorHeapdumpCheck heapdump(final Map<String, String> properties) {
		final var environment = new MockEnvironment();
		properties.forEach(environment::setProperty);
		final var check = new ActuatorHeapdumpCheck();
		check.setEnvironment(environment);
		return check;
	}

	@Test
	void actuatorHeapdump() {
		final var include = "management.endpoints.web.exposure.include";
		final var r = heapdump(Map.of(include, "*")).evaluate(ctx(null));
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(List.of("heapdump"), r.items());
		Assertions.assertEquals(PARTIAL, heapdump(Map.of(include, "health, HeapDump")).evaluate(ctx(null)).status());
		Assertions.assertEquals(PASS, heapdump(Map.of()).evaluate(ctx(null)).status());
		Assertions.assertEquals(PASS, heapdump(Map.of(include, "health,info")).evaluate(ctx(null)).status());
		Assertions.assertEquals(PASS, heapdump(Map.of(include, "*", "management.endpoints.web.exposure.exclude",
				"env,heapdump")).evaluate(ctx(null)).status());
		Assertions.assertEquals(PASS, heapdump(Map.of(include, "*", "management.endpoint.heapdump.access", "NONE"))
				.evaluate(ctx(null)).status());
		Assertions.assertEquals(PASS, heapdump(Map.of(include, "*", "management.endpoints.access.default", "none"))
				.evaluate(ctx(null)).status());
		Assertions.assertEquals(PARTIAL, heapdump(Map.of(include, "*", "management.endpoints.access.default", "none",
				"management.endpoint.heapdump.access", "read-only")).evaluate(ctx(null)).status());
		Assertions.assertEquals(PASS, heapdump(Map.of(include, "*", "management.endpoint.heapdump.enabled", "false"))
				.evaluate(ctx(null)).status());
		Assertions.assertEquals(PASS, heapdump(Map.of(include, "*", "management.endpoints.enabled-by-default", "false"))
				.evaluate(ctx(null)).status());
	}

	@Test
	void sslVerify() {
		final var check = new SslVerifyCheck();
		check.systemProperty = Map.of("ligoj.sslVerify", "FALSE")::get;
		Assertions.assertEquals(FAIL, check.evaluate(ctx(null)).status());
		check.systemProperty = Map.of("ligoj.sslVerify", "true")::get;
		Assertions.assertEquals(PASS, check.evaluate(ctx(null)).status());
		check.systemProperty = Map.<String, String>of()::get;
		Assertions.assertEquals(PASS, check.evaluate(ctx(null)).status());
		// Bootstrap verifies only for "true", any other value disables the verification
		for (final var value : List.of("no", "0", "off", "yes", " true")) {
			check.systemProperty = Map.of("ligoj.sslVerify", value)::get;
			Assertions.assertEquals(FAIL, check.evaluate(ctx(null)).status(), value);
		}
		check.systemProperty = Map.of("ligoj.sslVerify", " ")::get;
		Assertions.assertEquals(PASS, check.evaluate(ctx(null)).status());
	}

	private ApiExposureCheck exposure(final String address) {
		final var environment = new MockEnvironment();
		if (address != null) {
			environment.setProperty("server.address", address);
		}
		final var check = new ApiExposureCheck();
		check.setEnvironment(environment);
		return check;
	}

	@Test
	void apiExposure() {
		for (final var address : List.of("127.0.0.1", "LocalHost", "::1", "[::1]", "127.0.1.1")) {
			Assertions.assertEquals(PASS, exposure(address).evaluate(ctx(null)).status(), address);
		}
		final var r = exposure("0.0.0.0").evaluate(ctx(null));
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(List.of("0.0.0.0"), r.items());
		Assertions.assertEquals(List.of("10.0.0.5"), exposure("10.0.0.5").evaluate(ctx(null)).items());
		Assertions.assertEquals(List.of("api.example.com"), exposure("api.example.com").evaluate(ctx(null)).items());
		Assertions.assertEquals(List.of("*"), exposure(null).evaluate(ctx(null)).items());
	}

	@Test
	void pluginRepository() {
		Assertions.assertEquals(PASS, pluginRepository.evaluate(ctx(null)).status());
		configuration.put("plugins.repository-manager.central.search.url", "https://nexus.sample.local/search");
		configuration.put("plugins.repository-manager.central.artifact.url", "HTTP://nexus.sample.local/content/");
		final var r = pluginRepository.evaluate(ctx(null));
		Assertions.assertEquals(FAIL, r.status());
		Assertions.assertEquals(List.of("central.artifact.url"), r.items());
	}

	@Test
	void pathPatterns() {
		hookPath.home = () -> Path.of("/home/ligoj");
		Assertions.assertEquals(PASS, hookPath.evaluate(ctx(null)).status());
		configuration.put("ligoj.hook.path", "^$");
		Assertions.assertEquals(PASS, hookPath.evaluate(ctx(null)).status());
		configuration.put("ligoj.hook.path",
				"^/home/files/.*, ^\\/home\\/ligoj\\/hooks\\/[a-z]+\\.sh$,^/.*,.*,^/home/ligoj/\\.\\./\\.\\./etc/.*,^(a|b)/x,^/home.*,^\\d/x, ,^home/x/.*,^/home/x\\\\,^/home/x/y\\,");
		final var r = hookPath.evaluate(ctx(null));
		Assertions.assertEquals(PARTIAL, r.status());
		// An empty element is ignored, a trailing backslash ends the literal part
		Assertions.assertEquals(4d / 11, r.ratio(), 1e-9);
		Assertions.assertEquals(List.of(".*", "^(a|b)/x", "^/.*", "^/home.*", "^/home/ligoj/\\.\\./\\.\\./etc/.*", "^\\d/x", "^home/x/.*"),
				r.items());

		// The same rule for the file transfers
		filePath.home = () -> Path.of("/home/ligoj");
		configuration.put("ligoj.file.path", "^/opt/.*");
		Assertions.assertEquals(FAIL, filePath.evaluate(ctx(null)).status());
		configuration.put("ligoj.file.path", "^/home/ligoj/exports/.*");
		Assertions.assertEquals(PASS, filePath.evaluate(ctx(null)).status());

		// A home at the root of the file system: the home itself
		filePath.home = () -> Path.of("/");
		Assertions.assertEquals(PASS, filePath.evaluate(ctx(null)).status());
	}

	/**
	 * An alternation outside any group allows anything after its literal part.
	 */
	@Test
	void pathPatternsAlternation() {
		hookPath.home = () -> Path.of("/home/ligoj");
		configuration.put("ligoj.hook.path",
				"^/home/ligoj/hooks/.*|/bin/.*,^/home/ligoj/x|.*,^/home/ligoj/(a|b)/x,^/home/ligoj/[|]x,^/home/ligoj/a\\|b,^/home/ligoj/((a)|b)|/c");
		final var r = hookPath.evaluate(ctx(null));
		Assertions.assertEquals(List.of("^/home/ligoj/((a)|b)|/c", "^/home/ligoj/hooks/.*|/bin/.*", "^/home/ligoj/x|.*"), r.items());
		Assertions.assertEquals(3d / 6, r.ratio(), 1e-9);
	}

	@Test
	void pathPatternsDefaultHome() {
		final var check = new FilePathCheck();
		final var home = check.home.get();
		Assertions.assertTrue(home.isAbsolute());
		final var previous = System.getProperty("ligoj.home");
		try {
			System.setProperty("ligoj.home", "/opt/ligoj-home");
			Assertions.assertEquals(Path.of("/opt/ligoj-home"), check.home.get());
			System.clearProperty("ligoj.home");
			Assertions.assertEquals(Path.of(System.getProperty("user.home"), ".ligoj"), check.home.get());
		} finally {
			if (previous == null) {
				System.clearProperty("ligoj.home");
			} else {
				System.setProperty("ligoj.home", previous);
			}
		}
	}

	private HazelcastInstance instance(final String name, final Config config) {
		final var instance = Mockito.mock(HazelcastInstance.class);
		Mockito.when(instance.getName()).thenReturn(name);
		Mockito.when(instance.getConfig()).thenReturn(config);
		return instance;
	}

	private Config loopback(final String address) {
		final var config = new Config();
		config.setProperty("hazelcast.socket.bind.any", "false");
		config.getNetworkConfig().getInterfaces().setEnabled(true).addInterface(address);
		return config;
	}

	@Test
	void cacheNetwork() {
		final var check = new CacheNetworkCheck();
		check.instances = List::of;
		Assertions.assertEquals(NA, check.evaluate(ctx(null)).status());

		check.instances = () -> List.of(instance("local", loopback("127.0.0.1")), instance("ipv6", loopback("::1")));
		Assertions.assertEquals(PASS, check.evaluate(ctx(null)).status());

		check.instances = () -> List.of(instance("local", loopback("127.0.0.1")), instance("lan", loopback("10.0.0.*")));
		var r = check.evaluate(ctx(null));
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(List.of("lan:5701"), r.items());

		// Without interfaces, Hazelcast picks one
		final var auto = new Config();
		auto.setProperty("hazelcast.socket.bind.any", "false");
		check.instances = () -> List.of(instance("auto", auto));
		Assertions.assertEquals(PARTIAL, check.evaluate(ctx(null)).status());

		// The defaults bind to all the interfaces
		check.instances = () -> List.of(instance("default", new Config()), instance("lan", loopback("10.0.0.5")));
		r = check.evaluate(ctx(null));
		Assertions.assertEquals(FAIL, r.status());
		Assertions.assertEquals(List.of("default:5701", "lan:5701"), r.items());

		// The server sockets setting wins
		final var server = loopback("127.0.0.1");
		server.setProperty("hazelcast.socket.server.bind.any", "true");
		check.instances = () -> List.of(instance("server", server));
		Assertions.assertEquals(FAIL, check.evaluate(ctx(null)).status());
	}

	@Test
	void cacheNetworkSystemProperty() {
		final var check = new CacheNetworkCheck();
		final var config = new Config();
		config.getNetworkConfig().getInterfaces().setEnabled(true).addInterface("127.0.0.1");
		check.instances = () -> List.of(instance("system", config));
		try {
			System.setProperty("hazelcast.socket.bind.any", "false");
			Assertions.assertEquals(PASS, check.evaluate(ctx(null)).status());
		} finally {
			System.clearProperty("hazelcast.socket.bind.any");
		}
		// The running instances by default
		Assertions.assertNotNull(new CacheNetworkCheck().instances.get());
	}

	/**
	 * Return the code blocks of a check in the documentation: the UI shows the same samples.
	 */
	private List<String> samples(final String id) throws IOException {
		final var doc = Files.readString(Path.of("../docs/security-score.md"));
		final var section = StringUtils.substringBefore(StringUtils.substringAfter(doc, "\n### `" + id + "`\n"), "\n##");
		return Pattern.compile("\n {2}```\\w+\n(.*?)\n {2}```", Pattern.DOTALL).matcher(section).results()
				.map(r -> r.group(1)).toList();
	}

	@Test
	void documentedSamplesComply() throws IOException {
		for (final var check : List.of(hookPath, filePath)) {
			check.home = () -> Path.of("/home/ligoj");
			final var pattern = StringUtils.strip(StringUtils.substringAfter(samples(check.id()).getFirst(), "--value "), "'\"");
			Assertions.assertTrue(pattern.startsWith("^/home/"), pattern);
			configuration.put("hook-path".equals(check.id()) ? "ligoj.hook.path" : "ligoj.file.path", pattern);
			Assertions.assertEquals(PASS, check.evaluate(ctx(null)).status(), pattern);
		}
		final var cache = new CacheNetworkCheck();
		final var config = new XmlConfigBuilder(IOUtils.toInputStream(samples(cache.id()).getFirst(), StandardCharsets.UTF_8)).build();
		cache.instances = () -> List.of(instance("sample", config));
		Assertions.assertEquals(PASS, cache.evaluate(ctx(null)).status());
	}

	private SpringProfileCheck profile(final String... profiles) {
		final var environment = new MockEnvironment();
		environment.setActiveProfiles(profiles);
		final var check = new SpringProfileCheck();
		check.setEnvironment(environment);
		return check;
	}

	@Test
	void springProfile() {
		var r = profile("dev").evaluate(ctx("prod=true"));
		Assertions.assertEquals(FAIL, r.status());
		Assertions.assertEquals(20, r.cap());
		Assertions.assertEquals(List.of("api"), r.items());
		Assertions.assertEquals(List.of("api", "ui"), profile().evaluate(ctx("prod=false")).items());
		Assertions.assertEquals(List.of("ui"), profile("prod", "x").evaluate(ctx("prod=false")).items());
		Assertions.assertEquals(PASS, profile("prod").evaluate(ctx("prod=true")).status());
		Assertions.assertEquals(UNKNOWN, profile("prod").evaluate(ctx(null)).status());
		Assertions.assertEquals(UNKNOWN, profile("prod").evaluate(ctx("mode=Rest")).status());
	}
}
