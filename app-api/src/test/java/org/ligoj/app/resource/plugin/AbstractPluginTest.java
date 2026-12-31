/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.plugin;

import org.apache.commons.io.IOUtils;
import org.apache.hc.core5.http.HttpStatus;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static com.github.tomakehurst.wiremock.client.WireMock.*;

/**
 * Base test class for plugin search
 */
public abstract class AbstractPluginTest extends org.ligoj.bootstrap.AbstractServerTest {

	protected static final Integer PROXY_PORT = 8122;

	/**
	 * Stub the search of Maven Central with local JSON response files. Its "start" parameter is the index of the page.
	 * @param pages Optional response files, one per page. The default one is used when <code>null</code>.
	 * @throws IOException When the file cannot be read.
	 */
	protected void stubMavenCentral(final String... pages) throws IOException {
		final var files = pages == null || pages[0] == null ? new String[]{"search.json"} : pages;
		for (var page = 0; page < files.length; page++) {
			httpServer.stubFor(get(urlPathEqualTo("/solrsearch/select"))
					.withQueryParam("q", equalTo("g:org.ligoj.plugin"))
					.withQueryParam("rows", equalTo("200"))
					.withQueryParam("start", equalTo(String.valueOf(page)))
					.withQueryParam("wt", equalTo("json"))
					.willReturn(aResponse().withStatus(HttpStatus.SC_OK)
							.withBody(IOUtils.toString(new ClassPathResource("mock-server/maven-repo/" + files[page]).getInputStream(),
									StandardCharsets.UTF_8))));
		}
	}
}
