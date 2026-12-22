import Link from "next/link";
import { Card } from "@meno/ui";

/**
 * One headline figure. `value` is already formatted by the caller. Without a value the tile says "Not available yet"
 * with the reason: a figure that was never measured is not shown as 0. With `href` the title is a link to where the
 * figure comes from (ACX-13: drill down from a balance to its ledger, vouchers and documents).
 */
export function KpiTile({ id, title, value, reason, href }: { id: string; title: string; value?: string | null; reason?: string | null; href?: string }) {
  return (
    <Card className="flex h-full flex-col gap-2" data-testid={`tile-${id}`}>
      <h2 className="text-[13px] font-medium text-ink-3">
        {href ? (
          <Link href={href} className="underline-offset-2 hover:text-ink hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring" data-testid={`tile-link-${id}`}>
            {title}
          </Link>
        ) : (
          title
        )}
      </h2>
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
