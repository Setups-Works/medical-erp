"use client";

import Link from "next/link";
import type { IntelligenceCustomer, IntelligenceRulesUsed } from "@marunthagam/api-client";
import { Callout, Sheet, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useFlaggedCustomer } from "../queries";
import { customerReason } from "../utils";
import { BillList } from "./BillList";

type Props = { row: IntelligenceCustomer | null; branchId?: string; rules?: IntelligenceRulesUsed; onClose: () => void };

/** The bills behind a customer's flag. */
export function CustomerSheet({ row, branchId, rules, onClose }: Props) {
  const detail = useFlaggedCustomer(row?.id ?? "", branchId);
  const d = detail.data;
  return (
    <Sheet open={row !== null} onOpenChange={(o) => !o && onClose()} title={row?.name ?? "Customer"} description={row ? customerReason(row, rules) : undefined}>
      <div className="flex flex-col gap-5 px-5 py-4">
        {detail.isError && <Callout tone="critical">{problemMessage(detail.error, "Couldn’t load the bills.")}</Callout>}
        {detail.isLoading && <p className="text-[13px] text-ink-3">Loading…</p>}
        {d && (
          <>
            <section className="flex flex-col gap-1">
              <h3 className="text-[13.5px] font-medium text-ink">Medicines, last {d.compareDays} days against before</h3>
              {(d.medicines ?? []).length === 0 && <p className="text-[13px] text-ink-3">Nothing bought in this time.</p>}
              <ul className="divide-y divide-line" data-testid="intel-spend">
                {(d.medicines ?? []).map((m) => (
                  <li key={m.itemId} className="flex items-baseline justify-between gap-3 py-2 text-[13px]">
                    <span className="min-w-0 text-ink">{m.itemName}</span>
                    <span className="shrink-0 tabular-nums text-ink-2">{formatMoney(m.recent ?? "0")}, was {formatMoney(m.previous ?? "0")}</span>
                  </li>
                ))}
              </ul>
            </section>
            <section className="flex flex-col gap-1">
              <h3 className="text-[13.5px] font-medium text-ink">Latest bills</h3>
              <BillList bills={d.bills ?? []} />
            </section>
          </>
        )}
        {row?.id && <Link href={`/crm/customers/detail/?id=${encodeURIComponent(row.id)}`} className="text-[13px] text-ink underline underline-offset-2">Open customer history</Link>}
      </div>
    </Sheet>
  );
}
