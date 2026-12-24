"use client";

import { Callout, Sheet, Skeleton, Table, TBody, Td, Th, THead, Tr, formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useYearClosing } from "../queries";

/** What a closed year carried forward (PLT-04): every ledger's balance on the last day and the year's movement, the net profit, and the stock on hand with its value. */
export function YearClosingSheet({ id, onClose }: { id: string | null; onClose: () => void }) {
  const q = useYearClosing(id);
  const d = q.data;
  const c = d?.year?.closing;
  return (
    <Sheet open={id !== null} onOpenChange={(o) => !o && onClose()} title="Carried forward" description={d ? `${d.year?.companyName} · ${d.year?.startDate} to ${d.year?.endDate}` : undefined}>
      {q.isError ? <Callout tone="critical">{problemMessage(q.error, "Couldn't open the closing.")}</Callout> : !d || !c ? <Skeleton className="h-40" /> : (
        <div className="flex flex-col gap-4" data-testid="closing-sheet">
          <p className="text-[13px] tabular-nums text-ink-2" data-testid="closing-figures">Income {formatMoney(c.income)} · Expense {formatMoney(c.expense)} · Net profit {formatMoney(c.netProfit)} · Stock {formatMoney(c.stockValue)}</p>
          <Table aria-label="Ledger balances" data-testid="closing-ledgers">
            <THead><tr><Th>Ledger</Th><Th numeric>Balance</Th><Th numeric>Year</Th></tr></THead>
            <TBody>{(d.ledgers ?? []).map((l) => (<Tr key={l.ledgerId}><Td>{l.name}</Td><Td numeric>{l.side ? `${formatMoney(l.balance)} ${l.side === "DR" ? "Dr" : "Cr"}` : ""}</Td><Td numeric>{formatMoney(l.yearMovement)}</Td></Tr>))}</TBody>
          </Table>
          <Table aria-label="Stock on the last day" data-testid="closing-stock">
            <THead><tr><Th>Medicine</Th><Th numeric>Qty</Th><Th numeric>Value</Th></tr></THead>
            <TBody>{(d.stock ?? []).map((s, i) => (<Tr key={`${s.itemId}-${i}`}><Td>{s.itemName}</Td><Td numeric>{s.qty}</Td><Td numeric>{formatMoney(s.value)}</Td></Tr>))}</TBody>
          </Table>
          {(d.stockLines ?? 0) > (d.stock ?? []).length && <p className="text-[12px] text-ink-3">Showing the first {(d.stock ?? []).length} of {d.stockLines} stock lines.</p>}
        </div>
      )}
    </Sheet>
  );
}
