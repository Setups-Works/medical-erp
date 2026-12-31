import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { ButtonLink } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { Facts } from "@/features/ease/Facts";
import { LanguageFeature } from "@/features/ease/LanguageFeature";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Languages", "Use Marunthagam in English, Tamil or Hindi. Each person chooses their own language, on the same shop and the same bills.", "/languages/");

const facts = [
  { t: "One for the shop, one for you", d: "The business has a language, and each person can choose another from their own menu." },
  { t: "It changes at once", d: "Pick a language and the screen is drawn again in it. Nothing to install." },
  { t: "Your data isn’t touched", d: "Medicine names, customers and amounts are kept exactly as you typed them, whoever is looking." },
  { t: "Search knows both names", d: "Type a page’s Tamil, Hindi or English name in the search box and you’ll find it." },
];
const lists = [
  { t: "In your language", icon: "check", items: ["The whole menu", "Counter billing and closing the counter", "Common buttons, fields and statuses"] },
  { t: "In English for now", icon: "globe", items: ["Printed bills, labels and registers", "Some screens, and messages with figures in them", "The sign-in page"] },
] as const;

export default function LanguagesPage() {
  return (
    <>
      <PageHero title="Work in the words you think in" lead="English, Tamil or Hindi. Everyone chooses for themselves, and the shop stays one shop." stage={<div id="try"><LanguageFeature /></div>}>
        <ButtonLink href="#try">Switch the screen</ButtonLink><ButtonLink href="/demo/" variant="outline">Try billing</ButtonLink>
      </PageHero>
      <Section className="pt-0 md:pt-0" title="Different people, different screens"><Facts items={facts} /></Section>
      <Section className="pt-0 md:pt-0" title="What’s translated today" text="We’d rather tell you now than have you find out at the counter.">
        <div className="grid gap-4 md:grid-cols-2">
          {lists.map((l, i) => <div key={l.t} className={`rounded-panel p-7 sm:p-10 ${i === 0 ? "bg-green-wash" : "bg-soft"}`}><h3 className="h-card">{l.t}</h3><ul className="mt-6 grid gap-3.5">{l.items.map((x) => <li key={x} className="flex gap-3"><Icon name={l.icon} className="mt-1 size-5 shrink-0 text-green" />{x}</li>)}</ul></div>)}
        </div>
      </Section>
      <CtaBand second={{ label: "Keyboard shortcuts", href: "/keyboard/" }} />
    </>
  );
}
