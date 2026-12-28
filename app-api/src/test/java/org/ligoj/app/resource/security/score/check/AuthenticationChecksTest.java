/*
 * Licensed under MIT (https://github.com/ligoj/ligoj/blob/master/LICENSE)
 */
package org.ligoj.app.resource.security.score.check;

import static org.ligoj.app.resource.security.score.CheckStatus.FAIL;
import static org.ligoj.app.resource.security.score.CheckStatus.NA;
import static org.ligoj.app.resource.security.score.CheckStatus.PARTIAL;
import static org.ligoj.app.resource.security.score.CheckStatus.PASS;
import static org.ligoj.app.resource.security.score.CheckStatus.UNKNOWN;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.HashMap;
import java.util.Set;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.ligoj.app.AbstractServerTest;
import org.ligoj.app.iam.GroupOrg;
import org.ligoj.app.iam.IGroupRepository;
import org.ligoj.app.iam.IamConfiguration;
import org.ligoj.app.iam.IamProvider;
import org.ligoj.app.iam.IUserRepository;
import org.ligoj.app.iam.empty.EmptyUserRepository;
import org.ligoj.app.resource.security.score.CheckCategory;
import org.ligoj.app.resource.security.score.ScoreContext;
import org.ligoj.app.resource.security.score.UiFacts;
import org.ligoj.bootstrap.model.system.SystemApiToken;
import org.ligoj.bootstrap.model.system.SystemAuthorization;
import org.ligoj.bootstrap.model.system.SystemAuthorization.AuthorizationType;
import org.ligoj.bootstrap.model.system.SystemMfaDevice;
import org.ligoj.bootstrap.model.system.SystemRole;
import org.ligoj.bootstrap.model.system.SystemRoleAssignment;
import org.ligoj.bootstrap.model.system.SystemUser;
import org.ligoj.bootstrap.resource.system.configuration.ConfigurationResource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.annotation.Transactional;

/**
 * Test class of the authentication checks.
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = "classpath:/META-INF/spring/application-context-test.xml")
@Transactional
@Rollback
class AuthenticationChecksTest extends AbstractServerTest {

	private static final String INITIAL_ACTION = "ligoj.initial.user.action";

	private static final String INITIAL_USER = "ligoj.initial.user.name";

	private static final String INITIAL_TOKEN = "ligoj.initial.user.token.name";

	@Autowired
	private LoginModeCheck loginMode;

	@Autowired
	private MfaCheck mfa;

	@Autowired
	private MfaAdminsCheck mfaAdmins;

	@Autowired
	private AdminsCheck admins;

	@Autowired
	private ApiTokensCheck apiTokens;

	@Autowired
	private SessionCookieCheck sessionCookie;

	@Autowired
	private Admins adminLogins;

	@Autowired
	private UserRoleAdminCheck userRoleAdmin;

	@Autowired
	private AdminApiTokensCheck adminApiTokens;

	@Autowired
	private InitialTokenCheck initialToken;

	@Autowired
	private MixedPermissionsCheck mixedPermissions;

	@Autowired
	private ConfigurationResource configuration;

	private IamProvider[] iamProvider;

	private SystemRole admin;

	@AfterEach
	void restoreIam() {
		adminLogins.setIamProvider(iamProvider);
		// The configuration cache survives the rollback
		for (final var name : List.of(INITIAL_ACTION, INITIAL_USER, INITIAL_TOKEN)) {
			configuration.delete(name);
		}
	}

	private SystemRole role(final String name) {
		final var existing = em.createQuery("FROM SystemRole WHERE name = :name", SystemRole.class)
				.setParameter("name", name).getResultList();
		if (!existing.isEmpty()) {
			return existing.getFirst();
		}
		final var role = new SystemRole();
		role.setName(name);
		em.persist(role);
		return role;
	}

	private void authorization(final SystemRole role, final AuthorizationType type, final String pattern,
			final String method) {
		final var authorization = new SystemAuthorization();
		authorization.setRole(role);
		authorization.setType(type);
		authorization.setPattern(pattern);
		authorization.setMethod(method);
		em.persist(authorization);
	}

	private IamProvider provider(final IUserRepository repository) {
		final var iamConfiguration = new IamConfiguration();
		iamConfiguration.setUserRepository(repository);
		final var provider = Mockito.mock(IamProvider.class);
		Mockito.when(provider.getConfiguration()).thenReturn(iamConfiguration);
		return provider;
	}

	/**
	 * Identity provider with the given groups, keyed by their normalized identifier.
	 */
	private void groups(final GroupOrg... groups) {
		final var repository = Mockito.mock(IGroupRepository.class);
		final var all = new HashMap<String, GroupOrg>();
		for (final var group : groups) {
			all.put(group.getId(), group);
		}
		Mockito.when(repository.findAll()).thenReturn(all);
		final var configuration = new IamConfiguration();
		configuration.setGroupRepository(repository);
		final var provider = Mockito.mock(IamProvider.class);
		Mockito.when(provider.getConfiguration()).thenReturn(configuration);
		adminLogins.setIamProvider(new IamProvider[] { provider });
	}

	@BeforeEach
	void prepare() {
		iamProvider = adminLogins.getIamProvider();
		for (final var entity : List.of("SystemRoleAssignment", "SystemAuthorization", "SystemApiToken",
				"SystemMfaDevice")) {
			em.createQuery("DELETE FROM " + entity).executeUpdate();
		}
		admin = new SystemRole();
		admin.setName("SCORE-ADMIN");
		em.persist(admin);
		final var authorization = new SystemAuthorization();
		authorization.setRole(admin);
		authorization.setPattern(".*");
		authorization.setType(AuthorizationType.API);
		em.persist(authorization);

		// A role with a narrower API pattern is not administrator
		final var other = new SystemRole();
		other.setName("SCORE-OTHER");
		em.persist(other);
		final var narrow = new SystemAuthorization();
		narrow.setRole(other);
		narrow.setPattern("^rest/system.*");
		narrow.setType(AuthorizationType.API);
		em.persist(narrow);
		assign(other, user("dave"));
	}

	private SystemUser user(final String login) {
		var user = em.find(SystemUser.class, login);
		if (user == null) {
			user = new SystemUser();
			user.setLogin(login);
			em.persist(user);
		}
		return user;
	}

	private void assign(final SystemRole role, final SystemUser user) {
		final var assignment = new SystemRoleAssignment();
		assignment.setRole(role);
		assignment.setUser(user);
		em.persist(assignment);
	}

	private void admins(final String... logins) {
		for (final var login : logins) {
			assign(admin, user(login));
		}
	}

	private void device(final String login) {
		final var device = new SystemMfaDevice();
		device.setUser(login);
		device.setName("phone");
		device.setSecret("encrypted-seed");
		em.persist(device);
	}

	private void token(final String login, final String name, final Instant expiration) {
		final var token = new SystemApiToken();
		token.setUser(login);
		token.setName(name);
		token.setToken("token-value-" + name);
		token.setHash("hash-" + name);
		token.setExpiration(expiration);
		em.persist(token);
	}

	private ScoreContext ctx(final String header) {
		return new ScoreContext(UiFacts.parse(header), null);
	}

	@Test
	void identity() {
		Assertions.assertEquals("login-mode", loginMode.id());
		Assertions.assertEquals(3, loginMode.weight());
		Assertions.assertEquals(20, loginMode.cap());
		Assertions.assertEquals(CheckCategory.AUTHENTICATION, loginMode.category());
		Assertions.assertEquals("mfa", mfa.id());
		Assertions.assertEquals(2, mfa.weight());
		Assertions.assertNull(mfa.cap());
		Assertions.assertEquals("mfa-admins", mfaAdmins.id());
		Assertions.assertEquals(3, mfaAdmins.weight());
		Assertions.assertEquals("admins", admins.id());
		Assertions.assertEquals(1, admins.weight());
		Assertions.assertEquals("api-tokens", apiTokens.id());
		Assertions.assertEquals(1, apiTokens.weight());
		Assertions.assertEquals("session-cookie", sessionCookie.id());
		Assertions.assertEquals(1, sessionCookie.weight());
		for (final var check : List.of(mfa, mfaAdmins, admins, apiTokens, sessionCookie)) {
			Assertions.assertEquals(CheckCategory.AUTHENTICATION, check.category());
		}
	}

	@Test
	void loginMode() {
		Assertions.assertEquals(UNKNOWN, loginMode.evaluate(ctx(null)).status());
		Assertions.assertEquals(UNKNOWN, loginMode.evaluate(ctx("mfa=true")).status());
		final var trusted = loginMode.evaluate(ctx("mode=Trusted"));
		Assertions.assertEquals(FAIL, trusted.status());
		Assertions.assertEquals(20, trusted.cap());
		Assertions.assertEquals("Trusted", trusted.details().get("mode"));
		Assertions.assertEquals(PASS, loginMode.evaluate(ctx("mode=Rest")).status());
		Assertions.assertEquals(PASS, loginMode.evaluate(ctx("mode=OAuth2Bff")).status());
	}

	@Test
	void mfa() {
		Assertions.assertEquals(NA, mfa.evaluate(ctx("mode=OAuth2Bff;mfa=false")).status());
		Assertions.assertEquals(NA, mfa.evaluate(ctx("mode=Rest;preauth=true;mfa=false")).status());
		Assertions.assertEquals(PASS, mfa.evaluate(ctx("mode=Rest;preauth=false;mfa=true")).status());
		Assertions.assertEquals(FAIL, mfa.evaluate(ctx("mode=Rest;preauth=false;mfa=false")).status());
		Assertions.assertEquals(UNKNOWN, mfa.evaluate(ctx("mode=Rest")).status());
		Assertions.assertEquals(UNKNOWN, mfa.evaluate(ctx(null)).status());
	}

	@Test
	void mfaAdmins() {
		admins("alice", "bob", "carol");
		device("alice");
		device("dave");
		final var r = mfaAdmins.evaluate(ctx("mode=Rest;preauth=false;mfa=true"));
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(1d / 3, r.ratio(), 1e-9);
		Assertions.assertEquals(List.of("bob", "carol"), r.items());
		Assertions.assertEquals(2, r.total());
		Assertions.assertEquals(NA, mfaAdmins.evaluate(ctx("mode=Rest;preauth=false;mfa=false")).status());
		Assertions.assertEquals(NA, mfaAdmins.evaluate(ctx("mode=OAuth2Bff;mfa=true")).status());
		Assertions.assertEquals(UNKNOWN, mfaAdmins.evaluate(ctx(null)).status());
		Assertions.assertEquals(UNKNOWN, mfaAdmins.evaluate(ctx("mode=Rest")).status());
	}

	@Test
	void mfaAdminsAll() {
		admins("alice");
		device("alice");
		Assertions.assertEquals(PASS, mfaAdmins.evaluate(ctx("mode=Rest;mfa=true")).status());
	}

	@Test
	void mfaAdminsNone() {
		Assertions.assertEquals(NA, mfaAdmins.evaluate(ctx("mode=Rest;preauth=false;mfa=true")).status());
	}

	@Test
	void mfaAdminsNoAdminRole() {
		em.createQuery("DELETE FROM SystemAuthorization").executeUpdate();
		Assertions.assertEquals(NA, mfaAdmins.evaluate(ctx("mode=Rest;mfa=true")).status());
	}

	/**
	 * plugin-id grants each identity group of a user as a role, in its exact, upper and lower case forms.
	 */
	@Test
	void adminsFromGroups() {
		admins("alice");
		groups(new GroupOrg("cn=score-admin", "Score-Admin", Set.of("erin", "alice")),
				new GroupOrg("cn=score-other", "Score-Other", Set.of("frank")),
				new GroupOrg("cn=empty", "Empty", null));
		final var r = admins.evaluate(ctx(null));
		Assertions.assertEquals(PASS, r.status());
		Assertions.assertEquals(List.of("alice", "erin"), r.items());
		Assertions.assertEquals(2, r.details().get("admins"));

		// erin, an administrator through the group only, has no MFA device
		device("alice");
		final var m = mfaAdmins.evaluate(ctx("mode=Rest;mfa=true"));
		Assertions.assertEquals(PARTIAL, m.status());
		Assertions.assertEquals(List.of("erin"), m.items());
	}

	@Test
	void adminsOnlyFromGroups() {
		groups(new GroupOrg("cn=score-admin", "SCORE-ADMIN", Set.of("erin")));
		Assertions.assertEquals(List.of("erin"), admins.evaluate(ctx(null)).items());
	}

	@Test
	void adminsNoIam() {
		admins("alice");
		adminLogins.setIamProvider(null);
		Assertions.assertEquals(List.of("alice"), admins.evaluate(ctx(null)).items());
		adminLogins.setIamProvider(new IamProvider[0]);
		Assertions.assertEquals(List.of("alice"), admins.evaluate(ctx(null)).items());
	}

	@Test
	void adminsFew() {
		admins("alice", "bob", "carol");
		final var r = admins.evaluate(ctx(null));
		Assertions.assertEquals(PASS, r.status());
		Assertions.assertEquals(List.of("alice", "bob", "carol"), r.items());
		Assertions.assertEquals(3, r.details().get("admins"));
	}

	@Test
	void adminsSome() {
		admins("alice", "bob", "carol", "dave");
		final var r = admins.evaluate(ctx(null));
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(0.5, r.ratio());
	}

	@Test
	void adminsMany() {
		admins(IntStream.range(0, 11).mapToObj(i -> "user" + i).toArray(String[]::new));
		Assertions.assertEquals(FAIL, admins.evaluate(ctx(null)).status());
	}

	@Test
	void adminsTen() {
		admins(IntStream.range(0, 10).mapToObj(i -> "user" + i).toArray(String[]::new));
		Assertions.assertEquals(PARTIAL, admins.evaluate(ctx(null)).status());
	}

	@Test
	void adminsNone() {
		Assertions.assertEquals(NA, admins.evaluate(ctx(null)).status());
	}

	@Test
	void apiTokens() {
		final var now = Instant.now();
		token("alice", "near", now.plus(30, ChronoUnit.DAYS));
		token("alice", "far", now.plus(400, ChronoUnit.DAYS));
		token("alice", "never", null);
		final var r = apiTokens.evaluate(ctx(null));
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(1d / 3, r.ratio(), 1e-9);
		Assertions.assertEquals(List.of("alice:far", "alice:never"), r.items());
		Assertions.assertFalse(r.toString().contains("token-value"));
		Assertions.assertFalse(r.toString().contains("hash-"));
	}

	@Test
	void apiTokensExpired() {
		token("bob", "old", Instant.now().minus(3, ChronoUnit.DAYS));
		Assertions.assertEquals(PASS, apiTokens.evaluate(ctx(null)).status());
	}

	@Test
	void apiTokensNone() {
		Assertions.assertEquals(NA, apiTokens.evaluate(ctx(null)).status());
	}

	@Test
	void sessionCookie() {
		Assertions.assertEquals(PASS, sessionCookie.evaluate(ctx("cookie=true")).status());
		Assertions.assertEquals(FAIL, sessionCookie.evaluate(ctx("cookie=false")).status());
		Assertions.assertEquals(UNKNOWN, sessionCookie.evaluate(ctx("mode=Rest")).status());
		Assertions.assertEquals(UNKNOWN, sessionCookie.evaluate(ctx(null)).status());
	}

	@Test
	void sessionCookieAttributes() {
		Assertions.assertEquals(PASS,
				sessionCookie.evaluate(ctx("cookie=true;httponly=true;samesite=lax")).status());
		Assertions.assertEquals(PASS,
				sessionCookie.evaluate(ctx("cookie=true;httponly=true;samesite=unset")).status());
		final var r = sessionCookie.evaluate(ctx("cookie=false;httponly=false;samesite=None"));
		Assertions.assertEquals(FAIL, r.status());
		Assertions.assertEquals(List.of("http-only", "same-site", "secure"), r.items());
		Assertions.assertEquals(List.of("same-site"),
				sessionCookie.evaluate(ctx("cookie=true;samesite=none")).items());
		Assertions.assertEquals(List.of("secure"), sessionCookie.evaluate(ctx("cookie=false")).items());
	}

	private UiChecks uiChecks() {
		return new UiChecks(new MaxSessionsCheck(), new ApiKeyLoginCheck(), new PreauthCredentialsCheck());
	}

	private record UiChecks(MaxSessionsCheck maxSessions, ApiKeyLoginCheck apiKeyLogin,
			PreauthCredentialsCheck preauthCredentials) {
	}

	@Test
	void identityUi() {
		final var checks = uiChecks();
		Assertions.assertEquals("max-sessions", checks.maxSessions().id());
		Assertions.assertEquals("api-key-login", checks.apiKeyLogin().id());
		Assertions.assertEquals("preauth-credentials", checks.preauthCredentials().id());
		for (final var check : List.of(checks.maxSessions(), checks.apiKeyLogin(), checks.preauthCredentials())) {
			Assertions.assertEquals(CheckCategory.AUTHENTICATION, check.category(), check.id());
			Assertions.assertEquals(1, check.weight(), check.id());
			Assertions.assertNull(check.cap(), check.id());
		}
	}

	@Test
	void maxSessions() {
		final var check = uiChecks().maxSessions();
		final var r = check.evaluate(ctx("sessions=1"));
		Assertions.assertEquals(PASS, r.status());
		Assertions.assertEquals(1, r.details().get("sessions"));
		Assertions.assertEquals(PARTIAL, check.evaluate(ctx("sessions=3")).status());
		Assertions.assertEquals(0.5, check.evaluate(ctx("sessions=3")).ratio());
		Assertions.assertEquals(FAIL, check.evaluate(ctx("sessions=-1")).status());
		Assertions.assertEquals(FAIL, check.evaluate(ctx("sessions=0")).status());
		Assertions.assertEquals(UNKNOWN, check.evaluate(ctx("mode=Rest")).status());
		Assertions.assertEquals(UNKNOWN, check.evaluate(ctx(null)).status());
	}

	@Test
	void apiKeyLogin() {
		final var check = uiChecks().apiKeyLogin();
		Assertions.assertEquals(FAIL, check.evaluate(ctx("apikeylogin=true")).status());
		Assertions.assertEquals(PASS, check.evaluate(ctx("apikeylogin=false")).status());
		Assertions.assertEquals(UNKNOWN, check.evaluate(ctx("mode=Rest")).status());
		Assertions.assertEquals(UNKNOWN, check.evaluate(ctx(null)).status());
	}

	@Test
	void preauthCredentials() {
		final var check = uiChecks().preauthCredentials();
		Assertions.assertEquals(NA, check.evaluate(ctx("preauth=false;preauthcred=false")).status());
		Assertions.assertEquals(PASS, check.evaluate(ctx("preauth=true;preauthcred=true")).status());
		Assertions.assertEquals(PARTIAL, check.evaluate(ctx("preauth=true;preauthcred=false")).status());
		// An older UI tells the principal header, not the credentials one
		Assertions.assertEquals(UNKNOWN, check.evaluate(ctx("preauth=true")).status());
		Assertions.assertEquals(UNKNOWN, check.evaluate(ctx("mode=Rest")).status());
		Assertions.assertEquals(UNKNOWN, check.evaluate(ctx(null)).status());
	}

	@Test
	void adminsMemo() {
		admins("alice");
		final var context = ctx(null);
		Assertions.assertEquals(List.of("alice"), admins.evaluate(context).items());
		admins("bob");
		// The admins list is loaded once per request
		Assertions.assertEquals(List.of("alice"), admins.evaluate(context).items());
	}

	@Test
	void identityAccess() {
		final var iam = new IamProviderCheck();
		for (final var check : List.of(userRoleAdmin, iam, adminApiTokens, initialToken, mixedPermissions)) {
			Assertions.assertEquals(CheckCategory.AUTHENTICATION, check.category(), check.id());
		}
		Assertions.assertEquals("user-role-admin", userRoleAdmin.id());
		Assertions.assertEquals(3, userRoleAdmin.weight());
		Assertions.assertEquals(20, userRoleAdmin.cap());
		Assertions.assertEquals("iam-provider", iam.id());
		Assertions.assertEquals(3, iam.weight());
		Assertions.assertEquals(20, iam.cap());
		Assertions.assertEquals("admin-api-tokens", adminApiTokens.id());
		Assertions.assertEquals(2, adminApiTokens.weight());
		Assertions.assertNull(adminApiTokens.cap());
		Assertions.assertEquals("initial-token", initialToken.id());
		Assertions.assertEquals(2, initialToken.weight());
		Assertions.assertNull(initialToken.cap());
		Assertions.assertEquals("mixed-permissions", mixedPermissions.id());
		Assertions.assertEquals(1, mixedPermissions.weight());
		Assertions.assertNull(mixedPermissions.cap());
	}

	@Test
	void userRoleAdmin() {
		final var user = role(SystemRole.DEFAULT_ROLE);
		// Reading everything or a UI wildcard is not the administrator authorization
		authorization(user, AuthorizationType.API, ".*", "GET");
		authorization(user, AuthorizationType.UI, ".*", null);
		Assertions.assertEquals(PASS, userRoleAdmin.evaluate(ctx(null)).status());
		authorization(user, AuthorizationType.API, ".*", null);
		Assertions.assertEquals(FAIL, userRoleAdmin.evaluate(ctx(null)).status());
	}

	@Test
	void iamProvider() {
		final var check = new IamProviderCheck();
		check.setIamProvider(new IamProvider[] { provider(new EmptyUserRepository()) });
		Assertions.assertEquals(UNKNOWN, check.evaluate(ctx(null)).status());
		Assertions.assertEquals(UNKNOWN, check.evaluate(ctx("preauth=false")).status());
		// The empty identity provider matters for a password login only
		Assertions.assertEquals(NA, check.evaluate(ctx("mode=Trusted")).status());
		Assertions.assertEquals(NA, check.evaluate(ctx("mode=OAuth2Bff")).status());
		Assertions.assertEquals(NA, check.evaluate(ctx("mode=Rest;preauth=true")).status());
		Assertions.assertEquals(FAIL, check.evaluate(ctx("mode=Rest;preauth=false")).status());
		check.setIamProvider(new IamProvider[] { provider(Mockito.mock(IUserRepository.class)) });
		Assertions.assertEquals(PASS, check.evaluate(ctx("mode=Rest")).status());
		check.setIamProvider(new IamProvider[0]);
		Assertions.assertEquals(UNKNOWN, check.evaluate(ctx("mode=Rest")).status());
		check.setIamProvider(null);
		Assertions.assertEquals(UNKNOWN, check.evaluate(ctx("mode=Rest")).status());
	}

	@Test
	void adminApiTokens() {
		Assertions.assertEquals(NA, adminApiTokens.evaluate(ctx(null)).status());
		admins("alice");
		Assertions.assertEquals(NA, adminApiTokens.evaluate(ctx(null)).status());
		token("alice", "ci", Instant.now().plus(30, ChronoUnit.DAYS));
		token("alice", "forever", null);
		// Not an administrator
		token("dave", "other", null);
		final var r = adminApiTokens.evaluate(ctx(null));
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(0.5, r.ratio());
		Assertions.assertEquals(List.of("alice:forever"), r.items());
	}

	@Test
	void adminApiTokensNoAdmin() {
		em.createQuery("DELETE FROM SystemAuthorization").executeUpdate();
		token("dave", "other", null);
		Assertions.assertEquals(NA, adminApiTokens.evaluate(ctx(null)).status());
	}

	@Test
	void initialToken() {
		Assertions.assertEquals(PASS, initialToken.evaluate(ctx(null)).status());
		token("ligoj-admin", "auto-install", null);
		Assertions.assertEquals(List.of("ligoj-admin:auto-install"), initialToken.evaluate(ctx(null)).items());
		configuration.put(INITIAL_ACTION, "reset");
		final var r = initialToken.evaluate(ctx(null));
		Assertions.assertEquals(FAIL, r.status());
		Assertions.assertEquals(List.of("action=reset", "ligoj-admin:auto-install"), r.items());

		// Custom initial user and token names
		configuration.delete(INITIAL_ACTION);
		configuration.put(INITIAL_USER, "root");
		configuration.put(INITIAL_TOKEN, "init");
		Assertions.assertEquals(PASS, initialToken.evaluate(ctx(null)).status());
		token("root", "init", Instant.now().plus(1, ChronoUnit.DAYS));
		Assertions.assertEquals(List.of("root:init"), initialToken.evaluate(ctx(null)).items());
	}

	@Test
	void mixedPermissions() {
		// SCORE-ADMIN holds the wildcard alone, SCORE-OTHER has no wildcard
		Assertions.assertEquals(PASS, mixedPermissions.evaluate(ctx(null)).status());
		final var r1 = role("SCORE-R1");
		authorization(r1, AuthorizationType.API, ".*", null);
		authorization(r1, AuthorizationType.API, "^rest/x", "GET");
		authorization(r1, AuthorizationType.API, ".*", "DELETE");
		// Another type is not covered
		authorization(r1, AuthorizationType.UI, "^home$", null);
		final var r2 = role("SCORE-R2");
		authorization(r2, AuthorizationType.API, ".*", "GET");
		authorization(r2, AuthorizationType.API, "^rest/y", "POST");
		authorization(r2, AuthorizationType.API, "^rest/z", "GET");
		final var r3 = role("SCORE-R3");
		authorization(r3, AuthorizationType.UI, ".*", null);
		authorization(r3, AuthorizationType.API, "^rest/w", null);
		final var r = mixedPermissions.evaluate(ctx(null));
		Assertions.assertEquals(PARTIAL, r.status());
		Assertions.assertEquals(0.5, r.ratio());
		Assertions.assertEquals(List.of("SCORE-R1 api DELETE .*", "SCORE-R1 api GET ^rest/x", "SCORE-R2 api GET ^rest/z"),
				r.items());
	}

	@Test
	void mixedPermissionsCopies() {
		// The same authorization stored several times counts once, wildcard included
		final var r1 = role("SCORE-R1");
		for (var i = 0; i < 3; i++) {
			authorization(r1, AuthorizationType.API, ".*", null);
		}
		Assertions.assertEquals(PASS, mixedPermissions.evaluate(ctx(null)).status());
		for (var i = 0; i < 25; i++) {
			authorization(r1, AuthorizationType.API, "^rest/x", "GET");
		}
		final var r = mixedPermissions.evaluate(ctx(null));
		Assertions.assertEquals(List.of("SCORE-R1 api GET ^rest/x"), r.items());
		Assertions.assertEquals(1, r.total());
	}

	@Test
	void mixedPermissionsNoWildcard() {
		em.createQuery("DELETE FROM SystemAuthorization").executeUpdate();
		Assertions.assertEquals(NA, mixedPermissions.evaluate(ctx(null)).status());
	}
}
