/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.core.crypto.CryptoHelper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Values of secured parameters are actually encrypted in the database. A value encrypted with another master password
 * cannot be read, and counts as not encrypted. A reference to an external secret is compliant.
 */
@Component
public class SecuredValuesCheck extends AbstractSecurityCheck {

	@Autowired
	private ParameterRows rows;

	@Autowired
	private CryptoHelper cryptoHelper;

	/**
	 * Constructor with the check identity.
	 */
	public SecuredValuesCheck() {
		super("secured-values", CheckCategory.SECRETS, 3, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var secured = rows.all(context).stream().filter(r -> r.secured() && StringUtils.isNotBlank(r.data()))
				.toList();
		final var plain = secured.stream().filter(r -> r.external() == null && cryptoHelper.decryptedOnly(r.data()) != null)
				.map(ParameterRow::item).toList();
		return CheckResult.ratio(this, secured.size() - plain.size(), secured.size())
				.withDetails(Map.of("values", secured.size())).withItems(plain);
	}
}
