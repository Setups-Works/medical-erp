"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import { isApiError, type SupplierOutstandingBill } from "@marunthagam/api-client";
import { Button, Callout, Card, DataTable, DatePicker, Field, FilterBar, Pagination, ReportPage, Select, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { supplierOutstandingFilter } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { OUTSTANDING_PAGE_SIZE, useSupplierOutstanding } from "../queries";
import { PAYMENTS_INCLUDED, ageingBasisText, balanceText, supplierHref, supplierLedgerHref, supplierPaymentsHref } from "../utils";

const LIST = "/masters/suppliers/";
/** The Select has no empty option value, so "all branches" is a word that is never sent. */
const ALL_BRANCHES = "ALL";

/** The banner says it in plain words, always, even before the data loads. */

const LINK_CLASS = "inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] font-medium text-ink hover:bg-hover pointer-coarse:h-10";

/**
 * Supplier outstanding (/masters/suppliers/[id]/outstanding, PTY-06 + ACC-09): which bills of one supplier are still open and
 * how old they are. Open bills only (the ledger has the statement): bills minus the payments that name them, then the debit notes and on-account payments that clear the oldest first.
 * Served at /masters/suppliers/outstanding?id= because the static export can't pre-render ids (ADR-0003). Payments come from
 * the Payments page (reversed ones are left out) and the page says so; payment reminders (the other half of ACC-09) are not
 * built and the page says that too. Read-only. Needs party.outstanding.view; the API checks every call. Esc goes back to the
 * supplier.
 */
export function SupplierOutstandingScreen() {
  const id = useSearchParams().get("id") ?? "";
  const router = useRouter();
  const permissions = usePermissions();
  const [asOf, setAsOf] = useState("");
  const [branchId, setBranchId] = useState(ALL_BRANCHES);
  const [page, setPage] = useState(0);

  const check = supplierOutstandingFilter.safeParse({ asOf, branchId: branchId === ALL_BRANCHES ? "" : branchId });
  const dateError = check.success ? undefined : check.error.issues[0]?.message;
  const outstanding = useSupplierOutstanding(id, dateError ? {} : { asOf: asOf || undefined, branchId: branchId === ALL_BRANCHES ? undefined : branchId }, page);
  const denied = (!permissions.isPending && !permissions.isError && !permissions.has("party.outstanding.view")) || (outstanding.isError && isApiError(outstanding.error) && outstanding.error.status === 403);

  useEffect(() => setPage(0), [asOf, branchId]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) router.push(id ? supplierHref(id) : LIST);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [router, id]);

  const data = outstanding.data;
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
          <Link href={supplierHref(id)} className="hover:text-ink" data-testid="outstanding-back">
            {supplierName ?? "Supplier"}
          </Link>
        </>
      )}
    </>
  );
  const title = supplierName ? `Outstanding for ${supplierName}` : "Supplier outstanding";

  if (denied) {
    return (
      <ReportPage eyebrow={eyebrow} title={title}>
        <Callout tone="warning">You don&rsquo;t have permission to see what is outstanding to suppliers. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }
  if (!id) {
    return (
      <ReportPage eyebrow={eyebrow} title={title}>
        <Callout tone="warning">
          Pick a supplier from the <Link href={LIST} className="underline">list</Link> to see which of their bills are still open.
        </Callout>
      </ReportPage>
    );
  }
  const error = outstanding.isError ? outstanding.error : null;
  // A future as-of date is a 400 about the filter, not a missing supplier.
  const filterProblem = error && isApiError(error) && error.code === "PARTY_LEDGER_ASOF_INVALID" ? problemMessage(error, "Check the date.") : undefined;
  if (error && isApiError(error) && (error.status === 404 || error.status === 400) && !filterProblem && !dateError) {
    return (
      <div data-testid="supplier-not-found">
        <ReportPage eyebrow={eyebrow} title={title}>
          <Callout
            tone="critical"
            action={
              <Link href={LIST} className={LINK_CLASS}>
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
  const columns: TableColumn<SupplierOutstandingBill>[] = [
    { key: "docNo", header: "Bill no.", cell: (r) => <span className="font-mono">{r.docNo}</span> },
    { key: "docDate", header: "Bill date", numeric: true, cell: (r) => formatDate(r.docDate) },
    { key: "dueDate", header: "Due date", numeric: true, cell: (r) => formatDate(r.dueDate) },
    ...(showBranch ? [{ key: "branch", header: "Branch", cell: (r: SupplierOutstandingBill) => r.branchName } satisfies TableColumn<SupplierOutstandingBill>] : []),
    { key: "billAmount", header: "Bill amount", numeric: true, cell: (r) => formatMoney(r.billAmount) },
    { key: "paid", header: "Paid by payments", numeric: true, cell: (r) => (Number(r.paidByPayments) === 0 ? "" : formatMoney(r.paidByPayments)) },
    { key: "settled", header: "Settled by debit notes", numeric: true, cell: (r) => (Number(r.settledByDebitNotes) === 0 ? "" : formatMoney(r.settledByDebitNotes)) },
    { key: "open", header: "Open amount", numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.openAmount)}</span> },
    { key: "late", header: "Days overdue", numeric: true, cell: (r) => ((r.daysOverdue ?? 0) > 0 ? String(r.daysOverdue) : "Not due") },
    { key: "bucket", header: "Age", cell: (r) => r.bucketLabel },
  ];

  const filtersActive = Boolean(asOf || branchId !== ALL_BRANCHES);
  const clear = () => {
    setAsOf("");
    setBranchId(ALL_BRANCHES);
  };
  const branchOptions = [{ value: ALL_BRANCHES, label: "All branches" }, ...branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];
  const filters = (
    <FilterBar onClear={clear} canClear={filtersActive} data-testid="outstanding-filters">
      <Field label="As of" error={dateError}>
        <DatePicker value={asOf} onChange={setAsOf} placeholder="Today" />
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
        { label: "Total billed", value: formatMoney(totals.billed), hint: "Posted purchase invoices" },
        { label: "Debit notes", value: formatMoney(totals.debitNotes), hint: "Reduce what you owe" },
        { label: "Payments", value: formatMoney(totals.payments), hint: "Paid to this supplier" },
        { label: "Outstanding", value: balanceText(totals.outstanding, totals.outstandingSide), hint: "Bills less debit notes and payments" },
        { label: "Overdue", value: formatMoney(totals.overdue), hint: "Past the due date" },
        { label: "Not yet due", value: formatMoney(totals.notYetDue), hint: "Still within credit days" },
      ]
    : undefined;

  const failed = outstanding.isError && !dateError && !filterProblem;
  const body = failed ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void outstanding.refetch()} data-testid="outstanding-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(outstanding.error, "Couldn't load the outstanding bills.")}
    </Callout>
  ) : (
    <div className="flex flex-col gap-3">
      {data && Number(data.openingStillOpen) > 0 && (
        <p className="text-[13px] text-ink-2" data-testid="outstanding-opening">
          Opening balance still owed: <span className="tabular-nums font-medium text-ink">{formatMoney(data.openingStillOpen)} Cr</span>. It has no date, so it is counted as the oldest amount, not listed as a bill.
        </p>
      )}
      <DataTable
        label="Open bills"
        rows={dateError || filterProblem ? [] : (data?.bills ?? [])}
        getKey={(r) => r.docId ?? r.docNo ?? ""}
        columns={columns}
        loading={!dateError && !filterProblem && outstanding.isPending}
        emptyTitle="Nothing is outstanding for this supplier."
        data-testid="outstanding-bills"
      />
    </div>
  );

  const ageing = data?.ageing;
  const notes = data?.notes ?? [];
  const actions = (
    <div className="flex flex-wrap items-center gap-2">
      <Link href={supplierHref(id)} className={LINK_CLASS} data-testid="outstanding-details-link">
        Supplier details
      </Link>
      {permissions.has("party.ledger.view") && (
        <Link href={supplierLedgerHref(id)} className={LINK_CLASS} data-testid="outstanding-ledger-link">
          Ledger
        </Link>
      )}
      {permissions.has("payment.supplier.view") && (
        <Link href={supplierPaymentsHref(id)} className={LINK_CLASS} data-testid="outstanding-payments-link">
          {permissions.has("payment.supplier.manage") ? "Pay / Payments" : "Payments"}
        </Link>
      )}
    </div>
  );
  return (
    <ReportPage
      eyebrow={eyebrow}
      title={title}
      description="Bills from this supplier that are still open, oldest due date first."
      actions={actions}
      filters={filters}
      footer={<Pagination page={page} size={OUTSTANDING_PAGE_SIZE} totalItems={dateError ? 0 : (data?.totalItems ?? 0)} totalPages={dateError ? 0 : (data?.totalPages ?? 0)} onPageChange={setPage} busy={outstanding.isFetching} noun="bills" />}
    >
      <Callout tone="info" data-testid="outstanding-payments-banner">
        {PAYMENTS_INCLUDED}
      </Callout>
      {filterProblem && <Callout tone="critical">{filterProblem}</Callout>}
      {figures && !dateError && (
        <dl className="grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-6" data-testid="outstanding-figures">
          {figures.map((f) => (
            <Card key={f.label} className="flex flex-col gap-1 p-4">
              <dt className="text-[12px] text-ink-3">{f.label}</dt>
              <dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink">{f.value}</dd>
              <dd className="text-[12px] text-ink-3">{f.hint}</dd>
            </Card>
          ))}
        </dl>
      )}
      {ageing && !dateError && (
        <Card className="flex flex-col gap-3 p-4" data-testid="outstanding-ageing">
          <div className="flex flex-wrap items-baseline justify-between gap-2">
            <h2 className="text-[14px] font-semibold text-ink">What is owed, by age</h2>
            <span className="text-[12px] text-ink-3">As of {formatDate(data?.asOf)}</span>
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
            {ageingBasisText(data?.basis, data?.supplier?.creditDays)} A payment settles the bills it names first; debit notes and what stays on account clear the oldest bills first (a builder&rsquo;s rule; Prakalya will confirm).
            {Number(totals?.unappliedCredit) > 0 && ` Debit notes and payments are ${formatMoney(totals?.unappliedCredit)} more than the bills, so the supplier owes you that much.`}
          </p>
        </Card>
      )}
      {body}
      <ul className="list-disc pl-5 text-[12px] text-ink-3" data-testid="outstanding-notes">
        {notes.slice(1).map((n) => (
          <li key={n}>{n}</li>
        ))}
        {notes.length === 0 && <li>Payment reminders are not available yet: they need a messaging provider.</li>}
      </ul>
    </ReportPage>
  );
}
