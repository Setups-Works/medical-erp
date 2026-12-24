import { translate } from "@marunthagam/ui";
import { canOpen, type NavItemSpec } from "@/config/nav";

/** One line in command search. `href` is always an in-app route; `kind` groups the results. */
export type SearchHit = { key: string; kind: "page" | "item" | "customer" | "supplier" | "sales-bill" | "purchase-bill"; label: string; hint?: string; href: string };

/** What a typed search needs before it asks the server: two letters, as the lists' own search boxes do. */
export const MIN_QUERY = 2;

/** Section title per kind, in the order the sections are shown. */
export const KIND_ORDER: { kind: SearchHit["kind"]; title: string }[] = [
  { kind: "page", title: "Go to" },
  { kind: "item", title: "Medicines" },
  { kind: "customer", title: "Customers" },
  { kind: "supplier", title: "Suppliers" },
  { kind: "sales-bill", title: "Sales bills" },
  { kind: "purchase-bill", title: "Purchase bills" },
];

const norm = (s: string) => s.toLowerCase().replace(/\s+/g, " ").trim();

/**
 * Menu items this person may open that match what they typed (label, group or section). A prefix of the label ranks first,
 * then other matches in menu order. Items not built yet or without permission never appear.
 */
export function matchPages(items: readonly NavItemSpec[], has: (permission: string) => boolean, query: string, limit = 8): SearchHit[] {
  const q = norm(query);
  const openable = items.filter((i) => canOpen(i, has));
  const scored = openable
    .map((i, order) => {
      const label = norm(i.label);
      // The menu may be shown in another language: both names find the page.
      const shown = norm(translate(i.label));
      const hay = norm(`${i.label} ${shown} ${i.group} ${i.section ?? ""}`);
      const score = !q ? 2 : label.startsWith(q) || shown.startsWith(q) ? 0 : hay.includes(q) ? 1 : -1;
      return { i, order, score };
    })
    .filter((x) => x.score >= 0)
    .sort((a, b) => a.score - b.score || a.order - b.order)
    .slice(0, limit);
  return scored.map(({ i }) => ({ key: `page:${i.route}`, kind: "page", label: i.label, hint: i.section ? `${i.group} · ${i.section}` : i.group, href: `${i.route}/` }));
}

/** The permission that opens a list screen, read from the menu (never typed here), so search follows the menu's rules. */
export function permissionOf(items: readonly NavItemSpec[], route: string): string | undefined {
  return items.find((i) => i.route === route)?.permission;
}

/** Position of the next / previous result for the arrow keys, wrapping at both ends. */
export function step(index: number, count: number, direction: 1 | -1): number {
  if (count <= 0) return 0;
  return (index + direction + count) % count;
}
