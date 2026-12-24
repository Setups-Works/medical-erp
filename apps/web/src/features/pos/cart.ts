import type { HeldBillDetail, HeldBillHoldRequest, HeldBillLine, PosBillRequest, PosConversion, PosItem, PosLastBill } from "@marunthagam/api-client";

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
  /** The medicine this line replaced (POS-23); printed nowhere, kept on the bill for the pharmacist's record. */
  convertedFrom?: { id: string; name: string };
};

/** A service on the bill (POS-26): no stock; its rate, GST and amount come from the server. */
export type BillService = { serviceId: string; name: string; qty: string };

const QTY = /^\d{1,5}(\.\d{1,4})?$/;
const WHOLE = /^\d{1,6}$/;
const PCT = /^\d{1,3}(\.\d{1,2})?$/;

export const validQty = (line: CartLine) => (line.loose ? WHOLE : QTY).test(line.qty) && Number(line.qty) > 0;
export const validPct = (value: string) => value === "" || (PCT.test(value) && Number(value) <= 100);

export const validServiceQty = (qty: string) => /^\d{1,5}(\.\d{1,4})?$/.test(qty) && Number(qty) > 0;

export const canSellLoose = (item: PosItem) => Number(item.unitsPerPack ?? "0") > 1;

/** The first-expiry batch is the one that is offered (FEFO); batches arrive in that order from the server. */
export const needsFefoReason = (line: CartLine) => {
  const first = line.item.batches?.[0];
  return Boolean(first && line.batch.expiryDate && first.expiryDate && line.batch.expiryDate > first.expiryDate);
};

export function billBody(branchId: string | undefined, lines: CartLine[], billDiscountPct: string, partyId: string, customerName: string, services: BillService[] = []): PosBillRequest | null {
  if ((lines.length === 0 && services.length === 0) || services.some((s) => !validServiceQty(s.qty)) || !validPct(billDiscountPct)) return null;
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
      convertedFromItemId: l.convertedFrom?.id,
    })),
    services: services.length > 0 ? services.map((s) => ({ serviceId: s.serviceId, qty: s.qty })) : undefined,
  };
}

/** Quantities have at most 4 decimals: whole ten-thousandths, so nothing is added up in floating point. */
const SCALE = 10_000n;
const scaled = (value: string | undefined) => {
  const [whole = "0", fraction = ""] = (value ?? "0").split(".");
  return BigInt(whole || "0") * SCALE + BigInt((fraction + "0000").slice(0, 4));
};
const unscaled = (value: bigint) => {
  const fraction = String(value % SCALE).padStart(4, "0").replace(/0+$/, "");
  return `${value / SCALE}${fraction ? `.${fraction}` : ""}`;
};
const divide = (n: bigint, d: bigint) => (n * 2n + d) / (d * 2n);

/** POS-23: the bill with the confirmed swaps made; the line keeps its key, so the selection stays where it was. */
export function applyConversions(lines: CartLine[], chosen: PosConversion[]): CartLine[] {
  return lines.map((line, i) => {
    const swap = chosen.find((c) => c.line === i && c.fromItemId === line.item.id);
    const batch = swap?.item?.batches?.find((b) => b.id === swap.batchId);
    if (!swap?.item || !batch) return line;
    const loose = Boolean(swap.looseQty);
    // Swapping a line twice still remembers what was first asked for.
    const from = line.convertedFrom ?? { id: line.item.id ?? "", name: line.item.name ?? "" };
    return { key: line.key, item: swap.item, batch, qty: (loose ? swap.looseQty : swap.qty) ?? "1", loose, discountPct: "", fefoReason: "", convertedFrom: from };
  });
}

/** The stock of all batches of a medicine, as decimal text. */
export const totalStock = (item: PosItem) => unscaled((item.batches ?? []).reduce((sum, b) => sum + scaled(b.onHandQty), 0n));

/** What the line takes from its batch, in packs: a held bill has no loose quantity, so 5 of a strip of 10 is 0.5. */
export const packsOf = (line: CartLine) =>
  line.loose ? unscaled(divide(scaled(line.qty) * SCALE, scaled(line.item.unitsPerPack))) : unscaled(scaled(line.qty));

export const overStock = (line: CartLine) => validQty(line) && scaled(packsOf(line)) > scaled(line.batch.onHandQty);

/** The next (or earlier) batch of the line's medicine, wrapping round. */
export function nextBatch(line: CartLine, by: 1 | -1): PosBatchRef {
  const all = line.item.batches ?? [];
  const at = all.findIndex((b) => b.id === line.batch.id);
  return all[(at + by + all.length) % all.length] ?? line.batch;
}

/** What a held bill can't store (bill discount, prescription) goes in its notes, so the counter is told at recall. */
export function holdRequest(branchId: string | undefined, lines: CartLine[], customer: { id: string; name: string }, notes: string): HeldBillHoldRequest | null {
  if (lines.length === 0 || lines.some((l) => !validQty(l) || !validPct(l.discountPct))) return null;
  return {
    branchId,
    partyId: customer.id || undefined,
    customerName: customer.id ? undefined : customer.name.trim() || undefined,
    notes: notes || undefined,
    lines: lines.map((l) => ({ itemId: l.item.id!, batchId: l.batch.id!, qty: packsOf(l), mrp: l.batch.mrp, rate: l.batch.rate, discountPct: l.discountPct || undefined })),
  };
}

/** A held line on today's stock and price: its own batch if it is still on the shelf, else the first to expire. */
export function heldToCart(held: HeldBillLine, item: PosItem | undefined, looseSale: boolean): CartLine | null {
  const batch = item?.batches?.find((b) => b.id === held.batchId) ?? item?.batches?.[0];
  if (!item || !batch) return null;
  const packs = scaled(held.qty);
  const loose = packs % SCALE !== 0n && looseSale && canSellLoose(item);
  return {
    key: crypto.randomUUID(),
    item,
    batch,
    qty: loose ? String(divide(packs * scaled(item.unitsPerPack), SCALE * SCALE)) : unscaled(packs),
    loose,
    discountPct: held.discountPct && scaled(held.discountPct) > 0n ? held.discountPct : "",
    fefoReason: "",
  };
}

/** POS-17: a line of the customer's last bill on today's stock and price; null when the medicine has none. Discounts are not carried over. */
export function repeatLine(last: NonNullable<PosLastBill["lines"]>[number], looseSale: boolean): CartLine | null {
  const item = last.item;
  const batch = item?.batches?.[0];
  if (!item || !batch) return null;
  const loose = Boolean(last.looseQty) && looseSale && canSellLoose(item);
  return { key: crypto.randomUUID(), item, batch, qty: loose ? last.looseQty! : unscaled(scaled(last.qty)), loose, discountPct: "", fefoReason: "" };
}

/** What the person must know after a recall: another batch was taken, free quantity is not billed here, and the notes. */
export function recallNotes(bill: HeldBillDetail, lines: CartLine[]): string[] {
  const held = bill.lines ?? [];
  const moved = lines.filter((l) => held.some((h) => h.itemId === l.item.id && h.batchId) && !held.some((h) => h.batchId === l.batch.id)).map((l) => l.item.name ?? "");
  const free = held.filter((h) => scaled(h.freeQty) > 0n).map((h) => h.itemName ?? "");
  return [
    ...(moved.length ? [`Now on another batch: ${moved.join(", ")}.`] : []),
    ...(free.length ? [`Free quantity was not brought back: ${free.join(", ")}.`] : []),
    ...(bill.notes ? [bill.notes] : []),
  ];
}
