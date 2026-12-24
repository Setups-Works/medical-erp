import type { Metadata } from "next";
import Link from "next/link";
import { CtaBand } from "@/components/CtaBand";
import { Eyebrow } from "@/components/Eyebrow";
import { ExpiryHeatmap } from "@/components/ExpiryHeatmap";
import { KeyboardPad } from "@/components/KeyboardPad";
import { OfflineDemo } from "@/components/OfflineDemo";
import { OwnerDashboard } from "@/components/OwnerDashboard";
import { PageHero } from "@/components/PageHero";
import { PosDemo } from "@/components/PosDemo";
import { SavingsCalculator } from "@/components/SavingsCalculator";

export const metadata: Metadata = {
  title: "Live demos",
  description: "Try Marunthagam in your browser: bill a prescription, switch the internet off, explore the owner dashboard, scan expiry and estimate time saved. Sample data only.",
};

function Block({ id, eyebrow, title, lead, children, tint }: { id: string; eyebrow: string; title: string; lead?: string; children: React.ReactNode; tint?: boolean }) {
  return (
    <section className={tint ? "sec sec--tint center" : "sec center"} id={id}>
      <div className="wrap">
        <Eyebrow>{eyebrow}</Eyebrow>
        <h2 className="h2">{title}</h2>
        {lead ? <p className="lead" style={{ fontSize: 18 }}>{lead}</p> : null}
        <div style={{ marginTop: 40, textAlign: "left" }}>{children}</div>
      </div>
    </section>
  );
}

export default function DemoPage() {
  return (
    <>
      <PageHero
        eyebrow="Live demos · no sign-up"
        title={[{ text: "Try Marunthagam " }, { text: "before you talk to anyone", sun: true }]}
        lead="Everything below runs in your browser on sample data with invented names. Nothing is saved or sent."
        primary={{ label: "Book a guided demo", href: "/contact/" }}
      >
        <div className="x-jump fade-up" style={{ ["--d" as string]: "240ms" }}>
          {[["#pos", "Billing"], ["#offline", "Offline"], ["#dashboard", "Dashboard"], ["#expiry", "Expiry"], ["#keys", "Keyboard"], ["#time", "Time saved"]].map(([h, l]) => (
            <a key={h} href={h} className="x-chip">{l}</a>
          ))}
        </div>
      </PageHero>
      <Block id="pos" eyebrow="Retail POS" title="Bill a prescription" lead="Add a Schedule H1 medicine and Marunthagam asks for the prescription before it lets the bill through."><PosDemo /></Block>
      <Block id="offline" eyebrow="Offline billing" title="Pull the plug, keep billing" tint><OfflineDemo /></Block>
      <Block id="dashboard" eyebrow="Owner dashboard" title="Every branch, one screen" lead="Switch branch and range, and hover the bars."><OwnerDashboard /></Block>
      <Block id="expiry" eyebrow="Expiry control" title="See losses before they happen" tint><ExpiryHeatmap /></Block>
      <Block id="keys" eyebrow="Keyboard-first" title="Bill without touching the mouse"><KeyboardPad /></Block>
      <Block id="time" eyebrow="Time saved" title="Estimate the counter time you could get back" tint><SavingsCalculator /></Block>
      <section className="sec center">
        <div className="wrap">
          <p className="body">Want the GST month-end check? <Link href="/gst/" className="link-arrow">Run it on the GST page</Link>.</p>
        </div>
      </section>
      <CtaBand />
    </>
  );
}
