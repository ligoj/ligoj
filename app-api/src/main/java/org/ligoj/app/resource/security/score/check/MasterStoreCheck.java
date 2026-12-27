/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import org.apache.commons.lang3.StringUtils;
import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.core.GlobalPropertyUtils;
import org.ligoj.bootstrap.core.crypto.VaultPasswordStore;
import org.springframework.stereotype.Component;

/**
 * Where the master password comes from, in the order bootstrap reads it: an external secret manager passes; an
 * environment variable or a key file is partial; a system property, visible in the process list, or a properties
 * file fails. Only the source is reported, never the value.
 */
@Component
public class MasterStoreCheck extends AbstractSecurityCheck {

	static final String PASSWORD_PROPERTY = "app.crypto.password";
	static final String PASSWORD_ENV = "APP_CRYPTO_PASSWORD";
	static final String FILE_PROPERTY = "app.crypto.file";
	static final String FILE_ENV = "APP_CRYPTO_FILE";

	/**
	 * System property reader.
	 */
	Function<String, String> systemProperty = System::getProperty;

	/**
	 * Loaded properties files reader.
	 */
	Function<String, String> loadedProperty = GlobalPropertyUtils::getProperty;

	/**
	 * Environment variable reader.
	 */
	Function<String, String> environment = System::getenv;

	/**
	 * External secret manager switch.
	 */
	BooleanSupplier vault = () -> new VaultPasswordStore().isEnabled();

	/**
	 * Constructor with the check identity.
	 */
	public MasterStoreCheck() {
		super("master-store", CheckCategory.SECRETS, 2, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final CheckResult result;
		final String source;
		if (vault.getAsBoolean()) {
			result = CheckResult.pass(this);
			source = "external";
		} else if (systemProperty.apply(PASSWORD_PROPERTY) != null) {
			result = CheckResult.fail(this);
			source = "system-property";
		} else if (loadedProperty.apply(PASSWORD_PROPERTY) != null) {
			result = CheckResult.fail(this);
			source = "properties";
		} else if (environment.apply(PASSWORD_ENV) != null) {
			result = CheckResult.partial(this, 0.5);
			source = "environment";
		} else if (StringUtils.isNotBlank(systemProperty.apply(FILE_PROPERTY))
				|| StringUtils.isNotBlank(loadedProperty.apply(FILE_PROPERTY))
				|| StringUtils.isNotBlank(environment.apply(FILE_ENV))) {
			result = CheckResult.partial(this, 0.5);
			source = "file";
		} else {
			return CheckResult.unknown(this);
		}
		return result.withDetails(Map.of("source", source));
	}
}
