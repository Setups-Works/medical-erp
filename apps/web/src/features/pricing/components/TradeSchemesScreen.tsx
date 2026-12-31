"use client";

import { useState } from "react";
import type { TradeScheme } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, Field, Pagination, ReportPage, SearchInput, Segmented, Select, formatDate, formatMoney, isoDateInZone, type DataColumn } from "@marunthagam/ui";
import { searchTerm } from "@/features/catalog/utils";
import { isSearchTooShort } from "@/features/inventory/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { SCHEME_PAGE_SIZE, useTradeSchemes } from "../queries";
import { ANY, KIND_FILTER_OPTIONS, SCHEME_MANAGE, SCHEME_VIEW, STATE_FILTER_OPTIONS, benefitText, kindLabel, parseKind, parseState, stateBadge } from "../utils";
import { BillCheckDialog } from "./BillCheckDialog";
import { TradeSchemeDialog } from "./TradeSchemeDialog";

/** The pharmacy's calendar day, for a new scheme's first day (the API decides the states with the same zone). */
const BUSINESS_ZONE = "Asia/Kolkata";

/**
 * Trade schemes (/wholesale/schemes, PRC-05, PRC-10, WHS-08): scheme % per medicine, spend-based percentage or
 * free-goods schemes, each for everyone or one retailer (a retailer's own scheme replaces the general one). Filters:
 * search (scheme, medicine or retailer), state and kind. With pricing.scheme.manage a row opens the change dialog and
 * "Add scheme" adds one; "Check a bill" shows what would apply. Invoices don't apply schemes yet. Keyboard: rows are
 * buttons, Esc closes dialogs.
 */
export function TradeSchemesScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [state, setState] = useState<string>(ANY);
  const [kind, setKind] = useState<string>(ANY);
  const [page, setPage] = useState(0);
  const [dialog, setDialog] = useState<{ open: boolean; row: TradeScheme | null }>({ open: false, row: null });
  const [check, setCheck] = useState(false);
  const schemes = useTradeSchemes({ q, state: parseState(state), kind: parseKind(kind) }, page);
  const ready = !permissions.isPending && !permissions.isError;
  const denied = ready && !permissions.has(SCHEME_VIEW);
  const canManage = ready && permissions.has(SCHEME_MANAGE);
  const today = isoDateInZone(BUSINESS_ZONE);

  const header = { eyebrow: "Wholesale", title: "Trade schemes", description: "Scheme %, spend-based offers and retailer-wise overrides." };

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
  const filtered = Boolean(q) || state !== ANY || kind !== ANY;

  const filters = (
    <div className="flex flex-col gap-3" data-testid="trade-filters">
      <div className="flex flex-col gap-2 lg:flex-row lg:items-center">
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search scheme, medicine or retailer" label="Search schemes" data-testid="trade-list-search" />
        <Segmented aria-label="State" value={state} onValueChange={reset(setState)} options={STATE_FILTER_OPTIONS} />
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
      <div className="sm:max-w-[300px]">
        <Field label="Kind">
          <Select value={kind} onValueChange={reset(setKind)} options={KIND_FILTER_OPTIONS} />
        </Field>
      </div>
    </div>
  );

  const body = schemes.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void schemes.refetch()} data-testid="trade-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(schemes.error, "Couldn't load the schemes.")}
    </Callout>
  ) : (
    <DataList items={schemes.data?.items ?? []} getKey={(s) => s.id ?? ""} columns={COLUMNS} stacked={stacked} onSelect={canManage ? (row) => setDialog({ open: true, row }) : undefined} loading={schemes.isPending} emptyTitle={filtered ? "No schemes match." : "No trade schemes yet."} data-testid="trade-list" />
  );

  return (
    <>
      <ReportPage
        {...header}
        actions={
          <div className="flex gap-2">
            <Button variant="outline" onClick={() => setCheck(true)} data-testid="trade-check">
              Check a bill
            </Button>
            {canManage && (
              <Button onClick={() => setDialog({ open: true, row: null })} data-testid="trade-add">
                Add scheme
              </Button>
            )}
          </div>
        }
        filters={filters}
        footer={
          <div className="flex flex-col gap-3">
            <Pagination page={page} size={SCHEME_PAGE_SIZE} totalItems={schemes.data?.totalItems ?? 0} totalPages={schemes.data?.totalPages ?? 0} onPageChange={setPage} busy={schemes.isFetching} noun="schemes" />
            <p className="text-[12.5px] text-ink-3" data-testid="trade-rule-note">
              A retailer&rsquo;s own scheme replaces the general one; the highest spend reached wins; free goods are given once per bill. Rules to be confirmed; invoices don&rsquo;t apply schemes yet.
            </p>
          </div>
        }
      >
        {body}
      </ReportPage>
      <TradeSchemeDialog row={dialog.row} open={dialog.open} onOpenChange={(open) => setDialog((d) => ({ ...d, open }))} today={today} />
      <BillCheckDialog open={check} onOpenChange={setCheck} />
    </>
  );
}

function StateBadge({ scheme }: { scheme: TradeScheme }) {
  const badge = stateBadge(scheme.state);
  return <Badge tint={badge.tint}>{badge.label}</Badge>;
}

function datesText(s: TradeScheme): string {
  const from = s.validFrom ? formatDate(s.validFrom) : "";
  return s.validTo ? `${from} – ${formatDate(s.validTo)}` : `From ${from}`;
}

const benefit = (s: TradeScheme) => benefitText(s, (v) => formatMoney(v));
const scope = (s: TradeScheme) => [s.partyName ?? "All customers", s.itemName ?? (s.kind === "ITEM_PERCENT" ? "" : "Whole bill")].filter(Boolean).join(" · ");

const COLUMNS: DataColumn<TradeScheme>[] = [
  {
    id: "name",
    header: "Scheme",
    track: "minmax(0,1.6fr)",
    cell: (s) => (
      <>
        <span className="block truncate text-[13.5px] font-medium text-ink">{s.name}</span>
        <span className="block truncate text-[12px] text-ink-3">{kindLabel(s.kind)}</span>
      </>
    ),
  },
  { id: "scope", header: "For", track: "minmax(0,1.4fr)", cell: (s) => <span className="text-ink-2">{scope(s)}</span> },
  { id: "benefit", header: "Benefit", track: "minmax(0,1.6fr)", cell: (s) => <span className="tabular-nums text-ink">{benefit(s)}</span> },
  { id: "dates", header: "Dates", track: "minmax(0,1.2fr)", cell: (s) => <span className="tabular-nums text-ink-2">{datesText(s)}</span> },
  { id: "state", header: "State", track: "100px", cell: (s) => <StateBadge scheme={s} /> },
];

function stacked(s: TradeScheme) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{s.name}</span>
        <StateBadge scheme={s} />
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span className="text-ink-2">{benefit(s)}</span>
        <span>{scope(s)}</span>
        <span className="tabular-nums">{datesText(s)}</span>
      </span>
    </>
  );
}
