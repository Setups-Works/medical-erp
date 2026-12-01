import type { Metadata } from "next";
import { CapabilityMarquee } from "@/components/CapabilityMarquee";
import { CtaBand } from "@/components/CtaBand";
import { Eyebrow } from "@/components/Eyebrow";
import { FeatureTabs } from "@/components/FeatureTabs";
import { PageHero } from "@/components/PageHero";
import { modules } from "@/content/features";

export const metadata: Metadata = {
  title: "Features",
  description: "Counter billing, batch-wise inventory, purchase, wholesale, GST, accounting, compliance helpers and offline desktop billing.",
};

export default function FeaturesPage() {
  return (
    <>
      <PageHero
        eyebrow="All features"
        title={[{ text: "Everything a pharmacy runs on, " }, { text: "in one place", sun: true }]}
        lead="From the first scan at the counter to the GST file your CA asks for. Retail and wholesale share the same masters, stock, accounts and reports."
        secondary={{ label: "Try the billing screen", href: "/#try" }}
      />
      <CapabilityMarquee />

      <section className="sec center" style={{ borderTop: "none" }}>
        <div className="wrap">
          <Eyebrow>Explore by module</Eyebrow>
          <h2 className="h2">Pick a module to see what it does</h2>
          <FeatureTabs modules={modules} />
        </div>
      </section>

      <section className="sec sec--tint center">
        <div className="wrap">
          <Eyebrow>The full list</Eyebrow>
          <h2 className="h2">Every module, at a glance</h2>
          <p className="lead" style={{ fontSize: 17, marginTop: 16 }}>
            Items marked <span className="later" style={{ marginLeft: 0 }}>Later</span> are planned for a later phase. Ask us what&apos;s
            live for pilots today.
          </p>
          <div className="grid-auto" style={{ marginTop: 48 }}>
            {modules.map((m) => (
              <article id={m.id} key={m.id} className="card mod lift reveal" style={{ ["--c" as string]: m.color }}>
                <div className="mod__tag">{m.tag}</div>
                <h3 className="h3" style={{ marginTop: 12 }}>
                  {m.title}
                </h3>
                <p className="body" style={{ marginTop: 8 }}>
                  {m.body}
                </p>
                <ul className="checks">
                  {m.points.map((p) => (
                    <li key={p}>{p}</li>
                  ))}
                  {(m.later ?? []).map((p) => (
                    <li key={p} className="is-later">
                      <span>
                        {p}
                        <span className="later">Later</span>
                      </span>
                    </li>
                  ))}
                </ul>
              </article>
            ))}
          </div>
        </div>
      </section>

      <CtaBand title="See the modules working on your own data" secondary={{ label: "Pricing", href: "/pricing/" }} />
    </>
  );
}
