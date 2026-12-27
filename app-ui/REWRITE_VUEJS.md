# Ligoj UI — Vue host and plugin architecture

Reference for the Vue UI: how the host shell and the plugin bundles fit together, the contracts between them, and the decisions that must not be re-litigated. Keep it in sync whenever a UI concept is introduced or changed.

# Where to start

1. Read this document; the later sections are denser than the first ones.
2. Read the reference plugins: `ligoj-plugins/plugin-id/ui/src/index.js` (service-level contract), `ligoj-plugins/plugin-id-ldap/ui/src/index.js` (tool-level variant), `ligoj-plugins/plugin-ui/ui/src/views/SubscribeWizardView.vue` (subscription wizard).
3. Read the host surface: `app-ui/src/main/webapp/src/host.js` (public API), `plugins/loader.js` (`loadPlugin`, `pluginIdFromKey`, `requires`, in-flight dedup), `plugins/registry.js` (`register`, `get`, `callFeature`).
4. Run the tests before changing anything: host `cd app-ui/src/main/webapp && npm run test --silent`; plugin `cd ligoj-plugins/plugin-<id>/ui && npm test`.

# Stack and principles

- Vue 3 (`<script setup>`), Vite 8 (rolldown), Pinia, Vuetify 4, vue-i18n with flat keys, Material Design Icons + simpleicons. No Axios: native `fetch` only (`useApi`). No VeeValidate: Vuetify `:rules` are enough.
- Backend is `app-api` (Spring Boot, CXF). `app-ui` is a thin Spring Boot shell serving the SPA and proxying `/rest/*`, `/main/*`, `/manage/*` to the API (`BackendProxyServlet`).
- Entry points: `index.html` (app), `login.html` (light login app, does not load the whole application), `mfa.html` (second factor).
- Every plugin is a standalone Maven project (`ligoj/plugin-<qualified-id>` on GitHub) whose Vue bundle is packaged as a webjar and served dynamically by the API (`WebjarsServlet`), so a plugin is added or removed without rebuilding the host. A plugin is a singleton: loaded at most once.
- `v-dialog` is never `persistent`: ESC closes every dialog, and the close is a Cancel.

# Plugin model

Naming for the repository `plugin-prov-aws`: `qualified-id` = `prov-aws`, `plugin-short-id` = `aws`, parent = `prov` (Maven dependency on `plugin-prov`). A plugin has at most one parent; a plugin with a parent is a `tool`, without parent it is a `service` or a `feature` (a feature has no children).

Node ids: `service:<short-id>` (service), `feature:<short-id>` (feature), `service:<parent>:<tool>` (tool). Users create instances only under tools: `service:<parent>:<tool>:<instance>`. Segment count tells the kind: 2 = service/feature, 3 = tool, 4 = instance (`nodeType` / `isInstance` in the host).

# Host as shell

The host owns only the chrome and the shared component surface. Every domain screen lives in a plugin.

- **Host keeps**: `App.vue` (sidebar assembled by `mergeNav` from `BASE_NAV` + plugin `renderNav` contributions, pinned on a wide window and an overlay drawer under 900 px, both driven by the Menu button through `composables/useNavDrawer.js`, top bar, breadcrumbs, app-bar items; the logo and the breadcrumb chips are real `#/…` links like the sidebar entries, a plain click routing in place and a modified one left to the browser, the current crumb `aria-current="page"`; every sidebar text and overlay is drawn with one ink, `--sb-ink`, white by default and dark on the tonal rail of Material You light, as in Material 3 navigation; the logo takes one colour, the sidebar's text colour, on the themes of `MONO_LOGO` in `plugins/vuetify.js`, where its tall piece or its orange is under 3:1 on the sidebar ground `SIDEBAR_GROUND`; a menu entry without a page says "coming soon" through `errorStore.info`, the snackbars being the one notification stack), the login / MFA apps, `ProfileView`, `PluginView`, `ErrorSnackbar`, `GlobalToolsList`, the plugin loader and the components re-exported by `host.js`. The host router registers `/profile` and the catch-all `PluginView` only; all other routes come from `install({ router })` of the plugins (`/about` is registered by plugin-ui).
- **plugin-id owns** the identity screens (`UserListView`, `GroupListView`, `CompanyListView`, `DelegateListView`, `ContainerScopeView`, edit dialogs and panels, `GroupMembers{Dialog,Panel}`) and contributes the **Identity** sidebar menu through `renderNav`.
- **plugin-ui owns** the rest: `HomeView`, `ProjectListView`, `ProjectDetailView`, `System*View`, `Api*View`, `AboutView`, `SubscribeWizardView`, `ProjectEditDialog`, `ProjectDeleteDialog`, `NodeEditDialog`, `AuditDialog`, the Actuator admin surface, the shared subscriptions display and the demo content.
- **Route scheme**: `/` (dashboard), `/project`, `/project/:id`, `/id/{user,group,company,delegate,scope}`, `/system/{node,plugin,role,user,configuration,cache,bench,information,task}`, `/api`, `/api/token`, `/about`. `/home/*` and `/id/container-scope` remain as Vue Router `alias` entries for old bookmarks (an alias does not add a route).
- **Shared chrome components** (host, re-exported from `host.js`), used everywhere with the `.lj-surface` design-token class: `LjPageHeader` (title, subtitle, breadcrumb chips, `#actions`), `LjButton` (primary / ghost / danger), `LjSearch`, `LjDialog`, `LjSegmented` (tab toggle), `LjStatus` (semantic status chip), `LjAvailabilityField` (text field with a live "already exists" check). `.lj-surface` provides the `--ink / --pill / --radius / --mono / --surface / --card / --border*` variables. Theming axes on `<html>`: `data-style` (shadow / radius / border tokens shared by several presets), `data-preset` (exact preset id, scope CSS on it when two presets sharing a style must diverge), `data-reduce-motion`.
- **Themes**: presets in `plugins/vuetify.js` and `plugins/presets.js`, chosen from `ProfileView`, persisted under localStorage `ligoj-preset`. Global Vuetify tweaks go to `assets/vuetify-overrides.css`, imported once.
- **Text-safe colours**: a theme keeps its brand key colours for fills (`bg-*`, buttons, sidebar). `withTextTokens` adds a `<key>-text` colour per theme for primary, secondary, warning, error, info and success: the brand colour when it already reaches 4.5:1 on the surface and background, else the closest darker one (lighter on dark themes, `utils/contrast.js` `textSafe`). The `text-*` utilities, so tonal and outlined chips, text buttons and coloured icons, take the token: rules in Vuetify's `vuetify-utilities.theme-foreground` layer, without `!important`, so a plain rule still wins (the Reforged teal chips). Component CSS writes `color: rgb(var(--v-theme-warning-text, var(--v-theme-warning)))`, the fallback serving an older host; a raw key colour as text fails `theme-colors.test.js` (host, plugin-ui, plugin-prov, plugin-id, rule in `src/__tests__/helpers/themeColorGuard.js`).
- **Configurable base path** (`VITE_BASE`, default `/ligoj/`) must match the backend `server.servlet.context-path`. Everything derives from it: Vite `base`, the dev proxy keys, the import maps of the entry HTML (`%BASE_URL%` placeholders, never a literal `/ligoj/assets/...`), runtime `APP_BASE`. Application code builds URLs from `import.meta.env.BASE_URL` / `APP_BASE`, never from a literal `/ligoj/`. The Docker image is built with the placeholder base `/__ligoj_ctx__/` and substitutes the runtime `CONTEXT_URL` at container start.
- **Build chain**: Vite 8 with rolldown (`output.codeSplitting.groups`, not `manualChunks`), ESLint 9 flat config (`js.configs.recommended` + `flat/essential`, `vue/valid-v-slot` with `allowModifiers` for dotted data-table slots).

## Reference and shipped plugins

| Plugin | Role |
| --- | --- |
| `plugin-id` | "fat" service-level reference: routes, views, dialogs, `renderFeatures` / `renderDetailsKey` / `renderDetailsFeatures`, parent-to-tool delegation, shared id parameter fields |
| `plugin-ui` | shared views and wizards (`SubscribeWizardView`, `NodeEditDialog`, `ProjectDetailView`, system views, actuator) |
| `plugin-id-ldap` | "thin" tool-level reference: i18n + `renderFeatures`, `requires: ['id']`; also the vitest scaffolding template |
| `plugin-prov` | large service-level plugin: catalog / currency / administration pages through `renderNav`; its tools (`-aws`, `-azure`, `-fe`, `-outscale`, `-ovh`) are i18n-only since the parent does not delegate |

Other shipped plugin UIs (each emits to `webjars/<id>/vue/`): `plugin-id-cognito` (i18n + shared group fields + AWS wizard layout), `plugin-vm` (+ `-aws`, `-azure`, `-vcloud`: console link + instance chip; `-google`: chip only), `plugin-bt` (+ `-jira`), `plugin-build` (+ `-jenkins`, `-travis`), `plugin-km` (+ `-confluence`), `plugin-qa` (+ `-sonarqube`, bespoke metric badges), `plugin-mail` (+ `-smtp`, i18n-only), `plugin-storage` (+ `-owncloud`), `plugin-security` (+ `-fortify`), `plugin-scm` (+ `-git`, `-github`), `plugin-registry` (+ `-nexus`), `plugin-cartography` (feature-level `actionExtension` on the quote view). Delegating service parents (vm, bt, build, km, qa, mail, storage, security, scm) share one shape: no routes or component, i18n + `subPluginIdFor` / `delegateToToolPlugin` aliases of the host helpers; each tool's vitest imports the sibling parent's `index.js` to exercise delegation.

**Migration status** (2026-09-05): the legacy jQuery / AMD bundles of every migrated plugin are deleted; under `webjars/` only `<id>/vue/` and the `img/` folders remain (node icons are served from `main/service/<svc>/<tool>/img/<tool>.svg|png`, keep them). Not yet migrated, still shipping only their legacy `webjars/service/<path>/` bundle that the host no longer loads (their parameter labels show as raw ids until a `ui/` exists): `plugin-id-sql`, `plugin-prov-digitalocean`, `plugin-prov-gcp`, `plugin-req`, `plugin-req-squash`, `plugin-scm-svn`. Backend-only, no UI needed: `plugin-iam-node`, `plugin-id-ldap-embedded` (a pre-configured LDAP instance), `plugin-redirect`, `plugin-sso-salt`.

## Plugin loading model

- **Pre-loaded** in `main.js`: `REQUIRED_PLUGINS = ['id', 'ui', 'prov']` (`plugins/eager-plugins.js`), awaited before `app.use(router)` and `mount`, so the routes and the sidebar menus they register exist on first paint. The boot fetches the session first and requests only the required plugins listed in `applicationSettings.data['ui-plugins']` (every one when an older backend omits the list, none without a session), so a deployment without plugin-prov never fetches `/main/prov/vue/index.js`.
- **Lazy-loaded** in `App.vue` on session ready: `auth.appSettings.plugins` (backend keys such as `service:id:ldap`) go through `pluginIdFromKey` (strip `service:` / `feature:`, `:` becomes `-`) before `loadAllPlugins`. The loader id regex `^[a-zA-Z0-9][\w-]*$` rejects raw colon keys.
- **Just-in-time** through `loadPlugin(id)`: the parameter dialogs' `ensureToolPluginLoaded(nodeId)` and `PluginFeatures` for an unloaded subscription plugin. The loader refuses, without any request, an id the session `ui-plugins` data does not list (`isPluginInstalled`): the subscriptions of a disabled or removed plugin stay listed, and their row delegation would otherwise request a bundle that 404s on every page.
- **Host compatibility**: before importing a bundle, the loader reads it (`plugins/compatibility.js`, `checkBundle`) and compares the names its import header (the static imports the bundler hoists to the top, never a code sample of the body) takes from the import map modules (`@ligoj/host`, `vue`, `vue-router`, `pinia`, `vuetify`) with the exports this host registered at boot (`registerHostModules` in `main.js`). A bundle needing a missing export is never imported, since the browser would refuse to link it and the plugin would vanish: it is recorded (`pluginIncompatibility(id)`, `pluginIncompatibilities()`), shown to administrators by the `plugin-incompatible` app-bar chip (a click opens the plug-ins) and the `Incompatible` chip of the plug-in view, and not read again until the next page load. A bundle that cannot be read loads as before. No build change: the check reads any bundle, released or not.
- **`requires: ['<parent-id>']`** on a manifest: the loader awaits the dependencies (in parallel, so keep it a strict tree, mutual requires stall forever) before calling `install()`, so the parent's i18n and registry slot exist first.
- **Concurrency**: in-flight loads are deduplicated in a `Map<id, Promise>`, re-entrant safe.
- The bundle URL `/main/<id>/vue/index.js` carries a `?v=<digest>` token: versioned URLs are long-cached (`Application#pluginCacheFilter`), unversioned ones revalidated. After `mvn install` of a plugin the new bundle is served without restarting the API (in dev, copy `index.js` AND `index.css` into `target/classes`).

# Plugin UI recipe

## 1. Directory layout

```
plugin-<id>/
├── pom.xml
├── src/                        # Maven module
└── ui/
    ├── package.json
    ├── vite.config.js
    ├── eslint.config.js
    └── src/
        ├── index.js            # plugin entry (contract below)
        ├── service.js          # optional: feature dispatcher / helpers
        ├── i18n/{en,fr}.js     # flat keys
        ├── views/*.vue
        └── __tests__/          # vitest (setup.js + contract tests)
```

`vite build` emits into `../src/main/resources/META-INF/resources/webjars/<id>/vue/` so Maven packages the bundle in the plugin jar.

## 2. The plugin contract

`ui/src/index.js` default-exports the manifest read by `plugins/loader.js` and `plugins/registry.js` (`register` silently rejects a manifest without `id` + `install`):

```js
import { useI18nStore } from '@ligoj/host'
import enMessages from './i18n/en.js'
import frMessages from './i18n/fr.js'
import service from './service.js'
import FooView from './views/FooView.vue'

const routes = [{ path: '/<id>/foo', name: '<id>-foo', component: FooView }]
const features = { renderFeatures: service.renderFeatures, /* callable through callFeature(<id>, action, …) */ }

export default {
  id: '<id>',                      // stable, URL-safe
  label: 'My Plugin',
  component: Plugin,               // optional root component
  routes,
  requires: ['<parent-id>'],       // optional, tool-level plugins
  install({ router }) {
    const i18n = useI18nStore()    // merge translations BEFORE any view renders
    i18n.merge(enMessages, 'en')
    i18n.merge(frMessages, 'fr')
    for (const route of routes) router.addRoute(route)
  },
  feature(action, ...args) {
    const fn = features[action]
    if (!fn) throw new Error(`Plugin "<id>" has no feature "${action}"`)
    return fn(...args)
  },
  service,
  meta: { icon: 'mdi-...', color: 'blue-darken-3' },
}
export { service }
```

Also at the top of `index.js`, inject the sibling stylesheet: Vite library mode emits a separate `index.css` and does not inject it on dynamic import. Carry the loader's `?v=` token onto the CSS URL (`new URL()` drops the query):

```js
if (typeof document !== 'undefined') {
  const id = 'ligoj-plugin-<id>-css'
  if (!document.getElementById(id)) {
    const link = document.createElement('link')
    link.id = id
    link.rel = 'stylesheet'
    const cssUrl = new URL(/* @vite-ignore */ './index.css', import.meta.url)
    cssUrl.search = new URL(import.meta.url).search
    link.href = cssUrl.href
    document.head.appendChild(link)
  }
}
```

### Tool-level (sub-plugin) variant

A tool plugin (`service:<parent>:<tool>`, e.g. `plugin-id-ldap`) augments its parent: no routes, no component, `requires: ['<parent-id>']`, an i18n bundle with the labels of the parameters it owns (`service:id:ldap:base-dn`), and optional `renderFeatures` / `renderDetailsKey` / `parameterField` / `parameterLayout` hooks. Check the parent's `service.js` first: only delegating parents (vm, bt, build, km, qa, mail, storage, security, scm, id, registry) merge a tool's row VNodes; `prov` does not, its tools are i18n-only. The parent side is two lines:

```js
import { toolPluginId, delegateFeature } from '@ligoj/host'
export const subPluginIdFor = toolPluginId                                   // service:build:jenkins:* → 'build-jenkins'
export const delegateToToolPlugin = (s, action) => delegateFeature(s, action, 'build')
// in renderFeatures(subscription): buttons.push(...delegateToToolPlugin(subscription, 'renderFeatures'))
```

`delegateFeature` returns `[]` on any failure (no sub-plugin, no action, throw); "no feature" errors are swallowed, real ones logged under `[plugin:<label>]`.

## 3. Vite config template

```js
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { resolve } from 'path'

export default defineConfig({
  plugins: [vue()],
  resolve: { alias: { '@': resolve(__dirname, 'src') } },
  build: {
    lib: { entry: resolve(__dirname, 'src/index.js'), formats: ['es'], fileName: () => 'index.js' },
    rollupOptions: {
      // Shared runtimes come from the host through the import map: one vue / pinia / vuetify instance.
      external: ['vue', 'vue-router', 'pinia', 'vuetify', '@ligoj/host'],
      output: { entryFileNames: 'index.js' },
    },
    outDir: resolve(__dirname, '../src/main/resources/META-INF/resources/webjars/<id>/vue'),
    emptyOutDir: true,
  },
})
```

## 4. Shared host surface (`@ligoj/host`)

Resolved by the import map at runtime, aliased to `host.js` in tests. Treat it as the public API.

- **Composables / stores**: `useApi` (`get / post / put / del` on `rest/*`; returns `null` on any non-2xx and pushes the error toast, never throws; `{ raw: true }` for the `Response`, `{ silent: true }` to skip the toast; relative URLs get `X-Requested-With: XMLHttpRequest`, so the UI proxy keeps the JSON error instead of its HTML error page, and the `setApiHeader(name, value)` headers; `onApiResponse(observer)` sees every answer), `useAuthStore` (session, roles, `isAllowed(uiPath)`, `isAllowedApi(path, method)`, `displayName`, `userSettings`, `globalTools`, `sessionWarnings`, `redirectToLogin`, OIDC-aware `logout`), `useAppStore` (`setBreadcrumbs(factory, { refresh })`, title, refresh button, `registerHeaderItem`, `registerNavbarItem`), `useI18nStore` (`t`, `setLocale`, `merge`, `locale`), `useErrorStore` (toast queue), `useClipboard`, `useDataTable` (server-paged table state), `useFormGuard` (unsaved-changes dialog + route guard, honoring the profile's "skip leave confirmation"; `LjDialog` builds on it), `useEditExtensions`, `useActionExtensions`, `useDemoMode`.
- **Tables**: `LigojDataTable` / `LigojDataTableServer` (v-data-table + tools menu: CSV export, copy; forward `#header.<key>` / `#item.<key>` slots; header `tooltip` field), `LjDataTable` (presentation-only, caller keeps its `useDataTable` and listens to `@update:options`; a header shows its `icon` / `label` with its `tooltip`, or the `#header.<key>` slot instead, scope `{ header }`; a slot or an icon without label keeps its sort arrow out of the layout, so it stays centered over its cells), `RowActionsMenu`, `ImportExportBar`. `LjDataTable` never pages its `items` itself: it renders what it receives and emits `update:options` (page, itemsPerPage, sortBy). Every caller must wire that event — server-side lists through `useDataTable` (rows / page / sidx / sord / search[value], `:fetch-all="dt.loadAll"` for exports; ProjectListView, SystemUserView…), in-memory lists through plugin-ui's `useClientTable(filteredRef, { defaultSort })` (`paged` / `total` / `onOptions`; SystemNodeView, ApiTokenView). Passing the full list with no listener leaves the pager and the sort inert.
- **Dialogs**: `LigojConfirmDialog` / `LjConfirmDialog` (same props / slots / events), `LjDialog` (title, optional `badge` = the edited entity identifier highlighted after the title, used by the user / group / company / delegate / project dialogs), `ApiVerifyDialog` (see "API explorer"). **Unsaved changes of an edit dialog**: it passes its form as `guard` and its Cancel calls the `close` the footer slot gives, or the default slot for a panel holding its own Cancel. Cancel discards the changes at once: the user chose to. Any other close request of a changed form (the close button, Esc, the scrim) shows the unsaved-changes confirmation, and so does leaving the page with the dialog open, unless the profile skips it; a parent-driven close, as after a save, never asks. A dialog whose `saved` event may make the parent leave the page closes first, waits a tick, then emits `saved`: the route guard is dropped only once the close is applied (ProjectEditDialog, the list opens the created project). The unchanged form is the one shown at each opening, after its content is mounted; a form read after the opening passes `guard-ready` false while loading (plugin automation, catalog configuration), and a panel handing its form up passes `guard-ready` once the form arrives (plugin-id group and company creation; their details pass a `null` guard). A dialog writing its own values guards only what the user changed: NodeEditDialog and SubscribeWizardView track the typed values against the ones their last load wrote (`copyValues` / `changedValues` in `utils/pluginParams.js`), so the cascade of selections, the automatic identifier prefix and the default values are no change, the mode of an edited node is one. UserEditDialog and DelegateEditDialog keep their own wiring, with the same rules. Dialogs on a plain `v-dialog` (plugin-prov editors, plugin-vm schedule, inbox message, bug report) are not guarded.
- **Inputs (mandatory)**: `LigojAutocomplete` / `LigojSelect` / `LigojCombobox` / `LigojTextField` / `LigojTextarea`. Never use the bare Vuetify widgets: the twins suppress the browser autofill overlay (`autocomplete="new-password"`, the only token current Chrome honors; a `name` unique per instance AND randomized per page load through `composables/antiAutofill.js`, since browsers key their typed-value history on the field name), add the password-manager opt-outs and honor reduce-motion. A `LigojTextField type="password"` keeping the default `autocomplete` is rendered as a masked text input (`.lj-masked`, `-webkit-text-security: disc`, no spellcheck, copy and cut blocked; a real password input only where the masking is unsupported): any `type="password"` input makes the form a credential form, where browsers offer their saved logins on the previous field and suggest a password whatever the tokens. A password field that wants the password manager (login prompt, password change) passes its own `autocomplete` (`current-password` / `new-password`) and stays a password input. The only exception is the login pages' credential inputs (`username` / `current-password`) and the MFA `one-time-code` input.
- **Nodes**: `NodeIcon` / `nodeIcon` (priority `uiClasses` → wrench for short ids → PNG; when both SVG and PNG 404 an inline "?" placeholder, `MISSING_NODE_ICON`, named by its `alt` and explained by a `v-tooltip` + `LjTip`, never a native title; the SVG → PNG → placeholder steps are the state of the inner `ToolIcon` component, not DOM patches; no request at all when `isToolAvailable(node)` is false, i.e. the node has `enabled: false` or its tool is absent from the session `plugins`, which also applies to the SVG colour lookup of `resolveToolColor`), `NodeModeChip`, `nodeType`, `isInstance`, `nodePluginId` (`service:prov:aws` → `'prov'`).
- **Plugin plumbing**: `pluginRegistry` / `callFeature` (throws on a missing plugin; prefer `pluginRegistry.get(id)?.feature?.(...)` for graceful degradation), `loadPlugin` / `pluginIdFromKey`, `pluginIncompatibility` / `pluginIncompatibilities` / `describeMissing`, `toolPluginId` / `delegateFeature`, `PluginFeatures`, `renderServiceLink` / `renderDetailsChip`.
- **MFA devices**: `deviceKind` / `deviceIcon` / `deviceTransports` (`utils/mfaDevice.js`) — a passkey's kind from the `transports` + `attachment` the API returns per device (security key: usb/nfc/ble/smart-card or cross-platform; built-in: internal or platform; phone: hybrid), the `model` from the AAGUID (bootstrap `AaguidRegistry`, `META-INF/mfa-aaguid.properties`) shown in the profile meta line; needs a bootstrap with the extended `MfaDeviceVo`. The profile's Authentication card shows one summary row (count, default device, `defaultDevice()`) with a Manage link opening the "Multi-factor devices" `LjDialog` (rows, star / delete actions, hint, Add in the footer stacking the registration dialog). **User identity**: `visualIdName` / `resolveVisualId` / `userVisualId` / `userFullName` / `userLabel` (`utils/visualId.js`) — the ONE rule for `service:id:visual-id-name` (login by default, `mail`, a plain attribute or `customAttributes.<x>`, login fallback); the auth store's top-right fallback and plugin-id's `visualIdValue` delegate to it, plugin-ui renders every user through it (project team leader pill of the list and chip of the project page, both with the details tooltip `TeamLeaderTooltip`: name, identifier, login when it differs, mails, company, one chip per group, custom attributes, only the known ones; project dialog candidates `visual — Full Name` with the login as value, project header, subscription status, audit trail). **Tool colour**: `svgBrandColor` / `fallbackToolColor` / `resolveToolColor` / `toolIconBase` (`utils/toolBrand.js`) — the brand colour read once from the tool's SVG icon (most saturated mid-lightness fill/stroke/stop colour, neutrals ignored), else a known-brand table then a palette hash; plugin-ui wraps it in the reactive `toolColor(node, name)` (`src/toolColor.js`) used by the plugin manager tile (brand-filled 36px square, 36px icon) and the home / project subscription glyphs. No per-view colour tables anymore.
- **Chrome**: `LjPageHeader`, `LjButton`, `LjSearch`, `LjSegmented`, `LjStatus`, `LjAvailabilityField`, `LigojIcon` (compact-mode aware `v-icon`), `LjTip` (rich tooltip content, see "Vuetify"; also registered globally, so a plugin template writes `<LjTip>` without importing it and still loads on a host without it).
- **Vuetify primitives** re-exported for render functions: `VBtn`, `VChip`, `VIcon`, `VTooltip`, `VListItem`, `VDivider` (build VNodes with `h(VBtn, …)` instead of bundling a second Vuetify).
- `APP_BASE`: the host's `BASE_URL`. A plugin's own `import.meta.env.BASE_URL` is `/`, so always use `APP_BASE` for absolute URLs (`fetch`, `<img src>`).

## 5. Translations

Keys live with the plugin (no host churn, version-locked with the views) and are **flat**: the host vue-i18n uses `messageResolver: (obj, path) => obj?.[path]`, no dot or colon traversal, which is what makes `t('service:id:ldap:base-dn')` work.

```js
// ui/src/i18n/en.js
export default { '<id>.title': 'My Feature', '<id>.foo.deleteConfirm': 'Delete {name}?' }
```

Use `const { t } = useI18nStore()`. Keep table `headers` as `computed(() => [...])` so they follow the locale. The host keeps only generic keys (`common.*`, `nav.*`, `dashboard.*`, `error.*`, `profile.*`, `subscription.*`, ...); `common.edit / view / delete` are host keys.

## 6. Parameter form conventions

The parameter dialogs auto-render the form of any node from `/rest/node/<tool-id>/parameter/<MODE>`.

**Wire shape (`ParameterVo`)**: `{ id, type, mandatory, secured, defaultValue, min, max, values, availableForExternal, externalPrefix }`. `type` is UPPERCASE (`TEXT`, `BOOL`, `SELECT`, `MULTIPLE`, `INTEGER`, `DATE`, `TAGS`), always compare through `typeKind(p)`. No `name`, `description` or `pattern` on the wire: labels and hints come from i18n, the masked input is driven by `secured`. A creation form (`ParameterForm`'s `creation` prop: a new node, a subscription) shows in clear a secured address or account, whose last id segment is `url`, `user` or `dn`, alone or after a dash (`jdbc-url`, `user-dn`): typed, pasted and copied as text (`isSecuredIdentifier`). Editing a node keeps every secured value masked, a replacement too. `depends` no longer exists: the endpoint returns parameters id-ascending, the dialogs sort by display name and apply the plugin layout.

**i18n contract**: two keys per parameter, `'<parameter-id>'` (label) and `'<parameter-id>-description'` (optional hint shown under the field). Helpers: `paramLabel(p) = t(p.id) ?? p.id` (a missing key shows the raw id), `paramHint(p)`, `tOrNull(key)` (vue-i18n echoes a missing key back, `tOrNull` turns that into `null`). Inherited parameters (`service:id:group` on an LDAP subscription) resolve through the unified store: each owning plugin ships its own keys, a tool ships only the keys of the parameters its CSV declares.

**Custom fields (`parameterField`)**: both dialogs call `resolveParameterField(nodeId, ctx)` (`plugin-ui/ui/src/utils/pluginParams.js`), tool plugin first then parent, with `ctx = { parameter, mode ('link'|'create'), isNode, formValues, nodeId, instanceNodeId }`. Return a component (mounted with `v-model`, `:parameter`, `:form-values`, `:mode`, `:is-node`, `:node-id`, `:instance-node-id`) or `null` for the default input. The shared identity fields (`service:id:parent-group` autocomplete, `service:id:group` composite editor with live `exists` check) live in plugin-id `ui/src/fields/` and are exported on `service.parameterFields`; tools (ldap, cognito) resolve that map at call time with `pluginRegistry.get('id')?.service?.parameterFields` because a tool cannot import a sibling bundle (`requires: ['id']` guarantees the parent is registered; tests must register it first).

**Remote search fields**: a parameter picked among the items of the selected instance (a Confluence space, a repository, a VM, a SonarQube project...) uses the host `remoteSearchField({ path, toValue?, toSubtitle?, query?, allowNew?, placeholder? })`, created once at module level (a new component on each `parameterField` call remounts the input). The returned component renders `LjRemoteSearchField`: it requests `<path>/<instanceNodeId>/<criteria>` after a 300 ms pause in the typing (nothing for an empty criteria, latest response wins), lists `name` with the stored value below (`toValue`, default `item.id`), appends the form values of the `query` parameter ids as query parameters (vm-aws sends its region), and switches to a combobox accepting a typed value with `allowNew` (scm-git, scm-github). Label, `-description` hint and required rule follow the default inputs. A dependent input stays a plugin field, e.g. plugin-security-fortify `FortifyVersionField` reloading the versions of the picked project.

**Ordering and groups (`parameterLayout`)**: resolved like `parameterField`, returns `[{ label?, parameters: [id | glob] }]`. Groups render first in declared order; an exact id keeps its position, a glob (`service:id:ldap:groups-*`, only `*` is special) pulls every unused matching parameter in display-name order; a parameter belongs to one group (first match), unmatched ids are skipped silently (a node-only parameter simply vanishes from a subscription form), everything else trails in an unlabeled group. `label` is an i18n key with literal fallback. A parent can order a whole family from `ctx.nodeId` (`plugin-registry` orders `url, user, password, secret, token` for every tool); a tool answering `[]` in node context lets the parent layout apply.

**Displayed values (`parameterSummary`)**: resolved like `parameterField` (`resolveParameterSummary`, an instance id resolves to its tool), `ctx = { parameter, value }`, returns a short text or null. The `SubscriptionStatus` tooltip shows it instead of the stored value, and recomputes when a tool bundle registers; without one, a value is put on one line and cut at 60 characters, secrets stay masked. `plugin-registry-nexus` summarizes its role mapping and settings JSON by their keys (`3 roles: admin, dev, test`, the first three names then `+N`), `plugin-build-jenkins` its folder definition by what it creates (`3 folders · 3 roles · 3 credentials`), with i18n plural forms (`No role | {count} role: {names} | {count} roles: {names}`, the count passed as third `t` argument).

**Lazy bundle**: `ensureToolPluginLoaded(nodeId)` runs at parameter-fetch time and is awaited before `parameters.value` is assigned, because `resolveParameterField` / `resolveParameterLayout` read the registry synchronously on first paint (labels re-render when a late bundle merges, component and layout resolution do not).

## 7. Routing

Routes are added by `install({ router })` with kebab-case names (`<id>-foo`). The catch-all `/:pathMatch(.*)*` falls back to `PluginView`. Detail views are dialogs opened from the list (`UserEditDialog`), not routes, to keep the table state.

## 8. Styles

`<style scoped>` for view-local rules; unscoped `<style>` only for Vuetify teleported DOM (dialog overlays, table cells), namespaced by a unique root class. Scoped CSS applies to the ROOT element of a child component too, so a shared child needs a unique root class (`SubscriptionGroupCard` uses `.subcard`, not `.card`).

## 8b. Data tables and list-view conventions

- **Icon-only headers**: a `#header.<key>` slot rendering an icon + a `v-tooltip` with `column.title`; keep `title` populated so CSV export carries a real column name. Sortable variant uses `getSortIcon` / `toggleSort` from the slot.
- **Row actions**: icon-only `<v-btn icon size="small" variant="text">` with a nested `v-tooltip` (`common.edit`, `common.view`, `common.delete`).
- **Data columns** get a leading header icon; **identifier cells** are icon + `<code>`; **boolean cells** use `mdi-check-circle` (`success`) / `mdi-minus-circle-outline` (`grey-lighten-1`), never `color="disabled"` (not a Vuetify color); **status cells** are a colored icon inside a tooltip.
- The shared `statusHeader({ tooltip, key?, sortable?, exportValue? })` helper (`plugin-ui/ui/src/useUiHelpers.js`) defines the first, icon-only, fixed-width status column used by SystemNodeView, the subscriptions list and SystemPluginView.

## 9. Building and testing

```bash
cd plugin-<id>/ui
npm install && npm run build   # → ../src/main/resources/.../webjars/<id>/vue/
npm run lint && npm test       # eslint + vitest run
```

Integration: run the host dev server (`app-ui/src/main/webapp`, `npm run dev`), which proxies `/ligoj/main/<id>/vue/*` to the backend serving the bundle from the plugin's `target/classes` (copy `index.js` and `index.css` there after a build).

**Plugin-local vitest** (template: `plugin-id-ldap/ui/`): devDependencies `@vue/test-utils`, `jsdom`, `pinia`, `vitest`; in `vite.config.js` add `resolve.alias` `'@ligoj/host' → <host>/src/host.js` and `'@' → <host>/src` (host-side imports only), `resolve.dedupe: ['vue', 'pinia', 'vue-router', 'vuetify']` (CRITICAL: otherwise the test's `setActivePinia` never reaches the stores resolved through `@ligoj/host`), and a `test` block (`environment: 'jsdom'`, `globals`, `setupFiles: ['src/__tests__/setup.js']`, `css: false`, `server.deps.inline: ['vuetify']`). `setup.js` stubs `fetch` and `localStorage` and polyfills `ResizeObserver`, `IntersectionObserver`, `visualViewport` so Vuetify overlays mount under jsdom. Sibling plugins are imported by relative path (`../../../../plugin-id/ui/src/index.js`). Any test calling `install()` needs `setActivePinia(createPinia())` first.

**View-level tests**: activate Pinia, seed the plugin i18n with `useI18nStore().merge(en, 'en')`, mount with `global.plugins = [createVuetify({ components, directives }), router]`, assign `globalThis.fetch = vi.fn(...)` before mounting (`vi.spyOn` does not replace the setup stub reliably). A `v-expand-transition` stub must render its slot or the content disappears.

# Extension points

## Subscription row delegation (`PluginFeatures`)

`<PluginFeatures :subscription="row" action="renderFeatures|renderDetailsKey|renderDetailsFeatures" />` resolves the **service-level** plugin from the node id (`nodePluginId`), lazy-loads it, calls `plugin.feature(action, subscription)` and mounts the returned VNodes (single, array or `null`). Actions: `renderFeatures` (action icons next to the unsubscribe button; the row dots open plugin-ui `UnsubscribeMenu`, on the project page and the home page; unsubscribing opens an `LjConfirmDialog` with, for CREATE-mode subscriptions whose tool plugin is installed, the opt-in "also delete remote data" checkbox sent as `DELETE rest/subscription/{id}?deleteRemoteData=true`; the tool plugin is the node id cut to `service:<service>:<tool>`, read in the session `applicationSettings.plugins`, unknown counting as installed; without it the dialog says only the subscription is removed, and that the removal fails when the plugin left data linked to it; the home page has no mode in its light subscriptions, so no remote-data option there; the dialog recalls the subscription as the list shows it: the tool glyph, name and service, the instance, the plugin's `renderDetailsKey` and the `#id`; `SubscriptionGroupCard` shows the dots only when its `cog` prop is true), `renderDetailsKey` (stable resource chips), `renderDetailsFeatures` (live chips: counts, quotas). A plugin without the action throws from its dispatcher and the host swallows that error; real errors surface in `console.warn`. `subscription.data / status / parameters` only exist after the `POST rest/subscription/status/refresh?id=…` round-trip (ProjectDetail runs it once upfront, Home lazily per visible row).

**Project deletion** (plugin-ui `ProjectDeleteDialog`, opened from the project list): the dialog loads `rest/project/{id}` when it opens, since the list rows carry no subscription mode, and shows two counters: the subscriptions removed with the project, and the CREATE-mode ones. The same opt-in "also delete remote data" checkbox is offered only when at least one CREATE-mode subscription has its tool plugin installed, and is sent as `DELETE rest/project/{id}?deleteRemoteData=true`; the API forwards it to each cascaded subscription deletion and ignores it for LINK ones. A warning line counts the created subscriptions whose tool plugin is missing.

Use the host builders instead of hand-rolled VNodes:

```js
import { renderServiceLink, renderDetailsChip, useI18nStore } from '@ligoj/host'
renderFeatures(subscription) {
  const { t } = useI18nStore()
  return [renderServiceLink({ icon: 'mdi-home', href: subscription.parameters['…:url'], title: t('…') })] // also { to }, { onClick }, { disabled }, { download }, { color }
},
renderDetailsKey(subscription) {
  const count = subscription?.data?.members
  return count == null ? null : renderDetailsChip({ icon: 'mdi-account-multiple', text: count, title: t('…'), color: 'primary' }) // also { size }, { variant }
}
```

**Tooltips are implicit**: set a plain `title:` on any returned VNode; `PluginFeatures.promoteTitleToTooltip` (`src/utils/promoteTitleToTooltip.js`) upgrades every `title:` into a themed `v-tooltip`, recursing into plain-element array children (component children are slot functions and are left alone) and rendering it through `LjTip`: the first line is the bold title, the next `"\n"` lines the description (`title: 'Refresh\nReload the data shown on this page.'`). Never import `VTooltip` for delegated output; explicit `<v-tooltip>` is only for a plugin's own SFC templates. A delegated VNode may be a plugin SFC holding state, such as `plugin-qa-sonarqube`'s `SonarOtherProjects` (the "+N projects" chip opening an `LjDialog`): it owns its `VTooltip` through `model-value` and closes it on click, since a promoted tooltip stays over the dialog until the pointer moves, and its table draws each project's metrics and dashboard link with `<PluginFeatures action="renderDetailsFeatures">` and `<PluginFeatures action="renderFeatures">` on a synthetic LINK-like subscription (`{ id, node, parameters: { url, project }, data: { project } }`, branches emptied), so a project looks exactly as in a row.

Parent-to-tool delegation: see the tool-level variant above (`toolPluginId` / `delegateFeature`).

## Sidebar global tools (`renderGlobal`)

`session.userSettings.globalTools` is a list of `{ node: <full NodeVo>, parameters }` produced by `ISessionSettingsProvider#decorate`. `GlobalToolsList` (host) derives the tool plugin from the first three segments (`pluginIdFromKey('service:km:confluence')` → `km-confluence`), lazy-loads it and calls `renderGlobal({ node, parameters })`, which returns a `VListItem` VNode (or an array, or `null`), e.g. `h(VListItem, { prependIcon, href: \`${APP_BASE}rest/${parameters.query}\`, target: '_blank', rel: 'noopener noreferrer', title: node?.name || node?.id })`. The host mounts them in a compact nav list above the About row; a missing plugin or feature renders nothing.

## Sidebar menu contribution (`renderNav`)

Declarative data, not VNodes, so the host can position, merge, localize and auth-filter. plugin-id contributes the whole **Identity** menu; plugin-prov inserts its admin pages into **Administration**. `renderNav()` returns one contribution or an array:

```js
// a top-level menu
{ id: 'identity', labelKey: 'nav.identity', icon: 'mdi-account-group', match: '/id', before: 'nav.projects',
  children: [{ id: 'id-users', labelKey: 'nav.users', icon: 'mdi-account', route: '/id/user', match: '/id/user', auth: 'id/user' }] }
// an insert into an existing menu
{ menu: 'nav.system', children: [
  { id: 'prov-catalog', label: t('catalog.title'), icon: 'mdi-database-search', route: '/prov/catalog', divider: 'Provisioning' },
  { id: 'prov-currency', label: t('currency.title'), icon: 'mdi-cash-multiple', route: '/prov/currency' } ] }
```

Fields: `id` (stable key, anchor and open-state key), `labelKey` (host i18n key, re-localizes reactively) or `label` (already localized), `icon`, `route` / `match` (`match` keeps the entry active on a subtree), `auth` (UI authorization path, default = route without leading `/`; the entry is dropped when denied, admins bypass), `divider` (`string` = labeled separator before the entry, `true` = plain), `before` / `after` (anchor on a sibling's `id`, `labelKey`, `route` or `match`; `before` wins; unresolved anchors append in contribution order). A `{ menu }` insert splices into the target's children; a top-level contribution matching an existing menu augments it instead of duplicating it.

Host plumbing: `src/plugins/nav.js` `mergeNav(baseNav, contributions)` (pure, two passes, unit-tested), `App.vue` `BASE_NAV` = Home / Projects / Administration, `pluginNav` computed reads `registry.version` and `i18n.locale` so late bundles and locale switches re-run the merge. The `nav.*` keys are host vocabulary a plugin may reference through `labelKey`. The older VNode-based `renderAdmin` (Administration-only) is still adapted into a `{ menu: 'nav.system' }` insert but is deprecated; `AdminNavExtras.vue` is unmounted dead code.

## Edit dialogs (`editExtension`)

Resolved by `useEditExtensions(target, defaultApiPath, contextSupplier)` (registry-driven, reactive to lazy loads). A contribution `{ component?, footer?, apiPath?, beforeSave? }`:

- `component` renders below the built-in form with props `{ mode: 'create'|'edit', form, context }`; `form` is the live model, extra keys written into it ride along in the save payload (dialogs reset `form` on every open, so write on mount).
- `footer` renders in the action bar (typically an `LjButton`), same props.
- `apiPath` replaces the REST resource of the save (first contributor wins).
- `beforeSave(payload, ctx)` receives the payload about to be sent (the whole `form` spread, including the extension's keys) and returns the body (sync or async; nothing keeps the input, `false` aborts silently). Hooks chain in registration order. The payload CAN be reshaped, but the target must accept it: the standard APIs reject unknown properties with a 400 `Mapping` error, so extra data goes either into known fields or to the plugin's own endpoint through `apiPath`.

Opt out with `null` (or no feature). Targets: `project` (plugin-ui `ProjectEditDialog`, `rest/project`, ctx `project`), `user` (`rest/service/id/user`, `userId`), `delegate` (`rest/security/delegate`, `delegateId`), `container-scope` (`rest/service/id/container-scope`, `scope`, `type`), `company` (`rest/service/id/company`, `companyId`), `group` (`rest/service/id/group`, `groupId`). Every dialog spreads `form` into its payload, dialog-specific transforms applied after; unit coverage in host `src/__tests__/composables/useEditExtensions.test.js`. Reminder: `useApi` returns `null` on a rejected save, the dialog still closes.

## Toolbar (`actionExtension`)

Resolved by `useActionExtensions(target, contextSupplier)`; a contribution `{ action: Component }` mounted after the built-in toolbar actions with a single `context` prop (`{ target, ...viewContext }`). `LjPageHeader` mounts them itself (`actions-target` + `actions-context`); bespoke toolbars call the composable and render `actions` with `<component :is>`. Match the chrome of the target (`LjButton variant="ghost"` in page headers, icon `v-btn` + tooltip in the quote tools strip). Targets: `user`, `group`, `company`, `delegate` (`selected`, `reload()`), `project` (`reload()`), `prov-quote` (`subscriptionId`, `config`, `meta`, `providerNode`, `reload()`). plugin-cartography is the real-world consumer: a `prov-quote` button opening a fullscreen force-directed map of the quote resources (Chart.js bundled in the plugin, pure graph derivation in `ui/src/graph.js`, advanced filtering, table report, JSON export). Tests: host `useActionExtensions.test.js`, `LjPageHeader.test.js`.

## App-bar items

`app.registerNavbarItem(Component)` renders visible compact chrome in the app bar (right-side stack, before the demo chip); `app.registerHeaderItem(Component)` only keeps a root-mounted component alive (dialogs). plugin-ui contributes `PluginUpdatesIndicator` (administrators, when the last check found newer plug-in versions: `mdi-update` picto, count badge, tooltip listing them, opens the plug-in manager). Session warnings: a backend `ISessionSettingsProvider` adds `{code, parameters, link?}` entries to `userSettings.warnings`; the host `SessionWarningChips` shows one warning chip each, just before the user button (label `warning.<code>.label`, else `common.warning`; tooltip `warning.<code>` with the parameters, same formatter `utils/codedWarning.js` as the `X-Ligoj-Warning` toasts), a click opens the warning's optional `link` (an application path, `codedWarningLink()`), else `#/system/configuration`; the client-side `plugin-incompatible` chip links to `/system/plugin`. plugin-iam-node uses it for administrators when no usable primary node is set (`iam-node-no-primary`, `iam-node-primary-not-found`): the empty IAM then accepts any credentials. plugin-core's `CredentialExpiryPolicy` adds `node-credential-expired` / `node-credential-expiring` (link `/system/node`) for the administrators, from the node credential expiry and the `ligoj.node.credential-expiry.warning-days` threshold (default 14).

# Host and plugin-ui features

## Subscription wizard and node editor

`SubscribeWizardView` (mode `subscribe`, dialog in `ProjectDetailView`: Service → Tool → existing Instance → Mode → Params, `POST rest/subscription`; it never creates an instance, that belongs to `NodeEditDialog` in Administration) and `NodeEditDialog` (`create-node`: Service → Tool → new instance form + Mode + Params, `POST rest/node`, the offered modes being the ones the tool's parameters support among the ones the tool node's stored mode accepts, `instanceModes()`: a `CREATE` tool offers `create` only, and a warning shows only when the stored mode accepts none of them; `edit-node`: read-only chain + name + params, `PUT rest/node`; the mode stays a `NodeModeChip`, except a `link` or `create` node under an `all` parent, which may widen to `all`: `modeTransitions()` in `utils/subscriptionModes.js`, enforced by `NodeResource#checkModeTransition` (plugin-core 5.0.5, rule `invalid-mode-transition`), any other change would break the subscriptions created on the node; the switch reloads `parameter-value/{mode}`, the typed values kept) share one parameter-form core: the `components/ParameterForm.vue` renderer (groups, custom plugin fields, default input per type, labels and hints; it never mutates the values, it emits `update`) over `utils/pluginParams.js` and `utils/parameterGroups.js`. A stored secured value comes back redacted (`text: "-secured-"`, `isRedacted(p, text)`): `edit-node` binds it as the `UNTOUCHED` symbol and passes its id in `ParameterForm`'s `stored` prop, which shows a read-only "stored value, hidden" field with a replace pencil, then the normal input with a "keep the stored value" undo (an optional one left empty is removed). A node in mode `all` lists the parameters of every mode (plugin-core 5.0.5: the `ALL` mode of a node matches any parameter mode, `ParameterVo.mode` tells each one's): `nodeModeParameters()` makes the ones of a single mode optional there, a subscription of that mode still asks them when the node leaves them empty. `buildParamWire` sends `UNTOUCHED` as `{ parameter, untouched: true }`, which the API keeps: the redaction marker must never be sent back, it would be stored as the new secret. A text parameter whose `ParameterVo.externalPrefix` is set (plugin-core 5.0.7: OpenBao configured, a `TEXT` parameter not refusing it, the allowed path prefix for this node) gets a vertical dots menu in the default text input, `components/ParameterSourceMenu.vue`, choosing the source of its value: typed, or read from OpenBao. Each item has its icon, a `v-tooltip` explaining the expected value (formats, prefix, the default field = last id segment, the delay of a change: `applicationSettings.data['external-secret-ttl']`, the seconds of the API cache `cache.parameter-secrets.ttl`, 5 minutes by default, `-1` never, published by plugin-core 5.0.8 `ExternalSecretFeature`, 5 minutes with an older API), and the current one is highlighted with a check. These tooltips use `components/RichTip.vue`: an optional bold title, one line per `\n` of the i18n message, `• ` lines as list items, backtick-quoted parts as `<code>` sample values, rendered as text, never HTML. Switching to OpenBao prefills the reference with the prefix. Its form value becomes `externalValue(text)`, `{ external: 'master', text }`, a reference `path` or `path#field` read from OpenBao when a plugin needs it, shown in clear with a small shield icon carrying its own `v-tooltip`, the helper text staying the parameter's own; a reference keeps the menu even without prefix, so it can always be typed again; `buildParamWire` sends `{ parameter, external, text }`, `isEmptyValue` looks at its text. The edit endpoint returns a stored reference as is with `external: 'master'`, never redacted: `edit-node` loads it as `externalValue(text)`. Plugin custom fields get no menu. The API refuses an invalid reference with the rules `external-type`, `not-available-for-external`, `external-not-configured`, `external-scope` (host `error.rule.*`), and an unreadable secret with the business errors `external-scope`, `external-read` (host `error.*`); the connection test returns them as `errors` of the parameter, `external-read` with the rule parameter `cause`. For an instance, `NodeEditDialog` offers "Test connection" (`POST rest/node/status/check`, the save payload, gated by `CHECK_API` and offered only when the session's `applicationSettings.data['node-connection-check']` says the API has it): the API applies the checks of a save, merges the form with the stored values (untouched secrets kept, the values no longer sent dropped), calls `ToolPlugin#checkConnection` (a plug-in implementing neither it nor `checkStatus(Map)` is answered `node-check-unsupported`, a neutral "cannot test before saving" line, never a false success), persists nothing and answers `{ up, errors, message }` without any value. The button needs a form a save would accept (`ready`, a full new id, `!idTaken`); only a 200 gives a verdict (other answers are reported as for a save), an answer arriving after a change of the form is dropped (run counter); the verdict is a toast of the node (`errorStore.success` / `info` / an error `push` titled "Connection failed with these values", its reasons from `errorStore.ruleMessage` / `codeMessage` joined with ` · ` since a toast keeps no line break), never a line in the form, which a long form such as LDAP would show below its visible part. LDAP checks with its own connect / read timeouts (5 s / 20 s). Both dialogs are 1040 px wide with their three first steps on one row. The parent field of `NodeEditionVo` is `node`, not `refined` (no `setRefined`, Jackson drops it). `NodeEditDialog` also edits the instance's credential expiry: a `LigojTextField type="date"` sent as `NodeEditionVo.credentialExpiry` (the day's 00:00 UTC, `null` removes it, an absent field keeps the stored date), replaced by a read-only line when `credentialExpirySource` is `detected` (the tool plug-in's `ToolPlugin#getCredentialExpiry` wins; when it stops telling, the date becomes manual again). Both only when the session's `applicationSettings.data['credential-expiry']` says the API stores it: an older API refuses the unknown field. The SPI uses JDK types only (`Instant`, `Instant.MAX` = never, `null` = unknown), so the GitHub / GitLab plug-ins declare it without `@Override`, build on API 5.0.4 and override it on 5.0.5; GitLab reads a 401/403/404 of `personal_access_tokens/self` as unknown, without an error log; GitHub reads a missing expiry header as "never" except on GitHub Enterprise Server (`X-GitHub-Enterprise-Version`), where it is unknown. `SystemNodeView` shows `CredentialExpiryChip` in the name cell from `NodeVo.credentialExpiryLevel` (`warning` / `expired`, computed by the API threshold); dates display in UTC. Its Version column shows the version an instance runs, `NodeVo.version`, and on a tool row its latest released version, `NodeVo.lastVersion`, else a dash; an instance older than `refined.lastVersion` gets a warning flag "Version x is available" (`utils/versions.js` `isOutdated`: first dotted numbers only, never flagged when not comparable). plugin-core 5.0.6: the status check of an UP node stores `ToolPlugin#getVersion` in `Node.version`, and reads `ToolPlugin#getLastVersion` into the tool node's `Node.lastVersion`, once per tool for a run over the instances, or for the tool of a refreshed node; both trimmed and cut at 255 characters, an unknown or failed read keeps the last one. The plug-ins compare release numbers, not text: `VersionUtils` takes the highest dotted release of the last year of an Atlassian project (Jira, SonarQube), Jenkins the highest of its LTS index. They fill at the next hourly check or a refresh. The node update queries are `@Transactional`: the scheduled check runs without a transaction, where an update query fails.

## Shared subscriptions display (`SubscriptionsPanel`)

Used by `ProjectDetailView` and `HomeView` (plugin-ui `components/`):

- `SubscriptionsPanel.vue`: toolbar (cards / list toggle, optional search, collapse-all) over a grid of `SubscriptionGroupCard` or a flat `LjDataTable`. Props `groups`, `defaultView`, `searchable`, `collapsible`, `loading`, `cog`, `status`; emits `rowmenu`, `row-appear`, `refresh-status`; slots `#toolbar`, `#empty`. `status` (`{ subStats, nodeStats, refreshing, hint?, readonly? }`) puts the `NodeStatusBadge` of the whole list in the header of the list's status column, instead of the heart icon; its click comes back as `refresh-status` (true on Shift+click).
- `SubscriptionGroupCard.vue`: one tool group (root class `.subcard`), controlled collapse, per-tool search: a magnify button expands an `LjSearch` (Escape closes and clears) filtering rows case-insensitively on name, pills, the node chain (instance / tool / service names and ids) and every non-secured parameter value (`utils/subscriptionSearch.js`, secured = id looks like a secret); the badge shows `matching/total`.
- `SubscriptionStatus.vue`: the status dot used everywhere a node or subscription status is shown, accepting a full `subscription` or a bare `node` (+ `status`). Its tooltip gathers service / tool / instance from the node chain, status, mode, `enabled`, audit and parameters (secrets masked), plus the floating `#<id>` badge. `enabled === false` renders black regardless of status; service / tool / feature nodes show no dot unless disabled. Click re-checks live (`POST rest/node/status/refresh/{id}` for a node, `POST rest/subscription/status/{id}/refresh` for a subscription), the dot blinks while in flight, the result is shallow-merged. `readonly` shows the status only, for a dot inside another control: no refresh, no refresh hint, and the click goes on to the control. The subscribe wizard uses it on its instance select, whose instances load with `status=true`.
- Group model: `{ key, name, kind, color, icon: () => h(NodeIcon, { node }), health, rows: [{ name, status: 'ok|warn|err|idle', pills, cost?, sub }] }`; `pills` is empty for real subscriptions.
- `NodeStatusBadge.vue`: the aggregated status dot of a home tool card, also used in the project views. Counts `subStats` / `nodeStats` (`{ total, up, down, unknown }`, built by `utils/projectStatus.js` `statusCounts` and `nodeStatusValues`), a tooltip with one bar and one row per state of each section; a click emits `refresh` (true on Shift+click). An optional `projectStats` adds a first "Projects" section. `hint` replaces the default click hint ("Click: instances · Shift+click: subscriptions"), `readonly` shows the status only. **ProjectDetailView** passes its subscriptions' statuses and those of their instances (own value of each node of `GET rest/node/status`): click refreshes the instances (`POST rest/node/status/refresh/{id}`), Shift+click the subscriptions; without the instance refresh right any click refreshes the subscriptions ("Click: subscriptions"), without any refresh right it is read-only. **ProjectListView** shows one badge per project in a first status column, from the last known statuses (`GET rest/subscription/status/{project}`, loaded with the page, no tool call, none for a project without subscription or a demo project); its click refreshes the project's subscriptions then reloads them. The column header shows the badge of the whole page: its projects by health (UP when all their subscriptions are, DOWN with any DOWN one, else unknown) and the sum of their subscriptions; its click refreshes every project of the page; the heart icon comes back when the page has no project with subscriptions. **SystemNodeView** shows it in its status column header, over the instances the table lists (every page, after the filter; health as on the KPI cards, a disabled instance counting as DOWN) and their subscriptions (`rest/node/status/subscription`); its click refreshes every instance (`POST rest/node/status/refresh`, cascading to the subscriptions of an instance whose status changed), and the heart icon comes back when the table lists no instance. Each KPI card of that view filters the table, the Subscriptions card to the nodes having subscriptions ("With subscriptions" in the type menu).
- **ProjectDetailView** builds groups from `rest/project/:id` plus one upfront status refresh, default view `list`. **HomeView** builds them from `rest/subscription` (LIGHT model `{ nodes[], projects[], subscriptions[{ id, project, node: <id> }] }`): rebuild the instance → tool → service chain from `nodes[]` (`refined` = parent id); details are fetched lazily, each row emits `row-appear` (`directives/appear.js`, an IntersectionObserver firing once, immediately under jsdom; a `v-show` hidden row never fires) → batched, chunked `POST rest/subscription/status/refresh?id=…` → reactive `detailsById`.

## System views (plugin-ui)

- **Plugin manager** (`SystemPluginView`): the per-row menu (`RowActionsCog`, same pattern as the node view) holds the enable/disable action and the deletion; no dedicated "Enabled" column. The toggle (`pluginToggle.js`) calls `PUT rest/system/plugin/{artifact}/disable|enable`, which renames the jar (`*.jar.disabled`) so the plug-in class loader skips or loads it at the next restart, like install / uninstall (configuration kept; there is no persisted `enabled` on nodes, `PUT rest/node` rejects it). `LigojPluginVo` carries `disabled` and `loaded`; `pluginState()` derives active / disabled / disabling / enabling (restart required) / updating (a newer jar is staged in the plug-ins directory, shown as a cancellable chip) / pending / deleted, each with its tooltip. `LigojPluginVo.embedded` flags a plug-in loaded from the application WAR (nested location) without any jar in the plug-ins directory: an "Embedded" chip, no delete action and no toggle (the API refuses with `plugin-embedded`); dropping a newer jar in the directory overrides it at the next restart since the plug-ins class-loader is child-first for classes. Three KPI cards (`pluginStats.js`) with stacked multi-color bars and per-segment tooltips, no legend: plug-ins by type, active plug-ins, verified plug-ins. The **Automation** dialog (`PluginAutomationDialog`, `rest/system/plugin/schedule`, app-api `PluginScheduleResource` with its own scheduler) drives `ligoj.plugin.check` + `.check.cron` (scheduled version check, Spring cron edited with `@vue-js-cron/vuetify`, format `spring`, numeric weekdays), `ligoj.plugin.update` (automatic download, only while the check is enabled, guarded by the risks warning dialog) and `ligoj.plugin.maintenance` + `.maintenance.cron` (restart only when an update is staged). The check result (`ligoj.plugin.check.last/.updates`) is decorated into the session as `plugin-updates`; "Check versions" runs `POST …/schedule/check` and refreshes the session.
- **Version check** ("Check versions", `POST rest/system/plugin/schedule/check`): a success toast tells the newer versions found or up to date with the repository; a repository giving no version is a failed check, the business error `plugin-repository-unreadable` with the repository as `{0}`, the previous result and the last check time kept, the scheduled task recorded as failed.
- **System users** (`SystemUserView`, `GET rest/system/user/roles`): each account shows its assigned roles and, in a distinct chip with the granting group highlighted in its tooltip, its **federated roles**, the system roles named after one of the user's identity-provider groups (same rule as the login grant in `UserOrgResource#getGrantedAuthorities`: exact, upper- or lower-case name). They come from `SystemUserVo.federatedRoles`, filled by plugin-core `IamSystemUserDetailsProvider` from the IAM cache memberships; the edit dialog lists them read-only and "Verify" unions their authorizations.
- **Configuration** (`SystemConfigurationView`): the stored entries show their audit data (`createdBy` / `createdDate` / `lastModifiedBy` / `lastModifiedDate`, epoch milliseconds, `_system` for the application, shown as "System") in a sortable "Modified" column (the relative time only, CSV "date · user") whose `v-tooltip` holds `components/AuditRows.vue` (`dense`), the rows of the project `AuditDialog`, also shown in the edit dialog. `AuditRows` inherits its colors, so it reads on a dialog and on a tooltip. The formatting lives in `utils/auditFormat.js` (active locale, "now" under a minute, "—" when absent). Entries defined outside the database have no audit data ("—" with an explanation). Bootstrap `ConfigurationResource.findAll` (5.0.4) also copies the audit data of a stored entry shadowed by a property source, such as an entry saved with "Also set as system property".
- **Tasks** (`SystemTaskView`, `LjSegmented` tabs, deep link `?tab=scheduled`): long-task runners and the scheduled tasks from `GET rest/system/schedule` (app-api `ScheduledTaskResource`: Spring `@Scheduled` methods from the `ScheduledTaskHolder` beans with trigger, next and last execution and outcome, plus `ScheduledTaskProvider` contributions such as the plugin check and maintenance jobs).
- **Browser run-as** (`stores/runAs.js`, `RunAsChip` in the app bar, `RunAsDialog` opened by the "Run as" link of the profile permissions card, its tooltip the full label): an administrator acts as another user for a limited time. The dialog user field lists the first users of `rest/service/id/user` on opening, then searches from the first character after a 250 ms pause, the latest answer only, with `no-filter` (the server already filtered) and a "no user found" message. The app-ui `RunAsServlet` (`rest/security/run-as`: GET state or 204, POST JSON only, DELETE) asks the API (`RunAsResource`, `POST rest/system/security/run-as`: admin, policy, known user, audit) and keeps the grant in the HTTP session (`RunAs`); the API proxy then sends `SM_UNIVERSALID` = user and `x-api-via-user` = administrator, and adds `X-Ligoj-Run-As: <end>` to the answers. Client `x-api-via-user` / `x-api-local-roles` are dropped unless the request is an API key one. Policy (`GET rest/system/security/run-as`, `RunAsPolicy`): `ligoj.run-as.browser.max-minutes` (default 20, 0 disables, durations 5/10/20 up to the max plus the max) and `ligoj.run-as.restricted-methods` (any run-as request, refused by `RunAsRestrictionFilter` with 403 `run-as-restricted`, a warning toast naming the method). Start, stop, expiry and a change seen in another tab (header differing from the known run-as, observed through `onApiResponse`, then confirmed by the UI state: an answer without the header, such as a proxy error while the API is down, keeps an unchanged run-as) reload the application home, a session-storage notice becoming a toast (over rather than stopped within 2 s of the known end). Once its state is known, the store sends `X-Ligoj-Run-As-Expect` (end of the run-as the tab shows, or `none`) on every request: the proxy answers 409 `run-as-changed` to a stale tab instead of running its request as the other identity, the error store keeps silent and the observer reloads; the chip shows the countdown, red in the last minute (warning toast), its tooltip the administrator, end and restricted methods, closing it stops; `auth.isAllowedApi` refuses the restricted methods, hiding their actions; the app bar gets a warning underline.
- **Security score** (`SecurityScoreCard` on the Information page, `securityScore.js`): `GET rest/system/security/score?browser=<https|http-loopback|http>` (app-api `SecurityScoreResource`, admin `.*` only, computed per request), shown when `isAllowedApi` grants it, hidden on 404. 43 checks (`SecurityCheck` beans, each in its own read-only transaction, a failing one is `unknown`) in 5 categories; score = weighted average of pass/partial/fail, lowered to the smallest cap of a failing check (`cappedBy` banner); grades good ≥ 80, check ≥ 50, bad. Rows: failures first, a summary from `details` (else the status); a click or Enter opens an `LjDialog` (check code as `badge`) with the objective, the findings (status, summary, `X-Forwarded-Proto` note, weight, cap, items ≤ 20 and the rest count), why it matters, how to fix, and the link to the check section of `docs/security-score.md` on GitHub (`#<code>`; app-api `SecurityScoreDocTest` fails on a check without its section). UI facts (login mode, pre-auth principal and credentials, MFA switch, API URL class, cookie Secure/HttpOnly/SameSite, max sessions, login by API key, `prod` profile, request scheme, client class, debug logs, root) come from the app-ui proxy header `X-Ligoj-Ui-Facts`, built by `UiSecurityFacts` from the Spring environment, set on the score path only and stripped from every client request; without it the UI checks are `unknown`. Results never carry a secret value: counts and identifiers only.
- **Bench** (`SystemBenchView`, `benchTiming.js`): eight steps against `rest/system/bench/*` (API ping: one unmeasured warm-up then the fastest of 3; database ping ×100; INSERT/SELECT/SELECT */UPDATE/DELETE; download of random bytes, 4 MiB by default, no JSON `Accept` or the octet-stream endpoint answers 406), five diagnosis cards (user latency, bandwidth, UI → API hop, database per query, connection) with indicative verdicts ("measuring" while their step has not run yet), full page width, above per-step stacked layers (network, hop, API, connection, database) and a "Copy report". Network = browser Resource Timing (time marks fallback) − proxy time; hop = app-ui `Server-Timing: proxy;dur=` (bench paths only) − API time; API time from bootstrap `BenchResult` (`server` since bootstrap's `BenchTimingFilter`, a component Spring Boot maps first with no host code, timing only `/system/bench` paths, `database`/`connection`/`statements`/`connections` from a Hibernate `SessionEventListener`). Layers below the clock precision show 0 marked `*` (cards, tooltips, report); the report also lists failed steps and the notes. Older servers: missing steps 404 → "not available", no breakdown → one API block, notes say what is merged.
- **Actuator admin surface**: routes `/system/information/actuator/:endpoint` (`ActuatorView`, default `info`; `/system/actuator` and `/system/logs` redirect). Two actuators: the API one is reached through `${APP_BASE}manage/*` (proxied to app-api, HAL `_links` come back under the backend context so `toPath()` keeps the segment after `/manage/`), app-ui's own MUST use base path `/actuator` (`/ligoj/actuator/*`, dev proxy needed) because `/manage` is the proxy servlet. The view lists the HAL index with a renderer per endpoint (`components/actuator/registry.js` → `Act*.vue`, props `data`, `copy`, `fetch`, `post`), raw-JSON toggle, download, copy; templated endpoints are filtered out, `heapdump` is a download panel, write endpoints (`restart`, `refresh`, `pause`, `resume`, `shutdown`) get a submit panel with confirmation, `logfile` opens `LogPanel` (API and UI tabs, `Range: bytes=-262144` tail, full-log toggle, filter, wrap, auto-refresh, download; the UI tab is probed on mount). `ActLoggers` edits levels at runtime (`POST loggers/<name>`) and shows the `logging.level.<name>=<LEVEL>` line to persist.

## Displayed username and visual identifier

- **Read-only attributes** (plugin-id): `service:id:read-only-attributes`, a node parameter of the identity service (`firstName`, `lastName`, `company`, `department`, `localId`, `mail`, `customAttributes.<name>`), is forwarded by `UserOrgResource#decorate` in the session data; `plugin-id/ui/src/readOnlyAttributes.js` (`isReadOnly(name, isEdit)`) makes the matching `UserEditDialog` fields read-only in edit mode with the `user.readOnlyHint` hint, and `UserOrgResource#update` refuses a changed value with a `read-only` validation error on the attribute.

- `service:id:user-display` (plugin-id session decoration ships `userDetails` and this value raw through `UserOrgResource#getDisplayConfiguration`, because Spring's `Environment` would fail on the `${}` placeholders): the host resolves `auth.displayName` as `id` (default), `mail`, `mail-short`, any attribute including custom ones, or an expression mixing `${token}` placeholders with text. Whenever a mode or token cannot be resolved, the display falls back to the visual identifier; it never throws. The user button tooltip is the identity card (name, login, mails, custom attributes, roles).
- `service:id:visual-id-name` / `-label`: the attribute shown as the user identifier in tables (`id`, `firstName`, `lastName`, `mail`, `customAttributes.<x>`) with an optional static header label; resolved by plugin-id `ui/src/visualId.js` (always falling back to the login), used by `UserListView` and `GroupMembersPanel` first column, sorted on the `visual-id` key mapped server-side. The free-text user search (`search[value]`) is plugin-id `UserCriteria`, used by the LDAP, Cognito and SQL providers: login, names, first mail, company, groups and custom attribute values; called for every user of a lookup, it allocates nothing: loops, a scan for the first char of the criterion, then `String#regionMatches(ignoreCase)`. `GroupMembersPanel` fits its dialog: its emails and groups cells have no width of their own (`.cut`, width 0, min-width 100%) under percent headers, so they take the room left, cut their chips and show every value in a tooltip, the groups as chips (`getOrderedColumns()`, `CustomAttributeComparator` in LDAP). The user dialog titles its edit mode with the visual id and edits the provider's custom attributes: the names come from the `service:id:custom-attributes` session data (comma separated, decorated by `UserOrgResource` from `IUserRepository#getCustomAttributes`) merged with the attributes present on the loaded user, one text field each, sent back in `customAttributes` (blank = `null`, which removes the attribute).

## Demo mode

`useDemoMode()` → `{ enabled, stored, setEnabled }`: `stored` is the localStorage `ligoj-demo-mode` flag toggled from `ProfileView` (administrators only), `enabled` = stored AND `auth.isAdmin` (a visual decision, not a security measure). While enabled the app bar shows a "Demo" chip and plugin-ui blends demonstration content: demo tool groups on the dashboard, demo projects (`plugin-ui/ui/src/demo/demoData.js`), a `DemoProjectExtension` body + `DemoProjectAction` footer button in the project dialog (`editExtension` on `project`, overriding `apiPath` to the sink endpoint `rest/system/demo/project`, `DemoProjectResource`, which logs and drops the payload; the `beforeSave` hook turns typed `demoTags` into the `tags` list and opens `DemoSavePreviewDialog` with three panes: built by the dialog, added by the demo section, sent to the demo API), a `DemoProjectListAction` toolbar button (`actionExtension` on `project`) and a "Demo showcase" Administration entry (`DemoShowcaseView`, a gallery of the shared components).

## Deprecated plugin parameters

`Parameter.deprecated` (plugin-core, nullable, CSV column `deprecated` optional) reaches `ParameterVo.deprecated`. plugin-ui `NodeEditDialog` and `SubscribeWizardView` keep the field editable, add the `pfield--deprecated` style (warning left border, "Deprecated" chip) and show, as hint, the plugin's `<parameter id>-deprecated` i18n key when it exists (`deprecationNotice()` in `utils/pluginParams.js`), else `wizard.params.deprecatedNotice`. A flagged definition needs plugin-core ≥ 5.0.2 at runtime: the CSV importer rejects a column the entity does not have (no shipped plugin uses the column yet; plugin-id-ldap removed its superseded parameter instead).

## Multi-factor authentication

- **Bootstrap**: `SystemMfaDevice` (`S_MFA_DEVICE`, per-user unique name, encrypted `secret` of 4000 chars, `lastUsed`, `defaultDevice`), dependency-free `TotpHelper` (RFC 6238), `Cbor` and `WebAuthnHelper` (COSE ES256 / RS256, assertion signature check, attestation statement not verified). `MfaResource` at `rest/system/mfa`: `GET` (devices, `required`, `lastConnection`), `POST login` (records the authentication), `POST totp/setup` / `POST totp` (confirm with a first code), `POST passkey/setup` / `POST passkey` (single-use challenge kept 5 min, origin and rpId checks), `POST passkey/challenge` / `POST passkey/verify` (challenge, origin, rpId, user presence, signature, counter regression), `POST verify` (`{ code, device? }`, TOTP), `PUT {id}/default`, `DELETE {id}` (the oldest remaining device becomes default). Configuration `ligoj.mfa.rp-id` (site host, `localhost` by default, set in production and never changed), `ligoj.mfa.origins`, `ligoj.mfa.issuer`. Granted to `USER` by the app-api authorization seed (`^rest/system/mfa.*`, existing databases need the row added by hand).
- **app-ui** enforces the second factor after form and OIDC logins only (`security.mfa.enabled`, default true): `MfaAuthenticationSuccessHandler` flags the session `ligoj.mfa.pending` and sends the user to `mfa.html` (JSON `redirect` for the AJAX form, real redirect for OIDC), `MfaAuthorizationManager` denies everything but the MFA page, `/login/mfa(/passkey)?`, logout and assets while pending, `MfaVerifyFilter` verifies (5 attempts then the session is invalidated), `MfaAccessDeniedHandler` redirects pending sessions. `MfaClient` calls the API with the trusted user header (`SM_UNIVERSALID`) like the proxy; an API without the resource disables the step. API-token mode (`x-api-key` / `x-api-user` headers, `/login-by-api-key`) and pre-auth header mode never carry the session flag and are not subject to MFA.
- **Host**: `mfa.html` + `MfaApp.vue` (`GET /login/mfa` returns the devices, default preselected, 6-digit `one-time-code` input gating the verify button, "Use my passkey" through `GET /login/mfa/passkey` + `navigator.credentials.get`; `utils/webauthn.js` converts Base64url), `LoginApp` honors the `redirect` of the login payload, `composables/useMfa.js` drives the profile **Authentication** card (provider from the `iam-primary` session data, last authentication, add device as authenticator with QR code (`qrcode` package) or passkey through `navigator.credentials.create`, default badge and "use as default", remove). The Permissions card's UI / API lists are `LjSegmented` tabs.

## API explorer and verification

`#/api?op=<method>|<path>` (lowercase method + raw OpenAPI path, URL-encoded) opens the owning tag group and operation of `ApiHomeView`, scrolled and highlighted. `ApiVerifyDialog` (host; props `authorizations`, `admin`, `subject`) crosses every `rest/openapi.json` operation with a set of `{ method?, pattern }` authorizations, shows the allowed rate and tests a typed URL, in a 1200 px dialog whose description column takes the room left and is cut first, never the table scrolled, its full summary and description in a tooltip; used by the profile ("Verify" next to "Manage API keys", own session with admin bypass), the system Roles row action and the system Users row action (union of the roles).

**Table menus**: the row actions and the table tools open from `mdi-dots-vertical`, never a cog: host `LjDataTable` tools, `TableToolsMenu`, `RowActionsMenu`, plugin-ui `RowActionsCog`, the plugin-id list rows and the subscription rows.

**API permission gating**: hide buttons and menu entries behind `v-if="auth.isAllowedApi(path, method)"`, with the verb the action fires (edit = `PUT`, lock/isolate = `DELETE`, a configuration save = `POST`); sidebar entries carry `auth`. The row menu itself gets a `v-if` on the union of its actions, and the global `.lj-popmenu .sep` rule hides a separator left at an edge or doubled. An edit dialog opened by a row click stays viewable: only its Save (`isEdit ? 'PUT' : 'POST'`) and Delete buttons are gated (the container scope dialog switches to its read-only view). Tests seed `useAuthStore().session` and assert hidden with no permission, shown with only the action's own one. The subscription status refresh is a `POST`: the seeded USER role reads `^rest/subscription.*` with `GET` only, so `system-authorization.csv` grants it `POST ^rest/subscription/status/([0-9]+/)?refresh$`. The RBAC CSV is applied again at each upgrade and only adds the authorizations a role lacks (same type, pattern and method), so existing databases get the new row once.

# Decisions and gotchas

## Vite / rolldown

- `manualChunks` is rejected in Vite 8: use `build.rollupOptions.output.codeSplitting.groups` with `priority` + `minSize: 0`; Vue must outrank Vuetify or `vue.js` is never emitted and the import map breaks. `chunkFileNames` keeps stable names for `vue`, `router`, `pinia`, `vuetify`, `host`, which the `index.html` import map depends on. `chunkSizeWarningLimit` is 700 because of `vuetify.js`.

## Dev-server proxies

- Every `/ligoj/*` path the backend must see is proxied in `vite.config.js`. `changeOrigin: false` on `/ligoj/oauth2`, `/ligoj/login/oauth2`, `/ligoj/logout`: Spring builds the OAuth redirect URIs from the inbound `Host` and it must stay `:5173`. Targets are pinned to `http://127.0.0.1:…`, never `localhost` (Node resolves `localhost` to `::1` first, and another process bound on the IPv6 loopback would silently shadow Spring).

## Authentication

- `auth.fetchSession()` uses `redirect: 'manual'`, so Spring's `302 → /oauth2/authorization/<client>` surfaces as `opaqueredirect`; the store sets `needsOAuthRedirect` and `redirectToLogin()` top-level-navigates to the OAuth entry.
- A 401 in `error.js` navigates to `${BASE_URL}` (SPA root), which re-runs the session probe and picks OIDC or local login; the deep route is remembered in `sessionStorage` (`ligoj-return-url`) and consumed once.
- `auth.logout()` is a top-level navigation to `${BASE_URL}logout`, never an XHR, so Spring's OIDC logout chain (Keycloak `end_session_endpoint`) runs.
- `login.html` probes `/rest/session` on mount and bounces to the app on `200` or `opaqueredirect`; the local form renders only on a genuine `401`.

## Vue Router 4

- Returning `false` from `onBeforeRouteLeave` consumes `next`; do not keep it for later. Capture the target route and `router.push(to)` after confirmation (`useFormGuard` is the reference).

## Vue components and breadcrumbs

- Sidebar entries are real links (`href="#/route"`, a section links to its first child) so middle-click and modified clicks open new tabs; only a plain left-click is intercepted (`isPlainLeftClick` guard). Never a bare `@click="router.push(...)"` on a hrefless element.
- Two breadcrumb systems: `LjPageHeader :crumbs` draws the in-page chips, the shell top bar is driven by `useAppStore().setBreadcrumbs(factory, { refresh })`. The store re-runs the factory on locale change only, so re-call it from a `watch` when the page's own selection changes (ActuatorView).
- `registerHeaderItem` mounts stay alive at the root (dialogs); `registerNavbarItem` is visible chrome.

## Vuetify

- Tooltips are always Vuetify `v-tooltip` (`activator="parent"`, nested in the element), never the native `title` box, except the `title:` prop of delegated VNodes which the host promotes. Every icon-only control, status icon, clickable chip or custom button has a **rich tooltip**: `<v-tooltip activator="parent"><LjTip :title :text /></v-tooltip>`, the title equal to the control's `aria-label`, the text one sentence on what happens. `LjTip` props: `title`, `text` (`\n` lines, `• ` items, backtick code), `code` (a cut-off value shown verbatim in mono), `meta` (a state such as On / Off). Vuetify defaults: 400 ms open delay, 320 px max width. In an unbounded list (actuator beans, loggers, user logs) a row tooltip sets `:eager="false"`, since `VTooltip` is eager by default. The login pages have no Vuetify: their reveal toggles use a CSS tooltip (`role="tooltip"`, `aria-describedby`).
- **Guard**: `src/__tests__/helpers/tooltipGuard.js` (host) flags a native `title` and an icon-only control without tooltip; `rich-tooltips.test.js` runs it on the host and on plugin-ui, plugin-vm, plugin-prov and plugin-cartography (`@/__tests__/helpers/tooltipGuard.js`). A plugin test setup registers `LjTip` globally, like the host.
- `v-row dense` is deprecated: `density="comfortable"`. Vuetify widget i18n (table footers) follows the app locale through `locale.messages` in `plugins/vuetify.js`, synced by `setLocale()`.
- `v-select` / `v-autocomplete` `#item` and `#selection` slots receive `{ item, internalItem, index, props }` where `item` is the raw object (no `item.raw`).
- `:rules="[required]"` inline arrays cause "Maximum recursive updates" inside expand transitions (`v-form` watches `rules` by reference): hoist `const REQUIRED_RULES = [required]`.
- `v-combobox` + computed `:items` + `clearable` inside an expansion panel loops forever: use a `shallowRef`, add `eager` on the panel, or fall back to a text field.
- `v-expansion-panels` model must be initialised with `null`, not `undefined`; use `eager` so inputs mount once outside transitions.
- `color="disabled"` is not a Vuetify color.

## vue-i18n

- Escape a literal `@` as `{'@'}` (linked-message syntax otherwise throws `Invalid linked format` and the whole bundle fails).
- Only `t()` read reactively follows locale changes; derive strings in `computed`.
- A missing key is echoed back, not `null`: use `tOrNull`. So `t(key) || 'text'` never shows its text: no fallback, the key goes in `en.js` and `fr.js`. Each UI package's `__tests__/no-hardcoded-french.test.js` rejects these fallbacks and French outside the catalogs; the login pages keep their own EN/FR dictionaries.
- Dynamically built keys (`t('subscription.status.' + s)`) escape a static scan; grep prefixes before deleting keys.

## Backend interop

- `ParameterType` is UPPERCASE on the wire; normalise with `typeKind(p)`.
- `NodeEditionVo` parent field is `node` (no `setRefined`).
- `UriColonDecodingFilter` (app-api `Application.java`, highest precedence) turns `%3A` back into `:` before CXF matching, because `@Path("{node:service:.+}/…")` regexes see the raw URI. Only `:` is decoded (never `%2F`).
- `rest/subscription` (`findAll`) is a light model: `node` is an id, join against `nodes[]` / `projects[]`; `SubscribedNodeVo` carries `uiClasses` so `NodeIcon` receives the full resolved node.
- Actuator responses are `application/vnd.spring-boot.actuator.v3+json`, not auto-parsed by `useApi`: fetch `{ raw: true }` and `JSON.parse(await resp.text())`. A `Range` request against a missing endpoint returns the HTML error page as `206`, so `LogPanel` sniffs the content type. `env` / `configprops` values are masked unless `management.endpoint.{env,configprops}.show-values=ALWAYS`; ActEnv masks `secret|key|password` UI-side anyway. `logfile` needs `management.endpoint.logfile.external-file` pointing at the Log4j2 rolling file (`${ligoj.home:target}/…-rolling.log`), and Log4j2 must read `${env:LIGOJ_HOME:-${sys:ligoj.home:-target}}` since `${sys:}` ignores environment variables.
- Node operational status is not `NodeVo.enabled` (availability of the plug-in / resource): UP / DOWN is the last `EventType.STATUS` event, populated by `NodeResource#findAll?status=true` through the bulk `EventRepository.findLastEvents` (never per row). Live re-check: `POST node/status/refresh/{id}`, `POST subscription/status/{id}/refresh` (its `GET` twins are deprecated, no client uses them); stored value: `GET node/status/{id}`.
- Bootstrap's `ConfigurationResource.get()` resolves Spring `${...}` placeholders and throws on unknown ones; a value meant for the UI (`${firstName} ${lastName}`) must be read raw.
- Standard REST APIs reject unknown properties with a 400 `Mapping` error.

## Forms and autocompletes

- Setting a discriminator field and its dependent value in the same synchronous block races with the watcher: set the type, `await nextTick()`, then the value (`DelegateEditDialog`).
- Server-side autocompletes load their first page on `@update:menu` (dropdown open), not on mount.
- An empty string is a selected value for a select: initialise optional select models with `null` and normalise `api || null`.
- A dialog's initial focus can land on the wrong field: `setTimeout`-focus the first enabled input after open + load (`UserEditDialog.focusFirstField`).
- Only the host `Ligoj*` input wrappers (see §4); the parameter dialogs use them for every typed parameter and show the `-description` hint.

## Local toolchain

On a machine where the zsh `nvm` shim is broken, run the toolchain from a clean bash with an explicit PATH: `/bin/bash --noprofile --norc -c 'export PATH=$HOME/.nvm/versions/node/<ver>/bin:$PATH; cd plugin-<id>/ui; ./node_modules/.bin/eslint . && ./node_modules/.bin/vitest run && ./node_modules/.bin/vite build'`.

# Checklist for a new plugin UI

## Service-level plugin

- [ ] `ui/` with `package.json`, `vite.config.js`, `eslint.config.js`; `ui/src/index.js` exports `{ id, label, install, feature, service, meta, routes }`
- [ ] `install()` registers the routes and merges `i18n/{en,fr}.js` (flat keys, host bundles untouched); the CSS auto-injection snippet is present
- [ ] Added to `REQUIRED_PLUGINS` only if the host sidebar references its routes on first paint; a `renderNav` menu owner must be loaded early too
- [ ] Views use the host tables, dialogs and `Ligoj*` inputs; every CSV-declared parameter id has a label key (+ optional `-description`)
- [ ] vitest scaffolding (aliases, `dedupe`, `test` block, `setup.js`) and a contract test mirroring `plugin-id-ldap.test.js`
- [ ] `npm run lint`, `npm test`, `npm run build`, then `mvn install` of the module; smoke test a route, a locale change, logout and login, page refresh

## Tool-level plugin

- [ ] Same skeleton; `requires: ['<parent-id>']`; `install()` only merges i18n covering this tool's own parameters
- [ ] `service.js` implements the row hooks the parent delegates (`renderFeatures`, `renderDetailsKey`), and `parameterField` / `parameterLayout` when needed: each legacy `registerXServiceSelect2` parameter becomes a `remoteSearchField(...)` (see Custom fields), otherwise it degrades to a free text input
- [ ] Distinct webjar path (`webjars/<parent>-<tool>/vue/`); the contract test asserts `requires` and imports the parent's `index.js` to exercise delegation
