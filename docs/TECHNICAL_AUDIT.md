# XT Locator — Technical Audit

Spec: `XT_LOCATOR_PRODUCT_REBUILD_MASTER_SPEC_v5.txt` (v5.0) — Phase 0
Date: 14 Dec 2026
Baseline commit: `5e879a2` (CI run 48848281306, artifact `xt-locator-debug-apk` 16,122,277 B)

**Evidence legend:** `VERIFIED` = read in source / CI output. `ASSUMPTION` = inferred,
not executed. `NOT BUILT` = absent.

---

## 1. Repository & build system

```
xt-locator/
├── .github/workflows/android.yml   # CI: setup-android, JDK 17, Gradle 8.10.2
├── app/build.gradle.kts            # single module, Compose BOM 2024.12.01
├── gradle.properties, settings.gradle.kts, build.gradle.kts
├── testpage/                       # local HTML test page
└── app/src/main/{java,assets,res}
```

- `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`, JDK 17. `VERIFIED`
- Dependencies: Compose BOM 2024.12.01, Material3, NanoHTTPD, kotlinx-coroutines,
  org.json (bundled). **No Room, no DataStore, no WorkManager, no Keystore use,
  no testing libraries at all.** `VERIFIED`
- Release build: `isMinifyEnabled = false` → 16 MB debug APK, 53.5 MB dex across 10
  dex files (slow install). `VERIFIED`
- CI quirks to remember: `android-actions/setup-android@v3` takes
  `cmdline-tools-version`/`packages`, **not** `api-level`; extra step installs
  `platforms;android-35` + `build-tools;35.0.0`; `actions/setup-java@v4` deprecated
  (migrate v5); Node 20 warnings on checkout/setup actions. `VERIFIED`
- Local host has **no** Android SDK/JDK/Gradle/ADB → CI is the only build and test
  path. `VERIFIED`

## 2. Code inventory (Kotlin, 4,092 LOC)

| File | LOC | Role |
|---|---|---|
| `ui/screens/BrowserScreen.kt` | 615 | WebView + inspector host + capture UI **monolith** |
| `AppViewModel.kt` | 454 | God-object ViewModel: nav, projects, captures, MCP lifecycle, export/import |
| `ui/screens/SettingsScreen.kt` | 357 | Single scrolling settings wall |
| `ui/screens/HomeScreen.kt` | 277 | Project list + status card |
| `ui/screens/ProjectEditScreen.kt` | 240 | Project form |
| `ui/screens/CaptureDetailScreen.kt` | 250 | Packet viewer |
| `ui/components/Common.kt` | 213 | XtTopBar, XtCard, Pill, SectionHeader, EmptyState, ConfirmDialog |
| `ui/screens/CapturesScreen.kt` | 139 | History list |
| `mcp/McpServer.kt` | 454 | NanoHTTPD JSON-RPC 2.0, 8 tools |
| `locator/LocatorPacketBuilder.kt` | 165 | packet `schema_version "1.0"` |
| `locator/PromptBuilder.kt` | 126 | clipboard prompt text |
| `security/UrlValidator.kt` | 108 | scheme/host checks |
| `data/XtlDatabase.kt` | 60 | raw SQLiteOpenHelper, 2 tables |
| `data/XtlRepository.kt` | (sync wrappers) | blocking `*Now()` + suspend accessors |
| `data/Prefs.kt` | ~70 | SharedPreferences settings |
| `data/Models.kt` | 39 | `Project`, `Capture` data classes |
| `ui/theme/Theme.kt` | 85 | 2 hardcoded Material color schemes |
| `assets/inspector.js` | 1,141 | in-page inspector (vanilla, closed shadow DOM) |
| `assets/skill/xt-locator/SKILL.md` | ~60 | agent skill, **bundled in APK** |

**No test sources exist anywhere.** `VERIFIED` (`find` returned none)

## 3. Navigation

Sealed interface `Screen` (Home, Browser, Captures, CaptureDetail, Settings,
ProjectEdit) held in `AppViewModel._screen: MutableStateFlow`. `AppRoot.kt` switches
on it; `BackHandler` pops unless Home. No deep links, no `rememberSaveable`
restoration of route, no tab state, no bottom bar. `VERIFIED`

## 4. Persistence

- **SQLite** via `SQLiteOpenHelper` (`xt_locator.db`, v1): `projects`, `captures`
  + 2 indexes. `onUpgrade` is an empty comment — **no migration path**. `VERIFIED`
- `XtlRepository` mixes blocking `projectNow/capturesNow()` (called on main thread
  from MCP handlers) with suspend DAO-style calls. `VERIFIED`
- **SharedPreferences** `xt_locator_prefs`: theme, viewport, screenshots,
  mcpEnabled, mcpPort, **mcpToken stored as plaintext hex**. No encryption
  (Keystore/EncryptedSharedPreferences). `VERIFIED`
- Missing entities per spec Phase 6: Task, ActivityEvent, BrowserSession,
  SyncQueue, CloudAccount, capture screenshots table (paths stored as strings
  only). `NOT BUILT`
- Backup: `allowBackup="false"`; export/import JSON via SAF exists in
  `AppViewModel.exportJsonTo/importJsonFrom`. `VERIFIED`

## 5. Local MCP server (`McpServer.kt`)

| Aspect | Current | Spec requirement |
|---|---|---|
| Transport | HTTP POST `/mcp` (NanoHTTPD), loopback `127.0.0.1` only | Local **+** cloud Streamable HTTP (SSE), internet-reachable |
| Lifecycle | Foreground only, torn down in `onCleared` | Persistent cloud; local diagnostic |
| Protocol | Echoes client `protocolVersion` (default `2025-03-26`) | Target `2026-07-28`, test `2025-03-26` compat |
| Auth | Static bearer token from prefs | OAuth 2.1 + PKCE, audience-bound tokens (cloud) |
| Methods | initialize, ping, tools/list, tools/call | + resources, prompts, session mgmt, Origin checks |
| Tools | 8: `xt_get_status`, `xt_get_active_page`, `xt_get_project_context`, `xt_get_selected_targets`, `xt_list_projects`, `xt_list_captures`, `xt_get_capture`, `xt_highlight_target` | 14-tool surface (write/verify tools, pairing, skill install status) |
| Limits | 1 MiB body, 512 KiB response, selector ≤500 chars, control-char reject | keep |
| Handshake test | **Not run** (needs running app) | Phase 10 |

`VERIFIED` for all rows except handshake test. Note: `xtListProjects`/`xtGetStatus`
call `repo.capturesNow()` inside loops → O(n²) on main thread; fine at small n,
revisit in Phase 6.

## 6. Browser engine

All WebView logic lives in `BrowserScreen.kt` (settings block ~lines 128–140:
desktop/mobile viewport, JS on, DOM storage, no file/content access, mixed content
never). `WebSettings.getDefaultUserAgent()` used for desktop UA. Screenshot capture
via `PictureListener`. Inspector injected after `onPageFinished`, polled ~300 ms for
selection state; `pendingHighlightSelector` consumed from MCP. Renderer crash
handling, error pages, history UI, session restore: **not built** (`ASSUMPTION`
that default WebView behavior applies). No engine abstraction → Phase 3 extracts
`BrowserEngine` interface + WebView host. `VERIFIED` (structure), limitations `NOT BUILT`

## 7. Security posture

- `UrlValidator` (108 LOC) gates navigation: scheme allow-list, localhost/LAN
  handling. `VERIFIED` — behavior not unit-tested.
- **`android:usesCleartextTraffic="true"` globally** — spec allows cleartext only
  for localhost/LAN; needs `network_security_config.xml`. `VERIFIED` (manifest)
- MCP token plaintext in prefs; no Keystore. `VERIFIED`
- Permissions: only `INTERNET` + `ACCESS_NETWORK_STATE`. `VERIFIED`
- `allowBackup="false"`, inspector collects no form values/cookies, MCP read-mostly.
  `VERIFIED`
- No ProGuard/R8 (minify off), no signature/redaction review, no dependency
  vulnerability scan. `NOT BUILT`

## 8. Testing & CI

- **0 unit tests, 0 UI tests, no test dependencies.** `VERIFIED`
- CI = assemble only (`assembleDebug`). No lint gate, no test job, no release job.
  `VERIFIED`
- Reproducible build: **PASS** (same workflow, green at `5e879a2`).

## 9. Agent integration

- `assets/skill/xt-locator/SKILL.md` ships inside the APK — agents cannot install
  it from there. Spec Phase 9 requires a standalone public repo
  **`xt-locator-agent-setup`** with CLI installer + per-client adapters +
  compatibility matrix. `NOT BUILT`
- No installer CLI, no OAuth/device-pair launch flow, no setup link UI. `NOT BUILT`

## 10. Debt register (priority order)

1. `AppViewModel` god object (nav + data + MCP + export) — split in Phases 2/6.
2. `BrowserScreen` monolith — Phase 3.
3. Raw SQLite, no migrations, `*Now()` on main thread — Phase 6 (Room).
4. Plaintext secrets in prefs — Phase 6 (Keystore/DataStore).
5. Global cleartext traffic — Phase 11 (network security config).
6. Protocol version echo instead of pinned negotiation — Phase 8.
7. No tests anywhere — Phases 4–11 (introduce with each feature).
8. Deprecated CI actions (`setup-java@v4`, Node 20) — Phase 12.
9. O(n²) capture listing in MCP handlers — Phase 6.
10. Status honesty: label local MCP as "Local only" — Phase 2.

## 11. Known bug history (fixed, do not regress)

- `BrowserScreen` local `val settings` shadowed `WebView.settings` inside
  `apply {}` → WebSettings calls hit `AppSettings`; fixed at `5e879a2` by renaming
  to `appSettings`.
- `getDefaultUserAgent` is static on `WebSettings`, not `WebView` — fixed same commit.
- API 33+ removed deprecated WebView settings — fixed at `1e930e0`.

## 12. Phase 0 technical exit criteria

| Criterion | Result |
|---|---|
| Repo/build/deps inspected | **PASS** |
| Every screen, nav path, persistence, browser impl audited | **PASS** (§3–6) |
| Local MCP inspected | **PASS** (§5) |
| Real MCP handshake test | **DEFERRED → Phase 10** (no device on host) |
| Bugs/debt/duplication/missing tests identified | **PASS** (§10–11) |
| Screenshots | **DEFERRED → Phase 11** (no device on host) |
| Build reproducible | **PASS** (CI `5e879a2`) |
