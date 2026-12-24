"use client";

import { useEffect, useState } from "react";
import { isApiError } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, FilterBar, ListPage, Pagination, SearchInput, Segmented, formatCount, StatStrip } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { usePermissions } from "@/hooks/usePermissions";
import { DEBIT_NOTE_PAGE_SIZE, useDebitNoteOptions, useDebitNotes } from "../debitNoteQueries";
import { returnErrorMessage, returnStatus } from "../utils";
import { DebitNoteDrawer } from "./DebitNoteDrawer";
import { DebitNotesList } from "./DebitNotesList";

const ALL = "ALL";

/**
 * Debit notes (/purchase/debit-notes, RET-03): what has been debited to suppliers, newest first, filtered by status,
 * text (note number or supplier name, 2+ letters) and note date, with server paging; a row opens a read-only drawer.
 * Needs returns.debitnote.view; the API checks every call. "/" focuses search. A note is raised by posting a purchase return.
 */
export function DebitNotesScreen() {
  const permissions = usePermissions();
  const area = useDocEyebrow("Purchase");
  const canView = permissions.has("returns.debitnote.view");
  const [status, setStatus] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const notes = useDebitNotes({ status: status === ALL ? undefined : status, q, from: from || undefined, to: to || undefined }, page, canView || permissions.isPending);
  const options = useDebitNoteOptions(canView);
  const nAll = useDebitNotes({}, 0, canView);
  const nPosted = useDebitNotes({ status: "POSTED" }, 0, canView);
  const nCancelled = useDebitNotes({ status: "CANCELLED" }, 0, canView);
  const counts: Record<string, number | undefined> = { ALL: nAll.data?.totalItems, POSTED: nPosted.data?.totalItems, CANCELLED: nCancelled.data?.totalItems };
  const [openId, setOpenId] = useState<string | null>(null);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (notes.isError && isApiError(notes.error) && notes.error.status === 403);

  useEffect(() => setPage(0), [q, status, from, to]);

  const statusOptions = [{ value: ALL, label: "All" }, ...(options.data?.statuses ?? []).map((s) => ({ value: s, label: returnStatus(s).label }))];
  const filtered = Boolean(q || status !== ALL || from || to);
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const header = { eyebrow: area, title: "Debit notes" };

  if (denied) {
    return (
      <ListPage {...header}>
        <div data-testid="dn-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see debit notes. Ask the business owner if you need it.</Callout>
        </div>
      </ListPage>
    );
  }

  return (
    <>
      <ListPage
        {...header}
        figures={<StatStrip data-testid="dn-figures" stats={[
          { label: "Posted", value: counts.POSTED === undefined ? undefined : formatCount(counts.POSTED), hint: "debit notes standing" },
          { label: "Cancelled", value: counts.CANCELLED === undefined ? undefined : formatCount(counts.CANCELLED), hint: "withdrawn" },
          { label: "All notes", value: counts.ALL === undefined ? undefined : formatCount(counts.ALL), hint: "every supplier" },
        ]} />}
        toolbar={
          <>
            <SearchInput value={search} onChange={setSearch} placeholder="Search debit note number or supplier" label="Search debit notes" data-testid="dn-search" />
            <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={statusOptions.map((o) => ({ ...o, count: counts[o.value] }))} />
          </>
        }
        hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
        footer={<Pagination page={page} size={DEBIT_NOTE_PAGE_SIZE} totalItems={notes.data?.totalItems ?? 0} totalPages={notes.data?.totalPages ?? 0} onPageChange={setPage} busy={notes.isFetching} noun="debit notes" />}
        note={
          <span data-testid="dn-not-built">
          A debit note is raised when a purchase return is posted.
          </span>
        }
      >
        <FilterBar canClear={Boolean(from || to)} onClear={() => { setFrom(""); setTo(""); }}>
          <Field label="Dated from" optional>
            <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
          </Field>
          <Field label="Dated to" optional>
            <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
          </Field>
        </FilterBar>
        {notes.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void notes.refetch()} data-testid="dn-retry">
                Try again
              </Button>
            }
          >
            {returnErrorMessage(notes.error, "Couldn't load the debit notes.")}
          </Callout>
        ) : (
          <DebitNotesList rows={notes.data?.items ?? []} loading={notes.isPending} filtered={filtered} onOpen={(r) => setOpenId(r.id ?? null)} />
        )}
      </ListPage>

      <DebitNoteDrawer id={openId} onClose={() => setOpenId(null)} />
    </>
  );
}
