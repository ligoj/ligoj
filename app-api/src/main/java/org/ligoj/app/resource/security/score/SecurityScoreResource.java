/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.List;
import java.util.Optional;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * Security score of the Ligoj configuration, for administrators. Computed at each request, never cached. Only the
 * administrator role has access, through its <code>.*</code> authorization.
 */
@Path("/system/security")
@Component
@Produces(MediaType.APPLICATION_JSON)
@Slf4j
public class SecurityScoreResource {

	/**
	 * Header carrying the UI container facts, set by the UI proxy on the score path only.
	 */
	public static final String UI_FACTS_HEADER = "X-Ligoj-Ui-Facts";

	/**
	 * All checks.
	 */
	@Autowired(required = false)
	@Setter
	private List<SecurityCheck> checks;

	@Autowired
	private PlatformTransactionManager transactionManager;

	/**
	 * Return the security score. Each check runs in its own read-only transaction: a failing check is reported
	 * <code>unknown</code> and does not affect the others.
	 *
	 * @param browser The browser scheme computed by the page: <code>https</code>, <code>http-loopback</code> or
	 *                <code>http</code>.
	 * @param uiFacts The UI container facts, absent when the request did not come through the UI proxy.
	 * @return The score and the check results.
	 */
	@GET
	@Path("score")
	public SecurityScoreVo score(@QueryParam("browser") final String browser,
			@HeaderParam(UI_FACTS_HEADER) final String uiFacts) {
		final var facts = UiFacts.parse(uiFacts);
		final var context = new ScoreContext(facts, browser);
		final var template = new TransactionTemplate(transactionManager);
		template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		template.setReadOnly(true);
		final var results = Optional.ofNullable(checks).orElse(List.of()).stream()
				.map(check -> evaluate(template, check, context)).toList();
		return ScoreCalculator.compute(results, facts != null);
	}

	private CheckResult evaluate(final TransactionTemplate template, final SecurityCheck check,
			final ScoreContext context) {
		try {
			return template.execute(status -> check.evaluate(context));
		} catch (final RuntimeException e) {
			// The message may quote a value: only the class is logged
			log.warn("Security check {} failed: {}", check.id(), e.getClass().getName());
			return CheckResult.unknown(check);
		}
	}
}
