import { barHeights } from "../trend";

export type ChartSeries = { label: string; className: string };
export type ChartPoint = { label: string; values: string[] };

/**
 * Plain grouped bars over time, oldest first, one bar per series. The bars are decoration: the same figures are listed
 * for screen readers and on hover.
 */
export function BarChart({ series, points, format }: { series: ChartSeries[]; points: ChartPoint[]; format: (value: string) => string }) {
  const heights = barHeights(points.flatMap((p) => p.values));
  const describe = (p: ChartPoint) => `${p.label}: ${p.values.map((v, i) => `${series[i]?.label} ${format(v)}`).join(", ")}`;
  return (
    <>
      <div className="flex h-[200px] items-end gap-3 border-b border-line-2 bg-[linear-gradient(to_top,var(--line)_1px,transparent_1px)] bg-[length:100%_50px]" aria-hidden="true">
        {points.map((p, n) => (
          <div key={p.label} className="flex h-full min-w-0 flex-1 items-end justify-center gap-[3px]" title={describe(p)}>
            {p.values.map((_, i) => (
              <div key={series[i]?.label} className={`w-full max-w-[16px] rounded-t-[3px] ${series[i]?.className}`} style={{ height: `${heights[n * series.length + i]}%` }} />
            ))}
          </div>
        ))}
      </div>
      <div className="mt-2 flex gap-3 text-[11.5px] text-ink-4" aria-hidden="true">
        {points.map((p) => (
          <span key={p.label} className="min-w-0 flex-1 truncate text-center">
            {p.label}
          </span>
        ))}
      </div>
      <ul className="sr-only">
        {points.map((p) => (
          <li key={p.label}>{describe(p)}</li>
        ))}
      </ul>
    </>
  );
}
