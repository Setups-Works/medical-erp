"use client";

import { forwardRef, useImperativeHandle, useRef } from "react";
import type { PosQuote, PosLastRate } from "@marunthagam/api-client";
import type { PosLineColumn } from "@marunthagam/validation";
import { formatKeys, isMac, Badge, Button, Checkbox, Icon, Input, Select, cn, formatMoney } from "@marunthagam/ui";
import { canSellLoose, needsFefoReason, nextBatch, overStock, validPct, validQty, type CartLine } from "../cart";
import { POS_COLUMN_OPTIONS } from "../columns";
import { scheduleTint } from "../schedule";

type Props = {
  lines: CartLine[];
  /** The server's pricing of the same lines, in order. */
  priced: NonNullable<PosQuote["lines"]>;
  current: string;
  visibleLineColumns: PosLineColumn[];
  looseAllowed: boolean;
  onChange: (key: string, change: Partial<CartLine>) => void;
  onRemove: (key: string) => void;
  onFocusLine: (key: string) => void;
  onStep: (key: string, by: 1 | -1) => void;
  /** MKT-05: the chosen customer's last price, by medicine id. */
  lastRates?: Map<string, PosLastRate>;
  /** Enter, Esc, or up from the first line: back to the search box. */
  onLeave: () => void;
  /** F1 and Alt S, for the current line. */
  onInfo: (line: CartLine) => void;
  onAlternatives: (line: CartLine) => void;
};

export type PosLineGridHandle = { focusLine: (row: number) => void };

const OPTIONAL = new Set(POS_COLUMN_OPTIONS.map(({ value }) => value));
/** The cells the arrow keys move between, left to right. */
const BATCH = 0, QTY = 1, DISCOUNT = 2;
const optional = "hidden lg:table-cell";
const head = "sticky top-0 z-[1] bg-raised px-2 py-2.5 font-medium";

/** The bill's lines as a keyboard grid: arrows move between batch, quantity and discount; Alt + arrows change the batch. */
export const PosLineGrid = forwardRef<PosLineGridHandle, Props>(function PosLineGrid({ lines, priced, current, visibleLineColumns, looseAllowed, onChange, onRemove, onFocusLine, onStep, onLeave, lastRates, onInfo, onAlternatives }, ref) {
  const table = useRef<HTMLTableElement>(null);
  const visible = new Set(visibleLineColumns.filter((column) => OPTIONAL.has(column)));
  const shown = (column: PosLineColumn) => visible.has(column);
  const columnCount = 6 + (["MRP", "DISCOUNT", "TAXABLE", "GST"] as const).filter(shown).length;

  const focusCell = (row: number, column: number) => {
    const el = table.current?.querySelector<HTMLElement>(`[data-cell="${row}:${column}"] :is(input,button)`);
    if (!el || el.offsetParent === null) return false;
    el.focus();
    if (el instanceof HTMLInputElement) el.select();
    el.closest("tr")?.scrollIntoView({ block: "nearest" });
    return true;
  };
  useImperativeHandle(ref, () => ({ focusLine: (row) => void focusCell(row < 0 ? lines.length - 1 : row, QTY) }));

  // Capture, so the arrows reach the grid before the batch list opens on them.
  const onKey = (e: React.KeyboardEvent) => {
    const target = e.target as HTMLElement;
    if (e.ctrlKey || e.metaKey || !table.current?.contains(target)) return;
    const input = target instanceof HTMLInputElement && target.type !== "checkbox" ? target : null;
    const done = () => {
      e.preventDefault();
      e.stopPropagation();
    };
    if (e.key === "Escape" || (e.key === "Enter" && input)) {
      done();
      return onLeave();
    }
    const at = target.closest<HTMLElement>("[data-cell]")?.dataset.cell?.split(":").map(Number);
    if (!at) return;
    const [row, column] = at as [number, number];
    const line = lines[row];
    if (!line) return;
    if (e.key === "ArrowDown" || e.key === "ArrowUp") {
      done();
      const by = e.key === "ArrowDown" ? 1 : -1;
      if (e.altKey) onChange(line.key, { batch: nextBatch(line, by), fefoReason: "" });
      else if (row + by < 0) onLeave();
      else focusCell(row + by, column);
    } else if (e.key === "ArrowLeft" && column > BATCH && (!input || input.selectionStart === 0)) {
      done();
      focusCell(row, column - 1);
    } else if (e.key === "ArrowRight" && column < DISCOUNT && (!input || input.selectionEnd === input.value.length)) {
      if (focusCell(row, column + 1)) done();
    } else if (column === QTY && (e.key === "+" || e.key === "-")) {
      done();
      onStep(line.key, e.key === "+" ? 1 : -1);
    }
  };

  return (
    <section aria-label="Bill lines" className="min-h-48 flex-1 overflow-auto bg-raised" data-testid="pos-lines">
      <table ref={table} onKeyDownCapture={onKey} className={cn("w-full table-fixed text-left text-[13px]", shown("TAXABLE") ? "lg:min-w-[760px]" : "lg:min-w-[660px]")}>
        <caption className="sr-only">Items in the current bill</caption>
        <thead className="text-[11.5px] text-ink-3">
          <tr className="shadow-[inset_0_-1px_0_0_var(--line)]">
            <th scope="col" className={cn(head, optional, "w-10 pl-5")}>#</th>
            <th scope="col" className={cn(head, "w-[36%] pl-4 lg:w-auto lg:pl-2")}>Medicine</th>
            <th scope="col" className={cn(head, "w-[25%] lg:w-[142px]")}>Batch · expiry</th>
            <th scope="col" className={cn(head, "w-[17%] text-right lg:w-[76px]")}>Qty</th>
            {shown("MRP") && <th scope="col" className={cn(head, optional, "w-[78px] text-right")}>MRP</th>}
            {shown("DISCOUNT") && <th scope="col" className={cn(head, optional, "w-[70px] text-right")}>Disc %</th>}
            {shown("TAXABLE") && <th scope="col" className={cn(head, optional, "w-[86px] text-right")}>Taxable</th>}
            {shown("GST") && <th scope="col" className={cn(head, optional, "w-[66px] text-right")}>GST</th>}
            <th scope="col" className={cn(head, "w-[22%] pr-4 text-right lg:w-[88px] lg:pr-2")}>Amount</th>
            <th scope="col" className={cn(head, optional, "w-11")}><span className="sr-only">Remove</span></th>
          </tr>
        </thead>
        <tbody className="divide-y divide-line">
          {lines.length === 0 ? (
            <tr>
              <td colSpan={columnCount} className="px-3 py-16 text-center text-[13.5px] text-ink-3">
                <b className="mb-1 block text-[15px] font-medium text-ink-2">No items in this bill yet.</b>
                Scan a barcode or press F2 and type a medicine or salt name.
              </td>
            </tr>
          ) : lines.map((line, i) => {
            const p = priced[i]?.batchId === line.batch.id ? priced[i] : undefined;
            const name = line.item.name ?? "";
            const remove = (className: string) => (
              <Button variant="ghost" size="sm" className={cn("px-1.5 text-ink-3 hover:text-critical", className)} aria-label={`Remove ${name} (Ctrl+Delete)`} title={formatKeys("Ctrl+Delete", isMac())} tabIndex={-1} onClick={() => onRemove(line.key)}>
                <Icon name="x" />
              </Button>
            );
            return (
              <tr key={line.key} data-testid="pos-line" aria-current={line.key === current || undefined} className={cn(line.key === current && "bg-accent-wash")} onFocus={() => onFocusLine(line.key)} onClick={() => onFocusLine(line.key)}>
                <td className={cn(optional, "py-2 pl-5 align-top text-[12px] leading-8 text-ink-4")}>{i + 1}</td>
                <td className="break-words py-2 pr-2 pl-4 align-top lg:pl-2">
                  <span className="flex flex-wrap items-center gap-1.5 font-medium text-ink">
                    {name}
                    {shown("SCHEDULE") && line.item.schedule && <Badge tint={scheduleTint(line.item.schedule)}>{line.item.schedule}</Badge>}
                  </span>
                  <small className="block text-[12px] text-ink-3 lg:truncate">{[line.item.composition, line.item.packLabel || "Pack not recorded"].filter(Boolean).join(" · ")}</small>
                  {shown("MANUFACTURER") && line.item.manufacturerName && <small className="hidden truncate text-[12px] text-ink-3 lg:block">{line.item.manufacturerName}</small>}
                  {shown("HSN") && line.item.hsnCode && <small className="hidden font-mono text-[11px] text-ink-3 lg:block">HSN {line.item.hsnCode}</small>}
                  {lastRates?.get(line.item.id ?? "") && <small className="block text-[12px] text-ink-3" data-testid="pos-last-rate">{lastRate(lastRates.get(line.item.id ?? "")!)}</small>}
                  {line.bundle && <small className="block text-[12px] text-ink-3" data-testid="pos-line-kit">{`In ${line.bundle}`}</small>}
                  {line.convertedFrom && <small className="block text-[12px] text-ink-3" data-testid="pos-line-converted">{`Instead of ${line.convertedFrom.name}`}</small>}
                  {line.key === current && (
                    <span className="flex flex-wrap gap-x-3">
                      <Button variant="link" tabIndex={-1} className="text-[12px]" onClick={() => onInfo(line)} data-testid="pos-line-info">Info</Button>
                      <Button variant="link" tabIndex={-1} className="text-[12px]" onClick={() => onAlternatives(line)} data-testid="pos-line-alternatives">Alternatives</Button>
                    </span>
                  )}
                  <span className="lg:hidden">{remove("-ml-1.5")}</span>
                </td>
                <td className="px-2 py-2 align-top" data-testid="pos-line-batch">
                  <div data-cell={`${i}:${BATCH}`}>
                    <Select
                      aria-label={`Batch of ${name}`}
                      className="h-8 gap-1 px-2 font-mono text-[12px]"
                      value={line.batch.id}
                      options={(line.item.batches ?? []).map((b) => ({ value: b.id ?? "", label: `${b.batchNo} · ${expiry(b.expiryDate)} · ${b.onHandQty} left` }))}
                      onValueChange={(id) => {
                        const batch = line.item.batches?.find((b) => b.id === id);
                        if (batch) onChange(line.key, { batch, fefoReason: "" });
                      }}
                    />
                  </div>
                  <small className="block text-[11px] tabular-nums text-ink-3" data-testid="pos-batch-stock">{line.batch.onHandQty} left{(line.item.batches?.length ?? 0) > 1 && `, ${line.item.batches!.length} batches`}</small>
                  {line.batch.suggestedDiscountPct && line.discountPct !== line.batch.suggestedDiscountPct && (
                    <Button variant="link" tabIndex={-1} className="text-[11.5px]" onClick={() => onChange(line.key, { discountPct: line.batch.suggestedDiscountPct })} data-testid="pos-near-expiry">Near expiry: give {line.batch.suggestedDiscountPct}%</Button>
                  )}
                  {needsFefoReason(line) && (
                    <Input
                      className="mt-1 h-8 px-2 text-[12px]"
                      aria-label={`Why not the earliest expiry of ${name}`}
                      placeholder="Why not the earliest?"
                      maxLength={200}
                      aria-invalid={!line.fefoReason.trim()}
                      value={line.fefoReason}
                      onChange={(e) => onChange(line.key, { fefoReason: e.target.value })}
                      data-testid="pos-fefo-reason"
                    />
                  )}
                </td>
                <td className="px-2 py-2 text-right align-top">
                  <div data-cell={`${i}:${QTY}`}>
                    <Input
                      className={cn("h-8 px-2 text-right text-[13px] tabular-nums", overStock(line) && "shadow-[inset_0_0_0_1.5px_var(--warning)]")}
                      inputMode="decimal"
                      title={`${line.batch.onHandQty} in stock`}
                      aria-label={line.loose ? `Loose units of ${name}` : `Quantity of ${name}`}
                      aria-invalid={!validQty(line)}
                      value={line.qty}
                      onChange={(e) => onChange(line.key, { qty: e.target.value.trim() })}
                      data-testid="pos-qty"
                    />
                  </div>
                  {looseAllowed && canSellLoose(line.item) && (
                    <label className="mt-1 flex cursor-pointer items-center justify-end gap-1 text-[11px] text-ink-3 pointer-coarse:min-h-8">
                      <Checkbox checked={line.loose} onChange={(e) => onChange(line.key, { loose: e.target.checked, qty: "1" })} data-testid="pos-loose" />
                      Loose
                    </label>
                  )}
                </td>
                {shown("MRP") && <td className={cn(optional, "px-2 py-2 text-right align-top leading-8 tabular-nums text-ink-2")}>{money(line.batch.mrp)}</td>}
                {shown("DISCOUNT") && (
                  <td className={cn(optional, "px-2 py-2 text-right align-top")}>
                    <div data-cell={`${i}:${DISCOUNT}`}>
                      <Input
                        className="h-8 px-2 text-right text-[13px] tabular-nums"
                        inputMode="decimal"
                        aria-label={`Discount percent on ${name}`}
                        aria-invalid={!validPct(line.discountPct)}
                        placeholder="0"
                        value={line.discountPct}
                        onChange={(e) => onChange(line.key, { discountPct: e.target.value.trim() })}
                        data-testid="pos-discount"
                      />
                    </div>
                    {/[1-9]/.test(p?.discount ?? "") && <small className="block text-[11px] tabular-nums text-ink-3">{money(p?.discount)}</small>}
                  </td>
                )}
                {shown("TAXABLE") && <td className={cn(optional, "px-2 py-2 text-right align-top leading-8 tabular-nums text-ink-2")}>{money(p?.taxable)}</td>}
                {shown("GST") && (
                  <td className={cn(optional, "px-2 py-2 text-right align-top tabular-nums text-ink-3")}>
                    <span className="block leading-8">{line.item.gstRate ? `${line.item.gstRate}%` : "—"}</span>
                    {p && <small className="-mt-1 block text-[11px]">{money(p.gst)}</small>}
                  </td>
                )}
                <td className="break-words py-2 pr-4 pl-2 text-right align-top leading-8 font-medium tabular-nums text-ink lg:pr-2" data-testid="pos-amount">{money(p?.total)}</td>
                <td className={cn(optional, "py-2 align-top")}>{remove("h-8")}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
});

const lastRate = (r: PosLastRate) =>
  `Last: ${formatMoney(r.rate)}${/[1-9]/.test(r.discountPct ?? "") ? ` less ${r.discountPct}%` : ""} · ${r.docDate?.split("-").reverse().join("-")}`;

const money = (value?: string | null) => (value == null ? "—" : formatMoney(value));

/** Expiry as printed on a pack: 06/27. */
const expiry = (date: string | undefined) => (date ? `${date.slice(5, 7)}/${date.slice(2, 4)}` : "—");
