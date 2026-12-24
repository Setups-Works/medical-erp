"use client";

import { useState } from "react";
import Link from "next/link";
import { isApiError, type ReorderRow } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, EmptyState, Field, Input, PageHeader, Select, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger, formatMoney } from "@marunthagam/ui";
import { useSaveReorderLevel } from "@/features/inventory/queries";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCreateOrder } from "../queries";
import { useCloseShortBook, useReorderSuggestions } from "../reorderQueries";
import { ORDERS_HREF, orderErrorMessage } from "../utils";
import { ShortBookPanel } from "./ShortBookPanel";

const PERMISSION = "purchase.reorder.view";
const QTY = /^\d{1,10}(\.\d{1,3})?$/;
const REASONS: Record<string, string> = { SHORT_BOOK: "Short book", BELOW_MINIMUM: "Below minimum", BELOW_REORDER_POINT: "At reorder point" };

const orderable = (row: ReorderRow, qty: string) => Boolean(row.supplierId && row.rate && QTY.test(qty) && !/^0+(\.0+)?$/.test(qty));

function Suggestions({ branchId, rows, canOrder }: { branchId: string; rows: ReorderRow[]; canOrder: boolean }) {
  const permissions = usePermissions();
  const createOrder = useCreateOrder();
  const closeEntry = useCloseShortBook();
  const saveLevel = useSaveReorderLevel();
  const [picked, setPicked] = useState<Record<string, boolean>>({});
  const [edited, setEdited] = useState<Record<string, string>>({});
  const [message, setMessage] = useState<{ tone: "info" | "critical"; text: string } | null>(null);
  const [busy, setBusy] = useState(false);
  // One key per supplier and selection, so a retry after a dropped connection returns the same order.
  const [keys] = useState(() => new Map<string, string>());

  const qtyOf = (r: ReorderRow) => edited[r.itemId ?? ""] ?? r.suggestedQty ?? "";
  const chosen = rows.filter((r) => picked[r.itemId ?? ""] && orderable(r, qtyOf(r)));
  const suppliers = [...new Set(chosen.map((r) => r.supplierId))];

  const order = async () => {
    setMessage(null);
    setBusy(true);
    let made = 0;
    try {
      for (const supplierId of suppliers) {
        const lines = chosen.filter((r) => r.supplierId === supplierId);
        const body = { supplierId: supplierId ?? "", branchId, lines: lines.map((r) => ({ itemId: r.itemId ?? "", qty: qtyOf(r), rate: r.rate ?? "" })) };
        const signature = JSON.stringify(body);
        const key = keys.get(signature) ?? crypto.randomUUID();
        keys.set(signature, key);
        const created = await createOrder.mutateAsync({ body, idempotencyKey: key });
        made += 1;
        for (const r of lines.filter((l) => l.shortBookId)) {
          await closeEntry.mutateAsync({ id: r.shortBookId ?? "", version: r.shortBookVersion ?? 0, outcome: "ORDERED", purchaseOrderId: created.id });
        }
        setPicked((p) => ({ ...p, ...Object.fromEntries(lines.map((r) => [r.itemId, false])) }));
      }
      setMessage({ tone: "info", text: `${made} draft purchase order${made === 1 ? "" : "s"} made. Check and issue ${made === 1 ? "it" : "them"} from Purchase orders.` });
    } catch (e) {
      setMessage({ tone: "critical", text: `${made > 0 ? `${made} order${made === 1 ? " was" : "s were"} made before this. ` : ""}${orderErrorMessage(e, "Couldn't make the order.")}` });
    } finally {
      setBusy(false);
    }
  };

  if (rows.length === 0) {
    return <EmptyState title="Nothing needs ordering in this branch." />;
  }
  return (
    <div className="flex flex-col gap-3">
      {message && (
        <Callout tone={message.tone} action={message.tone === "info" ? <Link href={ORDERS_HREF} className="text-[13px] underline underline-offset-2">Open purchase orders</Link> : undefined}>
          <span data-testid="reorder-message">{message.text}</span>
        </Callout>
      )}
      {saveLevel.isError && <Callout tone="critical">{problemMessage(saveLevel.error, "Couldn't save the level.")}</Callout>}
      <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
        {rows.map((r) => {
          const id = r.itemId ?? "";
          const qty = qtyOf(r);
          const canPick = canOrder && orderable(r, qty);
          return (
            <li key={id} className="flex flex-wrap items-start gap-x-4 gap-y-2 px-4 py-3" data-testid="reorder-row">
              <Checkbox className="mt-1" aria-label={`Order ${r.itemName}`} checked={Boolean(picked[id]) && canPick} disabled={!canPick || busy} onChange={(e) => setPicked((p) => ({ ...p, [id]: e.target.checked }))} />
              <span className="min-w-0 flex-1 basis-56">
                <span className="block break-words text-[13.5px] font-medium text-ink">
                  {r.itemName} {r.itemCode && <span className="font-mono text-[12px] font-normal text-ink-4">{r.itemCode}</span>}
                </span>
                <span className="mt-1 flex flex-wrap gap-1">
                  {(r.reasons ?? []).map((x) => (
                    <Badge key={x} tint={x === "SHORT_BOOK" ? "blue" : "amber"}>{REASONS[x] ?? x}</Badge>
                  ))}
                </span>
                <span className="mt-1 block text-[12.5px] text-ink-3">
                  {`In stock ${r.onHand} · on order ${r.onOrder} · sells ${r.avgDailySale} a day`}
                  {r.minQty != null && ` · min ${r.minQty}`}
                  {r.maxQty != null && ` · max ${r.maxQty}`}
                </span>
                <span className="block text-[12.5px] text-ink-3">
                  {r.supplierName ? `${r.supplierName}${r.rate ? ` · ${formatMoney(r.rate)}` : " · no rate yet"}` : "No supplier yet: buy it once or add an agreed rate."}
                </span>
                {r.minQty == null && r.computedMin != null && r.computedMax != null && permissions.has("inventory.reorder.manage") && (
                  <Button type="button" variant="ghost" size="sm" className="mt-1" loading={saveLevel.isPending && saveLevel.variables?.itemId === id} onClick={() => saveLevel.mutate({ itemId: id, body: { branchId, minQty: r.computedMin ?? "", maxQty: r.computedMax ?? "" } })}>
                    {`Set min ${r.computedMin}, max ${r.computedMax}`}
                  </Button>
                )}
              </span>
              <Field label="Order qty" className="w-28" error={qty !== "" && !QTY.test(qty) ? "Up to 3 decimals." : undefined}>
                <Input inputMode="decimal" className="font-mono" value={qty} disabled={!canOrder || busy} data-testid="reorder-qty" onChange={(e) => setEdited((q) => ({ ...q, [id]: e.target.value }))} />
              </Field>
            </li>
          );
        })}
      </ul>
      {canOrder && (
        <Button className="self-start" disabled={chosen.length === 0} loading={busy} onClick={() => void order()} data-testid="reorder-order">
          {chosen.length === 0 ? "Choose medicines to order" : `Make ${suppliers.length} purchase order${suppliers.length === 1 ? "" : "s"} for ${chosen.length}`}
        </Button>
      )}
    </div>
  );
}

/**
 * Reorder management (/inventory/reorder, PUR-11, MKT-01, PUR-17): what to order in a branch and the short book. The
 * figures come from the API; ordering makes one draft purchase order per supplier. Sales forecasting (RPT-12) is not built.
 */
export function ReorderScreen() {
  const permissions = usePermissions();
  const allowed = permissions.isError || permissions.has(PERMISSION);
  const [branch, setBranch] = useState<string>();
  const [tab, setTab] = useState("suggestions");
  const data = useReorderSuggestions(branch, !permissions.isPending && allowed);
  const header = <PageHeader eyebrow="Inventory" title="Reorder management" description="What is running low, what to order and from whom." className="mb-0" />;

  if ((!permissions.isPending && !allowed) || (data.isError && isApiError(data.error) && data.error.status === 403)) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see reorder management. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (data.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void data.refetch()}>Try again</Button>}>
          {problemMessage(data.error, "Couldn't load the suggestions.")}
        </Callout>
      </div>
    );
  }
  if (!data.data) {
    return (
      <div className="flex flex-col gap-4" aria-busy="true" aria-label="Loading">
        {header}
        <Skeleton className="h-10" />
        <Skeleton className="h-48" />
      </div>
    );
  }

  const d = data.data;
  const branches = d.branches ?? [];
  const branchId = d.branchId ?? "";
  const canManage = d.canManage ?? false;
  return (
    <div className="flex flex-col gap-4" data-testid="reorder">
      {header}
      {!branchId ? (
        <Callout tone="warning">Add a branch first, or ask for access to one.</Callout>
      ) : (
        <>
          {branches.length > 1 && (
            <Field label="Branch" className="max-w-xs">
              <Select value={branchId} onValueChange={setBranch} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />
            </Field>
          )}
          <Callout tone="info">{`Sales of the last ${d.velocityDays} days, ${d.leadTimeDays} days for delivery and ${d.coverDays} days of stock after it (change these in Settings). Draft orders count as on order.`}</Callout>
          <Tabs value={tab} onValueChange={setTab}>
            <TabsList aria-label="Reorder">
              <TabsTrigger value="suggestions">Suggestions</TabsTrigger>
              <TabsTrigger value="short-book">Short book</TabsTrigger>
            </TabsList>
            <TabsContent value="suggestions">
              <Suggestions key={branchId} branchId={branchId} rows={d.rows ?? []} canOrder={canManage && permissions.has("purchase.order.manage")} />
            </TabsContent>
            <TabsContent value="short-book">
              <ShortBookPanel key={branchId} branchId={branchId} canManage={canManage} />
            </TabsContent>
          </Tabs>
        </>
      )}
    </div>
  );
}
