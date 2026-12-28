<template>
  <div class="shell" :class="{ 'nav-collapsed': collapsed, 'nav-open': navOpen }">
    <!-- Sidebar: pinned on a wide window, an overlay drawer under 900 px (useNavDrawer). Inert while off screen, so
         the keyboard never reaches a hidden link. -->
    <aside class="sidebar" :inert="narrow ? !navOpen : collapsed">
      <a class="brand" href="#/" @click="onSubClick({ route: '/' }, $event)">
        <svg viewBox="0 0 160 160" xmlns="http://www.w3.org/2000/svg" class="brand-logo" :class="{ mono: MONO_LOGO.has(theme.global.name.value) }" aria-hidden="true">
          <defs>
            <path d="M20 70 C20 70 2 87 8 118 C16 155 53 155 53 155 L53 117 C53 117 46 117 42 112 C36 104 40 96 40 96 L20 70Z" id="l1" />
            <path d="M53 117L129 117L129 155L53 155L53 117Z" id="l2" />
            <path d="M151 117L131 117L131 155L151 155L151 117Z" id="l3" />
            <path d="M53 10L91 10L91 117L53 117L53 10Z" id="l4" />
          </defs>
          <use fill="#034b80" href="#l2" />
          <use fill="#ff6900" href="#l3" />
          <use fill="#4589ca" href="#l4" />
          <use fill="#ff6900" href="#l1" />
        </svg>
        <span class="brand-word">{{ appName }}</span>
      </a>
      <nav class="nav">
        <!-- Real hash hrefs so middle-click / right-click "Open in new tab" /
             ctrl+click work natively; plain left-clicks are intercepted for
             SPA navigation (a section link targets its first child page). -->
        <template v-for="it in NAV" :key="it.label">
          <a class="nav-item" :class="{ active: isNavActive(it), 'has-children': it.children }" :href="navHref(it)" @click="onNavClick(it, $event)">
            <v-icon>{{ it.icon }}</v-icon>
            <span>{{ it.label }}</span>
            <span v-if="it.soon" class="soon">{{ i18n.t('nav.soon') }}</span>
            <v-icon v-if="it.children" class="nav-caret" :class="{ open: isOpen(it) }" size="18">mdi-chevron-down</v-icon>
          </a>
          <!-- Sub-menu (e.g. Identité → Utilisateurs / Groupes / …); expand
               state is manual (toggled by clicking the parent). -->
          <div v-if="it.children && isOpen(it)" class="subnav">
            <template v-for="c in it.children" :key="c.label">
              <div v-if="c.divider" class="sub-sep"><span v-if="c.divider !== true">{{ c.divider }}</span></div>
              <a class="sub-item" :class="{ active: c.route === route.path || (c.match && route.path.startsWith(c.match)) }" :href="c.route ? `#${c.route}` : undefined" @click="onSubClick(c, $event)">
                <LigojIcon v-if="c.icon" :icon="c.icon" size="16" />
                <span v-else class="dot" />
                <span>{{ c.label }}</span>
                <span v-if="c.soon" class="soon">{{ i18n.t('nav.soon') }}</span>
              </a>
            </template>
          </div>
        </template>
      </nav>
      <div class="sb-foot">
        <a class="ver" :class="{ active: route.path === '/about' }" href="#/about" @click="onSubClick({ route: '/about' }, $event)"><v-icon size="14">mdi-information-outline</v-icon><span>{{ i18n.t('nav.about') }}</span><span
            v-if="appVersion" class="ver-num">{{ appVersion }}</span></a>
        <button class="foot-bug" :aria-label="i18n.t('about.reportBug')" @click="app.openBugDialog()"><v-icon size="18">mdi-bug-outline</v-icon><v-tooltip activator="parent" location="top" :text="i18n.t('about.reportBug')" /></button>
      </div>
    </aside>
    <div v-if="navOpen" class="nav-scrim" @click="closeNav" />

    <!-- App bar -->
    <!-- Tinted while acting as another user (browser run-as) -->
    <header class="bar" :class="{ 'run-as': runAs.active }">
      <button class="icon-btn" :aria-label="i18n.t('nav.menu')" :aria-expanded="String(narrow ? navOpen : !collapsed)" @click="toggleNav"><v-icon>mdi-menu</v-icon>
        <v-tooltip activator="parent" location="bottom"><LjTip :title="i18n.t('nav.menu')" :text="i18n.t('nav.menuTip')" /></v-tooltip>
      </button>
      <!-- The single breadcrumb, in the chip style (relocated here from the
           per-view LjPageHeader, which no longer renders its own trail). -->
      <nav class="bcrumbs" aria-label="breadcrumb">
        <template v-for="(c, i) in displayCrumbs" :key="i">
          <span v-if="i" class="bc-sep">›</span>
          <a v-if="c.to && i < displayCrumbs.length - 1" class="bc-chip link" :href="`#${c.to}`" @click="onSubClick({ route: c.to }, $event)">
            <v-icon v-if="crumbIcon(c, false)" size="13">{{ crumbIcon(c, false) }}</v-icon>{{ c.title }}
          </a>
          <span v-else class="bc-chip" :class="{ cur: i === displayCrumbs.length - 1 }" :aria-current="i === displayCrumbs.length - 1 ? 'page' : undefined">
            <v-icon v-if="crumbIcon(c, i === displayCrumbs.length - 1)" size="13">{{ crumbIcon(c, i === displayCrumbs.length - 1) }}</v-icon>{{ c.title }}
          </span>
        </template>
      </nav>
      <button v-if="app.refresh" class="icon-btn refresh-btn" :class="{ spin: refreshing }" :aria-label="i18n.t('nav.refresh')" @click="onRefresh"><v-icon>mdi-refresh</v-icon>
        <v-tooltip activator="parent" location="bottom"><LjTip :title="i18n.t('nav.refresh')" :text="i18n.t('nav.refreshTip')" /></v-tooltip>
      </button>
      <span class="sp" />
      <!-- Plugin-contributed app-bar items (app.registerNavbarItem), e.g. the
           plug-in updates indicator of plugin-ui. -->
      <component :is="item" v-for="(item, i) in app.navbarItems" :key="'nav-' + i" />
      <!-- Demo-mode indicator: reminds the admin the views are augmented with
           demonstration content. Click-through to the profile toggle. -->
      <v-chip v-if="demoMode" class="demo-chip" size="small" color="info" variant="tonal" prepend-icon="mdi-flask-outline" @click="go('/profile')">
        {{ i18n.t('demo.indicator') }}
        <v-tooltip activator="parent" location="bottom" max-width="320">{{ i18n.t('demo.indicatorTip') }}</v-tooltip>
      </v-chip>
      <!-- Backend session warnings (e.g. no primary IAM node, expiring credentials) and, for an administrator, the
           plugins incompatible with this host: a click opens the warning's link. -->
      <SessionWarningChips :warnings="sessionWarnings" @select="(w) => go(codedWarningLink(w))" />
      <!-- Browser run-as: the countdown chip while acting as another user, started from the profile permissions card -->
      <RunAsChip />
      <button class="user" :class="{ admin: auth.isAdmin }" @click="go('/profile')"><v-icon size="small" :color="auth.isAdmin ? 'secondary' : undefined">{{ auth.isAdmin ? 'mdi-shield-account' :
          'mdi-account' }}</v-icon>{{ auth.displayName || i18n.t('common.guest') }}
        <!-- Identity card tooltip: full name, login, mails, custom attributes,
             roles and the administrator mention (see auth.displayName for the
             `service:id:user-display` driven button label). -->
        <v-tooltip activator="parent" location="bottom" max-width="360">
          <div class="user-tip">
            <div v-for="(line, li) in userTooltipLines" :key="li" class="user-tip-line" :class="{ 'user-tip-admin': line.admin }">
              <span v-if="line.label" class="user-tip-label">{{ line.label }}</span>{{ line.text }}
            </div>
          </div>
        </v-tooltip>
      </button>
      <button class="icon-btn" :aria-label="i18n.t('nav.logout')" @click="logout"><v-icon>mdi-logout</v-icon>
        <v-tooltip activator="parent" location="bottom"><LjTip :title="i18n.t('nav.logout')" :text="i18n.t('nav.logoutTip')" /></v-tooltip>
      </button>
    </header>

    <main class="main"><router-view /></main>

    <ErrorSnackbar />
    <!-- Persistent plugin-contributed mounts (e.g. plugin-ui's BugReportDialog
         and LoginPromptDialog). They are v-dialogs teleported to <body>, so
         this location only keeps them alive; they self-bind to their store
         flags (app.bugDialogOpen / auth.authPromptOpen). -->
    <component :is="item" v-for="(item, i) in app.headerItems" :key="i" />
  </div>
</template>

<script setup>
import { ref, reactive, computed, watch, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth.js'
import { useAppStore } from '@/stores/app.js'
import { useI18nStore } from '@/stores/i18n.js'
import { useErrorStore } from '@/stores/error.js'
import { pageTitleKey } from '@/utils/pageTitle.js'
import { loadAllPlugins, pluginIdFromKey } from '@/plugins/loader.js'
import registry from '@/plugins/registry.js'
import { mergeNav } from '@/plugins/nav.js'
import ErrorSnackbar from '@/components/ErrorSnackbar.vue'
import SessionWarningChips from '@/components/SessionWarningChips.vue'
import RunAsChip from '@/components/RunAsChip.vue'
import { useRunAsStore } from '@/stores/runAs.js'
import { incompatibilityWarnings } from '@/plugins/compatibility.js'
import { codedWarningLink } from '@/utils/codedWarning.js'
import { useDemoMode } from '@/composables/useDemoMode.js'
import LigojIcon from '@/components/LigojIcon.vue'
import LjTip from '@/components/LjTip.vue'
import { useNavDrawer } from '@/composables/useNavDrawer.js'
import { useTheme } from 'vuetify'
import { MONO_LOGO } from '@/plugins/vuetify.js'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const runAs = useRunAsStore()
const app = useAppStore()
const i18n = useI18nStore()
const errorStore = useErrorStore()
// The logo takes one colour on the sidebars fading its brand colours (MONO_LOGO)
const theme = useTheme()
// Admin-level demo mode (localStorage-backed): drives the app-bar indicator chip.
const { enabled: demoMode } = useDemoMode()
const appName = computed(() => auth.appSettings?.name || 'Ligoj')
const appVersion = computed(() => auth.appSettings?.buildVersion || '')
const sessionWarnings = computed(() => [...auth.sessionWarnings, ...(auth.isAdmin ? incompatibilityWarnings() : [])])

// Identity-card lines of the user button tooltip: full name, login, mails,
// custom attributes, roles, and the administrator mention.
const userTooltipLines = computed(() => {
  const details = auth.userDetails || {}
  const lines = []
  const fullName = [details.firstName, details.lastName].filter(Boolean).join(' ')
  if (fullName) lines.push({ text: fullName })
  lines.push({ label: i18n.t('profile.tipLogin'), text: auth.userName })
  for (const mail of (Array.isArray(details.mails) ? details.mails : [])) {
    lines.push({ label: i18n.t('profile.tipMail'), text: mail })
  }
  for (const [key, value] of Object.entries(details.customAttributes || {})) {
    lines.push({ label: key, text: value })
  }
  if (auth.roles.length) lines.push({ label: i18n.t('profile.tipRoles'), text: auth.roles.join(', ') })
  if (auth.isAdmin) lines.push({ text: i18n.t('profile.adminTooltip'), admin: true })
  return lines
})

// Each page re-opts into the bar breadcrumbs/refresh via setBreadcrumbs() in
// its onMounted; clear on every navigation so a page that doesn't set them
// (Dashboard, Profil) falls back to the plain title instead of showing the
// previous page's trail.
router.beforeEach(() => { app.setBreadcrumbs([]) })

// Backend-only plugins (no Vue bundle) — skip to avoid guaranteed 404s on
// every session refresh. Mirrors app-ui's App.vue NO_UI_PLUGINS deny list.
// Fallback denylist for backends predating `appSettings.uiPlugins` (the
// backend-filtered list of bundle-shipping plugins) — only consulted when
// that list is absent from the session.
const NO_UI_PLUGINS = new Set(['iam-empty', 'iam-node', 'menu-node', 'welcome-data-rbac'])

// Lazily load the remaining installed plugins (the core 'id'/'ui'/'prov' are
// already loaded eagerly in main.js). `appSettings.plugins` lists FeaturePlugin
// keys (e.g. 'service:id:ldap') — normalise to the loader's short id form.
// Breadcrumb titles are resolved at the view's mount time; re-run the active
// view's breadcrumb factory when the language changes so they re-localize
// (the sidebar NAV + page content already react via their own `t()` calls).
watch(() => i18n.locale, () => app.refreshBreadcrumbs())

onMounted(async () => {
  // main.js already fetched the session before mounting (it needs the plugin list): reuse it, fetch only when absent
  const ok = auth.isAuthenticated || await auth.fetchSession()
  if (!ok) { auth.redirectToLogin(); return }
  app.setAppName(auth.appSettings?.name)
  // Restore the run-as of the session, if any, and the run-as policy of an administrator
  runAs.init()
  // Prefer the backend-filtered list of bundle-shipping plugins (comma-joined
  // keys in the shared application data map): backend-only features are
  // excluded there, so no 404 fetch ever hits the console.
  const uiPluginsData = auth.appSettings?.data?.['ui-plugins']
  const uiPlugins = uiPluginsData == null ? null : uiPluginsData.split(',').filter(Boolean)
  const optional = (uiPlugins || auth.appSettings?.plugins || [])
    .map(pluginIdFromKey)
    .filter((id) => id && id !== 'id' && (uiPlugins ? true : !NO_UI_PLUGINS.has(id)))
  if (optional.length) loadAllPlugins(optional)
})

// `labelKey` (not a literal `label`) so the sidebar localizes reactively — the
// NAV computed resolves it through `i18n.t()` (which tracks the active locale).
// `auth` is the backend resource path tested against the session's
// `uiAuthorizations` regexes (see auth.isAllowed) to drop links the user
// can't reach. It deliberately diverges from the SPA `route` where the REST
// tree differs from the UI path — e.g. the /id/group view is gated by
// `id/container/group`, /id/scope by `id/container-scope`. Mirrors the
// store's NAV_CONFIG mapping.
const BASE_NAV = [
  { labelKey: 'nav.home', icon: 'mdi-home', route: '/', auth: 'home' },
  // The "Identity" section (Users / Groups / … ) is no longer hardcoded here —
  // plugin-id contributes it as a top-level menu via its `renderNav` feature,
  // positioned `before: 'nav.projects'`. The `nav.*` label keys it references
  // remain host-owned nav vocabulary (still defined in the host locale files).
  // `match` makes an item active across a whole section; `children` render a
  // sub-menu while the section is active.
  { labelKey: 'nav.projects', icon: 'mdi-folder', route: '/project', match: '/project', auth: 'home' },
  {
    labelKey: 'nav.system', icon: 'mdi-cog', match: '/system', children: [
      { labelKey: 'nav.plugins', icon: 'mdi-puzzle', route: '/system/plugin', match: '/system/plugin', auth: 'system/plugin' },
      { labelKey: 'nav.nodes', icon: 'mdi-server-network', route: '/system/node', match: '/system/node', auth: 'system/node' },
      { labelKey: 'nav.configuration', icon: 'mdi-cog-outline', route: '/system/configuration', match: '/system/configuration', auth: 'system/configuration' },
      { labelKey: 'nav.hooks', icon: 'mdi-webhook', route: '/system/hook', match: '/system/hook', auth: 'system/hook' },
      { labelKey: 'nav.roles', icon: 'mdi-shield-account', route: '/system/role', match: '/system/role', auth: 'system/role' },
      { labelKey: 'nav.systemUsers', icon: 'mdi-account-supervisor', route: '/system/user', match: '/system/user', auth: 'system/user' },
      { labelKey: 'nav.cache', icon: 'mdi-database-clock', route: '/system/cache', match: '/system/cache', auth: 'system/cache' },
      { labelKey: 'nav.bench', icon: 'mdi-speedometer', route: '/system/bench', match: '/system/bench', auth: 'system/bench' },
      { labelKey: 'nav.tasks', icon: 'mdi-timer-sand', route: '/system/task', match: '/system/task', auth: 'system/task' },
      { labelKey: 'nav.metrics', icon: 'mdi-chart-box-outline', route: '/system/metrics', match: '/system/metrics', auth: 'system/metrics' },
      { labelKey: 'nav.information', icon: 'mdi-information', route: '/system/information', match: '/system/information', auth: 'system' },
    ]
  },
  // API (Explorer + Tokens) is intentionally not in the sidebar — it's reached
  // from the About page's Resources card. The /api and /api/token routes still
  // exist (registered by plugin-ui).
]

/**
 * Swallow the "no feature" error a plugin throws for an optional render hook
 * it doesn't implement; surface anything else.
 */
function safeFeature(plugin, name) {
  if (typeof plugin?.feature !== 'function') return null
  try {
    return plugin.feature(name)
  } catch (err) {
    if (!new RegExp(`no feature ["']${name}["']`).test(err?.message || '')) {
      console.warn(`[App] ${plugin.id}.${name} threw`, err)
    }
    return null
  }
}

/**
 * All plugin sidebar contributions, normalized to the `mergeNav` shape
 * (see plugins/nav.js). Plugins contribute declaratively via the `renderNav`
 * feature — a whole top-level menu with children (e.g. plugin-id's Identity),
 * or `{ menu, children }` to insert entries into an existing menu (e.g.
 * plugin-prov → Administration) — each entry supporting before/after
 * positioning and an optional divider.
 *
 * The older VNode-based `renderAdmin` (any not-yet-migrated plugin) is adapted
 * here into a `{ menu: 'nav.system', children }` insert, preserving its auto
 * "owner name" divider on the first entry. `registry.version` + `i18n.locale`
 * are read for reactivity, so a plugin loaded lazily after first paint (or a
 * locale switch) re-runs the collection.
 */
const pluginNav = computed(() => {
  void registry.version.value
  void i18n.locale
  const out = []
  for (const plugin of registry.list()) {
    // New declarative API — pass contributions straight through.
    const nav = safeFeature(plugin, 'renderNav')
    if (nav != null) {
      for (const c of Array.isArray(nav) ? nav : [nav]) if (c) out.push(c)
    }
    // Legacy VNode-based Administration contribution.
    const admin = safeFeature(plugin, 'renderAdmin')
    if (admin != null) {
      const owner = plugin.label || plugin.id
      const children = []
      let first = true
      for (const node of Array.isArray(admin) ? admin.filter(Boolean) : [admin]) {
        const p = node?.props
        if (!p?.to) continue
        children.push({
          label: p.title || p.to,
          icon: p.prependIcon || 'mdi-circle-small',
          route: p.to,
          match: p.to,
          ...(first ? { divider: owner } : {}),
        })
        first = false
      }
      if (children.length) out.push({ menu: 'nav.system', children })
    }
  }
  return out
})

/**
 * Resource path tested against the session's `uiAuthorizations`. Static items
 * carry an explicit `auth` (the REST tree path, which can diverge from the SPA
 * route); plugin-contributed admin entries fall back to their route with the
 * leading slash stripped.
 */
function authKey(it) {
  return it.auth ?? String(it.route || it.match || '').replace(/^\//, '')
}
const allowed = (it) => auth.isAllowed(authKey(it))

// A menu/entry's display label: a plugin contribution may carry a ready
// `label` (already localized by the plugin), otherwise resolve its host
// `labelKey` through i18n so it re-localizes with the active language.
function navLabel(it) {
  return it.label != null ? it.label : i18n.t(it.labelKey)
}

const NAV = computed(() => {
  void i18n.locale // re-localize the labels when the language changes
  void registry.version.value // re-run when a plugin (de)registers
  // Assemble BASE_NAV + plugin contributions (new sections, inserts,
  // before/after ordering, dividers), then localize and drop links pointing to
  // routes the user can't reach (per uiAuthorizations; admins bypass via
  // auth.isAllowed). A parent section is kept only while ≥1 child survives.
  return mergeNav(BASE_NAV, pluginNav.value).map((it) => {
    const out = { ...it, label: navLabel(it) }
    if (it.children) {
      out.children = it.children
        .filter(allowed)
        .map((c) => ({ ...c, label: navLabel(c) }))
    }
    return out
  }).filter((it) => (it.children ? it.children.length > 0 : allowed(it)))
})

// Pinned sidebar (wide) and overlay drawer (narrow): a navigation closes the drawer
const { collapsed, open: navOpen, narrow, toggle: toggleNav, close: closeNav } = useNavDrawer()
watch(() => route.fullPath, closeNav)
const title = computed(() => i18n.t(pageTitleKey(route.path)))
function isNavActive(it) {
  return it.match ? route.path.startsWith(it.match) : it.route === route.path
}

// Sub-menu expand/collapse is manual: clicking a parent toggles its section
// (re-clicking an open section collapses it). The section you're currently in
// auto-opens on navigation so the active page is always revealed.
const openSections = reactive({})
function isOpen(it) { return !!(it.children && openSections[it.label]) }

/* The nav renders REAL links (hash hrefs) so the browser's native new-tab
 * gestures work: middle-click and the right-click context menu use the href
 * directly, and a modified left-click (ctrl/cmd/shift/alt) falls through
 * here untouched. Only a plain left-click is intercepted for in-app
 * routing (and section toggling). */
function isPlainLeftClick(e) {
  return !e || (e.button === 0 && !e.metaKey && !e.ctrlKey && !e.shiftKey && !e.altKey)
}
/** Native target of a nav entry: its route, or its first child page. */
function navHref(it) {
  const route2 = it.route || it.children?.[0]?.route
  return route2 ? `#${route2}` : undefined
}
function onNavClick(it, e) {
  if (!isPlainLeftClick(e)) return
  e?.preventDefault()
  if (it.children) {
    if (openSections[it.label]) {
      openSections[it.label] = false
    } else {
      openSections[it.label] = true
      if (it.children[0]?.route) go(it.children[0].route)
    }
  } else if (it.route) {
    go(it.route)
  } else {
    comingSoon()
  }
}
function onSubClick(c, e) {
  if (!isPlainLeftClick(e)) return
  e?.preventDefault()
  c.route ? go(c.route) : comingSoon()
}
watch(() => route.path, () => {
  for (const it of NAV.value) if (it.children && isNavActive(it)) openSections[it.label] = true
}, { immediate: true })

function go(path) { if (route.path !== path) router.push(path) }

// Bar breadcrumb trail: the page-provided crumbs when present, else a single
// crumb from the local title map (Dashboard/Profil don't set breadcrumbs).
const displayCrumbs = computed(() => (app.breadcrumbs.length ? app.breadcrumbs : [{ title: title.value }]))

/* Breadcrumb chip icon — every crumb, INCLUDING the leaf (current page).
 * Resolution order:
 *  1. an explicit `icon` on the crumb (e.g. About);
 *  2. the home crumb → a home glyph;
 *  3. the leaf (current page) → its icon from the sidebar NAV tree, matched by
 *     the active route (covers /system/plugin → Plug-ins, /prov/catalog →
 *     Catalog, /id/user → Utilisateurs, ...);
 *  4. a section crumb → the well-known roots (System / API), else the NAV group
 *     owning the route, else the owning plugin's `meta.icon` (e.g. Provisioning
 *     → plugin-prov's mdi-server-network). */
function navIconForPath(path) {
  let best = null
  let bestLen = -1
  for (const g of NAV.value) {
    for (const e of [g, ...(g.children || [])]) {
      const key = e.match || e.route
      if (!key) continue
      if (path === e.route || path === e.match || (e.match && path.startsWith(e.match + '/'))) {
        if (key.length > bestLen) { best = e; bestLen = key.length }
      }
    }
  }
  return best ? best.icon : null
}
function crumbIcon(c, isLeaf) {
  if (c.icon) return c.icon
  if (c.to === '/') return 'mdi-home-outline'
  if (isLeaf) {
    const leaf = navIconForPath(route.path)
    if (leaf) return leaf
  }
  if (c.title === i18n.t('system.breadcrumb')) return 'mdi-cog-outline'
  if (c.title === i18n.t('api.title')) return 'mdi-api'
  const group = NAV.value.find((g) => g.match && (route.path === g.match || route.path.startsWith(g.match + '/')))
  if (group) return group.icon
  const pluginId = route.path.split('/').filter(Boolean)[0]
  const plugin = pluginId ? registry.get(pluginId) : null
  return plugin?.meta?.icon || null
}
const refreshing = ref(false)
async function onRefresh() {
  if (!app.refresh || refreshing.value) return
  refreshing.value = true
  try { await app.refresh() } catch { /* page surfaces its own error */ }
  setTimeout(() => { refreshing.value = false }, 600)
}

function logout() {
  // Top-level nav to Spring's /logout — let the success handler
  // pick the right landing page (Keycloak end-session → app, or
  // login page for non-OIDC). Same contract as the legacy shell.
  auth.logout()
}

/** A menu entry without a page yet: said in the one notification stack, the snackbars. */
function comingSoon() {
  errorStore.info(i18n.t('nav.comingSoon'))
}
</script>

<style>
/* Global: display font across the whole app. This app is
   standalone, so applying it globally is safe (the current app-ui is a
   separate project and untouched). */
/* The shell font tokens defer to the active style's `--lj-font` / `--lj-mono`
 * (defined per `[data-style]` in assets/vuetify-overrides.css) so the sidebar,
 * brand, breadcrumbs and user menu re-typeface with the theme. The literals
 * are the fallback when no style attribute is set. */
:root {
  --v26-font: var(--lj-font, "Bricolage Grotesque", system-ui, sans-serif);
  --v26-sys: var(--lj-font, -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif);
  --v26-mono: var(--lj-mono, "JetBrains Mono", ui-monospace, monospace);
}

html,
body,
#app {
  margin: 0;
  height: 100%;
}

body {
  font-family: var(--v26-sys);
  background: rgb(var(--v-theme-background));
}

.v-application,
.v-navigation-drawer,
.v-app-bar {
  font-family: var(--v26-sys);
}

/* ---- re-skin of Vuetify select / autocomplete dropdown menus ----
   These overlays teleport to <body>, outside any view scope, so they're
   styled globally here. Rounded panel, soft shadow, Bricolage font, rounded
   hover/active items — so picking from a list matches the look. */
.v-select__content,
.v-autocomplete__content,
.v-combobox__content {
  border-radius: var(--lj-radius, 14px) !important;
  box-shadow: var(--lj-shadow-lg, 0 18px 48px -16px rgba(0, 0, 0, .5)) !important;
  border: 1px solid var(--lj-border-color, rgba(var(--v-theme-on-surface), .12));
  overflow: hidden;
}

.v-select__content .v-list,
.v-autocomplete__content .v-list,
.v-combobox__content .v-list {
  background: rgb(var(--v-theme-surface)) !important;
  padding: 6px !important;
  font-family: var(--lj-font, var(--v26-font));
}

.v-select__content .v-list-item,
.v-autocomplete__content .v-list-item,
.v-combobox__content .v-list-item {
  border-radius: var(--lj-radius-sm, 9px) !important;
  min-height: 42px !important;
  margin-bottom: 2px;
}

.v-select__content .v-list-item-title,
.v-autocomplete__content .v-list-item-title,
.v-combobox__content .v-list-item-title {
  font-family: var(--v26-font);
  font-weight: 600;
  font-size: 13.5px;
}

/* Selected option → warm accent tint. */
.v-select__content .v-list-item--active,
.v-autocomplete__content .v-list-item--active,
.v-combobox__content .v-list-item--active {
  color: #ff5a52;
  background: rgba(255, 90, 82, .1);
}

.v-select__content .v-list-item--active .v-list-item__overlay,
.v-autocomplete__content .v-list-item--active .v-list-item__overlay {
  opacity: 0;
}

/* User button identity-card tooltip (teleported: global selectors). */
.user-tip {
  display: grid;
  gap: 2px;
  font-size: 12.5px;
  line-height: 1.45;
}

.user-tip-label {
  opacity: .7;
  font-weight: 700;
  margin-right: 6px;
}

.user-tip-label::after {
  content: ":";
}

.user-tip-admin {
  font-weight: 700;
  margin-top: 4px;
}

</style>

<style scoped>
.shell {
  --surface: rgb(var(--v-theme-surface));
  --ink: rgb(var(--v-theme-on-surface));
  --muted: rgba(var(--v-theme-on-surface), .6);
  --line: rgba(var(--v-theme-on-surface), .12);
  --hover: rgba(var(--v-theme-on-surface), .06);
  --primary: rgb(var(--v-theme-primary));
  --on-primary: rgb(var(--v-theme-on-primary));
  --w: 264px;
  --h: 56px;
  min-height: 100vh;
  color: var(--ink);
  background: rgb(var(--v-theme-background));
}

.sidebar {
  position: fixed;
  top: 0;
  left: 0;
  bottom: 0;
  width: var(--w);
  z-index: 30;
  display: flex;
  flex-direction: column;
  /* The ink of every sidebar text and overlay, white on the coloured rails */
  --sb-ink: 255, 255, 255;
  color: var(--on-primary);
  background: linear-gradient(180deg, var(--primary), color-mix(in srgb, var(--primary) 70%, #000));
  transition: transform .22s ease;
}

/* Material You: the MD3 primary is a LIGHT tone (notably in dark mode), which
   washes out the rail under its white nav text. Use a dark MD3 neutral
   navigation rail instead, the light preset overriding it with a tonal one below,
   and force the inherited text color to the ink (the `.ver` "À propos" button
   inherits it; otherwise it resolves to the dark `--on-primary` of the light MD3
   primary). */
[data-style="md3"] .sidebar {
  background: linear-gradient(180deg, #211f26, #16141b);
  color: rgba(var(--sb-ink), .92);
}

/* Material You light: a tonal rail as in Material 3 navigation, dark ink, the active entry in the secondary
   container. The logo takes one colour there (plugins/vuetify.js SIDEBAR_GROUND, MONO_LOGO). */
[data-preset="material-you"] .sidebar {
  --sb-ink: 29, 27, 32;
  background: #f3edf7;
}

[data-preset="material-you"] .nav-item.active,
[data-preset="material-you"] .sub-item.active {
  background: #e8def8;
  color: #1d192b;
}

[data-preset="material-you"] .sub-sep {
  color: #49454f;
}

[data-preset="material-you"] .foot-bug {
  color: #ad4400;
}

[data-preset="material-you"] .foot-bug:hover {
  color: #8a3600;
  background: rgba(173, 68, 0, .1);
}

.nav-collapsed .sidebar {
  transform: translateX(-100%);
}

.brand {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 15px 16px;
  cursor: pointer;
  color: inherit;
  text-decoration: none;
}

.brand-logo {
  width: 32px;
  height: 32px;
  filter: drop-shadow(0 2px 4px rgba(0, 0, 0, .25));
}

/* One colour, the sidebar's text colour, where the brand colours fade (plugins/vuetify.js MONO_LOGO) */
.brand-logo.mono use {
  fill: currentColor;
}

.brand-word {
  font-family: var(--v26-font);
  font-weight: 800;
  font-size: 20px;
  letter-spacing: -.02em;
}

.nav {
  padding: 10px;
  flex: 1;
  /* min-height:0 lets this flex child shrink below its content height so it can
     scroll instead of pushing .sb-foot off-screen on short viewports. */
  min-height: 0;
  overflow-y: auto;
  scrollbar-width: thin;
  scrollbar-color: rgba(var(--sb-ink), .35) transparent;
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 12px;
  border-radius: var(--lj-radius-sm, 10px);
  cursor: pointer;
  /* Real links (native new-tab support) — keep the app look. */
  text-decoration: none;
  font-family: var(--v26-font);
  font-weight: 600;
  font-size: 14px;
  color: rgba(var(--sb-ink), .86);
  margin-bottom: 2px;
}

.nav-item:hover {
  background: rgba(var(--sb-ink), .08);
}

.nav-item.active {
  background: rgba(var(--sb-ink), .16);
  color: rgb(var(--sb-ink));
}

.nav-item .soon {
  margin-left: auto;
  font-size: 9.5px;
  font-weight: 700;
  padding: 2px 7px;
  border-radius: 20px;
  background: rgba(var(--sb-ink), .16);
}

.nav-item .nav-caret {
  margin-left: auto;
  color: rgba(var(--sb-ink), .5);
  transition: transform .2s, color .15s;
}

.nav-item .nav-caret.open {
  transform: rotate(180deg);
  color: rgba(var(--sb-ink), .85);
}

.nav-item.has-children:hover .nav-caret {
  color: rgba(var(--sb-ink), .9);
}

.nav-item.has-children .soon+.nav-caret {
  margin-left: 6px;
}

.subnav {
  margin: 2px 0 6px;
  padding-left: 14px;
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.sub-sep {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 8px 12px 3px 6px;
  font-family: var(--v26-font);
  font-size: 9.5px;
  font-weight: 700;
  letter-spacing: .08em;
  text-transform: uppercase;
  color: rgba(var(--sb-ink), .42);
}

.sub-sep::after {
  content: "";
  flex: 1;
  height: 1px;
  background: rgba(var(--sb-ink), .12);
}

.sub-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 12px;
  border-radius: var(--lj-radius-sm, 9px);
  cursor: pointer;
  text-decoration: none;
  font-family: var(--v26-font);
  font-weight: 600;
  font-size: 13px;
  color: rgba(var(--sb-ink), .74);
}

.sub-item:hover {
  background: rgba(var(--sb-ink), .07);
  color: rgb(var(--sb-ink));
}

.sub-item.active {
  background: rgba(var(--sb-ink), .14);
  color: rgb(var(--sb-ink));
}

.sub-item .dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentColor;
  opacity: .6;
  flex: none;
}

.sub-item .soon {
  margin-left: auto;
  font-size: 9px;
  font-weight: 700;
  padding: 2px 6px;
  border-radius: 20px;
  background: rgba(var(--sb-ink), .14);
}

.sb-foot {
  padding: 10px 8px;
  display: flex;
  align-items: center;
  gap: 2px;
}

/* Bug-report trigger, sitting to the right of the version number next to the
   About item (moved here from the top bar). Tinted orange so it stays visible
   against every themed sidebar. `flex: none` keeps it from stealing room from
   the version; the Reforged (`ligoj-classic`) theme's white-icon rule is
   overridden in vuetify-overrides.css so the orange survives there too. */
.foot-bug {
  flex: none;
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border: 0;
  background: transparent;
  color: #ff8c42;
  cursor: pointer;
  border-radius: 8px;
  transition: color .15s, background .15s;
}

.foot-bug:hover {
  color: #ffa45c;
  background: rgba(255, 140, 66, .15);
}

.ver {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: 1;
  min-width: 0;
  /* Keep "About" + version on a single line: the wider mono fonts used by the
     sharp / neon styles otherwise overflow the footer width and wrap to two
     lines. */
  white-space: nowrap;
  text-align: left;
  font-family: var(--v26-font);
  font-weight: 600;
  font-size: 13px;
  opacity: .7;
  padding: 9px 8px;
  border: 0;
  background: transparent;
  color: inherit;
  cursor: pointer;
  border-radius: 8px;
  text-decoration: none;
  transition: opacity .15s, background .15s;
}

.ver:hover {
  opacity: .9;
  background: rgba(var(--sb-ink), .08);
}

.ver.active {
  opacity: 1;
  background: rgba(var(--sb-ink), .12);
}

/* App version — thin, dimmed, pushed to the right edge of the button. Shrinks
   with an ellipsis as a last resort so it never forces a wrap. */
.ver-num {
  margin-left: auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  font-weight: 200;
  font-size: 11px;
  opacity: .7;
  font-family: var(--v26-mono, var(--v26-font));
  letter-spacing: .01em;
}

.bar {
  position: fixed;
  top: 0;
  left: var(--w);
  right: 0;
  height: var(--h);
  z-index: 20;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 0 14px;
  background: var(--surface);
  border-bottom: 1px solid var(--line);
  box-shadow: 0 1px 3px rgba(0, 0, 0, .06);
  transition: left .22s ease;
}

.nav-collapsed .bar {
  left: 0;
}

.bar.run-as {
  box-shadow: inset 0 -3px 0 rgb(var(--v-theme-warning)), 0 1px 3px rgba(0, 0, 0, .06);
}

.icon-btn {
  width: 40px;
  height: 40px;
  border: 0;
  background: transparent;
  border-radius: 9px;
  cursor: pointer;
  display: grid;
  place-items: center;
  color: var(--ink);
}

.icon-btn:hover {
  background: var(--hover);
}

.crumb {
  font-family: var(--v26-font);
  font-weight: 700;
  font-size: 16px;
  color: var(--ink);
  letter-spacing: -.01em;
}

.bcrumbs {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  overflow: hidden;
  padding-left: 4px;
}

/* Chip-style breadcrumb (relocated from LjPageHeader). */
.bc-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-family: var(--v26-font);
  font-size: 12px;
  font-weight: 700;
  white-space: nowrap;
  color: rgba(var(--v-theme-on-surface), .6);
  background: rgba(var(--v-theme-on-surface), .07);
  border-radius: 999px;
  padding: 4px 11px;
  transition: color .14s, background .14s;
}

a.bc-chip.link {
  cursor: pointer;
  text-decoration: none;
}

a.bc-chip.link:hover,
a.bc-chip.link:focus-visible {
  color: rgb(var(--v-theme-on-surface));
  background: rgba(var(--v-theme-on-surface), .13);
}

.bc-chip.cur {
  color: rgb(var(--v-theme-secondary-text));
  background: rgba(var(--v-theme-secondary), .14);
}

.bc-sep {
  color: rgba(var(--v-theme-on-surface), .4);
  font-size: 13px;
}

.refresh-btn .v-icon {
  transition: transform .2s;
}

.refresh-btn:hover .v-icon {
  color: rgb(var(--v-theme-secondary-text));
}

.refresh-btn.spin .v-icon {
  animation: bc-spin .6s ease;
}

@keyframes bc-spin {
  to {
    transform: rotate(360deg);
  }
}

@media (prefers-reduced-motion: reduce) {
  .refresh-btn.spin .v-icon {
    animation: none;
  }
}

.sp {
  flex: 1;
}

.user {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 7px 12px;
  border: 0;
  background: transparent;
  border-radius: 9px;
  cursor: pointer;
  color: var(--ink);
  font-family: var(--v26-font);
  font-weight: 600;
  font-size: 14px;
}

.user:hover {
  background: var(--hover);
}

.demo-chip {
  flex-shrink: 0;
  cursor: pointer;
  margin-right: 2px;
}

.main {
  margin-left: var(--w);
  padding: calc(var(--h) + 24px) 28px 34px;
  transition: margin-left .22s ease;
}

.nav-collapsed .main {
  margin-left: 0;
}


/* The drawer scrim, narrow windows only (see the media query) */
.nav-scrim {
  display: none;
}

/* Keep in step with NARROW_QUERY of composables/useNavDrawer.js */
@media (max-width: 900px) {
  .sidebar {
    transform: translateX(-100%);
  }

  .nav-open .sidebar {
    transform: none;
    box-shadow: 0 0 40px rgba(0, 0, 0, .35);
  }

  .nav-scrim {
    display: block;
    position: fixed;
    inset: 0;
    z-index: 29;
    background: rgba(0, 0, 0, .4);
  }

  .bar {
    left: 0;
  }

  .main {
    margin-left: 0;
  }
}
</style>
