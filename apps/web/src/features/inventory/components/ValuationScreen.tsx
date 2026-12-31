"use client";

import Link from "next/link";
import { useState } from "react";
import type { ValuationLine } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataList, DatePicker, Field, Pagination, ReportPage, SearchInput, Segmented, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { valuationFilter } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { indiaToday } from "@/features/platform/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { VALUATION_PAGE_SIZE, useValuation, type ValuationGroupBy } from "../queries";
import { GROUP_OPTIONS, VALUATION_VIEW, batchesText, formatQty, groupHeader, isSearchTooShort, missingCostText, valuationMethodNote } from "../utils";

/**
 * Stock valuation (/inventory/valuation, INV-10): what the stock was worth on a date, by branch or by medicine, with totals
 * for the whole filter. The date is a picker that cannot go past today (Zod `valuationFilter` repeats the rule and the API
 * answers INVENTORY_AS_ON_DATE_INVALID). Money and quantities are shown from the API's strings. The method is said in words
 * (the setting stock.valuation_method) and batches with no cost, which count as 0, are flagged. Read-only; needs
 * inventory.valuation.view. "/" focuses search, Esc clears it.
 */
export function ValuationScreen() {
  const permissions = usePermissions();
  const today = indiaToday();
  const [asOn, setAsOn] = useState(today);
  const [groupBy, setGroupBy] = useState<ValuationGroupBy>("BRANCH");
  const [search, setSearch] = useState("");
  const q = searchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const check = valuationFilter(today).safeParse({ asOn });
  const dateError = check.success ? undefined : check.error.issues[0]?.message;
  const valuation = useValuation({ asOn, groupBy, q }, page, check.success);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(VALUATION_VIEW);

  const header = { eyebrow: "Inventory", title: "Stock valuation", description: "What the stock on the shelves was worth on a day." };
  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to see stock valuation. Ask the business owner if you need it.</Callout>
      </ReportPage>
    );
  }

  const reset = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const data = valuation.data;
  const totals = data?.totals;
  const figures = totals
    ? [
        { label: "Stock value", value: formatMoney(totals.value), hint: data?.asOn ? `As on ${formatDate(data.asOn)}` : undefined },
        { label: "Quantity", value: formatQty(totals.qty) || "0" },
        { label: "Batches", value: batchesText(totals.batchCount) },
      ]
    : undefined;
  const missing = missingCostText(totals?.missingCostBatches);

  const filters = (
    <div className="flex flex-col gap-2">
      <div className="flex flex-col gap-3 sm:flex-row sm:flex-wrap sm:items-end" data-testid="valuation-filters">
        <Field label="As on" error={dateError} className="sm:w-48">
          <DatePicker value={asOn} onChange={reset(setAsOn)} max={today} />
        </Field>
        <Segmented aria-label="Group by" value={groupBy} onValueChange={(v) => reset(setGroupBy)(v as ValuationGroupBy)} options={GROUP_OPTIONS} />
        <SearchInput value={search} onChange={reset(setSearch)} placeholder="Search medicine name or code" label="Search valuation" data-testid="valuation-search" />
      </div>
      {isSearchTooShort(search) && <p className="text-[12.5px] text-ink-3">Type at least 2 letters to search.</p>}
    </div>
  );

  const groups = data?.groups ?? [];
  const body = !check.success ? (
    <Callout tone="warning">{dateError}</Callout>
  ) : valuation.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void valuation.refetch()} data-testid="valuation-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(valuation.error, "Couldn't load the valuation.")}
    </Callout>
  ) : (
    <div className="flex flex-col gap-3">
      {missing && (
        <div data-testid="valuation-missing">
          <Callout tone="warning">{missing} The total is incomplete.</Callout>
        </div>
      )}
      <DataList
        items={groups}
        getKey={(g) => g.key ?? g.label ?? ""}
        columns={columns(groupBy)}
        stacked={stacked}
        loading={valuation.isPending}
        emptyTitle={q ? "No medicines match." : "No stock on this date."}
        data-testid="valuation-list"
      />
    </div>
  );

  return (
    <ReportPage
      {...header}
      actions={<ExportButton permission={VALUATION_VIEW} disabled={!check.success} request={{ path: "/api/v1/stock/valuation", query: { asOn, groupBy, q }, fallbackName: "stock-valuation.csv" }} data-testid="valuation-export" />}
      filters={filters}
      figures={figures}
      footer={
        <div className="flex flex-col gap-3">
          <Pagination page={page} size={VALUATION_PAGE_SIZE} totalItems={data?.totalItems ?? 0} totalPages={data?.totalPages ?? 0} onPageChange={setPage} busy={valuation.isFetching} noun={groupBy === "MEDICINE" ? "medicines" : "branches"} />
          <p className="text-[12.5px] text-ink-3" data-testid="valuation-method">
            {valuationMethodNote(data?.method)}{" "}
            {permissions.has("tenancy.settings.manage") && (
              <Link href="/admin/" className="underline underline-offset-2 hover:text-ink">
                Change the method in Settings
              </Link>
            )}
          </p>
        </div>
      }
    >
      <div data-testid="valuation">{body}</div>
    </ReportPage>
  );
}

function columns(groupBy: string): DataColumn<ValuationLine>[] {
  return [
    { id: "label", header: groupHeader(groupBy), track: "minmax(0,2fr)", cell: (g) => <span className="block truncate text-[13.5px] font-medium text-ink">{g.label}</span> },
    { id: "batches", header: "Batches", track: "100px", className: "text-right tabular-nums", cell: (g) => <BatchCell line={g} /> },
    { id: "qty", header: "Quantity", track: "110px", className: "text-right tabular-nums", cell: (g) => formatQty(g.qty) || "0" },
    { id: "value", header: "Value", track: "140px", className: "text-right tabular-nums", cell: (g) => formatMoney(g.value) },
  ];
}

function BatchCell({ line }: { line: ValuationLine }) {
  return (
    <span className="flex flex-wrap items-center justify-end gap-1.5">
      {line.batchCount ?? 0}
      {(line.missingCostBatches ?? 0) > 0 && <Badge tint="amber">{line.missingCostBatches} no cost</Badge>}
    </span>
  );
}

function stacked(g: ValuationLine) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">{g.label}</span>
        <span className="shrink-0 text-[13px] tabular-nums text-ink">{formatMoney(g.value)}</span>
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span className="tabular-nums">{formatQty(g.qty) || "0"} on hand</span>
        <span>{batchesText(g.batchCount)}</span>
        {(g.missingCostBatches ?? 0) > 0 && <Badge tint="amber">{g.missingCostBatches} no cost</Badge>}
      </span>
    </>
  );
}
