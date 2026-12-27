/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

/**
 * Base of a security check with a fixed identity.
 */
public abstract class AbstractSecurityCheck implements SecurityCheck {

	private final String id;
	private final CheckCategory category;
	private final int weight;
	private final Integer cap;

	/**
	 * Build a check.
	 *
	 * @param id       The check identifier.
	 * @param category The category.
	 * @param weight   The weight in the score.
	 * @param cap      The maximum score when this check fails, <code>null</code> for none.
	 */
	protected AbstractSecurityCheck(final String id, final CheckCategory category, final int weight,
			final Integer cap) {
		this.id = id;
		this.category = category;
		this.weight = weight;
		this.cap = cap;
	}

	@Override
	public String id() {
		return id;
	}

	@Override
	public CheckCategory category() {
		return category;
	}

	@Override
	public int weight() {
		return weight;
	}

	@Override
	public Integer cap() {
		return cap;
	}
}
