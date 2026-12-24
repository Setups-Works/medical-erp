"use client";

import { useEffect, useState } from "react";
import { toast } from "sonner";
import { isApiError } from "@marunthagam/api-client";
import type { CollectionSheetDetail } from "@marunthagam/api-client";
import { Badge, Button, Callout, DatePicker, EmptyState, Field, FilterBar, ListPage, Pagination, SearchInput, Segmented, Select, Skeleton, Table, TBody, Td, Th, THead, Tr, formatDate, formatMoney } from "@marunthagam/ui";
import { MIN_SEARCH, searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { COLLECTION_PAGE_SIZE, useCollectionOptions, useCollectionSheets } from "../queries";
import { COLLECTION_MANAGE, COLLECTION_VIEW, NOT_BUILT_NOTE, STATUSES, sheetStatus } from "../utils";
import { CollectionReport } from "./CollectionReport";
import { NewSheetDialog } from "./NewSheetDialog";
import { SheetActionDialog, type SheetAction } from "./SheetActionDialog";
import { SheetDrawer } from "./SheetDrawer";

const ALL = "ALL";

/**
 * Collection tagging (/wholesale/collections, WHS-21): numbered sheets that hand a set of unpaid bills to a salesman or
 * collector, the collections they bring back noted bill by bill, and a report of assigned vs collected. Filters: status,
 * collector, text (sheet number or collector, 2+ letters) and date. A row opens the sheet, which prints as the
 * collector's list. Needs payment.collection.view; payment.collection.manage creates and changes sheets. The API checks every call.
 */
export function CollectionsScreen() {
  const permissions = usePermissions();
  const canView = permissions.has(COLLECTION_VIEW);
  const canManage = permissions.has(COLLECTION_MANAGE);
  const [view, setView] = useState("sheets");
  const [status, setStatus] = useState(ALL);
  const [salesmanId, setSalesmanId] = useState(ALL);
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [page, setPage] = useState(0);
  const sheets = useCollectionSheets({ status: status === ALL ? undefined : status, salesmanId: salesmanId === ALL ? undefined : salesmanId, q, from: from || undefined, to: to || undefined }, page, canView || permissions.isPending);
  const options = useCollectionOptions(canView);
  const [creating, setCreating] = useState(false);
  const [openId, setOpenId] = useState<string | null>(null);
  const [action, setAction] = useState<{ sheet: CollectionSheetDetail; action: SheetAction } | null>(null);
  const denied = (!permissions.isPending && !permissions.isError && !canView) || (sheets.isError && isApiError(sheets.error) && sheets.error.status === 403);

  useEffect(() => setPage(0), [q, status, salesmanId, from, to]);

  const header = { eyebrow: "Wholesale", title: "Collection tagging", description: "Hand unpaid bills to a salesman or collector, note what they bring back, and see assigned against collected." };
  const rows = sheets.data?.items ?? [];
  const filtered = Boolean(q || from || to || status !== ALL || salesmanId !== ALL);
  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const statusOptions = [{ value: ALL, label: "All" }, ...(options.data?.statuses?.length ? options.data.statuses : STATUSES).map((s) => ({ value: s, label: sheetStatus(s).label }))];
  const toggle = <Segmented aria-label="View" value={view} onValueChange={setView} options={[{ value: "sheets", label: "Sheets" }, { value: "report", label: "Assigned vs collected" }]} />;
  const newButton = canManage ? <Button onClick={() => setCreating(true)} data-testid="col-new">New collection sheet</Button> : undefined;

  if (denied) {
    return (
      <ListPage {...header}>
        <div data-testid="col-denied">
          <Callout tone="warning">You don&rsquo;t have permission to see collection sheets. Ask the business owner if you need it.</Callout>
        </div>
      </ListPage>
    );
  }
  if (view === "report") {
    return (
      <ListPage {...header} actions={newButton} toolbar={toggle}>
        <CollectionReport />
      </ListPage>
    );
  }

  return (
    <>
      <ListPage
        {...header}
        actions={newButton}
        toolbar={
          <>
            {toggle}
            <SearchInput value={search} onChange={setSearch} placeholder="Search sheet number or collector" label="Search collection sheets" data-testid="col-search" />
            <Segmented aria-label="Status" value={status} onValueChange={setStatus} options={statusOptions} />
          </>
        }
        hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
        footer={<Pagination page={page} size={COLLECTION_PAGE_SIZE} totalItems={sheets.data?.totalItems ?? 0} totalPages={sheets.data?.totalPages ?? 0} onPageChange={setPage} busy={sheets.isFetching} noun="sheets" />}
      >
        <FilterBar canClear={Boolean(from || to || salesmanId !== ALL)} onClear={() => { setFrom(""); setTo(""); setSalesmanId(ALL); }} data-testid="col-filters">
          <Field label="Collector" optional>
            <Select value={salesmanId} onValueChange={setSalesmanId} options={[{ value: ALL, label: "Everyone" }, ...(options.data?.salesmen ?? []).map((s) => ({ value: s.id ?? "", label: s.name ?? "" }))]} />
          </Field>
          <Field label="Sheet from" optional><DatePicker value={from} onChange={setFrom} max={to || undefined} placeholder="Any date" /></Field>
          <Field label="Sheet to" optional><DatePicker value={to} onChange={setTo} min={from || undefined} placeholder="Any date" /></Field>
        </FilterBar>
        {sheets.isError ? (
          <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void sheets.refetch()}>Try again</Button>}>{problemMessage(sheets.error, "Couldn't load the collection sheets.")}</Callout>
        ) : sheets.isPending ? (
          <Skeleton className="h-40" />
        ) : rows.length === 0 ? (
          <div data-testid="col-empty"><EmptyState title={filtered ? "No sheets match. Change or clear the filters." : canManage ? "No collection sheets yet. Create one to hand unpaid bills to a collector." : "No collection sheets yet."} /></div>
        ) : (
          <Table aria-label="Collection sheets" data-testid="col-list">
            <THead>
              <tr>
                <Th>Sheet</Th>
                <Th>Date</Th>
                <Th>Collector</Th>
                <Th numeric>Bills</Th>
                <Th numeric>Assigned</Th>
                <Th numeric>Collected</Th>
                <Th numeric>Left</Th>
                <Th>Status</Th>
              </tr>
            </THead>
            <TBody>
              {rows.map((r) => {
                const st = sheetStatus(r.status);
                return (
                  <Tr key={r.id} onClick={() => setOpenId(r.id ?? null)} className="cursor-pointer" data-testid="col-row">
                    <Td><Button type="button" variant="ghost" size="sm" className="font-mono text-[12.5px]" onClick={(e) => { e.stopPropagation(); setOpenId(r.id ?? null); }}>{r.docNo}</Button></Td>
                    <Td>{formatDate(r.sheetDate)}</Td>
                    <Td>{r.salesmanName}</Td>
                    <Td numeric>{r.lineCount}</Td>
                    <Td numeric>{formatMoney(r.assigned)}</Td>
                    <Td numeric>{formatMoney(r.collected)}</Td>
                    <Td numeric>{formatMoney(r.remaining)}</Td>
                    <Td><Badge tint={st.tint}>{st.label}</Badge></Td>
                  </Tr>
                );
              })}
            </TBody>
          </Table>
        )}
        <p className="text-[12.5px] text-ink-3" data-testid="col-not-built">{NOT_BUILT_NOTE}</p>
      </ListPage>

      <NewSheetDialog open={creating} onClose={() => setCreating(false)} onCreated={(id, docNo) => { setCreating(false); setOpenId(id); toast.success(`Sheet ${docNo} created.`); }} />
      <SheetDrawer id={openId} onClose={() => setOpenId(null)} canManage={canManage} onAction={(sheet, a) => setAction({ sheet, action: a })} />
      {action && (
        <SheetActionDialog
          sheet={action.sheet}
          action={action.action}
          onClose={() => setAction(null)}
          onDone={(message) => {
            const closing = action.action.kind === "close" || action.action.kind === "cancel";
            setAction(null);
            if (closing) setOpenId(null);
            toast.success(message);
          }}
        />
      )}
    </>
  );
}
