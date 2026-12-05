import type { Metadata } from "next";
import { CtaBand } from "@/components/CtaBand";
import { GlossarySearch } from "@/components/GlossarySearch";
import { PageHero } from "@/components/PageHero";

export const metadata: Metadata = {
  title: "Pharmacy and GST glossary",
  description: "Plain-language meanings of FEFO, MRP, PTR, HSN, GSTIN, Schedule H1, e-invoice and other pharmacy and GST terms.",
};

export default function GlossaryPage() {
  return (
    <>
      <PageHero
        eyebrow="Glossary"
        title={[{ text: "Pharmacy and GST terms, " }, { text: "in plain words", sun: true }]}
        lead="The words you meet in pharmacy billing and GST, explained without jargon."
        primary={null}
      />
      <section className="sec" style={{ borderTop: "none", paddingTop: 0 }}>
        <div className="wrap" style={{ maxWidth: 960 }}>
          <GlossarySearch />
        </div>
      </section>
      <CtaBand />
    </>
  );
}
