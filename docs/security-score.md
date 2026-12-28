# Security score

The security score rates the hardening of a Ligoj installation. Administrators find it in
**Administration › Information**, in the **Security** card.

The score is a hardening to-do list, not an audit certificate. It only reads the configuration and never changes it.

- [Reading the card](#reading-the-card)
- [How the score works](#how-the-score-works)
- [Reading the score from a script](#reading-the-score-from-a-script)
- [Using the samples](#using-the-samples)
- [Vocabulary](#vocabulary)
- Checks: [authentication](#authentication), [secrets](#secrets), [transport](#transport), [plugins](#plugins),
  [platform](#platform)

See also [Security](../DOC.md#security) for the authentication and the authorizations of Ligoj, and
[Going to production](../README.md#going-to-production) for a first installation.

## Reading the card

- **Order.** In each category, the checks to fix come first. Among them, the ones capping the score lead, then the ones
  costing the most points. Start there.
- **Filter.** The tabs above the checks count them by status, and show one status at a time. The **Not scored** tab
  holds the `unknown` and the `na` checks.
- **Search.** The search keeps the checks holding every typed word, in their name, category, status, summary, code or
  related entries: a login finds the checks naming this user. It applies inside the chosen tab, and the tabs count what
  it keeps.
- **Cap.** When a failing check caps the score, the header of the card names every check to fix before the score rises,
  and gives the weighted average without the cap.
- **Details.** A click on a check opens its objective, its findings, why it matters, how to fix it, and its references.
  The findings list the first 20 entries to fix. The documentation link leads to the section of this page named after
  the check code.
- **Links.** An entry with a page in Ligoj is a link to it: the role, the user, the node, the configuration entry or the
  plugin opens there. The same goes for the pages named by the fix. The browser then comes back to the open check.
  An administrator who has never signed in has no system account yet: the dialog then shows the details and the group
  roles told by the identity provider.
- **Samples.** The fix shows what to type, with a copy button. See [Using the samples](#using-the-samples).
- **Again.** The refresh button of the page computes the score again, such as after a fix. Most settings are read at
  startup: restart the container first.

## How the score works

- **Endpoint.** `GET rest/system/security/score?browser=<https|http-loopback|http>`, reserved to administrators. The
  score is computed at each request, and never stored.
- **Statuses.** Only the first three count in the score:

  | Status | Shown as | Ratio | Meaning |
  |---|---|---|---|
  | `pass` | OK | 1 | The check complies |
  | `partial` | To improve | Between 0 and 1 | A part complies, or the setting is acceptable without being the best one |
  | `fail` | To fix | 0 | The check does not comply |
  | `unknown` | Unknown | | The check could not read what it needs |
  | `na` | Not applicable | | The check does not concern this installation |

- **Score.** The weighted average of the ratios of the scored checks, from 0 to 100. A check of weight 3 counts three
  times as much as a check of weight 1.
- **Caps.** Some failures expose everything, whatever the rest: a failing check with a cap lowers the score to this cap.
  With several of them, the lowest cap applies.
- **Grades.** 80 and above is good, 50 to 79 is to check, below 50 is bad.
- **Isolation.** Each check runs alone, in its own read-only transaction. A check that fails to run is `unknown`, and
  the others still run. The logs of the API then name the check and the exception class only.
- **No secret leaves the API.** The results hold counts and identifiers, such as a node and a parameter, never a value.
- **UI facts.** The checks about the UI container read the facts that the Ligoj UI adds to the score request only, in
  the `X-Ligoj-Ui-Facts` header. The UI removes this header from every client request, so a client cannot forge it.
  Without these facts, as when the API is called directly or behind an older UI, these checks are `unknown`, and
  `debug-logging` and `container-root` judge the API only.

## Reading the score from a script

An administrator [API token](../DOC.md#api-tokens) reads the score through the UI, such as from a monitoring job:

```bash
curl -H "x-api-user: $LIGOJ_USER" -H "x-api-key: $LIGOJ_API_KEY" \
  "https://ligoj.sample.com/ligoj/rest/system/security/score?browser=https"
```

```json
{
  "score": 30,
  "uncapped": 61,
  "grade": "bad",
  "cappedBy": "master-default",
  "uiFacts": true,
  "checks": [
    {
      "id": "weak-secrets", "category": "secrets", "weight": 2, "status": "partial", "ratio": 0.98, "cap": null,
      "details": { "values": 48 }, "items": ["node service:scm:git:demo service:scm:git:password"], "total": 1
    }
  ]
}
```

- `browser` tells how the users reach Ligoj. Without it, `browser-https` uses the scheme of the request.
- `score`, `uncapped` and `grade` are `null` when no check is scored. `cappedBy` is the check with the lowest cap, or
  `null`.
- `items` holds the first 20 entries to fix, and `total` their whole count.

## Using the samples

The samples of this page and of the check dialog are the same. Replace the hosts, the paths, the names and the values
between `<` and `>` with yours.

- **Java options.** They go to the `CUSTOM_OPTS` variable of the container, separated by spaces. The last definition of
  an option wins. With Compose, this variable is `LIGOJ_WEB_CUSTOM_OPTS` for the UI and `LIGOJ_API_CUSTOM_OPTS` for the
  API. **The default value of the second one holds the database connection**, and setting it replaces this default: copy
  the options of `compose-override.yml` first, then add yours. With the Helm chart, `api.customOpts` and `ui.customOpts`
  only add options. Restart the container after a change.
- **Ligoj CLI.** The commands use the [Ligoj CLI](https://github.com/ligoj/cli), with an endpoint and an API key already
  set. A duration such as `90d` is in days: `3m` would mean three minutes.
- **curl.** `LIGOJ_USER` and `LIGOJ_API_KEY` are the login and the [API token](../DOC.md#api-tokens) of an administrator.
- **podman.** The commands work with `docker` too.

## Vocabulary

A **private host** is a loopback address, a private IPv4 range, a link-local or unique-local IPv6 address, or a host
name without a dot, such as `ligoj-api` or `ligoj-db`. No DNS lookup is made.

A **secret name** is a parameter or configuration name whose last segment holds one of the words `password`, `secret`,
`token`, `key`, `credential` or `private`, such as `service:bt:jira:password` or `api-key`. Names ending with `-id` or
`-length`, such as `access-key-id`, are not secrets. The configuration entries of plugin-password, named
`password.*` such as `password.mail.reset.content`, hold mail templates and strength rules: they are not secrets
either.

A **weak value** is a well-known value (`admin`, `password`, `changeme`, `secret`, `123456`, `ligoj`, `public`, ignoring
the case), a value of fewer than 6 characters, or a value made of digits only, lower case letters only or upper case
letters only. A blank value is a missing value, not a weak one.

## Authentication

| Check | Name in the card | Weight | Cap |
|---|---|---|---|
| [`login-mode`](#login-mode) | Login mode | 3 | 20 |
| [`mfa`](#mfa) | MFA | 2 |  |
| [`mfa-admins`](#mfa-admins) | Administrators MFA | 3 |  |
| [`admins`](#admins) | Administrators | 1 |  |
| [`api-tokens`](#api-tokens) | API tokens | 1 |  |
| [`session-cookie`](#session-cookie) | Session cookie | 1 |  |
| [`user-role-admin`](#user-role-admin) | Default role | 3 | 20 |
| [`iam-provider`](#iam-provider) | Identity provider | 3 | 20 |
| [`admin-api-tokens`](#admin-api-tokens) | Administrator API tokens | 2 |  |
| [`initial-token`](#initial-token) | Initial API token | 2 |  |
| [`mixed-permissions`](#mixed-permissions) | Redundant authorizations | 1 |  |
| [`max-sessions`](#max-sessions) | Concurrent sessions | 1 |  |
| [`api-key-login`](#api-key-login) | Login by API key | 1 |  |
| [`preauth-credentials`](#preauth-credentials) | Pre-authentication credentials | 1 |  |
| [`run-as-duration`](#run-as-duration) | Browser run-as duration | 1 |  |

### `login-mode`

**Login mode** · weight 3 · caps the score at 20

- **Objective.** The UI checks the password of the users, through the API (`Rest`) or an OpenID Connect provider
  (`OAuth2Bff`).
- **Measure.** The `security` setting of the UI. `Trusted` fails, any other mode passes.
- **Why it matters.** The `Trusted` mode accepts any login without a password: anyone reaching the UI acts as any
  user, the administrators included.
- **How to fix.** Set the UI property `security` to `Rest` or `OAuth2Bff`.

  Java options to add to `CUSTOM_OPTS` of the UI container:

  ```text
  -Dsecurity=Rest
  ```

- **References.** [Ligoj: Login](../DOC.md#login) · [Spring Security: OAuth 2.0 login](https://docs.spring.io/spring-security/reference/servlet/oauth2/login/index.html).

### `mfa`

**MFA** · weight 2

- **Objective.** The users can protect their login with a second factor, when Ligoj checks the passwords itself.
- **Measure.** The UI setting `security.mfa.enabled`. Not applicable with an external login: `OAuth2Bff`, or a
  pre-authentication header.
- **Why it matters.** Without a second factor, a stolen or guessed password alone opens the account.
- **How to fix.** Set the UI property `security.mfa.enabled` to `true`.

  Java options to add to `CUSTOM_OPTS` of the UI container:

  ```text
  -Dsecurity.mfa.enabled=true
  ```

- **References.** [Ligoj: Multi-factor authentication](../DOC.md#multi-factor-authentication) · [OWASP: Multifactor authentication](https://cheatsheetseries.owasp.org/cheatsheets/Multifactor_Authentication_Cheat_Sheet.html).

### `mfa-admins`

**Administrators MFA** · weight 3

- **Objective.** Every administrator has registered an MFA device.
- **Measure.** The share of the administrators, as listed by `admins`, holding at least one MFA device. The switch of
  `mfa` only makes MFA available: a code is asked only once a user registers a device. Not applicable with an external
  login, when MFA is off, since `mfa` already fails, or without any administrator. The findings list the
  administrators without a device.
- **Why it matters.** An administrator account controls every project, tool and secret: it is the first target of a
  password attack.
- **How to fix.** Each listed administrator registers an MFA device from their profile.
- **References.** [Ligoj: Multi-factor authentication](../DOC.md#multi-factor-authentication) · [OWASP: Multifactor authentication](https://cheatsheetseries.owasp.org/cheatsheets/Multifactor_Authentication_Cheat_Sheet.html).

### `admins`

**Administrators** · weight 1

- **Objective.** Few users hold an administrator role.
- **Measure.** The users holding a role with the API authorization `.*` for every method: assigned in the database, or
  granted by an identity group named after this role, as plugin-id grants each group of a user in its exact, upper and
  lower case forms. Up to 3 passes, up to 10 is partial, more fails. Not
  applicable without any. The findings list the administrators.
- **Why it matters.** Each administrator account is a full access path to the platform: fewer accounts, smaller
  attack surface.
- **How to fix.** Keep three administrators or fewer. Give the others a narrower role, or remove them from the identity
  group named after the administrator role.

  With the Ligoj CLI, as an administrator:

  ```bash
  ligoj role create --name SUPPORT \
    --api "^rest/node.*" "^rest/project.*" "^rest/subscription.*" \
    --ui "^home.*" "^project.*"
  ```

- **References.** [Ligoj: Authorization](../DOC.md#authorization) · [OWASP: Authorization](https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html).

### `api-tokens`

**API tokens** · weight 1

- **Objective.** Every API token expires within a year.
- **Measure.** The share of the API tokens expiring within 365 days. A token without expiration does not comply. Not
  applicable without any token. The findings list the other tokens, as `user:token name`.
- **Why it matters.** A token without expiration keeps working after its owner leaves, or after a leak, until someone
  notices.
- **How to fix.** Give the listed tokens an expiration within a year, or replace them.

  With the Ligoj CLI, as the owner of the token:

  ```bash
  ligoj token create --id ci-90d --expiration 90d
  ligoj token delete --id ci
  ```

- **References.** [Ligoj: API tokens](../DOC.md#api-tokens).

### `session-cookie`

**Session cookie** · weight 1

- **Objective.** The browser sends the UI session cookie over HTTPS only, keeps it out of the scripts, and does not
  attach it to cross-site requests.
- **Measure.** The UI settings `server.servlet.session.cookie.secure`, `.http-only` and `.same-site`. A missing
  `Secure` or `HttpOnly` flag, or `SameSite=None`, fails. The findings name these attributes. An older UI that does not
  tell an attribute is judged on the others.
- **Why it matters.** Without `Secure`, the browser also sends the cookie over plain HTTP, where a network observer
  steals the session. Without `HttpOnly`, a script injected in a page reads it. With `SameSite=None`, another site
  makes requests with the session of the user: the UI has no other protection against cross-site request forgery.
- **How to fix.** Set `ligoj.cookie.secure` to `true`, `server.servlet.session.cookie.http-only` to `true`, and
  `server.servlet.session.cookie.same-site` to `lax` or `strict` on the UI. Serve Ligoj over HTTPS.

  Java options to add to `CUSTOM_OPTS` of the UI container:

  ```text
  -Dligoj.cookie.secure=true -Dserver.servlet.session.cookie.http-only=true -Dserver.servlet.session.cookie.same-site=lax
  ```

- **References.** [Ligoj: UI container properties](../DOC.md#ui-container-properties) · [Spring Boot: session cookie properties](https://docs.spring.io/spring-boot/appendix/application-properties/index.html#application-properties.server.server.servlet.session.cookie.secure) · [Jakarta Servlet: SessionCookieConfig](https://jakarta.ee/specifications/servlet/6.1/apidocs/jakarta.servlet/jakarta/servlet/SessionCookieConfig.html) · [Spring Security: SameSite attribute](https://docs.spring.io/spring-security/reference/features/exploits/csrf.html#csrf-protection-ssa).

### `user-role-admin`

**Default role** · weight 3 · caps the score at 20

- **Objective.** The `USER` role, granted to every user, is not an administrator role.
- **Measure.** Whether `USER` holds the administrator authorization: the API pattern `.*` for all methods.
- **Why it matters.** Every user, including the ones created by the identity provider, is then an administrator.
- **How to fix.** Remove the API `.*` authorization of the `USER` role, from the role administration page, and give
  the administrator rights through a dedicated role.
- **References.** [Ligoj: URL access granted by RBAC](../DOC.md#url-access-granted-by-rbac) · [Ligoj: Authorization](../DOC.md#authorization).

### `iam-provider`

**Identity provider** · weight 3 · caps the score at 20

- **Objective.** A real identity provider checks the passwords.
- **Measure.** With a password login in the UI, `Rest` without pre-authentication, whether the primary identity
  provider uses the user repository of plugin-iam-empty. This happens without any identity plug-in, and with
  plugin-iam-node when no primary node is usable: the app bar then shows "Unsecured login". Not applicable with the
  `Trusted` mode, already failed by `login-mode`, or with an external login.
- **Why it matters.** The empty identity provider accepts any password: anyone signs in as any user, `ligoj-admin`
  included. This is the evaluation setup of the Quick Start.
- **How to fix.** Install an identity plug-in, such as plugin-id-ldap or plugin-id-cognito, create its node, and set it
  as the primary node with `feature:iam:node:primary`. Or use an external login.

  With the Ligoj CLI, as an administrator:

  ```bash
  ligoj plugin install --id plugin-iam-node --version LATEST
  ligoj plugin install --id plugin-id --version LATEST
  ligoj plugin install --id plugin-id-ldap --version LATEST
  ligoj plugin restart --wait 60

  # Once the node service:id:ldap:main is created
  ligoj configuration set --id "feature:iam:node:primary" --value "service:id:ldap:main" --system
  ligoj plugin restart --wait 60
  ```

- **References.** [Ligoj: Rest mode](../DOC.md#rest-mode) · [plugin-iam-node](https://github.com/ligoj/plugin-iam-node/blob/master/README.md).

### `admin-api-tokens`

**Administrator API tokens** · weight 2

- **Objective.** The API tokens of the administrators expire.
- **Measure.** The share of the administrators' API tokens having an expiration date. Not applicable without any. The
  findings list the tokens without expiration, as `login:name`.
- **Why it matters.** Such a token acts with all the rights of its owner, forever, wherever it was copied: scripts, CI
  variables, laptops.
- **How to fix.** Create the tokens again with an expiration date, then delete the listed ones.

  With the Ligoj CLI, as the owner of the token:

  ```bash
  ligoj token create --id ci-90d --expiration 90d
  ligoj token delete --id ci
  ```

- **References.** [Ligoj: API tokens](../DOC.md#api-tokens).

### `initial-token`

**Initial API token** · weight 2

- **Objective.** The API token created for the initial user at the first start is gone.
- **Measure.** Whether the token `ligoj.initial.user.token.name`, `auto-install` by default, of the initial user
  `ligoj.initial.user.name`, `ligoj-admin` by default, still exists, and whether `ligoj.initial.user.action` is
  `reset`. The findings list the token as `login:name`, and `action=reset`.
- **Why it matters.** The value of this administrator token is either set in the configuration, or printed in the API
  log at the first start. The `reset` action sets it again at each start.
- **How to fix.** Give the automation its own expiring tokens, delete the initial token, and remove the `reset` action.

  With the Ligoj CLI, as the owner of the token:

  ```bash
  ligoj token create --id automation --expiration 90d
  ligoj token delete --id auto-install
  ```

- **References.** [Ligoj: Administrator user reinitialisation](../DOC.md#administrator-user-reinitialisation) · [Ligoj: API tokens](../DOC.md#api-tokens).

### `mixed-permissions`

**Redundant authorizations** · weight 1

- **Objective.** A role granted the `.*` pattern of a type holds no other authorization of this type that the wildcard
  already covers.
- **Measure.** For each role holding a `.*` authorization, API or UI, its other authorizations of the same type with
  the same method, or any method when the wildcard has none. The same authorization stored several times counts once:
  the role page shows it once too, and saving the role removes the copies. The ratio is the share of the roles with a
  wildcard having no other authorization. The findings list the covered ones as `role type method pattern`.
- **Why it matters.** Such an authorization changes nothing: either it is redundant, or it is a typo for an intended
  restriction, and the role keeps the full access.
- **How to fix.** Delete the listed authorizations, or replace the wildcard with the intended patterns.

  Before:

  ```text
  SUPPORT  api  ALL  .*
  SUPPORT  api  GET  ^rest/project.*
  ```

  After:

  ```text
  SUPPORT  api  GET  ^rest/project.*
  ```

- **References.** [Ligoj: Authorization](../DOC.md#authorization).

### `max-sessions`

**Concurrent sessions** · weight 1

- **Objective.** A user holds one UI session at a time.
- **Measure.** The UI setting `security.max-sessions`, `1` by default. 1 passes, more is partial, 0 or less, unlimited,
  fails.
- **Why it matters.** With a single session, a stolen session ends when its owner logs in again, and the owner sees
  the other login.
- **How to fix.** Set `security.max-sessions` to `1` on the UI.

  Java options to add to `CUSTOM_OPTS` of the UI container:

  ```text
  -Dsecurity.max-sessions=1
  ```

- **References.** [Ligoj: Rest provider](../DOC.md#rest-provider) · [Spring Security: concurrent sessions](https://docs.spring.io/spring-security/reference/servlet/authentication/session-management.html#ns-concurrent-sessions).

### `api-key-login`

**Login by API key** · weight 1

- **Objective.** The UI does not accept an API key in the URL to open a session.
- **Measure.** The UI setting `ligoj.security.login-by-api-key`. `true` fails.
- **Why it matters.** An API key in a URL ends in the browser history, the proxy and server logs, and the referrer
  headers.
- **How to fix.** Set `ligoj.security.login-by-api-key` to `false` on the UI, and send API keys in headers.

  Java options to add to `CUSTOM_OPTS` of the UI container:

  ```text
  -Dligoj.security.login-by-api-key=false
  ```

  API key sent in the headers:

  ```bash
  curl -H "x-api-user: $LIGOJ_USER" -H "x-api-key: $LIGOJ_API_KEY" \
    "https://ligoj.sample.com/ligoj/rest/session"
  ```

- **References.** [Ligoj: Login by API key](../DOC.md#login-by-api-key-bypass) · [OWASP: REST security](https://cheatsheetseries.owasp.org/cheatsheets/REST_Security_Cheat_Sheet.html).

### `preauth-credentials`

**Pre-authentication credentials** · weight 1

- **Objective.** A pre-authentication identity header comes with a credentials header.
- **Measure.** With `security.pre-auth-principal` set on the UI, whether `security.pre-auth-credentials` is set too.
  Without it, partial. Not applicable without pre-authentication. The UI does not start with the first header only: this
  check then passes on any running UI, and tells nothing about the network rules.
- **Why it matters.** The UI refuses with a `401` a request missing one of these headers. It does not verify the
  credentials themselves: `Trusted` ignores them, and `Rest` sends them to the identity provider as the password of the
  user, which plugin-id-cognito accepts when it is not blank. In both cases, the network rules forcing every request
  through the authenticating proxy are what prevents a forged identity.
- **How to fix.** Set `security.pre-auth-credentials` to the token header of the proxy, such as
  `X-Amzn-Oidc-Accesstoken`. Make sure the UI is reachable through the proxy only, and that the proxy overwrites both
  headers of the client requests.

  Java options to add to `CUSTOM_OPTS` of the UI container:

  ```text
  -Dsecurity.pre-auth-principal=X-Amzn-Oidc-Identity -Dsecurity.pre-auth-credentials=X-Amzn-Oidc-Accesstoken
  ```

- **References.** [Ligoj: Pre-authenticated access](../DOC.md#pre-authenticated-access) · [Spring Security: pre-authentication](https://docs.spring.io/spring-security/reference/servlet/authentication/preauth.html) · [AWS: verify the claims signed by a load balancer](https://docs.aws.amazon.com/elasticloadbalancing/latest/application/listener-authenticate-users.html#user-claims-encoding).

### `run-as-duration`

**Browser run-as duration** · weight 1

- **Objective.** An administrator acts as another user in the browser for 20 minutes at most.
- **Measure.** The setting `ligoj.run-as.browser.max-minutes`, from the Ligoj configuration, else the API properties
  or environment. 20 by default. Up to 20 passes, 0 or less disables the browser run-as and passes, more is partial,
  20 divided by the setting.
- **Why it matters.** During a run-as, the browser of the administrator acts with the rights of another user. A long
  window leaves an unattended browser doing so for longer, and blurs who did what in the audit.
- **How to fix.** Set `ligoj.run-as.browser.max-minutes` to `20` or less, or `0` to disable the browser run-as.
  `ligoj.run-as.restricted-methods`, such as `DELETE`, also refuses methods on every run-as request.

  With the Ligoj CLI, as an administrator:

  ```bash
  ligoj configuration set --id "ligoj.run-as.browser.max-minutes" --value "20"
  ```

- **References.** [Ligoj: Run-as](../DOC.md#run-as).

## Secrets

| Check | Name in the card | Weight | Cap |
|---|---|---|---|
| [`master-default`](#master-default) | Master password | 3 | 30 |
| [`master-store`](#master-store) | Master password source | 2 |  |
| [`secured-values`](#secured-values) | Secured values | 3 |  |
| [`secret-not-secured`](#secret-not-secured) | Unsecured secrets | 2 |  |
| [`weak-secrets`](#weak-secrets) | Weak secrets | 2 |  |
| [`secured-configuration`](#secured-configuration) | Secret configuration | 2 |  |
| [`database-password`](#database-password) | Database password | 2 |  |
| [`actuator-values`](#actuator-values) | Actuator values | 1 |  |
| [`debug-logging`](#debug-logging) | Debug logs | 1 |  |
| [`master-weak`](#master-weak) | Weak master password | 3 | 30 |
| [`api-token-secret`](#api-token-secret) | API tokens in the database | 2 |  |
| [`actuator-heapdump`](#actuator-heapdump) | Heap dump endpoint | 1 |  |

### `master-default`

**Master password** · weight 3 · caps the score at 30

- **Objective.** The master password encrypting the stored secrets is not the default `public`.
- **Measure.** A marker encrypted with `public` is decrypted with the running master password. This works for every
  password source, the external secret manager included.
- **Why it matters.** The default is public: anyone holding a database dump decrypts every stored secret.
- **How to fix.** [Rotate it](../DOC.md#replace-the-master-password) with
  `POST rest/system/configuration/crypto/rotate` while the current one is in place. Never change it before a restart
  instead: every stored secret would become unreadable. The new password is saved in the external secret manager or in
  the key file, else returned once: store it then where the API reads it, before the next restart. The system property
  `app.crypto.password`, set to `public` by the `CRYPTO` variable of the image, wins over `APP_CRYPTO_PASSWORD`. The
  rotation covers the configuration, the API tokens and the MFA secrets only: enter again the secured parameter values
  of the nodes and the subscriptions.

  After a backup of the database, write the current master password in a key file:

  ```bash
  podman exec ligoj-api sh -c 'umask 077; printf public > /home/ligoj/master.key'
  ```

  Read it from this file, with the `.env` file of Compose, then restart the API:

  ```text
  LIGOJ_API_CRYPTO=-Dapp.crypto.file=/home/ligoj/master.key
  ```

  Then rotate it, with the API key of an administrator:

  ```bash
  curl -X POST -H "x-api-user: $LIGOJ_USER" -H "x-api-key: $LIGOJ_API_KEY" \
    "https://ligoj.sample.com/ligoj/rest/system/configuration/crypto/rotate"
  ```

- **References.** [Ligoj: Master password](../DOC.md#master-password) · [Bootstrap: master secret rotation](https://github.com/ligoj/bootstrap/blob/master/README.md#architecture).

### `master-store`

**Master password source** · weight 2

- **Objective.** The master password comes from an external secret manager, else from an environment variable or a key
  file.
- **Measure.** The source of the running master password, in the resolution order of the API. External secret manager
  passes. Environment variable `APP_CRYPTO_PASSWORD` or key file is partial. System property `app.crypto.password` or
  properties file fails.
- **Why it matters.** A system property shows in the process list and in the diagnostics, where any local user or a
  support dump reads it. A properties file holds it in clear text on disk.
- **How to fix.** Read the master password from an external secret manager (`app.crypto.vault.url`), else from
  `APP_CRYPTO_PASSWORD` or a key file. Remove the system property `app.crypto.password`, which wins over these two last
  sources: the `CRYPTO` variable of the image sets it.

  Store the current master password in OpenBao:

  ```bash
  bao kv put -mount=secret ligoj/master password="$MASTER_PASSWORD"
  ```

  Read it from OpenBao, with the `.env` file of Compose, then restart the API:

  ```text
  LIGOJ_API_CRYPTO="-Dapp.crypto.vault.url=https://bao.sample.com:8200 -Dapp.crypto.vault.path=secret/data/ligoj/master -Dapp.crypto.vault.token-file=/home/ligoj/bao-token"
  ```

- **References.** [Ligoj: Master password](../DOC.md#master-password) · [Bootstrap: external secret manager](https://github.com/ligoj/bootstrap/blob/master/README.md#architecture) · [OWASP: Secrets management](https://cheatsheetseries.owasp.org/cheatsheets/Secrets_Management_Cheat_Sheet.html).

### `secured-values`

**Secured values** · weight 3

- **Objective.** The values of the secured parameters of the nodes and the subscriptions are encrypted in the database
  with the running master password.
- **Measure.** The share of these values that the running master password decrypts. An external reference complies. A
  value in clear text, or encrypted with another master password, does not. Blank values are left out. Not applicable
  without any secured value. The findings list the other values, as `node parameter` or
  `project/<id>/subscription/<id> parameter`.
- **Why it matters.** A value stored in clear text reads as is in a database dump. A value encrypted with another key
  cannot be used by its tool.
- **How to fix.** Enter again and save the listed values.
- **References.** [Ligoj: Encryption](../DOC.md#encryption) · [Ligoj: External parameter values](../DOC.md#external-parameter-values).

### `secret-not-secured`

**Unsecured secrets** · weight 2

- **Objective.** The parameters having a secret name are declared secured by their plugin.
- **Measure.** The share of the text parameters having a secret name, and at least one value, that their plugin
  declares secured. The findings list the other parameters.
- **Why it matters.** The values of these parameters are stored in clear text, and shown as is in the UI and the API.
- **How to fix.** Ask the vendor of the plugin to declare these parameters secured, or use an external secret.

  Reference replacing the value, with the shield toggle of the parameter:

  ```text
  secret/data/ligoj/service:scm:git:password
  ```

- **References.** [Ligoj: External parameter values](../DOC.md#external-parameter-values) · [Ligoj: Encryption](../DOC.md#encryption).

### `weak-secrets`

**Weak secrets** · weight 2

- **Objective.** No secret is a weak value, or equal to its user name.
- **Measure.** The secured parameter values, the other parameter values having a secret name, and the configuration
  entries having a secret name are checked in memory against the weak value rules. The parameter values are also
  compared, ignoring the case, with the `user` or `username` parameter of the same node or subscription. The external
  references are left out. The findings list the weak entries, never their values.
- **Why it matters.** These values are the first ones an attacker tries: their tool is open to anyone.
- **How to fix.** Replace the listed secrets.

  Generate a random value:

  ```bash
  openssl rand -base64 24
  ```

- **References.** [Ligoj: External parameter values](../DOC.md#external-parameter-values) · [OWASP: Secrets management](https://cheatsheetseries.owasp.org/cheatsheets/Secrets_Management_Cheat_Sheet.html).

### `secured-configuration`

**Secret configuration** · weight 2

- **Objective.** The configuration entries having a secret name are stored encrypted.
- **Measure.** The share of the database configuration entries having a secret name that are encrypted. The values of
  the environment and of the properties files are left out. Not applicable without any such entry. The findings list
  the entries in clear text.
- **Why it matters.** A configuration secret in clear text reads as is in a database dump.
- **How to fix.** Save again the listed configuration values as secured, from the configuration page.
- **References.** [Ligoj: Configuration values](../DOC.md#configuration-values) · [Ligoj: Encryption](../DOC.md#encryption).

### `database-password`

**Database password** · weight 2

- **Objective.** The API does not connect to the database with the default password.
- **Measure.** The effective `jdbc.password` is compared in memory with the default `ligoj` of the application
  properties.
- **Why it matters.** The default password is public: anyone reaching the database port reads and changes all the data.
- **How to fix.** Change the password of the database user, then `jdbc.password` of the API.

  Change the password in PostgreSQL:

  ```bash
  podman exec -it ligoj-db psql -U ligoj -c '\password ligoj'
  ```

  Java options to add after the existing ones of `CUSTOM_OPTS`, in the API container:

  ```text
  -Djdbc.password=<new password>
  ```

- **References.** [Ligoj: Database creation](../DOC.md#database-creation) · [Ligoj: API container properties](../DOC.md#api-container-properties).

### `actuator-values`

**Actuator values** · weight 1

- **Objective.** The API actuator does not reveal the values of the environment and of the configuration properties.
- **Measure.** The API settings `management.endpoint.env.show-values` and
  `management.endpoint.configprops.show-values`. Both `NEVER` passes, `WHEN_AUTHORIZED` is partial, any `ALWAYS` fails.
  Ligoj ships `ALWAYS`, for the actuator view of its administration. The findings list the endpoints showing values.
- **Why it matters.** These values hold passwords, keys and URLs with credentials: `ALWAYS` shows them to every caller
  of these endpoints.
- **How to fix.** Set both settings to `NEVER` on the API. `NEVER` also masks the values in the actuator view of Ligoj:
  `WHEN_AUTHORIZED`, with `management.endpoint.env.roles` and `management.endpoint.configprops.roles`, keeps them for
  these roles only.

  Java options to add after the existing ones of `CUSTOM_OPTS`, in the API container:

  ```text
  -Dmanagement.endpoint.env.show-values=NEVER -Dmanagement.endpoint.configprops.show-values=NEVER
  ```

- **References.** [Ligoj: Management endpoints](../DOC.md#management-endpoints) · [Spring Boot: sanitize sensitive values](https://docs.spring.io/spring-boot/reference/actuator/endpoints.html#actuator.endpoints.sanitization).

### `debug-logging`

**Debug logs** · weight 1

- **Objective.** The security, SQL binding and web service loggers are not at debug level.
- **Measure.** The levels of `org.springframework.security`, `org.ligoj.bootstrap.core.security`,
  `org.hibernate.orm.jdbc.bind` and `org.apache.cxf` in the API, and of `org.springframework.security`,
  `org.ligoj.app.http.security` and `org.eclipse.jetty.server.HttpChannel` in the UI. Any DEBUG or TRACE level fails.
  The findings list the API loggers, and `ui` for the UI ones.
- **Why it matters.** At debug level, these loggers write credentials, tokens and secret parameter values to the logs.
- **How to fix.** Set the listed loggers back to INFO. For the UI HTTP traces, remove the system property
  `log4j2.jetty.http.level` or set it to `warn`.

  With the API key of an administrator:

  ```bash
  curl -X POST -H "x-api-user: $LIGOJ_USER" -H "x-api-key: $LIGOJ_API_KEY" \
    -H "Content-Type: application/json" -d '{"configuredLevel": "INFO"}' \
    "https://ligoj.sample.com/ligoj/manage/loggers/org.hibernate.orm.jdbc.bind"
  ```

- **References.** [Ligoj: Logs](../DOC.md#logs) · [OWASP: Logging](https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html) · [Jetty: logging](https://jetty.org/docs/jetty/12.1/programming-guide/troubleshooting/logging.html).

### `master-weak`

**Weak master password** · weight 3 · caps the score at 30

- **Objective.** The master password is not a weak value.
- **Measure.** The master password, read again from its source as the API reads it at startup, against the weak
  value rules: the external secret manager, else a property, an environment variable or a key file. Never output.
  `unknown` when no source defines it. After a rotation, a source the API cannot update, such as an environment
  variable, holds the previous password until it is replaced.
- **Why it matters.** The master password encrypts every secret of the database: a guessable one decrypts a stolen
  dump.
- **How to fix.** [Rotate it](../DOC.md#replace-the-master-password) to a long random value with
  `POST rest/system/configuration/crypto/rotate`, with the same precautions as [`master-default`](#master-default),
  then store it as the [`master-store`](#master-store) check recommends.

  Then rotate it, with the API key of an administrator:

  ```bash
  curl -X POST -H "x-api-user: $LIGOJ_USER" -H "x-api-key: $LIGOJ_API_KEY" \
    "https://ligoj.sample.com/ligoj/rest/system/configuration/crypto/rotate"
  ```

- **References.** [Ligoj: Master password](../DOC.md#master-password) · [OWASP: Secrets management](https://cheatsheetseries.owasp.org/cheatsheets/Secrets_Management_Cheat_Sheet.html).

### `api-token-secret`

**API tokens in the database** · weight 2

- **Objective.** A database dump does not reveal the API tokens.
- **Measure.** The share of the API tokens that a dump does not reveal. A token stored in clear text is exposed, and
  so is a token readable with the key built from the public default value of `api.token.secret`, whatever its current
  value: changing it does not encrypt again the existing tokens. A decrypted value counts only when its hash matches
  the stored one. Not applicable without any token. The findings list the exposed tokens as `login:name`.
- **Why it matters.** The API keeps each token reversible, to show it again to its owner. With the public default key,
  anyone holding a dump decrypts every token, administrators' ones included.
- **How to fix.** Recent bootstrap versions encrypt the tokens with the master password, and encrypt again the
  existing ones at startup. With an older version, set `api.token.secret` to a random value on the API, then create
  the listed tokens again: the existing ones stay valid, and readable with the public key. Replace the tokens stored in
  clear text.

  With the Ligoj CLI, as an administrator:

  ```bash
  ligoj plugin restart --wait 60
  ```

- **References.** [Ligoj: API tokens](../DOC.md#api-tokens).

### `actuator-heapdump`

**Heap dump endpoint** · weight 1

- **Objective.** The API does not expose its heap dump.
- **Measure.** Whether `heapdump` is in `management.endpoints.web.exposure.include`, or `*`, without being excluded or
  disabled. Exposed is partial: the endpoint is reachable by the administrators only, through the UI.
- **Why it matters.** A heap dump holds the master password and every decrypted secret: one download exposes them all.
- **How to fix.** Add `heapdump` to `management.endpoints.web.exposure.exclude` on the API.

  Java options to add after the existing ones of `CUSTOM_OPTS`, in the API container:

  ```text
  -Dmanagement.endpoints.web.exposure.exclude=heapdump
  ```

- **References.** [Ligoj: Management endpoints](../DOC.md#management-endpoints) · [Spring Boot: exposing endpoints](https://docs.spring.io/spring-boot/reference/actuator/endpoints.html#actuator.endpoints.exposing).

## Transport

| Check | Name in the card | Weight | Cap |
|---|---|---|---|
| [`browser-https`](#browser-https) | Browser HTTPS | 3 | 50 |
| [`ui-to-api`](#ui-to-api) | UI to API | 2 |  |
| [`api-to-database`](#api-to-database) | API to database | 2 |  |
| [`database-superuser`](#database-superuser) | Database user | 2 |  |
| [`url-parameters`](#url-parameters) | Parameter URLs | 2 |  |
| [`ssl-verify`](#ssl-verify) | TLS verification | 2 |  |
| [`api-exposure`](#api-exposure) | API listening address | 2 |  |

### `browser-https`

**Browser HTTPS** · weight 3 · caps the score at 50

- **Objective.** The browser reaches Ligoj over HTTPS.
- **Measure.** The scheme of the page: HTTPS passes, plain HTTP on the local machine is partial, other plain HTTP
  fails. Without it, the scheme of the request received by the UI. When the browser uses HTTPS while the UI receives
  HTTP, the check passes, and its findings say that the TLS proxy in front of the UI does not send
  `X-Forwarded-Proto`.
- **Why it matters.** Over plain HTTP, the passwords, the session cookie and all the data cross the network in clear
  text.
- **How to fix.** Serve Ligoj over HTTPS, usually from a TLS proxy in front of the UI. This proxy sends
  `X-Forwarded-Proto`.

  TLS proxy in front of the UI, with nginx:

  ```nginx
  server {
    listen 443 ssl;
    server_name ligoj.sample.com;
    ssl_certificate /etc/nginx/tls/ligoj.crt;
    ssl_certificate_key /etc/nginx/tls/ligoj.key;
    location /ligoj {
      proxy_pass http://127.0.0.1:8080;
      proxy_set_header Host $host;
      proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
      proxy_set_header X-Forwarded-Proto https;
    }
  }
  ```

- **References.** [Ligoj: Integration with reverse proxy](../DOC.md#integration-with-reverse-proxy) · [Spring Boot: running behind a front-end proxy server](https://docs.spring.io/spring-boot/how-to/webserver.html#howto.webserver.use-behind-a-proxy-server) · [OWASP: Transport layer security](https://cheatsheetseries.owasp.org/cheatsheets/Transport_Layer_Security_Cheat_Sheet.html).

### `ui-to-api`

**UI to API** · weight 2

- **Objective.** The UI reaches the API over HTTPS, or over a private network.
- **Measure.** The scheme and the host class of the UI setting `ligoj.endpoint`, never the URL itself. HTTPS passes,
  plain HTTP to a private host is partial, plain HTTP to another host fails.
- **Why it matters.** The UI forwards the user identity and the data to the API: over a public network in clear text,
  they can be read or forged.
- **How to fix.** Set `ligoj.endpoint` to an HTTPS URL of the API, or keep the API on a private network.

  Environment variable of the UI container:

  ```text
  ENDPOINT=https://ligoj-api.sample.com/ligoj-api
  ```

- **References.** [Ligoj: Endpoints](../DOC.md#endpoints) · [OWASP: Transport layer security](https://cheatsheetseries.owasp.org/cheatsheets/Transport_Layer_Security_Cheat_Sheet.html).

### `api-to-database`

**API to database** · weight 2

- **Objective.** The connection of the API to the database uses TLS, or stays on a private network.
- **Measure.** PostgreSQL: `pg_stat_ssl` of the current session. MySQL and MariaDB: the session status `Ssl_cipher`.
  The host class comes from the JDBC URL. TLS passes, no TLS to a private host is partial, no TLS otherwise fails.
- **Why it matters.** All the data, the encrypted secrets included, cross this link.
- **How to fix.** Enable TLS on the database connection, such as `sslmode=require` in `jdbc.urlparam` for PostgreSQL.

  Java options to add after the existing ones of `CUSTOM_OPTS`, in the API container:

  ```text
  -Djdbc.urlparam=?reWriteBatchedInserts=true&sslmode=require
  ```

- **References.** [Ligoj: API container properties](../DOC.md#api-container-properties) · [PostgreSQL JDBC: using SSL](https://jdbc.postgresql.org/documentation/ssl/).

### `database-superuser`

**Database user** · weight 2

- **Objective.** The database user of the API is not a superuser.
- **Measure.** PostgreSQL: `rolsuper` of the current user. MySQL and MariaDB: the `SUPER` privilege, or
  `ALL PRIVILEGES ON *.*`, in `SHOW GRANTS`.
- **Why it matters.** A superuser reads files, runs commands or reaches the other databases of the server: one SQL
  injection then compromises the whole server.
- **How to fix.** Connect the API with a database user owning the Ligoj schema only.

  With `psql`, as the superuser and with the API stopped, give the Ligoj schema to a plain user:

  ```sql
  CREATE ROLE ligoj_app LOGIN;
  \password ligoj_app
  ALTER DATABASE ligoj OWNER TO ligoj_app;
  ALTER SCHEMA public OWNER TO ligoj_app;
  SELECT format('ALTER TABLE public.%I OWNER TO ligoj_app', c.relname)
  FROM pg_class c
  WHERE c.relnamespace = 'public'::regnamespace AND c.relkind IN ('r', 'p', 'v', 'S')
    AND NOT EXISTS (SELECT 1 FROM pg_depend d WHERE d.objid = c.oid AND d.deptype IN ('a', 'i')) \gexec
  ```

  Java options to add after the existing ones of `CUSTOM_OPTS`, in the API container:

  ```text
  -Djdbc.username=ligoj_app -Djdbc.password=<new password>
  ```

- **References.** [Ligoj: Database creation](../DOC.md#database-creation) · [PostgreSQL: role attributes](https://www.postgresql.org/docs/current/role-attributes.html).

### `url-parameters`

**Parameter URLs** · weight 2

- **Objective.** The URLs of the tool parameters use a secure scheme.
- **Measure.** The parameter values starting with `http://`, `ldap://` or `ftp://`, or with `https://`, `ldaps://` or
  `ftps://`, which comply, whatever the parameter name. The secured values, the external references and the plain
  schemes to the local machine are left out. Not applicable without any URL. The findings list the other values, as
  `secured-values` does.
- **Why it matters.** Ligoj sends the credentials of the tools over these URLs: in clear text, they can be read on the
  network.
- **How to fix.** Use `https`, `ldaps` or `ftps` in the listed URLs.

  Before:

  ```text
  ldap://ldap.sample.com:389
  ```

  After:

  ```text
  ldaps://ldap.sample.com:636
  ```

- **References.** [Ligoj: Trusted certificates](../DOC.md#trusted-certificates) · [OWASP: Transport layer security](https://cheatsheetseries.owasp.org/cheatsheets/Transport_Layer_Security_Cheat_Sheet.html).

### `ssl-verify`

**TLS verification** · weight 2

- **Objective.** The API verifies the TLS certificates of the tools.
- **Measure.** The system property `ligoj.sslVerify` of the API. As the API reads it, any defined value other than
  `true`, such as `false`, `0` or `no`, fails.
- **Why it matters.** Without verification, anyone on the network path impersonates a tool and receives its
  credentials.
- **How to fix.** Remove `-Dligoj.sslVerify=false`, and add the private certificate authorities to the trust store, see
  `javax.net.ssl.trustStore`.

  Add the certificate authority to a copy of the default trust store:

  ```bash
  podman exec ligoj-api sh -c 'cat "$JAVA_HOME/lib/security/cacerts" > /home/ligoj/cacerts &&
    keytool -importcert -noprompt -keystore /home/ligoj/cacerts -storepass changeit \
      -alias company-ca -file /home/ligoj/company-ca.crt'
  ```

  Java options to add after the existing ones of `CUSTOM_OPTS`, in the API container:

  ```text
  -Djavax.net.ssl.trustStore=/home/ligoj/cacerts
  ```

- **References.** [Ligoj: Trusted certificates](../DOC.md#trusted-certificates) · [Java: JSSE reference guide](https://docs.oracle.com/en/java/javase/25/security/java-secure-socket-extension-jsse-reference-guide.html).

### `api-exposure`

**API listening address** · weight 2

- **Objective.** The API listens on the loopback interface only.
- **Measure.** The API setting `server.address`, `SERVER_HOST` in the image. A loopback address passes. Any other
  address, or none, which means all of them, is partial: the network rules are out of sight. The findings give the
  address, `*` for all.
- **Why it matters.** The API trusts the identity header sent by the UI: whoever reaches its port acts as any user.
- **How to fix.** Keep `SERVER_HOST=127.0.0.1` when the UI shares the network of the API. Otherwise, restrict the API
  port to the UI with network rules, such as an unpublished container port or a network policy.

  Environment variable of the API container, when the UI shares its network:

  ```text
  SERVER_HOST=127.0.0.1
  ```

  Kubernetes network policy: only the UI reaches the API:

  ```yaml
  apiVersion: networking.k8s.io/v1
  kind: NetworkPolicy
  metadata:
    name: ligoj-api
  spec:
    podSelector:
      matchLabels:
        app.kubernetes.io/name: ligoj
        app.kubernetes.io/component: api
    ingress:
      - from:
          - podSelector:
              matchLabels:
                app.kubernetes.io/name: ligoj
                app.kubernetes.io/component: ui
        ports:
          - port: 8081
  ```

- **References.** [Ligoj: Docker environment variables](../DOC.md#docker-environment-variables) · [Bootstrap: deployment security requirements](https://github.com/ligoj/bootstrap/blob/master/README.md#deployment-security-requirements) · [Jetty: connectors](https://jetty.org/docs/jetty/12.1/programming-guide/server/http.html#connector) · [Kubernetes: network policies](https://kubernetes.io/docs/concepts/services-networking/network-policies/).

## Plugins

| Check | Name in the card | Weight | Cap |
|---|---|---|---|
| [`plugin-signatures`](#plugin-signatures) | Signatures | 2 |  |
| [`signature-required`](#signature-required) | Required signatures | 1 |  |
| [`plugin-updates`](#plugin-updates) | Plugin updates | 1 |  |
| [`plugin-repository`](#plugin-repository) | Plugin repositories | 2 |  |

### `plugin-signatures`

**Signatures** · weight 2

- **Objective.** The installed plugins are signed, and their signature is verified against the vendor truststore.
- **Measure.** The plugins of the plugins directory: verified counts 1, signed without a trusted certificate 0.5,
  unsigned 0. Any invalid signature fails. The plugins embedded in the application are left out. Not applicable without
  any plugin. The findings list the plugins not verified.
- **Why it matters.** A plugin runs with all the rights of the API: an unsigned plugin may have been altered.
- **How to fix.** Install the plugins signed by their vendor, and add the vendor certificate to the truststore.

  Trust the certificate of the vendor:

  ```bash
  podman exec ligoj-api keytool -importcert -noprompt -storetype PKCS12 \
    -keystore /home/ligoj/plugin-vendors.p12 -storepass changeit \
    -alias vendor -file /home/ligoj/vendor.cer
  ```

- **References.** [Ligoj: Plugin code signing](../DOC.md#plugin-code-signing) · [Java: jarsigner](https://docs.oracle.com/en/java/javase/25/docs/specs/man/jarsigner.html).

### `signature-required`

**Required signatures** · weight 1

- **Objective.** The API refuses the unsigned plugins.
- **Measure.** The system property `ligoj.plugin.signature.required`, with an existing vendor truststore:
  `ligoj.plugin.signature.truststore`, else `plugin-vendors.p12` in the Ligoj home.
- **Why it matters.** Otherwise, any plugin file dropped in the plugins directory is loaded.
- **How to fix.** Set `ligoj.plugin.signature.required` to `true`, with the vendor truststore.

  Java options to add after the existing ones of `CUSTOM_OPTS`, in the API container:

  ```text
  -Dligoj.plugin.signature.required=true
  ```

- **References.** [Ligoj: Plugin vendors truststore](../DOC.md#plugin-vendors-truststore) · [Ligoj: Plugin code signing](../DOC.md#plugin-code-signing).

### `plugin-updates`

**Plugin updates** · weight 1

- **Objective.** The installed plugins are at their latest version.
- **Measure.** The versions of the central repository. Unknown when the repository is unreachable or slower than 5
  seconds. Not applicable without any plugin. The findings list the plugins to update.
- **Why it matters.** The new versions carry the security fixes.
- **How to fix.** Update the listed plugins from the plugin page.

  With the Ligoj CLI, as an administrator:

  ```bash
  ligoj plugin install --id plugin-qa --version LATEST
  ligoj plugin restart --wait 60
  ```

- **References.** [Ligoj: Plugin installation](../DOC.md#plugin-installation) · [OWASP: Vulnerable dependency management](https://cheatsheetseries.owasp.org/cheatsheets/Vulnerable_Dependency_Management_Cheat_Sheet.html).

### `plugin-repository`

**Plugin repositories** · weight 2

- **Objective.** The plug-in repositories are reached over HTTPS.
- **Measure.** The configured `plugins.repository-manager.<id>.search.url` and `.artifact.url`. A plain HTTP one fails.
  The built-in defaults use HTTPS. The findings list the settings as `<id>.search.url` or `<id>.artifact.url`.
- **Why it matters.** A plug-in downloaded over plain HTTP can be replaced in transit, and runs with the rights of the
  API.
- **How to fix.** Use the HTTPS URL of the repository.

  With the Ligoj CLI, as an administrator:

  ```bash
  ligoj configuration set --id "plugins.repository-manager.nexus.artifact.url" \
    --value "https://nexus.sample.com/repository/maven_group/"
  ```

- **References.** [Ligoj: API container properties](../DOC.md#api-container-properties).

## Platform

| Check | Name in the card | Weight | Cap |
|---|---|---|---|
| [`container-root`](#container-root) | Runs as root | 1 |  |
| [`spring-profile`](#spring-profile) | Production profile | 3 | 20 |
| [`hook-path`](#hook-path) | Hook commands | 3 |  |
| [`cache-network`](#cache-network) | Cache network | 3 |  |
| [`file-path`](#file-path) | File transfers | 2 |  |

### `container-root`

**Runs as root** · weight 1

- **Objective.** The API and the UI do not run as root.
- **Measure.** The user of the API process, and of the UI process from the UI facts. Either one being `root` fails.
- **Why it matters.** A flaw in the application then gives the root rights inside the container, one step closer to
  the host.
- **How to fix.** Run the API and UI containers with a non-root user.

  Kubernetes security context of the pods, with the user of the Ligoj images:

  ```yaml
  securityContext:
    runAsNonRoot: true
    runAsUser: 1001
    runAsGroup: 1001
  ```

- **References.** [Docker: user of an image](https://docs.docker.com/build/building/best-practices/#user) · [Kubernetes: security context](https://kubernetes.io/docs/tasks/configure-pod-container/security-context/).

### `spring-profile`

**Production profile** · weight 3 · caps the score at 20

- **Objective.** The API and the UI run with the `prod` Spring profile.
- **Measure.** The active profiles of the API, and the `prod` fact of the UI. Either one without `prod` fails. The
  findings name it, `api` or `ui`.
- **Why it matters.** The security configurations of both containers are only loaded with the `prod` profile: without
  it, the authentication and the authorizations are gone.
- **How to fix.** Keep `spring.profiles.active=prod`, or add `prod` to the active profiles.

  Java options to add to `CUSTOM_OPTS` of the API and UI containers:

  ```text
  -Dspring.profiles.active=prod
  ```

- **References.** [Ligoj: Configuration values](../DOC.md#configuration-values) · [Spring Boot: profiles](https://docs.spring.io/spring-boot/reference/features/profiles.html).

### `hook-path`

**Hook commands** · weight 3

- **Objective.** The hook commands are limited to scripts inside the Ligoj home or its parent.
- **Measure.** The literal directory of each `ligoj.hook.path` pattern: its text after `^`, up to the first regular
  expression metacharacter, escaped characters taken literally, cut after its last `/`, then normalized. It must be
  inside the parent of the Ligoj home, `/home` for the `/home/ligoj` home of the image. The default `^$` disables the
  hooks and passes. The ratio is the share of compliant patterns, the findings list the others.
- **Why it matters.** A hook runs a command with the rights of the API: a broad pattern such as `^/.*` lets an
  administrator account run any program.
- **How to fix.** Narrow the patterns to a scripts directory, such as `^/home/hooks/[a-z-]+\.sh( .*)?$`.

  With the Ligoj CLI, as an administrator:

  ```bash
  ligoj configuration set --id "ligoj.hook.path" --value '^/home/hooks/[a-z-]+\.sh( .*)?$'
  ```

- **References.** [Ligoj: Hook](../DOC.md#hook) · [Ligoj: Hook configuration](../DOC.md#hook-configuration) · [OWASP: OS command injection defense](https://cheatsheetseries.owasp.org/cheatsheets/OS_Command_Injection_Defense_Cheat_Sheet.html).

### `cache-network`

**Cache network** · weight 3

- **Objective.** The Hazelcast cache listens on the loopback interface only.
- **Measure.** The server socket settings of each Hazelcast instance: `hazelcast.socket.server.bind.any`, else
  `hazelcast.socket.bind.any`, `true` by default, and the configured interfaces. Bound to all the interfaces fails, to
  a chosen non-loopback interface, as a cluster needs, is partial. Not applicable without Hazelcast. The findings list
  the instances as `name:port`.
- **Why it matters.** The cache port has no authentication, and the caches hold decrypted configuration values and the
  authorities of the users: a client on the network reads secrets or grants itself any right.
- **How to fix.** Point `cache.location` to a Hazelcast file with `hazelcast.socket.bind.any=false` and the interface
  `127.0.0.1`, as recent bootstrap versions do by default. A cluster keeps its interface and restricts the port to its
  members.

  Content of `/home/ligoj/hazelcast.xml`:

  ```xml
  <hazelcast xmlns="http://www.hazelcast.com/schema/config">
    <network>
      <interfaces enabled="true">
        <interface>127.0.0.1</interface>
      </interfaces>
      <join>
        <multicast enabled="false"/>
      </join>
    </network>
    <properties>
      <property name="hazelcast.socket.bind.any">false</property>
    </properties>
  </hazelcast>
  ```

  Java options to add after the existing ones of `CUSTOM_OPTS`, in the API container:

  ```text
  -Dcache.location=file:/home/ligoj/hazelcast.xml
  ```

- **References.** [Ligoj: Cache](../DOC.md#cache) · [Hazelcast: network interfaces](https://docs.hazelcast.com/hazelcast/latest/clusters/network-configuration#interfaces).

### `file-path`

**File transfers** · weight 2

- **Objective.** The file transfers are limited to directories inside the Ligoj home or its parent.
- **Measure.** The same rule as `hook-path`, for the `ligoj.file.path` patterns.
- **Why it matters.** A broad pattern lets an administrator account read or write any file the API can reach, its
  configuration and keys included.
- **How to fix.** Narrow the patterns to dedicated directories, such as `^/home/files/.*`.

  With the Ligoj CLI, as an administrator:

  ```bash
  ligoj configuration set --id "ligoj.file.path" --value "^/home/files/.*"
  ```

- **References.** [Ligoj: File](../DOC.md#file) · [Ligoj: File configuration](../DOC.md#file-configuration).
