#!/usr/bin/env python3
"""Counter-bill vectors (POS-15): an independent Python implementation of CALCULATIONS.md (no engine is read).

Writes contracts/test-vectors/pricing/counter.json, which both PosMaths (Java) and counterBill (TypeScript) must match.
"""
import json
from decimal import Decimal as D, ROUND_HALF_UP, getcontext
from pathlib import Path

getcontext().prec = 40
OUT = Path(__file__).resolve().parents[2] / "contracts/test-vectors/pricing/counter.json"


def r(x, dp):
    return x.quantize(D(1).scaleb(-dp), rounding=ROUND_HALF_UP)


def money(x):
    v = r(x, 2)
    return format(abs(v) if v == 0 else v, "f")


def plain(x):
    s = format(x, "f")
    return s.rstrip("0").rstrip(".") if "." in s else s


def line(l, mode, intra):
    loose = "looseQty" in l
    per = D(l.get("unitsPerPack", "1"))
    rate = r(D(l["packRate"]) / per, 4) if loose else D(l["packRate"])
    billed = D(l["looseQty"] if loose else l["qty"])
    stock = r(billed / per, 4) if loose else billed
    item, bill = D(l.get("discountPct", "0")), D(l.get("billDiscountPct", "0"))
    combined = item + bill - item * bill / 100
    gross = r(rate * billed, 4)
    discount = r(gross * combined / 100, 4)
    amount = gross - discount
    g, c = D(l["gstRate"]), D(l.get("cessPct", "0"))
    if mode == "MRP_INCLUSIVE":
        tax = r(amount - r(amount * 100 / (g + c + 100), 4), 2)
        cess = r(tax * c / (g + c), 2) if c else D(0)
        gst, taxable, total = tax - cess, amount - tax, amount
    else:
        taxable = amount
        gst = r(taxable * g / 100, 2)
        cess = r(taxable * c / 100, 2)
        total = taxable + gst + cess
    half = r(gst / 2, 2)
    cgst, sgst, igst = (half, gst - half, D(0)) if intra else (D(0), D(0), gst)
    item_discount = min(r(gross * item / 100, 4), discount)
    packs = r(billed / per, 10) if loose else billed
    ceiling = r(D(l["packMrp"]) * packs, 2) + (D("0.01") if loose else 0)
    above = D(l["packRate"]) > D(l["packMrp"]) or r(total, 2) > ceiling
    return dict(unit=rate, stock=stock, gross=gross, item=item_discount, bill=discount - item_discount,
                taxable=taxable, cgst=cgst, sgst=sgst, igst=igst, cess=cess, total=total, above=above)


def case(name, lines, mode="MRP_INCLUSIVE", intra=True, rupee=True):
    priced = [line(l, mode, intra) for l in lines]
    s = lambda k: sum((p[k] for p in priced), D(0))
    total = s("total")
    grand = r(total, 0 if rupee else 2)
    return {
        "name": name, "featureId": "POS-15", "status": "draft",
        "source": "Independent Python implementation (scripts/vectors/generate_counter_vectors.py) of CALCULATIONS.md; NOT yet confirmed by Prakalya / CA",
        "input": {"fn": "counterBill", "mode": mode, "intraState": intra, "roundToRupee": rupee, "lines": lines},
        "expected": {
            "lines": [{"unitRate": plain(p["unit"]), "stockPacks": plain(p["stock"]), "itemDiscount": money(p["item"]),
                       "billDiscount": money(p["bill"]), "taxable": money(p["taxable"]),
                       "gst": money(p["cgst"] + p["sgst"] + p["igst"]), "cess": money(p["cess"]),
                       "total": money(p["total"]), "aboveMrp": p["above"]} for p in priced],
            "totals": {"subTotal": money(s("gross")), "itemDiscount": money(s("item")), "billDiscount": money(s("bill")),
                       "taxable": money(s("taxable")), "cgst": money(s("cgst")), "sgst": money(s("sgst")),
                       "igst": money(s("igst")), "cess": money(s("cess")), "roundOff": money(grand - total),
                       "grandTotal": money(grand)},
        },
    }


def l(rate, mrp, gst, **more):
    return {"packRate": rate, "packMrp": mrp, "gstRate": gst, **more}


CASES = [
    case("two strips at MRP, GST 12%", [l("112.00", "112.00", "12", qty="2")]),
    case("3 loose of a strip of 15, GST 5%", [l("33.60", "33.60", "5", unitsPerPack="15", looseQty="3")]),
    case("item discount then bill discount", [l("112.00", "112.00", "12", qty="3", discountPct="10", billDiscountPct="5")]),
    case("odd paisa and two rates, rounded to the rupee",
         [l("99.99", "99.99", "18", qty="1", billDiscountPct="2.5"), l("10.35", "10.35", "5", qty="3", billDiscountPct="2.5")]),
    case("cess inside an MRP-inclusive price", [l("140.00", "140.00", "28", qty="1", cessPct="12")]),
    case("part pack as a quantity, no rupee rounding", [l("57.45", "57.45", "5", qty="0.5", discountPct="7.5")], rupee=False),
    case("price above MRP is flagged", [l("120.00", "110.00", "12", qty="1")]),
    case("exclusive prices add GST and cess", [l("100.00", "150.00", "18", qty="2", discountPct="3", cessPct="1")], mode="EXCLUSIVE"),
]
OUT.write_text(json.dumps(CASES, indent=2) + "\n")
print(f"{len(CASES)} cases -> {OUT}")
