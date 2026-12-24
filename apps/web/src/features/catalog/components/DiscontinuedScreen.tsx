"use client";

import Link from "next/link";
import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";
import type { DiscontinuedItem } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, ConfirmDialog, EmptyState, ListPage, PageHeader, Pagination, SearchInput, Skeleton, cn, formatDate } from "@marunthagam/ui";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { VERSION_CONFLICT_TEXT, isForbidden, isVersionConflict } from "../discontinued";
import { DISCONTINUED_PAGE_SIZE, useDiscontinuedItems, useResumeItem } from "../queries";
import { MIN_SEARCH, itemHref, searchTerm } from "../utils";
import { DiscontinueDialog } from "./DiscontinueDialog";

const MEDICINES = "/masters/items/";
const COLUMNS = "grid-cols-[minmax(0,1.8fr)_minmax(0,1.3fr)_104px_minmax(0,1.8fr)_minmax(0,1.4fr)_auto]";

/** What is built and what is not, said plainly (rules are the developer's until the business analyst confirms them). */
const RULES = [
  "A discontinued medicine stays in use and in search, with a Discontinued badge.",
  "The date can't be in the future and the reason is 3 to 200 characters.",
  "The replacement is optional: another active medicine that is not itself discontinued.",
];
const NOT_BUILT = ["Blocking new purchases and purchase orders", "Blocking sales at the counter", "The \"returns allowed\" setting"];

type Dialog = { row?: DiscontinuedItem } | null;

/**
 * Discontinued items (/masters/items/discontinued, CAT-28): medicines the pharmacy no longer buys, with the date, the reason
 * and an optional replacement. Search (2+ letters), server paging. With catalog.item.discontinue you can mark a medicine,
 * edit a row or put it back in use; reading needs catalog.item.view. Today this only flags and records: no purchase, order
 * or sale exists yet to block, and the page says so. Rules are provisional until the business analyst confirms them.
 */
export function DiscontinuedScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const [dialog, setDialog] = useState<Dialog>(null);
  const [resuming, setResuming] = useState<DiscontinuedItem | null>(null);
  const [resumeError, setResumeError] = useState<string | null>(null);
  // The dialogs open from code, not a trigger, so focus goes back to whatever opened them by hand.
  const opener = useRef<HTMLElement | null>(null);
  const remember = () => {
    opener.current = document.activeElement instanceof HTMLElement ? document.activeElement : null;
  };
  const restoreFocus = () => requestAnimationFrame(() => opener.current?.isConnected && opener.current.focus());
  const resume = useResumeItem();
  const list = useDiscontinuedItems(q, page);
  const canChange = permissions.has("catalog.item.discontinue");

  // A new search starts on the first page.
  useEffect(() => setPage(0), [q]);

  const header = (actions?: React.ReactNode) => (
    <PageHeader eyebrow={<Link href={MEDICINES} className="hover:text-ink">Medicines</Link>} title="Discontinued items" description="Medicines you no longer buy, with the reason and what replaces them." className="mb-0" actions={actions} />
  );

  if (!permissions.isPending && !permissions.isError && !permissions.has("catalog.item.view")) {
    return (
      <div className="flex flex-col gap-4">
        {header()}
        <Callout tone="warning">You don&rsquo;t have access to the medicines. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const confirmResume = async () => {
    if (!resuming?.id) return;
    setResumeError(null);
    try {
      await resume.mutateAsync({ id: resuming.id, version: resuming.version ?? 0 });
      toast.success(`${resuming.name} is back in use.`);
      setResuming(null);
      restoreFocus();
    } catch (e) {
      setResumeError(isVersionConflict(e) ? VERSION_CONFLICT_TEXT : isForbidden(e) ? "You don't have permission to put medicines back in use." : problemMessage(e, "Couldn't put this medicine back in use."));
    }
  };

  const tooShort = search.trim().length > 0 && search.trim().length < MIN_SEARCH;
  const denied = list.isError && isForbidden(list.error);
  const rows = list.data?.items ?? [];

  return (
    <>
      <ListPage
        eyebrow={<Link href={MEDICINES} className="hover:text-ink">Medicines</Link>}
        title="Discontinued items"
        description="Medicines you no longer buy, with the reason and what replaces them."
        actions={canChange && <Button onClick={() => { remember(); setDialog({}); }} data-testid="mark-discontinued">Mark a medicine discontinued</Button>}
        toolbar={<SearchInput value={search} onChange={setSearch} placeholder="Search name, salt or code" label="Search discontinued medicines" data-testid="discontinued-search" className="sm:w-[380px]" />}
        hint={tooShort ? `Type at least ${MIN_SEARCH} letters to search.` : undefined}
        footer={!list.isError && <Pagination page={page} size={DISCONTINUED_PAGE_SIZE} totalItems={list.data?.totalItems ?? 0} totalPages={list.data?.totalPages ?? 0} onPageChange={setPage} busy={list.isFetching} noun="medicines" />}
      >
        {denied ? (
          <Callout tone="warning">You don&rsquo;t have access to the medicines. Ask the business owner if you need it.</Callout>
        ) : list.isError ? (
          <Callout
            tone="critical"
            action={
              <Button variant="outline" size="sm" onClick={() => void list.refetch()}>
                Try again
              </Button>
            }
          >
            {problemMessage(list.error, "Couldn't load the discontinued medicines.")}
          </Callout>
        ) : (
          <DiscontinuedList rows={rows} loading={list.isPending} filtered={Boolean(q)} canChange={canChange} onEdit={(row) => { remember(); setDialog({ row }); }} onResume={(row) => { remember(); setResumeError(null); setResuming(row); }} />
        )}
      </ListPage>

      <div className="mt-6 grid gap-4 lg:grid-cols-2">
        <Card className="flex flex-col gap-2" data-testid="discontinued-rules">
          <h2 className="text-[13.5px] font-medium text-ink">How this works</h2>
          <ul className="list-disc pl-5 text-[13px] text-ink-2">
            {RULES.map((r) => (
              <li key={r}>{r}</li>
            ))}
          </ul>
          <p className="text-[13px] text-ink-3">These rules are waiting for the business analyst to confirm them.</p>
        </Card>
        <Card className="flex flex-col gap-2" data-testid="discontinued-not-built">
          <h2 className="text-[13.5px] font-medium text-ink">Not built yet</h2>
          <ul className="list-disc pl-5 text-[13px] text-ink-2">
            {NOT_BUILT.map((n) => (
              <li key={n}>{n}</li>
            ))}
          </ul>
          <p className="text-[13px] text-ink-3">There are no purchases, orders or sales yet, so today this only flags and records the medicine.</p>
        </Card>
      </div>

      {dialog && <DiscontinueDialog key={dialog.row?.id ?? "new"} row={dialog.row} onClose={() => { setDialog(null); restoreFocus(); }} />}
      <ConfirmDialog
        open={Boolean(resuming)}
        onOpenChange={(o) => { if (!o) { setResuming(null); restoreFocus(); } }}
        title="Put back in use?"
        description={
          <>
            {resuming?.name} will lose its Discontinued badge, and its reason and replacement will be cleared.
            {resumeError && <span className="mt-2 block text-critical" role="alert">{resumeError}</span>}
          </>
        }
        confirmLabel="Put back in use"
        pending={resume.isPending}
        onConfirm={() => void confirmResume()}
      />
    </>
  );
}

/** Columns from 1024 px; below that each medicine takes a few lines so nothing is cut or scrolls sideways. */
function DiscontinuedList({ rows, loading, filtered, canChange, onEdit, onResume }: { rows: DiscontinuedItem[]; loading: boolean; filtered: boolean; canChange: boolean; onEdit: (row: DiscontinuedItem) => void; onResume: (row: DiscontinuedItem) => void }) {
  const wide = useMediaQuery("(min-width: 1024px)");
  if (loading) {
    return (
      <div className="flex flex-col gap-2" aria-busy="true" aria-label="Loading">
        {[0, 1, 2].map((i) => (
          <Skeleton key={i} className="h-12" />
        ))}
      </div>
    );
  }
  if (rows.length === 0) {
    return <EmptyState className="rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" title={filtered ? "No discontinued medicine matches." : "No discontinued medicines."} />;
  }
  return (
    <div className="overflow-hidden rounded-tile shadow-[inset_0_0_0_1px_var(--line)]">
      {wide && (
        <div className={cn("grid gap-3 border-b border-line bg-side px-4 py-2 text-[12.5px] font-medium text-ink-3", COLUMNS)} aria-hidden="true">
          <span>Medicine</span>
          <span>Manufacturer</span>
          <span>Discontinued</span>
          <span>Reason</span>
          <span>Replacement</span>
          <span className="w-[200px]" />
        </div>
      )}
      <ul className="flex flex-col divide-y divide-line" data-testid="discontinued-list">
        {rows.map((row) => (
          <li key={row.id} className={cn("px-4 py-2.5", wide ? cn("grid min-h-12 items-center gap-3", COLUMNS) : "flex flex-col gap-1.5")} data-testid="discontinued-row">
            <span className="flex min-w-0 flex-wrap items-center gap-x-2">
              {row.id ? (
                <Link href={itemHref(row.id)} className="text-[13.5px] font-medium text-ink underline-offset-2 hover:underline" title="Medicine details">
                  {row.name}
                </Link>
              ) : (
                <span className="text-[13.5px] font-medium text-ink">{row.name}</span>
              )}
              {row.active === false && <Badge tint="slate">Inactive</Badge>}
              {row.code && <span className="font-mono text-[12px] text-ink-4">{row.code}</span>}
            </span>
            {wide ? (
              <>
                <span className="truncate text-[13px] text-ink-2">{row.manufacturerName ?? "—"}</span>
                <span className="text-[13px] tabular-nums text-ink-2">{row.discontinuedAt ? formatDate(row.discontinuedAt) : "—"}</span>
                <span className="text-[13px] break-words text-ink-2">{row.reason ?? "—"}</span>
                <span className="min-w-0 text-[13px] text-ink-2">
                  <Replacement row={row} />
                </span>
              </>
            ) : (
              <>
                <span className="text-[12.5px] text-ink-3">
                  {[row.manufacturerName, row.discontinuedAt ? `Discontinued ${formatDate(row.discontinuedAt)}` : undefined].filter(Boolean).join(" · ")}
                </span>
                <span className="text-[13px] break-words text-ink-2">{row.reason}</span>
                {row.replacement?.id && (
                  <span className="text-[13px] text-ink-2">
                    Use instead: <Replacement row={row} />
                  </span>
                )}
              </>
            )}
            {canChange && (
              <span className="flex flex-wrap items-center gap-1 sm:justify-end">
                <Button variant="ghost" size="sm" onClick={() => onEdit(row)} aria-label={`Edit ${row.name}`}>
                  Edit
                </Button>
                <Button variant="ghost" size="sm" onClick={() => onResume(row)} aria-label={`Put ${row.name} back in use`}>
                  Put back in use
                </Button>
              </span>
            )}
          </li>
        ))}
      </ul>
    </div>
  );
}

function Replacement({ row }: { row: DiscontinuedItem }) {
  if (!row.replacement?.id) return <span className="text-ink-4">{"—"}</span>;
  return (
    <Link href={itemHref(row.replacement.id)} className="underline-offset-2 hover:underline" title="Replacement details">
      {row.replacement.name}
    </Link>
  );
}
