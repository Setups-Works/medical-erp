import type { Metadata } from "next";
import { CtaBand } from "@/components/CtaBand";
import { Faq } from "@/components/Faq";
import { PageHero } from "@/components/PageHero";
import { faqs } from "@/content/site";

export const metadata: Metadata = {
  title: "FAQ",
  description: "Answers about Marunthagam: offline billing, GST, Schedule H1, data import, mobile apps, pricing and data safety.",
};

const more = [
  {
    q: "Which hardware do I need?",
    a: "A PC per counter for the desktop app, a USB barcode scanner and a thermal or A4 printer. The back office works in any modern browser.",
  },
  {
    q: "Can I run several branches?",
    a: "Yes. Companies and branches live under one account, with branch-wise stock, transfers between branches and reports per branch.",
  },
  {
    q: "Does Marunthagam work for distributors?",
    a: "Yes, through the Wholesale edition: sales orders, price lists, schemes, credit limits, collections, e-invoice and e-way bill.",
  },
  {
    q: "Can my CA get the data they need?",
    a: "Marunthagam prepares and exports GSTR-1 and GSTR-3B data and keeps the ledgers your CA works from. A Tally export is planned for a later phase.",
  },
  {
    q: "Which languages are supported?",
    a: "English at launch. Regional languages are planned for later.",
  },
];

export default function FaqPage() {
  return (
    <>
      <PageHero
        eyebrow="FAQ"
        title={[{ text: "Questions, " }, { text: "answered plainly", sun: true }]}
        lead="If your question isn't here, ask us. We'd rather tell you what isn't ready yet than oversell."
        primary={{ label: "Ask the team", href: "/contact/" }}
      />
      <Faq items={[...faqs, ...more]} title="Everything people ask us" />
      <CtaBand title="Still unsure? See it running." secondary={null} />
    </>
  );
}
