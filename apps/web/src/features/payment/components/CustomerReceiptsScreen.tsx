"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import type { CustomerReceiptSummaryRow } from "@marunthagam/api-client";
import { Button, Callout, Card, DataList, DatePicker, Field, FilterBar, ListPage, Pagination, SearchInput, Segmented, formatCount, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { customerReceiptFilter } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useCustomer, useCustomers } from "@/features/party/queries";
import { SearchPicker } from "@/features/purchase/components/SearchPicker";
import { NewButton } from "@/components/NewButton";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { COLLECT } from "../collect";
import { RECEIPT_PAGE_SIZE, useCustomerReceipts, type ReceiptStatusFilter } from "../receiptQueries";
import { NOT_BUILT_NOTE, RECEIPT_MANAGE, RECEIPT_VIEW, isSearchTooShort } from "../receiptUtils";
import { newPaymentHref } from "../utils";
import { CollectionPanel } from "./CollectionPanel";
import { ReceiptSheet } from "./ReceiptSheet";
import { ReceiptStatusBadge } from "./ReceiptStatusBadge";

type StatusChoice = "ALL" | ReceiptStatusFilter;

/**
 * Customer receipts (/finance/receipts?customer=[id], ACC-02): money received from customers, each against the invoices it settles or
 * kept on account. Recorded receipts count on the customer's ledger and outstanding at once; a post-dated cheque is "Pending
 * clearance" until it is marked cleared; a wrong receipt is reversed, never edited. Needs payment.customer.view; Record
 * receipt, Mark cleared and Reverse need payment.customer.manage. The API checks every call. "/" focuses search, Esc clears it.
 *
 * `collect` is the same list on Collect payments (/wholesale/collect, MOB-03): it needs payment.collection.record, a field
 * login gets only the receipts it recorded (the API decides), and a row opens the receipt to share instead of the drawer.
 */
export function CustomerReceiptsScreen({ collect }: { collect?: { onNew: () => void; onOpen: (id: string) => void } }) {
  const params = useSearchParams();
  const router = useRouter();
  const permissions = usePermissions();
  const customerId = params.get("customer") ?? "";
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<StatusChoice>("ALL");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [picking, setPicking] = useState(false);
  const [pickText, setPickText] = useState("");
  const pickQ = searchTerm(useDebouncedValue(pickText));
  const pickHits = useCustomers({ q: pickQ, active: undefined }, 0);

  const check = customerReceiptFilter.safeParse({ from, to });
  const dateError = check.success ? undefined : check.error.issues[0]?.message;
  const filter = dateError ? {} : { from: from || undefined, to: to || undefined };
  const customer = useCustomer(customerId);
  const receipts = useCustomerReceipts({ customerId: customerId || undefined, status: status === "ALL" ? undefined : status, q, ...filter }, page);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(collect ? COLLECT : RECEIPT_VIEW);
  const canManage = permissions.has(collect ? COLLECT : RECEIPT_MANAGE);

  useEffect(() => setPage(0), [customerId]);

  const chooseCustomer = (id: string) => router.replace(id ? `/finance/receipts/?type=collection&customer=${encodeURIComponent(id)}` : "/finance/receipts/?type=collection");

  const header = {
    eyebrow: collect ? "Wholesale" : "Finance",
    title: collect ? "Collect payments" : customerId && customer.data?.name ? `Receipts from ${customer.data.name}` : "Customer receipts",
    description: collect ? "Take a retailer’s payment against their invoices and share the receipt." : "Money received from customers, against the invoices it settles or kept on account.",
    actions:
      !denied && canManage ? (
        <NewButton onClick={collect ? collect.onNew : () => router.push(newPaymentHref("customer", customerId))} data-testid={collect ? "collect-new" : "record-receipt"}>
          {collect ? "Collect payment" : "Record receipt"}
        </NewButton>
      ) : undefined,
  };
  if (denied) {
    return (
      <ListPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to {collect ? "collect payments" : "see customer receipts"}. Ask the business owner if you need it.</Callout>
      </ListPage>
    );
  }

  const totals = receipts.data?.totals;
  const list = receipts.data?.items ?? [];
  const filtered = Boolean(q) || status !== "ALL" || Boolean(from) || Boolean(to) || Boolean(customerId);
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

  const body = receipts.isError ? (
    <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void receipts.refetch()}>Try again</Button>}>
      {problemMessage(receipts.error, "Couldn't load the receipts.")}
    </Callout>
  ) : (
    <DataList
      items={list}
      getKey={(p) => p.id ?? ""}
      columns={COLUMNS}
      stacked={stacked}
      onSelect={(p) => (collect ? collect.onOpen(p.id ?? "") : setSelectedId(p.id ?? null))}
      selectedKey={selectedId}
      loading={receipts.isPending}
      emptyTitle={filtered ? "No receipts match." : "No receipts yet."}
      data-testid="receipt-list"
    />
  );

  return (
    <>
      <ListPage
        {...header}
        toolbar={
          <>
            <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search number, reference or cheque" label="Search receipts" data-testid="receipt-search" />
            <Segmented aria-label="Status" value={status} onValueChange={(v) => reset(setStatus)(v as StatusChoice)} options={tabs} />
          </>
        }
        hint={isSearchTooShort(search) ? "Type at least 2 letters to search." : undefined}
        footer={<Pagination page={page} size={RECEIPT_PAGE_SIZE} totalItems={receipts.data?.totalItems ?? 0} totalPages={receipts.data?.totalPages ?? 0} onPageChange={setPage} busy={receipts.isFetching} noun="receipts" />}
      >
        <div className="flex flex-col gap-3">
          <FilterBar data-testid="receipt-filters">
            <Field label="From" error={dateError}>
              <DatePicker value={from} onChange={reset(setFrom)} max={to || undefined} placeholder="Any date" />
            </Field>
            <Field label="To">
              <DatePicker value={to} onChange={reset(setTo)} min={from || undefined} placeholder="Any date" />
            </Field>
          </FilterBar>
          {!collect && (
            <>
              <div className="flex flex-wrap items-center gap-2" data-testid="receipt-customer-filter">
                {customerId ? (
                  <>
                    <span className="text-[13px] text-ink-2">
                      Customer: <strong className="font-medium text-ink">{customer.data?.name ?? "…"}</strong>
                    </span>
                    <Button variant="outline" size="sm" onClick={() => chooseCustomer("")} data-testid="receipt-customer-clear">
                      Show all customers
                    </Button>
                    <Link href={`/finance/ledgers/customers/?id=${encodeURIComponent(customerId)}`} className="text-[13px] text-ink-2 underline hover:text-ink">
                      Ledger
                    </Link>
                  </>
                ) : picking ? (
                  <div className="w-full max-w-md">
                    <SearchPicker
                      label="Filter by customer"
                      placeholder="Search a customer"
                      testId="receipt-filter-picker"
                      text={pickText}
                      onTextChange={setPickText}
                      hits={pickHits.data?.items?.map((s) => ({ id: s.id ?? "", title: s.name ?? "", code: s.code }))}
                      searching={pickHits.isFetching}
                      active={Boolean(pickQ)}
                      emptyText="No customer matches."
                      emptyAdd="customer"
                      onPick={(id) => {
                        setPicking(false);
                        setPickText("");
                        chooseCustomer(id);
                      }}
                    />
                  </div>
                ) : (
                  <Button variant="outline" size="sm" onClick={() => setPicking(true)} data-testid="receipt-customer-pick">
                    Filter by customer
                  </Button>
                )}
              </div>
              <CollectionPanel customerId={customerId} onPick={chooseCustomer} />
            </>
          )}
          {totals && (
            <div className="grid grid-cols-2 gap-3 md:grid-cols-4" data-testid="receipt-summary">
              <Figure label="Received" value={formatMoney(totals.paid)} hint="Not counting reversed receipts" />
              <Figure label="Kept on account" value={formatMoney(totals.onAccount)} hint="Not settled against a bill" />
              <Figure label="Pending clearance" value={formatMoney(totals.pendingClearanceAmount)} hint={`${formatCount(totals.pendingClearanceCount ?? 0)} post-dated ${totals.pendingClearanceCount === 1 ? "cheque" : "cheques"}`} />
              <Figure label="Receipts" value={formatCount(totals.all ?? 0)} hint="In this view" />
            </div>
          )}
          {body}
          {!collect && <p className="text-[12.5px] text-ink-3" data-testid="receipt-not-built">{NOT_BUILT_NOTE}</p>}
        </div>
      </ListPage>
      <ReceiptSheet id={selectedId} onClose={() => setSelectedId(null)} />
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

const COLUMNS: DataColumn<CustomerReceiptSummaryRow>[] = [
  { id: "doc", header: "Number", track: "minmax(0,1.1fr)", className: "font-mono text-[13px] font-medium text-ink", cell: (p) => p.docNo },
  { id: "date", header: "Date", track: "110px", className: "text-ink-2", cell: (p) => formatDate(p.receiptDate) },
  { id: "customer", header: "Customer", track: "minmax(0,1.6fr)", cell: (p) => <CustomerCell p={p} /> },
  { id: "mode", header: "Received by", track: "minmax(0,1fr)", cell: (p) => <ModeCell p={p} /> },
  { id: "amount", header: "Amount", track: "130px", className: "text-right font-medium tabular-nums text-ink", cell: (p) => formatMoney(p.amount) },
  { id: "account", header: "On account", track: "120px", className: "text-right tabular-nums text-ink-2", cell: (p) => formatMoney(p.onAccount) },
  { id: "status", header: "Status", track: "160px", cell: (p) => <ReceiptStatusBadge receipt={p} /> },
];

function CustomerCell({ p }: { p: CustomerReceiptSummaryRow }) {
  return (
    <>
      <span className="block truncate text-[13.5px] text-ink">{p.customerName}</span>
      <span className="block truncate text-[12px] text-ink-3">{p.branchName}</span>
    </>
  );
}

function ModeCell({ p }: { p: CustomerReceiptSummaryRow }) {
  return (
    <>
      <span className="block truncate text-[13px] text-ink-2">{p.modeLabel}</span>
      {(p.chequeNo || p.reference) && <span className="block truncate text-[12px] text-ink-3">{p.chequeNo ? `Cheque ${p.chequeNo}` : p.reference}</span>}
    </>
  );
}

function stacked(p: CustomerReceiptSummaryRow) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="font-mono text-[13px] font-medium text-ink">{p.docNo}</span>
        <span className="min-w-0 flex-1 truncate text-[13.5px] text-ink">{p.customerName}</span>
        <ReceiptStatusBadge receipt={p} />
      </span>
      <span className="text-[12px] text-ink-3">
        {formatDate(p.receiptDate)} · {p.modeLabel} · {formatMoney(p.amount)}
        {p.onAccount && Number(p.onAccount) !== 0 ? ` · ${formatMoney(p.onAccount)} on account` : ""}
      </span>
    </>
  );
}
