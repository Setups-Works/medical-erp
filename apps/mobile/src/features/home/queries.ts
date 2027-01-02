import { useQuery, type UseQueryResult } from "@tanstack/react-query";
import { type FieldDay, isApiError } from "@marunthagam/api-client";
import { formatDate, isoDateInZone } from "@marunthagam/ui/format";
import { useAccess } from "@/access/queries";
import { api } from "@/api/client";
import { queryClient } from "@/api/queryClient";
import { session, useSession } from "@/api/session";
import { type Copied, type Given, type HomeDeliveries, type HomeRoute, type Kept, type Name, withCopy } from "@/offline/copies";
import { homeParts } from "./parts";

/** The day the server counts by, whatever zone the phone is in. */
const businessDay = (at?: string) => isoDateInZone("Asia/Kolkata", at ? new Date(at) : undefined);
/** As the web's dashboard. */
const EVERY_MINUTE = 60_000;
/** The server's largest page of challans. */
const MOST = 200;
const many = (n: number, one: string, more = `${one}s`) => `${n} ${n === 1 ? one : more}`;

/** The chosen branch; nothing when all are meant. */
const branchId = () => session.branchId() ?? undefined;
type Ask<N extends Name> = (signal: AbortSignal) => Promise<Given<N>>;

const askBills: Ask<"homeBills"> = async (signal) => {
  const day = businessDay();
  const page = await api.get("/api/v1/sales/invoices", { query: { status: "POSTED", branchId: branchId(), from: day, to: day, size: 1 }, signal });
  return { count: page.totalItems ?? 0 };
};

const askOrders: Ask<"homeOrders"> = async (signal) => {
  const [page, sources] = await Promise.all([
    api.get("/api/v1/sales-orders", { query: { status: "DRAFT", branchId: branchId(), size: 3 }, signal }),
    api.get("/api/v1/sales-orders/sources", { signal }),
  ]);
  const ways = Array.isArray(sources) ? sources : [];
  return {
    count: page.totalItems ?? 0,
    items: (page.items ?? []).map((o) => ({
      id: o.id ?? "",
      docNo: o.docNo ?? "",
      customerName: o.customerName ?? "",
      subtotal: o.subtotal ?? "",
      about: [ways.find((w) => w.code === o.source)?.label, formatDate(o.docDate)].filter(Boolean).join(" · "),
    })),
  };
};

const askToInvoice: Ask<"homeToInvoice"> = async (signal) => ({ count: (await api.get("/api/v1/sales-orders/pending", { query: { branchId: branchId(), size: 1 }, signal })).totalItems ?? 0 });
const askToDispatch: Ask<"homeToDispatch"> = async (signal) => ({ count: (await api.get("/api/v1/delivery-challans", { query: { status: "PACKED", branchId: branchId(), size: 1 }, signal })).totalItems ?? 0 });

const askApprovals: Ask<"homeApprovals"> = async (signal) => {
  const page = await api.get("/api/v1/approvals", { query: { status: "PENDING" }, signal });
  return { count: page.totalItems ?? 0, note: [...new Set((page.items ?? []).map((a) => a.typeLabel))].filter(Boolean).join(", ") };
};
const askHeld: Ask<"homeHeld"> = async (signal) => ({ count: (await api.get("/api/v1/sales/held-bills", { query: { status: "HELD", branchId: branchId(), size: 1 }, signal })).totalItems ?? 0 });
const askExpiry: Ask<"homeExpiry"> = async (signal) => {
  const page = await api.get("/api/v1/stock/expiry", { query: { branchId: branchId(), size: 1 }, signal });
  return { count: page.totalItems ?? 0, note: page.window };
};
const askLowStock: Ask<"homeLowStock"> = async (signal) => ({ count: (await api.get("/api/v1/stock/low-stock", { query: { branchId: branchId(), size: 1 }, signal })).summary?.lowCount ?? 0 });

const placesOn = (customers: NonNullable<FieldDay["customers"]>) => [...new Set(customers.map((c) => c.route))].filter(Boolean).join(", ") || undefined;

/** `collects`: the person's own collections. With the permission to manage all payments the server would give everybody's. */
const askRoute =
  (collects: boolean, targets: boolean): Ask<"homeRoute"> =>
  async (signal): Promise<HomeRoute> => {
    const me = await api.get("/api/v1/field-sales/me", { signal });
    if (!me.salesmanId) return { linked: false, planned: 0, visited: 0, orders: 0, orderValue: "0" };
    const day = me.today ?? businessDay();
    const [own, receipts, goals] = await Promise.all([
      api.get("/api/v1/field-sales/day", { signal }),
      collects ? api.get("/api/v1/customer-receipts", { query: { from: day, to: day, size: 1 }, signal }) : undefined,
      targets ? api.get("/api/v1/sales-targets", { query: { from: day, to: day, scope: "SALESMAN", salesmanId: me.salesmanId }, signal }) : undefined,
    ]);
    const today = (own.customers ?? []).filter((c) => c.today);
    const goal = goals?.items?.find((t) => t.state === "CURRENT");
    return {
      linked: true,
      planned: today.length,
      visited: today.filter((c) => c.visitedToday).length,
      next: today.find((c) => !c.visitedToday)?.name,
      route: placesOn(today),
      orders: own.orders ?? 0,
      orderValue: own.orderValue ?? "0",
      collected: receipts?.totals?.paid,
      target: goal && { measure: goal.measure ?? "VALUE", achieved: goal.achieved ?? "0", target: goal.target ?? "0", percent: goal.percent ?? "0" },
    };
  };

const askDeliveries: Ask<"homeDeliveries"> = async (signal): Promise<HomeDeliveries> => {
  const list = (status: string) => api.get("/api/v1/delivery-challans", { query: { status, branchId: branchId(), size: MOST }, signal });
  const [out, done] = await Promise.all([list("DISPATCHED"), list("DELIVERED")]);
  const day = businessDay();
  // The one waiting longest first.
  const stops = [...(out.items ?? [])].sort((a, b) => (a.dispatchedAt ?? "").localeCompare(b.dispatchedAt ?? ""));
  const total = out.totalItems ?? stops.length;
  return {
    out: total,
    delivered: (done.items ?? []).filter((c) => c.deliveredAt && businessDay(c.deliveredAt) === day).length,
    // Not said when it would count only a part of them.
    boxes: total === stops.length ? stops.reduce((sum, c) => sum + (c.parcels ?? 0), 0) : undefined,
    stops: stops.slice(0, 5).map((c) => ({ id: c.id ?? "", customerName: c.customerName ?? "", about: [c.parcels ? many(c.parcels, "box", "boxes") : "", c.docNo].filter(Boolean).join(" · ") })),
  };
};

/** One card's figures: asked again each minute while it is on the screen, and kept on the phone for when there is no connection. */
function useFigures<N extends Name>(name: N, enabled: boolean, ask: Ask<N>): UseQueryResult<Copied<Kept<N>>> {
  const { branch } = useSession();
  return useQuery({ queryKey: ["home", name, branch], queryFn: withCopy(name, ask), enabled, refetchInterval: EVERY_MINUTE });
}

/** What this person's Home shows. A part that is not theirs is never asked for. */
export function useHome() {
  const { has, edition } = useAccess();
  const { branch } = useSession();
  const parts = homeParts(has, edition);
  const figures = {
    overview: useFigures("homeOverview", parts.owner, (signal) => api.get("/api/v1/dashboard/home/overview", { query: { branchId: branchId(), period: "TODAY" }, signal })),
    bills: useFigures("homeBills", parts.bills, askBills),
    counter: useFigures("homeCounter", parts.counter, (signal) => api.get("/api/v1/dashboard/retail", { signal })),
    credit: useFigures("homeCredit", parts.credit, (signal) => api.get("/api/v1/dashboard/wholesale", { signal })),
    orders: useFigures("homeOrders", parts.desk, askOrders),
    toInvoice: useFigures("homeToInvoice", parts.desk, askToInvoice),
    toDispatch: useFigures("homeToDispatch", parts.toDispatch, askToDispatch),
    route: useFigures("homeRoute", parts.route, askRoute(has("payment.collection.record") && !has("payment.customer.manage"), has("sales.target.view"))),
    deliveries: useFigures("homeDeliveries", parts.deliveries, askDeliveries),
    approvals: useFigures("homeApprovals", parts.approvals, askApprovals),
    held: useFigures("homeHeld", parts.held, askHeld),
    expiry: useFigures("homeExpiry", parts.expiry, askExpiry),
    lowStock: useFigures("homeLowStock", parts.lowStock, askLowStock),
  };
  // Only while there is a connection: a bill can name a patient, and that is not kept on the phone.
  const lastBills = useQuery({
    queryKey: ["home", "lastBills", branch],
    queryFn: ({ signal }) => api.get("/api/v1/sales/invoices", { query: { status: "POSTED", branchId: branchId(), size: 3 }, signal }),
    enabled: parts.lastBills,
    refetchInterval: EVERY_MINUTE,
  });
  const asked = Object.values(figures).filter((q) => q.isEnabled);
  // A permission taken away since the menu was loaded: that card goes, and there is nothing to try again.
  const refused = (q: { error: Error | null }) => isApiError(q.error) && q.error.status === 403;
  const saved = asked.flatMap((q) => q.data?.savedAt ?? []).sort();
  return {
    parts,
    figures,
    lastBills,
    /** The first figure that could not be loaded and is not on the phone either. */
    error: asked.find((q) => q.isError && !q.data && !refused(q))?.error ?? null,
    /** The oldest of what came from the phone. */
    savedAt: saved[0] ?? null,
    refetch: () => queryClient.refetchQueries({ queryKey: ["home"], type: "active" }),
  };
}
export type Home = ReturnType<typeof useHome>;

/** For the dot on the bell. Without a connection there is none. */
export function useUnread() {
  const unread = useQuery({ queryKey: ["home", "unread"], queryFn: ({ signal }) => api.get("/api/v1/notifications/unread-count", { signal }), refetchInterval: EVERY_MINUTE });
  return unread.data?.count ?? 0;
}
