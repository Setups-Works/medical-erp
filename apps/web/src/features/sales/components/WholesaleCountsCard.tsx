import { Card, formatCount } from "@meno/ui";
import { relativeWidths, type WholesaleCount } from "../wholesaleDashboard";
import { DashboardBarRow } from "./DashboardBarRow";

/** Orders by status or deliveries by stage, once the order and dispatch pages provide them. Counts come from the server. */
export function WholesaleCountsCard({ id, title, counts }: { id: string; title: string; counts: WholesaleCount[] }) {
  const widths = relativeWidths(counts.map((c) => String(c.count)));
  return (
    <Card className="flex flex-col gap-3" data-testid={id}>
      <h2 className="text-[14px] font-medium text-ink">{title}</h2>
      <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
        {counts.map((c, i) => (
          <DashboardBarRow key={c.code} label={c.label} value={formatCount(c.count)} width={widths[i] ?? 0} />
        ))}
      </ul>
    </Card>
  );
}
