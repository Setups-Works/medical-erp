import type { Metadata } from "next";
import Link from "next/link";
import { CtaBand } from "@/components/CtaBand";
import { Eyebrow } from "@/components/Eyebrow";
import { GstStepper } from "@/components/GstStepper";
import { PageHero } from "@/components/PageHero";

export const metadata: Metadata = {
  title: "GST and compliance",
  description: "Marunthagam prepares, validates and exports GST data, and helps you keep the Schedule H1 register. It does not file returns for you.",
};

const schedules = [
  { b: "H", c: "chip--line", t: "Schedule H", d: "Prescription-only medicines. Marunthagam asks for prescription details at the line." },
  { b: "H1", c: "chip--dark", t: "Schedule H1", d: "Stricter prescription medicines. The H1 register builds itself from sales, printable and exportable." },
  { b: "X", c: "chip--warn", t: "Schedule X / NDPS", d: "Highly controlled medicines with stricter records. Planned for a later phase." },
];

const helps = [
  { t: "Prepare", d: "Posted invoices, returns and credit notes are pulled together for the month." },
  { t: "Validate", d: "GSTIN format, HSN and tax splits are checked before anything leaves." },
  { t: "Export", d: "GSTR-1 and GSTR-3B data is exported for you or your CA to upload." },
  { t: "Exact maths", d: "Tax is computed in whole paise, identically online and offline, and checked against shared test vectors." },
  { t: "Effective-dated rates", d: "Tax rates are settings with start dates, so a rate change needs no new release." },
  { t: "Licence reminders", d: "Drug licence and registration expiry reminders, and blocks on retailers with an expired licence." },
];

export default function GstPage() {
  return (
    <>
      <PageHero
        eyebrow="GST & compliance"
        title={[{ text: "Returns-ready data, " }, { text: "checked before export", sun: true }]}
        lead="Marunthagam prepares, validates and exports your GST data. Filing stays with you or your CA. And it helps you keep Schedule records, while the pharmacist's legal responsibility stays with the pharmacist."
        secondary={{ label: "Learn the terms", href: "/glossary/" }}
      />

      <section className="sec center" style={{ borderTop: "none", paddingTop: 0 }}>
        <div className="wrap">
          <Eyebrow>Try it</Eyebrow>
          <h2 className="h2">Run a month-end check</h2>
          <div style={{ marginTop: 36, textAlign: "left" }}>
            <GstStepper />
          </div>
        </div>
      </section>

      <section className="sec sec--tint center">
        <div className="wrap">
          <Eyebrow>What it does</Eyebrow>
          <h2 className="h2">Less month-end scramble, fewer notices</h2>
          <div className="grid-auto" style={{ marginTop: 48, textAlign: "left" }}>
            {helps.map((h) => (
              <article key={h.t} className="card lift reveal" style={{ padding: 24 }}>
                <h3 className="h3" style={{ fontSize: 20, fontWeight: 500 }}>{h.t}</h3>
                <p className="body" style={{ marginTop: 8 }}>{h.d}</p>
              </article>
            ))}
          </div>
        </div>
      </section>

      <section className="sec center">
        <div className="wrap">
          <Eyebrow>Schedule medicines</Eyebrow>
          <h2 className="h2">Every medicine knows its schedule</h2>
          <div className="grid-auto" style={{ marginTop: 48, textAlign: "left" }}>
            {schedules.map((s) => (
              <article key={s.t} className="card lift reveal" style={{ padding: 24 }}>
                <span className={`chip ${s.c}`}>{s.b}</span>
                <h3 className="h3" style={{ fontSize: 20, fontWeight: 500, marginTop: 12 }}>{s.t}</h3>
                <p className="body" style={{ marginTop: 8 }}>{s.d}</p>
              </article>
            ))}
          </div>
          <div className="card x-honest">
            <b>What Marunthagam does not do</b>
            <p className="body">It does not file GST returns for you, and it does not replace the pharmacist&apos;s legal responsibility. Compliance workflows ship only after the rule has been confirmed. See <Link href="/faq/" className="link-arrow">the FAQ</Link>.</p>
          </div>
        </div>
      </section>
      <CtaBand />
    </>
  );
}
