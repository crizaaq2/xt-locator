---
name: xt-locator
description: Use XT Locator's MCP tools or pasted locator packets to identify exact website page regions, implement visual EDIT/FIX/ADD requests in the source repository, maintain stable data-xt-id attributes on important UI components, and verify the result in the browser.
---

# XT Locator Skill

## Use this skill when

Use this workflow when the user refers to an XT Locator capture, locator packet, selected target, active browser page, highlighted region, visual EDIT/FIX/ADD request, or asks to make a website XT Locator-ready. Also use it when creating or substantially modifying a website in a project that has XT Locator rules.

Do not call XT Locator for unrelated tasks without a relevant project or browser context.

## 1. Retrieve context first

When XT Locator MCP is connected:

1. Call `xt_get_status`.
2. Call `xt_get_active_page` when a page is open.
3. Call `xt_get_project_context` for the active project.
4. Call `xt_get_selected_targets` or retrieve the specific saved capture.
5. Confirm project identity, page URL/route, capture ID, target count, and freshness before editing.
6. Keep project context separate. Never combine one project's capture with another project's repository or design rules.

If the user pasted a locator packet, use that packet. Do not claim MCP is connected when it is not.

## 2. Resolve the visual target to source code

Treat runtime IDs and `data-xt-id` as useful locator evidence, not guaranteed source filenames or line numbers.

Use the packet's:
- route and page title;
- semantic ID and existing test IDs;
- accessible role and name;
- DOM ancestry and nearby siblings;
- stable instance key for repeated items;
- geometry and viewport/scroll data;
- optional screenshot or user note.

Then inspect the smallest relevant set of repository files and map the target to the relevant component. Do not perform a broad repository search when the packet provides a clear component identity. If multiple source components are plausible, explain the ambiguity rather than guessing.

For ADD on empty space, locate the nearest meaningful parent/container and use the insertion relationship in the packet. Never pretend that a blank region is already a DOM element.

If the capture is stale, the page route differs, or target confidence is low, ask the user to refresh/reselect or confirm the intended target.

## 3. Implement carefully

- Follow the existing framework, component architecture, style system, responsive breakpoints, and design tokens.
- Make durable source-code changes, not only temporary browser CSS changes.
- Preserve unrelated behavior and components.
- For FIX, identify the cause before changing code.
- For ADD, use the specified before/after/inside/overlay/blank-region relationship.
- Preserve accessibility, keyboard interactions, and responsive behavior.
- Avoid unnecessary refactors.

## 4. Stable IDs for new and updated websites

When creating a new website, or when adding/reworking important components, add stable `data-xt-id` attributes to important page landmarks and reusable interactive UI. Do not add IDs to every DOM node.

Examples:

```html
<header data-xt-id="site.header">
  <nav data-xt-id="site.primary-navigation"></nav>
</header>

<main data-xt-id="dashboard.main">
  <section data-xt-id="dashboard.results-section"></section>
  <button data-xt-id="dashboard.save-button">Save</button>
</main>

<article data-xt-id="students.row-card" data-xt-key="student_8f31">
  ...
</article>
```

Rules:

- Use readable, stable, semantic, lowercase dot-separated names.
- Namespace by page/feature/component, e.g. `settings.profile.save-button`.
- Keep identifiers unique within their intended page/component scope.
- For repeated records, pair the component identifier with a stable, non-sensitive key.
- Never put a person's name, email, phone, password, personal data, or secrets in an attribute.
- Never use array indexes, per-render random IDs, timestamps, user-entered content, CSS class strings, or screen coordinates as permanent IDs.
- Preserve existing `id`, `data-testid`, `data-cy`, `aria-*`, and other project conventions. Do not overwrite them.
- Add identifiers to important landmarks, section roots, forms, tables, cards, navigation items, buttons, and reusable components that are likely to be edited.
- Keep the application fully functional when XT Locator is absent.

For an existing codebase, do not mass-instrument every element. Add IDs only to relevant components when making a safe requested change, or propose a small reviewable "Prepare Project for XT Locator" change.

## 5. Verify the result

1. Run relevant tests, lint, and build commands available in the project.
2. Refresh the browser only when safe; ask approval if unsaved data could be lost.
3. If MCP is available, ask XT Locator to re-resolve/highlight the original target.
4. Check the actual viewport and a narrow/mobile viewport when layout is affected.
5. Compare before/after when a baseline exists and screenshot sharing is authorized.
6. Report what changed and which checks passed or failed.
7. Never claim live browser verification unless the page was actually inspected.

## 6. Safe tool usage

- Read-only tools may be used to inspect page/project context.
- Highlighting and scrolling are visible browser actions; use them only for the requested target.
- Ask approval before screenshot sharing, refresh/navigation that could lose data, or other state-changing operations.
- Never request or expose cookies, passwords, localStorage secrets, session tokens, or raw form values.
- Never use XT Locator MCP as a shell, unrestricted filesystem, or arbitrary JavaScript execution channel.

## 7. If MCP is unavailable

Use the pasted locator packet, exported JSON, or screenshot that the user supplied. Explain only the missing context that materially affects confidence. Continue when the target is sufficiently clear.
