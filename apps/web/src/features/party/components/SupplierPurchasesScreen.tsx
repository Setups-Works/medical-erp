"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { isApiError, type PurchaseInvoiceRow, type PurchaseItemRow } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, Segmented, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { PURCHASE_PAGE_SIZE, useSupplierPurchaseItems, useSupplierPurchases, type PurchaseFilter } from "../queries";
import { supplierHref } from "../utils";

const LIST = "/masters/suppliers/";

type View = "INVOICES" | "ITEMS";
const VIEW_OPTIONS = [
  { value: "INVOICES", label: "Invoices" },
  { value: "ITEMS", label: "Items" },
] as const;

type StatusFilter = "ALL" | "POSTED" | "REVERSED";
const STATUS_OPTIONS = [
  { value: "ALL", label: "All" },
  { value: "POSTED", label: "Posted" },
  { value: "REVERSED", label: "Reversed" },
] as const;

const INVOICE_COLUMNS: TableColumn<PurchaseInvoiceRow>[] = [
  { key: "docDate", header: "Date", numeric: true, cell: (r) => formatDate(r.docDate) },
  { key: "docNo", header: "Our no.", cell: (r) => <span className="font-mono">{r.docNo}</span> },
  { key: "supplierInvoiceNo", header: "Supplier invoice", cell: (r) => <span className="font-mono">{r.supplierInvoiceNo}</span> },
  { key: "branch", header: "Branch", cell: (r) => r.branchName },
  { key: "status", header: "Status", cell: (r) => (r.status === "REVERSED" ? <Badge tint="amber">Reversed</Badge> : <Badge tint="green">Posted</Badge>) },
  { key: "lines", header: "Lines", numeric: true, cell: (r) => r.lineCount },
  { key: "taxable", header: "Taxable", numeric: true, cell: (r) => formatMoney(r.taxable) },
  { key: "tax", header: "GST", numeric: true, cell: (r) => formatMoney(r.tax) },
  { key: "grand", header: "Total", numeric: true, cell: (r) => formatMoney(r.grandTotal) },
];

const ITEM_COLUMNS: TableColumn<PurchaseItemRow>[] = [
  { key: "item", header: "Medicine", cell: (r) => <span>{r.itemName}{r.itemCode && <span className="ml-2 font-mono text-[12px] text-ink-3">{r.itemCode}</span>}</span> },
  { key: "qty", header: "Qty", numeric: true, cell: (r) => r.qty },
  { key: "free", header: "Free", numeric: true, cell: (r) => r.freeQty },
  { key: "invoices", header: "Invoices", numeric: true, cell: (r) => r.invoiceCount },
  { key: "last", header: "Last bought", numeric: true, cell: (r) => formatDate(r.lastPurchaseDate) },
  { key: "taxable", header: "Taxable", numeric: true, cell: (r) => formatMoney(r.taxable) },
  { key: "tax", header: "GST", numeric: true, cell: (r) => formatMoney(r.tax) },
  { key: "total", header: "Total", numeric: true, cell: (r) => formatMoney(r.total) },
];

/**
 * Supplier transactions (/masters/suppliers/[id]/purchases, RPT-03): the purchase register of one supplier, by invoice
 * and item by item, with a date range and a status filter. Served at /masters/suppliers/purchases?id= because the static
 * export can't pre-render ids (ADR-0003). Totals count posted invoices only; reversed ones are listed but not counted;
 * drafts never show. Read-only. Needs reporting.purchase.view; the API checks every call. Esc goes back to the supplier.
 */
export function SupplierPurchasesScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const [view, setView] = useState<View>("INVOICES");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [status, setStatus] = useState<StatusFilter>("ALL");
  const [page, setPage] = useState(0);
  const range = { from: from || undefined, to: to || undefined };
  const filter: PurchaseFilter = { ...range, status: status === "ALL" ? undefined : status };
  const rangeBad = Boolean(from && to && from > to);
  const invoices = useSupplierPurchases(id, rangeBad ? {} : filter, page);
  const items = useSupplierPurchaseItems(id, rangeBad ? {} : range, page, view === "ITEMS");
  const active = view === "INVOICES" ? invoices : items;
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has("reporting.purchase.view")) || (active.isError && isApiError(active.error) && active.error.status === 403);

  useEffect(() => setPage(0), [view, from, to, status]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(id ? supplierHref(id) : LIST);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router, id]);

  const supplier = invoices.data?.supplier ?? items.data?.supplier;
  const eyebrow = (
    <>
      Masters /{" "}
      <Link href={LIST} className="hover:text-ink">
        Suppliers
      </Link>
      {id && (
        <>
          {" "}
          /{" "}
          <Link href={supplierHref(id)} className="hover:text-ink" data-testid="purchases-back">
            {supplier?.name ?? "Supplier"}
          </Link>
        </>
      )}
    </>
  );
  const title = supplier ? `Purchases from ${supplier.name}` : "Supplier purchases";

  if (denied) {
    return (
      <ReportPage eyebrow={eyebrow} title={title}>
        <Callout tone="warning">You don&rsquo;t have permission to see purchase history. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  if (!id) {
    return (
      <ReportPage eyebrow={eyebrow} title={title}>
        <Callout tone="warning">
          Pick a supplier from the <Link href={LIST} className="underline">list</Link> to see what you bought from them.
        </Callout>
      </ReportPage>
    );
  }
  const error = invoices.isError ? invoices.error : items.isError ? items.error : null;
  if (error && isApiError(error) && (error.status === 404 || error.status === 400) && !rangeBad && !isRangeProblem(error)) {
    return (
      <div data-testid="supplier-not-found">
        <ReportPage eyebrow={eyebrow} title={title}>
          <Callout
            tone="critical"
            action={
              <Link href={LIST} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10">
                Back to suppliers
              </Link>
            }
          >
            This supplier doesn&rsquo;t exist. It may have been removed, or the link is wrong.
          </Callout>
        </ReportPage>
      </div>
    );
  }

  const summary = invoices.data?.summary;
  const figures = summary
    ? [
        { label: "Posted invoices", value: String(summary.invoiceCount ?? 0) },
        { label: "Taxable value", value: formatMoney(summary.taxable) },
        { label: "GST", value: formatMoney(summary.tax) },
        { label: "Total purchased", value: formatMoney(summary.grandTotal), hint: "Reversed invoices not counted" },
      ]
    : undefined;
  const clear = () => {
    setFrom("");
    setTo("");
    setStatus("ALL");
  };

  const filters = (
    <div className="flex flex-col gap-3">
      <Segmented aria-label="View" value={view} onValueChange={(v) => setView(v as View)} options={VIEW_OPTIONS} />
      <FilterBar onClear={clear} canClear={Boolean(from || to || status !== "ALL")} data-testid="purchase-filters">
        <Field label="From" error={rangeBad ? "From must be on or before To." : undefined}>
          <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
        </Field>
        <Field label="To">
          <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
        </Field>
        {view === "INVOICES" && (
          <Field label="Status">
            <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as StatusFilter)} options={STATUS_OPTIONS} />
          </Field>
        )}
      </FilterBar>
    </div>
  );

  const failed = active.isError && !rangeBad;
  const body = failed ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void active.refetch()}>
          Try again
        </Button>
      }
    >
      {problemMessage(active.error, "Couldn't load the purchases.")}
    </Callout>
  ) : view === "INVOICES" ? (
    <DataTable
      label="Purchase invoices"
      rows={rangeBad ? [] : (invoices.data?.items ?? [])}
      getKey={(r) => r.id ?? r.docNo ?? ""}
      columns={INVOICE_COLUMNS}
      loading={!rangeBad && invoices.isPending}
      emptyTitle={from || to || status !== "ALL" ? "No purchases match." : "No purchases from this supplier yet."}
      data-testid="purchase-invoices"
    />
  ) : (
    <DataTable
      label="Items bought"
      rows={rangeBad ? [] : (items.data?.items ?? [])}
      getKey={(r) => r.itemId ?? r.itemName ?? ""}
      columns={ITEM_COLUMNS}
      loading={!rangeBad && items.isPending}
      emptyTitle={from || to ? "No purchases match." : "Nothing bought from this supplier yet."}
      data-testid="purchase-items"
    />
  );

  return (
    <ReportPage
      eyebrow={eyebrow}
      title={title}
      description="Everything you bought from this supplier: by invoice, or item by item."
      filters={filters}
      figures={view === "INVOICES" ? figures : undefined}
      footer={<Pagination page={page} size={PURCHASE_PAGE_SIZE} totalItems={rangeBad ? 0 : (active.data?.totalItems ?? 0)} totalPages={rangeBad ? 0 : (active.data?.totalPages ?? 0)} onPageChange={setPage} busy={active.isFetching} noun={view === "INVOICES" ? "invoices" : "items"} />}
    >
      {body}
    </ReportPage>
  );
}

/** A bad date range is a 400 about the dates, not a missing supplier. */
function isRangeProblem(error: unknown): boolean {
  return isApiError(error) && (error.code === "REPORTING_RANGE_INVALID" || error.code === "REPORTING_STATUS_INVALID");
}
