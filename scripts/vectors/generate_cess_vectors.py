#!/usr/bin/env python3
"""Writes contracts/test-vectors/gst/cess.json and place-of-supply.json from the rules in CALCULATIONS.md sections 3, 4 and
24 with Python Decimal, without reading either engine (rule 8: vectors first). Run: python3 scripts/vectors/generate_cess_vectors.py
"""
import json
from decimal import Decimal as D, ROUND_HALF_UP
from pathlib import Path

OUT = Path(__file__).resolve().parents[2] / "contracts" / "test-vectors" / "gst"


def q(x, places):
    return x.quantize(D(1).scaleb(-places), rounding=ROUND_HALF_UP)


def s4(x): return f"{q(x, 4)}"
def s2(x): return f"{q(x, 2)}"


def split(gst, intra):
    if not intra:
        return D(0), D(0), gst
    half = q(gst / 2, 2)  # CGST first: it takes the rounded half, SGST the rest
    return half, gst - half, D(0)


def line(l, mode, intra):
    gross = q(D(l["rate"]) * D(l["qty"]), 4)
    scheme = q(gross * D(l.get("schemePct", "0")) / 100, 4)
    disc = q((gross - scheme) * D(l.get("discountPct", "0")) / 100, 4)
    amount = gross - scheme - disc
    g, c = D(l["gstRate"]), D(l["cessPct"])
    if mode == "EXCLUSIVE":
        taxable = amount
        gst = q(taxable * g / 100, 2)
        cess = q(taxable * c / 100, 2)
    elif c == 0:
        taxable4 = q(amount * 100 / (g + 100), 4)
        gst = q(amount - taxable4, 2)
        taxable = amount - gst
        cess = D(0)
    else:
        # GST and cess both inside the price: back-calculate at g + c, then split the tax in proportion to g : c.
        taxable4 = q(amount * 100 / (100 + g + c), 4)
        tax = q(amount - taxable4, 2)
        cess = q(tax * c / (g + c), 2)
        gst = tax - cess
        taxable = amount - tax
    cg, sg, ig = split(gst, intra)
    return dict(gross=gross, scheme=scheme, discount=disc, taxable=taxable, gst=gst, cgst=cg, sgst=sg, igst=ig, cess=cess,
                total=taxable + gst + cess)


def invoice(inp):
    ls = [line(l, inp["mode"], inp["intraState"]) for l in inp["lines"]]
    total = sum(x["total"] for x in ls)
    grand = q(total, 0)
    return {
        "lines": [{k: (s2(v) if k in ("gst", "cgst", "sgst", "igst", "cess") else s4(v)) for k, v in x.items()} for x in ls],
        "taxable": s4(sum(x["taxable"] for x in ls)), "cgst": s2(sum(x["cgst"] for x in ls)),
        "sgst": s2(sum(x["sgst"] for x in ls)), "igst": s2(sum(x["igst"] for x in ls)),
        "cess": s2(sum(x["cess"] for x in ls)), "total": s4(total), "roundOff": s2(grand - total), "grandTotal": s2(grand),
    }


SRC = "Computed by scripts/vectors/generate_cess_vectors.py from CALCULATIONS.md sections 3, 4 and 24 with Python Decimal; NOT yet confirmed by Prakalya / CA (cess on the inclusive price is the builder's reading, RESEARCHED_ANSWERS R-55)."


def inv_case(name, mode, intra, lines):
    inp = {"fn": "invoiceCess", "mode": mode, "intraState": intra, "lines": lines}
    return {"name": name, "featureId": "GST-01", "status": "draft", "source": SRC, "input": inp, "expected": invoice(inp)}


def ln(rate, qty, gst, cess, **kw):
    return {"rate": rate, "qty": qty, "discountPct": kw.get("disc", "0"), "schemePct": kw.get("scheme", "0"), "gstRate": gst, "cessPct": cess}


cess = [
    inv_case("PTR line 28% + 12% cess, intra-state", "EXCLUSIVE", True, [ln("100.00", "10", "28", "12")]),
    inv_case("PTR line 28% + 12% cess, inter-state: cess is never split", "EXCLUSIVE", False, [ln("100.00", "10", "28", "12")]),
    inv_case("cess 0 gives the plain GST result", "EXCLUSIVE", True, [ln("33.33", "3", "18", "0")]),
    inv_case("discount comes off before cess", "EXCLUSIVE", True, [ln("250.00", "4", "18", "1", disc="10")]),
    inv_case("two lines, cess rounded per line", "EXCLUSIVE", True, [ln("17.35", "3", "12", "5"), ln("9.99", "7", "5", "12")]),
    inv_case("MRP-inclusive with cess: tax split g to c", "MRP_INCLUSIVE", True, [ln("1180.00", "1", "28", "12")]),
    inv_case("MRP-inclusive with cess, inter-state, odd paisa", "MRP_INCLUSIVE", False, [ln("249.00", "2", "18", "1")]),
    inv_case("MRP-inclusive, cess 0 equals the plain engine", "MRP_INCLUSIVE", True, [ln("33.60", "1", "5", "0")]),
]


def pos_case(name, branch, inp, supply, kind):
    i = {"fn": "placeOfSupply", "branchState": branch, **inp}
    return {"name": name, "featureId": "GST-01", "status": "draft", "source": "Rule: delivery state decides (IGST Act s.10); recipient GSTIN, else recipient state, else the branch (counter sale). RESEARCHED_ANSWERS R-54; NOT yet confirmed by Prakalya / CA.",
            "input": i, "expected": {"supplyState": supply, "supplyType": kind}}


pos = [
    pos_case("counter sale to an unknown walk-in: the branch's state", "33", {}, "33", "INTRA_STATE"),
    pos_case("registered recipient in the same state (GSTIN)", "33", {"gstin": "33ABCDE1234F1Z5"}, "33", "INTRA_STATE"),
    pos_case("registered recipient in another state (GSTIN)", "33", {"gstin": "29ABCDE1234F1Z5"}, "29", "INTER_STATE"),
    pos_case("GSTIN wins over a stale state on the party", "33", {"gstin": "29ABCDE1234F1Z5", "stateCode": "33"}, "29", "INTER_STATE"),
    pos_case("unregistered recipient with a state on record", "33", {"stateCode": "27"}, "27", "INTER_STATE"),
    pos_case("blank GSTIN falls back to the state", "33", {"gstin": "  ", "stateCode": "33"}, "33", "INTRA_STATE"),
]

for name, data in (("cess.json", cess), ("place-of-supply.json", pos)):
    (OUT / name).write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
print(f"wrote {len(cess)} cess and {len(pos)} place-of-supply cases")
