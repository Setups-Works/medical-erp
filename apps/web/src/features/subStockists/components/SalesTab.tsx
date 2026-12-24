"use client";

import { useState } from "react";
import type { SubStockist, SubStockistSale } from "@marunthagam/api-client";
import { Badge, Button, DataList, Pagination, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { SUB_PAGE_SIZE, useCancelSale, useSubSales } from "../queries";
import { CancelDialog } from "./CancelDialog";
import { LoadError } from "./LoadError";
import { SaleDialog } from "./SaleDialog";

const lines = (s: SubStockistSale) => (s.lines ?? []).map((l) => `${l.itemName} × ${l.qty}`).join(", ");
const cancelled = (s: SubStockistSale) => s.status === "CANCELLED";

const COLUMNS: DataColumn<SubStockistSale>[] = [
  { id: "date", header: "Date", track: "minmax(0,0.9fr)", cell: (s) => <span className="tabular-nums text-ink-2">{formatDate(s.docDate)}</span> },
  { id: "to", header: "Sold to", track: "minmax(0,1.2fr)", cell: (s) => <span className="block truncate text-[13.5px] font-medium text-ink">{s.soldTo}</span> },
  { id: "lines", header: "Medicines", track: "minmax(0,2fr)", cell: (s) => <span className="block truncate text-ink-2">{lines(s)}</span> },
  { id: "total", header: "Value", track: "minmax(0,0.9fr)", cell: (s) => <span className="tabular-nums text-ink">{formatMoney(s.total)}</span> },
  { id: "status", header: "Status", track: "100px", cell: (s) => <Badge tint={cancelled(s) ? "slate" : "green"}>{cancelled(s) ? "Cancelled" : "Recorded"}</Badge> },
];

/** The sales they reported. Choose a recorded one to cancel it. */
export function SalesTab({ subStockist, canManage }: { subStockist: SubStockist; canManage: boolean }) {
  const id = subStockist.id ?? "";
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [target, setTarget] = useState<SubStockistSale | null>(null);
  const sales = useSubSales(id, page);
  const cancel = useCancelSale(id);
  if (sales.isError) return <LoadError error={sales.error} what="their sales" onRetry={() => void sales.refetch()} />;
  return (
    <div className="flex flex-col gap-3">
      {canManage && subStockist.active && (
        <Button className="self-start" onClick={() => setAdding(true)} data-testid="substockist-sale-add">
          Record a sale
        </Button>
      )}
      <DataList
        items={sales.data?.items ?? []}
        getKey={(s) => s.id ?? ""}
        columns={COLUMNS}
        stacked={(s) => (
          <>
            <span className="truncate text-[13.5px] font-medium text-ink">{s.soldTo}</span>
            <span className="text-[12px] tabular-nums text-ink-3">
              {formatDate(s.docDate)} · {formatMoney(s.total)}
              {cancelled(s) ? " · Cancelled" : ""}
            </span>
            <span className="text-[12px] text-ink-3">{lines(s)}</span>
          </>
        )}
        onSelect={canManage ? (s) => !cancelled(s) && setTarget(s) : undefined}
        loading={sales.isPending}
        emptyTitle="No sale recorded yet."
        data-testid="substockist-sales"
      />
      <Pagination page={page} size={SUB_PAGE_SIZE} totalItems={sales.data?.totalItems ?? 0} totalPages={sales.data?.totalPages ?? 0} onPageChange={setPage} busy={sales.isFetching} noun="sales" />
      {adding && <SaleDialog subStockist={subStockist} onClose={() => setAdding(false)} />}
      {target && (
        <CancelDialog
          title={`Cancel the sale to ${target.soldTo}?`}
          pending={cancel.isPending}
          onClose={() => setTarget(null)}
          onConfirm={(reason) => cancel.mutateAsync({ saleId: target.id ?? "", version: target.version ?? 0, reason })}
        />
      )}
    </div>
  );
}
