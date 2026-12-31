"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState, type ReactNode } from "react";
import { toast } from "sonner";
import { isApiError, type BatchDetail, type BatchMovement } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Field, PageHeader, Pagination, Skeleton, Textarea, cn, formatDate, formatMoney } from "@marunthagam/ui";
import { BATCH_REASON_MAX, batchStatusSchema } from "@marunthagam/validation";
import { formatDateTime } from "@/features/reports/utils";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { BatchCategoryCard } from "./BatchCategoryCard";
import { MrpRevisionCard } from "./MrpRevisionCard";
import { MOVEMENT_PAGE_SIZE, useBatch, useBatchLedger, useChangeBatchStatus } from "../queries";
import {
  BATCH_BLOCK_PERMISSION,
  BATCH_LIST_HREF,
  STOCK_PERMISSION,
  batchHref,
  batchMoves,
  batchStatusBadge,
  batchStatusLabel,
  batchValueText,
  daysToExpiryText,
  expiryBadge,
  formatQty,
  isStockOut,
  movementLabel,
  movementSourceText,
  signedQty,
  type BatchMove,
} from "../utils";

/**
 * Batch details (/inventory/batches/[id]; INV-01, INV-02, INV-20), served at /inventory/batches/detail?id= (ADR-0003).
 * The batch's facts and stock, the same batch in other branches or at other MRPs, its stock history, and block / recall /
 * release with a reason (inventory.batch.block). MRP change (INV-19, MrpRevisionCard). Links to who bought it (RPT-14) and to a purchase return.
 * Needs inventory.stock.view; the API checks every call. Esc goes back to Batch stock.
 */
export function BatchDetailsScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const batch = useBatch(id);
  const denied =
    (!permissions.isPending && !permissions.isError && !permissions.has(STOCK_PERMISSION)) ||
    (batch.isError && isApiError(batch.error) && batch.error.status === 403);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(BATCH_LIST_HREF);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router]);

  const data = batch.data;
  const status = batchStatusBadge(data?.status);
  const expiry = expiryBadge(data?.expiryState);
  const header = (
    <PageHeader
      eyebrow={
        <>
          Inventory /{" "}
          <Link href={BATCH_LIST_HREF} className="hover:text-ink" data-testid="batch-back">
            Batch stock
          </Link>
        </>
      }
      title={
        <span className="inline-flex flex-wrap items-center gap-2">
          {data ? `Batch ${data.batchNo}` : "Batch details"}
          {status && <Badge tint={status.tint}>{status.label}</Badge>}
          {expiry && <Badge tint={expiry.tint}>{expiry.label}</Badge>}
        </span>
      }
      description={data ? [data.itemName, data.itemCode, data.branchName].filter(Boolean).join(" · ") : "Stock, history and block or recall."}
      className="mb-0"
    />
  );
  const shell = (children: ReactNode, testid?: string) => (
    <div className="flex flex-col gap-4" data-testid={testid}>
      {header}
      {children}
    </div>
  );
  const backLink = (
    <Link href={BATCH_LIST_HREF} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10">
      Back to batch stock
    </Link>
  );

  if (denied) return shell(<Callout tone="warning">You don&rsquo;t have permission to see stock. Ask the business owner if you need it.</Callout>);
  if (!id) return shell(<Callout tone="warning" action={backLink}>Pick a batch from Batch stock to see its details.</Callout>);
  if (batch.isError) {
    const notFound = isApiError(batch.error) && (batch.error.status === 404 || batch.error.status === 400);
    return shell(
      <Callout
        tone="critical"
        action={
          notFound ? (
            backLink
          ) : (
            <Button variant="outline" size="sm" onClick={() => void batch.refetch()}>
              Try again
            </Button>
          )
        }
      >
        {notFound ? "This batch doesn't exist. The link may be wrong." : problemMessage(batch.error, "Couldn't load this batch.")}
      </Callout>,
      notFound ? "batch-not-found" : undefined,
    );
  }
  if (batch.isPending || !data) {
    return shell(
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        <Skeleton className="h-48" />
        <Skeleton className="h-32" />
      </div>,
    );
  }

  return shell(
    <>
      {data.status !== "ACTIVE" && (
        <Callout tone={data.status === "RECALLED" ? "critical" : "warning"}>
          This batch is {batchStatusLabel(data.status).toLowerCase()}
          {data.blockReason ? `: ${data.blockReason}` : "."}
        </Callout>
      )}
      <Card data-testid="batch-facts">
        <dl className="grid grid-cols-2 gap-x-4 gap-y-3 text-[13px] sm:grid-cols-3 lg:grid-cols-4">
          <Fact label="On hand" value={formatQty(data.qty) || "0"} />
          <Fact label="Value" value={batchValueText(data.value)} muted={!data.value} />
          <Fact label="Expiry" value={data.expiryDate ? formatDate(data.expiryDate) : "No expiry"} hint={daysToExpiryText(data.daysToExpiry)} />
          <Fact label="Mfg date" value={data.mfgDate ? formatDate(data.mfgDate) : "Not recorded"} muted={!data.mfgDate} />
          <Fact label="MRP" value={formatMoney(data.mrp)} />
          <Fact label="PTR" value={data.ptr ? formatMoney(data.ptr) : "Not recorded"} muted={!data.ptr} />
          <Fact label="Purchase rate" value={data.purchaseRate ? formatMoney(data.purchaseRate) : "Not recorded"} muted={!data.purchaseRate} />
          <Fact label="Landed cost" value={data.landedCost ? formatMoney(data.landedCost) : "Not recorded"} muted={!data.landedCost} />
        </dl>
      </Card>
      <Elsewhere batch={data} />
      <BatchCategoryCard key={`${data.id}-${data.version}`} batch={data} />
      <MrpRevisionCard batch={data} />
      {permissions.has(BATCH_BLOCK_PERMISSION) && <StatusForm key={`${data.id}-${data.status}`} batch={data} />}
      <Ledger id={id} />
      <p className="text-[12.5px] text-ink-3" data-testid="batch-not-built">
        A blocked, recalled or expired batch can&rsquo;t be billed. See who bought it under <Link href="/reports/sales/batches/" className="underline underline-offset-2 hover:text-ink">Batch-wise sales</Link>, or start a <Link href="/purchase/returns/new/" className="underline underline-offset-2 hover:text-ink">purchase return</Link>.
      </p>
    </>,
    "batch-details",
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

/** The same batch number and expiry of this medicine elsewhere: a block or recall reaches these too. */
function Elsewhere({ batch }: { batch: BatchDetail }) {
  const list = batch.elsewhere ?? [];
  if (list.length === 0) return null;
  return (
    <section className="flex flex-col gap-2" aria-labelledby="batch-elsewhere-title" data-testid="batch-elsewhere">
      <h2 id="batch-elsewhere-title" className="text-[13.5px] font-medium text-ink">
        Same batch elsewhere
      </h2>
      <Card className="p-0 sm:p-0">
        <ul className="divide-y divide-line">
          {list.map((s) => {
            const badge = batchStatusBadge(s.status);
            return (
              <li key={s.id} className="flex flex-wrap items-center gap-x-4 gap-y-1 px-4 py-2.5 text-[13px]">
                <Link href={batchHref(s.id ?? "")} className="min-w-0 flex-1 truncate font-medium text-ink underline-offset-2 hover:underline pointer-coarse:py-1.5">
                  {s.branchName}
                </Link>
                {badge && <Badge tint={badge.tint}>{badge.label}</Badge>}
                <span className="tabular-nums text-ink-3">MRP {formatMoney(s.mrp)}</span>
                <span className="tabular-nums text-ink">{formatQty(s.qty) || "0"} on hand</span>
              </li>
            );
          })}
        </ul>
      </Card>
    </section>
  );
}

/** A reason, then one of the moves the batch's status allows. The version seen is sent, so a newer change is kept. */
function StatusForm({ batch }: { batch: BatchDetail }) {
  const change = useChangeBatchStatus(batch.id ?? "");
  const [reason, setReason] = useState("");
  const [fieldError, setFieldError] = useState<string>();
  const [error, setError] = useState<string>();

  const submit = async (move: BatchMove) => {
    setError(undefined);
    const parsed = batchStatusSchema.safeParse({ status: move.status, reason });
    if (!parsed.success) return setFieldError(parsed.error.issues[0]?.message);
    setFieldError(undefined);
    try {
      await change.mutateAsync({ body: parsed.data, version: batch.version ?? 0 });
      toast.success(`Batch ${batch.batchNo} ${move.done}.`);
    } catch (e) {
      setError(problemMessage(e, "Couldn't change this batch. Try again."));
    }
  };

  return (
    <Card className="flex flex-col items-start gap-3" data-testid="batch-status-form">
      <div>
        <h2 className="text-[13.5px] font-medium text-ink">Block or recall</h2>
        <p className="text-[12.5px] text-ink-3">Applies to this batch number and expiry in every branch. No stock moves.</p>
      </div>
      <Field label="Reason" error={fieldError} className="w-full max-w-[560px]" required>
        <Textarea rows={2} maxLength={BATCH_REASON_MAX} value={reason} onChange={(e) => setReason(e.target.value)} data-testid="batch-reason" />
      </Field>
      {error && (
        <Callout tone="critical" className="w-full max-w-[560px]">
          {error}
        </Callout>
      )}
      <div className="flex flex-wrap gap-2">
        {batchMoves(batch.status).map((m) => (
          <Button key={m.status} variant="outline" size="sm" onClick={() => void submit(m)} disabled={change.isPending} data-testid={`batch-move-${m.status}`}>
            {m.label}
          </Button>
        ))}
      </div>
    </Card>
  );
}

function Ledger({ id }: { id: string }) {
  const [page, setPage] = useState(0);
  const ledger = useBatchLedger(id, page);
  const list = ledger.data?.items ?? [];
  return (
    <section className="flex flex-col gap-2" aria-labelledby="batch-history-title">
      <h2 id="batch-history-title" className="text-[13.5px] font-medium text-ink">
        Stock history
      </h2>
      {ledger.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void ledger.refetch()}>Try again</Button>}>
          {problemMessage(ledger.error, "Couldn't load the stock history.")}
        </Callout>
      ) : ledger.isPending ? (
        <Skeleton className="h-32" aria-busy="true" />
      ) : list.length === 0 ? (
        <p className="text-[13.5px] text-ink-3">No stock movements for this batch.</p>
      ) : (
        <>
          <Card className="p-0 sm:p-0">
            <ul className="divide-y divide-line" data-testid="batch-movements">
              {list.map((m) => (
                <li key={m.id} className="flex flex-col gap-0.5 px-4 py-2.5" data-testid="batch-movement">
                  <MovementRow movement={m} />
                </li>
              ))}
            </ul>
          </Card>
          <Pagination page={page} size={MOVEMENT_PAGE_SIZE} totalItems={ledger.data.totalItems ?? 0} totalPages={ledger.data.totalPages ?? 0} onPageChange={setPage} busy={ledger.isFetching} noun="movements" />
        </>
      )}
    </section>
  );
}

function MovementRow({ movement: m }: { movement: BatchMovement }) {
  const source = movementSourceText(m);
  return (
    <>
      <span className="flex items-center justify-between gap-3">
        <span className="text-[13.5px] text-ink">{movementLabel(m.movementType)}</span>
        <span className={cn("font-mono text-[13.5px] font-medium tabular-nums", isStockOut(m.qtyChange) ? "text-ink-2" : "text-ink")}>{signedQty(m.qtyChange)}</span>
      </span>
      <span className="text-[12px] text-ink-3">
        {formatDateTime(m.occurredAt)}
        {source && ` · ${source}`}
      </span>
    </>
  );
}
