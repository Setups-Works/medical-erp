import { accessTo, type Edition, type Has } from "./menu";

/**
 * Notices and pushes carry the web's address. This is the app's screen for it; the longest match counts. Add a line with a screen that
 * notices can point to.
 */
export const WEB_LINKS: readonly (readonly [web: string, app: string])[] = [
  ["/admin/approvals", "/approvals"],
  ["/inventory", "/stock"],
  ["/inventory/audit", "/stock-count"],
  ["/masters/customers", "/customers"],
  ["/masters/suppliers", "/suppliers"],
  ["/masters/items", "/items"],
  ["/sales/invoices", "/bills"],
  ["/sales/orders", "/orders"],
  ["/finance", "/money"],
  ["/reports", "/reports"],
];

/** Home when the app has no such screen, or this person may not open it: whoever asked for an approval can't open the approvals. */
export function screenFor(link: string, has: Has, edition: Edition): string {
  const path = link.replace(/[?#].*$/, "").replace(/\/+$/, "");
  const match = WEB_LINKS.filter(([web]) => path === web || path.startsWith(`${web}/`)).sort((a, b) => b[0].length - a[0].length)[0];
  return match && accessTo(match[1], has, edition) === "open" ? match[1] : "/home";
}
