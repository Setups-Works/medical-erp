import { CardTrack } from "@/components/layout/CardTrack";
import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { SlidePanels, type SlidePanel } from "@/components/layout/SlidePanels";
import { ButtonLink } from "@/components/ui/Button";
import { cta } from "@/content/site";
import { ShopDesk } from "@/features/counter/ShopDesk";
import { SaltFinder } from "@/features/demos/SaltFinder";
import { ScheduleDemo } from "@/features/demos/ScheduleDemo";
import { KeyboardDemo } from "@/features/ease/KeyboardDemo";
import { CompareFeature } from "@/features/network/CompareFeature";
import { SamplePanel } from "@/features/SamplePanel";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Retail pharmacies", "Counter billing, prescriptions, expiry and refills for medical shops, from one counter to a chain.", "/retail/");

const day: SlidePanel[] = [
  { name: "Opening", icon: "key", title: "Shutters up, float counted", text: "Count the cash and open the shift. What expires soon and whose refill is due are already waiting.", points: ["Cash counted by note and coin", "Refills due today", "Short-dated batches on top"],
    art: <SamplePanel className="bg-paper" sample={{ head: "9:00, counter 1", side: "Shift open", rows: [{ a: "Opening cash", b: "₹2,000.00" }, { a: "Refills due today", note: "Metformin, Telmisartan, 4 more", b: "6" }, { a: "Batches to sell first", b: "3" }], total: { a: "Ready", b: "Open" } }} /> },
  { name: "Morning queue", icon: "users", title: "Six people, one counter", text: "Type, scan, print. Loose tablets, split payments and held bills without reaching for the mouse.", points: ["Hold a bill and serve the next person", "Half cash, half UPI", "The right batch picked for you"],
    art: <SamplePanel className="bg-paper" sample={{ head: "11:20, bill 417", side: "2 on hold", rows: [{ a: "Paracetamol 650", note: "3 loose tablets", b: "₹9.60" }, { a: "Cetirizine 10", note: "1 strip", b: "₹38.00" }, { a: "ORS sachet × 4", b: "₹88.00" }], total: { a: "UPI", b: "₹135.60" } }} /> },
  { name: "Delivery", icon: "box", title: "The distributor’s boxes arrive", text: "Import their file, check it against your order, and every batch is on the shelf with its expiry.", points: ["No retyping of supplier bills", "Free strips and schemes counted", "A changed rate is marked"],
    art: <SamplePanel className="bg-paper" sample={{ head: "15:40, Kaveri Pharma", side: "Matched", rows: [{ a: "Paracetamol 650", note: "100 + 10 free, exp 08/28", b: "In" }, { a: "Cefixime 200", note: "40 + 4 free, exp 09/27", b: "In" }, { a: "Cetirizine 10", note: "Rate went up by ₹1.20", b: "Look" }], total: { a: "Before GST", b: "₹5,360.00" } }} /> },
  { name: "Closing", icon: "lock", title: "Count, compare, go home", text: "Count the drawer again and see any difference at once. Lock the day, and the owner gets the summary.", points: ["Short or over, to the rupee", "The day can’t be changed once locked", "A summary to the owner"],
    art: <SamplePanel className="bg-paper" sample={{ head: "21:30, day end", side: "Counter 1", rows: [{ a: "Should be in the drawer", b: "₹18,420.00" }, { a: "Counted", b: "₹18,420.00" }, { a: "UPI and card", b: "₹31,960.00" }], total: { a: "Difference", b: "₹0.00" } }} /> },
];
const more = [
  { t: "Refills on time", d: "See whose tablets are about to run out and remind those who agreed to it.", icon: "clock", href: "/features/customers/" },
  { t: "Registers that fill themselves", d: "What you typed on the bill becomes the Schedule H1 register.", icon: "file", href: "/features/compliance/" },
  { t: "GST ready for your CA", d: "Checked for gaps through the month, exported at the end.", icon: "check", href: "/features/gst/" },
  { t: "Every branch on one page", d: "Takings, stock and dues side by side, and stock moved where it sells.", icon: "eye", href: "/features/reports/" },
  { t: "Bills through an outage", d: "The counter app keeps walk-in sales going and sends them later.", icon: "wifiOff", href: "/offline/" },
  { t: "Staff see their own part", d: "Discounts, prices and cancellations only for those you trust with them.", icon: "shield", href: "/features/administration/" },
] as const;

export default function RetailPage() {
  return (
    <>
      <PageHero title="For the shop with a queue" lead="One counter or a chain. One bill updates the drawer, the shelf and the refills together." stage={<ShopDesk />}>
        <ButtonLink href={cta.href}>{cta.label}</ButtonLink><ButtonLink href="/demo/" variant="outline">Try billing</ButtonLink>
      </PageHero>
      <Section title="One day behind the counter" text="From the first shutter to the last rupee."><SlidePanels panels={day} label="A day in the shop" /></Section>
      <CompareFeature />
      <Section title="No mouse needed" text="Click a key, or use your own keyboard." action={<ButtonLink href="/keyboard/" variant="outline">All shortcuts</ButtonLink>}><KeyboardDemo /></Section>
      <Section title="“We don’t have that brand” isn’t the end" text="Choose a medicine that has run out to see what else has the same salt. Brand names here are invented." note="medicine" className="pt-0 md:pt-0"><SaltFinder /></Section>
      <CardTrack title="The rest of the shop" text="Everything around the counter, on the same records." cards={more.map((m) => ({ ...m }))} />
      <Section title="The schedule decides what to ask" text="Choose one and see what the bill needs before it can be saved." note="schedule"><ScheduleDemo /></Section>
      <CtaBand />
    </>
  );
}
