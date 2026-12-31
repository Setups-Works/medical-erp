import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { FaqExplorer } from "@/features/FaqExplorer";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Questions", "Answers about offline billing, GST, Schedule H1, the AI assistant, moving your data and availability.", "/faq/");

export default function FaqPage() {
  return (
    <>
      <PageHero title="You’re probably wondering" lead="Search, or pick a subject. If an answer is “not yet”, it says so." stage={<FaqExplorer />} />
      <CtaBand title="Still wondering?" text="Write to us. We’d rather answer than have you guess." second={{ label: "Contact us", href: "/contact/" }} />
    </>
  );
}
