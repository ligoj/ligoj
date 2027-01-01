/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.plugin;

import jakarta.persistence.EntityManager;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.RegExUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.cxf.jaxrs.ext.multipart.Multipart;
import org.ligoj.app.dao.system.SystemPluginRepository;
import org.ligoj.app.resource.plugin.repository.Artifact;
import org.ligoj.app.resource.plugin.repository.EmptyRepositoryManager;
import org.ligoj.app.resource.plugin.repository.RepositoryManager;
import org.ligoj.bootstrap.core.INamableBean;
import org.ligoj.bootstrap.core.NamedBean;
import org.ligoj.bootstrap.core.dao.csv.CsvForJpa;
import org.ligoj.bootstrap.core.model.AbstractBusinessEntity;
import org.ligoj.bootstrap.core.model.AbstractStringKeyEntity;
import org.ligoj.bootstrap.core.plugin.FeaturePlugin;
import org.ligoj.bootstrap.core.plugin.PluginListener;
import org.ligoj.bootstrap.core.resource.BusinessException;
import org.ligoj.bootstrap.core.plugin.PluginVo;
import org.ligoj.bootstrap.core.plugin.PluginsClassLoader;
import org.ligoj.bootstrap.core.resource.TechnicalException;
import org.ligoj.bootstrap.core.validation.ValidationJsonException;
import org.ligoj.bootstrap.model.system.SystemAuthorization;
import org.ligoj.bootstrap.model.system.SystemPlugin;
import org.ligoj.bootstrap.model.system.SystemUser;
import org.ligoj.bootstrap.resource.system.configuration.ConfigurationResource;
import org.ligoj.bootstrap.resource.system.session.ISessionSettingsProvider;
import org.ligoj.bootstrap.resource.system.session.SessionSettings;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.context.restart.RestartEndpoint;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Persistable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.ClassUtils;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.module.ModuleDescriptor;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.regex.Pattern;
import java.util.*;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Manage plugin life-cycle.
 *
 * @see <a href="https://repository.sonatype.org/nexus-indexer-lucene-plugin/default/docs/path__lucene_search.html">OSS
 * lucene_search</a>
 */
@Path("/system/plugin")
@Slf4j
@Component
@Transactional
@Produces(MediaType.APPLICATION_JSON)
public class SystemPluginResource implements ISessionSettingsProvider {

	private static final String REPO_CENTRAL = "central";

	/**
	 * Property identifying an array of plugins to ignore.
	 */
	private static final String PLUGIN_IGNORE = "ligoj.plugin.ignore";

	/**
	 * Configuration key for plugins auto install flag.
	 */
	private static final String PLUGIN_INSTALL = "ligoj.plugin.install";

	/**
	 * Configuration key for plugins auto install flag with javadoc.
	 */
	private static final String PLUGIN_INSTALL_JAVADOC = "ligoj.plugin.install.javadoc";

	/**
	 * Configuration key for plugins auto update flag.
	 */
	private static final String PLUGIN_UPDATE = "ligoj.plugin.update";

	/**
	 * Configuration key for default plugins repository.
	 */
	private static final String PLUGIN_REPOSITORY = "ligoj.plugin.repository";

	/**
	 * Configuration key for plugins default Maven GroupId.
	 */
	private static final String PLUGIN_GROUP_ID = "ligoj.plugin.groupId";

	/**
	 * Default Maven GroupId for plugin.
	 */
	private static final String DEFAULT_PLUGIN_GROUP_ID = "org.ligoj.plugin";

	private static final RepositoryManager EMPTY_REPOSITORY = new EmptyRepositoryManager();

	@Autowired
	private SystemPluginRepository repository;

	/**
	 * Injected CSV bean mapper for JPA shared with child classes.
	 */
	@Autowired
	protected CsvForJpa csvForJpa;

	/**
	 * Injected entity manager shared with child classes.
	 */
	@Autowired
	protected EntityManager em;

	@Autowired
	private RestartEndpoint restartEndpoint;

	/**
	 * Injected Spring context
	 */
	@Autowired
	protected ApplicationContext context;

	@Autowired
	private ConfigurationResource configuration;

	/**
	 * Return all plugins with details from a given repository.
	 *
	 * @param repository The repository identifier to query.
	 * @return All plugins with details.
	 * @throws IOException When the last version index file cannot be retrieved.
	 */
	@GET
	public List<PluginVo> findAll(@QueryParam("repository") @DefaultValue(REPO_CENTRAL) final String repository)
			throws IOException {
		// Get the available plugins
		Map<String, Artifact> lastVersion = Collections.emptyMap();
		try {
			lastVersion = getLastPluginVersions(repository);
		} catch (IOException ioe) {
			log.warn("Unable to get latest version from repository {}", repository, ioe);
		}
		if (lastVersion.isEmpty()) {
			log.warn("Unable to get latest version from repository {}", repository);
		}
		final var enabledFeatures = context.getBeansOfType(FeaturePlugin.class);
		final var lastVersionF = lastVersion;

		// Disabled plugins: renamed jar, not loaded at the next restart, configuration kept
		final var disabled = getDisabledPlugins();
		// Installed plugins: jar in the plugins directory, loaded or not (enabled back, just installed...)
		final var installed = getPluginClassLoader().getInstalledPlugins();

		// Get the enabled plugin features
		final var enabled = this.repository.findAll().stream()
				.map(p -> toVo(lastVersionF, p,
						enabledFeatures.values().stream().filter(f -> p.getKey().equals(f.getKey())).findFirst()
								.orElse(null), disabled, installed))
				.filter(Objects::nonNull)
				.collect(Collectors.toMap(p -> p.getPlugin().getArtifact(), Function.identity()));

		// Add the disabled plugins never installed: staged jar, disabled before any restart
		disabled.forEach((id, file) -> enabled.computeIfAbsent(id, k -> {
			final var plugin = new SystemPlugin();
			plugin.setArtifact(k);
			plugin.setKey("?:" + Arrays.stream(k.split("-")).skip(1).collect(Collectors.joining("-")));
			final var p = newVo();
			p.setId(k);
			p.setName(k);
			p.setPlugin(plugin);
			p.setLatestLocalVersion(toTrimmedVersion(Strings.CS.removeEnd(file, ".jar")));
			markState(p, false, true);
			return p;
		}));

		// Add pending installation: available but not yet enabled plugins
		installed.forEach((id, v) -> {
			enabled.computeIfPresent(id, (_, p) -> {
				// Check if it's an update
				if (!toTrimmedVersion(v).equals(p.getPlugin().getVersion())) {
					// Corresponds to a different version
					p.setLatestLocalVersion(toTrimmedVersion(v));
				}
				// A not loaded plugin has no location: nothing to delete
				p.setDeleted(p.getLocation() != null && isDeleted(p));
				return p;
			});

			// Add new plugins
			enabled.computeIfAbsent(id, k -> {
				final var plugin = new SystemPlugin();
				plugin.setArtifact(k);
				plugin.setKey("?:" + Arrays.stream(k.split("-")).skip(1).collect(Collectors.joining("-")));

				final var p = new PluginVo();
				p.setId(k);
				p.setName(k);
				p.setPlugin(plugin);
				p.setLatestLocalVersion(toTrimmedVersion(v));
				return p;
			});
		});

		// Add the code signature states computed at startup by the plugins class-loader
		final var signatures = getPluginClassLoader().getSignatures();
		enabled.forEach((artifact, vo) -> vo.setSignature(signatures.get(artifact)));

		//
		return enabled.values().stream().sorted(Comparator.comparing(NamedBean::getId)).toList();
	}

	/**
	 * Indicate the plugin is deleted or not.
	 *
	 * @param plugin The plugin to check.
	 * @return <code>true</code> when the plugin is deleted locally from the FS.
	 */
	protected boolean isDeleted(final PluginVo plugin) {
		// A plugin embedded in the application (nested jar, classes) has no file to delete
		return !isEmbeddedLocation(plugin.getLocation()) && !new File(plugin.getLocation()).exists();
	}

	/**
	 * Indicate the location is inside the application itself: a jar nested in the WAR ({@code nested:} protocol of
	 * Spring Boot, or any {@code !/} jar entry), its own classes, or the same content of an unpacked WAR running on a
	 * flat classpath ({@code /WEB-INF/} path).
	 *
	 * @param location The code source location of the plugin.
	 * @return <code>true</code> when the plugin is loaded from the application, not from a plain file.
	 */
	static boolean isEmbeddedLocation(final String location) {
		return location != null && (location.startsWith("nested:") || location.contains("!/") || location.contains("/WEB-INF/"));
	}

	/**
	 * Location of the code source of the given plugin, as exposed to the UI.
	 *
	 * @param feature The loaded plugin.
	 * @return The location, a file path for a plugin of the plugins directory.
	 */
	protected String getLocation(final FeaturePlugin feature) {
		return getPluginLocation(feature).getPath();
	}

	/**
	 * Indicate the plugin is embedded in the application: loaded from the WAR, without any jar of this artifact in
	 * the plugins directory. Such a plugin cannot be disabled or deleted from the plugins directory.
	 *
	 * @param artifact The plugin artifact.
	 * @return <code>true</code> when the loaded plugin of this artifact is embedded in the application.
	 */
	protected boolean isEmbedded(final String artifact) throws IOException {
		final var installed = getPluginClassLoader().getInstalledPlugins();
		if (installed.containsKey(artifact)) {
			return false;
		}
		return repository.findAll().stream().filter(p -> artifact.equals(p.getArtifact())).findFirst()
				.flatMap(p -> context.getBeansOfType(FeaturePlugin.class).values().stream()
						.filter(f -> p.getKey().equals(f.getKey())).findFirst())
				.map(f -> isEmbeddedLocation(getLocation(f))).orElse(false);
	}

	/**
	 * Suffix appended to the jar file name of a disabled plugin. The plugins class-loader only loads
	 * <code>*.jar</code> files, so a disabled plugin is not loaded at all at the next restart, while its file stays
	 * in place for a later enabling.
	 */
	public static final String DISABLED_SUFFIX = ".disabled";

	/**
	 * Versioned jar file name pattern of an artifact: <code>&lt;artifact&gt;-&lt;version&gt;[-javadoc].jar</code>.
	 * The version must start with a digit, so <code>plugin-iam</code> does not match <code>plugin-iam-node-1.0.0.jar</code>.
	 */
	private static final String JAR_FILE_PATTERN = "-\\d[\\w.-]*\\.jar";

	/**
	 * Disable a plugin: its jar files (and javadoc) are renamed with the {@link #DISABLED_SUFFIX} suffix, so they are
	 * not loaded at the next restart. The plugin configuration (nodes, subscriptions, parameters) is kept, and the
	 * plugin stays loaded until the restart, as for an installation or a removal.
	 *
	 * @param artifact The plugin artifact identifier, such as <code>plugin-build-jenkins</code>.
	 * @throws IOException When the files cannot be renamed.
	 * @throws BusinessException When no jar of this artifact is in the plugins directory.
	 */
	@PUT
	@Path("{artifact:[\\w-]+}/disable")
	public void disable(@PathParam("artifact") final String artifact) throws IOException {
		setEnabled(artifact, false);
	}

	/**
	 * Enable a previously disabled plugin: its jar files get back their <code>.jar</code> name, so they are loaded at
	 * the next restart.
	 *
	 * @param artifact The plugin artifact identifier, such as <code>plugin-build-jenkins</code>.
	 * @throws IOException When the files cannot be renamed.
	 */
	@PUT
	@Path("{artifact:[\\w-]+}/enable")
	public void enable(@PathParam("artifact") final String artifact) throws IOException {
		setEnabled(artifact, true);
	}

	private void setEnabled(final String artifact, final boolean enabled) throws IOException {
		final var pattern = Pattern.compile("^" + Pattern.quote(artifact) + JAR_FILE_PATTERN
				+ (enabled ? Pattern.quote(DISABLED_SUFFIX) : "") + "$");
		final var classLoader = getPluginClassLoader();
		if (classLoader == null) {
			throw new IllegalStateException("plugins class-loader is not available, plugins cannot be enabled or disabled");
		}
		final List<java.nio.file.Path> files;
		try (var list = Files.list(classLoader.getPluginDirectory())) {
			files = list.filter(p -> pattern.matcher(p.getFileName().toString()).matches()).toList();
		}
		if (files.isEmpty()) {
			if (isEmbedded(artifact)) {
				// Shipped inside the application: only a newer jar in the plugins directory can override it
				throw new BusinessException("plugin-embedded", artifact, enabled ? "enable" : "disable");
			}
			// No jar of this artifact in the plugins directory: nothing to rename. Typically a plugin loaded from
			// elsewhere in the class-path (development), or an already enabled/disabled one.
			throw new BusinessException("plugin-jar-not-found", artifact, enabled ? "enable" : "disable");
		}
		for (final var file : files) {
			final var name = file.getFileName().toString();
			final var target = enabled ? Strings.CS.removeEnd(name, DISABLED_SUFFIX) : name + DISABLED_SUFFIX;
			Files.move(file, file.resolveSibling(target), StandardCopyOption.REPLACE_EXISTING);
		}
		log.info("Plugin {} has been {} ({} file(s)), restart is required", artifact, enabled ? "enabled" : "disabled",
				files.size());
	}

	/**
	 * Return the disabled plugins: artifact to the jar file name (without the {@link #DISABLED_SUFFIX} suffix, the
	 * greatest one when several versions are disabled).
	 *
	 * @return The disabled plugins. Never <code>null</code>.
	 * @throws IOException When the plugins directory cannot be listed.
	 */
	protected Map<String, String> getDisabledPlugins() throws IOException {
		final var classLoader = getPluginClassLoader();
		final var directory = classLoader == null ? null : classLoader.getPluginDirectory();
		if (directory == null || !Files.isDirectory(directory)) {
			// Not started through the plugins class-loader (safe mode, tests): nothing can be disabled
			return Collections.emptyMap();
		}
		try (var list = Files.list(directory)) {
			return list.map(p -> p.getFileName().toString())
					.filter(n -> n.endsWith(".jar" + DISABLED_SUFFIX) && !n.endsWith("-javadoc.jar" + DISABLED_SUFFIX))
					.map(n -> Strings.CS.removeEnd(n, DISABLED_SUFFIX))
					.collect(Collectors.toMap(SystemPluginResource::toArtifact, Function.identity(),
							BinaryOperator.maxBy(Comparator.comparing(SystemPluginResource::toVersion))));
		}
	}

	/**
	 * Extract the artifact from a versioned jar file name.
	 */
	private static String toArtifact(final String jarName) {
		final var matcher = PluginsClassLoader.VERSION_PATTERN.matcher(jarName);
		return matcher.find() ? jarName.substring(0, matcher.start()) : Strings.CS.removeEnd(jarName, ".jar");
	}

	/**
	 * Extract the comparable version from a versioned jar file name, the lowest one without version.
	 */
	private static ModuleDescriptor.Version toVersion(final String jarName) {
		final var matcher = PluginsClassLoader.VERSION_PATTERN.matcher(jarName);
		return ModuleDescriptor.Version.parse(matcher.find() ? matcher.group(2) : "0");
	}

	/**
	 * New VO from the plugin listener when available (Ligoj type), otherwise a plain one.
	 */
	private PluginVo newVo() {
		return context.getBeansOfType(PluginListener.class).values().stream().findFirst().map(PluginListener::toVo)
				.orElse(PluginVo::new).get();
	}

	/**
	 * Set the class-path state of the plugin when the VO supports it.
	 */
	private void markState(final PluginVo vo, final boolean loaded, final boolean disabled) {
		if (vo instanceof LigojPluginVo lvo) {
			lvo.setLoaded(loaded);
			lvo.setDisabled(disabled);
		}
	}

	/**
	 * Convert an extended version to a trim one. Example:
	 * <ul>
	 * <li><code>plugin-sample-Z0000001Z0000002Z0000003Z0000004</code> will be <code>1.2.3.4</code></li>
	 * <li><code>plugin-sample-Z0000001Z0000002Z0000003Z0000000</code> will be <code>1.2.3</code></li>
	 * <li><code>plugin-sample-Z0000001Z0000002Z0000003SNAPSHOT</code> will be <code>1.2.3-SNAPSHOT</code></li>
	 * <li><code>plugin-sample-1.2.3.4</code> will be <code>1.2.3.4</code></li>
	 * <li><code>1.2.3.4</code> will be <code>1.2.3.4</code></li>
	 * <li><code>1.2.3.4</code> will be <code>1.2.3.4</code></li>
	 * <li><code>1.2.3.0</code> will be <code>1.2.3</code></li>
	 * <li><code>0.1.2.3</code> will be <code>0.1.2.3</code></li>
	 * </ul>
	 *
	 * @param extendedVersion The extended version. Trim version is also accepted.
	 * @return Trim version.
	 */
	protected String toTrimmedVersion(final String extendedVersion) {
		var trim = Arrays.stream(StringUtils.split(extendedVersion, "-Z.")).dropWhile(s -> !s.matches("^(Z?\\d+.*)"))
				.map(s -> StringUtils.defaultIfBlank(RegExUtils.replaceFirst(s, "^0+(?=\\d)", ""), "0"))
				.collect(Collectors.joining(".")).replace(".SNAPSHOT", "-SNAPSHOT")
				.replaceFirst("([^-])SNAPSHOT", "$1-SNAPSHOT");
		if (trim.endsWith(".0") && StringUtils.countMatches(trim, '.') > 2) {
			trim = Strings.CS.removeEnd(trim, ".0");
		}
		return trim;
	}

	/**
	 * Build the VO of a persisted plugin. A plugin without feature bean (not loaded) is still listed when its jar is
	 * disabled, or installed in the plugins directory (enabled back, or updated, waiting for a restart): its identity
	 * and node data are kept, and {@code loaded} is <code>false</code>. Otherwise it is an orphan, not listed.
	 */
	private PluginVo toVo(final Map<String, Artifact> lastVersion, final SystemPlugin p, final FeaturePlugin feature,
			final Map<String, String> disabled, final Map<String, String> installed) {
		final var isDisabled = disabled.containsKey(p.getArtifact());
		if (feature == null && !isDisabled && !installed.containsKey(p.getArtifact())) {
			// plugin is no more available or in fail-safe mode
			return null;
		}

		final var extension = context.getBeansOfType(PluginListener.class).values().stream().findFirst();
		final var vo = extension.map(PluginListener::toVo).orElse(PluginVo::new).get();
		vo.setId(p.getKey());
		vo.setPlugin(p);
		markState(vo, feature != null, isDisabled);
		if (feature == null) {
			// Not loaded (disabled, or enabled back and waiting for a restart): only the persisted data are known
			vo.setName(p.getArtifact());
		} else {
			// plugin implementation is available
			vo.setName(Strings.CS.removeStart(feature.getName(), "Ligoj - Plugin "));
			vo.setLocation(getLocation(feature));
			vo.setVendor(feature.getVendor());
			// Loaded from the application itself (WAR) and not overridden by a jar of the plugins directory
			if (vo instanceof LigojPluginVo lvo) {
				lvo.setEmbedded(isEmbeddedLocation(vo.getLocation()) && !installed.containsKey(p.getArtifact()));
			}
		}

		// Expose the resolve newer version
		vo.setNewVersion(Optional
				.ofNullable(lastVersion.get(p.getArtifact())).map(Artifact::getVersion).filter(v -> PluginsClassLoader
						.toExtendedVersion(v).compareTo(PluginsClassLoader.toExtendedVersion(p.getVersion())) > 0)
				.orElse(null));

		extension.ifPresent(e -> e.fillVo(p, feature, vo));
		return vo;
	}

	/**
	 * Search plugins in repository which can be installed.
	 *
	 * @param query      The optional searched term.
	 * @param repository The repository identifier to query.
	 * @return All plugins artifacts name.
	 * @throws IOException When the last version index file cannot be retrieved.
	 */
	@GET
	@Path("search")
	public List<Artifact> search(@QueryParam("q") @DefaultValue("") final String query,
			@QueryParam("repository") @DefaultValue(REPO_CENTRAL) final String repository) throws IOException {
		return getLastPluginVersions(repository).values().stream().filter(a -> a.getArtifact().contains(query))
				.toList();
	}

	/**
	 * Return the {@link RepositoryManager} with the given identifier.
	 *
	 * @param repository The repository identifier.
	 * @return The {@link RepositoryManager} with the given identifier or {@link #EMPTY_REPOSITORY}
	 */
	protected RepositoryManager getRepositoryManager(final String repository) {
		return context.getBeansOfType(RepositoryManager.class).values().stream()
				.filter(r -> r.getId().equals(repository)).findFirst().orElse(EMPTY_REPOSITORY);
	}

	/**
	 * Request a restart of the current application context in a separated thread.
	 */
	@PUT
	@Path("restart")
	public void restart() {
		final var restartThread = new Thread(() -> restartEndpoint.restart(), "Restart"); // NOPMD
		restartThread.setDaemon(false);
		restartThread.start();
	}

	/**
	 * Request a reset of plugin cache meta-data
	 *
	 * @param repository The repository identifier to reset.
	 */
	@PUT
	@Path("cache")
	public void invalidateLastPluginVersions(
			@QueryParam("repository") @DefaultValue(REPO_CENTRAL) final String repository) {
		getRepositoryManager(repository).invalidateLastPluginVersions();
	}

	/**
	 * Remove all versions the specified plugin and the related (by name) plugins.
	 *
	 * @param artifact The Maven artifact identifier and also corresponding to the plugin simple name.
	 * @throws IOException When the file cannot be read or deleted from the file system.
	 */
	@DELETE
	@Path("{artifact:[\\w-]+}")
	public void delete(@PathParam("artifact") final String artifact) throws IOException {
		if (isEmbedded(artifact)) {
			// Shipped inside the application: nothing to delete from the plugins directory
			throw new BusinessException("plugin-embedded", artifact, "delete");
		}
		removeFilter(artifact, "(-.*)?");
		log.info("Plugin {} has been deleted, restart is required", artifact);
	}

	/**
	 * Remove the specific version of a plugin.
	 *
	 * @param artifact The Maven artifact identifier and also corresponding to the plugin simple name.
	 * @param version  The specific version.
	 * @throws IOException When the file cannot be read or deleted from the file system.
	 */
	@DELETE
	@Path("{artifact:[\\w-]+}/{version:[\\w\\.-]+}")
	public void delete(@PathParam("artifact") final String artifact, @PathParam("version") final String version)
			throws IOException {
		removeFilter(artifact, "-" + version.replace(".", "\\."));
		log.info("Plugin {} v{} has been deleted, restart is required", artifact, version);
	}

	private void removeFilter(final String artifact, final String filter) throws IOException {
		try (var list = Files.list(getPluginClassLoader().getPluginDirectory())) {
			list.filter(p -> p.getFileName().toString().matches("^" + artifact + filter + "\\.jar$"))
					.forEach(p -> p.toFile().delete());
		}
	}

	/**
	 * Upload a file of entries to create or update users. The whole entry is replaced.
	 *
	 * @param input    The Maven artifact file.
	 * @param pluginId The Maven <code>artifactId</code>.
	 * @param version  The Maven <code>version</code>.
	 */
	@PUT
	@Consumes(MediaType.MULTIPART_FORM_DATA)
	@Path("upload")
	public void upload(@Multipart("plugin-file") final InputStream input,
			@Multipart("plugin-id") final String pluginId,
			@Multipart("plugin-version") final String version) {
		install(input, getPluginGroupId(), pluginId, version, "(local)", true, false);
	}

	/**
	 * Install or update to the last available version of given plugin from the remote server.
	 *
	 * @param artifact   The Maven artifact identifier and also corresponding to the plugin simple name.
	 * @param repository The repository identifier to query.
	 * @param javadoc    When true, the Javadoc is also installed and will contribute to OpenAPI documentation.
	 * @throws IOException When install failed.
	 */
	@POST
	@Path("{artifact:[\\w-]+}")
	public void install(@PathParam("artifact") final String artifact,
			@QueryParam("repository") @DefaultValue(REPO_CENTRAL) final String repository,
			@QueryParam("javadoc") @DefaultValue("true") final boolean javadoc) throws IOException {
		final var resultItem = getLastPluginVersions(repository).get(artifact);
		if (resultItem == null) {
			// plugin not found, or not the last version
			throw new ValidationJsonException("artifact",
					String.format("No latest version on repository %s", repository));
		}
		install(artifact, resultItem.getVersion(), repository, javadoc);
	}

	String[] getBeanNamesWithPath() {
		return context.getBeanNamesForAnnotation(Path.class);
	}

	String getClassLocation(final Class<?> clazz) {
		return clazz.getProtectionDomain().getCodeSource().getLocation().getFile();
	}

	String getVersion(final Class<?> clazz) {
		return clazz.getPackage().getImplementationVersion();
	}


	/**
	 * Install or update all javadoc plugin.
	 *
	 * @param repository The repository identifier to query.
	 * @return A map containing statistics.
	 * @throws IOException When install failed.
	 */
	@POST
	@Path("javadoc/install")
	public Map<String, Object> installJavadoc(@QueryParam("repository") @DefaultValue(REPO_CENTRAL) final String repository) throws IOException {
		final var ignoredFeatures = Set.of("feature:iam:empty", "feature:welcome:data-rbac");

		final var plugins = findAll(repository);
		final var response = new HashMap<String, Object>();
		var counter = 0;
		for (final var plugin : plugins) {
			log.info("Filtering plugin for javadoc '{}': {}", plugin.getId(), plugin);
			if (plugin.getLocation() != null && plugin.getLocation().endsWith(".jar") && !ignoredFeatures.contains(plugin.getId())) {
				// Packaged jar and not ignored feature
				install(null, getPluginGroupId(), plugin.getPlugin().getArtifact(), plugin.getPlugin().getVersion(), repository, false, true);
			} else {
				log.info("Ignored plugin '{}'", plugin.getId());
			}
			counter++;
		}

		// Add built-in jar
		final var jarArtifacts = new HashMap<String, Map<String, String>>();
		final var packageToGroupId = Map.of("org.ligoj.bootstrap", "org.ligoj.bootstrap", "org.ligoj.app.resource", "org.ligoj.api");
		Arrays.stream(getBeanNamesWithPath())
				.map(context::getBean)
				.map(Object::getClass)
				.map(ClassUtils::getUserClass)
				.distinct()
				.filter(c -> packageToGroupId.keySet().stream().anyMatch(b -> c.getPackageName().startsWith(b)))
				.filter(c -> getClassLocation(c).endsWith(".jar") || getClassLocation(c).endsWith(".jar!/"))
				.forEach(c -> {
					final var version = getVersion(c);
					log.debug("Filtering dependency for javadoc '{}', version '{}'", c, version);
					if (version != null) {
						final var groupId = packageToGroupId.entrySet().stream().filter(e -> c.getPackageName().startsWith(e.getKey())).findFirst().get().getValue();
						jarArtifacts.put(getClassLocation(c), Map.of("groupId", groupId, "version", version));
					}
				});

		for (final var jarArtifact : jarArtifacts.entrySet()) {
			final var artifact = jarArtifact.getValue();
			final var version = artifact.get("version");
			final var parts = StringUtils.split(StringUtils.splitByWholeSeparator(jarArtifact.getKey(), ".jar")[0], "/\\");
			final var groupId = artifact.get("groupId");
			final var artifactId = parts[parts.length - 1].split("-" + version)[0];
			log.info("Installing javadoc based on file {}, version={}, artifact={}", jarArtifact.getKey(), version, artifactId);
			install(null, groupId, artifactId, version, repository, false, true);
			counter++;
		}

		response.put("updated", counter);
		return response;
	}

	/**
	 * Install the specific version of given plugin from the remote server. The previous version is not deleted. The
	 * downloaded version will be used only if it is a most recent version than the locally ones.
	 *
	 * @param artifact   The Maven artifact identifier and also corresponding to the plugin simple name.
	 * @param version    The version to install.
	 * @param javadoc    When true, the Javadoc is also installed and will contribute to OpenAPI documentation.
	 * @param repository The repository identifier to query.
	 */
	@POST
	@Path("{artifact:[\\w-]+}/{version:[\\w\\.-]+}")
	public void install(@PathParam("artifact") final String artifact, @PathParam("version") final String version,
			@QueryParam("repository") @DefaultValue(REPO_CENTRAL) final String repository,
			@QueryParam("javadoc") @DefaultValue("true") final boolean javadoc) {
		install(null, getPluginGroupId(), artifact, version, repository, true, javadoc);
	}

	private String getPluginGroupId() {
		return configuration.get(PLUGIN_GROUP_ID, DEFAULT_PLUGIN_GROUP_ID);
	}

	void install(final InputStream input, final String groupId, final String artifact, final String version,
			final String repository, final boolean installPlugin, final boolean installJavadoc) {
		final var classLoader = getPluginClassLoader();
		if (installPlugin) {
			final var target = classLoader.getPluginDirectory().resolve(artifact + "-" + version + ".jar");
			log.info("Download plugin {}:{} v{} from {}", groupId, artifact, version, repository);
			try {
				// Get the right input
				final var input2 = input == null
						? getRepositoryManager(repository).getArtifactInputStream(groupId, artifact, version, null)
						: input;
				// Download and copy the file, note the previous version is not removed
				Files.copy(input2, target, StandardCopyOption.REPLACE_EXISTING);
			} catch (final Exception ioe) {
				// Installation failed, either download, either FS error
				log.info("Unable to install plugin {}:{} v{} from {}", groupId, artifact, version, repository, ioe);
				throw new ValidationJsonException("artifact", "cannot-be-installed", "id", artifact);
			}
			checkApiCompatibility(target, artifact, version);
			log.info("Plugin {}:{} v{} has been installed in {}, restart is required", groupId, artifact, version, target);
		}
		if (installJavadoc && input == null) {
			log.info("Download Javadoc {}:{} v{} from {}", groupId, artifact, version, repository);
			try {
				final var javadocInput = getRepositoryManager(repository).getArtifactInputStream(groupId, artifact, version, "javadoc");
				final var javadocTarget = classLoader.getPluginDirectory().resolve(artifact + "-" + version + "-javadoc.jar");
				Files.copy(javadocInput, javadocTarget, StandardCopyOption.REPLACE_EXISTING);
				log.info("Javadoc {}:{} v{} has been installed in {}, restart is required", groupId, artifact, version, javadocTarget);
			} catch (IOException ioe) {
				log.warn("Unable to install Javadoc {}:{} v{} from {}, non-blocking error", groupId, artifact, version, repository, ioe);
			}
		}
	}

	/**
	 * Refuse a plugin built for a newer plugin-api major than this instance: it would break the API at the next
	 * restart. Plugins without Maven metadata, or built for an older or the same major, are accepted.
	 *
	 * @param jar      The downloaded plugin file, deleted when refused.
	 * @param artifact The plugin artifact, for the error and the log.
	 * @param version  The plugin version, for the log.
	 */
	void checkApiCompatibility(final java.nio.file.Path jar, final String artifact, final String version) {
		final var required = getRequiredApiMajor(jar);
		final var actual = getApiMajor();
		if (required != null && actual > 0 && required > actual) {
			log.error("Plugin {} v{} requires plugin-api {}.x but this instance runs plugin-api {}.x, installation refused",
					artifact, version, required, actual);
			try {
				Files.deleteIfExists(jar);
			} catch (final IOException e) {
				log.warn("Unable to delete the refused plugin {}", jar, e);
			}
			throw new ValidationJsonException("artifact", "incompatible-api", "id", artifact, "required", required, "actual", actual);
		}
	}

	/**
	 * The plugin-api major version of this instance, read from the Maven metadata of the plugin-api jar.
	 *
	 * @return The major version, <code>0</code> when unknown.
	 */
	int getApiMajor() {
		return getApiMajor(SystemPluginResource.class.getClassLoader());
	}

	static int getApiMajor(final ClassLoader classLoader) {
		final var properties = new Properties();
		try (var input = Objects.requireNonNullElseGet(
				classLoader.getResourceAsStream("META-INF/maven/org.ligoj.api/plugin-api/pom.properties"), InputStream::nullInputStream)) {
			properties.load(input);
		} catch (final IOException e) {
			log.warn("Unable to read the plugin-api version", e);
		}
		return toMajor(properties.getProperty("version", FeaturePlugin.class.getPackage().getImplementationVersion()));
	}

	/**
	 * The plugin-api major version a plugin was built for: the major of its <code>org.ligoj.api</code> parent in the
	 * embedded Maven pom.
	 *
	 * @param jar The plugin file.
	 * @return The major version, <code>null</code> when the file is not a jar or carries no such metadata.
	 */
	Integer getRequiredApiMajor(final java.nio.file.Path jar) {
		try (var zip = new java.util.zip.ZipFile(jar.toFile())) {
			final var entries = zip.stream().filter(e -> e.getName().startsWith("META-INF/maven/") && e.getName().endsWith("/pom.xml")).toList();
			for (final var entry : entries) {
				final var pom = new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8);
				final var matcher = API_PARENT_VERSION.matcher(pom);
				if (matcher.find()) {
					return Integer.parseInt(matcher.group(1));
				}
			}
		} catch (final IOException | IllegalStateException e) {
			log.debug("No Maven metadata readable in {}", jar, e);
		}
		return null;
	}

	private static final java.util.regex.Pattern API_PARENT_VERSION = java.util.regex.Pattern.compile(
			"<parent>\\s*<groupId>org\\.ligoj\\.api</groupId>\\s*<artifactId>[^<]+</artifactId>\\s*<version>(\\d+)");

	static int toMajor(final String version) {
		if (version == null) {
			return 0;
		}
		final var major = version.split("[.-]", 2)[0];
		return major.matches("\\d+") ? Integer.parseInt(major) : 0;
	}

	/**
	 * Return the last versions of the plug-ins available in a repository, the ignored ones excluded.
	 *
	 * @param repository The repository identifier.
	 * @return The last version of each plug-in by artifact. Empty when the repository cannot be read.
	 * @throws IOException When the repository cannot be read.
	 */
	protected Map<String, Artifact> getLastPluginVersions(final String repository) throws IOException {
		final var versions = getRepositoryManager(repository).getLastPluginVersions();

		// Remove ignored plugins
		Arrays.stream(configuration.get(PLUGIN_IGNORE, "").split(",")).map(String::trim).forEach(versions::remove);
		return versions;
	}

	/**
	 * Return the current plugin class loader.
	 *
	 * @return The current plugin class loader.
	 */
	protected PluginsClassLoader getPluginClassLoader() {
		return PluginsClassLoader.getInstance();
	}

	/**
	 * Handle the newly installed plugins implementing {@link FeaturePlugin}. Note the plugins are installed in a
	 * natural order based on their key's name to ensure the parents plugins are configured first. <br>
	 * Note the transactional behavior of this process : if one plugin failed to be configured, then the entire process
	 * is canceled. The previously plugins and the not processed discovered one are not configured.
	 *
	 * @param event The Spring event.
	 * @throws Exception When the context can not be refreshed because of plugin updates or configurations.
	 */
	@EventListener
	public void refreshPlugins(final ContextRefreshedEvent event) throws Exception {
		// Auto install plugins
		final var install = Arrays.stream(configuration.get(PLUGIN_INSTALL, "").split(",")).map(StringUtils::trimToNull)
				.filter(Objects::nonNull).collect(Collectors.toSet());
		var counter = install.isEmpty() ? 0 : autoInstall(install);

		// Auto update plugins
		if (BooleanUtils.toBoolean(configuration.get(PLUGIN_UPDATE, "false"))) {
			// Update the plugins
			counter += autoUpdate();
		}
		if (counter > 0) {
			log.info("{} plugins have been updated/installed, context will be restarted", counter);
			restart();
			return;
		}
		log.info("No plugins have been automatically downloaded for update");

		refreshPlugins(event.getApplicationContext());
	}

	private void refreshPlugins(final ApplicationContext context) throws Exception {
		// Get the existing plugin features
		final var plugins = repository.findAll().stream()
				.collect(Collectors.toMap(SystemPlugin::getKey, Function.identity()));

		// Changes, order by the related feature's key
		final var newFeatures = new TreeMap<String, FeaturePlugin>();
		final var updateFeatures = new TreeMap<String, FeaturePlugin>();
		final var removedPlugins = new HashSet<>(plugins.values());

		// Compare with the available plugin implementing ServicePlugin
		context.getBeansOfType(FeaturePlugin.class).values().forEach(s -> {
			final var plugin = plugins.get(s.getKey());
			if (plugin == null) {
				// New plugin case
				newFeatures.put(s.getKey(), s);
			} else {
				// Update the artifactId. May have not changed
				plugin.setArtifact(toArtifactId(s));
				if (isAnUpdate(plugin, s)) {
					// The version is different, consider it as an update
					updateFeatures.put(s.getKey(), s);
				}

				// This plugin has just been handled, so not removed
				removedPlugins.remove(plugin);
			}
		});

		// First, install the data of new plugins
		updateFeatures.values().forEach(s -> configurePluginUpdate(s, plugins.get(s.getKey())));
		newFeatures.values().forEach(this::configurePluginInstall);

		// Then install/update the plugin
		update(updateFeatures, plugins);
		installInternal(newFeatures);
		log.info("Plugins are now configured, v{}", configuration.get("info.app.version"));

		// Disabled plugins are not loaded but keep their configuration: not removed
		final var disabled = getDisabledPlugins().keySet();
		removedPlugins.removeIf(p -> disabled.contains(p.getArtifact()));

		// And remove the old plugin no more installed
		repository.deleteAll(removedPlugins.stream().map(Persistable::getId).toList());
	}

	/**
	 * Return true if the feature is a state requiring an update.
	 *
	 * @param plugin        The previous state of the plugin.
	 * @param featurePlugin The loaded plugin class.
	 * @return true if the feature is a state requiring an update.
	 */
	boolean isAnUpdate(SystemPlugin plugin, FeaturePlugin featurePlugin) {
		return !plugin.getVersion().equals(getVersion(featurePlugin))
				|| !featurePlugin.getClass().getPackageName().equals(plugin.getBasePackage());
	}

	/**
	 * Auto install the required plugins.
	 *
	 * @param plugins The plugins to install.
	 * @return The amount of updated plugins.
	 * @throws IOException When plugins cannot be updated.
	 */
	public int autoInstall(final Set<String> plugins) throws IOException {
		final var currentPlugins = getPluginClassLoader().getInstalledPlugins();
		// A disabled plugin is installed, just not loaded: not re-installed
		final var disabledPlugins = getDisabledPlugins();
		final var withJavaDoc = BooleanUtils.toBoolean(configuration.get(PLUGIN_INSTALL_JAVADOC, "true"));
		final var repositoryName = configuration.get(PLUGIN_REPOSITORY, REPO_CENTRAL);
		var counter = 0;
		for (final var artifact : getLastPluginVersions(repositoryName).values().stream().map(Artifact::getArtifact)
				.filter(plugins::contains).filter(Predicate.not(currentPlugins::containsKey))
				.filter(Predicate.not(disabledPlugins::containsKey)).toList()) {
			install(artifact, repositoryName, withJavaDoc);
			counter++;
		}
		return counter;
	}

	/**
	 * Auto update the installed plugins.
	 *
	 * @return The amount of updated plugins.
	 * @throws IOException When plugins cannot be updated.
	 */
	public int autoUpdate() throws IOException {
		final var plugins = getPluginClassLoader().getInstalledPlugins();
		final var repositoryName = configuration.get(PLUGIN_REPOSITORY, REPO_CENTRAL);
		var counter = 0;
		for (final var artifact : getLastPluginVersions(repositoryName).values().stream()
				.filter(a -> plugins.containsKey(a.getArtifact()))
				.filter(a -> PluginsClassLoader.toExtendedVersion(a.getVersion())
						.compareTo(Strings.CS.removeStart(plugins.get(a.getArtifact()), a.getArtifact() + "-")) > 0)
				.toList()) {
			install(artifact.getArtifact(), repositoryName, true);
			counter++;
		}
		return counter;
	}

	/**
	 * Install all ordered plugins.
	 */
	private void installInternal(final Map<String, FeaturePlugin> newFeatures) throws Exception {
		for (final var feature : newFeatures.values()) {
			// Do not trigger the installation event when corresponding node is already there
			if (context.getBeansOfType(PluginListener.class).values().stream().allMatch(l -> l.install(feature))) {
				feature.install();
			}
		}
	}

	/**
	 * Update all ordered plugins.
	 */
	private void update(final Map<String, FeaturePlugin> updateFeatures, final Map<String, SystemPlugin> plugins)
			throws Exception {
		for (var feature : updateFeatures.entrySet()) {
			feature.getValue().update(plugins.get(feature.getKey()).getVersion());
		}
	}

	/**
	 * Returns a plugin's last modified time.
	 *
	 * @param plugin The plugin class. Will be used to find the related container archive or class file.
	 * @return a {@code String} representing the time the file was last modified, or a default time stamp to indicate
	 * the time of last modification is not supported by the file system
	 * @throws URISyntaxException if an I/O error occurs
	 * @throws IOException        if an I/O error occurs
	 */
	protected String getLastModifiedTime(final FeaturePlugin plugin) throws IOException, URISyntaxException {
		return lastModifiedTime(Paths.get(plugin.getClass().getProtectionDomain().getCodeSource().getLocation().toURI()));
	}

	/**
	 * Last modification time of a code source: the file itself for a jar, the newest file below it for a directory
	 * (a plugin run from {@code classes/} in development), since a directory's own timestamp does not change when a
	 * nested class is recompiled, which would hide the update from {@link #isAnUpdate(SystemPlugin, FeaturePlugin)}.
	 *
	 * @param location The code source path.
	 * @return The newest modification time, as a string.
	 * @throws IOException When the path cannot be read.
	 */
	static String lastModifiedTime(final java.nio.file.Path location) throws IOException {
		final var times = new TreeSet<FileTime>();
		if (Files.isDirectory(location)) {
			Files.walkFileTree(location, new SimpleFileVisitor<>() {
				@Override
				public FileVisitResult visitFile(final java.nio.file.Path file, final BasicFileAttributes attributes) throws IOException {
					if (Files.isRegularFile(file)) {
						times.add(Files.getLastModifiedTime(file));
					}
					return FileVisitResult.CONTINUE;
				}
			});
		}
		return (times.isEmpty() ? Files.getLastModifiedTime(location) : times.last()).toString();
	}

	/**
	 * Configure the updated plugin in this order :
	 * <ul>
	 * <li>The entity {@link SystemPlugin} is updated to reflect the new version.</li>
	 * <li>The required entities for the plugin are persisted. These entities are discovered from
	 * {@link FeaturePlugin#getInstalledEntities()} and related CSV files are load in the database.</li>
	 * </ul>
	 *
	 * @param plugin The newly updated plugin.
	 * @param entity The current plugin entity to update.
	 */
	protected void configurePluginUpdate(final FeaturePlugin plugin, final SystemPlugin entity) {
		final var newVersion = getVersion(plugin);
		log.info("Updating the plugin {} v{} -> v{}", plugin.getKey(), entity.getVersion(), newVersion);
		entity.setVersion(newVersion);
		entity.setBasePackage(plugin.getClass().getPackageName());

		// Explicit save: loading a CSV clears the persistence context, the entity of this plugin may be already detached
		repository.saveAndFlush(entity);

		// Configure the plugin entities even for already install plugins
		try {
			configurePluginEntities(plugin, plugin.getInstalledEntities());
		} catch (final Exception e) { // NOSONAR - Catch all to notice every time the failure
			// Something happened
			log.error("Post-configuration of installed plugin {} v{} failed but is not a blocker since in the update flow: {}", plugin.getKey(), newVersion, e.getMessage());
		}
	}

	/**
	 * Configure the new plugin in this order :
	 * <ul>
	 * <li>The required entities for the plugin are persisted. These entities are discovered from
	 * {@link FeaturePlugin#getInstalledEntities()} and related CSV files are load in the database.</li>
	 * <li>A new {@link SystemPlugin} is inserted to maintain the validated plugin and version</li>
	 * </ul>
	 *
	 * @param plugin The newly discovered plugin.
	 */
	protected void configurePluginInstall(final FeaturePlugin plugin) {
		final var newVersion = getVersion(plugin);
		log.info("Installing the new plugin {} v{}", plugin.getKey(), newVersion);
		try {
			// Build and persist the SystemPlugin entity
			final var entity = new SystemPlugin();
			entity.setArtifact(toArtifactId(plugin));
			entity.setKey(plugin.getKey());
			entity.setVersion(newVersion);
			entity.setBasePackage(plugin.getClass().getPackageName());
			entity.setType("FEATURE");
			context.getBeansOfType(PluginListener.class).values().forEach(l -> l.configure(plugin, entity));
			repository.saveAndFlush(entity);

			// Configure the plugin entities
			configurePluginEntities(plugin, plugin.getInstalledEntities());
		} catch (final Exception e) { // NOSONAR - Catch all to notice every time the failure
			// Something happened
			log.error("Installing the new plugin {} v{} failed", plugin.getKey(), newVersion, e);
			throw new TechnicalException(String.format("Configuring the new plugin %s failed", plugin.getKey()), e);
		}
	}

	/**
	 * Guess the Maven artifactId from plugin artifact name. Use the key and replace the "service" or "feature" part by
	 * "plugin".
	 *
	 * @param plugin The plugin class.
	 * @return The Maven "artifactId" as it should be when naming convention is respected. Required to detect the new
	 * version.
	 */
	public String toArtifactId(final FeaturePlugin plugin) {
		return "plugin-" + Arrays.stream(plugin.getKey().split(":")).skip(1).collect(Collectors.joining("-"));
	}

	/**
	 * Insert the configuration entities of the plugin. This function can be called multiple times : a check prevent
	 * duplicate entries.
	 *
	 * @param plugin      The related plugin
	 * @param csvEntities The managed entities where CSV data need to be persisted with this plugin.
	 * @throws IOException When the CSV management failed.
	 */
	protected void configurePluginEntities(final FeaturePlugin plugin, final List<Class<?>> csvEntities)
			throws IOException {
		//
		final var classLoader = plugin.getClass().getClassLoader();

		// Compute the location of this plugin, ensuring the
		final var pluginLocation = getPluginLocation(plugin).toString();
		for (final var entityClass : csvEntities) {
			// Build the required CSV file
			final var csv = "csv/"
					+ String.join("-", StringUtils.splitByCharacterTypeCamelCase(entityClass.getSimpleName()))
					.toLowerCase(Locale.ENGLISH)
					+ ".csv";
			configurePluginEntity(Collections.list(classLoader.getResources(csv)).stream(), entityClass,
					pluginLocation);
		}
	}

	/**
	 * Return the file system location corresponding to the given plugin.
	 *
	 * @param plugin The related plugin
	 * @return The URL corresponding to the location.
	 */
	protected URL getPluginLocation(final FeaturePlugin plugin) {
		return plugin.getClass().getProtectionDomain().getCodeSource().getLocation();
	}

	/**
	 * Configure a plugin from a given class and CSV. Its content is converted into target entity's type and inserted
	 * with JPA. The CSV file must be located inside the scope of the target plugin.
	 *
	 * @param <T>            Target class type.
	 * @param csv            List of URL of CSV. Only the first one matching to plugin location is read.
	 * @param entityClass    Target class of the CSV.
	 * @param pluginLocation The plugin owner's location
	 * @throws IOException When the CSV management failed.
	 */
	protected <T> void configurePluginEntity(final Stream<URL> csv, final Class<T> entityClass,
			final String pluginLocation) throws IOException {
		// Accept the CSV file only from the JAR/folder where the plugin is installed from
		try (var input = new InputStreamReader(
				csv.filter(u -> u.getPath().startsWith(pluginLocation) || u.toString().startsWith(pluginLocation))
						.findFirst()
						.orElseThrow(() -> new TechnicalException(
								String.format("Unable to find CSV file for entity %s", entityClass.getSimpleName())))
						.openStream(),
				StandardCharsets.UTF_8)) {

			// Build and save the entities managed by this plugin
			csvForJpa.toJpa(entityClass, input, true, false, e -> {
				// Need brace because of ambiguous signature consumer/Function
				persistAsNeeded(entityClass, e);
			});
			em.flush();
			em.clear();
		}

	}

	/**
	 * Persist the given entity only if it is not yet persisted. This is not an update mode.
	 *
	 * @param entityClass The entity class to persist.
	 * @param entity      The entity read from the CSV, and to persist.
	 * @param <T>         The entity type.
	 */
	protected <T> void persistAsNeeded(final Class<T> entityClass, T entity) {
		switch (entity) {
			case AbstractBusinessEntity<?> be -> persistAsNeeded(entityClass, be);
			case AbstractStringKeyEntity se -> persistAsNeeded(entityClass, se);
			case INamableBean<?> nb -> persistAsNeeded(entityClass, entity, "name", nb.getName());
			case SystemUser su -> persistAsNeeded(entityClass, entity, "login", su.getLogin());
			case SystemAuthorization a -> persistAsNeeded(a);
			case null, default -> em.persist(entity);
		}
	}

	/**
	 * Persist the given authorization only if its role has not the same one: same type, pattern and method. The CSV
	 * data are configured again at each update, so only the new authorizations are added.
	 *
	 * @param entity The authorization read from the CSV, and to persist.
	 */
	private void persistAsNeeded(final SystemAuthorization entity) {
		if (em.createQuery("SELECT 1 FROM SystemAuthorization WHERE role = :role AND type = :type"
						+ " AND pattern = :pattern AND COALESCE(method, '') = :method")
				.setParameter("role", entity.getRole()).setParameter("type", entity.getType())
				.setParameter("pattern", entity.getPattern())
				.setParameter("method", StringUtils.defaultString(entity.getMethod())).getResultList().isEmpty()) {
			em.persist(entity);
		}
	}

	private <T> void persistAsNeeded(final Class<T> entityClass, Persistable<?> entity) {
		// Check for duplicate before the insert
		if (em.find(entityClass, entity.getId()) == null) {
			em.persist(entity);
		}
	}

	private <T> void persistAsNeeded(final Class<T> entityClass, Object entity, final String property,
			final String value) {
		if (em.createQuery("SELECT 1 FROM " + entityClass.getName() + " WHERE " + property + " = :value")
				.setParameter("value", value).getResultList().isEmpty()) {
			em.persist(entity);
		}
	}

	/**
	 * Return a fail-safe computed version of the given {@link FeaturePlugin}
	 *
	 * @param plugin The plugin instance
	 * @return The version from the MANIFEST or the timestamp. <code>?</code> when an error occurs.
	 */
	protected String getVersion(final FeaturePlugin plugin) {
		return Optional.ofNullable(plugin.getVersion()).orElseGet(() -> {
			// Not explicit version
			try {
				return getLastModifiedTime(plugin);
			} catch (final IOException | URISyntaxException e) {
				log.warn("Unable to determine the version of plugin {}", plugin.getClass(), e);

				// Fail-safe version
				return "?";
			}
		});
	}

	/**
	 * Return the version of every enabled plugin, by plugin key. Unlike the plugin management API, this read-only
	 * lookup is open to any authenticated user: the bug report dialog calls it on demand, which keeps this cost
	 * out of the session computation.
	 *
	 * @return The version by plugin key, ordered by key.
	 */
	@GET
	@Path("version")
	public Map<String, String> getVersions() {
		final var versions = new java.util.TreeMap<String, String>();
		context.getBeansOfType(FeaturePlugin.class).values().forEach(p -> versions.put(p.getKey(), getVersion(p)));
		return versions;
	}

	@Override
	public void decorate(final SessionSettings settings) {
		// Add the enabled plugins
		final var featurePlugins = context.getBeansOfType(FeaturePlugin.class).values();
		if (settings.getApplicationSettings().getPlugins() == null) {
			settings.getApplicationSettings().setPlugins(featurePlugins.stream().map(FeaturePlugin::getKey).toList());
		}
		// Only the plugins shipping a frontend bundle: the SPA requests /main/<ui-id>/vue/index.js for
		// each of these, so backend-only features (iam-node, menu contributions, ...) are excluded and
		// never produce 404 fetches on the browser side. Exposed through the shared application data map —
		// bootstrap's ApplicationSettings has no dedicated field for it.
		// Primary identity provider node (e.g. "service:id:ldap:dig", empty for the internal users): the profile
		// shows which authentication plugin is in charge
		settings.getApplicationSettings().getData().computeIfAbsent("iam-primary",
				_ -> configuration.get("feature:iam:node:primary", ""));
		settings.getApplicationSettings().getData().computeIfAbsent("ui-plugins", _ -> featurePlugins.stream()
				.filter(p -> p.getClass().getClassLoader()
						.getResource("META-INF/resources/webjars/" + toUiId(p.getKey()) + "/vue/index.js") != null)
				.map(FeaturePlugin::getKey).collect(java.util.stream.Collectors.joining(",")));
	}

	/**
	 * Convert a plugin key to the SPA loader id: the leading {@code service:}/{@code feature:} segment is
	 * dropped and the remaining segments are joined with dashes — {@code service:id:ldap} → {@code id-ldap},
	 * mirroring the frontend {@code pluginIdFromKey}.
	 */
	private static String toUiId(final String key) {
		return key.substring(key.indexOf(':') + 1).replace(':', '-');
	}

}
