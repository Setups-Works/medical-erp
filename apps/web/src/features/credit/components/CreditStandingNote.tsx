"use client";

import { Callout, formatMoney } from "@marunthagam/ui";
import { useCreditStanding } from "../queries";
import { ageText } from "../utils";

/**
 * What a customer owes and what would stop a credit bill, shown while billing (PTY-07, PTY-34). Nothing is shown for a
 * walk-in or to a person who may not see it: the server checks the rules again when the bill is posted.
 */
export function CreditStandingNote({ customerId }: { customerId: string }) {
  const s = useCreditStanding(customerId).data;
  if (!customerId || !s) return null;
  const facts = [
    `Owes ${formatMoney(s.outstanding)}${s.creditLimit == null ? "" : ` of a limit of ${formatMoney(s.creditLimit)}`}`,
    `${s.openBills ?? 0} open bills${s.maxOpenBills == null ? "" : ` of ${s.maxOpenBills} allowed`}`,
    s.oldestBillDays == null ? "" : `oldest ${ageText(s.oldestBillDays)}`,
    s.averagePaymentDays == null ? "" : `pays in ${s.averagePaymentDays} days on average`,
  ].filter(Boolean);
  const warnings = s.warnings ?? [];
  return (
    <div className="flex flex-col gap-2" data-testid="credit-standing">
      <p className="text-[12.5px] text-ink-3">{facts.join(" · ")}.</p>
      {warnings.length > 0 && (
        <Callout tone="warning">
          {warnings.join(" ")}
          {s.overrideAmount ? ` An override of ${formatMoney(s.overrideAmount)} is waiting for one bill.` : " A credit bill needs a manager's override."}
        </Callout>
      )}
    </div>
  );
}
