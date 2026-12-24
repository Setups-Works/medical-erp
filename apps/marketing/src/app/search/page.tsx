import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { Stagger } from "@/components/motion/Stagger";
import { ButtonLink } from "@/components/ui/Button";
import { Facts } from "@/features/ease/Facts";
import { SearchDemo } from "@/features/ease/SearchDemo";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Universal search", "Press Ctrl K anywhere in Marunthagam to find a medicine, customer, supplier, bill or screen from one box.", "/search/");

const finds = [
  { t: "Screens", d: "Type “expiry” and go straight there. No hunting through menus." },
  { t: "Medicines", d: "By name, salt, code or barcode, with the pack beside each one." },
  { t: "Customers", d: "By name or phone number, then on to their bills and balance." },
  { t: "Suppliers", d: "Find who you buy from by name, code or number." },
  { t: "Sales bills", d: "A few digits of the number are enough." },
  { t: "Purchase bills", d: "The same for what you bought." },
];
const facts = [
  { t: "Only what you may see", d: "Search follows each person’s permissions. A cashier without access to supplier bills won’t find one here." },
  { t: "Works in your language", d: "With the screen in Tamil or Hindi, a page is found by its name there and by its English name." },
  { t: "No mouse needed", d: "Arrows to move, Enter to open, Esc to close. You land back where you were." },
  { t: "Lists have their own search", d: "On most lists, press / to jump to the search box and narrow what is in front of you." },
];

export default function SearchPage() {
  return (
    <>
      <PageHero title="Stop looking. Start typing." lead="One search box for the whole shop. Press Ctrl K on any screen, type two letters, press Enter." stage={<div id="try" className="rounded-panel bg-green-wash px-3 py-8 sm:px-10 sm:py-12"><div className="mx-auto max-w-[1000px]"><SearchDemo /></div></div>}>
        <ButtonLink href="#try">Try it</ButtonLink><ButtonLink href="/keyboard/" variant="outline">More shortcuts</ButtonLink>
      </PageHero>
      <Section className="pt-0 md:pt-0" title="Six kinds of answer, one list" text="They come back sorted by kind, so a medicine and a customer with the same name don’t get mixed up.">
        <Stagger className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {finds.map((f, i) => <div key={f.t} className={`flex sm:min-h-[200px] flex-col justify-between gap-8 rounded-panel p-7 ${i === 1 ? "bg-green text-paper" : "bg-soft"}`}><h3 className="h-card">{f.t}</h3><p className={i === 1 ? "text-mint" : "text-ink-2"}>{f.d}</p></div>)}
        </Stagger>
      </Section>
      <Section className="pt-0 md:pt-0" title="Quick, and careful"><Facts items={facts} /></Section>
      <CtaBand second={{ label: "The medicine list", href: "/medicines/" }} />
    </>
  );
}
