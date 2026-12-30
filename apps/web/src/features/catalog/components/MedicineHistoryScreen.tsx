"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { isApiError } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, EmptyState, Icon, PageHeader, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { MovementsTab } from "@/features/inventory/components/StockItemSheet";
import { useItemPriceHistory } from "@/features/inventory/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useItem, useItemHistoryPage } from "../queries";
import { HISTORY_LIMIT, beforeAfterRows, dayHeading, groupByDay, timeText, type HistoryEntry } from "../historyUtils";
import { itemHref } from "../utils";

const LIST = "/masters/items/";

/**
 * Medicine history (/masters/items/[id]/history, CAT-19 + PRC-09), served at /masters/items/history?id= because the static
 * export can't pre-render ids (ADR-0003). Shows the latest 100 changes to the medicine's own record, grouped by day, each
 * with an expandable before to after table, then the stock movements (inventory.stock.view). Between them, every MRP
 * its batches have had (INV-19). Needs catalog.item.view (the API answers 403 otherwise). Esc goes back to the details.
 */
export function MedicineHistoryScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const item = useItem(id);
  const history = useItemHistoryPage(id, HISTORY_LIMIT);
  const permissions = usePermissions();
  const back = id ? itemHref(id) : LIST;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(back);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router, back]);

  const header = (
    <PageHeader
      eyebrow={
        <Link href={back} data-testid="history-back" className="inline-flex items-center gap-1 hover:text-ink">
          <Icon name="arrow-left" />
          {item.data?.name ? `Back to ${item.data.name}` : "Back to medicine details"}
        </Link>
      }
      title="Change history"
      description={
        item.data ? (
          <span data-testid="history-medicine">
            {item.data.name}
            {item.data.code ? <span className="ml-2 font-mono text-[12.5px] text-ink-4">{item.data.code}</span> : null}
          </span>
        ) : undefined
      }
      className="mb-0"
    />
  );

  if (!id) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">Pick a medicine from the list to see its history.</Callout>
      </div>
    );
  }

  const failure = [item, history].find((q) => q.isError);
  if (failure?.isError) {
    const status = isApiError(failure.error) ? failure.error.status : 0;
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout
          tone={status === 403 ? "warning" : "critical"}
          action={
            status !== 404 &&
            status !== 403 && (
              <Button
                variant="outline"
                size="sm"
                data-testid="history-retry"
                onClick={() => {
                  void item.refetch();
                  void history.refetch();
                }}
              >
                Try again
              </Button>
            )
          }
        >
          {status === 404
            ? "This medicine doesn’t exist. It may have been removed, or the link is wrong."
            : status === 403
              ? "You don’t have permission to see medicine history. Ask the business owner if you need it."
              : history.isError && !item.isError
                ? "Couldn’t load the history."
                : problemMessage(failure.error, "Couldn’t load this medicine.")}
        </Callout>
      </div>
    );
  }
  if (item.isPending || history.isPending) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading" data-testid="history-loading">
        {header}
        <Skeleton className="h-6 w-48" />
        <Skeleton className="h-40" />
      </div>
    );
  }

  const list = history.data ?? [];
  const groups = groupByDay(list);
  return (
    <div className="flex flex-col gap-6" data-testid="medicine-history">
      {header}
      {groups.length === 0 ? (
        <EmptyState title="No changes recorded yet." />
      ) : (
        <div className="flex flex-col gap-5">
          {groups.map((g) => (
            <section key={g.day || "none"} className="flex flex-col gap-2" aria-labelledby={`day-${g.day || "none"}`} data-testid="history-day">
              <h2 id={`day-${g.day || "none"}`} className="text-[13.5px] font-medium text-ink">
                {dayHeading(g.day)}
              </h2>
              <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
                {g.entries.map((e, i) => (
                  <Entry key={e.id ?? `${g.day}-${i}`} entry={e} />
                ))}
              </ul>
            </section>
          ))}
          {list.length >= HISTORY_LIMIT && (
            <p className="text-[12.5px] text-ink-3" data-testid="history-limit">
              Showing the latest {HISTORY_LIMIT} changes.
            </p>
          )}
        </div>
      )}
      {permissions.has("inventory.stock.view") && <PriceHistory itemId={id} />}
      {permissions.has("inventory.stock.view") && (
        <Card className="flex flex-col gap-3" data-testid="history-stock">
          <h2 className="text-[13.5px] font-medium text-ink">Purchases, sales and stock adjustments</h2>
          <MovementsTab itemId={id} active />
        </Card>
      )}
    </div>
  );
}

/** Every MRP the batches of this medicine came in at or were changed to (INV-19, PRC-09). */
function PriceHistory({ itemId }: { itemId: string }) {
  const prices = useItemPriceHistory(itemId, true);
  const list = prices.data?.items ?? [];
  return (
    <Card className="flex flex-col gap-3" data-testid="history-prices">
      <h2 className="text-[13.5px] font-medium text-ink">MRP history</h2>
      {prices.isError ? (
        <Callout tone="warning" action={<Button variant="outline" size="sm" onClick={() => void prices.refetch()}>Try again</Button>}>
          Couldn&rsquo;t load the MRP history.
        </Callout>
      ) : prices.isPending ? (
        <Skeleton className="h-16" aria-busy="true" />
      ) : list.length === 0 ? (
        <p className="text-[13px] text-ink-3">No batch of this medicine yet.</p>
      ) : (
        <ul className="divide-y divide-line text-[13px]">
          {list.map((p, i) => (
            <li key={`${p.at}-${p.batchNo}-${p.branchName}-${i}`} className="flex flex-wrap items-baseline gap-x-3 gap-y-0.5 py-2">
              <span className="tabular-nums text-ink-3">{formatDate((p.at ?? "").slice(0, 10))}</span>
              <span className="font-medium tabular-nums text-ink">{p.oldMrp ? `${formatMoney(p.oldMrp)} to ${formatMoney(p.mrp)}` : formatMoney(p.mrp)}</span>
              <span className="text-ink-2">Batch {p.batchNo}, {p.branchName}</span>
              <span className="text-ink-3">{p.reason ?? "First stock"}</span>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}

function Entry({ entry }: { entry: HistoryEntry }) {
  const [open, setOpen] = useState(false);
  const rows = beforeAfterRows(entry.before, entry.after);
  const panelId = `entry-${entry.id ?? "x"}`;
  const head = (
    <>
      <span className="w-[4.5rem] shrink-0 pt-px text-[12.5px] tabular-nums text-ink-3">{timeText(entry.at)}</span>
      <span className="flex min-w-0 flex-1 flex-col gap-0.5">
        <span className="text-[13px] text-ink">
          <Badge tint="slate">{entry.actionLabel ?? "Changed"}</Badge> <span className="ml-1">{entry.summary}</span>
        </span>
        <span className="text-[12.5px] text-ink-3">by {entry.userName ?? "System"}</span>
      </span>
    </>
  );
  return (
    <li data-testid="history-entry">
      {rows.length === 0 ? (
        <div className="flex gap-3 px-4 py-3">{head}</div>
      ) : (
        <>
          <button
            type="button"
            aria-expanded={open}
            aria-controls={panelId}
            onClick={() => setOpen((v) => !v)}
            data-testid="history-toggle"
            className="flex w-full items-start gap-3 px-4 py-3 text-left hover:bg-hover focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring pointer-coarse:min-h-11"
          >
            {head}
            <span className="flex shrink-0 items-center gap-1 pt-px text-[12.5px] text-ink-3">
              <span className="hidden sm:inline">{open ? "Hide changes" : `${rows.length} ${rows.length === 1 ? "change" : "changes"}`}</span>
              <Icon name={open ? "chevron-down" : "chevron-right"} />
            </span>
          </button>
          {open && (
            <div id={panelId} className="px-4 pb-3" data-testid="history-changes">
              <div className="hidden grid-cols-[minmax(8rem,12rem)_1fr_1fr] gap-x-4 border-b border-line pb-1 text-[12px] text-ink-3 sm:grid">
                <span>Field</span>
                <span>Before</span>
                <span>After</span>
              </div>
              <ul className="flex flex-col divide-y divide-line">
                {rows.map((r) => (
                  <li key={r.key} className="grid gap-x-4 gap-y-1 py-2 text-[13px] sm:grid-cols-[minmax(8rem,12rem)_1fr_1fr]" data-testid="history-change">
                    <span className="font-medium text-ink">{r.label}</span>
                    <span className="min-w-0 break-words text-ink-3">
                      <span className="text-[12px] text-ink-4 sm:sr-only">Before: </span>
                      {r.before}
                    </span>
                    <span className="min-w-0 break-words text-ink">
                      <span className="text-[12px] text-ink-4 sm:sr-only">After: </span>
                      {r.after}
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </>
      )}
    </li>
  );
}
