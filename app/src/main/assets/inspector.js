/*
 * XT Locator in-page inspector.
 *
 * Injected by the Android host after page load. Deliberately vanilla, dependency
 * free and defensive: no frameworks, no network access, no storage access, no
 * form values, no cookies. It only reads structural DOM data for the selected
 * targets and draws an overlay inside a closed Shadow DOM.
 */
(function () {
  "use strict";
  if (window.__xtLocatorInstalled) return;
  window.__xtLocatorInstalled = true;

  var VERSION = "2.0.0";
  var MAX_TARGETS = 50;
  var state = {
    active: false,
    tool: "element",
    multi: false,
    selections: [],
    generation: 0,
    hoverEl: null,
    drag: null,
    suppressClick: false,
    history: [],
    resize: null,
    seq: 0
  };

  var host = null;
  var root = null;
  var hoverBox = null;
  var hoverLabel = null;
  var selLayer = null;
  var regionBox = null;
  var previousTouchAction = null;
  var rafScheduled = false;
  var flashTimer = 0;

  function ensureOverlay() {
    if (host && document.documentElement.contains(host)) return;
    host = document.createElement("div");
    host.setAttribute("data-xt-locator-overlay", "1");
    host.setAttribute("aria-hidden", "true");
    host.style.cssText =
      "all:initial;position:fixed;left:0;top:0;width:0;height:0;z-index:2147483646;pointer-events:none;";
    try {
      root = host.attachShadow({ mode: "open" });
    } catch (e) {
      root = host;
    }
    var style = document.createElement("style");
    style.textContent = [
      ".box{position:fixed;box-sizing:border-box;border:2px solid #4F8CFF;",
      "background:rgba(79,140,255,0.13);border-radius:2px;pointer-events:none;}",
      ".hover{position:fixed;box-sizing:border-box;border:1.5px dashed #7BE0C3;",
      "background:rgba(123,224,195,0.10);border-radius:2px;pointer-events:none;}",
      ".region{position:fixed;box-sizing:border-box;border:2px dashed #FFC466;",
      "background:rgba(255,196,102,0.13);border-radius:2px;pointer-events:none;}",
      ".flash{position:fixed;box-sizing:border-box;border:3px solid #7BE0C3;",
      "background:rgba(123,224,195,0.18);border-radius:3px;pointer-events:none;}",
      ".label{position:fixed;box-sizing:border-box;max-width:320px;padding:3px 6px;",
      "border-radius:4px;background:#0B1020;color:#E8EDF9;font:600 11px/1.35 ",
      "-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;",
      "white-space:nowrap;overflow:hidden;text-overflow:ellipsis;pointer-events:none;",
      "box-shadow:0 2px 8px rgba(0,0,0,0.35);}",
      ".badge{position:fixed;min-width:18px;height:18px;padding:0 4px;border-radius:9px;",
      "background:#4F8CFF;color:#06132E;font:700 11px/18px -apple-system,",
      "BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;text-align:center;",
      "pointer-events:none;box-shadow:0 1px 4px rgba(0,0,0,0.4);}",
      ".handle{position:fixed;box-sizing:border-box;width:22px;height:22px;",
      "margin:-11px 0 0 -11px;border-radius:50%;background:#FFFFFF;",
      "border:2px solid #4F8CFF;pointer-events:auto;cursor:grab;",
      "box-shadow:0 1px 4px rgba(0,0,0,0.4);}"
    ].join("");
    root.appendChild(style);
    hoverBox = document.createElement("div");
    hoverBox.className = "hover";
    hoverBox.style.display = "none";
    root.appendChild(hoverBox);
    hoverLabel = document.createElement("div");
    hoverLabel.className = "label";
    hoverLabel.style.display = "none";
    root.appendChild(hoverLabel);
    regionBox = document.createElement("div");
    regionBox.className = "region";
    regionBox.style.display = "none";
    root.appendChild(regionBox);
    selLayer = document.createElement("div");
    root.appendChild(selLayer);
    document.documentElement.appendChild(host);
  }

  function removeOverlay() {
    if (host && host.parentNode) host.parentNode.removeChild(host);
    host = null;
    root = null;
    hoverBox = null;
    hoverLabel = null;
    selLayer = null;
    regionBox = null;
  }

  function setRect(el, rect) {
    if (!el) return;
    el.style.left = Math.round(rect.left) + "px";
    el.style.top = Math.round(rect.top) + "px";
    el.style.width = Math.max(0, Math.round(rect.width)) + "px";
    el.style.height = Math.max(0, Math.round(rect.height)) + "px";
    el.style.display = "block";
  }

  function hide(el) {
    if (el) el.style.display = "none";
  }

  function emit(type, extra) {
    var bridge = window.XTNative;
    if (!bridge || typeof bridge.postEvent !== "function") return;
    try {
      var payload = {
        v: 2,
        type: type,
        generation: state.generation,
        count: state.selections.length
      };
      if (extra) {
        for (var key in extra) {
          if (Object.prototype.hasOwnProperty.call(extra, key)) payload[key] = extra[key];
        }
      }
      bridge.postEvent(JSON.stringify(payload));
    } catch (e) {
      // never throw from the bridge boundary
    }
  }

  function newRuntimeId() {
    state.seq++;
    return "rt-" + state.seq.toString(36) + "-" + Date.now().toString(36);
  }

  function matchCount(selector) {
    if (!selector) return -1;
    try {
      return document.querySelectorAll(selector).length;
    } catch (e) {
      return -1;
    }
  }

  function locatorCandidates(el) {
    var out = [];
    function push(strategy, selector, stable) {
      if (!selector) return;
      var count = matchCount(selector);
      out.push({
        strategy: strategy,
        selector: selector,
        match_count: count,
        unique: count === 1,
        stable: stable === true
      });
    }
    var xtId = el.getAttribute("data-xt-id");
    if (xtId) push("data-xt-id", '[data-xt-id="' + cssAttr(xtId) + '"]', true);
    if (el.id && /^[A-Za-z_][A-Za-z0-9_-]{0,63}$/.test(el.id)) {
      push("html-id", idSelector(el.id), true);
    }
    var testAttr = el.getAttribute("data-testid") || el.getAttribute("data-test") || el.getAttribute("data-cy");
    if (testAttr) {
      var attrName = el.getAttribute("data-testid") ? "data-testid"
        : (el.getAttribute("data-test") ? "data-test" : "data-cy");
      push("test-id", "[" + attrName + '="' + cssAttr(testAttr) + '"]', true);
    }
    var role = implicitRole(el, el.tagName.toLowerCase());
    var name = accessibleName(el);
    if (role && role !== "generic" && name && name.length <= 80) {
      push("role-name", '[role="' + cssAttr(role) + '"][aria-label="' + cssAttr(name) + '"]', false);
    }
    push("css-path", cssSelector(el), false);
    return out;
  }

  function confidenceFor(candidates, context) {
    context = context || {};
    var usable = [];
    candidates.forEach(function (c) {
      if (c.selector && c.match_count > 0) usable.push(c);
    });
    var primary = usable.length > 0 ? usable[0] : null;
    if (primary && primary.match_count > 1) {
      return {
        level: "ambiguous",
        reasons: [primary.strategy + " matches " + primary.match_count + " elements — refine the target"]
      };
    }
    var stableUnique = usable.filter(function (c) {
      return c.unique && c.stable;
    });
    if (stableUnique.length > 0) {
      return {
        level: "high",
        reasons: ["unique " + stableUnique[0].strategy + " matches this element only"]
      };
    }
    var uniqueSel = usable.filter(function (c) { return c.unique; });
    var signals = 0;
    if (context.name) signals++;
    if (context.role && context.role !== "generic") signals++;
    if (context.text) signals++;
    if (uniqueSel.length >= 2) {
      return {
        level: "medium",
        reasons: [uniqueSel.length + " independent selectors match this element"]
      };
    }
    if (uniqueSel.length === 1 && signals >= 1) {
      return {
        level: "medium",
        reasons: ["unique structural selector plus accessible name/role"]
      };
    }
    return {
      level: "low",
      reasons: [uniqueSel.length === 0
        ? "no unique selector — geometry/DOM path only"
        : "single structural selector without corroborating name/role"]
    };
  }

  function captureBaseline(el) {
    if (!el || el.nodeType !== 1) return null;
    var rect = el.getBoundingClientRect();
    var css = "";
    try { css = cssSelector(el); } catch (e) { css = ""; }
    return {
      css: css,
      width: Math.round(rect.width),
      height: Math.round(rect.height)
    };
  }

  function pushHistory(entry) {
    if (!state.active) return;
    state.history.push(entry);
    if (state.history.length > 100) state.history.shift();
  }

  function revalidateTarget(target, selection) {
    var reasons = [];
    if (selection.kind === "element") {
      var el = selection.el;
      if (!el || !el.isConnected) {
        reasons.push("element detached from the document");
      } else {
        var baseline = selection.baseline;
        if (baseline && baseline.css) {
          var current = "";
          try { current = cssSelector(el); } catch (e) { current = ""; }
          if (current && current !== baseline.css) {
            reasons.push("element structure changed since capture");
          }
        }
        if (baseline && typeof baseline.width === "number") {
          var rect = el.getBoundingClientRect();
          if (Math.abs(rect.width - baseline.width) > 4 || Math.abs(rect.height - baseline.height) > 4) {
            reasons.push("element size changed since capture");
          }
        }
      }
    } else if (selection.kind === "point") {
      if (selection.el && !selection.el.isConnected) {
        reasons.push("underlying element detached since capture");
      }
    }
    target.stale = reasons.length > 0;
    target.stale_reasons = reasons;
  }

  function collapse(value, max) {
    if (value === null || value === undefined) return "";
    var text = String(value).replace(/\s+/g, " ").trim();
    if (max && text.length > max) text = text.slice(0, max);
    return text;
  }

  function sanitizeUrl(value) {
    if (!value) return "";
    try {
      var url = new URL(value, location.href);
      if (url.protocol !== "http:" && url.protocol !== "https:") return "";
      return (url.pathname + (url.search || "")).slice(0, 200);
    } catch (e) {
      return "";
    }
  }

  function sanitizePageUrl(raw) {
    try {
      var url = new URL(raw);
      var params = new URLSearchParams(url.search || "");
      var redacted = [];
      var keys = [];
      params.forEach(function (_, key) {
        if (/token|secret|password|passwd|session|auth|apikey|api_key|signature|sig|jwt|code/i.test(key)) {
          keys.push(key);
        }
      });
      keys.forEach(function (key) {
        var value = params.get(key);
        if (value !== null) {
          params.set(key, "redacted");
          redacted.push(key);
        }
      });
      var search = params.toString();
      var result = url.origin + url.pathname + (search ? "?" + search : "") +
        (url.hash && /^#!?\//.test(url.hash) ? url.hash : "");
      return result.slice(0, 1500);
    } catch (e) {
      return String(raw || "").slice(0, 1500);
    }
  }

  function routeOf(raw) {
    try {
      var url = new URL(raw);
      var route = url.pathname;
      if (url.hash && /^#!?\//.test(url.hash)) route += url.hash;
      return route.slice(0, 1000);
    } catch (e) {
      return "";
    }
  }

  function cssAttr(value) {
    return String(value).replace(/\\/g, "\\\\").replace(/"/g, '\\"');
  }

  function idSelector(value) {
    if (/^[A-Za-z_][A-Za-z0-9_-]*$/.test(value)) return "#" + value;
    return '[id="' + cssAttr(value) + '"]';
  }

  function isUnique(selector, el) {
    try {
      var found = document.querySelectorAll(selector);
      return found.length === 1 && found[0] === el;
    } catch (e) {
      return false;
    }
  }

  function absoluteSelector(el) {
    var parts = [];
    var cur = el;
    var depth = 0;
    while (cur && cur.nodeType === 1 && depth < 60) {
      var tag = cur.tagName.toLowerCase();
      if (tag === "html") {
        parts.unshift("html");
        break;
      }
      var index = 1;
      var sib = cur;
      while ((sib = sib.previousElementSibling)) {
        if (sib.tagName === cur.tagName) index++;
      }
      parts.unshift(tag + ":nth-of-type(" + index + ")");
      cur = cur.parentElement;
      depth++;
    }
    return parts.join(" > ");
  }

  function cssSelector(el) {
    if (!el || el.nodeType !== 1) return "";
    var xtId = el.getAttribute("data-xt-id");
    if (xtId) {
      var xtSel = '[data-xt-id="' + cssAttr(xtId) + '"]';
      if (isUnique(xtSel, el)) return xtSel;
    }
    if (el.id) {
      var byId = idSelector(el.id);
      if (isUnique(byId, el)) return byId;
    }
    var testId = el.getAttribute("data-testid");
    if (testId) {
      var tSel = '[data-testid="' + cssAttr(testId) + '"]';
      if (isUnique(tSel, el)) return tSel;
    }
    var cy = el.getAttribute("data-cy");
    if (cy) {
      var cSel = '[data-cy="' + cssAttr(cy) + '"]';
      if (isUnique(cSel, el)) return cSel;
    }

    var parts = [];
    var cur = el;
    var depth = 0;
    while (cur && cur.nodeType === 1 && depth < 8) {
      var xt = cur.getAttribute("data-xt-id");
      if (xt) {
        parts.unshift('[data-xt-id="' + cssAttr(xt) + '"]');
        break;
      }
      if (cur.id) {
        parts.unshift(idSelector(cur.id));
        break;
      }
      var tag = cur.tagName.toLowerCase();
      var index = 1;
      var sibling = cur;
      while ((sibling = sibling.previousElementSibling)) {
        if (sibling.tagName === cur.tagName) index++;
      }
      parts.unshift(tag + ":nth-of-type(" + index + ")");
      cur = cur.parentElement;
      depth++;
    }
    var selector = parts.join(" > ");
    if (selector && isUnique(selector, el)) return selector;
    return absoluteSelector(el);
  }

  function xpathFor(el) {
    if (!el || el.nodeType !== 1) return "";
    var parts = [];
    var cur = el;
    var depth = 0;
    while (cur && cur.nodeType === 1 && depth < 60) {
      var tag = cur.tagName.toLowerCase();
      if (tag === "html") {
        parts.unshift("html[1]");
        break;
      }
      var index = 1;
      var sib = cur;
      while ((sib = sib.previousElementSibling)) {
        if (sib.tagName === cur.tagName) index++;
      }
      parts.unshift(tag + "[" + index + "]");
      cur = cur.parentElement;
      depth++;
    }
    return "/" + parts.join("/");
  }

  function domPath(el) {
    var parts = [];
    var cur = el;
    var depth = 0;
    while (cur && cur.nodeType === 1 && depth < 60) {
      var tag = cur.tagName.toLowerCase();
      if (tag === "html") {
        parts.unshift("html");
        break;
      }
      var index = 1;
      var sib = cur;
      while ((sib = sib.previousElementSibling)) {
        if (sib.tagName === cur.tagName) index++;
      }
      parts.unshift(tag + ":nth-of-type(" + index + ")");
      cur = cur.parentElement;
      depth++;
    }
    return parts;
  }

  function implicitRole(el, tag) {
    var explicit = el.getAttribute("role");
    if (explicit) return collapse(explicit, 60);
    var map = {
      a: el.hasAttribute("href") ? "link" : "generic",
      button: "button",
      select: "combobox",
      textarea: "textbox",
      img: "img",
      nav: "navigation",
      main: "main",
      header: "banner",
      footer: "contentinfo",
      aside: "complementary",
      form: "form",
      table: "table",
      ul: "list",
      ol: "list",
      li: "listitem",
      h1: "heading",
      h2: "heading",
      h3: "heading",
      h4: "heading",
      h5: "heading",
      h6: "heading",
      dialog: "dialog",
      input: (function () {
        var type = (el.getAttribute("type") || "text").toLowerCase();
        if (type === "checkbox") return "checkbox";
        if (type === "radio") return "radio";
        if (type === "range") return "slider";
        if (type === "search") return "searchbox";
        if (type === "button" || type === "submit" || type === "reset") return "button";
        return "textbox";
      })()
    };
    return map[tag] || "generic";
  }

  function textFor(el) {
    try {
      var tag = el.tagName;
      if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT" || tag === "OPTION") return "";
      return collapse(el.innerText || el.textContent || "", 180);
    } catch (e) {
      return "";
    }
  }

  function accessibleName(el) {
    var aria = el.getAttribute("aria-label");
    if (aria) return collapse(aria, 140);
    var labelledBy = el.getAttribute("aria-labelledby");
    if (labelledBy) {
      var names = [];
      labelledBy.split(/\s+/).slice(0, 4).forEach(function (id) {
        var ref = document.getElementById(id);
        if (ref) {
          var value = collapse(ref.innerText || ref.textContent || "", 80);
          if (value) names.push(value);
        }
      });
      if (names.length) return names.join(" ").slice(0, 140);
    }
    if (el.id) {
      try {
        var label = document.querySelector('label[for="' + cssAttr(el.id) + '"]');
        if (label) {
          var labelText = collapse(label.innerText || "", 140);
          if (labelText) return labelText;
        }
      } catch (e) {
        /* ignore */
      }
    }
    var closestLabel = el.closest ? el.closest("label") : null;
    if (closestLabel) {
      var closestText = collapse(closestLabel.innerText || "", 140);
      if (closestText) return closestText;
    }
    var alt = el.getAttribute("alt");
    if (alt) return collapse(alt, 140);
    var title = el.getAttribute("title");
    if (title) return collapse(title, 140);
    var placeholder = el.getAttribute("placeholder");
    if (placeholder) return collapse(placeholder, 140);
    var text = textFor(el);
    if (text) return text.slice(0, 140);
    return "";
  }

  function labelFor(el) {
    var name = accessibleName(el);
    if (name) return name;
    var xt = el.getAttribute("data-xt-id");
    if (xt) return xt;
    if (el.id) return el.tagName.toLowerCase() + "#" + el.id;
    var testId = el.getAttribute("data-testid");
    if (testId) return el.tagName.toLowerCase() + "[" + testId + "]";
    return el.tagName.toLowerCase();
  }

  function testIdOf(el) {
    return el.getAttribute("data-testid") || el.getAttribute("data-test") ||
      el.getAttribute("data-cy") || "";
  }

  function attributesFor(el) {
    var names = [
      "id", "class", "name", "type", "role", "aria-label", "aria-labelledby",
      "aria-describedby", "aria-expanded", "aria-controls", "aria-current",
      "alt", "title", "placeholder", "for", "target", "rel", "disabled",
      "readonly", "required", "multiple", "data-testid", "data-test", "data-cy",
      "data-xt-id", "data-xt-key", "data-state"
    ];
    var out = {};
    names.forEach(function (name) {
      var value = el.getAttribute(name);
      if (value === null) return;
      if (name === "class") {
        value = collapse(value, 120);
      } else {
        value = collapse(value, 160);
      }
      if (value) out[name] = value;
    });
    ["href", "src"].forEach(function (name) {
      var value = el.getAttribute(name);
      if (value) {
        var safe = sanitizeUrl(value);
        if (safe) out[name + "_path"] = safe;
      }
    });
    return out;
  }

  function stateFor(el) {
    return {
      disabled: !!(el.disabled || el.getAttribute("aria-disabled") === "true"),
      checked: el.checked === true || el.getAttribute("aria-checked") === "true",
      selected: el.getAttribute("aria-selected") === "true",
      expanded: el.getAttribute("aria-expanded") === "true",
      hidden: el.hidden === true || el.getAttribute("aria-hidden") === "true",
      invalid: el.getAttribute("aria-invalid") === "true"
    };
  }

  function geometryFor(el) {
    var rect = el.getBoundingClientRect();
    var style = window.getComputedStyle(el);
    var visible = style.display !== "none" && style.visibility !== "hidden" &&
      (rect.width > 0 || rect.height > 0);
    return {
      rect: {
        x: Math.round(rect.left),
        y: Math.round(rect.top),
        width: Math.round(rect.width),
        height: Math.round(rect.height)
      },
      page_rect: {
        x: Math.round(rect.left + window.scrollX),
        y: Math.round(rect.top + window.scrollY),
        width: Math.round(rect.width),
        height: Math.round(rect.height)
      },
      in_viewport: rect.bottom > 0 && rect.right > 0 &&
        rect.top < window.innerHeight && rect.left < window.innerWidth,
      visible: visible,
      viewport: {
        width: window.innerWidth,
        height: window.innerHeight,
        dpr: window.devicePixelRatio || 1,
        scroll_x: Math.round(window.scrollX),
        scroll_y: Math.round(window.scrollY)
      }
    };
  }

  var STYLE_PROPS = [
    "display", "position", "color", "background-color", "font-family",
    "font-size", "font-weight", "line-height", "letter-spacing", "text-align",
    "padding", "margin", "border-radius", "border", "box-shadow", "width",
    "height", "gap", "flex-direction", "justify-content", "align-items",
    "grid-template-columns", "opacity", "overflow", "z-index"
  ];

  function styleFor(el) {
    var computed = window.getComputedStyle(el);
    var out = {};
    STYLE_PROPS.forEach(function (prop) {
      var value = computed.getPropertyValue(prop);
      if (value && value !== "none" && value !== "normal" && value !== "auto" &&
          value !== "0px") {
        out[prop.replace(/-([a-z])/g, function (_, ch) { return ch.toUpperCase(); })] =
          collapse(value, 90);
      }
    });
    return out;
  }

  function ancestorsFor(el) {
    var out = [];
    var cur = el.parentElement;
    var depth = 0;
    while (cur && cur.nodeType === 1 && depth < 6) {
      var tag = cur.tagName.toLowerCase();
      if (tag === "html") break;
      out.push({
        tag: tag,
        id: cur.id || "",
        xt_id: cur.getAttribute("data-xt-id") || "",
        test_id: testIdOf(cur),
        role: implicitRole(cur, tag),
        classes: collapse(cur.className || "", 90),
        selector: cssSelector(cur)
      });
      cur = cur.parentElement;
      depth++;
    }
    return out;
  }

  function siblingsFor(el) {
    var out = [];
    if (!el.parentElement) return out;
    var siblings = el.parentElement.children;
    var index = Array.prototype.indexOf.call(siblings, el);
    var start = Math.max(0, index - 3);
    var end = Math.min(siblings.length - 1, index + 3);
    for (var i = start; i <= end; i++) {
      if (i === index) continue;
      var sib = siblings[i];
      if (!sib || sib.nodeType !== 1) continue;
      out.push({
        tag: sib.tagName.toLowerCase(),
        label: collapse(labelFor(sib), 70),
        xt_id: sib.getAttribute("data-xt-id") || "",
        test_id: testIdOf(sib)
      });
      if (out.length >= 6) break;
    }
    return out;
  }

  function fnv(value) {
    var hash = 0x811c9dc5;
    for (var i = 0; i < value.length; i++) {
      hash ^= value.charCodeAt(i);
      hash = (hash * 0x01000193) >>> 0;
    }
    return ("00000000" + hash.toString(16)).slice(-8);
  }

  function elementTarget(el) {
    if (!el || el.nodeType !== 1) return null;
    var tag = el.tagName.toLowerCase();
    var locators = { css: cssSelector(el), xpath: xpathFor(el) };
    var geometry = geometryFor(el);
    var label = labelFor(el);
    var fingerprint = fnv([
      tag, el.id || "", el.getAttribute("data-xt-id") || "", testIdOf(el),
      locators.css, geometry.rect.width + "x" + geometry.rect.height
    ].join("|"));
    var name = accessibleName(el);
    var role = implicitRole(el, tag);
    var candidates = locatorCandidates(el);
    var confidence = confidenceFor(candidates, {
      name: name,
      role: role,
      text: textFor(el)
    });
    locators.candidates = candidates;
    var selectorCandidates = [];
    candidates.forEach(function (c) {
      if (c.selector) selectorCandidates.push(c.selector);
    });
    return {
      kind: "element",
      target_type: "element",
      tag: tag,
      role: role,
      accessible_name: name,
      label: label,
      text: textFor(el),
      semantic_id: el.getAttribute("data-xt-id") || el.id || testIdOf(el) || "",
      xt_id: el.getAttribute("data-xt-id") || "",
      test_id: testIdOf(el),
      html_id: el.id || "",
      runtime_target_id: "",
      stable_instance_key: el.getAttribute("data-xt-key") ||
        el.getAttribute("data-key") || "",
      attributes: attributesFor(el),
      locators: locators,
      selector_candidates: selectorCandidates,
      confidence: confidence,
      stale: false,
      stale_reasons: [],
      dom_path: domPath(el),
      ancestors: ancestorsFor(el),
      nearby_siblings: siblingsFor(el),
      geometry: geometry,
      computed_style: styleFor(el),
      state: stateFor(el),
      frame: { is_top: window.top === window, path: location.pathname },
      fingerprint: fingerprint
    };
  }

  function pickElement(x, y) {
    var el = document.elementFromPoint(x, y);
    if (el && host && (el === host || host.contains(el))) return null;
    return el;
  }

  function selectionLabel(selection) {
    if (selection.kind === "region") {
      return "Region " + Math.round(selection.rectPage.width) + "x" +
        Math.round(selection.rectPage.height);
    }
    if (selection.kind === "point") {
      var at = selection.el ? labelFor(selection.el) : "page point";
      return "Point at " + at;
    }
    return selection.el ? labelFor(selection.el) : "Element";
  }

  function selectionSignature(selection) {
    if (selection.kind === "region") {
      return "region|" + Math.round(selection.rectPage.x) + "," +
        Math.round(selection.rectPage.y) + "," +
        Math.round(selection.rectPage.width) + "," +
        Math.round(selection.rectPage.height);
    }
    if (selection.kind === "point") {
      return "point|" + Math.round(selection.xPage) + "," + Math.round(selection.yPage);
    }
    if (!selection.el) return "element|none";
    return "element|" + cssSelector(selection.el);
  }

  function addSelection(selection) {
    if (!state.active) return;
    if (!selection) return;
    if (!state.multi && state.selections.length > 0) {
      pushHistory({ op: "clear", selections: state.selections.slice() });
      state.selections = [];
    }
    var signature = selectionSignature(selection);
    for (var i = 0; i < state.selections.length; i++) {
      if (state.selections[i].signature === signature) {
        state.generation++;
        renderSelections();
        return;
      }
    }
    if (state.selections.length >= MAX_TARGETS) {
      state.generation++;
      renderSelections();
      return;
    }
    selection.signature = signature;
    selection.label = selectionLabel(selection);
    selection.runtimeTargetId = newRuntimeId();
    if (selection.kind === "element") {
      selection.baseline = captureBaseline(selection.el);
    }
    state.selections.push(selection);
    pushHistory({ op: "add", selection: selection });
    state.generation++;
    renderSelections();
    emit("selection_changed", { reason: "add" });
  }

  function clearSelections(recordHistory) {
    if (recordHistory !== false && state.selections.length > 0) {
      pushHistory({ op: "clear", selections: state.selections.slice() });
    }
    state.selections = [];
    state.generation++;
    renderSelections();
    emit("selection_changed", { reason: "clear" });
  }

  function removeAt(index) {
    if (index < 0 || index >= state.selections.length) return false;
    var removed = state.selections.splice(index, 1)[0];
    pushHistory({ op: "remove", index: index, selection: removed });
    state.generation++;
    renderSelections();
    emit("selection_changed", { reason: "remove" });
    return true;
  }

  function undo() {
    if (state.history.length === 0) return false;
    var entry = state.history.pop();
    if (entry.op === "add") {
      state.selections = state.selections.filter(function (s) {
        return s !== entry.selection;
      });
    } else if (entry.op === "remove") {
      var idx = Math.min(entry.index, state.selections.length);
      state.selections.splice(idx, 0, entry.selection);
    } else if (entry.op === "clear") {
      state.selections = entry.selections.slice();
    } else if (entry.op === "mutate") {
      var s = entry.selection;
      var b = entry.before;
      if (state.selections.indexOf(s) === -1) return false;
      if (b.kind !== undefined) s.kind = b.kind;
      if (b.el !== undefined) s.el = b.el;
      if (b.containerEl !== undefined) s.containerEl = b.containerEl;
      if (b.rectPage !== undefined) s.rectPage = b.rectPage;
      if (b.xPage !== undefined) s.xPage = b.xPage;
      if (b.yPage !== undefined) s.yPage = b.yPage;
      if (b.signature !== undefined) s.signature = b.signature;
      if (b.label !== undefined) s.label = b.label;
      if (b.baseline !== undefined) s.baseline = b.baseline;
    } else {
      return false;
    }
    state.generation++;
    renderSelections();
    emit("selection_changed", { reason: "undo" });
    return true;
  }

  function cycleSelection(dir) {
    if (!state.active || state.selections.length === 0) return false;
    var sel = state.selections[state.selections.length - 1];
    var el = sel.el;
    if (!el || el.nodeType !== 1 || !el.isConnected) return false;
    var next = dir === "parent" ? el.parentElement : el.firstElementChild;
    if (!next || next === document.documentElement || next === document.body) return false;
    if (host && (next === host || host.contains(next))) return false;
    pushHistory({
      op: "mutate",
      selection: sel,
      before: {
        kind: sel.kind,
        el: sel.el,
        containerEl: sel.containerEl,
        rectPage: sel.rectPage,
        xPage: sel.xPage,
        yPage: sel.yPage,
        signature: sel.signature,
        label: sel.label,
        baseline: sel.baseline
      }
    });
    sel.kind = "element";
    sel.el = next;
    sel.containerEl = null;
    sel.signature = selectionSignature(sel);
    sel.label = selectionLabel(sel);
    sel.baseline = captureBaseline(next);
    state.generation++;
    renderSelections();
    emit("selection_changed", { reason: "cycle" });
    return true;
  }

  function rectForSelection(selection) {
    if (selection.kind === "region") {
      return {
        left: selection.rectPage.x - window.scrollX,
        top: selection.rectPage.y - window.scrollY,
        width: selection.rectPage.width,
        height: selection.rectPage.height
      };
    }
    if (selection.kind === "point") {
      return {
        left: selection.xPage - window.scrollX - 12,
        top: selection.yPage - window.scrollY - 12,
        width: 24,
        height: 24
      };
    }
    if (!selection.el || !selection.el.isConnected) return null;
    var rect = selection.el.getBoundingClientRect();
    return { left: rect.left, top: rect.top, width: rect.width, height: rect.height };
  }

  function renderSelections() {
    if (!selLayer) return;
    while (selLayer.firstChild) selLayer.removeChild(selLayer.firstChild);
    if (!state.active) return;
    state.selections.forEach(function (selection, index) {
      var rect = rectForSelection(selection);
      if (!rect) return;
      var box = document.createElement("div");
      box.className = "box";
      setRect(box, rect);
      if (rect.width < 2 && rect.height < 2) {
        box.style.width = "18px";
        box.style.height = "18px";
      }
      selLayer.appendChild(box);

      var badge = document.createElement("div");
      badge.className = "badge";
      badge.textContent = String(index + 1);
      var badgeLeft = Math.max(0, rect.left - 9);
      var badgeTop = Math.max(0, rect.top - 9);
      badge.style.left = Math.round(badgeLeft) + "px";
      badge.style.top = Math.round(badgeTop) + "px";
      badge.style.display = "block";
      selLayer.appendChild(badge);
    });
    // Resize handles appear only for a single selected region.
    if (state.selections.length === 1 && state.selections[0].kind === "region") {
      var onlyRect = rectForSelection(state.selections[0]);
      if (onlyRect) {
        ["nw", "ne", "sw", "se"].forEach(function (corner) {
          var handle = document.createElement("div");
          handle.className = "handle";
          handle.setAttribute("data-xt-handle", corner);
          var hx = corner.indexOf("w") >= 0 ? onlyRect.left : onlyRect.left + onlyRect.width;
          var hy = corner.indexOf("n") >= 0 ? onlyRect.top : onlyRect.top + onlyRect.height;
          handle.style.left = Math.round(hx) + "px";
          handle.style.top = Math.round(hy) + "px";
          handle.style.display = "block";
          selLayer.appendChild(handle);
        });
      }
    }
  }

  function scheduleRender() {
    if (rafScheduled) return;
    rafScheduled = true;
    window.requestAnimationFrame(function () {
      rafScheduled = false;
      renderSelections();
    });
  }

  function showHover(el) {
    if (!hoverBox || !hoverLabel) return;
    if (!el || el.nodeType !== 1 || el === document.documentElement ||
        el === document.body) {
      hideHover();
      return;
    }
    var rect = el.getBoundingClientRect();
    if (rect.width === 0 && rect.height === 0) {
      hideHover();
      return;
    }
    setRect(hoverBox, rect);
    var text = el.tagName.toLowerCase();
    if (el.id) text += "#" + el.id;
    var xt = el.getAttribute("data-xt-id");
    if (xt) text += " [" + xt + "]";
    hoverLabel.textContent = collapse(text, 70);
    var labelTop = rect.top > 22 ? rect.top - 20 : rect.bottom + 2;
    hoverLabel.style.left = Math.max(0, Math.round(rect.left)) + "px";
    hoverLabel.style.top = Math.max(0, Math.round(labelTop)) + "px";
    hoverLabel.style.display = "block";
  }

  function hideHover() {
    hide(hoverBox);
    hide(hoverLabel);
    state.hoverEl = null;
  }

  function showRegionBox(drag) {
    if (!regionBox) return;
    var left = Math.min(drag.startX, drag.curX);
    var top = Math.min(drag.startY, drag.curY);
    var width = Math.abs(drag.curX - drag.startX);
    var height = Math.abs(drag.curY - drag.startY);
    setRect(regionBox, { left: left, top: top, width: width, height: height });
  }

  function handleCornerOf(event) {
    if (event.composedPath) {
      try {
        var path = event.composedPath();
        for (var i = 0; i < Math.min(path.length, 6); i++) {
          var node = path[i];
          if (node && node.nodeType === 1 && node.getAttribute) {
            var corner = node.getAttribute("data-xt-handle");
            if (corner) return corner;
          }
          if (node === document || node === document.documentElement) break;
        }
      } catch (e) {
        // fall through to target check
      }
    }
    var t = event.target;
    if (t && t.nodeType === 1 && t.getAttribute) {
      return t.getAttribute("data-xt-handle");
    }
    return null;
  }

  function onPointerMove(event) {
    if (!state.active) return;
    if (state.resize) {
      var r = state.resize;
      var dx = event.clientX - r.startX;
      var dy = event.clientY - r.startY;
      var x = r.orig.x;
      var y = r.orig.y;
      var w = r.orig.w;
      var h = r.orig.h;
      if (r.corner.indexOf("e") >= 0) w = r.orig.w + dx;
      if (r.corner.indexOf("s") >= 0) h = r.orig.h + dy;
      if (r.corner.indexOf("w") >= 0) {
        w = r.orig.w - dx;
        x = r.orig.x + dx;
      }
      if (r.corner.indexOf("n") >= 0) {
        h = r.orig.h - dy;
        y = r.orig.y + dy;
      }
      if (w < 8) {
        if (r.corner.indexOf("w") >= 0) x = r.orig.x + r.orig.w - 8;
        w = 8;
      }
      if (h < 8) {
        if (r.corner.indexOf("n") >= 0) y = r.orig.y + r.orig.h - 8;
        h = 8;
      }
      r.selection.rectPage = { x: x, y: y, width: w, height: h };
      scheduleRender();
      return;
    }
    if (state.drag) {
      state.drag.curX = event.clientX;
      state.drag.curY = event.clientY;
      showRegionBox(state.drag);
      return;
    }
    if (state.tool === "region") return;
    var el = event.target;
    if (el && el.nodeType === 1 && !(host && host.contains(el))) {
      state.hoverEl = el;
      showHover(el);
    } else {
      hideHover();
    }
  }

  function onPointerDown(event) {
    if (!state.active) return;
    if (event.button !== undefined && event.button !== 0) return;
    var handleCorner = handleCornerOf(event);
    if (handleCorner) {
      if (state.selections.length !== 1) return;
      var sel = state.selections[0];
      if (sel.kind !== "region") return;
      event.preventDefault();
      event.stopPropagation();
      if (event.stopImmediatePropagation) event.stopImmediatePropagation();
      state.suppressClick = true;
      window.setTimeout(function () { state.suppressClick = false; }, 80);
      pushHistory({
        op: "mutate",
        selection: sel,
        before: {
          kind: sel.kind,
          rectPage: {
            x: sel.rectPage.x,
            y: sel.rectPage.y,
            width: sel.rectPage.width,
            height: sel.rectPage.height
          },
          signature: sel.signature,
          label: sel.label
        }
      });
      state.resize = {
        selection: sel,
        corner: handleCorner,
        startX: event.clientX,
        startY: event.clientY,
        orig: {
          x: sel.rectPage.x,
          y: sel.rectPage.y,
          w: sel.rectPage.width,
          h: sel.rectPage.height
        }
      };
      hideHover();
      return;
    }
    if (state.tool !== "region") return;
    event.preventDefault();
    event.stopPropagation();
    state.drag = {
      startX: event.clientX,
      startY: event.clientY,
      curX: event.clientX,
      curY: event.clientY,
      pointerId: event.pointerId
    };
    hideHover();
    showRegionBox(state.drag);
  }

  function onPointerUp(event) {
    if (state.resize) {
      var resized = state.resize;
      state.resize = null;
      var rsel = resized.selection;
      rsel.signature = selectionSignature(rsel);
      rsel.label = selectionLabel(rsel);
      state.generation++;
      renderSelections();
      emit("selection_changed", { reason: "resize" });
      return;
    }
    if (!state.active || !state.drag) return;
    var drag = state.drag;
    state.drag = null;
    var left = Math.min(drag.startX, drag.curX);
    var top = Math.min(drag.startY, drag.curY);
    var width = Math.abs(drag.curX - drag.startX);
    var height = Math.abs(drag.curY - drag.startY);
    hide(regionBox);
    state.suppressClick = true;
    window.setTimeout(function () { state.suppressClick = false; }, 80);
    if (width < 6 || height < 6) {
      addPoint(event.clientX, event.clientY);
      return;
    }
    var centerX = left + width / 2;
    var centerY = top + height / 2;
    var container = pickElement(centerX, centerY);
    addSelection({
      kind: "region",
      rectPage: {
        x: left + window.scrollX,
        y: top + window.scrollY,
        width: width,
        height: height
      },
      containerEl: container
    });
  }

  function addPoint(x, y) {
    addSelection({
      kind: "point",
      xPage: x + window.scrollX,
      yPage: y + window.scrollY,
      el: pickElement(x, y)
    });
  }

  function onClick(event) {
    if (!state.active) return;
    event.preventDefault();
    event.stopPropagation();
    if (event.stopImmediatePropagation) event.stopImmediatePropagation();
    if (state.suppressClick || state.drag) return;
    if (state.tool === "region") return;
    if (state.tool === "point") {
      addPoint(event.clientX, event.clientY);
      return;
    }
    var el = pickElement(event.clientX, event.clientY);
    if (el) addSelection({ kind: "element", el: el });
  }

  function onKeyDown(event) {
    if (!state.active) return;
    if (event.key === "Escape") {
      if (state.selections.length > 0) {
        clearSelections();
      } else {
        setInspect(false);
      }
    }
  }

  function buildRegionTarget(selection) {
    var container = selection.containerEl && selection.containerEl.isConnected
      ? selection.containerEl
      : pickElement(
          selection.rectPage.x + selection.rectPage.width / 2 - window.scrollX,
          selection.rectPage.y + selection.rectPage.height / 2 - window.scrollY
        );
    var base = container ? elementTarget(container) : null;
    if (!base) {
      base = {
        kind: "region",
        tag: "#region",
        role: "region",
        accessible_name: "Selected empty region",
        label: "Region " + Math.round(selection.rectPage.width) + "x" +
          Math.round(selection.rectPage.height),
        text: "",
        semantic_id: "",
        xt_id: "",
        test_id: "",
        html_id: "",
        stable_instance_key: "",
        attributes: {},
        locators: { css: "", xpath: "" },
        dom_path: [],
        ancestors: [],
        nearby_siblings: [],
        computed_style: {},
        state: {},
        frame: { is_top: window.top === window, path: location.pathname },
        fingerprint: fnv("region|" + selection.signature)
      };
    } else {
      base = JSON.parse(JSON.stringify(base));
    }
    var viewportRect = {
      x: Math.round(selection.rectPage.x - window.scrollX),
      y: Math.round(selection.rectPage.y - window.scrollY),
      width: Math.round(selection.rectPage.width),
      height: Math.round(selection.rectPage.height)
    };
    base.kind = "region";
    base.tag = "#region";
    base.role = "region";
    base.label = "Region " + viewportRect.width + "x" + viewportRect.height;
    base.accessible_name = "Selected empty region";
    base.text = "";
    base.geometry = {
      rect: viewportRect,
      page_rect: {
        x: Math.round(selection.rectPage.x),
        y: Math.round(selection.rectPage.y),
        width: viewportRect.width,
        height: viewportRect.height
      },
      in_viewport: true,
      visible: true,
      viewport: {
        width: window.innerWidth,
        height: window.innerHeight,
        dpr: window.devicePixelRatio || 1,
        scroll_x: Math.round(window.scrollX),
        scroll_y: Math.round(window.scrollY)
      }
    };
    base.container = {
      tag: container ? container.tagName.toLowerCase() : "",
      label: container ? labelFor(container) : "",
      xt_id: container ? (container.getAttribute("data-xt-id") || "") : "",
      selector: container ? cssSelector(container) : ""
    };
    base.fingerprint = fnv("region|" + selection.signature + "|" + base.container.selector);
    return base;
  }

  function buildPointTarget(selection) {
    var base = selection.el && selection.el.isConnected
      ? elementTarget(selection.el)
      : null;
    if (base) {
      base = JSON.parse(JSON.stringify(base));
    } else {
      base = {
        kind: "point", tag: "#point", role: "generic", accessible_name: "",
        label: "Page point", text: "", semantic_id: "", xt_id: "", test_id: "",
        html_id: "",
        stable_instance_key: "", attributes: {}, locators: { css: "", xpath: "" },
        dom_path: [], ancestors: [], nearby_siblings: [], computed_style: {},
        state: {}, frame: { is_top: window.top === window, path: location.pathname },
        fingerprint: ""
      };
    }
    var viewportX = Math.round(selection.xPage - window.scrollX);
    var viewportY = Math.round(selection.yPage - window.scrollY);
    base.kind = "point";
    base.point = {
      viewport_x: viewportX,
      viewport_y: viewportY,
      page_x: Math.round(selection.xPage),
      page_y: Math.round(selection.yPage)
    };
    base.label = "Point at " + (base.accessible_name ||
      (selection.el ? labelFor(selection.el) : "page"));
    base.geometry = {
      rect: { x: viewportX - 6, y: viewportY - 6, width: 12, height: 12 },
      page_rect: {
        x: Math.round(selection.xPage) - 6,
        y: Math.round(selection.yPage) - 6,
        width: 12,
        height: 12
      },
      in_viewport: true,
      visible: true,
      viewport: {
        width: window.innerWidth,
        height: window.innerHeight,
        dpr: window.devicePixelRatio || 1,
        scroll_x: Math.round(window.scrollX),
        scroll_y: Math.round(window.scrollY)
      }
    };
    base.fingerprint = fnv("point|" + Math.round(selection.xPage) + "," +
      Math.round(selection.yPage));
    return base;
  }

  function pageInfo() {
    return {
      url: sanitizePageUrl(location.href),
      route: routeOf(location.href),
      title: collapse(document.title, 200),
      lang: document.documentElement.getAttribute("lang") || "",
      ready_state: document.readyState,
      viewport: {
        width: window.innerWidth,
        height: window.innerHeight,
        dpr: window.devicePixelRatio || 1,
        scroll_x: Math.round(window.scrollX),
        scroll_y: Math.round(window.scrollY)
      },
      query_or_fragment_redacted: /\?|#/.test(location.href)
    };
  }

  function getSnapshot() {
    try {
      var targets = [];
      state.selections.forEach(function (selection) {
        if (targets.length >= MAX_TARGETS) return;
        var target = null;
        if (selection.kind === "region") {
          target = buildRegionTarget(selection);
        } else if (selection.kind === "point") {
          target = buildPointTarget(selection);
        } else if (selection.el && selection.el.isConnected) {
          target = elementTarget(selection.el);
        }
        if (!target) return;
        target.target_type = target.kind;
        target.runtime_target_id = selection.runtimeTargetId || "";
        revalidateTarget(target, selection);
        targets.push(target);
      });
      return JSON.stringify({
        ok: true,
        version: VERSION,
        generator: "xt-locator-android-inspector",
        generation: state.generation,
        page: pageInfo(),
        targets: targets
      });
    } catch (e) {
      return JSON.stringify({ ok: false, error: String(e && e.message || e) });
    }
  }

  function poll() {
    return JSON.stringify({
      ok: true,
      version: VERSION,
      active: state.active,
      tool: state.tool,
      multi: state.multi,
      count: state.selections.length,
      generation: state.generation,
      can_undo: state.history.length > 0,
      labels: state.selections.map(function (selection) {
        return collapse(selection.label || selectionLabel(selection), 100);
      }),
      url: sanitizePageUrl(location.href),
      title: collapse(document.title, 160)
    });
  }

  function setInspect(active) {
    state.active = !!active;
    if (state.active) {
      ensureOverlay();
    }
    if (!state.active) {
      state.drag = null;
      state.resize = null;
      hideHover();
      hide(regionBox);
      clearSelections(false);
      state.history = [];
      removeOverlay();
    }
    updateTouchAction();
    state.generation++;
    if (state.active) renderSelections();
    return state.active;
  }

  function setTool(tool) {
    if (tool !== "element" && tool !== "region" && tool !== "point") return false;
    state.tool = tool;
    state.drag = null;
    hide(regionBox);
    hideHover();
    updateTouchAction();
    state.generation++;
    return true;
  }

  function setMulti(multi) {
    state.multi = !!multi;
    state.generation++;
    return state.multi;
  }

  function updateTouchAction() {
    if (!document.documentElement) return;
    if (state.active && state.tool === "region") {
      if (previousTouchAction === null) {
        previousTouchAction = document.documentElement.style.touchAction || "";
      }
      document.documentElement.style.touchAction = "none";
    } else if (previousTouchAction !== null) {
      document.documentElement.style.touchAction = previousTouchAction;
      previousTouchAction = null;
    }
  }

  function highlight(selector) {
    try {
      var el = document.querySelector(selector);
      if (!el) return false;
      try {
        el.scrollIntoView({ block: "center", inline: "center", behavior: "smooth" });
      } catch (e) {
        el.scrollIntoView();
      }
      ensureOverlay();
      var box = document.createElement("div");
      box.className = "flash";
      var rect = el.getBoundingClientRect();
      setRect(box, rect);
      selLayer.appendChild(box);
      window.clearTimeout(flashTimer);
      flashTimer = window.setTimeout(function () {
        if (box.parentNode) box.parentNode.removeChild(box);
      }, 1600);
      return true;
    } catch (e) {
      return false;
    }
  }

  function installListeners() {
    document.addEventListener("pointermove", onPointerMove, true);
    document.addEventListener("pointerdown", onPointerDown, true);
    document.addEventListener("pointerup", onPointerUp, true);
    document.addEventListener("click", onClick, true);
    document.addEventListener("keydown", onKeyDown, true);
    window.addEventListener("scroll", scheduleRender, true);
    window.addEventListener("resize", scheduleRender, true);
    window.addEventListener("orientationchange", scheduleRender, true);
  }

  installListeners();

  window.XT = {
    version: VERSION,
    setInspect: setInspect,
    setMode: function (mode) { return setInspect(mode === "inspect" || mode === "on"); },
    setTool: setTool,
    setMulti: setMulti,
    clearSelection: clearSelections,
    getSnapshot: getSnapshot,
    poll: poll,
    highlight: highlight,
    cycle: function (dir) { return cycleSelection(dir === "parent" ? "parent" : "child"); },
    undo: undo,
    removeAt: removeAt,
    state: function () {
      return JSON.stringify({
        active: state.active,
        tool: state.tool,
        multi: state.multi,
        count: state.selections.length,
        generation: state.generation
      });
    }
  };
})();
