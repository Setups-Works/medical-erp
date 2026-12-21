"use client";

import type { PosQuote } from "@meno/api-client";
import type { PosLineColumn } from "@meno/validation";
import { Badge, Button, Checkbox, Icon, Input, formatDate, formatMoney } from "@meno/ui";
import { canSellLoose, needsFefoReason, validPct, validQty, type CartLine } from "../cart";
import { POS_COLUMN_OPTIONS } from "../columns";

type Props = {
  lines: CartLine[];
  /** The server's pricing of the same lines, in order. */
  priced: NonNullable<PosQuote["lines"]>;
  visibleLineColumns: PosLineColumn[];
  looseAllowed: boolean;
  onChange: (key: string, change: Partial<CartLine>) => void;
  onRemove: (key: string) => void;
  onFocusLine: (key: string) => void;
};

const OPTIONAL = new Set(POS_COLUMN_OPTIONS.map(({ value }) => value));

export function PosLineGrid({ lines, priced, visibleLineColumns, looseAllowed, onChange, onRemove, onFocusLine }: Props) {
  const visible = new Set(visibleLineColumns.filter((column) => OPTIONAL.has(column)));
  const optionalCellClass = "hidden lg:table-cell";
  const optionalMetadataClass = "hidden lg:block";
  const optionalValueColumns = ["MRP", "DISCOUNT", "TAXABLE", "GST"] as const;
  const shown = (column: PosLineColumn) => visible.has(column);
  const emptyColumnCount = 4 + optionalValueColumns.filter(shown).length;

  return (
    <section aria-label="Bill lines" className="overflow-hidden rounded-panel border border-line bg-raised" data-testid="pos-lines">
      <div className="overflow-x-auto">
        <table className="w-full table-fixed text-left text-[12px] lg:min-w-[950px]">
          <caption className="sr-only">Items in the current bill</caption>
          <thead className="bg-side text-[11px] font-medium text-ink-3">
            <tr>
              <th scope="col" className="w-[36%] px-2 py-2 sm:px-3">Item</th>
              <th scope="col" className="w-[22%] px-2 py-2 sm:px-3">Batch · expiry</th>
              <th scope="col" className="w-[22%] px-2 py-2 text-right sm:px-3 lg:w-[11%]">Qty</th>
              {shown("MRP") && <th scope="col" className={`${optionalCellClass} px-2 py-2 text-right`}>MRP</th>}
              {shown("DISCOUNT") && <th scope="col" className={`${optionalCellClass} px-2 py-2 text-right`}>Disc % / ₹</th>}
              {shown("TAXABLE") && <th scope="col" className={`${optionalCellClass} px-2 py-2 text-right`}>Taxable</th>}
              {shown("GST") && <th scope="col" className={`${optionalCellClass} px-2 py-2 text-right`}>GST % / ₹</th>}
              <th scope="col" className="w-[20%] px-2 py-2 text-right sm:px-3 lg:w-auto">Amount</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line">
            {lines.length === 0 ? (
              <tr>
                <td colSpan={emptyColumnCount} className="px-3 py-8 text-center text-[13px] text-ink-3">
                  No items in this bill yet.
                </td>
              </tr>
            ) : lines.map((line, i) => {
              const p = priced[i]?.batchId === line.batch.id ? priced[i] : undefined;
              const name = line.item.name ?? "";
              return (
                <tr key={line.key} data-testid="pos-line" onFocus={() => onFocusLine(line.key)}>
                  <td className="break-words px-2 py-2 align-top sm:px-3">
                    <span className="block font-medium text-ink">{name}</span>
                    <span className="block text-[11px] text-ink-3">{line.item.packLabel || "Pack not recorded"}</span>
                    {line.bundle && <span className="block text-[11px] text-ink-3" data-testid="pos-line-kit">{`In ${line.bundle}`}</span>}
                    {shown("MANUFACTURER") && line.item.manufacturerName && (
                      <span className={`${optionalMetadataClass} text-[11px] text-ink-3`}>{line.item.manufacturerName}</span>
                    )}
                    <span className="flex flex-wrap items-center gap-1">
                      {shown("HSN") && line.item.hsnCode && <span className={`${optionalMetadataClass} font-mono text-[11px] text-ink-3`}>HSN {line.item.hsnCode}</span>}
                      {shown("SCHEDULE") && line.item.schedule && <span className={`${optionalMetadataClass} w-fit`}><Badge tint={scheduleTint(line.item.schedule)}>{line.item.schedule}</Badge></span>}
                    </span>
                  </td>
                  <td className="break-words px-2 py-2 align-top sm:px-3">
                    <span className="block font-mono text-[11px] text-ink">{line.batch.batchNo}</span>
                    <span className="block text-[11px] text-ink-3">{line.batch.expiryDate ? formatDate(line.batch.expiryDate) : "—"}</span>
                    {needsFefoReason(line) && (
                      <Input
                        className="mt-1"
                        aria-label={`Why not the earliest expiry of ${name}`}
                        placeholder="Why not the earliest expiry?"
                        maxLength={200}
                        aria-invalid={!line.fefoReason.trim()}
                        value={line.fefoReason}
                        onChange={(e) => onChange(line.key, { fefoReason: e.target.value })}
                        data-testid="pos-fefo-reason"
                      />
                    )}
                  </td>
                  <td className="px-2 py-2 text-right align-top sm:px-3">
                    <Input
                      className="text-right font-mono"
                      inputMode="decimal"
                      aria-label={line.loose ? `Loose units of ${name}` : `Quantity of ${name}`}
                      aria-invalid={!validQty(line)}
                      value={line.qty}
                      onChange={(e) => onChange(line.key, { qty: e.target.value.trim() })}
                      data-testid="pos-qty"
                    />
                    {looseAllowed && canSellLoose(line.item) && (
                      <label className="mt-1 flex min-h-8 cursor-pointer items-center justify-end gap-1 text-[11px] text-ink-3">
                        <Checkbox checked={line.loose} onChange={(e) => onChange(line.key, { loose: e.target.checked, qty: "1" })} data-testid="pos-loose" />
                        Loose
                      </label>
                    )}
                  </td>
                  {shown("MRP") && <td className={`${optionalCellClass} px-2 py-2 text-right align-top font-mono tabular-nums`}>{money(line.batch.mrp)}</td>}
                  {shown("DISCOUNT") && (
                    <td className={`${optionalCellClass} px-2 py-2 text-right align-top font-mono tabular-nums`}>
                      <Input
                        className="text-right font-mono"
                        inputMode="decimal"
                        aria-label={`Discount percent on ${name}`}
                        aria-invalid={!validPct(line.discountPct)}
                        placeholder="%"
                        value={line.discountPct}
                        onChange={(e) => onChange(line.key, { discountPct: e.target.value.trim() })}
                        data-testid="pos-discount"
                      />
                      <span className="block">{money(p?.discount)}</span>
                    </td>
                  )}
                  {shown("TAXABLE") && <td className={`${optionalCellClass} px-2 py-2 text-right align-top font-mono tabular-nums`}>{money(p?.taxable)}</td>}
                  {shown("GST") && <td className={`${optionalCellClass} px-2 py-2 text-right align-top font-mono tabular-nums`}>{p ? `${p.gstRate}% · ${money(p.gst)}` : "—"}</td>}
                  <td className="break-words px-2 py-2 text-right align-top font-mono font-medium tabular-nums text-ink sm:px-3">
                    <span className="block" data-testid="pos-amount">{money(p?.total)}</span>
                    <Button variant="ghost" size="sm" aria-label={`Remove ${name} (Ctrl+Delete)`} onClick={() => onRemove(line.key)} data-testid="pos-remove">
                      <Icon name="x" />
                    </Button>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    </section>
  );
}

function money(value?: string | null) {
  return value == null ? "—" : formatMoney(value);
}

function scheduleTint(schedule: string): "blue" | "violet" | "red" | "slate" {
  const code = schedule.trim().toUpperCase();
  if (code === "H") return "blue";
  if (code === "H1") return "violet";
  if (code === "X" || code === "NDPS") return "red";
  return "slate";
}
