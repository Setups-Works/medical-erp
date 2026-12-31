import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { ButtonLink } from "@/components/ui/Button";
import { DashboardDemo } from "@/features/demos/DashboardDemo";
import { ExpiryShelf } from "@/features/demos/ExpiryShelf";
import { ImportDemo } from "@/features/demos/ImportDemo";
import { PosDemo } from "@/features/pos/PosDemo";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Try billing", "Make a pharmacy bill in your browser: search, batch, prescription, discount, payment and print, on sample data.", "/demo/");

export default function DemoPage() {
  return (
    <>
      <PageHero title="Make a bill, right here" lead="Type “cef” and press Enter to add a Schedule H1 medicine. Then try to save. It’s a small copy of the counter, on sample data." stage={<PosDemo />}>
        <ButtonLink href="/keyboard/" variant="outline">The keys that help</ButtonLink>
      </PageHero>
      <Section title="The delivery arrives" text="A supplier’s file, matched to your items and posted." action={<ButtonLink href="/features/purchase/" variant="outline">Purchase</ButtonLink>} className="pt-0 md:pt-0"><ImportDemo /></Section>
      <Section title="The months go by" text="Drag through the year and see what needs selling first." action={<ButtonLink href="/features/inventory/" variant="outline">Stock and expiry</ButtonLink>}><ExpiryShelf /></Section>
      <Section title="The owner looks in" text="Sales for the day, the week or the month. Sample figures." action={<ButtonLink href="/features/reports/" variant="outline">Reports</ButtonLink>}><DashboardDemo /></Section>
      <CtaBand second={{ label: "All features", href: "/features/" }} />
    </>
  );
}
