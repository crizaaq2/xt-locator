# XT Locator — Product Audit

Spec: `XT_LOCATOR_PRODUCT_REBUILD_MASTER_SPEC_v5.txt` (v5.0, 12 Dec 2026) — Phase 0
Date: 14 Dec 2026
Scope: product structure, information architecture, UX quality of the current build.

**Evidence legend:** `VERIFIED` = observed in source/CI output. `ASSUMPTION` = reasoned
from source but not exercised on a device. `NOT BUILT` = absent from the repository.

---

## 1. What the product is today

A single-module Android app (`com.xtlocator.app`, ~4,092 LOC Kotlin + 1,141 LOC
`inspector.js`) that provides one working loop:

1. Open a website in an embedded WebView (Home → Browser).
2. Toggle **Inspect**; `inspector.js` overlays a closed-shadow-DOM selection UI.
3. Select element(s)/region/point, add an action + note.
4. Build a locator packet (`schema_version: "1.0"`) and save it as a **Capture**.
5. Copy the packet or a generated agent prompt to the clipboard.
6. Optionally serve read-mostly tools over a **loopback-only** NanoHTTPD MCP endpoint
   (`POST http://127.0.0.1:<port>/mcp`) while the app is foregrounded.

This local MVP loop is real and builds reproducibly on CI. Everything else the spec
asks for is unbuilt.

## 2. Information architecture (current)

| Screen | Route | Purpose | Verdict vs spec |
|---|---|---|---|
| Home | `Screen.Home` | Project list + create + status card | Spec wants **Home** as a task/activity hub, not a project list |
| Browser | `Screen.Browser(projectId, initialUrl)` | WebView + inspector + capture UI | OK, but 615 LOC monolith |
| Captures | `Screen.Captures` | Capture history list | Spec folds history into **Activity** |
| Capture Detail | `Screen.CaptureDetail` | Packet view/copy/status | Keep as detail route |
| Project Edit | `Screen.ProjectEdit` | Project fields | Belongs under **Projects** |
| Settings | `Screen.Settings` | One long scrolling card wall | Spec: categorized settings, **AI Connections** as its own screen |

**Missing destinations (spec §Phase 2):** Projects (dedicated), Activity, AI
Connections. **Missing:** bottom navigation bar; account entry; landscape/responsive
behavior audit.

Navigation is a hand-rolled sealed-interface state machine in `AppViewModel`
(`_screen: MutableStateFlow<Screen>`, `navigate/back/goHome`). It works, has a
`BackHandler`, and has no dead routes — `VERIFIED` in `AppRoot.kt`. It does not
support deep links, restoration after process death, or nested/tab state.

## 3. UX quality findings

1. **Over-carded Settings wall** — `SettingsScreen.kt` (357 LOC) is one vertical
   scroll of `XtCard`s: theme, viewport, screenshots, MCP enable/port/token,
   diagnostics, backup/export, about. Spec §0 explicitly rejects this. `VERIFIED`.
2. **Status honesty risk** — MCP status text derives from real local state
   (`mcpServer != null`, `/health`), but the Home status card says the cloud relay is
   "not configured" only in small print; a user can still read "MCP Running" as
   cloud-connected. Spec §0: never present Local MCP as globally reachable. Needs
   explicit "Local only" labelling in Phase 2. `VERIFIED` in `HomeScreen.kt:221`,
   `McpServer.kt:172`.
3. **No loading/empty/error/success state system** — `EmptyState` exists
   (`Common.kt:144`); loading and error states are ad hoc or absent. `VERIFIED`.
4. **No design tokens** — colors are named constants in `Theme.kt` but spacing,
   shape, elevation, typography are raw `dp`/defaults scattered per screen. No
   Light/Dark token pair beyond Material color schemes. `VERIFIED`.
5. **No accessibility audit** — no content descriptions, touch-target or TalkBack
   review anywhere in source. `NOT BUILT`.
6. **Screenshots for comparison** — cannot be captured in this environment (no
   device/ADB/emulator on the build host). Deferred to Phase 11 QA on a real device.
   `NOT CAPTURED`.

## 4. Product principles compliance (spec §1.2)

| Principle | Status |
|---|---|
| Professional, spacious, calm | Fails — cramped card wall, dense settings |
| One main action per screen | Partial — Browser OK, Settings no |
| Browser gets largest area | Pass in Browser; fails overall (no persistent shell) |
| No meaningless status badges | Partial — status card overstates reachability |
| Local vs Cloud MCP clearly distinct | Fails — no cloud surface exists at all |
| Offline-first capture | Pass — captures are local SQLite |
| Never send data to cloud without permission | Pass by absence — nothing is sent |
| Read-only by default | Pass — MCP tools are read-mostly (`xt_highlight_target` only queues) |

## 5. What must not be lost in the rebuild

- `inspector.js` selection engine (element/region/point/multi, closed shadow DOM,
  no form-value/cookie access) — sound and privacy-conscious.
- `UrlValidator` SSRF/scheme checks before navigation.
- Bearer-token + body-size limits on the local MCP endpoint.
- Clipboard-first packet/prompt export flow.
- CI pipeline that produces a downloadable debug APK artifact.

## 6. Phase 0 exit criteria

| Criterion | Result |
|---|---|
| App builds reproducibly | **PASS** — GitHub Actions run 48848281306, commit `5e879a2`, artifact 16,122,277 bytes |
| Audit distinguishes verified vs assumptions | **PASS** — legend above |
| Redesign begins only after audit documented | **PASS** — this file + `TECHNICAL_AUDIT.md` |
| Build & run current application | **PARTIAL** — build verified on CI; on-device run deferred (no device on host) |
| Real MCP handshake test | **DEFERRED** — needs running app; scheduled in Phase 10 e2e |
| Screenshots captured | **DEFERRED** — needs device; scheduled in Phase 11 |

## 7. Phase plan (maps to spec §14)

0. Audit (this doc) — done.
1. Design tokens + Light/Dark themes + wireframes.
2. App shell: bottom nav Home/Browser/Projects/Activity + AI Connections, honest
   local-only status labelling.
3. BrowserEngine abstraction out of `BrowserScreen`.
4. Inspector/locator: packet schema 2.0, `data-xt-id` candidates.
5. Task composer + export.
6. Room migration + backup.
7. Cloud account + pairing *(needs external account decision — user)*.
8. Cloud MCP server *(needs external account/deployment — user)*.
9. `xt-locator-agent-setup` public repo + installer CLI.
10. End-to-end agent workflow test (includes deferred MCP handshake test).
11. QA/security/performance (includes deferred screenshots).
12. Release + operations.
