"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import type { SupplierPaymentSummaryRow } from "@marunthagam/api-client";
import { Button, Callout, Card, DataList, DatePicker, Field, FilterBar, ListPage, Pagination, SearchInput, Segmented, formatCount, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { supplierPaymentFilter } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useSupplier, useSuppliers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { PAYMENT_PAGE_SIZE, useSupplierPayments, type PaymentStatusFilter } from "../queries";
import { NOT_BUILT_NOTE, PAYMENT_MANAGE, PAYMENT_VIEW, isSearchTooShort } from "../utils";
import { PaymentSheet } from "./PaymentSheet";
import { PaymentStatusBadge } from "./PaymentStatusBadge";
import { RecordPaymentDialog } from "./RecordPaymentDialog";

type StatusChoice = "ALL" | PaymentStatusFilter;

/**
 * Supplier payments (/finance/payments?supplier=[id], ACC-02): money paid to suppliers, each against the bills it settles or
 * kept on account. Recorded payments count on the supplier's ledger and outstanding at once; a post-dated cheque is "Pending
 * clearance" until it is marked cleared; a wrong payment is reversed, never edited. Needs payment.supplier.view; Record
 * payment, Mark cleared and Reverse need payment.supplier.manage. The API checks every call. "/" focuses search, Esc clears it.
 */
export function SupplierPaymentsScreen() {
  const params = useSearchParams();
  const router = useRouter();
  const permissions = usePermissions();
  const supplierId = params.get("supplier") ?? "";
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<StatusChoice>("ALL");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [recording, setRecording] = useState(false);
  const [picking, setPicking] = useState(false);
  const [pickText, setPickText] = useState("");
  const pickQ = searchTerm(useDebouncedValue(pickText));
  const pickHits = useSuppliers({ q: pickQ, active: undefined }, 0);

  const check = supplierPaymentFilter.safeParse({ from, to });
  const dateError = check.success ? undefined : check.error.issues[0]?.message;
  const filter = dateError ? {} : { from: from || undefined, to: to || undefined };
  const supplier = useSupplier(supplierId);
  const payments = useSupplierPayments({ supplierId: supplierId || undefined, status: status === "ALL" ? undefined : status, q, ...filter }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(PAYMENT_VIEW);
  const canManage = permissions.has(PAYMENT_MANAGE);

  useEffect(() => setPage(0), [supplierId]);

  const chooseSupplier = (id: string) => router.replace(id ? `/finance/payments/?supplier=${encodeURIComponent(id)}` : "/finance/payments/");

  const header = {
    eyebrow: "Finance",
    title: supplierId && supplier.data?.name ? `Payments to ${supplier.data.name}` : "Supplier payments",
    description: "Money paid to suppliers, against the bills it settles or kept on account.",
    actions:
      !denied && canManage ? (
        <Button onClick={() => setRecording(true)} data-testid="record-payment">
          Record payment
        </Button>
      ) : undefined,
  };
  if (denied) {
    return (
      <ListPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see supplier payments. Ask the business owner if you need it.</Callout>
      </ListPage>
    );
  }

  const totals = payments.data?.totals;
  const list = payments.data?.items ?? [];
  const filtered = Boolean(q) || status !== "ALL" || Boolean(from) || Boolean(to) || Boolean(supplierId);
  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const tabs = [
    { value: "ALL", label: `All${totals ? ` (${formatCount(totals.all ?? 0)})` : ""}` },
    { value: "RECORDED", label: `Recorded${totals ? ` (${formatCount(totals.recorded ?? 0)})` : ""}` },
    { value: "CLEARED", label: `Cleared${totals ? ` (${formatCount(totals.cleared ?? 0)})` : ""}` },
    { value: "REVERSED", label: `Reversed${totals ? ` (${formatCount(totals.reversed ?? 0)})` : ""}` },
  ];

  const body = payments.isError ? (
    <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void payments.refetch()}>Try again</Button>}>
      {problemMessage(payments.error, "Couldn't load the payments.")}
    </Callout>
  ) : (
    <DataList
      items={list}
      getKey={(p) => p.id ?? ""}
      columns={COLUMNS}
      stacked={stacked}
      onSelect={(p) => setSelectedId(p.id ?? null)}
      selectedKey={selectedId}
      loading={payments.isPending}
      emptyTitle={filtered ? "No payments match." : "No payments yet."}
      data-testid="payment-list"
    />
  );

  return (
    <>
      <ListPage
        {...header}
        toolbar={
          <>
            <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search number, reference or cheque" label="Search payments" data-testid="payment-search" />
            <Segmented aria-label="Status" value={status} onValueChange={(v) => reset(setStatus)(v as StatusChoice)} options={tabs} />
          </>
        }
        hint={isSearchTooShort(search) ? "Type at least 2 letters to search." : undefined}
        footer={<Pagination page={page} size={PAYMENT_PAGE_SIZE} totalItems={payments.data?.totalItems ?? 0} totalPages={payments.data?.totalPages ?? 0} onPageChange={setPage} busy={payments.isFetching} noun="payments" />}
      >
        <div className="flex flex-col gap-3">
          <FilterBar data-testid="payment-filters">
            <Field label="From" error={dateError}>
              <DatePicker value={from} onChange={reset(setFrom)} max={to || undefined} placeholder="Any date" />
            </Field>
            <Field label="To">
              <DatePicker value={to} onChange={reset(setTo)} min={from || undefined} placeholder="Any date" />
            </Field>
          </FilterBar>
          <div className="flex flex-wrap items-center gap-2" data-testid="payment-supplier-filter">
            {supplierId ? (
              <>
                <span className="text-[13px] text-ink-2">
                  Supplier: <strong className="font-medium text-ink">{supplier.data?.name ?? "…"}</strong>
                </span>
                <Button variant="outline" size="sm" onClick={() => chooseSupplier("")} data-testid="payment-supplier-clear">
                  Show all suppliers
                </Button>
                <Link href={`/masters/suppliers/ledger/?id=${encodeURIComponent(supplierId)}`} className="text-[13px] text-ink-2 underline hover:text-ink">
                  Ledger
                </Link>
              </>
            ) : picking ? (
              <div className="w-full max-w-md">
                <SearchPicker
                  label="Filter by supplier"
                  placeholder="Search a supplier"
                  testId="payment-filter-picker"
                  text={pickText}
                  onTextChange={setPickText}
                  hits={pickHits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code }))}
                  searching={pickHits.isFetching}
                  active={Boolean(pickQ)}
                  emptyText="No supplier matches."
                  onPick={(id) => {
                    setPicking(false);
                    setPickText("");
                    chooseSupplier(id);
                  }}
                />
              </div>
            ) : (
              <Button variant="outline" size="sm" onClick={() => setPicking(true)} data-testid="payment-supplier-pick">
                Filter by supplier
              </Button>
            )}
          </div>
          {totals && (
            <div className="grid grid-cols-2 gap-3 md:grid-cols-4" data-testid="payment-summary">
              <Figure label="Paid" value={formatMoney(totals.paid)} hint="Not counting reversed payments" />
              <Figure label="Kept on account" value={formatMoney(totals.onAccount)} hint="Not settled against a bill" />
              <Figure label="Pending clearance" value={formatMoney(totals.pendingClearanceAmount)} hint={`${formatCount(totals.pendingClearanceCount ?? 0)} post-dated ${totals.pendingClearanceCount === 1 ? "cheque" : "cheques"}`} />
              <Figure label="Payments" value={formatCount(totals.all ?? 0)} hint="In this view" />
            </div>
          )}
          {body}
          <p className="text-[12.5px] text-ink-3" data-testid="payment-not-built">{NOT_BUILT_NOTE}</p>
        </div>
      </ListPage>
      <PaymentSheet id={selectedId} onClose={() => setSelectedId(null)} />
      {canManage && recording && <RecordPaymentDialog open onOpenChange={setRecording} initialSupplierId={supplierId || undefined} />}
    </>
  );
}

function Figure({ label, value, hint }: { label: string; value: string; hint: string }) {
  return (
    <Card className="flex flex-col gap-0.5 p-3.5 sm:p-3.5">
      <span className="text-[12px] text-ink-3">{label}</span>
      <span className="text-[17px] font-semibold tabular-nums text-ink">{value}</span>
      <span className="text-[12px] text-ink-3">{hint}</span>
    </Card>
  );
}

const COLUMNS: DataColumn<SupplierPaymentSummaryRow>[] = [
  { id: "doc", header: "Number", track: "minmax(0,1.1fr)", className: "font-mono text-[13px] font-medium text-ink", cell: (p) => p.docNo },
  { id: "date", header: "Date", track: "110px", className: "text-ink-2", cell: (p) => formatDate(p.paymentDate) },
  { id: "supplier", header: "Supplier", track: "minmax(0,1.6fr)", cell: (p) => <SupplierCell p={p} /> },
  { id: "mode", header: "Paid by", track: "minmax(0,1fr)", cell: (p) => <ModeCell p={p} /> },
  { id: "amount", header: "Amount", track: "130px", className: "text-right font-medium tabular-nums text-ink", cell: (p) => formatMoney(p.amount) },
  { id: "account", header: "On account", track: "120px", className: "text-right tabular-nums text-ink-2", cell: (p) => formatMoney(p.onAccount) },
  { id: "status", header: "Status", track: "160px", cell: (p) => <PaymentStatusBadge payment={p} /> },
];

function SupplierCell({ p }: { p: SupplierPaymentSummaryRow }) {
  return (
    <>
      <span className="block truncate text-[13.5px] text-ink">{p.supplierName}</span>
      <span className="block truncate text-[12px] text-ink-3">{p.branchName}</span>
    </>
  );
}

function ModeCell({ p }: { p: SupplierPaymentSummaryRow }) {
  return (
    <>
      <span className="block truncate text-[13px] text-ink-2">{p.modeLabel}</span>
      {(p.chequeNo || p.reference) && <span className="block truncate text-[12px] text-ink-3">{p.chequeNo ? `Cheque ${p.chequeNo}` : p.reference}</span>}
    </>
  );
}

function stacked(p: SupplierPaymentSummaryRow) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="font-mono text-[13px] font-medium text-ink">{p.docNo}</span>
        <span className="min-w-0 flex-1 truncate text-[13.5px] text-ink">{p.supplierName}</span>
        <PaymentStatusBadge payment={p} />
      </span>
      <span className="text-[12px] text-ink-3">
        {formatDate(p.paymentDate)} · {p.modeLabel} · {formatMoney(p.amount)}
        {p.onAccount && Number(p.onAccount) !== 0 ? ` · ${formatMoney(p.onAccount)} on account` : ""}
      </span>
    </>
  );
}
