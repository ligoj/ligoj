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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.ligoj.app.AbstractServerTest;
import org.ligoj.app.resource.plugin.repository.Artifact;
import org.ligoj.app.resource.plugin.repository.RepositoryManager;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.app.resource.security.score.UiFacts;
import org.ligoj.bootstrap.core.plugin.PluginSignature;
import org.ligoj.bootstrap.core.plugin.PluginSignature.Status;
import org.ligoj.bootstrap.core.plugin.PluginsClassLoader;
import org.ligoj.bootstrap.model.system.SystemPlugin;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;

/**
 * Test class of the plugin and platform checks.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/META-INF/spring/application-context-test.xml")
@Transactional
@Rollback
class PluginChecksTest extends AbstractServerTest {

	@Autowired
	private PluginSignaturesCheck signatures;

	@Autowired
	private SignatureRequiredCheck required;

	@Autowired
	private PluginUpdatesCheck updates;

	@Autowired
	private ContainerRootCheck root;

	@TempDir
	private Path home;

	@BeforeEach
	void clean() {
		em.createQuery("DELETE FROM SystemPlugin").executeUpdate();
	}

	@AfterEach
	void clearProperties() {
		System.clearProperty(PluginsClassLoader.SIGNATURE_REQUIRED_PROPERTY);
		System.clearProperty(PluginsClassLoader.SIGNATURE_TRUSTSTORE_PROPERTY);
	}

	private ScoreContext ctx(final String header) {
		em.flush();
		return new ScoreContext(UiFacts.parse(header), null);
	}

	private PluginsClassLoader loader(final Map<String, PluginSignature> map) {
		final var loader = Mockito.mock(PluginsClassLoader.class);
		Mockito.when(loader.getSignatures()).thenReturn(map);
		Mockito.when(loader.getHomeDirectory()).thenReturn(home);
		return loader;
	}

	private PluginSignature signature(final Status status) {
		return new PluginSignature(status, "CN=vendor");
	}

	@Test
	void identity() {
		Assertions.assertEquals("plugin-signatures", signatures.id());
		Assertions.assertEquals(2, signatures.weight());
		Assertions.assertEquals("signature-required", required.id());
		Assertions.assertEquals(1, required.weight());
		Assertions.assertEquals("plugin-updates", updates.id());
		Assertions.assertEquals(1, updates.weight());
		for (final var check : List.of(signatures, required, updates)) {
			Assertions.assertEquals(CheckCategory.PLUGINS, check.category());
			Assertions.assertNull(check.cap());
		}
		Assertions.assertEquals("container-root", root.id());
		Assertions.assertEquals(1, root.weight());
		Assertions.assertEquals(CheckCategory.PLATFORM, root.category());
	}

	private PluginSignaturesCheck signatures(final PluginsClassLoader loader) {
		final var check = new PluginSignaturesCheck();
		check.loader = () -> loader;
		return check;
	}

	@Test
	void signatures() {
		final var r = signatures(loader(Map.of("plugin-a", signature(Status.VERIFIED), "plugin-b",
				signature(Status.SIGNED), "plugin-c", signature(Status.UNSIGNED), "plugin-d",
				signature(Status.UNSIGNED)))).evaluate(ctx(null));
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(0.375, r.ratio());
		Assertions.assertEquals(Map.of("verified", 1, "signed", 1, "unsigned", 2, "invalid", 0), r.details());
		Assertions.assertEquals(List.of("plugin-b", "plugin-c", "plugin-d"), r.items());
	}

	@Test
	void signaturesAllVerified() {
		Assertions.assertEquals(PASS,
				signatures(loader(Map.of("plugin-a", signature(Status.VERIFIED)))).evaluate(ctx(null)).status());
	}

	@Test
	void signaturesInvalid() {
		final var r = signatures(loader(Map.of("plugin-a", signature(Status.VERIFIED), "plugin-b",
				signature(Status.INVALID)))).evaluate(ctx(null));
		Assertions.assertEquals(FAIL, r.status());
		Assertions.assertEquals(0d, r.ratio());
		Assertions.assertEquals(List.of("plugin-b"), r.items());
	}

	@Test
	void signaturesNone() {
		Assertions.assertEquals(NA, signatures(loader(Map.of())).evaluate(ctx(null)).status());
		Assertions.assertEquals(UNKNOWN, signatures(null).evaluate(ctx(null)).status());
		// Tests run outside the plugin class loader
		Assertions.assertEquals(UNKNOWN, signatures.evaluate(ctx(null)).status());
	}

	private SignatureRequiredCheck required(final PluginsClassLoader loader) {
		final var check = new SignatureRequiredCheck();
		check.loader = () -> loader;
		return check;
	}

	@Test
	void signatureRequired() throws IOException {
		final var loader = loader(Map.of());
		Assertions.assertEquals(FAIL, required(loader).evaluate(ctx(null)).status());
		System.setProperty(PluginsClassLoader.SIGNATURE_REQUIRED_PROPERTY, "true");
		final var missing = required(loader).evaluate(ctx(null));
		Assertions.assertEquals(FAIL, missing.status());
		Assertions.assertEquals(Map.of("required", true, "truststore", false), missing.details());
		Files.writeString(home.resolve(PluginsClassLoader.SIGNATURE_TRUSTSTORE_FILE), "store");
		Assertions.assertEquals(PASS, required(loader).evaluate(ctx(null)).status());
		System.setProperty(PluginsClassLoader.SIGNATURE_TRUSTSTORE_PROPERTY, home.resolve("other.p12").toString());
		Assertions.assertEquals(FAIL, required(loader).evaluate(ctx(null)).status());
		Files.writeString(home.resolve("other.p12"), "store");
		Assertions.assertEquals(PASS, required(loader).evaluate(ctx(null)).status());
		System.setProperty(PluginsClassLoader.SIGNATURE_REQUIRED_PROPERTY, "false");
		Assertions.assertEquals(FAIL, required(loader).evaluate(ctx(null)).status());
		Assertions.assertEquals(UNKNOWN, required(null).evaluate(ctx(null)).status());
		Assertions.assertEquals(UNKNOWN, required.evaluate(ctx(null)).status());
	}

	private void plugin(final String artifact, final String version) {
		final var plugin = new SystemPlugin();
		plugin.setArtifact(artifact);
		plugin.setKey("service:" + artifact);
		plugin.setVersion(version);
		plugin.setType("SERVICE");
		em.persist(plugin);
	}

	private Artifact artifact(final String version) {
		final var artifact = Mockito.mock(Artifact.class);
		Mockito.when(artifact.getVersion()).thenReturn(version);
		return artifact;
	}

	private PluginUpdatesCheck updates(final RepositoryManager manager) {
		final var check = new PluginUpdatesCheck();
		applicationContext.getAutowireCapableBeanFactory().autowireBean(check);
		final var other = Mockito.mock(RepositoryManager.class);
		Mockito.when(other.getId()).thenReturn("nexus");
		check.setManagers(manager == null ? List.of(other) : List.of(other, manager));
		return check;
	}

	private RepositoryManager central(final Map<String, Artifact> versions) throws IOException {
		final var manager = Mockito.mock(RepositoryManager.class);
		Mockito.when(manager.getId()).thenReturn("central");
		Mockito.when(manager.getLastPluginVersions()).thenReturn(versions);
		return manager;
	}

	@Test
	void updates() throws IOException {
		plugin("plugin-a", "1.0.0");
		plugin("plugin-b", "2.0.0");
		plugin("plugin-c", "1.0.0");
		plugin(null, "1.0.0");
		final var r = updates(central(Map.of("plugin-a", artifact("2.0.0"), "plugin-b", artifact("2.0.0"))))
				.evaluate(ctx(null));
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(3d / 4, r.ratio(), 1e-9);
		Assertions.assertEquals(List.of("plugin-a"), r.items());
	}

	@Test
	void updatesTimeout() throws IOException {
		plugin("plugin-a", "1.0.0");
		final var manager = Mockito.mock(RepositoryManager.class);
		Mockito.when(manager.getId()).thenReturn("central");
		Mockito.when(manager.getLastPluginVersions()).thenAnswer(i -> {
			Thread.sleep(2000);
			return Map.of();
		});
		final var check = updates(manager);
		check.timeout = Duration.ofMillis(100);
		final var start = System.currentTimeMillis();
		Assertions.assertEquals(UNKNOWN, check.evaluate(ctx(null)).status());
		Assertions.assertTrue(System.currentTimeMillis() - start < 1500);
	}

	@Test
	void updatesError() throws IOException {
		plugin("plugin-a", "1.0.0");
		final var failing = Mockito.mock(RepositoryManager.class);
		Mockito.when(failing.getId()).thenReturn("central");
		Mockito.when(failing.getLastPluginVersions()).thenThrow(new IOException("offline"));
		Assertions.assertEquals(UNKNOWN, updates(failing).evaluate(ctx(null)).status());
		// Unreachable repository: empty index
		Assertions.assertEquals(UNKNOWN, updates(central(Map.of())).evaluate(ctx(null)).status());
		// No central repository
		Assertions.assertEquals(UNKNOWN, updates(null).evaluate(ctx(null)).status());
	}

	@Test
	void updatesInterrupted() throws IOException, InterruptedException {
		plugin("plugin-a", "1.0.0");
		final var manager = Mockito.mock(RepositoryManager.class);
		Mockito.when(manager.getId()).thenReturn("central");
		Mockito.when(manager.getLastPluginVersions()).thenAnswer(i -> {
			Thread.sleep(2000);
			return Map.of("plugin-a", artifact("2.0.0"));
		});
		final var check = updates(manager);
		final var context = ctx(null);
		final var main = Thread.currentThread();
		final var interrupter = new Thread(() -> {
			try {
				Thread.sleep(300);
			} catch (final InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			main.interrupt();
		});
		interrupter.start();
		try {
			Assertions.assertEquals(UNKNOWN, check.evaluate(context).status());
			Assertions.assertTrue(Thread.currentThread().isInterrupted());
		} finally {
			Thread.interrupted();
			interrupter.join();
			Thread.interrupted();
		}
	}

	@Test
	void updatesNone() throws IOException {
		Assertions.assertEquals(NA, updates(central(Map.of("plugin-a", artifact("2.0.0")))).evaluate(ctx(null)).status());
	}

	private ContainerRootCheck root(final String user) {
		final var check = new ContainerRootCheck();
		check.user = () -> user;
		return check;
	}

	@Test
	void root() {
		final var api = root("root").evaluate(ctx(null));
		Assertions.assertEquals(FAIL, api.status());
		Assertions.assertEquals(List.of("api"), api.items());
		final var ui = root("ligoj").evaluate(ctx("root=true"));
		Assertions.assertEquals(FAIL, ui.status());
		Assertions.assertEquals(List.of("ui"), ui.items());
		Assertions.assertEquals(List.of("api", "ui"), root("root").evaluate(ctx("root=true")).items());
		Assertions.assertEquals(PASS, root("ligoj").evaluate(ctx(null)).status());
		Assertions.assertEquals(PASS, root("ligoj").evaluate(ctx("root=false")).status());
		Assertions.assertNotNull(new ContainerRootCheck().user.get());
	}
}
