#!/usr/bin/python3 -I
"""Writes the report statuses from the bug register for the PROD and TEST servers (0.8.1).

docs/09_Rejestr_bledow.md is the source of truth (Michał's rule 10.12.2026: statuses are always current, nobody
clicks them). Every entry "## B-NNN" with a line "- **Aplikacja:** PROD 1a2b3c4d[, TEST 5e6f7a8b]" and a line
"- **Stan:** ..." becomes one entry of report-status.json; the server looks at that file every minute
(RegisterSync.kt). Run by a Claude Code hook after every change of the register, and by hand any time:

    server/deploy/register-sync.py            write the files when the register changed
    server/deploy/register-sync.py --force    write them anyway
    server/deploy/register-sync.py --missing  also list PROD reports not linked in the register (ambify-reports)

Exit code 2 = a problem in the register (the hook shows it to Claude).
"""
import json
import os
import re
import subprocess
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
REGISTER = REPO / "docs" / "09_Rejestr_bledow.md"
TARGETS = {
    "PROD": Path("/opt/ambify-server/register/report-status.json"),
    "TEST": Path.home() / ".local/share/ambify-test/register/report-status.json",
}
STATES = [
    (re.compile(r"^w analizie\b", re.I), "TRIAGE"),
    (re.compile(r"^przyj[eę]ty\b", re.I), "ACCEPTED"),
    (re.compile(r"^w naprawie\s+(?:w\s+)?(\d+(?:\.\d+){1,3})\b", re.I), "IN_FIX"),
    (re.compile(r"^naprawiony\s+(?:w\s+)?(\d+(?:\.\d+){1,3})\b", re.I), "IN_FIX"),
    (re.compile(r"^odrzucony\b\s*(?:[—–:-]\s*(.*))?$", re.I), "REJECTED"),
]


def parse(text: str):
    """Answers ({"PROD": [...], "TEST": [...]}, [problems])."""
    out = {name: [] for name in TARGETS}
    problems = []
    for block in re.split(r"(?m)^(?=## B-\d{3})", text):
        head = re.match(r"## (B-\d{3})", block)
        if not head:
            continue
        number = head.group(1)
        apps = re.search(r"(?m)^- \*\*Aplikacja:\*\*\s*(.+)$", block)
        stan = re.search(r"(?m)^- \*\*Stan:\*\*\s*(.+)$", block)
        if not apps:
            continue
        if not stan:
            problems.append(f"{number}: jest „Aplikacja”, brak linii „Stan”")
            continue
        value = stan.group(1).strip()
        entry = None
        for pattern, status in STATES:
            m = pattern.match(value)
            if m:
                entry = {"number": number, "status": status}
                if status == "IN_FIX":
                    entry["version"] = m.group(1)
                if status == "REJECTED" and m.group(1):
                    entry["explanation"] = m.group(1).strip()
                break
        if entry is None:
            problems.append(f"{number}: nieznany stan „{value}”")
            continue
        for item in apps.group(1).split(","):
            parts = item.split()
            if len(parts) != 2 or parts[0] not in TARGETS or not re.fullmatch(r"[0-9a-f-]{8,36}", parts[1]):
                problems.append(f"{number}: „{item.strip()}” — oczekiwane PROD/TEST + id (min. 8 znaków)")
                continue
            out[parts[0]].append({"id": parts[1], **entry})
    return out, problems


def write(path: Path, entries) -> bool:
    content = json.dumps({"reports": entries}, ensure_ascii=False, indent=1) + "\n"
    if path.is_file() and path.read_text(encoding="utf-8") == content:
        return False
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(".tmp")
    tmp.write_text(content, encoding="utf-8")
    os.chmod(tmp, 0o644)
    os.replace(tmp, path)
    return True


def missing(linked):
    try:
        raw = subprocess.run(["sudo", "-n", "-u", "ambify", "/usr/local/sbin/ambify-reports", "all"],
                             capture_output=True, text=True, timeout=30, check=True).stdout
    except Exception as e:  # noqa: BLE001 — only a hint for Claude
        print(f"PROD: nie mogę odczytać zgłoszeń ({e})", file=sys.stderr)
        return
    ids = {entry["id"] for entry in linked}
    for report in json.loads(raw):
        if not any(report["id"].startswith(i) for i in ids):
            print(f"PROD bez wpisu w rejestrze: {report['id'][:8]} [{report['status']}] {report['text'][:70]}")


def main(args):
    if not REGISTER.is_file():
        sys.exit(0)
    force = "--force" in args
    stamp = REPO / "server/build/register-sync.stamp"
    mtime = REGISTER.stat().st_mtime
    if not force and "--missing" not in args and stamp.is_file() and stamp.read_text().strip() == str(mtime):
        return 0
    entries, problems = parse(REGISTER.read_text(encoding="utf-8"))
    for name, path in TARGETS.items():
        try:
            if write(path, entries[name]):
                print(f"{name}: zapisane stany {len(entries[name])} zgłoszeń → {path}")
        except OSError as e:
            problems.append(f"{name}: nie mogę zapisać {path} ({e})")
    if "--missing" in args:
        missing(entries["PROD"])
    if problems:
        print("Rejestr błędów — do poprawy:\n  " + "\n  ".join(problems), file=sys.stderr)
        return 2
    stamp.parent.mkdir(parents=True, exist_ok=True)
    stamp.write_text(str(mtime))
    return 0


sys.exit(main(sys.argv[1:]))
