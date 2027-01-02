/**
 * What the server answers to Home, by path: made-up shops and amounts, for the tests and the flows. An answer can depend on the query.
 */
const page = (items: object[], totalItems = items.length) => ({ items, page: 0, size: 25, totalItems, totalPages: 1 });
/** Today as the business counts it. */
const day = (back = 0) => new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(Date.now() - back * 86_400_000);
const at = (time: string, back = 0) => `${day(back)}T${time}:00+05:30`;

export const homeAnswers = (): Record<string, object | ((query: URLSearchParams) => object)> => ({
  "/dashboard/home/overview": {
    kpis: [
      { key: "SALES", value: "84260.00", change: "12.0" },
      { key: "MARGIN_PCT", value: "21.4", change: null },
      { key: "COLLECTED", value: "61840.00", change: "3.1" },
      { key: "RECEIVABLES", value: "412600.00", change: null },
      { key: "PAYABLES", value: "238450.00", change: null },
    ],
    days: [62100, 48000, 55400, 71250, 66800, 75230, 84260].map((sales, i) => ({ date: day(6 - i), sales: `${sales}.00`, purchases: "0.00" })),
  },
  "/dashboard/retail": { date: day(), tiles: [{ key: "COUNTER_SALES", value: "14620.00", count: 38 }, { key: "BILLS_TODAY", value: "38", count: 38 }] },
  "/dashboard/wholesale": { receivables: { total: "412600.0000" }, creditBreaches: { overLimit: 2, nearLimit: 1 } },
  "/sales/invoices": (q) =>
    page(
      q.get("size") === "1"
        ? []
        : [
            { id: "i1", docNo: "INV/26-27/001205", net: "266.0000", postedAt: at("11:42") },
            { id: "i2", docNo: "INV/26-27/001204", customerName: "Made-up Customer", net: "1180.0000", postedAt: at("11:20") },
          ],
      142,
    ),
  "/sales-orders": page(
    [
      { id: "o1", docNo: "SO/26-27/000031", customerName: "Sample Medicals", subtotal: "2250.0000", source: "VISIT", docDate: day() },
      { id: "o2", docNo: "SO/26-27/000030", customerName: "Test Medical Hall", subtotal: "11930.0000", source: "PORTAL", docDate: day() },
    ],
    6,
  ),
  "/sales-orders/sources": [{ code: "VISIT", label: "Salesman visit", incoming: false }, { code: "PORTAL", label: "Retailer portal", incoming: true }],
  "/sales-orders/pending": page([], 4),
  "/delivery-challans": (q) => {
    const stop = (id: string, customerName: string, parcels: number, time: string) => ({ id, docNo: `DC/26-27/00001${id}`, customerName, parcels, dispatchedAt: at(time) });
    if (q.get("status") === "PACKED") return page([], 9);
    if (q.get("status") === "DELIVERED") return page([{ id: "7", deliveredAt: at("10:05") }, { id: "8", deliveredAt: at("10:40") }, { id: "9", deliveredAt: at("10:40", 3) }]);
    return page([stop("2", "Test Medical Hall", 2, "09:30"), stop("1", "Sample Medicals", 3, "09:10"), stop("3", "Example Pharmacy", 1, "09:45")]);
  },
  "/field-sales/me": { salesmanId: "s1", salesmanName: "Test Salesman", today: day() },
  "/field-sales/day": {
    date: day(),
    orders: 3,
    orderValue: "18640.0000",
    customers: [
      { id: "c1", name: "Sample Medicals", route: "Sample beat", today: true, visitedToday: "ORDER" },
      { id: "c2", name: "Test Medical Hall", route: "Sample beat", today: true },
      { id: "c3", name: "Example Pharmacy", route: "Sample beat", today: true },
      { id: "c4", name: "Another Day Medicals", route: "Other beat", today: false },
    ],
  },
  "/customer-receipts": { ...page([], 2), totals: { paid: "32500.0000" } },
  "/sales-targets": page([{ id: "t1", state: "CURRENT", measure: "VALUE", achieved: "42000.0000", target: "600000.0000", percent: "7.0" }]),
  "/approvals": page([{ id: "a1", typeLabel: "Purchase" }, { id: "a2", typeLabel: "Discount" }, { id: "a3", typeLabel: "Discount" }]),
  "/sales/held-bills": page([], 2),
  "/stock/expiry": { ...page([], 18), window: "90" },
  "/stock/low-stock": { ...page([], 7), summary: { lowCount: 7, outCount: 1 } },
  "/notifications/unread-count": { count: 3 },
});
