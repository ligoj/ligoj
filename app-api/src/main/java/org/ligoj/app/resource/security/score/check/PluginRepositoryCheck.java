/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.ligoj.app.resource.plugin.repository.RepositoryManager;
import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.resource.system.configuration.ConfigurationResource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The plug-in repositories are reached over HTTPS: a plug-in downloaded over plain HTTP can be replaced in transit.
 * The configured URLs <code>plugins.repository-manager.&lt;id&gt;.search.url</code> and <code>.artifact.url</code>
 * are checked; the built-in defaults use HTTPS.
 */
@Component
public class PluginRepositoryCheck extends AbstractSecurityCheck {

	@Autowired
	private List<RepositoryManager> managers;

	@Autowired
	private ConfigurationResource configuration;

	/**
	 * Build the check.
	 */
	public PluginRepositoryCheck() {
		super("plugin-repository", CheckCategory.PLUGINS, 2, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var plain = new ArrayList<String>();
		for (final var manager : managers) {
			for (final var suffix : List.of("search.url", "artifact.url")) {
				final var url = configuration.get("plugins.repository-manager." + manager.getId() + "." + suffix);
				if (StringUtils.trimToEmpty(url).toLowerCase(Locale.ROOT).startsWith("http:")) {
					plain.add(manager.getId() + "." + suffix);
				}
			}
		}
		return (plain.isEmpty() ? CheckResult.pass(this) : CheckResult.fail(this)).withItems(plain);
	}
}
