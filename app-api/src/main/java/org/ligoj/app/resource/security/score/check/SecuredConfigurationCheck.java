/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.Map;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.app.resource.security.score.SecretNames;
import org.ligoj.bootstrap.core.crypto.CryptoHelper;
import org.ligoj.bootstrap.dao.system.SystemConfigurationRepository;
import org.ligoj.bootstrap.model.system.SystemConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Configuration values named like a secret, stored in the database, are encrypted. Configuration values are never
 * blank.
 */
@Component
public class SecuredConfigurationCheck extends AbstractSecurityCheck {

	@Autowired
	private CryptoHelper cryptoHelper;

	@Autowired
	private SystemConfigurationRepository configurationRepository;

	/**
	 * Constructor with the check identity.
	 */
	public SecuredConfigurationCheck() {
		super("secured-configuration", CheckCategory.SECRETS, 2, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var secrets = configurationRepository.findAll().stream()
				.filter(c -> SecretNames.matchesConfiguration(c.getName())).toList();
		final var plain = secrets.stream().filter(c -> cryptoHelper.decryptedOnly(c.getValue()) != null)
				.map(SystemConfiguration::getName).toList();
		return CheckResult.ratio(this, secrets.size() - plain.size(), secrets.size())
				.withDetails(Map.of("values", secrets.size())).withItems(plain);
	}
}
