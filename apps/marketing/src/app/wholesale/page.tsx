import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { SlidePanels, type SlidePanel } from "@/components/layout/SlidePanels";
import { ButtonLink } from "@/components/ui/Button";
import { cta } from "@/content/site";
import { moduleBySlug } from "@/content/modules";
import { SchemeDemo } from "@/features/demos/SchemeDemo";
import { FeatureList } from "@/features/FeatureList";
import { ArtStage } from "@/features/home/ArtStage";
import { ConnectDemo } from "@/features/network/ConnectDemo";
import { SamplePanel } from "@/features/SamplePanel";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Distributors", "Software for medicine distributors: take the order, check the dues, send the van, collect the money.", "/wholesale/");

const flow: SlidePanel[] = [
  { name: "Order", icon: "bell", title: "It arrives however they like", text: "By phone, by salesman, from a linked shop or through the web portal. All in one list.",
    art: <SamplePanel className="bg-paper" sample={{ head: "New orders", side: "This morning", rows: [{ a: "Annai Medicals", note: "Linked shop", b: "₹4,320.00" }, { a: "Sri Medicals", note: "Salesman, Route 4", b: "₹11,860.00" }, { a: "City Clinic", note: "Web portal", b: "₹7,140.00" }], total: { a: "To confirm", b: "3" } }} /> },
  { name: "Check", icon: "shield", title: "Three questions before yes", text: "Do they owe too much, is their licence valid, does the scheme apply? Answered before you confirm.",
    art: <SamplePanel className="bg-paper" sample={{ head: "Annai Medicals", side: "Checked", rows: [{ a: "Credit used", note: "Limit ₹60,000", b: "₹42,300" }, { a: "Drug licence", note: "Valid to 03/2028", b: "OK" }, { a: "Scheme 10 + 1", b: "Applied" }], total: { a: "Order", b: "Approved" } }} /> },
  { name: "Pick", icon: "box", title: "Rack by rack, oldest first", text: "The pick list follows your shelves and takes the earliest expiry.",
    art: <SamplePanel className="bg-paper" sample={{ head: "Pick list 84", side: "12 lines", rows: [{ a: "A-03, Telmisartan 40", note: "Batch TM311, exp 06/27", b: "66" }, { a: "A-07, Cefixime 200", note: "Batch CF2304, exp 09/27", b: "20" }, { a: "C-01, ORS sachet", note: "Batch OR077, exp 11/27", b: "100" }], total: { a: "Picked", b: "9 of 12" } }} /> },
  { name: "Dispatch", icon: "move", title: "Scanned into the box, then the van", text: "Each batch is scanned against the invoice, so the wrong strip doesn’t travel.",
    art: <SamplePanel className="bg-paper" sample={{ head: "Route 4, morning", side: "11 stops", rows: [{ a: "Annai Medicals", note: "2 boxes", b: "Loaded" }, { a: "Sri Medicals", note: "5 boxes", b: "Loaded" }, { a: "City Clinic", note: "1 wrong strip", b: "Stopped" }], total: { a: "Van leaves", b: "10:30" } }} /> },
  { name: "Collect", icon: "check", title: "Bills go out, money comes back", text: "Hand a collector the bills for the route. Match the cash and cheques when they return.",
    art: <SamplePanel className="bg-paper" sample={{ head: "Route 4, evening", side: "Collected", rows: [{ a: "Cash", b: "₹18,400.00" }, { a: "Cheques", note: "2, due 02/01", b: "₹22,750.00" }, { a: "Not paid", note: "1 shop, call tomorrow", b: "₹6,200.00" }], total: { a: "Matched", b: "₹41,150.00" } }} /> },
];

export default function WholesalePage() {
  const m = moduleBySlug("wholesale")!;
  return (
    <>
      <PageHero title="For distributors who sell on trust" lead="Take the order, apply the scheme, check the credit and the licence, send the van. Every step leaves a record." art={<ArtStage slug="wholesale" />}>
        <ButtonLink href={cta.href}>{cta.label}</ButtonLink><ButtonLink href="/features/wholesale/" variant="outline" className="bg-paper">Wholesale features</ButtonLink>
      </PageHero>
      <Section title="From the phone call to the cheque" text="Follow one morning’s orders to the evening’s money." className="pt-0 md:pt-0"><SlidePanels panels={flow} label="From order to collection" /></Section>
      <Section tone="wash" title="Your retailers order on your screen" text="Give a shop a code. From then on it sees your price and stock, and its orders arrive as drafts for you to confirm." action={<ButtonLink href="/network/">The distributor network</ButtonLink>}><ConnectDemo /></Section>
      <Section title="An order that checks itself" text={m.demoNote}><SchemeDemo /></Section>
      <Section tone="soft" title="Everything in the wholesale edition"><FeatureList features={m.features} /></Section>
      <CtaBand second={{ label: "All features", href: "/features/" }} />
    </>
  );
}
