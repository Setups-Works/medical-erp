import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { Stagger } from "@/components/motion/Stagger";
import { ButtonLink } from "@/components/ui/Button";
import { Kbd } from "@/components/ui/Kbd";
import { keyCount } from "@/content/keys";
import { Facts } from "@/features/ease/Facts";
import { KeyboardDemo } from "@/features/ease/KeyboardDemo";
import { KeyList } from "@/features/ease/KeyList";
import { RemapDemo } from "@/features/ease/RemapDemo";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Keyboard shortcuts", "Bill, search, open screens and enter purchases without a mouse. Every Marunthagam shortcut in one list, and how to change them.", "/keyboard/");

const bill = [
  { k: ["F2"], t: "Find the medicine", d: "Type a few letters or scan. Enter adds it." },
  { k: ["+"], t: "Set the quantity", d: "Plus and minus, or type the number." },
  { k: ["F3"], t: "Add the customer", d: "Search by mobile number. Skip it for a walk-in." },
  { k: ["F9"], t: "Choose the payment", d: "Cash, UPI, card, or a mix." },
  { k: ["F10"], t: "Save and print", d: "Press it twice by mistake and you still get one bill." },
];
const facts = [
  { t: "The same key, the same job", d: "F2 finds a medicine at the counter and in a purchase. F10 saves in both. Learn it once." },
  { t: "It never interrupts typing", d: "G, N and other single letters rest while you’re writing in a box." },
  { t: "Forgot one? Ask the screen", d: "Press Ctrl and / for the list, or ? at the counter." },
  { t: "The mouse still works", d: "Every shortcut has a button too. Nobody has to learn a key to do their job." },
];

export default function KeyboardPage() {
  return (
    <>
      <PageHero title="Hands on the keys, eyes on the customer" lead={`${keyCount} shortcuts for billing, buying and getting around. Learn five and you can run a counter.`} stage={<KeyboardDemo />}>
        <ButtonLink href="#list">See every shortcut</ButtonLink><ButtonLink href="/demo/" variant="outline">Practise on a bill</ButtonLink>
      </PageHero>
      <Section tone="wash" title="A whole bill in five keys" text="From an empty screen to a printed bill.">
        <Stagger className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
          {bill.map((s) => <div key={s.t} className="flex sm:min-h-[230px] flex-col justify-between gap-8 rounded-panel bg-paper p-6"><Kbd keys={s.k} className="h-14 min-w-14 rounded-[16px] text-[21px] font-semibold" /><div><h3 className="text-[20px] leading-tight tracking-[-0.022em]">{s.t}</h3><p className="mt-1.5 text-[16px] text-ink-2">{s.d}</p></div></div>)}
        </Stagger>
      </Section>
      <Section title="Don’t like a key? Change it" text="Each person sets their own, and they follow that person to every counter. A clash is caught before it’s saved."><RemapDemo /></Section>
      <Section title="Made for a busy counter" className="pt-0 md:pt-0"><Facts items={facts} /></Section>
      <Section id="list" title="Every shortcut" text="On a Mac, use Cmd in place of Ctrl for most of them."><KeyList /></Section>
      <CtaBand second={{ label: "Universal search", href: "/search/" }} />
    </>
  );
}
