# Architecture

![architecture](docs/assets/img/architecture.png)

Ligoj runs as two Spring Boot containers in front of a database:

```
                     :8080                    :8081
 Browser  ─────────>  ligoj-ui  ───────────>  ligoj-api  ──────>  ligoj-db
 (Vue 3 SPA)         Spring Boot             Spring Boot          MySQL / PgSQL
                     + Vue assets            REST API
                     + REST proxy            + Java plugins
```

| Service       | Image                     |  Port  | Description                                                                       |
| ------------- | ------------------------- | :----: | --------------------------------------------------------------------------------- |
| **ligoj-db**  | `mysql:8` / `postgres:17` |   —    | Database. Not exposed outside the Docker network.                                 |
| **ligoj-api** | `ligoj/ligoj-api`         | `8081` | Stateless REST backend + Java plugins. Only container with DB/LDAP access.        |
| **ligoj-ui**  | `ligoj/ligoj-ui`          | `8080` | Vue 3 SPA + stateful Spring Boot session holder / REST proxy in front of the API. |

`ligoj-api` is never meant to be reachable directly by end users — only `ligoj-ui` (session holder + REST proxy) is exposed. See [Docker Execution](#docker-execution)
and [Deployment with Docker Compose](#deployment-with-docker-compose).

# Key features

The backend container assumes the business role of the application, is stateless, scalable and based on extensive use of convention over configuration design.

## Relevant stack parts

* Java
* Spring baseline: core, security and data
* Apache CXF, not Spring-WS
* JPA
* Frontend: Vue 3 SPA (Vite, Pinia, Vuetify) — see [UI](#ui) and [app-ui/REWRITE_VUEJS.md](app-ui/REWRITE_VUEJS.md)

# Philosophy

The main ideas are Convention over Configuration and modularity.

## Convention over Configuration

There is a default behavior based on convention, but it's always possible to override it.

## REST Endpoint

By convention, the [status code](https://en.wikipedia.org/wiki/List_of_HTTP_status_codes) is determined for you (200, 204, 400, ...) and follows best practices.

## Exception handling

Avoid using "try-catch" statements in your application. Let the error reach the filters that will generate the status code and REST payload for you. See [[Exception handling]].

## Validation handling

Implicit validation management is handled before the REST controller is actually called. Properties mapping, types, and BVAL constraints are managed for you. This avoids a lot of unnecessary code and
tests. See [[Jackson Ext]] and [[CXF Ext]].

## Entity equals/hashCode

No `equals` or `hashCode` are required. The design on top of Spring-Data implies these methods are not required to build a consistent cache for Hibernate.

## Getter/setter

Thanks to [Lombok](http://projectlombok.org/), don't write `getX` and `setX` anymore.

## Basic ORM operations

Thanks to [Spring Data](https://projects.spring.io/spring-data-jpa/), basic operations such as `findAll` or `findOne` are available at zero cost. In addition, some operations have been added (
`findAllBy`, `findOneExpected`, ...), see [[Spring-Data Ext]].

## Database mapping

JPA-to-DDL generation is backed by Hibernate. We have added conventional `ManyToOne` column naming ensuring the proper compatibility with constraints (`@Unique`,...), case-insensitive databases and
exception handling. See [[Hibernate Ext]].

## Security over REST

With REST comes the conventional meaning of `GET`, `POST`, etc. methods. The integrated RBAC security layer facilitates dynamic security configuration.

## Modularity

Split your code to make a microservices grid, instead of having a global configuration file (XML, YML,...), a centralized Spring-Boot Java configuration, or some boilerplate code to register your
features.

## Cache

With Hazelcast, even with Spring Boot, you cannot easily split the `CacheConfig`. We have built a merged configuration that collects the available `CacheConfig` to register them to the
`HazelcastInstance`. See [[Hibernate Ext]].

## JPA

JPA specification requires that your `orm.xml` accompanies your entities, even with `package` auto-discovery classes. But in a modular application, it's not possible to anticipate the entities you'll
get in the classpath. See [[Hibernate Ext]].

# Features

## Editing Data pivot (CSV)

```java
@Autowired
private CsvForJpa csvForJpa;

csvForJpa.insert("csv", Entity.class);
```

See `CsvForJpa.java`.

### Description

Maintaining test data can be a pain. The current solutions are:

* external data stored as a dump: hard to update, to manipulate data and to handle the generated identifier
* fully coded in the tests with some `em.persist(..)` in the JUnit tests: the more data, the larger the amount of code, no global view of the data. On the other hand, you gain a strongly typed
  dataset.

In addition to these solutions, there is the CSV format:

* CSV is common, compact (more than JSON), and easy to handle: filtering, ordering, etc., with your favorite Excel-like editor
* Mostly all database editors support import or export in CSV format
* CSV parsing and generation are fast and simple and do not require many libraries

The CSV format is not mandatory for your data, there is a built-in integration.

### Sample

Test class

```java
public class MyTest {
  @Autowired
  private CsvForJpa csvForJpa;
  public @Test void test() {
    csvForJpa.insert("csv", PublicProfile.class, Person.class);
    // Data is now in my base
  }
}
```

Entities

```java
public @Entity @Getter @Setter class PublicProfile {
  private @Id String id;
  private Date since;
}
public @Entity @Getter @Setter class Person extends AbstractPersistable<Integer> {
  private String firstName;
  private String lastName;
  private Integer age;
  private @ManyToOne PublicProfile profile;
}
```

CSV files `public-profile.csv`, `publicprofile.csv` are accepted

```csv
jdoe;2018-04-01
jdoe2;12/08/2012
henry;2018-01-04T09:23:45.017+01:00
alpha
```

`person.csv`

```csv
John;Doe;21;jdoe
Jane;Doe;21;jdoe2
Marc;;23
Henry;;henry
```

This will read the file `csv/person.csv` and will persist one entry per row in `MyEntity` JPA entity. Then will do the same for `csv/public-profile.csv`.

### More complex usage

Many options are available: separator, encoding and headers.

As a CSV file contains only data of one entity, it could be difficult to handle the relation between two entities. In the previous sample, the relationship was conventional with the `id` property, and
the order followed the field declaration order. For more complex usage, headers must be explicitly defined.

Entities

```java
public @Entity @Getter @Setter class PublicProfile extends AbstractPersistable<Integer> {
  private String displayName;
}
public @Entity @Getter @Setter class PrivateProfile {
  private @Id String login;
  private String mail;
}
public @Entity @Getter @Setter class Person extends AbstractPersistable<Integer> {
  private String firstName;
  private String lastName;
  private Integer age;
  private @ManyToOne PrivateProfile publicProfile;
  private @ManyToOne PublicProfile privateProfile;
  private @ManyToOne PublicProfile friendProfile;
}
```

CSV files `public-profile.csv`

```csv
displayName
jdoe
jdoe2
```

`private-profile.csv`

```csv
login;mail
login1;john.doe@sample.com
login2;jane.doe@other.com
```

`person.csv`

```csv
firstName;lastName;age;publicProfile.displayName;privateProfile.mail;friendProfile.id!
John;Doe;21;jdoe;john.doe@sample.com;1
Jane;Doe;21;jdoe2;jane.doe@other.com;2
```

### Code sheets

* Order matters:
    * Inside the CSV, a row can reference itself and or a previous one
    * Since an entity can refer to another one, the `class` parameters must follow this relationship
* Date formats: `yyyy-MM-dd'T'HH:mm:ssZ`, `yyyy-MM-dd'T'HH:mm:ss.SSSXXX`, `yyyy/MM/dd`, `dd/MM/yyyy` and optional `HH:mm`, `HH:mm:ss` and `/` or `-` separator variants.
* Header format: `jpaProperty(.joinProperty)?!?`
    * `jpaProperty`: Raw value, date, enumeration value (case-insensitive),...
    * `jpaProperty.joinProperty`: Join property. Implies a `SELECT * FROM JoinEntity WHERE joinProperty = :value`
    * `jpaProperty.generatedId!`: Join to a generated `@Id` property. Implies a `SELECT * FROM JoinEntity` and then select the n-th row. This way, you can join the table by its generated incremented
      identifier.
* `CsvForJpa#insert(..)` inserts the entries without deleting previous ones.
* `CsvForJpa#reset(..)` will delete all previous JPA entries in the reversed `classes` order, and then will insert the JPA entries from the CSV.
* `CsvForJpa#cleanup(..)` will delete all previous JPA entries in the reversed `classes` order.
* `CsvForJpa#toJpa(..)` will only return the corresponding JPA entries.

## Security

This section discusses the [O]RBAC mechanism implemented in this application. This is the most complex feature.

The ordered implied security levels:

* Authentication checks one of the enabled authentication providers
* [URL access granted by static configuration](#url-access-granted-by-static-configuration)
* [URL access granted by RBAC](#url-access-granted-by-rbac)
* [Resource access](#resource-access) granted by ORBAC
* Organization Role Based Access Control are related to identity plugins derived from [ligoj/plugin-id](https://github.com/ligoj/plugin-id). These plug-ins map users from a repository like LDAP to
  groups and permissions.

All work with a `deny all` by default.

The [security score](#security-score) checks the hardening of a running installation, and tells what to fix first.

### Vocabulary

Many terms are used in this documentation and the definitions will make the explanations lighter:

* User: A user defined in the IAM system.
* Principal: The current authenticated user.
* Credentials: A set of information proving the identity of the principal.
* Role: Simple logical name aggregating authorizations. Unauthenticated users have the `ROLE_ANONYMOUS` role.
* Role Assignment: A role associated with a user. A user can have any number of roles. The role `USER` (even if it is not defined) is granted to any authenticated user.
* System Administrator: A principal user having an `api` authorization with the `.*` pattern.
* Group: A set of users. A group can be within another group. A user can be member of any number of groups. Note that a group may not be empty depending on the underlying IAM provider, but a virtual
  and invisible user may be kept for empty groups.
* Company: A set of users. A company can be within another company. A user is a member of exactly one company.
* Container: Company or group.
* Container scope: A logical LDAP-like sub-tree to classify a container. At creation time of a container, this scope ensures the container is created in the correct hierarchy. At read time, it is used
  to display the containers by adding a logical type to them.
* Node: A service, tool or tool instance, see the Subscription documentation.
* Tree: An abstract hierarchical path. (to-do) A bit difficult to explain for now...
* Resource: Container, user, node or a tree.
* Delegate: A read permission given to a receiver for a container.
    * A receiver can be any resource. The delegate receiver's type is either `USER`, `GROUP` or `COMPANY`.
    * There is a `write` flag allowing to write in this container.
    * There is also an "admin" flag allowing the receiver to share this delegate with another visible resource.
* Project: A team owning a set of subscriptions, see the Subscription documentation.
* Project leader: The main contact of the project, and default manager of the project.
* Hook: A script executed when a specific event occurs.

### Authorization

Access to URLs depends on the following properties:

* `method`: `GET`, `POST`, `PUT`, `DELETE` or `null` for all of them.
* `pattern`: A regular expression of the URL to match:
    * `.*`: any URL
    * `^rest/.*`: any REST URL
    * `^rest/my-resource/\d+`: access to `my-resource` by their identifier only.
* `type`:
    * `ui`: This authorization is based on the fragment part of the URL
    * `api`: The URL corresponds to a REST access. The matched URL starts with the path without the context and includes the query parameters.

### How it works?

The `ui` authorization is based on the fragment part of the URL, so it is only checked by the browser. This is not really secure, and is only relevant to disable, hide, or remove UI components the
principal should not see. You may notice this kind of authorization could be overridden by the user at the browser side. As a best practice, this kind of authorization **must** be associated with a
corresponding `api` authorization.

The `ui` security can be avoided by the user when he/she requests separately each JavaScript/CSS/HTML,... static resources, but the data are guarded by the `api` authorizations.

The `api` authorization is checked at the server side for each REST access (see [At the server side](#at-the-server-side)), and is partially used at the browser side.

### At the browser side

The session settings (`GET rest/session`) deliver the principal's `uiAuthorizations` and
`apiAuthorizations` regex sets to the Vue SPA, which applies them declaratively (administrators
bypass every check):

- **Navigation**: the sidebar entries carry an `auth` resource path checked against
  `uiAuthorizations` via `auth.isAllowed(path)` — unauthorized entries (and any section left
  without children) are not rendered. Same check guards direct URL navigation.
- **Actions**: buttons, menu items and other per-action components are gated with
  `v-if="auth.isAllowedApi(path, method)"` against `apiAuthorizations` — e.g. a "Delete" button
  requires `rest/service/id/user` with `DELETE`. The component simply isn't rendered when the
  REST call it triggers would be refused.

Both helpers live in the host auth store (`@ligoj/host` → `useAuthStore`); the patterns and the
per-view conventions are detailed in [app-ui/REWRITE_VUEJS.md](app-ui/REWRITE_VUEJS.md).

### At the server side

Each HTTP request to `api` endpoint is checked by this guard.

The sub-steps:

- Authentication
- Role attachment to the principal
- Authorization based on resolved roles

The authentication is first implied. The built-in authentication feature is based on `x-api-key` and `x-api-user` headers or parameters.

- When both are provided, they are checked.
- Otherwise, when only `x-api-user` or `x-api-key` is provided, they are ignored, and then the plugins implementing `IdentityServicePlugin` are involved

The roles living in `S_ROLE` tables are collected from:

1. The `S_ROLE_ASSIGNMENT` table, maintaining the relationship between users and roles.
2. The plugins contributing to `ISessionSettingsProvider`. For example, roles mapped from LDAP or external APIs. This contribution can be disabled at request level with the `x-api-local-roles` header
   set to `true`. Through the UI, only an API key request may send it. Such details are never cached.

From the resolved roles, the set of permissions is checked against the current request.
The access is granted when there is at least one permission having its `pattern` and `method` matching the current HTTP request URL.

The matched URL starts after the context path, without the leading `/`, and includes the query part. Samples:

* `.*`: any URL, `/rest`, `/manage` (actuator), ... all endpoints
* `^rest/.*`: any REST URL. Not actuator endpoint.
* `^rest/my-resource/\d+`: access to `my-resource` by their identifier only.

Unauthorized access gets a `401` response.

### Cache

For this real-time URL access, the system uses caches. Therefore, if you want to update theses authorizations directly in the database, without using REST services, you need to invalidate the
`authorizations` cache at [/#/system/cache](http://localhost:8080/ligoj/#/system/cache).

### URL access granted by static configuration

Static security is based on Spring-Security, and defines a simple Role Based Access Control. Pattern-based URLs are static and cannot be easily changed at runtime. This security is the first firewall.
It can only be updated by creating your own spring-security XML or Spring-Boot Java configuration.

The security design is based on the `ligoj-ui` container that decides whether a request is forwarded to `ligoj-api` for the next security level. The final authentication and the authorization are
always performed by the `ligoj-api` container.

The decision follows this matrix:

| URL               | Session | API Key | [PreAuth](#pre-authenticated-access) | Login | Auth.     | Response | Notes                                             |
| ----------------- | ------- | ------- | ------------------------------------ | ----- | --------- | -------- | ------------------------------------------------- |
| public            | *       | *       | *                                    | *     | *         | `200`    | Whitelisted page                                  |
| /rest/*           | Yes     | *       | *                                    | *     | Granted   | `200`    | Authorization is checked by `ligoj-api`           |
| /rest/*           | No      | No      | Not configured                       | *     | Refused   | `401`    | Unauthorized by `ligoj-api`                       |
| /rest/*           | No      | Invalid | Not configured                       | KO    | *         | `403`    | API key refused by `ligoj-api`                    |
| /rest/*           | No      | Valid   | Not configured                       | OK    | Granted   | `200`    | API key and authorization accepted by `ligoj-api` |
| /rest/*           | No      | Valid   | Not configured                       | OK    | Refused   | `200`    | Unauthorized by `ligoj-api`                       |
| /rest/*           | No      | Valid   | Not configured                       | OK    | Refused   | `200`    | Unauthorized by `ligoj-api`                       |
| /login-by-api-key | No      | Valid   | Not configured                       | OK    | Is admin  | `200`    | Only administrators can use this feature          |
| /login-by-api-key | No      | *       | *                                    | OK    | Not admin | `302`    | Redirection to login form or OAuth page.          |
| (other)           | Yes     | *       | *                                    | *     | Granted   | `200`    | Private, not `/rest` Authorized by `ligoj-api`    |
| (other)           | No      | *       | Not configured                       | *     | Refused   | `403`    |                                                   |
| (other)           | No      | *       | Missing                              | *     | *         | `401`    |                                                   |
| (other)           | No      | *       | Invalid                              | KO    | *         | `401`    | Login refused by `ligoj-api`                      |
| (other)           | No      | *       | Valid                                | OK    | Granted   | `200`    | Logged and granted by `ligoj-api`                 |
| (other)           | No      | *       | Valid                                | OK    | Refused   | `403`    | Logged and unauthorized by `ligoj-api`            |

### Pre-authenticated access

Pre-authentication is an authentication performed by a trusted security component between your users and the `ligoj-ui` container. This component forwards only trusted requests and adds specific
headers in the forwarded request to the `ligoj-ui` container.

The `PreAuth` filter, can be enabled by the arguments `-Dsecurity.pre-auth-principal=${HEADER_PRINCIPAL}` and `-Dsecurity.pre-auth-credentials=${HEADER_CREDENTIAL}` of `ligoj-ui` at launch time only.
When these arguments are empty, the `PreAuth` filter is not enabled. When enabled, both headers must be included in the incoming request, otherwise the response will be a `401` error.
Both arguments go together: `ligoj-ui` does not start with the principal header only.

**Warning:** `ligoj-ui` requires the credentials header, but does not verify its value. `Trusted` ignores it, and `Rest` sends it to the identity provider as the password of the user, which
[plugin-id-cognito](https://github.com/ligoj/plugin-id-cognito) accepts when it is not blank. Anyone reaching `ligoj-ui` directly could then forge an identity:

- Make sure the network only lets the trusted component reach `ligoj-ui`.
- Make sure this component overwrites both headers of the client requests.

See also [pre-authentication scenarios](https://docs.spring.io/spring-security/reference/servlet/authentication/preauth.html) of Spring Security, and how an
[AWS load balancer signs the user claims](https://docs.aws.amazon.com/elasticloadbalancing/latest/application/listener-authenticate-users.html#user-claims-encoding).

You should use the right [plugin-id](https://github.com/ligoj/plugin-id) implementation to get the user details.

| Property                      | Role                                                                         | Sample                                                |
| ----------------------------- | ---------------------------------------------------------------------------- | ----------------------------------------------------- |
| security.pre-auth-principal   | Request header name containing the identity of the authenticated user        | -Dsecurity.pre-auth-principal=SM_USER                 |
| security.pre-auth-credentials | Request header name containing the token. Required, its value is not verified | -Dsecurity.pre-auth-credentials=SM_TOKEN              |
| security.pre-auth-logout      | Optional logout relative or absolute URL when user requests to be logged out | -Dsecurity.pre-auth-logout="https://signin.sample.com |

For AWS Cognito placed on an ALB, use [plugin-id-cognito](https://github.com/ligoj/plugin-id-cognito), and these properties:

| Property                      | Value                     |
| ----------------------------- | ------------------------- |
| security.pre-auth-principal   | `X-Amzn-Oidc-Identity`    |
| security.pre-auth-credentials | `X-Amzn-Oidc-Accesstoken` |
| security.pre-auth-logout      | (Cognito subdomain)       |

### URL access granted by RBAC

Dynamic security layer is provided by `AuthorizingFilter`, also a pattern based access control where roles, users and authorizations can be changed at runtime and backed by the database. All roles and
permissions can be updated at runtime with immediate effect. You can manage this from [/#/system/role](http://localhost:8080/ligoj/#/system/role)
and [/#/system/user](http://localhost:8080/ligoj/#/system/user)

These security levels are only there to segregate kinds of users, like administrators and simple users for example.

This is a RBAC, top-level URL pattern filter. Users are associated to roles, and permissions are associated to roles.

This access is dynamic, configuration is stored in a persistent database.

### Resource access

This security level gives read or write access with propagation (GRANT) option to a resource for another resource. This level can be augmented by a [plugin-id](https://github.com/ligoj/plugin-id) or a
IAM provider such as [plugin-iam-node](https://github.com/ligoj/plugin-iam-node).

### Behaviors:

* All delegates are applied at real time.
* System Administrator can always see and manage any resource.
* A receiver gets the permission for all containers inside the associated delegate's container: inheritance.
* A container is visible for a principal if it exists at least one delegate to this principal for this container or its parent container.
* A user is visible for a principal if it exists at least one delegate to this principal for a company this user belongs to.
* A container is visible for a principal if it exists at least one delegate to this principal for this container or its parent container.
* A container can be created inside another container by a principal if it exists at least one delegate to this principal with a write flag for this parent container.
* A user can be created or updated by the principal if it exists at least one delegate to this principal with a write flag for the user's company.
* A user's group can be added or removed by the principal if it exists at least one delegate to this principal with a write flag for this group.
* The member of a specific group (filter) is visible by the principal if it exists at least one delegate to this principal for this group and if the user is visible by this principal.
* The member of a specific company (filter) is visible by the principal if it exists at least one delegate to this principal for this company and if the user is visible by this principal.
* To determine the set of related delegates of the principal, the match is:
    * The receiver is the principal himself. Type is "USER"
    * The receiver is a group the principal is member of, directly or not. Type is "GROUP".
    * The receiver is a company the principal is member of, directly or not. Type is "COMPANY".
* A project is visible if there is at least one visible group subscribed by this project or, if the principal user is the team leader.

#### Additional security obfuscation:

* An existing resource but not visible for the principal is exactly reported as a non-existing resource
* An attempt to update a visible read-only resource by the principal is refused and reported in logs

#### Relevant IAM resources:

* GroupResource
* UserOrgResource
* CompanyResource
* AbstractContainerResource

### Login

The enabled login mode is configured only at launch time of the `ligoj-ui` container with `-Dsecurity=${MODE}` argument. The behavior is described in the below table:

| Mode        | Implementation                                                | Login screen     | Behavior                                                                             |
| ----------- | ------------------------------------------------------------- | ---------------- | ------------------------------------------------------------------------------------ |
| `Trusted`   | `org.ligoj.app.http.security.TrustedAuthenticationProvider`   | Ligoj login page | Login is always accepted, `ligoj-api` container is not involved. Useful for testing. |
| `Rest`      | `org.ligoj.app.http.security.RestAuthenticationProvider`      | Ligoj login page | Login operation is delegated to a REST endpoint, by default one of `ligoj-api`.      |
| `OAuth2Bff` | `org.ligoj.app.http.security.OAuth2BffAuthenticationProvider` | OIDC Provider    | Login and logout operations are delegated to external OAuth2 identity provider       |

#### `/login-by-api-key` bypass

In a browser, whatever the provider selected, the user can bypass the login process and directly grant a session to the user.

- With a `GET` or `POST` to `http://localhost:8080/ligoj/login-by-api-key?api-key=API_KEY&api-user=API_USER`
- With a `GET` from `http://localhost:8080/ligoj/login-by-api-key.html` and a form submit the above `POST`

The constraints are:

* The `API_USER` is an administrator, must have at least one API permission `.*`. This feature is only available for administrators.
* The provided `API_KEY` is a valid API key for the `API_USER`.
* The feature must be enabled. `ligoj.security.login-by-api-key` is `false` by default

Timeline:

- A special authentication provider is placed before the standard provider and listens to the `/login-by-api-key` path. This provider is only enabled when `ligoj.security.login-by-api-key` is `true`.
- `API_KEY` and `API_USER` query parameters must be present and not empty. If not, a `400` is returned
- The API `/session` endpoint is called with these credentials in order to check them and to retrieve the permissions of this user. If the call failed, a `401` is returned
- One of the API user's permissions must match `pattern=.*` and `method=DELETE`. If not, a `401` is returned.
- When succeeded, a stateful session is created in `ligoj-ui` container and a `302 /` is returned.

#### `OAuth2Bff` Provider

In this authentication mode, the login page is served by the OIDC provider such as AWS Cognito, Keycloak or EntraID.
Additional configuration is added to the `CUSTOM_OPTS` environment variable (for now), instead of the standard `application.properties` configuration file.

#### `Rest` Provider

In this mode, authentication information is entered in the Ligoj login screen, and transmitted via `ligoj-ui` (not directly by the browser) to a REST resource whose result will determine the success
of the authentication.

Timeline:

- The user POSTs an HTTP request to `http://$ligoj-ui/login` with the credentials
- The security provider is selected according to the `security` configuration property, so `org.ligoj.app.http.security.RestAuthenticationProvider` for this case.
- The security provider POSTs the login credentials to the endpoint defined by `ligoj.sso.url`.
- By default, this endpoint is `${ligoj.endpoint.api.url}/security/login` which will delegate the authentication to the defined `plugin:id` node designated by the `feature:iam:node:primary`
  configuration.
- The plugin node proceeds to validate the credentials.
- A `204` HTTP response is expected for a success. Any other response is considered as an authentication failure.
- The Java `HttpSession` is created in `ligoj-ui` container, with optional custom principal name (set by `X-Real-User` response header)
- If the concurrency limit (`security.max-sessions`, `1` by default) is reached for this principal, the oldest session is invalidated.
- The `JSESSIONID` cookie and other cookies optionally set by the plugin are forwarded back to the browser.

### Multi-factor authentication

Users can protect their login with a second factor: an authenticator application giving time-based codes (TOTP), or a passkey (WebAuthn). Each user manages their devices from their profile page.

- A user with at least one device verifies a code or a passkey after each login, whatever the login mode. Without any device, the login completes as usual: the second factor is never imposed.
- With an external login, `OAuth2Bff` or [pre-authentication](#pre-authenticated-access), prefer the second factor of the identity provider.
- When the API cannot tell whether a second factor is required, the login is refused.
- After 5 failed verifications, the UI ends the session. The API also locks the verification of codes after `ligoj.mfa.max-attempts` consecutive failures, until 15 minutes without any attempt.
- The secrets of the devices are encrypted in the database with the [master password](#master-password).

| Setting                  | Container | Default            | Role                                                                                                                                     |
| ------------------------ | --------- | ------------------ | ---------------------------------------------------------------------------------------------------------------------------------------- |
| `security.mfa.enabled`   | UI        | `true`             | `false` ignores the devices of the users: the password alone opens the session.                                                          |
| `ligoj.mfa.rp-id`        | API       | `localhost`        | Domain of the passkeys, such as `ligoj.sample.com`. **Set it in production** before the first passkey: changing it afterwards voids them. |
| `ligoj.mfa.origins`      | API       | From the domain    | Comma separated origins accepted for the passkeys. By default, the HTTPS origins of the domain and of its sub-domains.                   |
| `ligoj.mfa.issuer`       | API       | `Ligoj`            | Name shown by the authenticator applications.                                                                                            |
| `ligoj.mfa.max-attempts` | API       | `5`                | Consecutive failures locking the verification of codes.                                                                                  |

The `mfa` and `mfa-admins` checks of the [security score](#security-score) follow this feature.

### Security score

The **Security** card of the **Administration › Information** page rates the hardening of the installation from 0 to 100, with 43 checks: authentication, secrets, transport, plugins and platform.
Each check tells its objective, its findings, why it matters, how to fix it, and its references.

The score, its caps and each check are documented in [docs/security-score.md](docs/security-score.md). Only the administrators can read it, also
[from a script](docs/security-score.md#reading-the-score-from-a-script).

### Run-as

An administrator can act as another user, to see and do what this user sees and does.

- **Browser.** The "Run as" link of the permissions card of the profile page, shown to the administrators
  when the policy allows it, opens a dialog: the user and a duration among 5, 10 and 20 minutes, up to the longest
  allowed. The user field lists the first users when it opens and searches them as you type. The UI holds the run-as in the
  HTTP session, and its API proxy sends each request as the user, with the `x-api-via-user` header naming the
  administrator. The application reloads when the run-as starts and ends. A tab still showing the other identity
  cannot send a request: the UI refuses it, then the tab reloads. A chip in the app bar shows the user and the
  countdown, and a warning comes one minute before the end. The run-as ends when the time is over, when the chip is
  closed, or at logout.
- **API key.** A request holding `x-api-key` and `x-api-via-user` runs as the `x-api-user` user, when the key belongs
  to the administrator named by `x-api-via-user`.
- The API checks the administrator named by `x-api-via-user` holds the administrator authority, and logs each request
  with both names. The UI proxy drops the `x-api-via-user` and `x-api-local-roles` headers of the browser requests:
  only an API key request may send them.

| Setting                            | Default | Role                                                                                                                                  |
| ---------------------------------- | ------- | ------------------------------------------------------------------------------------------------------------------------------------- |
| `ligoj.run-as.browser.max-minutes` | `20`    | Longest browser run-as, in minutes. `0` or less disables the browser run-as. Above 20 lowers the security score, see [`run-as-duration`](docs/security-score.md#run-as-duration). |
| `ligoj.run-as.restricted-methods`  | empty   | HTTP methods refused on every run-as request, browser or API key, comma separated, such as `DELETE,PUT`. Empty means no restriction.   |

Both settings are read from the Ligoj configuration, else from the API Spring properties or environment.

### Administrator user reinitialisation

By default, the user `ligoj-admin` is created at the first start assigned to the role `ADMIN`, and this behavior can be configured with `ligoj.initial.user.*` properties.

#### Scenario #1

Use case:

- Instead of the user `ligoj-admin`, create `some-user`.
- Assign this user to a role `Administrators`
- Create an API token named `init_token`
- Print this token value in the console only on the first start

Options to set:

- `ligoj.initial.user.name`: `some-user`
- `ligoj.initial.user.action`: `init`
- `ligoj.initial.user.role`: `Administrators`
- `ligoj.initial.user.token.name`: `init_token`

#### Scenario #2

Use case:

- Instead of the user `ligoj-admin`, create `some-user`.
- Assign this user to a role `Administrators`
- Create an API token named `init_token`
- Replace this token by a value `SECRET` (this value will not be printed)

Options to set:

- `ligoj.initial.user.name`: `some-user`
- `ligoj.initial.user.action`: `reset`
- `ligoj.initial.user.role`: `Administrators`
- `ligoj.initial.user.token.name`: `init_token`
- `ligoj.initial.user.token.value`: `SECRET`

## Audit

Most of the entities are audited. The audit data has only the following fields:

* `createdBy`: non-updatable field, principal name at creation time.
* `createdDate`: non-updatable field, creation time.
* `lastModifiedBy`: principal name at last modification time.
* `lastModifiedDate`: last modification time.
* `creationContext`: non-updatable field, optional, user context at creation time.
* `metadata`: updatable field, optional, free form JSON.

These fields are automatically set by the transaction manager in successful API calls.

## Configuration values

Values resolution priorities

| Priority | Source                               | Note                                                                                                |
| -------- | ------------------------------------ | --------------------------------------------------------------------------------------------------- |
| 1        | Spring Command-line arguments        | `--ligoj.property=value` when running the application                                               |
| 2        | Java System properties               | `-Dligoj.property=value`                                                                            |
| 3        | OS environment variables             | `LIGOJ_PROPERTY=value`                                                                              |
| 4        | Application properties or YAML files | `application.properties` or `application.yml`                                                       |
| 5        | Profile-specific configuration files | `application-{profile}.properties` or `application-{profile}.yml`                                   |
| 6        | External configuration files         | `application.properties` or `application.yml` in a custom location                                  |
| 7        | JNDI attributes                      |                                                                                                     |
| 8        | Explicit failover value              | Only SPEL, `@Value("${ligoj.property:default}")`                                                    |
| 9        | Database                             | Only with `configuration.get("ligoj.property")`. Not supported by built-in Spring property resolver |

### Code summary

Using `ConfigurationResource`, see `ConfigurationResource.java`

```java
@Autowired
private ConfigurationResource configuration;

configuration.get("my-key", "default-value"); // Default value as string
configuration.get("my-key", 42);              // Default value as number
configuration.get("my-key");                  // Default is null
configuration.put("my-key");                  // Save a new value in database only
configuration.put("my-key", true);            // Save a new value in System too, but still lost after restart
configuration.put("my-key", true, true);      // Encrypt the value
```

`put` operations update the value in the database, however, the value has a lower priority than other sources.
The third parameter `system` also sets the value in System properties. It overrides temporarily at the highest priority.

Using built-in Spring variable resolution: static, and resolved only when the context is started

```java
@Value("$(my-key:default-value")
private String value;
```

### Encryption

Both solutions are backed by [Jasypt](http://www.jasypt.org/) to protect secrets from configuration files and store sensitive data in the database.
It is possible to benefit from the same security level for other stored data:

```java
@Autowired
private CryptoHelper cryptoHelper;

cryptoHelper.encryptAsNeeded(value);
cryptoHelper.encrypt(value);
cryptoHelper.decryptAsNeeded(value);
cryptoHelper.decrypt(value);
```

### Master password

The master password of `ligoj-api` encrypts the secrets of the database: the secured configuration values and parameter values, the API tokens and the MFA devices. It also decrypts the `ENC(...)`
values of the properties files. `ligoj-ui` decrypts nothing, and does not use it.

It is read at startup from the first defined source:

| Order | Source                                                                                                       | Security score                                       |
| ----- | ------------------------------------------------------------------------------------------------------------ | ---------------------------------------------------- |
| 1     | OpenBao or HashiCorp Vault, with the `app.crypto.vault.*` settings. It is then the only source.              | Passes                                               |
| 2     | System property `app.crypto.password`                                                                        | Fails: it shows in the process list                  |
| 3     | `app.crypto.password` of a properties file                                                                   | Fails: it is in clear text on the disk               |
| 4     | Environment variable `APP_CRYPTO_PASSWORD`                                                                   | Partial                                              |
| 5     | Key file, named by the property `app.crypto.file`, else by the environment variable `APP_CRYPTO_FILE`        | Partial                                              |

**Warning:** the Docker image sets the system property to the public default, with `CRYPTO="-Dapp.crypto.password=public"`. As long as this variable is not replaced, `APP_CRYPTO_PASSWORD` and the
key file are ignored. `compose.yml` also restores this default when `LIGOJ_API_CRYPTO` is empty.

#### Replace the master password

Never replace the master password of an existing installation by hand: all the stored secrets would become unreadable. Rotate it, from a key file such as below, in a quiet period.

1. Back up the database, then write the current password in a file of the Ligoj home, readable by the container user only:

   ```bash
   podman exec ligoj-api sh -c 'umask 077; printf public > /home/ligoj/master.key'
   ```

2. Read the password from this file, then restart `ligoj-api`. The value is the `CRYPTO` variable of the container, or `LIGOJ_API_CRYPTO` with Compose:

   ```bash
   LIGOJ_API_CRYPTO=-Dapp.crypto.file=/home/ligoj/master.key
   ```

3. Rotate, as an administrator. A new random password replaces the content of the file, and the stored secrets are encrypted again:

   ```bash
   curl -X POST -H "x-api-user: $LIGOJ_USER" -H "x-api-key: $LIGOJ_API_KEY" \
     "https://ligoj.sample.com/ligoj/rest/system/configuration/crypto/rotate"
   ```

4. Read the answer. `count` is the number of values encrypted again. `secret` is only there when the new password **could not be saved**, such as with a system property or an environment variable:
   store it in this source before the next restart, as it is not kept anywhere else. `properties` lists the `ENC(...)` values of the properties files to encrypt again by hand.
5. Enter again the secured parameter values of the nodes and the subscriptions: the rotation covers the configuration, the API tokens and the MFA devices only.
   The [`secured-values`](docs/security-score.md#secured-values) check lists the remaining ones.

The connection to OpenBao and the details of the rotation are documented in [bootstrap](https://github.com/ligoj/bootstrap/blob/master/README.md#architecture).

### External parameter values

A node or subscription value of a `TEXT` parameter can be a reference to an OpenBao, or HashiCorp Vault, KV secret instead of the value itself.
Ligoj reads it when a plugin needs the value, through the connection of the master password: the `app.crypto.vault.*` settings of [bootstrap](https://github.com/ligoj/bootstrap).
The secret then lives and rotates in OpenBao.

In the node and subscription forms, the shield toggle of a text parameter switches it to a reference.
The toggle shows when OpenBao is configured and the parameter accepts references.

A reference is `<path>` or `<path>#<field>`:

- `<path>` is the API path without `/v1/`, such as `secret/data/ligoj/service:id:ldap:password` for KV v2.
- The default `<field>` is the last segment of the parameter identifier: `password` for `service:id:ldap:password`.

With the default pattern, the secret of a parameter is `secret/data/ligoj/<parameter>`, or a path below it for each instance, such as `secret/data/ligoj/service:id:ldap:password/main`.

The allowed paths are given by `ligoj.parameter.external.pattern`, default `secret/data/ligoj/${parameter}`.
A reference is valid when its path equals the pattern or is below it.
The variables are computed from the node holding the value, or from the subscribed node for a subscription value:

| Variable       | Value                                                          | Sample for `service:id:ldap:local1` |
| -------------- | -------------------------------------------------------------- | ----------------------------------- |
| `${service}`   | The first two segments of the node identifier                  | `service:id`                        |
| `${plugin}`    | The first three segments, or the whole identifier when shorter | `service:id:ldap`                   |
| `${node}`      | The node identifier                                            | `service:id:ldap:local1`            |
| `${parameter}` | The parameter identifier                                       | `service:id:ldap:url`               |

- The pattern is read as is, without placeholder resolution: system property, environment variable `LIGOJ_PARAMETER_EXTERNAL_PATTERN`, application properties, then the database configuration. An unknown variable refuses every reference, with an error in the log.
- Always refused: an empty, `.` or `..` segment, the characters `?`, `%`, `\`, whitespace and control characters, and the path of the master password.
- The scope is checked when a value is saved, and each time it is read.
- The resolved secrets are cached 5 minutes in the `parameter-secrets` cache: `cache.parameter-secrets.ttl`, in seconds, `0` to disable it. The node and subscription parameter caches hold the references only.
- A reference that cannot be read fails the plugin operation, such as a subscription or a connection test, with its cause. The scheduled health checks report such a node DOWN, with its subscriptions.
- The viewers of a project or a node never see an external value, nor its reference. An administrator editing a node sees the reference.
- A parameter whose value is read by a database query refuses references: `service:id:group`.

**Rotation**: after a rotation in OpenBao, Ligoj uses the new secret once the cache TTL is over.
The identity plugins, such as LDAP, SQL and Cognito, and the primary identity node keep a long-lived client built from their parameters.
After rotating one of their secrets, such as an LDAP bind password, invalidate all the caches, or restart the API.

**Scope and risk**: the default scope keeps a value to the secrets of its own parameter.
So a subscription value never reaches the secret of a node parameter, such as an administrator password, even when a plugin echoes a value in an error message or a status.
Inside the scope of a parameter, a value can still reference the secret of another instance, or of another project, for that same parameter.
`${node}` confines the values to their node, such as `secret/data/ligoj/${parameter}/${node}`.
A pattern without `${parameter}`, such as `secret/data/ligoj/${plugin}`, lets a subscriber reference the secrets of the node parameters: a plugin echoing a value would reveal them.

## Pagination

### Code summary

```java
@Autowired
private PaginationJson paging;

@GET
public TableItem<Project> findAll(@Context UriInfo uriInfo, @QueryParam(DataTableAttributes.SEARCH) String criteria) {
  Page<Project> findAll = repository.find(criteria, paging.getPageRequest(uriInfo, COLUMNS));
  return paging.applyPagination(uriInfo, findAll);
}
```

See `PaginationJson.java`

### Description

Providing a lightweight filtering and pagination feature is the most complex part of UI/API interaction.
There are two filter/pagination modes: managed and unmanaged

### Managed filtering

Sequence

* The JPA query is executed for you with a generated `Criteria` from the given `UriInfo`
* Building the JPA pagination from the JSON request: `paging.getPageRequest(uriInfo, COLUMNS)`. Where `COLUMNS` corresponds to the allowed mapped properties.
* Building the response: `paging.applyPagination(uriInfo, findAll)` with optional item transformation.

## File

Uploaded files are always stored by the `ligoj-api` container, and use `ligoj.file.path` for authorization. Only administrators can use this feature.

The endpoint `/system/file` allows download and upload. Files can be static for end-users, configuration files, or hooks.

When a user requests a file, the priority is the following:

* Resources from the Ligoj home directory. Usually images and other public assets for customization: `/META-INF/resources/webjars/` , `/statics/themes/`.
* Resources from the plugins
* Resources from the application
* Resources from the libraries

Note: non-asset files located in the Ligoj home directory, such as `plugins` and `config`, are not reachable by end-users.

## Hook

Hooks are event based actions, one event by successful API call.

### Hook with scripts

Uploaded scripts using [file](#file) must also be placed inside one of the locations defined by `ligoj.hook.path` (multiple regex values separated by a comma), and only administrators use this
feature.

The definition of a hook is:

- A name (unique)
- A match of the HTTP method: exact method of any
- A match of the API resource path: exact path or regex
- The script name to be executed
- The secrets and configuration names to be dynamically retrieved and added to the context of this event
- The delay before execution: `0` for synchronous, `>0` for asynchronous.
- The timeout of the script execution in seconds. Default value is managed by `ligoj.hook.timeout` configuration. Default is `30` seconds.

Timeline:

- When an API call succeeds, all the hooks are checked to find the matching ones:
    * Match of the HTTP method
    * Match of the API resource path
- Matching hooks are split onto two groups: synchronous and asynchronous.
    - Synchronous hooks (`delay=0`) are executed in the same thread as the API call.
    - Asynchronous hooks (`delay>0`) are executed in a sub-shell after the event is processed.
- Just before the execution, the script is checked to be allowed by `ligoj.hook.path`
- The script is executed with a JSON object, encoded as base64, as an environment variable `PAYLOAD`
- The JSON structure is:
    * `now`: the current date and time
    * `name`: the hook name
    * `path`: the API resource path
    * `method`: the HTTP method
    * `api`: the API name
    * `inject`: a map of configuration/secret decrypted values
    * `timeout`: the execution timeout in seconds
    * `params`: the API parameters
    * `user`: the principal name
    * `result`: the API result. Some response types, like streams, cannot be serialized in this hook. In this case, the result is a string like `<ClassName>`.
- For each synchronous hook, 2 additional headers are added to the response depending on the success or failure. `NAME` is the hook name where hyphens and non-alphanumeric characters are replaced by
  underscores.
    - `X-Ligoj-Hook-NAME`:
        * `SUCCEED`: the hook was executed successfully
        * `FAILED`: the hook failed due to an error
        * `SKIP`: the hook was skipped because of security or configuration limits
    - `X-Ligoj-Hook-NAME-Message`: hook output message gathered from standard output and error streams when non-empty

In `ligoj-api` container, when a hook matches, the following logs appear:

```log
2026-01-25 17:21:15.425 INFO  [Hook system/security/role/1 -> audit_role_change] Triggered
2026-01-25 17:21:15.457 INFO  [Hook system/security/role/1 -> audit_role_change] Succeed, code: 0, duration: 00:00:00.031
```

Synchronous hooks are triggered by `org.ligoj.bootstrap.core.resource.filter.HookResponseFilter` class.

Asynchronous hooks are triggered by `org.ligoj.bootstrap.core.resource.handler.AsynchronousHookInterceptor` class.

Hooks are executed by `org.ligoj.bootstrap.resource.system.hook.HookProcessRunnable` class.

### Hook with plugins

Plugins can register themselves as hooks by extending a CXF interface `ContainerResponseFilter`.

Any uncaught exception in this filter rolls back the current transaction.

Sample hook:

```java
import jakarta.ws.rs.ext.Provider;

@Provider
public class HookResponseFilter implements ContainerResponseFilter {

	@Override
	public void filter(final ContainerRequestContext requestContext, final ContainerResponseContext responseContext) {
		final var status = responseContext.getStatus();
		if (status >= 200 && status < 300) {
      // Do something. 
			throw new BusinessException("Invalid request");
		}
	}
}
```

Sample implementation in `org.ligoj.bootstrap.core.resource.filter.HookResponseFilter`

## OpenAPI

Available formats:

- OpenAPI documentation is available at [http://localhost:8080/ligoj/rest/openapi.json](http://localhost:8080/ligoj/rest/openapi.json).
- Wadl documentation is available at [http://localhost:8080/ligoj/rest?_wadl](http://localhost:8080/ligoj/rest?_wadl).

The Swagger UI is available at [http://localhost:8080/ligoj/#/api](http://localhost:8080/ligoj/#/api).

All enabled plugins contribute to the final generated OpenAPI document.
The javadoc documentation is extracted from the `-javadoc.jar` artifacts of plugins and associated with relevant OpenAPI operations. Supported documentation includes:

- Operation description
- Parameter description
- Response description
- Type description

### API schema examples

Fetch the OpenAPI document through the UI proxy (a valid session is required):

```bash
curl 'http://localhost:8080/ligoj/rest/openapi.json'
```

When the API container is exposed directly (development only), it can be queried with a run-as header:

```bash
curl 'http://localhost:8081/ligoj-api/rest/openapi.json' -H 'SM_UniversalID: ligoj-admin'
```

```json
{
  "openapi": "3.0.1",
  "servers": [ { "url": "http://localhost:8081/ligoj-api/rest" } ],
  "paths": {
    "/service/id/company": {
      "get": {
        "operationId": "findAll_20",
        "responses": { "default": { "description": "default response",
          "content": { "application/json": { "schema": {
            "$ref": "#/components/schemas/TableItemContainerCountVo" } } } } }
      }
    }
  }
}
```

The WADL format currently outputs only XML:

```bash
curl 'http://localhost:8081/ligoj-api/rest?_wadl' -H 'SM_UniversalID: ligoj-admin'
```

```xml
<application xmlns="http://wadl.dev.java.net/2009/02">
    <resources base="http://localhost:8081/ligoj-api/rest/">
        <resource path="/security">
            <resource path="/login">
                <method name="POST">
                    <request><representation mediaType="application/json"/></request>
                    <response><representation mediaType="application/json"/></response>
                </method>
            </resource>
        </resource>
    </resources>
</application>
```

## Management endpoints

Both containers expose Spring Boot Actuator endpoints. On `ligoj-api` they are proxied by `ligoj-ui` under `/manage`; `ligoj-ui` serves its own actuator under `/actuator`. A richer admin browser for
every actuator endpoint is available in the UI under **System → Information → Actuator**.

| Endpoint        | Purpose                                                       |
| --------------- | ------------------------------------------------------------- |
| `manage/health` | Liveness/readiness. `{"status":"UP"}` when the API is ready.  |
| `manage/info`   | Application, Java and OS build information.                   |
| `manage/sbom`   | Software Bill of Materials (SBOM) exposed by Spring Actuator. |

All the endpoints of `ligoj-api` are exposed by default, and `env` and `configprops` show the actual values, passwords included. Two checks of the [security score](#security-score) follow them:
[`actuator-values`](docs/security-score.md#actuator-values) and [`actuator-heapdump`](docs/security-score.md#actuator-heapdump). To harden them, add these options to `CUSTOM_OPTS` of `ligoj-api`:

```bash
-Dmanagement.endpoint.env.show-values=NEVER
-Dmanagement.endpoint.configprops.show-values=NEVER
-Dmanagement.endpoints.web.exposure.exclude=heapdump
```

See also the [endpoints](https://docs.spring.io/spring-boot/reference/actuator/endpoints.html) and the
[loggers](https://docs.spring.io/spring-boot/reference/actuator/loggers.html) of Spring Boot.

These endpoints are only reachable directly when the API container is exposed (development):

```bash
curl -H "SM_UniversalID:ligoj-admin" http://localhost:8081/ligoj-api/manage/info
```

```json
{
  "app": { "name": "Ligoj - API", "description": "Ligoj API container",
           "version": "5.0.0", "groupId": "org.ligoj.app", "artifactId": "app-api" },
  "java": { "version": "17.0.3", "vendor": { "name": "Eclipse Adoptium" } },
  "os": { "name": "Mac OS X", "version": "13.5.2", "arch": "aarch64" }
}
```

In a normal deployment they are reached through the UI proxy, e.g. the SBOM at `http://localhost:8080/ligoj/manage/sbom` and the health probe at `http://localhost:8080/ligoj/manage/health`.

### Metrics of Ligoj

The page **Administration → Metrics** gathers the key figures for the administrators, with the main metrics of the API runtime. Its data comes from these endpoints, granted by the `.*` authorization only:

| Endpoint                                             | Content                                                                                                                  |
| ---------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------ |
| `rest/system/metrics`                                | Accounts, size of the database and its largest tables, last full read of the identity server. A part is `null` on error. |
| `rest/system/metrics/clock`                          | Time of the API, and difference with the clock of the database, in milliseconds.                                         |
| `rest/system/metrics/availability?days=90&zone=UTC` | Availability of the node instances, from 90 to 365 days: ratio, outages, longest outage and history.                     |

The availability comes from the status changes recorded by the scheduled check of the nodes, `health.node`:

- Between two checks, the last known status is assumed, even while the API is stopped.
- The changes older than `event.retention` days are deleted. With less than 365 days, the oldest part of the year is unknown.
- The size of the database is known for PostgreSQL and MySQL only. The numbers of rows are estimates of the database.

The page also lists alerts, the most urgent first. They are computed by the browser when the page is open, nothing is sent nor stored:

| Alert                     | Condition                                                                                                                           |
| ------------------------- | ----------------------------------------------------------------------------------------------------------------------------------- |
| Security                  | A failing check of the [security score](docs/security-score.md), critical when it limits the score. Administrators who never signed in, accounts not used for 180 days. |
| Health of the API         | The actuator answers `DOWN` or `OUT_OF_SERVICE`.                                                                                    |
| Nodes                     | A node is down, critical during the first 24 hours.                                                                                 |
| Runtime                   | CPU or disk from 85%, critical from 95%. Memory still used after a garbage collection from 80%, critical from 92%.                  |
| Server errors             | At least 10 answers with a 5xx status, and 1% of the requests, since the start of the API.                                          |
| Clocks                    | 5 seconds of difference with the API, critical from 30 seconds.                                                                     |
| Identity data             | Last full read older than 48 hours.                                                                                                 |
| Access to the database    | A slow measure from this browser. Opening the page runs a few pings and 100 short queries, without any write.                       |

## API Tokens

API tokens are used to authenticate API calls instead of a password or other credentials.
Constraints are:

- API tokens are scoped to a user. No user (even administrators) can list or see these tokens
- Business key of a token is its `name`, unique for a user and case sensitive
- The database holds a hash of the API key, checked at each call, and the key encrypted with the [master password](#master-password), so its owner can read it again.
- An optional expiration date can be set. Expired tokens cannot be used, and are daily purged by default with this CRON expression `0 0 4 * * ?`. This can be overridden with `api.token.purge`
  property.
- Expired tokens are neither listed nor returned even if they have not yet been physically deleted.
- API `purge/all` forces the deletion of all expired tokens. This API is only available to administrators.
- API `purge/me` forces the deletion of all expired tokens of current principal.

API generation:

- A random `128` characters string is generated. Can be overridden with `api.token.length` property. This is the actual value returned to the principal.
- Its `SHA-512` hash is stored. The algorithm can be overridden with `api.token.digest` property.
- Its value is encrypted with the master password, and stored. A [rotation of the master password](#replace-the-master-password) encrypts it again.

The previous versions encrypted this value with `DESede` and a key derived from `api.token.secret`. These tokens are still accepted, and are encrypted again with the master password at startup. The
properties `api.token.secret`, `api.token.iterations` and `api.token.crypt` are only used to read them.

The [security score](#security-score) follows the expiration and the storage of the tokens: [`api-tokens`](docs/security-score.md#api-tokens),
[`admin-api-tokens`](docs/security-score.md#admin-api-tokens), [`initial-token`](docs/security-score.md#initial-token) and [`api-token-secret`](docs/security-score.md#api-token-secret).

See `ApiTokenResource` for more details.

## UI

The UI is a **Vue 3 single-page application**: Vite 8 build, Pinia stores, Vuetify 4 components,
vue-i18n with flat keys, native `fetch` (no Axios). The full architecture and the plugin-authoring
guide live in **[app-ui/REWRITE_VUEJS.md](app-ui/REWRITE_VUEJS.md)** — the summary below is the
entry point.

### Host as a shell

`app-ui/src/main/webapp` owns only the chrome: the `App.vue` sidebar/topbar, login pages, profile,
error toasts, the plugin loader and the shared component surface. **Every domain screen ships with
its owning plugin** as an independently built Vue bundle
(`plugin-<id>/ui/` → `META-INF/resources/webjars/<id>/vue/index.js`), loaded at runtime — no host
rebuild to add or update a plugin. Plugins import the host surface from `@ligoj/host` (stores,
composables, shared components, Vuetify primitives), kept external at build so host and plugins
share the same instances.

### Plugin contract

Each plugin's `ui/src/index.js` default-exports a manifest:
`{ id, label, component?, routes?, requires?, install({ router }), feature(action, ...args), service, meta }`.
`install()` registers the routes and merges the plugin's own i18n bundles; `feature()` is the
single dispatch point the host and sibling plugins call into. Required plugins (`id`, `ui`,
`prov`) are pre-loaded before mount; the rest load lazily from the discovered plugin list or
just-in-time.

### Extension points

Contributions are resolved through the plugin registry, reactively (a lazily loaded plugin still
contributes after first paint):

| Feature | Contributes |
| --- | --- |
| `renderNav` | Sidebar menus/entries, declaratively, with `before`/`after` positioning and dividers |
| `editExtension` | Entity edit dialogs: body component, action-bar button, replacement save resource |
| `actionExtension` | View toolbars (users, groups, companies, projects, delegates, provisioning quote): action components |
| `renderFeatures` / `renderDetailsKey` / `renderDetailsFeatures` | Subscription-row buttons and details cells |
| `renderGlobal` | Per-user global tool links in the sidebar footer |
| `parameterField` / `parameterLayout` | Custom inputs and grouping/ordering in the subscription/node parameter forms |

### Development loop

`npm run dev` in `app-ui/src/main/webapp` serves the host with hot reload and proxies the REST/plugin
endpoints to the backend; plugin bundles are rebuilt with `npm run build` in their `ui/` folder and
picked up live. See [Frontend development (Vite)](#frontend-development-vite) for the commands,
the `VITE_BASE` context-path coupling and the plugin build chain.
# Plugin management

A single jar (archive) contains binaries (Java class files), configuration extensions, and static resources.
A plugin can be:

- A service provider, for example: [plugin-id](https://github.com/ligoj/plugin-id), [plugin-vm](https://github.com/ligoj/plugin-vm).
- A tool implementing a service, for example: [plugin-id-ldap](https://github.com/ligoj/plugin-id-ldap), [plugin-vm-aws](https://github.com/ligoj/plugin-aws)
- An embedded node instance or a more specific tool, for
  example: [plugin-id-ldap-embedded](https://github.com/ligoj/plugin-id-ldap-embedded), [plugin-vm-azure-csp](https://github.com/ligoj/plugin-vm-azure-csp)
- A feature not based on a node, for example: [plugin-iam-node](https://github.com/ligoj/plugin-iam-node)

## Dependency Management

The process does not rely on OSGi like process, but is based on naming convention.

Plug-ins are added to the application class loader during startup in natural string order. This ensures that "plugin-service" is loaded before "plugin-service-tool".
All plug-ins are autowired and instantiated at the same time, but the initial data and exports follow the natural order.
"plugin-service-tool" plugin is implicitly depending on "plugin-service"

This dependency is declared in the `pom.xml` file embedded in each plugin jar, as a `provided` dependency named `plugin-*`. The plugin manager does not use it to direct the loading order or to install the parent plugin. So the administrative user must ensure that when the plugin `plugin-service-tool` is installed, `plugin-service` is installed too.

At startup, a plugin whose parent is missing stays out of the classpath, like the plugins depending on it. An error names the missing plugins, and the API starts with the others. Install the parent and restart to load them. A parent embedded in the application counts as installed. Set `-Dligoj.plugin.dependency.check=false` when a parent has no Maven descriptor, such as a module opened in an IDE.

The same logic applies to the update process. Do not update `plugin-service-tool` without doing the same for `plugin-service-tool`. This limitation will be fixed
with [#1](https://github.com/ligoj/ligoj/issues/1)

## Compatibility check at installation

The plugin manager offers the newest version published on the repository. Before a downloaded plugin is kept, its embedded Maven metadata is compared with the running instance: a plugin built for a newer `plugin-api` major version than the one of the API (its `org.ligoj.api` parent in `META-INF/maven/.../pom.xml`) is refused with the `incompatible-api` error, the required and the actual versions are logged, and the file is deleted. Such a plugin would break the API at the next restart. Plugins built for an older major are still accepted, at your own risk.

## Creating your own plugin

In the below table, the example is based on a plug-in being a tool `Slack` implementing the service `Talk`.
All Java classes are in the directory `org/ligoj/app/plugin/${service}/${tool}`, aliased as `$base_java`. So all Java packages of this plugin start with `org.ligoj.app.plugin.${service}.${tool}`. For
our sample, it is: `org.ligoj.app.plugin.talk.slack`. Sub-packages are also allowed.

All Web resources are in the directory `META-INF/resources/webjars/service/${service}/${tool}`, aliased as `${base_web}`. For our sample, it is: `META-INF/resources/webjars/service/talk/slack`.

All entities to be installed on setup are in the directory `csv`.

| Pattern file                         | Sample              | Role                                                                                                                        |
| ------------------------------------ | ------------------- | --------------------------------------------------------------------------------------------------------------------------- |
| ${base_java}/${Tool}Resource.class   | SlackResource.class | Plugin definition                                                                                                           |
| ${base_web}/img/${tool}.svg          | img/slack.svg       | Tool icon (SVG; a `.png` fallback is probed by the UI when absent)                                                          |
| ui/src/index.js                      |                     | Vue plugin manifest (routes, `install()`, `feature()`); i18n ships inside the bundle (`ui/src/i18n/{en,fr}.js`)             |
| webjars/${qualified-id}/vue/index.js |                     | Vite-built Vue bundle emitted from `ui/` (see [app-ui/REWRITE_VUEJS.md](app-ui/REWRITE_VUEJS.md))                           |
| csv/node.csv                        |                     | [Node](https://github.com/ligoj/ligoj-api/blob/master/plugin-core/src/main/java/org/ligoj/app/model/Node.java) entities to persist                                |
| csv/parameter.csv                   |                     | [Parameter](https://github.com/ligoj/ligoj-api/blob/master/plugin-core/src/main/java/org/ligoj/app/model/Parameter.java) entities to persist                      |
| csv/parameter-value.csv             |                     | [ParameterValue](https://github.com/ligoj/ligoj-api/blob/master/plugin-core/src/main/java/org/ligoj/app/model/ParameterValue.java) entities to persist (optional) |

## Plugins Extension Points

Extension points are configurations defined in the plugin to contribute to the behavior of the application.
These extensions may:

- Change the UI
- Provide additional data collected by other plugins
- Add security levels

| Layer | Scope         | Enablement                                                                                                                             |
| ----- | ------------- | --------------------------------------------------------------------------------------------------------------------------------------- |
| UI    | Navigation    | `renderNav` feature: contribute sidebar menus/entries declaratively (positioning, dividers)                                            |
| UI    | Edit dialogs  | `editExtension` feature: body component, action-bar button and/or replacement save resource on the entity edit dialogs                 |
| UI    | Toolbars      | `actionExtension` feature: action components in the toolbar of the main views (users, groups, companies, projects, delegates, quote) |
| UI    | Subscriptions | `renderFeatures` / `renderDetailsKey` / `renderDetailsFeatures` features: row buttons and details cells                                |
| UI    | Parameters    | `parameterField` / `parameterLayout` features: custom inputs and grouping in the subscription/node forms                               |
| UI    | Global tools  | `renderGlobal` feature: per-user tool links in the sidebar footer                                                                      |

The contracts of these UI extension points are specified in [app-ui/REWRITE_VUEJS.md](app-ui/REWRITE_VUEJS.md).

## Subscription

A subscription is the holder of the configuration of a service instance for a project:

- The node instance.
- The parameters values.
- The project.

![subscription relationship](docs/assets/img/subscription.png)

## Multiple subscriptions sample

A project can have multiple subscriptions.

In the below diagram, the project `Project 123` has two subscriptions:

- `Subscription[id=1]` linking the `Project[id=123]` to LDAP group `prj123admin` defined by `ParameterValue[id=2]` within the LDAP server `Node[id=service:id:ldap:server1]`
- `Subscription`[id=2] linking the `Project`[id=123] to LDAP group `prj123dev` defined by `ParameterValue[id=3]` within the LDAP server `Node[id=service:id:ldap:server1]`
- The `Node` instance `service:id:ldap:server1` owns the `ParameterValue[id=1]` defining the actual server URL.

![multiple subscriptions](docs/assets/img/subscription-instance.png)

## Multiple subscriptions, multiple nodes sample

In the below diagram derived from the previous one, LDAP group `admin` has been migrated to another LDAP server.

- A new `Node[id=service:id:ldap:server2]` is created for the new LDAP server, along with the new `ParameterValue[id=4]` owning the URL value `ldaps://10.0.0.13/`
- The `Subscription[id=2]` is updated to point to this new `Node`

![multiple subscriptions, multiple nodes](docs/assets/img/subscription-instance-2.png)

# Development

## Guidelines

1. Convention over Configuration
1. CI build must succeed
1. 100% code coverage for business (API container)
1. Keep high all KPIs

### Naming convention

Always use simple words because long words:

* are long to type
* increase syntactic/lexical typos
* take up useless space in your editor and your mind
* increase conventional naming entropy across the team

Line length limits are `140` chars for code and comments.

Every technical name (variable, URL, API component) exposed to the end-user must be written in lower case. In addition, for non-local names (Classes, HTML identifiers, CSS classes, functions) avoid
using 'trimmed' nouns such as: `passwd` (`password`), `param` (`parameter`), `gen` (`generate`), `init` (`initialize`),...

Use patterns for packages or name for files of the same type as described in the below table.

| Type                   | Package convention                           | Name convention                                                             |
| ---------------------- | -------------------------------------------- | --------------------------------------------------------------------------- |
| All                    | ASCII                                        | ASCII                                                                       |
| All                    | JavaScript syntax                            | See JS linter                                                               |
| All                    | Java syntax                                  | Lower case package, [a-z]+ in `src/main/java` or `src/test/java`            |
| All                    | HTML syntax                                  | See VueJS Linter                                                            |
| JAX-RS                 | resources                                    | `*Resource.java`, use nouns, camel case                                     |
| Spring Data Repository |                                              | `*Repository.java`, use nouns, camel case                                   |
| Exception              | near the using components, no nested package | `*Exception.java`, camel case                                               |
| JPA entity             | ...model...                                  | Use nouns, camel case                                                       |
| JPA property           |                                              | Use nouns, camel case, plural for collections. No `List` or `Set` suffixes. |
| View Object            | near the using components, no nested package | `*Vo.java`, use nouns, camel case                                           |
| Web files              | ...module/usecase/....                       | Simple nouns, singular, lower case. Use `-` as word separator               |
| i18n keys              | `fr`, `en`                                   | Simple nouns, lower case. Use `-` as word separator                         |

Avoid getters/setters, use Lombok.

Use full camel case for class names, no class like `PerformanceHTTP` but `PerformanceHttp`.

Keep the code as simple as possible. For example:

* In resources, the default repository should be named "repository".
* In resources, keep standard the names for CRUD operations. For example `deleteUser` should be named `delete` in a resource named `UserResource`.
* Prefer HTTP method types over HTTP paths: `@DELETE /user` for deletion, and not `@POST /user/delete`.
* Prefer path parameters over the body when there are only one or two parameters
* Use singular (not plural) for resources. This might hurt your feelings regarding the discussions over other practices about plural vs singular of REST resources.

### Test

A JUnit5 (no JUnit4) test class must refer to the test class in the JavaDoc with a link, and should contain a field named `resource` of the corresponding type.

The test class for `Xyz` should be named `XyzTest`, in the same package.

The name of each test function should match to the corresponding tested function.

Prefer test of resources over the repositories.

### Code coverage

Every Java Code line must be covered. Even "getters", if not:

- Either this code is necessary, and write the associated test
- Or delete it

### REST

The root path of a JAX-RS resource should match the class name and the related JPA entity. Non-unique related JPA entities are accepted, and the name should match the main feature. Only nouns are
accepted.

All JAX-RS path, query, and form parameters must be lowercase and must be nouns. Avoid if possible composed nouns; for example "business-hours" should be replaced by "hours" when there is only one
type of hours in the parameters. However, it's possible to use a different Java parameter name in this case.

Add as much JSR-303 annotations on your beans as possible (`@NotNull`, `@Size`,..) By default all parameters without annotations are `@NotNull` and all properties are `@Nullable`. Cascaded bean
validation still requires `@Valid` on cascaded properties.

Don't use try/catch blocks for technical exception handling. Use them only to handle business rules and the `BusinessException` class.

Add documentation to public endpoints, including the Javadoc parameters and return values. They are reused for OpenAPI documentation. See [OpenAPI](#openapi) for more details.

### Tools

* [JSE 25+](https://www.oracle.com/java/technologies/downloads/) or [OpenJDK 25+](https://jdk.java.net/25/)
* Java IDE
    * Either [IntelliJ IDEA 2026](https://www.jetbrains.com/idea/)
    * Either [Eclipse 2026+ (java package)](http://www.eclipse.org/downloads/eclipse-packages/) + [Lombok](https://projectlombok.org/)
* [Docker](https://www.docker.com/) or [Podman](https://podman.io/)
* [Maven 3.9+](https://maven.apache.org/download.cgi)
* A PgSQL 15+ / MySQL 5.7+ (or another compatible) database
* SonarQube, ... see the badges for the complete list.
* [Visual Studio Code](https://code.visualstudio.com/)
* npm with NodeJS 26+

## Database setup

For the below samples, a PgSQL server 15+ for `ligoj-api` container is needed.

Note: At the first start, schema is updated/created and the initial data is inserted into the database.

```shell
# MysQL
podman run --name ligoj-db -p 3306:3306 -e MYSQL_RANDOM_ROOT_PASSWORD=yes -e MYSQL_DATABASE=ligoj -e MYSQL_USER=ligoj -e MYSQL_PASSWORD=ligoj -d mysql:5.7

# PGSQL
podman run --name ligoj-db -p 5432:5432 -e POSTGRES_PASSWORD=ligoj -e POSTGRES_USER=ligoj -d postgres
CREATE USER ligoj WITH ENCRYPTED PASSWORD 'ligoj';
CREATE DATABASE ligoj WITH OWNER=ligoj ENCODING='UTF-8';
GRANT ALL ON DATABASE ligoj to ligoj;
GRANT ALL ON SCHEMA public TO ligoj;
```

### Existing database server

On an existing MySQL server:

```sql
CREATE DATABASE `ligoj` DEFAULT CHARACTER SET utf8mb4 DEFAULT COLLATE utf8mb4_bin;
CREATE USER 'ligoj'@'localhost' IDENTIFIED BY 'ligoj';
GRANT ALL ON `ligoj`.* TO 'ligoj'@'localhost';
FLUSH PRIVILEGES;
```

On an existing PostgreSQL server up to 14:

```sql
CREATE USER ligoj WITH ENCRYPTED PASSWORD 'ligoj';
CREATE DATABASE ligoj WITH OWNER=ligoj ENCODING='UTF-8';
GRANT ALL PRIVILEGES ON DATABASE ligoj TO ligoj;
```

On PostgreSQL 15+, the `public` schema must be granted explicitly:

```sql
CREATE USER ligoj WITH ENCRYPTED PASSWORD 'ligoj';
CREATE DATABASE ligoj WITH OWNER=ligoj ENCODING='UTF-8';
GRANT ALL ON DATABASE ligoj TO ligoj;
GRANT ALL ON SCHEMA public TO ligoj;
```

## Running

### With Maven CLI

```
git clone https://github.com/ligoj/ligoj
mvn spring-boot:run -f app-api/pom.xml& 
mvn spring-boot:run -f app-ui/pom.xml&
```

### With your IDE

From your IDE, without Maven runner (but Maven classpath contribution), create and execute 2 run configurations with the following main classes:

```
org.ligoj.boot.api.Application
org.ligoj.boot.web.Application
```

Note that these launchers (*.launch) are already configured for Eclipse.
See [Wiki page](https://github.com/ligoj/ligoj/wiki/Dev-Setup) for more information.

### Running a single container (development)

The API container can be started alone against an existing database, disabling schema generation and plugins for a fast boot:

```bash
mvn spring-boot:run -f app-api/pom.xml -Dspring-boot.run.arguments=--user.timezone=UTC,--jpa.hbm2ddl=none,--ligoj.plugin.enabled=false,--jdbc.host=ligoj-db
```

The packaged WARs can also be run directly:

```bash
# API
java -Xmx1024M -Duser.timezone=UTC -Djpa.hbm2ddl=none -Dligoj.plugin.enabled=false -Djdbc.host=ligoj-db -jar app-api/target/app-api-5.0.0.war

# UI, pointed at a running API endpoint
java -Dligoj.endpoint="http://192.168.4.138:8081/ligoj-api" -jar app-ui/target/app-ui-5.0.0.war
```

## Packaging

Compile the Java sources and produce the WAR files:

```bash
mvn clean package -DskipTests=true
```

You can run this either from the root module or from `app-api` / `app-ui`. When executed from the root module, both WARs (`app-api` and `app-ui`) are created.

When the WAR is built you can enable minified CSS/JS with the maven profile 'minify'. This requires 'clean-css-cli' NPM module.

```
npm install clean-css-cli -g
mvn clean package -Pminify -DskipTests=true -Djarsigner.skip=true
```

## Building the Docker images

Both images build with the Docker/Podman builder alone — no local Java, Maven or Node toolchain required (the WAR is compiled inside a multi-stage build):

```bash
docker build -t ligoj/ligoj-api:5.0.0 -f app-api/Dockerfile app-api/
docker build -t ligoj/ligoj-ui:5.0.0  -f app-ui/Dockerfile  app-ui/
```

Multi-architecture manifests are supported:

```bash
podman build --platform linux/arm64 --platform linux/amd64 --manifest ligoj/ligoj-api -t ligoj/ligoj-api:5.0.0 -f app-api/Dockerfile app-api/
```

During the `ligoj-ui` build, the WAR may be pulled from a released remote location (such as Nexus) rather than the local file system; a custom build can override this remote or local location.

### Custom Maven proxy

To use a custom Maven configuration (proxy, mirror, ...), copy your `settings.xml` into the module's `.m2/` directory. It is copied into the builder image at build time with a `COPY` instruction and
never ends up in the final image.

### Build behind a private Maven mirror with self-signed TLS

When the build must fetch artifacts from an internal mirror whose TLS certificate is self-signed (or not in the JDK trust store), enable the `MAVEN_INSECURE_TLS` build argument to disable Maven's
HTTPS certificate and hostname validation:

```bash
docker build --build-arg MAVEN_INSECURE_TLS=true -t ligoj/ligoj-api:5.0.0 -f app-api/Dockerfile app-api/
```

When enabled, the builder stage exports these `MAVEN_OPTS` for every `mvn` invocation:

- `-Dmaven.wagon.http.ssl.insecure=true` — accept any server certificate.
- `-Dmaven.wagon.http.ssl.allowall=true` — skip hostname verification.
- `-Dmaven.resolver.transport=wagon` — switch the resolver to the wagon transport so the two flags above take effect (Maven 3.9 defaults to the native HTTP transport, which ignores them).

The flag affects only the Maven stage; the Node/Vite stage of `app-ui` is unchanged (configure NPM TLS separately if needed, e.g. `npm config set strict-ssl false` in `prepare-build.sh`). It is opt-in
and defaults to `false`; released images are built with full TLS verification.

> **Warning** — Only enable `MAVEN_INSECURE_TLS=true` against trusted mirrors on a trusted network. It removes all transport-level integrity guarantees and exposes the build to MitM-injected
> dependencies. Where possible, prefer importing the mirror's CA into the builder image via `prepare-build.sh`; a ready-to-use sample ships as [
`app-api/prepare-build-sample.sh`](app-api/prepare-build-sample.sh) / [`app-ui/prepare-build-sample.sh`](app-ui/prepare-build-sample.sh) — drop your PEM certificates in a `.ca/` directory and rename
> the script to `prepare-build.sh`.

## Deploying

### Nexus OSS

```shell
mvn clean deploy -Dgpg.skip=false -Psources,javadoc,minify -DskipTests=true
```

## Setup notices

For Eclipse compiler, enable 'Store information about method parameters (usable with reflection)' in general preferences/Java/Compiler

## Frontend development (Vite)

The UI is a Vue 3 SPA built with Vite. The plugins ship their own Vue bundles under a `ui/` folder. See [Frontend / Vue architecture](#frontend--vue-architecture) for the design and plugin contract.

Start the host dev server (hot-reload):

```shell
cd app-ui/src/main/webapp
npm run dev
open http://localhost:5173/ligoj/
```

### Base path / servlet context

The SPA's public base path is baked at build time and MUST match the backend's
`server.servlet.context-path`. Default is `/ligoj/`; it is configurable with
the `VITE_BASE` environment variable (dev server and build):

```shell
# Backend deployed at root context (server.servlet.context-path=):
VITE_BASE=/ npm run dev      # dev — pages at http://localhost:5173/login-by-api-key.html
VITE_BASE=/ npm run build    # build — assets/import-map emitted with '/' base
```

Everything derives from this single value: the Vite dev proxy keys, the
import maps in the HTML entry pages (`%BASE_URL%`), and the runtime
`APP_BASE`/`BASE_URL` used for REST calls, the login pages
(`login.html`, `login-by-api-key.html`) and the OAuth2/Keycloak entry points
(`<base>oauth2/authorization/<client>`). A mismatch is why a root-context
deployment serving a `/ligoj/`-built bundle 404s on assets and breaks the
Keycloak redirect. When switching context, also update the redirect URI
registered in the IdP (e.g. Keycloak client `redirect_uri`
`https://host/login/oauth2/code/keycloak` without the `/ligoj` prefix).

> The **Docker image needs none of this**: it builds the SPA with a base
> placeholder and substitutes the runtime `CONTEXT_URL` at container start, so
> its context stays a run-level choice — see
> [Context path (`CONTEXT_URL`, run-level)](#context-path-context_url-run-level).

Install, build and test the plugin bundles (example set — adapt the list to the plugins you develop), e.g. under `~/git/ligoj-plugins/`:

```shell
# Install
for plugin in plugin-ui plugin-id plugin-prov plugin-id-ldap plugin-prov-aws plugin-password plugin-inbox-sql; do
   npm install --prefix ~/git/ligoj-plugins/$plugin/ui
done

# Build (emits to each plugin's ../src/main/resources/.../webjars/<id>/vue/)
for plugin in plugin-ui plugin-id; do
   npm run build --prefix ~/git/ligoj-plugins/$plugin/ui
done

# Test
for plugin in plugin-ui plugin-id; do
   npm run test --prefix ~/git/ligoj-plugins/$plugin/ui
done
```

The host dev server proxies `/ligoj/main/<id>/vue/*` to the backend, which serves each plugin's freshly built bundle — so the edit → `npm run build` → browser-reload loop needs no host rebuild.

## Frontend / Vue architecture

The Vue 3 rewrite (host-as-shell + per-plugin `ui/` bundles, the `@ligoj/host` surface, the plugin loading model, the subscription/parameter wizards, and the accumulated migration gotchas) is
documented in depth in **[app-ui/REWRITE_VUEJS.md](app-ui/REWRITE_VUEJS.md)**. That guide is the reference for authoring or porting a plugin's UI.

# Compatibilities

## Database

Tested compatibility and performance for 10,000+ users and 1,000+ projects.

| Vendor                                    | Version | Driver                   | Dialect                                                  | Status                  |
| ----------------------------------------- | ------- | ------------------------ | -------------------------------------------------------- | ----------------------- |
| [MySQL](https://www.mysql.com)            | 5.5     | com.mysql.cj.jdbc.Driver | org.ligoj.bootstrap.core.dao.MySQL5InnoDBUtf8Dialect     | OK                      |
| [MySQL](https://www.mysql.com)            | 5.6     | com.mysql.cj.jdbc.Driver | org.ligoj.bootstrap.core.dao.MySQL5InnoDBUtf8Dialect     | OK                      |
| [MySQL](https://www.mysql.com)            | 5.7     | com.mysql.cj.jdbc.Driver | org.ligoj.bootstrap.core.dao.MySQL5InnoDBUtf8Dialect     | OK                      |
| [MySQL](https://www.mysql.com)            | 8.0     | com.mysql.cj.jdbc.Driver | org.ligoj.bootstrap.core.dao.MySQL8InnoDBUtf8Dialect     | OK                      |
| [MariaDB](https://mariadb.org/)           | 10.1    | com.mysql.cj.jdbc.Driver | org.ligoj.bootstrap.core.dao.MySQL5InnoDBUtf8Dialect     | OK                      |
| [MariaDB](https://mariadb.org/)           | 10.1    | org.mariadb.jdbc.Driver  | org.ligoj.bootstrap.core.dao.MySQL5InnoDBUtf8Dialect     | OK, unknown performance |
| [PostgreSQL](https://www.postgresql.org/) | 9.6     | org.postgresql.Driver    | org.ligoj.bootstrap.core.dao.PostgreSQL95NoSchemaDialect | OK                      |
| [PostgreSQL](https://www.postgresql.org/) | 10.21   | org.postgresql.Driver    | org.ligoj.bootstrap.core.dao.PostgreSQL95NoSchemaDialect | OK                      |
| [PostgreSQL](https://www.postgresql.org/) | 15.1    | org.postgresql.Driver    | org.ligoj.bootstrap.core.dao.PostgreSQL95NoSchemaDialect | OK                      |
| [PostgreSQL](https://www.postgresql.org/) | 17.0    | org.postgresql.Driver    | org.ligoj.bootstrap.core.dao.PostgreSQL95NoSchemaDialect | OK                      |

## JSE

The source compatibility is 21 without preview features.

| Vendor  | Release | OS              |
| ------- | ------- | --------------- |
| Oracle  | 25      | Linux and MacOS |
| OpenJDK | 25      | Linux and MacOS |

# Kubernetes Installation (Helm)

A Helm chart lives in **[charts/ligoj](charts/ligoj)** and deploys the same topology as the compose stack: the `api` Deployment (`:8081`, context `/ligoj-api`), the `ui` Deployment (`:8080`, context `/ligoj`, only piece to expose) and a database — the bundled single-replica development one (PostgreSQL by default, `database.builtin.vendor=mysql` for MySQL) or an external managed instance (`database.builtin.enabled=false` + `database.external.*`).

```bash
# Evaluation: bundled PostgreSQL, then port-forward
helm install ligoj ./charts/ligoj
kubectl port-forward svc/ligoj-ui 8080:8080
open http://localhost:8080/ligoj

# Production shape: external DB, ingress, real secrets
helm install ligoj ./charts/ligoj \
  --set database.builtin.enabled=false \
  --set database.external.host=pg.company.com \
  --set database.external.existingSecret=ligoj-db \
  --set crypto.existingSecret=ligoj-crypto \
  --set ingress.enabled=true --set "ingress.hosts[0]=ligoj.company.com"
```

Sensitive values (`app.crypto.password`, JDBC password) are Secret-backed and injected through env substitution — never inlined in the pod spec. The API home (`/home/ligoj`, downloaded plugin jars) is PVC-backed. The full values reference is in the chart's [README](charts/ligoj/README.md).

# Docker Installation

These actions allow the first installation of Ligoj on a host having Docker installed.

### Preparation of the Ligoj data directory

A directory on the host must be created to store the application's persistent data. It is possible to create Docker data volumes, however this configuration is not documented here.
This directory will contain:

- plugins installed manually or downloaded automatically. These are `jar` files.
- temporary and persistent data of plug-ins
- hook scripts
- (optional) the secret file to encrypt secrets in the database using AES-256
- (optional) the `plugin-vendors.p12` truststore of the trusted plugin vendor certificates, see below

```shell
mkdir -p /var/lib/ligoj
```

#### Plugin vendors truststore

To get the plugin code signatures reported as `VERIFIED` in the plugin administration view — and optionally to refuse unverified plug-ins — drop the truststore holding the trusted vendor certificates
as `plugin-vendors.p12` inside the data directory. This file contains only certificates, no private key. Either copy the one distributed by your plugin vendor, or build it from a vendor certificate (
`.cer`):

```shell
keytool -importcert -keystore /var/lib/ligoj/plugin-vendors.p12 -storetype PKCS12 \
  -storepass changeit -alias ligoj -file ligoj-vendor.cer -noprompt
```

Without this file, the application still starts and verifies the signature integrity, but the signer identities stay reported as untrusted (`SIGNED` at best).
See [Plugin code signing](#plugin-code-signing) for the complete feature: signing at release, verification statuses and the related `ligoj.plugin.signature.*` system properties (truststore location
and password override, strict `required` mode).

Note the `ligoj-api` image may bundle a default truststore (`plugin-vendors-default.p12`, built from the `plugin-vendors/*.cer` certificates present at image build — see
`app-api/prepare-build-sample.sh` — or provided prebuilt as `plugin-vendors/plugin-vendors-default.p12` in the build context): at container startup it is automatically installed as
`plugin-vendors.p12` in the data directory when this file does not exist yet — an existing file is never overridden. Disable this behavior with the `INSTALL_PLUGIN_VENDORS=false` container environment
variable.

### Database creation

Connect to the PostGreSQL 15+ server

```shell
sudo su postgres
psql
```

Execute the following SQL commands to create the Ligoj database, and the SQL user that will be used by the application.

If the password is customized, make sure to note it down for the [container configuration](#configuration) step.

```sql
CREATE USER ligoj WITH ENCRYPTED PASSWORD 'ligoj';
CREATE DATABASE ligoj WITH OWNER=ligoj ENCODING='UTF-8';
GRANT ALL ON DATABASE ligoj to ligoj;
GRANT ALL ON SCHEMA public TO ligoj;
```

The schema (tables, indexes, etc.) will be automatically completed by the application during its first startup. Schema migrations are also handled by Ligoj at each startup.

### Docker daemon configuration

The `/etc/docker/daemon.json` file can be adjusted to enable mirror mode for Docker images pointing to a Nexus.

```json
{
    "default-address-pools": [
        {
            "base": "192.168.0.0/16",
            "size": 24
        }
    ],
    "insecure-registries": [
        "nexus-docker-pull.some.nexus.com",
        "nexus-docker-push.some.nexus.com"
    ],
    "registry-mirrors": [
        "https://nexus-docker-pull.some.nexus.com"
    ]
}
```

# Docker Execution

Ligoj is composed of 2 Docker containers:

- `ligoj-api`: Ligoj API, not intended to be accessible outside the Docker network. It is accessible only from the other container `ligoj-ui`. This container is the only one able to access the
  database and other sources (LDAP, Jenkins API, etc.). It is a RESTful, transactional API based on Spring-Boot.
- `ligoj-ui`: Ligoj Frontend, is just a proxy for `ligoj-api` with routing rules too complex to be handled directly by Apache or NGinx. This container manages user sessions, is stateful and based on
  Spring-Boot.

## Configuration

### `application.properties` file

In the configuration file `/var/lib/ligoj/config/application.properties`, adapt the database username and password. All these configurations can be converted into `-D` arguments in the Docker
execution line.

This configuration file can be shared between the 2 containers `ligoj-ui` and `ligoj-api` but it's not recommended. If a common Spring Boot configuration needs to have a different value from one
container to another, use a `-D` argument dedicated to these containers.

```shell
# Volume for configuration and installed Ligoj plugins
mkdir -p /var/lib/ligoj/hooks
mkdir -p /var/lib/ligoj/files
mkdir -p /var/lib/ligoj/config

# Configuration file to adapt
echo '
#
# [ligoj-api]
#
jdbc.username=ligoj
jdbc.password=ligoj
jdbc.database=ligoj
jdbc.host=127.0.0.1
jdbc.vendor=postgresql
jdbc.driverClassName=org.postgresql.Driver
jdbc.port=5432
jpa.hbm2ddl=update
jpa.dialect=org.ligoj.bootstrap.core.dao.PostgreSQL95NoSchemaDialect
' > /var/lib/ligoj/config/application.properties
```

### Trusted certificates

For Java environments, the management of trusted certification authorities is handled in a JKS file: a TrustStore.

To facilitate the creation of these files, a Python script [plugins/ssl.py](https://github.com/ligoj/cli/blob/master/plugins/ssl.py) allows easily adding certificates (the whole chain) from a given
site into a JKS file.

Multiple consecutive executions are possible to progressively build the target JKS file.

Then, this file must be made available to the target container.

In the example below, the JKS file is filled with 2 CAs.

Note: This script requires `keytool` to be available on the host.

```shell
python plugins/ssl.py keycloak.sample.com 443 ./ligoj.jks changeit
```

```log
[*] Retrieving certificate chain from keycloak.sample.com:443 using keytool...
[*] Found 3 certificate(s) in the chain.
[*] Keystore './ligoj.jks' not found. Creating a new one...
[*] Created new keystore: ./ligoj.jks
[*] Importing certificate with alias 'keycloak_some_cert_0'...
[*] Importing certificate with alias 'keycloak_some_cert_1'...
[*] Importing certificate with alias 'keycloak_some_cert_2'...
[*] Successfully imported 3 certificates into './ligoj.jks'.
```

Then the JKS should be copied to the server hosting the `ligoj-ui` and/or the `ligoj-api` container.

The last step is to reference this TrustStore in the `docker run` command with the `CUSTOM_OPTS` environment variable to include the property `-Djavax.net.ssl.trustStore=/home/ligoj/ligoj-ui.jks`.

In the absence of this `javax.net.ssl.trustStore` property, the default Java TrustStore will be used.

Modifying the content of a TrustStore is only taken into account after restarting the Java container.

## `ligoj-api` Container

```shell
# Volume for scripts associated with hooks. Only this location will be executable
mkdir -p /var/lib/ligoj/hooks

# Volume for image configuration files, stylesheets, etc.
mkdir -p /var/lib/ligoj/files

# Stop API container
sudo docker stop ligoj-api

# Start Docker container with file and configuration volumes
sudo docker run \
--name "ligoj-api" \
--network="host" \
-v /var/lib/ligoj:/home/ligoj \
-v /var/lib/ligoj/hooks:/home/hooks \
-v /var/lib/ligoj/files:/home/files \
--detach \
--restart=always \
--log-opt max-size=5m --log-opt max-file=5 \
-e SERVER_PORT=8088 \
-e CUSTOM_OPTS='--enable-preview -Dlog.level=INFO -Dcom.sun.jndi.ldap.connect.pool.initsize=1 -Dcom.sun.jndi.ldap.connect.pool.maxsize=1 -Dcom.sun.jndi.ldap.connect.pool.prefsize=1 -Dcom.sun.jndi.ldap.connect.pool.debug=all -Dligoj.sslVerify=false' \
ligoj/ligoj-api:4.1.0-SNAPSHOT-101
```

Access logs

```shell
sudo docker logs -f ligoj-api
```

```log
2023-07-18 20:00:02.628 INFO  PluginsClassLoader requested but not found in the current classloader hierarchy org.springframework.boot.loader.LaunchedURLClassLoader@6576fe71
2023-07-18 20:00:02.632 INFO  Install the plugin classloader for application org.springframework.boot.SpringApplication@4facf68f([])
2023-07-18 20:00:02.633 INFO  Home directory is '/home/ligoj', resolved from the system property 'ligoj.home'
2023-07-18 20:00:02.633 INFO  Initialize the plug-ins from directory from /home/ligoj
2023-07-18 20:00:02.646 INFO  Plugins ClassLoader has added 0 plug-ins and ignored 0 old plug-ins, digest 1B2M2Y8AsgTpgAmY7PhCfg==
2023-07-18 20:00:02.648 INFO  Application listener and plugin classloader are now configured

🅛🅘🅖🅞🅙 🅐🅟🅘
:: Ligoj API :: (v4.1.0-SNAPSHOT)

...
2023-07-18 20:08:21.583 INFO  Started Application in 11.234 seconds (process running for 11.854)
```

### Docker environment variables

| Docker env   | Default value                  | Note                                                                             |
| ------------ | ------------------------------ | -------------------------------------------------------------------------------- |
| CRYPTO       | `-Dapp.crypto.password=public` | Source of the [master password](#master-password). **Replace it**                |
| CONTEXT      | `ligoj`                        | Context, without starting '/'                                                    |
| SERVER_HOST  | `127.0.0.1`                    | IP of the listening socket. Should be loopback only to accept UI network         |
| SERVER_PORT  | `8081`                         | Passed to server listening port and exposed port.                                |
| JAVA_MEMORY  | `-Xms128M -Xmx128M`            | JVM Memory                                                                       |
| CUSTOM_OPTS  |                                | Additional JVM options, like `-D...`                                             |
| JAVA_OPTIONS |                                | Built from JAVA_OPTIONS, CUSTOM_OPTS and JAVA_MEMORY plus spring-boot properties |

### Notes

The Ligoj mount point `/home/hooks` to the host directory `/var/lib/ligoj/hooks` allows the `ligoj hook` CLI command to execute scripts placed in this directory.

The Ligoj mount point `/home/files` to the host directory `/var/lib/ligoj/files` allows the `ligoj files` CLI command to place files in this directory. In the [post-install](#customization-of-the-ui)
configuration, this directory as well as `/home/hooks` will be authorized to allow depositing files subsequently executed by hooks.

> **Schema generation note** — with `-Djpa.hbm2ddl=update`, the configured database user must see ONLY the target database. If several databases are visible to this user, the update mechanism tries to
> populate the tables of all of them, which may produce an empty schema update when some tables already exist in another visible database.

## `ligoj-ui` Container

### Context path (`CONTEXT_URL`, run-level)

The UI image is **context-agnostic**: the SPA inside it is built with a base
placeholder, and the container startup substitutes it with the `CONTEXT_URL`
environment variable (default `/ligoj`) before launching the exploded war —
the same `-Dserver.servlet.context-path` value. So switching context — e.g.
`-e CONTEXT_URL=` (root) or `-e CONTEXT_URL=/portal` — is a `docker run`-level
choice, with **no image rebuild**. Only bare-war/manual deployments need the
SPA rebuilt with a matching `VITE_BASE` (see
[Base path / servlet context](#base-path--servlet-context)).

### Endpoints

The UI container proxies these API endpoints (override via `-D` properties):

| Property                   | Endpoint                     | Default                           |
| -------------------------- | ---------------------------- | --------------------------------- |
| ligoj.endpoint             | Default base endpoint URL    | `http://localhost:8081/ligoj-api` |
| ligoj.endpoint.api.url     | Core API URL                 | `${ligoj.endpoint}/rest`          |
| ligoj.endpoint.manage.url  | Health status and management | `${ligoj.endpoint}/manage`        |
| ligoj.endpoint.plugins.url | Plug-ins API URL             | `${ligoj.endpoint}/webjars`       |

### Starting the container without login verification

This startup mode with the `-Dsecurity=Trusted` option allows running Ligoj without authentication verification. Thus passwords are not verified, however all RBAC logic remains active. Allows
performing `run-as` by "authenticating" as any user.

*Warning* Do not enable this mode for production, or only after restricting its access to known or local IPs.

```shell
sudo docker stop ligoj-ui
sudo docker run \
--name "ligoj-ui" \
--network="host" \
--detach \
--restart=always \
-v /var/lib/ligoj:/home/ligoj \
-e CUSTOM_OPTS='-Dsecurity=Trusted -Dlog.level=info' \
-e ENDPOINT='http://127.0.0.1:8088/ligoj-api' \
-e SERVER_PORT=8089 \
ligoj/ligoj-ui:4.1.0-SNAPSHOT-101
```

Access logs

```shell
sudo docker logs -f ligoj-ui
```

```log
🅛🅘🅖🅞🅙 🅤🅘
:: Ligoj UI :: (v4.1.0-SNAPSHOT)

2023-07-18 20:17:06.107 INFO  Starting Application v5.0.0-SNAPSHOT using Java 25 with PID 1 (/usr/local/ligoj/app-ui.war started by root in /usr/local/ligoj)
...
2023-07-18 20:17:07.199 INFO  Started Application in 1.342 seconds (process running for 1.821)
```

### Test connectivity

```shell
# From the system
curl http://localhost/ligoj/login.html
```

### Check `ligoj-api` container health via `ligoj-ui`

```shell
sudo docker run --rm -it \
--name "ligoj-ui" \
--network="host" \
ligoj/ligoj-ui:4.1.0-SNAPSHOT-101 sh -c "apk add curl && curl http://127.0.0.1:8088/ligoj-api/manage/health"
```

```json
{"status":"UP"}
```

### Call `ligoj-api` API directly from the host

By network design, `ligoj-api` is not directly accessible from the host. The following calls the container from this trusted network with a `run-as`.
The HTTP Header `SM_UniversalID` is used to *declare* the user.

The following call gets the user session details using the endpoint `/rest/session` with the user `ligoj-user`.

```shell
sudo docker run --rm -it \
--name "ligoj-ui" \
--network="host" \
ligoj/ligoj-ui:4.1.0-SNAPSHOT-101 sh -c "apk add curl && curl http://127.0.0.1:8088/ligoj-api/rest/session -H 'SM_UniversalID:ligoj-user'"
```

```json
{"status":"UP"}
```

### Integration with reverse proxy

Without integration with a reverse proxy or upstream load balancer, Ligoj is available:

- Only on the `http` protocol. Although `https` is possible, it requires modifying the execution in `Dockerfile` to configure certificates, KeyStore, and TrustStore.
- On the IP configured via the Docker environment variable `SERVER_HOST` (default `0.0.0.0`)
- On the port configured via the Docker environment variable `SERVER_PORT` (configured below as `8089`)
- On the URL (path) configured via the Docker environment variable `CONTEXT` (configured below as `/ligoj`)
- Add the corresponding DNS `ligoj.sample.com` in the tenant's DNS zone, Record type A, similar to Jenkins for the IP.

```shell
echo 'backend ligoj
  server server_ligoj 127.0.0.1:8089
  http-request set-header X-Forwarded-Proto "https"' > /etc/haproxy/conf.d/ligoj.cfg
echo 'ligoj.sample.com ligoj' >> /etc/haproxy/maps/hosts.map
service haproxy restart
```

### Reverse proxy configuration test

From the system hosting the reverse proxy (via localhost)

```shell
curl --resolve ligoj.sample.com:80:127.0.0.1 http://ligoj.sample.com/ligoj
```

From the external system reaching the reverse proxy (via its external IP)

```shell
curl --resolve ligoj.sample.com:80:10.125.13.185 http://ligoj.sample.com/ligoj
```

### Configuration of authentication

After configuring the primary `node` responsible for authentication, the `Trusted` mode can be disabled, the API keys generated previously remain valid.

It is anyway possible to revert to this mode to regain access to Ligoj in case it becomes inaccessible due to a configuration defect of the LDAP `node`.

System property `security` value determines the authentication mode:

| `security` mode | Login screen  | Identity Provider                                                   |
| --------------- | ------------- | ------------------------------------------------------------------- |
| `Trusted`       | Ligoj         | Authentication required but always accepted                         |
| `Rest`          | Ligoj         | A REST endpoint, and by default `ligoj-api`                         |
| `OAuth2Bff`     | OIDC Provider | Any type of OIDC identity provider: AWS Cognito, Keycloak, EntraID. |

#### `Rest` mode

For example, if LDAP authentication is expected to be processed by `plugin-id-ldap`

In this authentication mode, the login page is served by Ligoj. Authentication is done by Ligoj API through LDAP plugin expected to be configured.

```shell
sudo docker rm -f ligoj-ui
sudo docker run \
--name "ligoj-ui" \
--network="host" \
--detach \
--restart=always \
--log-opt max-size=5m --log-opt max-file=5 \
-v /var/lib/ligoj:/home/ligoj \
-e CUSTOM_OPTS='-Dlog.level=info -Dsecurity=Rest' \
-e ENDPOINT='http://127.0.0.1:8088/ligoj-api' \
-e SERVER_PORT=8089 \
ligoj/ligoj-ui:4.1.0-SNAPSHOT-101
```

#### `OAuth2Bff` mode

In this mode, authentication information is entered in the OIDC identity provider.

Parameters for the [`application.properties` configuration file](#configuration) are [here](https://github.com/ligoj/ligoj/wiki/Security#oauth2bff-provider).

Note:

- If the KeyCloak server uses an unknown SSL certificate authority (CA), follow the [trusted certificate configuration](#trusted-certificates) procedure for the `ligoj-ui` container.
- At start time, the OAuth configuration is discovered from the OIDC provider. This means that the `ligoj-ui` container must be able to reach the OIDC provider. This is the actual limitation of Spring
  Security. If it is unavailable at start time, the `ligoj-ui` container will fail to start. See https://github.com/spring-projects/spring-boot/issues/46862.
- With this provider, the login page (login.html) is no longer available.

##### With Keycloak

In this authentication mode, the login page is served by Keycloak.
Additional configuration is added to the `CUSTOM_OPTS` environment variable (for now), instead of the standard `application.properties` configuration file.

Prerequisites:

- KeyCloak instance configured on the same LDAP as the one configured as `plugin-id-ldap` in Ligoj
- Redirect configuration filled in
    - Base URL: https://ligoj.sample.com/ligoj
    - Login URI:
        - https://ligoj.sample.com/ligoj/login/oauth2/code/keycloak
        - https://ligoj.sample.com/users/auth/openid_connect/callback
        - https://ligoj.sample.com/ligoj/oauth2/authorization/keycloak?logout
    - Logout URI: https://ligoj.sample.com/ligoj/login/oauth2/authorization/keycloak?logout
- *Optional* Valid certificates in the container's JKS. See [trusted certificates](#trusted-certificates)

Sample configuration file [application.properties](app-ui/src/main/resources/application.properties)

``` ini
# OAuth2 specific overrides
security = OAuth2Bff

# Login attribute
# `email`: recommended for EntraID, GMail,...
# `preferred_username`: recommended for LDAP, Keycloak, OAuth, ...
ligoj.security.oauth2.username-attribute = preferred_username

ligoj.security.login.url = /oauth2/authorization/keycloak
spring.security.oauth2.client.provider.keycloak.issuer-uri = http://localhost:9083/realms/keycloak
spring.security.oauth2.client.registration.keycloak.provider =  keycloak
spring.security.oauth2.client.registration.keycloak.authorization-grant-type = authorization_code
spring.security.oauth2.client.registration.keycloak.client-id = ligoj
spring.security.oauth2.client.registration.keycloak.client-secret = secret
spring.security.oauth2.client.registration.keycloak.scope = openid
```

Corresponding Keycloak configuration:

* Root URL = http://localhost:8080/ligoj/
* Home URL = http://localhost:8080/ligoj/
* Redirect Login URI: http://localhost:8080/ligoj/login/oauth2/code/keycloak
* Redirect Logout URI: http://localhost:8080/ligoj/oauth2/authorization/keycloak?logout

```shell
sudo docker rm -f ligoj-ui
sudo docker run \
--name "ligoj-ui" \
--network="host" \
--detach \
--restart=always \
--log-opt max-size=5m --log-opt max-file=5 \
-v /var/lib/ligoj:/home/ligoj \
-e CUSTOM_OPTS='-Dlog.level=info -Dsecurity=OAuth2Bff -Djavax.net.ssl.trustStore=/home/ligoj/ligoj-ui.jks -Dspring.security.oauth2.client.registration.keycloak.provider=keycloak -Dspring.security.oauth2.client.registration.keycloak.client-id=ligoj -Dspring.security.oauth2.client.registration.keycloak.client-secret=tMpwYaU2pBc9wXuWfYPPJXtEgxIDNGW9 -Dspring.security.oauth2.client.provider.keycloak.issuer-uri=https://keycloak.sample.com/realms/ligoj -Dligoj.security.login.url=/oauth2/authorization/keycloak -Dligoj.security.oauth2.username-attribute=preferred_username -Dspring.security.oauth2.client.registration.keycloak.scope=openid -Dligoj.security.login-by-api-key=true -Dsecurity.max-sessions=-1' \
-e ENDPOINT='http://127.0.0.1:8088/ligoj-api' \
-e SERVER_PORT=8089 \
ligoj/ligoj-ui:4.1.0-SNAPSHOT-101
```

# Deployment with Docker Compose

The repository ships `compose.yml` plus database-specific override files, so the whole stack (api + ui + database) can be built and run with a single command. This is the quickest way to get a working
instance and the recommended path for local evaluation and simple deployments.

## Prerequisites

The build is driven by `podman compose`, a thin wrapper that delegates to an external provider. **By default it prefers `docker-compose` over `podman-compose` when both are installed** — so installing
`podman-compose` alone is not enough on a machine that already has Docker Compose.

Install `podman-compose`:

```bash
# Linux (Fedora/RHEL/Amazon Linux 2023)
sudo dnf install -y podman podman-compose git

# Linux (Debian/Ubuntu)
sudo apt install -y podman python3-pip git && pip install --user podman-compose

# macOS
brew install podman podman-compose git && podman machine init && podman machine start
```

Then tell Podman to prefer it with a drop-in file (Podman merges every `*.conf` under `containers.conf.d/`, so a drop-in avoids colliding with an existing `[engine]` section):

```bash
mkdir -p ~/.config/containers/containers.conf.d
cat > ~/.config/containers/containers.conf.d/ligoj-compose.conf <<'EOF'
[engine]
compose_providers = ["podman-compose"]
compose_warning_logs = false
EOF
```

Sanity check — the second command must print `podman-compose version 1.x.x`, not `Docker Compose version …`:

```bash
which podman-compose
podman compose version | head -n1
```

Delegating to `docker-compose` instead triggers the *"Docker Compose is configured to build using Bake…"* warning, makes `BUILDAH_FORMAT` a no-op, and falls back to the legacy Docker builder.

## Run

```bash
git clone https://github.com/ligoj/ligoj.git && cd ligoj
podman compose -p ligoj -f compose.yml -f compose-override.yml up -d --build
```

Then open [http://localhost:8080/ligoj](http://localhost:8080/ligoj).

| Role          | Login         | Password      |
| ------------- | ------------- | ------------- |
| Administrator | `ligoj-admin` | `ligoj-admin` |
| Regular user  | `ligoj-user`  | `ligoj-user`  |

For RBAC security, install: `plugin-id`, `plugin-id-ldap`, `plugin-id-ldap-embedded`.

### One-script rebuild and run

Clones the repo, then builds and starts the stack:

```bash
sudo systemctl enable --now podman.socket   # Linux only, idempotent

git clone https://github.com/ligoj/ligoj.git
cd ligoj

podman compose -p ligoj -f compose.yml -f compose-override.yml up -d --build
xdg-open http://localhost:8080/ligoj 2>/dev/null || true
```

## Custom Docker Compose variables

| Variable               | Service | Phase | Default                               | Note                                                                                                                         |
| ---------------------- | ------- | ----- | ------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------- |
| LIGOJ_HOME             | api, ui | RUN   | `ligoj-home`                          | Named volume or existing absolute host directory for the home. See [Persistent Ligoj home](#persistent-ligoj-home).          |
| LIGOJ_DB_DATA          | db      | RUN   | `ligoj-db-data` or `ligoj-mysql-data` | Named volume or existing absolute host directory for the database files.                                                     |
| LIGOJ_REGISTRY         | *       | BUILD |                                       | To push to your registry. When provided, must end with `/`.                                                                  |
| LIGOJ_VERSION          | app-*   | BUILD | (version of application)              |                                                                                                                              |
| LIGOJ_WEB_PORT         | web     | RUN   | `8080`                                | Internal WEB port                                                                                                            |
| LIGOJ_PORT             | web     | RUN   | `8080`                                | Exposed port                                                                                                                 |
| LIGOJ_API_SERVER_HOST  | api     | RUN   | `0.0.0.0`                             | Bind address of the API inside the compose network. The UI container needs it reachable. |
| LIGOJ_API_JAVA_OPTIONS | api     | RUN   | `-Duser.timezone=UTC`                 |                                                                                                                              |
| LIGOJ_WEB_JAVA_OPTIONS | web     | RUN   | `-Duser.timezone=UTC -Dsecurity=Rest` |                                                                                                                              |
| LIGOJ_API_CRYPTO       | api     | RUN   | `-Dapp.crypto.password=public`        | Source of the [master password](#master-password). **Replace it**. An empty value restores the default                       |
| LIGOJ_WEB_CRYPTO       | web     | RUN   | `-Dapp.crypto.password=public`        | No effect: the UI decrypts nothing                                                                                           |
| LIGOJ_API_CUSTOM_OPTS  | api     | RUN   | ``                                    | Additional Java properties, merged with `LIGOJ_API_JAVA_OPTIONS`                                                             |
| LIGOJ_WEB_CUSTOM_OPTS  | web     | RUN   | ``                                    | Additional Java properties, merged with `LIGOJ_WEB_JAVA_OPTIONS`                                                             |
| LIGOJ_BUILD_PLATFORM   | app-*   | BUILD | `linux/amd64`                         | Docker build platform.                                                                                                       |
| LIGOJ_TARGET_PLATFORM  | app-*   | BUILD | `linux/amd64`                         | Docker run platform.                                                                                                         |
| MAVEN_INSECURE_TLS     | app-*   | BUILD | `false`                               | When `true`, disables Maven HTTPS cert + hostname validation. See [Building the Docker images](#building-the-docker-images). |
| FLAT_CLASSPATH         | app-*   | BUILD | `false`                               | When `true`, the image launches the unpacked war on a flat classpath, without the nested jars loader, for a faster startup.  |
| GIT_COMMIT             | app-*   | BUILD | `0`                                   | Captured from host git, embedded as `${buildNumber}` and the `git.commit` OCI label.                                         |
| GIT_BRANCH             | app-*   | BUILD | `UNKNOWN_BRANCH`                      | Captured from host git, embedded as `${scmBranch}`.                                                                          |
| GIT_COMMIT_TIME        | app-*   | BUILD | `1970-01-01T00:00:00Z`                | Captured from host git (ISO-8601), embedded as `${timestamp}`.                                                               |

Sample `.env` file:

```ini
LIGOJ_HOME=/var/data/ligoj
LIGOJ_DB_DATA=/var/data/ligoj/postgres
PODMAN_USERNS=keep-id
LIGOJ_BUILD_PLATFORM=linux/arm64
LIGOJ_TARGET_PLATFORM=linux/arm64
LIGOJ_REGISTRY=nexus.sample.local/
LIGOJ_API_PREPARE_BUILD='export HTTP_PROXY=192.168.0.254:8000 && export HTTPS_PROXY=192.168.0.254:8000'
```

## Custom Docker Compose discovered scripts

| Source             | Service | Destination  | Phase | Note                                                                                              |
| ------------------ | ------- | ------------ | ----- | ------------------------------------------------------------------------------------------------- |
| `prepare-build.sh` | app-*   | `WORKDIR`    | BUILD | Additional Bash commands executed inside the builder, before `mvn` but after `MAVEN_OPTS` is set. |
| `prepare-run.sh`   | app-*   | `WORKDIR`    | RUN   | Additional Bash commands executed inside the final image, before `java`.                          |
| `.m2/`             | app-*   | `/root/.m2/` | BUILD | Custom Maven configuration: proxy, mirror, dependencies, ...                                      |

Minimal `prepare-build.sh` (HTTP proxy):

```bash
export http_proxy=192.168.0.254:8000
export https_proxy=192.168.0.254:8000
```

A more complete sample — importing private/self-signed CA certificates so Maven trusts an internal mirror — ships as [`app-api/prepare-build-sample.sh`](app-api/prepare-build-sample.sh) and [
`app-ui/prepare-build-sample.sh`](app-ui/prepare-build-sample.sh). Copy the file to `prepare-build.sh` to activate it.

## Embedding git provenance

The build context sent to the Docker builder is `app-api/` / `app-ui/` — the repo's `.git/` lives at the *parent* and is invisible to the builder, so `buildnumber-maven-plugin` falls back to
`buildNumber=0` / `scmBranch=UNKNOWN_BRANCH`. Capture the values on the host and pass them as build args:

```bash
export GIT_COMMIT=$(git rev-parse HEAD)
export GIT_BRANCH=$(git rev-parse --abbrev-ref HEAD)
export GIT_COMMIT_TIME=$(git log -1 --format=%cI)

podman compose -p ligoj -f compose.yml -f compose-override.yml build
```

`compose.yml` interpolates these into `build.args`, both Dockerfiles forward them to Maven, and a profile in each `pom.xml` activates on the presence of `-DbuildNumber=`, suppressing the SCM lookup.
Local Maven builds (`mvn package` without `-DbuildNumber=…`) still read the real `.git` on disk.

## Persistent Ligoj home

With Docker Compose the Ligoj home contains plugin installations and container logs. It persists in the named volume `ligoj-home`, and the database in its own named volume, with no configuration. The stack name prefixes both, as in `ligoj_ligoj-home`. `down` keeps them, and `down -v` deletes them.

To use host directories instead, create them first, and use absolute paths:

```bash
mkdir -p "$(pwd)/.ligoj/postgres"
cat > .env <<EOF
LIGOJ_HOME=$(pwd)/.ligoj
LIGOJ_DB_DATA=$(pwd)/.ligoj/postgres
PODMAN_USERNS=keep-id
EOF
```

> `podman-compose` waits forever when one of these directories is missing, because the container is never created.

**Upgrading from a stack that stored its data under `LIGOJ_HOME`:** the database no longer follows `LIGOJ_HOME`. Set `LIGOJ_DB_DATA=$LIGOJ_HOME/postgres`, or `$LIGOJ_HOME/mysql`, or the stack starts on an empty database. Your files stay on disk. A stack that relied on the former default sets `LIGOJ_HOME=/home/ligoj` and `LIGOJ_DB_DATA=/home/ligoj/postgres`.

## Use MySQL or PostgreSQL databases

`compose.yml` defines only the `api` and `ui` services. The database is picked by layering exactly one override file on top:

| Database               | Override file          | Image (default) | Named volume (default) |
| ---------------------- | ---------------------- | --------------- | ---------------------- |
| PostgreSQL *(default)* | `compose-override.yml` | `postgres:17`   | `ligoj-db-data`        |
| MySQL                  | `compose-mysql.yml`    | `mysql:8.0.36`  | `ligoj-mysql-data`     |

> Running `podman compose -p ligoj up -d` *without* an override file fails on purpose — the DB choice is always explicit. To auto-load the PG override, rename `compose-override.yml` to
`compose.override.yml` (the dot form is picked up automatically by Compose).

To avoid repeating the long flag list, define a small alias for your session:

```bash
# Tell buildah to emit Docker-format images (OCI is the buildah default and not
# accepted by every downstream registry). No-op if podman delegates to docker.
export BUILDAH_FORMAT=docker

# Pick ONE of these:
alias lc='podman compose -p ligoj -f compose.yml -f compose-override.yml'  # PostgreSQL
alias lc='podman compose -p ligoj -f compose.yml -f compose-mysql.yml'     # MySQL

lc build     # build the images
lc up -d     # start the stack
lc logs -f   # tail the logs
lc down      # stop the stack
```

### Switching between databases

Each override file uses its own named volume, so the two databases coexist and swapping is non-destructive. When `LIGOJ_DB_DATA` is set, point it to a different directory for each database. The schema is created automatically by Hibernate (`-Djpa.hbm2ddl=update`) on
first start, so expect a longer first boot. To start from a clean slate, stop the stack and delete the matching volume, or the content of your `LIGOJ_DB_DATA` directory:

```bash
podman volume rm ligoj_ligoj-db-data   # or ligoj_ligoj-mysql-data
```

## Publish to AWS ECR

```bash
AWS_ACCOUNT="$(aws sts get-caller-identity --query "Account" --output text)"
AWS_REGION="$(curl -s http://169.254.169.254/latest/meta-data/placement/availability-zone | sed 's/\(.*\)[a-z]/\1/')"
ECR_REGISTRY=$AWS_ACCOUNT.dkr.ecr.$AWS_REGION.amazonaws.com
docker image tag ligoj/ligoj-api:4.0.0 $ECR_REGISTRY/ligoj/ligoj-api:4.0.0
docker image tag ligoj/ligoj-ui:4.0.0 $ECR_REGISTRY/ligoj/ligoj-ui:4.0.0
aws ecr get-login-password --region $AWS_REGION | docker login --username AWS --password-stdin $ECR_REGISTRY
docker push $ECR_REGISTRY/ligoj/ligoj-api:4.0.0
docker push $ECR_REGISTRY/ligoj/ligoj-ui:4.0.0
```

# Configuration with CLI

The objective of this section is:

- CLI configuration.
- Creation of an API key for the administrator.
- Configuration of Ligoj and its plugins.

## CLI Configuration

Install the CLI

```shell
pip install -U pip git+https://github.com/ligoj/cli@main
```

After configuring the [ligoj CLI](https://github.com/ligoj/cli/README.md) CLI, your Ligoj configuration file `~/.ligoj/config` should look like this for the `default` profile (to simplify):

```ini
[default]
endpoint=https://ligoj.sample.com/ligoj
output=json
```

The Ligoj secret file `~/.ligoj/credentials` should look like this:

```ini
[default]
api_user=ligoj-admin
```

Without using configuration files, the equivalent in environment variables is:

```shell
export LIGOJ_ENDPOINT="https://ligoj.sample.com/ligoj"
export LIGOJ_OUTPUT="json"
export LIGOJ_API_USER="ligoj-admin"
```

Create a new API Key

```shell
# Login with a password ignored in "Trusted" mode
ligoj session login --password __trusted_mode_so_whatever__

# Creation of an API Key for the administrator and save
ligoj token create --save --id cli_init
ligoj token list

# Logout of the previous session cookie retrieved by user/password login since now we have an API token
ligoj session logout

# Verification of the API key without error
ligoj session whoami
```

## Plugin Configuration

```shell
# Put here the path leading to a Nexus proxy from where Ligoj plugins will be downloaded once cached by Nexus
MAVEN_PLUGINS_ENDPOINT="http://nexus.sample.com/repository/maven_group/"

echo "General configuration: proxy cache, .."
ligoj configuration set --id "plugins.repository-manager.nexus.search.proxy.host" --value "proxy.infra.local"
ligoj configuration set --id "plugins.repository-manager.nexus.search.proxy.port" --value "8080"
ligoj configuration set --id "plugins.repository-manager.nexus.artifact.url" --value "$MAVEN_PLUGINS_ENDPOINT"
ligoj configuration set --id "ligoj.plugin.repository" --value "nexus"
ligoj configuration set --id "ligoj.plugin.update" --value "false"
```

## File configuration

Hooks, and read-only files management

```shell
ligoj configuration set --id "ligoj.hook.path" --value "^/home/hooks/.*,^/home/ligoj/.*"
ligoj configuration set --id "ligoj.file.path" --value "^/home/files/.*,^/home/hooks/.*,^/home/ligoj/META-INF/resources/webjars/.*,^/home/ligoj/statics/themes/.*"
```

## Hook configuration

Hooks are event based actions, one event by successful API call.

To get API calls the hook can watch:

- From the UI Ligoj console, in the API (`/#/api`) page
- From the CLI, execute these commands:

```shell
ligoj info api --output wadl --print url
ligoj info api --output openapi --print url
ligoj info api --output swagger --print url

ligoj info api --output wadl --print content
ligoj info api --output openapi --print content
```

A triggered hook script gets an environment variable `PAYLOAD` containing:

- API input
- API result
- API context

More [detailed structure](#hook).

To test a hook in real conditions, use the Docker command `docker exec ligoj-api python3 --version`

### Prepare hook script file

#### Write hook script file on the host

The operation involves writing the script file (Shell, Python, etc.) directly into the directory `/home/ligoj/hooks` and making it executable.

```shell
vi /home/ligoj/hooks/ligoj_audit.sh
#
chmod +x /home/ligoj/hooks/ligoj_audit.sh
```

#### Upload hook script file on the host

Using the CLI, upload the hook file into the right location:

```shell
vi docs/sample_hook_ligoj_audit.sh
#

ligoj file put --from docs/sample_hook_ligoj_audit.sh --path "/home/hooks/ligoj_audit.sh" --executable
```

### Samples

#### Watch system roles actions

```shell
ligoj hook upsert --name "audit_role_change" --command "/home/hooks/ligoj_audit.sh" --directory /home/hooks --match '{"path":"system/security/role.*"}'
#

tail -f /home/ligoj/hooks/ligoj_audit.log
```

#### Watch group membership actions

```shell
ligoj hook upsert --name "on_group_ops" --command "/home/hooks/ligoj_audit.sh" --directory /home/hooks --match '{"path":"service/id/user.*"}'
```

#### Watch group membership actions with injected secret

[Configurations](http://localhost:8080/ligoj/#/system) are string values and can be encrypted in database. When the hook scripts are called, secrets are decrypted and injected in the `PAYLOAD`.

```shell
ligoj hook upsert --name "on_group_ops" --command "/home/hooks/ligoj_audit.sh" --directory /home/hooks --match '{"path":"service/id/user.*"}' --inject "alfresco"
```

Sample `PAYLOAD`:

```json
{
    "result": {
        "addedGroups": ["new-group1"],
        "removedGroups": ["old-group1"]
    },
    "path": "service/id/user",
    "method": "PUT",
    "now": "2024-05-08T21:13:01Z",
    "name": "on_group_ops",
    "api": "UserOrgResource#update",
    "params": [
        {
            "firstName": "John",
            "lastName": "Doe",
            "id": "test-class",
            "company": "department1",
            "customAttributes": {
                "foo": "bar"
            },
            "mail": "test@sample.org",
            "groups": [
                "new-group1",
                "previous-group"
            ],
            "returnGeneratePassword": false,
            "name": "jdoe"
        }
    ],
    "inject": {
        "alfresco" : "My_Secret"
    },
    "user": "ligoj-admin",
    "timeout": 30
}
```

### Update hook

```shell
ligoj hook upsert --id 4 --name "audit_role_change_new" --command "/home/hooks/ligoj_audit.sh" --directory  /var/log --match '{"path":"system/security/role.*"}'
```

### Delete hook

Deletion can be done by `id` or `name` attribute:

```shell
ligoj hook delete --id 2
ligoj hook delete --name "audit_role_change"
```

### Hook get details

Optional `id` or `name` filters are accepted:

```shell
ligoj hook get
ligoj hook get --id 1
ligoj hook get --name "audit_role_change"
```

```json
[{"id": 1, "name": "audit_role_change", "workingDirectory": "/var/log", "command": "/path/to/ligoj_audit.sh", "match": "{\"path\":\"system/role.*\"}"}]
```

## Plugin installation

```shell
echo "Installing plugins (Ligoj DEV/SNAPSHOT mode only)..."
ligoj plugin install --id "plugin-id" --repository "nexus" --version 2.2.11
ligoj plugin install --id "plugin-id-ldap" --repository "nexus" --version 2.2.7
ligoj plugin install --id "plugin-build" --repository "nexus" --version 1.1.4
ligoj plugin install --id "plugin-build-jenkins" --repository "nexus" --version 1.1.1
ligoj plugin install --id "plugin-qa"  --repository "nexus" --version 1.1.5
ligoj plugin install --id "plugin-qa-sonarqube" --repository "nexus" --version 1.1.6
# plugin-iam-node specifies which node/directory will be taken into account for IAM/SSO authentication among a set of LDAP directories
ligoj plugin install --id "plugin-iam-node" --repository "nexus" --version 1.2.2
ligoj plugin install --id "plugin-ui" --repository "nexus" --version 1.1.11
# plugin-password, a priori, useless for a setup without plugin-id-sql or plugin-id-ldap
ligoj plugin install --id "plugin-password" --repository "nexus" --version 1.1.3 # allows password resets

# Eventually, install a plugin from the snapshot repository
# ligoj plugin upload --id "plugin-id" --version "2.1.8-SNAPSHOT" --from "https://ligoj.io/plugins/plugin-id-2.1.8-SNAPSHOT.jar"

# Install Javadoc for OpenAPI documentation
ligoj plugin javadoc --repository "nexus"
ligoj plugin restart --wait 60
```

## Plugin specification configuration

For example, `plugin-id-ldap` configuration from the CLI:

```shell
ligoj configuration set --id "cache.id-ldap-data.ttl" --value "37200"
ligoj configuration set --id "service:id:user-display" --value "mail-short"
ligoj cache invalidate

ligoj plugin restart --wait 60

# Backup of an LDAP configuration
ligoj node get --id "service:id:ldap:hr-main" --parameters-mode "all" --parameters-compact  --parameters-secured > conf/ligoj/nodes/ldap-backup.json

echo "Configuring plugins ..."
ligoj node create --id "service:id:ldap:hr-main" --name "HR Main" --from conf/ligoj/nodes/ldap.json
ligoj node create --id "service:build:jenkins:master1" --name "Jenkins Master1" --from conf/ligoj/nodes/jenkins.json
ligoj configuration set --id "feature:iam:node:primary" --value "service:id:ldap:hr-main" --system
ligoj plugin restart --wait 60
```

*Note* To build your own plugins or rebuild them from their sources, documentation is available on the GitHub [plugin-api](https://github.com/ligoj/ligoj-api) repository.

## Plugin code signing

Plugin JARs can carry an embedded code signature (`jarsigner`), unrelated to the detached GPG signature (`.asc`) required by Maven Central: the GPG signature secures the *download*, the code signature
travels *inside* the JAR and is verified again at every startup.

### Signing at release

One-time setup on the release machine — generate the vendor code-signing keypair (private key, stays on the release machine), then export its certificate and build the `plugin-vendors.p12` truststore
distributed to the installations:

```sh
keytool -genkeypair -keystore ~/.ligoj/code-signing.p12 -storetype PKCS12 -alias ligoj \
  -keyalg RSA -keysize 3072 -validity 3650 -dname "CN=Ligoj, O=Ligoj"
keytool -exportcert -keystore ~/.ligoj/code-signing.p12 -alias ligoj -file ligoj-vendor.cer
keytool -importcert -keystore ~/.ligoj/plugin-vendors.p12 -storetype PKCS12 -alias ligoj -file ligoj-vendor.cer -noprompt
```

The `code-sign` profile of `plugin-parent` is automatically activated when `~/.ligoj/code-signing.p12` exists: `maven-jarsigner-plugin` signs the main JAR at the `package` phase — before the GPG
signature, so the deployed artifact is the signed one. The keystore password is read from the `LIGOJ_SIGN_STOREPASS` environment variable (or the `ligoj.sign.storepass` property); the signature is
RFC3161-timestamped (`ligoj.sign.tsa`, defaults to DigiCert) so it outlives the certificate expiry.

### Verification at startup

The `PluginsClassLoader` verifies every installed plugin JAR before it joins the classpath, and reports one of:

| Status     | Meaning                                                                                             |
| ---------- | --------------------------------------------------------------------------------------------------- |
| `UNSIGNED` | No code signature.                                                                                  |
| `INVALID`  | Broken signature: tampered content (digest mismatch), partially signed entries, unreadable archive. |
| `SIGNED`   | Valid and complete signature, but the certificate is not trusted (or no truststore is configured).  |
| `VERIFIED` | Valid signature whose certificate is pinned in — or chains to — the configured truststore.          |

See [API container properties](#api-container-properties) `ligoj.plugin.signature.*` to configure the behaviors.

The simplest deployment is therefore to drop the truststore as `plugin-vendors.p12` inside the `LIGOJ_HOME` directory of the `ligoj-api` container — no property needed, see
the [data directory preparation](#preparation-of-the-ligoj-data-directory). The startup log states whether the truststore was read (
`Plugin code-signing truststore read from ... with N trusted entries`) or not: a missing truststore at the default location is an `INFO` notice (signatures then cap at `SIGNED`), while a missing
truststore at an explicitly configured location is reported as an `ERROR`.

### Display

The plugin administration view (`Administration → Plugins`) shows a *Vendor* column: a green shield with the certificate identity for `VERIFIED` plug-ins, an orange shield for `SIGNED` (valid but
untrusted certificate), a red shield for `INVALID`, and the self-declared manifest vendor greyed out when there is no signature at all.

## Customization of the UI

Two assets can be replaced to rebrand the application: `logo.svg` (the
mark rendered in the sidebar, About page, login screens and license
dialog) and `favicon.ico` (the browser-tab icon, also probed by the
container's `HEALTHCHECK`). Pick the override mechanism that fits how
you run Ligoj.

### At runtime, via the CLI

The Spring resource handler is configured with
`spring.web.resources.static-locations = file:${ligoj.home}/statics`
(see `app-ui/src/main/resources/application.properties`). Anything
dropped into `/home/ligoj/statics/` is served at the matching URL,
shadowing the file baked into the WAR — no container rebuild, no
restart. Push your own assets with the CLI:

```shell
ligoj file put --from ./customize/logo.svg     --path "/home/ligoj/statics/logo.svg"
ligoj file put --from ./customize/favicon.ico  --path "/home/ligoj/statics/favicon.ico"
```

This is the right path when you want different branding per
environment (dev / staging / prod) on top of a single shared image.

### At Docker build time, baking into the image

Bake the branding directly into the `ligoj-ui` image so every
deployment starts already rebranded — no runtime CLI step, no shared
volume. Two source locations are honoured:

| File in the image               | Source path in the repo                      | Notes                                                                                                                                                                                                                                                                        |
| ------------------------------- | -------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `favicon.ico` (WAR root)        | `app-ui/src/main/webapp/favicon.ico`         | Served at `/ligoj/favicon.ico` by Spring's resource handler. The container's `HEALTHCHECK` probes this URL — keep the file valid.                                                                                                                                            |
| `logo.svg` (Vite-bundled asset) | `app-ui/src/main/webapp/src/assets/logo.svg` | Imported through Vite. Replace BEFORE `docker build` so the new mark is bundled into the SPA chunks. When the SVG is under ~4 KB, Vite inlines it as a `data:image/svg+xml;base64,…` URI in the JS — no separate file in the dist; the browser never makes a second request. |

#### Step 1 — drop your assets into the source tree

```shell
# From the repo root, after cloning ligoj/ligoj.
cp ./my-branding/favicon.ico  app-ui/src/main/webapp/favicon.ico
cp ./my-branding/logo.svg     app-ui/src/main/webapp/src/assets/logo.svg
```

The Dockerfile's frontend stage copies `src/main/webapp/` wholesale
(`COPY src/main/webapp/ ./` — `app-ui/Dockerfile` line 18), so any
file present at those paths is picked up by Vite and Maven without
needing to touch the Dockerfile itself.

#### Step 2 — build the image

```shell
docker build \
  --build-arg GIT_COMMIT="$(git rev-parse HEAD)" \
  --build-arg GIT_BRANCH="$(git rev-parse --abbrev-ref HEAD)" \
  --build-arg GIT_COMMIT_TIME="$(git show -s --format=%cI HEAD)" \
  -t my-org/ligoj-ui:branded \
  -f app-ui/Dockerfile \
  app-ui/
```

#### Step 3 — verify

```shell
# Favicon — should return 200 and the bytes of your file.
docker run --rm -p 8080:8080 my-org/ligoj-ui:branded &
curl -I http://localhost:8080/ligoj/favicon.ico

# Logo — when bundled as a hashed file, grep its asset name out of
# the SPA's index.html. When inlined (typical for small SVGs) you'll
# instead see a `data:image/svg+xml;base64,...` URI directly in the
# rendered DOM.
curl -s http://localhost:8080/ligoj/index.html | grep -oE 'logo[^"]*\.svg' || \
  echo "logo.svg is inlined as a data: URI inside the JS chunk"
```

#### Alternative — downstream image without rebuilding from source

When you don't want to rebuild the full WAR, layer a tiny downstream
image on top of the upstream one and copy your assets into the
runtime `statics/` folder. Spring's static-locations override applies
exactly as in the CLI flow above — so `favicon.ico` is replaced
immediately, and `logo.svg` works AS LONG AS the SPA references a
stable `/ligoj/logo.svg` URL (i.e. the upstream build has been wired
to read it from the runtime path rather than import it through Vite).

```dockerfile
FROM ligoj/ligoj-ui:latest

USER root
RUN mkdir -p /home/ligoj/statics && chown ligoj:ligoj /home/ligoj/statics

COPY --chown=ligoj:ligoj favicon.ico /home/ligoj/statics/favicon.ico
COPY --chown=ligoj:ligoj logo.svg    /home/ligoj/statics/logo.svg

USER ligoj:ligoj
```

This is the lightest-weight approach for `favicon.ico` (no Maven / Vite
toolchain needed). For full `logo.svg` control today, prefer the
source-tree-rebuild flow above.

## Configure with `bootstrap` commands

These commands are aggregations of Ligoj API calls and/or ancillary tools.

### Create scopes and global groups.

Execution is necessary only once, but repeatable without error

*Note* No existing jenkins job for the moment

```shell
ligoj bootstrap init --base-dn="ou=sample,,c=fr" --users-base-dn "" --internal-users-base-dn "ou=people" --technical-users-base-dn "ou=technical-users" --external-users-base-dn "ou=external" --groups-base-dn "" --technical-groups-base-dn "ou=tools" --projects-base-dn "ou=project"
```

### Create a project

Create a new project and associate `ligoj-user` user as its manager.

```shell
ligoj bootstrap welcome-user --id "ligoj-user" --project "project1" --name "Sample Project1" --group-suffix="-team"
```

### Create a project attached to another project

Creation of a project materializing a team by designating the administrator of the project and the administrator of the future project.
Associated groups are also created.

```shell
ligoj bootstrap create-project --project "project2" --name "Sample Project2" --group-suffix="-team" --groups="admin,dev" --parent-project "project1" --parent-admin "ligoj-user" --on-behalf-of other-user.name@sample.com
```

*Note* The `admin` group is implicitly added and automatically receives a delegation of management for the project

To retrieve project associations, use this SQL query:

```sql
/* MySQL */
SELECT pkey, JSON_EXTRACT(creation_context, '$."parent-project"') FROM ligoj_project;

/* PostgreSQL */
SELECT pkey, JSON_EXTRACT_PATH_TEXT(creation_context::JSON, 'parent-project') FROM ligoj_project;
```

To retrieve projects associated with a project, use this SQL query:

```sql
/* MySQL */
SELECT pkey FROM ligoj_project WHERE 'project1'=JSON_EXTRACT(creation_context, '$."parent-project"');

/* PostgreSQL */
SELECT pkey FROM ligoj_project WHERE 'project1'=JSON_EXTRACT_PATH_TEXT(creation_context::JSON, 'parent-project');
```

### Create roles for a project

Creation of roles in different tools based on groups and linked to tool permissions declared in a configuration file.

This action does not need to access Ligoj, but to the remote tools.

```shell
ligoj bootstrap create-roles --project "project2" --group-suffix="-team" --from="conf/sample.conf.empty.json" \
--sonar-endpoint="" \
--sonar-api-token="" \
--jenkins-home="" \
--jenkins-endpoint="" \
--jenkins-api-user="" \
--jenkins-api-token="" \
--nexus-endpoint="" \
--nexus-user="" \
--nexus-password=""
```

## Application level properties

Java properties (injected in `CUSTOM_OPTS` with `-Dxxx=yyyy`) and Spring-Boot properties (can be injected in `CUSTOM_OPTS`) can be dynamically modified from the administration console:

### API Container properties

| Name                                                  | Default value                            | Note                                                                                                 |
| ----------------------------------------------------- | ---------------------------------------- | ---------------------------------------------------------------------------------------------------- |
| api.token.purge                                       | `0 0 4 * * ?`                            | CRON expression for expired API tokens purge. See [API Token](#api-tokens) section.                  |
| api.token.iterations                                  | `31`                                     | Only used to read the tokens of the previous versions. See [API Token](#api-tokens) section.         |
| api.token.digest                                      | `SHA-512`                                | API token hash algorithm. See [API Token](#api-tokens) section.                                      |
| api.token.length                                      | `128`                                    | API token length. See [API Token](#api-tokens) section.                                              |
| api.token.crypt                                       | `DESede`                                 | Only used to read the tokens of the previous versions. See [API Token](#api-tokens) section.         |
| api.token.secret                                      |                                          | Only used to read the tokens of the previous versions. See [API Token](#api-tokens) section.         |
| app.crypto.file                                       |                                          | File holding the master password. Also `APP_CRYPTO_FILE`. See [Master password](#master-password).   |
| app.crypto.password                                   |                                          | Master password. Also `APP_CRYPTO_PASSWORD`. See [Master password](#master-password).                |
| app.crypto.vault.*                                    |                                          | OpenBao or Vault connection of the master password. See [Master password](#master-password).         |
| cache.location                                        | `classpath:META-INF/hazelcast-local.xml` | Custom Hazelcast configuration file location                                                         |
| cache.${cache_name}.ttl                               |                                          | For each cache, default TTL can be adjusted.                                                         |
| cache.${cache_name}.cron                              |                                          | For each cache, fixed expiry times as a Spring CRON expression in the server time zone, such as `0 0 3 * * *`. Takes precedence over the TTL. The identity caches `id-ldap-data` and `id-cognito-data` also run their full reads at these times. |
| cache.parameter-secrets.ttl                           | `300`                                    | TTL in seconds of the resolved external parameter values. `0` disables this cache. See [External parameter values](#external-parameter-values). |
| event.purge                                           | `0 0 4 * * ?`                            | CRON expression to purge the expired node and subscription events                                    |
| event.retention                                       | `365`                                    | Retention in days of the events. The last event of each node and subscription is kept                |
| feature:iam:node:primary                              | `empty`                                  | Ligoj `plugin-id` node's identifier used as primary IAM provider. `empty` = always granted.          |
|                                                       |                                          | See [plugin-iam-node](https://github.com/ligoj/plugin-iam-node).                                     |
| feature:iam:node:secondary                            | `secondary`                              | Ligoj `plugin-id` node's identifier used as secondary IAM provider. `empty` = always granted.        |
|                                                       |                                          | See [plugin-iam-node](https://github.com/ligoj/plugin-iam-node).                                     |
| global.tools.external                                 | ``                                       | Ligoj `plugin-id` node's identifiers globally available for external users.                          |
| global.tools.internal                                 | ``                                       | Ligoj `plugin-id` node's globally available for internal users.                                      |
| health.node                                           | `0 0 0/1 1/1 * ?`                        | CRON expression to refresh the health of the nodes                                                   |
| health.subscription                                   | `0 0 2 1/1 * ?`                          | CRON expression to refresh the health of the subscriptions                                           |
| javax.net.ssl.trustStore                              |                                          | SSL truststore file path for SSL connection. Sample `/home/ligoj/ligoj-api.jks`                      |
| jdbc.vendor                                           | `postgresql`                             | Database type: `postgresql`, `mysql`, `mariadb`                                                      |
| jdbc.port                                             | `5432`                                   | `3306` for MySQL and MariaDB                                                                         |
| jdbc.database                                         | `ligoj`                                  |                                                                                                      |
| jdbc.username                                         | `ligoj`                                  |                                                                                                      |
| jdbc.password                                         | `ligoj`                                  |                                                                                                      |
| jdbc.host                                             | `localhost`                              |                                                                                                      |
| jdbc.driverClassName                                  | `org.postgresql.Driver`                  | Java class name of the driver. For MySQL: `com.mysql.cj.jdbc.Driver`                                 |
| jdbc.urlparam                                         | *complex*                                | See [application.properties](app-api/src/main/resources/application.properties)                      |
| jdbc.url                                              | *complex*                                | See [application.properties](app-api/src/main/resources/application.properties)                      |
| jdbc.validationQuery                                  | `select 1;`                              |                                                                                                      |
| jdbc.maxIdleTime                                      | `180000`                                 |                                                                                                      |
| jdbc.maxPoolSize                                      | `150`                                    |                                                                                                      |
| jpa.dialect                                           | `...PostgreSQL95NoSchemaDialect`         | For MySQL: `org.ligoj.bootstrap.core.dao.MySQL5InnoDBUtf8Dialect`                                    |
| jpa.hbm2ddl                                           | `update`                                 | update, none, validate. With "update", the server takes up to 30s to start                           |
| jpa.log_queries_slower_than_ms                        | `0`                                      | Minimal cost of logged slow Hibernate queries. `0`to disable it.                                     |
| jpa.generate_statistics                               | `false`                                  | When `true` Hibernate statistics are logged.                                                         |
| management.context-path                               | `/manage`                                |                                                                                                      |
| management.endpoint.configprops.show-values           | `ALWAYS`                                 | `NEVER` masks the values. See [Management endpoints](#management-endpoints).                         |
| management.endpoint.env.show-values                   | `ALWAYS`                                 | `NEVER` masks the values. `WHEN_AUTHORIZED` shows them to `management.endpoint.env.roles` only.      |
| management.endpoints.web.exposure.include             | `*`                                      | Exposed endpoints, comma separated.                                                                  |
| management.endpoints.web.exposure.exclude             |                                          | Endpoints never exposed, such as `heapdump`.                                                         |
| management.security.roles                             | `USER`                                   | Default RBAC role assigned to new users.                                                             |
| ligoj.hook.path                                       | `^$`                                     | Comma separated RegEx. See [Hook](#hook).                                                            |
| ligoj.hook.timeout                                    | `30`                                     | Default hook timeout in seconds. See [Hook](#hook).                                                  |
| ligoj.file.path                                       | `^$`                                     | Comma separated RegEx. See [File](#file).                                                            |
| ligoj.initial.user.action                             | ``                                       | When `init`, the initialization is executed once. When `reset`, its execution is forced.             |
| ligoj.initial.user.name                               | `ligoj-admin`                            | The initial user name.                                                                               |
| ligoj.initial.user.role                               | `ADMIN`                                  | The initial role name to associate to the initial user.                                              |
| ligoj.initial.user.token.name                         | `auto-install`                           | The API token name to associate to the initial user.                                                 |
| ligoj.initial.user.token.value                        | ``                                       | When defined, the API token value is forced to the given value, and not printed.                     |
|                                                       |                                          | Otherwise, a generated value is set and printed in log:                                              |
|                                                       |                                          | `[INIT] Token '..' has been set for initial user '..' to value: ..`                                  |
| ligoj.log.file.name                                   | `./api-rolling.log`                      | File inside `LIGOJ_HOME` directory                                                                   |
| ligoj.log.file.size                                   | `10 MB`                                  | Max log file size                                                                                    |
| ligoj.log.file.enabled                                | `true`                                   | Enablement of log file                                                                               |
| ligoj.mfa.*                                           |                                          | See [Multi-factor authentication](#multi-factor-authentication).                                     |
| ligoj.name                                            | `Ligoj`                                  | Applicatio name displayed to authenticated users in about, titles, etc.                              |
| ligoj.parameter.external.pattern                      | `secret/data/ligoj/${parameter}`         | Allowed OpenBao paths of the external parameter values. See [External parameter values](#external-parameter-values). |
| ligoj.plugin.enabled                                  | `true`                                   | When false, plugins are not loaded and their state is not updated                                    |
| ligoj.plugin.ignore                                   | `plugin-password-management`             | Filtered (deprecated, fixed version, etc.) plugins for installation or updates from the repositories |
| ligoj.plugin.install                                  | ``                                       | List plugin identifiers to automatically install at start time: `p1,p2,...`.                         |
|                                                       |                                          | Updates are performed according to the `ligoj.plugin.update` option                                  |
| ligoj.plugin.repository                               | `central`                                | Repository identifier used to query plugin installation or update. May be `central` or `nexus`       |
| ligoj.run-as.*                                        |                                          | See [Run-as](#run-as).                                                                               |
| ligoj.plugin.signature.truststore                     | `${ligoj.home}/plugin-vendors.p12`       | PKCS12/JKS file of the trusted vendor certificates (no private key). Required for `VERIFIED`.        |
| ligoj.plugin.signature.truststore.password            | `changeit`                               | PKCS12/JKS truststore file password.                                                                 |
| ligoj.plugin.signature.required                       | `false`                                  | When `true`, the plug-ins not `VERIFIED` (`SIGNED` or without signature) are ignored                 |
| ligoj.plugin.update                                   | `false`                                  | `true` updates the plugins automatically at start time to the latest available version.              |
| ligoj.sslVerify                                       | `true`                                   | `false` disables the standard SSL verifications (domain name, certifications chain and validity).    |
| logging.level.root                                    | `info`                                   | Configure default log verbosity of all internal components: Spring, Jetty, Hibernate,...             |
| logging.level.<category>                              | *vary*                                   | See [log4j2.properties](app-api/src/main/resources/log4j2.properties) for specific category                      |
| plugins.repository-manager.${repository}.search.url   | *depends on repository*                  | URL to discover plugins. For `central`, the search API: `https://central.sonatype.com/solrsearch/select` |
| plugins.repository-manager.${repository}.artifact.url | *depends on repository*                  | URL template to download plugins.                                                                    |
| plugins.repository-manager.${repository}.groupId      | `org.ligoj.plugin`                       | Maven `groupId` to filter the Ligoj plugins                                                          |
| server.port                                           | `${SERVER_PORT}`                         |                                                                                                      |
| server.address                                        | `${SERVER_HOST}`                         | Bind address. `127.0.0.1` for loopback only                                                          |
| server.servlet.context-path                           | `/${CONTEXT}`                            |                                                                                                      |
| user-log.purge                                        | `0 0 3 * * ?`                            | CRON expression to purge the expired user logs (browser errors)                                      |
| user-log.retention                                    | `30`                                     | Retention in days of the user logs                                                                   |

### UI container properties

| Name                                                              | Default value                              | Note                                                                                                                                                                                                                                                                    |
| ----------------------------------------------------------------- | ------------------------------------------ | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| security                                                          | `Rest`                                     | Security provider to handle stateful session. Values are `Trusted`, `Rest` and `OAuth2Bff`.                                                                                                                                                                             |
| security.max-sessions                                             | `1`                                        | Maximum number of concurrent sessions of a user: beyond it, the oldest one ends. `-1` means unlimited sessions.                                                                                                                                                         |
| security.mfa.enabled                                              | `true`                                     | Second factor of the users having a device. See [Multi-factor authentication](#multi-factor-authentication).                                                                                                                                                            |
| ligoj.cors.origin                                                 | `*`                                        | `Access-Control-Allow-Origin` echoed by the backend proxy responses (`/rest`, `/manage`, `/main`). `*` is safe as no `Access-Control-Allow-Credentials` is sent. For a Vite dev server calling the backend directly, set the Vite origin, e.g. `http://localhost:5173`. |
| server.servlet.session.cookie.same-site                           | `lax`                                      | `SameSite` of the session cookie. `lax` keeps it off cross-site state-changing requests (CSRF protection) while OAuth2 redirect logins keep working.                                                                                                                    |
| server.servlet.session.cookie.http-only                           | `true`                                     | Keeps the session cookie out of JavaScript reach (XSS hardening).                                                                                                                                                                                                       |
| server.servlet.session.cookie.secure                              | `${ligoj.cookie.secure}`                   | Adds the `Secure` flag to the session cookie; value driven by `ligoj.cookie.secure`.                                                                                                                                                                                    |
| ligoj.cookie.secure                                               | `true`                                     | When `true` the session cookie is flagged `Secure` (sent over HTTPS only). Set `false` for plain-HTTP local development.                                                                                                                                                |
| ligoj.sso.url                                                     | `${ligoj.endpoint.api.url}/security/login` | Authentication endpoint URL used by the `Rest` provider.                                                                                                                                                                                                                |
| ligoj.sso.content                                                 | `{"name":"%s","password":"%s"}`            | SSO login payload template.                                                                                                                                                                                                                                             |
| app-env                                                           | `auto`                                     | Suffix for index/login HTML files (`-prod`, `auto`, or empty). `auto` guesses it from how the app is started.                                                                                                                                                           |
| log.http                                                          | `info`                                     | When `debug`, all HTTP queries are logged (larger log file).                                                                                                                                                                                                            |
| log.level                                                         | `info`                                     | Log verbosity of internal components (Spring, Jetty).                                                                                                                                                                                                                   |
| log4j2.jetty.http.level                                           | `warn`                                     | System property. `debug` traces the HTTP exchanges, session cookies included: never in production.                                                                                                                                                                      |
| security.pre-auth-principal                                       |                                            | Request header name containing the identity of the authenticated user. Sample `X-Amzn-Oidc-Identity`                                                                                                                                                                    |
| security.pre-auth-credentials                                     |                                            | Request header name containing the token. Required with the previous one, its value is not verified. Sample `X-Amzn-Oidc-Accesstoken`                                                                                                                                   |
| security.pre-auth-logout                                          |                                            | Optional logout relative or absolute URL when user requests to be logged out. Sample `https://signin.sample.com`                                                                                                                                                        |
| security.pre-auth-cookies                                         |                                            | Comma separated names of the cookies removed at logout, such as the session cookies of the authenticating proxy.                                                                                                                                                        |
| javax.net.ssl.trustStore                                          |                                            | SSL truststore file path for SSL connection like Keycloak. Sample `/home/ligoj/ligoj-ui.jks`                                                                                                                                                                            |
| ligoj.log.file.name                                               | `./ui-rolling.log`                         | File inside `LIGOJ_HOME` directory.                                                                                                                                                                                                                                     |
| ligoj.log.file.size                                               | `10 MB`                                    | Max log file size                                                                                                                                                                                                                                                       |
| ligoj.log.file.enabled                                            | `true`                                     | Enablement of log file                                                                                                                                                                                                                                                  |
| ligoj.security.login.url                                          |                                            | Login relative or absolute URL when user requests to be logged in. Sample `/oauth2/authorization/keycloak`                                                                                                                                                              |
| ligoj.security.oauth2.username-attribute                          |                                            | Attribute of the OAuth2 token to use as username. Sample `preferred_username`                                                                                                                                                                                           |
| ligoj.security.login-by-api-key                                   | `false`                                    | Enable API key authentication bypass                                                                                                                                                                                                                                    |
| spring.security.oauth2.client.registration.keycloak.provider      | `keycloak`                                 | Provider name used in other properties.                                                                                                                                                                                                                                 |
| spring.security.oauth2.client.registration.keycloak.client-id     |                                            | Client identifier of this application in Keycloak. Sample `ligoj`                                                                                                                                                                                                       |
| spring.security.oauth2.client.registration.keycloak.client-secret |                                            | Client secret of this application in Keycloak.                                                                                                                                                                                                                          |
| spring.security.oauth2.client.provider.keycloak.issuer-uri        |                                            | Issuer URI of the Keycloak realm. Sample `https://keycloak.sample.com/realms/ligoj`                                                                                                                                                                                     |
| spring.security.oauth2.client.registration.keycloak.scope         |                                            | Scope of the authentication request. Sample `openid`                                                                                                                                                                                                                    |
| server.port                                                       | `${SERVER_PORT}`                           | HTTP listen port. `8080` by default.                                                                                                                                                                                                                                    |
| server.address                                                    | `${SERVER_HOST}`                           | Bind address. `0.0.0.0` by default (the UI is the public-facing container).                                                                                                                                                                                             |
| server.servlet.context-path                                       | `/${CONTEXT}`                              | Servlet context path. `/ligoj` by default. MUST match the SPA build base — rebuild the UI with `VITE_BASE=/` for a root context (see [Base path / servlet context](#base-path--servlet-context)).                                                                        |
| server.forward-headers-strategy                                   | `FRAMEWORK`                                | Honor `X-Forwarded-*` from a reverse proxy — required so `Secure` cookies work when TLS is terminated upstream.                                                                                                                                                         |

## System-level variables

These variables are only relevant when set as Java System property.
For example `-Dvar=value` in `CUSTOM_OPTS` Docker environment variable

| Name                   | Default value       | Note                               |
| ---------------------- | ------------------- | ---------------------------------- |
| ligoj.log.file.name    | `./api-rolling.log` | File inside `LIGOJ_HOME` directory |
| ligoj.log.file.size    | `10 MB`             | Max log file size                  |
| ligoj.log.file.enabled | `true`              | Enablement of log file             |

## Logs

Both containers embed a [Log4j2](https://logging.apache.org/log4j/2.x/) configuration, reloaded every 60 seconds when changed:

- `ligoj-api`: [app-api/src/main/resources/log4j2.properties](app-api/src/main/resources/log4j2.properties)
- `ligoj-ui`: [app-ui/src/main/resources/log4j2.properties](app-ui/src/main/resources/log4j2.properties)

The log destinations (console and an optional rolling file inside `LIGOJ_HOME`) are tuned with the `ligoj.log.*` system variables described above, and the verbosity with `-Dlog.level=...` plus the
per-category `logging.level.<category>` application properties.
A fully custom configuration can be supplied with the standard `-Dlog4j2.configurationFile=/path/to/log4j2.properties` system property.

### Principal identifier

Every log line includes the identifier of the principal (the authenticated user) that triggered it, rendered by the Ligoj-specific `%principal` pattern token between brackets, right after the log
level:

```log
2026-06-07 10:15:42.123 INFO  [jdoe] Catalog update for service:prov:aws, force=false
2026-06-07 10:15:43.456 INFO  [-] Plugin repository cache refreshed
```

- The principal is read lazily, at log time, from the Spring Security context attached to the logging thread — no MDC propagation is involved.
- Unauthenticated and anonymous accesses, the boot sequence and background threads without a propagated security context (schedulers, ...) are rendered as `-`. Background tasks restoring the requester
  context — such as the asynchronous catalog import — keep the original principal.
- The token is provided by the `org.ligoj.boot.log.PrincipalPatternConverter` Log4j2 plugin, deliberately duplicated in each container
  module ([app-api](app-api/src/main/java/org/ligoj/boot/log/PrincipalPatternConverter.java) and [app-ui](app-ui/src/main/java/org/ligoj/boot/log/PrincipalPatternConverter.java)) to keep them
  self-contained. It is auto-discovered through the `Log4j2Plugins.dat` descriptor generated at build time — no extra configuration. There is no standard library equivalent: `log4j-web` only provides
  the servlet lifecycle binding and the `${web:…}` lookup (servlet-context scope), and nothing populates the `%X` MDC with the Spring Security principal. The token is available for any custom
  `PatternLayout`. For example, to also display the thread: `%d{yyyy-MM-dd HH:mm:ss.SSS} [%t] %-5level [%principal] %logger{36} - %msg%n`.

# Troubleshooting

## Messages `WARN  constraint "uk_..." of relation "..." does not exist, skipping`

Depending on the PgSQL version, messages like `WARN  constraint "uk_..." of relation "..." does not exist, skipping` might appear. They can be ignored, and are related to a verbosity defect in
the [Hibernate](https://github.com/quarkusio/quarkus/issues/16204) and [here](https://hibernate.atlassian.net/browse/HHH-14889) module during schema updates.

## Messages `ERROR Request execution ' [0] GET https://search.maven.org/`

Depending on the proxy configuration provided by the Docker daemon, a non-blocking error `ERROR Request execution ' [0] GET https://search.maven.org/...` related to automatic plugin updates might
appear in the logs.
It can be ignored and will disappear after applying a custom Nexus configuration.

## Lost authentication configuration for administration

If an LDAP configuration has been changed in such a way that it is no longer possible to connect to the application via LDAP, then two solutions are possible:

### Via the GUI

The steps are as follows:

- Interrupt the application network, i.e., make it available only for certain IPs
- Change the security mode of the `ligoj-ui` container to `Trusted`
- Restart the `ligoj-ui` container
- Connect with a Ligoj administrator username, i.e., having the `ADMIN` role, and any password
- Change the desired LDAP configuration
- Change the security mode of the `ligoj-ui` container to `Rest`
- Restore network accessibility of the application for users

### Via the database

To switch to the backup federator, the steps are as follows:

- Change the system configuration value (table `s_configuration`) of the `feature:iam:node:primary` property to another identity provider node (LDAP or other). For example, a node of the
  `plugin:id:sql` plugin.
- Wait for the cache to expire or restart the `ligoj-api` container for the value to be taken into account

To change an IP address, port, or LDAP parameter, the steps are as follows:

- Change one or several node parameter values (table `ligoj_parameter_value`) associated with the involved identity federation `node`. Some of these values may already be encrypted. Entering a new
  clear-text value remains supported; encryption of this value will be done during the next update of the node via API or UI.
- Example: `UPDATE ligoj_parameter_value SET value = 'new_secret' WHERE node='service:id:ldap:annuaire' AND parameter='service:id:ldap:password'`
- Wait for the cache to expire or restart the `ligoj-api` container for the value to be taken into account

### Message `Caused by: jakarta.persistence.EntityExistsException` in startup logs

This is a conflict related to plugin management when some plugins are updated.

```log
...
Caused by: jakarta.persistence.EntityExistsException: A different object with the same identifier value was already associated with the session : [o...]
```

This error can occur if sequences have been reset, or if PK updates or insertions have been made in the database without going through the API.

Example of sequence:

```sql
\c ligoj
SELECT * FROM "s_plugin";

  id  |         artifact         |            key            |  type   |    version   
------+--------------------------+---------------------------+---------+----------------
    3 | plugin-welcome-data-rbac | feature:welcome:data-rbac | FEATURE | 5.0.0-SNAPSHOT
 5002 | plugin-iam-node          | feature:iam:node          | FEATURE | 1.2.1-SNAPSHOT
    1 | plugin-iam-empty         | feature:iam:empty         | FEATURE | 4.0.4
    2 | plugin-ui                | feature:ui                | FEATURE | 1.1.1

// Fix the sequence value
SELECT setval('s_plugin_seq', (SELECT COALESCE(MAX(id),0) FROM s_plugin) + 1, false);
```

### Plugin compatibility errors

These errors manifest as Java Exceptions of type `java.lang.NoSuchMethodError` or `java.lang.NoClassDefFoundError` and are linked to a mismatch between the Ligoj API compatibility version and the
installed plugins.
None of the following solutions destroy configuration or plugin/application data.

- Either the Ligoj version is too old compared to the installed plugins. Although it is possible to revert to an earlier version to find harmony, this operation is not recommended. It is therefore
  preferable to upgrade to a later version compatible with these plugins. The procedure is as follows:
    - Update Ligoj by pointing the `ligoj-api` container to a more recent version
    - Restart the `ligoj-api` container
- Or the plugin version is too old.
    - The simplest solution:
        - Delete the identified plugin(s), or all: `rm -f /var/lib/ligoj/plugins/*.jar`
        - Restart the `ligoj-api` container
        - Reinstall the plugin(s), via the CLI or the GUI
        - Restart the container or just the context via the CLI
    - The solution without plugin deletion:
        - Restart `ligoj-api` without activated plugins by adding the option `-Dligoj.plugin.enabled=false`
        - Reinstall the plugin(s), via the CLI or the GUI
        - Restart `ligoj-api` with activated plugins by removing the option `-Dligoj.plugin.enabled=false`

### Database connectivity

You might experience network issues with a remote database. To validate the connection from `ligoj-api`:

#### MySQL

```shell
docker run --rm -it \
 --name "ligoj-api" \
 ligoj/ligoj-api:5.0.0 sh -c "apk add mysql-client && mysql -h 192.168.1.16 --user=ligoj --password=ligoj ligoj"
```

#### PostgreSQL

```shell
docker run --rm -it \
 --name "ligoj-api" \
 ligoj/ligoj-api:5.0.0 sh -c "apk add postgresql-client && psql --host 192.168.1.13 --username=ligoj --password ligoj"
```
