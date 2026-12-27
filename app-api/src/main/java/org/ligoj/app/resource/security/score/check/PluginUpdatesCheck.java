/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.ligoj.app.dao.system.SystemPluginRepository;
import org.ligoj.app.resource.plugin.repository.Artifact;
import org.ligoj.app.resource.plugin.repository.RepositoryManager;
import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.core.plugin.PluginsClassLoader;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * Installed plugins are at their latest version in the central repository. An unreachable or slow repository gives
 * no answer.
 */
@Component
@Slf4j
public class PluginUpdatesCheck extends AbstractSecurityCheck {

	private static final String CENTRAL = "central";

	/**
	 * Maximum wait for the central repository.
	 */
	Duration timeout = Duration.ofSeconds(5);

	@Autowired(required = false)
	@Setter
	private List<RepositoryManager> managers;

	@Autowired
	private SystemPluginRepository repository;

	/**
	 * Constructor with the check identity.
	 */
	public PluginUpdatesCheck() {
		super("plugin-updates", CheckCategory.PLUGINS, 1, null);
	}

	private Map<String, Artifact> lastVersions(final RepositoryManager manager) {
		final var future = CompletableFuture.supplyAsync(() -> {
			try {
				return manager.getLastPluginVersions();
			} catch (final IOException e) {
				throw new UncheckedIOException(e);
			}
		});
		try {
			return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
		} catch (final TimeoutException e) {
			future.cancel(true);
			log.info("Central repository did not answer within {}", timeout);
		} catch (final ExecutionException e) {
			log.info("Central repository failed: {}", e.getCause().getClass().getName());
		} catch (final InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		return Map.of();
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var plugins = repository.findAll();
		if (plugins.isEmpty()) {
			return CheckResult.na(this);
		}
		final var versions = Optional.ofNullable(managers).orElse(List.of()).stream()
				.filter(m -> CENTRAL.equals(m.getId())).findFirst().map(this::lastVersions).orElse(Map.of());
		if (versions.isEmpty()) {
			return CheckResult.unknown(this);
		}
		final var outdated = plugins.stream().filter(p -> p.getArtifact() != null && versions.containsKey(p.getArtifact()))
				.filter(p -> PluginsClassLoader.toExtendedVersion(versions.get(p.getArtifact()).getVersion())
						.compareTo(PluginsClassLoader.toExtendedVersion(p.getVersion())) > 0)
				.map(p -> p.getArtifact()).toList();
		return CheckResult.ratio(this, plugins.size() - outdated.size(), plugins.size()).withItems(outdated);
	}
}
