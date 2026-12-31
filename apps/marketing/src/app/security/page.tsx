import { CardTrack } from "@/components/layout/CardTrack";
import { CtaBand } from "@/components/layout/CtaBand";
import { PageHero } from "@/components/layout/PageHero";
import { Section } from "@/components/layout/Section";
import { RolesDemo } from "@/features/demos/RolesDemo";
import { ChainDemo } from "@/features/security/ChainDemo";
import { Facts } from "@/features/ease/Facts";
import { pageMeta } from "@/lib/seo";

export const metadata = pageMeta("Security", "How business, stock and patient data are kept separate, traceable and private.", "/security/");

/* From docs/security/SECURITY.md and CURRENT_STATE.md. Nothing here claims a certificate or an outside audit. */
const measures = [
  { icon: "box", t: "Separate at the database", d: "Every record carries its business, and the database refuses a query from another one." },
  { icon: "check", t: "Checked on the server", d: "Prices, tax, stock and permissions are decided on the server, whatever the screen sends." },
  { icon: "link", t: "History that shows tampering", d: "Audit entries are chained together, so a changed or missing one can be detected." },
  { icon: "lock", t: "Encrypted patient files", d: "Prescription images are stored encrypted, and opening one is recorded." },
  { icon: "key", t: "Stronger sign-in", d: "Passkeys, extra checks on new devices, and single sign-on for larger businesses." },
  { icon: "close", t: "Counters you can block", d: "Each counter PC is registered. Sign it out from the office if it is lost." },
  { icon: "users", t: "Two people for big changes", d: "Bank details and tax settings can wait for a second person’s approval." },
  { icon: "bell", t: "Unusual activity flagged", d: "Cancelled bills, reprints, heavy discounts and returns without a bill are brought to the owner." },
  { icon: "clock", t: "Backups you can see", d: "The administration area shows when the last backup ran." },
  { icon: "chat", t: "A way to report problems", d: "Researchers have a published address and policy for telling us about a weakness." },
] as const;

const facts = [
  { t: "One wall per business", d: "The database itself refuses to hand one pharmacy’s rows to another, even if a screen asked it to." },
  { t: "Looking leaves a mark", d: "Opening a patient’s prescription or history is recorded, with the reason." },
  { t: "The past is read-only", d: "A posted bill can’t be edited by anyone. A correction is a new document beside it." },
  { t: "No badge we haven’t earned", d: "We don’t claim a certificate or an outside audit. When there is one, it will be here with its date." },
];

export default function SecurityPage() {
  return (
    <>
      <PageHero title="Built as if someone will check" lead="Every important action is written down, and each entry is sealed to the one before it. Try to change one." stage={<ChainDemo />} />
      <Section title="Money, medicines and health records" text="Each one needs a different kind of care." className="pt-0 md:pt-0"><Facts items={facts} /></Section>
      <CardTrack title="How it is protected" cards={measures.map((m) => ({ ...m }))} />
      <Section title="People see only their part" text="Choose a role. These are sample settings; you decide the real ones."><RolesDemo /></Section>
      <CtaBand title="Questions about your data?" text="Ask us how anything here works. If we haven’t done it yet, we’ll say so." second={{ label: "Contact us", href: "/contact/" }} />
    </>
  );
}
