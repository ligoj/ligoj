/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.function.Supplier;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.app.resource.security.score.WeakValue;
import org.ligoj.bootstrap.core.crypto.SystemEnvironmentAndFilePBEConfig;
import org.ligoj.bootstrap.core.crypto.VaultPasswordStore;
import org.springframework.stereotype.Component;

/**
 * The master password is not weak, see {@link WeakValue}. The password is read again from its source, as bootstrap
 * reads it: the external secret manager, else a system property, a loaded property, an environment variable or a key
 * file. The shared bootstrap configuration is never read: jasypt cleans its password once the encryptor is built, and
 * any later read fails, or breaks the encryptor when it comes first. The password is never output.
 */
@Component
public class MasterWeakCheck extends AbstractSecurityCheck {

	/**
	 * The external secret manager.
	 */
	Supplier<VaultPasswordStore> vault = VaultPasswordStore::new;

	/**
	 * A new reader of the other sources, one per read.
	 */
	Supplier<Sources> sources = Sources::new;

	/**
	 * Reader of the master password sources, in the order and with the setting names of bootstrap. It keeps the value
	 * it reads, even a missing one, which jasypt rejects.
	 */
	static class Sources extends SystemEnvironmentAndFilePBEConfig {

		private String value;

		/**
		 * Reader with the setting names of bootstrap.
		 */
		Sources() {
			setPasswordSysPropertyName(MasterStoreCheck.PASSWORD_PROPERTY);
			setPasswordEnvName(MasterStoreCheck.PASSWORD_ENV);
			setPasswordFilePropertyName(MasterStoreCheck.FILE_PROPERTY);
			setPasswordFileEnvName(MasterStoreCheck.FILE_ENV);
		}

		@Override
		public void setPassword(final String password) {
			value = password;
			super.setPassword("");
		}

		/**
		 * Read the password from the first defined source.
		 *
		 * @return The password, <code>null</code> when no source defines it.
		 */
		String read() {
			getPasswordCharArray();
			cleanPassword();
			return value;
		}
	}

	/**
	 * Build the check.
	 */
	public MasterWeakCheck() {
		super("master-weak", CheckCategory.SECRETS, 3, 30);
	}

	/**
	 * Read the master password from its source.
	 *
	 * @return The password, <code>null</code> when no source defines it.
	 */
	private String password() {
		final var store = vault.get();
		if (store.isEnabled()) {
			return store.read();
		}
		return sources.get().read();
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var password = password();
		if (password == null) {
			return CheckResult.unknown(this);
		}
		return WeakValue.isWeak(password) ? CheckResult.fail(this) : CheckResult.pass(this);
	}
}
