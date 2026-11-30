"""Check listing.md fields against Google Play Console character limits.

    python3 android/PlayStore/check_listing.py
"""
import os
import re
import sys

LIMITS = {
    "App name": 30,
    "Short description": 80,
    "Full description": 4000,
}

text = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "listing.md")).read()
failed = False
for heading, limit in LIMITS.items():
    match = re.search(rf"^## {re.escape(heading)}\b.*?\n```\n(.*?)\n```", text, re.S | re.M)
    if not match:
        print(f"{heading:17} MISSING")
        failed = True
        continue
    value = match.group(1)
    ok = len(value) <= limit
    failed |= not ok
    print(f"{heading:17} {len(value):5} / {limit:<5} {'ok' if ok else 'TOO LONG'}")
sys.exit(1 if failed else 0)
