import type { IconName } from "@/ui";

/** What the business sells as (GET /api/v1/me/edition). `null` while it is not known: then both editions show, as on the web. */
export type Edition = "RETAIL" | "WHOLESALE" | "BOTH" | null;
export type Has = (permission: string) => boolean;

export type Group = "Sell" | "Buy and stock" | "Field and delivery" | "Money and reports";

export type MenuEntry = {
  key: string;
  label: string;
  icon: IconName;
  /** As in docs/mobile/screens.json, without `mobile:`. Everything below it belongs to the entry too. */
  route: string;
  /** Any one of these opens it, and none listed means everybody. The server checks again on every call. */
  permissions: readonly string[];
  /** B = both, R = retail only, W = wholesale only. */
  edition: "B" | "R" | "W";
  group: Group;
  order: number;
  /** Comes earlier for a person who may also do this: someone who approves looks at stock and reports, someone at the counter at medicines. */
  earlier?: { permission: string; order: number };
  /** The screen is in the app. Set it in the pull request that adds the screen; a test compares it with the files in `app/(app)`. */
  built: boolean;
  /** Not in the bar or under More: Home leads to it. */
  fromHome?: true;
};

/**
 * The app's only menu (ADR-0036): one list for everybody. What a person sees comes from their permissions and the business's edition,
 * never from a role name. Home is always first and More always last, so neither is here.
 */
export const MENU: readonly MenuEntry[] = [
  { key: "setup", label: "Set up my shop", icon: "store", route: "/setup", permissions: ["tenancy.onboarding.manage"], edition: "B", group: "Money and reports", order: 0, built: true, fromHome: true },
  { key: "alerts", label: "Alerts", icon: "bell", route: "/alerts", permissions: [], edition: "B", group: "Money and reports", order: 0, built: false, fromHome: true },

  { key: "approvals", label: "Approvals", icon: "badge-check", route: "/approvals", permissions: ["approval.request.view"], edition: "B", group: "Sell", order: 86, earlier: { permission: "approval.request.decide", order: 10 }, built: true },

  { key: "bill", label: "New bill", icon: "receipt", route: "/bill/new", permissions: ["sales.bill.create"], edition: "R", group: "Sell", order: 20, built: false },
  { key: "orders", label: "Orders", icon: "clipboard", route: "/orders", permissions: ["sales.order.view", "sales.order.manage"], edition: "W", group: "Sell", order: 30, built: false },
  { key: "dispatch", label: "Dispatch", icon: "package", route: "/dispatch", permissions: ["sales.invoice.dispatch"], edition: "W", group: "Sell", order: 31, built: false },

  { key: "route", label: "Route", icon: "route", route: "/route", permissions: ["fieldsales.visit.manage"], edition: "W", group: "Field and delivery", order: 40, built: false },
  { key: "collect", label: "Collect", icon: "rupee", route: "/collect", permissions: ["payment.collection.record"], edition: "W", group: "Field and delivery", order: 41, built: false },
  { key: "myday", label: "My day", icon: "calendar", route: "/my-day", permissions: ["fieldsales.visit.manage"], edition: "W", group: "Field and delivery", order: 42, built: false },

  { key: "customers", label: "Customers", icon: "users", route: "/customers", permissions: ["party.customer.view"], edition: "B", group: "Sell", order: 61, built: false },
  { key: "items", label: "Medicines", icon: "pill", route: "/items", permissions: ["catalog.item.view"], edition: "B", group: "Buy and stock", order: 62, earlier: { permission: "sales.bill.create", order: 60 }, built: false },
  { key: "deliver", label: "Deliveries", icon: "truck", route: "/deliveries", permissions: ["sales.challan.manage"], edition: "W", group: "Field and delivery", order: 63, built: false },

  { key: "stock", label: "Stock", icon: "boxes", route: "/stock", permissions: ["inventory.stock.view", "inventory.lowstock.view"], edition: "B", group: "Buy and stock", order: 70, earlier: { permission: "approval.request.decide", order: 11 }, built: false },
  { key: "reports", label: "Reports", icon: "bar-chart", route: "/reports", permissions: ["reporting.sales.view", "reporting.profit.view", "reporting.purchase.view", "reporting.gst.view", "reporting.salesman.view"], edition: "B", group: "Money and reports", order: 72, earlier: { permission: "approval.request.decide", order: 12 }, built: false },
  { key: "money", label: "Money in and out", icon: "credit-card", route: "/money", permissions: ["payment.customer.view", "payment.supplier.view"], edition: "B", group: "Money and reports", order: 71, built: false },

  { key: "bills", label: "Bills", icon: "file", route: "/bills", permissions: ["sales.invoice.view"], edition: "B", group: "Sell", order: 80, built: false },
  { key: "returns", label: "Sales return", icon: "return", route: "/returns/new", permissions: ["returns.sales.manage"], edition: "B", group: "Sell", order: 81, built: false },
  { key: "suppliers", label: "Suppliers", icon: "store", route: "/suppliers", permissions: ["party.supplier.view"], edition: "B", group: "Buy and stock", order: 82, built: false },
  { key: "purchase", label: "New purchase", icon: "file", route: "/purchase/new", permissions: ["purchase.invoice.create"], edition: "B", group: "Buy and stock", order: 83, built: false },
  { key: "distributors", label: "Order from distributor", icon: "shopping-cart", route: "/distributors", permissions: ["trade.connection.manage", "purchase.order.manage"], edition: "R", group: "Buy and stock", order: 84, built: false },
  { key: "count", label: "Stock count", icon: "clipboard", route: "/stock-count", permissions: ["inventory.count.view", "inventory.count.manage"], edition: "B", group: "Buy and stock", order: 85, built: false },
];

/** For every signed-in person. */
const EVERYONE = ["/", "/home", "/more", "/account", "/devices"];
/** Home and More take the first and last place. */
const IN_BAR = 3;

export const inEdition = (entry: Pick<MenuEntry, "edition">, edition: Edition) =>
  entry.edition === "B" || edition === null || edition === "BOTH" || (entry.edition === "R") === (edition === "RETAIL");

const mayOpen = (entry: MenuEntry, has: Has, edition: Edition) => inEdition(entry, edition) && (!entry.permissions.length || entry.permissions.some(has));
const orderFor = (entry: MenuEntry, has: Has) => (entry.earlier && has(entry.earlier.permission) ? entry.earlier.order : entry.order);

/** Everything this person may open, in their order: the first ones fill the bottom bar, the rest go under More. */
export function menuFor(has: Has, edition: Edition, menu: readonly MenuEntry[] = MENU) {
  const entries = menu.filter((e) => !e.fromHome && mayOpen(e, has, edition)).sort((a, b) => orderFor(a, has) - orderFor(b, has));
  return { bar: entries.slice(0, IN_BAR), more: entries.slice(IN_BAR) };
}

/** The entry a path belongs to: `/orders/invoice` is part of Orders. */
export function entryOf(path: string, menu: readonly MenuEntry[] = MENU): MenuEntry | undefined {
  return menu.filter((e) => path === e.route || path.startsWith(`${e.route}/`)).sort((a, b) => b.route.length - a.route.length)[0];
}

/** May this person be on this path, however they got there: the menu, a push or a link? A path nobody listed is closed. */
export function accessTo(path: string, has: Has, edition: Edition): "open" | "denied" | "unknown" {
  if (EVERYONE.includes(path)) return "open";
  const entry = entryOf(path);
  if (!entry) return "unknown";
  return mayOpen(entry, has, edition) ? "open" : "denied";
}

/**
 * The files in `app/(app)`, as the router names them. The router shows nothing for a file that is not listed here;
 * `menuFiles.test.js` fails when one is missing.
 */
export const SCREENS = ["index", "home", "more", "account", "devices", "setup", "approvals/index", "approvals/[id]", "[...screen]"];
