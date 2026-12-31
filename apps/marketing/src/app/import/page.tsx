import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { SlidePanels, type SlidePanel } from "@/components/layout/SlidePanels";
import { Note } from "@/components/ui/Note";
import { TwoLists } from "@/components/layout/TwoLists";
import { Accordion } from "@/components/ui/Accordion";
import { ButtonLink } from "@/components/ui/Button";
import { cta } from "@/content/site";
import { Facts } from "@/features/ease/Facts";
import { SwitchDemo } from "@/features/move/SwitchDemo";
import { SamplePanel } from "@/features/SamplePanel";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Switch from other software", "Bring medicines, customers, suppliers, stock and opening balances from an Excel or CSV export of your old software. Every row is checked before anything is saved.", "/import/");

const order: SlidePanel[] = [
  { name: "Medicines", icon: "pill", title: "First, what you sell", text: "Names, salts, makers, packs and HSN codes. The rest leans on these.", points: ["A template if you have no export", "The same medicine twice is caught"],
    art: <SamplePanel className="bg-paper" sample={{ head: "medicines.xlsx", side: "Checked", rows: [{ a: "Zerinova 10", note: "Cetirizine 10 mg", b: "Ready" }, { a: "Pantoveda 40", note: "Pantoprazole 40 mg", b: "Ready" }, { a: "Telmivora 40", note: "Maker not found", b: "To fix" }], total: { a: "Ready", b: "1,238" } }} /> },
  { name: "People", icon: "users", title: "Then who you deal with", text: "Suppliers and customers, with GSTIN, phone and address.", points: ["GSTINs and phone numbers are checked", "Two files, one for each"],
    art: <SamplePanel className="bg-paper" sample={{ head: "suppliers.csv", side: "Checked", rows: [{ a: "Kaveri Pharma", note: "GSTIN looks right", b: "Ready" }, { a: "Vaigai Drug House", note: "GSTIN looks right", b: "Ready" }, { a: "Porunai Agencies", note: "Phone has 9 digits", b: "To fix" }], total: { a: "Ready", b: "47" } }} /> },
  { name: "Stock", icon: "box", title: "Then what’s on the shelf", text: "Each batch with its expiry, quantity and rate, recorded as opening stock.", points: ["Expiry on every batch from day one", "Entered in the stock history like any other movement"],
    art: <SamplePanel className="bg-paper" sample={{ head: "opening-stock.csv", side: "By batch", rows: [{ a: "PX204", note: "Panrelief 650, exp 08/28", b: "120" }, { a: "CT118", note: "Zerinova 10, exp 03/28", b: "42" }, { a: "OR077", note: "ORS sachet, exp 11/27", b: "60" }], total: { a: "Batches", b: "2,916" } }} /> },
  { name: "Balances", icon: "file", title: "Last, who owes whom", text: "Unpaid bills one by one, and the opening figure of each account.", points: ["Debit and credit must agree", "Done with your accountant, when you’re both ready"],
    art: <SamplePanel className="bg-paper" sample={{ head: "Opening balances", side: "1 April", rows: [{ a: "Debit", b: "₹8,42,600.00" }, { a: "Credit", b: "₹8,42,600.00" }], total: { a: "Difference", b: "₹0.00" } }} /> },
];
const facts = [
  { t: "Nothing saves until you say yes", d: "The first pass only reads. You see how many rows are ready and exactly what is wrong with the others." },
  { t: "Fix ten rows, not ten thousand", d: "Problem rows come back as a small file with the reason beside each. Correct it and load just that." },
  { t: "Same file twice? No doubles", d: "A medicine, supplier or customer that already exists is reported, not added again." },
  { t: "Run both for a while", d: "Your old software stays as it is. Practise on sample data and change over on a day you choose." },
];
const questions = [
  { q: "Can you open my old software’s data folder?", a: "No. We read Excel and CSV files, so you export your lists first. Most packages have an export or a “send to Excel” on their lists and reports." },
  { q: "Will it recognise my file’s headings?", a: "We’ve prepared the usual headings of Marg ERP, TallyPrime, BUSY, Vyapar and GoFrugal, and switch that on with you during set-up. They aren’t confirmed by those makers, so the check comes before anything is saved. If a heading is unknown, copy the column into our template." },
  { q: "Do my old bills come across?", a: "Not the bills themselves. Opening stock and unpaid balances do. Keep the old software, or its backup, for looking up past years." },
  { q: "How large can a file be?", a: "Up to 5,000 rows or 5 MB at a time. Split a longer list into parts." },
  { q: "My accountant uses Tally. Must they stop?", a: "No. Vouchers can be exported for Tally from here, so your accountant can carry on." },
];

export default function ImportPage() {
  return (
    <>
      <PageHero title="Change software, not your habits" lead="You’ve spent years on those lists. Export them from what you use now, and don’t type them again." stage={<><SwitchDemo /><Note of="makers" /></>}>
        <ButtonLink href={cta.href}>{cta.label}</ButtonLink><ButtonLink href="#order" variant="outline">See the order</ButtonLink>
      </PageHero>
      <Section id="order" title="Four files, in this order" text="Each one builds on the last, so nothing points at something that isn’t there yet."><SlidePanels panels={order} label="Order of the files" /></Section>
      <Section title="Careful by design"><Facts items={facts} /></Section>
      <Section title="What comes with you" text="So you can plan the day you change over.">
        <TwoLists a={{ t: "Comes across", items: ["Medicines, with salt, maker and pack", "Customers and suppliers", "Stock by batch and expiry", "Unpaid bills and opening balances"] }} b={{ t: "Stays behind", items: ["Old bills and purchase entries", "Prescriptions and registers of past years", "The other program’s own data files", "Staff logins and passwords"], icon: "file" }} />
      </Section>
      <Section title="Before you ask" className="pt-0 md:pt-0"><Accordion items={questions} /></Section>
      <CtaBand title="We’ll do the first one with you" text="Tell us what you use today when you join the list. We’ll go through your files together before anything goes live." second={{ label: "The medicine list", href: "/medicines/" }} />
    </>
  );
}
