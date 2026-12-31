"use client";

import { cn, formatMoney } from "@marunthagam/ui";
import { checkBillTotal } from "../entryTotals";

/** How the lines typed so far compare with the total printed on the supplier's bill. */
export function BillTotalCheck({ billTotal, total }: { billTotal: string; total: string }) {
  const check = checkBillTotal(billTotal, total);
  return (
    <p role="status" className={cn("mt-2 text-[12.5px]", check.state === "match" ? "text-success" : check.state === "empty" ? "text-ink-3" : "text-critical")} data-testid="bill-check">
      {check.state === "empty" && "Type the supplier's bill total to check the lines."}
      {check.state === "invalid" && "Enter the bill total in rupees, up to 2 decimals."}
      {check.state === "match" && "Matches the supplier's bill."}
      {check.state === "differs" && `Differs from the supplier's bill by ${formatMoney(check.by)}.`}
    </p>
  );
}
