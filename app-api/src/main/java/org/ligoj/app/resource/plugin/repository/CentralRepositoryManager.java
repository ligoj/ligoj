/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.plugin.repository;

import org.ligoj.bootstrap.core.curl.CurlProcessor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import javax.cache.annotation.CacheRemoveAll;
import javax.cache.annotation.CacheResult;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Maven central repository.
 */
@Component
public class CentralRepositoryManager extends AbstractRemoteRepositoryManager {

	private static final String DEFAULT_ARTIFACT_URL = "https://repo.maven.apache.org/maven2/";
	private static final String DEFAULT_GROUP_ID = "org.ligoj.plugin";

	/**
	 * Search API of Maven Central.
	 *
	 * @see <a href="https://central.sonatype.org/search/rest-api-guide/">REST API guide</a>
	 */
	private static final String DEFAULT_SEARCH_URL = "https://central.sonatype.com/solrsearch/select";

	/**
	 * Number of artifacts of a page.
	 */
	private static final int PAGE_SIZE = 200;

	@Override
	public String getId() {
		return "central";
	}

	@CacheResult(cacheName = "plugins-last-version-central")
	public Map<String, Artifact> getLastPluginVersions() {
		final var result = new HashMap<String, Artifact>();
		try (var processor = new CurlProcessor(getSearchProxyHost(), getSearchProxyPort())) {
			final var baseUrl = getSearchUrl(DEFAULT_SEARCH_URL);
			final var url = baseUrl + (baseUrl.contains("?") ? "&" : "?") + "q=g:" + getGroupId(DEFAULT_GROUP_ID) + "&rows=" + PAGE_SIZE
					+ "&wt=json&start=";
			final var jsonMapper = new ObjectMapper();
			// For this API, "start" is the index of the page, not the one of the first artifact
			var page = 0;
			int total;
			CentralSearchResult[] artifacts;
			do {
				final var searchResult = Objects.toString(processor.get(url + page, "Accept:application/json"),
						"{\"response\":{\"numFound\":0,\"docs\":[]}}");
				final var response = jsonMapper.readTree(searchResult).at("/response");
				total = response.at("/numFound").asInt();
				artifacts = jsonMapper.treeToValue(response.at("/docs"), CentralSearchResult[].class);
				for (final var artifact : artifacts) {
					result.put(artifact.getArtifact(), new ArtifactVo(artifact));
				}
				page++;
			} while (artifacts.length > 0 && result.size() < total);
		}
		return result;
	}

	@Override
	public InputStream getArtifactInputStream(String groupId, String artifact, String version, final String classifier) throws IOException {
		return getArtifactInputStream(groupId, artifact, version, DEFAULT_ARTIFACT_URL, classifier);
	}

	@Override
	@CacheRemoveAll(cacheName = "plugins-last-version-central")
	public void invalidateLastPluginVersions() {
		// Nothing to do
	}

}
