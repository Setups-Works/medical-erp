"use client";

import Link from "next/link";
import type { IntelligenceMedicine } from "@marunthagam/api-client";
import { Callout, Sheet, formatDate } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useFlaggedMedicine } from "../queries";
import { medicineReason } from "../utils";
import { BillList } from "./BillList";

/** The sales behind a medicine's flag, at the branch of the row. */
export function MedicineSheet({ row, onClose }: { row: IntelligenceMedicine | null; onClose: () => void }) {
  const detail = useFlaggedMedicine(row?.itemId ?? "", row?.branchId);
  const d = detail.data;
  return (
    <Sheet open={row !== null} onOpenChange={(o) => !o && onClose()} title={row?.itemName ?? "Medicine"} description={row ? `${row.branchName}. ${medicineReason(row)}` : undefined}>
      <div className="flex flex-col gap-5 px-5 py-4">
        {detail.isError && <Callout tone="critical">{problemMessage(detail.error, "Couldn’t load the sales.")}</Callout>}
        {detail.isLoading && <p className="text-[13px] text-ink-3">Loading…</p>}
        {d && (
          <>
            <section className="flex flex-col gap-1">
              <h3 className="text-[13.5px] font-medium text-ink">Units sold each month</h3>
              <ul className="divide-y divide-line" data-testid="intel-months">
                {(d.months ?? []).map((m) => (
                  <li key={m.month} className="flex justify-between py-1.5 text-[13px]"><span className="text-ink-2">{formatDate(`${m.month}-01`).slice(3)}</span><span className="tabular-nums text-ink">{m.qty}</span></li>
                ))}
              </ul>
            </section>
            <section className="flex flex-col gap-1">
              <h3 className="text-[13.5px] font-medium text-ink">Latest bills</h3>
              <BillList bills={d.bills ?? []} />
            </section>
          </>
        )}
        {row?.itemId && <Link href={`/masters/items/detail/?id=${encodeURIComponent(row.itemId)}`} className="text-[13px] text-ink underline underline-offset-2">Open medicine</Link>}
      </div>
    </Sheet>
  );
}
