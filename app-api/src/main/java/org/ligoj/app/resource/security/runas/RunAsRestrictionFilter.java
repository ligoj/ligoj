/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.runas;

import java.io.IOException;
import java.util.Locale;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;

import lombok.extern.slf4j.Slf4j;

/**
 * Refuse the run-as requests whose HTTP method is restricted by the {@link RunAsPolicy}, browser or API key. Placed
 * after the filter authorizing the administrator named by the {@value RunAsPolicy#VIA_USER_HEADER} header. Not a Spring
 * bean: it would be registered twice, in the security chain and as a servlet filter.
 */
@Slf4j
public class RunAsRestrictionFilter implements Filter {

	private final RunAsPolicy policy;

	/**
	 * Build the filter.
	 *
	 * @param policy The run-as policy.
	 */
	public RunAsRestrictionFilter(final RunAsPolicy policy) {
		this.policy = policy;
	}

	@Override
	public void doFilter(final ServletRequest request, final ServletResponse response, final FilterChain chain)
			throws IOException, ServletException {
		final var httpRequest = (HttpServletRequest) request;
		final var method = httpRequest.getMethod().toUpperCase(Locale.ROOT);
		if (StringUtils.isNotBlank(httpRequest.getHeader(RunAsPolicy.VIA_USER_HEADER)) && policy.isRestricted(method)) {
			log.info("Run-as request {} refused by the policy", method);
			final var httpResponse = (HttpServletResponse) response;
			httpResponse.setStatus(HttpServletResponse.SC_FORBIDDEN);
			httpResponse.setContentType("application/json");
			httpResponse.setCharacterEncoding("UTF-8");
			// The method is made of letters only, as the restricted ones are
			httpResponse.getWriter().write("{\"code\":\"run-as-restricted\",\"parameters\":{\"method\":\"" + method + "\"}}");
			return;
		}
		chain.doFilter(request, response);
	}
}
