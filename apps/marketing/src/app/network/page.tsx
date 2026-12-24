import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Note } from "@/components/ui/Note";
import { Section } from "@/components/layout/Section";
import { SlidePanels, type SlidePanel } from "@/components/layout/SlidePanels";
import { Accordion } from "@/components/ui/Accordion";
import { ButtonLink } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { faqs, NETWORK_FAQ } from "@/content/faq";
import { safe, ways } from "@/content/network";
import { Facts } from "@/features/ease/Facts";
import { SamplePanel } from "@/features/SamplePanel";
import { CompareDemo } from "@/features/network/CompareDemo";
import { ConnectDemo } from "@/features/network/ConnectDemo";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Distributor network", "Link your pharmacy with your distributors by a code, compare their price, schemes and stock in one search, and send each its own order.", "/network/");

const sees = [
  { t: "The distributor sees", yes: ["Your orders to them", "Your business name"], no: ["Your stock", "Your selling prices", "Your customers", "Who else you buy from"] },
  { t: "The shop sees", yes: ["Its own rate, discount and scheme", "Stock, as a figure or a yes or no", "The answer to each order"], no: ["Other shops’ rates", "Other shops’ orders"] },
];

const pick = [
  { icon: "link", rows: [{ a: "Rate for you", b: "₹74.00" }, { a: "Scheme", b: "20 + 4" }, { a: "Stock", note: "Read a second ago", b: "In stock" }], total: { a: "Your order", b: "Goes straight in" } },
  { icon: "file", rows: [{ a: "Rate for you", b: "₹68.00" }, { a: "Scheme", b: "None" }, { a: "Stock", note: "A list can’t know", b: "Not known" }], total: { a: "Price list", b: "Dated 20 Dec" } },
  { icon: "check", rows: [{ a: "Agreed rate", b: "₹70.50" }, { a: "Until", b: "31 Mar" }, { a: "Best price today", b: "₹61.67" }], total: { a: "Your deal", b: "Time to talk" } },
] as const;
const panels: SlidePanel[] = ways.map((w, i) => ({ name: w.t, icon: pick[i]!.icon, title: `${w.tag} offers`, text: w.d, art: <SamplePanel className="bg-paper" sample={{ head: "Telmivora 40", side: w.tag, rows: [...pick[i]!.rows], total: pick[i]!.total }} /> }));

export default function NetworkPage() {
  return (
    <>
      <div id="compare"><PageHero title="All your distributors in one search" lead="Link with a code. See each one’s price, scheme and stock side by side. Order the best, and it lands on the distributor’s own screen."
        stage={<><CompareDemo /><Note of="offers" /></>}>
        <ButtonLink href="#connect">Link with a code</ButtonLink><ButtonLink href="#ways" variant="outline">If they don’t use it</ButtonLink>
      </PageHero></div>

      <Section id="connect" tone="wash" title="Two businesses, one code" text="Play both sides: make the code as the distributor, enter it as the shop, then send an order across."><ConnectDemo /></Section>

      <Section id="ways" title="Your distributor doesn’t need to use it" text="Live stock comes only from distributors linked on Marunthagam. The others can still be compared.">
        <SlidePanels panels={panels} label="Where an offer comes from" />
      </Section>

      <Section className="pt-0 md:pt-0" title="Linked, not exposed" text="A link shares what an order needs and nothing else.">
        <div className="grid gap-4 md:grid-cols-2">
          {sees.map((s) => (
            <div key={s.t} className="rounded-panel bg-green-wash p-7 sm:p-10">
              <h3 className="h-card">{s.t}</h3>
              <ul className="mt-6 grid gap-3.5">{s.yes.map((x) => <li key={x} className="flex gap-3"><Icon name="check" className="mt-1 size-5 shrink-0 text-green" />{x}</li>)}</ul>
              <h4 className="mt-8 font-medium">Never shown</h4>
              <ul className="mt-3 grid gap-3 text-ink-2">{s.no.map((x) => <li key={x} className="flex gap-3"><Icon name="lock" className="mt-1 size-5 shrink-0 text-ink-3" />{x}</li>)}</ul>
            </div>
          ))}
        </div>
      </Section>

      <Section title="Built for the messy days" className="pt-0 md:pt-0">
        <Facts items={safe} />
      </Section>

      <Section title="Questions about linking" tone="soft"><Accordion items={faqs.find((g) => g.group === NETWORK_FAQ)!.items} /></Section>
      <CtaBand title="Bring your distributor along" text="Tell us who you buy from when you join the list. Linking works best when both of you start together." second={{ label: "What else stands out", href: "/different/" }} />
    </>
  );
}
