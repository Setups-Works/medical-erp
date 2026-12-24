/** MSW handlers for /platform/dashboard and /platform/customers (PLT-15, DSH-09). Local dev and e2e only; fixed synthetic businesses. */
import { http, HttpResponse } from "msw";
import { STAFF, problem, staffToken } from "./platform";
import { mockPlanById, mockPlanOptions } from "./platformPlans";

const API = "*/api/v1/platform";
const STEPS = 6;
const day = (ago: number) => new Date(Date.now() - ago * 86_400_000).toISOString();
type Sub = { id: string; planId: string; planCode: string; planName: string; edition: string; maxUsers?: number; maxBranches?: number; features: string[]; graceDays: number; trial: boolean; startsOn: string; endsOn: string; version: number };
const subscriptions = new Map<string, Sub>();
type Business = { id: string; name: string; code: string; status: string; createdAt: string; users: number; branches: number; stepsDone: number; stepsTotal: number; channel: string; suspendedAt?: string; suspensionReason?: string };
const businesses: Business[] = [
  { id: "0192f3a4-1000-7000-8000-000000000001", name: "Sample Medicals", code: "sample-medicals", status: "ACTIVE", createdAt: day(3), users: 4, branches: 2, stepsDone: 6, stepsTotal: STEPS, channel: "STABLE" },
  { id: "0192f3a4-1000-7000-8000-000000000002", name: "Demo Pharmacy", code: "demo-pharmacy", status: "ACTIVE", createdAt: day(12), users: 1, branches: 0, stepsDone: 2, stepsTotal: STEPS, channel: "EARLY_ACCESS" },
  { id: "0192f3a4-1000-7000-8000-000000000003", name: "Old Chemists", code: "old-chemists", status: "SUSPENDED", createdAt: day(200), users: 2, branches: 1, stepsDone: 6, stepsTotal: STEPS, channel: "STABLE", suspendedAt: day(10), suspensionReason: "Payment dispute" },
];

const gate = (request: Request, permission = "platform.customer.view") => {
  if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
  return STAFF.permissions.includes(permission) ? null : problem(403, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
};
const addMonths = (iso: string, m: number) => {
  const d = new Date(`${iso}T00:00:00Z`);
  d.setUTCMonth(d.getUTCMonth() + m);
  return d.toISOString().slice(0, 10);
};
const today = () => new Date().toISOString().slice(0, 10);
const view = (id: string) => {
  const b = businesses.find((x) => x.id === id);
  return { subscription: subscriptions.get(id), usage: { users: b?.users ?? 0, branches: b?.branches ?? 0 }, planOptions: mockPlanOptions() };
};
const change = async (request: Request, id: string, to: "SUSPENDED" | "ACTIVE") => {
  const denied = gate(request, "platform.customer.manage");
  if (denied) return denied;
  const b = businesses.find((x) => x.id === id);
  if (!b) return problem(404, "PLATFORM_TENANT_NOT_FOUND", "This business doesn't exist.");
  const reason = (((await request.json()) as { reason?: string }).reason ?? "").trim();
  if (reason.length < 3) return problem(400, "PLATFORM_CUSTOMER_REASON_INVALID", "Give a reason of 3 to 300 characters.");
  if (b.status === to) return to === "SUSPENDED" ? problem(409, "PLATFORM_CUSTOMER_ALREADY_SUSPENDED", "This business is already suspended.") : problem(409, "PLATFORM_CUSTOMER_NOT_SUSPENDED", "This business isn't suspended.");
  b.status = to;
  b.suspendedAt = to === "SUSPENDED" ? new Date().toISOString() : undefined;
  b.suspensionReason = to === "SUSPENDED" ? reason : undefined;
  return HttpResponse.json(b);
};

/** Only the second business's owner has allowed support, so both states can be seen. */
const supportGranted = (id: string) => businesses.findIndex((b) => b.id === id) === 1;
const inOneHour = () => new Date(Date.now() + 3_600_000).toISOString();

export const platformCustomerHandlers = [
  http.get(`${API}/analytics`, ({ request }) => {
    const denied = gate(request);
    if (denied) return denied;
    return HttpResponse.json({
      paid: 1,
      trials: 1,
      noPlan: businesses.length - 2,
      plans: [{ code: "GROWTH", name: "Growth", businesses: 2, trials: 1 }],
      revenue: [{ currency: "INR", monthly: "1499.00", yearly: "17988.00", payingBusinesses: 1 }],
      usage: { invoicesToday: 14, invoicesMonth: 412, devices: 3, nearLimit: 0, top: [{ id: businesses[0]!.id, name: businesses[0]!.name, invoicesMonth: 320 }] },
      health: { suspended: businesses.filter((b) => b.status === "SUSPENDED").length, expired: 0, expiringSoon: 0, trialsEnding: 0, stuckInSetUp: 1, openSecurityAlerts: 0, openIncidents: 0, overdueFindings: 0 },
    });
  }),
  http.get(`${API}/customers/:id/support-access`, ({ request, params }) => {
    const denied = gate(request);
    if (denied) return denied;
    return HttpResponse.json(supportGranted(String(params.id)) ? { granted: true, expiresAt: inOneHour(), note: "Help with the opening stock." } : { granted: false });
  }),
  http.post(`${API}/customers/:id/support-session`, ({ request, params }) => {
    const denied = gate(request);
    if (denied) return denied;
    const b = businesses.find((x) => x.id === params.id);
    if (!b || !supportGranted(b.id)) return problem(403, "PLATFORM_SUPPORT_NOT_GRANTED", "This business hasn't allowed Marunthagam support.");
    return HttpResponse.json({ accessToken: "mock-support-token", expiresIn: 900, expiresAt: inOneHour(), businessName: b.name, staffName: STAFF.fullName, scope: "VIEW" });
  }),
  http.post(`${API}/customers/:id/suspend`, ({ request, params }) => change(request, String(params.id), "SUSPENDED")),
  http.post(`${API}/customers/:id/resume`, ({ request, params }) => change(request, String(params.id), "ACTIVE")),
  http.get(`${API}/customers/:tenantId/subscription`, ({ request, params }) => {
    const denied = gate(request);
    if (denied) return denied;
    return businesses.some((b) => b.id === params.tenantId) ? HttpResponse.json(view(String(params.tenantId))) : problem(404, "PLATFORM_TENANT_NOT_FOUND", "This business doesn't exist.");
  }),
  http.put(`${API}/customers/:tenantId/subscription`, async ({ request, params }) => {
    const denied = gate(request, "platform.customer.manage");
    if (denied) return denied;
    const id = String(params.tenantId);
    const b = (await request.json()) as { planId: string; startsOn?: string; endsOn?: string; trial?: boolean };
    const plan = mockPlanById(b.planId) as (Record<string, unknown> & { id: string; code: string; name: string; edition: string; durationMonths: string | number; graceDays: string | number; maxUsers?: number; maxBranches?: number; features?: string[] }) | undefined;
    if (!plan) return problem(404, "SUBSCRIPTION_PLAN_NOT_FOUND", "This plan doesn't exist.");
    const startsOn = b.startsOn || today();
    if (b.trial && !b.endsOn) return problem(400, "SUBSCRIPTION_DATES_INVALID", "Enter the date the trial ends.");
    const endsOn = b.endsOn || addMonths(startsOn, Number(plan.durationMonths));
    if (endsOn < startsOn) return problem(400, "SUBSCRIPTION_DATES_INVALID", "The end date can't be before the start date.");
    const before = subscriptions.get(id);
    const ifMatch = request.headers.get("If-Match");
    if (before && ifMatch !== `"${before.version}"`) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    subscriptions.set(id, { id: before?.id ?? crypto.randomUUID(), planId: plan.id, planCode: plan.code, planName: plan.name, edition: plan.edition, maxUsers: plan.maxUsers, maxBranches: plan.maxBranches, features: plan.features ?? [], graceDays: Number(plan.graceDays), trial: !!b.trial, startsOn, endsOn, version: before ? before.version + 1 : 0 });
    return HttpResponse.json(view(id));
  }),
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
