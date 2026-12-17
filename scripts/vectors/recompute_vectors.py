#!/usr/bin/env python3
"""Independent recompute of every draft vector in contracts/test-vectors (Hub #965).

Written only from docs/architecture/CALCULATIONS.md with Python Decimal; it does not read the TypeScript engine or the
other generators. Run: python3 scripts/vectors/recompute_vectors.py [--write-source]
Exit code 1 if any case differs. With --write-source it appends the recompute result to each case's `source`.
Where the document is silent the script uses the ASSUMPTIONS listed below and reports them.
"""
import glob, json, sys, calendar
from datetime import date
from decimal import Decimal as D, ROUND_HALF_UP, ROUND_FLOOR

def q(x, places): return x.quantize(D(1).scaleb(-places), rounding=ROUND_HALF_UP)
def r4(x): return q(x, 4)
def r2(x): return q(x, 2)
def s4(x): return f"{r4(x)}"
def s2(x): return f"{r2(x)}"

FINDINGS = []

def split_gst(gst, intra):
    """§3: CGST and SGST are half of GST at 2 dp, the odd paisa goes to CGST."""
    if not intra: return D(0), D(0), gst
    paise = int((gst * 100).to_integral_value())
    c = (paise + 1) // 2
    return D(c) / 100, D(paise - c) / 100, D(0)

lines_name = ['']

def line(l, mode, intra):
    rate, qty = D(l['rate']), D(l['qty'])
    gross = r4(rate * qty)
    scheme = r4(gross * D(l.get('schemePct', '0')) / 100)           # §5: scheme % before trade discount
    disc_base = gross - scheme
    disc = r4((gross if mode == 'MRP_INCLUSIVE' else disc_base) * D(l.get('discountPct', '0')) / 100)
    g = D(l['gstRate']) / 100
    if mode == 'MRP_INCLUSIVE':
        net = gross - disc
        # ASSUMPTION A1 (not stated in §2): the bill total must stay equal to the MRP, so GST is rounded first and
        # taxable = net - gst. The literal reading (taxable = net / (1 + rate) at 4 dp) gives totals like 248.9969.
        gst = r2(net * g / (1 + g))
        taxable = net - gst
        literal = r4(net / (1 + g))
        if literal != taxable: FINDINGS.append((lines_name[0], str(literal), str(taxable)))
    else:
        taxable = gross - scheme - disc
        gst = r2(taxable * g)
    c, s, i = split_gst(gst, intra)
    return dict(gross=gross, scheme=scheme, discount=disc, taxable=taxable, gst=gst, cgst=c, sgst=s, igst=i,
                total=taxable + gst)

def invoice(inp):
    mode, intra = inp['mode'], inp['intraState']
    ls = [line(l, mode, intra) for l in inp['lines']]
    total = sum(x['total'] for x in ls)
    grand = total.quantize(D(1), rounding=ROUND_HALF_UP)
    out = dict(lines=[{k: (s2(v) if k in ('gst', 'cgst', 'sgst', 'igst') else s4(v)) for k, v in x.items()} for x in ls],
               taxable=s4(sum(x['taxable'] for x in ls)), cgst=s2(sum(x['cgst'] for x in ls)),
               sgst=s2(sum(x['sgst'] for x in ls)), igst=s2(sum(x['igst'] for x in ls)), total=s4(total),
               roundOff=s2(grand - total), grandTotal=s2(grand))
    return out

def largest_remainder(amounts, discount):
    """§8: allocate in proportion to amount, 2 dp, largest remainder, ties to the earlier line."""
    amts = [D(a) for a in amounts]; tot = sum(amts); disc = D(discount)
    exact = [disc * a / tot for a in amts]
    shares = [(e * 100).to_integral_value(rounding=ROUND_FLOOR) for e in exact]
    left = int((disc * 100) - sum(shares))
    order = sorted(range(len(amts)), key=lambda k: (-(exact[k] * 100 - shares[k]), k))
    for k in order[:left]: shares[k] += 1
    return [D(x) / 100 for x in shares]

def fn(inp):
    f = inp['fn']
    if f == 'interestSimple':
        return {'interest': s2(D(inp['amount']) * D(inp['ratePct']) / 100 * D(inp['days']) / D(inp['basisDays']))}
    if f == 'interestCompoundMonthly':
        p, r, m = D(inp['amount']), D(inp['ratePct']) / 100 / 12, int(inp['months'])
        return {'interest': s2(p * ((1 + r) ** m - 1))}
    if f == 'tds':
        before, amt, th = D(inp['cumulativeBefore']), D(inp['amount']), D(inp['threshold'])
        above = max(D(0), before + amt - max(th, before))            # only the part above the threshold is taxed
        return {'taxableAboveThreshold': s2(above), 'tds': s2(above * D(inp['ratePct']) / 100)}
    if f == 'allocatePayment':
        left, out = D(inp['amount']), []
        for inv in inp['invoices']:
            a = min(left, D(inv['outstanding']))
            if a > 0: out.append({'id': inv['id'], 'amount': s2(a)})
            left -= a
        return {'allocations': out, 'onAccount': s2(left)}
    if f == 'changeDue':
        return {'change': s2(max(D(0), sum(D(x) for x in inp['tenderedCash']) - D(inp['billTotal'])))}
    if f == 'creditCheck':
        e = D(inp['outstanding']) + D(inp['unposted']) + D(inp['bill'])
        return {'exposure': s2(e), 'withinLimit': e <= D(inp['limit'])}
    if f == 'reorder':
        avg = D(inp['soldUnits']) / D(inp['days'])
        rp = avg * D(inp['leadTimeDays']) + D(inp['safetyStock'])
        oh, oo, rs = D(inp['onHand']), D(inp['onOrder']), D(inp['reserved'])
        sug = max(D(0), D(inp['maxQty']) - (oh + oo - rs))
        return {'avgDailySale': s4(avg), 'reorderPoint': f"{rp.quantize(D(1), rounding=ROUND_HALF_UP)}",
                'available': f"{(oh - rs).normalize():f}", 'suggestedQty': f"{sug.normalize():f}"}
    if f == 'expiryStatus':
        m, y = inp['expiry'].split('/'); y, m = int(y), int(m)
        exp = date(y, m, calendar.monthrange(y, m)[1])
        today = date.fromisoformat(inp['today']); left = (exp - today).days
        st = 'expired' if left < 0 else ('near_expiry' if left <= int(inp['nearExpiryDays']) else 'ok')
        return {'expiryDate': exp.isoformat(), 'daysLeft': str(left), 'status': st}
    if f == 'allocateBillDiscount':
        sh = largest_remainder(inp['amounts'], inp['discount'])
        return {'shares': [s2(x) for x in sh], 'sum': s2(sum(sh))}
    if f == 'looseSale':
        mrp, upp, qty = D(inp['mrp']), D(inp['unitsPerPack']), D(inp['looseQty'])
        loose = r4(mrp / upp)                                          # §7
        gross = r4(loose * qty)
        net = gross - r4(gross * D(inp['discountPct']) / 100)
        g = D(inp['gstRate']) / 100
        gst = r2(net - r4(net / (1 + g)))
        taxable = net - gst                                            # ASSUMPTION A1: taxable = net - rounded gst
        c, s, i = split_gst(gst, inp['intraState'])
        return {'looseMrp': s4(loose), 'stockOutPacks': s4(qty / upp), 'gross': s4(gross), 'taxable': s4(taxable),
                'gst': s2(gst), 'cgst': s2(c), 'sgst': s2(s), 'total': s4(net)}
    if f == 'margin':
        sale, cost = D(inp['saleExGst']), D(inp['cost'])
        return {'marginPct': s2((sale - cost) / sale * 100), 'markupPct': s2((sale - cost) / cost * 100)}
    if f == 'weightedAverage':
        oq, oa, iq, ic = D(inp['oldQty']), D(inp['oldAvg']), D(inp['inQty']), D(inp['inCost'])
        return {'newAvg': s4((oq * oa + iq * ic) / (oq + iq))}
    if f == 'landedCost':
        ls = inp['lines']; tot = sum(D(l['taxable']) for l in ls)
        shares = largest_remainder([l['taxable'] for l in ls], inp['freight'])
        out = []
        for l, sh in zip(ls, shares):
            val = D(l['taxable']) + sh + D(l['nonClaimableTax'])
            out.append({'freightShare': s2(sh), 'landedValue': s4(val),
                        'landedCostPerUnit': s4(val / (D(l['billedQty']) + D(l['freeQty'])))})
        return {'lines': out}
    if f == 'suggestedPtr':
        return {'ptr': s2(D(inp['mrp']) / (1 + D(inp['gstRate']) / 100) * (1 - D(inp['marginPct']) / 100))}
    if f == 'combinedBill':
        intra = inp['intraState']; sign = {'SALE': 1, 'REPLACEMENT': 1, 'SALES_RETURN': -1, 'BRK_EXP_RETURN': -1}
        out_t = ret_t = D(0); heads = [D(0)] * 3
        for l in inp['lines']:
            x = line({**l, 'discountPct': l.get('discountPct', '0')}, 'EXCLUSIVE', intra)
            sg = sign[l['section']]
            if sg > 0: out_t += x['taxable']
            else: ret_t += x['taxable']
            for k, key in enumerate(('cgst', 'sgst', 'igst')): heads[k] += sg * x[key]
        charges = D(inp['freight']) + D(inp['insurance'])
        cg = r2(charges * D(inp['chargesGstRate']) / 100)
        cc, cs, ci = split_gst(cg, intra)
        heads = [heads[0] + cc, heads[1] + cs, heads[2] + ci]
        total = out_t - ret_t + charges + sum(heads)
        grand = total.quantize(D(1), rounding=ROUND_HALF_UP)
        return {'taxableOut': s4(out_t), 'taxableReturns': s4(ret_t), 'charges': s2(charges), 'chargesGst': s2(cg),
                'cgst': s2(heads[0]), 'sgst': s2(heads[1]), 'igst': s2(heads[2]), 'total': s4(total),
                'roundOff': s2(grand - total), 'grandTotal': s2(grand)}
    raise SystemExit(f'unknown fn {f}')

def compute(inp):
    return fn(inp) if 'fn' in inp else invoice(inp)

def main():
    write = '--write-source' in sys.argv
    bad = n = 0
    for path in sorted(glob.glob('contracts/test-vectors/*/*.json')):
        cases = json.load(open(path)); changed = False
        for c in cases:
            n += 1
            lines_name[0] = c['name']
            try: got = compute(c['input'])
            except Exception as e: got = {'error': repr(e)}
            ok = got == c['expected']
            if not ok:
                bad += 1
                print(f"MISMATCH {path} :: {c['name']}")
                for k in c['expected']:
                    if got.get(k) != c['expected'][k]: print(f"   {k}: vector={json.dumps(c['expected'][k])[:160]} recompute={json.dumps(got.get(k))[:160]}")
            if write:
                tag = ' Recomputed 2026-12-13 from CALCULATIONS.md by scripts/vectors/recompute_vectors.py: ' + ('MATCH.' if ok else 'DIFFERS, see Hub #965.')
                if 'Recomputed 2026-12-13' not in c['source']:
                    c['source'] += tag; changed = True
        if write and changed:
            json.dump(cases, open(path, 'w'), indent=2, ensure_ascii=False); open(path, 'a').write('\n')
    for name, lit, used in sorted(set(FINDINGS)):
        print(f"A1 finding: {name}: literal §2 taxable {lit}, vector taxable {used}")
    print(f"{n} cases, {n - bad} match, {bad} differ")
    sys.exit(1 if bad else 0)

main()
