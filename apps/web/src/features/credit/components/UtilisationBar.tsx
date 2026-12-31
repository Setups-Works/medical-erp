import { cn } from "@marunthagam/ui";
import { barWidth, pctText } from "../utils";

/**
 * How much of the credit limit is used: a thin bar (tokens only: accent, warning, critical) with the percentage beside it.
 * Over the limit the bar is full and red; a customer with no limit shows a dash. The numbers come from the API as text.
 */
export function UtilisationBar({ pct, status, name }: { pct: string | null | undefined; status: string | null | undefined; name: string }) {
  if (pct == null) {
    return <span className="text-[13px] text-ink-3">{status === "OVER_LIMIT" ? "No credit allowed" : "-"}</span>;
  }
  const over = status === "OVER_LIMIT";
  const near = status === "NEAR_LIMIT";
  return (
    <span className="flex min-w-0 items-center gap-2">
      <span role="progressbar" aria-label={`Credit used by ${name}`} aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.round(barWidth(pct))} className="h-1.5 min-w-10 flex-1 overflow-hidden rounded-pill bg-sunken">
        <span className={cn("block h-full rounded-pill transition-[width] duration-200 ease-meno-out", over ? "bg-critical" : near ? "bg-warning" : "bg-accent")} style={{ width: `${barWidth(pct)}%` }} />
      </span>
      <span className="w-12 shrink-0 text-right text-[13px] tabular-nums text-ink-2">{pctText(pct)}</span>
    </span>
  );
}
