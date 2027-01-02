import { type Edition, type Has, inEdition } from "@/access/menu";

/**
 * Which cards this person's Home has. Only permissions and the business's edition decide, never a role name, so somebody with two jobs gets
 * the cards of both. The server checks every figure again.
 */
export function homeParts(has: Has, edition: Edition) {
  const retail = inEdition({ edition: "R" }, edition);
  const wholesale = inEdition({ edition: "W" }, edition);
  const owner = has("reporting.dashboard.view");
  const desk = wholesale && has("sales.order.view");
  const delivers = has("sales.challan.view");
  return {
    /** Sales, collected, to collect, to pay. */
    owner,
    /** The owner's figures already have the bills, so the counter's are for somebody without them. */
    counter: retail && has("sales.dashboard.view") && !owner,
    lastBills: retail && has("sales.bill.create") && has("sales.invoice.view") && !owner,
    bills: owner && has("sales.invoice.view"),
    desk,
    toDispatch: desk && delivers,
    credit: wholesale && has("sales.wholesale.view"),
    /** Shown once the server says that this login is a salesman. */
    route: wholesale && has("fieldsales.visit.manage"),
    /** For somebody who takes the boxes out. Who runs the orders has them as "To dispatch". */
    deliveries: wholesale && delivers && has("sales.challan.manage") && !desk,
    approvals: has("approval.request.view") && has("approval.request.decide"),
    held: retail && has("sales.held.view"),
    expiry: has("inventory.stock.view"),
    lowStock: has("inventory.lowstock.view"),
  };
}
export type HomeParts = ReturnType<typeof homeParts>;
