/**
 * A made-up inbox of approvals that remembers the answers, for the tests and the flows. `answer` gives nothing for a call that is not about
 * approvals.
 */
type Row = Record<string, unknown> & { id: string; status: string; version: number };
const today = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata" }).format(Date.now());
const at = (time: string) => `${today}T${time}:00+05:30`;
const old = { requestedAt: "2026-12-20T05:12:00Z", decidedAt: "2026-12-20T09:30:00Z", decidedBy: "Test Owner", requestedBy: "Test Counter", version: 1 };
const waiting = { status: "PENDING", canDecide: true, version: 0, branchId: "b1" };

const rows = (): Row[] => [
  { id: "a1", type: "PURCHASE", typeLabel: "Purchase above a value", entityId: "po1", entityNo: "PO/26-27/0148", amount: "184500.00", summary: "Purchase order PO/26-27/0148 to Sample Pharma Distributors, ₹184500.00", requestedBy: "Test Buyer", requestedAt: at("09:12"), ...waiting },
  { id: "a2", type: "DISCOUNT", typeLabel: "Discount above the limit", entityId: "bill1", amount: "12.00", summary: "Discount of 12% on a counter bill: regular customer", requestedBy: "Test Counter", requestedAt: at("09:05"), ...waiting },
  { id: "a3", type: "CREDIT_OVERRIDE", typeLabel: "Credit limit override", entityId: "x1", subjectId: "c1", entityNo: "Sample Medicals", amount: "75000.00", summary: "Credit override of 75000 for Sample Medicals: paying on Monday", requestedBy: "Test Owner", requestedAt: at("08:50"), ...waiting, canDecide: false },
  { id: "a4", type: "STOCK_ADJUSTMENT", typeLabel: "Stock adjustment", entityId: "adj1", entityNo: "ADJ/26-27/000007", amount: "6.00", summary: "Stock adjustment ADJ/26-27/000007: Damaged, 1 batch, 6 units", ...old, status: "APPROVED", requestedAt: at("08:10"), decidedAt: at("08:30") },
  { id: "a5", type: "RETURN", typeLabel: "Return above a value", entityId: "sr1", entityNo: "SR/26-27/0091", amount: "2250.00", summary: "Sales return SR/26-27/0091 against invoice INV/26-27/001190, ₹2250.00", ...old, status: "APPROVED" },
  { id: "a6", type: "SETTING_BANK", typeLabel: "Own bank accounts", entityId: "s1", amount: "0.00", summary: "New bank account Test Bank", ...old, status: "REJECTED", decisionNote: "Use the account we have" },
];

const DOCUMENTS: Record<string, object> = {
  "/purchase-orders/po1": {
    branchName: "Sample branch",
    docDate: "2027-01-02",
    supplier: { name: "Sample Pharma Distributors" },
    lines: [
      { itemName: "Sample tablet 500 mg", qty: "300.0000", rate: "415.0000", amount: "124500.0000" },
      { itemName: "Sample syrup 100 ml", qty: "500.0000", rate: "120.0000", amount: "60000.0000" },
    ],
  },
  "/credit/customers/c1/standing": { creditLimit: "200000.0000", outstanding: "198400.0000", overdue: "12000.0000" },
  "/stock-adjustments/adj1": { branchName: "Sample branch", reasonLabel: "Damaged", lines: [{ itemName: "Sample tablet 500 mg", batchNo: "B-77", qtyBefore: "40.0000", qtyAfter: "34.0000", qtyChange: "-6.0000" }] },
  "/sales-returns/sr1": { customerName: "Sample Medicals", reasonLabel: "Near expiry", invoice: { docNo: "INV/26-27/001190", docDate: "2026-12-11" }, lines: [{ itemName: "Sample tablet 500 mg", batchNo: "B-71", qty: "5.0000", rate: "450.0000", lineTotal: "2250.0000" }] },
};
const DONE: Record<string, string> = { approve: "APPROVED", reject: "REJECTED", cancel: "CANCELLED" };

export function approvalsInbox(size = 25) {
  const all = rows();
  return {
    rows: all,
    /** `path` is what follows /api/v1. */
    answer(method: string, path: string, query: URLSearchParams, body: { note?: string } = {}, ifMatch?: string): [number, object] | undefined {
      if (DOCUMENTS[path]) return [200, DOCUMENTS[path]];
      const [, id, does] = /^\/approvals(?:\/(\w+))?(?:\/(\w+))?$/.exec(path) ?? [null];
      if (id === undefined && path !== "/approvals") return undefined;
      if (!id) {
        const on = query.get("decidedOn");
        const found = all.filter((r) => (on ? r.status !== "CANCELLED" && String(r.decidedAt ?? "").startsWith(on) : r.status === query.get("status")));
        const page = Number(query.get("page") ?? 0);
        return [200, { items: found.slice(page * size, (page + 1) * size), page, size, totalItems: found.length, totalPages: Math.ceil(found.length / size), counts: { PENDING: all.filter((r) => r.status === "PENDING").length } }];
      }
      const row = all.find((r) => r.id === id);
      if (!row) return [404, { code: "APPROVAL_NOT_FOUND", detail: "This request doesn't exist." }];
      if (method === "GET") return [200, row];
      if (row.status !== "PENDING") return [409, { code: "APPROVAL_NOT_PENDING", detail: `This request is already ${row.status.toLowerCase()}.` }];
      if (ifMatch !== undefined && ifMatch !== `"${row.version}"`) return [409, { code: "COMMON_VERSION_CONFLICT", detail: "Someone else changed this just now." }];
      Object.assign(row, { status: DONE[does ?? ""], decidedBy: "Kavya Test", decidedAt: at("10:00"), decisionNote: body.note || undefined, canDecide: false, version: row.version + 1 });
      return [200, row];
    },
  };
}
