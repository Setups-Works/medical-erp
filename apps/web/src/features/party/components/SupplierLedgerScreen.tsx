"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { isApiError, type SupplierLedgerEntry } from "@marunthagam/api-client";
import { Button, Callout, Card, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, Select, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { supplierLedgerFilter } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { LEDGER_PAGE_SIZE, useSupplierLedger } from "../queries";
import { PAYMENTS_INCLUDED, ageingBasisText, balanceText, ledgerDocLabel, supplierHref, supplierPaymentsHref } from "../utils";

const LIST = "/masters/suppliers/";
/** The Select has no empty option value, so "all branches" is a word that is never sent. */
const ALL_BRANCHES = "ALL";

/** The banner says it in plain words, always, even before the data loads. */

/** A bad period or as-of date is a 400 about the filters, not a missing supplier. */
const FILTER_CODES = new Set(["PARTY_LEDGER_RANGE_INVALID", "PARTY_LEDGER_RANGE_TOO_LONG", "PARTY_LEDGER_ASOF_INVALID"]);

/**
 * Supplier ledger (/masters/suppliers/[id]/ledger, PTY-06): what the business owes one supplier, built from posted purchase
 * invoices (Cr), posted debit notes and payments (Dr), oldest first with a running balance, totals and an ageing of what is still open.
 * Served at /masters/suppliers/ledger?id= because the static export can't pre-render ids (ADR-0003). Payments come from the Payments page (reversed ones are left out);
 * vouchers and journals do not exist yet. Read-only. Needs party.ledger.view;
 * the API checks every call. Esc goes back to the supplier.
 */
export function SupplierLedgerScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [branchId, setBranchId] = useState(ALL_BRANCHES);
  const [page, setPage] = useState(0);

  const check = supplierLedgerFilter.safeParse({ from, to, branchId: branchId === ALL_BRANCHES ? "" : branchId });
  const rangeError = check.success ? undefined : check.error.issues[0]?.message;
  const ledger = useSupplierLedger(id, rangeError ? {} : { from: from || undefined, to: to || undefined, branchId: branchId === ALL_BRANCHES ? undefined : branchId }, page);
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has("party.ledger.view")) || (ledger.isError && isApiError(ledger.error) && ledger.error.status === 403);

  useEffect(() => setPage(0), [from, to, branchId]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(id ? supplierHref(id) : LIST);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router, id]);

  const data = ledger.data;
  const supplierName = data?.supplier?.name;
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
          <Link href={supplierHref(id)} className="hover:text-ink" data-testid="ledger-back">
            {supplierName ?? "Supplier"}
          </Link>
        </>
      )}
    </>
  );
  const title = supplierName ? `Ledger of ${supplierName}` : "Supplier ledger";

  if (denied) {
    return (
      <ReportPage eyebrow={eyebrow} title={title}>
        <Callout tone="warning">You don&rsquo;t have permission to see supplier ledgers. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  if (!id) {
    return (
      <ReportPage eyebrow={eyebrow} title={title}>
        <Callout tone="warning">
          Pick a supplier from the <Link href={LIST} className="underline">list</Link> to see what you owe them.
        </Callout>
      </ReportPage>
    );
  }
  const error = ledger.isError ? ledger.error : null;
  const filterProblem = error && isApiError(error) && error.code && FILTER_CODES.has(error.code) ? problemMessage(error, "Check the dates.") : undefined;
  if (error && isApiError(error) && (error.status === 404 || error.status === 400) && !filterProblem && !rangeError) {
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

  const branches = data?.branches ?? [];
  const showBranch = branches.length > 1;
  const columns: TableColumn<SupplierLedgerEntry>[] = [
    { key: "date", header: "Date", numeric: true, cell: (r) => formatDate(r.date) },
    {
      key: "doc",
      header: "Document",
      cell: (r) => (
        <span>
          <span className="text-ink-3">{ledgerDocLabel(r.docType)}</span> <span className="font-mono">{r.docNo}</span>
          {showBranch && <span className="ml-2 text-[12px] text-ink-3">{r.branchName}</span>}
        </span>
      ),
    },
    { key: "debit", header: "Debit", numeric: true, cell: (r) => (Number(r.debit) === 0 ? "" : formatMoney(r.debit)) },
    { key: "credit", header: "Credit", numeric: true, cell: (r) => (Number(r.credit) === 0 ? "" : formatMoney(r.credit)) },
    { key: "balance", header: "Balance", numeric: true, cell: (r) => balanceText(r.balance, r.balanceSide) },
  ];

  const filtersActive = Boolean(from || to || branchId !== ALL_BRANCHES);
  const clear = () => {
    setFrom("");
    setTo("");
    setBranchId(ALL_BRANCHES);
  };
  const branchOptions = [{ value: ALL_BRANCHES, label: "All branches" }, ...branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];
  const filters = (
    <FilterBar onClear={clear} canClear={filtersActive} data-testid="ledger-filters">
      <Field label="From" error={rangeError}>
        <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
      </Field>
      <Field label="To">
        <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
      </Field>
      {(showBranch || branchId !== ALL_BRANCHES) && (
        <Field label="Branch">
          <Select value={branchId} onValueChange={setBranchId} options={branchOptions} />
        </Field>
      )}
    </FilterBar>
  );

  const totals = data?.totals;
  const figures = totals
    ? [
        { label: "Total billed", value: formatMoney(totals.billed), hint: from || to ? "In this period" : "Posted purchase invoices" },
        { label: "Debit notes", value: formatMoney(totals.debitNotes), hint: "Reduce what you owe" },
        { label: "Payments", value: formatMoney(totals.payments), hint: "Paid to this supplier" },
        { label: "Outstanding", value: balanceText(totals.outstanding, totals.outstandingSide), hint: "Bills less debit notes and payments" },
      ]
    : undefined;

  const failed = ledger.isError && !rangeError && !filterProblem;
  const body = failed ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void ledger.refetch()} data-testid="ledger-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(ledger.error, "Couldn't load the ledger.")}
    </Callout>
  ) : (
    <div className="flex flex-col gap-3">
      {data?.openingBalance && (
        <p className="text-[13px] text-ink-2" data-testid="ledger-opening">
          {from ? "Balance brought forward" : "Opening balance"}: <span className="tabular-nums font-medium text-ink">{balanceText(data.openingBalance.amount, data.openingBalance.side)}</span>
        </p>
      )}
      <DataTable
        label="Ledger entries"
        rows={rangeError || filterProblem ? [] : (data?.entries ?? [])}
        getKey={(r) => r.docId ?? r.docNo ?? ""}
        columns={columns}
        loading={!rangeError && !filterProblem && ledger.isPending}
        emptyTitle={filtersActive ? "No entries match." : "No bills, debit notes or payments for this supplier yet."}
        data-testid="ledger-entries"
      />
    </div>
  );

  const ageing = data?.ageing;
  const notes = data?.notes ?? [];
  const actions = permissions.has("payment.supplier.view") ? (
    <Link href={supplierPaymentsHref(id)} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10" data-testid="ledger-payments-link">
      {permissions.has("payment.supplier.manage") ? "Pay / Payments" : "Payments"}
    </Link>
  ) : undefined;
  return (
    <ReportPage
      eyebrow={eyebrow}
      title={title}
      actions={actions}
      description="Posted purchase invoices, debit notes and payments for this supplier, oldest first."
      filters={filters}
      figures={rangeError ? undefined : figures}
      footer={<Pagination page={page} size={LEDGER_PAGE_SIZE} totalItems={rangeError ? 0 : (data?.totalItems ?? 0)} totalPages={rangeError ? 0 : (data?.totalPages ?? 0)} onPageChange={setPage} busy={ledger.isFetching} noun="entries" />}
    >
      <Callout tone="info" data-testid="ledger-payments-banner">
        {PAYMENTS_INCLUDED}
      </Callout>
      {filterProblem && <Callout tone="critical">{filterProblem}</Callout>}
      {ageing && !rangeError && (
        <Card className="flex flex-col gap-3 p-4" data-testid="ledger-ageing">
          <div className="flex flex-wrap items-baseline justify-between gap-2">
            <h2 className="text-[14px] font-semibold text-ink">What is owed, by age</h2>
            <span className="text-[12px] text-ink-3">As of {formatDate(ageing.asOf)}, over every date (the period above doesn&rsquo;t apply)</span>
          </div>
          <dl className="grid grid-cols-2 gap-3 md:grid-cols-5">
            {(ageing.buckets ?? []).map((b) => (
              <div key={b.label} className="flex flex-col gap-1">
                <dt className="text-[12px] text-ink-3">{b.label}</dt>
                <dd className="text-[15px] font-medium tabular-nums text-ink">{formatMoney(b.amount)}</dd>
              </div>
            ))}
          </dl>
          <p className="text-[12px] text-ink-3">
            {ageingBasisText(ageing.basis, ageing.creditDays)} A payment settles the bills it names first; debit notes and what stays on account clear the oldest bills first (a builder&rsquo;s rule; Prakalya will confirm).
            {Number(ageing.unappliedCredit) > 0 && ` Debit notes and payments are ${formatMoney(ageing.unappliedCredit)} more than the bills, so the supplier owes you that much.`}
          </p>
        </Card>
      )}
      {body}
      {notes.length > 1 && (
        <ul className="list-disc pl-5 text-[12px] text-ink-3" data-testid="ledger-notes">
          {notes.slice(1).map((n) => (
            <li key={n}>{n}</li>
          ))}
        </ul>
      )}
    </ReportPage>
  );
}
