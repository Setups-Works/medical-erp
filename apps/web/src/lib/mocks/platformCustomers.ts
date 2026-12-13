/** MSW handlers for /platform/dashboard and /platform/customers (PLT-15, DSH-09). Local dev and e2e only; fixed synthetic businesses. */
import { http, HttpResponse } from "msw";
import { STAFF, problem, staffToken } from "./platform";

const API = "*/api/v1/platform";
const STEPS = 6;
const day = (ago: number) => new Date(Date.now() - ago * 86_400_000).toISOString();
const businesses = [
  { id: "0192f3a4-1000-7000-8000-000000000001", name: "Sample Medicals", code: "sample-medicals", status: "ACTIVE", createdAt: day(3), users: 4, branches: 2, stepsDone: 6, stepsTotal: STEPS, channel: "STABLE" },
  { id: "0192f3a4-1000-7000-8000-000000000002", name: "Demo Pharmacy", code: "demo-pharmacy", status: "ACTIVE", createdAt: day(12), users: 1, branches: 0, stepsDone: 2, stepsTotal: STEPS, channel: "EARLY_ACCESS" },
  { id: "0192f3a4-1000-7000-8000-000000000003", name: "Old Chemists", code: "old-chemists", status: "SUSPENDED", createdAt: day(200), users: 2, branches: 1, stepsDone: 6, stepsTotal: STEPS, channel: "STABLE" },
];

const gate = (request: Request) => {
  if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
  return STAFF.permissions.includes("platform.customer.view") ? null : problem(403, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
};

export const platformCustomerHandlers = [
  http.get(`${API}/dashboard`, ({ request }) => {
    const denied = gate(request);
    if (denied) return denied;
    const sum = (f: (b: (typeof businesses)[number]) => number) => businesses.reduce((n, b) => n + f(b), 0);
    return HttpResponse.json({
      businesses: businesses.length,
      active: businesses.filter((b) => b.status === "ACTIVE").length,
      suspended: businesses.filter((b) => b.status === "SUSPENDED").length,
      joinedLast30Days: businesses.filter((b) => Date.now() - Date.parse(b.createdAt) < 30 * 86_400_000).length,
      setupComplete: businesses.filter((b) => b.stepsDone >= b.stepsTotal).length,
      users: sum((b) => b.users),
      branches: sum((b) => b.branches),
    });
  }),
  http.get(`${API}/customers`, ({ request }) => {
    const denied = gate(request);
    if (denied) return denied;
    const url = new URL(request.url);
    const q = (url.searchParams.get("q") ?? "").trim().toLowerCase();
    const status = url.searchParams.get("status") ?? "";
    const page = Number(url.searchParams.get("page") ?? 0);
    const size = Number(url.searchParams.get("size") ?? 25);
    const rows = businesses.filter((b) => (!q || b.name.toLowerCase().includes(q) || b.code.includes(q)) && (!status || b.status === status));
    return HttpResponse.json({ items: rows.slice(page * size, (page + 1) * size), total: rows.length, page, size });
  }),
];
