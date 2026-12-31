import type { Metadata } from "next";
import Link from "next/link";
import { notFound } from "next/navigation";
import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { ButtonLink } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import type { notes } from "@/content/legal";
import { cta } from "@/content/site";
import { moduleBySlug, modules } from "@/content/modules";
import { demoFor } from "@/features/demos";
import { FeatureList } from "@/features/FeatureList";
import { ArtStage } from "@/features/home/ArtStage";
import { ModuleIcon } from "@/features/home/ModuleArt";
import { pageMeta } from "@/lib/seo";

/** Modules the distributor network belongs to; their pages point to it. */
const NETWORK_MODULES = ["purchase", "wholesale", "catalogue"];

/** Modules whose sample could be read as legal or tax advice. */
const NOTES: Record<string, keyof typeof notes> = { compliance: "schedule", gst: "gst", accounting: "accounts", catalogue: "medicine" };

type Props = { params: Promise<{ slug: string }> };
export const dynamicParams = false;
export const generateStaticParams = () => modules.map(({ slug }) => ({ slug }));

export async function generateMetadata({ params }: Props): Promise<Metadata> {
  const m = moduleBySlug((await params).slug);
  return m ? pageMeta(m.name, m.lead, `/features/${m.slug}/`) : {};
}

export default async function ModulePage({ params }: Props) {
  const m = moduleBySlug((await params).slug);
  if (!m) notFound();
  const Demo = demoFor[m.slug];
  return (
    <>
      <PageHero title={m.headline} lead={m.lead} art={<ArtStage slug={m.slug} />}><ButtonLink href={cta.href}>{cta.label}</ButtonLink><ButtonLink href="#list" variant="outline" className="bg-paper">See the list</ButtonLink></PageHero>
      {Demo && <Section title={m.demoTitle} text={m.demoNote} note={NOTES[m.slug]} className="pt-0 md:pt-0"><Demo /></Section>}
      <Section id="list" tone="soft" title={`What’s in ${m.name === "GST" ? m.name : m.name.toLowerCase()}`}><FeatureList features={m.features} /></Section>
      {NETWORK_MODULES.includes(m.slug) && (
        <section className="wrap pt-14 md:pt-20">
          <Link href="/network/" className="group flex items-end justify-between gap-6 rounded-panel bg-green p-7 text-paper transition-colors hover:bg-green-deep sm:p-10">
            <span><span className="h-section block font-semibold">Distributor network</span><span className="mt-3 block max-w-[46ch] text-mint">Link with a code, compare everyone’s price and stock, and send each distributor its own order.</span></span>
            <Icon name="arrow" className="size-8 shrink-0 transition-transform duration-500 ease-out-expo group-hover:translate-x-1.5" />
          </Link>
        </section>
      )}
      <section className="wrap pt-14 md:pt-20">
        <h2 className="mb-6 text-[clamp(1.6rem,2.8vw,2.4rem)] tracking-[-0.036em]">Works closely with</h2>
        <ul className="grid gap-4 md:grid-cols-3">
          {m.related.map(moduleBySlug).filter((r) => r !== undefined).map((r) => (
            <li key={r.slug}><Link href={`/features/${r.slug}/`} className="group flex h-full min-h-[200px] flex-col justify-between gap-6 rounded-panel bg-green-wash p-7 transition-colors hover:bg-mint"><span className="flex items-start justify-between"><ModuleIcon slug={r.slug} className="bg-green text-paper" /><Icon name="arrow" className="size-6 text-green transition-transform duration-500 ease-out-expo group-hover:translate-x-1" /></span><span><span className="h-card block font-semibold">{r.name}</span><span className="mt-1 block text-[16px] text-ink-2">{r.note}</span></span></Link></li>
          ))}
        </ul>
      </section>
      <CtaBand />
    </>
  );
}
