import type { Metadata } from "next";
import { CountUp } from "@/components/CountUp";
import { CtaBand } from "@/components/CtaBand";
import { Eyebrow } from "@/components/Eyebrow";
import { PageHero } from "@/components/PageHero";
import { Timeline } from "@/components/Timeline";

export const metadata: Metadata = {
  title: "Wholesale edition",
  description: "Orders, price lists, schemes, credit control, e-invoice and e-way bill for pharmaceutical distributors.",
};

const flow = [
  { t: "Order comes in", d: "By phone or WhatsApp. Pick the retailer and their price list loads with it." },
  { t: "Schemes apply themselves", d: "10 + 1, percentage or value schemes are worked out line by line, free quantity included." },
  { t: "Credit is checked", d: "Over the limit or overdue? The order is held for approval instead of quietly going out." },
  { t: "Invoice, e-invoice, e-way bill", d: "Batches are picked by expiry, the IRN and QR are generated where required, and the e-way bill follows." },
  { t: "Collections close the loop", d: "Payments are matched to bills, ageing updates, and the retailer's statement is a click away." },
];

export default function WholesalePage() {
  return (
    <>
      <PageHero
        eyebrow="Wholesale edition · distributors"
        title={[{ text: "Sell to retailers on credit " }, { text: "without losing sleep", sun: true }]}
        lead="Orders, price lists, schemes and credit limits checked on every invoice, with e-invoice and e-way bill built in."
        secondary={{ label: "See the order flow", href: "#flow" }}
      />

      <section className="sec center" style={{ borderTop: "none", paddingTop: 0 }}>
        <div className="wrap">
          <div className="ws-grid reveal">
            <div className="card">
              <div className="micro">Order · Kaveri Medicals</div>
              <div className="bill-line">
                <span>
                  <b style={{ fontWeight: 600 }}>Cefixime 200 mg</b> <span style={{ color: "var(--subtle)" }}>· 10 tabs</span>
                </span>
                <span className="num" style={{ color: "var(--muted)" }}>
                  × 50
                </span>
                <span className="chip chip--ok">+5 free</span>
              </div>
              <div className="bill-line">
                <span>
                  <b style={{ fontWeight: 600 }}>Pantoprazole 40 mg</b> <span style={{ color: "var(--subtle)" }}>· 15 tabs</span>
                </span>
                <span className="num" style={{ color: "var(--muted)" }}>
                  × 30
                </span>
                <span className="chip chip--ok">+3 free</span>
              </div>
              <div className="bill-line">
                <span>
                  <b style={{ fontWeight: 600 }}>ORS sachet</b> <span style={{ color: "var(--subtle)" }}>· 21 g</span>
                </span>
                <span className="num" style={{ color: "var(--muted)" }}>
                  × 200
                </span>
                <span className="chip chip--line">Price list B</span>
              </div>
              <div style={{ fontSize: 13, color: "var(--muted)", marginTop: 14 }}>Scheme 10 + 1 applied automatically.</div>
            </div>

            <div className="card">
              <div className="micro">Credit · Kaveri Medicals</div>
              <div style={{ display: "flex", alignItems: "baseline", gap: 8, marginTop: 14 }}>
                <span style={{ fontSize: 40, fontWeight: 300, letterSpacing: "-0.04em", lineHeight: 1 }}>
                  <CountUp to={42300} prefix="₹" />
                </span>
                <span style={{ color: "var(--muted)", fontSize: 14 }}>of ₹60,000 limit</span>
              </div>
              <div className="credit">
                <span style={{ ["--w" as string]: "70.5%" }} />
              </div>
              <div className="bill-line" style={{ marginTop: 14 }}>
                <span>Overdue over 30 days</span>
                <span />
                <span className="num">₹0</span>
              </div>
              <div className="bill-line">
                <span>This order</span>
                <span />
                <span className="num">₹14,860</span>
              </div>
              <div style={{ marginTop: 14 }}>
                <span className="chip chip--ok">✓ Within limit · ₹2,840 left after this order</span>
              </div>
            </div>

            <div className="card">
              <div className="micro">Invoice W-2291 · statutory</div>
              {["Batches picked by expiry", "Invoice posted", "e-Invoice IRN + QR", "e-Way bill"].map((s, i) => (
                <div className="estep" key={s}>
                  <span className="estep__dot" style={{ ["--i" as string]: i }}>
                    ✓
                  </span>
                  {s}
                </div>
              ))}
              <div style={{ fontSize: 13, color: "var(--muted)", marginTop: 12 }}>
                Generated through a GST provider where your turnover requires it.
              </div>
            </div>
          </div>
        </div>
      </section>

      <section className="sec center" id="flow">
        <div className="wrap">
          <Eyebrow>From order to collection</Eyebrow>
          <h2 className="h2">One flow, every check built in</h2>
          <Timeline steps={flow} />
        </div>
      </section>

      <CtaBand title="Bring your order desk and accounts onto one system" secondary={{ label: "All features", href: "/features/#wholesale" }} />
    </>
  );
}
