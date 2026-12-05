#!/usr/bin/env python3
# @author 雾晚
"""P2-13: forbid new GlobalScope usage in the Android app.

Two rules over app/src/main (Kotlin/Java, comments ignored):

1. ``GlobalScope`` may appear only in the files listed in ``ALLOWED_GLOBAL_SCOPE``
   (the deprecated wrappers in ktx/Asyncs.kt, kept until their last call
   site is migrated).
2. Calls to the GlobalScope wrappers (``runOnDefaultDispatcher``,
   ``runOnIoDispatcher``, ``runOnMainDispatcher``,
   ``runBlockingOnMainDispatcher``) may not grow: each file is capped at the
   count recorded in ``tools/global_scope_baseline.json``. A file that defines
   its own member/private function of the same name (scoped to a lifecycle)
   is not counted for that name. Lower counts pass; run with
   ``--update-baseline`` to ratchet the baseline down.

New code launches on an explicit scope instead: ``lifecycleScope`` /
``viewLifecycleOwner.lifecycleScope`` in UI, a service's own scope, or
``SagerNet.application.applicationScope`` for work that must outlive a screen
(database writes, settings saves).

Usage: python3 tools/check_global_scope.py [--update-baseline]
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "app/src/main"
BASELINE = Path(__file__).resolve().parent / "global_scope_baseline.json"

ALLOWED_GLOBAL_SCOPE = {
    "app/src/main/java/io/nekohasekai/sagernet/ktx/Asyncs.kt",
}
WRAPPERS = (
    "runOnDefaultDispatcher",
    "runOnIoDispatcher",
    "runOnMainDispatcher",
    "runBlockingOnMainDispatcher",
)

_BLOCK_COMMENT = re.compile(r"/\*.*?\*/", re.S)
_LINE_COMMENT = re.compile(r"//[^\n]*")
_STRING = re.compile(r'"(?:\\.|[^"\\\n])*"')


def strip_comments(text: str) -> str:
    text = _BLOCK_COMMENT.sub(lambda m: "\n" * m.group(0).count("\n"), text)
    text = _STRING.sub('""', text)
    text = _LINE_COMMENT.sub("", text)
    return re.sub(r"(?m)^\s*import\s+[^\n]*$", "", text)


def wrapper_calls(code: str) -> dict:
    counts = {}
    for name in WRAPPERS:
        if re.search(r"\bfun\s+(?:[\w.<>]+\.)?" + name + r"\s*\(", code):
            continue  # defines its own (scoped) helper with this name
        n = len(re.findall(r"(?<!\w)" + name + r"\b", code))
        if n:
            counts[name] = n
    return counts


def scan(src: Path = SRC, root: Path = ROOT):
    """Returns (global_scope_violations, wrapper_counts_by_file)."""
    violations = []
    counts = {}
    for path in sorted(list(src.rglob("*.kt")) + list(src.rglob("*.java"))):
        rel = path.relative_to(root).as_posix()
        code = strip_comments(path.read_text(encoding="utf-8"))
        if re.search(r"\bGlobalScope\b", code) and rel not in ALLOWED_GLOBAL_SCOPE:
            for i, line in enumerate(code.splitlines(), 1):
                if re.search(r"\bGlobalScope\b", line):
                    violations.append(f"{rel}:{i}: GlobalScope is forbidden; use lifecycleScope / a service scope / SagerNet.application.applicationScope")
        if rel in ALLOWED_GLOBAL_SCOPE:
            continue
        found = wrapper_calls(code)
        if found:
            counts[rel] = found
    return violations, counts


def _first_call_line(rel: str, name: str, root: Path) -> int:
    """Line of the first wrapper reference in the same comment-stripped view as scan()."""
    path = root / rel
    if not path.exists():
        return 0
    for i, line in enumerate(strip_comments(path.read_text(encoding="utf-8")).splitlines(), 1):
        if re.search(r"(?<!\w)" + name + r"\b", line):
            return i
    return 0


def compare(counts: dict, baseline: dict, root: Path = ROOT):
    errors = []
    for rel, found in counts.items():
        allowed = baseline.get(rel, {})
        for name, n in found.items():
            cap = allowed.get(name, 0)
            if n > cap:
                line = _first_call_line(rel, name, root)
                where = f"{rel}:{line}" if line else rel
                errors.append(
                    f"{where}: {name} used {n} times (baseline {cap}); launch on an explicit scope instead of the GlobalScope wrapper"
                )
    return errors


def main(argv) -> int:
    violations, counts = scan()
    if "--update-baseline" in argv:
        BASELINE.write_text(json.dumps(counts, indent=2, sort_keys=True, ensure_ascii=False) + "\n", encoding="utf-8")
        print(f"baseline updated: {sum(sum(v.values()) for v in counts.values())} wrapper calls in {len(counts)} files")
        return 1 if violations else 0
    baseline = json.loads(BASELINE.read_text(encoding="utf-8")) if BASELINE.exists() else {}
    errors = violations + compare(counts, baseline)
    for e in errors:
        print(e)
    if not errors:
        print(f"OK: {sum(sum(v.values()) for v in counts.values())} legacy wrapper calls remain (baseline cap)")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
