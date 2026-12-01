import Link from "next/link";
import { BillShowcase } from "@/components/BillShowcase";
import { CapabilityMarquee } from "@/components/CapabilityMarquee";
import { Connections } from "@/components/Connections";
import { CounterSection } from "@/components/CounterSection";
import { CtaBand } from "@/components/CtaBand";
import { EditionCards } from "@/components/EditionCards";
import { Eyebrow } from "@/components/Eyebrow";
import { Faq } from "@/components/Faq";
import { Hero } from "@/components/Hero";
import { OfflineDemo } from "@/components/OfflineDemo";
import { PilotCard } from "@/components/PilotCard";
import { PosDemo } from "@/components/PosDemo";
import { Principles } from "@/components/Principles";
import { faqs } from "@/content/site";

export default function HomePage() {
  return (
    <>
      <Hero />
      <CapabilityMarquee />

      <section className="sec center" id="try" style={{ borderTop: "none" }}>
        <div className="wrap">
          <Eyebrow>Try it · no sign-up</Eyebrow>
          <h2 className="h2">Bill a prescription right here</h2>
          <p className="lead" style={{ fontSize: 18, marginTop: 16 }}>
            Search, press Enter, fix the quantity and hit F10. Add a Schedule H1 medicine and watch MENO ask for the
            prescription before it lets the bill through.
          </p>
          <PosDemo />
        </div>
      </section>

      <BillShowcase />
      <EditionCards />
      <CounterSection />

      <section className="sec center">
        <div className="wrap">
          <Eyebrow>Offline billing</Eyebrow>
          <h2 className="h2">The internet drops. The queue keeps moving.</h2>
          <p className="lead" style={{ fontSize: 18, marginTop: 16 }}>
            Flip the switch and watch bills wait safely on the counter PC, then sync exactly once when you&apos;re back online.
          </p>
          <OfflineDemo />
          <div style={{ marginTop: 28 }}>
            <Link href="/offline/" className="link-arrow">
              → How offline billing works
            </Link>
          </div>
        </div>
      </section>

      <Connections />
      <Principles />
      <PilotCard />
      <Faq items={faqs.slice(0, 5)} showAllLink />
      <CtaBand />
    </>
  );
}
