"use client";

import Link from "next/link";
import { useState } from "react";
import type { PendingOrderLine } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Pagination, ReportPage, SearchInput, Skeleton, formatDate, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { showQty } from "../grnUtils";
import { PENDING_PAGE_SIZE, usePendingOrderLines } from "../mergeQueries";
import { isLate, receiveOrdersHref } from "../mergeUtils";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";

/**
 * Pending purchases (/purchase/pending, PUR-13): every line still to come on issued orders, with late ones marked and a
 * way to receive it. Reading needs purchase.order.view; receiving needs purchase.grn.manage. "/" focuses the search.
 */
export function PendingPurchasesScreen() {
  const permissions = usePermissions();
  const eyebrow = useDocEyebrow("Purchase");
  const canView = permissions.has("purchase.order.view");
  const canReceive = permissions.has("purchase.grn.manage");
  const denied = !permissions.isPending && !permissions.isError && !canView;
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const lines = usePendingOrderLines({ q }, page, PENDING_PAGE_SIZE, canView);
  const rows = lines.data?.items ?? [];

  const header = {
    eyebrow,
    title: "Pending purchases",
    
  };

  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see purchase orders. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const receive = (l: PendingOrderLine) =>
    canReceive && l.orderId ? (
      <Link href={receiveOrdersHref([l.orderId])} className="text-[12.5px] underline hover:text-ink" aria-label={`Receive order ${l.orderNo}`} data-testid="pending-receive">
        Receive
      </Link>
    ) : null;

  const expected = (l: PendingOrderLine) =>
    !l.expectedDate ? (
      <span className="text-ink-4">Not set</span>
    ) : (
      <span className="inline-flex items-center gap-1.5">
        {formatDate(l.expectedDate)}
        {isLate(l.expectedDate) && <Badge tint="amber">Late</Badge>}
      </span>
    );

  const columns: DataColumn<PendingOrderLine>[] = [
    { id: "supplier", header: "Supplier", track: "minmax(0,1.4fr)", cell: (l) => <span className="truncate">{l.supplierName}</span> },
    { id: "medicine", header: "Medicine", track: "minmax(0,1.8fr)", cell: (l) => <span className="truncate font-medium text-ink">{l.itemName}</span> },
    {
      id: "order",
      header: "Order",
      track: "minmax(0,1.2fr)",
      cell: (l) => (
        <Link href={`/purchase/orders/detail/?id=${l.orderId}`} className="truncate font-mono underline hover:text-ink">
          {l.orderNo}
        </Link>
      ),
    },
    { id: "expected", header: "Expected by", track: "170px", cell: expected },
    { id: "pending", header: "Pending", track: "130px", cell: (l) => <span className="font-mono tabular-nums">{`${showQty(l.pendingQty)} of ${showQty(l.orderedQty)}`}</span> },
    { id: "receive", header: <span className="sr-only">Actions</span>, track: "80px", cell: receive },
  ];

  const stacked = (l: PendingOrderLine) => (
    <span className="flex min-w-0 flex-col gap-0.5">
      <span className="break-words font-medium text-ink">{l.itemName}</span>
      <span className="text-[12.5px] text-ink-3">
        {l.supplierName} · {l.orderNo}
      </span>
      <span className="flex flex-wrap items-center gap-2 text-[12.5px] text-ink-2">
        {showQty(l.pendingQty)} pending of {showQty(l.orderedQty)}
        {l.expectedDate && expected(l)}
        {receive(l)}
      </span>
    </span>
  );

  return (
    <ReportPage
      {...header}
      filters={
        <SearchInput
          value={search}
          onChange={(v) => {
            setSearch(v);
            setPage(0);
          }}
          placeholder="Medicine or order number"
          label="Search pending lines"
          data-testid="pending-search"
        />
      }
      footer={
        <div className="flex flex-col gap-3">
          <Pagination page={page} size={PENDING_PAGE_SIZE} totalItems={lines.data?.totalItems ?? 0} totalPages={lines.data?.totalPages ?? 0} onPageChange={setPage} busy={lines.isFetching} noun="lines" />
          <p className="text-[12.5px] text-ink-3">
            Pending = ordered less what goods received notes recorded (damaged and free goods don&rsquo;t count). To receive several orders of one supplier together, use{" "}
            <Link href="/purchase/orders/merge/" className="underline hover:text-ink">
              Merge orders
            </Link>
            .
          </p>
        </div>
      }
    >
      <div data-testid="pending-purchases">
        {lines.isError ? (
          <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void lines.refetch()}>Try again</Button>}>
            {problemMessage(lines.error, "Couldn't load the pending order lines.")}
          </Callout>
        ) : lines.isPending ? (
          <Skeleton className="h-48" />
        ) : (
          <DataList
            items={rows}
            getKey={(l) => l.orderLineId ?? ""}
            columns={columns}
            stacked={stacked}
            emptyTitle={q ? "No pending line matches." : "Nothing is pending. Issued orders with goods still to come show here."}
            data-testid="pending-list"
          />
        )}
      </div>
    </ReportPage>
  );
}
