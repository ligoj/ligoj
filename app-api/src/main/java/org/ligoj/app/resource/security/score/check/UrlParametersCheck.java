/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import java.util.Locale;
import java.util.Map;

import org.ligoj.app.resource.security.score.AbstractSecurityCheck;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.CheckResult;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.app.resource.security.score.HostClass;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * URLs stored in the parameter values use a secure scheme: <code>https</code>, <code>ldaps</code>, <code>ftps</code>.
 * Plain URLs to the local machine are ignored. Only values that start with a URL count.
 */
@Component
public class UrlParametersCheck extends AbstractSecurityCheck {

	private static final Map<String, Boolean> SCHEMES = Map.of("http://", false, "https://", true, "ldap://", false,
			"ldaps://", true, "ftp://", false, "ftps://", true);

	@Autowired
	private ParameterRows rows;

	/**
	 * Constructor with the check identity.
	 */
	public UrlParametersCheck() {
		super("url-parameters", CheckCategory.TRANSPORT, 2, null);
	}

	private static Boolean secure(final String data) {
		final var url = data.trim().toLowerCase(Locale.ROOT);
		return SCHEMES.entrySet().stream().filter(e -> url.startsWith(e.getKey())).map(Map.Entry::getValue)
				.findFirst().orElse(null);
	}

	@Override
	public CheckResult evaluate(final ScoreContext context) {
		final var urls = rows.all(context).stream()
				.filter(r -> !r.secured() && r.external() == null && r.data() != null && secure(r.data()) != null)
				.filter(r -> secure(r.data()) || !HostClass.isLoopback(HostClass.hostOf(r.data()))).toList();
		final var plain = urls.stream().filter(r -> !secure(r.data())).map(ParameterRow::item).toList();
		return CheckResult.ratio(this, urls.size() - plain.size(), urls.size()).withDetails(Map.of("urls", urls.size()))
				.withItems(plain);
	}
}
