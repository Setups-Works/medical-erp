import { d } from "@marunthagam/billing-engine";

/** A batch the person picked, as the search showed it. */
export type PickedBatch = { itemName: string; batchNo: string; onHand: string; label: string };

/**
 * For each line, why it asks for more than its batch holds ("" when it fits). Lines of one batch are added together.
 * The server refuses an oversale anyway; this says so before anything is saved.
 */
export function overStock(lines: readonly { batchId: string; qty: string }[], picked: Readonly<Record<string, PickedBatch>>): string[] {
  const asked = new Map<string, ReturnType<typeof d>>();
  return lines.map((l) => {
    const batch = picked[l.batchId];
    const qty = l.qty.trim();
    if (!batch || !/^\d+(\.\d+)?$/.test(qty)) return "";
    const total = (asked.get(l.batchId) ?? d(0)).plus(d(qty));
    asked.set(l.batchId, total);
    return total.gt(d(batch.onHand)) ? `Only ${batch.onHand} in stock in batch ${batch.batchNo}.` : "";
  });
}
