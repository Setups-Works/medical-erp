import type { ChartSeries } from "./BarChart";

export function ChartLegend({ series }: { series: ChartSeries[] }) {
  return (
    <span className="flex gap-3 text-[12px] text-ink-3">
      {series.map((s) => (
        <span key={s.label} className="flex items-center gap-1.5">
          <i className={`size-2 rounded-[2px] ${s.className}`} aria-hidden="true" />
          {s.label}
        </span>
      ))}
    </span>
  );
}
