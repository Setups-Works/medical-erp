/** MSW handlers for /platform/plans (LIC-01). Local dev and e2e only; kept in memory, like the other staff mocks. */
import { http, HttpResponse } from "msw";
import { STAFF, problem, staffToken } from "./platform";

const API = "*/api/v1/platform/plans";
type Body = Record<string, unknown> & { code: string; listPrice: string };
type Plan = Body & { id: string; version: number };
const plans: Plan[] = [];
/** Plans a business may be put on (the subscription mock reads these). */
export const mockPlanOptions = () => plans.filter((p) => p.active !== false).map((p) => ({ id: p.id, code: p.code, name: p.name, edition: p.edition }));
export const mockPlanById = (id: string) => plans.find((p) => p.id === id);

const gate = (request: Request) => {
  if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
  return STAFF.permissions.includes("platform.plan.manage") ? null : problem(403, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
};
const twoDp = (v: string) => (v.includes(".") ? v.padEnd(v.indexOf(".") + 3, "0") : `${v}.00`);

export const platformPlanHandlers = [
  http.get(API, ({ request }) => gate(request) ?? HttpResponse.json({ items: [...plans].sort((a, b) => a.code.localeCompare(b.code)) })),
  http.post(API, async ({ request }) => {
    const denied = gate(request);
    if (denied) return denied;
    const b = (await request.json()) as Body;
    if (plans.some((p) => p.code === b.code)) return problem(409, "SUBSCRIPTION_PLAN_EXISTS", "A plan with this code already exists.");
    const plan: Plan = { ...b, currency: "INR", listPrice: twoDp(b.listPrice), id: crypto.randomUUID(), version: 0 };
    plans.push(plan);
    return HttpResponse.json(plan, { status: 201 });
  }),
  http.put(`${API}/:id`, async ({ request, params }) => {
    const denied = gate(request);
    if (denied) return denied;
    const plan = plans.find((p) => p.id === params.id);
    if (!plan) return problem(404, "SUBSCRIPTION_PLAN_NOT_FOUND", "This plan doesn't exist.");
    const b = (await request.json()) as Body;
    Object.assign(plan, b, { code: plan.code, currency: "INR", listPrice: twoDp(b.listPrice), version: plan.version + 1 });
    return HttpResponse.json(plan);
  }),
];
