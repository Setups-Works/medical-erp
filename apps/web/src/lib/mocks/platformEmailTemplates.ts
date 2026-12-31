/**
 * MSW handlers for /platform/email-templates (NTF-09). Local dev and e2e only: three of the emails, kept in memory, and a
 * bare preview. The real design is marunthagam-api's EmailRenderer.
 */
import { http, HttpResponse } from "msw";
import { STAFF, problem, staffToken } from "./platform";

const API = "*/api/v1/platform/email-templates";
type Draft = { subject: string; heading: string; body: string; buttonLabel?: string };
const person = { name: "name", label: "Person's name", sample: "Priya Raman", required: false };
const seed = [
  {
    code: "PASSWORD_RESET", category: "Account", label: "Reset password", description: "Sent when someone asks to reset their password.", hasButton: true,
    subject: "Reset your Marunthagam password", heading: "Reset your password", body: "Hello {{name}},\n\nThe link works once and only for {{minutes}} minutes.", buttonLabel: "Choose a new password",
    variables: [person, { name: "minutes", label: "Minutes the link works", sample: "30", required: false }],
  },
  {
    code: "TEST_EMAIL", category: "Notifications", label: "Test email", description: "Sent from a business's email settings to check that email works.", hasButton: false,
    subject: "Marunthagam test email", heading: "Email is working", body: "This is a test email from Marunthagam.", variables: [],
  },
  {
    code: "LICENSE_KEY", category: "Marunthagam to businesses", label: "License key", description: "Sends a new license key to its buyer.", hasButton: false,
    subject: "Your Marunthagam license key", heading: "Your license key", body: "Hello {{name}},\n\n> {{licenseKey}}",
    variables: [person, { name: "licenseKey", label: "License key", sample: "MENO-XXXXX-XXXXX-XXXXX-XXXXX", required: true }],
  },
];
type Template = Omit<(typeof seed)[number], "buttonLabel"> & Draft & { customised: boolean; version: number; updatedAt: string };
const fresh = (code: string) => ({ ...seed.find((t) => t.code === code)!, customised: false, version: 1, updatedAt: "2026-12-31T00:00:00Z" }) as Template;
const templates = seed.map((t) => fresh(t.code));
let layout = { footerText: "Sent with Marunthagam, pharmacy software by Setups Works.", supportEmail: undefined as string | undefined, version: 1 };

const escape = (s: string) => s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
const gate = (request: Request) => {
  if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
  return STAFF.permissions.includes("platform.email.manage") ? null : problem(403, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
};
const stale = (request: Request, version: number) =>
  (request.headers.get("If-Match") ?? "").replace(/\D/g, "") === String(version) ? null : problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this. Reload and try again.");
const find = (code: unknown) => templates.find((t) => t.code === code);
const missing = () => problem(404, "EMAIL_TEMPLATE_NOT_FOUND", "This email doesn't exist.");

export const platformEmailTemplateHandlers = [
  http.get(API, ({ request }) => gate(request) ?? HttpResponse.json({ items: templates, layout, sendingEnabled: true })),
  http.put(`${API}/layout`, async ({ request }) => {
    const refused = gate(request) ?? stale(request, layout.version);
    if (refused) return refused;
    layout = { ...((await request.json()) as typeof layout), version: layout.version + 1 };
    return HttpResponse.json(layout);
  }),
  http.put(`${API}/:code`, async ({ request, params }) => {
    const t = find(params.code);
    const refused = gate(request) ?? (t ? stale(request, t.version) : missing());
    if (refused || !t) return refused!;
    Object.assign(t, (await request.json()) as Draft, { customised: true, version: t.version + 1 });
    return HttpResponse.json(t);
  }),
  http.post(`${API}/:code/reset`, ({ request, params }) => {
    const t = find(params.code);
    const refused = gate(request) ?? (t ? stale(request, t.version) : missing());
    if (refused || !t) return refused!;
    Object.assign(t, fresh(t.code), { version: t.version + 1 });
    return HttpResponse.json(t);
  }),
  http.post(`${API}/:code/preview`, async ({ request, params }) => {
    const t = find(params.code);
    const refused = gate(request) ?? (t ? null : missing());
    if (refused || !t) return refused!;
    const d = (await request.json()) as Draft;
    const fill = (s: string) => s.replace(/\{\{\s*(\w+)\s*\}\}/g, (_, n: string) => t.variables.find((v) => v.name === n)?.sample ?? "");
    const parts = [`<h1>${escape(fill(d.heading))}</h1>`, ...fill(d.body).split("\n\n").map((p) => `<p>${escape(p)}</p>`), `<small>${escape(layout.footerText)}</small>`];
    return HttpResponse.json({ subject: fill(d.subject), html: `<!DOCTYPE html><meta charset="utf-8"><body>${parts.join("")}</body>`, text: fill(d.body) });
  }),
  http.post(`${API}/:code/test`, ({ request }) => gate(request) ?? new HttpResponse(null, { status: 204 })),
];
