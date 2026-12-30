"use client";

import { Button, formatDate, formatMoney } from "@marunthagam/ui";
import { useSalesReturn } from "@/features/returns/salesReturnQueries";
import { problemMessage } from "@/lib/problem";
import { paise, rupees } from "../payment";

export type ExchangeUse = { code: string; balance: string };

/** The value of the goods brought back, to spend on this bill (POS-12). Saving the bill checks the code and the balance again. */
export function ExchangeCredit({ returnId, total, onUse }: { returnId: string; total: string | undefined; onUse: (credit: ExchangeUse) => void }) {
  const ret = useSalesReturn(returnId);
  const credit = ret.data?.exchange;
  const left = credit?.balance ? paise(credit.balance) : 0n;
  return (
    <div className="flex flex-col items-start gap-2 border-b border-line px-4 py-2.5 text-[12.5px] text-ink-3 2xl:px-5" data-testid="pos-exchange">
      {ret.isError ? (
        <p role="alert" className="text-critical">{problemMessage(ret.error, "Couldn't open the return for this exchange.")}</p>
      ) : !ret.data ? (
        <p role="status">Opening the return…</p>
      ) : !credit?.code ? (
        <p role="status">Return {ret.data.returnNo} has no exchange credit you can use.</p>
      ) : left === 0n ? (
        <p role="status">All of return {ret.data.returnNo} has been used.</p>
      ) : (
        <>
          <p role="status" className="text-ink">
            Exchange: <b className="font-medium tabular-nums" data-testid="pos-exchange-left">{formatMoney(credit.balance)}</b> to use from return {ret.data.returnNo}, until {formatDate(credit.expiresOn ?? "")}.
          </p>
          <Button size="sm" variant="outline" disabled={total === undefined || paise(total) === 0n} onClick={() => onUse({ code: credit.code ?? "", balance: credit.balance ?? "0" })} data-testid="pos-exchange-use">
            {total !== undefined && paise(total) > left ? `Use it, then take ${formatMoney(rupees(paise(total) - left))}` : "Pay with it"}
          </Button>
        </>
      )}
    </div>
  );
}
