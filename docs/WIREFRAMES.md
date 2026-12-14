# XT Locator — Wireframes & Information Architecture

Spec Phase 1 deliverable. ASCII wireframes for the eight target screens, plus the
navigation model implemented in Phase 2. These define the internal design approval
baseline (screenshots/`@Preview` renderings live in `ui/Previews.kt`).

Conventions: `[ ]` tappable · `···` overflow menu · `▼` dropdown ·
`{primary}` = the one primary action per screen.

## Navigation model

```
BottomNavigation (persistent shell, 4 destinations)
├── Home        (activity feed + continue-work)
├── Browser     (full-bleed WebView, engine host)
├── Projects    (project list → Project detail/edit)
└── Activity    (capture/task history → Capture detail)

Top-level destinations OUTSIDE bottom nav (reached from app bar):
├── AI Connections   (app-bar icon on Home/Settings)
├── Settings         (app-bar menu → categorized settings)
├── Task Composer    (modal/full-screen from Browser after selection)
└── Inspect          (overlay mode inside Browser, not a route)
```

Back stack: bottom-nav tabs keep independent state; detail routes push;
Task Composer is dismissible. Deep links: deferred to Phase 11.

---

## 1. Home

Purpose: "What am I working on, and what happened last?" — one primary action:
**continue last project in Browser**.

```
┌──────────────────────────────────┐
│ XT Locator        [◐] [···]      │  ◐ = AI Connections, ··· = Settings
├──────────────────────────────────┤
│  Local status (honest)           │
│  ● Browser idle   ● Local MCP    │  StatusDot + label; never implies cloud
│    off (Local only)              │
├──────────────────────────────────┤
│ Continue                          │
│ ┌──────────────────────────────┐ │
│ │ project-name · url/last page│ │  {primary} tap → Browser(project)
│ │ last capture 2h ago         │ │
│ └──────────────────────────────┘ │
├──────────────────────────────────┤
│ Recent activity                  │
│  ● EDIT  login form · 2h ago     │  → Activity / Capture detail
│  ● FIX   nav spacing · yesterday │
│  [See all →]                     │
├──────────────────────────────────┤
│        [Home][Browser][Projects][Activity] │
└──────────────────────────────────┘
```

Empty state: `EmptyState("No projects yet", "Create a project to start
capturing targets.", "New project")`.

## 2. Browser

Purpose: the page gets the largest area; chrome is minimal.

```
┌──────────────────────────────────┐
│ [←] [ url field ............ ] [↻] │  ← = back to origin tab/root
├──────────────────────────────────┤
│                                  │
│                                  │
│         WebView content          │  full-bleed; viewport mode mobile/desktop
│         (largest area)           │
│                                  │
│                                  │
├──────────────────────────────────┤
│ [Inspect]  [📱/🖥]  [⬆ Screenshot]│  Inspect = toggle overlay (contextual)
└──────────────────────────────────┘
        [Home][Browser][Projects][Activity]
```

- `Inspect` ON → toolbar becomes selection mode: `Done`, count pill, `Create task {primary}`.
- Error page (host unreachable): centered `ErrorState` with Retry + "Open settings".
- Desktop mode toggles 1280 CSS px viewport; mobile = 390 CSS px.

## 3. Inspect (overlay mode inside Browser)

Not a route — `inspector.js` overlay + contextual bottom bar.

```
┌──────────────────────────────────┐
│ ┌─ contextual bar ─────────────┐ │
│ │ ● element  ◇ region  ○ point │ │  tool selector
│ │ multi [ ]   selected (3)     │ │
│ ├──────────────────────────────┤ │
│ │ ✓ #login-form   [data-xt-id] │ │  selection rows (read-only DOM facts)
│ │ ✓ header.nav                │ │
│ │ [+ Add point]                │ │
│ │ {Create task}      [Clear]   │ │  {primary} → Task Composer
│ └──────────────────────────────┘ │
└──────────────────────────────────┘
```

## 4. Task Composer

Purpose: turn selection + intent into a packet. One primary action: **Create task**.

```
┌──────────────────────────────────────┐
│  toolbar · address · [Inspect]       │  browser stays behind composer
├──────────────────────────────────────┤
│ (Edit|Fix|Add|Inspect)   3 targets   │  segmented modes, labels, count
│ insertion (only when Add)            │  before|after|inside|overlay|…
│ Page: example.com/login              │  current page name
│  ✓ Save button        [Remove]       │  from Inspect selection
│  ✓ #login-form        [Remove]       │
├──────────────────────────────────────┤
│ [Note / instruction]   [Advanced]    │  toggles
│ ┌ note (optional) ─────────────────┐ │  suggested title + [Use]
│ │ Suggested: Edit Save button      │ │  shown only while note is blank
│ ├ instruction (optional) ──────────┤ │
│ │ What should change?              │ │
│ ├ Priority (Low|Normal|High) ──────┤ │  default Normal
│ ├ Include screenshot        [on/off]│ │  gated by Settings switch
│ └──────────────────────────────────┘ │
│                  [Create task]        │  primary
│        [Copy packet] [Send to agent] │  secondary → clipboard / share sheet
│ ┌ Advanced Details (collapsible) ───┐ │  live packet JSON, monospace
│ │ {"schema":"xt-locator-capture"…}  │ │  schema 2.0 preview
│ └──────────────────────────────────┘ │
└──────────────────────────────────────┘
```

- Suggested title derives from mode + first selection label; tapping **Use**
  fills the note field and never overwrites typed text.
- Screenshot is per-capture and disabled when the global Settings switch is off.
- **Send to agent** shares the packet via the Android share sheet (text/plain);
  local MCP has no push channel — Send is a plain share intent.
- Sample CLI: `tools/parse_packet.py` validates a copied packet
  (exit 0 = valid, 2 = bad JSON, 3 = schema problems).

## 5. Projects

Purpose: manage project memory. One primary action: **New project**.

```
┌──────────────────────────────────┐
│ Projects                  [+]   │  + = {primary}
├──────────────────────────────────┤
│ [Search projects...]            │
│ ┌──────────────────────────────┐│
│ │ my-web-app        12 captures││  → Project detail
│ │ react · opened 2h ago       ││
│ ├──────────────────────────────┤│
│ │ marketing-site    3 captures ││
│ └──────────────────────────────┘│
├──────────────────────────────────┤
│        [Home][Browser][Projects][Activity] │
└──────────────────────────────────┘
```

Project detail/edit = full-screen form (framework, tokens, rules, repo hint,
base URL) with Save + Archive/Delete in overflow (destructive → ConfirmDialog).

## 6. Activity

Purpose: chronological history of captures and task events. One primary action:
**filter** (chips).

```
┌──────────────────────────────────┐
│ Activity                  [⌖]   │  ⌖ = filter
├──────────────────────────────────┤
│ [All] [Tasks] [Captures] [Mine] │  filter chips
│ ── Today ─────────────────────  │
│ ● EDIT  login form    my-web-app│  → Capture detail
│ ● FIX   nav spacing   2h ago    │
│ ── Yesterday ─────────────────  │
│ ● ADD   pricing table           │
├──────────────────────────────────┤
│        [Home][Browser][Projects][Activity] │
└──────────────────────────────────┘
```

## 7. AI Connections

Purpose: honest connection status + one primary action: **Copy Agent Setup**.

```
┌──────────────────────────────────┐
│ [←] AI Connections               │
├──────────────────────────────────┤
│ Connection status               │
│  ● Local MCP        Running      │  real local state (health-checked)
│    http://127.0.0.1:8765 · Local │  explicit "Local only — not cloud"
│  ● Cloud MCP        Not set up   │  never shown as Connected
│  ● Device pairing   Not paired   │
├──────────────────────────────────┤
│ Setup your agent                │
│ ┌──────────────────────────────┐│
│ │ github.com/crizaaq2/         ││
│ │ xt-locator-agent-setup       ││
│ └──────────────────────────────┘│
│ [Copy Agent Setup Instruction]  │  {primary}
│ Guided checks:                  │
│  ✓ Repository read             │  honest check states only
│  ○ Client detected             │
│  ○ MCP config added            │
│  ○ Skill installed             │
│  ○ OAuth completed             │
│  ○ tools/list verified         │
├──────────────────────────────────┤
│ [Open OAuth / Pair device]      │  enabled only when cloud is configured
└──────────────────────────────────┘
```

## 8. Settings (categorized — no card wall)

Purpose: grouped rows, each category its own section; advanced behind disclosure.

```
┌──────────────────────────────────┐
│ [←] Settings                     │
├──────────────────────────────────┤
│ Appearance                       │
│  Theme        [Dark ▼]           │  system/light/dark
│  Viewport     [Mobile ▼]         │
├──────────────────────────────────┤
│ Browser                          │
│  Screenshots  [●]                │
├──────────────────────────────────┤
│ MCP (Local)                      │
│  Enable       [●]                │
│  Port         8765               │
│  Token        [Regenerate] [Copy]│
│  ⚠ Local only — runs while app   │  honest disclosure
│    is in the foreground          │
├──────────────────────────────────┤
│ Data                             │
│  Export JSON  [→]                │
│  Import JSON  [←]                │
│  Clear all    [⚠]                │  → ConfirmDialog
├──────────────────────────────────┤
│ About                            │
│  Version 1.0.0 · WebView …       │
└──────────────────────────────────┘
```

---

## Design rules enforced by this IA

1. **One primary action per screen** — labeled `{primary}` above; it must be the
   visually strongest control.
2. **No crowded Settings wall** — 6 short categories instead of one long card stack.
3. **Honest status** — every status dot maps to a real local health check or an
   explicit "Not set up"; `StatusDot` + text label always paired.
4. **Browser dominance** — browser chrome ≤ ~15% of screen height outside inspect.
5. **Contextual inspector** — selection UI appears only when Inspect is ON.
6. **Small-screen check** — all rows wrap at 320 dp width; touch targets ≥ 48 dp
   (`XtTouch.min`); tested in Phase 11.
