/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.ArrayList;
import java.util.List;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Security and SQL parameter loggers are not at debug level: they write credentials, tokens and bound values to the
 * logs. <code>ui</code> stands for the UI security loggers.
 */
@Component
public class DebugLoggingCheck extends AbstractSecurityCheck {

	/**
	 * The loggers writing sensitive values at debug level.
	 */
	public static final List<String> LOGGERS = List.of("org.springframework.security",
			"org.ligoj.bootstrap.core.security", "org.hibernate.orm.jdbc.bind", "org.apache.cxf");

	/**
	 * Constructor with the check identity.
	 */
	public DebugLoggingCheck() {
		super("debug-logging", CheckCategory.SECRETS, 1, null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var verbose = new ArrayList<>(
				LOGGERS.stream().filter(name -> LoggerFactory.getLogger(name).isDebugEnabled()).toList());
		if (context.ui() != null && Boolean.TRUE.equals(context.ui().debug())) {
			verbose.add("ui");
		}
		return (verbose.isEmpty() ? CheckResult.pass(this) : CheckResult.fail(this)).withItems(verbose);
	}
}
