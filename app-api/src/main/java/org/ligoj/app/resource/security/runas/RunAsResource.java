/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.runas;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.apache.commons.lang3.StringUtils;
import org.ligoj.app.iam.IamProvider;
import org.ligoj.bootstrap.core.resource.BusinessException;
import org.ligoj.bootstrap.core.security.SecurityHelper;
import org.ligoj.bootstrap.core.validation.ValidationJsonException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * Browser run-as: an administrator acts as another user for a limited time. This resource only checks and audits the
 * request, the UI container holds the granted run-as in the HTTP session and sends the run-as requests.
 */
@Path("/system/security/run-as")
@Component
@Produces(MediaType.APPLICATION_JSON)
@Slf4j
public class RunAsResource {

	@Autowired
	RunAsPolicy policy;

	@Autowired
	SecurityHelper securityHelper;

	@Autowired
	IamProvider[] iamProvider;

	/**
	 * Return the run-as policy.
	 *
	 * @return The run-as policy.
	 */
	@GET
	public RunAsPolicyVo getPolicy() {
		return new RunAsPolicyVo(policy.getMaxMinutes(), policy.getDurations(), policy.getRestrictedMethods());
	}

	/**
	 * Check and audit a browser run-as request of the current administrator.
	 *
	 * @param viaUser The administrator already running as the current user, if any. A run-as request cannot start
	 *                another run-as.
	 * @param request The user to run as and the duration.
	 * @return The granted run-as.
	 */
	@POST
	@Consumes(MediaType.APPLICATION_JSON)
	public RunAsGrantVo start(@HeaderParam(RunAsPolicy.VIA_USER_HEADER) final String viaUser, final RunAsVo request) {
		final var login = securityHelper.getLogin();
		final var max = policy.getMaxMinutes();
		if (StringUtils.isNotBlank(viaUser) || max <= 0 || !securityHelper.isAdmin()) {
			log.warn("Run-as refused to {}", login);
			throw new ForbiddenException();
		}
		final var user = request == null ? null : StringUtils.trimToNull(request.user());
		if (user == null) {
			throw new ValidationJsonException("user", "NotBlank");
		}
		if (user.equalsIgnoreCase(login)) {
			throw new ValidationJsonException("user", "run-as-self");
		}
		final var found = iamProvider[0].getConfiguration().getUserRepository().findById(user);
		if (found == null) {
			throw new ValidationJsonException("user", BusinessException.KEY_UNKNOWN_ID);
		}
		final var minutes = request.minutes();
		if (minutes < 1) {
			throw new ValidationJsonException("minutes", "Min", "value", 1);
		}
		if (minutes > max) {
			throw new ValidationJsonException("minutes", "Max", "value", max);
		}
		log.info("Run-as {} for {} minutes started by {}", found.getId(), minutes, login);
		return new RunAsGrantVo(found.getId(), login, minutes, policy.getRestrictedMethods());
	}
}
