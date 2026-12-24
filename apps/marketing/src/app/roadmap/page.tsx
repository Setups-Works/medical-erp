import type { Metadata } from "next";
import { CtaBand } from "@/components/CtaBand";
import { PageHero } from "@/components/PageHero";
import { RoadmapTrack } from "@/components/RoadmapTrack";

export const metadata: Metadata = {
  title: "Roadmap",
  description: "Marunthagam's delivery phases from foundation to pilot to growth, with honest dates.",
};

export default function RoadmapPage() {
  return (
    <>
      <PageHero
        eyebrow="Roadmap"
        title={[{ text: "Pilot-ready in about " }, { text: "seven months", sun: true }]}
        lead="Eight phases, two-week sprints. Each phase ends when its exit criteria are met, not when the calendar says so. Scope is cut before quality."
        primary={{ label: "Join the pilot", href: "/pilot/" }}
        secondary={{ label: "Compare", href: "/compare/" }}
      />
      <section className="sec" style={{ borderTop: "none", paddingTop: 0 }}>
        <div className="wrap">
          <RoadmapTrack />
          <p className="x-note" style={{ marginTop: 40, textAlign: "center" }}>Planning targets, not promises. Dates assume a start on 23 Nov 2026 and move if the start moves.</p>
        </div>
      </section>
      <CtaBand />
    </>
  );
}
