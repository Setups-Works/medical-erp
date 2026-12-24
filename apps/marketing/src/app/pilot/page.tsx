import type { Metadata } from "next";
import { ContactForm } from "@/components/ContactForm";
import { CtaBand } from "@/components/CtaBand";
import { Eyebrow } from "@/components/Eyebrow";
import { PageHero } from "@/components/PageHero";
import { PilotCard } from "@/components/PilotCard";
import { Timeline } from "@/components/Timeline";

export const metadata: Metadata = {
  title: "Pilot program",
  description: "Join the Marunthagam pilot: guided setup, data import, on-site training and early-access pricing for our first pharmacies.",
};

const steps = [
  { t: "A short call", d: "We learn how your counters, purchases and accounts work today, and what hurts most." },
  { t: "Your data comes across", d: "Items, opening stock, customers, suppliers and outstanding are imported from Excel, CSV or your current software's export." },
  { t: "Counters set up and trained", d: "We install the desktop app, connect printers and scanners, and train your billing staff on the shortcuts." },
  { t: "Go live, side by side", d: "Run Marunthagam with your old system until you're confident. We watch the numbers with you." },
  { t: "Weekly check-ins", d: "Tell us what's slow or missing. Pilot feedback decides what we build next." },
];

const fit = [
  { t: "Medical shops", d: "One to ten branches, busy counters, a pharmacist who wants fewer registers by hand." },
  { t: "Pharmacy chains", d: "Several branches that need stock transfers and one view of the day's numbers." },
  { t: "Distributors", d: "Selling to retailers on credit, with schemes, price lists and e-invoicing to manage." },
];

export default function PilotPage() {
  return (
    <>
      <PageHero
        eyebrow="Pilot program · 2026"
        title={[{ text: "Help shape Marunthagam, " }, { text: "and get set up first", sun: true }]}
        lead="We're onboarding a small group of pharmacies and distributors before launch. Hands-on setup for you; honest feedback for us."
        primary={{ label: "Apply now", href: "#apply" }}
        secondary={{ label: "How a pilot runs", href: "#how" }}
      />

      <PilotCard />

      <section className="sec center" id="how">
        <div className="wrap">
          <Eyebrow>How a pilot usually runs</Eyebrow>
          <h2 className="h2">From first call to your counters running on Marunthagam</h2>
          <Timeline steps={steps} />
        </div>
      </section>

      <section className="sec sec--tint center">
        <div className="wrap">
          <Eyebrow>Who it&apos;s for</Eyebrow>
          <h2 className="h2">A good fit if you are…</h2>
          <div className="grid-auto" style={{ marginTop: 48 }}>
            {fit.map((f) => (
              <article key={f.t} className="card fcard lift reveal">
                <h3>{f.t}</h3>
                <p className="body">{f.d}</p>
              </article>
            ))}
          </div>
        </div>
      </section>

      <section className="sec" id="apply">
        <div className="wrap split">
          <div className="reveal reveal--left">
            <Eyebrow>Apply</Eyebrow>
            <h2 className="h2 h2--left">Tell us about your pharmacy</h2>
            <p className="body" style={{ fontSize: 17, marginTop: 16, maxWidth: 440 }}>
              Seats are limited so we can give every pilot real attention. We read every application ourselves.
            </p>
          </div>
          <div className="reveal reveal--right">
            <ContactForm purpose="pilot" />
          </div>
        </div>
      </section>

      <CtaBand title="Not ready for a pilot? Start with a demo." secondary={{ label: "All features", href: "/features/" }} />
    </>
  );
}
