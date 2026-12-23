import { cn } from "./cn";

/**
 * One row of a dashboard list: a label, a note, a value and an optional thin bar. The bar is decoration, the figures
 * beside it carry the meaning. `value` is already formatted by the caller.
 */
export function MeterRow({ label, note, value, width, tone = "data" }: { label: React.ReactNode; note?: React.ReactNode; value: React.ReactNode; width?: number; tone?: "accent" | "data" | "warning" | "critical" }) {
  const fill = { accent: "bg-accent", data: "bg-ink-4", warning: "bg-warning", critical: "bg-critical" }[tone];
  return (
    <li className="flex items-center gap-3 border-b border-line py-[11px] text-[13.5px] first:pt-0 last:border-b-0 last:pb-0">
      <div className="min-w-0 flex-1">
        <span className="block truncate text-ink">{label}</span>
        {note && <span className="block text-[12px] text-ink-4">{note}</span>}
        {width != null && (
          <span className="mt-1.5 block h-[3px] overflow-hidden rounded-pill bg-sunken" aria-hidden="true">
            <span className={cn("block h-full rounded-pill", fill)} style={{ width: `${width}%` }} />
          </span>
        )}
      </div>
      <span className="shrink-0 tabular-nums text-ink">{value}</span>
    </li>
  );
}
