# Security score

The security score rates the hardening of a Ligoj installation. Administrators find it in
**Administration › Information**, in the **Security** card. Each row is one check: a click on it opens the check, with
its objective, its findings, why it matters and how to fix it. Its documentation link leads to the section of this page
named after the check code.

The score is a hardening to-do list, not an audit certificate. It only reads the configuration and never changes it.

## How the score works

- **Endpoint.** `GET rest/system/security/score?browser=<https|http-loopback|http>`, reserved to administrators. The
  score is computed at each request, and never stored.
- **Statuses.** A check is `pass` (ratio 1), `partial` (a ratio between 0 and 1), `fail` (ratio 0), `unknown` (the
  check could not read what it needs) or `na` (not applicable to this installation). `unknown` and `na` checks are left
  out of the score.
- **Score.** The weighted average of the ratios of the scored checks, from 0 to 100.
- **Caps.** Some failures expose everything, whatever the rest: a failing check with a cap lowers the score to this cap.
  The card then says which check caps the score, and the score without the cap.
- **Grades.** 80 and above is good, 50 to 79 is to check, below 50 is bad.
- **Isolation.** Each check runs alone, in its own read-only transaction. A check that fails to run is `unknown`, and
  the others still run. The logs then name the check and the exception class only.
- **No secret leaves the API.** The results hold counts and identifiers, such as a node and a parameter, never a value.
- **UI facts.** The checks about the UI container read the facts that the Ligoj UI adds to the score request only, in
  the `X-Ligoj-Ui-Facts` header. The UI removes this header from every client request, so a client cannot forge it.
  Without these facts, as when the API is called directly or behind an older UI, these checks are `unknown`.

| Category | Checks |
|---|---|
| Authentication | `login-mode`, `mfa`, `mfa-admins`, `admins`, `api-tokens`, `session-cookie`, `user-role-admin`, `iam-provider`, `admin-api-tokens`, `initial-token`, `mixed-permissions`, `max-sessions`, `api-key-login`, `preauth-credentials`, `run-as-duration` |
| Secrets | `master-default`, `master-store`, `secured-values`, `secret-not-secured`, `weak-secrets`, `secured-configuration`, `database-password`, `actuator-values`, `debug-logging`, `master-weak`, `api-token-secret`, `actuator-heapdump` |
| Transport | `browser-https`, `ui-to-api`, `api-to-database`, `database-superuser`, `url-parameters`, `ssl-verify`, `api-exposure` |
| Plugins | `plugin-signatures`, `signature-required`, `plugin-updates`, `plugin-repository` |
| Platform | `container-root`, `spring-profile`, `hook-path`, `cache-network`, `file-path` |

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

## `login-mode`

**Login mode** · weight 3 · caps the score at 20

- **Objective.** The UI checks the password of the users, through the API (`Rest`) or an OpenID Connect provider
  (`OAuth2Bff`).
- **Measure.** The `security` setting of the UI. `Trusted` fails, any other mode passes.
- **Why it matters.** The `Trusted` mode accepts any login without a password: anyone reaching the UI acts as any
  user, the administrators included.
- **How to fix.** Set the UI property `security` to `Rest` or `OAuth2Bff`.

## `mfa`

**MFA** · weight 2

- **Objective.** The users can protect their login with a second factor, when Ligoj checks the passwords itself.
- **Measure.** The UI setting `security.mfa.enabled`. Not applicable with an external login: `OAuth2Bff`, or a
  pre-authentication header.
- **Why it matters.** Without a second factor, a stolen or guessed password alone opens the account.
- **How to fix.** Set the UI property `security.mfa.enabled` to `true`.

## `mfa-admins`

**Administrators MFA** · weight 3

- **Objective.** Every administrator has registered an MFA device.
- **Measure.** The share of the administrators, as listed by `admins`, holding at least one MFA device. The switch of
  `mfa` only makes MFA available: a code is asked only once a user registers a device. Not applicable with an external
  login, when MFA is off, since `mfa` already fails, or without any administrator. The findings list the
  administrators without a device.
- **Why it matters.** An administrator account controls every project, tool and secret: it is the first target of a
  password attack.
- **How to fix.** Each listed administrator registers an MFA device from their profile.

## `admins`

**Administrators** · weight 1

- **Objective.** Few users hold an administrator role.
- **Measure.** The users holding a role with the API authorization `.*` for every method: assigned in the database, or
  granted by an identity group named after this role, as plugin-id grants each group of a user in its exact, upper and
  lower case forms. Up to 3 passes, up to 10 is partial, more fails. The findings list the administrators.
- **Why it matters.** Each administrator account is a full access path to the platform: fewer accounts, smaller
  attack surface.
- **How to fix.** Keep three administrators or fewer. Give the others a narrower role, or remove them from the identity
  group named after the administrator role.

## `api-tokens`

**API tokens** · weight 1

- **Objective.** Every API token expires within a year.
- **Measure.** The share of the API tokens expiring within 365 days. A token without expiration does not comply. Not
  applicable without any token. The findings list the other tokens, as `user:token name`.
- **Why it matters.** A token without expiration keeps working after its owner leaves, or after a leak, until someone
  notices.
- **How to fix.** Give the listed tokens an expiration within a year, or replace them.

## `session-cookie`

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

## `user-role-admin`

**Default role** · weight 3 · caps the score at 20

- **Objective.** The `USER` role, granted to every user, is not an administrator role.
- **Measure.** Whether `USER` holds the administrator authorization: the API pattern `.*` for all methods.
- **Why it matters.** Every user, including the ones created by the identity provider, is then an administrator.
- **How to fix.** Remove the API `.*` authorization of the `USER` role, from the role administration page, and give
  the administrator rights through a dedicated role.

## `iam-provider`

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

## `admin-api-tokens`

**Administrator API tokens** · weight 2

- **Objective.** The API tokens of the administrators expire.
- **Measure.** The share of the administrators' API tokens having an expiration date. Not applicable without any. The
  findings list the tokens without expiration, as `login:name`.
- **Why it matters.** Such a token acts with all the rights of its owner, forever, wherever it was copied: scripts, CI
  variables, laptops.
- **How to fix.** Create the tokens again with an expiration date, then delete the listed ones.

## `initial-token`

**Initial API token** · weight 2

- **Objective.** The API token created for the initial user at the first start is gone.
- **Measure.** Whether the token `ligoj.initial.user.token.name`, `auto-install` by default, of the initial user
  `ligoj.initial.user.name`, `ligoj-admin` by default, still exists, and whether `ligoj.initial.user.action` is
  `reset`. The findings list the token as `login:name`, and `action=reset`.
- **Why it matters.** The value of this administrator token is either set in the configuration, or printed in the API
  log at the first start. The `reset` action sets it again at each start.
- **How to fix.** Give the automation its own expiring tokens, delete the initial token, and remove the `reset` action.

## `mixed-permissions`

**Redundant authorizations** · weight 1

- **Objective.** A role granted the `.*` pattern of a type holds no other authorization of this type that the wildcard
  already covers.
- **Measure.** For each role holding a `.*` authorization, API or UI, its other authorizations of the same type with
  the same method, or any method when the wildcard has none. The ratio is the share of these roles without any. The
  findings list them as `role type method pattern`.
- **Why it matters.** Such an authorization changes nothing: either it is redundant, or it is a typo for an intended
  restriction, and the role keeps the full access.
- **How to fix.** Delete the listed authorizations, or replace the wildcard with the intended patterns.

## `max-sessions`

**Concurrent sessions** · weight 1

- **Objective.** A user holds one UI session at a time.
- **Measure.** The UI setting `security.max-sessions`. 1 passes, more is partial, 0 or less, unlimited, fails.
- **Why it matters.** With a single session, a stolen session ends when its owner logs in again, and the owner sees
  the other login.
- **How to fix.** Set `security.max-sessions` to `1` on the UI.

## `api-key-login`

**Login by API key** · weight 1

- **Objective.** The UI does not accept an API key in the URL to open a session.
- **Measure.** The UI setting `ligoj.security.login-by-api-key`. `true` fails.
- **Why it matters.** An API key in a URL ends in the browser history, the proxy and server logs, and the referrer
  headers.
- **How to fix.** Set `ligoj.security.login-by-api-key` to `false` on the UI, and send API keys in headers.

## `preauth-credentials`

**Pre-authentication credentials** · weight 1

- **Objective.** A pre-authentication identity header comes with a credentials header.
- **Measure.** With `security.pre-auth-principal` set on the UI, whether `security.pre-auth-credentials` is set too.
  Without it, partial. Not applicable without pre-authentication.
- **Why it matters.** Without credentials, the UI trusts the identity header as is: only the network rules forcing
  every request through the authenticating proxy prevent a forged identity.
- **How to fix.** Set `security.pre-auth-credentials` to the token header of the proxy, such as
  `X-Amzn-Oidc-Accesstoken`, and make sure the UI is reachable through the proxy only.

## `run-as-duration`

**Browser run-as duration** · weight 1

- **Objective.** An administrator acts as another user in the browser for 20 minutes at most.
- **Measure.** The setting `ligoj.run-as.browser.max-minutes`, from the Ligoj configuration, else the API properties
  or environment. 20 by default. Up to 20 passes, 0 or less disables the browser run-as and passes, more is partial,
  20 divided by the setting.
- **Why it matters.** During a run-as, the browser of the administrator acts with the rights of another user. A long
  window leaves an unattended browser doing so for longer, and blurs who did what in the audit.
- **How to fix.** Set `ligoj.run-as.browser.max-minutes` to `20` or less, or `0` to disable the browser run-as.
  `ligoj.run-as.restricted-methods`, such as `DELETE`, also refuses methods on every run-as request.

## Secrets

## `master-default`

**Master password** · weight 3 · caps the score at 30

- **Objective.** The master password encrypting the stored secrets is not the default `public`.
- **Measure.** A marker encrypted with `public` is decrypted with the running master password. This works for every
  password source, the external secret manager included.
- **Why it matters.** The default is public: anyone holding a database dump decrypts every stored secret.
- **How to fix.** Rotate the master password with `POST rest/system/configuration/crypto/rotate` while the current one
  is in place. Never change it before a restart instead: every stored secret would become unreadable. The new secret is
  saved in the external secret manager or in the key file, else returned: store it then in `APP_CRYPTO_PASSWORD` before
  the next restart. The rotation encrypts again the configuration and the MFA secrets only: enter again the secured
  parameter values of the nodes and the subscriptions.

## `master-store`

**Master password source** · weight 2

- **Objective.** The master password comes from an external secret manager, else from an environment variable or a key
  file.
- **Measure.** The source of the running master password, in the resolution order of the API. External secret manager
  passes. Environment variable `APP_CRYPTO_PASSWORD` or key file is partial. System property `app.crypto.password` or
  properties file fails.
- **Why it matters.** A system property shows in the process list and in the diagnostics, where any local user or a
  support dump reads it. A properties file holds it in clear text on disk.
- **How to fix.** Read the master password from an external secret manager (`app.crypto.vault.url`), else from
  `APP_CRYPTO_PASSWORD` or a key file.

## `secured-values`

**Secured values** · weight 3

- **Objective.** The values of the secured parameters of the nodes and the subscriptions are encrypted in the database
  with the running master password.
- **Measure.** The share of these values that the running master password decrypts. A value in clear text, or
  encrypted with another master password, does not comply. Blank values and external references are left out. Not
  applicable without any secured value. The findings list the other values, as `node or subscription` and `parameter`.
- **Why it matters.** A value stored in clear text reads as is in a database dump. A value encrypted with another key
  cannot be used by its tool.
- **How to fix.** Enter again and save the listed values.

## `secret-not-secured`

**Unsecured secrets** · weight 2

- **Objective.** The parameters having a secret name are declared secured by their plugin.
- **Measure.** The share of the text parameters having a secret name, and at least one value, that their plugin
  declares secured. The findings list the other parameters.
- **Why it matters.** The values of these parameters are stored in clear text, and shown as is in the UI and the API.
- **How to fix.** Ask the vendor of the plugin to declare these parameters secured, or use an external secret.

## `weak-secrets`

**Weak secrets** · weight 2

- **Objective.** No secret is a weak value, or equal to its user name.
- **Measure.** The secured parameter values, and the configuration entries having a secret name, are checked in memory
  against the weak value rules, and compared, ignoring the case, with the `user` or `username` parameter of the same
  node or subscription. The findings list the weak entries, never their values.
- **Why it matters.** These values are the first ones an attacker tries: their tool is open to anyone.
- **How to fix.** Replace the listed secrets.

## `secured-configuration`

**Secret configuration** · weight 2

- **Objective.** The configuration entries having a secret name are stored encrypted.
- **Measure.** The share of the database configuration entries having a secret name that are encrypted. The values of
  the environment and of the properties files are left out. Not applicable without any such entry. The findings list
  the entries in clear text.
- **Why it matters.** A configuration secret in clear text reads as is in a database dump.
- **How to fix.** Save again the listed configuration values as secured, from the configuration page.

## `database-password`

**Database password** · weight 2

- **Objective.** The API does not connect to the database with the default password.
- **Measure.** The effective `jdbc.password` is compared in memory with the default `ligoj` of the application
  properties.
- **Why it matters.** The default password is public: anyone reaching the database port reads and changes all the data.
- **How to fix.** Change the password of the database user, then `jdbc.password` of the API.

## `actuator-values`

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

## `debug-logging`

**Debug logs** · weight 1

- **Objective.** The security, SQL binding and web service loggers are not at debug level.
- **Measure.** The levels of `org.springframework.security`, `org.ligoj.bootstrap.core.security`,
  `org.hibernate.orm.jdbc.bind` and `org.apache.cxf` in the API, and of `org.springframework.security`,
  `org.ligoj.app.http.security` and `org.eclipse.jetty.server.HttpChannel` in the UI. Any DEBUG or TRACE level fails.
  The findings list the API loggers, and `ui` for the UI ones.
- **Why it matters.** At debug level, these loggers write credentials, tokens and secret parameter values to the logs.
- **How to fix.** Set the listed loggers back to INFO. For the UI HTTP traces, remove the system property
  `log4j2.jetty.http.level` or set it to `warn`.

## `master-weak`

**Weak master password** · weight 3 · caps the score at 30

- **Objective.** The master password is not a weak value.
- **Measure.** The master password, read again from its source as the API reads it at startup, against the weak
  value rules: the external secret manager, else a property, an environment variable or a key file. Never output.
  `unknown` when no source defines it. After a rotation, a source the API cannot update, such as an environment
  variable, holds the previous password until it is replaced.
- **Why it matters.** The master password encrypts every secret of the database: a guessable one decrypts a stolen
  dump.
- **How to fix.** Rotate the master password to a long random value with
  `POST rest/system/configuration/crypto/rotate`, then store it as the `master-store` check recommends. The rotation
  encrypts again the configuration and the MFA secrets only: enter again the secured parameter values of the nodes and
  the subscriptions.

## `api-token-secret`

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

## `actuator-heapdump`

**Heap dump endpoint** · weight 1

- **Objective.** The API does not expose its heap dump.
- **Measure.** Whether `heapdump` is in `management.endpoints.web.exposure.include`, or `*`, without being excluded or
  disabled. Exposed is partial: the endpoint is reachable by the administrators only, through the UI.
- **Why it matters.** A heap dump holds the master password and every decrypted secret: one download exposes them all.
- **How to fix.** Add `heapdump` to `management.endpoints.web.exposure.exclude` on the API.

## Transport

## `browser-https`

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

## `ui-to-api`

**UI to API** · weight 2

- **Objective.** The UI reaches the API over HTTPS, or over a private network.
- **Measure.** The scheme and the host class of the UI setting `ligoj.endpoint`, never the URL itself. HTTPS passes,
  plain HTTP to a private host is partial, plain HTTP to another host fails.
- **Why it matters.** The UI forwards the user identity and the data to the API: over a public network in clear text,
  they can be read or forged.
- **How to fix.** Set `ligoj.endpoint` to an HTTPS URL of the API, or keep the API on a private network.

## `api-to-database`

**API to database** · weight 2

- **Objective.** The connection of the API to the database uses TLS, or stays on a private network.
- **Measure.** PostgreSQL: `pg_stat_ssl` of the current session. MySQL and MariaDB: the session status `Ssl_cipher`.
  The host class comes from the JDBC URL. TLS passes, no TLS to a private host is partial, no TLS otherwise fails.
- **Why it matters.** All the data, the encrypted secrets included, cross this link.
- **How to fix.** Enable TLS on the database connection, such as `sslmode=require` in `jdbc.urlparam` for PostgreSQL.

## `database-superuser`

**Database user** · weight 2

- **Objective.** The database user of the API is not a superuser.
- **Measure.** PostgreSQL: `rolsuper` of the current user. MySQL and MariaDB: the `SUPER` privilege, or
  `ALL PRIVILEGES ON *.*`, in `SHOW GRANTS`.
- **Why it matters.** A superuser reads files, runs commands or reaches the other databases of the server: one SQL
  injection then compromises the whole server.
- **How to fix.** Connect the API with a database user owning the Ligoj schema only.

## `url-parameters`

**Parameter URLs** · weight 2

- **Objective.** The URLs of the tool parameters use a secure scheme.
- **Measure.** The values of the parameters whose name ends with `:url`, and any value starting with `http://`,
  `ldap://` or `ftp://`. `https`, `ldaps` and `ftps` comply. Plain schemes to the local machine are left out. Not
  applicable without any URL. The findings list the other values, as `node or subscription` and `parameter`.
- **Why it matters.** Ligoj sends the credentials of the tools over these URLs: in clear text, they can be read on the
  network.
- **How to fix.** Use `https`, `ldaps` or `ftps` in the listed URLs.

## `ssl-verify`

**TLS verification** · weight 2

- **Objective.** The API verifies the TLS certificates of the tools.
- **Measure.** The system property `ligoj.sslVerify` of the API. As the API reads it, any defined value other than
  `true`, such as `false`, `0` or `no`, fails.
- **Why it matters.** Without verification, anyone on the network path impersonates a tool and receives its
  credentials.
- **How to fix.** Remove `-Dligoj.sslVerify=false`, and add the private certificate authorities to the trust store, see
  `javax.net.ssl.trustStore`.

## `api-exposure`

**API listening address** · weight 2

- **Objective.** The API listens on the loopback interface only.
- **Measure.** The API setting `server.address`, `SERVER_HOST` in the image. A loopback address passes. Any other
  address, or none, which means all of them, is partial: the network rules are out of sight. The findings give the
  address, `*` for all.
- **Why it matters.** The API trusts the identity header sent by the UI: whoever reaches its port acts as any user.
- **How to fix.** Keep `SERVER_HOST=127.0.0.1` when the UI shares the network of the API. Otherwise, restrict the API
  port to the UI with network rules, such as an unpublished container port or a network policy.

## Plugins

## `plugin-signatures`

**Signatures** · weight 2

- **Objective.** The installed plugins are signed, and their signature is verified against the vendor truststore.
- **Measure.** The plugins of the plugins directory: verified counts 1, signed without a trusted certificate 0.5,
  unsigned 0. Any invalid signature fails. The plugins embedded in the application are left out. Not applicable without
  any plugin. The findings list the plugins not verified.
- **Why it matters.** A plugin runs with all the rights of the API: an unsigned plugin may have been altered.
- **How to fix.** Install the plugins signed by their vendor, and add the vendor certificate to the truststore.

## `signature-required`

**Required signatures** · weight 1

- **Objective.** The API refuses the unsigned plugins.
- **Measure.** The system property `ligoj.plugin.signature.required`, with an existing vendor truststore:
  `ligoj.plugin.signature.truststore`, else `plugin-vendors.p12` in the Ligoj home.
- **Why it matters.** Otherwise, any plugin file dropped in the plugins directory is loaded.
- **How to fix.** Set `ligoj.plugin.signature.required` to `true`, with the vendor truststore.

## `plugin-updates`

**Plugin updates** · weight 1

- **Objective.** The installed plugins are at their latest version.
- **Measure.** The versions of the central repository. Unknown when the repository is unreachable or slower than 5
  seconds. Not applicable without any plugin. The findings list the plugins to update.
- **Why it matters.** The new versions carry the security fixes.
- **How to fix.** Update the listed plugins from the plugin page.

## `plugin-repository`

**Plugin repositories** · weight 2

- **Objective.** The plug-in repositories are reached over HTTPS.
- **Measure.** The configured `plugins.repository-manager.<id>.search.url` and `.artifact.url`. A plain HTTP one fails.
  The built-in defaults use HTTPS. The findings list the settings as `<id>.search.url` or `<id>.artifact.url`.
- **Why it matters.** A plug-in downloaded over plain HTTP can be replaced in transit, and runs with the rights of the
  API.
- **How to fix.** Use the HTTPS URL of the repository.

## Platform

## `container-root`

**Runs as root** · weight 1

- **Objective.** The API and the UI do not run as root.
- **Measure.** The user of the API process, and of the UI process from the UI facts. Either one being `root` fails.
- **Why it matters.** A flaw in the application then gives the root rights inside the container, one step closer to
  the host.
- **How to fix.** Run the API and UI containers with a non-root user.

## `spring-profile`

**Production profile** · weight 3 · caps the score at 20

- **Objective.** The API and the UI run with the `prod` Spring profile.
- **Measure.** The active profiles of the API, and the `prod` fact of the UI. Either one without `prod` fails. The
  findings name it, `api` or `ui`.
- **Why it matters.** The security configurations of both containers are only loaded with the `prod` profile: without
  it, the authentication and the authorizations are gone.
- **How to fix.** Keep `spring.profiles.active=prod`, or add `prod` to the active profiles.

## `hook-path`

**Hook commands** · weight 3

- **Objective.** The hook commands are limited to scripts inside the Ligoj home or its parent.
- **Measure.** The literal directory of each `ligoj.hook.path` pattern: its text after `^`, up to the first regular
  expression metacharacter, escaped characters taken literally, cut after its last `/`, then normalized. It must be
  inside the parent of the Ligoj home, `/home` for the `/home/ligoj` home of the image. The default `^$` disables the
  hooks and passes. The ratio is the share of compliant patterns, the findings list the others.
- **Why it matters.** A hook runs a command with the rights of the API: a broad pattern such as `^/.*` lets an
  administrator account run any program.
- **How to fix.** Narrow the patterns to a scripts directory, such as `^/home/hooks/[a-z-]+\.sh( .*)?$`.

## `cache-network`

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

## `file-path`

**File transfers** · weight 2

- **Objective.** The file transfers are limited to directories inside the Ligoj home or its parent.
- **Measure.** The same rule as `hook-path`, for the `ligoj.file.path` patterns.
- **Why it matters.** A broad pattern lets an administrator account read or write any file the API can reach, its
  configuration and keys included.
- **How to fix.** Narrow the patterns to dedicated directories, such as `^/home/files/.*`.
