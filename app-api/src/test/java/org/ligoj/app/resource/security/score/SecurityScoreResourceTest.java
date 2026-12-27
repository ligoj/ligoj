/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score;

import static org.ligoj.app.resource.security.score.CheckStatus.FAIL;
import static org.ligoj.app.resource.security.score.CheckStatus.PASS;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.ligoj.app.AbstractServerTest;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;

/**
 * Test class of {@link SecurityScoreResource}
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/META-INF/spring/application-context-test.xml")
@Transactional
@Rollback
class SecurityScoreResourceTest extends AbstractServerTest {

	private SecurityScoreResource resource;

	@BeforeEach
	void prepare() {
		resource = new SecurityScoreResource();
		applicationContext.getAutowireCapableBeanFactory().autowireBean(resource);
	}

	private SecurityCheck check(final String id, final Function<ScoreContext, CheckResult> evaluate) {
		final var base = TestChecks.check(id, CheckCategory.PLATFORM, 1, null);
		return new SecurityCheck() {
			@Override
			public String id() {
				return id;
			}

			@Override
			public CheckCategory category() {
				return base.category();
			}

			@Override
			public int weight() {
				return 1;
			}

			@Override
			public CheckResult evaluate(final ScoreContext context) {
				return evaluate.apply(context);
			}
		};
	}

	private SecurityCheck fixed(final String id, final CheckStatus status) {
		return check(id, c -> new CheckResult(id, CheckCategory.PLATFORM, 1, status, status == PASS ? 1d : 0d, null,
				java.util.Map.of(), List.of(), 0));
	}

	@Test
	void aggregates() {
		resource.setChecks(List.of(fixed("a", PASS), fixed("b", FAIL)));
		final var vo = resource.score("https", "mode=Rest");
		Assertions.assertEquals(2, vo.checks().size());
		Assertions.assertTrue(vo.uiFacts());
		Assertions.assertEquals(50, vo.score());
	}

	@Test
	void checkErrorIsUnknown() {
		final var reads = new ArrayList<Long>();
		final var throwing = check("b", c -> {
			// A failing query in this check's own transaction
			em.createQuery("SELECT COUNT(x) FROM SystemUser x WHERE x.unknownField = 1").getSingleResult();
			throw new IllegalStateException("never reached");
		});
		final var reading = check("c", c -> {
			reads.add(em.createQuery("SELECT COUNT(x) FROM SystemUser x", Long.class).getSingleResult());
			return CheckResult.pass(fixed("c", PASS));
		});
		resource.setChecks(List.of(throwing, reading, check("d", c -> {
			throw new IllegalStateException("secret-value-never-logged");
		})));
		final var vo = resource.score(null, null);
		Assertions.assertEquals(CheckStatus.UNKNOWN, status(vo, "b"));
		Assertions.assertEquals(CheckStatus.UNKNOWN, status(vo, "d"));
		Assertions.assertEquals(PASS, status(vo, "c"));
		Assertions.assertEquals(1, reads.size());
		Assertions.assertFalse(vo.uiFacts());
		Assertions.assertEquals(100, vo.score());
		Assertions.assertEquals(CheckCategory.PLATFORM, vo.checks().getFirst().category());
	}

	private CheckStatus status(final SecurityScoreVo vo, final String id) {
		return vo.checks().stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow().status();
	}

	@Test
	void contextPassed() {
		final var seen = new ArrayList<String>();
		resource.setChecks(List.of(check("a", c -> {
			seen.add(c.ui().mode());
			seen.add(c.browser());
			return CheckResult.na(fixed("a", PASS));
		})));
		resource.score("http-loopback", "mode=Rest;mfa=true");
		Assertions.assertEquals(List.of("Rest", "http-loopback"), seen);
	}

	@Test
	void memoOnce() {
		final var counter = new AtomicInteger();
		final var values = new ArrayList<Integer>();
		final Function<ScoreContext, CheckResult> memo = c -> {
			values.add(c.memo("k", counter::incrementAndGet));
			return CheckResult.pass(fixed("m", PASS));
		};
		resource.setChecks(List.of(check("a", memo), check("b", memo)));
		resource.score(null, null);
		Assertions.assertEquals(List.of(1, 1), values);
		Assertions.assertEquals(1, counter.get());
	}

	@Test
	void memoNull() {
		final var context = new ScoreContext(null, null);
		final var counter = new AtomicInteger();
		Assertions.assertNull(context.memo("k", () -> {
			counter.incrementAndGet();
			return null;
		}));
		Assertions.assertNull(context.memo("k", counter::incrementAndGet));
		Assertions.assertEquals(1, counter.get());
	}

	@Test
	void noChecks() {
		resource.setChecks(null);
		Assertions.assertNull(resource.score(null, null).score());
	}

	@Test
	void injected() {
		Assertions.assertNotNull(applicationContext.getBean(SecurityScoreResource.class));
		Assertions.assertEquals("X-Ligoj-Ui-Facts", SecurityScoreResource.UI_FACTS_HEADER);
	}
}
