"use client";

import { useState } from "react";
import { isApiError, type CreditListRow } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Pagination, ReportPage, SearchInput, Segmented, formatInstantInZone, formatMoney, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { CREDIT_PAGE_SIZE, useCreditList } from "../queries";
import { ALL, CREDIT_MANAGE, CREDIT_OVERRIDE, CREDIT_VIEW, STATUS_ORDER, ageText, daysText, parseStatus, statusBadge } from "../utils";
import { CreditHistorySheet } from "./CreditHistorySheet";
import { CreditOverrideAskSheet } from "./CreditOverrideAskSheet";
import { CreditOverrideDialog } from "./CreditOverrideDialog";
import { CreditTermsSheet } from "./CreditTermsSheet";
import { UtilisationBar } from "./UtilisationBar";

const ZONE = "Asia/Kolkata";

type Panel = { kind: "terms" | "override" | "history" | "ask"; row: CreditListRow } | null;

/**
 * Customer credit limit (/wholesale/credit, PTY-07): every customer and retailer with their limit, credit days, what they owe
 * now, the credit left, how much of the limit is used, the age of their oldest open invoice and a status (OK, near the limit,
 * over it, overdue, or no limit). With party.credit.manage a row's "Change" sets the limit and days (with a reason); with
 * credit.override.grant "Override" lets one bill go above the limit until a time; "History" shows who changed what. A credit bill is checked against the limit, the
 * bill rules and (if the business turns it on) overdue bills when it is posted. The limit and days shown are the
 * customer's own, else their customer group's (a "from group" chip says so; PTY-12). Keyboard: "/" focuses search, Esc
 * clears it, Tab reaches every action, Esc closes the drawers.
 */
export function CreditLimitScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [status, setStatus] = useState<string>(ALL);
  const [page, setPage] = useState(0);
  const [panel, setPanel] = useState<Panel>(null);
  const list = useCreditList({ q, status: parseStatus(status) }, page);
  const ready = !permissions.isPending && !permissions.isError;
  const denied = (ready && !permissions.has(CREDIT_VIEW)) || (list.isError && isApiError(list.error) && list.error.status === 403);
  const canManage = ready && permissions.has(CREDIT_MANAGE);
  const canOverride = ready && permissions.has(CREDIT_OVERRIDE);
  const canAsk = ready && !canOverride && permissions.has("approval.credit.request");
  const header = { eyebrow: "Wholesale", title: "Customer credit limit", description: "What each customer may owe, what they owe now and how much credit is left." };

  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see customer credit. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const summary = list.data?.summary;
  const counts: Record<string, number | undefined> = { OK: summary?.okCount, NEAR_LIMIT: summary?.nearLimitCount, OVER_LIMIT: summary?.overLimitCount, OVERDUE: summary?.overdueCount, NO_LIMIT: summary?.noLimitCount };
  const statusOptions = [{ value: ALL, label: "All" }, ...STATUS_ORDER.map((s) => ({ value: s, label: counts[s] == null ? statusBadge(s).label : `${statusBadge(s).label} ${counts[s]}` }))];
  const filtered = Boolean(q) || status !== ALL;

  const filters = (
    <div className="flex flex-col gap-2 lg:flex-row lg:items-center" data-testid="credit-filters">
      <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search customer name, code or phone" label="Search customers" data-testid="credit-search" />
      <Segmented aria-label="Status" value={status} onValueChange={reset(setStatus)} options={statusOptions} />
    </div>
  );

  const actions = (r: CreditListRow) => (
    <span className="flex flex-wrap items-center gap-1">
      {canManage && (
        <Button variant="outline" size="sm" onClick={() => setPanel({ kind: "terms", row: r })} data-testid={`credit-change-${r.code ?? r.id}`} aria-label={`Change credit terms of ${r.name}`}>
          Change
        </Button>
      )}
      {canOverride && (r.creditLimit != null || r.status === "OVERDUE" || r.maxOpenBills != null || r.maxBillAgeDays != null) && (
        <Button variant="outline" size="sm" onClick={() => setPanel({ kind: "override", row: r })} data-testid={`credit-override-${r.code ?? r.id}`} aria-label={`Override the limit of ${r.name}`}>
          Override
        </Button>
      )}
      {canAsk && (r.creditLimit != null || r.status === "OVERDUE" || r.maxOpenBills != null || r.maxBillAgeDays != null) && (
        <Button variant="outline" size="sm" onClick={() => setPanel({ kind: "ask", row: r })} data-testid={`credit-ask-${r.code ?? r.id}`} aria-label={`Ask a manager to override the limit of ${r.name}`}>
          Ask a manager
        </Button>
      )}
      <Button variant="ghost" size="sm" onClick={() => setPanel({ kind: "history", row: r })} data-testid={`credit-history-${r.code ?? r.id}`} aria-label={`History of ${r.name}`}>
        History
      </Button>
    </span>
  );

  const columns: DataColumn<CreditListRow>[] = [
    {
      id: "customer",
      header: "Customer",
      track: "minmax(0,1.5fr)",
      cell: (r) => (
        <>
          <span className="block truncate text-[13.5px] font-medium text-ink">{r.name}</span>
          <span className="block truncate font-mono text-[12px] text-ink-3">{[r.code, r.type === "RETAILER" ? "Retailer" : "Customer"].filter(Boolean).join(" · ")}</span>
        </>
      ),
    },
    {
      id: "limit",
      header: "Credit limit",
      track: "minmax(0,1fr)",
      className: "text-right",
      cell: (r) => (
        <span className="block text-right tabular-nums">
          <span className="block text-[13.5px] text-ink">{r.creditLimit == null ? <span className="text-ink-3">No limit</span> : formatMoney(r.creditLimit)}</span>
          {r.creditDays != null && <span className="block text-[12px] text-ink-3">{daysText(r.creditDays)}</span>}
          <GroupChip row={r} />
        </span>
      ),
    },
    { id: "owes", header: "Owes now", track: "minmax(0,1fr)", className: "text-right", cell: (r) => <span className="block text-right text-[13.5px] tabular-nums text-ink">{formatMoney(r.outstanding)}</span> },
    {
      id: "left",
      header: "Credit left",
      track: "minmax(0,1fr)",
      className: "text-right",
      cell: (r) => (r.availableCredit == null ? <span className="block text-right text-ink-3">-</span> : <span className={`block text-right text-[13.5px] tabular-nums ${r.status === "OVER_LIMIT" ? "text-critical" : "text-ink"}`}>{formatMoney(r.availableCredit)}</span>),
    },
    { id: "used", header: "Used", track: "minmax(0,1.1fr)", cell: (r) => <UtilisationBar pct={r.utilisationPct} status={r.status} name={r.name ?? ""} /> },
    {
      id: "oldest",
      header: "Oldest invoice",
      track: "minmax(0,1fr)",
      cell: (r) => (
        <>
          <span className="block text-[13px] text-ink-2">{ageText(r.oldestInvoiceAgeDays) || "-"}</span>
          <span className="block text-[12px] text-ink-3">{billsText(r)}</span>
          {Number(r.overdueAmount) > 0 && <span className="block text-[12px] tabular-nums text-ink-3">{formatMoney(r.overdueAmount)} overdue</span>}
        </>
      ),
    },
    { id: "status", header: "Status", track: "minmax(0,0.9fr)", cell: (r) => <StatusCell row={r} /> },
    { id: "actions", header: "", track: "minmax(0,1.5fr)", cell: actions },
  ];

  const stacked = (r: CreditListRow) => (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{r.name}</span>
        <StatusCell row={r} />
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span>Owes <span className="tabular-nums text-ink-2">{formatMoney(r.outstanding)}</span></span>
        <span>Limit <span className="tabular-nums text-ink-2">{r.creditLimit == null ? "none" : formatMoney(r.creditLimit)}</span>{r.creditDays != null && <span>, {daysText(r.creditDays)}</span>}</span>
        <GroupChip row={r} />
        {r.availableCredit != null && <span>Left <span className="tabular-nums text-ink-2">{formatMoney(r.availableCredit)}</span></span>}
        {r.oldestInvoiceAgeDays != null && <span>{ageText(r.oldestInvoiceAgeDays)}</span>}
        <span>{billsText(r)}</span>
      </span>
      <UtilisationBar pct={r.utilisationPct} status={r.status} name={r.name ?? ""} />
      {actions(r)}
    </>
  );

  const body = list.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void list.refetch()} data-testid="credit-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(list.error, "Couldn't load the customers.")}
    </Callout>
  ) : (
    <DataList items={list.data?.items ?? []} getKey={(r) => r.id ?? ""} columns={columns} stacked={stacked} loading={list.isPending} emptyTitle={filtered ? "No customers match." : "No customers yet. Add a customer first, then set their credit limit here."} data-testid="credit-list" />
  );

  const notes = list.data?.notes ?? [];
  return (
    <>
      <ReportPage
        {...header}
        filters={filters}
        footer={
          <div className="flex flex-col gap-3">
            <Pagination page={page} size={CREDIT_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="customers" />
            <ul className="list-disc pl-5 text-[12.5px] text-ink-3" data-testid="credit-notes">
              {notes.map((n) => (
                <li key={n}>{n}</li>
              ))}
            </ul>
          </div>
        }
      >
        {body}
      </ReportPage>
      <CreditTermsSheet row={panel?.kind === "terms" ? panel.row : null} open={panel?.kind === "terms"} onOpenChange={(o) => !o && setPanel(null)} />
      <CreditOverrideDialog row={panel?.kind === "override" ? panel.row : null} limits={list.data?.limits} open={panel?.kind === "override"} onOpenChange={(o) => !o && setPanel(null)} />
      <CreditOverrideAskSheet row={panel?.kind === "ask" ? panel.row : null} onClose={() => setPanel(null)} />
      <CreditHistorySheet row={panel?.kind === "history" ? panel.row : null} open={panel?.kind === "history"} onOpenChange={(o) => !o && setPanel(null)} />
    </>
  );
}

/** "2 open of 5 · pays in 18 days": the bill rules and the customer's payment habit. */
function billsText(r: CreditListRow): string {
  const bills = `${r.openBills ?? 0} open${r.maxOpenBills == null ? "" : ` of ${r.maxOpenBills}`}`;
  return [bills, r.maxBillAgeDays == null ? "" : `age limit ${r.maxBillAgeDays} days`, r.averagePaymentDays == null ? "" : `pays in ${r.averagePaymentDays} days`].filter(Boolean).join(" · ");
}

/** "from group Hospitals" when the limit or the days shown are the customer group's, not the customer's own (PTY-12). */
function GroupChip({ row }: { row: CreditListRow }) {
  if (!row.groupName || (row.creditLimitSource !== "GROUP" && row.creditDaysSource !== "GROUP")) return null;
  return (
    <span className="mt-0.5 block" data-testid={`credit-group-chip-${row.code ?? row.id}`}>
      <Badge tint="slate">from group {row.groupName}</Badge>
    </span>
  );
}

function StatusCell({ row }: { row: CreditListRow }) {
  const badge = statusBadge(row.status);
  return (
    <span className="flex flex-col items-start gap-1">
      <Badge tint={badge.tint}>{badge.label}</Badge>
      {row.override && (
        <span className="text-[11.5px] text-ink-3" data-testid={`credit-override-badge-${row.code ?? row.id}`}>
          Override until {formatInstantInZone(row.override.validUntil, ZONE)}
        </span>
      )}
    </span>
  );
}
