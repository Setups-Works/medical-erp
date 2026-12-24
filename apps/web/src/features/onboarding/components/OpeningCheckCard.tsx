"use client";

import { Callout, formatMoney } from "@marunthagam/ui";
import { useOpeningCheck } from "@/features/imports/queries";

/** Opening Dr = Cr check (AUT-10): shown once something is recorded; hidden for a person without the permission. */
export function OpeningCheckCard() {
  const check = useOpeningCheck();
  const data = check.data;
  if (!data || !data.anyRecorded) return null;
  const side = data.differenceSide === "DR" ? "more debit than credit" : "more credit than debit";
  return (
    <section aria-labelledby="opening-check-title" className="flex flex-col gap-2" data-testid="opening-check">
      <h2 id="opening-check-title" className="text-[14px] font-medium text-ink">
        Do the opening balances agree?
      </h2>
      <Callout tone={data.balanced ? "success" : "warning"}>
        {data.balanced
          ? `Debit and credit are both ${formatMoney(data.total?.debit ?? "0")}.`
          : `Debit is ${formatMoney(data.total?.debit ?? "0")} and credit is ${formatMoney(data.total?.credit ?? "0")}: ${formatMoney(data.difference ?? "0")} ${side}. Add the missing ledger line (usually capital or stock value) in the ledger opening balances file.`}
      </Callout>
    </section>
  );
}
