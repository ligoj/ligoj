/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import static org.ligoj.app.resource.security.score.CheckStatus.FAIL;
import static org.ligoj.app.resource.security.score.CheckStatus.NA;
import static org.ligoj.app.resource.security.score.CheckStatus.PARTIAL;
import static org.ligoj.app.resource.security.score.CheckStatus.PASS;
import static org.ligoj.app.resource.security.score.CheckStatus.UNKNOWN;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.ligoj.app.AbstractServerTest;
import org.ligoj.app.model.Node;
import org.ligoj.app.model.Parameter;
import org.ligoj.app.model.ParameterType;
import org.ligoj.app.model.ParameterValue;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.app.resource.security.score.UiFacts;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;

/**
 * Test class of the transport checks.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/META-INF/spring/application-context-test.xml")
@Transactional
@Rollback
class TransportChecksTest extends AbstractServerTest {

	@Autowired
	private BrowserHttpsCheck browser;

	@Autowired
	private UiToApiCheck uiToApi;

	@Autowired
	private UrlParametersCheck urls;

	@Autowired
	private ApiToDatabaseCheck apiToDatabase;

	@Autowired
	private DatabaseSuperuserCheck superuser;

	private Node service;

	@BeforeEach
	void prepare() {
		em.createQuery("DELETE FROM ParameterValue").executeUpdate();
		service = new Node();
		service.setId("service:test");
		service.setName("Test");
		em.persist(service);
		final var node = new Node();
		node.setId("service:test:n1");
		node.setName("N1");
		node.setRefined(service);
		em.persist(node);
	}

	private void value(final String parameterId, final boolean secured, final String data, final String external) {
		var parameter = em.find(Parameter.class, parameterId);
		if (parameter == null) {
			parameter = new Parameter();
			parameter.setId(parameterId);
			parameter.setOwner(service);
			parameter.setType(ParameterType.TEXT);
			parameter.setSecured(secured);
			em.persist(parameter);
		}
		final var value = new ParameterValue();
		value.setNode(em.find(Node.class, "service:test:n1"));
		value.setParameter(parameter);
		value.setData(data);
		value.setExternal(external);
		em.persist(value);
	}

	private ScoreContext ctx(final String header, final String scheme) {
		em.flush();
		return new ScoreContext(UiFacts.parse(header), scheme);
	}

	@Test
	void identity() {
		Assertions.assertEquals("browser-https", browser.id());
		Assertions.assertEquals(3, browser.weight());
		Assertions.assertEquals(50, browser.cap());
		Assertions.assertEquals("ui-to-api", uiToApi.id());
		Assertions.assertEquals(2, uiToApi.weight());
		Assertions.assertEquals("url-parameters", urls.id());
		Assertions.assertEquals(2, urls.weight());
		Assertions.assertEquals("api-to-database", apiToDatabase.id());
		Assertions.assertEquals(2, apiToDatabase.weight());
		Assertions.assertEquals("database-superuser", superuser.id());
		Assertions.assertEquals(2, superuser.weight());
		for (final var check : List.of(browser, uiToApi, urls, apiToDatabase, superuser)) {
			Assertions.assertEquals(CheckCategory.TRANSPORT, check.category());
		}
		for (final var check : List.of(uiToApi, urls, apiToDatabase, superuser)) {
			Assertions.assertNull(check.cap());
		}
	}

	@Test
	void browserHttps() {
		final var forwarded = browser.evaluate(ctx("scheme=http", "https"));
		Assertions.assertEquals(PASS, forwarded.status());
		Assertions.assertEquals(Boolean.FALSE, forwarded.details().get("forwardedProto"));
		Assertions.assertEquals(Boolean.TRUE, browser.evaluate(ctx("scheme=https", "https")).details().get("forwardedProto"));
		Assertions.assertNull(browser.evaluate(ctx(null, "https")).details().get("forwardedProto"));
		Assertions.assertNull(browser.evaluate(ctx("mode=Rest", "https")).details().get("forwardedProto"));
		final var loopback = browser.evaluate(ctx(null, "http-loopback"));
		Assertions.assertEquals(PARTIAL, loopback.status());
		Assertions.assertEquals(0.5, loopback.ratio());
		final var fail = browser.evaluate(ctx(null, "http"));
		Assertions.assertEquals(FAIL, fail.status());
		Assertions.assertEquals(50, fail.cap());
		Assertions.assertEquals(PASS, browser.evaluate(ctx("scheme=https", null)).status());
		Assertions.assertEquals(PARTIAL, browser.evaluate(ctx("scheme=http;client=loopback", null)).status());
		Assertions.assertEquals(FAIL, browser.evaluate(ctx("scheme=http;client=remote", null)).status());
		Assertions.assertEquals(UNKNOWN, browser.evaluate(ctx(null, null)).status());
		Assertions.assertEquals(UNKNOWN, browser.evaluate(ctx("mode=Rest", null)).status());
		Assertions.assertEquals(UNKNOWN, browser.evaluate(ctx(null, "ftp")).status());
	}

	@Test
	void uiToApi() {
		Assertions.assertEquals(PASS, uiToApi.evaluate(ctx("endpoint=https", null)).status());
		final var partial = uiToApi.evaluate(ctx("endpoint=http-private", null));
		Assertions.assertEquals(PARTIAL, partial.status());
		Assertions.assertEquals(0.5, partial.ratio());
		Assertions.assertEquals(FAIL, uiToApi.evaluate(ctx("endpoint=http-public", null)).status());
		Assertions.assertEquals(UNKNOWN, uiToApi.evaluate(ctx("endpoint=other", null)).status());
		Assertions.assertEquals(UNKNOWN, uiToApi.evaluate(ctx("mode=Rest", null)).status());
		Assertions.assertEquals(UNKNOWN, uiToApi.evaluate(ctx(null, null)).status());
	}

	@Test
	void urlParameters() {
		value("service:test:url", false, "https://a.example.com", null);
		value("service:test:api-url", false, "http://b.example.com/api", null);
		value("service:test:ldap", false, "ldap://ldap.example.com", null);
		value("service:test:local", false, "http://localhost:8080", null);
		final var r = urls.evaluate(ctx(null, null));
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(1d / 3, r.ratio(), 1e-9);
		Assertions.assertEquals(List.of("service:test:n1 service:test:api-url", "service:test:n1 service:test:ldap"),
				r.items());
	}

	@Test
	void urlEdgeCases() {
		value("service:test:a", false, " HTTP://x.example.com ", null);
		value("service:test:b", false, "see http://x.example.com in docs", null);
		value("service:test:c", false, "LDAPS://x.example.com", null);
		value("service:test:d", true, "http://secured.example.com", null);
		value("service:test:e", false, "http://external.example.com", "master");
		value("service:test:f", false, null, null);
		value("service:test:g", false, "ftp://[::1]/x", null);
		value("service:test:h", false, "ftps://x.example.com", null);
		final var r = urls.evaluate(ctx(null, null));
		Assertions.assertEquals(2d / 3, r.ratio(), 1e-9);
		Assertions.assertEquals(List.of("service:test:n1 service:test:a"), r.items());
	}

	@Test
	void urlNone() {
		Assertions.assertEquals(NA, urls.evaluate(ctx(null, null)).status());
	}

	private DatabaseProbe probe(final Optional<Boolean> tls, final Optional<Boolean> superuser, final String url) {
		final var probe = Mockito.mock(DatabaseProbe.class);
		Mockito.when(probe.tls()).thenReturn(tls);
		Mockito.when(probe.superuser()).thenReturn(superuser);
		Mockito.when(probe.url()).thenReturn(url);
		return probe;
	}

	private ApiToDatabaseCheck apiToDatabase(final Optional<Boolean> tls, final String url) {
		final var check = new ApiToDatabaseCheck();
		check.setProbe(probe(tls, Optional.empty(), url));
		return check;
	}

	@Test
	void apiToDatabase() {
		Assertions.assertEquals(PASS, apiToDatabase(Optional.of(true), "jdbc:postgresql://db.example.com/ligoj").evaluate(ctx(null, null)).status());
		final var partial = apiToDatabase(Optional.of(false), "jdbc:postgresql://ligoj-db:5432/ligoj").evaluate(ctx(null, null));
		Assertions.assertEquals(PARTIAL, partial.status());
		Assertions.assertEquals(0.5, partial.ratio());
		Assertions.assertEquals(FAIL, apiToDatabase(Optional.of(false), "jdbc:postgresql://db.example.com/ligoj").evaluate(ctx(null, null)).status());
		Assertions.assertEquals(FAIL, apiToDatabase(Optional.of(false), null).evaluate(ctx(null, null)).status());
		Assertions.assertEquals(UNKNOWN, apiToDatabase(Optional.empty(), null).evaluate(ctx(null, null)).status());
	}

	@Test
	void apiToDatabaseHsql() {
		// The test database is HSQL: no TLS information
		Assertions.assertEquals(UNKNOWN, apiToDatabase.evaluate(ctx(null, null)).status());
		Assertions.assertEquals(UNKNOWN, superuser.evaluate(ctx(null, null)).status());
	}

	private DatabaseSuperuserCheck superuser(final Optional<Boolean> value) {
		final var check = new DatabaseSuperuserCheck();
		check.setProbe(probe(Optional.empty(), value, null));
		return check;
	}

	@Test
	void superuser() {
		Assertions.assertEquals(FAIL, superuser(Optional.of(true)).evaluate(ctx(null, null)).status());
		Assertions.assertEquals(PASS, superuser(Optional.of(false)).evaluate(ctx(null, null)).status());
		Assertions.assertEquals(UNKNOWN, superuser(Optional.empty()).evaluate(ctx(null, null)).status());
	}
}
