/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import java.util.List;

/**
 * The security score of the Ligoj configuration.
 *
 * @param score    The score from 0 to 100, after the caps. <code>null</code> when no check could be scored.
 * @param uncapped The weighted average before the caps.
 * @param grade    <code>good</code> from 80, <code>check</code> from 50, <code>bad</code> below.
 * @param cappedBy The identifier of the failing check whose cap lowered the score, <code>null</code> when no cap
 *                 applied.
 * @param uiFacts  The UI container facts were received.
 * @param checks   The check results, by category then identifier.
 */
public record SecurityScoreVo(Integer score, Integer uncapped, String grade, String cappedBy, boolean uiFacts,
		List<CheckResult> checks) {
}
