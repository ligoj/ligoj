/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.runas;

import java.util.List;
import java.util.Set;

/**
 * Run-as policy, as the browser presents it.
 *
 * @param maxMinutes        The longest browser run-as in minutes, <code>0</code> when disabled.
 * @param durations         The durations an administrator can choose, in minutes.
 * @param restrictedMethods The HTTP methods refused on any run-as request.
 */
public record RunAsPolicyVo(int maxMinutes, List<Integer> durations, Set<String> restrictedMethods) {
}
