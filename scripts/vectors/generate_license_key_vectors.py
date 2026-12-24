#!/usr/bin/env python3
"""Writes contracts/licensing/license-key-vectors.json (LIC-03, docs/architecture/LICENSING.md section 3).

An independent implementation of the key format (Crockford Base32, Luhn mod-32 check character over the 19 characters
after the Marunthagam prefix). Java (LicenseKeyCodecTest) and TypeScript (packages/validation licenseKey.test.ts) must pass
every case. The keys below are made up for the vectors and are not issued to anyone. Run from the repo root.
"""
import json
import random

ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
BASE = 32


def check_char(data: str) -> str:
    factor, total = 2, 0
    for ch in reversed(data):
        addend = factor * ALPHABET.index(ch)
        factor = 1 if factor == 2 else 2
        total += addend // BASE + addend % BASE
    return ALPHABET[(BASE - total % BASE) % BASE]


def make(payload19: str) -> str:
    return "MENO" + payload19 + check_char(payload19)


def display(canonical: str) -> str:
    p = canonical[4:]
    return "MENO-" + "-".join(p[i:i + 5] for i in range(0, 20, 5))


def wrong_check(canonical: str) -> str:
    last = canonical[-1]
    return canonical[:-1] + ALPHABET[(ALPHABET.index(last) + 1) % BASE]


rng = random.Random(20261217)
keys = ["".join(rng.choice(ALPHABET) for _ in range(19)) for _ in range(4)]
keys += ["0000000000000000000", "ZZZZZZZZZZZZZZZZZZZ"]
good = [make(k) for k in keys]

cases = []


def ok(name, raw, canonical):
    cases.append({"name": name, "input": raw, "expected": {"ok": True, "canonical": canonical, "display": display(canonical)}})


def bad(name, raw, problem):
    cases.append({"name": name, "input": raw, "expected": {"ok": False, "problem": problem}})


for i, c in enumerate(good):
    ok(f"valid key {i + 1}, as shown", display(c), c)
ok("valid, lower case with spaces", display(good[0]).lower().replace("-", " "), good[0])
ok("valid, no separators", good[1], good[1])
ok("valid, tabs, new line and no-break space between groups", display(good[2]).replace("-", "\t", 1).replace("-", "\n", 1).replace("-", " ", 1), good[2])
ok("valid, MEN0 prefix with a zero", "MEN0" + good[3][4:], good[3])

# I and L are read as 1, O as 0 (so a key that contains 1 or 0 can be typed with the look-alikes).
with_digits = None
for _ in range(10000):
    payload = "".join(rng.choice("01ABCDEFGHJKMNPQRSTVWXYZ23456789") for _ in range(19))
    cand = make(payload)
    if "1" in cand[4:] and "0" in cand[4:]:
        with_digits = cand
        break
assert with_digits
ok("valid, L and I read as 1, O read as 0", "MENO" + with_digits[4:].replace("1", "l", 1).replace("1", "I", 1).replace("0", "o", 1), with_digits) if with_digits[4:].count("1") >= 2 else ok("valid, I read as 1, O read as 0", "MENO" + with_digits[4:].replace("1", "I", 1).replace("0", "o", 1), with_digits)

bad("wrong check character", display(wrong_check(good[0])), "CHECK")
bad("one character mistyped", display(good[1])[:7] + ("A" if display(good[1])[7] != "A" else "B") + display(good[1])[8:], "CHECK")
bad("two neighbouring characters swapped", display(good[2])[:6] + display(good[2])[7] + display(good[2])[6] + display(good[2])[8:], "CHECK") if display(good[2])[6] != display(good[2])[7] else None
bad("too short", display(good[0])[:-1], "FORMAT")
bad("too long", display(good[0]) + "A", "FORMAT")
bad("letter U is not in the alphabet", "MENO-U" + display(good[0])[6:], "FORMAT")
bad("missing prefix", display(good[0])[5:], "FORMAT")
bad("wrong prefix", "MENX" + display(good[0])[4:], "FORMAT")
bad("empty", "", "FORMAT")
bad("only spaces", "    ", "FORMAT")
bad("other separators are not accepted", display(good[0]).replace("-", "_"), "FORMAT")
bad("input far longer than a key", "A" * 500, "FORMAT")
cases = [c for c in cases if c]

# Self-check: every CHECK case has a valid shape and a wrong check character; every ok case passes.
for c in cases:
    cleaned = "".join(ch for ch in c["input"].upper() if ch not in " \t\r\n\u00a0-").replace("I", "1").replace("L", "1").replace("O", "0")
    if c["expected"].get("problem") == "CHECK":
        assert len(cleaned) == 24 and cleaned.startswith("MEN0") and all(x in ALPHABET for x in cleaned[4:]), c["name"]
        assert check_char(cleaned[4:23]) != cleaned[23], c["name"]
    if c["expected"]["ok"]:
        assert check_char(cleaned[4:23]) == cleaned[23], c["name"]

out = {
    "description": "License key format vectors (LIC-03). See LicenseKeyCodec.java and packages/validation/src/licenseKey.ts.",
    "alphabet": ALPHABET,
    "cases": cases,
}
with open("contracts/licensing/license-key-vectors.json", "w") as f:
    json.dump(out, f, indent=2)
    f.write("\n")
print(len(cases), "cases")
