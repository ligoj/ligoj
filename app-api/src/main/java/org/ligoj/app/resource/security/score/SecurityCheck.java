/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

/**
 * A security check of the Ligoj configuration. Implementations are Spring components collected by
 * {@link SecurityScoreResource}. A check reads only: it never changes the configuration, and never puts a secret value
 * in its result.
 */
public interface SecurityCheck {

	/**
	 * Return the stable identifier, also the i18n key suffix of the check.
	 *
	 * @return The check identifier, such as <code>master-default</code>.
	 */
	String id();

	/**
	 * Return the category.
	 *
	 * @return The category.
	 */
	CheckCategory category();

	/**
	 * Return the weight in the score, from 1 to 3.
	 *
	 * @return The weight.
	 */
	int weight();

	/**
	 * Return the maximum score imposed when this check fails.
	 *
	 * @return The cap, or <code>null</code> when this check does not cap the score.
	 */
	default Integer cap() {
		return null;
	}

	/**
	 * Evaluate the check.
	 *
	 * @param context The request context: UI container facts, browser scheme and shared data.
	 * @return The result.
	 */
	CheckResult evaluate(ScoreContext context);
}
