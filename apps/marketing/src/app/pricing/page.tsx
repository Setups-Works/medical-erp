import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { SplitHeading } from "@/components/motion/SplitHeading";
import { Accordion } from "@/components/ui/Accordion";
import { ButtonLink } from "@/components/ui/Button";
import { cta, site } from "@/content/site";
import { EditionPicker } from "@/features/EditionPicker";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Pricing", "Prices aren’t decided yet. See what each edition includes and hear first when they are.", "/pricing/");

const questions = [
  { q: "Why isn’t there a price?", a: "Because we haven’t set one. We’d rather say that than show a number that changes." },
  { q: "What will it depend on?", a: "Plans are built around the edition and the number of users, branches, counters and bills. The amounts aren’t final." },
  { q: "Will I be charged for joining the list?", a: "No. The list only tells us you’re interested, and there is nothing to pay or sign." },
];

export default function PricingPage() {
  return (
    <>
      <PageHero title="No price yet, and no made-up one" lead={`${site.name} is still being finished with its first pharmacies. See what you’d get, and hear the price before anyone else.`}><ButtonLink href={cta.href}>{cta.label}</ButtonLink></PageHero>
      <EditionPicker />
      <section className="py-14 md:py-20">
        <div className="wrap grid grid-cols-[minmax(0,1fr)] gap-8 lg:grid-cols-[minmax(0,4fr)_minmax(0,7fr)] lg:gap-[6vw]">
          <SplitHeading className="h-section">About the price</SplitHeading>
          <Accordion items={questions} />
        </div>
      </section>
      <CtaBand />
    </>
  );
}
