import type { SalesInvoiceDetail, SalesInvoiceDetailLine } from "@marunthagam/api-client";
import { d, fixed } from "@marunthagam/billing-engine";

const batchKey = (l: SalesInvoiceDetailLine) => `${l.itemId}|${l.batchNo}|${l.expiryDate}`;
const givenAway = (l: SalesInvoiceDetailLine) => d(l.discountPct || "0").equals(100);

/**
 * An invoice as people read it: free goods stand in the Free figure of the medicine they came with. The records keep them as
 * a line of their own right after it (same batch, 100% discount), which stock and returns count. Their worth is in both the
 * gross and the discount, so it leaves both and the net stays. `FreeGoods` in the API does the same for the PDFs.
 */
export function withFreeGoods(inv: SalesInvoiceDetail): SalesInvoiceDetail {
  const lines: SalesInvoiceDetailLine[] = [];
  let worth = d(0);
  let paid: SalesInvoiceDetailLine | undefined;
  for (const l of inv.lines ?? []) {
    if (paid && givenAway(l) && batchKey(paid) === batchKey(l)) {
      lines[lines.length - 1] = { ...paid, freeQty: fixed(d(paid.freeQty || "0").plus(l.qty || "0"), 4) };
      worth = worth.plus(l.discount || "0");
      paid = undefined;
    } else {
      lines.push(l);
      paid = givenAway(l) ? undefined : l;
    }
  }
  if (worth.isZero()) return { ...inv, lines };
  const less = (amount: string | undefined) => fixed(d(amount || "0").minus(worth), 4);
  return { ...inv, lines, totals: { ...inv.totals, gross: less(inv.totals?.gross), discount: less(inv.totals?.discount) } };
}
