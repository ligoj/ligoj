/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import org.springframework.stereotype.Component;

/**
 * The hook commands, run with the rights of the API, are limited to scripts inside the Ligoj home or its parent. See <code>ligoj.hook.path</code>.
 */
@Component
public class HookPathCheck extends AbstractPathPatternCheck {

	/**
	 * Build the check.
	 */
	public HookPathCheck() {
		super("hook-path", 3, "ligoj.hook.path");
	}
}
