#!/usr/bin/env python3
"""Add a sourced incident annotation locally; deliberately no public write API."""
import argparse
import datetime
import json
import os
from pathlib import Path
import pwd
import re
import subprocess
import tempfile
from urllib.parse import urlparse

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--file', default='/var/lib/aircraft-tracker/incident-reports.json')
p.add_argument('--date', required=True, help='Dublin event date, YYYY-MM-DD')
p.add_argument('--registration', required=True)
p.add_argument('--flight', required=True, help='Exact callsign or passenger flight number')
p.add_argument('--hex', help='Optional verified six-character aircraft identifier')
p.add_argument('--title', required=True)
p.add_argument('--url', required=True)
p.add_argument('--published', required=True, help='ISO timestamp including timezone')
p.add_argument('--reason', required=True, help='Concise attributed report; no private passenger details')
a = p.parse_args()
if os.geteuid() != 0:
    p.error('Run with sudo so the app can be stopped briefly and its report file safely updated.')
datetime.date.fromisoformat(a.date)
reg, flight = a.registration.upper(), a.flight.upper()
if not re.fullmatch(r'[A-Z0-9][A-Z0-9-]{1,19}', reg) or not re.fullmatch(r'[A-Z0-9]{3,8}', flight):
    p.error('Invalid registration or flight identifier')
if a.hex and not re.fullmatch(r'[A-Fa-f0-9]{6}', a.hex):
    p.error('Invalid hex identifier')
u = urlparse(a.url)
if u.scheme != 'https' or not u.hostname or u.username or len(a.url) > 500:
    p.error('Provide an https source URL')
if len(a.title) > 240 or len(a.reason) > 400:
    p.error('Title or reason is too long')
published = datetime.datetime.fromisoformat(a.published.replace('Z', '+00:00'))
if published.tzinfo is None:
    p.error('Publication timestamp needs a timezone')
entry = dict(date=a.date, registration=reg, flight=flight, title=a.title, sourceUrl=a.url,
             publishedAt=int(published.timestamp() * 1000), reason=a.reason, manual=True)
if a.hex:
    entry['hex'] = a.hex.upper()
target = Path(a.file)
# Read before stopping; malformed existing data must remain untouched.
existing = json.loads(target.read_text()) if target.exists() else []
if not isinstance(existing, list) or target.exists() and target.stat().st_size > 1048576:
    p.error('Existing report file is invalid or too large; preserved unchanged')
was_running = subprocess.run(['systemctl', 'is-active', '--quiet', 'aircraft-tracker']).returncode == 0
if was_running:
    subprocess.run(['systemctl', 'stop', 'aircraft-tracker'], check=True)
try:
    # Re-read after stop so a concurrent feed refresh cannot be lost.
    existing = json.loads(target.read_text()) if target.exists() else []
    key = lambda r: (r.get('date'), r.get('registration'), r.get('flight'), r.get('sourceUrl'))
    rows = [r for r in existing if key(r) != key(entry)] + [entry]
    if len(rows) > 256:
        raise ValueError('Report limit reached; no changes made')
    target.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile('w', dir=target.parent, delete=False) as f:
        json.dump(rows, f, ensure_ascii=False)
        f.flush(); os.fsync(f.fileno())
        temporary = f.name
    user = pwd.getpwnam('aircraft-tracker')
    os.chown(temporary, user.pw_uid, user.pw_gid)
    os.chmod(temporary, 0o640)
    os.replace(temporary, target)
    print('Sourced annotation saved for', flight, reg, a.date)
finally:
    if was_running:
        subprocess.run(['systemctl', 'start', 'aircraft-tracker'], check=True)
