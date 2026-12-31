/**
 * Counter search and pricing from the offline copy (DSK-02, POS-15), for when the server can't be reached. The maths is
 * @marunthagam/billing-engine's twin of the server's; what the server would have to decide (prescriptions, schedule
 * registers, offers, services) is refused here, never approximated. Saved customers are billed on the terms in the copy.
 */
import type { OfflineItem, PosBillRequest, PosItem, PosItems, PosQuote, PosSafetyWarning } from "@marunthagam/api-client";
import { Dec, counterBill, type CounterLineInput, d, fixed, round } from "@marunthagam/billing-engine";
import type { OfflineCopy } from "@/features/offline/types";
import { customerInCopy } from "./customers";

export type Refusal = { code: string; message: string; field?: string };
export type OfflineQuote = { ok: true; quote: PosQuote } | ({ ok: false } & Refusal);

/** What waiting bills have already taken, in packs, by batch id. */
export type Taken = ReadonlyMap<string, Dec>;

const SLACK = d("0.001");
const MAX_LINES = 100;
const MAX_QTY = d("100000");
const DECIMAL = /^\d{1,9}(\.\d{1,4})?$/;
const PCT = /^\d{1,3}(\.\d{1,2})?$/;
/** A wrong clock or time zone is not a stale copy. */
const CLOCK_TOLERANCE_MS = 6 * 60 * 60 * 1000;

const IST_OFFSET_MS = 330 * 60 * 1000;

/** The business day is India's, as on the server. */
export const businessDate = (now: Date): string => new Date(now.getTime() + IST_OFFSET_MS).toISOString().slice(0, 10);

const addDays = (day: string, days: number): string => new Date(Date.parse(`${day}T00:00:00Z`) + days * 86_400_000).toISOString().slice(0, 10);

const plain = (x: Dec): string => x.toString();

/** Why the whole copy can't be billed from, or null. */
export function catalogueProblem(c: OfflineCopy, now: Date): string | null {
  const made = Date.parse(c.generatedAt ?? "");
  if (!Number.isFinite(made) || made - now.getTime() > CLOCK_TOLERANCE_MS) return "This computer's date looks wrong. Set the correct date and time, then connect to Marunthagam.";
  if (now.getTime() - made > (c.maxAgeHours ?? 0) * 3_600_000) return "The offline copy of stock and prices is too old. Connect to Marunthagam to keep billing.";
  return null;
}

/** The packs each batch has given to bills that have not reached the server, read from their signed payloads. */
export function takenByBills(c: OfflineCopy | null, payloads: readonly string[]): Map<string, Dec> {
  const perPack = new Map((c?.items ?? []).map((i) => [i.id ?? "", i.unitsPerPack]));
  const taken = new Map<string, Dec>();
  for (const payload of payloads) {
    let bill: PosBillRequest;
    try {
      bill = JSON.parse(payload) as PosBillRequest;
    } catch {
      continue;
    }
    for (const line of bill.lines ?? []) {
      const packs = line.looseQty ? round(d(line.looseQty).div(perPack.get(line.itemId) || "1"), 4) : d(line.qty || "0");
      taken.set(line.batchId, (taken.get(line.batchId) ?? d(0)).plus(packs));
    }
  }
  return taken;
}

/** The batches the counter may still sell from, first expiry first, less what waiting bills took. */
function sellable(c: OfflineCopy, item: OfflineItem, taken: Taken, now: Date) {
  const blocked = addDays(businessDate(now), (c.expiryBlockDays ?? 0) - 1);
  return (item.batches ?? [])
    .filter((b) => (b.expiryDate ?? "") > blocked)
    .map((b) => ({ ...b, left: d(b.onHandQty ?? "0").minus(taken.get(b.id ?? "") ?? 0) }))
    .filter((b) => b.left.greaterThan(0));
}

function posItem(c: OfflineCopy, item: OfflineItem, taken: Taken, now: Date, barcodeMatch: boolean): PosItem {
  return {
    id: item.id,
    code: item.code,
    name: item.name,
    genericName: item.genericName,
    composition: item.composition,
    manufacturerName: item.manufacturerName,
    packLabel: item.packLabel,
    unitsPerPack: item.unitsPerPack,
    hsnCode: item.hsnCode,
    schedule: item.schedule,
    gstRate: item.gstRate,
    discontinued: item.discontinued,
    barcodeMatch,
    batches: sellable(c, item, taken, now).map((b) => ({ id: b.id, batchNo: b.batchNo, expiryDate: b.expiryDate, mrp: b.mrp, rate: b.rate, onHandQty: plain(b.left) })),
  };
}

/** A medicine of the copy as the counter sells it now. */
export function itemFromCopy(c: OfflineCopy, taken: Taken, id: string, now: Date): PosItem | undefined {
  const item = c.items?.find((i) => i.id === id);
  return item && posItem(c, item, taken, now, false);
}

const FOUND_MAX = 20;

/** As the server searches: exact barcode or code first, then names that start with the words, then ones that hold them. */
export function searchOffline(c: OfflineCopy, taken: Taken, text: string, now: Date): PosItems {
  const q = text.trim().replace(/\s+/g, " ").toLowerCase();
  if (q.length < 2) return { items: [], bundles: [], similar: false };
  const hits: { item: OfflineItem; rank: number; barcode: boolean }[] = [];
  for (const item of c.items ?? []) {
    const barcode = (item.barcodes ?? []).includes(q);
    const name = (item.name ?? "").toLowerCase();
    const rank = barcode ? 0 : (item.code ?? "").toLowerCase() === q ? 1 : name.startsWith(q) ? 2
      : [name, item.genericName, item.composition, item.code, item.manufacturerName].some((v) => (v ?? "").toLowerCase().includes(q)) ? 3 : -1;
    if (rank >= 0) hits.push({ item, rank, barcode });
  }
  hits.sort((a, b) => a.rank - b.rank || (a.item.name ?? "").localeCompare(b.item.name ?? ""));
  return { items: hits.slice(0, FOUND_MAX).map((h) => posItem(c, h.item, taken, now, h.barcode)), bundles: [], similar: false };
}

const BLOCKED: Record<string, (name: string) => string> = {
  PRESCRIPTION: (n) => `${n} needs a prescription, which can't be checked offline. Sell it when the connection returns.`,
  REGISTER: (n) => `${n} goes in a schedule register, which needs the connection. Sell it when the connection returns.`,
  NO_TAX_RATE: (n) => `There is no GST rate for ${n}. Set its HSN code and rate when you are online.`,
};

/** Why these medicines can't be sold without the server, or null. Also checked before keeping a bill priced online. */
export function blockedOffline(c: OfflineCopy, itemIds: readonly string[], now: Date): Refusal | null {
  const items = new Map((c.items ?? []).map((i) => [i.id ?? "", i]));
  for (const id of itemIds) {
    const item = items.get(id);
    if (!item) return { code: "OFFLINE_ITEM_UNKNOWN", message: "A medicine on this bill isn't in the offline copy, so its rules can't be checked. Sell it when the connection returns." };
    if (item.blockReason) return { code: `OFFLINE_${item.blockReason}`, message: (BLOCKED[item.blockReason] ?? BLOCKED.PRESCRIPTION!)(item.name ?? "") };
    if (item.rateValidTo && item.rateValidTo < businessDate(now)) return { code: "OFFLINE_RATE_CHANGED", message: `The GST rate of ${item.name} has changed since the last refresh. Connect to Marunthagam to bill it.` };
  }
  return null;
}

/** What the server would need to decide for a bill like this; the counter refuses it instead. */
function serverOnly(c: OfflineCopy, body: PosBillRequest): Refusal | null {
  if (body.partyId && !customerInCopy(c, body.partyId)) return { code: "OFFLINE_CUSTOMER", message: "This customer needs the connection. Choose Walk-in, or another customer, to bill offline.", field: "partyId" };
  if (body.prescriptionId) return { code: "OFFLINE_PRESCRIPTION", message: "A captured prescription can't be checked offline. Remove it to bill." };
  if (body.couponCode) return { code: "OFFLINE_COUPON", message: "Coupons need the connection. Remove the code to bill offline." };
  if (body.services?.length) return { code: "OFFLINE_SERVICES", message: "Services need the connection. Remove them to bill offline." };
  return null;
}

const refuse = (code: string, message: string, field?: string): OfflineQuote => ({ ok: false, code, message, field });

/** The bill priced as the server would price it without offers, or why it can't be. */
export function offlineQuote(c: OfflineCopy, taken: Taken, body: PosBillRequest, now: Date): OfflineQuote {
  const stale = catalogueProblem(c, now);
  if (stale) return refuse("OFFLINE_STALE", stale);
  const only = serverOnly(c, body);
  if (only) return { ok: false, ...only };
  const lines = body.lines ?? [];
  if (lines.length === 0) return refuse("OFFLINE_EMPTY", "Add at least one medicine to the bill.");
  if (lines.length > MAX_LINES) return refuse("OFFLINE_TOO_MANY_LINES", `A bill can have at most ${MAX_LINES} lines.`);
  const blocked = blockedOffline(c, lines.map((l) => l.itemId), now);
  if (blocked) return { ok: false, ...blocked };

  const items = new Map((c.items ?? []).map((i) => [i.id ?? "", i]));
  const billPct = body.billDiscountPct || "0";
  const own = body.partyId ? customerInCopy(c, body.partyId)?.maxDiscountPct : undefined;
  const used = new Map<string, Dec>();
  const ofItem = new Map<string, Dec>();
  const inputs: CounterLineInput[] = [];
  const chosen: { item: OfflineItem; batch: ReturnType<typeof sellable>[number]; looseQty?: string; discountPct: string }[] = [];

  for (const [i, line] of lines.entries()) {
    const at = `lines[${i}].`;
    const item = items.get(line.itemId)!;
    const batches = sellable(c, item, taken, now);
    const batch = batches.find((b) => b.id === line.batchId);
    if (!batch) return refuse("OFFLINE_BATCH_NOT_SELLABLE", `This batch of ${item.name} can't be sold (no stock left on this computer, or expired).`, `${at}batchId`);
    const loose = Boolean(line.looseQty?.trim());
    if (loose && !(c.looseSale && d(item.unitsPerPack || "0").greaterThan(1))) return refuse("OFFLINE_LOOSE", `${item.name} can't be sold loose.`, `${at}looseQty`);
    const qtyText = (loose ? line.looseQty : line.qty) ?? "";
    const valid = DECIMAL.test(qtyText) && d(qtyText).greaterThan(0) && d(qtyText).lessThan(MAX_QTY) && (!loose || d(qtyText).isInteger());
    if (!valid) return refuse("OFFLINE_QTY", "Enter a quantity above 0.", `${at}${loose ? "looseQty" : "qty"}`);
    const pct = line.discountPct || "0";
    if (!PCT.test(pct) || !PCT.test(billPct) || d(pct).greaterThan(100) || d(billPct).greaterThan(100)) return refuse("OFFLINE_DISCOUNT", "Enter a discount from 0 to 100, with up to 2 decimals.", `${at}discountPct`);
    const combined = d(pct).plus(billPct).minus(d(pct).times(billPct).div(100));
    const limit = own != null && d(own).lessThan(item.maxDiscountPct || "0") ? own : item.maxDiscountPct || "0";
    if (combined.greaterThan(0) && combined.greaterThan(limit)) return refuse("OFFLINE_DISCOUNT_ABOVE_LIMIT", `The discount on ${item.name} is above the limit of ${limit}%. A manager can't approve it offline.`, `${at}discountPct`);
    const first = batches[0]!;
    if (c.fefoDefault && (batch.expiryDate ?? "") > (first.expiryDate ?? "")) {
      if (!line.fefoReason?.trim()) return refuse("OFFLINE_FEFO_REASON", `An earlier-expiry batch of ${item.name} is in stock. Say why you are passing it over.`, `${at}fefoReason`);
      if (!c.fefoOverride) return refuse("OFFLINE_FEFO_PERMISSION", "You don't have permission to pass over the earlier-expiry batch.", `${at}batchId`);
    }
    inputs.push({ packRate: batch.rate!, packMrp: batch.mrp!, unitsPerPack: item.unitsPerPack ?? undefined, ...(loose ? { looseQty: qtyText } : { qty: qtyText }), discountPct: pct, billDiscountPct: billPct, gstRate: item.gstRate!, cessPct: item.cessRate ?? "0" });
    chosen.push({ item, batch, looseQty: loose ? qtyText : undefined, discountPct: pct });
  }

  // Over the counter the supply is where the shop is (GST-01); customers billed by another state are not in the copy.
  const bill = counterBill({ mode: c.mrpInclusive ? "MRP_INCLUSIVE" : "EXCLUSIVE", intraState: true, roundToRupee: Boolean(c.roundToRupee), lines: inputs });
  for (const [i, priced] of bill.lines.entries()) {
    const { item, batch } = chosen[i]!;
    const at = `lines[${i}].`;
    if (priced.aboveMrp) return refuse("OFFLINE_ABOVE_MRP", `${item.name} would be billed above its MRP.`, `${at}batchId`);
    const total = (used.get(batch.id!) ?? d(0)).plus(priced.stockPacks);
    used.set(batch.id!, total);
    if (total.minus(batch.left).greaterThan(SLACK)) return refuse("OFFLINE_STOCK_SHORT", `Batch ${batch.batchNo} has only ${plain(batch.left)} left on this computer.`, `${at}qty`);
    if (d(item.reservedQty || "0").greaterThan(0)) {
      const sold = (ofItem.get(item.id!) ?? d(0)).plus(priced.stockPacks);
      ofItem.set(item.id!, sold);
      const available = sellable(c, item, taken, now).reduce((sum, b) => sum.plus(b.left), d(0)).minus(item.reservedQty!);
      if (sold.minus(available).greaterThan(SLACK)) return refuse("OFFLINE_STOCK_RESERVED", `${item.name}: the rest is reserved for an order or a held bill.`, `${at}qty`);
    }
  }

  return {
    ok: true,
    quote: {
      interState: false,
      offers: [],
      services: [],
      lines: bill.lines.map((priced, i) => {
        const { item, batch, looseQty, discountPct } = chosen[i]!;
        return {
          itemId: item.id, batchId: batch.id, itemName: item.name, packLabel: item.packLabel, manufacturerName: item.manufacturerName,
          hsnCode: item.hsnCode, schedule: item.schedule, batchNo: batch.batchNo, expiryDate: batch.expiryDate,
          qty: priced.stockPacks, looseQty, mrp: fixed(d(batch.mrp!), 2), rate: priced.unitRate, discountPct,
          discount: priced.itemDiscount, billDiscount: priced.billDiscount, taxable: priced.taxable, gstRate: item.gstRate,
          gst: priced.gst, cess: priced.cess, total: priced.total, offerDiscount: "0.00",
        };
      }),
      totals: { ...bill.totals, services: "0.00", offerDiscount: "0.00" },
    },
  };
}

/**
 * CMP-13 offline: medicines on the bill that share a salt, or whose salts the drug reference says interact. Keys are
 * the server's, so what was read here is recorded as confirmed when the bill arrives. Customers with a health
 * record are not in the copy, so allergies never need checking here.
 */
export function offlineWarnings(c: OfflineCopy, itemIds: readonly string[]): PosSafetyWarning[] {
  if (c.safetyMode === "OFF") return [];
  const items = (c.items ?? []).filter((i) => itemIds.includes(i.id ?? ""));
  const out = new Map<string, PosSafetyWarning>();
  const put = (key: string, warning: PosSafetyWarning) => {
    if (!out.has(key)) out.set(key, { key, ...warning });
  };
  const bySalt = new Map<string, OfflineItem[]>();
  for (const item of items) for (const salt of new Set(item.salts ?? [])) bySalt.set(salt, [...(bySalt.get(salt) ?? []), item]);
  const ids = (of: OfflineItem[]) => of.map((i) => i.id!).sort();
  const names = (of: OfflineItem[]) => of.map((i) => i.name ?? "");
  for (const [salt, same] of bySalt) {
    if (same.length < 2) continue;
    put(["DUPLICATE", salt, ...ids(same).slice(0, 2)].join(":"), { kind: "DUPLICATE", itemIds: ids(same), medicines: names(same), message: `${names(same).join(" and ")} both contain ${salt}.` });
  }
  for (const pair of c.interactions ?? []) {
    for (const a of bySalt.get(pair.salt ?? "") ?? []) {
      for (const b of bySalt.get(pair.otherSalt ?? "") ?? []) {
        if (a.id === b.id) continue;
        const both = a.id! < b.id! ? [a, b] : [b, a];
        put(["INTERACTION", ...ids(both)].join(":"), { kind: "INTERACTION", itemIds: ids(both), medicines: names(both), message: `${names(both).join(" and ")}: the drug reference lists an interaction (${pair.salt}, ${pair.otherSalt}).` });
      }
    }
  }
  return [...out.values()];
}
