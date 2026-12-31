"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import type { GoodsReceiptDetail, GoodsReceiptSummary } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field, FilterBar, ListPage, Pagination, SearchInput, Segmented, formatCount, StatStrip } from "@marunthagam/ui";
import { GRN_DEFAULT_REASON_MAX } from "@marunthagam/validation";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useDocEyebrow } from "@/features/branches/useDocEyebrow";
import { NewButton } from "@/components/NewButton";
import { usePermissions } from "@/hooks/usePermissions";
import { GRN_PAGE_SIZE, useGoodsReceipts, useGrnOptions } from "../grnQueries";
import { GRN_STOCK_NOTE, NEW_GRN_HREF, grnErrorMessage, grnStatus, invoiceFromGrnHref } from "../grnUtils";
import { CancelGrnDialog, type GrnRef } from "./CancelGrnDialog";
import { GrnDrawer } from "./GrnDrawer";
import { GrnList } from "./GrnList";

const ALL = "ALL";
/** The statuses the API sends (GET /goods-receipts/options lists them for managers); a person who can only view uses the same two. */
const FALLBACK_STATUSES = ["DRAFT", "CANCELLED"];

/**
 * Goods received (/purchase/grn, PUR-03): notes of every branch newest first, filtered by status, text (note number,
 * challan number or supplier name, 2+ letters) and date, with server paging. A row opens a read-only drawer. People with
 * purchase.grn.manage can record a note (its own page) and cancel a draft (reason). Needs purchase.grn.view; the API
 * checks every call. "/" focuses search. A note moves no stock itself:
 * "Create invoice" (purchase.invoice.create) opens the purchase invoice filled from it, and posting that invoice does.
 * A draft note can be changed from its drawer until its check-in is completed.
 */
export function GoodsReceivedScreen() {
  const router = useRouter();
  const permissions = usePermissions();
  const area = useDocEyebrow("Purchase");
  const canView = permissions.has("purchase.grn.view");
  const canManage = permissions.has("purchase.grn.manage");
  const canInvoice = permissions.has("purchase.invoice.create");
  const [status, setStatus] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const filter = { status: status === ALL ? undefined : status, q, from: from || undefined, to: to || undefined };
  const notes = useGoodsReceipts(filter, page, canView || permissions.isPending);
  const options = useGrnOptions(canManage);
  const nAll = useGoodsReceipts({}, 0, canView);
  const nDraft = useGoodsReceipts({ status: "DRAFT" }, 0, canView);
  const nCancelled = useGoodsReceipts({ status: "CANCELLED" }, 0, canView);
  const counts: Record<string, number | undefined> = { ALL: nAll.data?.totalItems, DRAFT: nDraft.data?.totalItems, CANCELLED: nCancelled.data?.totalItems };
  const [openId, setOpenId] = useState<string | null>(null);
  const [cancelling, setCancelling] = useState<GrnRef | null>(null);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (notes.isError && isApiError(notes.error) && notes.error.status === 403);

  useEffect(() => setPage(0), [q, status, from, to]);

  const statuses = options.data?.statuses?.length ? options.data.statuses : FALLBACK_STATUSES;
  const statusOptions = [{ value: ALL, label: "All" }, ...statuses.map((s) => ({ value: s, label: grnStatus(s).label }))];
  const rows = notes.data?.items ?? [];
  const showBranch = new Set(rows.map((r) => r.branchId)).size > 1;
  const filtered = Boolean(q || status !== ALL || from || to);
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const ref = (n: GoodsReceiptSummary | GoodsReceiptDetail): GrnRef => ({ id: n.id ?? "", docNo: n.docNo ?? "", version: n.version ?? 0 });

  const header = {
    eyebrow: area,
    title: "Goods received",
    actions: canManage ? (
      <NewButton onClick={() => router.push(NEW_GRN_HREF)} data-testid="grn-new">
        New goods received note
      </NewButton>
    ) : undefined,
  };

  if (denied) {
    return (
      <ListPage {...header} actions={undefined}>
        <div data-testid="grn-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see goods received notes. Ask the business owner if you need it.</Callout>
        </div>
      </ListPage>
    );
  }

  return (
    <>
      <ListPage
        {...header}
        figures={<StatStrip data-testid="grn-figures" stats={[
          { label: "Drafts", value: counts.DRAFT === undefined ? undefined : formatCount(counts.DRAFT), hint: "saved notes" },
          { label: "Cancelled", value: counts.CANCELLED === undefined ? undefined : formatCount(counts.CANCELLED), hint: "not received" },
          { label: "All notes", value: counts.ALL === undefined ? undefined : formatCount(counts.ALL), hint: "every branch" },
        ]} />}
        toolbar={
          <>
            <SearchInput value={search} onChange={setSearch} placeholder="Search note, challan number or supplier" label="Search goods received notes" data-testid="grn-search" />
            <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={statusOptions.map((o) => ({ ...o, count: counts[o.value] }))} />
          </>
        }
        hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
        footer={<Pagination page={page} size={GRN_PAGE_SIZE} totalItems={notes.data?.totalItems ?? 0} totalPages={notes.data?.totalPages ?? 0} onPageChange={setPage} busy={notes.isFetching} noun="notes" />}
        note={
          <span data-testid="grn-stock-note">
          {GRN_STOCK_NOTE} A note can be changed until its check-in is completed.
          </span>
        }
      >
        <FilterBar canClear={Boolean(from || to)} onClear={() => { setFrom(""); setTo(""); }} data-testid="grn-dates">
          <Field label="Received from" optional>
            <DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" />
          </Field>
          <Field label="Received to" optional>
            <DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" />
          </Field>
        </FilterBar>
        {notes.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void notes.refetch()}>
                Try again
              </Button>
            }
          >
            {grnErrorMessage(notes.error, "Couldn't load the goods received notes.")}
          </Callout>
        ) : (
          <GrnList rows={rows} loading={notes.isPending} filtered={filtered} showBranch={showBranch} canManage={canManage} canInvoice={canInvoice} onInvoice={(r) => router.push(invoiceFromGrnHref(r.id ?? ""))} onOpen={(r) => setOpenId(r.id ?? null)} onCancel={(r) => setCancelling(ref(r))} />
        )}
      </ListPage>

      <GrnDrawer id={openId} onClose={() => setOpenId(null)} canManage={canManage} canInvoice={canInvoice} onCancel={(n) => setCancelling(ref(n))} />
      <CancelGrnDialog
        note={cancelling}
        reasonMax={options.data?.reasonMaxLength ?? GRN_DEFAULT_REASON_MAX}
        onClose={() => setCancelling(null)}
        onDone={(docNo) => {
          setCancelling(null);
          toast.success(`Goods received note ${docNo} cancelled.`);
        }}
      />
    </>
  );
}
