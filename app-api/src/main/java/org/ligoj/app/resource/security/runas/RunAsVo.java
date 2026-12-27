/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.runas;

/**
 * Browser run-as request.
 *
 * @param user    The user to run as.
 * @param minutes The duration in minutes.
 */
public record RunAsVo(String user, int minutes) {
}
