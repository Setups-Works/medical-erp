import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { Stagger } from "@/components/motion/Stagger";
import { ButtonLink } from "@/components/ui/Button";
import { Icon } from "@/components/ui/Icon";
import { medicineList, plus } from "@/content/ease";
import { AddMedicineDemo } from "@/features/ease/AddMedicineDemo";
import { CountUp } from "@/features/ease/CountUp";
import { Facts } from "@/features/ease/Facts";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Medicine list", `Pick from ${plus(medicineList.medicines)} medicines and ${plus(medicineList.brands)} brands when you add one. Salt, maker, form and pack fill themselves in.`, "/medicines/");

const figures = [{ n: medicineList.medicines, t: "medicines to pick from" }, { n: medicineList.brands, t: "brands" }];
const halves = [
  { t: "Filled in for you", items: ["Name and salt, with its strength", "Maker", "Form, such as tablet or syrup", "Pack size"], look: "bg-green-wash" },
  { t: "Checked by you", items: ["HSN code", "GST rate", "Schedule, such as H or H1", "MRP, which comes from the batch you buy"], look: "bg-soft" },
];
const ways = [
  { t: "Pick from the list", d: "Type two letters, choose the medicine, check the tax and save." },
  { t: "Bring your own file", d: "Load an Excel or CSV file from your old software. Every row is checked first, and problems are shown before anything is added." },
  { t: "Type it yourself", d: "For a local brand or a surgical item. It always works, even if the list has never heard of it." },
];
const facts = [
  { t: "A spelling slip is fine", d: "The list looks for what you probably meant and tells you when it has corrected the spelling." },
  { t: "No doubles", d: "The same name and pack can’t be added twice. Older duplicates can be merged, with their history kept." },
  { t: "Everything stays editable", d: "What the list fills in is a start. Change any field before you save, or later." },
  { t: "Find it by its salt", d: "Once it’s in, a medicine can be found by name, salt, code or barcode, and so can its alternatives." },
];

export default function MedicinesPage() {
  return (
    <>
      <PageHero title={<>Don’t type it.<br />Pick it.</>} lead="Start from a ready list and add only what you sell. Two letters are usually enough to find it." aside={<AddMedicineDemo />}>
        <ButtonLink href="#ways">Three ways to add</ButtonLink><ButtonLink href="/features/catalogue/" variant="outline">Medicine catalogue</ButtonLink>
      </PageHero>
      <section aria-label="Size of the list" className="wrap pb-10">
        <dl className="on-dark grid gap-10 rounded-panel bg-green p-8 text-paper sm:p-12 md:grid-cols-[auto_auto] md:justify-between">
          {figures.map((f) => <div key={f.t} className="flex flex-col-reverse"><dt className="mt-3 text-[18px] text-mint">{f.t}</dt><dd className="text-[clamp(3.2rem,9vw,8rem)] leading-[0.95] font-semibold tracking-[-0.055em]"><CountUp to={f.n} /></dd></div>)}
        </dl>
      </section>
      <Section title="The list does the typing. You decide the tax." text="Tax and schedule are legal matters, so they are never filled in silently.">
        <div className="grid gap-4 md:grid-cols-2">
          {halves.map((h) => <div key={h.t} className={`rounded-panel p-7 sm:p-10 ${h.look}`}><h3 className="h-card">{h.t}</h3><ul className="mt-6 grid gap-3.5">{h.items.map((x) => <li key={x} className="flex gap-3"><Icon name="check" className="mt-1 size-5 shrink-0 text-green" />{x}</li>)}</ul></div>)}
        </div>
      </Section>
      <Section id="ways" tone="soft" title="Three ways to add a medicine" note="list">
        <Stagger className="grid gap-4 lg:grid-cols-3">{ways.map((w) => <div key={w.t} className="flex sm:min-h-[230px] flex-col justify-between gap-8 rounded-panel bg-paper p-7"><h3 className="h-card">{w.t}</h3><p className="text-ink-2">{w.d}</p></div>)}</Stagger>
      </Section>
      <Section title="A list that stays clean"><Facts items={facts} /></Section>
      <CtaBand second={{ label: "Universal search", href: "/search/" }} />
    </>
  );
}
