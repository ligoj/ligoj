/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.runas;

import java.util.Set;

/**
 * Granted browser run-as.
 *
 * @param user              The user to run as, as known by the identity provider.
 * @param by                The administrator running as this user.
 * @param minutes           The duration in minutes.
 * @param restrictedMethods The HTTP methods refused during this run-as.
 */
public record RunAsGrantVo(String user, String by, int minutes, Set<String> restrictedMethods) {
}
