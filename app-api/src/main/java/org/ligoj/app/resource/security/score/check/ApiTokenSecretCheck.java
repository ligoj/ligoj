/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.model.system.SystemApiToken;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.Setter;

/**
 * A database dump does not reveal the API tokens. A token is exposed when it is stored in clear text, or when it is
 * readable with the legacy key derived from the login, the token name and the public default value of
 * <code>api.token.secret</code>, whatever the current value of this setting: changing it does not encrypt again the
 * existing tokens. A decrypted value counts only when its hash matches the stored one, as bootstrap checks it.
 */
@Component
public class ApiTokenSecretCheck extends AbstractSecurityCheck {

	/**
	 * The default value of <code>api.token.secret</code> in bootstrap, public in its source code.
	 */
	public static final String DEFAULT_SECRET = "K%ë£/L@_§z3-Àçñ?";

	/**
	 * Hash marker of a token stored in clear text.
	 */
	private static final String PLAIN_HASH = "_plain_";

	@PersistenceContext(unitName = "pu")
	private EntityManager em;

	@Autowired
	@Setter
	private Environment environment;

	/**
	 * Build the check.
	 */
	public ApiTokenSecretCheck() {
		super("api-token-secret", CheckCategory.SECRETS, 2, null);
	}

	/**
	 * Indicate the token is readable with the public default key, the way bootstrap derives it.
	 */
	private boolean isPublic(final SystemApiToken token) {
		final var digest = environment.getProperty("api.token.digest", "SHA-512");
		final var crypt = environment.getProperty("api.token.crypt", "DESede");
		final var iterations = environment.getProperty("api.token.iterations", Integer.class, 31);
		try {
			final var sha1 = MessageDigest.getInstance("SHA-1"); // NOSONAR - Builds a key, as bootstrap does
			var secret = sha1.digest((token.getUser() + DEFAULT_SECRET + token.getName()).getBytes(StandardCharsets.UTF_8));
			for (var i = 0; i < iterations; i++) {
				secret = sha1.digest(secret);
			}
			final var key = Arrays.copyOf(MessageDigest.getInstance(digest).digest(secret), 24);
			final var cipher = Cipher.getInstance(crypt); // NOSONAR - Reads the legacy encryption of bootstrap
			cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, crypt));
			final var value = cipher.doFinal(Base64.getMimeDecoder().decode(token.getToken()));
			final var hash = MessageDigest.getInstance(digest).digest(new String(value, StandardCharsets.UTF_8).getBytes(StandardCharsets.UTF_8));
			return Base64.getEncoder().encodeToString(hash).equals(token.getHash());
		} catch (final GeneralSecurityException | IllegalArgumentException _) {
			// Not encrypted with this key, or not with these settings
			return false;
		}
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var tokens = em.createQuery("FROM SystemApiToken", SystemApiToken.class).getResultList();
		final var exposed = tokens.stream().filter(t -> PLAIN_HASH.equals(t.getHash()) || isPublic(t))
				.map(t -> t.getUser() + ":" + t.getName()).toList();
		return CheckResult.ratio(this, tokens.size() - exposed.size(), tokens.size()).withItems(exposed);
	}
}
