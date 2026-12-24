import { capabilitiesA, capabilitiesB } from "@/content/site";

function Row({ items, reverse }: { items: string[]; reverse?: boolean }) {
  // The list is doubled so the -50% translate loops seamlessly; the copy is hidden from screen readers.
  return (
    <div className="mq-row">
      <div className={reverse ? "mq mq--rev" : "mq"}>
        {[...items, ...items].map((name, i) => (
          <div className="mq__cell" key={`${name}-${i}`} aria-hidden={i >= items.length ? true : undefined}>
            <span className="mq__dot" />
            {name}
          </div>
        ))}
      </div>
    </div>
  );
}

/** Where the reference shows customer logos we show capabilities: no invented customers (LANDING_PAGE.md §4). */
export function CapabilityMarquee() {
  return (
    <section aria-label="What Marunthagam covers" style={{ borderTop: "1px solid var(--line)", borderBottom: "1px solid var(--line)" }}>
      <div className="mq-head">EVERYTHING A PHARMACY RUNS ON, IN ONE PLACE</div>
      <Row items={capabilitiesA} />
      <Row items={capabilitiesB} reverse />
    </section>
  );
}
