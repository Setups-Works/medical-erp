import { Eyebrow } from "./Eyebrow";

// Invented medicines and people; amounts are MRP-inclusive and add up (taxable 275.90 + GST 13.80 = 289.70).
const lines = [
  { item: "Paracetamol 650 mg", pack: "15 tabs", qty: "2", amt: "61.20", batch: "B · DL4521 · Exp 08/27", tag: null },
  { item: "Azithromycin 500 mg", pack: "3 tabs", qty: "1", amt: "119.50", batch: "B · AZ0917 · Exp 03/27", tag: "SCH H" },
  { item: "Cefixime 200 mg", pack: "10 tabs", qty: "1", amt: "109.00", batch: "B · CF2291 · Exp 01/27", tag: "SCH H1" },
];

/** The yellow showcase frame: three pieces of the counter flow drawn as real UI. */
export function BillShowcase() {
  return (
    <section className="sec center" id="features" style={{ borderTop: "none" }}>
      <div className="wrap">
        <Eyebrow>Retail counter · online + offline</Eyebrow>
        <h2 className="h2">One bill, and every rule checked before it prints</h2>

        <div className="frame stripes reveal">
          <div className="frame__grid">
            <div className="frame__col">
              <div className="card" style={{ padding: 16 }}>
                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8 }}>
                  <span className="micro">Search · name, salt or barcode</span>
                  <span className="kbd">F2</span>
                </div>
                <div className="scan mono">
                  <span>
                    cefix 200<span className="caret" />
                  </span>
                  <span className="chip chip--ok" style={{ fontSize: 11 }}>
                    3 MATCHES
                  </span>
                </div>
                <div style={{ fontSize: 12, color: "var(--muted)", marginTop: 10 }}>
                  Earliest-expiry batch picked first. Expired stock can&apos;t be billed.
                </div>
              </div>

              <div className="card" id="offline" style={{ padding: 16 }}>
                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8 }}>
                  <span className="micro">Counter 1 · desktop app</span>
                  <span className="chip chip--warn">● Offline</span>
                </div>
                <div style={{ display: "flex", alignItems: "baseline", gap: 10, marginTop: 14 }}>
                  <span className="num" style={{ fontSize: 34, fontWeight: 300, letterSpacing: "-0.04em", lineHeight: 1 }}>
                    12
                  </span>
                  <span style={{ fontSize: 13, color: "var(--muted)" }}>bills saved on this PC</span>
                </div>
                <div className="meter" style={{ marginTop: 14 }}>
                  <span />
                </div>
                <div style={{ fontSize: 12, color: "var(--muted)", marginTop: 8 }}>
                  Syncs safely when the internet is back — no duplicates.
                </div>
              </div>
            </div>

            <div className="card frame__main">
              <div style={{ display: "flex", alignItems: "center", gap: 14, flexWrap: "wrap" }}>
                <span className="avatar" style={{ width: 52, height: 52, boxShadow: "0 0 0 3px var(--sun-2)" }}>
                  KR
                </span>
                <div style={{ flex: 1, minWidth: 160 }}>
                  <div style={{ fontSize: 22, letterSpacing: "-0.02em" }}>Kavya Raman</div>
                  <div style={{ fontSize: 13, color: "var(--muted)" }}>+91 98•••••210 · Rx by Dr. A. Menon (Reg. 48213)</div>
                </div>
                <span className="chip chip--dark">BILL R-1042</span>
              </div>

              <div className="micro" style={{ marginTop: 24 }}>
                Items · batch · expiry
              </div>
              {lines.map((l) => (
                <div className="bill-line" key={l.item}>
                  <span>
                    <b style={{ fontWeight: 600 }}>{l.item}</b> <span style={{ color: "var(--subtle)" }}>· {l.pack}</span>
                    {l.tag ? (
                      <span className="chip chip--line" style={{ marginLeft: 8, fontSize: 11, padding: "2px 6px" }}>
                        {l.tag}
                      </span>
                    ) : null}
                  </span>
                  <span className="num" style={{ color: "var(--muted)" }}>
                    × {l.qty}
                  </span>
                  <span className="num" style={{ minWidth: 64, textAlign: "right" }}>
                    ₹{l.amt}
                  </span>
                  <span className="bill-line__meta mono">{l.batch}</span>
                </div>
              ))}

              <div className="totals num">
                <div>
                  <span>Taxable value</span>
                  <span>₹275.90</span>
                </div>
                <div>
                  <span>CGST 2.5% + SGST 2.5%</span>
                  <span>₹13.80</span>
                </div>
                <div>
                  <span>Round off</span>
                  <span>+₹0.30</span>
                </div>
                <div className="totals__grand">
                  <span>Total · UPI</span>
                  <span>₹290.00</span>
                </div>
              </div>

              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 10, flexWrap: "wrap", marginTop: 18 }}>
                <span className="chip chip--ok">✓ H1 register entry added</span>
                <span style={{ display: "inline-flex", gap: 8, alignItems: "center", fontSize: 13, color: "var(--muted)" }}>
                  <span className="kbd">F10</span> Save &amp; print
                </span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </section>
  );
}
