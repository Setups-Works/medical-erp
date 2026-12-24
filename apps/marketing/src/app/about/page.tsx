import type { Metadata } from "next";
import { CountUp } from "@/components/CountUp";
import { CtaBand } from "@/components/CtaBand";
import { Eyebrow } from "@/components/Eyebrow";
import { PageHero } from "@/components/PageHero";

export const metadata: Metadata = {
  title: "About",
  description: "Marunthagam is built by Setups Works in India: pharmacy software that keeps billing at the counter and keeps money and stock right.",
};

const principles = [
  { t: "Security and isolation first", d: "Each business's data is walled off from every other, enforced by the database itself." },
  { t: "Billing and stock are always right", d: "Posted documents are immutable and every stock change goes through a ledger." },
  { t: "The counter never stops", d: "Offline desktop billing with safe sync, because queues don't wait for the internet." },
  { t: "Fast at the counter, calm in the office", d: "Keyboard-first where speed matters; clear and quiet everywhere else." },
  { t: "One codebase, two editions", d: "Retail and wholesale share masters, stock, accounts and reports, so chains and distributors don't run two systems." },
  { t: "Helpers, not shortcuts, for compliance", d: "We make registers and GST data easy. Legal responsibility stays where the law puts it." },
];

export default function AboutPage() {
  return (
    <>
      <PageHero
        eyebrow="About Marunthagam"
        title={[{ text: "Pharmacy management, " }, { text: "simplified", sun: true }]}
        lead="Most pharmacies still run on old single-PC software: weak expiry control, H1 registers by hand, painful GST returns and no view of the shop from outside it. Cloud tools exist, but they stop when the internet does. We're building Marunthagam to fix that."
        primary={{ label: "Talk to us", href: "/contact/" }}
      />

      <div className="stats reveal">
        <div className="stat">
          <b>
            <CountUp to={2} />
          </b>
          <span>editions: retail and wholesale</span>
        </div>
        <div className="stat">
          <b>
            <CountUp to={1} />
          </b>
          <span>platform for masters, stock, GST and accounts</span>
        </div>
        <div className="stat">
          <b>
            <CountUp to={7} />
          </b>
          <span>people building it at Setups Works</span>
        </div>
        <div className="stat">
          <b>
            <CountUp to={0} suffix=" edits" />
          </b>
          <span>to a posted bill, ever</span>
        </div>
      </div>

      <section className="sec center" style={{ borderTop: "none" }}>
        <div className="wrap">
          <Eyebrow>What we believe</Eyebrow>
          <h2 className="h2">Six principles behind every screen</h2>
          <div className="grid-auto" style={{ marginTop: 48 }}>
            {principles.map((p, i) => (
              <article key={p.t} className="card fcard lift reveal">
                <div className="fcard__icon num" style={{ fontWeight: 700 }}>
                  {String(i + 1).padStart(2, "0")}
                </div>
                <h3>{p.t}</h3>
                <p className="body">{p.d}</p>
              </article>
            ))}
          </div>
        </div>
      </section>

      <section className="sec sec--tint">
        <div className="wrap split">
          <div className="reveal reveal--left">
            <Eyebrow>Who builds it</Eyebrow>
            <h2 className="h2 h2--left">Setups Works, India</h2>
          </div>
          <div className="reveal reveal--right">
            <p className="body" style={{ fontSize: 17 }}>
              Marunthagam is designed and built by Setups Works: engineers, a pharmacy business analyst, QA and DevOps working side by side.
              Every pharmacy and tax rule is written down and checked before it becomes code, and every money or stock flow is
              tested end to end.
            </p>
            <p className="body" style={{ fontSize: 17, marginTop: 16 }}>
              We&apos;re running Marunthagam with pilot pharmacies before launch, because the best judge of counter software is a counter
              with a queue.
            </p>
          </div>
        </div>
      </section>

      <CtaBand title="Want to help shape Marunthagam?" secondary={{ label: "Pilot program", href: "/pilot/" }} />
    </>
  );
}
