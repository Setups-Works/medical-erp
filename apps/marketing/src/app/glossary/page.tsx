import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { GlossarySearch } from "@/features/GlossarySearch";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Pharmacy terms", "PTR, PTS, FEFO, Schedule H1, GSTR-2B and other pharmacy and GST terms in plain words.", "/glossary/");

export default function GlossaryPage() {
  return (
    <>
      <PageHero title="Pharmacy words, plainly put" lead="For new staff, new owners, and anyone who has nodded along to “PTR minus scheme”." />
      <section className="wrap"><GlossarySearch /></section>
      <CtaBand />
    </>
  );
}
