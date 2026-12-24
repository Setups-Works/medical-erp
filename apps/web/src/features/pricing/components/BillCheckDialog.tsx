"use client";

import { useState } from "react";
import { type TradeSchemeEvaluation } from "@marunthagam/api-client";
import { billLineAmount } from "@marunthagam/validation";
import { Button, Callout, Dialog, DialogContent, Field, Input } from "@marunthagam/ui";
import { formatMoney } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useEvaluateBill } from "../queries";
import { pctText, qtyText } from "../utils";
import { ItemPicker, type Picked } from "./ItemPicker";
import { RetailerPicker } from "./RetailerPicker";

type Row = { key: number; item: Picked; amount: string };
const ORDER_WORDS: Record<string, string> = { SCHEME_FIRST: "scheme % first, then trade discount", TRADE_FIRST: "trade discount first, then scheme %" };
const MAX_LINES = 20;

/**
 * "Check a bill" (PRC-05, PRC-10, WHS-08): enter a retailer and bill lines and see which scheme % per line, value
 * discount or free goods would apply, and in what order they combine with the retailer's trade and cash discount.
 * Nothing is saved. Amounts are text; the API does the arithmetic.
 */
export function BillCheckDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  const evaluate = useEvaluateBill();
  const [party, setParty] = useState<Picked>(null);
  const [rows, setRows] = useState<Row[]>([{ key: 1, item: null, amount: "" }]);
  const [next, setNext] = useState(2);
  const [problem, setProblem] = useState<string | null>(null);
  const [result, setResult] = useState<TradeSchemeEvaluation | null>(null);

  const setRow = (key: number, patch: Partial<Row>) => setRows((rs) => rs.map((r) => (r.key === key ? { ...r, ...patch } : r)));
  const complete = rows.every((r) => r.item && billLineAmount.safeParse(r.amount).success);

  const run = async () => {
    setProblem(null);
    try {
      setResult(await evaluate.mutateAsync({ partyId: party?.id, lines: rows.map((r) => ({ itemId: r.item!.id, amount: r.amount.trim() })) }));
    } catch (e) {
      setResult(null);
      setProblem(problemMessage(e, "Couldn't check the bill."));
    }
  };
  const nameOf = (i: number) => rows[i]?.item?.name ?? "";

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent
        title="Check a bill"
        description="See which schemes would apply. Nothing is saved or billed."
        footer={
          <>
            <Button type="button" variant="outline" onClick={() => onOpenChange(false)}>
              Close
            </Button>
            <Button type="button" onClick={() => void run()} disabled={!complete} loading={evaluate.isPending} data-testid="check-run">
              Check schemes
            </Button>
          </>
        }
      >
        <div className="flex flex-col gap-3" data-testid="check-form">
          <RetailerPicker value={party} onChange={setParty} />
          {rows.map((r, i) => (
            <div key={r.key} className="flex flex-col gap-2 rounded-ctl p-3 shadow-[inset_0_0_0_1px_var(--line)]">
              <ItemPicker label={`Medicine ${i + 1}`} value={r.item} onChange={(p) => setRow(r.key, { item: p })} testId={`check-item-${i}`} />
              <Field label="Value (₹)" hint="Before scheme discounts and GST." error={r.amount && !billLineAmount.safeParse(r.amount).success ? "Enter an amount, with up to 2 decimals." : undefined}>
                <Input inputMode="decimal" autoComplete="off" maxLength={13} className="font-mono" value={r.amount} onChange={(e) => setRow(r.key, { amount: e.target.value })} data-testid={`check-amount-${i}`} />
              </Field>
              {rows.length > 1 && (
                <Button type="button" variant="ghost" size="sm" className="self-start" onClick={() => setRows((rs) => rs.filter((x) => x.key !== r.key))}>
                  Remove line
                </Button>
              )}
            </div>
          ))}
          {rows.length < MAX_LINES && (
            <Button
              type="button"
              variant="outline"
              size="sm"
              className="self-start"
              onClick={() => {
                setRows((rs) => [...rs, { key: next, item: null, amount: "" }]);
                setNext(next + 1);
              }}
              data-testid="check-add-line"
            >
              Add a line
            </Button>
          )}
          {problem && <Callout tone="critical">{problem}</Callout>}
          {result && (
            <div className="flex flex-col gap-2 text-[13.5px] text-ink" data-testid="check-result">
              <p className="text-ink-2">Bill value {formatMoney(result.billSpend)}</p>
              <ul className="flex flex-col gap-1">
                {(result.lines ?? []).map((l) => (
                  <li key={l.index} data-testid="check-line-result">
                    {nameOf(l.index ?? 0)}: {l.schemeId ? `${pctText(l.schemePct)}% off (${l.schemeName}${l.retailerWise ? ", retailer's own" : ""})` : "no scheme %"}
                  </li>
                ))}
              </ul>
              <p data-testid="check-value">
                {result.valueDiscount ? `Bill discount: ${pctText(result.valueDiscount.discountPct)}% off (${result.valueDiscount.schemeName}${result.valueDiscount.retailerWise ? ", retailer's own" : ""}), spend ${formatMoney(result.valueDiscount.spend)}.` : "No spend-based discount reached."}
              </p>
              <p data-testid="check-free">{result.freeGoods ? `Free goods: ${qtyText(result.freeGoods.freeQty)} × ${result.freeGoods.freeItemName} (${result.freeGoods.schemeName}).` : "No free goods earned."}</p>
              {(result.tradeDiscountPct || result.cashDiscountPct) && (
                <p className="text-ink-2" data-testid="check-party">
                  Retailer's own discounts: {result.tradeDiscountPct ? `trade ${pctText(result.tradeDiscountPct)}%` : "no trade discount"}, {result.cashDiscountPct ? `cash ${pctText(result.cashDiscountPct)}%` : "no cash discount"}.
                </p>
              )}
              <p className="text-ink-3" data-testid="check-order">
                Order of application: {ORDER_WORDS[result.discountOrder ?? ""] ?? result.discountOrder}. Change it in Settings.
              </p>
            </div>
          )}
        </div>
      </DialogContent>
    </Dialog>
  );
}
