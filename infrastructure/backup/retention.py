#!/usr/bin/env python3
"""Retention for Marunthagam database backups (Hub #138 / #374): keep 7 daily, 4 weekly (Sundays), 3 monthly (1st of month).

A backup is named meno-<db>-<YYYYMMDDTHHMMSSZ>.dump (+ .sha256). Per calendar day only the latest file counts.
  retention.py --dir D            print what would be deleted
  retention.py --dir D --apply    delete it
  retention.py --names            read names on stdin (for a blob container), print the ones to delete
"""
import argparse, os, re, sys
from datetime import datetime

DAILY, WEEKLY, MONTHLY = 7, 4, 3
PATTERN = re.compile(r'^(meno-.+)-(\d{8}T\d{6}Z)\.dump$')

def plan(names, daily=DAILY, weekly=WEEKLY, monthly=MONTHLY):
    parsed = {}
    for n in names:
        m = PATTERN.match(n)
        if m:
            parsed[n] = (m.group(1), datetime.strptime(m.group(2), '%Y%m%dT%H%M%SZ'))
    keep = set()
    for prefix in {p for p, _ in parsed.values()}:
        latest_per_day = {}
        for n, (p, t) in parsed.items():
            if p == prefix and (t.date() not in latest_per_day or t > parsed[latest_per_day[t.date()]][1]):
                latest_per_day[t.date()] = n
        days = sorted(latest_per_day, reverse=True)
        keep.update(latest_per_day[d] for d in days[:daily])
        keep.update(latest_per_day[d] for d in [d for d in days if d.weekday() == 6][:weekly])
        keep.update(latest_per_day[d] for d in [d for d in days if d.day == 1][:monthly])
    return sorted(n for n in parsed if n not in keep)

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--dir'); ap.add_argument('--apply', action='store_true'); ap.add_argument('--names', action='store_true')
    a = ap.parse_args()
    if a.names:
        for n in plan([l.strip() for l in sys.stdin if l.strip()]): print(n)
        return
    names = os.listdir(a.dir)
    for n in plan(names):
        print(('deleting ' if a.apply else 'would delete ') + n)
        if a.apply:
            for f in (n, n + '.sha256'):
                p = os.path.join(a.dir, f)
                if os.path.exists(p): os.remove(p)

if __name__ == '__main__':
    main()
