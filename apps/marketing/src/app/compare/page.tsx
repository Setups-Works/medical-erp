import type { Metadata } from "next";
import Link from "next/link";
import { ComparisonTable } from "@/components/ComparisonTable";
import { CtaBand } from "@/components/CtaBand";
import { Eyebrow } from "@/components/Eyebrow";
import { PageHero } from "@/components/PageHero";
import { differences, notAdopted } from "@/content/compare";

export const metadata: Metadata = {
  title: "Marunthagam vs other pharmacy software",
  description: "An honest, sourced comparison of Marunthagam with Marg, Vyapar, eVitalRx, GoFrugal and Varthagam: what they advertise, what Marunthagam plans, and where Marunthagam aims to differ.",
};

export default function ComparePage() {
  return (
    <>
      <PageHero
        eyebrow="Compare"
        title={[{ text: "How Marunthagam stacks up against " }, { text: "what's out there", sun: true }]}
        lead="We audited five pharmacy products feature by feature. Here is what they advertise, what Marunthagam plans, and where we aim to be different. Marunthagam is in its foundation phase, so every Marunthagam entry is planned, not shipped."
        primary={{ label: "Book a demo", href: "/contact/" }}
        secondary={{ label: "See the roadmap", href: "/roadmap/" }}
      />

      <section className="sec" style={{ borderTop: "none", paddingTop: 0 }}>
        <div className="wrap">
          <p className="x-note" style={{ marginBottom: 24 }}>
            ✓ means the vendor advertises it on a page we read. A dash means we did not find it there, which is not proof it doesn&apos;t exist. Vendor claims are unverified.
          </p>
          <ComparisonTable />
        </div>
      </section>

      <section className="sec sec--tint center">
        <div className="wrap">
          <Eyebrow>Where Marunthagam aims to differ</Eyebrow>
          <h2 className="h2">Built around integrity, not just features</h2>
          <p className="lead">The pages we read did not advertise these. That is not proof the others lack them.</p>
          <div className="grid-auto" style={{ marginTop: 48, textAlign: "left" }}>
            {differences.map((d) => (
              <article key={d.t} className="card lift reveal" style={{ padding: 24 }}>
                <h3 className="h3" style={{ fontSize: 20, fontWeight: 500 }}>{d.t}</h3>
                <p className="body" style={{ marginTop: 8 }}>{d.d}</p>
              </article>
            ))}
          </div>
        </div>
      </section>

      <section className="sec center">
        <div className="wrap">
          <Eyebrow>Chosen not to build</Eyebrow>
          <h2 className="h2">What we deliberately left out</h2>
          <div className="grid-auto" style={{ marginTop: 40, textAlign: "left", maxWidth: 760, marginInline: "auto" }}>
            {notAdopted.map((d) => (
              <article key={d.t} className="card reveal" style={{ padding: 24 }}>
                <h3 className="h3" style={{ fontSize: 19, fontWeight: 500 }}>{d.t}</h3>
                <p className="body" style={{ marginTop: 8 }}>{d.d}</p>
              </article>
            ))}
          </div>
          <p className="x-note" style={{ marginTop: 32 }}>
            Source: internal competitor audit, 24 Nov 2026. Product names belong to their owners. See also the <Link href="/features/" className="link-arrow">full feature list</Link>.
          </p>
        </div>
      </section>
      <CtaBand />
    </>
  );
}
