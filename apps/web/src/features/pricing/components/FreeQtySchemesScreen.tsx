"use client";

import { useState } from "react";
import type { FreeQtyScheme } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Field, Pagination, ReportPage, SearchInput, Segmented, Select, formatDate, isoDateInZone, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { isSearchTooShort } from "@/features/inventory/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { SCHEME_PAGE_SIZE, useFreeQtySchemes } from "../queries";
import { ANY, SCHEME_MANAGE, SCHEME_VIEW, STATE_FILTER_OPTIONS, USE_FILTER_OPTIONS, parseState, parseUse, schemeText, schemeUseLabel, stateBadge } from "../utils";
import { SchemeDialog } from "./SchemeDialog";

/** The pharmacy's calendar day, for a new scheme's first day (the API decides the states with the same zone). */
const BUSINESS_ZONE = "Asia/Kolkata";

/**
 * Free quantity management (/wholesale/free-quantity, PRC-04): "buy 10, get 1 free" schemes per medicine, for sales,
 * purchases or both, between two dates. Filters: search (medicine name or code), state (Running / Upcoming / Ended /
 * Off) and use. With pricing.scheme.manage a row opens the change dialog (switch off there) and "Add scheme" adds one.
 * Invoices don't apply schemes yet. Keyboard: "/" focuses search, Esc clears it, rows are buttons, Esc closes dialogs.
 */
export function FreeQtySchemesScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [state, setState] = useState<string>(ANY);
  const [use, setUse] = useState<string>(ANY);
  const [page, setPage] = useState(0);
  const [dialog, setDialog] = useState<{ open: boolean; row: FreeQtyScheme | null }>({ open: false, row: null });
  const schemes = useFreeQtySchemes({ q, state: parseState(state), use: parseUse(use) }, page);
  const ready = !permissions.isPending && !permissions.isError;
  const denied = ready && !permissions.has(SCHEME_VIEW);
  const canManage = ready && permissions.has(SCHEME_MANAGE);
  const today = isoDateInZone(BUSINESS_ZONE);

  const header = { eyebrow: "Wholesale", title: "Free quantity", description: "Buy-and-get-free schemes per medicine, for sales and purchases." };

  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see schemes. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const filtered = Boolean(q) || state !== ANY || use !== ANY;

  const filters = (
    <div className="flex flex-col gap-3" data-testid="scheme-filters">
      <div className="flex flex-col gap-2 lg:flex-row lg:items-center">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine name or code" label="Search schemes" data-testid="scheme-list-search" />
        <Segmented aria-label="State" value={state} onValueChange={reset(setState)} options={STATE_FILTER_OPTIONS} />
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
      <div className="sm:max-w-[260px]">
        <Field label="Used on">
          <Select value={use} onValueChange={reset(setUse)} options={USE_FILTER_OPTIONS} />
        </Field>
      </div>
    </div>
  );

  const body = schemes.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void schemes.refetch()} data-testid="scheme-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(schemes.error, "Couldn't load the schemes.")}
    </Callout>
  ) : (
    <DataList
      items={schemes.data?.items ?? []}
      getKey={(s) => s.id ?? ""}
      columns={COLUMNS}
      stacked={stacked}
      onSelect={canManage ? (row) => setDialog({ open: true, row }) : undefined}
      loading={schemes.isPending}
      emptyTitle={filtered ? "No schemes match." : "No free-quantity schemes yet."}
      data-testid="scheme-list"
    />
  );

  return (
    <>
      <ReportPage
        {...header}
        actions={
          canManage ? (
            <Button onClick={() => setDialog({ open: true, row: null })} data-testid="scheme-add">
              Add scheme
            </Button>
          ) : undefined
        }
        filters={filters}
        footer={
          <div className="flex flex-col gap-3">
            <Pagination page={page} size={SCHEME_PAGE_SIZE} totalItems={schemes.data?.totalItems ?? 0} totalPages={schemes.data?.totalPages ?? 0} onPageChange={setPage} busy={schemes.isFetching} noun="schemes" />
            <p className="text-[12.5px] text-ink-3" data-testid="scheme-rule-note">
              Free stock counts only for whole slabs bought (25 under buy 10, get 1 = 2 free). Rules to be confirmed; invoices don&rsquo;t apply schemes yet.
            </p>
          </div>
        }
      >
        {body}
      </ReportPage>
      <SchemeDialog row={dialog.row} open={dialog.open} onOpenChange={(open) => setDialog((d) => ({ ...d, open }))} today={today} />
    </>
  );
}

function StateBadge({ scheme }: { scheme: FreeQtyScheme }) {
  const badge = stateBadge(scheme.state);
  return <Badge tint={badge.tint}>{badge.label}</Badge>;
}

function datesText(s: FreeQtyScheme): string {
  const from = s.validFrom ? formatDate(s.validFrom) : "";
  return s.validTo ? `${from} – ${formatDate(s.validTo)}` : `From ${from}`;
}

const COLUMNS: DataColumn<FreeQtyScheme>[] = [
  {
    id: "item",
    header: "Medicine",
    track: "minmax(0,1.8fr)",
    cell: (s) => (
      <>
        <span className="block truncate text-[13.5px] font-medium text-ink">{s.itemName}</span>
        {s.itemCode && <span className="block font-mono text-[12px] text-ink-3">{s.itemCode}</span>}
      </>
    ),
  },
  { id: "scheme", header: "Scheme", track: "minmax(0,1.3fr)", cell: (s) => <span className="tabular-nums text-ink">{schemeText(s.buyQty, s.freeQty)}</span> },
  { id: "use", header: "Used on", track: "minmax(0,1fr)", cell: (s) => <span className="text-ink-2">{schemeUseLabel(s.appliesTo)}</span> },
  { id: "dates", header: "Dates", track: "minmax(0,1.3fr)", cell: (s) => <span className="tabular-nums text-ink-2">{datesText(s)}</span> },
  { id: "state", header: "State", track: "100px", cell: (s) => <StateBadge scheme={s} /> },
];

function stacked(s: FreeQtyScheme) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{s.itemName}</span>
        <StateBadge scheme={s} />
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span className="text-ink-2">{schemeText(s.buyQty, s.freeQty)}</span>
        <span>{schemeUseLabel(s.appliesTo)}</span>
        <span className="tabular-nums">{datesText(s)}</span>
      </span>
    </>
  );
}
