import Link from "next/link";
import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { Stagger } from "@/components/motion/Stagger";
import { Icon } from "@/components/ui/Icon";
import { Note } from "@/components/ui/Note";
import { extras } from "@/content/ease";
import { IntegrationBoard } from "@/features/IntegrationBoard";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Integrations", "Printers, scanners, UPI, WhatsApp, SMS, Tally, Zoho Books, GST files, and an API for your own programs.", "/integrations/");

export default function IntegrationsPage() {
  return (
    <>
      <PageHero title="Works with what’s already on the counter" lead="Keep your printer, scanner, WhatsApp number and accountant. Built means it exists in the product now being tested. Planned means it doesn’t yet." stage={<><IntegrationBoard /><Note of="partners" /></>} />
      <Section tone="wash" title="Not on the list?">
        <Stagger className="grid gap-4 md:grid-cols-2">
          {[{ ...extras[2]!, d: "Keys, webhooks and a practice copy, for your developer or ours to connect almost anything." }, { ...extras[1]!, d: "Moving over for good? Bring your lists, stock and balances with you." }].map((e) => (
            <Link key={e.href} href={e.href} className="group flex min-h-[250px] flex-col justify-between gap-8 rounded-panel bg-paper p-7 sm:p-10"><span className="flex items-start justify-between"><span className="grid size-16 place-items-center rounded-[20px] bg-green text-paper"><Icon name={e.icon} className="size-8" /></span><Icon name="arrow" className="size-8 text-green transition-transform duration-500 ease-out-expo group-hover:translate-x-1.5" /></span><span><span className="block text-[clamp(1.6rem,2.7vw,2.3rem)] leading-tight font-semibold tracking-[-0.036em]">{e.label}</span><span className="mt-2 block max-w-[44ch] text-ink-2">{e.d}</span></span></Link>
          ))}
        </Stagger>
      </Section>
      <CtaBand title="Use something else?" text="Tell us what your shop depends on and we’ll give you a straight answer." second={{ label: "Contact us", href: "/contact/" }} />
    </>
  );
}
