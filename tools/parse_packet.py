#!/usr/bin/env python3
"""Parse and validate an XT Locator task packet (schema 1.0 / 2.0).

Usage:
    python3 parse_packet.py packet.json
    python3 parse_packet.py -            # read from stdin
    pbpaste | python3 parse_packet.py -

Exit codes:
    0  packet parsed and required fields present
    1  usage / IO error
    2  invalid JSON
    3  missing or invalid required fields
"""

import json
import sys

REQUIRED_TOP = ("schema", "schema_version", "capture_id", "mode", "targets")
KNOWN_MODES = {"EDIT", "FIX", "ADD", "INSPECT"}
KNOWN_PRIORITIES = {"low", "normal", "high"}
TARGET_REQUIRED = ("kind", "tag", "locators")


def fail(code, message):
    print("FAIL: %s" % message, file=sys.stderr)
    sys.exit(code)


def warn(message):
    print("warn: %s" % message, file=sys.stderr)


def load(path):
    if path == "-":
        return sys.stdin.read()
    try:
        with open(path, "r", encoding="utf-8") as handle:
            return handle.read()
    except OSError as exc:
        fail(1, "cannot read %s: %s" % (path, exc))


def main(argv):
    if len(argv) != 2:
        print(__doc__.strip(), file=sys.stderr)
        return 1

    raw = load(argv[1])
    try:
        packet = json.loads(raw)
    except json.JSONDecodeError as exc:
        fail(2, "invalid JSON: %s" % exc)

    if not isinstance(packet, dict):
        fail(2, "top level must be a JSON object")

    missing = [key for key in REQUIRED_TOP if key not in packet]
    if missing:
        fail(3, "missing required field(s): %s" % ", ".join(missing))

    schema = packet.get("schema")
    if schema != "xt-locator-capture":
        warn("unexpected schema value: %r" % schema)

    version = str(packet.get("schema_version", ""))
    if not version.startswith(("1.", "2.")):
        warn("unexpected schema_version: %r" % version)

    mode = packet.get("mode", "")
    if mode not in KNOWN_MODES:
        fail(3, "unknown mode %r (expected one of %s)" % (mode, ", ".join(sorted(KNOWN_MODES))))

    targets = packet.get("targets")
    if not isinstance(targets, list) or not targets:
        fail(3, "targets must be a non-empty array")
    if len(targets) > 50:
        warn("more than 50 targets (%d)" % len(targets))

    request = packet.get("request")
    if isinstance(request, dict):
        priority = request.get("priority", "normal")
        if priority not in KNOWN_PRIORITIES:
            warn("unknown priority %r" % priority)

    page = packet.get("page") if isinstance(packet.get("page"), dict) else {}
    print("schema_version : %s" % version)
    print("capture_id     : %s" % packet.get("capture_id"))
    print("mode           : %s" % mode)
    if isinstance(request, dict):
        print("priority       : %s" % request.get("priority", "normal"))
        title = request.get("title")
        if title:
            print("title          : %s" % title)
    print("page           : %s" % (page.get("url") or "(unknown)"))
    print("page title     : %s" % (page.get("title") or "(none)"))
    print("targets        : %d" % len(targets))

    bad = 0
    for index, target in enumerate(targets):
        if not isinstance(target, dict):
            fail(3, "target[%d] is not an object" % index)
        missing_t = [key for key in TARGET_REQUIRED if key not in target]
        if missing_t:
            bad += 1
            warn("target[%d] missing: %s" % (index, ", ".join(missing_t)))
            continue
        locators = target.get("locators") or {}
        css = locators.get("css") or ""
        xpath = locators.get("xpath") or ""
        label = target.get("label") or target.get("accessible_name") or target.get("text") or ""
        print("  [%d] %-8s %-18s css=%s" % (
            index,
            target.get("kind", "?"),
            (label or target.get("tag", "?"))[:18],
            css[:60] or "(none, xpath=%s)" % (xpath[:40] or "none"),
        ))

    if bad:
        fail(3, "%d target(s) incomplete" % bad)

    print("OK")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
