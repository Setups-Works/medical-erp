"use client";

import { useState } from "react";
import { Callout, Card, Select, Skeleton, formatMoney } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useStockBranches, useStockByCategory } from "../queries";
import { STOCK_PERMISSION, formatQty } from "../utils";

const ALL_BRANCHES = "all";

/**
 * Stock by batch category (IJX-03) on /masters/batch-categories: for each category the batches with stock, the quantity and
 * what it is worth, then the stock that has no category. A branch filter narrows it. Shown to people who may see stock
 * (inventory.stock.view); money and quantities come from the API as exact text. A batch with no known cost adds to its count
 * of "no cost recorded" and nothing to the value.
 */
export function StockByCategoryCard() {
  const allowed = usePermissions().has(STOCK_PERMISSION);
  const [branch, setBranch] = useState(ALL_BRANCHES);
  const branches = useStockBranches();
  const report = useStockByCategory(branch === ALL_BRANCHES ? undefined : branch, allowed);
  if (!allowed) return null;

  const branchOptions = [{ value: ALL_BRANCHES, label: "All branches" }, ...(branches.data ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];
  const rows = report.data?.items ?? [];
  const missing = rows.reduce((n, r) => n + (r.missingCostBatches ?? 0), 0);

  return (
    <section className="flex flex-col gap-3" aria-labelledby="stock-by-category-title" data-testid="stock-by-category">
      <div className="flex flex-wrap items-end justify-between gap-2">
        <div>
          <h2 id="stock-by-category-title" className="text-[15px] font-semibold text-ink">
            Stock by category
          </h2>
          <p className="text-[12.5px] text-ink-3">Batches with stock, grouped by the category you gave them on Batch details.</p>
        </div>
        <div className="w-48">
          <Select aria-label="Branch" value={branch} onValueChange={setBranch} options={branchOptions} />
        </div>
      </div>
      {report.isError ? (
        <Callout tone="critical">{problemMessage(report.error, "Couldn't load the stock by category.")}</Callout>
      ) : report.isPending ? (
        <Skeleton className="h-32" aria-busy="true" />
      ) : (
        <Card className="p-0 sm:p-0">
          <ul className="divide-y divide-line" data-testid="stock-by-category-list">
            {rows.map((r) => (
              <li key={r.categoryId ?? "none"} className="flex flex-wrap items-center gap-x-4 gap-y-1 px-4 py-2.5 text-[13px]" data-testid={`stock-category-${r.code ?? "none"}`}>
                <span className={`min-w-0 flex-1 truncate ${r.categoryId ? "font-medium text-ink" : "text-ink-3"}`}>
                  {r.categoryId ? r.name : "No category"}
                  {r.categoryId && !r.active ? " (inactive)" : ""}
                </span>
                <span className="tabular-nums text-ink-3">{r.batchCount} batches</span>
                <span className="tabular-nums text-ink">{formatQty(r.qty) || "0"} on hand</span>
                <span className="tabular-nums text-ink">{formatMoney(r.value)}</span>
              </li>
            ))}
          </ul>
          <p className="border-t border-line px-4 py-2.5 text-[13px] text-ink" data-testid="stock-by-category-total">
            Total: {report.data?.totalBatches ?? 0} batches · {formatQty(report.data?.totalQty) || "0"} on hand · {formatMoney(report.data?.totalValue)}
          </p>
        </Card>
      )}
      {missing > 0 && <p className="text-[12.5px] text-ink-3">{missing} batches have no cost recorded, so they add nothing to the value.</p>}
    </section>
  );
}
