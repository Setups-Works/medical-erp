"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { isApiError, type CustomerLedgerEntry } from "@meno/api-client";
import { Button, Callout, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, Select, formatDate, formatMoney, type TableColumn } from "@meno/ui";
import { customerLedgerFilter } from "@meno/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { LEDGER_PAGE_SIZE, useCustomerLedger } from "../queries";
import { RECEIPTS_NOT_RECORDED, balanceText, customerHref, customerLedgerDocLabel } from "../utils";
import { PartyMergedNotice } from "./PartyMergedNotice";

const LIST = "/masters/customers/";
/** The Select has no empty option value, so "all branches" is a word that is never sent. */
const ALL_BRANCHES = "ALL";

/** A bad period is a 400 about the filters, not a missing customer. */
const FILTER_CODES = new Set(["PARTY_LEDGER_RANGE_INVALID", "PARTY_LEDGER_RANGE_TOO_LONG"]);

/**
 * Customer ledger (/masters/customers/[id]/ledger, PTY-06): what one customer owes the business, built from posted sales
 * invoices (Dr) and posted credit notes (Cr), oldest first with a running balance. Served at /masters/customers/ledger?id=
 * because the static export can't pre-render ids (ADR-0003). Receipts from customers are not recorded anywhere yet, so the
 * balance is before receipts (the banner says so, always). Outstanding and ageing are the separate Customer outstanding
 * page. Read-only. Needs party.ledger.view; the API checks every call. Esc goes back to the customer.
 */
export function CustomerLedgerScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [branchId, setBranchId] = useState(ALL_BRANCHES);
  const [page, setPage] = useState(0);

  const check = customerLedgerFilter.safeParse({ from, to, branchId: branchId === ALL_BRANCHES ? "" : branchId });
  const rangeError = check.success ? undefined : check.error.issues[0]?.message;
  const ledger = useCustomerLedger(id, rangeError ? {} : { from: from || undefined, to: to || undefined, branchId: branchId === ALL_BRANCHES ? undefined : branchId }, page);
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has("party.ledger.view")) || (ledger.isError && isApiError(ledger.error) && ledger.error.status === 403);

  useEffect(() => setPage(0), [from, to, branchId]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(id ? customerHref(id) : LIST);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router, id]);

  const data = ledger.data;
  const customerName = data?.customer?.name;
  const eyebrow = (
    <>
      Masters /{" "}
      <Link href={LIST} className="hover:text-ink">
        Customers
      </Link>
      {id && (
        <>
          {" "}
          /{" "}
          <Link href={customerHref(id)} className="hover:text-ink" data-testid="ledger-back">
            {customerName ?? "Customer"}
          </Link>
        </>
      )}
    </>
  );
  const title = customerName ? `Ledger of ${customerName}` : "Customer ledger";

  if (denied) {
    return (
      <ReportPage eyebrow={eyebrow} title={title}>
        <Callout tone="warning">You don&rsquo;t have permission to see customer ledgers. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  if (!id) {
    return (
      <ReportPage eyebrow={eyebrow} title={title}>
        <Callout tone="warning">
          Pick a customer from the <Link href={LIST} className="underline">list</Link> to see what they owe you.
        </Callout>
      </ReportPage>
    );
  }
  const error = ledger.isError ? ledger.error : null;
  const filterProblem = error && isApiError(error) && error.code && FILTER_CODES.has(error.code) ? problemMessage(error, "Check the dates.") : undefined;
  if (error && isApiError(error) && (error.status === 404 || error.status === 400) && !filterProblem && !rangeError) {
    return (
      <div data-testid="customer-not-found">
        <ReportPage eyebrow={eyebrow} title={title}>
          <Callout
            tone="critical"
            action={
              <Link href={LIST} className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10">
                Back to customers
              </Link>
            }
          >
            This customer doesn&rsquo;t exist. It may have been removed, or the link is wrong.
          </Callout>
        </ReportPage>
      </div>
    );
  }

  const branches = data?.branches ?? [];
  const showBranch = branches.length > 1;
  const columns: TableColumn<CustomerLedgerEntry>[] = [
    { key: "date", header: "Date", numeric: true, cell: (r) => formatDate(r.date) },
    {
      key: "doc",
      header: "Document",
      cell: (r) => (
        <span>
          <span className="text-ink-3">{customerLedgerDocLabel(r.docType)}</span> <span className="font-mono">{r.docNo}</span>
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
        { label: "Total invoiced", value: formatMoney(totals.invoiced), hint: from || to ? "In this period" : "Posted sales invoices" },
        { label: "Credit notes", value: formatMoney(totals.creditNotes), hint: "Reduce what they owe" },
        { label: "Outstanding", value: balanceText(totals.outstanding, totals.outstandingSide), hint: "Invoices less credit notes, before receipts" },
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
        emptyTitle={filtersActive ? "No entries match." : "No invoices or credit notes for this customer yet."}
        data-testid="ledger-entries"
      />
    </div>
  );

  const notes = data?.notes ?? [];
  return (
    <ReportPage
      eyebrow={eyebrow}
      title={title}
      description="Posted sales invoices and credit notes for this customer, oldest first."
      filters={filters}
      figures={rangeError ? undefined : figures}
      footer={<Pagination page={page} size={LEDGER_PAGE_SIZE} totalItems={rangeError ? 0 : (data?.totalItems ?? 0)} totalPages={rangeError ? 0 : (data?.totalPages ?? 0)} onPageChange={setPage} busy={ledger.isFetching} noun="entries" />}
    >
      <Callout tone="info" data-testid="ledger-receipts-banner">
        {RECEIPTS_NOT_RECORDED}
      </Callout>
      <PartyMergedNotice intoId={data?.customer?.mergedIntoId} intoName={data?.customer?.mergedIntoName} href={customerHref} noun="customer" />
      {filterProblem && <Callout tone="critical">{filterProblem}</Callout>}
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
