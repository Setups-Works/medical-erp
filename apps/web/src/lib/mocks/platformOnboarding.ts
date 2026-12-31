/** MSW handlers for /platform/onboarding (PLT-28). Local dev and e2e only; fixed synthetic businesses, same codes and rules as marunthagam-api. */
import { http, HttpResponse } from "msw";
import { STAFF, problem, staffToken } from "./platform";

const API = "*/api/v1/platform/onboarding";
const DAY = 86_400_000;
const STUCK_DAYS = 7;
const ago = (days: number) => new Date(Date.now() - days * DAY).toISOString();
const STAGES: [string, string][] = [
  ["VERIFY", "Verify email or mobile"], ["BUSINESS", "Business profile"], ["COMPANY", "Company & GST"], ["LICENCES", "Licences & pharmacist"], ["BRANCHES", "Branches"],
  ["BOOKS", "Books"], ["CONFIGURATION", "Billing preferences"], ["GO_LIVE", "Go live"], ["LIVE", "Live, first bills"], ["FIRST_BILLS", "First 100 bills done"],
];
type Nudge = { id: string; templateLabel: string; channel: string; sentTo: string; sentBy: string; sentAt: string };
type Row = { id: string; name: string; code: string; joined: number; stage: string; here: number; stepsDone: number; bills: number; trialDaysLeft?: number; planName?: string; helperId?: string; version: number; nudges: Nudge[] };
const row = (n: number, name: string, r: Partial<Row>): Row => ({ id: `0192f3a4-2800-7000-8000-00000000000${n}`, name, code: name.toLowerCase().replace(/ /g, "-"), joined: 5, stage: "VERIFY", here: 0, stepsDone: 0, bills: 0, version: 0, nudges: [], ...r });
const rows: Row[] = [
  row(1, "Lakeside Medicals", { joined: 20, stage: "LICENCES", here: 12, stepsDone: 2, trialDaysLeft: 4, planName: "Retail trial" }),
  row(2, "Hilltop Pharmacy", { joined: 2, stage: "BUSINESS", here: 1 }),
  row(3, "Garden Chemists", { joined: 25, stage: "LIVE", here: 3, stepsDone: 6, bills: 41, planName: "Retail" }),
  row(4, "Market Drug House", { joined: 60, stage: "FIRST_BILLS", here: 30, stepsDone: 6, bills: 100, planName: "Retail" }),
];
const live = (r: Row) => r.stage === "LIVE" || r.stage === "FIRST_BILLS";
const stuck = (r: Row) => !live(r) && r.here >= STUCK_DAYS;
const label = (code: string) => STAGES.find(([c]) => c === code)?.[1] ?? code;
const view = (r: Row) => ({
  id: r.id, name: r.name, code: r.code, createdAt: ago(r.joined), stage: r.stage, stageLabel: label(r.stage), daysInStage: r.here, stuck: stuck(r), stepsDone: r.stepsDone, stepsTotal: 6, bills: r.bills,
  planName: r.planName, trialDaysLeft: r.trialDaysLeft, lastActivityAt: ago(r.here), helperId: r.helperId, helperName: r.helperId ? STAFF.fullName : undefined, lastNudgeAt: r.nudges[0]?.sentAt, version: r.version,
});
const templates = (r: Row) =>
  r.stage === "FIRST_BILLS" ? [] : [
    { template: "SETUP_REMINDER", label: "Continue your set-up", subject: `Continue setting up ${r.name} on Marunthagam`, body: `Hello,\n\nThe set-up of ${r.name} is waiting at "${label(r.stage)}".\n\nThe Marunthagam team` },
    { template: "SETUP_OFFER_HELP", label: "Offer a set-up call", subject: `Can we help you set up ${r.name}?`, body: `Hello,\n\nWe can go through "${label(r.stage)}" with you on a call.\n\nThe Marunthagam team` },
  ];
const channels = [
  { code: "EMAIL", label: "Email", sendsTo: "o***@shop.test" },
  { code: "WHATSAPP", label: "WhatsApp", sendsTo: "******0123", unavailable: "WhatsApp is off: owners haven't been asked if they want it." },
];

const gate = (request: Request, permission: string) => {
  if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
  return STAFF.permissions.includes(permission) ? null : problem(403, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
};
const missing = () => problem(404, "PLATFORM_TENANT_NOT_FOUND", "This business doesn't exist.");

type Call = { id: string; businessId: string; businessName: string; businessCode: string; status: string; preferredDate: string; window: string; phone: string; language?: string; note?: string; requestedAt: string; helperId?: string; helperName?: string; scheduledAt?: string; closedAt?: string; outcome?: string; version: number };
const calls: Call[] = [
  { id: "0192f3a4-2900-7000-8000-000000000001", businessId: rows[0]!.id, businessName: rows[0]!.name, businessCode: rows[0]!.code, status: "REQUESTED", preferredDate: ago(-1).slice(0, 10), window: "AFTERNOON", phone: "+919876543210", note: "Please call after lunch", requestedAt: ago(1), version: 0 },
];
const openCall = (request: Request, id: unknown): Call | Response => {
  const denied = gate(request, "platform.onboarding.manage");
  if (denied) return denied;
  const c = calls.find((x) => x.id === id);
  if (!c) return problem(404, "PLATFORM_HELP_CALL_NOT_FOUND", "This call request doesn't exist, or the owner cancelled it.");
  if (c.status === "DONE") return problem(409, "PLATFORM_HELP_CALL_CLOSED", "This call is already finished.");
  return request.headers.get("If-Match") === `"${c.version}"` ? c : problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
};

export const platformOnboardingHandlers = [
  http.get(`${API}/calls`, ({ request }) => {
    const denied = gate(request, "platform.customer.view");
    if (denied) return denied;
    const items = calls.filter((c) => (c.status === "DONE") === (new URL(request.url).searchParams.get("done") === "true"));
    return HttpResponse.json({ items, page: 0, size: 25, totalItems: items.length, totalPages: items.length ? 1 : 0 });
  }),
  http.put(`${API}/calls/:id/schedule`, async ({ request, params }) => {
    const c = openCall(request, params.id);
    if (c instanceof Response) return c;
    const b = (await request.json()) as { helperId: string; date: string; time: string };
    const at = Date.parse(`${b.date}T${b.time}:00+05:30`);
    if (at <= Date.now() || at > Date.now() + 60 * DAY) return problem(400, "PLATFORM_HELP_CALL_TIME_INVALID", "Pick a time from now to 60 days ahead.", { field: "time" });
    Object.assign(c, { status: "SCHEDULED", helperId: b.helperId, helperName: STAFF.fullName, scheduledAt: new Date(at).toISOString(), version: c.version + 1 });
    return HttpResponse.json({ call: c, emailedTo: "o***@shop.test" });
  }),
  http.post(`${API}/calls/:id/close`, async ({ request, params }) => {
    const c = openCall(request, params.id);
    if (c instanceof Response) return c;
    Object.assign(c, { status: "DONE", outcome: ((await request.json()) as { outcome: string }).outcome, closedAt: new Date().toISOString(), version: c.version + 1 });
    return HttpResponse.json(c);
  }),
  http.get(`${API}/overview`, ({ request }) => {
    const denied = gate(request, "platform.customer.view");
    if (denied) return denied;
    const days = Number(new URL(request.url).searchParams.get("days") ?? 90);
    const cohort = rows.filter((r) => r.joined <= days);
    const step = (code: string, text: string, n: number) => ({ code, label: text, businesses: n, percent: cohort.length ? Math.floor((n * 100) / cohort.length) : 0 });
    return HttpResponse.json({
      stuckDays: STUCK_DAYS,
      stuck: rows.filter(stuck).length,
      stages: STAGES.map(([code, text]) => ({ code, label: text, businesses: rows.filter((r) => r.stage === code).length, stuck: rows.filter((r) => r.stage === code && stuck(r)).length })),
      funnel: {
        days, windows: [30, 90, 365],
        steps: [step("SIGNED_UP", "Signed up", cohort.length), step("VERIFIED", "Verified", cohort.filter((r) => r.stage !== "VERIFY").length), step("LIVE", "Went live", cohort.filter(live).length), step("FIRST_BILLS", "First 100 bills", cohort.filter((r) => r.stage === "FIRST_BILLS").length)],
      },
      helpers: [{ id: STAFF.id, name: STAFF.fullName }],
    });
  }),
  http.get(`${API}/businesses`, ({ request }) => {
    const denied = gate(request, "platform.customer.view");
    if (denied) return denied;
    const p = new URL(request.url).searchParams;
    const q = (p.get("q") ?? "").trim().toLowerCase();
    const stage = p.get("stage") ?? "";
    const page = Number(p.get("page") ?? 0);
    const size = Number(p.get("size") ?? 25);
    const found = rows
      .filter((r) => (stage ? r.stage === stage : r.stage !== "FIRST_BILLS") && (!q || r.name.toLowerCase().includes(q) || r.code.includes(q)))
      .filter((r) => (!p.get("helperId") || r.helperId === p.get("helperId")) && (p.get("unassigned") !== "true" || !r.helperId) && (p.get("stuck") !== "true" || stuck(r)))
      .sort((a, b) => Number(live(a)) - Number(live(b)) || b.here - a.here);
    return HttpResponse.json({ items: found.slice(page * size, (page + 1) * size).map(view), page, size, totalItems: found.length, totalPages: Math.ceil(found.length / size) });
  }),
  http.put(`${API}/businesses/:id/helper`, async ({ request, params }) => {
    const denied = gate(request, "platform.onboarding.manage");
    if (denied) return denied;
    const r = rows.find((x) => x.id === params.id);
    if (!r) return missing();
    if (request.headers.get("If-Match") !== `"${r.version}"`) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    r.helperId = ((await request.json()) as { helperId?: string }).helperId ?? undefined;
    r.version += 1;
    return HttpResponse.json(view(r));
  }),
  http.get(`${API}/businesses/:id/nudges`, ({ request, params }) => {
    const denied = gate(request, "platform.onboarding.manage");
    if (denied) return denied;
    const r = rows.find((x) => x.id === params.id);
    if (!r) return missing();
    const last = r.nudges[0];
    return HttpResponse.json({ templates: templates(r), channels, nextAllowedAt: last ? new Date(Date.parse(last.sentAt) + DAY).toISOString() : undefined, history: r.nudges });
  }),
  http.post(`${API}/businesses/:id/nudges`, async ({ request, params }) => {
    const denied = gate(request, "platform.onboarding.manage");
    if (denied) return denied;
    const r = rows.find((x) => x.id === params.id);
    if (!r) return missing();
    const b = (await request.json()) as { id: string; template: string; channel: string };
    const again = r.nudges.find((n) => n.id === b.id);
    if (again) return HttpResponse.json(again);
    const t = templates(r).find((x) => x.template === b.template);
    if (!t) return problem(400, "PLATFORM_NUDGE_TEMPLATE_INVALID", "This message doesn't fit where the business is now. Choose another.");
    if (b.channel !== "EMAIL") return problem(409, "PLATFORM_NUDGE_CHANNEL_OFF", "WhatsApp is off: owners haven't been asked if they want it.");
    if (r.nudges.length) return problem(409, "PLATFORM_NUDGE_TOO_SOON", "This business got a message in the last 24 hours.");
    const sent = { id: b.id, templateLabel: t.label, channel: b.channel, sentTo: "o***@shop.test", sentBy: STAFF.fullName, sentAt: new Date().toISOString() };
    r.nudges.unshift(sent);
    return HttpResponse.json(sent);
  }),
];
