import type { Metadata } from "next";
import { CtaBand } from "@/components/CtaBand";
import { Eyebrow } from "@/components/Eyebrow";
import { OfflineDemo } from "@/components/OfflineDemo";
import { PageHero } from "@/components/PageHero";
import { Timeline } from "@/components/Timeline";

export const metadata: Metadata = {
  title: "Offline billing",
  description: "The Marunthagam desktop app keeps billing when the internet drops and syncs every bill exactly once when it returns.",
};

const steps = [
  { t: "The bill is saved on the counter PC", d: "The desktop app keeps an encrypted local copy of items, batches and prices, so billing doesn't wait for the internet." },
  { t: "It gets its own ID right there", d: "Every offline bill carries an ID generated on the device, which is how the server recognises it later." },
  { t: "It prints immediately", d: "Your customer leaves with a proper bill. Local stock goes down so the next operator sees realistic numbers." },
  { t: "It syncs exactly once", d: "When the connection returns, bills upload with automatic retries. A bill that already arrived is recognised by its ID — never duplicated." },
  { t: "Anything unusual is flagged, not overwritten", d: "If two counters sold the last strip of the same batch, the sale stands and a manager sees a sync issue to sort out." },
];

const facts = [
  { t: "Online · synced 12s ago", d: "Always visible on the counter, so nobody has to wonder." },
  { t: "Offline · 37 bills waiting", d: "Billing carries on; the count tells you what's queued." },
  { t: "Sync issue — 2 to review", d: "Managers get the details on a sync-issues screen." },
];

export default function OfflinePage() {
  return (
    <>
      <PageHero
        eyebrow="Desktop app · offline billing"
        title={[{ text: "The internet drops. " }, { text: "Billing doesn't.", sun: true }]}
        lead="Cloud software that stops when the connection does isn't acceptable at a counter with a queue. Marunthagam's desktop app keeps billing and syncs safely later."
        secondary={{ label: "Watch it work", href: "#demo" }}
      />

      <section className="sec center" id="demo" style={{ borderTop: "none", paddingTop: 0 }}>
        <div className="wrap">
          <OfflineDemo />
        </div>
      </section>

      <section className="sec center">
        <div className="wrap">
          <Eyebrow>How it works</Eyebrow>
          <h2 className="h2">Five steps between a sale and the cloud</h2>
          <Timeline steps={steps} />
        </div>
      </section>

      <section className="sec sec--tint center">
        <div className="wrap">
          <Eyebrow>Always know where you stand</Eyebrow>
          <h2 className="h2">One status line on every counter</h2>
          <div className="grid-auto" style={{ marginTop: 48 }}>
            {facts.map((f, i) => (
              <article key={f.t} className="card fcard lift reveal">
                <span className={i === 0 ? "chip chip--ok" : i === 1 ? "chip chip--warn" : "chip chip--line"}>{f.t}</span>
                <p className="body" style={{ marginTop: 14 }}>
                  {f.d}
                </p>
              </article>
            ))}
          </div>
          <p className="note">Offline mode covers counter billing, held bills and same-device returns. Stock transfers and counts need a connection.</p>
        </div>
      </section>

      <CtaBand title="Never turn a customer away because the internet is down" secondary={{ label: "Security", href: "/security/" }} />
    </>
  );
}
