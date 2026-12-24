"use client";

import Link from "next/link";
import { useState } from "react";
import type { StockBatch, StockLine, StockMovement } from "@marunthagam/api-client";
import { Badge, Button, Callout, Pagination, Sheet, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger, cn, formatDate, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { formatDateTime } from "@/features/reports/utils";
import { MOVEMENT_PAGE_SIZE, useStockBatches, useStockMovements } from "../queries";
import { batchHref, batchStatusLabel, batchValueText, daysToExpiryText, expiryBadge, formatQty, isStockOut, movementLabel, signedQty, sourceLabel } from "../utils";

/**
 * The drawer of one medicine on the Stock overview and Batch stock: its batches (with expiry state in words, value or "No cost recorded")
 * and its movement history, newest first, paged. Both load only while the drawer is open. Esc and the x close it.
 */
export function StockItemSheet({ item, onClose }: { item: Pick<StockLine, "itemId" | "itemName" | "itemCode"> | null; onClose: () => void }) {
  return (
    <Sheet open={item !== null} onOpenChange={(open) => !open && onClose()} title={item?.itemName ?? "Medicine"} description={item?.itemCode}>
      {item && <SheetBody itemId={item.itemId ?? ""} />}
    </Sheet>
  );
}

function SheetBody({ itemId }: { itemId: string }) {
  const [tab, setTab] = useState("batches");
  return (
    <Tabs value={tab} onValueChange={setTab} data-testid="stock-drawer">
      <TabsList>
        <TabsTrigger value="batches">Batches</TabsTrigger>
        <TabsTrigger value="movements">Movement history</TabsTrigger>
      </TabsList>
      <TabsContent value="batches">
        <BatchesTab itemId={itemId} />
      </TabsContent>
      <TabsContent value="movements">
        <MovementsTab itemId={itemId} active={tab === "movements"} />
      </TabsContent>
    </Tabs>
  );
}

export function BatchesTab({ itemId }: { itemId: string }) {
  const batches = useStockBatches(itemId);
  if (batches.isError) {
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void batches.refetch()}>Try again</Button>}>
        {problemMessage(batches.error, "Couldn't load the batches.")}
      </Callout>
    );
  }
  if (batches.isPending) return <Skeleton className="h-40" aria-busy="true" />;
  const list = batches.data.batches ?? [];
  if (list.length === 0) return <p className="text-[13.5px] text-ink-3">No batches yet for this medicine.</p>;
  return (
    <div className="flex flex-col gap-3">
      <ul className="flex flex-col gap-3" data-testid="stock-batches">
        {list.map((b) => (
          <li key={b.id} data-testid="stock-batch">
            <BatchCard batch={b} />
          </li>
        ))}
      </ul>
      <p className="text-[12.5px] text-ink-3">Valued at each batch&rsquo;s landed cost (rule to be confirmed).</p>
    </div>
  );
}

function BatchCard({ batch }: { batch: StockBatch }) {
  const expiry = expiryBadge(batch.expiryState);
  const days = daysToExpiryText(batch.daysToExpiry);
  return (
    <div className="flex flex-col gap-2 rounded-tile p-3 shadow-[inset_0_0_0_1px_var(--line)]">
      <div className="flex flex-wrap items-center gap-2">
        <span className="font-mono text-[13.5px] font-medium text-ink">{batch.batchNo}</span>
        {expiry && <Badge tint={expiry.tint}>{expiry.label}</Badge>}
        {batch.status && batch.status !== "ACTIVE" && <Badge tint="red">{batchStatusLabel(batch.status)}</Badge>}
        {batch.branchName && <span className="text-[12px] text-ink-3">{batch.branchName}</span>}
      </div>
      <dl className="grid grid-cols-2 gap-x-4 gap-y-1.5 text-[12.5px] sm:grid-cols-3">
        <Fact label="Expiry" value={batch.expiryDate ? formatDate(batch.expiryDate) : "No expiry"} hint={days} />
        <Fact label="On hand" value={formatQty(batch.qty) || "0"} />
        <Fact label="Status" value={batchStatusLabel(batch.status)} />
        <Fact label="MRP" value={formatMoney(batch.mrp)} />
        <Fact label="Landed cost" value={batch.landedCost ? formatMoney(batch.landedCost) : "Not recorded"} />
        <Fact label="Value" value={batchValueText(batch.value)} muted={!batch.value} />
      </dl>
      {batch.id && (
        <Link href={batchHref(batch.id)} className="self-start text-[12.5px] font-medium text-ink underline underline-offset-2 pointer-coarse:py-2" data-testid="stock-batch-link">
          Batch details<span className="sr-only"> of {batch.batchNo}</span>
        </Link>
      )}
    </div>
  );
}

function Fact({ label, value, hint, muted }: { label: string; value: string; hint?: string; muted?: boolean }) {
  return (
    <div className="min-w-0">
      <dt className="text-ink-4">{label}</dt>
      <dd className={cn("tabular-nums", muted ? "text-ink-3" : "text-ink")}>{value}</dd>
      {hint && <dd className="text-[12px] text-ink-3">{hint}</dd>}
    </div>
  );
}

export function MovementsTab({ itemId, active }: { itemId: string; active: boolean }) {
  const [page, setPage] = useState(0);
  const movements = useStockMovements(itemId, page, active);
  if (movements.isError) {
    return (
      <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void movements.refetch()}>Try again</Button>}>
        {problemMessage(movements.error, "Couldn't load the movement history.")}
      </Callout>
    );
  }
  if (movements.isPending) return <Skeleton className="h-40" aria-busy="true" />;
  const list = movements.data.items ?? [];
  if (list.length === 0) return <p className="text-[13.5px] text-ink-3">No stock movements yet for this medicine.</p>;
  return (
    <div className="flex flex-col gap-3">
      <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="stock-movements">
        {list.map((m) => (
          <li key={m.id} className="flex flex-col gap-0.5 px-3 py-2.5" data-testid="stock-movement">
            <MovementRow movement={m} />
          </li>
        ))}
      </ul>
      <Pagination page={page} size={MOVEMENT_PAGE_SIZE} totalItems={movements.data.totalItems ?? 0} totalPages={movements.data.totalPages ?? 0} onPageChange={setPage} busy={movements.isFetching} noun="movements" />
    </div>
  );
}

function MovementRow({ movement: m }: { movement: StockMovement }) {
  const source = sourceLabel(m.sourceType);
  return (
    <>
      <span className="flex items-center justify-between gap-3">
        <span className="text-[13.5px] text-ink">{movementLabel(m.movementType)}</span>
        <span className={cn("font-mono text-[13.5px] font-medium tabular-nums", isStockOut(m.qtyChange) ? "text-ink-2" : "text-ink")}>{signedQty(m.qtyChange)}</span>
      </span>
      <span className="text-[12px] text-ink-3">
        {formatDateTime(m.occurredAt)} · Batch <span className="font-mono">{m.batchNo}</span>
        {source && ` · ${source}`}
      </span>
    </>
  );
}
