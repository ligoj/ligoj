/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.ligoj.app.model.ParameterType;
import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.app.resource.security.score.SecretNames;
import org.ligoj.app.resource.security.score.WeakValue;
import org.ligoj.bootstrap.core.crypto.CryptoHelper;
import org.ligoj.bootstrap.dao.system.SystemConfigurationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Secrets are not trivial: not a weak value, see {@link WeakValue}, and not the user name of the same owner. Covers the secured or
 * secret-named parameter values and the secret-named configuration values. External references are skipped.
 */
@Component
public class WeakSecretsCheck extends AbstractSecurityCheck {

	@Autowired
	private ParameterRows rows;

	@Autowired
	private CryptoHelper cryptoHelper;

	@Autowired
	private SystemConfigurationRepository configurationRepository;

	/**
	 * Constructor with the check identity.
	 */
	public WeakSecretsCheck() {
		super("weak-secrets", CheckCategory.SECRETS, 2, null);
	}

	private String user(final List<ParameterRow> all, final ParameterRow secret) {
		final var prefix = StringUtils.substringBeforeLast(secret.parameter(), ":");
		return all.stream().filter(r -> r.owner().equals(secret.owner()) && r.external() == null)
				.filter(r -> r.parameter().equals(prefix + ":user") || r.parameter().equals(prefix + ":username"))
				.map(ParameterRow::data).filter(StringUtils::isNotBlank).findFirst().orElse(null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var all = rows.all(context);
		final var weak = new ArrayList<String>();
		var count = 0;
		for (final var row : all) {
			if ((row.secured() || row.type() == ParameterType.TEXT && SecretNames.matches(row.parameter()))
					&& row.external() == null && StringUtils.isNotBlank(row.data())) {
				count++;
				final var clear = cryptoHelper.decryptAsNeeded(row.data());
				final var user = user(all, row);
				if (WeakValue.isWeak(clear) || user != null && clear.trim().equalsIgnoreCase(cryptoHelper.decryptAsNeeded(user).trim())) {
					weak.add(row.item());
				}
			}
		}
		for (final var configuration : configurationRepository.findAll()) {
			if (SecretNames.matchesConfiguration(configuration.getName())) {
				count++;
				if (WeakValue.isWeak(cryptoHelper.decryptAsNeeded(configuration.getValue()))) {
					weak.add(configuration.getName());
				}
			}
		}
		return CheckResult.ratio(this, count - weak.size(), count).withDetails(Map.of("values", count)).withItems(weak);
	}
}
