import type { Metadata } from "next";
import Link from "next/link";
import { ArrowIcon } from "@/components/ArrowIcon";
import { CtaBand } from "@/components/CtaBand";
import { Eyebrow } from "@/components/Eyebrow";
import { Faq } from "@/components/Faq";
import { PageHero } from "@/components/PageHero";
import { links } from "@/content/site";

export const metadata: Metadata = {
  title: "Pricing",
  description: "Marunthagam plans are being finalised. Pilot pharmacies get early access and early-access pricing.",
};

// No prices until P7 pricing is approved (LANDING_PAGE.md §4): plans show what's included, not amounts.
const plans = [
  {
    name: "Retail",
    for: "Medical shops with one or a few counters",
    points: ["Counter billing with offline desktop app", "Batch & expiry, purchase, returns", "GST exports and accounts", "Schedule H1 register"],
  },
  {
    name: "Pilot",
    for: "Our first pharmacies and distributors",
    hot: true,
    points: ["Everything in your edition", "Guided setup and data import", "On-site counter training", "Early-access pricing when plans launch"],
  },
  {
    name: "Wholesale",
    for: "Distributors selling to retailers on credit",
    points: ["Orders, price lists and schemes", "Credit limits, ageing and collections", "e-Invoice and e-way bill", "Shared stock, GST and accounts"],
  },
];

const priceFaqs = [
  { q: "Why aren't prices listed?", a: "We're setting plans with our pilot pharmacies so they fit how Indian pharmacies actually buy software. Prices will be published before general launch." },
  { q: "Will pilots pay full price later?", a: "No. Pilot pharmacies get early-access pricing when plans launch, in return for honest feedback during the pilot." },
  { q: "Is there a charge per counter or branch?", a: "Plans will scale with branches and counters. We'll share the exact structure in your demo." },
  { q: "Are e-invoice and WhatsApp included?", a: "Some connections use third-party providers (a GST provider for e-invoice, a WhatsApp Business provider) that may have their own costs. We'll be upfront about them." },
];

export default function PricingPage() {
  return (
    <>
      <PageHero
        eyebrow="Pricing"
        title={[{ text: "Plans are being finalised " }, { text: "with our pilots", sun: true }]}
        lead="We'd rather set fair prices with real pharmacies than guess. Here's what each edition includes; book a demo and we'll talk numbers for your setup."
        primary={null}
      />

      <section className="sec center" style={{ borderTop: "none", paddingTop: 0 }}>
        <div className="wrap">
          <div className="grid-auto">
            {plans.map((p) => (
              <article key={p.name} className={p.hot ? "card plan plan--hot lift reveal" : "card plan lift reveal"}>
                <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: 8 }}>
                  <span className="prod__tag" style={{ color: "var(--ink-2)" }}>
                    {p.name.toUpperCase()}
                  </span>
                  {p.hot ? <span className="chip chip--dark">LIMITED SEATS</span> : null}
                </div>
                <div className="plan__price">{p.hot ? "Early access" : "Announced soon"}</div>
                <p className="body">{p.for}</p>
                <ul className="checks">
                  {p.points.map((x) => (
                    <li key={x}>{x}</li>
                  ))}
                </ul>
                <Link href={p.hot ? links.pilot : links.demo} className={p.hot ? "btn btn--sun" : "btn btn--dark"}>
                  <ArrowIcon size={14} />
                  {p.hot ? "Apply for the pilot" : "Book a demo"}
                </Link>
              </article>
            ))}
          </div>
        </div>
      </section>

      <section className="sec sec--tint center">
        <div className="wrap">
          <Eyebrow>Every plan</Eyebrow>
          <h2 className="h2">Included, whichever edition you choose</h2>
          <div className="marquee-static" style={{ marginTop: 40, display: "flex", flexWrap: "wrap", gap: 10, justifyContent: "center" }}>
            {["Cloud back office on any browser", "Desktop counter app", "Daily encrypted backups", "Audit trail", "Roles & permissions", "Data import on onboarding", "GST-ready exports", "Updates as we ship"].map((x) => (
              <span key={x} className="card reveal" style={{ padding: "10px 16px", fontSize: 15 }}>
                ✓ {x}
              </span>
            ))}
          </div>
        </div>
      </section>

      <Faq items={priceFaqs} title="Pricing questions" showAllLink />
      <CtaBand title="Get a price for your pharmacy" secondary={{ label: "Pilot program", href: "/pilot/" }} />
    </>
  );
}
