"use client";

import { useState } from "react";
import type { IntelligenceMedicine } from "@marunthagam/api-client";
import { Badge, Callout, Card, DataTable, Pagination, formatDate, formatMoney, type TableColumn } from "@marunthagam/ui";
import { ExportButton } from "@/features/reports/components/ExportButton";
import { problemMessage } from "@/lib/problem";
import { INTELLIGENCE_PAGE_SIZE, useFlaggedMedicines } from "../queries";
import { useListState } from "../useListState";
import { MEDICINE_FLAG, flagOptions, medicineReason } from "../utils";
import { ListControls } from "./ListControls";
import { MedicineSheet } from "./MedicineSheet";

const COLUMNS: TableColumn<IntelligenceMedicine>[] = [
  { key: "name", header: "Medicine", className: "py-2 min-w-[130px]", cell: (r) => <span className="flex flex-col"><span className="font-medium text-ink">{r.itemName}</span>{r.itemCode && <span className="text-[12px] text-ink-3">{r.itemCode}</span>}</span> },
  { key: "branch", header: "Branch", cell: (r) => r.branchName },
  { key: "why", header: "Why", className: "py-2 min-w-[240px]", cell: (r) => <span className="flex flex-col items-start gap-1"><Badge tint={MEDICINE_FLAG[r.flag ?? ""]?.tint ?? "slate"}>{MEDICINE_FLAG[r.flag ?? ""]?.label ?? r.flag}</Badge><span className="text-[12.5px] text-ink-2">{medicineReason(r)}</span></span> },
  { key: "last", header: "Last sale", className: "whitespace-nowrap", cell: (r) => (r.lastSale ? formatDate(r.lastSale) : "Never") },
  { key: "qty", header: "On hand", numeric: true, cell: (r) => r.onHand },
  { key: "value", header: "Value", numeric: true, cell: (r) => <span className="font-medium text-ink">{formatMoney(r.value ?? "0")}</span> },
];

export function MedicinesTab({ mayOpen }: { mayOpen: boolean }) {
  const s = useListState();
  const [open, setOpen] = useState<IntelligenceMedicine | null>(null);
  const filter = { branchId: s.branchId, flag: s.chosen, q: s.q };
  const list = useFlaggedMedicines(filter, s.page);
  const d = list.data;
  return (
    <div className="flex flex-col gap-3">
      <ListControls search={s.search} onSearch={s.setSearch} placeholder="Search medicine name or code" branch={s.branch} onBranch={s.setBranch} branches={d?.branches} flag={s.flag} onFlag={s.setFlag} flagLabel="Reason" options={flagOptions(MEDICINE_FLAG, d?.counts)}
        action={<ExportButton permission="reporting.intelligence.export" request={{ path: "/api/v1/reports/intelligence/medicines/export", query: filter, fallbackName: "medicine-flags.csv" }} data-testid="intel-export" />} />
      {d && (
        <>
          <dl className="grid grid-cols-1 gap-3 sm:grid-cols-3">
            {Object.entries(MEDICINE_FLAG).map(([key, l]) => (
              <Card key={key} className="flex flex-col gap-1 p-4"><dt className="text-[12px] text-ink-3">{l.label}, value on the shelf</dt><dd className="font-display text-[20px] leading-none font-semibold tabular-nums text-ink" data-testid={`intel-value-${key}`}>{formatMoney(d.values?.[key] ?? "0")}</dd></Card>
            ))}
          </dl>
          <p className="text-[12.5px] text-ink-3" data-testid="intel-rules">Dead and slow follow the dead stock report. Selling less: down {d.rules?.declinePct}% or more in units on the {d.rules?.compareDays} days before, and still on the shelf. Value is what the stock cost.</p>
          {d.cutShort && <Callout tone="warning">There is more idle stock than this page can read at once, so the least valuable is left out. Choose one branch.</Callout>}
        </>
      )}
      {list.isError ? <Callout tone="critical">{problemMessage(list.error, "Couldn’t load the medicines.")}</Callout> : (
        <DataTable label="Medicines that need attention" rows={d?.items ?? []} getKey={(r) => `${r.itemId}-${r.branchId}`} columns={COLUMNS} loading={list.isPending} onRowClick={mayOpen ? setOpen : undefined} emptyTitle="No medicine needs attention." data-testid="intel-medicines" />
      )}
      <Pagination page={s.page} size={INTELLIGENCE_PAGE_SIZE} totalItems={d?.totalItems ?? 0} totalPages={d?.totalPages ?? 0} onPageChange={s.setPage} busy={list.isFetching} noun="medicines" />
      <MedicineSheet row={open} onClose={() => setOpen(null)} />
    </div>
  );
}
