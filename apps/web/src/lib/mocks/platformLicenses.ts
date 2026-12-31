/** MSW handlers for /platform/licenses (LIC-02, LIC-08). Local dev and e2e only; kept in memory. */
import { http, HttpResponse } from "msw";
import { STAFF, problem, staffToken } from "./platform";
import { mockPlanById, mockPlanOptions } from "./platformPlans";

const API = "*/api/v1/platform/licenses";
type Licence = Record<string, unknown> & { id: string; status: string; version: number; buyerName: string };
const licences: Licence[] = [];
const events: Record<string, { type: string; summary: string; reason?: string; staffName: string; at: string }[]> = {};

const gate = (request: Request, permission: string) => {
  if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
  return STAFF.permissions.includes(permission) ? null : problem(403, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
};
const log = (id: string, type: string, summary: string, reason?: string) => (events[id] ??= []).unshift({ type, summary, reason, staffName: STAFF.fullName, at: new Date().toISOString() });
const detail = (l: Licence) => ({ licence: l, events: events[l.id] ?? [], activations: [] });
const newKey = () => "MENO-7K3QP-9XW2M-H4TZR-C8VNF";
const NEXT: Record<string, string> = { suspend: "SUSPENDED", resume: "ACTIVE", revoke: "REVOKED" };

const BILLING = "*/api/v1/platform/billing-profile";
let profile: Record<string, unknown> | null = null;
const invoices: Record<string, unknown>[] = [];

export const platformLicenseHandlers = [
  http.get(BILLING, ({ request }) => gate(request, "platform.license.view") ?? HttpResponse.json({ profile })),
  http.put(BILLING, async ({ request }) => {
    const denied = gate(request, "platform.billing.manage");
    if (denied) return denied;
    profile = (await request.json()) as Record<string, unknown>;
    return HttpResponse.json({ profile });
  }),
  http.get(`${API}/:id/invoices`, ({ request, params }) => gate(request, "platform.license.view") ?? HttpResponse.json({ items: invoices.filter((i) => i.licenseId === params.id), ready: profile !== null })),
  http.post(`${API}/:id/invoices`, async ({ request, params }) => {
    const denied = gate(request, "platform.license.manage");
    if (denied) return denied;
    if (!profile) return problem(409, "SUBSCRIPTION_BILLING_NOT_CONFIGURED", "Enter Marunthagam's billing details before raising an invoice.");
    const b = (await request.json()) as { amount: string; buyerAddress: string };
    const l = licences.find((x) => x.id === params.id);
    // The figures are fixed sample values: the server does the GST maths, not the mock.
    const seller = { supplierName: profile.legalName, supplierAddress: profile.address, supplierGstin: profile.gstin, sacCode: profile.sacCode, gstRate: profile.gstRate, buyerStateCode: "29", buyerStateName: "Karnataka", description: `Marunthagam software license for ${l?.buyerName}` };
    const invoice = { ...seller, id: crypto.randomUUID(), kind: "INVOICE", number: `MN/26-27/${String(invoices.length + 1).padStart(5, "0")}`, issuedOn: new Date().toISOString().slice(0, 10), licenseId: params.id, buyerName: l?.buyerName, buyerAddress: b.buyerAddress, taxable: b.amount, cgst: "0.00", sgst: "0.00", igst: "0.00", total: b.amount };
    invoices.unshift(invoice);
    return HttpResponse.json(invoice, { status: 201 });
  }),
  http.post("*/api/v1/platform/license-invoices/:invoiceId/credit-note", async ({ request, params }) => {
    const denied = gate(request, "platform.license.manage");
    const original = invoices.find((i) => i.id === params.invoiceId);
    if (denied || !original) return denied ?? problem(404, "SUBSCRIPTION_INVOICE_NOT_FOUND", "This invoice doesn't exist.");
    const note = { ...original, id: crypto.randomUUID(), kind: "CREDIT_NOTE", originalId: original.id, number: `CN/26-27/${String(invoices.length + 1).padStart(5, "0")}`, reason: ((await request.json()) as { reason: string }).reason };
    invoices.unshift(note);
    return HttpResponse.json(note, { status: 201 });
  }),
  http.get(API, ({ request }) => {
    const denied = gate(request, "platform.license.view");
    if (denied) return denied;
    const p = new URL(request.url).searchParams;
    const items = licences.filter((l) => (!p.get("status") || l.status === p.get("status")) && (!p.get("q") || l.buyerName.toLowerCase().includes((p.get("q") ?? "").toLowerCase())));
    return HttpResponse.json({ items, page: 0, size: 25, totalItems: items.length, totalPages: items.length ? 1 : 0, planOptions: mockPlanOptions() });
  }),
  http.get(`${API}/:id`, ({ request, params }) => {
    const denied = gate(request, "platform.license.view");
    const l = licences.find((x) => x.id === params.id);
    return denied ?? (l ? HttpResponse.json(detail(l)) : problem(404, "SUBSCRIPTION_LICENSE_NOT_FOUND", "This license doesn't exist."));
  }),
  http.post(API, async ({ request }) => {
    const denied = gate(request, "platform.license.manage");
    if (denied) return denied;
    const b = (await request.json()) as Record<string, string>;
    const starts = b.startsAt ?? new Date().toISOString().slice(0, 10);
    const l: Licence = { ...b, id: crypto.randomUUID(), buyerName: b.buyerName ?? "", keyLast4: "8VNF", planName: mockPlanById(b.planId ?? "")?.name ?? "Plan", startsAt: starts, expiresAt: b.expiresAt ?? `${Number(starts.slice(0, 4)) + 1}${starts.slice(4)}`, status: "ISSUED", version: 0 };
    licences.unshift(l);
    log(l.id, "ISSUED", `Issued to ${l.buyerName}`);
    return HttpResponse.json({ licence: l, key: newKey(), emailed: false }, { status: 201 });
  }),
  http.post(`${API}/:id/:action`, async ({ request, params }) => {
    const denied = gate(request, "platform.license.manage");
    if (denied) return denied;
    const l = licences.find((x) => x.id === params.id);
    if (!l) return problem(404, "SUBSCRIPTION_LICENSE_NOT_FOUND", "This license doesn't exist.");
    const b = (await request.json()) as { reason: string; expiresAt?: string };
    const action = String(params.action);
    l.status = NEXT[action] ?? l.status;
    if (b.expiresAt) l.expiresAt = b.expiresAt;
    l.version += 1;
    log(l.id, action.toUpperCase(), action, b.reason);
    return HttpResponse.json(action === "reissue-key" ? { licence: l, key: newKey(), emailed: false } : detail(l));
  }),
];
