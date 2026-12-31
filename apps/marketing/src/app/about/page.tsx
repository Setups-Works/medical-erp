import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { SplitHeading } from "@/components/motion/SplitHeading";
import { Facts } from "@/features/ease/Facts";
import { site } from "@/content/site";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("About", `Why ${site.company} is building ${site.name}, and what we hold ourselves to.`, "/about/");

const beliefs = [
  { t: "Right before fast", d: "If a figure can’t be trusted, how quickly it appeared doesn’t matter." },
  { t: "People before paperwork", d: "An owner can wait for a report. A person holding a prescription shouldn’t have to wait for software." },
  { t: "Say what isn’t ready", d: "Anything unfinished on this site is marked. We’d like you to hear it from us." },
  { t: "Pharmacists know best", d: "The software keeps the record. The judgement, and the responsibility, stay with the professional." },
];

export default function AboutPage() {
  return (
    <>
      <PageHero title="Named after the place it’s for" lead={<><span lang="ta">மருந்தகம்</span>, marunthagam, is the Tamil word for a pharmacy.</>}
        stage={
          <div className="grid grid-cols-[minmax(0,1fr)] gap-4 lg:grid-cols-[minmax(0,7fr)_minmax(0,5fr)]">
            <p lang="ta" aria-hidden className="grid min-h-[220px] place-items-center overflow-hidden rounded-panel bg-green font-tamil text-[clamp(2.9rem,13vw,7rem)] lg:text-[clamp(4rem,7.4vw,6.7rem)] leading-[1.35] font-extrabold text-mint select-none sm:min-h-[330px]">{site.tamilName.join("")}</p>
            <div className="flex flex-col justify-between gap-8 rounded-panel bg-green-wash p-7 sm:p-10"><p className="text-[clamp(1.4rem,2.1vw,1.8rem)] leading-[1.22] font-semibold tracking-[-0.028em]">Every town has one. The light stays on late, and someone behind the counter knows your name.</p><p className="text-ink-2">We wanted software that belongs there.</p></div>
          </div>
        } />
      <section className="bg-soft py-16 md:py-24">
        <div className="wrap">
          <SplitHeading className="h-section max-w-[27ch]">Much of the software in Indian pharmacies runs on one old computer. The newer kind often stops when the internet does.</SplitHeading>
          <p className="lead mt-7 max-w-[62ch]">We think a shop should have both: a counter that never waits, and an owner who can see the day from anywhere. {site.company} is building {site.name} to do that, for the medical shop and for the distributor who supplies it.</p>
        </div>
      </section>
      <Section title="What we hold ourselves to"><Facts items={beliefs} /></Section>
      <CtaBand />
    </>
  );
}
