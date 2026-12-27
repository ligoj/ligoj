/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import org.springframework.stereotype.Component;

/**
 * The file transfers are limited to directories inside the Ligoj home or its parent. See <code>ligoj.file.path</code>.
 */
@Component
public class FilePathCheck extends AbstractPathPatternCheck {

	/**
	 * Build the check.
	 */
	public FilePathCheck() {
		super("file-path", 2, "ligoj.file.path");
	}
}
