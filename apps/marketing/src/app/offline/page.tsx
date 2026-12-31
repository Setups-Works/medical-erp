import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { TwoLists } from "@/components/layout/TwoLists";
import { ButtonLink } from "@/components/ui/Button";
import { moduleBySlug } from "@/content/modules";
import { OfflineDemo } from "@/features/demos/OfflineDemo";
import { Facts } from "@/features/ease/Facts";
import { FeatureList } from "@/features/FeatureList";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Offline billing", "The desktop counter app keeps billing through an internet outage and sends each bill once when the line is back.", "/offline/");

/* docs/architecture/OFFLINE_SYNC.md §0: what the offline counter does today. */
const works = ["Search, including by barcode", "The same prices, batches and GST", "Walk-in bills by cash, UPI or card", "A printed provisional slip", "Stock on screen that goes down as you sell"];
const waits = ["Medicines that need a prescription", "Credit sales and saved customers", "Returns and held bills", "Offers, coupons and loyalty points", "Discounts that need a manager"];

const facts = [
  { t: "Every bill once, never twice", d: "Each one gets its own identity at the counter. However often the line drops while sending, it lands a single time." },
  { t: "Real numbers come later", d: "The customer leaves with a provisional slip. The final bill number is given when the counter reconnects." },
  { t: "Signed where it was made", d: "A bill is sealed on the counter computer, so nobody can alter it while it waits." },
  { t: "No button to remember", d: "The app notices the line is back and catches up by itself. You keep serving." },
];

export default function OfflinePage() {
  return (
    <>
      <PageHero title="The internet can drop. The queue can’t." lead="Everything needed for an ordinary bill already sits on the counter computer. Pull the plug and see." stage={<OfflineDemo />}>
        <ButtonLink href="/features/offline-desktop/">The desktop app</ButtonLink><ButtonLink href="/demo/" variant="outline">Try billing</ButtonLink>
      </PageHero>
      <Section title="What works, and what waits" text="Some sales need a check only the server can make. The app says so instead of guessing." className="pt-0 md:pt-0">
        <TwoLists a={{ t: "Works offline", items: works }} b={{ t: "Waits for the connection", items: waits }} />
      </Section>
      <Section title="And when the line comes back" className="pt-0 md:pt-0"><Facts items={facts} /></Section>
      <Section tone="soft" title="In the desktop app"><FeatureList features={moduleBySlug("offline-desktop")!.features} /></Section>
      <CtaBand />
    </>
  );
}
