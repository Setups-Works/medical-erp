import type { IconName } from "@marunthagam/ui";

/** A page that opens in a work tab: something typed over a while, that another bill may interrupt. */
export type TabKind = {
  path: string;
  /** Short name on the tab; a number follows it ("Bill 2"). */
  label: string;
  icon: IconName;
  /** The list this page goes back to when it is done. */
  home: string;
  /** What "+" opens from here; the page itself when left out. */
  add?: string;
  /** In the "+" menu, for whoever holds this permission. */
  create?: string;
  /** Finishing one leaves the tab open for the next (the counter). */
  stays?: boolean;
};

export const TAB_KINDS: readonly TabKind[] = [
  { path: "/sales/pos/", label: "Bill", icon: "receipt", home: "/dashboard/", create: "sales.bill.create", stays: true },
  { path: "/sales/invoices/new/", label: "Invoice", icon: "file", home: "/sales/invoices/", create: "sales.invoice.create" },
  { path: "/wholesale/billing/", label: "Wholesale invoice", icon: "truck", home: "/sales/invoices/", create: "sales.invoice.create" },
  { path: "/sales/orders/new/", label: "Sales order", icon: "file", home: "/sales/orders/", create: "sales.order.manage" },
  { path: "/sales/orders/edit/", label: "Sales order", icon: "file", home: "/sales/orders/", add: "/sales/orders/new/" },
  { path: "/sales/quotations/new/", label: "Quotation", icon: "file", home: "/sales/quotations/", create: "sales.quotation.manage" },
  { path: "/sales/challans/new/", label: "Challan", icon: "truck", home: "/sales/challans/", create: "sales.challan.manage" },
  { path: "/sales/returns/new/", label: "Sales return", icon: "refresh", home: "/sales/returns/", create: "returns.sales.manage" },
  { path: "/purchase/orders/new/", label: "Purchase order", icon: "shopping-cart", home: "/purchase/orders/", create: "purchase.order.manage" },
  { path: "/purchase/orders/edit/", label: "Purchase order", icon: "shopping-cart", home: "/purchase/orders/", add: "/purchase/orders/new/" },
  { path: "/purchase/invoices/new/", label: "Purchase invoice", icon: "shopping-cart", home: "/purchase/invoices/", create: "purchase.invoice.create" },
  { path: "/purchase/grn/new/", label: "Goods received", icon: "boxes", home: "/purchase/grn/", create: "purchase.grn.manage" },
  { path: "/purchase/returns/new/", label: "Purchase return", icon: "refresh", home: "/purchase/returns/", create: "returns.purchase.manage" },
];

/** More than this many live screens slows a counter PC down. */
export const MAX_TABS = 12;

/** One way to write an address of ours: with the slash at the end of the path, and the query as it is. */
export function tabHref(href: string): string {
  const [path = "/", query = ""] = (href.split("#")[0] ?? "").split("?");
  return `${path.replace(/\/*$/, "")}/${query ? `?${query}` : ""}`;
}
export const pathOf = (href: string) => tabHref(href).split("?")[0]!;
export const queryOf = (href: string) => tabHref(href).split("?")[1] ?? "";
export const kindOf = (href: string) => TAB_KINDS.find((k) => k.path === pathOf(href));

export type TabReport = {
  /** Who it is for, once chosen. */
  name?: string;
  /** Closing the tab would lose something. */
  dirty: boolean;
  /** Said before closing, above the usual words. */
  warning?: string;
};
export type WorkTab = TabReport & {
  id: string;
  kind: TabKind;
  href: string;
  no: number;
  /** Goes up when the tab starts afresh on another address. */
  rev: number;
  /** When it was last in front, to find the latest of several. */
  used: number;
  /** Done: kept on the screen only until the next page is there. */
  closing?: boolean;
  content: React.ReactNode;
};
export type TabState = { tabs: WorkTab[]; activeId: string | null; clock: number };
export const NO_TABS: TabState = { tabs: [], activeId: null, clock: 0 };

export const openTabs = (s: TabState) => s.tabs.filter((t) => !t.closing);
export const tabTitle = (t: Pick<WorkTab, "kind" | "no" | "name">) => `${t.kind.label} ${t.no}${t.name ? ` · ${t.name}` : ""}`;

export type TabAction =
  /** An address was opened. `back`: by a switch of tabs or Back / Forward, so a tab already there is meant. */
  | { type: "visit"; id: string; href: string; content: React.ReactNode; back: boolean }
  | { type: "add"; id: string; href: string; content: React.ReactNode }
  | { type: "activate"; id: string }
  | { type: "move"; id: string; href: string }
  | { type: "report"; id: string; report: TabReport }
  | { type: "close"; id: string; next?: string }
  | { type: "finish"; id: string }
  /** Another page is on the screen: finished tabs go, and with `left` the empty ones too. */
  | { type: "settle"; left: boolean };

const latest = (tabs: WorkTab[]) => tabs.reduce<WorkTab | undefined>((best, t) => (!best || t.used > best.used ? t : best), undefined);

function front(s: TabState, id: string, patch: Partial<WorkTab> = {}): TabState {
  const clock = s.clock + 1;
  return { tabs: s.tabs.map((t) => (t.id === id ? { ...t, ...patch, used: clock } : t)), activeId: id, clock };
}

function add(s: TabState, id: string, href: string, content: React.ReactNode): TabState {
  const kind = kindOf(href);
  if (!kind) return s;
  const taken = new Set(openTabs(s).filter((t) => t.kind.label === kind.label).map((t) => t.no));
  let no = 1;
  while (taken.has(no)) no++;
  return front({ ...s, tabs: [...s.tabs, { id, kind, href: tabHref(href), no, rev: 0, used: 0, dirty: false, content }] }, id);
}

function visit(s: TabState, a: Extract<TabAction, { type: "visit" }>): TabState {
  const href = tabHref(a.href);
  const open = openTabs(s);
  const active = open.find((t) => t.id === s.activeId);
  const same = active?.href === href ? active : latest(open.filter((t) => t.href === href));
  if (same && (a.back || (same.dirty && same.kind.stays))) return front(s, same.id);
  // An empty page starts on the new address; its query may ask for something ("?recall=1", "?orderId=").
  if (same && !same.dirty) return front(s, same.id, queryOf(href) ? { rev: same.rev + 1 } : {});
  const empty = latest(open.filter((t) => pathOf(t.href) === pathOf(href) && !t.dirty));
  if (empty) return front(s, empty.id, { href, rev: empty.rev + 1, name: undefined, warning: undefined });
  return add(s, a.id, href, a.content);
}

export function reduceTabs(s: TabState, a: TabAction): TabState {
  switch (a.type) {
    case "visit":
      return visit(s, a);
    case "add":
      return add(s, a.id, a.href, a.content);
    case "activate":
      return s.activeId === a.id ? s : front(s, a.id);
    case "move":
      return { ...s, tabs: s.tabs.map((t) => (t.id === a.id ? { ...t, href: tabHref(a.href) } : t)) };
    case "report": {
      const t = s.tabs.find((x) => x.id === a.id);
      const { name, dirty, warning } = a.report;
      if (!t || (t.name === name && t.dirty === dirty && t.warning === warning)) return s;
      return { ...s, tabs: s.tabs.map((x) => (x === t ? { ...x, name, dirty, warning } : x)) };
    }
    case "close": {
      const rest = { ...s, tabs: s.tabs.filter((t) => t.id !== a.id) };
      if (a.next) return front(rest, a.next);
      return s.activeId === a.id ? { ...rest, activeId: null } : rest;
    }
    case "finish":
      return { ...s, tabs: s.tabs.map((t) => (t.id === a.id ? { ...t, closing: true } : t)) };
    case "settle": {
      const tabs = s.tabs.filter((t) => !t.closing && !(a.left && !t.dirty));
      return tabs.length === s.tabs.length ? s : { ...s, tabs, activeId: tabs.some((t) => t.id === s.activeId) ? s.activeId : null };
    }
  }
}
