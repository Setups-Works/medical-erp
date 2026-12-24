"use client";

import { Button, Field, Icon, Input, Select, formatDate, formatMoney } from "@marunthagam/ui";
import { canSellLoose, needsFefoReason, validPct, validQty, type CartLine } from "@/features/pos/cart";

/** One medicine on the phone's bill. The amount is the server's. */
export function QuickLine({ line, amount, looseSale, onChange, onRemove }: {
  line: CartLine;
  amount: string | undefined;
  looseSale: boolean;
  onChange: (patch: Partial<CartLine>) => void;
  onRemove: () => void;
}) {
  const name = line.item.name ?? "";
  const step = (by: 1 | -1) => /^\d+$/.test(line.qty) && onChange({ qty: String(Math.max(1, Number(line.qty) + by)) });
  return (
    <li className="flex flex-col gap-2 py-3" data-testid="quick-line">
      <div className="flex items-start justify-between gap-3">
        <span className="min-w-0 font-medium text-ink">{name}</span>
        <span className="shrink-0 font-mono tabular-nums text-ink" data-testid="quick-line-total">{amount === undefined ? "–" : formatMoney(amount)}</span>
      </div>
      <div className="flex flex-wrap items-center gap-2">
        <Button type="button" variant="outline" className="size-11 p-0" onClick={() => step(-1)} aria-label={`One less ${name}`}>−</Button>
        <Input inputMode="decimal" className="h-11 w-20 text-center tabular-nums" value={line.qty} onChange={(e) => onChange({ qty: e.target.value.trim() })} aria-invalid={!validQty(line)} aria-label={`Quantity of ${name}${line.loose ? " (units)" : ""}`} data-testid="quick-qty" />
        <Button type="button" variant="outline" className="size-11 p-0" onClick={() => step(1)} aria-label={`One more ${name}`}>+</Button>
        {looseSale && canSellLoose(line.item) && (
          <Button type="button" variant="outline" className="h-11" aria-pressed={line.loose} onClick={() => onChange({ loose: !line.loose, qty: "1" })}>{line.loose ? "Units" : "Packs"}</Button>
        )}
        <Button type="button" variant="ghost" className="ml-auto size-11 p-0" onClick={onRemove} aria-label={`Remove ${name}`} data-testid="quick-remove"><Icon name="x" /></Button>
      </div>
      {(line.item.batches?.length ?? 0) > 1 && (
        <Select
          aria-label={`Batch of ${name}`}
          value={line.batch.id ?? ""}
          onValueChange={(id) => onChange({ batch: line.item.batches?.find((b) => b.id === id) ?? line.batch, fefoReason: "" })}
          options={(line.item.batches ?? []).map((b) => ({ value: b.id ?? "", label: `${b.batchNo} · exp ${formatDate(b.expiryDate ?? "")} · ${formatMoney(b.rate)}` }))}
        />
      )}
      {needsFefoReason(line) && (
        <Field label="Why not the batch that expires first?">
          <Input value={line.fefoReason} maxLength={200} onChange={(e) => onChange({ fefoReason: e.target.value })} />
        </Field>
      )}
      {!validPct(line.discountPct) && <p role="alert" className="text-[12px] text-critical">Enter 0 to 100.</p>}
    </li>
  );
}
