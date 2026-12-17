import { Card } from "@meno/ui";

/**
 * One headline figure. `value` is already formatted by the caller. Without a value the tile says "Not available yet"
 * with the reason: a figure that was never measured is not shown as 0.
 */
export function KpiTile({ id, title, value, reason }: { id: string; title: string; value?: string | null; reason?: string | null }) {
  return (
    <Card className="flex h-full flex-col gap-2" data-testid={`tile-${id}`}>
      <h2 className="text-[13px] font-medium text-ink-3">{title}</h2>
      {value != null ? (
        <p className="break-words text-[24px] font-medium tabular-nums text-ink" data-testid="tile-value">
          {value}
        </p>
      ) : (
        <>
          <p className="text-[15px] text-ink-3">Not available yet</p>
          {reason && <p className="text-[12.5px] text-ink-3">{reason}</p>}
        </>
      )}
    </Card>
  );
}
