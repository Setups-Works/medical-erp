"use client";

import { useEffect, useState } from "react";
import { isApiError } from "@meno/api-client";
import { Button, Callout, DatePicker, Field, FilterBar, Pagination, ReportPage, SearchInput, Segmented, Select, formatCount, formatMoney } from "@meno/ui";
import { salesCreditNoteFilter } from "@meno/validation";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { usePermissions } from "@/hooks/usePermissions";
import { SALES_CREDIT_NOTE_PAGE_SIZE, useSalesCreditNoteOptions, useSalesCreditNotes } from "../salesCreditNoteQueries";
import { HEADER_ACTION_KEY, SALES_CREDIT_NOTE_PERMISSION, creditNoteActionLabel, isCreditNoteDateRangeError, salesCreditNoteErrorMessage } from "../salesCreditNoteUtils";
import { NOT_BUILT_YET } from "../salesReturnUtils";
import { returnStatus } from "../utils";
import { SalesCreditNoteDrawer } from "./SalesCreditNoteDrawer";
import { SalesCreditNotesList } from "./SalesCreditNotesList";

const ALL = "ALL";
const FALLBACK_STATUSES = ["DRAFT", "POSTED", "CANCELLED"];

/**
 * Credit notes (/sales/credit-notes, RET-02 "Customer adjustments"): the credit notes given to customers, newest first,
 * filtered by status and settlement (both lists come from the API), text (note number, customer name or sales return
 * number, 2+ letters) and note date, with server paging and the Credit notes / Net value / Drafts figures of the whole
 * filtered set. Zod `salesCreditNoteFilter` checks from <= to. A row opens a read-only drawer. Needs
 * returns.creditnote.view; the API checks every call. "/" focuses search. Not built yet: making a credit note, refund,
 * adjusting against outstanding, keeping it for future bills, printing and GST. Those are shown disabled with the API's
 * reason, so the list is empty until counter billing and returns exist.
 */
export function SalesCreditNotesScreen() {
  const permissions = usePermissions();
  const area = useDocEyebrow("Sales");
  const canView = permissions.has(SALES_CREDIT_NOTE_PERMISSION);
  const [status, setStatus] = useState(ALL);
  const [settle, setSettle] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const [openId, setOpenId] = useState<string | null>(null);

  const check = salesCreditNoteFilter.safeParse({ q: search, status: status === ALL ? "" : status, settleMode: settle === ALL ? "" : settle, from, to });
  const issue = (field: string) => (check.success ? undefined : check.error.issues.find((i) => i.path[0] === field)?.message);
  const datesOk = !issue("from") && !issue("to");
  const filter = { q, status: status === ALL ? undefined : status, settleMode: settle === ALL ? undefined : settle, from: from || undefined, to: to || undefined };
  const notes = useSalesCreditNotes(filter, page, (canView || permissions.isPending) && datesOk);
  const options = useSalesCreditNoteOptions(canView);
  const nAll = useSalesCreditNotes({}, 0, canView);
  const nDraft = useSalesCreditNotes({ status: "DRAFT" }, 0, canView);
  const nPosted = useSalesCreditNotes({ status: "POSTED" }, 0, canView);
  const nCancelled = useSalesCreditNotes({ status: "CANCELLED" }, 0, canView);
  const counts: Record<string, number | undefined> = { ALL: nAll.data?.totalItems, DRAFT: nDraft.data?.totalItems, POSTED: nPosted.data?.totalItems, CANCELLED: nCancelled.data?.totalItems };
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (notes.isError && isApiError(notes.error) && notes.error.status === 403);

  useEffect(() => setPage(0), [q, status, settle, from, to]);

  const data = notes.data;
  const actions = data?.actions ?? [];
  const header = {
    eyebrow: area,
    title: "Credit notes",
    actions: (
      <div className="flex flex-wrap items-center gap-2" data-testid="scn-header-actions">
        {actions
          .filter((a) => a.key === HEADER_ACTION_KEY)
          .map((a) => (
            <Button key={a.key} disabled={!a.available} title={a.available ? undefined : `${NOT_BUILT_YET}${a.reason ? `: ${a.reason}` : ""}`} data-testid={`scn-action-btn-${(a.key ?? "").toLowerCase()}`}>
              {creditNoteActionLabel(a.key)}
            </Button>
          ))}
      </div>
    ),
  };
  if (denied) {
    return (
      <ReportPage {...header} actions={undefined}>
        <div data-testid="scn-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see credit notes. Ask the business owner if you need it.</Callout>
        </div>
      </ReportPage>
    );
  }

  const statuses = options.data?.statuses?.length ? options.data.statuses : FALLBACK_STATUSES;
  const statusOptions = [{ value: ALL, label: "All" }, ...statuses.map((s) => ({ value: s, label: returnStatus(s).label }))];
  const settleOptions = [{ value: ALL, label: "Any settlement" }, ...(options.data?.settleModes ?? []).map((m) => ({ value: m.code ?? "", label: m.label ?? "" }))];
  const rows = data?.items ?? [];
  const showBranch = new Set(rows.map((r) => r.branchId)).size > 1;
  const filtered = Boolean(q || status !== ALL || settle !== ALL || from || to);
  const searchError = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const figures = data?.summary
    ? [
        { label: "Credit notes", value: formatCount(data.summary.noteCount ?? 0) },
        { label: "Net value", value: formatMoney(data.summary.netTotal ?? "0"), hint: "Posted credit notes only" },
        { label: "Drafts", value: formatCount(data.summary.draftCount ?? 0) },
      ]
    : undefined;

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-2 sm:flex-row sm:flex-wrap sm:items-center">
        <SearchInput value={search} onChange={setSearch} placeholder="Search note number, customer or return" label="Search credit notes" data-testid="scn-search" />
        <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={statusOptions.map((o) => ({ ...o, count: counts[o.value] }))} />
      </div>
      {searchError && <p className="text-[12.5px] text-ink-3">Type at least {MIN_SEARCH} letters to search.</p>}
      <FilterBar canClear={Boolean(from || to || settle !== ALL)} onClear={() => { setFrom(""); setTo(""); setSettle(ALL); }} data-testid="scn-filters">
        <Field label="Settlement" optional>
          <Select value={settle} onValueChange={setSettle} options={settleOptions} />
        </Field>
        <Field label="Dated from" optional error={issue("from")}>
          <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
        </Field>
        <Field label="Dated to" optional error={issue("to")}>
          <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
        </Field>
      </FilterBar>
    </div>
  );

  const body = !datesOk ? (
    <Callout tone="warning">{issue("from") ?? issue("to")}</Callout>
  ) : notes.isError ? (
    isCreditNoteDateRangeError(notes.error) ? (
      <div data-testid="scn-range-error">
        <Callout tone="warning">{salesCreditNoteErrorMessage(notes.error, "Pick a valid period.")}</Callout>
      </div>
    ) : (
      <Callout
        tone="critical"
        action={
          <Button variant="outline" size="sm" onClick={() => void notes.refetch()}>
            Try again
          </Button>
        }
      >
        {salesCreditNoteErrorMessage(notes.error, "Couldn't load the credit notes.")}
      </Callout>
    )
  ) : (
    <SalesCreditNotesList rows={rows} loading={notes.isPending} filtered={filtered} showBranch={showBranch} onOpen={(r) => setOpenId(r.id ?? null)} />
  );

  return (
    <>
      <ReportPage
        {...header}
        filters={filters}
        figures={figures}
        footer={<Pagination page={page} size={SALES_CREDIT_NOTE_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={notes.isFetching} noun="credit notes" />}
      >
        {body}
        <section className="flex flex-col gap-2" aria-label="Not built yet" data-testid="scn-actions">
          <h2 className="text-[13px] font-medium text-ink">{NOT_BUILT_YET}</h2>
          <ul className="flex flex-col gap-1">
            {actions.map((a) => (
              <li key={a.key} className="text-[12.5px] text-ink-3" data-testid={`scn-action-${(a.key ?? "").toLowerCase()}`}>
                <span className="font-medium text-ink-2">{creditNoteActionLabel(a.key)}</span>
                {a.reason ? `: ${a.reason}` : ""}
              </li>
            ))}
          </ul>
          <p className="mt-3 text-center text-[12px] text-ink-4" data-testid="scn-not-built">
            A credit note is raised by posting a sales return, where you choose refund, adjust against dues or carry forward. Printing is not built yet. This list is read only.
          </p>
        </section>
      </ReportPage>
      <SalesCreditNoteDrawer id={openId} onClose={() => setOpenId(null)} />
    </>
  );
}
