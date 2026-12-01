import Link from "next/link";
import { links } from "@/content/site";
import { ArrowIcon } from "./ArrowIcon";
import { Eyebrow } from "./Eyebrow";

const keys = [
  { k: "F2", t: "Find item" },
  { k: "F3", t: "Customer" },
  { k: "F5", t: "Batch" },
  { k: "F9", t: "Payment" },
  { k: "F10", t: "Save & print" },
];

const steps = [
  { t: "Scanned", d: "Barcode · 0 clicks", icon: "✓", bg: "var(--green)" },
  { t: "Batch picked", d: "FEFO · Exp 01/27", icon: "✓", bg: "var(--green)" },
  { t: "Saved & printed", d: "Bill R-1042 · ₹290", icon: "●", bg: "var(--blue)" },
];

const branches = [
  { n: "Anna Nagar", s: "₹48,210", c: "var(--green-live)" },
  { n: "T. Nagar", s: "₹36,940", c: "var(--green-live)" },
  { n: "Velachery", s: "₹29,505", c: "var(--green-live)" },
  { n: "Tambaram", s: "Offline · 6 queued", c: "var(--sun-1)" },
];

export function CounterSection() {
  return (
    <section className="sec sec--tint" id="counter">
      <div className="wrap">
        <div className="center">
          <Eyebrow>For medical shops</Eyebrow>
          <h2 className="h2">Built for the counter, not the back office</h2>
          <p className="lead" style={{ fontSize: 18, maxWidth: 640, marginTop: 16 }}>
            Keyboard-first and barcode-first, so a trained operator bills a five-line prescription without reaching for the
            mouse.
          </p>
        </div>

        <div className="bento">
          <div className="stage reveal reveal--left">
            <div className="stage__keys" aria-label="Keyboard shortcuts">
              {keys.map((k) => (
                <span className="stage__key" key={k.k}>
                  <span className="kbd">{k.k}</span>
                  {k.t}
                </span>
              ))}
            </div>
            <div className="stage__float">
              <span className="avatar" style={{ width: 28, height: 28, fontSize: 11 }}>
                SP
              </span>
              <b style={{ fontWeight: 600 }}>Suresh P.</b>
              <span style={{ color: "var(--muted)" }}>Regular · ₹1,240 due</span>
              <span className="chip chip--ok">Found by phone</span>
            </div>
            <div className="steps">
              {steps.map((s) => (
                <div className="step" key={s.t}>
                  <span className="step__dot" style={{ background: s.bg }}>
                    {s.icon}
                  </span>
                  <div>
                    <div style={{ fontSize: 14, fontWeight: 600 }}>{s.t}</div>
                    <div style={{ fontSize: 12, color: "var(--muted)" }}>{s.d}</div>
                  </div>
                </div>
              ))}
            </div>
          </div>

          <div className="card side reveal reveal--right">
            <h3 style={{ fontSize: 30, fontWeight: 300, letterSpacing: "-0.03em", lineHeight: 1.15 }}>
              Find the right medicine, not just the name
            </h3>
            <p className="body">
              Search by brand, salt, manufacturer or barcode. Stock and expiry show beside every batch, so the right strip
              leaves the shelf.
            </p>
            <div className="boxed">
              <div className="micro">Search</div>
              <div className="mono" style={{ fontSize: 18, letterSpacing: "0.02em", marginTop: 2 }}>
                paracetamol 650
              </div>
            </div>
            <div className="boxed" style={{ paddingTop: 4, paddingBottom: 4 }}>
              <div className="result result--on">
                <span>
                  <b style={{ fontWeight: 600 }}>Paracetamol 650</b> <small>· Arka Pharma</small>
                </span>
                <span className="num">₹30.60</span>
                <small className="mono">DL4521 · Exp 08/27 · 140 in stock</small>
              </div>
              <div className="result">
                <span>
                  <b style={{ fontWeight: 600 }}>Paracetamol 650</b> <small>· Medilane</small>
                </span>
                <span className="num">₹33.20</span>
                <small className="mono">CP1180 · Exp 11/27 · 62 in stock</small>
              </div>
              <div className="result">
                <span>
                  <b style={{ fontWeight: 600 }}>Paracetamol 650</b> <small>· Sunvia Labs</small>
                </span>
                <span className="num">₹29.80</span>
                <small className="mono">PC0332 · Exp 05/27 · 18 in stock</small>
              </div>
            </div>
          </div>
        </div>

        <div className="grid-auto trio">
          <div className="card lift reveal">
            <h3>Bills your customers can read</h3>
            <p className="body">Thermal or A4, with batch, expiry and GST split printed on every line.</p>
            <div className="receipt mono">
              <div>
                <span>Paracetamol 650 ×2 · DL4521</span>
                <span>61.20</span>
              </div>
              <div>
                <span>Azithromycin 500 ×1 · AZ0917</span>
                <span>119.50</span>
              </div>
              <div>
                <span>Cefixime 200 ×1 · CF2291</span>
                <span>109.00</span>
              </div>
              <div className="receipt__rule">
                <span>CGST 2.5% + SGST 2.5%</span>
                <span>13.80</span>
              </div>
              <div style={{ fontWeight: 700, color: "var(--ink)" }}>
                <span>TOTAL (incl. GST)</span>
                <span>₹290.00</span>
              </div>
            </div>
          </div>

          <div className="card lift reveal">
            <h3>The internet drops. Billing doesn&apos;t.</h3>
            <p className="body">The desktop app keeps a local copy and syncs each bill exactly once.</p>
            <div className="sync">
              <div className="sync__row">
                <span>Counter 1</span>
                <span className="chip chip--warn">Offline · 12 queued</span>
              </div>
              <div className="meter">
                <span />
              </div>
              <div className="sync__row">
                <span>Counter 2</span>
                <span className="chip chip--ok">Synced · just now</span>
              </div>
              <div className="sync__row">
                <span>Stock &amp; prices</span>
                <span className="chip chip--line">Refreshed 2 min ago</span>
              </div>
            </div>
          </div>

          <div className="card card--dark lift reveal">
            <h3>Your shops, from anywhere</h3>
            <p className="body">Today&apos;s sales, cash and dues by branch, on any browser.</p>
            {branches.map((b) => (
              <div className="dark-row" key={b.n}>
                <span>{b.n}</span>
                <span className="num" style={{ fontSize: 13, color: b.c }}>
                  {b.s}
                </span>
              </div>
            ))}
          </div>
        </div>

        <div className="center" style={{ marginTop: 40 }}>
          <Link href={links.demo} className="btn btn--dark" style={{ height: 48, padding: "0 22px" }}>
            <ArrowIcon />
            Book a demo
          </Link>
        </div>
      </div>
    </section>
  );
}
