import { PageHero } from "@/components/layout/PageHero";
import { SplitHeading } from "@/components/motion/SplitHeading";
import { Stagger } from "@/components/motion/Stagger";
import { ButtonLink } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { EnquiryForm } from "@/features/EnquiryForm";
import { site } from "@/content/site";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Early access", `Join the early list to be among the first pharmacies on ${site.name}.`, "/early-access/");

const steps = [
  { icon: "chat", t: "A few lines from you", d: "Retail or wholesale, how many counters, and what you use now." },
  { icon: "users", t: "We talk it through", d: "What works today, what doesn’t yet, and whether it suits you." },
  { icon: "move", t: "We bring your data across", d: "Medicines, stock, customers and dues, checked by you before anything goes live." },
  { icon: "check", t: "You practise, then switch", d: "Staff learn on sample data until they’re comfortable." },
] as const;

export default function EarlyAccessPage() {
  return (
    <>
      <PageHero title="Join the early list" lead="We’re starting with a small number of pharmacies, both retail and wholesale. No payment, no commitment." aside={<EnquiryForm subject={`Early list: ${site.name}`} button="Prepare my message" />} />
      <section aria-labelledby="next" className="bg-green-wash py-14 md:py-20">
        <div className="wrap">
          <SplitHeading id="next" className="h-section">What happens next</SplitHeading>
          <Stagger className="mt-8 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {steps.map((s) => <div key={s.t} className="flex min-h-[250px] flex-col justify-between gap-8 rounded-panel bg-paper p-7"><span className="grid size-14 place-items-center rounded-[18px] bg-green text-paper"><Icon name={s.icon} className="size-7" /></span><div><h3 className="h-card">{s.t}</h3><p className="mt-2 text-[16px] text-ink-2">{s.d}</p></div></div>)}
          </Stagger>
          <p className="mt-7"><ButtonLink href="/import/">How your data moves over</ButtonLink></p>
        </div>
      </section>
    </>
  );
}
