"use client";

import Link from "next/link";
import { useState } from "react";
import type { MovementEntry } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, DatePicker, Field, Pagination, ReportPage, SearchInput, Segmented, Select, formatCount, formatDate, type DataColumn } from "@marunthagam/ui";
import { movementFilter } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { indiaToday } from "@/features/platform/utils";
import { formatDateTime } from "@/features/reports/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { LEDGER_PAGE_SIZE, useStockLedger, type LedgerDirection } from "../queries";
import { ALL_TYPES, DIRECTION_OPTIONS, MOVEMENT_EMPTY, MOVEMENT_EMPTY_FILTERED, MOVEMENT_PERMISSION, directionWord, formatQty, movementLabel, movementSourceText, movementTypeOptions, netText, signedQty, stockSearchHref } from "../utils";

type DirectionChoice = "ALL" | LedgerDirection;

/**
 * Stock movement history (/inventory/movements, INV-02 + RPT-04): every movement of the stock ledger in a period, newest
 * first, with Inward / Outward / Net / Movements for the whole filter. Dates are left blank until the person picks them:
 * the server then uses its own default period and the boxes show the period it used (the default and the longest period
 * are server settings, never repeated here). Zod `movementFilter` checks from <= to and no future day; the longest period
 * is the API's answer (INVENTORY_DATE_RANGE_INVALID), shown as it is. The type choices come from the API's `types`. Each
 * quantity says In or Out in words, not only by sign or colour. Read-only; needs inventory.stock.view. "/" focuses search,
 * Esc clears it; the medicine links to the stock overview.
 */
export function StockMovementsScreen() {
  const permissions = usePermissions();
  const today = indiaToday();
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [type, setType] = useState(ALL_TYPES);
  const [direction, setDirection] = useState<DirectionChoice>("ALL");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);

  const check = movementFilter(today).safeParse({ from, to, q: search });
  const issue = (field: string) => (check.success ? undefined : check.error.issues.find((i) => i.path[0] === field)?.message);
  const datesOk = !issue("from") && !issue("to");
  const filter = { from: from || undefined, to: to || undefined, type: type === ALL_TYPES ? undefined : type, direction: direction === "ALL" ? undefined : direction, q };
  const ledger = useStockLedger(filter, page, datesOk);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(MOVEMENT_PERMISSION);

  const header = { eyebrow: "Inventory", title: "Stock movement", description: "Every time stock came in or went out, newest first." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see stock movements. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const data = ledger.data;
  const summary = data?.summary;
  const periodHint = data?.from && data?.to ? `${formatDate(data.from)} to ${formatDate(data.to)}` : undefined;
  const figures = summary
    ? [
        { label: "Inward", value: formatQty(summary.inQty) || "0", hint: periodHint },
        { label: "Outward", value: formatQty(summary.outQty) || "0" },
        { label: "Net", value: netText(summary.netQty), hint: "Inward minus outward" },
        { label: "Movements", value: formatCount(summary.movementCount ?? 0) },
      ]
    : undefined;
  const filtered = Boolean(q) || type !== ALL_TYPES || direction !== "ALL";
  const customPeriod = Boolean(from || to);
  const searchError = search.trim().length > 0 && Boolean(issue("q"));

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-3 sm:flex-row sm:flex-wrap sm:items-end" data-testid="movement-filters">
        <Field label="From" error={issue("from")} className="sm:w-44">
          <DatePicker value={from || data?.from || ""} onChange={reset(setFrom)} max={today} />
        </Field>
        <Field label="To" error={issue("to")} className="sm:w-44">
          <DatePicker value={to || data?.to || ""} onChange={reset(setTo)} max={today} />
        </Field>
        <Field label="Type" className="sm:w-52">
          <Select value={type} onValueChange={reset(setType)} options={movementTypeOptions(data?.types)} />
        </Field>
        <Segmented aria-label="Direction" value={direction} onValueChange={(v) => reset(setDirection)(v as DirectionChoice)} options={DIRECTION_OPTIONS} />
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine, code or batch" label="Search movements" data-testid="movement-search" />
        {customPeriod && (
          <Button
            variant="ghost"
            size="sm"
            onClick={() => {
              setFrom("");
              setTo("");
              setPage(0);
            }}
            data-testid="movement-reset-dates"
          >
            Use the usual period
          </Button>
        )}
      </div>
      {searchError && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
    </div>
  );

  const list = data?.items ?? [];
  const body = !datesOk ? (
    <Callout tone="warning">{issue("from") ?? issue("to")}</Callout>
  ) : ledger.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void ledger.refetch()} data-testid="movement-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(ledger.error, "Couldn't load the stock movements.")}
    </Callout>
  ) : (
    <DataList items={list} getKey={(m) => m.id ?? ""} columns={COLUMNS} stacked={stacked} loading={ledger.isPending} emptyTitle={filtered ? MOVEMENT_EMPTY_FILTERED : MOVEMENT_EMPTY} data-testid="movement-list" />
  );

  return (
    <ReportPage
      {...header}
      filters={filters}
      figures={figures}
      footer={<Pagination page={page} size={LEDGER_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={ledger.isFetching} noun="movements" />}
    >
      <div data-testid="movements">{body}</div>
    </ReportPage>
  );
}

/** The signed quantity with its word: the sign and the In / Out badge say the same thing, so colour is never the only signal. */
function QtyCell({ m }: { m: MovementEntry }) {
  const word = directionWord(m.qtyChange);
  return (
    <span className="flex items-center justify-end gap-2">
      <span className="font-mono tabular-nums text-ink" data-testid="movement-qty">
        {signedQty(m.qtyChange)}
      </span>
      <Badge tint={word === "In" ? "green" : "slate"}>{word}</Badge>
    </span>
  );
}

function ItemLink({ m }: { m: MovementEntry }) {
  return (
    <Link href={stockSearchHref(m.itemCode)} className="block truncate text-[13.5px] font-medium text-ink underline-offset-2 hover:underline" data-testid="movement-item-link">
      {m.itemName}
    </Link>
  );
}

const COLUMNS: DataColumn<MovementEntry>[] = [
  { id: "when", header: "Date and time", track: "190px", className: "tabular-nums text-ink-2", cell: (m) => formatDateTime(m.occurredAt) },
  {
    id: "item",
    header: "Medicine",
    track: "minmax(0,2fr)",
    cell: (m) => (
      <>
        <ItemLink m={m} />
        <span className="block font-mono text-[12px] text-ink-3">{m.itemCode}</span>
      </>
    ),
  },
  { id: "batch", header: "Batch", track: "110px", cell: (m) => <span className="font-mono text-[13px]">{m.batchNo}</span> },
  { id: "type", header: "Type", track: "minmax(0,1.2fr)", cell: (m) => movementLabel(m.movementType) },
  { id: "qty", header: "Quantity", track: "130px", className: "text-right", cell: (m) => <QtyCell m={m} /> },
  { id: "source", header: "Source", track: "minmax(0,1.4fr)", cell: (m) => <span className="block truncate text-ink-2">{movementSourceText(m) || "No document"}</span> },
];

function stacked(m: MovementEntry) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1">
          <ItemLink m={m} />
        </span>
        <QtyCell m={m} />
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span>{movementLabel(m.movementType)}</span>
        <span>
          Batch <span className="font-mono">{m.batchNo}</span>
        </span>
        <span className="tabular-nums">{formatDateTime(m.occurredAt)}</span>
      </span>
      <span className="text-[12px] text-ink-3">{movementSourceText(m) || "No document"}</span>
    </>
  );
}
