/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.Map;
import java.util.function.Supplier;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.core.plugin.PluginSignature.Status;
import org.ligoj.bootstrap.core.plugin.PluginsClassLoader;
import org.springframework.stereotype.Component;

/**
 * Installed plugins are signed by a trusted vendor. A verified plugin counts 1, a signed but not trusted plugin 0.5,
 * an unsigned plugin 0. An invalid signature, a tampered jar, fails the check.
 */
@Component
public class PluginSignaturesCheck extends AbstractSecurityCheck {

	/**
	 * Plugin class loader provider, <code>null</code> outside the plugin class loader.
	 */
	Supplier<PluginsClassLoader> loader = PluginsClassLoader::getInstance;

	/**
	 * Constructor with the check identity.
	 */
	public PluginSignaturesCheck() {
		super("plugin-signatures", CheckCategory.PLUGINS, 2, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var classLoader = loader.get();
		if (classLoader == null) {
			return CheckResult.unknown(this);
		}
		final var signatures = classLoader.getSignatures();
		if (signatures.isEmpty()) {
			return CheckResult.na(this);
		}
		final var counts = new java.util.EnumMap<Status, Integer>(Status.class);
		signatures.values().forEach(s -> counts.merge(s.status(), 1, Integer::sum));
		final int verified = counts.getOrDefault(Status.VERIFIED, 0);
		final int signed = counts.getOrDefault(Status.SIGNED, 0);
		final int invalid = counts.getOrDefault(Status.INVALID, 0);
		final var ratio = invalid > 0 ? 0d : (verified + signed * 0.5) / signatures.size();
		final CheckResult result;
		if (ratio == 1d) {
			result = CheckResult.pass(this);
		} else if (ratio == 0d) {
			result = CheckResult.fail(this);
		} else {
			result = CheckResult.partial(this, ratio);
		}
		return result
				.withDetails(Map.of("verified", verified, "signed", signed, "unsigned",
						counts.getOrDefault(Status.UNSIGNED, 0), "invalid", invalid))
				.withItems(signatures.entrySet().stream().filter(e -> e.getValue().status() != Status.VERIFIED)
						.map(Map.Entry::getKey).toList());
	}
}
