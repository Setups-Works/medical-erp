import Link from "next/link";

/** A long amount steps down a size only while its cell is too narrow for it, so the exact figure stays on one line. */
const size = (value: string) => (value.length > 13 ? "text-[15px] @min-[240px]:text-[24px]" : value.length > 10 ? "text-[18px] @min-[180px]:text-[24px]" : "text-[24px]");

/**
 * One cell of the KPI strip. `value` is already formatted by the caller. Without a value the cell says "Not available
 * yet" with the reason: a figure that was never measured is not shown as 0. With `href` the title is a link to where the
 * figure comes from (ACX-13: drill down from a balance to its ledger, vouchers and documents).
 */
export function KpiTile({ id, title, value, reason, href, note, footer }: { id: string; title: string; value?: string | null; reason?: string | null; href?: string; note?: string; footer?: React.ReactNode }) {
  return (
    <div className="@container flex h-full flex-col px-5 py-[18px]" data-testid={`tile-${id}`}>
      <h2 className="text-[12.5px] text-ink-3">
        {href ? (
          <Link href={href} className="underline-offset-2 hover:text-ink hover:underline" data-testid={`tile-link-${id}`}>
            {title}
          </Link>
        ) : (
          title
        )}
      </h2>
      {value != null ? (
        <p className={`mt-2.5 flex min-h-[29px] items-center break-words font-medium tracking-[-0.025em] tabular-nums text-ink ${size(value)}`} data-testid="tile-value">
          {value.startsWith("₹") ? (
            <span>
              <span className="mr-px text-[0.65em] font-normal tracking-normal text-ink-3">₹</span>
              {value.slice(1)}
            </span>
          ) : (
            value
          )}
        </p>
      ) : (
        <>
          <p className="mt-2.5 text-[15px] text-ink-3" data-testid="tile-unavailable">
            Not available yet
          </p>
          {reason && (
            <p className="mt-1 text-[12px] text-ink-4" data-testid="tile-reason">
              {reason}
            </p>
          )}
        </>
      )}
      {note && <p className="mt-1 text-[12px] text-ink-4">{note}</p>}
      {footer}
    </div>
  );
}
