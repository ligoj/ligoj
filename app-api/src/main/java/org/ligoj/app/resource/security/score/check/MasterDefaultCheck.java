/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.jasypt.exceptions.EncryptionOperationNotPossibleException;
import org.ligoj.bootstrap.core.crypto.CryptoHelper;
import org.ligoj.bootstrap.core.crypto.RotatableStringEncryptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import lombok.Setter;

/**
 * The master password is not the public default <code>public</code> of the Docker images. A marker encrypted with
 * <code>public</code> must not be readable with the current master password. The password itself is never read: the
 * jasypt configuration forgets it once the encryptor is built.
 */
@Component
public class MasterDefaultCheck extends AbstractSecurityCheck {

	private static final String MARKER = "ligoj-security-score";

	@Autowired
	@Setter
	private CryptoHelper cryptoHelper;

	@Autowired
	private RotatableStringEncryptor encryptor;

	/**
	 * Constructor with the check identity.
	 */
	public MasterDefaultCheck() {
		super("master-default", CheckCategory.SECRETS, 3, 30);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var marker = encryptor.newEncryptor("public").encrypt(MARKER);
		try {
			return MARKER.equals(cryptoHelper.decrypt(marker)) ? CheckResult.fail(this) : CheckResult.pass(this);
		} catch (final EncryptionOperationNotPossibleException e) {
			// Another password
			return CheckResult.pass(this);
		}
	}
}
