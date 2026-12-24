import type { Metadata } from "next";
import { BillShowcase } from "@/components/BillShowcase";
import { CounterSection } from "@/components/CounterSection";
import { CtaBand } from "@/components/CtaBand";
import { Eyebrow } from "@/components/Eyebrow";
import { Faq } from "@/components/Faq";
import { PageHero } from "@/components/PageHero";
import { PosDemo } from "@/components/PosDemo";
import { faqs } from "@/content/site";

export const metadata: Metadata = {
  title: "Retail edition",
  description: "Keyboard-first counter billing for medical shops and chains: FEFO batches, prescription checks, offline billing and owner reports.",
};

const cards = [
  {
    t: "Right batch, every time",
    d: "The earliest-expiry batch is picked first and expired stock can't be billed, so nothing walks out that shouldn't.",
    i: "M4 7h16M4 12h10M4 17h6",
  },
  {
    t: "Prescriptions where the law needs them",
    d: "Schedule H, H1 and X items ask for doctor and Rx details before the bill saves. The H1 register fills itself.",
    i: "M9 12l2 2 4-4M12 3l8 4v5c0 5-3.5 8-8 9-4.5-1-8-4-8-9V7z",
  },
  {
    t: "Every payment mode in one bill",
    d: "Cash, UPI, card and credit split across one bill, with change worked out and UPI QR on screen.",
    i: "M3 7h18v10H3zM3 11h18",
  },
  {
    t: "Returns without the mess",
    d: "Returns are taken against the original bill and issue a credit note. Posted bills are never edited.",
    i: "M9 14L4 9l5-5M4 9h11a5 5 0 010 10h-3",
  },
  {
    t: "Customers by phone number",
    d: "Find a regular by mobile, see their past bills and dues, and add a new one in a second.",
    i: "M16 7a4 4 0 11-8 0 4 4 0 018 0zM4 21a8 8 0 0116 0",
  },
  {
    t: "Near-expiry before it's a loss",
    d: "30, 60 and 90-day expiry views with one-click return to supplier, discount or transfer.",
    i: "M12 8v4l3 2M12 3a9 9 0 100 18 9 9 0 000-18z",
  },
];

export default function RetailPage() {
  return (
    <>
      <PageHero
        eyebrow="Retail edition · medical shops & chains"
        title={[{ text: "Counter billing that " }, { text: "keeps the queue moving", sun: true }]}
        lead="Barcode-first, keyboard-first billing with the right batch, the right tax and the right paperwork — online or offline."
        secondary={{ label: "Try it below", href: "#try" }}
      />

      <section className="sec center" id="try" style={{ borderTop: "none", paddingTop: 0 }}>
        <div className="wrap">
          <PosDemo />
        </div>
      </section>

      <section className="sec center">
        <div className="wrap">
          <Eyebrow>Made for medical shops</Eyebrow>
          <h2 className="h2">The details that matter at a pharmacy counter</h2>
          <div className="grid-auto" style={{ marginTop: 48 }}>
            {cards.map((c) => (
              <article key={c.t} className="card fcard lift reveal">
                <div className="fcard__icon">
                  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                    <path d={c.i} />
                  </svg>
                </div>
                <h3>{c.t}</h3>
                <p className="body">{c.d}</p>
              </article>
            ))}
          </div>
        </div>
      </section>

      <BillShowcase />
      <CounterSection />
      <Faq items={faqs.filter((f) => /offline|Schedule|data from|mobile/i.test(f.q))} title="Retail questions" showAllLink />
      <CtaBand title="See Marunthagam at your own counter" secondary={{ label: "Wholesale edition", href: "/wholesale/" }} />
    </>
  );
}
