/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.metrics;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.ligoj.app.AbstractServerTest;
import org.ligoj.app.resource.security.score.check.Admins;
import org.ligoj.bootstrap.model.system.SystemUser;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;

/**
 * Test class of {@link UserMetrics}.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/META-INF/spring/application-context-test.xml")
@Transactional
@Rollback
class UserMetricsTest extends AbstractServerTest {

	private UserMetrics metrics;

	private Admins admins;

	@BeforeEach
	void prepare() {
		em.createQuery("DELETE FROM SystemApiToken").executeUpdate();
		em.createQuery("DELETE FROM SystemRoleAssignment").executeUpdate();
		em.createQuery("DELETE FROM SystemUser").executeUpdate();
		admins = Mockito.mock(Admins.class);
		Mockito.when(admins.logins(ArgumentMatchers.any())).thenReturn(List.of());
		metrics = new UserMetrics();
		applicationContext.getAutowireCapableBeanFactory().autowireBean(metrics);
		metrics.setAdmins(admins);
	}

	private void user(final String login, final Integer daysAgo) {
		final var user = new SystemUser();
		user.setLogin(login);
		user.setLastConnection(daysAgo == null ? null : Instant.now().minus(daysAgo, ChronoUnit.DAYS));
		em.persist(user);
	}

	@Test
	void noUser() {
		Assertions.assertEquals(new UserMetricsVo(0, 0, new UserMetricsVo.Logins(0, List.of()),
				new UserMetricsVo.Logins(0, List.of()), 0, new UserMetricsVo.Logins(0, List.of())), metrics.compute());
	}

	@Test
	void compute() {
		user("today", 0);
		user("month", 29);
		user("quarter", 90);
		user("dormant-recent", 181);
		user("dormant-old", 400);
		user("prepared", null);
		Mockito.when(admins.logins(ArgumentMatchers.any())).thenReturn(List.of("absent", "prepared", "today"));
		final var vo = metrics.compute();
		Assertions.assertEquals(6, vo.total());
		Assertions.assertEquals(2, vo.active());
		Assertions.assertEquals(new UserMetricsVo.Logins(2, List.of("dormant-old", "dormant-recent")), vo.dormant(),
				"The oldest first");
		Assertions.assertEquals(new UserMetricsVo.Logins(1, List.of("prepared")), vo.never());
		Assertions.assertEquals(3, vo.admins());
		Assertions.assertEquals(new UserMetricsVo.Logins(2, List.of("absent", "prepared")), vo.absentAdmins(),
				"Without account, or with an account never used");
	}

	/**
	 * The lists are limited, not their counts.
	 */
	@Test
	void limit() {
		IntStream.range(0, 25).forEach(i -> user("user%02d".formatted(i), 500 - i));
		Mockito.when(admins.logins(ArgumentMatchers.any()))
				.thenReturn(IntStream.range(0, 30).mapToObj("admin%02d"::formatted).toList());
		final var vo = metrics.compute();
		Assertions.assertEquals(25, vo.dormant().count());
		Assertions.assertEquals(20, vo.dormant().logins().size());
		Assertions.assertEquals("user00", vo.dormant().logins().getFirst());
		Assertions.assertEquals(30, vo.absentAdmins().count());
		Assertions.assertEquals(20, vo.absentAdmins().logins().size());
	}
}
