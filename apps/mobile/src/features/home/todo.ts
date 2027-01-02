import type { Count } from "@/offline/copies";
import type { ColorName } from "@/theme/ThemeProvider";
import type { IconName } from "@/ui";

export type Todo = { key: string; icon: IconName; color?: ColorName; title: string; sub: string; path: string };
type Counts = { approvals?: Count; overLimit?: number; held?: Count; expiry?: Count; lowStock?: Count };

const say = (n: number, one: string, more: string) => `${n} ${n === 1 ? one : more}`;

/** The rows that ask for something, most urgent first. Nothing to do is no row. */
export function todosFor({ approvals, overLimit = 0, held, expiry, lowStock }: Counts, canOrder: boolean): Todo[] {
  const rows: (Todo | false | undefined | 0)[] = [
    approvals?.count && { key: "approvals", icon: "badge-check", title: say(approvals.count, "approval waiting", "approvals waiting"), sub: approvals.note || "Somebody asked for your decision", path: "/approvals" },
    overLimit && { key: "credit", icon: "credit-card", color: "warning", title: say(overLimit, "customer over the credit limit", "customers over the credit limit"), sub: "Check before you send more goods", path: "/customers" },
    held?.count && { key: "held", icon: "file", title: say(held.count, "held bill", "held bills"), sub: held.count === 1 ? "Finish it or discard it" : "Finish or discard them", path: "/bill/new" },
    expiry?.count && { key: "expiry", icon: "alert", color: "warning", title: say(expiry.count, "batch near expiry", "batches near expiry"), sub: expiry.note ? `Within ${expiry.note} days` : "Sell or return it first", path: "/stock" },
    lowStock?.count && { key: "low", icon: "boxes", title: say(lowStock.count, "medicine low in stock", "medicines low in stock"), sub: canOrder ? "Order from your distributor" : "At or below the reorder level", path: canOrder ? "/distributors" : "/stock" },
  ];
  return rows.filter((r): r is Todo => !!r);
}
