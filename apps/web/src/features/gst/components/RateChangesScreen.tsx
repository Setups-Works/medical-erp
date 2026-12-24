"use client";

import { useState } from "react";
import type { RateChangeSummary } from "@marunthagam/api-client";
import { Button, Callout, DataList, Pagination, ReportPage, SearchInput, Sheet, formatDate, isoDateInZone, type DataColumn } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { RATE_CHANGE_PAGE_SIZE, useRateChange, useRateChanges, useTaxRateChoices } from "../queries";
import { hsnCountText, hsnSearchTerm, percentText } from "../utils";
import { NewRateChangeForm } from "./NewRateChangeForm";
import { RateChangeReport } from "./RateChangeReport";

/** The pharmacy's calendar day: the API refuses a change dated before it (same zone). */
const BUSINESS_ZONE = "Asia/Kolkata";
const MANAGE = "taxation.settings.manage";

/**
 * GST rate changes (/gst/rate-changes, GST-15): change the GST rate of several HSN codes from one date, with a before /
 * after report (medicines, stock at cost, batches to check labels, open purchase orders). The history lists every
 * change applied, newest date first; a row opens its saved report. Needs taxation.settings.manage (owner, accountant).
 * The rules are the builder's until the CA confirms R-50; nothing is re-priced and no MRP changes. Keyboard: "/"
 * focuses the HSN search, rows are buttons, Esc closes the drawers.
 */
export function RateChangesScreen() {
  const permissions = usePermissions();
  const [search, setSearch] = useState("");
  const hsn = hsnSearchTerm(useDebouncedValue(search));
  const [page, setPage] = useState(0);
  const [adding, setAdding] = useState(false);
  const [openId, setOpenId] = useState<string | null>(null);
  const changes = useRateChanges({ hsn }, page);
  const rates = useTaxRateChoices();
  const today = isoDateInZone(BUSINESS_ZONE);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(MANAGE);

  const header = {
    eyebrow: "GST & Compliance",
    title: "GST rate changes",
    description: "Change the GST rate of several HSN codes from one date, and see what it touches.",
  };

  if (denied) {
    return (
      <ReportPage {...header}>
        <Callout tone="warning">You don&rsquo;t have permission to change GST rates. Ask the business owner or your accountant if you need it.</Callout>
      </ReportPage>
    );
  }

  const rateItems = rates.data?.items ?? [];
  const noRates = rates.isSuccess && rateItems.length === 0;
  const tooShort = search.trim().length > 0 && !hsnSearchTerm(search);

  const filters = (
    <div className="flex flex-col gap-2" data-testid="rate-change-filters">
      <SearchInput
        value={search}
        onChange={(v) => {
          setSearch(v);
          setPage(0);
        }}
        placeholder="Search by HSN code"
        label="Search changes by HSN"
        data-testid="rate-change-search"
      />
      {tooShort && <p className="text-[12.5px] text-ink-3">Type 2 to 8 digits to search.</p>}
    </div>
  );

  const body = changes.isError ? (
    <Callout
      tone="critical"
      action={
        <Button variant="outline" size="sm" onClick={() => void changes.refetch()} data-testid="rate-change-retry">
          Try again
        </Button>
      }
    >
      {problemMessage(changes.error, "Couldn't load the rate changes.")}
    </Callout>
  ) : (
    <DataList
      items={changes.data?.items ?? []}
      getKey={(c) => c.id ?? ""}
      columns={COLUMNS}
      stacked={stacked}
      onSelect={(c) => setOpenId(c.id ?? null)}
      loading={changes.isPending}
      emptyTitle={hsn ? "No change touched this HSN." : "No GST rate changes yet."}
      data-testid="rate-change-list"
    />
  );

  return (
    <>
      <ReportPage
        {...header}
        actions={
          <Button onClick={() => setAdding(true)} disabled={noRates || rates.isPending} data-testid="rate-change-add">
            New rate change
          </Button>
        }
        filters={filters}
        footer={
          <div className="flex flex-col gap-3">
            <Pagination page={page} size={RATE_CHANGE_PAGE_SIZE} totalItems={changes.data?.totalItems ?? 0} totalPages={changes.data?.totalPages ?? 0} onPageChange={setPage} busy={changes.isFetching} noun="changes" />
            <p className="text-[12.5px] text-ink-3" data-testid="rate-change-rule-note">
              Bills dated on or after the change date use the new rate. Drafts and open orders are not re-priced and MRP labels are not changed: check them from the report. Rules to be confirmed with the CA.
            </p>
          </div>
        }
      >
        {noRates && <Callout tone="info">Add the new tax rate in GST configuration first, then come back to apply it.</Callout>}
        {body}
      </ReportPage>
      <FormSheet open={adding} title="New GST rate change" onClose={() => setAdding(false)}>
        <NewRateChangeForm rates={rateItems} today={today} onDone={() => setAdding(false)} />
      </FormSheet>
      <SavedChangeSheet id={openId} onClose={() => setOpenId(null)} />
    </>
  );
}

/** A saved change and its report, as it was when applied. */
function SavedChangeSheet({ id, onClose }: { id: string | null; onClose: () => void }) {
  const change = useRateChange(id);
  const c = change.data;
  return (
    <Sheet open={Boolean(id)} onOpenChange={(o) => !o && onClose()} title={c ? `From ${formatDate(c.effectiveFrom)}: ${rateText(c.rate, c.cess)}` : "GST rate change"}>
      {change.isError ? (
        <Callout tone="critical">{problemMessage(change.error, "Couldn't load this change.")}</Callout>
      ) : !c ? (
        <p className="text-[13.5px] text-ink-3">Loading…</p>
      ) : (
        <div className="flex flex-col gap-3" data-testid="rate-change-detail">
          <p className="text-[13px] text-ink-2">
            {hsnCountText(c.hsnCount)} · applied {formatDate(c.createdAt?.slice(0, 10))}
            {c.createdByName ? ` by ${c.createdByName}` : ""}
          </p>
          {c.notes && <p className="text-[13.5px] text-ink">{c.notes}</p>}
          <RateChangeReport lines={c.lines ?? []} totals={c.totals} rate={c.rate} cess={c.cess} testId="rate-change-detail-report" />
          <p className="text-[12.5px] text-ink-3">Figures as they were when the change was applied.</p>
        </div>
      )}
    </Sheet>
  );
}

const rateText = (rate: string | undefined, cess: string | undefined) => `${percentText(rate)}${cess && cess !== "0.00" ? ` + ${percentText(cess)} cess` : ""}`;

const COLUMNS: DataColumn<RateChangeSummary>[] = [
  { id: "date", header: "Change date", track: "130px", cell: (c) => <span className="tabular-nums text-ink">{formatDate(c.effectiveFrom)}</span> },
  { id: "rate", header: "New rate", track: "minmax(0,1fr)", cell: (c) => <span className="tabular-nums text-ink">{rateText(c.rate, c.cess)}</span> },
  { id: "hsns", header: "HSN codes", track: "120px", cell: (c) => <span className="text-ink-2">{hsnCountText(c.hsnCount)}</span> },
  { id: "notes", header: "Notes", track: "minmax(0,1.6fr)", cell: (c) => <span className="block truncate text-ink-2">{c.notes ?? "—"}</span> },
  { id: "by", header: "Applied by", track: "minmax(0,1fr)", cell: (c) => <span className="block truncate text-ink-3">{c.createdByName ?? "—"}</span> },
];

function stacked(c: RateChangeSummary) {
  return (
    <>
      <span className="flex min-w-0 items-center gap-2">
        <span className="min-w-0 flex-1 truncate text-[13.5px] font-medium text-ink">From {formatDate(c.effectiveFrom)}</span>
        <span className="tabular-nums text-[13px] text-ink">{rateText(c.rate, c.cess)}</span>
      </span>
      <span className="flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-3">
        <span>{hsnCountText(c.hsnCount)}</span>
        {c.createdByName && <span>{c.createdByName}</span>}
        {c.notes && <span className="truncate">{c.notes}</span>}
      </span>
    </>
  );
}
