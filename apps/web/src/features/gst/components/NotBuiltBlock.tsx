import { Card } from "@meno/ui";

const NOT_BUILT = ["Reverse charge settings", "Composition scheme settings", "Rate-change roll-over", "Using these rates when billing"];

/** What this page does not do yet, so nothing is implied. Same wording as the other details pages. */
export function NotBuiltBlock() {
  return (
    <Card className="flex flex-col gap-2" data-testid="gst-not-built">
      <h2 className="text-[13.5px] font-medium text-ink">Not built yet</h2>
      <ul className="list-disc pl-5 text-[13px] text-ink-2">
        {NOT_BUILT.map((n) => (
          <li key={n}>{n}</li>
        ))}
      </ul>
      <p className="text-[13px] text-ink-3">These need the business analyst and your accountant to confirm the rules first.</p>
    </Card>
  );
}
