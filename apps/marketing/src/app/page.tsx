import Link from "next/link";
import { CtaBand } from "@/components/layout/CtaBand";
import { Section } from "@/components/layout/Section";
import { SplitHeading } from "@/components/motion/SplitHeading";
import { Stagger } from "@/components/motion/Stagger";
import { ButtonLink } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { cta } from "@/content/site";
import { moduleBySlug } from "@/content/modules";
import { DashboardHero } from "@/features/dashboard/DashboardHero";
import { ExpiryShelf } from "@/features/demos/ExpiryShelf";
import { OfflineDemo } from "@/features/demos/OfflineDemo";
import { HomeEase } from "@/features/ease/HomeEase";
import { BillStory } from "@/features/home/BillStory";
import { HomeApi, HomeAssistant, HomeSwitch } from "@/features/home/HomeConnect";
import { ModuleIndex } from "@/features/home/ModuleIndex";
import { Highlights } from "@/features/home/Highlights";
import { CompareFeature } from "@/features/network/CompareFeature";
import { SamplePanel } from "@/features/SamplePanel";

const editions = [
  { name: "Retail", href: "/retail/", text: "For medical shops. Fast counter billing, prescriptions, refills and day-end.", sample: moduleBySlug("compliance")!.sample, look: "bg-green text-paper", note: "text-mint" },
  { name: "Wholesale", href: "/wholesale/", text: "For distributors. Orders, schemes, credit limits, dispatch and collections.", sample: moduleBySlug("wholesale")!.sample, look: "bg-soft-2", note: "text-ink-2" },
];

const rules = [
  { t: "The past stays put", d: "Once a bill is final, nobody can rewrite it. A mistake gets its own correcting note." },
  { t: "No mystery stock", d: "Ask why a batch says 17 and you get the list of deliveries, sales and returns that made it 17." },
  { t: "Money is exact", d: "Tax and totals are worked out to the paisa, the same way online and offline." },
  { t: "Your data is yours alone", d: "Each business is kept apart in the database itself, not only on the screen." },
];

export default function HomePage() {
  return (
    <>
      <section className="wrap pt-8 pb-20 md:pt-12 md:pb-28">
        <SplitHeading as="h1" onLoad className="h-display">Pharmacy software, <em className="text-ink-3">rebuilt.</em></SplitHeading>
        <div className="mt-6 mb-9 flex flex-col justify-between gap-6 md:mb-11 lg:flex-row lg:items-end">
          <p className="lead max-w-[56ch]">Billing, stock, GST and accounts for retail and wholesale pharmacies in India. Counter billing keeps going offline.</p>
          <div className="flex shrink-0 flex-wrap gap-3"><ButtonLink href={cta.href}>{cta.label}</ButtonLink><ButtonLink href="/demo/" variant="outline">Try billing</ButtonLink></div>
        </div>
        <DashboardHero />
      </section>

      <CompareFeature />

      <BillStory />

      <Highlights />

      <ModuleIndex />

      <HomeAssistant />

      <HomeEase />

      <section aria-labelledby="shelf" className="wrap py-14 md:py-20">
        <SplitHeading id="shelf" className="h-section">A year on the shelf, in one drag</SplitHeading>
        <p className="lead mt-3 mb-7">Pull the line through the months. You’ll know what to sell first long before it’s too late.</p>
        <ExpiryShelf />
      </section>

      <HomeSwitch />

      <Section title="For the shop, and for whoever supplies it" text="Pick the edition for your business. If you do both, use both.">
        <Stagger className="grid gap-4 lg:grid-cols-2">
          {editions.map((e) => (
            <Link key={e.name} href={e.href} className={`group flex flex-col justify-between gap-10 overflow-hidden rounded-panel p-6 pb-0 sm:p-10 sm:pb-0 ${e.look}`}>
              <span className="flex items-start justify-between gap-6">
                <span><span className="h-section block font-semibold">{e.name}</span><span className={`mt-3 block max-w-[36ch] ${e.note}`}>{e.text}</span></span>
                <Icon name="arrow" className="size-8 shrink-0 transition-transform duration-500 ease-out-expo group-hover:translate-x-1.5" />
              </span>
              <span className="block translate-y-6 transition-transform duration-500 ease-out-expo group-hover:translate-y-2"><SamplePanel sample={e.sample} className="rounded-b-none pb-10" /></span>
            </Link>
          ))}
        </Stagger>
      </Section>

      <section aria-labelledby="plug" className="wrap py-14 md:py-20">
        <SplitHeading id="plug" className="h-section">Pull the plug. Keep billing.</SplitHeading>
        <p className="lead mt-3 mb-7">Pull it, save a few bills, then plug it back in.</p>
        <OfflineDemo />
      </section>

      <HomeApi />

      <section className="wrap py-14 md:py-20">
        <div className="grid gap-10 lg:grid-cols-[minmax(0,5fr)_minmax(0,7fr)] lg:gap-[6vw]">
          <div><SplitHeading className="h-section lg:sticky lg:top-32">Rules it won’t break, even if you ask</SplitHeading></div>
          <Stagger>
            {rules.map((r) => <div key={r.t} className="border-t border-line py-7"><h3 className="text-[clamp(1.4rem,2.3vw,2rem)] leading-tight tracking-[-0.03em]">{r.t}</h3><p className="mt-2 max-w-[52ch] text-ink-2">{r.d}</p></div>)}
          </Stagger>
        </div>
      </section>

      <CtaBand />
    </>
  );
}
