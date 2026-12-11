import { Card } from "@meno/ui";
import { barHeights, type TrendPoint } from "../trend";

/**
 * A figure over time as plain bars, oldest first. The bars are decoration: the same labels and values are listed for
 * screen readers, and the first and last labels are printed under the chart.
 */
export function TrendCard({ id, title, points, format, emptyText }: { id: string; title: string; points: TrendPoint[]; format: (value: string) => string; emptyText: string }) {
  const heights = barHeights(points.map((p) => p.value));
  return (
    <Card className="flex flex-col gap-3" data-testid={id}>
      <h2 className="text-[13px] font-medium text-ink-3">{title}</h2>
      {points.length === 0 ? (
        <p className="text-[13.5px] text-ink-3">{emptyText}</p>
      ) : (
        <>
          <div className="flex h-24 items-end gap-1" aria-hidden="true">
            {points.map((p, i) => (
              <div key={p.label} className="min-w-0 flex-1 rounded-t-[2px] bg-data" style={{ height: `${heights[i]}%` }} title={`${p.label}: ${format(p.value)}`} />
            ))}
          </div>
          <div className="flex justify-between gap-2 text-[12px] text-ink-3" aria-hidden="true">
            <span>{points[0]?.label}</span>
            {points.length > 1 && <span>{points[points.length - 1]?.label}</span>}
          </div>
          <ul className="sr-only">
            {points.map((p) => (
              <li key={p.label}>{`${p.label}: ${format(p.value)}`}</li>
            ))}
          </ul>
        </>
      )}
    </Card>
  );
}
