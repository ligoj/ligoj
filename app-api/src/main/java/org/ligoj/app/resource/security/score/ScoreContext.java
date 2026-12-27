/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Context of one score request: the UI container facts, the browser scheme seen by the page, and data shared by
 * several checks, loaded once.
 */
public final class ScoreContext {

	private final UiFacts ui;
	private final String browser;
	private final Map<String, Object> memo = new HashMap<>();

	/**
	 * Build a context.
	 *
	 * @param ui      The UI container facts, <code>null</code> when the request did not come through the UI proxy.
	 * @param browser The browser scheme computed by the page: <code>https</code>, <code>http-loopback</code> or
	 *                <code>http</code>. May be <code>null</code>.
	 */
	public ScoreContext(final UiFacts ui, final String browser) {
		this.ui = ui;
		this.browser = browser;
	}

	/**
	 * Return the UI container facts.
	 *
	 * @return The UI facts, <code>null</code> when unknown.
	 */
	public UiFacts ui() {
		return ui;
	}

	/**
	 * Return the browser scheme computed by the page.
	 *
	 * @return The browser scheme, may be <code>null</code>.
	 */
	public String browser() {
		return browser;
	}

	/**
	 * Return a value shared by several checks, computed at the first call of this request.
	 *
	 * @param key    The shared value key.
	 * @param loader The value loader, called at most once per key.
	 * @param <T>    The value type.
	 * @return The shared value, may be <code>null</code>.
	 */
	@SuppressWarnings("unchecked")
	public synchronized <T> T memo(final String key, final Supplier<T> loader) {
		if (!memo.containsKey(key)) {
			memo.put(key, loader.get());
		}
		return (T) memo.get(key);
	}
}
