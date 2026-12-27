/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.runas;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.ligoj.bootstrap.resource.system.configuration.ConfigurationResource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Run-as policy. A run-as request is sent by an administrator on behalf of another user, with the
 * {@value #VIA_USER_HEADER} header naming the administrator: through an API key, or through the browser for a limited
 * time. Each setting is read from the Ligoj configuration, else from the Spring properties and the environment.
 */
@Component
public class RunAsPolicy {

	/**
	 * Setting of the longest browser run-as, in minutes. Zero, negative or invalid values disable the browser
	 * run-as.
	 */
	public static final String MAX_MINUTES = "ligoj.run-as.browser.max-minutes";

	/**
	 * Setting of the HTTP methods refused on any run-as request, browser or API key. Comma or space separated, empty
	 * by default: no restriction.
	 */
	public static final String RESTRICTED_METHODS = "ligoj.run-as.restricted-methods";

	/**
	 * Request header naming the administrator running as the authenticated user.
	 */
	public static final String VIA_USER_HEADER = "x-api-via-user";

	/**
	 * Default longest browser run-as, in minutes.
	 */
	public static final int DEFAULT_MAX_MINUTES = 20;

	/**
	 * Browser run-as durations offered when they do not exceed the longest one, in minutes.
	 */
	private static final List<Integer> STANDARD_DURATIONS = List.of(5, 10, 20);

	@Autowired
	ConfigurationResource configuration;

	/**
	 * Return the longest browser run-as.
	 *
	 * @return The duration in minutes, <code>0</code> when the browser run-as is disabled.
	 */
	public int getMaxMinutes() {
		final var value = StringUtils.trimToNull(configuration.get(MAX_MINUTES));
		if (value == null) {
			return DEFAULT_MAX_MINUTES;
		}
		// An invalid value fails closed
		return Math.max(0, NumberUtils.toInt(value, 0));
	}

	/**
	 * Return the browser run-as durations an administrator can choose: the standard ones up to the longest one, and
	 * the longest one.
	 *
	 * @return The ascending durations in minutes, empty when the browser run-as is disabled.
	 */
	public List<Integer> getDurations() {
		final var max = getMaxMinutes();
		final var result = new ArrayList<Integer>();
		STANDARD_DURATIONS.stream().filter(d -> d <= max).forEach(result::add);
		if (max > 0 && !result.contains(max)) {
			result.add(max);
		}
		return result;
	}

	/**
	 * Return the HTTP methods refused on any run-as request.
	 *
	 * @return The sorted upper case methods, empty when there is no restriction.
	 */
	public Set<String> getRestrictedMethods() {
		return Arrays.stream(StringUtils.split(Objects.toString(configuration.get(RESTRICTED_METHODS), "").toUpperCase(Locale.ROOT), ", \t\r\n"))
				.filter(m -> m.matches("[A-Z]+")).collect(Collectors.toCollection(TreeSet::new));
	}

	/**
	 * Indicate the HTTP method is refused on a run-as request.
	 *
	 * @param method The HTTP method, any case.
	 * @return <code>true</code> when the method is restricted.
	 */
	public boolean isRestricted(final String method) {
		return method != null && getRestrictedMethods().contains(method.toUpperCase(Locale.ROOT));
	}
}
