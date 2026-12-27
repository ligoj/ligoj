/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.ArrayList;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.bootstrap.resource.system.configuration.ConfigurationResource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * The API token created for the initial user at the first start is gone: its value is either in the configuration, or
 * printed in the API log. The <code>reset</code> initial user action is off: it sets this token again at each start.
 */
@Component
public class InitialTokenCheck extends AbstractSecurityCheck {

	@PersistenceContext(unitName = "pu")
	private EntityManager em;

	@Autowired
	private ConfigurationResource configuration;

	/**
	 * Build the check.
	 */
	public InitialTokenCheck() {
		super("initial-token", CheckCategory.AUTHENTICATION, 2, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var user = configuration.get("ligoj.initial.user.name", "ligoj-admin");
		final var name = configuration.get("ligoj.initial.user.token.name", "auto-install");
		final var items = new ArrayList<String>();
		if (em.createQuery("SELECT COUNT(id) FROM SystemApiToken WHERE user = :user AND name = :name", Long.class)
				.setParameter("user", user).setParameter("name", name).getSingleResult() > 0) {
			items.add(user + ":" + name);
		}
		if ("reset".equals(configuration.get("ligoj.initial.user.action"))) {
			items.add("action=reset");
		}
		return (items.isEmpty() ? CheckResult.pass(this) : CheckResult.fail(this)).withItems(items);
	}
}
