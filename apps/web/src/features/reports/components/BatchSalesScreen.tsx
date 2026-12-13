"use client";

import { useEffect, useState } from "react";
import { isApiError, type BatchRecipientRow, type BatchSalesRow } from "@meno/api-client";
import { Button, Callout, DataTable, DatePicker, Field, FilterBar, Icon, Input, Pagination, ReportPage, Sheet, formatDate, type TableColumn } from "@meno/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ExportButton } from "./ExportButton";
import { isHistoryFilterProblem } from "../purchaseHistoryUtils";
import { BATCH_SALES_PAGE_SIZE, useBatchRecipients, useBatchSales } from "../queries";

const PERMISSION = "reporting.batch.view";

type Picked = { itemId: string; batchNo: string; itemName: string };

const RECIPIENT_COLUMNS: TableColumn<BatchRecipientRow>[] = [
  { key: "date", header: "Date", cell: (r) => formatDate(r.docDate) },
  { key: "no", header: "Bill", cell: (r) => <span className="font-mono">{r.docNo}</span> },
  { key: "customer", header: "Received by", cell: (r) => r.customerName ?? <span className="text-ink-3">Walk-in (no name)</span> },
  { key: "branch", header: "Shop", cell: (r) => r.branchName },
  { key: "qty", header: "Qty", numeric: true, cell: (r) => r.qty },
  { key: "free", header: "Free", numeric: true, cell: (r) => r.freeQty },
];

/** The recall question: who received this batch? One row per bill line, newest first. */
function Recipients({ batch, from, to }: { batch: Picked; from: string; to: string }) {
  const [page, setPage] = useState(0);
  const query = useBatchRecipients(batch, { from: from || undefined, to: to || undefined }, page);
  return (
    <div className="flex flex-col gap-4" data-testid="batch-recipients">
      <div>
        <ExportButton permission="reporting.batch.export" label="Download recall list" request={{ path: "/api/v1/reports/sales/export/batches/recipients", query: { itemId: batch.itemId, batchNo: batch.batchNo, from: from || undefined, to: to || undefined }, fallbackName: "batch-recipients.csv" }} data-testid="batch-recipients-export" />
      </div>
      {query.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()}>Try again</Button>}>
          {problemMessage(query.error, "Couldn't load who received this batch.")}
        </Callout>
      ) : (
        <DataTable label="Who received this batch" rows={query.data?.items ?? []} getKey={(r) => `${r.invoiceId}-${r.qty}-${r.freeQty}`} columns={RECIPIENT_COLUMNS} loading={query.isPending} emptyTitle="No posted bill carries this batch." />
      )}
      <Pagination page={page} size={BATCH_SALES_PAGE_SIZE} totalItems={query.data?.totalItems ?? 0} totalPages={query.data?.totalPages ?? 0} onPageChange={setPage} busy={query.isFetching} noun="bills" />
    </div>
  );
}

/**
 * Batch-wise sales (/reports/sales/batches, RPT-14): what sold from each batch of each medicine, and, for a recall,
 * who received it. Posted bills only. Search matches the batch number, medicine name or code (2+ letters).
 * Read-only; needs reporting.batch.view and the API checks every call. Nothing writes sales invoices yet, so for now it is empty.
 */
export function BatchSalesScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [picked, setPicked] = useState<Picked | null>(null);
  const rangeBad = Boolean(from && to && from > to);
  const query = useBatchSales(rangeBad ? {} : { q, from: from || undefined, to: to || undefined }, page, !rangeBad);
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has(PERMISSION)) || (query.isError && isApiError(query.error) && query.error.status === 403);

  useEffect(() => setPage(0), [q, from, to]);

  const header = { eyebrow: "Reports", title: "Batch-wise sales" } as const;
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see batch sales. Ask the business owner if you need them.</Callout>
      </ReportPage>
    );
  }

  const columns: TableColumn<BatchSalesRow>[] = [
    { key: "item", header: "Medicine", cell: (r) => <span>{r.itemName}{r.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{r.itemCode}</span>}</span> },
    { key: "batch", header: "Batch", cell: (r) => <span className="font-mono">{r.batchNo}</span> },
    { key: "expiry", header: "Expiry", cell: (r) => (r.expiryDate ? formatDate(r.expiryDate) : "") },
    { key: "qty", header: "Qty sold", numeric: true, cell: (r) => r.qty },
    { key: "free", header: "Free", numeric: true, cell: (r) => r.freeQty },
    { key: "bills", header: "Bills", numeric: true, cell: (r) => r.invoiceCount },
    { key: "last", header: "Last sold", cell: (r) => (r.lastSoldOn ? formatDate(r.lastSoldOn) : "") },
    {
      key: "who",
      header: "",
      cell: (r) => (
        <Button variant="outline" size="sm" onClick={() => setPicked({ itemId: r.itemId ?? "", batchNo: r.batchNo ?? "", itemName: r.itemName ?? "" })} aria-label={`Who received ${r.itemName} batch ${r.batchNo}`} data-testid="batch-who">
          Who received it
        </Button>
      ),
    },
  ];

  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const filtered = Boolean(q || from || to);
  const failed = query.isError && !rangeBad;
  const filters = (
    <div className="flex flex-col gap-3">
      <div className="flex flex-col gap-1.5">
        <div className="relative flex items-center sm:w-[380px]">
          <Icon name="search" className="pointer-events-none absolute left-3 text-ink-3" />
          <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} onKeyDown={(e) => e.key === "Escape" && setSearch("")} placeholder="Search batch number or medicine" aria-label="Search batches" className="pr-3 pl-9" data-testid="batch-search" />
        </div>
        {tooShort && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      </div>
      <FilterBar
        onClear={() => {
          setSearch("");
          setFrom("");
          setTo("");
        }}
        canClear={filtered || Boolean(search)}
        data-testid="batch-filters"
      >
        <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}>
          <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
        </Field>
        <Field label="To">
          <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
        </Field>
      </FilterBar>
    </div>
  );

  const body = failed ? (
    <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void query.refetch()} data-testid="batch-retry">Try again</Button>}>
      {isApiError(query.error) && isHistoryFilterProblem(query.error.code) ? problemMessage(query.error) : problemMessage(query.error, "Couldn't load the batch sales.")}
    </Callout>
  ) : (
    <DataTable
      label="Sales by batch"
      rows={rangeBad ? [] : (query.data?.items ?? [])}
      getKey={(r) => `${r.itemId}-${(r.batchNo ?? "").toLowerCase()}`}
      columns={columns}
      loading={!rangeBad && query.isPending}
      emptyTitle={filtered ? "No batches match." : "No batch has been sold yet. Billing is not built yet."}
      data-testid="batch-sales"
    />
  );

  return (
    <>
      <ReportPage
        {...header}
        description="What sold from each batch, and who received it if a batch is recalled. Cancelled bills are not counted."
        actions={<ExportButton permission="reporting.batch.export" disabled={rangeBad} request={{ path: "/api/v1/reports/sales/export/batches", query: { q, from: from || undefined, to: to || undefined }, fallbackName: "sales-batches.csv" }} data-testid="batch-sales-export" />}
        filters={filters}
        footer={<Pagination page={page} size={BATCH_SALES_PAGE_SIZE} totalItems={rangeBad ? 0 : (query.data?.totalItems ?? 0)} totalPages={rangeBad ? 0 : (query.data?.totalPages ?? 0)} onPageChange={setPage} busy={query.isFetching} noun="batches" />}
      >
        {body}
      </ReportPage>
      <Sheet open={picked !== null} onOpenChange={(open) => !open && setPicked(null)} title={picked ? `${picked.itemName}, batch ${picked.batchNo}` : "Batch"} description="Everyone who received this batch on a posted bill, newest first.">
        {picked && <Recipients key={`${picked.itemId}-${picked.batchNo}`} batch={picked} from={from} to={to} />}
      </Sheet>
    </>
  );
}
