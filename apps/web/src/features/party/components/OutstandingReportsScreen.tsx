"use client";

import { useRouter, useSearchParams } from "next/navigation";
import { Segmented } from "@marunthagam/ui";
import { PartyBalancesScreen } from "./PartyBalancesScreen";

const VIEWS = [
  { value: "receivables", label: "Receivables" },
  { value: "payables", label: "Payables" },
];

/**
 * Outstanding reports (/finance/outstanding, ACC-09): who owes the business and whom it owes, with ageing, in one place.
 * The two tabs are the same lists as /finance/ledgers/customers and /suppliers (one row per party, every figure equal to
 * the party's own Outstanding page), so the numbers can never differ between screens. The tab is in the address (?view=)
 * so a link opens the right one. Payment reminders are sent by the scheduled reminder job to customers who opted in
 * (set per customer on their page). Needs party.outstanding.view; the API checks every call.
 */
export function OutstandingReportsScreen({ basePath = "/finance/outstanding" }: { basePath?: string }) {
  const router = useRouter();
  const view = useSearchParams().get("view") === "payables" ? "payables" : "receivables";
  return (
    <div className="flex flex-col gap-4" data-testid="outstanding-reports">
      <Segmented aria-label="Receivables or payables" value={view} onValueChange={(v) => router.replace(`${basePath}/?view=${v}`)} options={VIEWS} />
      <PartyBalancesScreen key={view} kind={view === "payables" ? "suppliers" : "customers"} />
    </div>
  );
}
