"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useState } from "react";
import type { PendingOrderLine } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, DataList, Pagination, ReportPage, SearchInput, Skeleton, formatDate, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useSuppliers } from "@/features/party/queries";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useGrnOptions } from "../grnQueries";
import { showQty } from "../grnUtils";
import { PENDING_PAGE_SIZE, PENDING_SUPPLIER_SIZE, usePendingOrderLines } from "../mergeQueries";
import { groupByOrder, receiveOrdersHref, type PendingOrder } from "../mergeUtils";
import { GrnPicker } from "./GrnPicker";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";

/**
 * Merge purchase orders (/purchase/orders/merge, PUR-19). Without a supplier it is the pending-lines report: everything
 * still to come on issued orders, by supplier and medicine. Choose a supplier, tick the orders that arrived together and
 * receive them in one goods received note. Reading needs purchase.order.view; receiving needs purchase.grn.manage.
 * Keyboard: "/" focuses the search, orders are ticked with Space.
 */
export function MergeOrdersScreen() {
  const permissions = usePermissions();
  const eyebrow = useDocEyebrow("Purchase");
  const canView = permissions.has("purchase.order.view");
  const canReceive = permissions.has("purchase.grn.manage");
  const denied = !permissions.isPending && !permissions.isError && !canView;

  const [supplier, setSupplier] = useState<{ id: string; name: string } | null>(null);
  const [supplierText, setSupplierText] = useState("");
  const supplierQ = searchTerm(useDebouncedValue(supplierText));
  const supplierHits = useSuppliers({ q: supplierQ, active: true }, 0);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const [chosen, setChosen] = useState<string[]>([]);
  const size = supplier ? PENDING_SUPPLIER_SIZE : PENDING_PAGE_SIZE;
  const lines = usePendingOrderLines({ supplierId: supplier?.id, q }, page, size, canView);
  const grnOptions = useGrnOptions(canReceive);

  const header = {
    eyebrow,
    title: "Merge purchase orders",
    
  };

  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see purchase orders. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const pick = (id: string | null, name = "") => {
    setSupplier(id ? { id, name } : null);
    setSupplierText("");
    setChosen([]);
    setPage(0);
  };

  const rows = lines.data?.items ?? [];
  const orders = groupByOrder(rows);
  // One note belongs to one branch: after the first tick, orders of other branches can't be added.
  const branchId = orders.find((o) => chosen.includes(o.orderId))?.branchId;
  const maxOrders = grnOptions.data?.maxOrders;
  const full = maxOrders !== undefined && chosen.length >= maxOrders;

  const filters = (
    <div className="flex flex-col gap-3">
      {supplier ? (
        <div className="flex flex-wrap items-center gap-3 text-[13.5px] text-ink">
          <span>
            Supplier: <span className="font-medium" data-testid="merge-supplier-name">{supplier.name}</span>
          </span>
          <Button variant="outline" size="sm" onClick={() => pick(null)} data-testid="merge-supplier-clear">
            All suppliers
          </Button>
        </div>
      ) : (
        <div className="sm:max-w-[420px]">
          <GrnPicker
            label="Supplier"
            hint="Choose one to tick its orders and receive them together."
            placeholder="Search a supplier"
            testId="merge-supplier-picker"
            text={supplierText}
            onTextChange={setSupplierText}
            hits={supplierHits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code }))}
            searching={supplierHits.isFetching}
            active
            error={supplierHits.isError ? problemMessage(supplierHits.error, "Couldn't search the suppliers.") : null}
            emptyText="No active supplier matches." emptyAdd="supplier"
            onPick={(id) => pick(id, supplierHits.data?.items?.find((s) => s.id === id)?.name)}
          />
        </div>
      )}
      <SearchInput
        value={search}
        onChange={(v) => {
          setSearch(v);
          setPage(0);
        }}
        placeholder="Medicine or order number"
        label="Search pending lines"
        data-testid="merge-search"
      />
    </div>
  );

  const body = lines.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void lines.refetch()}>
          Try again
        </Button>
      }
    >
      {problemMessage(lines.error, "Couldn't load the pending order lines.")}
    </Callout>
  ) : lines.isPending ? (
    <Skeleton className="h-48" />
  ) : !supplier || rows.length === 0 ? (
    <DataList
      items={rows}
      getKey={(l) => l.orderLineId ?? ""}
      columns={COLUMNS}
      stacked={stacked}
      emptyTitle={q ? "No pending line matches." : "Nothing is pending. Issued orders with goods still to come show here."}
      data-testid="merge-report"
    />
  ) : (
    <div className="flex flex-col gap-3" data-testid="merge-orders">
      {orders.map((o) => {
        const ticked = chosen.includes(o.orderId);
        const otherBranch = branchId !== undefined && o.branchId !== branchId;
        return (
          <OrderCard
            key={o.orderId}
            order={o}
            ticked={ticked}
            selectable={canReceive}
            disabled={!ticked && (otherBranch || full)}
            note={otherBranch ? "Another branch: receive it in its own note." : undefined}
            onToggle={() => setChosen((c) => (ticked ? c.filter((id) => id !== o.orderId) : [...c, o.orderId]))}
          />
        );
      })}
    </div>
  );

  return (
    <ReportPage
      {...header}
      filters={filters}
      footer={
        <div className="flex flex-col gap-3">
          <Pagination page={page} size={size} totalItems={lines.data?.totalItems ?? 0} totalPages={lines.data?.totalPages ?? 0} onPageChange={setPage} busy={lines.isFetching} noun="lines" />
          <p className="text-[12.5px] text-ink-3">
            Pending = ordered less what goods received notes recorded (damaged and free goods don&rsquo;t count). Stock is added when the purchase invoice made from the note is posted.
          </p>
        </div>
      }
    >
      {supplier && canReceive && rows.length > 0 && (
        <Card className="flex flex-wrap items-center justify-between gap-3">
          <p className="text-[13.5px] text-ink" role="status" data-testid="merge-chosen">
            {chosen.length === 0 ? "Tick the orders that arrived." : `${chosen.length} ${chosen.length === 1 ? "order" : "orders"} chosen.`}
          </p>
          <ReceiveButton ids={chosen} />
        </Card>
      )}
      {body}
    </ReportPage>
  );
}

function ReceiveButton({ ids }: { ids: string[] }) {
  const router = useRouter();
  return (
    <Button onClick={() => router.push(receiveOrdersHref(ids))} disabled={ids.length === 0} data-testid="merge-receive">
      Receive in one note
    </Button>
  );
}

function OrderCard({ order, ticked, selectable, disabled, note, onToggle }: { order: PendingOrder; ticked: boolean; selectable: boolean; disabled: boolean; note?: string; onToggle: () => void }) {
  return (
    <Card className="flex flex-col gap-2" data-testid="merge-order">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <label className="flex min-h-8 cursor-pointer items-center gap-2 text-[13.5px] font-medium text-ink pointer-coarse:min-h-10">
          {selectable && <Checkbox checked={ticked} disabled={disabled} onChange={onToggle} aria-label={`Receive order ${order.orderNo}`} />}
          <span className="font-mono">{order.orderNo}</span>
        </label>
        <span className="text-[12.5px] text-ink-3">
          {formatDate(order.orderDate)} · {order.branchName} ·{" "}
          <Link href={`/purchase/orders/detail/?id=${order.orderId}`} className="underline hover:text-ink">
            View order
          </Link>
        </span>
      </div>
      {note && <p className="text-[12.5px] text-ink-3">{note}</p>}
      <ul className="flex flex-col divide-y divide-line border-t border-line">
        {order.lines.map((l) => (
          <li key={l.orderLineId} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-0.5 py-2 text-[13.5px]">
            <span className="min-w-0 break-words text-ink">{l.itemName}</span>
            <span className="ml-auto font-mono tabular-nums text-ink-2">
              {showQty(l.pendingQty)} pending of {showQty(l.orderedQty)}
            </span>
          </li>
        ))}
      </ul>
    </Card>
  );
}

const quantity = (v: string | undefined) => <span className="font-mono tabular-nums">{showQty(v)}</span>;

const COLUMNS: DataColumn<PendingOrderLine>[] = [
  { id: "supplier", header: "Supplier", track: "minmax(0,1.4fr)", cell: (l) => <span className="truncate">{l.supplierName}</span> },
  { id: "medicine", header: "Medicine", track: "minmax(0,1.8fr)", cell: (l) => <span className="truncate font-medium text-ink">{l.itemName}</span> },
  { id: "order", header: "Order", track: "minmax(0,1.2fr)", cell: (l) => <span className="truncate font-mono">{l.orderNo}</span> },
  { id: "date", header: "Date", track: "110px", cell: (l) => formatDate(l.orderDate) },
  { id: "ordered", header: "Ordered", track: "80px", cell: (l) => quantity(l.orderedQty) },
  { id: "received", header: "Received", track: "80px", cell: (l) => quantity(l.receivedQty) },
  { id: "pending", header: "Pending", track: "80px", cell: (l) => quantity(l.pendingQty) },
];

const stacked = (l: PendingOrderLine) => (
  <span className="flex min-w-0 flex-col gap-0.5">
    <span className="break-words font-medium text-ink">{l.itemName}</span>
    <span className="text-[12.5px] text-ink-3">
      {l.supplierName} · {l.orderNo} · {formatDate(l.orderDate)}
    </span>
    <span className="text-[12.5px] text-ink-2">
      {showQty(l.pendingQty)} pending of {showQty(l.orderedQty)}
    </span>
  </span>
);
