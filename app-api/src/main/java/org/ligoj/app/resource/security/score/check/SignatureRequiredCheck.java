/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Supplier;

import org.apache.commons.lang3.StringUtils;
import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.core.plugin.PluginsClassLoader;
import org.springframework.stereotype.Component;

/**
 * Plugin signatures are enforced: the system property {@value PluginsClassLoader#SIGNATURE_REQUIRED_PROPERTY} is
 * <code>true</code> and the vendor truststore exists. Enforcing without a truststore excludes every plugin.
 */
@Component
public class SignatureRequiredCheck extends AbstractSecurityCheck {

	/**
	 * Plugin class loader provider, <code>null</code> outside the plugin class loader.
	 */
	Supplier<PluginsClassLoader> loader = PluginsClassLoader::getInstance;

	/**
	 * Constructor with the check identity.
	 */
	public SignatureRequiredCheck() {
		super("signature-required", CheckCategory.PLUGINS, 1, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var classLoader = loader.get();
		if (classLoader == null) {
			return CheckResult.unknown(this);
		}
		final var required = Boolean.parseBoolean(System.getProperty(PluginsClassLoader.SIGNATURE_REQUIRED_PROPERTY));
		final var location = System.getProperty(PluginsClassLoader.SIGNATURE_TRUSTSTORE_PROPERTY);
		final var truststore = Files.isRegularFile(StringUtils.isBlank(location)
				? classLoader.getHomeDirectory().resolve(PluginsClassLoader.SIGNATURE_TRUSTSTORE_FILE)
				: Path.of(location));
		return (required && truststore ? CheckResult.pass(this) : CheckResult.fail(this))
				.withDetails(Map.of("required", required, "truststore", truststore));
	}
}
