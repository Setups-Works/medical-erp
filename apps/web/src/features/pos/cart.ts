import type { PosBillRequest, PosItem } from "@meno/api-client";

export type PosBatchRef = NonNullable<PosItem["batches"]>[number];

/** One line of the bill being made. Amounts are never held here: the server's quote prices them. */
export type CartLine = {
  key: string;
  item: PosItem;
  batch: PosBatchRef;
  /** Packs, or units of one pack while {@link loose}. */
  qty: string;
  loose: boolean;
  discountPct: string;
  fefoReason: string;
  /** The kit this line came from (CAT-26): the server bills the component; this only labels it on the screen. */
  bundle?: string;
};

const QTY = /^\d{1,5}(\.\d{1,4})?$/;
const WHOLE = /^\d{1,6}$/;
const PCT = /^\d{1,3}(\.\d{1,2})?$/;

export const validQty = (line: CartLine) => (line.loose ? WHOLE : QTY).test(line.qty) && Number(line.qty) > 0;
export const validPct = (value: string) => value === "" || (PCT.test(value) && Number(value) <= 100);

export const canSellLoose = (item: PosItem) => Number(item.unitsPerPack ?? "0") > 1;

/** The first-expiry batch is the one that is offered (FEFO); batches arrive in that order from the server. */
export const needsFefoReason = (line: CartLine) => {
  const first = line.item.batches?.[0];
  return Boolean(first && line.batch.expiryDate && first.expiryDate && line.batch.expiryDate > first.expiryDate);
};

export function billBody(branchId: string | undefined, lines: CartLine[], billDiscountPct: string, partyId: string, customerName: string): PosBillRequest | null {
  if (lines.length === 0 || !validPct(billDiscountPct)) return null;
  if (lines.some((l) => !validQty(l) || !validPct(l.discountPct) || (needsFefoReason(l) && !l.fefoReason.trim()))) return null;
  return {
    branchId,
    partyId: partyId || undefined,
    customerName: partyId ? undefined : customerName.trim() || undefined,
    billDiscountPct: billDiscountPct || undefined,
    lines: lines.map((l) => ({
      itemId: l.item.id!,
      batchId: l.batch.id!,
      qty: l.loose ? undefined : l.qty,
      looseQty: l.loose ? l.qty : undefined,
      discountPct: l.discountPct || undefined,
      fefoReason: needsFefoReason(l) ? l.fefoReason.trim() : undefined,
    })),
  };
}
