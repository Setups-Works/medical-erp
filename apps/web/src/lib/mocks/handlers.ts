/**
 * MSW handlers. `builtHandlers` imitate meno-api (same paths, codes and rules, so screens behave the same against the
 * real API). `proposedHandlers` serve endpoints that only exist in contracts/openapi/proposed/auth.yaml (none right
 * now). Mode "missing" uses only the proposed ones.
 */
import { http, HttpResponse, type HttpResponseResolver } from "msw";
import { d, fixed } from "@meno/billing-engine";
import { checkGstin, financialYearEnd, GSTIN_MESSAGES, panFromGstin } from "@meno/validation";
import { db, mockStorage as persistedMockStorage, newId, type MockCounter, type MockDevice, type MockHelp, type MockHelpCall, type MockHelpGrant, type MockPracticeSession, type MockPrinterProfile, type MockTemplateImportJob, type MockInvitation, type MockTenant, type MockUser } from "./db";
import { MOCK_IMPORT_TEMPLATES, mockXlsxBytes } from "./imports";
import {
  ALL_ROLES,
  BUSINESS_TYPE_LICENCES,
  FY_START_MONTH,
  GO_LIVE_MAX_DAYS_AHEAD,
  GSTIN_REQUIRED,
  INVITABLE_ROLES,
  INVITATION_VALID_DAYS,
  LISTS,
  MIN_PASSWORD_LENGTH,
  MOCK_INVITE_TOKEN,
  MOCK_OTP,
  MOCK_RESET_TOKEN,
  PERMISSION_MODULES,
  PRACTICE_TOUR,
  ROLE_DESCRIPTIONS,
  ROLE_PERMISSIONS,
  SETTINGS,
  settingOk,
  START_OPTIONS,
  STATES,
  STEPS,
  TERMS_VERSION,
} from "./seed";
import { platformHandlers } from "./platform";
import { platformCustomerHandlers } from "./platformCustomers";
import { platformPlanHandlers } from "./platformPlans";
import { platformReleaseHandlers } from "./platformReleases";
import { platformSecurityHandlers } from "./platformSecurity";

const mockLicenceScans: Record<string, string> = {};
const mockCustomerHealth: Record<string, { gender?: string; birthYear?: number; birthDate?: string; allergies?: string; chronicConditions?: string; regularDoctor?: string; abhaNumber?: string; consentAt?: string; consentVersion?: string; version: number }> = {};
// Income-tax / MSME (PTY-22, PTY-23) and payment reminders (PTY-21), per party. Settings are on in the mock.
type MockTax = { pan?: string; relatedParty: boolean; tdsApplicable: boolean; tdsSection?: string; msmeCategory?: string; udyamNo?: string; msmeAgreementDays?: number; version: number };
const mockTax: Record<string, MockTax> = {};
type MockReminder = { daysBefore: number[]; viaInApp: boolean; viaSms: boolean; viaEmail: boolean; viaWhatsapp: boolean; whatsappOptIn: boolean; overdueEveryDays?: number; version: number };
const mockReminders: Record<string, MockReminder> = {};
const mockUdyamFiles: Record<string, string> = {};
const TDS_SECTIONS = [{ code: "194Q", label: "194Q - purchase of goods" }, { code: "194C", label: "194C - contractors" }, { code: "194J", label: "194J - professional or technical fees" }];
const MSME_CATEGORIES = [{ code: "NOT_APPLICABLE", label: "Not applicable" }, { code: "MICRO", label: "Micro" }, { code: "SMALL", label: "Small" }, { code: "MEDIUM", label: "Medium" }];
const taxView = (id: string, m: MockTax | undefined) => ({ hasUdyamCertificate: false, partyId: id, partyType: "SUPPLIER", gstin: undefined, pan: m?.pan, relatedParty: m?.relatedParty ?? false, tdsApplicable: m?.tdsApplicable ?? false, tdsSection: m?.tdsSection, msmeCategory: m?.msmeCategory, udyamNo: m?.udyamNo, msmeAgreementDays: m?.msmeAgreementDays, msmeMaxDays: 45, version: m?.version ?? 0, tdsSections: TDS_SECTIONS, msmeCategories: MSME_CATEGORIES });
const reminderView = (id: string, m: MockReminder | undefined) => ({ partyId: id, partyType: "SUPPLIER", featureOn: true, configured: Boolean(m), daysBefore: m?.daysBefore ?? [], viaInApp: m?.viaInApp ?? true, viaSms: m?.viaSms ?? false, viaEmail: m?.viaEmail ?? false, viaWhatsapp: m?.viaWhatsapp ?? false, whatsappOptIn: m?.whatsappOptIn ?? false, overdueEveryDays: m?.overdueEveryDays, overdueMaxSends: 4, smsAvailable: false, emailAvailable: false, whatsappAvailable: false, hasEmail: false, hasPhone: false, version: m?.version ?? 0 });
// A bank change whose holder name contains "approval" waits for a second person (the mock has one user, so it can only be withdrawn).
const mockBankPending: Record<string, { id: string; holderName: string; ifsc: string; bankName: string; branchName: string; accountLast4: string; requestedAt: string; mine: boolean }> = {};
const mockInterest: Record<string, { ratePct?: string; basis?: string; version: number }> = {};
const mockPartyAdjustments: { tenantId: string; id: string; kind: string; docNo: string; docDate: string; customerId: string; customerName: string; supplierId?: string; supplierName?: string; amount: string; status: string; narration?: string; reversalReason?: string; lines: unknown[]; notes: string[] }[] = [];
const mockRoleLinks: { id: string; tenantId: string; supplierId: string; supplierName: string; customerId: string; customerName: string }[] = [];
const INTEREST_BASES = [{ code: "SIMPLE_365", label: "Simple interest, 365-day year" }, { code: "SIMPLE_360", label: "Simple interest, 360-day year" }, { code: "COMPOUND_MONTHLY", label: "Compound interest, monthly" }];
const CONSENT_TEXT = "I agree that this pharmacy may record my health details to dispense medicines safely.";
const mockSupplierBank: Record<string, { id?: string; holderName: string; ifsc: string; bankName: string; branchName: string; accountLast4: string; upiId?: string; primary?: boolean; updatedAt: string; version: number }> = {};
const mockBankOthers: Record<string, { id: string; holderName: string; ifsc: string; bankName: string; branchName: string; accountLast4: string; upiId?: string; primary: boolean; updatedAt: string; version: number }[]> = {};
const bankView = (k: string) => ({ account: mockSupplierBank[k] ? { ...mockSupplierBank[k], id: mockSupplierBank[k]!.id ?? "main", primary: true } : null, others: mockBankOthers[k] ?? [], pending: mockBankPending[k], approvalRequired: true, maxAccounts: 3 });

const API = "*/api/v1";

function problem(status: number, code: string, detail: string, extra: Record<string, unknown> = {}) {
  return HttpResponse.json(
    { type: `https://meno.app/problems/${code.toLowerCase().replace(/_/g, "-")}`, title: "Error", status, detail, code, ...extra },
    { status, headers: { "Content-Type": "application/problem+json" } },
  );
}

const today = () => new Date().toISOString().slice(0, 10);
const addDays = (iso: string, days: number) => new Date(Date.parse(iso) + days * 86_400_000).toISOString().slice(0, 10);

function tokens(u: MockUser) {
  return { accessToken: `mock.${u.id}`, tokenType: "Bearer", expiresIn: 900, user: { id: u.id, tenantId: u.tenantId, email: u.email, fullName: u.fullName, roles: u.roles } };
}

function signIn(u: MockUser, status = 200) {
  db.get().sessionUserId = u.id;
  db.save();
  return HttpResponse.json(tokens(u), { status });
}

/** The signed-in user from the bearer token, like Spring's resource server. */
function auth(request: Request): { user: MockUser; tenant: MockTenant } | Response {
  const header = request.headers.get("Authorization") ?? "";
  const id = header.startsWith("Bearer mock.") ? header.slice("Bearer mock.".length) : null;
  const user = db.get().users.find((u) => u.id === id);
  if (!user) return new HttpResponse(null, { status: 401 });
  return { user, tenant: db.get().tenants[user.tenantId]! };
}

function withAuth<P extends Record<string, string> = Record<string, string>>(
  fn: (ctx: { user: MockUser; tenant: MockTenant; request: Request; params: P }) => Response | Promise<Response>,
): HttpResponseResolver {
  return (async ({ request, params }: { request: Request; params: P }) => {
    const a = auth(request);
    if (a instanceof Response) return a;
    return fn({ ...a, request, params });
  }) as unknown as HttpResponseResolver;
}

function editable(t: MockTenant) {
  return t.live ? problem(409, "TENANCY_ALREADY_LIVE", "Set-up is finished. Change these details in Settings.") : null;
}

function mark(t: MockTenant, step: string, status: "DONE" | "SKIPPED" = "DONE") {
  t.progress[step] = status;
  db.save();
}

function checklist(t: MockTenant) {
  const steps = STEPS.map((s) => ({ ...s, status: !s.available ? "NOT_AVAILABLE" : (t.progress[s.code] ?? "TODO") }));
  const next = t.live ? null : (steps.find((s) => s.available && s.status === "TODO")?.code ?? "GO_LIVE");
  return { steps, nextStep: next, live: t.live, goLiveDate: t.goLiveDate };
}

function requiredLicences(t: MockTenant) {
  return t.business?.businessType ? (BUSINESS_TYPE_LICENCES[t.business.businessType] ?? []) : [];
}

function readiness(t: MockTenant, owner: MockUser | undefined) {
  const checks = STEPS.filter((s) => s.required && s.available).map((s) => ({ code: `STEP_${s.code}`, passed: Boolean(t.progress[s.code]), message: `Complete ${s.route}` }));
  const now = today();
  const licencesValid = Boolean(t.company) && requiredLicences(t).every((k) => (t.licences[k]?.validTo ?? "") > now);
  checks.push({ code: "LICENCES_VALID", passed: licencesValid, message: "Required drug licences must be valid today." });
  checks.push({ code: "OWNER_EMAIL_VERIFIED", passed: Boolean(owner?.emailVerified), message: "Confirm the owner's email with the link we sent (or ask for a new one)." });
  return {
    ready: checks.every((c) => c.passed),
    checks,
    earliestDate: t.books?.booksStartDate ?? now,
    latestDate: addDays(now, GO_LIVE_MAX_DAYS_AHEAD),
    live: t.live,
    goLiveDate: t.goLiveDate,
  };
}

const owner = (t: MockTenant) => db.get().users.find((u) => u.tenantId === t.id && u.roles.includes("OWNER"));
const stepOrder = (message: string) => problem(409, "TENANCY_STEP_ORDER", message);
const invalid = (code: string, message: string) => problem(400, code, message);
type Json = Record<string, unknown>;
const body = async (request: Request) => (await request.json()) as Json;
const str = (v: unknown) => (typeof v === "string" && v.trim() ? v.trim() : undefined);

// ---------------------------------------------------------------- team (identity TeamController, AUT-09)
const roleLabel = (code: string) => INVITABLE_ROLES.find((r) => r.code === code)?.label ?? code;
const teamBranches = (t: MockTenant) =>
  [...t.branches].sort((a, b) => Number(b.headOffice) - Number(a.headOffice)).map((b) => ({ id: b.id, name: b.details.name ?? "", code: b.details.code ?? "", headOffice: b.headOffice }));
function invitationView(t: MockTenant, i: MockInvitation) {
  const status = i.status === "PENDING" && Date.parse(i.expiresAt) <= Date.now() ? "EXPIRED" : i.status;
  const branches = teamBranches(t).filter((b) => i.branchIds.includes(b.id));
  return { id: i.id, fullName: i.fullName, email: i.email, mobile: i.mobile, roleCode: i.roleCode, roleLabel: roleLabel(i.roleCode), branches, status, sentAt: i.sentAt, expiresAt: i.expiresAt, sendCount: i.sendCount };
}
const expiry = () => new Date(Date.now() + INVITATION_VALID_DAYS * 86_400_000).toISOString();
function pendingInvitation(t: MockTenant, id: string) {
  const i = (t.invitations ?? []).find((x) => x.id === id);
  if (!i) return problem(404, "IDENTITY_INVITATION_NOT_FOUND", "Invitation not found.");
  if (i.status !== "PENDING") return problem(409, "IDENTITY_INVITATION_NOT_PENDING", "This invitation was already accepted or revoked.");
  return i;
}

const teamHandlers = [
  http.get(`${API}/team/options`, withAuth(({ tenant }) => HttpResponse.json({ roles: INVITABLE_ROLES, branches: teamBranches(tenant), smsAvailable: false, invitationValidDays: INVITATION_VALID_DAYS }))),
  http.get(
    `${API}/team/invitations`,
    withAuth(({ tenant }) => {
      const items = [...(tenant.invitations ?? [])].reverse().map((i) => invitationView(tenant, i));
      return HttpResponse.json({ items, page: 0, size: 50, totalItems: items.length, totalPages: items.length ? 1 : 0 });
    }),
  ),
  http.post(
    `${API}/team/invitations`,
    withAuth(async ({ tenant, user, request }) => {
      const b = await body(request);
      const email = str(b.email)?.toLowerCase();
      const mobile = str(b.mobile) ? `+91${str(b.mobile)}` : undefined;
      const branchIds = Array.isArray(b.branchIds) ? (b.branchIds as string[]) : [];
      if (!email && !mobile) return invalid("IDENTITY_INVITATION_CONTACT_REQUIRED", "Enter an email address or a mobile number.");
      if (!email) return problem(503, "NOTIFICATION_CHANNEL_DISABLED", "SMS isn't set up yet. Add an email address to send the invitation.");
      if (!INVITABLE_ROLES.some((r) => r.code === b.roleCode)) return invalid("IDENTITY_ROLE_INVALID", "Choose a role from the list.");
      if (!branchIds.length || !branchIds.every((id) => tenant.branches.some((x) => x.id === id))) return invalid("IDENTITY_INVITATION_BRANCH_INVALID", "Choose at least one of your branches.");
      if (db.get().users.some((u) => u.tenantId === user.tenantId && u.email === email)) return problem(409, "IDENTITY_EMAIL_TAKEN", "Someone on your team already uses this email.");
      const list = (tenant.invitations ??= []);
      if (list.some((i) => i.status === "PENDING" && ((email && i.email === email) || (mobile && i.mobile === mobile))))
        return problem(409, "IDENTITY_INVITATION_PENDING", "This person already has an open invitation. Resend it instead.");
      const row: MockInvitation = { id: newId(), fullName: String(b.fullName).trim(), email, mobile, roleCode: String(b.roleCode), branchIds, status: "PENDING", sentAt: new Date().toISOString(), expiresAt: expiry(), sendCount: 1 };
      list.push(row);
      if (!tenant.live) mark(tenant, "TEAM");
      db.save();
      return HttpResponse.json(invitationView(tenant, row), { status: 201 });
    }),
  ),
  http.post(
    `${API}/team/invitations/:id/resend`,
    withAuth<{ id: string }>(({ tenant, params }) => {
      const i = pendingInvitation(tenant, params.id);
      if (i instanceof Response) return i;
      Object.assign(i, { sentAt: new Date().toISOString(), expiresAt: expiry(), sendCount: i.sendCount + 1 });
      db.save();
      return HttpResponse.json(invitationView(tenant, i));
    }),
  ),
  http.post(
    `${API}/team/invitations/:id/revoke`,
    withAuth<{ id: string }>(({ tenant, params }) => {
      const i = pendingInvitation(tenant, params.id);
      if (i instanceof Response) return i;
      i.status = "REVOKED";
      db.save();
      return HttpResponse.json(invitationView(tenant, i));
    }),
  ),
];

// ---------------------------------------------------------------- devices (sync DeviceController, AUT-11)
const canDevices = (u: MockUser, p: "view" | "manage") => permissionsOf(u).includes(`sync.device.${p}`);
function deviceView(t: MockTenant, x: MockDevice) {
  const branch = teamBranches(t).find((b) => b.id === x.branchId);
  const counter = x.counterId ? (t.counters ?? []).find((c) => c.id === x.counterId) : undefined;
  return { id: x.id, branchId: x.branchId, branchName: branch?.name ?? "", name: x.name, active: x.active, counterId: x.counterId, counterName: counter?.name, lastSyncAt: x.lastSyncAt, registeredAt: x.registeredAt, version: x.version };
}
const nameTaken = (t: MockTenant, branchId: string, name: string, exceptId?: string) =>
  (t.devices ?? []).some((x) => x.active && x.branchId === branchId && x.id !== exceptId && x.name.toLowerCase() === name.toLowerCase());
const NAME_TAKEN = () => problem(409, "SYNC_DEVICE_NAME_TAKEN", "Another active device at this branch already has this name.", { field: "name" });

const deviceHandlers = [
  http.get(`${API}/sync/devices/options`, withAuth(({ tenant, user }) => (canDevices(user, "view") ? HttpResponse.json({ branches: teamBranches(tenant), paperSizes: LISTS.paper_size, maxCopies: MAX_COPIES }) : denied()))),
  http.get(
    `${API}/sync/devices`,
    withAuth(({ tenant, user }) => {
      if (!canDevices(user, "view")) return denied();
      const items = [...(tenant.devices ?? [])].reverse().map((x) => deviceView(tenant, x));
      return HttpResponse.json({ items, page: 0, size: 50, totalItems: items.length, totalPages: items.length ? 1 : 0 });
    }),
  ),
  http.post(
    `${API}/sync/devices`,
    withAuth(async ({ tenant, user, request }) => {
      if (!canDevices(user, "manage")) return denied();
      const b = await body(request);
      const name = str(b.name) ?? "";
      const branchId = String(b.branchId ?? "");
      if (!tenant.branches.some((x) => x.id === branchId)) return problem(400, "SYNC_DEVICE_BRANCH_INVALID", "Choose one of your branches.", { field: "branchId" });
      if (nameTaken(tenant, branchId, name)) return NAME_TAKEN();
      const row: MockDevice = { id: newId(), branchId, name, active: true, registeredAt: new Date().toISOString(), version: 0 };
      (tenant.devices ??= []).push(row);
      if (!tenant.live) mark(tenant, "DEVICES");
      db.save();
      return HttpResponse.json(deviceView(tenant, row), { status: 201, headers: { ETag: `"${row.version}"` } });
    }),
  ),
  http.put(
    `${API}/sync/devices/:id`,
    withAuth<{ id: string }>(async ({ tenant, user, params, request }) => {
      if (!canDevices(user, "manage")) return denied();
      const x = (tenant.devices ?? []).find((d) => d.id === params.id);
      if (!x) return problem(404, "SYNC_DEVICE_NOT_FOUND", "Device not found.");
      const ifMatch = request.headers.get("If-Match");
      if (!ifMatch) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (Number(ifMatch.replace(/^W\//, "").replace(/"/g, "")) !== x.version) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      const b = await body(request);
      const name = str(b.name) ?? "";
      const active = b.active === true;
      if (active && nameTaken(tenant, x.branchId, name, x.id)) return NAME_TAKEN();
      if (x.name !== name || x.active !== active) Object.assign(x, { name, active, version: x.version + 1, ...(active ? {} : { counterId: undefined }) });
      db.save();
      return HttpResponse.json(deviceView(tenant, x), { headers: { ETag: `"${x.version}"` } });
    }),
  ),
  http.put(
    `${API}/sync/devices/:id/counter`,
    withAuth<{ id: string }>(async ({ tenant, user, params, request }) => {
      if (!canDevices(user, "manage")) return denied();
      const x = (tenant.devices ?? []).find((d) => d.id === params.id);
      if (!x) return problem(404, "SYNC_DEVICE_NOT_FOUND", "Device not found.");
      const stale = checkVersion(request, x.version);
      if (stale) return stale;
      const b = await body(request);
      const counterId = typeof b.counterId === "string" ? b.counterId : undefined;
      if (counterId !== x.counterId) {
        if (!x.active) return problem(409, "SYNC_DEVICE_RETIRED", "This device is retired. Bring it back before choosing a counter.");
        if (counterId) {
          const c = (tenant.counters ?? []).find((k) => k.id === counterId);
          if (!c) return problem(400, "SYNC_COUNTER_INVALID", "Choose one of this branch's counters.", { field: "counterId" });
          if (c.branchId !== x.branchId) return problem(422, "SYNC_COUNTER_BRANCH_MISMATCH", "That counter belongs to another branch. Choose a counter of the device's branch.", { field: "counterId" });
          if (!c.active) return problem(409, "SYNC_COUNTER_INACTIVE", "That counter is inactive. Choose an active counter or make it active first.", { field: "counterId" });
        }
        Object.assign(x, { counterId, version: x.version + 1 });
      }
      db.save();
      return HttpResponse.json(deviceView(tenant, x), { headers: { ETag: `"${x.version}"` } });
    }),
  ),
];

// ---------------------------------------------------------------- printer profiles and counters (sync, DSK-03)
/** Mirrors meno.sync.printer-max-copies (default 5), which the real API sends in /sync/devices/options. */
const MAX_COPIES = 5;
/** E2E only: sessionStorage "meno.mock.devices" = "fail" makes the profile and counter lists answer 500; "conflict" makes the next change answer 409 (someone else saved first). */
const devicesSwitch = () => {
  try {
    return sessionStorage.getItem("meno.mock.devices");
  } catch {
    return null;
  }
};
function checkVersion(request: Request, version: number) {
  const ifMatch = request.headers.get("If-Match");
  if (!ifMatch) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
  if (devicesSwitch() === "conflict" || Number(ifMatch.replace(/^W\//, "").replace(/"/g, "")) !== version) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
  return null;
}
const branchNameOf = (t: MockTenant, branchId: string) => teamBranches(t).find((b) => b.id === branchId)?.name ?? "";
const profileView = (t: MockTenant, p: MockPrinterProfile) => ({ ...p, branchName: branchNameOf(t, p.branchId), paperSizeLabel: LISTS.paper_size.find((o) => o.code === p.paperSize)?.label ?? p.paperSize });
const DEFAULT_POS_LINE_COLUMNS = ["MANUFACTURER", "HSN", "SCHEDULE", "MRP", "DISCOUNT", "TAXABLE", "GST"];
const counterView = (t: MockTenant, c: MockCounter) => ({ ...c, visibleLineColumns: c.visibleLineColumns ?? DEFAULT_POS_LINE_COLUMNS, branchName: branchNameOf(t, c.branchId), printerProfileName: (t.printerProfiles ?? []).find((p) => p.id === c.printerProfileId)?.name });
const page = <T,>(items: T[]) => ({ items, page: 0, size: 50, totalItems: items.length, totalPages: items.length ? 1 : 0 });
const sameName = (a: string, b: string) => a.toLowerCase() === b.toLowerCase();
const PROFILE_TAKEN = () => problem(409, "SYNC_PRINTER_PROFILE_NAME_TAKEN", "This branch already has an active printer profile with that name. Choose another name.", { field: "name" });
const COUNTER_TAKEN = () => problem(409, "SYNC_COUNTER_NAME_TAKEN", "This branch already has an active counter with that name. Choose another name.", { field: "name" });
function profileValues(b: Json): { error: Response } | { error?: undefined; paperSize: string; copies: number; autoCut: boolean } {
  const copies = Number(b.copies);
  const paperSize = String(b.paperSize ?? "");
  if (!LISTS.paper_size.some((o) => o.code === paperSize)) return { error: problem(400, "SYNC_PRINTER_PAPER_SIZE_INVALID", "Choose one of the listed paper sizes.", { field: "paperSize" }) };
  if (!Number.isInteger(copies) || copies < 1 || copies > MAX_COPIES) return { error: problem(400, "SYNC_PRINTER_COPIES_INVALID", `Copies must be between 1 and ${MAX_COPIES}.`, { field: "copies" }) };
  return { paperSize, copies, autoCut: b.autoCut === true };
}

const printerHandlers = [
  http.get(
    `${API}/sync/printer-profiles`,
    withAuth(({ tenant, user, request }) => {
      if (!canDevices(user, "view")) return denied();
      if (devicesSwitch() === "fail") return problem(500, "HTTP_500", "Something went wrong on our side.");
      const url = new URL(request.url);
      const branchId = url.searchParams.get("branchId");
      const active = url.searchParams.get("active");
      const rows = (tenant.printerProfiles ?? []).filter((p) => (!branchId || p.branchId === branchId) && (active === null || String(p.active) === active));
      return HttpResponse.json(page([...rows].sort((a, b) => a.name.localeCompare(b.name)).map((p) => profileView(tenant, p))));
    }),
  ),
  http.post(
    `${API}/sync/printer-profiles`,
    withAuth(async ({ tenant, user, request }) => {
      if (!canDevices(user, "manage")) return denied();
      const b = await body(request);
      const name = str(b.name) ?? "";
      const branchId = String(b.branchId ?? "");
      if (!tenant.branches.some((x) => x.id === branchId)) return problem(400, "SYNC_DEVICE_BRANCH_INVALID", "Choose one of your branches.", { field: "branchId" });
      const v = profileValues(b);
      if (v.error) return v.error;
      if ((tenant.printerProfiles ?? []).some((p) => p.active && p.branchId === branchId && sameName(p.name, name))) return PROFILE_TAKEN();
      const row: MockPrinterProfile = { id: newId(), branchId, name, ...v, active: true, createdAt: new Date().toISOString(), version: 0 };
      (tenant.printerProfiles ??= []).push(row);
      db.save();
      return HttpResponse.json(profileView(tenant, row), { status: 201, headers: { ETag: `"${row.version}"` } });
    }),
  ),
  http.put(
    `${API}/sync/printer-profiles/:id`,
    withAuth<{ id: string }>(async ({ tenant, user, params, request }) => {
      if (!canDevices(user, "manage")) return denied();
      const x = (tenant.printerProfiles ?? []).find((p) => p.id === params.id);
      if (!x) return problem(404, "SYNC_PRINTER_PROFILE_NOT_FOUND", "This printer profile doesn't exist.");
      const stale = checkVersion(request, x.version);
      if (stale) return stale;
      const b = await body(request);
      const name = str(b.name) ?? "";
      const active = b.active === true;
      const v = profileValues(b);
      if (v.error) return v.error;
      const changed = x.name !== name || x.paperSize !== v.paperSize || x.copies !== v.copies || x.autoCut !== v.autoCut || x.active !== active;
      if (changed) {
        if (active && (tenant.printerProfiles ?? []).some((p) => p.id !== x.id && p.active && p.branchId === x.branchId && sameName(p.name, name))) return PROFILE_TAKEN();
        if (x.active && !active && (tenant.counters ?? []).some((c) => c.active && c.printerProfileId === x.id)) return problem(409, "SYNC_PRINTER_PROFILE_IN_USE", "An active counter still prints with this profile. Change that counter's printer first.");
        Object.assign(x, { name, ...v, active, version: x.version + 1 });
      }
      db.save();
      return HttpResponse.json(profileView(tenant, x), { headers: { ETag: `"${x.version}"` } });
    }),
  ),
  http.get(
    `${API}/sync/counters`,
    withAuth(({ tenant, user, request }) => {
      if (!canDevices(user, "view") && !permissionsOf(user).includes("sales.invoice.view")) return denied();
      if (devicesSwitch() === "fail") return problem(500, "HTTP_500", "Something went wrong on our side.");
      const url = new URL(request.url);
      const branchId = url.searchParams.get("branchId");
      const active = url.searchParams.get("active");
      const rows = (tenant.counters ?? []).filter((c) => (!branchId || c.branchId === branchId) && (active === null || String(c.active) === active));
      return HttpResponse.json(page([...rows].sort((a, b) => a.name.localeCompare(b.name)).map((c) => counterView(tenant, c))));
    }),
  ),
  http.post(
    `${API}/sync/counters`,
    withAuth(async ({ tenant, user, request }) => {
      if (!canDevices(user, "manage")) return denied();
      const b = await body(request);
      const name = str(b.name) ?? "";
      const branchId = String(b.branchId ?? "");
      if (!tenant.branches.some((x) => x.id === branchId)) return problem(400, "SYNC_DEVICE_BRANCH_INVALID", "Choose one of your branches.", { field: "branchId" });
      const printerProfileId = typeof b.printerProfileId === "string" ? b.printerProfileId : undefined;
      if (printerProfileId) {
        const p = (tenant.printerProfiles ?? []).find((x) => x.id === printerProfileId);
        if (!p || p.branchId !== branchId) return problem(400, "SYNC_PRINTER_PROFILE_INVALID", "Choose a printer profile of this branch.", { field: "printerProfileId" });
        if (!p.active) return problem(409, "SYNC_COUNTER_PRINTER_INACTIVE", "That printer profile is inactive. Choose an active one or make it active first.", { field: "printerProfileId" });
      }
      if ((tenant.counters ?? []).some((c) => c.active && c.branchId === branchId && sameName(c.name, name))) return COUNTER_TAKEN();
      const visibleLineColumns = Array.isArray(b.visibleLineColumns) ? b.visibleLineColumns.map(String) : DEFAULT_POS_LINE_COLUMNS;
      const row: MockCounter = { id: newId(), branchId, name, printerProfileId, hasCashDrawer: b.hasCashDrawer === true, visibleLineColumns, active: true, createdAt: new Date().toISOString(), version: 0 };
      (tenant.counters ??= []).push(row);
      db.save();
      return HttpResponse.json(counterView(tenant, row), { status: 201, headers: { ETag: `"${row.version}"` } });
    }),
  ),
  http.put(
    `${API}/sync/counters/:id`,
    withAuth<{ id: string }>(async ({ tenant, user, params, request }) => {
      if (!canDevices(user, "manage")) return denied();
      const x = (tenant.counters ?? []).find((c) => c.id === params.id);
      if (!x) return problem(404, "SYNC_COUNTER_NOT_FOUND", "This counter doesn't exist.");
      const stale = checkVersion(request, x.version);
      if (stale) return stale;
      const b = await body(request);
      const name = str(b.name) ?? "";
      const active = b.active === true;
      const printerProfileId = typeof b.printerProfileId === "string" ? b.printerProfileId : undefined;
      const hasCashDrawer = b.hasCashDrawer === true;
      const currentColumns = x.visibleLineColumns ?? DEFAULT_POS_LINE_COLUMNS;
      const visibleLineColumns = Array.isArray(b.visibleLineColumns) ? b.visibleLineColumns.map(String) : currentColumns;
      const changed = x.name !== name || x.printerProfileId !== printerProfileId || x.hasCashDrawer !== hasCashDrawer || x.active !== active || JSON.stringify(currentColumns) !== JSON.stringify(visibleLineColumns);
      if (changed) {
        if (printerProfileId && (printerProfileId !== x.printerProfileId || (active && !x.active))) {
          const p = (tenant.printerProfiles ?? []).find((q) => q.id === printerProfileId);
          if (!p || p.branchId !== x.branchId) return problem(400, "SYNC_PRINTER_PROFILE_INVALID", "Choose a printer profile of this branch.", { field: "printerProfileId" });
          if (!p.active) return problem(409, "SYNC_COUNTER_PRINTER_INACTIVE", "That printer profile is inactive. Choose an active one or make it active first.", { field: "printerProfileId" });
        }
        if (active && (tenant.counters ?? []).some((c) => c.id !== x.id && c.active && c.branchId === x.branchId && sameName(c.name, name))) return COUNTER_TAKEN();
        if (x.active && !active && (tenant.devices ?? []).some((d) => d.active && d.counterId === x.id)) return problem(409, "SYNC_COUNTER_IN_USE", "An active device is assigned to this counter. Move or retire that device first.");
        Object.assign(x, { name, printerProfileId, hasCashDrawer, visibleLineColumns, active, version: x.version + 1 });
      }
      db.save();
      return HttpResponse.json(counterView(tenant, x), { headers: { ETag: `"${x.version}"` } });
    }),
  ),
];

// ---------------------------------------------------------------- practice mode (tenancy PracticeController, AUT-12)
// E2E / dev switches, sessionStorage (comma separated): "meno.mock.practice" = "available" (the day book step can be marked done) /
// "error" (every read fails with a 500) / "noaccess" (the person has no practice permission). The invited staff member is a billing operator: view only.
const canPractice = (u: MockUser, p: "view" | "manage") => permissionsOf(u).includes(`tenancy.practice.${p}`);
const practiceVisible = (u: MockUser) => canPractice(u, "view") || canPractice(u, "manage");
function practiceView(t: MockTenant) {
  const latest = (t.practice ?? []).at(-1);
  const steps = PRACTICE_TOUR.map((s) => {
    const available = mockSwitch("meno.mock.practice", "available") && s.code === "DAY_BOOK";
    const completedAt = latest?.done[s.code];
    return { ...s, available, completed: Boolean(completedAt), completedAt };
  });
  const session = latest ? { id: latest.id, startedAt: latest.startedAt, startedByName: latest.startedByName, endedAt: latest.endedAt } : null;
  return { status: !latest ? "NOT_STARTED" : latest.endedAt ? "ENDED" : "ACTIVE", session, steps };
}
const activePractice = (t: MockTenant): MockPracticeSession | undefined => (t.practice ?? []).find((s) => !s.endedAt);
const NOT_ACTIVE = () => problem(409, "PRACTICE_NOT_ACTIVE", "Practice mode isn't on. Start practice first.");
const PRACTICE_LIVE = () => problem(409, "TENANCY_ALREADY_LIVE", "Set-up is finished, so practice mode is closed.");

const practiceHandlers = [
  http.get(
    `${API}/onboarding/practice`,
    withAuth(({ tenant, user }) => {
      if (!practiceVisible(user)) return denied();
      if (mockSwitch("meno.mock.practice", "error")) return problem(500, "HTTP_500", "Server error.");
      return HttpResponse.json(practiceView(tenant));
    }),
  ),
  http.post(
    `${API}/onboarding/practice/start`,
    withAuth(({ tenant, user }) => {
      if (!canPractice(user, "manage")) return denied();
      if (tenant.live) return PRACTICE_LIVE();
      if (activePractice(tenant)) return problem(409, "PRACTICE_ALREADY_ACTIVE", "Practice mode is already on.");
      (tenant.practice ??= []).push({ id: newId(), startedAt: new Date().toISOString(), startedByName: user.fullName, done: {} });
      db.save();
      return HttpResponse.json(practiceView(tenant), { status: 201 });
    }),
  ),
  http.post(
    `${API}/onboarding/practice/steps/:code/complete`,
    withAuth<{ code: string }>(({ tenant, user, params }) => {
      if (!canPractice(user, "manage")) return denied();
      if (tenant.live) return PRACTICE_LIVE();
      const step = PRACTICE_TOUR.find((s) => s.code === params.code);
      if (!step) return problem(404, "PRACTICE_STEP_UNKNOWN", "This practice step doesn't exist.");
      const session = activePractice(tenant);
      if (!session) return NOT_ACTIVE();
      if (!(mockSwitch("meno.mock.practice", "available") && step.code === "DAY_BOOK")) return problem(409, "PRACTICE_STEP_NOT_AVAILABLE", `This step needs ${step.needsFeature}, which isn't built yet.`);
      session.done[step.code] ??= new Date().toISOString();
      db.save();
      return HttpResponse.json(practiceView(tenant));
    }),
  ),
  http.post(
    `${API}/onboarding/practice/end`,
    withAuth(({ tenant, user }) => {
      if (!canPractice(user, "manage")) return denied();
      if (tenant.live) return PRACTICE_LIVE();
      const session = activePractice(tenant);
      if (!session) return NOT_ACTIVE();
      session.endedAt = new Date().toISOString();
      mark(tenant, "PRACTICE");
      return HttpResponse.json(practiceView(tenant));
    }),
  ),
];

// ---------------------------------------------------------------- set-up help (tenancy HelpController, AUT-14)
// E2E / dev switches, sessionStorage "meno.mock.help" (comma separated): "granted" (a View-only grant is already in force),
// "expired" (an earlier grant has run out), "callrequested" (a call request is open), "partner" (a sign-up partner code),
// "events" (support activity exists), "error" (every read fails with a 500), "noaccess" (no help permission).
// Without a switch: nothing yet. The grant is a consent record only, as in the API: no mock endpoint reads data with it.
const HELP_WINDOWS = [{ code: "MORNING", label: "Morning (9 am to 12 noon)" }, { code: "AFTERNOON", label: "Afternoon (12 noon to 4 pm)" }, { code: "EVENING", label: "Evening (4 pm to 7 pm)" }];
const HELP_LIMITS = { minHours: 1, defaultHours: 24, maxHours: 168, maxAdvanceDays: 30, timeZone: "Asia/Kolkata" };
const canHelp = (u: MockUser, p: "view" | "manage") => permissionsOf(u).includes(`tenancy.help.${p}`);
const grantActive = (g: MockHelpGrant) => g.status === "ACTIVE" && Date.parse(g.expiresAt) > Date.now();
function helpState(t: MockTenant, owner = "Owner"): MockHelp {
  const h = (t.help ??= { call: [], grants: [], events: [], seeded: [] });
  const once = (name: string, apply: () => void) => {
    if (mockSwitch("meno.mock.help", name) && !h.seeded.includes(name)) {
      h.seeded.push(name);
      apply();
    }
  };
  const hours = (n: number) => new Date(Date.now() + n * 3_600_000).toISOString();
  once("partner", () => (h.partnerCode = "PARTNER-7"));
  once("granted", () => h.grants.push({ id: newId(), scope: "VIEW", grantedToKind: "SUPPORT", status: "ACTIVE", durationHours: 24, grantedAt: hours(-1), grantedByName: owner, expiresAt: hours(23), version: 0 }));
  once("expired", () => h.grants.push({ id: newId(), scope: "ASSIST", grantedToKind: "SUPPORT", status: "ACTIVE", durationHours: 2, grantedAt: hours(-5), grantedByName: owner, expiresAt: hours(-3), version: 0 }));
  once("callrequested", () => h.call.push({ id: newId(), status: "REQUESTED", preferredDate: today(), window: "AFTERNOON", phone: "+919876543210", note: "Please call after lunch", requestedAt: new Date().toISOString(), version: 0 }));
  once("events", () => {
    const g = h.grants[0];
    if (g) h.events.push({ id: newId(), grantId: g.id, occurredAt: hours(-0.5), actorName: "Asha (MENO support)", action: "VIEWED_ITEMS", entityType: "ITEM", summary: "Looked at the medicine list" });
  });
  return h;
}
function helpView(t: MockTenant, owner: string) {
  const h = helpState(t, owner);
  const callWindow = (c: MockHelpCall) => ({ ...c, windowLabel: HELP_WINDOWS.find((w) => w.code === c.window)?.label ?? c.window });
  const grant = (g: MockHelpGrant) => {
    const active = grantActive(g);
    return { ...g, status: active ? "ACTIVE" : g.status === "REVOKED" ? "REVOKED" : "EXPIRED", active, timeLeftSeconds: active ? Math.floor((Date.parse(g.expiresAt) - Date.now()) / 1000) : 0 };
  };
  const grants = [...h.grants].reverse().map(grant);
  const open = h.call.find((c) => c.status === "REQUESTED");
  const active = grants.find((g) => g.active) ?? null;
  const events = [...h.events].reverse();
  return {
    serverTime: new Date().toISOString(),
    callRequest: open ? callWindow(open) : null,
    activeGrant: active,
    grants,
    events: events.slice(0, 20),
    eventsTotal: events.length,
    partner: h.partnerCode ? { code: h.partnerCode, linked: Boolean(active && active.grantedToKind === "PARTNER") } : null,
    limits: { ...HELP_LIMITS, callWindows: HELP_WINDOWS, languages: LISTS.language },
    chat: { available: false },
  };
}
const HELP_NOTE = /^[^\u0000-\u001f\u007f]*$/;

const helpHandlers = [
  http.get(
    `${API}/onboarding/help`,
    withAuth(({ tenant, user }) => {
      if (!canHelp(user, "view") || mockSwitch("meno.mock.help", "noaccess")) return denied();
      if (mockSwitch("meno.mock.help", "error")) return problem(500, "HTTP_500", "Server error.");
      return HttpResponse.json(helpView(tenant, user.fullName));
    }),
  ),
  http.get(
    `${API}/onboarding/help/support-events`,
    withAuth(({ tenant, user, request }) => {
      if (!canHelp(user, "view")) return denied();
      const u = new URL(request.url);
      const size = Math.min(Math.max(Number(u.searchParams.get("size") ?? 20), 1), 100);
      const page = Math.max(Number(u.searchParams.get("page") ?? 0), 0);
      const all = [...helpState(tenant, user.fullName).events].reverse();
      return HttpResponse.json({ items: all.slice(page * size, page * size + size), page, size, totalItems: all.length, totalPages: Math.ceil(all.length / size) });
    }),
  ),
  http.post(
    `${API}/onboarding/help/call-requests`,
    withAuth(async ({ tenant, user, request }) => {
      if (!canHelp(user, "manage")) return denied();
      const h = helpState(tenant, user.fullName);
      if (h.call.some((c) => c.status === "REQUESTED")) return problem(409, "TENANCY_HELP_CALL_ALREADY_OPEN", "You already have a call request open. Cancel it first to ask again.");
      const b = await body(request);
      const date = str(b.preferredDate) ?? "";
      if (date < today() || date > addDays(today(), HELP_LIMITS.maxAdvanceDays)) return problem(400, "TENANCY_HELP_CALL_DATE_INVALID", `Pick a day from today to ${HELP_LIMITS.maxAdvanceDays} days ahead.`, { field: "preferredDate" });
      const window = str(b.window) ?? "";
      if (!HELP_WINDOWS.some((w) => w.code === window)) return problem(400, "TENANCY_HELP_CALL_WINDOW_INVALID", "Choose one of the times shown.", { field: "window" });
      const phone = str(b.phone) ?? "";
      const note = str(b.note);
      if (!/^[6-9]\d{9}$/.test(phone) || (note && (note.length > 300 || !HELP_NOTE.test(note)))) return problem(400, "COMMON_VALIDATION_FAILED", "Some details need a fix.");
      h.call.push({ id: newId(), status: "REQUESTED", preferredDate: date, window, phone: `+91${phone}`, language: str(b.language), note, requestedAt: new Date().toISOString(), version: 0 });
      db.save();
      return HttpResponse.json(helpView(tenant, user.fullName), { status: 201 });
    }),
  ),
  http.post(
    `${API}/onboarding/help/call-requests/:id/cancel`,
    withAuth<{ id: string }>(({ tenant, user, params, request }) => {
      if (!canHelp(user, "manage")) return denied();
      const c = helpState(tenant, user.fullName).call.find((x) => x.id === params.id);
      if (!c) return problem(404, "TENANCY_HELP_CALL_NOT_FOUND", "This call request doesn't exist.");
      if (c.status !== "REQUESTED") return problem(409, "TENANCY_HELP_CALL_NOT_OPEN", "This call request is already cancelled.");
      const stale = checkVersion(request, c.version);
      if (stale) return stale;
      Object.assign(c, { status: "CANCELLED", version: c.version + 1 });
      db.save();
      return HttpResponse.json(helpView(tenant, user.fullName));
    }),
  ),
  http.post(
    `${API}/onboarding/help/support-access`,
    withAuth(async ({ tenant, user, request }) => {
      if (!canHelp(user, "manage")) return denied();
      const h = helpState(tenant, user.fullName);
      const b = await body(request);
      const scope = b.scope === "ASSIST" || b.scope === "VIEW" ? b.scope : undefined;
      const kind = b.grantedToKind === "PARTNER" || b.grantedToKind === "SUPPORT" ? b.grantedToKind : undefined;
      const hours = typeof b.hours === "number" ? b.hours : NaN;
      const note = str(b.note);
      if (!scope || !kind || !Number.isInteger(hours) || (note && (note.length > 200 || !HELP_NOTE.test(note)))) return problem(400, "COMMON_VALIDATION_FAILED", "Some details need a fix.");
      if (hours < HELP_LIMITS.minHours || hours > HELP_LIMITS.maxHours) return problem(400, "TENANCY_SUPPORT_ACCESS_HOURS_INVALID", `Choose between ${HELP_LIMITS.minHours} and ${HELP_LIMITS.maxHours} hours.`, { field: "hours" });
      if (kind === "PARTNER" && !h.partnerCode) return problem(400, "TENANCY_SUPPORT_ACCESS_NO_PARTNER", "No partner code was given at sign-up, so there is no partner to give access to.", { field: "grantedToKind" });
      if (h.grants.some(grantActive)) return problem(409, "TENANCY_SUPPORT_ACCESS_ALREADY_ACTIVE", "Support access is already on. Stop it first to give it again.");
      const now = Date.now();
      h.grants.push({ id: newId(), scope, grantedToKind: kind, partnerCode: kind === "PARTNER" ? h.partnerCode : undefined, status: "ACTIVE", durationHours: hours, note, grantedAt: new Date(now).toISOString(), grantedByName: user.fullName, expiresAt: new Date(now + hours * 3_600_000).toISOString(), version: 0 });
      db.save();
      return HttpResponse.json(helpView(tenant, user.fullName), { status: 201 });
    }),
  ),
  http.post(
    `${API}/onboarding/help/support-access/:id/revoke`,
    withAuth<{ id: string }>(({ tenant, user, params, request }) => {
      if (!canHelp(user, "manage")) return denied();
      const g = helpState(tenant, user.fullName).grants.find((x) => x.id === params.id);
      if (!g) return problem(404, "TENANCY_SUPPORT_ACCESS_NOT_FOUND", "This support access doesn't exist.");
      if (!grantActive(g)) return problem(409, "TENANCY_SUPPORT_ACCESS_NOT_ACTIVE", "This support access has already ended.");
      const stale = checkVersion(request, g.version);
      if (stale) return stale;
      Object.assign(g, { status: "REVOKED", revokedAt: new Date().toISOString(), revokedByName: user.fullName, version: g.version + 1 });
      db.save();
      return HttpResponse.json(helpView(tenant, user.fullName));
    }),
  ),
];

// ---------------------------------------------------------------- users (identity UserAdminController, PLT-06)
/** Defaults plus the tenant's own live roles (role table, V202611271600). */
const tenantRoles = (t: MockTenant) => [
  ...ALL_ROLES.map((r) => ({ ...r, custom: false, locked: r.code === "OWNER", description: ROLE_DESCRIPTIONS[r.code], version: 0 })),
  ...(t.customRoles ?? []).filter((r) => !r.archived).map((r) => ({ ...r, assignable: true, allBranches: false, custom: true, locked: false })),
];
const effectivePerms = (t: MockTenant, role: string) => t.rolePermissions?.[role]?.codes ?? ROLE_PERMISSIONS[role] ?? [];
const permissionsOf = (u: MockUser) => {
  const t = db.get().tenants[u.tenantId];
  const all = [...new Set(u.roles.flatMap((r) => (t ? effectivePerms(t, r) : (ROLE_PERMISSIONS[r] ?? []))))].sort();
  const noPractice = mockSwitch("meno.mock.practice", "noaccess"); // e2e: a person with no practice permission
  const noHelp = mockSwitch("meno.mock.help", "noaccess"); // e2e: a person with no set-up help permission
  // e2e: "noaccess" = no suspended-bills permission at all, "viewonly" = may look but not discard
  const noHeld = mockSwitch("meno.mock.heldbills", "noaccess");
  const heldViewOnly = mockSwitch("meno.mock.heldbills", "viewonly");
  const noLicense = mockSwitch("meno.mock.license", "noaccess"); // e2e: a person who isn't the owner
  return all.filter((p) => !(noPractice && p.startsWith("tenancy.practice.")) && !(noHelp && p.startsWith("tenancy.help.")) && !(noHeld && p.startsWith("sales.held.")) && !(heldViewOnly && p === "sales.held.manage") && !(noLicense && p.startsWith("subscription.license.")));
};
const coversAll = (roles: string[]) => roles.some((c) => ALL_ROLES.find((r) => r.code === c)?.allBranches);
// ---- chain indents (PUR-20): an in-memory outlet / head-office flow with the same rules as the API.
type MockIndentLine = { id: string; lineNo: number; itemId: string; itemName: string; qty: string; fulfilment?: string; qtyFulfilled?: string; declinedReason?: string; purchaseOrder?: { id: string; docNo: string; status: string }; stockTransfer?: { id: string; docNo: string; status: string } };
type MockIndent = { id: string; branchId: string; branchName: string; docNo: string; docDate: string; neededBy?: string; source: string; status: string; notes?: string; cancelReason?: string; version: number; lines: MockIndentLine[] };
const INDENT_BRANCHES = [{ id: "00000000-0000-4000-8000-0000000000c1", name: "Main shop", code: "MAIN", headOffice: true }, { id: "00000000-0000-4000-8000-0000000000c2", name: "Outlet A", code: "OUTA", headOffice: false }];
const INDENT_ITEMS = [{ id: "00000000-0000-4000-8000-0000000000d1", name: "Paracetamol 500", onHand: "40" }, { id: "00000000-0000-4000-8000-0000000000d2", name: "Cetirizine 10", onHand: "0" }];
const mockIndents: MockIndent[] = [];
let indentSeq = 0;
const indentSummary = (i: MockIndent) => ({ id: i.id, branchId: i.branchId, branchName: i.branchName, docNo: i.docNo, docDate: i.docDate, neededBy: i.neededBy, source: i.source, status: i.status, lines: i.lines.length, handledLines: i.lines.filter((l) => l.fulfilment).length });
const indentRefresh = (i: MockIndent) => {
  const handled = i.lines.filter((l) => l.fulfilment).length;
  if (i.status === "SUBMITTED" || i.status === "PARTIAL") i.status = handled === 0 ? "SUBMITTED" : handled < i.lines.length ? "PARTIAL" : i.lines.some((l) => l.fulfilment === "PURCHASE" || l.fulfilment === "TRANSFER") ? "FULFILLED" : "CLOSED";
  i.version += 1;
};
const indentBody = (i: MockIndent) => ({ ...i, lines: i.lines });
const indentHandlers = [
  http.get(`${API}/indents/options`, withAuth(({ user }) => {
    const p = permissionsOf(user);
    if (!p.includes("purchase.indent.view")) return denied();
    const c = p.includes("purchase.indent.consolidate");
    return HttpResponse.json({ branches: INDENT_BRANCHES, warehouses: c ? INDENT_BRANCHES : [], canManage: p.includes("purchase.indent.manage"), canConsolidate: c, maxLines: 200, notesMaxLength: 300, statuses: ["DRAFT", "SUBMITTED", "PARTIAL", "FULFILLED", "CLOSED", "CANCELLED"] });
  })),
  http.get(`${API}/indents/outlet-status`, withAuth(({ user }) => {
    if (!permissionsOf(user).includes("purchase.indent.view")) return denied();
    const by = new Map<string, { branchId: string; branchName: string; byStatus: Record<string, number>; total: number }>();
    for (const i of mockIndents) {
      const o = by.get(i.branchId) ?? { branchId: i.branchId, branchName: i.branchName, byStatus: {}, total: 0 };
      o.byStatus[i.status] = (o.byStatus[i.status] ?? 0) + 1;
      o.total += 1;
      by.set(i.branchId, o);
    }
    return HttpResponse.json([...by.values()]);
  })),
  http.get(`${API}/indents/suggestions`, withAuth(({ user }) => {
    if (!permissionsOf(user).includes("purchase.indent.manage")) return denied();
    return HttpResponse.json({ branchId: INDENT_BRANCHES[1]!.id, cutShort: false, items: [{ itemId: INDENT_ITEMS[0]!.id, itemName: INDENT_ITEMS[0]!.name, onHand: "4", minQty: "10", maxQty: "50", alreadyAsked: "0", qty: "46" }] });
  })),
  http.get(`${API}/indents/consolidation`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("purchase.indent.consolidate")) return denied();
    const warehouse = new URL(request.url).searchParams.get("warehouseBranchId");
    const open = mockIndents.filter((i) => i.status === "SUBMITTED" || i.status === "PARTIAL");
    const items = INDENT_ITEMS.map((it) => {
      const outlets = open.flatMap((i) => i.lines.filter((l) => !l.fulfilment && l.itemId === it.id).map((l) => ({ lineId: l.id, indentId: i.id, indentNo: i.docNo, branchId: i.branchId, branchName: i.branchName, neededBy: i.neededBy, qty: l.qty })));
      return { itemId: it.id, itemName: it.name, totalQty: String(outlets.reduce((n, o) => n + Number(o.qty), 0)), onHand: warehouse ? it.onHand : undefined, outlets };
    }).filter((i) => i.outlets.length > 0);
    return HttpResponse.json({ warehouseBranchId: warehouse ?? undefined, items });
  })),
  http.get(`${API}/indents`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("purchase.indent.view")) return denied();
    const p = new URL(request.url).searchParams;
    const status = p.get("status");
    const q = (p.get("q") ?? "").toLowerCase();
    const rows = (mockSwitch("meno.mock.indents", "empty") ? [] : mockIndents).filter((i) => (!status || i.status === status) && (!q || i.docNo.toLowerCase().includes(q))).slice().reverse();
    return HttpResponse.json({ items: rows.map(indentSummary), page: 0, size: 20, totalItems: rows.length, totalPages: rows.length ? 1 : 0 });
  })),
  http.get(`${API}/indents/:id`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("purchase.indent.view")) return denied();
    const i = mockIndents.find((x) => x.id === params.id);
    return i ? HttpResponse.json(indentBody(i), { headers: { ETag: `"${i.version}"` } }) : problem(404, "PURCHASE_INDENT_NOT_FOUND", "This indent doesn't exist.");
  })),
  http.post(`${API}/indents`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("purchase.indent.manage")) return denied();
    const b = (await request.json()) as { branchId?: string; neededBy?: string; notes?: string; source?: string; lines?: { itemId: string; qty: string }[] };
    if (!b.lines?.length) return problem(400, "PURCHASE_INDENT_LINES_REQUIRED", "Add at least one medicine to the indent.");
    const branch = INDENT_BRANCHES.find((x) => x.id === b.branchId) ?? INDENT_BRANCHES[1]!;
    const indent: MockIndent = { id: crypto.randomUUID(), branchId: branch.id, branchName: branch.name, docNo: `IND/${String(++indentSeq).padStart(4, "0")}`, docDate: new Date().toISOString().slice(0, 10), neededBy: b.neededBy, source: b.source ?? "MANUAL", status: "DRAFT", notes: b.notes, version: 0, lines: b.lines.map((l, n) => ({ id: crypto.randomUUID(), lineNo: n + 1, itemId: l.itemId, itemName: INDENT_ITEMS.find((x) => x.id === l.itemId)?.name ?? "Medicine", qty: l.qty })) };
    mockIndents.push(indent);
    return HttpResponse.json(indentBody(indent), { status: 201, headers: { ETag: `"0"` } });
  })),
  http.put(`${API}/indents/:id`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("purchase.indent.manage")) return denied();
    const i = mockIndents.find((x) => x.id === params.id);
    if (!i) return problem(404, "PURCHASE_INDENT_NOT_FOUND", "This indent doesn't exist.");
    if (i.status !== "DRAFT") return problem(409, "PURCHASE_INDENT_NOT_DRAFT", "Only a draft can be changed.");
    const b = (await request.json()) as { neededBy?: string; notes?: string; lines?: { itemId: string; qty: string }[] };
    i.neededBy = b.neededBy;
    i.notes = b.notes;
    i.lines = (b.lines ?? []).map((l, n) => ({ id: crypto.randomUUID(), lineNo: n + 1, itemId: l.itemId, itemName: INDENT_ITEMS.find((x) => x.id === l.itemId)?.name ?? "Medicine", qty: l.qty }));
    i.version += 1;
    return HttpResponse.json(indentBody(i), { headers: { ETag: `"${i.version}"` } });
  })),
  http.post(`${API}/indents/:id/submit`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("purchase.indent.manage")) return denied();
    const i = mockIndents.find((x) => x.id === params.id);
    if (!i) return problem(404, "PURCHASE_INDENT_NOT_FOUND", "This indent doesn't exist.");
    i.status = "SUBMITTED";
    i.version += 1;
    return HttpResponse.json(indentBody(i), { headers: { ETag: `"${i.version}"` } });
  })),
  http.post(`${API}/indents/:id/cancel`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("purchase.indent.manage")) return denied();
    const i = mockIndents.find((x) => x.id === params.id);
    if (!i) return problem(404, "PURCHASE_INDENT_NOT_FOUND", "This indent doesn't exist.");
    const reason = (((await request.json()) as { reason?: string }).reason ?? "").trim();
    if (reason.length < 3) return problem(400, "PURCHASE_INDENT_REASON_INVALID", "Give a reason of 3 to 200 characters.");
    i.status = "CANCELLED";
    i.cancelReason = reason;
    i.version += 1;
    return HttpResponse.json(indentBody(i));
  })),
  http.post(`${API}/indents/consolidation/purchase-order`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("purchase.indent.consolidate")) return denied();
    const b = (await request.json()) as { lineIds: string[] };
    const po = { id: crypto.randomUUID(), docNo: `PO/${String(++indentSeq).padStart(4, "0")}`, status: "DRAFT" };
    const touched = new Set<string>();
    for (const i of mockIndents) for (const l of i.lines) if (b.lineIds.includes(l.id) && !l.fulfilment) { l.fulfilment = "PURCHASE"; l.qtyFulfilled = l.qty; l.purchaseOrder = po; touched.add(i.id); }
    mockIndents.filter((i) => touched.has(i.id)).forEach(indentRefresh);
    return HttpResponse.json({ purchaseOrderId: po.id, purchaseOrderNo: po.docNo, lines: b.lineIds.length, indentIds: [...touched] });
  })),
  http.post(`${API}/indents/consolidation/transfer`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("purchase.indent.consolidate")) return denied();
    const b = (await request.json()) as { indentId: string; lines: { lineId: string; qty?: string }[] };
    const i = mockIndents.find((x) => x.id === b.indentId);
    if (!i) return problem(404, "PURCHASE_INDENT_NOT_FOUND", "This indent doesn't exist.");
    const tr = { id: crypto.randomUUID(), docNo: `STF/${String(++indentSeq).padStart(4, "0")}`, status: "IN_TRANSIT" };
    mockTransfers.set(tr.id, tr);
    for (const l of i.lines) { const w = b.lines.find((x) => x.lineId === l.id); if (w && !l.fulfilment) { l.fulfilment = "TRANSFER"; l.qtyFulfilled = w.qty || l.qty; l.stockTransfer = tr; } }
    indentRefresh(i);
    return HttpResponse.json({ stockTransferId: tr.id, stockTransferNo: tr.docNo, lines: b.lines.length });
  })),
  http.post(`${API}/indents/lines/:lineId/decline`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("purchase.indent.consolidate")) return denied();
    const reason = (((await request.json()) as { reason?: string }).reason ?? "").trim();
    if (reason.length < 3) return problem(400, "PURCHASE_INDENT_REASON_INVALID", "Give a reason of 3 to 200 characters.");
    const i = mockIndents.find((x) => x.lines.some((l) => l.id === params.lineId));
    const l = i?.lines.find((x) => x.id === params.lineId);
    if (!i || !l || l.fulfilment) return problem(409, "PURCHASE_INDENT_LINE_NOT_OPEN", "One of these lines was already handled.");
    l.fulfilment = "DECLINED";
    l.declinedReason = reason;
    indentRefresh(i);
    return HttpResponse.json(indentBody(i));
  })),
];
const mockTransfers = new Map<string, { id: string; docNo: string; status: string }>();

// ---- party self-registration links (PTY-33): staff make a link, the party submits (no sign-in), staff approve or reject.
type MockRegistration = { id: string; token: string; recipientName: string; recipientEmail?: string; kind?: string; note?: string; status: string; createdAt: string; submittedAt?: string; submitted?: Record<string, unknown> & { name?: string; gstin?: string }; rejectReason?: string; partyId?: string; version: number };
const mockRegistrations: MockRegistration[] = [];
const regSummary = (r: MockRegistration) => ({ id: r.id, recipientName: r.recipientName, recipientEmail: r.recipientEmail, kind: r.kind, status: r.status, expiresAt: "2027-01-05T00:00:00Z", createdAt: r.createdAt, submittedAt: r.submittedAt, submittedName: r.submitted?.name, submittedGstin: r.submitted?.gstin });
const regDetail = (r: MockRegistration) => ({ ...regSummary(r), note: r.note, rejectReason: r.rejectReason, partyId: r.partyId, submitted: r.submitted, version: r.version });
const registrationHandlers = [
  http.get(`${API}/party-registrations/options`, withAuth(({ user }) => {
    const p = permissionsOf(user);
    if (!p.includes("party.registration.view")) return denied();
    return HttpResponse.json({ kinds: PARTY_OPTIONS.customerTypes, emailAvailable: false, ttlDays: 14, canManage: p.includes("party.registration.manage"), canApprove: p.includes("party.registration.manage") && p.includes("party.customer.create") });
  })),
  http.get(`${API}/party-registrations`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("party.registration.view")) return denied();
    const p = new URL(request.url).searchParams;
    const status = p.get("status");
    const q = (p.get("q") ?? "").toLowerCase();
    const all = mockSwitch("meno.mock.registrations", "empty") ? [] : mockRegistrations;
    const rows = all.filter((r) => (!status || r.status === status) && (!q || `${r.recipientName} ${r.submitted?.name ?? ""} ${r.submitted?.gstin ?? ""}`.toLowerCase().includes(q))).slice().reverse();
    const counts: Record<string, number> = {};
    all.forEach((r) => { counts[r.status] = (counts[r.status] ?? 0) + 1; });
    return HttpResponse.json({ items: rows.map(regSummary), counts, page: 0, size: 25, totalItems: rows.length, totalPages: rows.length ? 1 : 0 });
  })),
  http.get(`${API}/party-registrations/:id`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("party.registration.view")) return denied();
    const r = mockRegistrations.find((x) => x.id === params.id);
    return r ? HttpResponse.json(regDetail(r), { headers: { ETag: `"${r.version}"` } }) : problem(404, "PARTY_REGISTRATION_NOT_FOUND", "This registration link doesn't exist.");
  })),
  http.post(`${API}/party-registrations`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("party.registration.manage")) return denied();
    const b = (await request.json()) as { recipientName?: string; recipientEmail?: string; kind?: string; note?: string };
    if (!b.recipientName?.trim()) return problem(400, "PARTY_REGISTRATION_INVALID", "Enter who the link is for.");
    const r: MockRegistration = { id: crypto.randomUUID(), token: `mock-token-${mockRegistrations.length + 1}-${"x".repeat(24)}`, recipientName: b.recipientName.trim(), recipientEmail: b.recipientEmail, kind: b.kind, note: b.note, status: "SENT", createdAt: new Date().toISOString(), version: 0 };
    mockRegistrations.push(r);
    return HttpResponse.json({ registration: regDetail(r), link: `http://localhost:3000/register/?token=${r.token}`, emailed: false }, { status: 201 });
  })),
  http.post(`${API}/party-registrations/:id/revoke`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("party.registration.manage")) return denied();
    const r = mockRegistrations.find((x) => x.id === params.id);
    if (!r) return problem(404, "PARTY_REGISTRATION_NOT_FOUND", "This registration link doesn't exist.");
    r.status = "REVOKED";
    r.version += 1;
    return HttpResponse.json(regDetail(r));
  })),
  http.post(`${API}/party-registrations/:id/approve`, withAuth(({ user, params }) => {
    const p = permissionsOf(user);
    if (!p.includes("party.registration.manage") || !p.includes("party.customer.create")) return denied();
    const r = mockRegistrations.find((x) => x.id === params.id);
    if (!r) return problem(404, "PARTY_REGISTRATION_NOT_FOUND", "This registration link doesn't exist.");
    if (r.status !== "PENDING") return problem(409, "PARTY_REGISTRATION_NOT_PENDING", "Only a submitted registration can be approved.");
    r.status = "APPROVED";
    r.partyId = "00000000-0000-4000-8000-000000000b03";
    r.version += 1;
    return HttpResponse.json(regDetail(r));
  })),
  http.post(`${API}/party-registrations/:id/reject`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("party.registration.manage")) return denied();
    const r = mockRegistrations.find((x) => x.id === params.id);
    if (!r) return problem(404, "PARTY_REGISTRATION_NOT_FOUND", "This registration link doesn't exist.");
    const reason = (((await request.json()) as { reason?: string }).reason ?? "").trim();
    if (reason.length < 3) return problem(400, "PARTY_REGISTRATION_INVALID", "Give a reason of 3 to 200 characters.");
    r.status = "REJECTED";
    r.rejectReason = reason;
    r.version += 1;
    return HttpResponse.json(regDetail(r));
  })),
  http.get(`${API}/public/party-registration/:token`, ({ params }) => {
    const r = mockRegistrations.find((x) => x.token === params.token && x.status === "SENT");
    if (!r) return problem(404, "PARTY_REGISTRATION_LINK_INVALID", "This link doesn't work any more. Ask for a new one.");
    return HttpResponse.json({ business: "Demo Pharmacy", recipientName: r.recipientName, kind: r.kind, expiresAt: "2027-01-05T00:00:00Z", options: { ...PARTY_OPTIONS, states: STATES.map((s) => ({ code: s.code, name: s.name })) } });
  }),
  http.post(`${API}/public/party-registration/:token`, async ({ params, request }) => {
    const r = mockRegistrations.find((x) => x.token === params.token && x.status === "SENT");
    if (!r) return problem(404, "PARTY_REGISTRATION_LINK_INVALID", "This link doesn't work any more. Ask for a new one.");
    r.submitted = (await request.json()) as MockRegistration["submitted"];
    r.status = "PENDING";
    r.submittedAt = new Date().toISOString();
    r.version += 1;
    return new HttpResponse(null, { status: 204 });
  }),
];

// ---- approval workflows (PLT-19): one purchase request waiting, a rule, and the decisions with the API's own rules.
type MockApproval = { id: string; type: string; typeLabel: string; entityNo: string; summary: string; amount: string; status: string; requestedBy: string; requestedAt: string; decidedBy?: string; decisionNote?: string; version: number };
const mockApprovals: MockApproval[] = [{ id: "00000000-0000-4000-8000-0000000000e1", type: "PURCHASE", typeLabel: "Purchase above a value", entityNo: "PO/0001", summary: "Purchase order PO/0001 to Test Wholesaler, ₹2000.00", amount: "2000.00", status: "PENDING", requestedBy: "Asha (purchaser)", requestedAt: "2026-12-21T10:00:00Z", version: 0 }];
const mockApprovalRule = { type: "PURCHASE", label: "Purchase above a value", enabled: true, threshold: "1000.00", allowSelfApproval: false, version: 0 };
const approvalBody = (a: MockApproval) => ({ ...a, canDecide: a.status === "PENDING" });
const approvalHandlers = [
  http.get(`${API}/approvals/options`, withAuth(({ user }) => {
    const p = permissionsOf(user);
    if (!p.includes("approval.request.view")) return denied();
    return HttpResponse.json({ types: [{ code: "PURCHASE", label: "Purchase above a value", amountBased: true }, { code: "DISCOUNT", label: "Discount above the limit", amountBased: false }, { code: "RETURN", label: "Return above a value", amountBased: true }], rules: [mockApprovalRule], canDecide: p.includes("approval.request.decide"), canManageRules: p.includes("approval.rule.manage") });
  })),
  http.put(`${API}/approvals/rules/:type`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("approval.rule.manage")) return denied();
    const b = (await request.json()) as { enabled?: boolean; threshold?: string; allowSelfApproval?: boolean };
    if (!/^(0|[1-9][0-9]{0,9})(\.[0-9]{1,2})?$/.test(b.threshold ?? "")) return problem(400, "APPROVAL_THRESHOLD_INVALID", "Enter an amount of 0 or more, with up to 2 decimals.");
    Object.assign(mockApprovalRule, { enabled: Boolean(b.enabled), threshold: b.threshold, allowSelfApproval: Boolean(b.allowSelfApproval), version: mockApprovalRule.version + 1 });
    return HttpResponse.json(mockApprovalRule);
  })),
  http.get(`${API}/approvals`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("approval.request.view")) return denied();
    const p = new URL(request.url).searchParams;
    const status = p.get("status");
    const q = (p.get("q") ?? "").toLowerCase();
    const all = mockSwitch("meno.mock.approvals", "empty") ? [] : mockApprovals;
    const type = (p.get("type") ?? "").toUpperCase();
    const rows = all.filter((a) => (!type || a.type === type) && (!status || a.status === status) && (!q || a.summary.toLowerCase().includes(q))).slice().sort((a, b) => Number(b.status === "PENDING") - Number(a.status === "PENDING"));
    const counts: Record<string, number> = {};
    all.forEach((a) => { counts[a.status] = (counts[a.status] ?? 0) + 1; });
    return HttpResponse.json({ items: rows, counts, page: 0, size: 25, totalItems: rows.length, totalPages: rows.length ? 1 : 0 });
  })),
  http.post(`${API}/approvals/discount`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("approval.discount.request")) return denied();
    const b = (await request.json()) as { billKey?: string; percent?: string };
    const n = Number(b.percent);
    if (!(n > 0 && n <= 100)) return problem(400, "APPROVAL_DISCOUNT_INVALID", "Enter a discount above 0 and up to 100, with up to 2 decimals.");
    const a: MockApproval = { id: crypto.randomUUID(), type: "DISCOUNT", typeLabel: "Discount above the limit", entityNo: "", summary: `Discount of ${n}% on a counter bill`, amount: n.toFixed(2), status: "PENDING", requestedBy: "You", requestedAt: new Date().toISOString(), version: 0 };
    mockApprovals.push(a);
    return HttpResponse.json(approvalBody(a), { headers: { ETag: `"0"` } });
  })),
  http.get(`${API}/approvals/:id`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("approval.request.view")) return denied();
    const a = mockApprovals.find((x) => x.id === params.id);
    return a ? HttpResponse.json(approvalBody(a), { headers: { ETag: `"${a.version}"` } }) : problem(404, "APPROVAL_NOT_FOUND", "This request doesn't exist.");
  })),
  ...(["approve", "reject", "cancel"] as const).map((verb) => http.post(`${API}/approvals/:id/${verb}`, withAuth(async ({ user, params, request }) => {
    const perms = permissionsOf(user);
    if (verb !== "cancel" && !perms.includes("approval.request.decide")) return denied();
    const a = mockApprovals.find((x) => x.id === params.id);
    if (!a) return problem(404, "APPROVAL_NOT_FOUND", "This request doesn't exist.");
    if (a.status !== "PENDING") return problem(409, "APPROVAL_NOT_PENDING", "This request is already decided.");
    const note = (((await request.json()) as { note?: string }).note ?? "").trim();
    if (verb === "reject" && note.length < 3) return problem(400, "APPROVAL_NOTE_REQUIRED", "Give a reason of 3 to 200 characters.");
    a.status = verb === "approve" ? "APPROVED" : verb === "reject" ? "REJECTED" : "CANCELLED";
    a.decisionNote = note || undefined;
    a.decidedBy = "You";
    a.version += 1;
    return HttpResponse.json(approvalBody(a), { headers: { ETag: `"${a.version}"` } });
  }))),
];

// ---- stock transfers (INV-08): list, send, receive, cancel and the challan facts, with the API's own rules.
type MockTransfer = { id: string; docNo: string; fromBranchId: string; fromBranchName: string; toBranchId: string; toBranchName: string; docDate: string; status: string; notes?: string; cancelReason?: string; version: number; lines: { lineNo: number; itemId: string; itemName: string; hsn: string; batchNo: string; expiry: string; mrp: string; qty: string; value: string }[] };
const TRANSFER_BRANCHES = [{ id: "00000000-0000-4000-8000-0000000000c1", name: "Main shop", code: "MAIN" }, { id: "00000000-0000-4000-8000-0000000000c2", name: "Outlet A", code: "OUTA" }];
const mockStockTransfers: MockTransfer[] = [];
const transferSummary = (t: MockTransfer) => ({ id: t.id, fromBranchId: t.fromBranchId, fromBranchName: t.fromBranchName, toBranchId: t.toBranchId, toBranchName: t.toBranchName, docNo: t.docNo, docDate: t.docDate, status: t.status, lines: t.lines.length });
const transferDetail = (t: MockTransfer) => ({ ...t, from: { branchName: t.fromBranchName, legalName: "Demo Pharmacy", gstin: "33AAAAA0000A1Z5", address: "1 Test Street, Chennai, 600001", stateCode: "33" }, to: { branchName: t.toBranchName, legalName: "Demo Pharmacy", gstin: "33AAAAA0000A1Z5", address: "2 Test Street, Chennai, 600001", stateCode: "33" }, totalValue: t.lines.reduce((n, l) => n + Number(l.value), 0).toFixed(2), supply: "SAME_REGISTRATION", taxInvoiceNeeded: false });
const stockTransferHandlers = [
  http.get(`${API}/stock-transfers/options`, withAuth(({ user }) => {
    const p = permissionsOf(user);
    if (!p.includes("inventory.transfer.view")) return denied();
    return HttpResponse.json({ fromBranches: TRANSFER_BRANCHES, toBranches: TRANSFER_BRANCHES, maxLines: 200, canManage: p.includes("inventory.transfer.manage") });
  })),
  http.get(`${API}/stock-transfers`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("inventory.transfer.view")) return denied();
    const status = new URL(request.url).searchParams.get("status");
    const rows = (mockSwitch("meno.mock.transfers", "empty") ? [] : mockStockTransfers).filter((t) => !status || t.status === status).slice().reverse();
    return HttpResponse.json({ items: rows.map(transferSummary), page: 0, size: 25, totalItems: rows.length, totalPages: rows.length ? 1 : 0 });
  })),
  http.get(`${API}/stock-transfers/:id`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("inventory.transfer.view")) return denied();
    const t = mockStockTransfers.find((x) => x.id === params.id);
    // A transfer sent from an indent (its own mock) answers with just what the indent screen needs.
    const sent = mockTransfers.get(String(params.id));
    if (!t && sent) return HttpResponse.json({ ...sent, version: sent.status === "IN_TRANSIT" ? 0 : 1 });
    return t ? HttpResponse.json(transferDetail(t), { headers: { ETag: `"${t.version}"` } }) : problem(404, "INVENTORY_TRANSFER_NOT_FOUND", "This stock transfer doesn't exist.");
  })),
  http.post(`${API}/stock-transfers`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("inventory.transfer.manage")) return denied();
    const b = (await request.json()) as { fromBranchId?: string; toBranchId?: string; notes?: string; lines?: { itemId: string; qty: string }[] };
    if (!b.fromBranchId || !b.toBranchId || b.fromBranchId === b.toBranchId) return problem(400, "INVENTORY_TRANSFER_BRANCHES_INVALID", "Choose two different branches: one to send from and one to send to.");
    if (!b.lines?.length) return problem(400, "INVENTORY_TRANSFER_LINES_REQUIRED", "Add at least one medicine to send.");
    const from = TRANSFER_BRANCHES.find((x) => x.id === b.fromBranchId) ?? TRANSFER_BRANCHES[0]!;
    const to = TRANSFER_BRANCHES.find((x) => x.id === b.toBranchId) ?? TRANSFER_BRANCHES[1]!;
    const t: MockTransfer = { id: crypto.randomUUID(), docNo: `STF/${String(mockStockTransfers.length + 1).padStart(4, "0")}`, fromBranchId: from.id, fromBranchName: from.name, toBranchId: to.id, toBranchName: to.name, docDate: new Date().toISOString().slice(0, 10), status: "IN_TRANSIT", notes: b.notes, version: 0, lines: b.lines.map((l, n) => ({ lineNo: n + 1, itemId: l.itemId, itemName: "Paracetamol 500", hsn: "30049099", batchNo: "B-1", expiry: "2027-12-31", mrp: "50.0000", qty: l.qty, value: (Number(l.qty) * 30).toFixed(2) })) };
    mockStockTransfers.push(t);
    return HttpResponse.json(transferDetail(t), { status: 201, headers: { ETag: `"0"` } });
  })),
  http.post(`${API}/stock-transfers/:id/receive`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("inventory.transfer.manage")) return denied();
    const full = mockStockTransfers.find((x) => x.id === params.id);
    const sent = mockTransfers.get(String(params.id));
    const t = full ?? sent;
    if (!t) return problem(404, "INVENTORY_TRANSFER_NOT_FOUND", "This stock transfer doesn't exist.");
    if (t.status !== "IN_TRANSIT") return problem(409, "INVENTORY_TRANSFER_NOT_IN_TRANSIT", "This transfer is already received or cancelled.");
    t.status = "RECEIVED";
    if (full) full.version += 1;
    return HttpResponse.json(full ? transferDetail(full) : { ...t, version: 1 });
  })),
  http.post(`${API}/stock-transfers/:id/cancel`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("inventory.transfer.manage")) return denied();
    const t = mockStockTransfers.find((x) => x.id === params.id);
    if (!t) return problem(404, "INVENTORY_TRANSFER_NOT_FOUND", "This stock transfer doesn't exist.");
    const reason = (((await request.json()) as { reason?: string }).reason ?? "").trim();
    if (reason.length < 3) return problem(400, "INVENTORY_TRANSFER_REASON_INVALID", "Give a reason of 3 to 200 characters.");
    t.status = "CANCELLED";
    t.cancelReason = reason;
    t.version += 1;
    return HttpResponse.json(transferDetail(t));
  })),
];

// ---- stock vouchers (IJX-01): post inward / outward, list, reverse, with the API's own rules.
type MockVoucher = { id: string; docNo: string; docDate: string; direction: string; reasonCode: string; reasonLabel: string; branchId: string; branchName: string; partyName?: string; reference?: string; notes?: string; status: string; reverseReason?: string; version: number; lines: { lineNo: number; itemId: string; itemName: string; batchId: string; batchNo: string; expiry: string; mrp: string; unitCost: string; qty: string }[] };
const VOUCHER_REASONS = { IN: [{ code: "SAMPLE_RECEIVED", label: "Samples received" }, { code: "FREE_GOODS", label: "Free goods from a company" }, { code: "SCHEME_BONUS", label: "Scheme bonus stock" }], OUT: [{ code: "SAMPLE_GIVEN", label: "Samples given" }, { code: "OWN_USE", label: "Own use" }, { code: "DONATION", label: "Donation" }] };
const mockVouchers: MockVoucher[] = [];
const voucherSummary = (v: MockVoucher) => ({ id: v.id, docNo: v.docNo, docDate: v.docDate, direction: v.direction, reasonCode: v.reasonCode, reasonLabel: v.reasonLabel, branchId: v.branchId, branchName: v.branchName, partyName: v.partyName, status: v.status, lines: v.lines.length });
const voucherHandlers = [
  http.get(`${API}/stock-vouchers/options`, withAuth(({ user }) => {
    const p = permissionsOf(user);
    if (!p.includes("inventory.voucher.view")) return denied();
    return HttpResponse.json({ branches: [{ id: "00000000-0000-4000-8000-0000000000c1", name: "Main shop", code: "MAIN" }], inReasons: VOUCHER_REASONS.IN, outReasons: VOUCHER_REASONS.OUT, maxLines: 200, canManage: p.includes("inventory.voucher.manage") });
  })),
  http.get(`${API}/stock-vouchers`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("inventory.voucher.view")) return denied();
    const p = new URL(request.url).searchParams;
    const dir = p.get("direction");
    const status = p.get("status");
    const q = (p.get("q") ?? "").toLowerCase();
    const rows = (mockSwitch("meno.mock.vouchers", "empty") ? [] : mockVouchers).filter((v) => (!dir || v.direction === dir) && (!status || v.status === status) && (!q || `${v.docNo} ${v.partyName ?? ""} ${v.reference ?? ""}`.toLowerCase().includes(q))).slice().reverse();
    return HttpResponse.json({ items: rows.map(voucherSummary), page: 0, size: 25, totalItems: rows.length, totalPages: rows.length ? 1 : 0 });
  })),
  http.get(`${API}/stock-vouchers/:id`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("inventory.voucher.view")) return denied();
    const v = mockVouchers.find((x) => x.id === params.id);
    return v ? HttpResponse.json(v, { headers: { ETag: `"${v.version}"` } }) : problem(404, "INVENTORY_VOUCHER_NOT_FOUND", "This voucher doesn't exist.");
  })),
  http.post(`${API}/stock-vouchers`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("inventory.voucher.manage")) return denied();
    const b = (await request.json()) as { branchId: string; direction: string; reasonCode: string; partyName?: string; reference?: string; notes?: string; lines?: { itemId?: string; batchId?: string; batchNo?: string; expiry?: string; mrp?: string; unitCost?: string; qty: string }[] };
    const reasons = b.direction === "IN" ? VOUCHER_REASONS.IN : VOUCHER_REASONS.OUT;
    const reason = reasons.find((r) => r.code === b.reasonCode);
    if (!reason) return problem(400, "INVENTORY_VOUCHER_REASON_INVALID", "Choose the reason from the list.");
    if (!b.lines?.length) return problem(400, "INVENTORY_VOUCHER_LINES_REQUIRED", "Add at least one medicine.");
    const v: MockVoucher = { id: crypto.randomUUID(), docNo: `SV/${String(mockVouchers.length + 1).padStart(4, "0")}`, docDate: new Date().toISOString().slice(0, 10), direction: b.direction, reasonCode: reason.code, reasonLabel: reason.label, branchId: b.branchId, branchName: "Main shop", partyName: b.partyName, reference: b.reference, notes: b.notes, status: "POSTED", version: 0,
      lines: b.lines.map((l, n) => ({ lineNo: n + 1, itemId: l.itemId ?? crypto.randomUUID(), itemName: "Paracetamol 500", batchId: l.batchId ?? crypto.randomUUID(), batchNo: l.batchNo ?? "B-1", expiry: l.expiry ?? "2027-12-31", mrp: l.mrp ?? "50.0000", unitCost: l.unitCost ?? "0.0000", qty: l.qty })) };
    mockVouchers.push(v);
    return HttpResponse.json(v, { status: 201, headers: { ETag: `"0"` } });
  })),
  http.post(`${API}/stock-vouchers/:id/reverse`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("inventory.voucher.manage")) return denied();
    const v = mockVouchers.find((x) => x.id === params.id);
    if (!v) return problem(404, "INVENTORY_VOUCHER_NOT_FOUND", "This voucher doesn't exist.");
    if (v.status !== "POSTED") return problem(409, "INVENTORY_VOUCHER_NOT_POSTED", "This voucher is already reversed.");
    const reason = (((await request.json()) as { reason?: string }).reason ?? "").trim();
    if (reason.length < 3) return problem(400, "INVENTORY_VOUCHER_REASON_TEXT_INVALID", "Give a reason of 3 to 200 characters.");
    v.status = "REVERSED";
    v.reverseReason = reason;
    v.version += 1;
    return HttpResponse.json(v, { headers: { ETag: `"${v.version}"` } });
  })),
];

// ---- stock reallocation (INV-22): one short-expiry suggestion to a branch that sells it and one non-moving one to the warehouse.
const reallocationHandlers = [
  http.get(`${API}/stock-reallocation/suggestions`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("inventory.reallocation.view")) return denied();
    const reason = new URL(request.url).searchParams.get("reason");
    const all = mockSwitch("meno.mock.reallocation", "empty") ? [] : [
      { id: "a:b:p", fromBranchId: "00000000-0000-4000-8000-0000000000c2", fromBranchName: "Outlet A", toBranchId: "00000000-0000-4000-8000-0000000000c1", toBranchName: "Main shop", toWarehouse: false, itemId: "00000000-0000-4000-8000-0000000000d1", itemName: "Paracetamol 500", reason: "SHORT_EXPIRY", qty: "85", onHandFrom: "100", onHandTo: "5", soldPerDayTo: "3.00", earliestExpiry: "2027-02-01", daysToExpiry: 40 },
      { id: "a:h:c", fromBranchId: "00000000-0000-4000-8000-0000000000c2", fromBranchName: "Outlet A", toBranchId: "00000000-0000-4000-8000-0000000000c1", toBranchName: "Main shop", toWarehouse: true, itemId: "00000000-0000-4000-8000-0000000000d2", itemName: "Cetirizine 10", reason: "NON_MOVING", qty: "20", onHandFrom: "20", onHandTo: "0", soldPerDayTo: "0.00", earliestExpiry: "2028-01-01", daysToExpiry: 400 },
    ];
    const items = all.filter((x) => !reason || x.reason === reason);
    return HttpResponse.json({ items, cutShort: false, shortExpiryDays: 90, nonMovingDays: 90, demandWindowDays: 30, coverDays: 30 });
  })),
];

// ---- stock audit (INV-09): start, enter, post and cancel a count; the differences are worked out like the API.
type MockCountLine = { id: string; lineNo: number; itemId: string; itemName: string; batchId: string; batchNo: string; expiry: string; systemQty: string; countedQty?: string; cost: number };
type MockCount = { id: string; docNo: string; docDate: string; branchId: string; branchName: string; scope: string; status: string; notes?: string; cancelReason?: string; version: number; lines: MockCountLine[] };
const mockCounts: MockCount[] = [];
const countView = (c: MockCount) => {
  const lines = c.lines.map((l) => {
    const v = l.countedQty == null ? undefined : Number(l.countedQty) - Number(l.systemQty);
    return { id: l.id, lineNo: l.lineNo, itemId: l.itemId, itemName: l.itemName, batchId: l.batchId, batchNo: l.batchNo, expiry: l.expiry, systemQty: l.systemQty, countedQty: l.countedQty, varianceQty: v == null ? undefined : String(v), varianceValue: v == null ? undefined : (v * l.cost).toFixed(2) };
  });
  const counted = lines.filter((l) => l.countedQty != null).length;
  const differences = lines.filter((l) => l.varianceQty != null && l.varianceQty !== "0").length;
  return { id: c.id, docNo: c.docNo, docDate: c.docDate, branchId: c.branchId, branchName: c.branchName, scope: c.scope, status: c.status, notes: c.notes, cancelReason: c.cancelReason, version: c.version, counted, differences, totalVarianceValue: lines.reduce((n, l) => n + Number(l.varianceValue ?? 0), 0).toFixed(2), lines };
};
const countHandlers = [
  http.get(`${API}/stock-counts/options`, withAuth(({ user }) => {
    const p = permissionsOf(user);
    if (!p.includes("inventory.count.view")) return denied();
    return HttpResponse.json({ branches: [{ id: "00000000-0000-4000-8000-0000000000c1", name: "Main shop", code: "MAIN" }], maxLines: 5000, maxItems: 200, canManage: p.includes("inventory.count.manage"), canPost: p.includes("inventory.count.post") });
  })),
  http.get(`${API}/stock-counts`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("inventory.count.view")) return denied();
    const status = new URL(request.url).searchParams.get("status");
    const rows = (mockSwitch("meno.mock.counts", "empty") ? [] : mockCounts).filter((c) => !status || c.status === status).slice().reverse().map(countView);
    return HttpResponse.json({ items: rows.map((c) => ({ id: c.id, docNo: c.docNo, docDate: c.docDate, branchId: c.branchId, branchName: c.branchName, scope: c.scope, status: c.status, lines: c.lines.length, counted: c.counted, differences: c.differences })), page: 0, size: 25, totalItems: rows.length, totalPages: rows.length ? 1 : 0 });
  })),
  http.get(`${API}/stock-counts/:id`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("inventory.count.view")) return denied();
    const c = mockCounts.find((x) => x.id === params.id);
    return c ? HttpResponse.json(countView(c), { headers: { ETag: `"${c.version}"` } }) : problem(404, "INVENTORY_COUNT_NOT_FOUND", "This count doesn't exist.");
  })),
  http.post(`${API}/stock-counts`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("inventory.count.manage")) return denied();
    const b = (await request.json()) as { branchId?: string; scope?: string; itemIds?: string[]; notes?: string };
    if (b.scope === "ITEMS" && !b.itemIds?.length) return problem(400, "INVENTORY_COUNT_ITEMS_INVALID", "Choose 1 to 200 medicines to count.");
    const c: MockCount = { id: crypto.randomUUID(), docNo: `SC/${String(mockCounts.length + 1).padStart(4, "0")}`, docDate: new Date().toISOString().slice(0, 10), branchId: b.branchId ?? "", branchName: "Main shop", scope: b.scope ?? "ALL", status: "COUNTING", notes: b.notes, version: 0,
      lines: [{ id: crypto.randomUUID(), lineNo: 1, itemId: crypto.randomUUID(), itemName: "Paracetamol 500", batchId: crypto.randomUUID(), batchNo: "B-1", expiry: "2027-12-31", systemQty: "10", cost: 30 }, { id: crypto.randomUUID(), lineNo: 2, itemId: crypto.randomUUID(), itemName: "Cetirizine 10", batchId: crypto.randomUUID(), batchNo: "B-2", expiry: "2027-06-30", systemQty: "20", cost: 4 }] };
    mockCounts.push(c);
    return HttpResponse.json(countView(c), { status: 201, headers: { ETag: `"0"` } });
  })),
  http.put(`${API}/stock-counts/:id/entries`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("inventory.count.manage")) return denied();
    const c = mockCounts.find((x) => x.id === params.id);
    if (!c) return problem(404, "INVENTORY_COUNT_NOT_FOUND", "This count doesn't exist.");
    if (c.status !== "COUNTING") return problem(409, "INVENTORY_COUNT_NOT_COUNTING", "This count is already closed.");
    const b = (await request.json()) as { entries?: { lineId: string; countedQty: string }[] };
    for (const e of b.entries ?? []) {
      if (e.countedQty && !/^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/.test(e.countedQty)) return problem(400, "INVENTORY_COUNT_QTY_INVALID", "Enter 0 or more and below 100000, with up to 3 decimals.");
      const l = c.lines.find((x) => x.id === e.lineId);
      if (l) l.countedQty = e.countedQty === "" ? undefined : e.countedQty;
    }
    c.version += 1;
    return HttpResponse.json(countView(c), { headers: { ETag: `"${c.version}"` } });
  })),
  http.post(`${API}/stock-counts/:id/post`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("inventory.count.post")) return denied();
    const c = mockCounts.find((x) => x.id === params.id);
    if (!c) return problem(404, "INVENTORY_COUNT_NOT_FOUND", "This count doesn't exist.");
    if (c.status !== "COUNTING") return problem(409, "INVENTORY_COUNT_NOT_COUNTING", "This count is already closed.");
    if (!c.lines.some((l) => l.countedQty != null)) return problem(422, "INVENTORY_COUNT_NOTHING_COUNTED", "Enter at least one counted quantity before posting.");
    c.status = "POSTED";
    c.version += 1;
    return HttpResponse.json(countView(c), { headers: { ETag: `"${c.version}"` } });
  })),
  http.post(`${API}/stock-counts/:id/cancel`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("inventory.count.manage")) return denied();
    const c = mockCounts.find((x) => x.id === params.id);
    if (!c) return problem(404, "INVENTORY_COUNT_NOT_FOUND", "This count doesn't exist.");
    const reason = (((await request.json()) as { reason?: string }).reason ?? "").trim();
    if (reason.length < 3) return problem(400, "INVENTORY_COUNT_REASON_INVALID", "Give a reason of 3 to 200 characters.");
    c.status = "CANCELLED";
    c.cancelReason = reason;
    c.version += 1;
    return HttpResponse.json(countView(c));
  })),
];

const mockStatementSends: Record<string, Record<string, unknown>[]> = {};
const denied = () => problem(403, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
function staffView(t: MockTenant, u: MockUser, me: MockUser) {
  const all = coversAll(u.roles);
  return {
    id: u.id, fullName: u.fullName, email: u.email, mobile: u.mobile ? `+91${u.mobile}` : undefined, status: u.disabled ? "DISABLED" : "ACTIVE",
    roles: tenantRoles(t).filter((r) => u.roles.includes(r.code)).map((r) => ({ code: r.code, label: r.label })),
    branches: all ? [] : teamBranches(t).filter((b) => (u.branchIds ?? []).includes(b.id)), allBranches: all,
    lastLoginAt: undefined, createdAt: u.createdAt ?? new Date().toISOString(), you: u.id === me.id, version: u.version ?? 0,
  };
}
function staffOf(t: MockTenant, id: string) {
  return db.get().users.find((u) => u.tenantId === t.id && u.id === id) ?? problem(404, "IDENTITY_USER_NOT_FOUND", "User not found.");
}

const userHandlers = [
  http.get(`${API}/admin/users/options`, withAuth(({ tenant }) => HttpResponse.json({ roles: tenantRoles(tenant).map(({ code, label, assignable, allBranches }) => ({ code, label, assignable, allBranches })), branches: teamBranches(tenant) }))),
  http.get(
    `${API}/admin/users`,
    withAuth(({ tenant, user, request }) => {
      if (!permissionsOf(user).includes("identity.user.view")) return denied();
      const url = new URL(request.url);
      const q = (url.searchParams.get("q") ?? "").toLowerCase();
      const status = url.searchParams.get("status") ?? "ACTIVE";
      const items = db.get().users
        .filter((u) => u.tenantId === tenant.id)
        .filter((u) => status === "ALL" || (status === "DISABLED") === Boolean(u.disabled))
        .filter((u) => !q || u.fullName.toLowerCase().includes(q) || u.email.includes(q) || u.mobile.includes(q))
        .sort((a, b) => a.fullName.localeCompare(b.fullName))
        .map((u) => staffView(tenant, u, user));
      return HttpResponse.json({ items, page: 0, size: 200, totalItems: items.length, totalPages: items.length ? 1 : 0 });
    }),
  ),
  http.put(
    `${API}/admin/users/:id/access`,
    withAuth<{ id: string }>(async ({ tenant, user, params, request }) => {
      if (!permissionsOf(user).includes("identity.user.manage")) return denied();
      const u = staffOf(tenant, params.id);
      if (u instanceof Response) return u;
      const b = await body(request);
      const ifMatch = request.headers.get("If-Match");
      if (!ifMatch) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (Number(ifMatch.replace(/^W\//, "").replace(/"/g, "")) !== (u.version ?? 0)) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      const roles = Array.isArray(b.roleCodes) ? (b.roleCodes as string[]) : [];
      const touched = [...roles.filter((r) => !u.roles.includes(r)), ...u.roles.filter((r) => !roles.includes(r))];
      if (touched.some((c) => !tenantRoles(tenant).find((r) => r.code === c)?.assignable)) return invalid("IDENTITY_ROLE_INVALID", "Choose a role from the list.");
      if (!roles.length) return invalid("IDENTITY_ROLE_REQUIRED", "Choose at least one role.");
      const branchIds = coversAll(roles) ? [] : Array.isArray(b.branchIds) ? (b.branchIds as string[]) : [];
      if (!coversAll(roles) && (!branchIds.length || !branchIds.every((id) => tenant.branches.some((x) => x.id === id)))) return invalid("IDENTITY_USER_BRANCH_INVALID", "Choose at least one of your branches.");
      Object.assign(u, { roles, branchIds, version: (u.version ?? 0) + 1 });
      db.save();
      return HttpResponse.json(staffView(tenant, u, user));
    }),
  ),
  http.post(
    `${API}/admin/users/:id/:action`,
    withAuth<{ id: string; action: string }>(({ tenant, user, params }) => {
      if (!permissionsOf(user).includes("identity.user.manage")) return denied();
      const u = staffOf(tenant, params.id);
      if (u instanceof Response) return u;
      const deactivate = params.action === "deactivate";
      if (deactivate && u.id === user.id) return problem(409, "IDENTITY_CANNOT_DEACTIVATE_SELF", "You can't deactivate your own account.");
      if (deactivate === Boolean(u.disabled)) return problem(409, deactivate ? "IDENTITY_USER_ALREADY_INACTIVE" : "IDENTITY_USER_ALREADY_ACTIVE", deactivate ? "This account is already deactivated." : "This account is active.");
      Object.assign(u, { disabled: deactivate, version: (u.version ?? 0) + 1 });
      db.save();
      return HttpResponse.json(staffView(tenant, u, user));
    }),
  ),
];

// ---------------------------------------------------------------- roles (identity RoleAdminController, PLT-07)
/** The version in If-Match ("3" or W/"3"); NaN when missing, which never matches. */
// ---------------------------------------------------------------- audit report (audit AuditController, PLT-12)
// Local dev only: a few synthetic entries built from the mock tenant's people (no real data).
const AUDIT_ACTIONS = [
  ["SIGN_IN", "Signed in"],
  ["UPDATE", "Changed"],
  ["CREATE", "Created"],
  ["DEACTIVATE", "Deactivated"],
] as const;
const AUDIT_ENTITIES = [
  ["USER", "Person"],
  ["COMPANY", "Company"],
  ["BRANCH", "Branch"],
  ["SETTINGS", "Settings"],
] as const;
function auditEntries(t: MockTenant) {
  const people = db.get().users.filter((u) => u.tenantId === t.id);
  const at = (minutesAgo: number) => new Date(Date.now() - minutesAgo * 60_000).toISOString();
  const first = people[0];
  const base = first
    ? [
        { action: "UPDATE", entityType: "SETTINGS", entityId: null, summary: "Changed 1 setting", before: { "stock.near_expiry_days": "90" }, after: { "stock.near_expiry_days": "60" }, userId: first.id, at: at(240) },
        { action: "CREATE", entityType: "BRANCH", entityId: "branch-1", summary: "Added branch Main shop", before: null, after: { name: "Main shop", code: "HO", city: "Chennai", pin: "600001" }, userId: first.id, at: at(300) },
        { action: "CREATE", entityType: "COMPANY", entityId: "company-1", summary: "Saved company details for Demo Medicals", before: null, after: { legalName: "Demo Medicals", pan: "••••234F", phone: "••••3210", email: "a•••@example.test" }, userId: first.id, at: at(360) },
      ]
    : [];
  const signIns = people.map((u, i) => ({ action: "SIGN_IN", entityType: "USER", entityId: u.id, summary: `${u.fullName} signed in`, before: null, after: null, userId: u.id, at: at(5 + i * 30) }));
  return [...signIns, ...base]
    .map((e, i) => ({
      ...e,
      id: `00000000-0000-7000-8000-${String(i).padStart(12, "0")}`,
      actionLabel: AUDIT_ACTIONS.find(([c]) => c === e.action)?.[1] ?? e.action,
      entityLabel: AUDIT_ENTITIES.find(([c]) => c === e.entityType)?.[1] ?? e.entityType,
      userName: people.find((u) => u.id === e.userId)?.fullName,
      ip: "127.0.0.1",
    }))
    .sort((a, b) => b.at.localeCompare(a.at));
}
const auditHandlers = [
  http.get(
    `${API}/audit-events/options`,
    withAuth(({ user, tenant }) => {
      if (!permissionsOf(user).includes("audit.log.view")) return denied();
      return HttpResponse.json({
        people: db.get().users.filter((u) => u.tenantId === tenant.id).map((u) => ({ id: u.id, name: u.fullName })),
        entityTypes: AUDIT_ENTITIES.map(([code, label]) => ({ code, label })),
        actions: AUDIT_ACTIONS.map(([code, label]) => ({ code, label })),
        modules: ACTIVITY_MODULES.map(([code, label]) => ({ code, label })),
      });
    }),
  ),
  http.get(
    `${API}/audit-events`,
    withAuth(({ user, tenant, request }) => {
      if (!permissionsOf(user).includes("audit.log.view")) return denied();
      const q = new URL(request.url).searchParams;
      const from = q.get("from");
      const to = q.get("to");
      if (from && to && from >= to) return invalid("AUDIT_RANGE_INVALID", "The start of the period must be before its end.");
      const page = Number(q.get("page") ?? 0);
      const size = Number(q.get("size") ?? 50);
      const all = auditEntries(tenant).filter(
        (e) =>
          (!q.get("userId") || e.userId === q.get("userId")) &&
          (!q.get("action") || e.action === q.get("action")) &&
          (!q.get("entityType") || e.entityType === q.get("entityType")) &&
          (!q.get("module") || moduleOf(e.entityType)[0] === q.get("module")) &&
          (!q.get("entityId") || e.entityId === q.get("entityId")) &&
          (!from || e.at >= from) &&
          (!to || e.at < to),
      );
      const items = all.slice(page * size, page * size + size).map((e) => ({ ...e, module: moduleOf(e.entityType)[0], moduleLabel: moduleOf(e.entityType)[1] }));
      return HttpResponse.json({ items, page, size, totalItems: all.length, totalPages: Math.ceil(all.length / size) });
    }),
  ),
  // Tamper-evident chain, export and streaming (SEC-01, ADM-18). The mock chain is always intact unless
  // sessionStorage "meno.mock.audit.chain" = "broken" (E2E: the red result).
  http.get(
    `${API}/audit-events/integrity`,
    withAuth(({ user, tenant }) => {
      if (!permissionsOf(user).includes("audit.log.view")) return denied();
      const n = auditEntries(tenant).length;
      return HttpResponse.json({ chainedEntries: n, lastSeq: n, anchors: 1, signingConfigured: true, lastCheck: { checkedAt: new Date().toISOString(), ok: true, rowsChecked: n, anchorsChecked: 1, anchorsSigned: true } });
    }),
  ),
  http.post(
    `${API}/audit-events/integrity/verify`,
    withAuth(({ user, tenant }) => {
      if (!permissionsOf(user).includes("audit.log.view")) return denied();
      const n = auditEntries(tenant).length;
      if (sessionStorage.getItem("meno.mock.audit.chain") === "broken") {
        return HttpResponse.json({ checkedAt: new Date().toISOString(), ok: false, rowsChecked: n, anchorsChecked: 0, anchorsSigned: true, brokenSeq: 2, reason: "Entry 2 was changed after it was written." });
      }
      return HttpResponse.json({ checkedAt: new Date().toISOString(), ok: true, rowsChecked: n, anchorsChecked: 1, anchorsSigned: true });
    }),
  ),
  http.get(
    `${API}/audit-events/export`,
    withAuth(({ user, tenant, request }) => {
      if (!permissionsOf(user).includes("audit.log.export")) return denied();
      const format = new URL(request.url).searchParams.get("format") === "JSON" ? "JSON" : "CSV";
      const rows = auditEntries(tenant);
      const body =
        format === "JSON"
          ? JSON.stringify({ truncated: false, total: rows.length, entries: rows.map((e, i) => ({ number: i + 1, at: e.at, summary: e.summary })) })
          : ["Number,When (UTC),Summary", ...rows.map((e, i) => `${i + 1},${e.at},${e.summary}`)].join("\r\n");
      return new HttpResponse(body, { headers: { "Content-Type": format === "JSON" ? "application/json" : "text/csv", "Content-Disposition": `attachment; filename="audit-log.${format === "JSON" ? "json" : "csv"}"` } });
    }),
  ),
  http.get(
    `${API}/audit-stream-endpoints`,
    withAuth(({ user, tenant }) => {
      if (!permissionsOf(user).includes("audit.stream.manage")) return denied();
      return HttpResponse.json(mockAuditStreams(tenant.id));
    }),
  ),
  http.post(
    `${API}/audit-stream-endpoints`,
    withAuth(async ({ user, tenant, request }) => {
      if (!permissionsOf(user).includes("audit.stream.manage")) return denied();
      const body = (await request.json()) as { label: string; url: string };
      if (!body.url.startsWith("https://")) return problem(400, "AUDIT_STREAM_URL_INVALID", "The address must start with https://.");
      const list = mockAuditStreams(tenant.id);
      if (list.some((s) => s.label.toLowerCase() === body.label.trim().toLowerCase())) return problem(409, "AUDIT_STREAM_LABEL_TAKEN", "You already have a stream with that name.");
      const endpoint = { id: newId(), label: body.label.trim(), url: body.url.trim(), enabled: true, failures: 0, deliveredUpTo: 0, secretVersion: 1 };
      list.push(endpoint);
      return HttpResponse.json({ endpoint, secret: `whsec_${"ab12".repeat(16)}` }, { status: 201 });
    }),
  ),
  http.put(
    `${API}/audit-stream-endpoints/:id`,
    withAuth<{ id: string }>(async ({ user, tenant, params, request }) => {
      if (!permissionsOf(user).includes("audit.stream.manage")) return denied();
      const found = mockAuditStreams(tenant.id).find((s) => s.id === params.id);
      if (!found) return problem(404, "AUDIT_STREAM_NOT_FOUND", "That stream doesn't exist.");
      Object.assign(found, (await request.json()) as object);
      return HttpResponse.json(found);
    }),
  ),
  http.post(
    `${API}/audit-stream-endpoints/:id/rotate-secret`,
    withAuth<{ id: string }>(({ user, tenant, params }) => {
      if (!permissionsOf(user).includes("audit.stream.manage")) return denied();
      const found = mockAuditStreams(tenant.id).find((s) => s.id === params.id);
      if (!found) return problem(404, "AUDIT_STREAM_NOT_FOUND", "That stream doesn't exist.");
      found.secretVersion += 1;
      return HttpResponse.json({ endpoint: found, secret: `whsec_${"cd34".repeat(16)}` });
    }),
  ),
  http.delete(
    `${API}/audit-stream-endpoints/:id`,
    withAuth<{ id: string }>(({ user, tenant, params }) => {
      if (!permissionsOf(user).includes("audit.stream.manage")) return denied();
      const list = mockAuditStreams(tenant.id);
      const at = list.findIndex((s) => s.id === params.id);
      if (at < 0) return problem(404, "AUDIT_STREAM_NOT_FOUND", "That stream doesn't exist.");
      list.splice(at, 1);
      return new HttpResponse(null, { status: 204 });
    }),
  ),
];

const auditStreamStore = new Map<string, { id: string; label: string; url: string; enabled: boolean; failures: number; deliveredUpTo: number; secretVersion: number }[]>();
/** The mock tenant's streams, kept for the session of the page only (local dev and E2E). */
function mockAuditStreams(tenantId: string) {
  if (!auditStreamStore.has(tenantId)) auditStreamStore.set(tenantId, []);
  return auditStreamStore.get(tenantId)!;
}

// ---------------------------------------------------------------- activity timeline (audit ActivityController, DSH-07)
// Same synthetic entries as the audit report, as one-line summaries (no before / after / ip) grouped into areas.
const ACTIVITY_MODULES = [
  ["PEOPLE", "People and access", ["USER", "ROLE", "PERMISSION", "INVITATION"]],
  ["SETUP", "Business set-up", ["BUSINESS", "COMPANY", "LICENCE", "BRANCH", "BOOKS", "SETTINGS", "ONBOARDING", "NUMBER_SERIES", "PRACTICE_SESSION", "ALERT_RULE"]],
  ["TAX", "Tax and units", ["UNIT", "UNIT_CONVERSION", "TAX_RATE", "HSN_TAX", "GST_RATE_CHANGE"]],
  ["CATALOGUE", "Medicine catalogue", ["ITEM", "MANUFACTURER", "ITEM_CATEGORY", "STORAGE_CONDITION", "SALT", "COMPOSITION", "BRAND", "SCHEDULE_RULE"]],
  ["PARTIES", "Suppliers and customers", ["SUPPLIER", "CUSTOMER", "SUPPLIER_PRICE"]],
  ["DOCUMENTS", "Document masters", ["SALESMAN", "TRANSPORTER", "TERMS_CONDITION", "NARRATION", "PAYMENT_MODE", "SALES_ROUTE", "CUSTOMER_SALES_SETUP"]],
  ["PURCHASING", "Purchasing", ["GOODS_RECEIPT", "PURCHASE_ORDER", "FREE_QTY_SCHEME"]],
  ["INVENTORY", "Inventory", ["RACK", "BATCH_CATEGORY", "STOCK_ADJUSTMENT", "ITEM_BRANCH_SETTING", "STOCK_RECONCILIATION"]],
  ["DATA", "Imports and files", ["FILE", "IMPORT_JOB", "BULK_UPDATE_JOB", "IMPORT_TEMPLATE_JOB"]],
  ["DEVICES", "Devices and counters", ["DEVICE", "PRINTER_PROFILE", "COUNTER"]],
  ["OTHER", "Other", []],
] as const;
const moduleOf = (entityType: string): readonly [string, string] => {
  const found = ACTIVITY_MODULES.find(([, , types]) => (types as readonly string[]).includes(entityType));
  return found ? [found[0], found[1]] : ["OTHER", "Other"];
};
const activityHandlers = [
  http.get(
    `${API}/activity/options`,
    withAuth(({ user, tenant }) => {
      if (!permissionsOf(user).includes("audit.activity.view")) return denied();
      return HttpResponse.json({
        people: db.get().users.filter((u) => u.tenantId === tenant.id).map((u) => ({ id: u.id, name: u.fullName })),
        modules: ACTIVITY_MODULES.map(([code, label]) => ({ code, label })),
      });
    }),
  ),
  http.get(
    `${API}/activity`,
    withAuth(({ user, tenant, request }) => {
      // E2E only: sessionStorage "meno.mock.activity" = "error" makes the timeline fail (the error state and Try again).
      if (sessionStorage.getItem("meno.mock.activity") === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("audit.activity.view")) return denied();
      const q = new URL(request.url).searchParams;
      const from = q.get("from");
      const to = q.get("to");
      if (from && to && from >= to) return invalid("AUDIT_RANGE_INVALID", "The start of the period must be before its end.");
      const page = Number(q.get("page") ?? 0);
      const size = Number(q.get("size") ?? 25);
      const all = auditEntries(tenant)
        .map((e) => {
          const [module, moduleLabel] = moduleOf(e.entityType);
          return { id: e.id, at: e.at, userId: e.userId, userName: e.userName, action: e.action, actionLabel: e.actionLabel, entityType: e.entityType, entityLabel: e.entityLabel, module, moduleLabel, summary: e.summary };
        })
        .filter((e) => (!q.get("userId") || e.userId === q.get("userId")) && (!q.get("module") || e.module === q.get("module")) && (!from || e.at >= from) && (!to || e.at < to));
      return HttpResponse.json({ items: all.slice(page * size, page * size + size), page, size, totalItems: all.length, totalPages: Math.ceil(all.length / size) });
    }),
  ),
];

// ---------------------------------------------------------------- medicine list (catalog ItemController, CAT-01)
// Local dev only: synthetic medicines (generic salt names, made-up manufacturers); never a copy of DrugDB.
const MOCK_SCHEDULES = [
  ["OTC", "OTC (no prescription)"],
  ["G", "Schedule G"],
  ["H", "Schedule H"],
  ["H1", "Schedule H1"],
  ["X", "Schedule X"],
  ["NDPS", "NDPS"],
] as const;
const MOCK_MAKERS = [
  { id: "00000000-0000-7000-8000-00000000a001", name: "Demo Remedies Ltd" },
  { id: "00000000-0000-7000-8000-00000000a002", name: "Sample Labs Pvt Ltd" },
];
const MOCK_ITEMS = [
  ["Paracetamol 650 Tablet", "Paracetamol (650mg)", 0, "Tablet", "Strip", "15", "H", true, "PCM650"],
  ["Paracetamol Kids Suspension", "Paracetamol (120mg/5ml)", 1, "Suspension", "Bottle", "60", "OTC", false, null],
  ["Amoxycillin 500 Capsule", "Amoxycillin (500mg)", 0, "Capsule", "Strip", "10", "H", true, "AMX500"],
  ["Cetirizine 10 Tablet", "Cetirizine (10mg)", 1, "Tablet", "Strip", "10", "OTC", false, null],
  ["Pantoprazole 40 Tablet", "Pantoprazole (40mg)", 0, "Tablet", "Strip", "15", null, null, null],
  ["ORS Powder", "Oral rehydration salts", 1, "Powder", "Sachet", "21", "OTC", false, null],
  ["Metformin 500 Tablet", "Metformin (500mg)", 0, "Tablet", "Strip", "20", "H", true, null],
  ["Cough Syrup DX", "Dextromethorphan (10mg/5ml)", 1, "Syrup", "Bottle", "100", "H", true, null],
] as const;
const buildItems = () =>
  MOCK_ITEMS.map(([name, composition, maker, dosageForm, packType, packQuantity, schedule, rxRequired, code], i) => ({
    id: `00000000-0000-7000-8000-${String(i + 1).padStart(12, "0")}`,
    code: code ?? undefined,
    name,
    composition,
    manufacturerId: MOCK_MAKERS[maker]!.id,
    manufacturerName: MOCK_MAKERS[maker]!.name,
    dosageForm,
    packType,
    packQuantity,
    packLabel: `${packType.toLowerCase()} of ${packQuantity}`,
    schedule: schedule ?? undefined,
    scheduleLabel: MOCK_SCHEDULES.find(([c]) => c === schedule)?.[1],
    rxRequired: rxRequired ?? undefined,
    source: "MANUAL",
    active: name !== "Cough Syrup DX",
    updatedAt: new Date().toISOString(),
    printName: undefined as string | undefined,
    brand: undefined as string | undefined,
    genericName: undefined as string | undefined,
    hsnCode: undefined as string | undefined,
    // Discontinued items (CAT-28): all three are set together or not at all.
    discontinuedAt: undefined as string | undefined,
    discontinuedReason: undefined as string | undefined,
    replacementItemId: undefined as string | undefined,
    mergedIntoId: undefined as string | undefined,
    mergedIntoName: undefined as string | undefined,
    mergedAt: undefined as string | undefined,
    version: 0,
  }));
type MockItem = ReturnType<typeof buildItems>[number];
// Edits live in memory for the dev session (a reload starts from the synthetic list again).
let itemState: MockItem[] | null = null;
const mockItems = () => (itemState ??= buildItems());
type MockCompany = { id: string; name: string; manufacturer: boolean; marketer: boolean; gstin?: string; contactPerson?: string; phone?: string; email?: string; address?: string; active: boolean; updatedAt: string; version: number };
// The manufacturer master of the dev session: the two synthetic makers plus any added on the fly or on the Manufacturers page.
const mockCompanies: MockCompany[] = MOCK_MAKERS.map((m) => ({ ...m, manufacturer: true, marketer: false, active: true, updatedAt: new Date().toISOString(), version: 0 }));
type MockHistory = { id: string; at: string; userName: string; action: string; actionLabel: string; summary: string; before: Record<string, unknown>; after: Record<string, unknown> };
const itemHistory = new Map<string, MockHistory[]>();
/**
 * Synthetic past changes so the Change history page has days to group (ORS Powder: three days) and a full page
 * (Metformin 500 Tablet: 120 changes, the API caps a page at 100). Other medicines have none, so specs that
 * count history (Pantoprazole: "No changes recorded yet.") are unaffected.
 */
function syntheticHistory(id: string): MockHistory[] {
  const n = (k: number) => `00000000-0000-7000-8000-${id.slice(-4)}${String(k).padStart(8, "0")}`;
  const entry = (k: number, at: string, action: string, actionLabel: string, summary: string, before: Record<string, unknown> | null, after: Record<string, unknown> | null) =>
    ({ id: n(k), at, userName: "Demo Owner", action, actionLabel, summary, before, after }) as unknown as MockHistory;
  if (id === "00000000-0000-7000-8000-000000000006")
    return [
      entry(3, "2026-11-28T10:20:00.000Z", "UPDATE", "Changed", "Changed medicine ORS Powder", { schedule: null, rxRequired: null }, { schedule: "OTC", rxRequired: false }),
      entry(2, "2026-11-28T05:05:00.000Z", "UPDATE", "Changed", "Changed medicine ORS Powder", { hsnCode: null }, { hsnCode: "30049099" }),
      entry(1, "2026-11-26T09:40:00.000Z", "CREATE", "Added", "Added medicine ORS Powder", null, { name: "ORS Powder", manufacturer: "Sample Labs Pvt Ltd", active: true }),
    ];
  if (id === "00000000-0000-7000-8000-000000000007")
    return Array.from({ length: 120 }, (_, i) => entry(200 - i, new Date(Date.UTC(2026, 10, 28, 10) - i * 3_600_000).toISOString(), "UPDATE", "Changed", "Changed medicine Metformin 500 Tablet", { hsnCode: `3004${i}` }, { hsnCode: `3004${i + 1}` }));
  return [];
}
const allMakers = () => mockCompanies.filter((c) => c.active);
const itemCodePattern = /^[A-Za-z0-9/_-]{1,30}$/;
/** What the API adds for CAT-28: the discontinued flag on rows and the replacement's id and name on a medicine. */
const itemView = (i: MockItem) => {
  const replacement = i.replacementItemId ? mockItems().find((r) => r.id === i.replacementItemId) : undefined;
  return { ...i, discontinued: Boolean(i.discontinuedAt), replacement: replacement ? { id: replacement.id, name: replacement.name } : undefined };
};
/** E2E only: sessionStorage "meno.mock.discontinued" = "conflict" makes the next change answer 409 (someone else saved first). */
const discontinuedConflict = () => {
  try {
    return sessionStorage.getItem("meno.mock.discontinued") === "conflict";
  } catch {
    return false;
  }
};
/** The pharmacy's calendar day (the browser's local one, like the form), not the UTC date `today()` gives. */
const localToday = () => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
};
const discontinueFieldProblem = (field: string, message: string) => problem(400, "COMMON_VALIDATION_FAILED", message, { errors: [{ field, message }] });
// Registered before itemHandlers: GET /items/discontinued must not match GET /items/:id.
const discontinuedHandlers = [
  http.get(
    `${API}/items/discontinued`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("catalog.item.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("CATALOG_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const page = Number(p.get("page") ?? 0);
      const size = Number(p.get("size") ?? 25);
      const all = mockItems()
        .filter((i) => i.discontinuedAt && (!q || `${i.name} ${i.composition} ${i.code ?? ""}`.toLowerCase().includes(q)))
        .sort((a, b) => (b.discontinuedAt ?? "").localeCompare(a.discontinuedAt ?? "") || a.name.localeCompare(b.name))
        .map((i) => {
          const v = itemView(i);
          return { id: i.id, code: i.code, name: i.name, manufacturerId: i.manufacturerId, manufacturerName: i.manufacturerName, active: i.active, discontinuedAt: i.discontinuedAt, reason: i.discontinuedReason, replacement: v.replacement, version: i.version };
        });
      return HttpResponse.json({ items: all.slice(page * size, page * size + size), page, size, totalItems: all.length, totalPages: Math.ceil(all.length / size) });
    }),
  ),
  http.put(
    `${API}/items/:id/discontinuation`,
    withAuth(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("catalog.item.discontinue")) return denied();
      const items = mockItems();
      const item = items.find((i) => i.id === params.id);
      if (!item) return problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (discontinuedConflict() || ifMatchOf(request) !== item.version) return conflict();
      const b = await body(request);
      const at = str(b.discontinuedAt);
      const reason = str(b.reason);
      if (!at || !/^\d{4}-\d{2}-\d{2}$/.test(at) || Number.isNaN(Date.parse(at))) return discontinueFieldProblem("discontinuedAt", "Choose the date it was discontinued.");
      if (!reason || reason.length < 3 || reason.length > 200) return discontinueFieldProblem("reason", "Give a reason of 3 to 200 characters.");
      if (at > localToday()) return problem(422, "CATALOG_ITEM_DISCONTINUE_DATE_FUTURE", "The discontinued date can't be in the future.");
      if (!item.active) return problem(422, "CATALOG_ITEM_DISCONTINUE_INACTIVE", "An inactive medicine can't be discontinued. Make it active first.");
      const replacementId = str(b.replacementItemId);
      if (replacementId) {
        const r = items.find((i) => i.id === replacementId);
        if (!r) return problem(422, "CATALOG_ITEM_REPLACEMENT_INVALID", "The replacement must be one of your medicines.");
        if (r.id === item.id) return problem(422, "CATALOG_ITEM_REPLACEMENT_INVALID", "A medicine can't replace itself.");
        if (!r.active) return problem(422, "CATALOG_ITEM_REPLACEMENT_INVALID", "The replacement must be an active medicine.");
        if (r.discontinuedAt) return problem(422, "CATALOG_ITEM_REPLACEMENT_INVALID", "The replacement is itself discontinued. Choose another medicine.");
      }
      // Saving what is already there keeps the version (like the API).
      const same = item.discontinuedAt === at && item.discontinuedReason === reason && item.replacementItemId === replacementId;
      if (!same) Object.assign(item, { discontinuedAt: at, discontinuedReason: reason, replacementItemId: replacementId, updatedAt: new Date().toISOString(), version: item.version + 1 });
      return HttpResponse.json(itemView(item), { headers: { ETag: `"${item.version}"` } });
    }),
  ),
  http.post(
    `${API}/items/:id/resume`,
    withAuth(({ user, params, request }) => {
      if (!permissionsOf(user).includes("catalog.item.discontinue")) return denied();
      const item = mockItems().find((i) => i.id === params.id);
      if (!item) return problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (discontinuedConflict() || ifMatchOf(request) !== item.version) return conflict();
      if (item.discontinuedAt) Object.assign(item, { discontinuedAt: undefined, discontinuedReason: undefined, replacementItemId: undefined, updatedAt: new Date().toISOString(), version: item.version + 1 });
      return HttpResponse.json(itemView(item), { headers: { ETag: `"${item.version}"` } });
    }),
  ),
];
const itemHandlers = [
  http.get(
    `${API}/items/options`,
    withAuth(({ user }) =>
      permissionsOf(user).includes("catalog.item.view")
        ? HttpResponse.json({ manufacturers: allMakers().map(({ id, name }) => ({ id, name })), dosageForms: [...new Set(MOCK_ITEMS.map((i) => i[3]))].sort(), schedules: MOCK_SCHEDULES.map(([code, label]) => ({ code, label })) })
        : denied(),
    ),
  ),
  http.get(
    `${API}/items`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("catalog.item.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("CATALOG_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = p.get("status") ?? "ACTIVE";
      const schedule = p.get("schedule");
      const page = Number(p.get("page") ?? 0);
      const size = Number(p.get("size") ?? 50);
      const all = mockItems()
        .filter(
          (i) =>
            (!q || `${i.name} ${i.composition} ${i.code ?? ""}`.toLowerCase().includes(q)) &&
            (!p.get("manufacturerId") || i.manufacturerId === p.get("manufacturerId")) &&
            (!p.get("dosageForm") || i.dosageForm.toLowerCase() === p.get("dosageForm")!.toLowerCase()) &&
            (!schedule || (schedule === "NONE" ? !i.schedule : i.schedule === schedule)) &&
            (status === "ALL" || i.active === (status === "ACTIVE")),
        )
        .sort((a, b) => Number(b.name.toLowerCase().startsWith(q)) - Number(a.name.toLowerCase().startsWith(q)) || a.name.localeCompare(b.name));
      return HttpResponse.json({ items: all.slice(page * size, page * size + size).map(itemView), page, size, totalItems: all.length, totalPages: Math.ceil(all.length / size) });
    }),
  ),
  // Item merge (CAT-11). E2E only: sessionStorage "meno.mock.merge" = "conflict" answers 409 (someone changed a medicine).
  http.post(
    `${API}/items/merge`,
    withAuth(async ({ user, request }) => {
      if (!permissionsOf(user).includes("catalog.item.merge")) return denied();
      const b = await body(request);
      const keepId = str(b.keepId);
      const mergeId = str(b.mergeId);
      if (!keepId || !mergeId || typeof b.keepVersion !== "number" || typeof b.mergeVersion !== "number") return invalid("COMMON_VALIDATION_FAILED", "Choose the two medicines to merge.");
      if (keepId === mergeId) return problem(422, "CATALOG_ITEM_MERGE_SAME", "Pick two different medicines to merge.");
      const items = mockItems();
      const keep = items.find((i) => i.id === keepId);
      const dup = items.find((i) => i.id === mergeId);
      if (!keep || !dup) return problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      if (keep.mergedIntoId || dup.mergedIntoId) return problem(422, "CATALOG_ITEM_MERGE_ALREADY_MERGED", "A medicine that was already merged into another can't be merged again.");
      if (!keep.active || !dup.active) return problem(422, "CATALOG_ITEM_MERGE_INACTIVE", "Both medicines must be active to be merged.");
      if (sessionStorage.getItem("meno.mock.merge") === "conflict" || keep.version !== b.keepVersion || dup.version !== b.mergeVersion) return conflict();
      const norm = (v: string | undefined) => (v ?? "").trim().replace(/\s+/g, " ").toLowerCase();
      const differing = [
        keep.manufacturerId !== dup.manufacturerId && "manufacturer",
        norm(keep.dosageForm) !== norm(dup.dosageForm) && "dosageForm",
        norm(keep.schedule) !== norm(dup.schedule) && "schedule",
      ].filter((f): f is string => Boolean(f));
      if (differing.length) {
        const label = (f: string) => (f === "dosageForm" ? "dosage form" : f);
        return problem(422, "CATALOG_ITEM_MERGE_MISMATCH", `These medicines differ in ${differing.map(label).join(", ")}. Only medicines with the same manufacturer, dosage form and schedule can be merged.`, {
          errors: differing.map((f) => ({ field: f, code: "MERGE_MISMATCH", message: `The two medicines have a different ${label(f)}.` })),
        });
      }
      const now = new Date().toISOString();
      Object.assign(dup, { active: false, mergedIntoId: keep.id, mergedIntoName: keep.name, mergedAt: now, updatedAt: now, version: dup.version + 1 });
      Object.assign(keep, { updatedAt: now, version: keep.version + 1 });
      itemHistory.set(dup.id, [
        { id: `00000000-0000-7000-8000-${String((itemHistory.get(dup.id)?.length ?? 0) + 1).padStart(12, "0")}`, at: now, userName: user.fullName, action: "MERGE", actionLabel: "Merged", summary: `Merged medicine ${dup.name} into ${keep.name}`, before: { active: true }, after: { active: false } },
        ...(itemHistory.get(dup.id) ?? []),
      ]);
      return HttpResponse.json({ item: keep, mergedId: dup.id }, { headers: { ETag: `"${keep.version}"` } });
    }),
  ),
  // Medicine export (CAT-18): the filtered synthetic medicines as a CSV. E2E only: sessionStorage "meno.mock.export" = "too-large"
  // answers 422 CATALOG_EXPORT_TOO_LARGE, "denied" answers 403.
  http.get(
    `${API}/items/export`,
    withAuth(({ user, request }) => {
      const flag = (() => {
        try {
          return sessionStorage.getItem("meno.mock.export");
        } catch {
          return null;
        }
      })();
      if (flag === "denied" || !permissionsOf(user).includes("catalog.item.export")) return denied();
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("CATALOG_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const schedule = p.get("schedule");
      if (schedule && schedule !== "NONE" && !MOCK_SCHEDULES.some(([c]) => c === schedule)) return invalid("CATALOG_SCHEDULE_UNKNOWN", "We don't know this schedule.");
      if (flag === "too-large") return problem(422, "CATALOG_EXPORT_TOO_LARGE", "Too many medicines to export in one file. Narrow the filters and try again.");
      const status = p.get("status") ?? "ACTIVE";
      const rows = mockItems()
        .filter(
          (i) =>
            (!q || `${i.name} ${i.composition} ${i.code ?? ""}`.toLowerCase().includes(q)) &&
            (!p.get("manufacturerId") || i.manufacturerId === p.get("manufacturerId")) &&
            (!p.get("dosageForm") || i.dosageForm.toLowerCase() === p.get("dosageForm")!.toLowerCase()) &&
            (!schedule || (schedule === "NONE" ? !i.schedule : i.schedule === schedule)) &&
            (status === "ALL" || i.active === (status === "ACTIVE")),
        )
        .sort((a, b) => a.name.localeCompare(b.name));
      const cell = (v: string | undefined) => (v === undefined ? "" : /[",\n]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v);
      const lines = [
        ["Medicine name", "Code", "Print name", "Brand", "Generic name", "Composition", "Manufacturer", "Dosage form", "Pack type", "Pack quantity", "Pack label", "Schedule", "Rx required", "HSN code"].join(","),
        ...rows.map((i) =>
          [i.name, i.code, i.printName, i.brand, i.genericName, i.composition, i.manufacturerName, i.dosageForm, i.packType, i.packQuantity, i.packLabel, i.scheduleLabel, i.rxRequired === undefined ? "" : i.rxRequired ? "Yes" : "No", i.hsnCode].map((v) => cell(v ?? undefined)).join(","),
        ),
      ];
      const stamp = new Date().toISOString().slice(0, 10).replaceAll("-", "");
      return new HttpResponse("\uFEFF" + lines.join("\r\n") + "\r\n", { headers: { "Content-Type": "text/csv;charset=UTF-8", "Content-Disposition": `attachment; filename="medicines-${stamp}.csv"` } });
    }),
  ),
  http.get(
    `${API}/items/form-options`,
    withAuth(({ user }) =>
      permissionsOf(user).includes("catalog.item.manage")
        ? HttpResponse.json({ manufacturers: allMakers().map(({ id, name }) => ({ id, name })), dosageForms: [...new Set(mockItems().map((i) => i.dosageForm))].sort(), schedules: MOCK_SCHEDULES.map(([code, label]) => ({ code, label })) })
        : denied(),
    ),
  ),
  http.get(
    `${API}/items/:id`,
    withAuth(({ user, params }) => {
      if (!permissionsOf(user).includes("catalog.item.view")) return denied();
      const item = mockItems().find((i) => i.id === params.id);
      return item ? HttpResponse.json(itemView(item), { headers: { ETag: `"${item.version}"` } }) : problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
    }),
  ),
  http.get(
    `${API}/items/:id/history`,
    withAuth(({ user, params, request }) => {
      if (!permissionsOf(user).includes("catalog.item.view")) return denied();
      if (!mockItems().some((i) => i.id === params.id)) return problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      // E2E only: sessionStorage "meno.mock.itemHistory" = "error" makes the history fail (the error state and Try again).
      try {
        if (sessionStorage.getItem("meno.mock.itemHistory") === "error") return problem(500, "HTTP_500", "Server error.");
      } catch {
        // no sessionStorage: behave normally
      }
      const size = Math.min(100, Math.max(1, Number(new URL(request.url).searchParams.get("size") ?? 20) || 20));
      return HttpResponse.json([...(itemHistory.get(String(params.id)) ?? []), ...syntheticHistory(String(params.id))].slice(0, size));
    }),
  ),
  http.get(
    `${API}/items/:id/substitutes`,
    withAuth(({ user, params }) => {
      if (!permissionsOf(user).includes("catalog.item.view")) return denied();
      const src = mockItems().find((i) => i.id === params.id);
      if (!src) return problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      // E2E only: sessionStorage "meno.mock.substitutes" = "error" makes the lookup fail (the error state and Try again).
      try {
        if (sessionStorage.getItem("meno.mock.substitutes") === "error") return problem(500, "HTTP_500", "Server error.");
      } catch {
        // no sessionStorage: behave normally
      }
      // Mirrors item_composition_key (V202612061800): lower case, brackets as spaces, number and unit joined, salts sorted.
      const key = (c?: string) =>
        (c ?? "")
          .split("+")
          .map((p) => p.toLowerCase().replace(/[()]/g, " ").replace(/\s+/g, " ").trim().replace(/(\d) ([a-zµ%])/g, "$1$2"))
          .filter(Boolean)
          .sort()
          .join("+");
      const source = { id: src.id, name: src.name, composition: src.composition || undefined, dosageForm: src.dosageForm || undefined };
      if (!key(src.composition)) return HttpResponse.json({ item: source, unavailableReason: "NO_COMPOSITION", items: [], truncated: false });
      if (!src.dosageForm?.trim()) return HttpResponse.json({ item: source, unavailableReason: "NO_DOSAGE_FORM", items: [], truncated: false });
      const items = mockItems()
        .filter((i) => i.id !== src.id && i.active && key(i.composition) === key(src.composition) && (i.dosageForm ?? "").toLowerCase() === src.dosageForm.toLowerCase())
        .sort((a, b) => a.name.toLowerCase().localeCompare(b.name.toLowerCase()))
        .map((i) => ({
          id: i.id,
          code: i.code,
          name: i.name,
          brand: i.brand,
          manufacturerName: i.manufacturerName,
          packLabel: i.packLabel,
          schedule: i.schedule,
          scheduleLabel: i.scheduleLabel,
          rxRequired: i.rxRequired,
          scheduleDiffers: (i.schedule ?? null) !== (src.schedule ?? null),
          discontinued: Boolean(i.discontinuedAt),
        }));
      return HttpResponse.json({ item: source, items, truncated: false });
    }),
  ),
  http.put(
    `${API}/items/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("catalog.item.manage")) return denied();
      const items = mockItems();
      const item = items.find((i) => i.id === params.id);
      if (!item) return problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      if (item.mergedIntoId) return problem(409, "CATALOG_ITEM_MERGED", "This medicine was merged into another and can't be changed.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== item.version) return conflict();
      const b = await body(request);
      const name = str(b.name);
      if (!name) return invalid("COMMON_VALIDATION_FAILED", "Enter the medicine name.");
      const code = str(b.code);
      if (code && !itemCodePattern.test(code)) return invalid("COMMON_VALIDATION_FAILED", "Use letters, digits, / _ or - only.");
      if (code && items.some((i) => i.id !== item.id && i.code?.toLowerCase() === code.toLowerCase())) return problem(409, "CATALOG_ITEM_CODE_TAKEN", "Another medicine already has this code.");
      const schedule = str(b.schedule)?.toUpperCase();
      if (schedule && !MOCK_SCHEDULES.some(([c]) => c === schedule)) return invalid("CATALOG_SCHEDULE_UNKNOWN", "Choose a schedule from the list.");
      const makerName = str(b.manufacturerName);
      let maker = makerName ? allMakers().find((m) => m.name.toLowerCase() === makerName.toLowerCase()) : undefined;
      if (makerName && !maker) {
        maker = { id: `00000000-0000-7000-8000-${String(0xb000 + mockCompanies.length).padStart(12, "0")}`, name: makerName, manufacturer: true, marketer: false, active: true, updatedAt: new Date().toISOString(), version: 0 };
        mockCompanies.push(maker);
      }
      const before: Record<string, unknown> = { name: item.name, schedule: item.schedule, rxRequired: item.rxRequired, manufacturer: item.manufacturerName, hsnCode: item.hsnCode, active: item.active };
      Object.assign(item, {
        code,
        name,
        printName: str(b.printName),
        brand: str(b.brand),
        genericName: str(b.genericName),
        composition: str(b.composition),
        manufacturerId: maker?.id,
        manufacturerName: maker?.name,
        dosageForm: str(b.dosageForm),
        packType: str(b.packType),
        packQuantity: str(b.packQuantity),
        packLabel: str(b.packLabel),
        schedule,
        scheduleLabel: MOCK_SCHEDULES.find(([c]) => c === schedule)?.[1],
        rxRequired: typeof b.rxRequired === "boolean" ? b.rxRequired : undefined,
        hsnCode: str(b.hsnCode),
        active: b.active !== false,
        updatedAt: new Date().toISOString(),
        version: item.version + 1,
      });
      const after: Record<string, unknown> = { name: item.name, schedule: item.schedule, rxRequired: item.rxRequired, manufacturer: item.manufacturerName, hsnCode: item.hsnCode, active: item.active };
      const changed = Object.keys(after).filter((k) => before[k] !== after[k]);
      if (changed.length) {
        const entry: MockHistory = {
          id: `00000000-0000-7000-8000-${String((itemHistory.get(item.id)?.length ?? 0) + 1).padStart(12, "0")}`,
          at: new Date().toISOString(),
          userName: user.fullName,
          action: "UPDATE",
          actionLabel: "Changed",
          summary: `Changed medicine ${item.name}`,
          before: Object.fromEntries(changed.map((k) => [k, before[k] ?? null])),
          after: Object.fromEntries(changed.map((k) => [k, after[k] ?? null])),
        };
        itemHistory.set(item.id, [entry, ...(itemHistory.get(item.id) ?? [])]);
      }
      return HttpResponse.json(item, { headers: { ETag: `"${item.version}"` } });
    }),
  ),
];

// ---- Add medicine and barcodes (CAT-01 to CAT-04, CAT-14, CAT-25), in memory for the dev session.
// Registered before itemHandlers: /items/add-options and /items/hsn-tax must not match GET /items/:id.
const MOCK_DEPARTMENTS: [string, string][] = [["PHARMA", "Pharma"], ["OTC", "OTC"], ["SURGICAL", "Surgical"], ["FMCG", "FMCG"], ["COSMETICS", "Cosmetics"], ["AYURVEDA", "Ayurveda"], ["VETERINARY", "Veterinary"]];
const MOCK_NATURES: [string, string][] = [["GOODS", "Finished goods"], ["CONSUMABLE", "Consumable"], ["SERVICE", "Service"], ["ASSET", "Asset"]];
const MOCK_BARCODE_KINDS: [string, string][] = [["EAN13", "EAN-13"], ["EAN8", "EAN-8"], ["UPCA", "UPC-A"], ["GTIN14", "GTIN-14"], ["INTERNAL", "Own label"], ["OTHER", "Other"]];
const MOCK_MAX_BARCODES = 20;
type MockItemExtras = { department?: string; nature?: string; categoryId?: string; therapeuticClassId?: string; storageConditionId?: string; packUnitId?: string; looseUnitId?: string; taxRateId?: string; taxInclusive: boolean; shelfLifeMonths?: number; warrantyMonths?: number; barcodeEnabled: boolean; batchEnabled: boolean; remarks?: string; defaults?: { purchaseDiscountPct?: string; saleDiscountPct?: string; maxDiscountPct?: string; minMarkupPct?: string; maxMarkupPct?: string; commissionPct?: string; leadTimeDays?: number; preferredSupplierIds?: string[]; defaultInWarehouseId?: string; defaultOutWarehouseId?: string } };
type MockBarcode = { id: string; itemId: string; code: string; kind: string; createdAt: string };
const itemExtras = new Map<string, MockItemExtras>();
const mockBarcodes: MockBarcode[] = [{ id: "00000000-0000-7000-8000-00000000ba01", itemId: "00000000-0000-7000-8000-000000000001", code: "8901234567890", kind: "EAN13", createdAt: "2026-11-20T09:00:00.000Z" }];
let barcodeCounter = 0;
/** GS1 check digit: weights 3,1,3,1 from the right of the digits before the check digit. */
const gs1Ok = (digits: string) => {
  const body = digits.slice(0, -1);
  const sum = [...body].reverse().reduce((s, d, i) => s + Number(d) * (i % 2 === 0 ? 3 : 1), 0);
  return (10 - (sum % 10)) % 10 === Number(digits.slice(-1));
};
const gs1Digit = (body: string) => String((10 - ([...body].reverse().reduce((s, d, i) => s + Number(d) * (i % 2 === 0 ? 3 : 1), 0) % 10)) % 10);
/** The kind of a typed code, or a problem message when it can't be a barcode. */
function mockBarcodeKind(code: string): { kind: string } | { error: string } {
  if (/^[0-9]+$/.test(code) && [8, 12, 13, 14].includes(code.length)) {
    if (!gs1Ok(code)) return { error: "The check digit of this barcode is wrong. Scan it again or check the last digit." };
    return { kind: code.length === 8 ? "EAN8" : code.length === 12 ? "UPCA" : code.length === 14 ? "GTIN14" : code.startsWith("2") ? "INTERNAL" : "EAN13" };
  }
  if (!/^[A-Za-z0-9._/-]{3,48}$/.test(code)) return { error: "Use 3 to 48 letters, digits or . _ / - only." };
  return { kind: "OTHER" };
}
const kindLabelOf = (kind: string) => MOCK_BARCODE_KINDS.find(([k]) => k === kind)?.[1] ?? kind;
const barcodeView = (b: MockBarcode) => {
  const item = mockItems().find((i) => i.id === b.itemId);
  return { id: b.id, code: b.code, kind: b.kind, kindLabel: kindLabelOf(b.kind), itemId: b.itemId, itemName: item?.name, itemCode: item?.code, itemActive: item?.active ?? false, createdAt: b.createdAt };
};
const barcodeProblem = (message: string) => problem(400, "CATALOG_BARCODE_INVALID", message, { errors: [{ field: "code", message }] });
const hsnGst = (hsn: string | undefined) => {
  const m = hsn ? mockHsnRates.find((h) => h.hsn === hsn && isActiveToday(h)) : undefined;
  const r = m ? mockTaxRates.find((t) => t.id === m.taxRateId) : undefined;
  return m && r ? { hsn, mapped: true, rate: r.rate, cess: r.cess, taxRateId: r.id, validFrom: m.validFrom } : { hsn, mapped: false };
};
const itemProfile = (item: MockItem) => {
  const x = itemExtras.get(item.id);
  const gst = hsnGst(item.hsnCode);
  const own = x?.taxRateId ? mockTaxRates.find((t) => t.id === x.taxRateId) : undefined;
  const group = (id?: string) => (id ? mockGroups.find((g) => g.id === id) : undefined);
  const unit = (id?: string) => (id ? mockUnitList.find((u) => u.id === id) : undefined);
  const named = (g?: { id: string; name: string }) => (g ? { id: g.id, name: g.name } : undefined);
  return {
    itemId: item.id,
    department: x?.department,
    departmentLabel: MOCK_DEPARTMENTS.find(([c]) => c === x?.department)?.[1],
    nature: x?.nature,
    natureLabel: MOCK_NATURES.find(([c]) => c === x?.nature)?.[1],
    category: named(group(x?.categoryId)),
    therapeuticClass: named(group(x?.therapeuticClassId)),
    storageCondition: named(x?.storageConditionId ? mockStorage.find((s) => s.id === x.storageConditionId) : undefined),
    packUnit: unit(x?.packUnitId) && { id: x?.packUnitId, code: unit(x?.packUnitId)?.code, name: unit(x?.packUnitId)?.name },
    looseUnit: unit(x?.looseUnitId) && { id: x?.looseUnitId, code: unit(x?.looseUnitId)?.code, name: unit(x?.looseUnitId)?.name },
    hsnCode: item.hsnCode,
    gst: gst.mapped ? { source: "HSN", rate: gst.rate, cess: gst.cess, taxRateId: gst.taxRateId, taxInclusive: x?.taxInclusive ?? false } : own ? { source: "ITEM", rate: own.rate, cess: own.cess, taxRateId: own.id, taxInclusive: x?.taxInclusive ?? false } : { source: "NONE", taxInclusive: x?.taxInclusive ?? false },
    shelfLifeMonths: x?.shelfLifeMonths,
    warrantyMonths: x?.warrantyMonths,
    barcodeEnabled: x?.barcodeEnabled ?? true,
    batchEnabled: x?.batchEnabled ?? true,
    remarks: x?.remarks,
    barcodes: mockBarcodes.filter((b) => b.itemId === item.id).map(barcodeView),
    maxBarcodes: MOCK_MAX_BARCODES,
    defaults: x?.defaults && {
      ...x.defaults,
      preferredSuppliers: (x.defaults.preferredSupplierIds ?? []).map((id) => ({ id, name: "Sample Distributors" })),
      defaultInWarehouse: x.defaults.defaultInWarehouseId ? named(mockWarehouses.find((w) => w.id === x.defaults?.defaultInWarehouseId)) : undefined,
      defaultOutWarehouse: x.defaults.defaultOutWarehouseId ? named(mockWarehouses.find((w) => w.id === x.defaults?.defaultOutWarehouseId)) : undefined,
    },
  };
};
const addItemHandlers = [
  http.get(
    `${API}/items/add-options`,
    withAuth(({ user }) => {
      if (!canManageItems(user)) return denied();
      seedWarehouseDemo();
      const groups = (kind: string) => mockGroups.filter((g) => g.kind === kind && g.active).map((g) => ({ id: g.id, name: g.name, parentId: g.parentId }));
      return HttpResponse.json({
        departments: MOCK_DEPARTMENTS.map(([code, label]) => ({ code, label })),
        natures: MOCK_NATURES.map(([code, label]) => ({ code, label })),
        manufacturers: allMakers().map(({ id, name }) => ({ id, name })),
        dosageForms: [...new Set(mockItems().map((i) => i.dosageForm))].sort(),
        schedules: MOCK_SCHEDULES.map(([code, label]) => ({ code, label })),
        categories: groups("CATEGORY"),
        therapeuticClasses: groups("THERAPEUTIC_CLASS"),
        storageConditions: mockStorage.filter((s) => s.active).map((s) => ({ id: s.id, name: s.name })),
        units: mockUnitList.filter((u) => u.active).map((u) => ({ id: u.id, code: u.code, name: u.name, allowsDecimal: u.allowsDecimal })),
        taxRates: mockTaxRates.filter(isActiveToday).map((t) => ({ id: t.id, rate: t.rate, cess: t.cess, label: `${t.rate}%${Number(t.cess) > 0 ? ` + ${t.cess}% cess` : ""}` })),
        maxBarcodes: MOCK_MAX_BARCODES,
        maxImages: MOCK_MAX_IMAGES,
        maxImageBytes: MOCK_MAX_IMAGE_BYTES,
      });
    }),
  ),
  http.get(
    `${API}/items/hsn-tax`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("catalog.item.view")) return denied();
      const hsn = (new URL(request.url).searchParams.get("hsn") ?? "").trim();
      if (!/^[0-9]{4}([0-9]{2}){0,2}$/.test(hsn)) return invalid("CATALOG_ITEM_HSN_INVALID", "Enter a 4, 6 or 8 digit HSN code.");
      return HttpResponse.json(hsnGst(hsn));
    }),
  ),
  http.post(
    `${API}/items`,
    withAuth(async ({ user, request }) => {
      if (!canManageItems(user)) return denied();
      seedWarehouseDemo();
      const b = await body(request);
      const items = mockItems();
      const name = str(b.name);
      if (!name) return invalid("COMMON_VALIDATION_FAILED", "Enter the medicine name.");
      const code = str(b.code);
      if (code && !itemCodePattern.test(code)) return invalid("COMMON_VALIDATION_FAILED", "Use letters, digits, / _ or - only.");
      if (code && items.some((i) => i.code?.toLowerCase() === code.toLowerCase())) return problem(409, "CATALOG_ITEM_CODE_TAKEN", "Another medicine already has this code.");
      const schedule = str(b.schedule)?.toUpperCase();
      if (schedule && !MOCK_SCHEDULES.some(([c]) => c === schedule)) return invalid("CATALOG_SCHEDULE_UNKNOWN", "Choose a schedule from the list.");
      const department = str(b.department);
      if (department && !MOCK_DEPARTMENTS.some(([c]) => c === department)) return invalid("CATALOG_DEPARTMENT_UNKNOWN", "Choose a department from the list.");
      const nature = str(b.nature);
      if (nature && !MOCK_NATURES.some(([c]) => c === nature)) return invalid("CATALOG_NATURE_UNKNOWN", "Choose a nature from the list.");
      const batchEnabled = b.batchEnabled !== false;
      if (department === "PHARMA" && !batchEnabled) return problem(422, "CATALOG_ITEM_BATCH_REQUIRED", "A pharma medicine is always tracked by batch.");
      const packUnitId = str(b.packUnitId);
      const looseUnitId = str(b.looseUnitId);
      if (looseUnitId && !packUnitId) return problem(422, "CATALOG_ITEM_UNIT_PACK_REQUIRED", "Choose the pack unit before the loose unit.");
      if (looseUnitId && looseUnitId === packUnitId) return problem(422, "CATALOG_ITEM_UNIT_SAME", "The loose unit must be different from the pack unit.");
      const hsnCode = str(b.hsnCode);
      const taxRateId = str(b.taxRateId);
      if (taxRateId) {
        if (!mockTaxRates.some((t) => t.id === taxRateId)) return problem(404, "TAX_RATE_NOT_FOUND", "Choose one of your tax rates.");
        if (hsnGst(hsnCode).mapped) return problem(422, "CATALOG_ITEM_TAX_FROM_HSN", "This HSN already carries a GST rate, so the rate can't be chosen here.");
        if (!department || department === "PHARMA") return problem(422, "CATALOG_ITEM_OWN_GST_NOT_ALLOWED", "Only a non-pharma item can have its own GST rate.");
      }
      const packQuantity = str(b.packQuantity);
      const packType = str(b.packType);
      if (items.some((i) => i.name.toLowerCase() === name.toLowerCase() && (i.packQuantity ?? "") === (packQuantity ?? "") && (i.packType ?? "").toLowerCase() === (packType ?? "").toLowerCase())) return problem(409, "CATALOG_ITEM_DUPLICATE", "A medicine with this name and pack already exists.");
      const codes = Array.isArray(b.barcodes) ? b.barcodes.map((c) => String(c).trim()).filter(Boolean) : [];
      const kinds: string[] = [];
      for (const c of codes) {
        const k = mockBarcodeKind(c);
        if ("error" in k) return barcodeProblem(k.error);
        kinds.push(k.kind);
      }
      if (new Set(codes.map((c) => c.toLowerCase())).size !== codes.length) return problem(409, "CATALOG_DUPLICATE_BARCODE", "The same barcode is listed twice.");
      const taken = codes.find((c) => mockBarcodes.some((x) => x.code.toLowerCase() === c.toLowerCase()));
      if (taken) return problem(409, "CATALOG_DUPLICATE_BARCODE", `The barcode ${taken} is already on another medicine.`);
      if (codes.length + (b.generateBarcode ? 1 : 0) > MOCK_MAX_BARCODES) return problem(422, "CATALOG_BARCODE_LIMIT", `A medicine can have at most ${MOCK_MAX_BARCODES} barcodes.`);
      const makerName = str(b.manufacturerName);
      let maker = makerName ? allMakers().find((m) => m.name.toLowerCase() === makerName.toLowerCase()) : undefined;
      if (makerName && !maker) {
        maker = { id: `00000000-0000-7000-8000-${String(0xb000 + mockCompanies.length).padStart(12, "0")}`, name: makerName, manufacturer: true, marketer: false, active: true, updatedAt: new Date().toISOString(), version: 0 };
        mockCompanies.push(maker);
      }
      const item: MockItem = {
        id: newId(),
        code,
        name,
        composition: str(b.composition) ?? "",
        manufacturerId: maker?.id ?? "",
        manufacturerName: maker?.name ?? "",
        dosageForm: str(b.dosageForm) ?? "",
        packType: packType ?? "",
        packQuantity: packQuantity ?? "",
        packLabel: str(b.packLabel) ?? "",
        schedule,
        scheduleLabel: MOCK_SCHEDULES.find(([c]) => c === schedule)?.[1],
        rxRequired: typeof b.rxRequired === "boolean" ? b.rxRequired : undefined,
        source: "MANUAL",
        active: b.active !== false,
        updatedAt: new Date().toISOString(),
        printName: str(b.printName),
        brand: str(b.brand),
        genericName: str(b.genericName),
        hsnCode,
        discontinuedAt: undefined,
        discontinuedReason: undefined,
        replacementItemId: undefined,
        mergedIntoId: undefined,
        mergedIntoName: undefined,
        mergedAt: undefined,
        version: 0,
      } as MockItem;
      const wanted = [(b.defaults as Json | undefined)?.defaultInWarehouseId, (b.defaults as Json | undefined)?.defaultOutWarehouseId].filter((id): id is string => typeof id === "string");
      if (wanted.some((id) => !mockWarehouses.some((w) => w.id === id && w.active))) return problem(400, "CATALOG_DEFAULT_WAREHOUSE_INVALID", "Choose one of your active warehouses.");
      items.push(item);
      itemExtras.set(item.id, {
        department,
        nature,
        categoryId: str(b.categoryId),
        therapeuticClassId: str(b.therapeuticClassId),
        storageConditionId: str(b.storageConditionId),
        packUnitId,
        looseUnitId,
        taxRateId,
        taxInclusive: b.taxInclusive === true,
        shelfLifeMonths: typeof b.shelfLifeMonths === "number" ? b.shelfLifeMonths : undefined,
        warrantyMonths: typeof b.warrantyMonths === "number" ? b.warrantyMonths : undefined,
        barcodeEnabled: b.barcodeEnabled !== false,
        batchEnabled,
        remarks: str(b.remarks),
        defaults: b.defaults as MockItemExtras["defaults"],
      });
      codes.forEach((c, i) => mockBarcodes.push({ id: newId(), itemId: item.id, code: c, kind: kinds[i] ?? "OTHER", createdAt: new Date().toISOString() }));
      if (b.generateBarcode) {
        barcodeCounter += 1;
        const bodyDigits = `2${String(barcodeCounter).padStart(11, "0")}`;
        mockBarcodes.push({ id: newId(), itemId: item.id, code: bodyDigits + gs1Digit(bodyDigits), kind: "INTERNAL", createdAt: new Date().toISOString() });
      }
      return HttpResponse.json({ item: itemView(item), profile: itemProfile(item) }, { status: 201, headers: { ETag: `"${item.version}"`, Location: `/api/v1/items/${item.id}` } });
    }),
  ),
  http.get(
    `${API}/items/:id/profile`,
    withAuth(({ user, params }) => {
      if (!permissionsOf(user).includes("catalog.item.view")) return denied();
      const item = mockItems().find((i) => i.id === params.id);
      return item ? HttpResponse.json(itemProfile(item)) : problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
    }),
  ),
  http.get(
    `${API}/items/:id/barcodes`,
    withAuth(({ user, params }) => {
      if (!permissionsOf(user).includes("catalog.item.view")) return denied();
      const item = mockItems().find((i) => i.id === params.id);
      if (!item) return problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      return HttpResponse.json({ itemId: item.id, itemName: item.name, items: mockBarcodes.filter((b) => b.itemId === item.id).map(barcodeView), max: MOCK_MAX_BARCODES });
    }),
  ),
  http.post(
    `${API}/items/:id/barcodes/generate`,
    withAuth(({ user, params }) => {
      if (!canManageItems(user)) return denied();
      const item = mockItems().find((i) => i.id === params.id);
      if (!item) return problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      if (mockBarcodes.filter((b) => b.itemId === item.id).length >= MOCK_MAX_BARCODES) return problem(422, "CATALOG_BARCODE_LIMIT", `A medicine can have at most ${MOCK_MAX_BARCODES} barcodes.`);
      barcodeCounter += 1;
      const bodyDigits = `2${String(barcodeCounter).padStart(11, "0")}`;
      const row: MockBarcode = { id: newId(), itemId: item.id, code: bodyDigits + gs1Digit(bodyDigits), kind: "INTERNAL", createdAt: new Date().toISOString() };
      mockBarcodes.push(row);
      return HttpResponse.json(barcodeView(row), { status: 201 });
    }),
  ),
  http.post(
    `${API}/items/:id/barcodes`,
    withAuth(async ({ user, params, request }) => {
      if (!canManageItems(user)) return denied();
      const item = mockItems().find((i) => i.id === params.id);
      if (!item) return problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      const code = str((await body(request)).code);
      if (!code) return barcodeProblem("Enter the barcode.");
      const k = mockBarcodeKind(code);
      if ("error" in k) return barcodeProblem(k.error);
      const other = mockBarcodes.find((b) => b.code.toLowerCase() === code.toLowerCase());
      if (other) return problem(409, "CATALOG_DUPLICATE_BARCODE", other.itemId === item.id ? "This medicine already has this barcode." : "This barcode is already on another medicine.");
      if (mockBarcodes.filter((b) => b.itemId === item.id).length >= MOCK_MAX_BARCODES) return problem(422, "CATALOG_BARCODE_LIMIT", `A medicine can have at most ${MOCK_MAX_BARCODES} barcodes.`);
      const row: MockBarcode = { id: newId(), itemId: item.id, code, kind: k.kind, createdAt: new Date().toISOString() };
      mockBarcodes.push(row);
      return HttpResponse.json(barcodeView(row), { status: 201 });
    }),
  ),
  http.delete(
    `${API}/items/:id/barcodes/:barcodeId`,
    withAuth(({ user, params }) => {
      if (!canManageItems(user)) return denied();
      const at = mockBarcodes.findIndex((b) => b.id === params.barcodeId && b.itemId === params.id);
      if (at < 0) return problem(404, "CATALOG_BARCODE_NOT_FOUND", "This barcode doesn't exist.");
      mockBarcodes.splice(at, 1);
      return new HttpResponse(null, { status: 204 });
    }),
  ),
  // Label print options (INV-15): the same lists as meno.catalog.labels.* in application.yml. "meno.mock.labels" = "error" makes it answer 500.
  http.get(
    `${API}/barcodes/label-options`,
    withAuth(({ user }) => {
      if (!permissionsOf(user).includes("catalog.barcode.print")) return denied();
      if (mockSwitch("meno.mock.labels", "error")) return problem(500, "HTTP_500", "Server error.");
      return HttpResponse.json({
        sizes: [
          { code: "SMALL_38X25", label: "38 x 25 mm (small)", widthMm: "38", heightMm: "25" },
          { code: "STANDARD_50X25", label: "50 x 25 mm (standard)", widthMm: "50", heightMm: "25" },
          { code: "LARGE_50X30", label: "50 x 30 mm (large)", widthMm: "50", heightMm: "30" },
        ],
        fields: [
          { code: "NAME", label: "Medicine name", defaultOn: true },
          { code: "PACK", label: "Pack", defaultOn: true },
          { code: "BATCH", label: "Batch no", defaultOn: true },
          { code: "EXPIRY", label: "Expiry", defaultOn: true },
          { code: "MRP", label: "MRP", defaultOn: true },
          { code: "BARCODE_TEXT", label: "Barcode number", defaultOn: true },
        ],
        maxPerJob: 200,
      });
    }),
  ),
  http.get(`${API}/barcodes/kinds`, withAuth(({ user }) => (permissionsOf(user).includes("catalog.item.view") ? HttpResponse.json(MOCK_BARCODE_KINDS.map(([code, label]) => ({ code, label }))) : denied()))),
  http.get(
    `${API}/barcodes/lookup`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("catalog.item.view")) return denied();
      const code = (new URL(request.url).searchParams.get("code") ?? "").trim().toLowerCase();
      const row = mockBarcodes.find((b) => b.code.toLowerCase() === code);
      return row ? HttpResponse.json(barcodeView(row)) : problem(404, "CATALOG_BARCODE_NOT_FOUND", "No medicine has this barcode.");
    }),
  ),
  http.get(
    `${API}/barcodes`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("catalog.item.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("CATALOG_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const kind = p.get("kind");
      const page = Number(p.get("page") ?? 0);
      const size = Math.min(100, Number(p.get("size") ?? 25));
      const all = mockBarcodes
        .map(barcodeView)
        .filter((b) => (!kind || b.kind === kind) && (!q || `${b.code} ${b.itemName} ${b.itemCode ?? ""}`.toLowerCase().includes(q)))
        .sort((a, b) => (a.itemName ?? "").localeCompare(b.itemName ?? "") || a.code.localeCompare(b.code));
      return HttpResponse.json({ items: all.slice(page * size, page * size + size), page, size, totalItems: all.length, totalPages: Math.ceil(all.length / size) });
    }),
  ),
];

// ---- categories, therapeutic classes and storage conditions (CAT-06), in memory for the dev session
type MockGroup = { id: string; kind: string; parentId?: string; parentName?: string; name: string; active: boolean; maxDiscountPct?: string; updatedAt: string; version: number };
type MockStorage = { id: string; name: string; minTempC?: number; maxTempC?: number; coldChain: boolean; active: boolean; updatedAt: string; version: number };
const mockGroups: MockGroup[] = [];
const mockStorage: MockStorage[] = [];
const canManageItems = (u: MockUser) => permissionsOf(u).includes("catalog.item.manage");
const orderedGroups = () => {
  const top = mockGroups.filter((g) => !g.parentId).sort((a, b) => a.kind.localeCompare(b.kind) || a.name.localeCompare(b.name));
  return top.flatMap((g) => [g, ...mockGroups.filter((c) => c.parentId === g.id).sort((a, b) => a.name.localeCompare(b.name))]);
};
const groupNameTaken = (kind: string, parentId: string | undefined, name: string, exceptId?: string) =>
  mockGroups.some((g) => g.id !== exceptId && g.kind === kind && g.parentId === parentId && g.name.toLowerCase() === name.toLowerCase());
const categoryHandlers = [
  http.get(
    `${API}/item-categories`,
    withAuth(({ user, request }) => {
      if (!canManageItems(user)) return denied();
      const p = new URL(request.url).searchParams;
      const kind = p.get("kind");
      if (kind && kind !== "CATEGORY" && kind !== "THERAPEUTIC_CLASS") return invalid("CATALOG_CATEGORY_KIND_UNKNOWN", "Choose category or therapeutic class.");
      const active = p.get("active");
      return HttpResponse.json(orderedGroups().filter((g) => (!kind || g.kind === kind) && (active == null || g.active === (active === "true"))));
    }),
  ),
  http.post(
    `${API}/item-categories`,
    withAuth(async ({ user, request }) => {
      if (!canManageItems(user)) return denied();
      const b = await body(request);
      const kind = String(b.kind ?? "");
      const name = str(b.name);
      const maxRaw = str(b.maxDiscountPct);
      if (kind !== "CATEGORY" && kind !== "THERAPEUTIC_CLASS") return invalid("COMMON_VALIDATION_FAILED", "Choose category or therapeutic class.");
      if (!name) return invalid("COMMON_VALIDATION_FAILED", "Enter a name.");
      if (maxRaw && kind !== "CATEGORY") return problem(400, "CATALOG_CATEGORY_DISCOUNT_NOT_ALLOWED", "Discount caps can only be set on medicine categories.");
      if (maxRaw && (!/^\d{1,3}(\.\d{1,2})?$/.test(maxRaw) || Number(maxRaw) > 100)) return problem(400, "CATALOG_CATEGORY_DISCOUNT_INVALID", "Enter a maximum discount from 0 to 100, with up to 2 decimals.", { field: "maxDiscountPct" });
      const parentId = str(b.parentId);
      const parent = parentId ? mockGroups.find((g) => g.id === parentId) : undefined;
      if (parentId && !parent) return problem(404, "CATALOG_CATEGORY_NOT_FOUND", "This group doesn't exist.");
      if (parent && (parent.kind !== kind || parent.parentId || !parent.active)) return invalid("CATALOG_CATEGORY_PARENT_INVALID", "Pick an active top-level group of the same kind as the parent.");
      if (groupNameTaken(kind, parentId, name)) return problem(409, "CATALOG_CATEGORY_NAME_TAKEN", "This name is already used here.");
      const group: MockGroup = { id: newId(), kind, parentId, parentName: parent?.name, name, active: true, maxDiscountPct: maxRaw ? Number(maxRaw).toFixed(2) : undefined, updatedAt: new Date().toISOString(), version: 0 };
      mockGroups.push(group);
      return HttpResponse.json(group, { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/item-categories/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canManageItems(user)) return denied();
      const group = mockGroups.find((g) => g.id === params.id);
      if (!group) return problem(404, "CATALOG_CATEGORY_NOT_FOUND", "This group doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== group.version) return conflict();
      const b = await body(request);
      const name = str(b.name);
      const maxRaw = str(b.maxDiscountPct);
      if (!name) return invalid("COMMON_VALIDATION_FAILED", "Enter a name.");
      if (maxRaw && group.kind !== "CATEGORY") return problem(400, "CATALOG_CATEGORY_DISCOUNT_NOT_ALLOWED", "Discount caps can only be set on medicine categories.");
      if (maxRaw && (!/^\d{1,3}(\.\d{1,2})?$/.test(maxRaw) || Number(maxRaw) > 100)) return problem(400, "CATALOG_CATEGORY_DISCOUNT_INVALID", "Enter a maximum discount from 0 to 100, with up to 2 decimals.", { field: "maxDiscountPct" });
      const maxDiscountPct = maxRaw ? Number(maxRaw).toFixed(2) : undefined;
      const active = b.active !== false;
      if (name === group.name && active === group.active && maxDiscountPct === group.maxDiscountPct) return HttpResponse.json(group, { headers: { ETag: `"${group.version}"` } });
      if (name !== group.name && groupNameTaken(group.kind, group.parentId, name, group.id)) return problem(409, "CATALOG_CATEGORY_NAME_TAKEN", "This name is already used here.");
      if (!active && !group.parentId && mockGroups.some((g) => g.parentId === group.id && g.active)) return problem(409, "CATALOG_CATEGORY_HAS_ACTIVE_CHILDREN", "Make its sub-groups inactive first.");
      if (active && !group.active && group.parentId && !mockGroups.find((g) => g.id === group.parentId)?.active) return problem(409, "CATALOG_CATEGORY_PARENT_INACTIVE", "Make its parent group active first.");
      Object.assign(group, { name, active, maxDiscountPct, updatedAt: new Date().toISOString(), version: group.version + 1 });
      mockGroups.filter((g) => g.parentId === group.id).forEach((g) => (g.parentName = name));
      return HttpResponse.json(group, { headers: { ETag: `"${group.version}"` } });
    }),
  ),
  http.get(
    `${API}/storage-conditions`,
    withAuth(({ user, request }) => {
      if (!canManageItems(user)) return denied();
      seedWarehouseDemo();
      const active = new URL(request.url).searchParams.get("active");
      return HttpResponse.json([...mockStorage].filter((c) => active == null || c.active === (active === "true")).sort((a, b) => a.name.localeCompare(b.name)));
    }),
  ),
  http.post(
    `${API}/storage-conditions`,
    withAuth(async ({ user, request }) => {
      if (!canManageItems(user)) return denied();
      const b = await body(request);
      const checked = checkStorage(b, undefined);
      if (checked instanceof Response) return checked;
      const row: MockStorage = { id: newId(), ...checked, updatedAt: new Date().toISOString(), version: 0 };
      mockStorage.push(row);
      return HttpResponse.json(row, { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/storage-conditions/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canManageItems(user)) return denied();
      const row = mockStorage.find((c) => c.id === params.id);
      if (!row) return problem(404, "CATALOG_STORAGE_NOT_FOUND", "This storage condition doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== row.version) return conflict();
      const checked = checkStorage(await body(request), row.id);
      if (checked instanceof Response) return checked;
      if (row.active && !checked.active && mockWarehouseDefaults.some((d) => d.inId === row.id || d.outId === row.id)) return problem(409, "TENANCY_WAREHOUSE_IS_BRANCH_DEFAULT", "This is the branch's default warehouse. Choose another default in Warehouse settings first.");
      Object.assign(row, checked, { updatedAt: new Date().toISOString(), version: row.version + 1 });
      return HttpResponse.json(row, { headers: { ETag: `"${row.version}"` } });
    }),
  ),
];

// ---- medicine photos (CAT-13), in memory for the dev session. Limits as in application.yml (meno.catalog.images).
const MOCK_MAX_IMAGES = 5;
const MOCK_MAX_IMAGE_BYTES = 1_048_576;
type MockImage = { id: string; name: string; contentType: string; sizeBytes: number; bytes: ArrayBuffer };
const mockImages = new Map<string, MockImage[]>();
const imageView = (i: MockImage, n: number) => ({ id: i.id, position: n + 1, name: i.name, contentType: i.contentType, sizeBytes: i.sizeBytes });
const imageHandlers = [
  http.get(
    `${API}/items/:itemId/images`,
    withAuth(({ user, params }) => {
      if (!permissionsOf(user).includes("catalog.item.view")) return denied();
      if (!mockItems().some((i) => i.id === params.itemId)) return problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      return HttpResponse.json({ images: (mockImages.get(String(params.itemId)) ?? []).map(imageView), maxPerItem: MOCK_MAX_IMAGES, maxBytes: MOCK_MAX_IMAGE_BYTES });
    }),
  ),
  http.post(
    `${API}/items/:itemId/images`,
    withAuth(async ({ user, params, request }) => {
      if (!canManageItems(user)) return denied();
      if (!mockItems().some((i) => i.id === params.itemId)) return problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      const file = (await request.formData()).get("file");
      if (!(file instanceof File)) return invalid("COMMON_VALIDATION_FAILED", "Choose a photo.");
      const bytes = await file.arrayBuffer();
      const head = new Uint8Array(bytes.slice(0, 4));
      const isPng = head[0] === 0x89 && head[1] === 0x50 && head[2] === 0x4e && head[3] === 0x47;
      const isJpeg = head[0] === 0xff && head[1] === 0xd8 && head[2] === 0xff;
      if (!isPng && !isJpeg) return problem(400, "FILES_TYPE_NOT_ALLOWED", "That file type isn't accepted.");
      if (bytes.byteLength > MOCK_MAX_IMAGE_BYTES) return problem(400, "FILES_TOO_LARGE", "That file is too large.");
      const list = mockImages.get(String(params.itemId)) ?? [];
      if (list.length >= MOCK_MAX_IMAGES) return problem(422, "CATALOG_IMAGE_LIMIT", `A medicine can have up to ${MOCK_MAX_IMAGES} photos. Remove one first.`);
      const image: MockImage = { id: newId(), name: file.name, contentType: isPng ? "image/png" : "image/jpeg", sizeBytes: bytes.byteLength, bytes };
      mockImages.set(String(params.itemId), [...list, image]);
      return HttpResponse.json(imageView(image, list.length), { status: 201 });
    }),
  ),
  http.get(
    `${API}/items/:itemId/images/:imageId/content`,
    withAuth(({ user, params }) => {
      if (!permissionsOf(user).includes("catalog.item.view")) return denied();
      const image = (mockImages.get(String(params.itemId)) ?? []).find((i) => i.id === params.imageId);
      return image ? new HttpResponse(image.bytes, { headers: { "Content-Type": image.contentType } }) : problem(404, "CATALOG_IMAGE_NOT_FOUND", "This photo doesn't exist.");
    }),
  ),
  http.delete(
    `${API}/items/:itemId/images/:imageId`,
    withAuth(({ user, params }) => {
      if (!canManageItems(user)) return denied();
      const list = mockImages.get(String(params.itemId)) ?? [];
      if (!list.some((i) => i.id === params.imageId)) return problem(404, "CATALOG_IMAGE_NOT_FOUND", "This photo doesn't exist.");
      mockImages.set(String(params.itemId), list.filter((i) => i.id !== params.imageId));
      return new HttpResponse(null, { status: 204 });
    }),
  ),
];

// ---- warehouses (MKT-06) and the cold-chain medicines report (INV-14), in memory for the dev session
type MockWarehouse = { id: string; branchId: string; branchName: string; code: string; name: string; coldRoom: boolean; active: boolean; updatedAt: string; version: number };
const mockWarehouses: MockWarehouse[] = [];
let warehouseDemoSeeded = false;
/** e2e: sessionStorage meno.mock.warehouses = "sample" starts with one warehouse and a cold-chain condition (a reload wipes the in-memory mocks). */
function seedWarehouseDemo() {
  if (warehouseDemoSeeded || !mockSwitch("meno.mock.warehouses", "sample")) return;
  warehouseDemoSeeded = true;
  const now = new Date().toISOString();
  mockStorage.push({ id: newId(), name: "Fridge", minTempC: 2, maxTempC: 8, coldChain: true, active: true, updatedAt: now, version: 0 });
  mockWarehouses.push({ id: newId(), branchId: SERIES_BRANCHES[0]!.id, branchName: "Head office", code: "MAIN", name: "Main store", coldRoom: false, active: true, updatedAt: now, version: 0 });
}
const WAREHOUSE_CODE = /^[A-Za-z0-9/_-]{1,30}$/;
function checkWarehouse(b: Json, exceptId: string | undefined, branchId: string | undefined) {
  const code = (str(b.code) ?? "").toUpperCase();
  const name = (str(b.name) ?? "").replace(/\s+/g, " ");
  if (!WAREHOUSE_CODE.test(code)) return invalid("COMMON_VALIDATION_FAILED", "Use letters, digits, hyphen, underscore or slash (up to 30).");
  if (!name || name.length > 100) return invalid("COMMON_VALIDATION_FAILED", "Enter a name.");
  if (mockWarehouses.some((w) => w.id !== exceptId && w.branchId === branchId && w.code === code)) return problem(409, "TENANCY_WAREHOUSE_CODE_TAKEN", "This branch already has a warehouse with this code.");
  if (mockWarehouses.some((w) => w.id !== exceptId && w.branchId === branchId && w.name.toLowerCase() === name.toLowerCase())) return problem(409, "TENANCY_WAREHOUSE_NAME_TAKEN", "This branch already has a warehouse with this name.");
  return { code, name, coldRoom: b.coldRoom === true, active: b.active !== false };
}
/** A branch's default receiving / issuing warehouse (MKT-06 settings); version 0 until a row exists. */
type MockWarehouseDefault = { branchId: string; inId?: string; outId?: string; updatedAt: string; version: number; saved: boolean };
const mockWarehouseDefaults: MockWarehouseDefault[] = [];
const settingFor = (branchId: string) => {
  let d = mockWarehouseDefaults.find((x) => x.branchId === branchId);
  if (!d) mockWarehouseDefaults.push((d = { branchId, updatedAt: new Date().toISOString(), version: 0, saved: false }));
  return d;
};
const settingView = (b: { id: string; name: string; code: string }) => {
  const d = settingFor(b.id);
  return { branchId: b.id, branchName: b.name, branchCode: b.code, activeWarehouses: mockWarehouses.filter((w) => w.branchId === b.id && w.active).length, defaultInWarehouseId: d.inId, defaultOutWarehouseId: d.outId, updatedAt: d.updatedAt, version: d.version };
};
const warehouseHandlers = [
  http.get(
    `${API}/warehouse-settings`,
    withAuth(({ user }) => {
      if (!permissionsOf(user).includes("tenancy.warehousesetting.manage")) return denied();
      seedWarehouseDemo();
      return HttpResponse.json(mockBranches.map(settingView));
    }),
  ),
  http.put(
    `${API}/warehouse-settings/:branchId`,
    withAuth(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("tenancy.warehousesetting.manage")) return denied();
      const branch = mockBranches.find((x) => x.id === params.branchId);
      if (!branch) return problem(404, "TENANCY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      const d = settingFor(branch.id);
      if (ifMatchOf(request) !== d.version) return conflict();
      const b = await body(request);
      const inId = str(b.defaultInWarehouseId);
      const outId = str(b.defaultOutWarehouseId);
      const usable = (id?: string) => !id || mockWarehouses.some((w) => w.id === id && w.branchId === branch.id && w.active);
      if (!usable(inId) || !usable(outId)) return problem(400, "TENANCY_DEFAULT_WAREHOUSE_INVALID", "Choose an active warehouse of this branch.");
      if (inId !== d.inId || outId !== d.outId) {
        // The first save creates the row at version 0; later saves raise it, as the API does.
        Object.assign(d, { inId, outId, updatedAt: new Date().toISOString(), version: d.saved ? d.version + 1 : 0, saved: true });
      }
      return HttpResponse.json(settingView(branch), { headers: { ETag: `"${d.version}"` } });
    }),
  ),
  http.get(
    `${API}/warehouses`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("tenancy.warehouse.view")) return denied();
      seedWarehouseDemo();
      const p = new URL(request.url).searchParams;
      const active = p.get("active");
      const rows = mockWarehouses
        .filter((w) => (!p.get("branchId") || w.branchId === p.get("branchId")) && (active == null || w.active === (active === "true")))
        .sort((a, b) => a.branchName.localeCompare(b.branchName) || a.name.localeCompare(b.name));
      return HttpResponse.json(rows);
    }),
  ),
  http.post(
    `${API}/warehouses`,
    withAuth(async ({ user, request }) => {
      if (!permissionsOf(user).includes("tenancy.warehouse.manage")) return denied();
      const b = await body(request);
      const branch = mockBranches.find((x) => x.id === b.branchId);
      if (!branch) return problem(404, "TENANCY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
      const checked = checkWarehouse(b, undefined, branch.id);
      if (checked instanceof Response) return checked;
      const row: MockWarehouse = { id: newId(), branchId: branch.id, branchName: branch.name, ...checked, updatedAt: new Date().toISOString(), version: 0 };
      mockWarehouses.push(row);
      return HttpResponse.json(row, { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/warehouses/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("tenancy.warehouse.manage")) return denied();
      const row = mockWarehouses.find((w) => w.id === params.id);
      if (!row) return problem(404, "TENANCY_WAREHOUSE_NOT_FOUND", "This warehouse doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== row.version) return conflict();
      const checked = checkWarehouse(await body(request), row.id, row.branchId);
      if (checked instanceof Response) return checked;
      Object.assign(row, checked, { updatedAt: new Date().toISOString(), version: row.version + 1 });
      return HttpResponse.json(row, { headers: { ETag: `"${row.version}"` } });
    }),
  ),
  http.get(
    `${API}/cold-chain-items`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("catalog.item.view")) return denied();
      seedWarehouseDemo();
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").toLowerCase();
      const includeInactive = p.get("includeInactive") === "true";
      const rows = mockItems()
        .map((i) => ({ i, s: mockStorage.find((c) => c.id === itemExtras.get(i.id)?.storageConditionId) }))
        .filter((r) => r.s?.coldChain && (includeInactive || r.i.active) && (!p.get("storageConditionId") || r.s.id === p.get("storageConditionId")) && (!q || r.i.name.toLowerCase().includes(q) || (r.i.code ?? "").toLowerCase().includes(q)))
        .sort((a, b) => (a.s?.name ?? "").localeCompare(b.s?.name ?? "") || a.i.name.localeCompare(b.i.name))
        .map((r) => ({ id: r.i.id, code: r.i.code, name: r.i.name, manufacturerName: r.i.manufacturerName, dosageForm: r.i.dosageForm, storageConditionId: r.s?.id, storageName: r.s?.name, minTempC: r.s?.minTempC, maxTempC: r.s?.maxTempC, active: r.i.active }));
      const size = Number(p.get("size") ?? 50);
      const page = Number(p.get("page") ?? 0);
      return HttpResponse.json({ items: rows.slice(page * size, page * size + size), page, size, total: rows.length, totalPages: Math.ceil(rows.length / size) });
    }),
  ),
  // ---- stock by location (MKT-06): one demo batch in the head office, split over warehouses by moves
  http.get(
    `${API}/stock/locations`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.stock.view")) return denied();
      seedWarehouseDemo();
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").toLowerCase();
      const lines = locationLines().filter(
        (l) =>
          (!p.get("branchId") || l.branchId === p.get("branchId")) &&
          (!p.get("warehouseId") || l.warehouseId === p.get("warehouseId")) &&
          (p.get("unassigned") !== "true" || !l.warehouseId) &&
          (!q || l.itemName.toLowerCase().includes(q) || l.batchNo.toLowerCase().includes(q)),
      );
      const totals = [...new Set(locationLines().map((l) => l.warehouseId ?? ""))].map((id) => {
        const rows = locationLines().filter((l) => (l.warehouseId ?? "") === id);
        return { warehouseId: id || undefined, warehouseCode: rows[0]?.warehouseCode, warehouseName: rows[0]?.warehouseName, qty: rows.reduce((n, r) => n + Number(r.qty), 0).toFixed(4), batches: rows.length };
      });
      const size = Number(p.get("size") ?? 25);
      const page = Number(p.get("page") ?? 0);
      return HttpResponse.json({ items: lines.slice(page * size, page * size + size), page, size, totalItems: lines.length, totalPages: Math.ceil(lines.length / size), totals });
    }),
  ),
  http.post(
    `${API}/stock/location-moves`,
    withAuth(async ({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.location.manage")) return denied();
      seedWarehouseDemo();
      const b = await body(request);
      const qty = str(b.qty) ?? "";
      if (!/^[0-9]{1,14}(\.[0-9]{1,4})?$/.test(qty) || Number(qty) <= 0) return invalid("COMMON_VALIDATION_FAILED", "Use a number above 0 with up to 4 decimals.");
      const from = str(b.fromWarehouseId) ?? null;
      const to = str(b.toWarehouseId) ?? null;
      if (from === to) return problem(422, "INVENTORY_LOCATION_SAME", "Choose two different locations.");
      if (b.batchId !== DEMO_LOCATION_BATCH.id) return problem(404, "INVENTORY_BATCH_NOT_FOUND", "That batch doesn't exist.");
      const target = to ? mockWarehouses.find((w) => w.id === to) : undefined;
      if (to && !target) return problem(404, "INVENTORY_LOCATION_NOT_FOUND", "That warehouse doesn't exist.");
      if (target && !target.active) return problem(422, "INVENTORY_LOCATION_INACTIVE", `Warehouse ${target.name} is inactive. Choose an active one.`);
      const have = locationQty(from);
      if (Number(qty) > have) return problem(409, "INVENTORY_LOCATION_INSUFFICIENT", `Batch ${DEMO_LOCATION_BATCH.batchNo} has only ${have.toFixed(4)} in that location.`);
      mockLocationDeltas.push({ warehouseId: from, delta: -Number(qty) }, { warehouseId: to, delta: Number(qty) });
      return HttpResponse.json({ id: newId(), branchId: DEMO_LOCATION_BATCH.branchId, batchId: DEMO_LOCATION_BATCH.id, batchNo: DEMO_LOCATION_BATCH.batchNo, fromWarehouseId: from ?? undefined, toWarehouseId: to ?? undefined, qty: Number(qty).toFixed(4), createdAt: new Date().toISOString() }, { status: 201 });
    }),
  ),
];
// One demo batch (10 units, head office) whose stock the moves split over the head office's warehouses. A reload resets it.
const DEMO_LOCATION_BATCH = { id: "00000000-0000-4000-8000-00000000c001", branchId: "00000000-0000-4000-8000-000000000b01", branchName: "Head office", itemName: "Insulin Glargine 100 IU", itemCode: "INS-001", batchNo: "INS-1", qty: 10 };
const mockLocationDeltas: { warehouseId: string | null; delta: number }[] = [];
const locationQty = (warehouseId: string | null) => (warehouseId ? 0 : DEMO_LOCATION_BATCH.qty) + mockLocationDeltas.filter((d) => d.warehouseId === warehouseId).reduce((n, d) => n + d.delta, 0);
function locationLines() {
  const ids: (string | null)[] = [null, ...mockWarehouses.filter((w) => w.branchId === DEMO_LOCATION_BATCH.branchId).map((w) => w.id)];
  return ids
    .map((id) => ({ id, w: mockWarehouses.find((x) => x.id === id), qty: locationQty(id) }))
    .filter((r) => r.qty > 0)
    .map((r) => ({ batchId: DEMO_LOCATION_BATCH.id, batchNo: DEMO_LOCATION_BATCH.batchNo, expiryDate: stockDay(400), itemId: "00000000-0000-4000-8000-00000000c002", itemCode: DEMO_LOCATION_BATCH.itemCode, itemName: DEMO_LOCATION_BATCH.itemName, branchId: DEMO_LOCATION_BATCH.branchId, branchName: DEMO_LOCATION_BATCH.branchName, warehouseId: r.id ?? undefined, warehouseCode: r.w?.code, warehouseName: r.w?.name, coldRoom: r.w?.coldRoom ?? false, qty: r.qty.toFixed(4) }));
}
function checkStorage(b: Json, exceptId: string | undefined) {
  const name = str(b.name);
  if (!name) return invalid("COMMON_VALIDATION_FAILED", "Enter a name.");
  const num = (v: unknown) => (typeof v === "number" ? v : undefined);
  const minTempC = num(b.minTempC);
  const maxTempC = num(b.maxTempC);
  if (minTempC != null && maxTempC != null && minTempC > maxTempC) return invalid("CATALOG_STORAGE_RANGE_INVALID", "The lowest temperature can't be above the highest.");
  if (mockStorage.some((c) => c.id !== exceptId && c.name.toLowerCase() === name.toLowerCase())) return problem(409, "CATALOG_STORAGE_NAME_TAKEN", "A storage condition with this name already exists.");
  return { name, minTempC, maxTempC, coldChain: b.coldChain === true, active: b.active !== false };
}

// ---- generic / salt master and compositions (CAT-15), in memory for the dev session
type MockSalt = { id: string; name: string; active: boolean; updatedAt: string; version: number };
type MockLine = { saltId: string; strength: number; unit: string };
type MockComposition = { id: string; lines: MockLine[]; active: boolean; updatedAt: string; version: number };
const MOCK_UNITS: [string, string][] = [["MG", "mg"], ["MCG", "mcg"], ["G", "g"], ["ML", "ml"], ["IU", "IU"], ["PCT", "%"], ["MG_ML", "mg/ml"]];
const mockSalts: MockSalt[] = [];
const mockCompositions: MockComposition[] = [];
const canViewItems = (u: MockUser) => permissionsOf(u).includes("catalog.item.view");
const tidyName = (v: string) => v.trim().replace(/\s+/g, " ");
const saltName = (id: string) => mockSalts.find((x) => x.id === id)?.name ?? "";
const compositionKey = (lines: MockLine[]) =>
  [...lines].sort((a, b) => a.saltId.localeCompare(b.saltId)).map((l) => `${l.saltId}:${l.strength}:${l.unit}`).join("|");
const compositionView = (c: MockComposition) => {
  const lines = [...c.lines]
    .sort((a, b) => saltName(a.saltId).toLowerCase().localeCompare(saltName(b.saltId).toLowerCase()))
    .map((l) => ({ saltId: l.saltId, saltName: saltName(l.saltId), strength: String(l.strength), unit: l.unit, unitLabel: MOCK_UNITS.find(([u]) => u === l.unit)?.[1] ?? l.unit }));
  return { id: c.id, name: lines.map((l) => `${l.saltName} ${l.strength} ${l.unitLabel}`).join(" + "), lines, active: c.active, updatedAt: c.updatedAt, version: c.version };
};
const pageOf = <T,>(all: T[], p: URLSearchParams) => {
  const page = Number(p.get("page") ?? 0);
  const size = Number(p.get("size") ?? 50);
  return { items: all.slice(page * size, page * size + size), page, size, totalItems: all.length, totalPages: Math.ceil(all.length / size) };
};
const saltHandlers = [
  http.get(`${API}/salts/options`, withAuth(({ user }) => (canViewItems(user) ? HttpResponse.json({ units: MOCK_UNITS.map(([code, label]) => ({ code, label })) }) : denied()))),
  http.get(
    `${API}/salts`,
    withAuth(({ user, request }) => {
      if (!canViewItems(user)) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      const active = p.get("active");
      const all = mockSalts
        .filter((x) => (!q || x.name.toLowerCase().includes(q)) && (active == null || x.active === (active === "true")))
        .sort((a, b) => Number(b.name.toLowerCase().startsWith(q)) - Number(a.name.toLowerCase().startsWith(q)) || a.name.localeCompare(b.name));
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.post(
    `${API}/salts`,
    withAuth(async ({ user, request }) => {
      if (!canManageItems(user)) return denied();
      const name = str((await body(request)).name);
      if (!name) return invalid("COMMON_VALIDATION_FAILED", "Enter the salt name.");
      if (mockSalts.some((x) => x.name.toLowerCase() === tidyName(name).toLowerCase())) return problem(409, "CATALOG_SALT_NAME_TAKEN", "This salt is already in the list.");
      const salt: MockSalt = { id: newId(), name: tidyName(name), active: true, updatedAt: new Date().toISOString(), version: 0 };
      mockSalts.push(salt);
      return HttpResponse.json(salt, { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/salts/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canManageItems(user)) return denied();
      const salt = mockSalts.find((x) => x.id === params.id);
      if (!salt) return problem(404, "CATALOG_SALT_NOT_FOUND", "This salt doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== salt.version) return conflict();
      const b = await body(request);
      const raw = str(b.name);
      if (!raw) return invalid("COMMON_VALIDATION_FAILED", "Enter the salt name.");
      const name = tidyName(raw);
      const active = b.active !== false;
      if (name === salt.name && active === salt.active) return HttpResponse.json(salt, { headers: { ETag: `"${salt.version}"` } });
      if (name !== salt.name && mockSalts.some((x) => x.id !== salt.id && x.name.toLowerCase() === name.toLowerCase())) return problem(409, "CATALOG_SALT_NAME_TAKEN", "This salt is already in the list.");
      if (!active && salt.active && mockCompositions.some((c) => c.active && c.lines.some((l) => l.saltId === salt.id))) return problem(409, "CATALOG_SALT_IN_ACTIVE_COMPOSITION", "An active composition uses this salt. Make that composition inactive first.");
      Object.assign(salt, { name, active, updatedAt: new Date().toISOString(), version: salt.version + 1 });
      return HttpResponse.json(salt, { headers: { ETag: `"${salt.version}"` } });
    }),
  ),
  http.get(
    `${API}/compositions`,
    withAuth(({ user, request }) => {
      if (!canViewItems(user)) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      const active = p.get("active");
      const all = [...mockCompositions]
        .reverse()
        .filter((c) => (!q || c.lines.some((l) => saltName(l.saltId).toLowerCase().includes(q))) && (active == null || c.active === (active === "true")))
        .map(compositionView);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.post(
    `${API}/compositions`,
    withAuth(async ({ user, request }) => {
      if (!canManageItems(user)) return denied();
      const b = await body(request);
      const raw = Array.isArray(b.lines) ? (b.lines as Json[]) : [];
      if (raw.length < 1 || raw.length > 10) return invalid("CATALOG_COMPOSITION_LINES_INVALID", "Add between 1 and 10 salts.");
      const lines: MockLine[] = [];
      for (const l of raw) {
        const saltId = String(l.saltId ?? "");
        const unit = String(l.unit ?? "").toUpperCase();
        const strength = Number(l.strength);
        if (lines.some((x) => x.saltId === saltId)) return invalid("CATALOG_COMPOSITION_DUPLICATE_SALT", "Each salt can appear once. Remove the repeated salt.");
        if (!MOCK_UNITS.some(([u]) => u === unit)) return invalid("CATALOG_COMPOSITION_UNIT_UNKNOWN", "Choose a unit from the list.");
        if (!(strength > 0)) return invalid("CATALOG_COMPOSITION_STRENGTH_INVALID", "Strength must be more than zero.");
        const salt = mockSalts.find((x) => x.id === saltId);
        if (!salt) return problem(404, "CATALOG_SALT_NOT_FOUND", "This salt doesn't exist.");
        if (!salt.active) return invalid("CATALOG_SALT_INACTIVE", `${salt.name} is inactive. Make it active or remove it.`);
        lines.push({ saltId, strength, unit });
      }
      if (mockCompositions.some((c) => compositionKey(c.lines) === compositionKey(lines))) return problem(409, "CATALOG_COMPOSITION_EXISTS", "This composition is already in the list.");
      const row: MockComposition = { id: newId(), lines, active: true, updatedAt: new Date().toISOString(), version: 0 };
      mockCompositions.push(row);
      return HttpResponse.json(compositionView(row), { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/compositions/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canManageItems(user)) return denied();
      const row = mockCompositions.find((c) => c.id === params.id);
      if (!row) return problem(404, "CATALOG_COMPOSITION_NOT_FOUND", "This composition doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== row.version) return conflict();
      const active = (await body(request)).active !== false;
      if (active === row.active) return HttpResponse.json(compositionView(row), { headers: { ETag: `"${row.version}"` } });
      if (active && row.lines.some((l) => !mockSalts.find((x) => x.id === l.saltId)?.active)) return problem(409, "CATALOG_COMPOSITION_SALT_INACTIVE", "One of its salts is inactive. Make that salt active first.");
      Object.assign(row, { active, updatedAt: new Date().toISOString(), version: row.version + 1 });
      return HttpResponse.json(compositionView(row), { headers: { ETag: `"${row.version}"` } });
    }),
  ),
];

// ---- brand master (CAT-16), in memory for the dev session; companies are the manufacturers of the Edit medicine mocks
type MockBrand = { id: string; name: string; manufacturerId?: string; marketerId?: string; active: boolean; updatedAt: string; version: number };
const mockBrands: MockBrand[] = [];
const makerName = (id?: string) => (id ? allMakers().find((m) => m.id === id)?.name : undefined);
const brandView = (b: MockBrand) => ({
  ...b,
  manufacturerName: makerName(b.manufacturerId),
  marketerName: makerName(b.marketerId),
  itemCount: mockItems().filter((i) => (i.brand ?? "").trim().replace(/\s+/g, " ").toLowerCase() === b.name.toLowerCase()).length,
});
const brandNameTaken = (name: string, exceptId?: string) => mockBrands.some((b) => b.id !== exceptId && b.name.toLowerCase() === name.toLowerCase());
/** A company id must be one of the tenant's manufacturers (404 otherwise); a newly chosen one can't be inactive (the mocks have none). */
const unknownCompany = (id?: string) => (id && !makerName(id) ? problem(404, "CATALOG_MANUFACTURER_NOT_FOUND", "This manufacturer doesn't exist.") : null);
const brandHandlers = [
  http.get(`${API}/brands/options`, withAuth(({ user }) => (canManageItems(user) ? HttpResponse.json({ manufacturers: allMakers().map((m) => ({ id: m.id, name: m.name })) }) : denied()))),
  http.get(
    `${API}/brands`,
    withAuth(({ user, request }) => {
      if (!canManageItems(user)) return denied();
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().replace(/\s+/g, " ").toLowerCase();
      const companyId = p.get("companyId");
      const active = p.get("active");
      const all = mockBrands
        .filter((b) => (!q || b.name.toLowerCase().includes(q)) && (!companyId || b.manufacturerId === companyId || b.marketerId === companyId) && (active == null || b.active === (active === "true")))
        .sort((a, b) => Number(b.name.toLowerCase().startsWith(q)) - Number(a.name.toLowerCase().startsWith(q)) || a.name.localeCompare(b.name))
        .map(brandView);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.post(
    `${API}/brands`,
    withAuth(async ({ user, request }) => {
      if (!canManageItems(user)) return denied();
      const b = await body(request);
      const raw = str(b.name);
      if (!raw) return invalid("COMMON_VALIDATION_FAILED", "Enter the brand name.");
      const name = tidyName(raw);
      if (brandNameTaken(name)) return problem(409, "CATALOG_BRAND_NAME_TAKEN", "This brand is already in the list.");
      const manufacturerId = str(b.manufacturerId);
      const marketerId = str(b.marketerId);
      const missing = unknownCompany(manufacturerId) ?? unknownCompany(marketerId);
      if (missing) return missing;
      const brand: MockBrand = { id: newId(), name, manufacturerId, marketerId, active: true, updatedAt: new Date().toISOString(), version: 0 };
      mockBrands.push(brand);
      return HttpResponse.json(brandView(brand), { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/brands/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canManageItems(user)) return denied();
      const brand = mockBrands.find((b) => b.id === params.id);
      if (!brand) return problem(404, "CATALOG_BRAND_NOT_FOUND", "This brand doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== brand.version) return conflict();
      const b = await body(request);
      const raw = str(b.name);
      if (!raw) return invalid("COMMON_VALIDATION_FAILED", "Enter the brand name.");
      const name = tidyName(raw);
      const next = { name, manufacturerId: str(b.manufacturerId), marketerId: str(b.marketerId), active: b.active !== false };
      if (JSON.stringify(next) === JSON.stringify({ name: brand.name, manufacturerId: brand.manufacturerId, marketerId: brand.marketerId, active: brand.active })) return HttpResponse.json(brandView(brand), { headers: { ETag: `"${brand.version}"` } });
      if (name !== brand.name && brandNameTaken(name, brand.id)) return problem(409, "CATALOG_BRAND_NAME_TAKEN", "This brand is already in the list.");
      const missing = unknownCompany(next.manufacturerId) ?? unknownCompany(next.marketerId);
      if (missing) return missing;
      Object.assign(brand, next, { updatedAt: new Date().toISOString(), version: brand.version + 1 });
      return HttpResponse.json(brandView(brand), { headers: { ETag: `"${brand.version}"` } });
    }),
  ),
];

// ---- manufacturer / marketer master (CAT-16) on the same in-memory companies the brand and medicine mocks use
const mockStates = new Set(["27", "29", "32", "33", "36"]);
const GSTIN_FORMAT = /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/;
const BASE36 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
function gstinCheckOk(g: string) {
  let sum = 0;
  for (let i = 0; i < 14; i += 1) {
    const product = BASE36.indexOf(g[i]!) * (i % 2 === 0 ? 1 : 2);
    sum += Math.floor(product / 36) + (product % 36);
  }
  return BASE36[(36 - (sum % 36)) % 36] === g[14];
}
const companyView = (c: MockCompany) => ({
  ...c,
  brandCount: mockBrands.filter((b) => b.manufacturerId === c.id || b.marketerId === c.id).length,
  itemCount: mockItems().filter((i) => i.manufacturerId === c.id).length,
});
/** The values to store, or the Problem answer, following ManufacturerService. */
function checkCompany(b: Json, exceptId?: string) {
  const name = str(b.name)?.replace(/\s+/g, " ");
  if (!name) return invalid("COMMON_VALIDATION_FAILED", "Enter the company name.");
  const manufacturer = b.manufacturer === true;
  const marketer = b.marketer === true;
  if (!manufacturer && !marketer) return invalid("CATALOG_COMPANY_ROLE_REQUIRED", "Choose whether it makes medicines, sells them, or both.");
  if (mockCompanies.some((c) => c.id !== exceptId && c.name.toLowerCase() === name.toLowerCase())) return problem(409, "CATALOG_MANUFACTURER_NAME_TAKEN", "A company with this name already exists.");
  const gstin = str(b.gstin)?.toUpperCase();
  if (gstin) {
    if (!GSTIN_FORMAT.test(gstin)) return invalid("CATALOG_GSTIN_INVALID", "Enter the 15-character GSTIN, for example 33AAJCN0778N1ZZ.");
    if (!gstinCheckOk(gstin)) return invalid("CATALOG_GSTIN_INVALID", "This GSTIN has a typing mistake: the last character doesn't match.");
    if (!mockStates.has(gstin.slice(0, 2))) return invalid("CATALOG_GSTIN_STATE_UNKNOWN", "The first two digits of this GSTIN are not a GST state code.");
    if (mockCompanies.some((c) => c.id !== exceptId && c.gstin === gstin)) return problem(409, "CATALOG_GSTIN_TAKEN", "Another company already has this GSTIN.");
  }
  return { name, manufacturer, marketer, gstin, contactPerson: str(b.contactPerson), phone: str(b.phone), email: str(b.email)?.toLowerCase(), address: str(b.address), active: b.active !== false };
}
const manufacturerHandlers = [
  http.get(
    `${API}/manufacturers`,
    withAuth(({ user, request }) => {
      if (!canManageItems(user)) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      const role = p.get("role");
      const active = p.get("active");
      if (role && role !== "MANUFACTURER" && role !== "MARKETER") return invalid("COMMON_VALIDATION_FAILED", "Choose manufacturer or marketer.");
      const all = [...mockCompanies]
        .filter(
          (c) =>
            (!q || `${c.name} ${c.gstin ?? ""} ${c.contactPerson ?? ""}`.toLowerCase().includes(q)) &&
            (role !== "MANUFACTURER" || c.manufacturer) &&
            (role !== "MARKETER" || c.marketer) &&
            (active == null || c.active === (active === "true")),
        )
        .sort((a, b) => Number(b.name.toLowerCase().startsWith(q)) - Number(a.name.toLowerCase().startsWith(q)) || a.name.localeCompare(b.name))
        .map(companyView);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.post(
    `${API}/manufacturers`,
    withAuth(async ({ user, request }) => {
      if (!canManageItems(user)) return denied();
      const checked = checkCompany(await body(request));
      if (checked instanceof Response) return checked;
      const company: MockCompany = { id: newId(), ...checked, updatedAt: new Date().toISOString(), version: 0 };
      mockCompanies.push(company);
      return HttpResponse.json(companyView(company), { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/manufacturers/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canManageItems(user)) return denied();
      const company = mockCompanies.find((c) => c.id === params.id);
      if (!company) return problem(404, "CATALOG_MANUFACTURER_NOT_FOUND", "This company doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== company.version) return conflict();
      const checked = checkCompany(await body(request), company.id);
      if (checked instanceof Response) return checked;
      const same = (Object.keys(checked) as (keyof typeof checked)[]).every((k) => checked[k] === company[k]);
      if (same) return HttpResponse.json(companyView(company), { headers: { ETag: `"${company.version}"` } });
      if (company.active && !checked.active && mockBrands.some((b) => b.active && (b.manufacturerId === company.id || b.marketerId === company.id))) return problem(409, "CATALOG_MANUFACTURER_HAS_ACTIVE_BRANDS", "Active brands are made or sold by this company. Make those brands inactive first.");
      Object.assign(company, checked, { updatedAt: new Date().toISOString(), version: company.version + 1 });
      return HttpResponse.json(companyView(company), { headers: { ETag: `"${company.version}"` } });
    }),
  ),
];

// ---- drug classification (CAT-03): the platform schedules, nothing confirmed by default (MENO ships no statutory values)
const canManageSchedules = (u: MockUser) => permissionsOf(u).includes("catalog.schedule.manage");
type MockRule = { rxRequired?: boolean; registerRequired?: boolean; retentionYears?: number; source?: string; updatedAt: string; version: number };
const mockRules = new Map<string, MockRule>();
const scheduleView = (code: string, label: string) => {
  const r = mockRules.get(code);
  return { code, label, ...(r ?? { version: 0 }), itemCount: mockItems().filter((i) => i.schedule === code).length };
};
const scheduleHandlers = [
  http.get(
    `${API}/drug-schedules`,
    withAuth(({ user }) => {
      if (!canManageSchedules(user)) return denied();
      return HttpResponse.json({ items: MOCK_SCHEDULES.map(([code, label]) => scheduleView(code, label)), unclassifiedItemCount: mockItems().filter((i) => !i.schedule).length });
    }),
  ),
  http.put(
    `${API}/drug-schedules/:code`,
    withAuth(async ({ user, params, request }) => {
      if (!canManageSchedules(user)) return denied();
      const code = String(params.code).toUpperCase();
      const known = MOCK_SCHEDULES.find(([c]) => c === code);
      if (!known) return problem(404, "CATALOG_SCHEDULE_NOT_FOUND", "This drug schedule doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      const current = mockRules.get(code);
      if (ifMatchOf(request) !== (current?.version ?? 0)) return conflict();
      const b = await body(request);
      const years = typeof b.retentionYears === "number" ? b.retentionYears : undefined;
      if (years != null && (years < 0 || years > 100 || !Number.isInteger(years))) return invalid("COMMON_VALIDATION_FAILED", "Use 0 to 100 years.");
      const next = { rxRequired: typeof b.rxRequired === "boolean" ? b.rxRequired : undefined, registerRequired: typeof b.registerRequired === "boolean" ? b.registerRequired : undefined, retentionYears: years, source: str(b.source) };
      const same = (Object.keys(next) as (keyof typeof next)[]).every((k) => next[k] === current?.[k]);
      if (same) return HttpResponse.json(scheduleView(code, known[1]), { headers: { ETag: `"${current?.version ?? 0}"` } });
      mockRules.set(code, { ...next, updatedAt: new Date().toISOString(), version: (current?.version ?? 0) + 1 });
      return HttpResponse.json(scheduleView(code, known[1]), { headers: { ETag: `"${mockRules.get(code)!.version}"` } });
    }),
  ),
];

// ---- unit master (CAT-17): the pharmacy's own units, none pre-loaded in the real API (these are synthetic examples)
type MockUnit = { id: string; code: string; name: string; allowsDecimal: boolean; active: boolean; updatedAt: string; version: number };
const mockUnitList: MockUnit[] = (
  [
    ["TAB", "Tablet", false],
    ["STRIP", "Strip", false],
    ["BOX", "Box", false],
    ["BTL", "Bottle", false],
    ["ML", "Millilitre", true],
  ] as const
).map(([code, name, allowsDecimal]) => ({ id: newId(), code, name, allowsDecimal, active: true, updatedAt: new Date().toISOString(), version: 0 }));
/** The values to store, or the Problem answer, following UnitService. */
function checkUnit(b: Json, exceptId?: string) {
  const code = str(b.code)?.toUpperCase();
  const name = str(b.name)?.replace(/\s+/g, " ");
  if (!code || !/^[A-Z0-9]{1,10}$/.test(code)) return invalid("COMMON_VALIDATION_FAILED", "Use 1 to 10 letters or digits.");
  if (!name || name.length > 200) return invalid("COMMON_VALIDATION_FAILED", "Enter the unit name.");
  if (mockUnitList.some((u) => u.id !== exceptId && u.code === code)) return problem(409, "CATALOG_UNIT_CODE_TAKEN", "A unit with this code already exists.");
  const squash = (v: string) => v.replace(/\s+/g, "").toLowerCase();
  if (mockUnitList.some((u) => u.id !== exceptId && squash(u.name) === squash(name))) return problem(409, "CATALOG_UNIT_NAME_TAKEN", "A unit with this name already exists.");
  return { code, name, allowsDecimal: b.allowsDecimal === true, active: b.active !== false };
}
// ---- number series (PLT-05, tenancy NumberSeriesService): owner only, reads included. Two synthetic branches and years.
const SERIES_BRANCHES = [
  { id: "00000000-0000-4000-8000-000000000b01", name: "Head office", code: "HO" },
  { id: "00000000-0000-4000-8000-000000000b02", name: "Anna Nagar", code: "AN" },
];
const SERIES_YEARS = [
  { id: "00000000-0000-4000-8000-000000000f01", label: "2026-27", startDate: "2026-04-01", endDate: "2027-03-31", status: "OPEN" },
  { id: "00000000-0000-4000-8000-000000000f02", label: "2025-26", startDate: "2025-04-01", endDate: "2026-03-31", status: "CLOSED" },
];
const SERIES_TYPES: [string, string][] = [["INV", "Sales invoice"], ["PUR", "Purchase invoice"], ["SR", "Sales return"], ["PR", "Purchase return"], ["CN", "Credit note"], ["DN", "Debit note"], ["RCPT", "Receipt"]];
const SERIES_MAX_LENGTH = 16;
const SERIES_FIXED_LENGTH = 7;
type MockSeries = { id: string; branchId: string; docType: string; fyId: string; prefix: string; padding: number; nextValue: number; active: boolean; locked: boolean; updatedAt: string; version: number };
const mockSeriesList: MockSeries[] = (
  [
    [0, "INV", 0, "AM", 6, 1, true, false],
    [0, "PUR", 0, "PU", 6, 42, true, true],
    [1, "INV", 0, "AN", 5, 1, true, false],
    [0, "SR", 1, "SR", 6, 118, false, true],
  ] as const
).map(([b, docType, y, prefix, padding, nextValue, active, locked]) => ({
  id: newId(), branchId: SERIES_BRANCHES[b]!.id, docType, fyId: SERIES_YEARS[y]!.id, prefix, padding, nextValue, active, locked, updatedAt: new Date().toISOString(), version: 0,
}));
const seriesView = (s: MockSeries) => {
  const fy = SERIES_YEARS.find((y) => y.id === s.fyId)!;
  const yy = `${fy.startDate.slice(2, 4)}-${fy.endDate.slice(2, 4)}`;
  return {
    id: s.id, branchId: s.branchId, branchName: SERIES_BRANCHES.find((b) => b.id === s.branchId)?.name, docType: s.docType, docTypeLabel: SERIES_TYPES.find(([c]) => c === s.docType)?.[1],
    fyId: s.fyId, fyLabel: fy.label, prefix: s.prefix, padding: s.padding, nextValue: s.nextValue, preview: `${s.prefix}/${yy}/${String(s.nextValue).padStart(s.padding, "0")}`,
    active: s.active, locked: s.locked, updatedAt: s.updatedAt, version: s.version,
  };
};
const canNumber = (u: MockUser) => permissionsOf(u).includes("tenancy.numbering.manage");
/** The shape rules of NumberSeriesService.checkShape, or the Problem answer. */
function checkSeriesShape(prefix: string, padding: number, nextValue: number) {
  if (!/^[A-Z0-9/-]{1,10}$/.test(prefix)) return invalid("COMMON_VALIDATION_FAILED", "Use up to 10 letters, digits, hyphens or slashes.");
  if (!Number.isInteger(padding) || padding < 1 || padding > 9) return invalid("COMMON_VALIDATION_FAILED", "Use 1 to 9 digits.");
  if (!Number.isInteger(nextValue) || nextValue < 1) return invalid("COMMON_VALIDATION_FAILED", "Start at 1 or more.");
  if (prefix.length + SERIES_FIXED_LENGTH + padding > SERIES_MAX_LENGTH) return invalid("TENANCY_NUMBER_SERIES_TOO_LONG", `This format is longer than ${SERIES_MAX_LENGTH} characters, the GST limit.`);
  if (nextValue >= 10 ** padding) return invalid("TENANCY_NUMBER_SERIES_VALUE_TOO_LARGE", `The starting number doesn't fit in ${padding} digits.`);
  return null;
}
const seriesPrefixTaken = (prefix: string, fyId: string, exceptId?: string) => mockSeriesList.some((s) => s.id !== exceptId && s.fyId === fyId && s.prefix === prefix);
const numberSeriesHandlers = [
  http.get(`${API}/number-series/options`, withAuth(({ user }) => (canNumber(user) ? HttpResponse.json({ branches: SERIES_BRANCHES, financialYears: SERIES_YEARS, documentTypes: SERIES_TYPES.map(([code, label]) => ({ code, label })), maxLength: SERIES_MAX_LENGTH }) : denied()))),
  http.get(
    `${API}/number-series`,
    withAuth(({ user, request }) => {
      if (!canNumber(user)) return denied();
      const p = new URL(request.url).searchParams;
      const active = p.get("active");
      const all = mockSeriesList
        .filter((s) => (!p.get("branchId") || s.branchId === p.get("branchId")) && (!p.get("docType") || s.docType === p.get("docType")) && (!p.get("fyId") || s.fyId === p.get("fyId")) && (active == null || s.active === (active === "true")))
        .sort((a, b) => SERIES_YEARS.findIndex((y) => y.id === a.fyId) - SERIES_YEARS.findIndex((y) => y.id === b.fyId) || SERIES_TYPES.findIndex(([c]) => c === a.docType) - SERIES_TYPES.findIndex(([c]) => c === b.docType))
        .map(seriesView);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.post(
    `${API}/number-series`,
    withAuth(async ({ user, request }) => {
      if (!canNumber(user)) return denied();
      const b = await body(request);
      const branchId = String(b.branchId ?? "");
      const docType = String(b.docType ?? "").toUpperCase();
      const fyId = String(b.fyId ?? "");
      if (!SERIES_BRANCHES.some((x) => x.id === branchId)) return invalid("TENANCY_BRANCH_NOT_FOUND", "Choose a branch from the list.");
      if (!SERIES_TYPES.some(([c]) => c === docType)) return invalid("TENANCY_DOC_TYPE_UNKNOWN", "Choose a document type from the list.");
      if (!SERIES_YEARS.some((y) => y.id === fyId)) return invalid("TENANCY_FY_NOT_FOUND", "Choose a financial year from the list.");
      const prefix = String(b.prefix ?? "").trim().toUpperCase();
      const padding = Number(b.padding);
      const start = b.startValue == null ? 1 : Number(b.startValue);
      const bad = checkSeriesShape(prefix, padding, start);
      if (bad) return bad;
      if (mockSeriesList.some((s) => s.branchId === branchId && s.docType === docType && s.fyId === fyId)) return problem(409, "TENANCY_NUMBER_SERIES_EXISTS", "This branch already has a series for this document type and financial year.");
      if (seriesPrefixTaken(prefix, fyId)) return problem(409, "TENANCY_NUMBER_SERIES_PREFIX_TAKEN", "Another series already uses this prefix in this financial year.");
      const row: MockSeries = { id: newId(), branchId, docType, fyId, prefix, padding, nextValue: start, active: true, locked: false, updatedAt: new Date().toISOString(), version: 0 };
      mockSeriesList.push(row);
      return HttpResponse.json(seriesView(row), { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/number-series/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canNumber(user)) return denied();
      const row = mockSeriesList.find((s) => s.id === params.id);
      if (!row) return problem(404, "TENANCY_NUMBER_SERIES_NOT_FOUND", "This number series doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== row.version) return conflict();
      const b = await body(request);
      const next = { prefix: String(b.prefix ?? "").trim().toUpperCase(), padding: Number(b.padding), nextValue: Number(b.nextValue), active: b.active !== false };
      const same = (Object.keys(next) as (keyof typeof next)[]).every((k) => next[k] === row[k]);
      if (same) return HttpResponse.json(seriesView(row), { headers: { ETag: `"${row.version}"` } });
      const shapeChanged = next.prefix !== row.prefix || next.padding !== row.padding;
      if (row.locked && shapeChanged) return problem(409, "TENANCY_NUMBER_SERIES_LOCKED", "Numbers have already been issued from this series, so its prefix and digits can't change. Make it inactive and add a new series instead.");
      if (next.nextValue < row.nextValue) return problem(409, "TENANCY_NUMBER_SERIES_NEXT_LOWER", `The next number can only go up: numbers up to ${row.nextValue - 1} are already used.`);
      const bad = checkSeriesShape(next.prefix, next.padding, next.nextValue);
      if (bad) return bad;
      if (next.prefix !== row.prefix && seriesPrefixTaken(next.prefix, row.fyId, row.id)) return problem(409, "TENANCY_NUMBER_SERIES_PREFIX_TAKEN", "Another series already uses this prefix in this financial year.");
      Object.assign(row, next, { updatedAt: new Date().toISOString(), version: row.version + 1 });
      return HttpResponse.json(seriesView(row), { headers: { ETag: `"${row.version}"` } });
    }),
  ),
];
// ---- firms (PLT-02, tenancy FirmService) and branch settings (PLT-03, tenancy BranchAdminService). Local dev only:
// synthetic firms, made-up GSTINs. Same rules and codes as the API; state is in memory (reload resets it).
const FIRM_TYPES: [string, string, boolean][] = [["REGULAR", "Regular", true], ["COMPOSITION", "Composition", true], ["UNREGISTERED", "Not registered", false]];
const FIRM_EDITIONS: [string, string][] = [["RETAIL", "Retail"], ["WHOLESALE", "Wholesale"], ["BOTH", "Retail and wholesale"]];
type MockFirm = { id: string; primary: boolean; active: boolean; registrationType: string; gstin?: string; legalName: string; tradeName?: string; pan: string; stateCode: string; addressLine1: string; addressLine2?: string; pin: string; city: string; district?: string; phone?: string; email?: string; edition: string; financialYear: string; booksStartDate: string; updatedAt: string; version: number };
const mockFirms: MockFirm[] = [
  { id: "00000000-0000-4000-8000-000000000e01", primary: true, active: true, registrationType: "REGULAR", gstin: "33AAJCN0778N1ZZ", legalName: "Demo Medicals Private Limited", tradeName: "Demo Medicals", pan: "AAJCN0778N", stateCode: "33", addressLine1: "1 Sample Street", pin: "600001", city: "Chennai", edition: "BOTH", financialYear: "2026-27", booksStartDate: "2026-04-01", updatedAt: new Date().toISOString(), version: 0 },
];
const firmName = (f: MockFirm) => f.tradeName || f.legalName;
const stateName = (code: string) => STATES.find((s) => s.code === code)?.name ?? code;
const firmBranchCount = (id: string) => mockBranches.filter((b) => b.companyId === id).length;
const firmLocked = (f: MockFirm) => f.primary || Boolean(f.gstin);
const firmView = (f: MockFirm) => ({
  id: f.id, primary: f.primary, active: f.active, legalName: f.legalName, tradeName: f.tradeName, registrationType: f.registrationType,
  registrationTypeLabel: FIRM_TYPES.find(([c]) => c === f.registrationType)?.[1], gstin: f.gstin, pan: f.pan, stateCode: f.stateCode, stateName: stateName(f.stateCode),
  addressLine1: f.addressLine1, addressLine2: f.addressLine2, pin: f.pin, city: f.city, district: f.district, phone: f.phone, email: f.email, edition: f.edition,
  editionLabel: FIRM_EDITIONS.find(([c]) => c === f.edition)?.[1], branchCount: firmBranchCount(f.id), financialYear: f.financialYear, booksStartDate: f.booksStartDate,
  registrationLocked: firmLocked(f), updatedAt: f.updatedAt, version: f.version,
});
const FIRM_STATES = () => STATES.map((s) => ({ code: s.code, name: s.name }));
/** FirmService + CompanyRules, in the same order, answering the same codes. */
function checkFirm(b: Json): Response | { values: Omit<MockFirm, "id" | "primary" | "active" | "financialYear" | "booksStartDate" | "updatedAt" | "version"> } {
  const registrationType = String(b.registrationType ?? "");
  const gstin = str(b.gstin)?.toUpperCase();
  const pan = String(b.pan ?? "").toUpperCase();
  const stateCode = String(b.stateCode ?? "");
  const rule = FIRM_TYPES.find(([c]) => c === registrationType);
  const legalName = str(b.legalName);
  const addressLine1 = str(b.addressLine1);
  if (!legalName || !addressLine1 || !/^[A-Z]{5}[0-9]{4}[A-Z]$/.test(pan) || !/^[1-9][0-9]{5}$/.test(String(b.pin ?? "")) || !str(b.city) || (gstin && !/^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/.test(gstin)) || (str(b.phone) && !/^[6-9][0-9]{9}$/.test(String(b.phone))))
    return invalid("COMMON_VALIDATION_FAILED", "Check the highlighted fields.");
  if (!rule) return invalid("TENANCY_OPTION_INVALID", "Choose a valid value for registrationType.");
  if (!STATES.some((s) => s.code === stateCode)) return invalid("TENANCY_STATE_UNKNOWN", "Choose your state.");
  if (rule[2] && !gstin) return invalid("TENANCY_GSTIN_REQUIRED", "Enter the GSTIN for a registered business.");
  if (!rule[2] && gstin) return invalid("TENANCY_GSTIN_NOT_ALLOWED", "Remove the GSTIN or choose a registered type.");
  if (gstin) {
    if (checkGstin(gstin)) return invalid("TENANCY_GSTIN_INVALID", "This GSTIN is not valid. Check it on the GST certificate.");
    if (gstin.slice(0, 2) !== stateCode) return invalid("TENANCY_GSTIN_STATE_MISMATCH", "The state must match the GSTIN (first two digits).");
    if (panFromGstin(gstin) !== pan) return invalid("TENANCY_PAN_GSTIN_MISMATCH", "PAN must match characters 3–12 of the GSTIN.");
  }
  const edition = String(b.edition ?? "");
  if (!FIRM_EDITIONS.some(([c]) => c === edition)) return invalid("TENANCY_OPTION_INVALID", "Choose Retail, Wholesale or both.");
  const phone = str(b.phone);
  return { values: { registrationType, gstin, legalName, tradeName: str(b.tradeName), pan, stateCode, addressLine1, addressLine2: str(b.addressLine2), pin: String(b.pin), city: str(b.city)!, district: str(b.district), phone: phone ? `+91${phone}` : undefined, email: str(b.email)?.toLowerCase(), edition } };
}
const gstinTaken = (gstin: string | undefined, exceptId?: string) => Boolean(gstin) && mockFirms.some((f) => f.id !== exceptId && f.gstin === gstin);
const firmHandlers = [
  http.get(`${API}/firms/options`, withAuth(({ user }) => (permissionsOf(user).includes("tenancy.firm.view") ? HttpResponse.json({ registrationTypes: FIRM_TYPES.map(([code, label, gstinRequired]) => ({ code, label, gstinRequired })), states: FIRM_STATES(), editions: FIRM_EDITIONS.map(([code, label]) => ({ code, label })), financialYearStartMonth: 4 }) : denied()))),
  http.get(`${API}/firms`, withAuth(({ user }) => (permissionsOf(user).includes("tenancy.firm.view") ? HttpResponse.json({ items: mockFirms.map(firmView), page: 0, size: Math.max(mockFirms.length, 1), totalItems: mockFirms.length, totalPages: 1 }) : denied()))),
  http.post(
    `${API}/firms`,
    withAuth(async ({ user, request }) => {
      if (!permissionsOf(user).includes("tenancy.firm.manage")) return denied();
      const b = await body(request);
      const checked = checkFirm((b.firm ?? {}) as Json);
      if (checked instanceof Response) return checked;
      if (gstinTaken(checked.values.gstin)) return problem(409, "TENANCY_FIRM_GSTIN_TAKEN", "Another firm of this business already has this GSTIN.");
      const start = String(b.financialYearStart ?? "");
      const books = String(b.booksStartDate ?? "");
      if (!/^\d{4}-04-01$/.test(start)) return invalid("TENANCY_FY_START_INVALID", "The financial year starts on 1 April.");
      const end = `${Number(start.slice(0, 4)) + 1}-03-31`;
      if (books < start || books > end) return invalid("TENANCY_BOOKS_START_OUTSIDE_FY", "The books start date must be inside the financial year.");
      const row: MockFirm = { id: newId(), primary: false, active: true, ...checked.values, financialYear: `${start.slice(0, 4)}-${end.slice(2, 4)}`, booksStartDate: books, updatedAt: new Date().toISOString(), version: 0 };
      mockFirms.push(row);
      return HttpResponse.json(firmView(row), { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/firms/:id/active`,
    withAuth(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("tenancy.firm.manage")) return denied();
      const row = mockFirms.find((f) => f.id === params.id);
      if (!row) return problem(404, "TENANCY_FIRM_NOT_FOUND", "This firm doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== row.version) return conflict();
      const active = (await body(request)).active === true;
      if (row.active !== active) {
        if (!active && row.primary) return problem(409, "TENANCY_FIRM_PRIMARY", "The main firm can't be switched off.");
        if (!active && firmBranchCount(row.id) > 0) return problem(409, "TENANCY_FIRM_HAS_BRANCHES", "This firm still has branches, so it can't be switched off.");
        Object.assign(row, { active, updatedAt: new Date().toISOString(), version: row.version + 1 });
      }
      return HttpResponse.json(firmView(row), { headers: { ETag: `"${row.version}"` } });
    }),
  ),
  http.put(
    `${API}/firms/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("tenancy.firm.manage")) return denied();
      const row = mockFirms.find((f) => f.id === params.id);
      if (!row) return problem(404, "TENANCY_FIRM_NOT_FOUND", "This firm doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== row.version) return conflict();
      const checked = checkFirm(await body(request));
      if (checked instanceof Response) return checked;
      const v = checked.values;
      if (firmLocked(row)) {
        const same = v.registrationType === row.registrationType && v.gstin === row.gstin && v.pan === row.pan && v.stateCode === row.stateCode && (!row.primary || v.legalName === row.legalName);
        if (!same) return problem(409, "TENANCY_FIRM_REGISTRATION_LOCKED", row.primary ? "The main firm's registration and legal name are changed under Company profile." : "A firm's GSTIN registration can't change. Add a new firm for the new registration.");
      } else {
        if (gstinTaken(v.gstin, row.id)) return problem(409, "TENANCY_FIRM_GSTIN_TAKEN", "Another firm of this business already has this GSTIN.");
        if (v.stateCode !== row.stateCode && firmBranchCount(row.id) > 0) return problem(409, "TENANCY_FIRM_HAS_BRANCHES", "The state can't change while the firm has branches.");
      }
      const changed = (Object.keys(v) as (keyof typeof v)[]).some((k) => v[k] !== row[k]);
      if (changed) Object.assign(row, v, { updatedAt: new Date().toISOString(), version: row.version + 1 });
      return HttpResponse.json(firmView(row), { headers: { ETag: `"${row.version}"` } });
    }),
  ),
];

// ---- company profile (/admin/company, tenancy CompanyProfileService). Same rules and codes as the API. The main firm is
// the shared first mock firm; its registration never changes here. One version = the profile's own + the firm's.
const profileVersions = new Map<string, number>();
const PROFILE_LISTS: [string, keyof typeof LISTS][] = [["businessType", "business_type"], ["branchCount", "branch_count"], ["catalogueSize", "catalogue_size"], ["currentSoftware", "current_software"], ["language", "language"]];
const companyProfileView = (tenant: MockTenant) => {
  const f = mockFirms[0]!;
  const b = tenant.business ?? {};
  return {
    businessName: tenant.name, businessCode: tenant.id.slice(0, 8), businessType: b.businessType, branchCount: b.branchCount, catalogueSize: b.catalogueSize, currentSoftware: b.currentSoftware, language: b.language,
    live: tenant.live, firmId: f.id, legalName: f.legalName, tradeName: f.tradeName, registrationType: f.registrationType, registrationTypeLabel: FIRM_TYPES.find(([c]) => c === f.registrationType)?.[1],
    gstin: f.gstin, pan: f.pan, stateCode: f.stateCode, stateName: stateName(f.stateCode), addressLine1: f.addressLine1, addressLine2: f.addressLine2, pin: f.pin, city: f.city, district: f.district,
    phone: f.phone, email: f.email, updatedAt: f.updatedAt, version: (profileVersions.get(tenant.id) ?? 0) + f.version,
  };
};
const companyProfileHandlers = [
  http.get(`${API}/company-profile/options`, withAuth(({ user }) => (permissionsOf(user).includes("tenancy.company.view") ? HttpResponse.json({
    businessTypes: LISTS.business_type, branchCounts: LISTS.branch_count, catalogueSizes: LISTS.catalogue_size, currentSoftware: LISTS.current_software, languages: LISTS.language,
  }) : denied()))),
  http.get(`${API}/company-profile`, withAuth(({ user, tenant }) => {
    if (!permissionsOf(user).includes("tenancy.company.view")) return denied();
    const v = companyProfileView(tenant);
    return HttpResponse.json(v, { headers: { ETag: `"${v.version}"` } });
  })),
  http.put(
    `${API}/company-profile`,
    withAuth(async ({ user, tenant, request }) => {
      if (!permissionsOf(user).includes("tenancy.company.manage")) return denied();
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== companyProfileView(tenant).version) return conflict();
      const b = await body(request);
      const businessName = str(b.businessName);
      const legalName = str(b.legalName);
      const addressLine1 = str(b.addressLine1);
      if (!businessName || !legalName || !addressLine1 || !str(b.city) || !/^[1-9][0-9]{5}$/.test(String(b.pin ?? "")) || (str(b.phone) && !/^[6-9][0-9]{9}$/.test(String(b.phone))))
        return invalid("COMMON_VALIDATION_FAILED", "Check the highlighted fields.");
      for (const [field, listCode] of PROFILE_LISTS) if (!LISTS[listCode].some((o) => o.code === b[field])) return invalid("TENANCY_OPTION_INVALID", `Choose a valid value for ${field}.`);
      const business = Object.fromEntries(PROFILE_LISTS.map(([f]) => [f, String(b[f])]));
      const phone = str(b.phone);
      const firmNext = { legalName, tradeName: str(b.tradeName), addressLine1, addressLine2: str(b.addressLine2), pin: String(b.pin), city: str(b.city)!, district: str(b.district), phone: phone ? `+91${phone}` : undefined, email: str(b.email)?.toLowerCase() };
      const f = mockFirms[0]!;
      const tenantChanged = tenant.name !== businessName || PROFILE_LISTS.some(([k]) => (tenant.business ?? {})[k] !== business[k]);
      const firmChanged = (Object.keys(firmNext) as (keyof typeof firmNext)[]).some((k) => firmNext[k] !== f[k]);
      if (tenantChanged) {
        tenant.name = businessName;
        tenant.business = business;
        profileVersions.set(tenant.id, (profileVersions.get(tenant.id) ?? 0) + 1);
      }
      if (firmChanged) Object.assign(f, firmNext, { updatedAt: new Date().toISOString(), version: f.version + 1 });
      const v = companyProfileView(tenant);
      return HttpResponse.json(v, { headers: { ETag: `"${v.version}"` } });
    }),
  ),
];

const LICENCE_KINDS: [string, string, boolean][] = [["DRUG_RETAIL", "Retail drug licence", true], ["DRUG_WHOLESALE", "Wholesale drug licence", true], ["FSSAI", "FSSAI licence", false], ["NARCOTIC", "Narcotic licence", false]];
type MockBranchLicence = { kind: string; number: string; validTo?: string };
type MockBranch = { id: string; companyId: string; headOffice: boolean; name: string; code: string; addressLine1: string; addressLine2?: string; pin: string; city: string; district?: string; phone?: string; email?: string; licences: MockBranchLicence[]; updatedAt: string; version: number };
const mockBranches: MockBranch[] = [
  { id: SERIES_BRANCHES[0]!.id, companyId: mockFirms[0]!.id, headOffice: true, name: "Head office", code: "HO", addressLine1: "1 Sample Street", pin: "600001", city: "Chennai", licences: [{ kind: "DRUG_RETAIL", number: "TN-R-0001", validTo: "2030-03-31" }], updatedAt: new Date().toISOString(), version: 0 },
  { id: SERIES_BRANCHES[1]!.id, companyId: mockFirms[0]!.id, headOffice: false, name: "Anna Nagar", code: "AN", addressLine1: "22 Sample Road", pin: "600040", city: "Chennai", phone: "+919800000001", licences: [], updatedAt: new Date().toISOString(), version: 0 },
];
const branchView = (b: MockBranch) => {
  const firm = mockFirms.find((f) => f.id === b.companyId)!;
  return {
    id: b.id, companyId: b.companyId, firmName: firmName(firm), firmGstin: firm.gstin, headOffice: b.headOffice, name: b.name, code: b.code, addressLine1: b.addressLine1, addressLine2: b.addressLine2, pin: b.pin, city: b.city, district: b.district,
    stateCode: firm.stateCode, stateName: stateName(firm.stateCode), phone: b.phone, email: b.email,
    licences: b.licences.map((l) => ({ ...l, kindLabel: LICENCE_KINDS.find(([c]) => c === l.kind)?.[1] })), updatedAt: b.updatedAt, version: b.version,
  };
};
function checkBranch(b: Json): Response | Pick<MockBranch, "name" | "code" | "addressLine1" | "addressLine2" | "pin" | "city" | "district" | "phone" | "email"> {
  const name = str(b.name);
  const code = String(b.code ?? "");
  const phone = str(b.phone);
  if (!name || !/^[A-Z0-9]{1,10}$/.test(code) || !str(b.addressLine1) || !/^[1-9][0-9]{5}$/.test(String(b.pin ?? "")) || !str(b.city) || (phone && !/^[6-9][0-9]{9}$/.test(phone)) || (str(b.email) && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(String(b.email))))
    return invalid("COMMON_VALIDATION_FAILED", "Check the highlighted fields.");
  return { name, code, addressLine1: str(b.addressLine1)!, addressLine2: str(b.addressLine2), pin: String(b.pin), city: str(b.city)!, district: str(b.district), phone: phone ? `+91${phone}` : undefined, email: str(b.email)?.toLowerCase() };
}
const codeTaken = (code: string, exceptId?: string) => mockBranches.some((b) => b.id !== exceptId && b.code === code);
const branchHandlers = [
  http.get(
    `${API}/branches/options`,
    withAuth(({ user }) =>
      permissionsOf(user).includes("tenancy.branch.view")
        ? HttpResponse.json({ firms: mockFirms.map((f) => ({ id: f.id, name: firmName(f), gstin: f.gstin, stateCode: f.stateCode, stateName: stateName(f.stateCode), active: f.active })), licenceKinds: LICENCE_KINDS.map(([kind, label, expiryRequired]) => ({ kind, label, expiryRequired })) })
        : denied(),
    ),
  ),
  http.get(
    `${API}/branches`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("tenancy.branch.view")) return denied();
      const p = new URL(request.url).searchParams;
      const all = mockBranches.filter((b) => !p.get("companyId") || b.companyId === p.get("companyId")).sort((a, b) => Number(b.headOffice) - Number(a.headOffice)).map(branchView);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.post(
    `${API}/branches`,
    withAuth(async ({ user, request }) => {
      if (!permissionsOf(user).includes("tenancy.branch.manage")) return denied();
      const b = await body(request);
      const firm = mockFirms.find((f) => f.id === b.companyId);
      if (!firm) return invalid("TENANCY_FIRM_NOT_FOUND", "Choose one of your firms.");
      const checked = checkBranch((b.branch ?? {}) as Json);
      if (checked instanceof Response) return checked;
      if (!firm.active) return problem(409, "TENANCY_FIRM_INACTIVE", "This firm is switched off. Switch it on to add branches.");
      if (codeTaken(checked.code)) return problem(409, "TENANCY_BRANCH_CODE_TAKEN", "This branch code is in use.");
      const row: MockBranch = { id: newId(), companyId: firm.id, headOffice: false, ...checked, licences: [], updatedAt: new Date().toISOString(), version: 0 };
      mockBranches.push(row);
      return HttpResponse.json(branchView(row), { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/branches/:id/licences`,
    withAuth(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("tenancy.branch.manage")) return denied();
      const row = mockBranches.find((x) => x.id === params.id);
      if (!row) return problem(404, "TENANCY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== row.version) return conflict();
      const list = ((await body(request)).licences ?? []) as MockBranchLicence[];
      const seen = new Set<string>();
      for (const l of list) {
        const kind = LICENCE_KINDS.find(([c]) => c === l.kind);
        if (!kind || !l.number || l.number.length < 3) return invalid("COMMON_VALIDATION_FAILED", "Check the highlighted fields.");
        if (seen.has(l.kind)) return invalid("TENANCY_LICENCE_DUPLICATE", "Enter each kind of licence only once.");
        seen.add(l.kind);
        if (kind[2] && !l.validTo) return invalid("TENANCY_LICENCE_EXPIRY_REQUIRED", `Enter the expiry date of the ${kind[1].toLowerCase()}.`);
        if (l.validTo && l.validTo <= today()) return invalid("TENANCY_LICENCE_EXPIRED", `The ${kind[1].toLowerCase()} has expired. Renew it first.`);
        if (l.kind === "FSSAI" && !/^[0-9]{14}$/.test(l.number)) return invalid("TENANCY_FSSAI_INVALID", "FSSAI licence number has 14 digits.");
      }
      const next = list.map((l) => ({ kind: l.kind, number: l.number.trim(), validTo: l.validTo || undefined }));
      if (JSON.stringify(next) !== JSON.stringify(row.licences)) Object.assign(row, { licences: next, updatedAt: new Date().toISOString(), version: row.version + 1 });
      return HttpResponse.json(branchView(row), { headers: { ETag: `"${row.version}"` } });
    }),
  ),
  http.put(
    `${API}/branches/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("tenancy.branch.manage")) return denied();
      const row = mockBranches.find((x) => x.id === params.id);
      if (!row) return problem(404, "TENANCY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== row.version) return conflict();
      const checked = checkBranch(await body(request));
      if (checked instanceof Response) return checked;
      if (checked.code !== row.code && codeTaken(checked.code, row.id)) return problem(409, "TENANCY_BRANCH_CODE_TAKEN", "This branch code is in use.");
      if ((Object.keys(checked) as (keyof typeof checked)[]).some((k) => checked[k] !== row[k])) Object.assign(row, checked, { updatedAt: new Date().toISOString(), version: row.version + 1 });
      return HttpResponse.json(branchView(row), { headers: { ETag: `"${row.version}"` } });
    }),
  ),
];
// ---- GST configuration (GST-09): registrations, tax rates, HSN rates. Percentages are obviously synthetic placeholders,
// NOT statutory slabs: the real screen ships none (the accountant records them).
type MockTaxRate = { id: string; rate: string; cess: string; validFrom: string; validTo?: string; updatedAt: string; version: number };
type MockHsnRate = { id: string; hsn: string; taxRateId: string; validFrom: string; validTo?: string; updatedAt: string; version: number };
const TAX_RATE_IDS = ["00000000-0000-4000-8000-000000000c01", "00000000-0000-4000-8000-000000000c02", "00000000-0000-4000-8000-000000000c03"] as const;
/** E2E only: sessionStorage "meno.mock.gst" = "empty" starts the pharmacy with no rates (the screen's empty states). */
const gstStartsEmpty = (() => {
  try {
    return sessionStorage.getItem("meno.mock.gst") === "empty";
  } catch {
    return false;
  }
})();
const mockTaxRates: MockTaxRate[] = gstStartsEmpty ? [] : [
  { id: TAX_RATE_IDS[0], rate: "2.25", cess: "0.00", validFrom: "2026-01-01", updatedAt: "2026-01-01T09:00:00Z", version: 0 },
  { id: TAX_RATE_IDS[1], rate: "6.75", cess: "1.10", validFrom: "2025-04-01", validTo: "2025-12-31", updatedAt: "2025-12-31T09:00:00Z", version: 1 },
  { id: TAX_RATE_IDS[2], rate: "10.50", cess: "0.00", validFrom: "2099-01-01", updatedAt: "2026-02-01T09:00:00Z", version: 0 },
];
const mockHsnRates: MockHsnRate[] = gstStartsEmpty ? [] : [
  { id: "00000000-0000-4000-8000-000000000d01", hsn: "1234", taxRateId: TAX_RATE_IDS[0], validFrom: "2026-01-01", updatedAt: "2026-01-01T09:00:00Z", version: 0 },
  { id: "00000000-0000-4000-8000-000000000d02", hsn: "123456", taxRateId: TAX_RATE_IDS[0], validFrom: "2026-01-01", updatedAt: "2026-01-01T09:00:00Z", version: 0 },
  { id: "00000000-0000-4000-8000-000000000d03", hsn: "98765432", taxRateId: TAX_RATE_IDS[0], validFrom: "2026-01-01", updatedAt: "2026-01-01T09:00:00Z", version: 0 },
  { id: "00000000-0000-4000-8000-000000000d04", hsn: "5555", taxRateId: TAX_RATE_IDS[1], validFrom: "2025-04-01", validTo: "2025-12-31", updatedAt: "2025-12-31T09:00:00Z", version: 1 },
];
const MOCK_REGISTRATIONS = [
  { id: "00000000-0000-4000-8000-000000000e01", legalName: "Sample Pharma Traders", tradeName: "Sample Pharmacy", gstin: "33HHHHH7777H1Z5", registrationType: "REGULAR", registrationTypeLabel: "Regular", stateCode: "33", stateName: "Tamil Nadu", pan: "HHHHH7777H", primary: true },
  { id: "00000000-0000-4000-8000-000000000e02", legalName: "Demo Dispensary Co", tradeName: "Demo Dispensary", gstin: "29JJJJJ8888J1Z5", registrationType: "COMPOSITION", registrationTypeLabel: "Composition", stateCode: "29", stateName: "Karnataka", pan: "JJJJJ8888J", primary: false },
];
const canTax = (u: MockUser) => permissionsOf(u).includes("taxation.settings.manage");
const PERCENT_RE = /^(100(\.0{1,2})?|[0-9]{1,2}(\.[0-9]{1,2})?)$/;
const PERCENT_MSG = "Enter a percentage from 0 to 100 with up to 2 decimals.";
const twoDecimals = (v: string) => (v.includes(".") ? `${v.split(".")[0]}.${(v.split(".")[1] ?? "").padEnd(2, "0")}` : `${v}.00`);
function fieldProblem(status: number, code: string, detail: string, field: string) {
  return problem(status, code, detail, { field });
}
/** The shape checks of TaxRules: a percentage, a date period. Returns the Problem answer or null. */
function checkPeriod(validFrom: string, validTo: string | undefined) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(validFrom)) return invalid("COMMON_VALIDATION_FAILED", "Pick a start date.");
  if (validTo && validTo < validFrom) return fieldProblem(400, "TAX_PERIOD_INVALID", "The end date can't be before the start date.", "validTo");
  return null;
}
const rangesOverlap = (aFrom: string, aTo: string | undefined, bFrom: string, bTo: string | undefined) => aFrom <= (bTo ?? "9999-12-31") && bFrom <= (aTo ?? "9999-12-31");
const taxRateView = (r: MockTaxRate) => ({ ...r, inUse: mockHsnRates.filter((h) => h.taxRateId === r.id).length });
const hsnView = (h: MockHsnRate) => {
  const r = mockTaxRates.find((x) => x.id === h.taxRateId);
  return { ...h, rate: r?.rate, cess: r?.cess };
};
const isActiveToday = (r: { validFrom: string; validTo?: string }) => r.validFrom <= today() && (!r.validTo || r.validTo >= today());
const gstHandlers = [
  http.get(`${API}/gst/registrations`, withAuth(({ user }) => (canTax(user) ? HttpResponse.json({ items: MOCK_REGISTRATIONS }) : denied()))),
  http.get(
    `${API}/tax-rates`,
    withAuth(({ user, request }) => {
      if (!canTax(user)) return denied();
      const p = new URL(request.url).searchParams;
      const active = p.get("active");
      const all = mockTaxRates
        .filter((r) => active == null || isActiveToday(r) === (active === "true"))
        .sort((a, b) => b.validFrom.localeCompare(a.validFrom) || a.rate.localeCompare(b.rate))
        .map(taxRateView);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.post(
    `${API}/tax-rates`,
    withAuth(async ({ user, request }) => {
      if (!canTax(user)) return denied();
      const b = await body(request);
      const rate = String(b.rate ?? "").trim();
      const cess = b.cess == null || String(b.cess).trim() === "" ? "0" : String(b.cess).trim();
      if (!PERCENT_RE.test(rate)) return fieldProblem(400, "TAX_PERCENT_INVALID", PERCENT_MSG, "rate");
      if (!PERCENT_RE.test(cess)) return fieldProblem(400, "TAX_PERCENT_INVALID", PERCENT_MSG, "cess");
      const validFrom = String(b.validFrom ?? "");
      const validTo = b.validTo ? String(b.validTo) : undefined;
      const bad = checkPeriod(validFrom, validTo);
      if (bad) return bad;
      const same = mockTaxRates.filter((r) => Number(r.rate) === Number(rate) && Number(r.cess) === Number(cess));
      if (same.some((r) => r.validFrom === validFrom)) return problem(409, "TAX_RATE_DUPLICATE", "This rate and cess already start on that date.");
      if (same.some((r) => rangesOverlap(r.validFrom, r.validTo, validFrom, validTo))) return problem(409, "TAX_RATE_OVERLAP", "The same rate and cess already apply in part of this period. End the earlier one first.");
      const row: MockTaxRate = { id: newId(), rate: twoDecimals(rate), cess: twoDecimals(cess), validFrom, validTo, updatedAt: new Date().toISOString(), version: 0 };
      mockTaxRates.push(row);
      return HttpResponse.json(taxRateView(row), { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/tax-rates/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canTax(user)) return denied();
      const row = mockTaxRates.find((r) => r.id === params.id);
      if (!row) return problem(404, "TAX_RATE_NOT_FOUND", "This tax rate doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== row.version) return conflict();
      const b = await body(request);
      const validTo = b.validTo ? String(b.validTo) : "";
      if (!validTo) return invalid("COMMON_VALIDATION_FAILED", "Pick an end date. An end date can't be cleared again.");
      if (validTo === row.validTo) return HttpResponse.json(taxRateView(row), { headers: { ETag: `"${row.version}"` } });
      const bad = checkPeriod(row.validFrom, validTo);
      if (bad) return bad;
      if (mockTaxRates.some((r) => r.id !== row.id && Number(r.rate) === Number(row.rate) && Number(r.cess) === Number(row.cess) && rangesOverlap(r.validFrom, r.validTo, row.validFrom, validTo))) {
        return problem(409, "TAX_RATE_OVERLAP", "The same rate and cess already apply in part of this period. End the earlier one first.");
      }
      const latest = mockHsnRates.filter((h) => h.taxRateId === row.id).map((h) => h.validFrom).sort().pop();
      if (latest && validTo < latest) return fieldProblem(409, "TAX_RATE_PERIOD_MISMATCH", `An HSN rate using this rate starts on ${latest}. End that one first, or pick a later date.`, "validTo");
      Object.assign(row, { validTo, updatedAt: new Date().toISOString(), version: row.version + 1 });
      return HttpResponse.json(taxRateView(row), { headers: { ETag: `"${row.version}"` } });
    }),
  ),
  http.get(
    `${API}/hsn-rates`,
    withAuth(({ user, request }) => {
      if (!canTax(user)) return denied();
      const p = new URL(request.url).searchParams;
      const q = p.get("q");
      if (q && !/^\d{2,8}$/.test(q)) return fieldProblem(400, "TAX_HSN_INVALID", "Search with 2 to 8 digits.", "q");
      const active = p.get("active");
      const all = mockHsnRates
        .filter((h) => (!q || h.hsn.includes(q)) && (!p.get("taxRateId") || h.taxRateId === p.get("taxRateId")) && (active == null || isActiveToday(h) === (active === "true")))
        .sort((a, b) => Number(q ? b.hsn.startsWith(q) : 0) - Number(q ? a.hsn.startsWith(q) : 0) || a.hsn.localeCompare(b.hsn) || b.validFrom.localeCompare(a.validFrom))
        .map(hsnView);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.post(
    `${API}/hsn-rates`,
    withAuth(async ({ user, request }) => {
      if (!canTax(user)) return denied();
      const b = await body(request);
      const hsn = String(b.hsn ?? "").trim();
      if (!/^[0-9]{4}([0-9]{2}){0,2}$/.test(hsn)) return fieldProblem(400, "TAX_HSN_INVALID", "Enter a 4, 6 or 8 digit HSN code.", "hsn");
      const validFrom = String(b.validFrom ?? "");
      const validTo = b.validTo ? String(b.validTo) : undefined;
      const bad = checkPeriod(validFrom, validTo);
      if (bad) return bad;
      const rate = mockTaxRates.find((r) => r.id === b.taxRateId);
      if (!rate) return fieldProblem(400, "TAX_RATE_NOT_FOUND", "Choose one of your tax rates.", "taxRateId");
      if (validFrom < rate.validFrom || (rate.validTo && validFrom > rate.validTo)) {
        return fieldProblem(409, "TAX_RATE_PERIOD_MISMATCH", `This rate applies from ${rate.validFrom}${rate.validTo ? ` to ${rate.validTo}` : ""}. Start the HSN rate inside that period.`, "validFrom");
      }
      if (mockHsnRates.some((h) => h.hsn === hsn && rangesOverlap(h.validFrom, h.validTo, validFrom, validTo))) return problem(409, "TAX_HSN_OVERLAP", "This HSN already has a rate in part of this period. End the earlier one first.");
      const row: MockHsnRate = { id: newId(), hsn, taxRateId: rate.id, validFrom, validTo, updatedAt: new Date().toISOString(), version: 0 };
      mockHsnRates.push(row);
      return HttpResponse.json(hsnView(row), { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/hsn-rates/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canTax(user)) return denied();
      const row = mockHsnRates.find((h) => h.id === params.id);
      if (!row) return problem(404, "TAX_HSN_RATE_NOT_FOUND", "This HSN rate doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== row.version) return conflict();
      const b = await body(request);
      const validTo = b.validTo ? String(b.validTo) : "";
      if (!validTo) return invalid("COMMON_VALIDATION_FAILED", "Pick an end date. An end date can't be cleared again.");
      if (validTo === row.validTo) return HttpResponse.json(hsnView(row), { headers: { ETag: `"${row.version}"` } });
      const bad = checkPeriod(row.validFrom, validTo);
      if (bad) return bad;
      if (mockHsnRates.some((h) => h.id !== row.id && h.hsn === row.hsn && rangesOverlap(h.validFrom, h.validTo, row.validFrom, validTo))) return problem(409, "TAX_HSN_OVERLAP", "This HSN already has a rate in part of this period. End the earlier one first.");
      Object.assign(row, { validTo, updatedAt: new Date().toISOString(), version: row.version + 1 });
      return HttpResponse.json(hsnView(row), { headers: { ETag: `"${row.version}"` } });
    }),
  ),
];
// ---- customer list (PTY-02 / PTY-03): read-only until Add customer (P6); clearly synthetic, not real GSTINs
type MockCustomer = { id: string; type: "CUSTOMER" | "RETAILER"; code?: string; name: string; gstin?: string; stateCode?: string; phone?: string; creditDays?: number; active: boolean; groupType?: string; priceListId?: string };
const MOCK_CUSTOMERS: MockCustomer[] = [
  { id: "00000000-0000-4000-8000-000000000b01", type: "CUSTOMER", code: "CUS-001", name: "Sample Walk-in Customer", stateCode: "33", phone: "+919700000001", active: true },
  { id: "00000000-0000-4000-8000-000000000b02", type: "CUSTOMER", code: "CUS-002", name: "Demo Regular Customer", stateCode: "33", phone: "+919700000002", active: true },
  { id: "00000000-0000-4000-8000-000000000b03", type: "RETAILER", code: "RET-001", name: "Example Medicals", gstin: "33FFFFF5555F1Z5", stateCode: "33", phone: "+919700000003", creditDays: 30, active: true },
  { id: "00000000-0000-4000-8000-000000000b04", type: "RETAILER", code: "RET-002", name: "Test Pharmacy Stores", gstin: "29GGGGG6666G1Z5", stateCode: "29", creditDays: 1, active: true },
  { id: "00000000-0000-4000-8000-000000000b05", type: "RETAILER", name: "Placeholder Chemists", stateCode: "32", phone: "+919700000005", creditDays: 15, active: true },
  { id: "00000000-0000-4000-8000-000000000b06", type: "CUSTOMER", code: "CUS-006", name: "Closed Sample Customer", stateCode: "36", phone: "+919700000006", active: false },
];
/** The sample customers plus the rows of this tenant's approved (completed) customer imports, so a finished import shows in the list. */
function customersFor(user: MockUser): MockCustomer[] {
  const imported = jobsOf()
    .filter((j) => j.tenantId === user.tenantId && jobType(j) === "customers" && importJobView(j).status === "COMPLETED")
    .flatMap((j) => j.rows.filter((r) => r.errors.length === 0).map((r): MockCustomer => ({
      id: `${j.id.slice(0, 24)}${r.rowNumber.toString(16).padStart(12, "0")}`,
      type: importCustomerType(r.values.type) ?? "CUSTOMER",
      code: r.values.code || undefined, name: tidyName(r.values.name ?? ""), gstin: r.values.gstin ? r.values.gstin.toUpperCase() : undefined,
      stateCode: r.values.stateCode || (r.values.gstin ? r.values.gstin.slice(0, 2) : undefined), phone: r.values.phone ? `+91${r.values.phone}` : undefined,
      creditDays: r.values.creditDays ? Number(r.values.creditDays) : undefined, active: true,
    })));
  return [...MOCK_CUSTOMERS, ...imported];
}
const customerHandlers = [
  http.get(
    `${API}/customers`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("party.customer.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("PARTY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const type = p.get("type")?.toUpperCase() ?? null;
      if (type && type !== "CUSTOMER" && type !== "RETAILER") return invalid("PARTY_TYPE_INVALID", "Choose customers or retailers.");
      const active = p.get("active");
      const all = customersFor(user).filter((c) => (!q || `${c.name} ${c.code ?? ""} ${c.gstin ?? ""} ${c.phone ?? ""}`.toLowerCase().includes(q)) && (!type || c.type === type) && (active == null || c.active === (active === "true")))
        .sort((a, b) => Number(b.name.toLowerCase().startsWith(q)) - Number(a.name.toLowerCase().startsWith(q)) || a.name.localeCompare(b.name))
        .map((c) => ({ ...c, updatedAt: "2026-12-01T10:00:00Z", version: 0 }));
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  // Customer health notes (PTY-02): a read needs a purpose.
  // Licence scans (PTY-19): the mock keeps the bytes' type only.
  http.put(
    `${API}/parties/:partyId/licences/:licenceId/scan`,
    withAuth(async ({ tenant, params, request }) => {
      const file = (await request.formData()).get("file") as File | null;
      if (!file || !/\.(pdf|jpe?g|png)$/i.test(file.name)) return invalid("FILES_TYPE_NOT_ALLOWED", "Upload a PDF, JPEG or PNG.");
      mockLicenceScans[`${tenant.id}:${String(params.licenceId)}`] = file.type || "application/pdf";
      return new HttpResponse(null, { status: 204 });
    }),
  ),
  http.get(
    `${API}/parties/:partyId/licences/:licenceId/scan`,
    withAuth(({ tenant, params }) => {
      const type = mockLicenceScans[`${tenant.id}:${String(params.licenceId)}`];
      return type ? new HttpResponse("synthetic scan", { headers: { "Content-Type": type } }) : problem(404, "PARTY_LICENCE_SCAN_NOT_FOUND", "No scan has been uploaded for this licence.");
    }),
  ),
  http.get(
    `${API}/customers/:id/health`,
    withAuth(({ tenant, user, params }) => {
      if (!permissionsOf(user).includes("compliance.patient.read")) return denied();
      const genders = [{ code: "FEMALE", label: "Female" }, { code: "MALE", label: "Male" }, { code: "OTHER", label: "Other" }];
      const h = mockCustomerHealth[`${tenant.id}:${String(params.id)}`];
      return HttpResponse.json({ recorded: Boolean(h), consentRecorded: Boolean(h?.consentAt), consentAt: h?.consentAt, consentVersion: h?.consentVersion, consentText: CONSENT_TEXT, currentConsentVersion: "V1", genders });
    }),
  ),
  http.post(
    `${API}/customers/:id/health/view`,
    withAuth(async ({ tenant, user, params, request }) => {
      if (!permissionsOf(user).includes("compliance.patient.read")) return denied();
      if (!((await request.json()) as { purpose?: string }).purpose) return invalid("COMMON_VALIDATION_FAILED", "Choose why you are viewing this.");
      return HttpResponse.json(mockCustomerHealth[`${tenant.id}:${String(params.id)}`] ?? {});
    }),
  ),
  http.put(
    `${API}/customers/:id/health`,
    withAuth(async ({ tenant, user, params, request }) => {
      if (!permissionsOf(user).includes("compliance.patient.manage")) return denied();
      const key = `${tenant.id}:${String(params.id)}`;
      const current = mockCustomerHealth[key];
      const shown = request.headers.get("If-Match")?.replaceAll('"', "");
      if ((current ? String(current.version) : undefined) !== shown) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      const b = (await request.json()) as { gender?: string; birthYear?: number; birthDate?: string; allergies?: string; chronicConditions?: string; regularDoctor?: string; abhaNumber?: string; consent?: boolean };
      if (!current?.consentAt && !b.consent) return problem(422, "COMPLIANCE_CONSENT_REQUIRED", "Ask the customer to agree before their health details are kept.");
      if (b.abhaNumber && !/^\d{14}$/.test(b.abhaNumber.replace(/[\s-]/g, ""))) return invalid("COMPLIANCE_ABHA_INVALID", "An ABHA number has 14 digits.");
      const version = current ? current.version + 1 : 0;
      const { consent: _consent, ...rest } = b;
      mockCustomerHealth[key] = { ...rest, abhaNumber: b.abhaNumber?.replace(/[\s-]/g, ""), birthYear: b.birthDate ? Number(b.birthDate.slice(0, 4)) : b.birthYear, consentAt: current?.consentAt ?? "2026-12-19T10:00:00Z", consentVersion: current?.consentVersion ?? "V1", version };
      return HttpResponse.json({ version });
    }),
  ),
  http.delete(
    `${API}/customers/:id/health`,
    withAuth(({ tenant, user, params }) => {
      if (!permissionsOf(user).includes("compliance.patient.manage")) return denied();
      const key = `${tenant.id}:${String(params.id)}`;
      if (!mockCustomerHealth[key]) return problem(404, "COMPLIANCE_HEALTH_NOT_FOUND", "Nothing is recorded for this customer.");
      delete mockCustomerHealth[key];
      return new HttpResponse(null, { status: 204 });
    }),
  ),
  // Interest on overdue (PTY-29), one party in both roles (PTY-25). Both settings are on in the mock.
  http.get(`${API}/parties/:id/tax`, withAuth(({ tenant, params }) => {
    const m = mockTax[`${tenant.id}:${String(params.id)}`];
    return HttpResponse.json({ ...taxView(String(params.id), m), hasUdyamCertificate: Boolean(mockUdyamFiles[`${tenant.id}:${String(params.id)}`]) }, { headers: { ETag: `"${m?.version ?? 0}"` } });
  })),
  http.put(`${API}/parties/:id/tax`, withAuth(async ({ tenant, user, params, request }) => {
    if (!permissionsOf(user).includes("party.tax.manage")) return denied();
    const key = `${tenant.id}:${String(params.id)}`;
    const m = mockTax[key];
    if (request.headers.get("If-Match")?.replaceAll('"', "") !== String(m?.version ?? 0)) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    const b = (await request.json()) as Omit<MockTax, "version">;
    if (b.pan && !/^[A-Z]{5}[0-9]{4}[A-Z]$/.test(b.pan)) return problem(422, "PARTY_PAN_INVALID", "Enter a 10-character PAN like ABCDE1234F.");
    if (b.tdsApplicable && !b.tdsSection) return problem(422, "PARTY_TDS_SECTION_REQUIRED", "Choose the TDS section from the list.");
    if (b.msmeAgreementDays && b.msmeAgreementDays > 45) return problem(422, "PARTY_MSME_AGREEMENT_INVALID", "Agreed payment days apply to micro and small suppliers, from 1 to 45.");
    mockTax[key] = { ...b, tdsSection: b.tdsApplicable ? b.tdsSection : undefined, version: (m?.version ?? 0) + 1 };
    return HttpResponse.json(taxView(String(params.id), mockTax[key]), { headers: { ETag: `"${mockTax[key]!.version}"` } });
  })),
  http.put(`${API}/parties/:id/udyam-certificate`, withAuth(async ({ tenant, user, params, request }) => {
    if (!permissionsOf(user).includes("party.tax.manage")) return denied();
    const key = `${tenant.id}:${String(params.id)}`;
    if (!mockTax[key]?.udyamNo) return problem(422, "PARTY_UDYAM_REQUIRED", "Save the supplier's Udyam number first, then upload its certificate.");
    const file = (await request.formData()).get("file") as File | null;
    if (!file || !/\.(pdf|jpe?g|png)$/i.test(file.name)) return invalid("FILES_TYPE_NOT_ALLOWED", "Upload a PDF, JPEG or PNG.");
    mockUdyamFiles[key] = file.type || "application/pdf";
    return new HttpResponse(null, { status: 204 });
  })),
  http.get(`${API}/parties/:id/udyam-certificate`, withAuth(({ tenant, params }) => {
    const type = mockUdyamFiles[`${tenant.id}:${String(params.id)}`];
    return type ? new HttpResponse("synthetic certificate", { headers: { "Content-Type": type } }) : problem(404, "PARTY_UDYAM_CERTIFICATE_NOT_FOUND", "No certificate has been uploaded.");
  })),
  http.delete(`${API}/parties/:id/udyam-certificate`, withAuth(({ tenant, user, params }) => {
    if (!permissionsOf(user).includes("party.tax.manage")) return denied();
    delete mockUdyamFiles[`${tenant.id}:${String(params.id)}`];
    return new HttpResponse(null, { status: 204 });
  })),
  http.get(`${API}/parties/:id/reminders`, withAuth(({ tenant, params }) => {
    const m = mockReminders[`${tenant.id}:${String(params.id)}`];
    return HttpResponse.json(reminderView(String(params.id), m), { headers: { ETag: `"${m?.version ?? 0}"` } });
  })),
  http.put(`${API}/parties/:id/reminders`, withAuth(async ({ tenant, user, params, request }) => {
    if (!permissionsOf(user).includes("party.reminder.manage")) return denied();
    const key = `${tenant.id}:${String(params.id)}`;
    const m = mockReminders[key];
    const shown = request.headers.get("If-Match")?.replaceAll('"', "");
    if ((m ? String(m.version) : undefined) !== shown) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    const b = (await request.json()) as Omit<MockReminder, "version">;
    if (!b.viaInApp && !b.viaSms && !b.viaEmail && !b.viaWhatsapp) return problem(422, "PARTY_REMINDER_CHANNEL_REQUIRED", "Choose at least one way to remind.");
    mockReminders[key] = { ...b, daysBefore: [...b.daysBefore].sort((x, y) => x - y), version: m ? m.version + 1 : 0 };
    return HttpResponse.json(reminderView(String(params.id), mockReminders[key]), { headers: { ETag: `"${mockReminders[key]!.version}"` } });
  })),
  http.delete(`${API}/parties/:id/reminders`, withAuth(({ tenant, user, params }) => {
    if (!permissionsOf(user).includes("party.reminder.manage")) return denied();
    delete mockReminders[`${tenant.id}:${String(params.id)}`];
    return new HttpResponse(null, { status: 204 });
  })),
  // Chain indents (PUR-20) and the transfer that fulfils them. sessionStorage "meno.mock.indents": "empty" (no indents).
  ...indentHandlers,
  ...registrationHandlers,
  ...approvalHandlers,
  ...stockTransferHandlers,
  ...voucherHandlers,
  ...reallocationHandlers,
  ...countHandlers,
  // Account statements (PTY-13): channels, PDF and sending. sessionStorage "meno.mock.statement": "optin" (WhatsApp opt-in recorded), "nomail" (no email on record).
  http.get(`${API}/:kind/:id/statement/channels`, withAuth(({ user, params }) => {
    if (!["customers", "suppliers"].includes(String(params.kind))) return problem(404, "COMMON_NOT_FOUND", "Not found.");
    if (!permissionsOf(user).includes("party.ledger.view")) return denied();
    const may = permissionsOf(user).includes("party.statement.send");
    const key = `${params.kind}:${params.id}`;
    return HttpResponse.json({ email: may, whatsapp: may, hasEmail: !mockSwitch("meno.mock.statement", "nomail"), hasPhone: true, whatsappOptIn: mockSwitch("meno.mock.statement", "optin"), history: may ? (mockStatementSends[key] ?? []) : [] });
  })),
  http.get(`${API}/:kind/:id/statement`, withAuth(({ user, params, request }) => {
    if (!["customers", "suppliers"].includes(String(params.kind))) return problem(404, "COMMON_NOT_FOUND", "Not found.");
    if (!permissionsOf(user).includes("party.ledger.view")) return denied();
    const p = new URL(request.url).searchParams;
    if (p.get("from") && p.get("to") && String(p.get("from")) > String(p.get("to"))) return problem(400, "PARTY_LEDGER_RANGE_INVALID", "The From date must be on or before the To date.");
    return new HttpResponse("%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF", { headers: { "Content-Type": "application/pdf", "Content-Disposition": `attachment; filename="statement-${String(params.kind)}.pdf"` } });
  })),
  http.post(`${API}/:kind/:id/statement/send`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("party.statement.send")) return denied();
    const b = (await request.json()) as { channel?: string; from?: string; to?: string };
    if (b.channel !== "EMAIL" && b.channel !== "WHATSAPP") return problem(400, "STATEMENT_CHANNEL_INVALID", "Choose email or WhatsApp.");
    if (b.channel === "EMAIL" && mockSwitch("meno.mock.statement", "nomail")) return problem(409, "STATEMENT_NO_EMAIL", "This party has no email address on record.");
    if (b.channel === "WHATSAPP" && !mockSwitch("meno.mock.statement", "optin")) return problem(409, "STATEMENT_WHATSAPP_NO_CONSENT", "This party hasn't agreed to WhatsApp messages. Record that in its payment reminders first.");
    const sent = { id: crypto.randomUUID(), channel: b.channel, from: b.from, to: b.to, closingAmount: "1000.0000", closingSide: "DR", recipient: b.channel === "EMAIL" ? "a***@example.test" : "******3210", status: "SENT", sentAt: new Date().toISOString() };
    const key = `${params.kind}:${params.id}`;
    mockStatementSends[key] = [sent, ...(mockStatementSends[key] ?? [])];
    return HttpResponse.json(sent);
  })),
  // Finance ledgers (PTY-06): who owes the business and whom it owes, with ageing. sessionStorage "meno.mock.balances": "empty".
  http.get(`${API}/finance/ledgers/:kind`, withAuth(({ user, params, request }) => {
    if (!permissionsOf(user).includes("party.outstanding.view")) return denied();
    const customers = params.kind === "customers";
    const url = new URL(request.url);
    const q = (url.searchParams.get("q") ?? "").toLowerCase();
    const overdueOnly = url.searchParams.get("overdueOnly") === "true";
    const labels = ["Not yet due", "1 to 30 days", "31 to 60 days", "61 to 90 days", "Over 90 days"];
    const all = mockSwitch("meno.mock.balances", "empty") ? [] : customers
      ? [{ id: "00000000-0000-4000-8000-0000000000a1", code: "CUS-0001", name: "Ravi Medicals", balance: "9000.0000", overdue: "9000.0000", notYetDue: "0.0000", buckets: ["0.0000", "0.0000", "0.0000", "0.0000", "9000.0000"] }, { id: "00000000-0000-4000-8000-0000000000a2", code: "CUS-0002", name: "Old Traders", balance: "500.0000", overdue: "400.0000", notYetDue: "100.0000", buckets: ["100.0000", "400.0000", "0.0000", "0.0000", "0.0000"] }]
      : [{ id: "00000000-0000-4000-8000-0000000000b1", code: "SUP-0001", name: "Big Pharma", balance: "5000.0000", overdue: "0.0000", notYetDue: "5000.0000", buckets: ["5000.0000", "0.0000", "0.0000", "0.0000", "0.0000"] }];
    const rows = all.filter((r) => (!q || r.name.toLowerCase().includes(q)) && (!overdueOnly || Number(r.overdue) > 0));
    const sum = (f: (r: (typeof all)[number]) => number) => rows.reduce((n, r) => n + f(r), 0).toFixed(4);
    return HttpResponse.json({
      asOf: "2026-12-21", side: customers ? "DR" : "CR", items: rows, total: sum((r) => Number(r.balance)), overdue: sum((r) => Number(r.overdue)), parties: rows.length, cutShort: false,
      ageing: rows.length ? labels.map((label, i) => ({ label, amount: sum((r) => Number(r.buckets[i])) })) : [],
      notes: [customers ? "Customers who owe us money, largest first. Advances received from a customer are not listed." : "Suppliers we owe money to, largest first. Advances paid to a supplier are not listed."],
      page: 0, size: 25, totalItems: rows.length, totalPages: rows.length ? 1 : 0,
    });
  })),
  http.get(`${API}/reports/msme-payables`, withAuth(({ user }) => {
    if (!permissionsOf(user).includes("party.outstanding.view")) return denied();
    return HttpResponse.json({ asOf: "2026-12-19", defaultDays: 15, maxDays: 45, openTotal: "1250.0000", overdueTotal: "1250.0000", overdueCount: 1, bills: [{ supplierId: "s1", supplierName: "Zeta Works", category: "SMALL", udyamNo: "UDYAM-TN-00-0000002", docId: "d1", docNo: "PI/24-25/000007", docDate: "2026-11-20", limitDays: 15, legalDueDate: "2026-12-05", openAmount: "1250.0000", daysOverdue: 14, overdue: true }], notes: ["The day of acceptance is taken as the bill date."] });
  })),
  http.get(`${API}/parties/:id/interest`, withAuth(({ tenant, params }) => {
    const m = mockInterest[`${tenant.id}:${String(params.id)}`] ?? { version: 0 };
    return HttpResponse.json({ partyId: params.id, enabled: true, ratePct: m.ratePct, basis: m.basis, basisLabel: INTEREST_BASES.find((b) => b.code === m.basis)?.label, version: m.version, bases: INTEREST_BASES }, { headers: { ETag: `"${m.version}"` } });
  })),
  http.put(`${API}/parties/:id/interest`, withAuth(async ({ tenant, user, params, request }) => {
    if (!permissionsOf(user).includes("party.interest.manage")) return denied();
    const key = `${tenant.id}:${String(params.id)}`;
    const m = mockInterest[key] ?? { version: 0 };
    if (request.headers.get("If-Match")?.replaceAll('"', "") !== String(m.version)) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    const b = (await request.json()) as { ratePct?: string; basis?: string };
    if (Boolean(b.ratePct) !== Boolean(b.basis)) return problem(422, "PARTY_INTEREST_INCOMPLETE", "Enter both the rate and the basis, or neither.");
    mockInterest[key] = { ratePct: b.ratePct, basis: b.basis, version: m.version + 1 };
    return HttpResponse.json({ partyId: params.id, enabled: true, ratePct: b.ratePct, basis: b.basis, basisLabel: INTEREST_BASES.find((x) => x.code === b.basis)?.label, version: m.version + 1, bases: INTEREST_BASES });
  })),
  http.get(`${API}/customers/:id/interest`, withAuth(({ tenant, params }) => {
    const m = mockInterest[`${tenant.id}:${String(params.id)}`];
    if (!m?.ratePct) return problem(422, "REPORTING_INTEREST_NOT_SET", "No interest rate is set for this customer.");
    return HttpResponse.json({ customerId: params.id, customerName: "Sample customer", asOf: "2026-12-19", ratePct: m.ratePct, basis: m.basis, totalOverdue: "400.00", totalInterest: "18.02", notes: ["Interest is worked out before GST."], lines: [{ docId: "00000000-0000-4000-8000-0000000000f1", docNo: "INV/1", dueDate: "2026-07-31", openAmount: "400.00", daysOverdue: 137, interest: "18.02" }] });
  })),
  http.get(`${API}/parties/:id/role-link`, withAuth(({ tenant, params }) => {
    const l = mockRoleLinks.find((x) => x.tenantId === tenant.id && (x.supplierId === params.id || x.customerId === params.id));
    return l ? HttpResponse.json(l) : problem(404, "PARTY_ROLE_LINK_NOT_FOUND", "This party is not linked.");
  })),
  http.post(`${API}/party-role-links`, withAuth(async ({ tenant, user, request }) => {
    if (!permissionsOf(user).includes("party.rolelink.manage")) return denied();
    const b = (await request.json()) as { supplierId: string; customerId: string };
    if (mockRoleLinks.some((x) => x.tenantId === tenant.id && (x.supplierId === b.supplierId || x.customerId === b.customerId))) return problem(409, "PARTY_ROLE_LINK_EXISTS", "One of them is already linked to another record.");
    const row = { id: crypto.randomUUID(), tenantId: tenant.id, supplierId: b.supplierId, supplierName: "Linked supplier", customerId: b.customerId, customerName: "Linked customer" };
    mockRoleLinks.push(row);
    return HttpResponse.json(row, { status: 201 });
  })),
  http.delete(`${API}/party-role-links/:id`, withAuth(({ params }) => {
    const at = mockRoleLinks.findIndex((x) => x.id === params.id);
    if (at >= 0) mockRoleLinks.splice(at, 1);
    return new HttpResponse(null, { status: 204 });
  })),
  // Contra vouchers (PTY-25) and interest debit notes (PTY-29): both settings are on in the mock.
  http.get(`${API}/accounting/party-adjustments/contra-available`, withAuth(({ tenant, user, request }) => {
    if (!permissionsOf(user).includes("accounting.adjustment.view")) return denied();
    const party = new URL(request.url).searchParams.get("partyId") ?? "";
    const l = mockRoleLinks.find((x) => x.tenantId === tenant.id && (x.supplierId === party || x.customerId === party));
    if (!l) return problem(404, "ACCOUNTING_CONTRA_NOT_LINKED", "This business is not linked as both a customer and a supplier.");
    const done = mockPartyAdjustments.filter((a) => a.tenantId === tenant.id && a.customerId === l.customerId && a.kind === "CONTRA" && a.status === "POSTED").reduce((s, a) => s + Number(a.amount), 0);
    return HttpResponse.json({ customerId: l.customerId, customerName: l.customerName, supplierId: l.supplierId, supplierName: l.supplierName, asOf: "2026-12-19", receivable: "1000.00", payable: "400.00", alreadySetOff: done.toFixed(2), available: (400 - done).toFixed(2) });
  })),
  http.get(`${API}/accounting/party-adjustments`, withAuth(({ tenant, user, request }) => {
    if (!permissionsOf(user).includes("accounting.adjustment.view")) return denied();
    const q = new URL(request.url).searchParams;
    const kind = q.get("kind");
    const customerId = q.get("customerId");
    return HttpResponse.json({ enabled: true, items: mockPartyAdjustments.filter((a) => a.tenantId === tenant.id && (!kind || a.kind === kind) && (!customerId || a.customerId === customerId)).reverse().map(({ tenantId: _t, ...a }) => a) });
  })),
  http.post(`${API}/accounting/party-adjustments/contra`, withAuth(async ({ tenant, user, request }) => {
    if (!permissionsOf(user).includes("accounting.adjustment.manage")) return denied();
    const b = (await request.json()) as { partyId: string; amount: string; narration?: string };
    const l = mockRoleLinks.find((x) => x.tenantId === tenant.id && (x.supplierId === b.partyId || x.customerId === b.partyId));
    if (!l) return problem(404, "ACCOUNTING_CONTRA_NOT_LINKED", "This business is not linked as both a customer and a supplier.");
    const done = mockPartyAdjustments.filter((a) => a.tenantId === tenant.id && a.customerId === l.customerId && a.kind === "CONTRA" && a.status === "POSTED").reduce((s, a) => s + Number(a.amount), 0);
    if (Number(b.amount) > 400 - done) return problem(422, "ACCOUNTING_CONTRA_EXCEEDS", `You can set off at most ${(400 - done).toFixed(2)}.`, { field: "amount" });
    const row = { tenantId: tenant.id, id: crypto.randomUUID(), kind: "CONTRA", docNo: `CNT/26-27/${String(mockPartyAdjustments.length + 1).padStart(6, "0")}`, docDate: "2026-12-19", customerId: l.customerId, customerName: l.customerName, supplierId: l.supplierId, supplierName: l.supplierName, amount: Number(b.amount).toFixed(2), status: "POSTED", narration: b.narration || undefined, lines: [], notes: ["Both balances fall by this amount. The two ledgers keep their own entries."] };
    mockPartyAdjustments.push(row);
    return HttpResponse.json(row, { status: 201 });
  })),
  http.post(`${API}/accounting/party-adjustments/interest-notes`, withAuth(async ({ tenant, user, request }) => {
    if (!permissionsOf(user).includes("accounting.adjustment.manage")) return denied();
    const b = (await request.json()) as { customerId: string };
    const already = mockPartyAdjustments.filter((a) => a.tenantId === tenant.id && a.customerId === b.customerId && a.kind === "INTEREST_NOTE" && a.status === "POSTED").reduce((s, a) => s + Number(a.amount), 0);
    const amount = 18.02 - already;
    if (amount <= 0) return problem(422, "ACCOUNTING_INTEREST_NOTHING_NEW", "There is no interest to charge that earlier notes haven't already billed.");
    const row = { tenantId: tenant.id, id: crypto.randomUUID(), kind: "INTEREST_NOTE", docNo: `INN/26-27/${String(mockPartyAdjustments.length + 1).padStart(6, "0")}`, docDate: "2026-12-19", customerId: b.customerId, customerName: "Sample customer", amount: amount.toFixed(2), status: "POSTED", lines: [{ docNo: "INV/1", dueDate: "2026-07-31", openAmount: "400.00", daysOverdue: 141, interest: "18.02" }], notes: ["Interest only. GST on interest is not included: add it on the tax invoice until the rule is confirmed (R-06)."] };
    mockPartyAdjustments.push(row);
    return HttpResponse.json(row, { status: 201 });
  })),
  http.post(`${API}/accounting/party-adjustments/:id/reverse`, withAuth(async ({ tenant, user, params, request }) => {
    if (!permissionsOf(user).includes("accounting.adjustment.manage")) return denied();
    const a = mockPartyAdjustments.find((x) => x.tenantId === tenant.id && x.id === params.id);
    if (!a) return problem(404, "ACCOUNTING_ADJUSTMENT_NOT_FOUND", "This document doesn't exist.");
    if (a.status === "REVERSED") return problem(409, "ACCOUNTING_ADJUSTMENT_REVERSED", "This document is already reversed.");
    const b = (await request.json()) as { reason: string };
    a.status = "REVERSED";
    a.reversalReason = b.reason;
    return HttpResponse.json(a);
  })),
  http.get(`${API}/parties/:id/net-position`, withAuth(() => HttpResponse.json({ asOf: "2026-12-19", receivable: "1000.00", payable: "400.00", setOff: "0.00", net: "600.00", netSide: "DR", note: "Shown only. Setting one against the other needs their agreement and a contra voucher." }))),
  // The sale check (PTY-15): one of the mock customers has a GSTIN the portal showed as cancelled.
  http.get(`${API}/customers/:id/sale-check`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("party.customer.view") && !permissionsOf(user).includes("sales.invoice.view")) return denied();
    const c = customersFor(user).find((m) => m.id === params.id);
    if (!c) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
    const cancelled = c.name === "Placeholder Chemists";
    return HttpResponse.json({ customerId: c.id, name: c.name, gstStatus: cancelled ? "CANCELLED" : undefined, gstCheckedOn: cancelled ? "2026-12-10" : undefined, warning: cancelled ? "The GST portal showed this customer's GSTIN as cancelled when it was checked on 2026-12-10. Check the GSTIN before you bill them on a tax invoice." : undefined });
  })),
  http.get(
    `${API}/customers/:id`,
    withAuth(({ user, params }) => {
      if (!permissionsOf(user).includes("party.customer.view")) return denied();
      const id = String(params.id);
      if (!UUID_SHAPE.test(id)) return invalid("COMMON_VALIDATION_FAILED", "This isn't a valid customer id.");
      const c = customersFor(user).find((m) => m.id === id);
      if (!c) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
      const detail = { ...c, ...mergedView(c.id, c.active), stateName: c.stateCode ? MOCK_STATE_NAMES[c.stateCode] : undefined, createdAt: "2026-11-20T09:30:00Z", updatedAt: "2026-12-01T10:00:00Z", version: 0, profile: withScans(PARTY_PROFILES.get(c.id) ?? EMPTY_PROFILE) };
      return HttpResponse.json(detail, { headers: { ETag: '"0"' } });
    }),
  ),
];
// ---- supplier list (PTY-01): read-only until Add supplier (P6); clearly synthetic suppliers, not real GSTINs
type MockSupplier = { id: string; code?: string; name: string; printName?: string; gstin?: string; stateCode?: string; phone?: string; creditDays?: number; active: boolean; groupType?: string; priceListId?: string };
const MOCK_SUPPLIERS: MockSupplier[] = [
  { id: "00000000-0000-4000-8000-000000000a01", code: "SUP-001", name: "Sample Distributors", gstin: "33AAAAA0000A1Z5", stateCode: "33", phone: "+919800000001", creditDays: 30, active: true },
  { id: "00000000-0000-4000-8000-000000000a02", code: "SUP-002", name: "Demo Pharma Traders", gstin: "33BBBBB1111B1Z5", stateCode: "33", phone: "+919800000002", creditDays: 15, active: true },
  { id: "00000000-0000-4000-8000-000000000a03", code: "SUP-003", name: "Example Wholesale Medicals", gstin: "29CCCCC2222C1Z5", stateCode: "29", phone: "+919800000003", creditDays: 45, active: true },
  { id: "00000000-0000-4000-8000-000000000a04", name: "Test Healthcare Agencies", stateCode: "32", phone: "+919800000004", active: true },
  { id: "00000000-0000-4000-8000-000000000a05", code: "SUP-005", name: "Placeholder Drug House", gstin: "27DDDDD3333D1Z5", stateCode: "27", creditDays: 1, active: true },
  { id: "00000000-0000-4000-8000-000000000a06", code: "SUP-006", name: "Closed Sample Agency", gstin: "36EEEEE4444E1Z5", stateCode: "36", phone: "+919800000006", creditDays: 0, active: false },
];
const MOCK_STATE_NAMES: Record<string, string> = { "27": "Maharashtra", "29": "Karnataka", "32": "Kerala", "33": "Tamil Nadu", "36": "Telangana" };
const UUID_SHAPE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
// ---- stock (RPT-04, INV-10) and the inventory dashboard (DSH-04): clearly synthetic medicines and batches. Dates are
// relative to today so the expiry states stay right. NEAR_EXPIRY_DAYS stands in for the tenant's near-expiry window.
const NEAR_EXPIRY_DAYS = 90;
type MockBatch = { id: string; batchNo: string; expiryInDays: number; qty: number; landedCost?: number; mrp: number; status?: string; second?: boolean };
const MOCK_STOCK_BRANCHES = [
  { id: "00000000-0000-4000-8000-00000000bb01", code: "MAIN", name: "Main shop" },
  { id: "00000000-0000-4000-8000-00000000bb02", code: "SEC", name: "Second shop" },
];
type MockStockItem = { id: string; code: string; name: string; batches: MockBatch[] };
const stockId = (n: number) => `00000000-0000-4000-8000-0000000d${String(n).padStart(4, "0")}`;
const MOCK_STOCK_ITEMS: MockStockItem[] = [
  { id: stockId(1), code: "MED-001", name: "Paracetamol 500 mg Tablet", batches: [
    { id: stockId(101), batchNo: "PCM-A1", expiryInDays: 400, qty: 120, landedCost: 1.5, mrp: 2.5 },
    { id: stockId(102), batchNo: "PCM-B2", expiryInDays: 45, qty: 40, landedCost: 1.4, mrp: 2.5 },
    { id: stockId(103), batchNo: "PCM-X0", expiryInDays: -10, qty: 15, landedCost: 1.2, mrp: 2.4 },
    { id: stockId(104), batchNo: "PCM-Z9", expiryInDays: 200, qty: 0, landedCost: 1.3, mrp: 2.5 },
  ] },
  { id: stockId(2), code: "MED-002", name: "Amoxicillin 250 mg Capsule", batches: [{ id: stockId(201), batchNo: "AMX-01", expiryInDays: 300, qty: 60, mrp: 8 }] },
  { id: stockId(3), code: "MED-003", name: "Cetirizine 10 mg Tablet", batches: [{ id: stockId(301), batchNo: "CET-77", expiryInDays: -30, qty: 30, landedCost: 0.9, mrp: 1.8, second: true }] },
  { id: stockId(4), code: "MED-004", name: "Sample Cough Syrup 100 ml", batches: [{ id: stockId(401), batchNo: "CSY-12", expiryInDays: 60, qty: 12.5, landedCost: 42.25, mrp: 65, status: "BLOCKED" }] },
  { id: stockId(5), code: "MED-005", name: "Demo Vitamin D3 Capsule", batches: [{ id: stockId(501), batchNo: "VTD-05", expiryInDays: 500, qty: 200, landedCost: 6, mrp: 9.5 }] },
];
/** E2E only: sessionStorage "meno.mock.stock" = "empty" (nothing received yet), "many" (60 medicines, to test paging) or "error". */
const stockMode = () => {
  try {
    return sessionStorage.getItem("meno.mock.stock");
  } catch {
    return null;
  }
};
/** Block / recall / release done in this session (INV-20). */
const BATCH_STORE_KEY = "meno.mock-batch-status.v1";
type BatchOverride = { status: string; blockReason?: string; version: number; categoryId?: string };
const batchOverrides = (): Record<string, BatchOverride> => {
  try {
    return JSON.parse(sessionStorage.getItem(BATCH_STORE_KEY) ?? "{}") as Record<string, BatchOverride>;
  } catch {
    return {};
  }
};
const stockItems = (): MockStockItem[] => {
  const mode = stockMode();
  if (mode === "empty") return [];
  if (mode === "many") {
    const extra = Array.from({ length: 60 }, (_, i) => ({ id: stockId(1000 + i), code: `MED-${String(100 + i)}`, name: `Sample Medicine ${String(i + 1).padStart(2, "0")}`, batches: [{ id: stockId(5000 + i), batchNo: `SMP-${i + 1}`, expiryInDays: 365, qty: 10 + i, landedCost: 2, mrp: 3 }] }));
    return extra;
  }
  const changed = batchOverrides();
  return MOCK_STOCK_ITEMS.map((i) => ({ ...i, batches: i.batches.map((b) => (changed[b.id] ? { ...b, ...changed[b.id] } : b)) }));
};
const stockDay = (days: number) => {
  const d = new Date();
  d.setDate(d.getDate() + days);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
};
const expiryStateOf = (days: number) => (days < 0 ? "EXPIRED" : days <= NEAR_EXPIRY_DAYS ? "NEAR_EXPIRY" : "OK");
const branchOf = (b: MockBatch) => MOCK_STOCK_BRANCHES[b.second ? 1 : 0] ?? { id: "", name: "" };
const batchView = (b: MockBatch) => ({
  id: b.id, branchId: branchOf(b).id, branchName: branchOf(b).name, batchNo: b.batchNo, mfgDate: b.batchNo === "PCM-A1" ? stockDay(-60) : undefined, expiryDate: stockDay(b.expiryInDays), mrp: money(b.mrp), ptr: money(b.mrp * 0.8), purchaseRate: b.landedCost === undefined ? undefined : money(b.landedCost),
  landedCost: b.landedCost === undefined ? undefined : money(b.landedCost), qty: b.qty.toFixed(4), value: b.landedCost === undefined ? undefined : money(b.landedCost * b.qty), status: b.status ?? "ACTIVE", daysToExpiry: b.expiryInDays, expiryState: expiryStateOf(b.expiryInDays),
});
const stockLine = (i: MockStockItem) => {
  const live = i.batches.filter((b) => b.qty > 0);
  const costed = live.filter((b) => b.landedCost !== undefined);
  return {
    itemId: i.id, itemCode: i.code, itemName: i.name, onHandQty: live.reduce((n, b) => n + b.qty, 0).toFixed(4), batchCount: live.length,
    stockValue: costed.length ? money(costed.reduce((n, b) => n + (b.landedCost ?? 0) * b.qty, 0)) : undefined,
    earliestExpiry: live.length ? stockDay(Math.min(...live.map((b) => b.expiryInDays))) : undefined,
    hasExpired: live.some((b) => b.expiryInDays < 0), hasNearExpiry: live.some((b) => b.expiryInDays >= 0 && b.expiryInDays <= NEAR_EXPIRY_DAYS),
  };
};
/** Newest first. Every live batch got its stock by a purchase and has sold a little; the first medicine has many sales (to test paging). */
const stockMovements = (i: MockStockItem) => {
  const rows: { id: string; occurredAt: string; movementType: string; qtyChange: string; batchId: string; batchNo: string; branchId: string; sourceType?: string; sourceId?: string }[] = [];
  const at = (n: number) => new Date(Date.UTC(2026, 10, 1) + n * 3_600_000).toISOString();
  let n = 0;
  for (const b of i.batches) {
    const base = { batchId: b.id, batchNo: b.batchNo, branchId: "00000000-0000-4000-8000-00000000bb01" };
    const many = i.id === stockId(1) && b.batchNo === "PCM-A1";
    const sales = many ? 30 : 1;
    const saleQty = many ? 1 : 5;
    rows.push({ ...base, id: `${b.id}-p`, occurredAt: at(n++), movementType: "PURCHASE", qtyChange: (b.qty + sales * saleQty).toFixed(4), sourceType: "PURCHASE_INVOICE", sourceId: stockId(9000) });
    for (let k = 0; k < sales; k++) rows.push({ ...base, id: `${b.id}-s${k}`, occurredAt: at(n++), movementType: "SALE", qtyChange: (-saleQty).toFixed(4), sourceType: "SALES_INVOICE", sourceId: stockId(9001) });
  }
  return rows.reverse();
};
const stockHandlers = [
  http.get(
    `${API}/stock`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.stock.view")) return denied();
      if (stockMode() === "error") return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const view = p.get("view") ?? "ALL";
      const all = stockItems()
        .map(stockLine)
        .filter((l) => Number(l.onHandQty) > 0 && (!q || `${l.itemName} ${l.itemCode}`.toLowerCase().includes(q)) && (view === "ALL" || view === "IN_STOCK" || (view === "NEAR_EXPIRY" && l.hasNearExpiry) || (view === "EXPIRED" && l.hasExpired)))
        .sort((a, b) => a.itemName.localeCompare(b.itemName));
      const totals = { itemCount: all.length, totalQty: all.reduce((n, l) => n + Number(l.onHandQty), 0).toFixed(4), totalValue: money(all.reduce((n, l) => n + Number(l.stockValue ?? 0), 0)) };
      return HttpResponse.json({ ...pageOf(all, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])), totals });
    }),
  ),
  http.get(
    `${API}/stock/batches`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.stock.view")) return denied();
      if (stockMode() === "error") return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const view = p.get("view") ?? "ALL";
      const branchId = p.get("branchId");
      if (branchId && !MOCK_STOCK_BRANCHES.some((b) => b.id === branchId)) return problem(404, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
      const status = p.get("status");
      const all = stockItems()
        .flatMap((i) => i.batches.map((b) => ({ i, b })))
        .filter(({ i, b }) => {
          const state = expiryStateOf(b.expiryInDays);
          const inView = view === "ALL" || (b.qty > 0 && (view === "IN_STOCK" || state === view));
          return inView && (!branchId || branchOf(b).id === branchId) && (!status || (b.status ?? "ACTIVE") === status) && (!q || `${i.name} ${i.code} ${b.batchNo}`.toLowerCase().includes(q));
        })
        .sort((x, y) => x.b.expiryInDays - y.b.expiryInDays || x.i.name.localeCompare(y.i.name))
        .map(({ i, b }) => ({ ...batchView(b), itemId: i.id, itemCode: i.code, itemName: i.name }));
      const totals = { batchCount: all.length, totalQty: money(all.reduce((n, l) => n + Number(l.qty), 0)), totalValue: money(all.reduce((n, l) => n + Number(l.value ?? 0), 0)) };
      return HttpResponse.json({ ...pageOf(all, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])), totals });
    }),
  ),
  http.get(
    `${API}/stock/branches`,
    withAuth(({ user }) => (permissionsOf(user).includes("inventory.stock.view") ? HttpResponse.json(MOCK_STOCK_BRANCHES) : denied())),
  ),
  http.get(
    `${API}/stock/items/:itemId/batches`,
    withAuth(({ user, params, request }) => {
      if (!permissionsOf(user).includes("inventory.stock.view")) return denied();
      if (stockMode() === "error") return problem(500, "HTTP_500", "Server error.");
      // The mock stock list has its own ids: catalog medicine number N (Print labels) shows stock item N.
      const catalogNo = mockItems().some((c) => c.id === String(params.itemId)) ? Number(String(params.itemId).slice(-12)) : undefined;
      const item = stockItems().find((i) => i.id === String(params.itemId) || (catalogNo !== undefined && i.id === stockId(catalogNo)));
      if (!item) return problem(404, "INVENTORY_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      const includeEmpty = new URL(request.url).searchParams.get("includeEmpty") === "true";
      return HttpResponse.json({ item: { id: item.id, code: item.code, name: item.name }, batches: item.batches.filter((b) => includeEmpty || b.qty > 0).sort((a, b) => a.expiryInDays - b.expiryInDays).map(batchView) });
    }),
  ),
  http.get(
    `${API}/stock/items/:itemId/movements`,
    withAuth(({ user, params, request }) => {
      if (!permissionsOf(user).includes("inventory.stock.view")) return denied();
      if (stockMode() === "error") return problem(500, "HTTP_500", "Server error.");
      const item = stockItems().find((i) => i.id === String(params.itemId));
      if (!item) return problem(404, "INVENTORY_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      const p = new URL(request.url).searchParams;
      return HttpResponse.json({ item: { id: item.id, code: item.code, name: item.name }, ...pageOf(stockMovements(item), new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])) });
    }),
  ),
];
// ---- one batch (INV-01, INV-02, INV-20). Registered after the other stock routes so ":id" never takes "/pick".
// E2E only: sessionStorage "meno.mock.batch" = "twin" adds the same batch in the second shop to the detail.
const findBatch = (id: string) => stockItems().flatMap((i) => i.batches.map((b) => ({ i, b }))).find((x) => x.b.id === id);
const batchMissing = () => problem(404, "INVENTORY_BATCH_NOT_FOUND", "This batch doesn't exist.");
/** The category of a batch as the batch details answer carries it (synthetic categories, see the batch categories mocks below). */
const batchCategoryFields = (categoryId: string | undefined) => {
  seedBatchCategories();
  const c = categoryId ? mockBatchCategories.find((x) => x.id === categoryId) : undefined;
  return c ? { categoryId: c.id, categoryCode: c.code, categoryName: c.name } : {};
};
const batchDetail = (i: MockStockItem, b: MockBatch) => {
  const o = batchOverrides()[b.id];
  const version = o?.version ?? 0;
  const twin = sessionStorage.getItem("meno.mock.batch") === "twin";
  const body = {
    ...batchView(b), itemId: i.id, itemCode: i.code, itemName: i.name, version,
    blockReason: o?.blockReason ?? (b.status === "BLOCKED" && !o ? "Seal damaged in transit" : undefined),
    ...batchCategoryFields(o?.categoryId),
    elsewhere: twin ? [{ id: b.id, branchName: "Second shop", mrp: money(b.mrp), qty: "4.0000", status: b.status ?? "ACTIVE" }] : [],
  };
  return HttpResponse.json(body, { headers: { ETag: `"${version}"` } });
};
const batchDetailHandlers = [
  http.get(
    `${API}/stock/batches/recalls`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.stock.view")) return denied();
      if (stockMode() === "error") return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      const status = p.get("status");
      const branchId = p.get("branchId");
      const overrides = batchOverrides();
      const all = stockItems()
        .flatMap((i) => i.batches.map((b) => ({ i, b })))
        .filter(({ i, b }) => (b.status ?? "ACTIVE") !== "ACTIVE" && (!status || b.status === status) && (!branchId || branchOf(b).id === branchId) && (!q || `${i.name} ${i.code} ${b.batchNo}`.toLowerCase().includes(q)))
        .sort((x, y) => Number(y.b.status === "RECALLED") - Number(x.b.status === "RECALLED") || x.i.name.localeCompare(y.i.name))
        .map(({ i, b }) => ({
          id: b.id, itemCode: i.code, itemName: i.name, branchName: branchOf(b).name, batchNo: b.batchNo, expiryDate: stockDay(b.expiryInDays), expiryState: expiryStateOf(b.expiryInDays),
          mrp: money(b.mrp), qty: b.qty.toFixed(4), status: b.status, reason: overrides[b.id]?.blockReason ?? "Seal damaged in transit",
        }));
      const body = pageOf(all, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]]));
      return HttpResponse.json({ ...body, totalQty: all.reduce((n, l) => n + Number(l.qty), 0).toFixed(4) });
    }),
  ),
  http.get(
    `${API}/stock/batches/:id`,
    withAuth(({ user, params }) => {
      if (!permissionsOf(user).includes("inventory.stock.view")) return denied();
      if (stockMode() === "error") return problem(500, "HTTP_500", "Server error.");
      const found = findBatch(String(params.id));
      return found ? batchDetail(found.i, found.b) : batchMissing();
    }),
  ),
  http.get(
    `${API}/stock/batches/:id/movements`,
    withAuth(({ user, params, request }) => {
      if (!permissionsOf(user).includes("inventory.stock.view")) return denied();
      const found = findBatch(String(params.id));
      if (!found) return batchMissing();
      const rows = stockMovements(found.i)
        .filter((m) => m.batchId === found.b.id)
        .map((m) => ({ id: m.id, occurredAt: m.occurredAt, movementType: m.movementType, qtyChange: m.qtyChange, sourceType: m.sourceType }));
      const p = new URL(request.url).searchParams;
      return HttpResponse.json(pageOf(rows, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])));
    }),
  ),
  http.post(
    `${API}/stock/batches/:id/status`,
    withAuth(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("inventory.batch.block")) return denied();
      const id = String(params.id);
      const found = findBatch(id);
      if (!found) return batchMissing();
      const { status, reason } = (await request.json()) as { status: string; reason: string };
      const version = batchOverrides()[id]?.version ?? 0;
      if (request.headers.get("If-Match") !== `"${version}"`) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this batch. Check it and try again.");
      const from = found.b.status ?? "ACTIVE";
      const allowed: Record<string, string[]> = { ACTIVE: ["BLOCKED", "RECALLED"], BLOCKED: ["RECALLED", "ACTIVE"], RECALLED: ["ACTIVE"] };
      if (!allowed[from]?.includes(status)) return problem(409, "INVENTORY_BATCH_STATUS_NOT_ALLOWED", "This batch can't be changed that way.");
      sessionStorage.setItem(BATCH_STORE_KEY, JSON.stringify({ ...batchOverrides(), [id]: { status, blockReason: status === "ACTIVE" ? undefined : reason, version: version + 1 } }));
      const next = findBatch(id);
      return next ? batchDetail(next.i, next.b) : batchMissing();
    }),
  ),
  http.put(
    `${API}/stock/batches/:id/category`,
    withAuth(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("inventory.batchcategory.manage")) return denied();
      const id = String(params.id);
      const found = findBatch(id);
      if (!found) return batchMissing();
      const { categoryId } = (await request.json()) as { categoryId?: string | null };
      const existing = batchOverrides()[id];
      const version = existing?.version ?? 0;
      if (request.headers.get("If-Match") !== `"${version}"`) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this batch. Check it and try again.");
      seedBatchCategories();
      const category = categoryId ? mockBatchCategories.find((c) => c.id === categoryId) : undefined;
      if (categoryId && !category) return problem(404, "INVENTORY_BATCH_CATEGORY_NOT_FOUND", "This batch category doesn't exist.");
      if (category && !category.active && category.id !== existing?.categoryId) return problem(409, "INVENTORY_BATCH_CATEGORY_INACTIVE", "This batch category is inactive. Make it active first, or choose another.");
      if ((existing?.categoryId ?? undefined) !== (categoryId ?? undefined)) {
        const next: BatchOverride = { status: existing?.status ?? found.b.status ?? "ACTIVE", blockReason: existing?.blockReason, version: version + 1, categoryId: categoryId ?? undefined };
        sessionStorage.setItem(BATCH_STORE_KEY, JSON.stringify({ ...batchOverrides(), [id]: next }));
      }
      const next = findBatch(id);
      return next ? batchDetail(next.i, next.b) : batchMissing();
    }),
  ),
  http.get(
    `${API}/stock/by-category`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.stock.view")) return denied();
      if (stockMode() === "error") return problem(500, "HTTP_500", "Server error.");
      seedBatchCategories();
      const branchId = new URL(request.url).searchParams.get("branchId");
      const held = stockItems()
        .flatMap((i) => i.batches)
        .filter((b) => b.qty > 0 && (!branchId || branchOf(b).id === branchId));
      const overrides = batchOverrides();
      const sum = (list: MockBatch[]) => ({
        batchCount: list.length,
        qty: list.reduce((n, b) => n + b.qty, 0).toFixed(4),
        value: list.reduce((n, b) => n + b.qty * (b.landedCost ?? 0), 0).toFixed(4),
        missingCostBatches: list.filter((b) => b.landedCost === undefined).length,
      });
      const rows = [...mockBatchCategories]
        .sort((a, b) => a.name.toLowerCase().localeCompare(b.name.toLowerCase()))
        .map((c) => ({ categoryId: c.id, code: c.code, name: c.name, active: c.active, ...sum(held.filter((b) => overrides[b.id]?.categoryId === c.id)) }))
        .filter((r) => r.active || r.batchCount > 0);
      const none = { active: true, ...sum(held.filter((b) => !overrides[b.id]?.categoryId)) };
      const all = [...rows, none];
      return HttpResponse.json({
        items: all,
        totalBatches: all.reduce((n, r) => n + r.batchCount, 0),
        totalQty: all.reduce((n, r) => n + Number(r.qty), 0).toFixed(4),
        totalValue: all.reduce((n, r) => n + Number(r.value), 0).toFixed(4),
      });
    }),
  ),
];
const inventoryDashboardHandlers = [
  http.get(
    `${API}/dashboard/inventory`,
    withAuth(({ user }) => {
      if (!permissionsOf(user).includes("inventory.dashboard.view")) return denied();
      // E2E only: sessionStorage "meno.mock.inventory" = "error" makes the dashboard fail (the error state and Try again).
      try {
        if (sessionStorage.getItem("meno.mock.inventory") === "error") return problem(500, "HTTP_500", "Server error.");
      } catch {
        // no sessionStorage: behave normally
      }
      const live = stockItems().flatMap((i) => i.batches).filter((b) => b.qty > 0);
      const value = (key: string, v: string) => ({ key, status: "AVAILABLE", value: v });
      const tile = (key: string, reason: string) => ({ key, status: "NOT_AVAILABLE", reason });
      return HttpResponse.json({
        tiles: [
          value("STOCK_VALUE", money(live.reduce((n, b) => n + (b.landedCost ?? 0) * b.qty, 0))),
          value("LOW_STOCK", String(lowStockLines().filter((l) => l.state !== "OK").length)),
          value("NEAR_EXPIRY", String(live.filter((b) => expiryStateOf(b.expiryInDays) === "NEAR_EXPIRY").length)),
          value("EXPIRED", String(live.filter((b) => b.expiryInDays < 0).length)),
          tile("DEAD_STOCK", "Needs the sales history (not built yet). The no-movement days are to be confirmed."),
          tile("PENDING_GRNS", "Needs purchase receipts, GRN (not built yet)."),
        ],
      });
    }),
  ),
];
// ---- expiry dashboard (INV-05), stock adjustments (INV-07) and racks (CAT-07): synthetic, over the stock above. Branches:
// batches sit in "Main shop" except the vitamin batch, which sits in "Anna Nagar shop" (to test the one-branch rule).
// E2E / dev switches, sessionStorage: "meno.mock.expiry" = "soon" (adds batches expiring within 30 days to the expiry list) / "many" (60 batches
// in the 30-day window, to test paging) / "error"; "meno.mock.adjustments" (comma separated) = "other" (new adjustments are written by someone else,
// so the signed-in person can approve them) / "no-series" / "fy-closed" / "conflict" (approve, reject and cancel answer a version conflict) /
// "stale-stock" (approve answers INVENTORY_NEGATIVE_NOT_ALLOWED) / "error"; "meno.mock.racks" = "error".
const MOCK_BRANCH_MAIN = "00000000-0000-4000-8000-00000000bb01";
const MOCK_BRANCH_ANNA = "00000000-0000-4000-8000-00000000bb02";
const MOCK_BRANCH_NAMES: Record<string, string> = { [MOCK_BRANCH_MAIN]: "Main shop", [MOCK_BRANCH_ANNA]: "Anna Nagar shop" };
const batchBranch = (batchId: string) => (batchId === stockId(501) ? MOCK_BRANCH_ANNA : MOCK_BRANCH_MAIN);
const mockSwitch = (key: string, name: string): boolean => {
  try {
    return (sessionStorage.getItem(key) ?? "").split(",").includes(name);
  } catch {
    return false;
  }
};
const EXPIRY_WINDOWS = [30, 60, 90];
type ExpiryRow = { batchId: string; itemId: string; itemCode: string; itemName: string; batchNo: string; branchId: string; branchName: string; expiryDate: string; daysToExpiry: number; qty: string; mrp: string; landedCost?: string; value?: string; status: string };
const expiryRows = (): ExpiryRow[] => {
  const base = stockItems().flatMap((i) => i.batches.filter((b) => b.qty > 0).map((b) => ({ i, b })));
  const extra: { i: MockStockItem; b: MockBatch }[] = [];
  const mode = (() => {
    try {
      return sessionStorage.getItem("meno.mock.expiry");
    } catch {
      return null;
    }
  })();
  if (mode === "soon") {
    extra.push({ i: MOCK_STOCK_ITEMS[1]!, b: { id: stockId(202), batchNo: "AMX-02", expiryInDays: 12, qty: 24, mrp: 8 } });
    extra.push({ i: MOCK_STOCK_ITEMS[3]!, b: { id: stockId(402), batchNo: "CSY-13", expiryInDays: 0, qty: 6, landedCost: 40, mrp: 65 } });
  }
  if (mode === "many") for (let n = 0; n < 60; n++) extra.push({ i: { id: stockId(2000 + n), code: `MED-${200 + n}`, name: `Expiring Sample ${String(n + 1).padStart(2, "0")}`, batches: [] }, b: { id: stockId(6000 + n), batchNo: `EXP-${n + 1}`, expiryInDays: 20, qty: 5, landedCost: 2, mrp: 3 } });
  return [...base, ...extra].map(({ i, b }) => ({
    batchId: b.id, itemId: i.id, itemCode: i.code, itemName: i.name, batchNo: b.batchNo, branchId: batchBranch(b.id), branchName: MOCK_BRANCH_NAMES[batchBranch(b.id)]!,
    expiryDate: stockDay(b.expiryInDays), daysToExpiry: b.expiryInDays, qty: b.qty.toFixed(4), mrp: money(b.mrp),
    landedCost: b.landedCost === undefined ? undefined : money(b.landedCost), value: b.landedCost === undefined ? undefined : money(b.landedCost * b.qty), status: b.status ?? "ACTIVE",
  }));
};
const inWindow = (r: ExpiryRow, w: string) => (w === "EXPIRED" ? r.daysToExpiry < 0 : r.daysToExpiry >= 0 && r.daysToExpiry <= Number(w));
const EXPIRY_ACTIONS = [
  { key: "RETURN_TO_SUPPLIER", available: false, reason: "Needs purchase returns (not built yet)." },
  { key: "DISCOUNT", available: false, reason: "Needs pricing and billing (not built yet)." },
  { key: "TRANSFER", available: false, reason: "Needs stock transfers (not built yet)." },
];
const expiryHandlers = [
  http.get(
    `${API}/stock/expiry`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.stock.view")) return denied();
      try {
        if (sessionStorage.getItem("meno.mock.expiry") === "error") return problem(500, "HTTP_500", "Server error.");
      } catch {
        // no sessionStorage: behave normally
      }
      const p = new URL(request.url).searchParams;
      const window = p.get("window") ?? String(EXPIRY_WINDOWS[0]);
      if (window !== "EXPIRED" && !EXPIRY_WINDOWS.map(String).includes(window)) return problem(400, "INVENTORY_EXPIRY_WINDOW_INVALID", "Choose one of the expiry windows.");
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const branchId = p.get("branchId");
      const rows = expiryRows().filter((r) => (!q || `${r.itemName} ${r.itemCode} ${r.batchNo}`.toLowerCase().includes(q)) && (!branchId || r.branchId === branchId));
      const summary = [...EXPIRY_WINDOWS.map(String), "EXPIRED"].map((w) => {
        const hit = rows.filter((r) => inWindow(r, w));
        const costed = hit.filter((r) => r.value !== undefined);
        return { window: w, batchCount: hit.length, qty: hit.reduce((n, r) => n + Number(r.qty), 0).toFixed(4), value: costed.length ? money(costed.reduce((n, r) => n + Number(r.value), 0)) : undefined };
      });
      const shown = rows.filter((r) => inWindow(r, window)).sort((a, b) => a.daysToExpiry - b.daysToExpiry || a.itemName.localeCompare(b.itemName));
      return HttpResponse.json({ window, windows: EXPIRY_WINDOWS, ...pageOf(shown, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])), summary, actions: EXPIRY_ACTIONS });
    }),
  ),
];

// ---- damaged stock bucket (MKT-04): approved damage write-offs per batch against live breakage claims
const DAMAGED_SEED = [
  { batchId: stockId(102), damaged: 5, claimed: 0, daysAgo: 2 },
  { batchId: stockId(201), damaged: 4, claimed: 4, daysAgo: 9 },
  { batchId: stockId(301), damaged: 2, claimed: 1, daysAgo: 20 },
];
const damagedRows = () =>
  DAMAGED_SEED.flatMap((d) => {
    const hit = stockItems().flatMap((i) => i.batches.map((b) => ({ i, b }))).find(({ b }) => b.id === d.batchId);
    if (!hit) return [];
    const { i, b } = hit;
    const branchId = batchBranch(b.id);
    return [{
      batchId: b.id, itemId: i.id, itemCode: i.code, itemName: i.name, branchId, branchName: MOCK_BRANCH_NAMES[branchId]!, batchNo: b.batchNo, expiryDate: stockDay(b.expiryInDays), unitCost: b.landedCost === undefined ? undefined : money(b.landedCost),
      damagedQty: d.damaged.toFixed(4), claimedQty: d.claimed.toFixed(4), unclaimedQty: Math.max(d.damaged - d.claimed, 0).toFixed(4),
      value: b.landedCost === undefined ? undefined : money(b.landedCost * d.damaged), lastDamagedAt: new Date(Date.now() - d.daysAgo * 86_400_000).toISOString(),
    }];
  });
const damagedHandlers = [
  http.get(
    `${API}/stock/damaged`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.adjustment.view")) return denied();
      try {
        if (sessionStorage.getItem("meno.mock.damaged") === "error") return problem(500, "HTTP_500", "Server error.");
      } catch {
        // no sessionStorage: behave normally
      }
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const branchId = p.get("branchId");
      const view = p.get("view") ?? "ALL";
      const empty = (() => {
        try {
          return sessionStorage.getItem("meno.mock.stock") === "empty";
        } catch {
          return false;
        }
      })();
      const rows = (empty ? [] : damagedRows()).filter((r) => (!q || `${r.itemName} ${r.itemCode} ${r.batchNo}`.toLowerCase().includes(q)) && (!branchId || r.branchId === branchId) && (view !== "UNCLAIMED" || Number(r.unclaimedQty) > 0));
      const costed = rows.filter((r) => r.value !== undefined);
      const totals = { damagedQty: rows.reduce((n, r) => n + Number(r.damagedQty), 0).toFixed(4), unclaimedQty: rows.reduce((n, r) => n + Number(r.unclaimedQty), 0).toFixed(4), value: money(costed.reduce((n, r) => n + Number(r.value), 0)) };
      return HttpResponse.json({ ...pageOf(rows, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])), totals });
    }),
  ),
];

// ---- stock adjustments
const ADJ_REASONS = [
  { code: "DAMAGE", label: "Damaged", direction: "DECREASE", sortOrder: 1 },
  { code: "THEFT", label: "Theft or loss", direction: "DECREASE", sortOrder: 2 },
  { code: "SAMPLE", label: "Sample given", direction: "DECREASE", sortOrder: 3 },
  { code: "FOUND", label: "Stock found", direction: "INCREASE", sortOrder: 4 },
  { code: "CORRECTION", label: "Count correction", direction: "ANY", sortOrder: 5 },
];
const ADJ_OTHER = { id: "00000000-0000-7000-8000-0000000000ef", name: "Priya Pharmacist" };
type MockAdjLine = { lineNo: number; batchId: string; qtyChange: string; qtyBefore?: string; qtyAfter?: string };
type MockAdjustment = { id: string; docNo: string; branchId: string; status: "PENDING_APPROVAL" | "APPROVED" | "REJECTED" | "CANCELLED"; reasonCode: string; note: string; createdBy: string; createdByName: string; createdAt: string; decidedBy?: string; decidedByName?: string; decidedAt?: string; decisionNote?: string; lines: MockAdjLine[]; version: number; tenantId?: string };
const adjAt = (hoursAgo: number) => new Date(Date.now() - hoursAgo * 3_600_000).toISOString();
const adjId = (n: number) => `00000000-0000-4000-8000-0000000a${String(n).padStart(4, "0")}`;
const mockAdjustments: MockAdjustment[] = [
  { id: adjId(4), docNo: "ADJ/26-27/000004", branchId: MOCK_BRANCH_MAIN, status: "PENDING_APPROVAL", reasonCode: "DAMAGE", note: "Strip soaked in the storeroom leak", createdBy: ADJ_OTHER.id, createdByName: ADJ_OTHER.name, createdAt: adjAt(2), lines: [{ lineNo: 1, batchId: stockId(102), qtyChange: "-5.0000" }, { lineNo: 2, batchId: stockId(103), qtyChange: "-15.0000" }], version: 0 },
  { id: adjId(3), docNo: "ADJ/26-27/000003", branchId: MOCK_BRANCH_MAIN, status: "APPROVED", reasonCode: "CORRECTION", note: "Shelf count was two strips short", createdBy: ADJ_OTHER.id, createdByName: ADJ_OTHER.name, createdAt: adjAt(30), decidedBy: "owner", decidedByName: "Test Owner", decidedAt: adjAt(28), decisionNote: "Checked on the shelf", lines: [{ lineNo: 1, batchId: stockId(301), qtyChange: "-2.0000", qtyBefore: "32.0000", qtyAfter: "30.0000" }], version: 1 },
  { id: adjId(2), docNo: "ADJ/26-27/000002", branchId: MOCK_BRANCH_MAIN, status: "REJECTED", reasonCode: "THEFT", note: "Missing bottle, not found on the CCTV", createdBy: ADJ_OTHER.id, createdByName: ADJ_OTHER.name, createdAt: adjAt(60), decidedBy: "owner", decidedByName: "Test Owner", decidedAt: adjAt(55), decisionNote: "Count again before writing it off", lines: [{ lineNo: 1, batchId: stockId(401), qtyChange: "-1.0000" }], version: 1 },
  { id: adjId(1), docNo: "ADJ/26-27/000001", branchId: MOCK_BRANCH_MAIN, status: "CANCELLED", reasonCode: "SAMPLE", note: "Sample for a doctor visit", createdBy: ADJ_OTHER.id, createdByName: ADJ_OTHER.name, createdAt: adjAt(90), decidedBy: ADJ_OTHER.id, decidedByName: ADJ_OTHER.name, decidedAt: adjAt(89), lines: [{ lineNo: 1, batchId: stockId(101), qtyChange: "-3.0000" }], version: 1 },
];
const adjIdem: Record<string, { hash: string; id: string }> = {};
const adjBatch = (id: string) => {
  for (const i of MOCK_STOCK_ITEMS) {
    const b = i.batches.find((x) => x.id === id);
    if (b) return { i, b };
  }
  return null;
};
const adjDocNo = () => `ADJ/26-27/${String(mockAdjustments.length + 1).padStart(6, "0")}`;
const adjSummary = (a: MockAdjustment) => ({
  id: a.id, docNo: a.docNo, branchId: a.branchId, branchName: MOCK_BRANCH_NAMES[a.branchId], status: a.status, reasonCode: a.reasonCode, reasonLabel: ADJ_REASONS.find((r) => r.code === a.reasonCode)?.label ?? a.reasonCode,
  note: a.note, createdBy: a.createdBy, createdByName: a.createdByName, createdAt: a.createdAt, decidedAt: a.decidedAt, lineCount: a.lines.length, updatedAt: a.decidedAt ?? a.createdAt, version: a.version,
});
const adjView = (a: MockAdjustment) => ({
  ...adjSummary(a), decidedBy: a.decidedBy, decidedByName: a.decidedByName, decisionNote: a.decisionNote,
  lines: a.lines.map((l) => {
    const f = adjBatch(l.batchId)!;
    return { id: `${a.id}-${l.lineNo}`, lineNo: l.lineNo, batchId: l.batchId, itemId: f.i.id, itemCode: f.i.code, itemName: f.i.name, batchNo: f.b.batchNo, expiryDate: stockDay(f.b.expiryInDays), mrp: money(f.b.mrp), qtyChange: l.qtyChange, qtyBefore: l.qtyBefore, qtyAfter: l.qtyAfter };
  }),
});
const adjField = (field: string, message: string) => problem(400, "COMMON_VALIDATION_FAILED", "Some details need a fix.", { errors: [{ field, message }] });
const canAdj = (u: MockUser, what: "view" | "create" | "approve") => permissionsOf(u).includes(`inventory.adjustment.${what}`);
const adjNote = (v: unknown) => (typeof v === "string" ? v.trim().replace(/\s+/g, " ") : "");
const ADJ_QTY = /^-?[0-9]{1,14}(\.[0-9]{1,4})?$/;
const adjHeaders = (a: MockAdjustment) => ({ ETag: `"${a.version}"` });

/** Common checks of a decision: found, If-Match present and current, still waiting. */
function adjDecisionGuard(a: MockAdjustment | undefined, request: Request): Response | null {
  if (!a) return problem(404, "INVENTORY_ADJUSTMENT_NOT_FOUND", "This stock adjustment doesn't exist.");
  if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
  if (mockSwitch("meno.mock.adjustments", "conflict") || ifMatchOf(request) !== a.version) return conflict();
  if (a.status !== "PENDING_APPROVAL") return problem(409, "INVENTORY_ADJUSTMENT_NOT_PENDING", "This adjustment was already decided or cancelled.");
  return null;
}
const adjustmentHandlers = [
  http.get(`${API}/stock-adjustment-reasons`, withAuth(({ user }) => (canAdj(user, "view") || canAdj(user, "create") ? HttpResponse.json({ items: ADJ_REASONS, page: 0, size: ADJ_REASONS.length, totalItems: ADJ_REASONS.length, totalPages: 1 }) : denied()))),
  http.get(
    `${API}/stock/batches/pick`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.stock.view") && !canAdj(user, "create")) return denied();
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const branchId = p.get("branchId");
      const expiredOnly = p.get("expiredOnly") === "true"; // expired (before today) and still in stock, like the API
      const all = stockItems()
        .flatMap((i) => i.batches.map((b) => ({ i, b })))
        .filter(({ i, b }) => (!q || `${i.name} ${i.code} ${b.batchNo}`.toLowerCase().includes(q)) && (!branchId || batchBranch(b.id) === branchId) && (!expiredOnly || (b.expiryInDays < 0 && b.qty > 0)))
        .sort((x, y) => x.i.name.localeCompare(y.i.name) || x.b.expiryInDays - y.b.expiryInDays)
        .map(({ i, b }) => ({
          batchId: b.id, itemId: i.id, itemCode: i.code, itemName: i.name, batchNo: b.batchNo, branchId: batchBranch(b.id), branchName: MOCK_BRANCH_NAMES[batchBranch(b.id)], expiryDate: stockDay(b.expiryInDays),
          daysToExpiry: b.expiryInDays, expiryState: expiryStateOf(b.expiryInDays), mrp: money(b.mrp), qty: b.qty.toFixed(4), status: b.status ?? "ACTIVE",
        }));
      return HttpResponse.json(pageOf(all, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "10"]])));
    }),
  ),
  http.get(
    `${API}/stock-adjustments`,
    withAuth(({ user, request }) => {
      if (!canAdj(user, "view")) return denied();
      if (mockSwitch("meno.mock.adjustments", "error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = p.get("status");
      const all = mockAdjustments
        .filter((a) => (!status || a.status === status) && (!q || `${a.docNo} ${a.note}`.toLowerCase().includes(q)))
        .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
        .map(adjSummary);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.get(
    `${API}/stock-adjustments/:id`,
    withAuth(({ user, params }) => {
      if (!canAdj(user, "view")) return denied();
      const a = mockAdjustments.find((x) => x.id === params.id);
      return a ? HttpResponse.json(adjView(a), { headers: adjHeaders(a) }) : problem(404, "INVENTORY_ADJUSTMENT_NOT_FOUND", "This stock adjustment doesn't exist.");
    }),
  ),
  http.post(
    `${API}/stock-adjustments`,
    withAuth(async ({ user, request }) => {
      if (!canAdj(user, "create")) return denied();
      const b = await body(request);
      const key = request.headers.get("Idempotency-Key") ?? "";
      const hash = JSON.stringify([b.reasonCode, adjNote(b.note), b.lines]);
      const seen = adjIdem[key];
      if (seen) {
        if (seen.hash !== hash) return problem(409, "INVENTORY_IDEMPOTENCY_KEY_REUSED", "This request was already sent with different details.");
        const first = mockAdjustments.find((x) => x.id === seen.id)!;
        return HttpResponse.json(adjView(first), { status: 201, headers: { ...adjHeaders(first), "Idempotent-Replayed": "true" } });
      }
      const note = adjNote(b.note);
      if (note.length < 3 || note.length > 200) return adjField("note", "Give a note of 3 to 200 characters.");
      const reason = ADJ_REASONS.find((r) => r.code === b.reasonCode);
      if (!reason) return problem(422, "INVENTORY_ADJUSTMENT_REASON_UNKNOWN", "This reason isn't one of the stock adjustment reasons.");
      const lines = Array.isArray(b.lines) ? (b.lines as { batchId?: string; qtyChange?: string }[]) : [];
      if (lines.length < 1 || lines.length > 100) return adjField("lines", "Add 1 to 100 lines.");
      for (const [i, l] of lines.entries()) if (typeof l.qtyChange !== "string" || !ADJ_QTY.test(l.qtyChange)) return adjField(`lines[${i}].qtyChange`, "Use a number with up to 4 decimals, like -3 or 12.5.");
      const found = lines.map((l) => ({ l, f: adjBatch(String(l.batchId)) }));
      const missing = found.find((x) => !x.f);
      if (missing) return problem(404, "INVENTORY_BATCH_NOT_FOUND", "This batch doesn't exist.");
      if (new Set(lines.map((l) => l.batchId)).size !== lines.length) return problem(422, "INVENTORY_ADJUSTMENT_DUPLICATE_BATCH", "Each batch can appear once on an adjustment.");
      const branches = new Set(found.map((x) => batchBranch(x.f!.b.id)));
      if (branches.size > 1) return problem(422, "INVENTORY_ADJUSTMENT_MIXED_BRANCHES", "All batches of one adjustment must be in the same branch.");
      for (const { l, f } of found) {
        const change = Number(l.qtyChange);
        if (change === 0) return adjField("lines[0].qtyChange", "Enter a change other than zero.");
        if (reason.direction === "DECREASE" && change > 0) return problem(422, "INVENTORY_ADJUSTMENT_DIRECTION_MISMATCH", `The reason "${reason.label}" takes stock out, so use a negative number.`);
        if (reason.direction === "INCREASE" && change < 0) return problem(422, "INVENTORY_ADJUSTMENT_DIRECTION_MISMATCH", `The reason "${reason.label}" adds stock, so use a positive number.`);
        if (change > 0 && (f!.b.status && f!.b.status !== "ACTIVE" || f!.b.expiryInDays < 0)) return problem(422, "INVENTORY_ADJUSTMENT_INCREASE_NOT_ALLOWED", `Stock can't be added to batch ${f!.b.batchNo}: it has expired or is not active.`);
        if (change < 0 && -change > f!.b.qty) return problem(409, "INVENTORY_NEGATIVE_NOT_ALLOWED", `Batch ${f!.b.batchNo} has only ${f!.b.qty} on hand, so ${-change} can't be taken out.`);
      }
      if (mockSwitch("meno.mock.adjustments", "no-series")) return problem(409, "TENANCY_NUMBER_SERIES_MISSING", "No number series.");
      if (mockSwitch("meno.mock.adjustments", "fy-closed")) return problem(409, "INVENTORY_FINANCIAL_YEAR_NOT_OPEN", "No financial year is open.");
      const other = mockSwitch("meno.mock.adjustments", "other");
      const doc: MockAdjustment = {
        id: newId(), docNo: adjDocNo(), branchId: [...branches][0]!, status: "PENDING_APPROVAL", reasonCode: reason.code, note,
        createdBy: other ? ADJ_OTHER.id : user.id, createdByName: other ? ADJ_OTHER.name : user.fullName, createdAt: new Date().toISOString(),
        lines: lines.map((l, i) => ({ lineNo: i + 1, batchId: String(l.batchId), qtyChange: Number(l.qtyChange).toFixed(4) })), version: 0,
      };
      mockAdjustments.unshift(doc);
      adjIdem[key] = { hash, id: doc.id };
      return HttpResponse.json(adjView(doc), { status: 201, headers: adjHeaders(doc) });
    }),
  ),
  http.post(
    `${API}/stock-adjustments/:id/approve`,
    withAuth(async ({ user, params, request }) => {
      if (!canAdj(user, "approve")) return denied();
      const a = mockAdjustments.find((x) => x.id === params.id);
      const guard = adjDecisionGuard(a, request);
      if (guard) return guard;
      if (a!.createdBy === user.id) return problem(403, "INVENTORY_ADJUSTMENT_SELF_APPROVAL", "You wrote this adjustment, so someone else has to approve it.");
      const note = adjNote((await request.json().catch(() => ({}))).decisionNote);
      if (note && (note.length < 3 || note.length > 200)) return adjField("decisionNote", "Give a note of 3 to 200 characters.");
      const targets = a!.lines.map((l) => ({ l, f: adjBatch(l.batchId)! }));
      const short = targets.find(({ l, f }) => Number(l.qtyChange) < 0 && (mockSwitch("meno.mock.adjustments", "stale-stock") || -Number(l.qtyChange) > f.b.qty));
      if (short) return problem(409, "INVENTORY_NEGATIVE_NOT_ALLOWED", `Batch ${short.f.b.batchNo} no longer has enough stock: ${short.f.b.qty} on hand now.`);
      for (const { l, f } of targets) {
        l.qtyBefore = f.b.qty.toFixed(4);
        f.b.qty += Number(l.qtyChange);
        l.qtyAfter = f.b.qty.toFixed(4);
      }
      Object.assign(a!, { status: "APPROVED", decidedBy: user.id, decidedByName: user.fullName, decidedAt: new Date().toISOString(), decisionNote: note || undefined, version: a!.version + 1 });
      return HttpResponse.json(adjView(a!), { headers: adjHeaders(a!) });
    }),
  ),
  http.post(
    `${API}/stock-adjustments/:id/reject`,
    withAuth(async ({ user, params, request }) => {
      if (!canAdj(user, "approve")) return denied();
      const a = mockAdjustments.find((x) => x.id === params.id);
      const guard = adjDecisionGuard(a, request);
      if (guard) return guard;
      if (a!.createdBy === user.id) return problem(403, "INVENTORY_ADJUSTMENT_SELF_APPROVAL", "You wrote this adjustment, so someone else has to reject it.");
      const note = adjNote((await request.json().catch(() => ({}))).decisionNote);
      if (note.length < 3 || note.length > 200) return adjField("decisionNote", "Give a note of 3 to 200 characters.");
      Object.assign(a!, { status: "REJECTED", decidedBy: user.id, decidedByName: user.fullName, decidedAt: new Date().toISOString(), decisionNote: note, version: a!.version + 1 });
      return HttpResponse.json(adjView(a!), { headers: adjHeaders(a!) });
    }),
  ),
  http.post(
    `${API}/stock-adjustments/:id/cancel`,
    withAuth(({ user, params, request }) => {
      if (!canAdj(user, "create")) return denied();
      const a = mockAdjustments.find((x) => x.id === params.id);
      const guard = adjDecisionGuard(a, request);
      if (guard) return guard;
      if (a!.createdBy !== user.id) return problem(403, "INVENTORY_ADJUSTMENT_CREATOR_ONLY", "Only the person who wrote this adjustment can cancel it.");
      Object.assign(a!, { status: "CANCELLED", decidedBy: user.id, decidedByName: user.fullName, decidedAt: new Date().toISOString(), version: a!.version + 1 });
      return HttpResponse.json(adjView(a!), { headers: adjHeaders(a!) });
    }),
  ),
];

// ---- racks
type MockRack = { id: string; branchId: string; code: string; name: string; note?: string; active: boolean; updatedAt: string; version: number };
const rackAt = (n: number) => new Date(Date.UTC(2026, 10, 20) + n * 3_600_000).toISOString();
const mockRacks: MockRack[] = [
  { id: "00000000-0000-4000-8000-0000000c0001", branchId: MOCK_BRANCH_MAIN, code: "A-01", name: "Front shelf", note: "Fast-moving tablets", active: true, updatedAt: rackAt(1), version: 0 },
  { id: "00000000-0000-4000-8000-0000000c0002", branchId: MOCK_BRANCH_MAIN, code: "A-02", name: "Counter drawer", active: true, updatedAt: rackAt(2), version: 0 },
  { id: "00000000-0000-4000-8000-0000000c0003", branchId: MOCK_BRANCH_MAIN, code: "FRIDGE", name: "Cold chain fridge", note: "2 to 8 degrees", active: true, updatedAt: rackAt(3), version: 0 },
  { id: "00000000-0000-4000-8000-0000000c0004", branchId: MOCK_BRANCH_ANNA, code: "B-01", name: "Back store", active: true, updatedAt: rackAt(4), version: 0 },
  { id: "00000000-0000-4000-8000-0000000c0005", branchId: MOCK_BRANCH_MAIN, code: "OLD-9", name: "Old shelf", note: "Removed in the refit", active: false, updatedAt: rackAt(5), version: 1 },
];
const rackView = (r: MockRack) => ({ id: r.id, branchId: r.branchId, branchName: MOCK_BRANCH_NAMES[r.branchId], code: r.code, name: r.name, note: r.note, active: r.active, updatedAt: r.updatedAt, version: r.version });
const canRack = (u: MockUser, manage = false) => permissionsOf(u).includes(manage ? "catalog.rack.manage" : "catalog.rack.view");
/** The values to store, or the Problem answer, following RackService and RackController. */
function checkRack(b: Json, branchId: string, exceptId?: string) {
  const code = str(b.code)?.toUpperCase();
  const name = str(b.name)?.replace(/\s+/g, " ");
  const note = str(b.note)?.replace(/\s+/g, " ");
  if (!code || !/^[A-Z0-9/-]{1,20}$/.test(code)) return adjField("code", "Use 1 to 20 letters, digits, hyphens or slashes.");
  if (!name || name.length > 80) return adjField("name", "Enter the rack name (up to 80 characters).");
  if (note && note.length > 200) return adjField("note", "Use up to 200 characters.");
  if (mockRacks.some((r) => r.id !== exceptId && r.branchId === branchId && r.code === code)) return problem(409, "CATALOG_RACK_CODE_TAKEN", "This branch already has a rack with this code.");
  return { code, name, note, active: b.active !== false };
}
const rackHandlers = [
  http.get(
    `${API}/racks`,
    withAuth(({ user, request }) => {
      if (!canRack(user)) return denied();
      if (mockSwitch("meno.mock.racks", "error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      const active = p.get("active");
      const branchId = p.get("branchId");
      if (branchId && !MOCK_BRANCH_NAMES[branchId]) return problem(404, "CATALOG_BRANCH_NOT_FOUND", "This branch doesn't exist.");
      const all = mockRacks
        .filter((r) => (!q || `${r.code} ${r.name}`.toLowerCase().includes(q)) && (active == null || r.active === (active === "true")) && (!branchId || r.branchId === branchId))
        .sort((a, b) => a.code.localeCompare(b.code))
        .map(rackView);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.post(
    `${API}/racks`,
    withAuth(async ({ user, request }) => {
      if (!canRack(user, true)) return denied();
      const b = await body(request);
      const branchId = str(b.branchId) ?? "";
      if (!MOCK_BRANCH_NAMES[branchId]) return problem(404, "CATALOG_BRANCH_NOT_FOUND", "This branch doesn't exist.");
      const checked = checkRack(b, branchId);
      if (checked instanceof Response) return checked;
      const rack: MockRack = { id: newId(), branchId, ...checked, active: true, updatedAt: new Date().toISOString(), version: 0 };
      mockRacks.push(rack);
      return HttpResponse.json(rackView(rack), { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/racks/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canRack(user, true)) return denied();
      const rack = mockRacks.find((r) => r.id === params.id);
      if (!rack) return problem(404, "CATALOG_RACK_NOT_FOUND", "This rack doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== rack.version) return conflict();
      const checked = checkRack(await body(request), rack.branchId, rack.id);
      if (checked instanceof Response) return checked;
      const same = (["code", "name", "note", "active"] as const).every((k) => checked[k] === rack[k]);
      if (!same) Object.assign(rack, checked, { updatedAt: new Date().toISOString(), version: rack.version + 1 });
      return HttpResponse.json(rackView(rack), { headers: { ETag: `"${rack.version}"` } });
    }),
  ),
];

// ---- batch categories (IJX-03): synthetic. Starts EMPTY, like the real API (the pharmacy makes its own). E2E / dev switches, sessionStorage
// (comma separated): "meno.mock.batchcategories" = "sample" (a few categories, one inactive, to look at) / "many" (60 more, to test paging) /
// "conflict" (the next change answers a version conflict) / "error" (the list answers 500).
type MockBatchCategory = { id: string; code: string; name: string; description?: string; active: boolean; updatedAt: string; version: number; key?: string };
const mockBatchCategories: MockBatchCategory[] = [];
let batchCategoriesSeeded = false;
const bcAt = (n: number) => new Date(Date.UTC(2026, 11, 1) + n * 3_600_000).toISOString();
const bcId = (n: number) => `00000000-0000-4000-8000-0000000f${String(n).padStart(4, "0")}`;
/** Sample rows are loaded once, when the switch is on at the first request. */
function seedBatchCategories() {
  if (batchCategoriesSeeded) return;
  batchCategoriesSeeded = true;
  if (mockSwitch("meno.mock.batchcategories", "sample")) {
    mockBatchCategories.push(
      { id: bcId(1), code: "COLD-CHAIN", name: "Cold chain", description: "Keep at 2 to 8 degrees", active: true, updatedAt: bcAt(1), version: 0 },
      { id: bcId(2), code: "HIGH-VALUE", name: "High value", description: "Locked cabinet", active: true, updatedAt: bcAt(2), version: 0 },
      { id: bcId(3), code: "NARCOTIC", name: "Narcotics", active: true, updatedAt: bcAt(3), version: 0 },
      { id: bcId(4), code: "OLD-GROUP", name: "Old group", description: "No longer used", active: false, updatedAt: bcAt(4), version: 1 },
    );
  }
  if (mockSwitch("meno.mock.batchcategories", "many")) {
    for (let n = 0; n < 60; n++) mockBatchCategories.push({ id: bcId(100 + n), code: `GROUP-${String(n).padStart(2, "0")}`, name: `Sample group ${String(n).padStart(2, "0")}`, active: true, updatedAt: bcAt(100 + n), version: 0 });
  }
}
const bcView = (c: MockBatchCategory) => ({ id: c.id, code: c.code, name: c.name, description: c.description, active: c.active, updatedAt: c.updatedAt, version: c.version });
const canBc = (u: MockUser, manage = false) => permissionsOf(u).includes(manage ? "inventory.batchcategory.manage" : "inventory.batchcategory.view");
const bcKey = (name: string) => name.replace(/\s/g, "").toLowerCase();
/** The values to store, or the Problem answer, following BatchCategoryService and BatchCategoryController. */
function checkBatchCategory(b: Json, withCode: boolean, exceptId?: string) {
  const code = withCode ? str(b.code)?.toUpperCase() : undefined;
  const name = str(b.name)?.replace(/\s+/g, " ");
  const description = str(b.description)?.replace(/\s+/g, " ");
  if (withCode && (!code || !/^[A-Z0-9/_-]{1,30}$/.test(code))) return adjField("code", "Use 1 to 30 letters, digits, hyphens, underscores or slashes.");
  if (!name || name.length > 100) return adjField("name", "Enter the category name (up to 100 characters).");
  if (description && description.length > 300) return adjField("description", "Use up to 300 characters.");
  if (withCode && mockBatchCategories.some((c) => c.code === code)) return problem(409, "INVENTORY_BATCH_CATEGORY_CODE_TAKEN", "A batch category with this code already exists.");
  if (mockBatchCategories.some((c) => c.id !== exceptId && bcKey(c.name) === bcKey(name))) return problem(409, "INVENTORY_BATCH_CATEGORY_NAME_TAKEN", "A batch category with this name already exists.");
  return { code, name, description: description || undefined };
}
const batchCategoryHandlers = [
  http.get(
    `${API}/batch-categories`,
    withAuth(({ user, request }) => {
      if (!canBc(user)) return denied();
      if (mockSwitch("meno.mock.batchcategories", "error")) return problem(500, "HTTP_500", "Server error.");
      seedBatchCategories();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      const active = p.get("active");
      const matching = mockBatchCategories.filter((c) => !q || `${c.code} ${c.name}`.toLowerCase().includes(q));
      const all = matching.filter((c) => active == null || c.active === (active === "true")).sort((a, b) => a.name.toLowerCase().localeCompare(b.name.toLowerCase()));
      const counts = { activeCount: matching.filter((c) => c.active).length, inactiveCount: matching.filter((c) => !c.active).length };
      return HttpResponse.json({ ...pageOf(all.map(bcView), p), counts });
    }),
  ),
  http.get(
    `${API}/batch-categories/:id`,
    withAuth(({ user, params }) => {
      if (!canBc(user)) return denied();
      seedBatchCategories();
      const c = mockBatchCategories.find((x) => x.id === params.id);
      if (!c) return problem(404, "INVENTORY_BATCH_CATEGORY_NOT_FOUND", "This batch category doesn't exist.");
      return HttpResponse.json(bcView(c), { headers: { ETag: `"${c.version}"` } });
    }),
  ),
  http.post(
    `${API}/batch-categories`,
    withAuth(async ({ user, request }) => {
      if (!canBc(user, true)) return denied();
      seedBatchCategories();
      const b = await body(request);
      const key = request.headers.get("Idempotency-Key") ?? undefined;
      const earlier = key ? mockBatchCategories.find((c) => c.key === key) : undefined;
      if (earlier) {
        if (earlier.code !== str(b.code)?.toUpperCase()) return problem(422, "COMMON_IDEMPOTENCY_MISMATCH", "This request key was already used for a different batch category.");
        return HttpResponse.json(bcView(earlier), { headers: { ETag: `"${earlier.version}"`, "Idempotent-Replayed": "true" } });
      }
      const checked = checkBatchCategory(b, true);
      if (checked instanceof Response) return checked;
      const c: MockBatchCategory = { id: newId(), code: checked.code ?? "", name: checked.name ?? "", description: checked.description, active: true, updatedAt: new Date().toISOString(), version: 0, key };
      mockBatchCategories.push(c);
      return HttpResponse.json(bcView(c), { status: 201, headers: { ETag: '"0"', Location: `/api/v1/batch-categories/${c.id}` } });
    }),
  ),
  http.put(
    `${API}/batch-categories/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canBc(user, true)) return denied();
      seedBatchCategories();
      const c = mockBatchCategories.find((x) => x.id === params.id);
      if (!c) return problem(404, "INVENTORY_BATCH_CATEGORY_NOT_FOUND", "This batch category doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== c.version) return conflict();
      if (mockSwitch("meno.mock.batchcategories", "conflict")) {
        // Someone else saved first: the stored version moves on, so reloading shows a current one.
        c.version += 1;
        return conflict();
      }
      const b = await body(request);
      if (typeof b.active !== "boolean") return adjField("active", "must not be null");
      const checked = checkBatchCategory(b, false, c.id);
      if (checked instanceof Response) return checked;
      const same = checked.name === c.name && checked.description === c.description && b.active === c.active;
      if (!same) Object.assign(c, { name: checked.name, description: checked.description, active: b.active, updatedAt: new Date().toISOString(), version: c.version + 1 });
      return HttpResponse.json(bcView(c), { headers: { ETag: `"${c.version}"` } });
    }),
  ),
];
// ---- bundles / kits (CAT-26): synthetic, over the medicines above. Switch (sessionStorage, comma separated): "meno.mock.bundles" =
// "error" (the list fails) / "empty" (no bundles) / "conflict" (saving answers a version conflict) / "many" (30 more bundles, to test paging).
type MockBundle = { id: string; code?: string; name: string; barcode?: string; active: boolean; components: { itemId: string; qty: string }[]; updatedAt: string; version: number };
const bundleId = (n: number) => `00000000-0000-4000-8000-0000000d${String(n).padStart(4, "0")}`;
const bundleAt = (n: number) => new Date(Date.UTC(2026, 11, 1) + n * 3_600_000).toISOString();
const itemRef = (n: number) => `00000000-0000-7000-8000-${String(n).padStart(12, "0")}`;
const mockBundles: MockBundle[] = [
  { id: bundleId(1), code: "COLD-KIT", name: "Cold and flu kit", barcode: "8900000100011", active: true, components: [{ itemId: itemRef(1), qty: "1" }, { itemId: itemRef(4), qty: "1" }, { itemId: itemRef(6), qty: "2" }], updatedAt: bundleAt(1), version: 0 },
  { id: bundleId(2), name: "Fever care kit", active: true, components: [{ itemId: itemRef(1), qty: "2" }, { itemId: itemRef(6), qty: "0.5" }], updatedAt: bundleAt(2), version: 0 },
  { id: bundleId(3), code: "OLD-TRAVEL", name: "Old travel kit", active: false, components: [{ itemId: itemRef(8), qty: "1" }, { itemId: itemRef(6), qty: "1" }], updatedAt: bundleAt(3), version: 1 },
];
const BUNDLE_LIMITS = { minComponents: 2, maxComponents: 20, nameMax: 200, codeMax: 30 };
const allBundles = (): MockBundle[] => {
  if (mockSwitch("meno.mock.bundles", "empty")) return [];
  const extra: MockBundle[] = mockSwitch("meno.mock.bundles", "many")
    ? Array.from({ length: 30 }, (_, n) => ({ id: bundleId(100 + n), name: `Sample kit ${String(n + 1).padStart(2, "0")}`, active: true, components: [{ itemId: itemRef(1), qty: "1" }, { itemId: itemRef(4), qty: "1" }], updatedAt: bundleAt(100 + n), version: 0 }))
    : [];
  return [...mockBundles, ...extra];
};
const bundleView = (b: MockBundle) => ({
  id: b.id,
  code: b.code,
  name: b.name,
  barcode: b.barcode,
  active: b.active,
  components: b.components.map((c) => {
    const it = mockItems().find((i) => i.id === c.itemId);
    return { itemId: c.itemId, itemName: it?.name ?? "", itemCode: it?.code, itemActive: it ? it.active !== false : false, itemDiscontinued: Boolean(it?.discontinuedAt), qty: c.qty };
  }),
  updatedAt: b.updatedAt,
  version: b.version,
});
const canBundle = (u: MockUser, manage = false) => permissionsOf(u).includes(manage ? "catalog.bundle.manage" : "catalog.bundle.view");
const bundleQtyOk = (v: string) => /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,4})?$/.test(v) && /[1-9]/.test(v);
const bundleField = (code: string, status: number, field: string, detail: string) => problem(status, code, detail, { field });
/** The values to store, or the Problem answer, following BundleService and BundleController. */
function checkBundle(b: Json, existing?: MockBundle) {
  const name = tidyName(typeof b.name === "string" ? b.name : "");
  const code = str(b.code);
  const barcode = str(b.barcode);
  if (!name || name.length > 200) return adjField("name", "Enter the bundle name.");
  if (code && !/^[A-Za-z0-9._/-]{1,30}$/.test(code)) return adjField("code", "Use 1 to 30 letters, digits, dots, hyphens, underscores or slashes.");
  if (barcode && !/^[A-Za-z0-9._/-]{3,48}$/.test(barcode)) return adjField("barcode", "Use 3 to 48 letters, digits, dots, hyphens, underscores or slashes.");
  const rows = Array.isArray(b.components) ? (b.components as Json[]) : [];
  const components: { itemId: string; qty: string }[] = [];
  for (const [i, r] of rows.entries()) {
    const qty = typeof r.qty === "string" ? r.qty.trim() : "";
    if (!bundleQtyOk(qty)) return bundleField("CATALOG_BUNDLE_QTY_INVALID", 400, `components[${i}].qty`, "Enter a quantity above 0 and below 100000, with up to 4 decimals.");
    const itemId = typeof r.itemId === "string" ? r.itemId : "";
    if (components.some((c) => c.itemId === itemId)) return bundleField("CATALOG_BUNDLE_COMPONENT_DUPLICATE", 422, `components[${i}].itemId`, "A medicine can be in a bundle only once. Change its quantity instead.");
    components.push({ itemId, qty: String(Number(qty)) });
  }
  if (components.length < BUNDLE_LIMITS.minComponents) return bundleField("CATALOG_BUNDLE_COMPONENTS_COUNT", 422, "components", `A bundle needs at least ${BUNDLE_LIMITS.minComponents} different medicines.`);
  if (components.length > BUNDLE_LIMITS.maxComponents) return bundleField("CATALOG_BUNDLE_COMPONENTS_COUNT", 422, "components", `A bundle can have at most ${BUNDLE_LIMITS.maxComponents} medicines.`);
  // Only components that are new are checked for being usable (so an old, since-deactivated one can stay).
  const kept = new Set(existing && existing.active ? existing.components.map((c) => c.itemId) : []);
  for (const [i, c] of components.entries()) {
    if (kept.has(c.itemId)) continue;
    const it = mockItems().find((x) => x.id === c.itemId);
    const field = `components[${i}].itemId`;
    if (!it) return bundleField("CATALOG_BUNDLE_COMPONENT_INVALID", 422, field, "This medicine doesn't exist.");
    if (it.active === false) return bundleField("CATALOG_BUNDLE_COMPONENT_INVALID", 422, field, `${it.name} is inactive, so it can't be part of a bundle.`);
    if (it.discontinuedAt) return bundleField("CATALOG_BUNDLE_COMPONENT_INVALID", 422, field, `${it.name} is discontinued, so it can't be part of a bundle.`);
  }
  const others = allBundles().filter((x) => x.id !== existing?.id);
  if (others.some((x) => x.name.toLowerCase() === name.toLowerCase())) return bundleField("CATALOG_BUNDLE_NAME_TAKEN", 409, "name", "Another bundle already has this name.");
  if (code && (others.some((x) => x.code?.toLowerCase() === code.toLowerCase()) || mockItems().some((x) => x.code?.toLowerCase() === code.toLowerCase()))) return bundleField("CATALOG_BUNDLE_CODE_TAKEN", 409, "code", "A bundle or medicine already uses this code.");
  if (barcode && others.some((x) => x.barcode?.toLowerCase() === barcode.toLowerCase())) return bundleField("CATALOG_BUNDLE_BARCODE_TAKEN", 409, "barcode", "A bundle or medicine already uses this barcode.");
  return { name, code, barcode, components };
}
const bundleHandlers = [
  http.get(`${API}/item-bundles/options`, withAuth(({ user }) => (canBundle(user) ? HttpResponse.json(BUNDLE_LIMITS) : denied()))),
  http.get(
    `${API}/item-bundles/by-item/:itemId`,
    withAuth(({ user, params }) => {
      if (!canBundle(user)) return denied();
      const itemId = String(params.itemId);
      if (!mockItems().some((i) => i.id === itemId)) return problem(404, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      return HttpResponse.json({ itemId, items: allBundles().filter((b) => b.active && b.components.some((c) => c.itemId === itemId)).map((b) => ({ id: b.id, name: b.name, code: b.code })) });
    }),
  ),
  http.get(
    `${API}/item-bundles`,
    withAuth(({ user, request }) => {
      if (!canBundle(user)) return denied();
      if (mockSwitch("meno.mock.bundles", "error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      const active = p.get("active");
      const names = (b: MockBundle) => b.components.map((c) => mockItems().find((i) => i.id === c.itemId)?.name ?? "");
      const found = allBundles().filter((b) => !q || [b.name, b.code ?? "", b.barcode ?? "", ...names(b)].some((t) => t.toLowerCase().includes(q)));
      const counts = { active: found.filter((b) => b.active).length, inactive: found.filter((b) => !b.active).length };
      const rows = found
        .filter((b) => active == null || b.active === (active === "true"))
        .sort((a, b) => Number(b.name.toLowerCase().startsWith(q)) - Number(a.name.toLowerCase().startsWith(q)) || a.name.localeCompare(b.name))
        .map(bundleView);
      return HttpResponse.json({ ...pageOf(rows, new URLSearchParams([["size", "25"], ...p.entries()])), counts });
    }),
  ),
  http.get(
    `${API}/item-bundles/:id`,
    withAuth(({ user, params }) => {
      if (!canBundle(user)) return denied();
      const b = allBundles().find((x) => x.id === params.id);
      return b ? HttpResponse.json(bundleView(b), { headers: { ETag: `"${b.version}"` } }) : problem(404, "CATALOG_BUNDLE_NOT_FOUND", "This bundle doesn't exist.");
    }),
  ),
  http.post(
    `${API}/item-bundles`,
    withAuth(async ({ user, request }) => {
      if (!canBundle(user, true)) return denied();
      const b = await body(request);
      const checked = checkBundle(b);
      if (checked instanceof Response) return checked;
      const created: MockBundle = { id: newId(), ...checked, active: true, updatedAt: new Date().toISOString(), version: 0 };
      mockBundles.push(created);
      return HttpResponse.json(bundleView(created), { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/item-bundles/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canBundle(user, true)) return denied();
      const current = mockBundles.find((x) => x.id === params.id);
      if (!current) return problem(404, "CATALOG_BUNDLE_NOT_FOUND", "This bundle doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== current.version || mockSwitch("meno.mock.bundles", "conflict")) return conflict();
      const b = await body(request);
      const active = b.active !== false;
      // Making an inactive bundle active again checks every component, like the API.
      const checked = checkBundle(b, !current.active && active ? { ...current, components: [] } : current);
      if (checked instanceof Response) return checked;
      const same = checked.name === current.name && checked.code === current.code && checked.barcode === current.barcode && active === current.active && JSON.stringify(checked.components) === JSON.stringify(current.components);
      if (!same) Object.assign(current, { ...checked, active, updatedAt: new Date().toISOString(), version: current.version + 1 });
      return HttpResponse.json(bundleView(current), { headers: { ETag: `"${current.version}"` } });
    }),
  ),
];

// ---- low stock + reorder levels (INV-06), stock valuation (INV-10), stock reconciliation (INV-12): synthetic, over the stock above.
// E2E / dev switches, sessionStorage (comma separated): "meno.mock.lowstock" = "empty" (no levels set) / "many" (60 more levels, to test paging) /
// "conflict" (changing or removing a level answers a version conflict) / "error"; "meno.mock.valuation" = "empty" (no stock) / "many" (60 medicines) /
// "error"; "meno.mock.reconciliation" = "clean" (no drift) / "empty" (no batches, no runs) / "many" (60 batches differ) / "error" / "run-error" (Run check fails).
type MockLevel = { id: string; itemId: string; branchId: string; minQty: string; maxQty?: string; reorderQty?: string; updatedAt: string; version: number };
const levelId = (n: number) => `00000000-0000-4000-8000-0000000e${String(n).padStart(4, "0")}`;
const levelAt = (n: number) => new Date(Date.UTC(2026, 10, 25) + n * 3_600_000).toISOString();
const mockLevels: MockLevel[] = [
  { id: levelId(1), itemId: stockId(1), branchId: MOCK_BRANCH_MAIN, minQty: "200.0000", maxQty: "500.0000", updatedAt: levelAt(1), version: 0 },
  { id: levelId(2), itemId: stockId(2), branchId: MOCK_BRANCH_MAIN, minQty: "100.0000", reorderQty: "50.0000", updatedAt: levelAt(2), version: 0 },
  { id: levelId(3), itemId: stockId(3), branchId: MOCK_BRANCH_MAIN, minQty: "20.0000", updatedAt: levelAt(3), version: 0 },
  { id: levelId(4), itemId: stockId(4), branchId: MOCK_BRANCH_MAIN, minQty: "10.0000", maxQty: "40.0000", updatedAt: levelAt(4), version: 0 },
  { id: levelId(5), itemId: stockId(5), branchId: MOCK_BRANCH_ANNA, minQty: "50.0000", updatedAt: levelAt(5), version: 0 },
  { id: levelId(6), itemId: stockId(1), branchId: MOCK_BRANCH_ANNA, minQty: "20.0000", maxQty: "100.0000", updatedAt: levelAt(6), version: 0 },
  { id: levelId(7), itemId: stockId(4), branchId: MOCK_BRANCH_ANNA, minQty: "5.0000", updatedAt: levelAt(7), version: 0 },
];
const canLevel = (u: MockUser, manage = false) => permissionsOf(u).includes(manage ? "inventory.reorder.manage" : "inventory.lowstock.view") || (!manage && permissionsOf(u).includes("inventory.reorder.manage"));
const itemInfo = (itemId: string): { code: string; name: string } | undefined => {
  const s = MOCK_STOCK_ITEMS.find((i) => i.id === itemId);
  if (s) return { code: s.code, name: s.name };
  const c = mockItems().find((i) => i.id === itemId);
  return c ? { code: c.code ?? "", name: c.name } : undefined;
};
const allLevels = (): MockLevel[] => {
  if (mockSwitch("meno.mock.lowstock", "empty")) return [];
  const extra: MockLevel[] = mockSwitch("meno.mock.lowstock", "many") ? Array.from({ length: 60 }, (_, n) => ({ id: levelId(100 + n), itemId: stockId(3000 + n), branchId: MOCK_BRANCH_MAIN, minQty: "10.0000", reorderQty: "20.0000", updatedAt: levelAt(100 + n), version: 0 })) : [];
  return [...mockLevels, ...extra];
};
const levelItem = (l: MockLevel) => itemInfo(l.itemId) ?? { code: `MED-${l.itemId.slice(-4)}`, name: `Sample Level ${l.itemId.slice(-4)}` };
const levelView = (l: MockLevel) => ({ id: l.id, itemId: l.itemId, itemCode: levelItem(l).code, itemName: levelItem(l).name, branchId: l.branchId, branchName: MOCK_BRANCH_NAMES[l.branchId], minQty: l.minQty, maxQty: l.maxQty, reorderQty: l.reorderQty, updatedAt: l.updatedAt, version: l.version });
const onHandAt = (itemId: string, branchId: string) => stockItems().find((i) => i.id === itemId)?.batches.filter((b) => batchBranch(b.id) === branchId).reduce((n, b) => n + b.qty, 0) ?? 0;
/** The Low stock rows (OUT first, then by name) with the API's state and suggested order rules. */
function lowStockLines() {
  return allLevels()
    .map((l) => {
      const onHand = onHandAt(l.itemId, l.branchId);
      const min = Number(l.minQty);
      const state = onHand <= 0 ? "OUT" : onHand <= min ? "LOW" : "OK";
      const suggested = state === "OK" ? undefined : l.maxQty ? Math.max(0, Number(l.maxQty) - onHand).toFixed(4) : l.reorderQty;
      return { itemId: l.itemId, itemCode: levelItem(l).code, itemName: levelItem(l).name, branchId: l.branchId, branchName: MOCK_BRANCH_NAMES[l.branchId], onHandQty: onHand.toFixed(4), minQty: l.minQty, maxQty: l.maxQty, reorderQty: l.reorderQty, suggestedOrderQty: suggested, state };
    })
    .sort((a, b) => Number(b.state === "OUT") - Number(a.state === "OUT") || a.itemName.localeCompare(b.itemName));
}
// ---- non-moving stock (INV-13): fixed rows, filtered like the API.
const NON_MOVING_ROWS = [
  { itemId: "00000000-0000-4000-8000-0000000000d1", itemCode: "MED-9001", itemName: "Old Cough Syrup", branchId: MOCK_BRANCH_MAIN, classification: "DEAD", onHand: "40", value: "1200.00", daysHeld: 400, daysSinceLastSale: 260, soldInWindow: "0" },
  { itemId: "00000000-0000-4000-8000-0000000000d2", itemCode: "MED-9002", itemName: "Slow Vitamin C", branchId: MOCK_BRANCH_MAIN, classification: "SLOW", onHand: "100", value: "800.00", daysHeld: 300, daysSinceLastSale: 5, soldInWindow: "45", daysOfCover: "200" },
];
const nonMovingHandlers = [
  http.get(`${API}/stock/non-moving`, (info) => {
    if (wantsCsv(info.request)) return undefined; // the CSV handler answers
    return withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.nonmoving.view")) return denied();
      if (mockSwitch("meno.mock.nonmoving", "error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const cls = p.get("class");
      if (cls && cls !== "DEAD" && cls !== "SLOW") return invalid("INVENTORY_NONMOVING_CLASS_INVALID", "Class must be DEAD or SLOW.");
      for (const [k, min, max] of [["deadDays", 30, 1095], ["coverDays", 30, 3650]] as const) {
        const v = p.get(k);
        if (v !== null && (Number(v) < min || Number(v) > max)) return invalid("INVENTORY_NONMOVING_THRESHOLD_INVALID", "Days without a sale: 30 to 1095. Days of cover: 30 to 3650.");
      }
      const branchId = p.get("branchId");
      const base = (mockSwitch("meno.mock.nonmoving", "empty") ? [] : NON_MOVING_ROWS).filter((r) => (!q || `${r.itemName} ${r.itemCode}`.toLowerCase().includes(q)) && (!branchId || r.branchId === branchId));
      const shown = base.filter((r) => !cls || r.classification === cls).map((r) => ({ ...r, branchName: MOCK_BRANCH_NAMES[r.branchId], nearestExpiry: "2027-12-31" }));
      const total = (c: string) => ({ rows: base.filter((r) => r.classification === c).length, value: base.filter((r) => r.classification === c).reduce((n, r) => n + Number(r.value), 0).toFixed(2) });
      return HttpResponse.json({ ...pageOf(shown, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])), dead: total("DEAD"), slow: total("SLOW"), deadDays: Number(p.get("deadDays") ?? 180), slowWindowDays: 90, slowCoverDays: Number(p.get("coverDays") ?? 180) });
    })(info);
  }),
];

// ---- fast-moving stock (INV ANX-02): fixed ranking, filtered like the API.
const FAST_ROWS = [
  { rank: 1, itemId: "00000000-0000-4000-8000-0000000000e1", itemCode: "MED-8001", itemName: "Paracetamol 500", abc: "A", soldQty: "800", soldValue: "24000.00", share: "80.0", cumulativeShare: "80.0", opening: "1000", in: "200", out: "800", closing: "400" },
  { rank: 2, itemId: "00000000-0000-4000-8000-0000000000e2", itemCode: "MED-8002", itemName: "Cetirizine 10", abc: "B", soldQty: "150", soldValue: "4500.00", share: "15.0", cumulativeShare: "95.0", opening: "300", in: "0", out: "150", closing: "150" },
  { rank: 3, itemId: "00000000-0000-4000-8000-0000000000e3", itemCode: "MED-8003", itemName: "Zinc Tablets", abc: "C", soldQty: "50", soldValue: "1500.00", share: "5.0", cumulativeShare: "100.0", opening: "100", in: "0", out: "50", closing: "50" },
];
const fastMovingHandlers = [
  http.get(`${API}/stock/fast-moving`, (info) => {
    if (wantsCsv(info.request)) return undefined; // the CSV handler answers
    return withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.fastmoving.view")) return denied();
      if (mockSwitch("meno.mock.fastmoving", "error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const cls = p.get("class");
      if (cls && !["A", "B", "C"].includes(cls)) return invalid("INVENTORY_ABC_CLASS_INVALID", "Class must be A, B or C.");
      const from = p.get("from") ?? "2026-09-24";
      const to = p.get("to") ?? "2026-12-22";
      if (from > to) return invalid("INVENTORY_ABC_PERIOD_INVALID", "Pick a period that ends today or earlier, starts before it ends and is at most 366 days long.");
      const base = (mockSwitch("meno.mock.fastmoving", "empty") ? [] : FAST_ROWS).filter((r) => !q || `${r.itemName} ${r.itemCode}`.toLowerCase().includes(q));
      const shown = base.filter((r) => !cls || r.abc === cls);
      const classes = ["A", "B", "C"].map((c) => ({ abc: c, items: base.filter((r) => r.abc === c).length, value: base.filter((r) => r.abc === c).reduce((n, r) => n + Number(r.soldValue), 0).toFixed(2) }));
      return HttpResponse.json({ ...pageOf(shown, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])), classes, flow: { openingValue: "40000.00", inValue: "6000.00", outValue: "30000.00", closingValue: "16000.00" }, from, to, by: p.get("by") ?? "VALUE", aPercent: 80, bPercent: 95 });
    })(info);
  }),
];

// ---- stock aging (INV-16): fixed rows, labels like the API's default edges.
const AGING_LABELS = { INWARD: ["0 to 30 days", "31 to 60 days", "61 to 90 days", "91 to 180 days", "181 to 365 days", "Over 365 days"], EXPIRY: ["Expired", "Within 30 days", "31 to 60 days", "61 to 90 days", "91 to 180 days", "Beyond 180 days"] };
const AGING_ROWS = [
  { itemId: "00000000-0000-4000-8000-0000000000f1", itemCode: "MED-7001", itemName: "Paracetamol 500", qty: "15", value: "450.00", inward: [[0, "150.00"], [3, "300.00"]], expiry: [[1, "150.00"], [5, "300.00"]] },
  { itemId: "00000000-0000-4000-8000-0000000000f2", itemCode: "MED-7002", itemName: "Cetirizine 10", qty: "4", value: "120.00", inward: [[5, "120.00"]], expiry: [[0, "120.00"]] },
];
const agingHandlers = [
  http.get(`${API}/stock/aging`, (info) => {
    if (wantsCsv(info.request)) return undefined; // the CSV handler answers
    return withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.aging.view")) return denied();
      if (mockSwitch("meno.mock.aging", "error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const basis = p.get("basis") ?? "INWARD";
      if (basis !== "INWARD" && basis !== "EXPIRY") return invalid("INVENTORY_AGING_BASIS_INVALID", "Age by INWARD date or by EXPIRY.");
      const rows = (mockSwitch("meno.mock.aging", "empty") ? [] : AGING_ROWS).filter((r) => !q || `${r.itemName} ${r.itemCode}`.toLowerCase().includes(q));
      const key = basis === "INWARD" ? "inward" : "expiry";
      const items = rows.map((r) => ({ itemId: r.itemId, itemCode: r.itemCode, itemName: r.itemName, qty: r.qty, value: r.value, cells: r[key].map(([index, value]) => ({ index, qty: "1", value })) }));
      const buckets = AGING_LABELS[basis].map((label, index) => ({ index, label, qty: "1", value: rows.reduce((n, r) => n + Number(r[key].find(([i]) => i === index)?.[1] ?? 0), 0).toFixed(2), batches: rows.filter((r) => r[key].some(([i]) => i === index)).length }));
      return HttpResponse.json({ ...pageOf(items, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])), buckets, basis, asOn: "2026-12-22" });
    })(info);
  }),
];

// ---- stock reservation (INV-17): claims in memory; availability worked out like the API (on hand fixed at 20 per medicine).
type MockReservation = { id: string; itemId: string; itemName: string; qty: number; sourceType: string; reference?: string; status: string; releaseReason?: string; version: number };
const MOCK_ON_HAND = 20;
const mockReservations: MockReservation[] = [{ id: "00000000-0000-4000-8000-0000000000a1", itemId: "00000000-0000-4000-8000-0000000000a9", itemName: "Paracetamol 500", qty: 11, sourceType: "HELD_BILL", reference: "Counter 1", status: "ACTIVE", version: 0 }];
const reservedQtyOf = (itemId: string) => mockReservations.filter((c) => c.itemId === itemId && c.status === "ACTIVE").reduce((n, c) => n + c.qty, 0);
const reservationView = (c: MockReservation) => {
  const reserved = reservedQtyOf(c.itemId);
  return { id: c.id, branchId: MOCK_BRANCH_MAIN, branchName: "Main shop", itemId: c.itemId, itemName: c.itemName, qty: String(c.qty), sourceType: c.sourceType, reference: c.reference, status: c.status, releaseReason: c.releaseReason,
    onHand: String(MOCK_ON_HAND), reservedTotal: String(reserved), available: String(MOCK_ON_HAND - reserved), overReserved: MOCK_ON_HAND - reserved < 0, version: c.version };
};
const reservationHandlers = [
  http.get(`${API}/stock-reservations/options`, withAuth(({ user }) => {
    const p = permissionsOf(user);
    if (!p.includes("inventory.reservation.view")) return denied();
    return HttpResponse.json({ branches: [{ id: MOCK_BRANCH_MAIN, name: "Main shop" }], sourceTypes: ["HELD_BILL", "SALES_ORDER", "MANUAL"], manualMaxDays: 90, textMaxLength: 200, canManage: p.includes("inventory.reservation.manage") });
  })),
  http.get(`${API}/stock-reservations/availability/:itemId`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("inventory.reservation.view")) return denied();
    const reserved = reservedQtyOf(String(params.itemId));
    return HttpResponse.json({ itemId: params.itemId, onHand: String(MOCK_ON_HAND), reserved: String(reserved), available: String(MOCK_ON_HAND - reserved), overReserved: MOCK_ON_HAND - reserved < 0, claims: 0 });
  })),
  http.get(`${API}/stock-reservations/availability`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("inventory.reservation.view")) return denied();
    const items = [...new Set(mockReservations.filter((c) => c.status === "ACTIVE").map((c) => c.itemId))].map((id) => {
      const c = mockReservations.find((x) => x.itemId === id)!;
      const reserved = reservedQtyOf(id);
      return { branchId: MOCK_BRANCH_MAIN, branchName: "Main shop", itemId: id, itemName: c.itemName, onHand: String(MOCK_ON_HAND), reserved: String(reserved), available: String(MOCK_ON_HAND - reserved), overReserved: MOCK_ON_HAND - reserved < 0, claims: 1 };
    });
    const p = new URL(request.url).searchParams;
    return HttpResponse.json(pageOf(items, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])));
  })),
  http.get(`${API}/stock-reservations`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("inventory.reservation.view")) return denied();
    if (mockSwitch("meno.mock.reservations", "error")) return problem(500, "HTTP_500", "Server error.");
    const p = new URL(request.url).searchParams;
    const status = p.get("status") ?? "ACTIVE";
    const q = (p.get("q") ?? "").trim().toLowerCase();
    if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
    const rows = (mockSwitch("meno.mock.reservations", "empty") ? [] : mockReservations).filter((c) => (status === "ALL" || c.status === status) && (!p.get("sourceType") || c.sourceType === p.get("sourceType")) && (!q || `${c.itemName} ${c.reference ?? ""}`.toLowerCase().includes(q))).slice().reverse().map(reservationView);
    return HttpResponse.json({ ...pageOf(rows, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])), activeCount: mockReservations.filter((c) => c.status === "ACTIVE").length });
  })),
  http.post(`${API}/stock-reservations`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("inventory.reservation.manage")) return denied();
    const b = (await request.json()) as { itemId?: string; qty?: string; reference?: string };
    const qty = Number(b.qty);
    if (!b.qty || !(qty > 0)) return problem(400, "INVENTORY_RESERVATION_QTY_INVALID", "Enter a quantity above 0 with up to 4 decimals.");
    const free = MOCK_ON_HAND - reservedQtyOf(b.itemId ?? "");
    if (qty > free) return problem(409, "INVENTORY_RESERVATION_EXCEEDS_AVAILABLE", `Only ${Math.max(0, free)} is available to reserve.`);
    const c: MockReservation = { id: crypto.randomUUID(), itemId: b.itemId ?? "", itemName: "Chosen medicine", qty, sourceType: "MANUAL", reference: b.reference || undefined, status: "ACTIVE", version: 0 };
    mockReservations.push(c);
    return HttpResponse.json(reservationView(c), { status: 201 });
  })),
  http.post(`${API}/stock-reservations/:id/release`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("inventory.reservation.manage")) return denied();
    const c = mockReservations.find((x) => x.id === params.id);
    if (!c) return problem(404, "INVENTORY_RESERVATION_NOT_FOUND", "This reservation doesn't exist.");
    if (c.sourceType !== "MANUAL") return problem(409, "INVENTORY_RESERVATION_NOT_MANUAL", "This is held for an order or a held bill. Cancel the order or discard the bill to release it.");
    const reason = (((await request.json()) as { reason?: string }).reason ?? "").trim();
    if (reason.length < 3) return problem(400, "INVENTORY_RESERVATION_REASON_INVALID", "Give a reason of 3 to 200 characters.");
    c.status = "RELEASED";
    c.releaseReason = reason;
    c.version += 1;
    return HttpResponse.json(reservationView(c));
  })),
];

// ---- quotations (POS-19): in memory; priced at a flat 12% GST like the counter mock, converted into a bill number.
type MockQuotation = { id: string; docNo: string; docDate: string; validUntil: string; customerName?: string; notes?: string; status: string; grandTotal: number; version: number; cancelReason?: string; convertedDocNo?: string; lines: { itemId: string; qty: string; discountPct?: string }[] };
const mockQuotations: MockQuotation[] = [];
const quotationView = (c: MockQuotation) => {
  const total = c.grandTotal.toFixed(2);
  const taxable = (c.grandTotal / 1.12).toFixed(2);
  return { id: c.id, branchId: MOCK_BRANCH_MAIN, branchName: "Main shop", docNo: c.docNo, docDate: c.docDate, validUntil: c.validUntil, customerName: c.customerName, notes: c.notes, billDiscountPct: "0", status: c.status === "OPEN" && c.validUntil < "2026-12-22" ? "EXPIRED" : c.status,
    subtotal: total, discount: "0.00", taxable, tax: (c.grandTotal - Number(taxable)).toFixed(2), roundOff: "0.00", grandTotal: total, convertedDocNo: c.convertedDocNo, cancelReason: c.cancelReason, version: c.version, lineCount: c.lines.length,
    lines: c.lines.map((l, i) => ({ lineNo: i + 1, itemId: l.itemId, itemName: "Paracetamol 500", qty: l.qty, looseQty: "0", mrp: "112.00", rate: "100.00", discountPct: l.discountPct || "0", gstRate: "12", taxable: (Number(l.qty) * 100).toFixed(2), tax: (Number(l.qty) * 12).toFixed(2), total: (Number(l.qty) * 112).toFixed(2) })) };
};
const quotationHandlers = [
  http.get(`${API}/sales/quotations/options`, withAuth(({ user }) => {
    const p = permissionsOf(user);
    if (!p.includes("sales.quotation.view")) return denied();
    return HttpResponse.json({ branches: [{ id: MOCK_BRANCH_MAIN, name: "Main shop" }], statuses: ["OPEN", "EXPIRED", "CONVERTED", "CANCELLED"], defaultValidityDays: 7, maxValidityDays: 90, maxLines: 100, notesMaxLength: 300, reasonMaxLength: 200, canManage: p.includes("sales.quotation.manage") });
  })),
  http.get(`${API}/sales/quotations/:id`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("sales.quotation.view")) return denied();
    const c = mockQuotations.find((x) => x.id === params.id);
    return c ? HttpResponse.json(quotationView(c), { headers: { ETag: `"${c.version}"` } }) : problem(404, "SALES_QUOTATION_NOT_FOUND", "This quotation doesn't exist.");
  })),
  http.get(`${API}/sales/quotations`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("sales.quotation.view")) return denied();
    if (mockSwitch("meno.mock.quotations", "error")) return problem(500, "HTTP_500", "Server error.");
    const p = new URL(request.url).searchParams;
    const q = (p.get("q") ?? "").trim().toLowerCase();
    if (q && q.length < 2) return invalid("SALES_QUOTATION_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
    const status = p.get("status");
    const rows = (mockSwitch("meno.mock.quotations", "empty") ? [] : mockQuotations).map(quotationView).filter((c) => (!status || c.status === status) && (!q || `${c.docNo} ${c.customerName ?? ""}`.toLowerCase().includes(q))).reverse();
    return HttpResponse.json(pageOf(rows, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])));
  })),
  http.post(`${API}/sales/quotations/:id/convert`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("sales.quotation.manage")) return denied();
    const c = mockQuotations.find((x) => x.id === params.id);
    if (!c) return problem(404, "SALES_QUOTATION_NOT_FOUND", "This quotation doesn't exist.");
    if (c.status !== "OPEN") return problem(409, "SALES_QUOTATION_NOT_OPEN", "Only an open quotation can be converted.");
    c.status = "CONVERTED";
    c.convertedDocNo = `INV/${String(mockQuotations.indexOf(c) + 1).padStart(6, "0")}`;
    c.version += 1;
    return HttpResponse.json({ quotation: quotationView(c), invoiceId: crypto.randomUUID(), invoiceNo: c.convertedDocNo, grandTotal: c.grandTotal.toFixed(2), priceChanged: false });
  })),
  http.post(`${API}/sales/quotations/:id/cancel`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("sales.quotation.manage")) return denied();
    const c = mockQuotations.find((x) => x.id === params.id);
    if (!c) return problem(404, "SALES_QUOTATION_NOT_FOUND", "This quotation doesn't exist.");
    const reason = (((await request.json()) as { reason?: string }).reason ?? "").trim();
    if (reason.length < 3) return problem(400, "SALES_QUOTATION_REASON_INVALID", "Give a reason of 3 to 200 characters.");
    c.status = "CANCELLED";
    c.cancelReason = reason;
    c.version += 1;
    return HttpResponse.json(quotationView(c));
  })),
  http.post(`${API}/sales/quotations`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("sales.quotation.manage")) return denied();
    const b = (await request.json()) as { customerName?: string; notes?: string; validUntil?: string; lines?: { itemId: string; qty: string; discountPct?: string }[] };
    if (!b.lines?.length) return problem(400, "SALES_QUOTATION_LINES_REQUIRED", "Add at least one medicine to the quotation.");
    const total = b.lines.reduce((n, l) => n + Number(l.qty) * 112, 0);
    const c: MockQuotation = { id: crypto.randomUUID(), docNo: `QT/${String(mockQuotations.length + 1).padStart(6, "0")}`, docDate: "2026-12-22", validUntil: b.validUntil ?? "2026-12-29", customerName: b.customerName, notes: b.notes, status: "OPEN", grandTotal: total, version: 0, lines: b.lines };
    mockQuotations.push(c);
    return HttpResponse.json(quotationView(c), { status: 201, headers: { ETag: `"0"` } });
  })),
];

const levelMsg = "Use a number with up to 4 decimals, like 10 or 2.5.";
const lowStockHandlers = [
  http.get(
    `${API}/stock/low-stock`,
    withAuth(({ user, request }) => {
      if (!canLevel(user)) return denied();
      if (mockSwitch("meno.mock.lowstock", "error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const branchId = p.get("branchId");
      if (branchId && !MOCK_BRANCH_NAMES[branchId]) return problem(404, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
      const view = p.get("view") ?? "LOW";
      const matching = lowStockLines().filter((l) => (!q || `${l.itemName} ${l.itemCode}`.toLowerCase().includes(q)) && (!branchId || l.branchId === branchId));
      const shown = matching.filter((l) => (view === "ALL" ? true : view === "OUT" ? l.state === "OUT" : l.state !== "OK"));
      const summary = { lowCount: matching.filter((l) => l.state === "LOW").length, outCount: matching.filter((l) => l.state === "OUT").length, levelsSetCount: matching.length };
      return HttpResponse.json({ ...pageOf(shown, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])), summary });
    }),
  ),
  http.get(
    `${API}/stock/reorder-levels`,
    withAuth(({ user, request }) => {
      if (!canLevel(user)) return denied();
      if (mockSwitch("meno.mock.lowstock", "error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const branchId = p.get("branchId");
      const rows = allLevels()
        .map(levelView)
        .filter((l) => (!q || `${l.itemName} ${l.itemCode}`.toLowerCase().includes(q)) && (!branchId || l.branchId === branchId))
        .sort((a, b) => a.itemName.localeCompare(b.itemName) || (a.branchName ?? "").localeCompare(b.branchName ?? ""));
      return HttpResponse.json(pageOf(rows, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])));
    }),
  ),
  http.put(
    `${API}/stock/reorder-levels/:itemId`,
    withAuth(async ({ user, params, request }) => {
      if (!canLevel(user, true)) return denied();
      const b = await body(request);
      const itemId = String(params.itemId);
      const branchId = str(b.branchId) ?? "";
      const qty = (v: unknown) => (typeof v === "string" && /^[0-9]{1,14}(\.[0-9]{1,4})?$/.test(v.trim()) ? Number(v.trim()).toFixed(4) : null);
      const min = qty(b.minQty);
      if (min === null) return adjField("minQty", levelMsg);
      const max = b.maxQty == null ? undefined : qty(b.maxQty);
      if (max === null) return adjField("maxQty", levelMsg);
      const reorder = b.reorderQty == null ? undefined : qty(b.reorderQty);
      if (reorder === null) return adjField("reorderQty", levelMsg);
      if (!MOCK_BRANCH_NAMES[branchId]) return problem(404, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
      if (!itemInfo(itemId)) return problem(404, "INVENTORY_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      if (max !== undefined && Number(max) < Number(min)) return problem(422, "INVENTORY_REORDER_MAX_BELOW_MIN", "The maximum can't be lower than the minimum.");
      if (reorder !== undefined && Number(reorder) <= 0) return problem(422, "INVENTORY_REORDER_QTY_INVALID", "The reorder quantity must be more than zero.");
      const existing = mockLevels.find((l) => l.itemId === itemId && l.branchId === branchId);
      if (!existing) {
        if (request.headers.get("If-Match")) return conflict();
        const level: MockLevel = { id: newId(), itemId, branchId, minQty: min, maxQty: max, reorderQty: reorder, updatedAt: new Date().toISOString(), version: 0 };
        mockLevels.push(level);
        return HttpResponse.json(levelView(level), { status: 201, headers: { ETag: '"0"' } });
      }
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (mockSwitch("meno.mock.lowstock", "conflict") || ifMatchOf(request) !== existing.version) return conflict();
      if (existing.minQty !== min || existing.maxQty !== max || existing.reorderQty !== reorder) Object.assign(existing, { minQty: min, maxQty: max, reorderQty: reorder, updatedAt: new Date().toISOString(), version: existing.version + 1 });
      return HttpResponse.json(levelView(existing), { headers: { ETag: `"${existing.version}"` } });
    }),
  ),
  http.delete(
    `${API}/stock/reorder-levels/:itemId`,
    withAuth(({ user, params, request }) => {
      if (!canLevel(user, true)) return denied();
      const branchId = new URL(request.url).searchParams.get("branchId") ?? "";
      if (!MOCK_BRANCH_NAMES[branchId]) return problem(404, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
      const at = mockLevels.findIndex((l) => l.itemId === String(params.itemId) && l.branchId === branchId);
      if (at < 0) return problem(404, "INVENTORY_REORDER_LEVEL_NOT_FOUND", "This medicine has no reorder level at this branch.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (mockSwitch("meno.mock.lowstock", "conflict") || ifMatchOf(request) !== mockLevels[at]!.version) return conflict();
      mockLevels.splice(at, 1);
      return new HttpResponse(null, { status: 204 });
    }),
  ),
];

// stock valuation: a batch is valued at qty x landed cost; one with no cost counts as 0 and is flagged. A day more than 30 days back
// has no stock in the mock ("created later"), so a past date gives a different (empty) answer.
const valuationItems = (): MockStockItem[] => {
  if (mockSwitch("meno.mock.valuation", "empty")) return [];
  if (mockSwitch("meno.mock.valuation", "many")) return Array.from({ length: 60 }, (_, i) => ({ id: stockId(4000 + i), code: `MED-${300 + i}`, name: `Valued Sample ${String(i + 1).padStart(2, "0")}`, batches: [{ id: stockId(7000 + i), batchNo: `VAL-${i + 1}`, expiryInDays: 365, qty: 10 + i, landedCost: 2, mrp: 3 }] }));
  return stockItems();
};
const valuationHandlers = [
  http.get(
    `${API}/stock/valuation`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.valuation.view")) return denied();
      if (mockSwitch("meno.mock.valuation", "error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const todayIso = stockDay(0);
      const asOn = p.get("asOn") ?? todayIso;
      if (!/^\d{4}-\d{2}-\d{2}$/.test(asOn)) return problem(400, "COMMON_VALIDATION_FAILED", "Some details need a fix.", { errors: [{ field: "asOn", message: "Use a date like 2026-12-05." }] });
      if (asOn > todayIso) return problem(400, "INVENTORY_AS_ON_DATE_INVALID", "Pick today or an earlier date: stock can't be valued in the future.");
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const groupBy = p.get("groupBy") === "MEDICINE" ? "MEDICINE" : "BRANCH";
      const branchId = p.get("branchId");
      const cutoff = stockDay(-30);
      const batches = asOn < cutoff ? [] : valuationItems().flatMap((i) => i.batches.filter((b) => b.qty > 0 && (!q || `${i.name} ${i.code}`.toLowerCase().includes(q))).map((b) => ({ i, b, branch: batchBranch(b.id) }))).filter((x) => !branchId || x.branch === branchId);
      const groupsMap = new Map<string, { key: string; label: string; qty: number; value: number; batchCount: number; missingCostBatches: number }>();
      for (const { i, b, branch } of batches) {
        const key = groupBy === "BRANCH" ? branch : i.id;
        const g = groupsMap.get(key) ?? { key, label: groupBy === "BRANCH" ? MOCK_BRANCH_NAMES[branch]! : i.name, qty: 0, value: 0, batchCount: 0, missingCostBatches: 0 };
        g.qty += b.qty;
        g.value += (b.landedCost ?? 0) * b.qty;
        g.batchCount += 1;
        if (b.landedCost === undefined) g.missingCostBatches += 1;
        groupsMap.set(key, g);
      }
      const groups = [...groupsMap.values()].sort((a, b) => a.label.localeCompare(b.label)).map((g) => ({ ...g, qty: g.qty.toFixed(4), value: money(g.value) }));
      const totals = {
        qty: batches.reduce((n, x) => n + x.b.qty, 0).toFixed(4),
        value: money(batches.reduce((n, x) => n + (x.b.landedCost ?? 0) * x.b.qty, 0)),
        batchCount: batches.length,
        missingCostBatches: batches.filter((x) => x.b.landedCost === undefined).length,
      };
      const { items, ...paging } = pageOf(groups, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]]));
      return HttpResponse.json({ asOn, method: "BATCH_COST", groupBy, groups: items, ...paging, totals });
    }),
  ),
];

// stock movement history (INV-02 / RPT-04): a synthetic ledger over the stock above, dated relative to today so the default
// period always has rows. "meno.mock.movements" (comma separated) = "empty" (no movements) / "many" (60 more sales, to test paging) / "error".
// The mock keeps the API's rules: period in whole days both ends included, from <= to, at most 366 days, type from the list, search 2+.
const MOVEMENT_TYPES = ["PURCHASE", "SALE", "SALES_RETURN", "PURCHASE_RETURN", "EXPIRY_RETURN", "TRANSFER_OUT", "TRANSFER_IN", "ADJUSTMENT", "OPENING", "COUNT"];
const MOVEMENT_MAX_DAYS = 366;
const MOVEMENT_DEFAULT_DAYS = 30;
type MockLedgerRow = { id: string; occurredAt: string; day: string; movementType: string; qty: number; batchId: string; batchNo: string; itemId: string; itemCode: string; itemName: string; branchId: string; sourceType?: string; sourceNo?: string };
const ledgerAt = (daysAgo: number, hour: number) => {
  const d = new Date();
  d.setDate(d.getDate() - daysAgo);
  d.setHours(hour, 0, 0, 0);
  return { occurredAt: d.toISOString(), day: stockDay(-daysAgo) };
};
const ledgerRows = (): MockLedgerRow[] => {
  if (mockSwitch("meno.mock.movements", "empty")) return [];
  const rows: MockLedgerRow[] = [];
  let n = 0;
  const add = (i: MockStockItem, b: MockBatch, daysAgo: number, hour: number, movementType: string, qty: number, source?: { sourceType: string; sourceNo?: string }) =>
    rows.push({ id: `${b.id}-m${n++}`, ...ledgerAt(daysAgo, hour), movementType, qty, batchId: b.id, batchNo: b.batchNo, itemId: i.id, itemCode: i.code, itemName: i.name, branchId: batchBranch(b.id), ...source });
  for (const i of MOCK_STOCK_ITEMS) {
    for (const b of i.batches) {
      const many = i.id === stockId(1) && b.batchNo === "PCM-A1";
      add(i, b, 20, 10, "PURCHASE", b.qty + (many ? 30 : 5), { sourceType: "PURCHASE_INVOICE" });
      if (many) for (let k = 0; k < 30; k++) add(i, b, 1 + (k % 15), 11 + (k % 6), "SALE", -1, { sourceType: "SALES_INVOICE" });
      else add(i, b, 6, 15, "SALE", -5, { sourceType: "SALES_INVOICE" });
    }
  }
  const pcmB2 = MOCK_STOCK_ITEMS[0]!.batches[1]!;
  add(MOCK_STOCK_ITEMS[0]!, pcmB2, 3, 9, "ADJUSTMENT", -2, { sourceType: "STOCK_ADJUSTMENT", sourceNo: "ADJ/26-27/000001" });
  add(MOCK_STOCK_ITEMS[1]!, MOCK_STOCK_ITEMS[1]!.batches[0]!, 45, 12, "OPENING", 40); // outside the default period
  add(MOCK_STOCK_ITEMS[3]!, MOCK_STOCK_ITEMS[3]!.batches[0]!, 0, 8, "COUNT", 1.5);
  if (mockSwitch("meno.mock.movements", "many")) {
    const item = MOCK_STOCK_ITEMS[4]!;
    for (let k = 0; k < 60; k++) add(item, item.batches[0]!, k % 25, 12 + (k % 5), "SALE", -1, { sourceType: "SALES_INVOICE" });
  }
  return rows.sort((a, b) => b.occurredAt.localeCompare(a.occurredAt) || b.id.localeCompare(a.id));
};
const dayNumber = (iso: string) => Date.UTC(Number(iso.slice(0, 4)), Number(iso.slice(5, 7)) - 1, Number(iso.slice(8, 10))) / 86_400_000;
const movementHandlers = [
  http.get(
    `${API}/stock/movements`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("inventory.stock.view")) return denied();
      if (mockSwitch("meno.mock.movements", "error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const iso = /^\d{4}-\d{2}-\d{2}$/;
      const rawFrom = p.get("from");
      const rawTo = p.get("to");
      for (const [field, v] of [["from", rawFrom], ["to", rawTo]] as const) {
        if (v && !iso.test(v)) return problem(400, "COMMON_VALIDATION_FAILED", "Some details need a fix.", { errors: [{ field, message: "Use a date like 2026-12-05." }] });
      }
      const to = rawTo || stockDay(0);
      const from = rawFrom || stockDay(dayNumber(to) - dayNumber(stockDay(0)) - (MOVEMENT_DEFAULT_DAYS - 1));
      if (from > to) return invalid("INVENTORY_DATE_RANGE_INVALID", "The 'from' date must not be after the 'to' date.");
      if (dayNumber(to) - dayNumber(from) + 1 > MOVEMENT_MAX_DAYS) return invalid("INVENTORY_DATE_RANGE_INVALID", `Pick a period of at most ${MOVEMENT_MAX_DAYS} days.`);
      const type = (p.get("type") ?? "").trim();
      if (type && !MOVEMENT_TYPES.includes(type)) return invalid("INVENTORY_MOVEMENT_TYPE_INVALID", "Pick a movement type from the list.");
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("INVENTORY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const itemId = p.get("itemId");
      if (itemId && !MOCK_STOCK_ITEMS.some((i) => i.id === itemId)) return problem(404, "INVENTORY_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      const branchId = p.get("branchId");
      if (branchId && !MOCK_BRANCH_NAMES[branchId]) return problem(404, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
      const direction = p.get("direction") ?? "ALL";
      const all = ledgerRows().filter(
        (r) =>
          r.day >= from && r.day <= to &&
          (!type || r.movementType === type) &&
          (direction === "ALL" || (direction === "IN" ? r.qty > 0 : r.qty < 0)) &&
          (!itemId || r.itemId === itemId) &&
          (!branchId || r.branchId === branchId) &&
          (!q || `${r.itemName} ${r.itemCode} ${r.batchNo}`.toLowerCase().includes(q)),
      );
      const inQty = all.filter((r) => r.qty > 0).reduce((n, r) => n + r.qty, 0);
      const outQty = -all.filter((r) => r.qty < 0).reduce((n, r) => n + r.qty, 0);
      const items = all.map((r) => ({ id: r.id, occurredAt: r.occurredAt, movementType: r.movementType, qtyChange: r.qty.toFixed(4), batchId: r.batchId, batchNo: r.batchNo, itemId: r.itemId, itemCode: r.itemCode, itemName: r.itemName, branchId: r.branchId, branchName: MOCK_BRANCH_NAMES[r.branchId], sourceType: r.sourceType, sourceId: r.sourceType ? stockId(9000) : undefined, sourceNo: r.sourceNo }));
      return HttpResponse.json({
        from,
        to,
        types: MOVEMENT_TYPES,
        ...pageOf(items, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])),
        summary: { inQty: inQty.toFixed(4), outQty: outQty.toFixed(4), netQty: (inQty - outQty).toFixed(4), movementCount: all.length },
      });
    }),
  ),
];

// stock reconciliation: the balance of PCM-B2 is 2 above its ledger and CET-77's is 3 below (seeded), the rest agree.
type MockRun = { id: string; trigger: "MANUAL" | "SCHEDULED"; status: "CLEAN" | "DRIFT"; batchesChecked: number; driftCount: number; startedAt: string; finishedAt: string; requestedBy?: string; requestedByName?: string };
const runAt = (hoursAgo: number) => new Date(Date.now() - hoursAgo * 3_600_000).toISOString();
const mockRuns: MockRun[] = [
  { id: "00000000-0000-4000-8000-0000000f0002", trigger: "SCHEDULED", status: "DRIFT", batchesChecked: 8, driftCount: 2, startedAt: runAt(20), finishedAt: runAt(20) },
  { id: "00000000-0000-4000-8000-0000000f0001", trigger: "SCHEDULED", status: "CLEAN", batchesChecked: 8, driftCount: 0, startedAt: runAt(44), finishedAt: runAt(44) },
];
const reconBatches = () => {
  if (mockSwitch("meno.mock.reconciliation", "empty")) return [];
  if (mockSwitch("meno.mock.reconciliation", "many")) return Array.from({ length: 60 }, (_, n) => ({ batchId: stockId(8000 + n), itemId: stockId(3500 + n), itemCode: `MED-${400 + n}`, itemName: `Drift Sample ${String(n + 1).padStart(2, "0")}`, batchNo: `DRF-${n + 1}`, branchId: MOCK_BRANCH_MAIN, balanceQty: 20, ledgerQty: 19 }));
  const clean = mockSwitch("meno.mock.reconciliation", "clean");
  return MOCK_STOCK_ITEMS.flatMap((i) =>
    i.batches.map((b) => {
      const drift = clean ? 0 : b.batchNo === "PCM-B2" ? 2 : b.batchNo === "CET-77" ? -3 : 0;
      return { batchId: b.id, itemId: i.id, itemCode: i.code, itemName: i.name, batchNo: b.batchNo, branchId: batchBranch(b.id), balanceQty: b.qty, ledgerQty: b.qty - drift };
    }),
  );
};
const driftLine = (r: ReturnType<typeof reconBatches>[number]) => ({ batchId: r.batchId, itemId: r.itemId, itemCode: r.itemCode, itemName: r.itemName, batchNo: r.batchNo, branchId: r.branchId, branchName: MOCK_BRANCH_NAMES[r.branchId], balanceQty: r.balanceQty.toFixed(4), ledgerQty: r.ledgerQty.toFixed(4), difference: (r.balanceQty - r.ledgerQty).toFixed(4) });
const canRecon = (u: MockUser, run = false) => permissionsOf(u).includes(run ? "inventory.reconciliation.run" : "inventory.reconciliation.view");
const reconRuns = () => (mockSwitch("meno.mock.reconciliation", "empty") ? [] : mockRuns);
const reconciliationHandlers = [
  http.get(
    `${API}/stock/reconciliation`,
    withAuth(({ user, request }) => {
      if (!canRecon(user)) return denied();
      if (mockSwitch("meno.mock.reconciliation", "error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const view = p.get("view") ?? "DRIFT";
      const all = reconBatches().map(driftLine);
      const drift = all.filter((l) => Number(l.difference) !== 0);
      const last = reconRuns()[0];
      const shown = (view === "ALL" ? all : drift).sort((a, b) => a.itemName.localeCompare(b.itemName) || a.batchNo.localeCompare(b.batchNo));
      return HttpResponse.json({ ...pageOf(shown, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])), summary: { batchesChecked: all.length, driftCount: drift.length, lastRunAt: last?.startedAt, lastRunStatus: last?.status } });
    }),
  ),
  http.get(
    `${API}/stock/reconciliation/runs`,
    withAuth(({ user, request }) => {
      if (!canRecon(user)) return denied();
      if (mockSwitch("meno.mock.reconciliation", "error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      return HttpResponse.json(pageOf([...reconRuns()], new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "10"]])));
    }),
  ),
  http.post(
    `${API}/stock/reconciliation/runs`,
    withAuth(({ user }) => {
      if (!canRecon(user, true)) return denied();
      if (mockSwitch("meno.mock.reconciliation", "run-error")) return problem(500, "HTTP_500", "Server error.");
      const all = reconBatches().map(driftLine);
      const driftCount = all.filter((l) => Number(l.difference) !== 0).length;
      const now = new Date().toISOString();
      const run: MockRun = { id: newId(), trigger: "MANUAL", status: driftCount === 0 ? "CLEAN" : "DRIFT", batchesChecked: all.length, driftCount, startedAt: now, finishedAt: now, requestedBy: user.id, requestedByName: user.fullName };
      mockRuns.unshift(run);
      return HttpResponse.json(run, { status: 201 });
    }),
  ),
];

// ---- purchase dashboard (PUR-12): every tile NOT_AVAILABLE with no value until the purchase tables exist (reasons copied from the backend)
const purchaseDashboardHandlers = [
  http.get(
    `${API}/dashboard/purchase`,
    withAuth(({ user }) => {
      if (!permissionsOf(user).includes("purchase.dashboard.view")) return denied();
      // E2E only: sessionStorage "meno.mock.purchase" = "error" makes the dashboard fail (the error state and Try again).
      try {
        if (sessionStorage.getItem("meno.mock.purchase") === "error") return problem(500, "HTTP_500", "Server error.");
      } catch {
        // no sessionStorage: behave normally
      }
      const tile = (key: string, reason: string) => ({ key, status: "NOT_AVAILABLE", reason });
      return HttpResponse.json({
        tiles: [
          tile("OPEN_POS", "Needs purchase orders (not built yet)."),
          tile("PENDING_GRNS", "Needs purchase receipts, GRN (not built yet)."),
          tile("PAYABLES_DUE", "Needs purchase invoices and supplier payments (not built yet)."),
          tile("PRICE_CHANGES", "Needs purchase invoices with item rates (not built yet)."),
        ],
      });
    }),
  ),
];
// ---- notification centre (NTF-01) and alert rules (NTF-05). In memory per page load, like the other local mocks.
type MockNotice = { id: string; userId: string; kind: string; severity: string; title: string; body?: string; link?: string; createdAt: string; read: boolean };
type MockRuleType = { code: string; label: string; description: string; thresholdUnit?: string; minValue?: number; maxValue?: number; defaultThreshold?: number };
const RULE_TYPES: MockRuleType[] = [
  { code: "LOW_STOCK", label: "Low stock", description: "A medicine falls to its reorder level or below." },
  { code: "NEAR_EXPIRY", label: "Near expiry", description: "A batch with stock is about to expire.", thresholdUnit: "DAYS", minValue: 1, maxValue: 365, defaultThreshold: 90 },
  { code: "CREDIT_OVERDUE", label: "Credit overdue", description: "A customer's credit bill is past its due date.", thresholdUnit: "DAYS", minValue: 1, maxValue: 365, defaultThreshold: 1 },
  { code: "LICENCE_EXPIRY", label: "Licence expiry", description: "A drug licence or FSSAI licence is about to expire.", thresholdUnit: "DAYS", minValue: 1, maxValue: 365, defaultThreshold: 30 },
  { code: "DEVICE_NOT_SYNCED", label: "Device not synced", description: "A counter device has not synced for a while.", thresholdUnit: "HOURS", minValue: 1, maxValue: 720, defaultThreshold: 24 },
];
const mockNotices: MockNotice[] = [];
const seededInboxes = new Set<string>();
const mockRuleChoices: Record<string, { enabled: boolean; threshold?: number; version: number }> = {};
const ruleView = (t: MockRuleType) => {
  const c = mockRuleChoices[t.code];
  return { ...t, defaultEnabled: true, enabled: c ? c.enabled : true, threshold: c ? c.threshold : t.defaultThreshold, customised: Boolean(c), version: c ? c.version : 0 };
};
const notificationHandlers = [
  http.get(
    `${API}/notifications`,
    withAuth(({ user, request }) => {
      // E2E only: sessionStorage "meno.mock.notifications" = "error" makes the inbox fail (the error state and Try again).
      try {
        if (sessionStorage.getItem("meno.mock.notifications") === "error") return problem(500, "HTTP_500", "Server error.");
      } catch {
        // no sessionStorage: behave normally
      }
      if (!seededInboxes.has(user.id)) {
        seededInboxes.add(user.id);
        const now = Date.now();
        mockNotices.push(
          { id: newId(), userId: user.id, kind: "NEAR_EXPIRY", severity: "WARNING", title: "3 batches expire within 90 days", body: "Check them before they reach the shelf.", link: "/inventory/expiry", createdAt: new Date(now - 3_600_000).toISOString(), read: false },
          { id: newId(), userId: user.id, kind: "LOW_STOCK", severity: "INFO", title: "5 medicines are at their reorder level", link: "/inventory/low-stock", createdAt: new Date(now - 86_400_000).toISOString(), read: false },
          { id: newId(), userId: user.id, kind: "LICENCE_EXPIRY", severity: "CRITICAL", title: "Your drug licence expires in 10 days", createdAt: new Date(now - 172_800_000).toISOString(), read: true },
        );
      }
      const url = new URL(request.url);
      const unread = url.searchParams.get("unread") === "true";
      const page = Number(url.searchParams.get("page") ?? 0);
      const size = Number(url.searchParams.get("size") ?? 25);
      const mine = mockNotices.filter((n) => n.userId === user.id).sort((a, b) => b.createdAt.localeCompare(a.createdAt));
      const rows = unread ? mine.filter((n) => !n.read) : mine;
      return HttpResponse.json({
        items: rows.slice(page * size, page * size + size).map(({ userId: _u, ...n }) => n),
        page,
        size,
        totalItems: rows.length,
        totalPages: Math.ceil(rows.length / size),
        unreadCount: mine.filter((n) => !n.read).length,
      });
    }),
  ),
  http.get(`${API}/notifications/unread-count`, withAuth(({ user }) => HttpResponse.json({ count: mockNotices.filter((n) => n.userId === user.id && !n.read).length }))),
  http.post(
    `${API}/notifications/read-all`,
    withAuth(({ user }) => {
      const mine = mockNotices.filter((n) => n.userId === user.id && !n.read);
      mine.forEach((n) => (n.read = true));
      return HttpResponse.json({ updated: mine.length });
    }),
  ),
  http.post(
    `${API}/notifications/:id/read`,
    withAuth(({ user, params }) => {
      const n = mockNotices.find((x) => x.id === params.id && x.userId === user.id);
      if (!n) return problem(404, "NOTIFICATION_NOT_FOUND", "We couldn't find this notification.");
      n.read = true;
      return new HttpResponse(null, { status: 204 });
    }),
  ),
  http.get(
    `${API}/alert-rules`,
    withAuth(({ user }) => {
      if (!permissionsOf(user).includes("notification.rule.view")) return denied();
      return HttpResponse.json({ rules: RULE_TYPES.map(ruleView) });
    }),
  ),
  http.put(
    `${API}/alert-rules/:code`,
    withAuth(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("notification.rule.manage")) return denied();
      const t = RULE_TYPES.find((x) => x.code === params.code);
      if (!t) return problem(404, "NOTIFICATION_RULE_UNKNOWN", "This alert rule doesn't exist.");
      const b = await body(request);
      const stored = mockRuleChoices[t.code];
      if ((stored?.version ?? 0) !== Number(String(request.headers.get("If-Match") ?? "").replace(/\D/g, ""))) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      const threshold = b.threshold == null ? undefined : Number(b.threshold);
      if (t.thresholdUnit && (threshold == null || !Number.isInteger(threshold) || threshold < (t.minValue ?? 0) || threshold > (t.maxValue ?? 0))) {
        return problem(400, "NOTIFICATION_RULE_THRESHOLD_RANGE", `Enter a number from ${t.minValue} to ${t.maxValue}.`);
      }
      const enabled = Boolean(b.enabled);
      if (!(stored === undefined && enabled && threshold === t.defaultThreshold) && !(stored && stored.enabled === enabled && stored.threshold === threshold)) {
        mockRuleChoices[t.code] = { enabled, threshold, version: (stored?.version ?? 0) + 1 };
      }
      return HttpResponse.json(ruleView(t), { headers: { ETag: `"${ruleView(t).version}"` } });
    }),
  ),
];
// ---- batch-wise sales and traceability (RPT-14). Empty unless sessionStorage "meno.mock.batchsales" is "sample" (or "error").
type MockBatchSale = { itemId: string; itemCode: string; itemName: string; batchNo: string; expiryDate: string; qty: string; freeQty: string; invoiceCount: number; lastSoldOn: string };
type MockRecipient = { invoiceId: string; docNo: string; docDate: string; branchName: string; customerName?: string; qty: string; freeQty: string };
const MOCK_BATCH_SALES: MockBatchSale[] = [
  { itemId: "00000000-0000-4000-8000-0000000052a1", itemCode: "PARA500", itemName: "Paracetamol 500", batchNo: "PB-01", expiryDate: "2027-03-31", qty: "14.0000", freeQty: "2.0000", invoiceCount: 3, lastSoldOn: "2026-06-20" },
  { itemId: "00000000-0000-4000-8000-0000000052a2", itemCode: "AMOX250", itemName: "Amoxicillin 250", batchNo: "AB-07", expiryDate: "2027-01-31", qty: "5.0000", freeQty: "0.0000", invoiceCount: 1, lastSoldOn: "2026-05-10" },
];
const MOCK_RECIPIENTS: MockRecipient[] = [
  { invoiceId: "00000000-0000-4000-8000-0000000053a3", docNo: "INV-3", docDate: "2026-06-20", branchName: "Main shop", qty: "1.0000", freeQty: "0.0000" },
  { invoiceId: "00000000-0000-4000-8000-0000000053a2", docNo: "INV-2", docDate: "2026-06-15", branchName: "Second shop", customerName: "Walk-in Meena", qty: "3.0000", freeQty: "0.0000" },
  { invoiceId: "00000000-0000-4000-8000-0000000053a1", docNo: "INV-1", docDate: "2026-05-10", branchName: "Main shop", customerName: "Ravi Medicals", qty: "10.0000", freeQty: "2.0000" },
];
const batchSalesMode = () => {
  try {
    return sessionStorage.getItem("meno.mock.batchsales");
  } catch {
    return null; // no sessionStorage: behave normally
  }
};
const batchSalesHandlers = [
  http.get(
    `${API}/reports/sales/batches`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("reporting.batch.view")) return denied();
      const mode = batchSalesMode();
      if (mode === "error") return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("REPORTING_RANGE_INVALID", "The From date must be on or before the To date.");
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("REPORTING_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const rows = (mode === "sample" ? MOCK_BATCH_SALES : []).filter((r) => (!q || [r.batchNo, r.itemName, r.itemCode].some((t) => t.toLowerCase().includes(q))) && (!to || r.lastSoldOn <= to) && (!from || r.lastSoldOn >= from));
      return HttpResponse.json(pageOf(rows, p));
    }),
  ),
  http.get(
    `${API}/reports/sales/batches/recipients`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("reporting.batch.view")) return denied();
      const mode = batchSalesMode();
      if (mode === "error") return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const batchNo = (p.get("batchNo") ?? "").trim();
      if (!p.get("itemId") || !batchNo || batchNo.length > 40) return invalid("REPORTING_BATCH_NO_INVALID", "Enter a batch number of 1 to 40 characters.");
      const rows = mode === "sample" && batchNo.toLowerCase() === "pb-01" ? MOCK_RECIPIENTS : [];
      return HttpResponse.json(pageOf(rows, p));
    }),
  ),
];
// ---- discount report (RPT-15). Empty unless sessionStorage "meno.mock.discounts" is "sample" (or "error").
type MockDiscountRow = { key: string; name: string; code?: string; lineCount: number; invoiceCount: number; gross: string; discount: string; discountPct: string };
const MOCK_DISCOUNT_ITEMS: MockDiscountRow[] = [
  { key: "00000000-0000-4000-8000-0000000054a1", code: "PARA500", name: "Paracetamol 500", lineCount: 3, invoiceCount: 3, gross: "280.0000", discount: "58.0000", discountPct: "20.71" },
  { key: "00000000-0000-4000-8000-0000000054a2", code: "AMOX250", name: "Amoxicillin 250", lineCount: 2, invoiceCount: 2, gross: "150.0000", discount: "10.0000", discountPct: "6.67" },
];
const MOCK_DISCOUNT_USERS: MockDiscountRow[] = [
  { key: "00000000-0000-4000-8000-0000000055a1", name: "Asha Kumar", lineCount: 0, invoiceCount: 2, gross: "300.0000", discount: "60.0000", discountPct: "20.00" },
  { key: "00000000-0000-4000-8000-0000000055a2", name: "Ravi Das", lineCount: 0, invoiceCount: 1, gross: "50.0000", discount: "5.0000", discountPct: "10.00" },
];
const discountMode = () => {
  try {
    return sessionStorage.getItem("meno.mock.discounts");
  } catch {
    return null; // no sessionStorage: behave normally
  }
};
const discountHandler = (path: string, rows: MockDiscountRow[], shape: (r: MockDiscountRow) => object) =>
  http.get(
    `${API}/reports/discounts/${path}`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("reporting.discount.view")) return denied();
      const mode = discountMode();
      if (mode === "error") return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("REPORTING_RANGE_INVALID", "The From date must be on or before the To date.");
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("REPORTING_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const found = (mode === "sample" ? rows : []).filter((r) => !q || [r.name, r.code ?? ""].some((t) => t.toLowerCase().includes(q)));
      return HttpResponse.json(pageOf(found.map(shape), p));
    }),
  );
const discountHandlers = [
  discountHandler("items", MOCK_DISCOUNT_ITEMS, (r) => ({ itemId: r.key, itemCode: r.code, itemName: r.name, lineCount: r.lineCount, invoiceCount: r.invoiceCount, gross: r.gross, discount: r.discount, discountPct: r.discountPct })),
  discountHandler("users", MOCK_DISCOUNT_USERS, (r) => ({ userId: r.key, userName: r.name, invoiceCount: r.invoiceCount, gross: r.gross, discount: r.discount, discountPct: r.discountPct })),
];
// ---- item-wise sales report (RPT-02). Empty unless sessionStorage "meno.mock.salesitems" is "sample" (or "error" for the error state).
type MockSalesItem = { itemId: string; itemCode: string; itemName: string; qty: string; freeQty: string; invoiceCount: number; taxable: string; total: string };
const MOCK_SALES_ITEMS: MockSalesItem[] = [
  { itemId: "00000000-0000-4000-8000-0000000051a1", itemCode: "PARA500", itemName: "Paracetamol 500", qty: "30.0000", freeQty: "2.0000", invoiceCount: 2, taxable: "350.0000", total: "367.5000" },
  { itemId: "00000000-0000-4000-8000-0000000051a2", itemCode: "AMOX250", itemName: "Amoxicillin 250", qty: "5.0000", freeQty: "0.0000", invoiceCount: 1, taxable: "300.0000", total: "315.0000" },
];
const salesItemsMode = () => {
  try {
    return sessionStorage.getItem("meno.mock.salesitems");
  } catch {
    return null; // no sessionStorage: behave normally
  }
};
const salesReportHandlers = [
  http.get(
    `${API}/reports/sales/items`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("reporting.sales.view")) return denied();
      const mode = salesItemsMode();
      if (mode === "error") return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("REPORTING_RANGE_INVALID", "The From date must be on or before the To date.");
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("REPORTING_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const rows = (mode === "sample" ? MOCK_SALES_ITEMS : []).filter((r) => !q || r.itemName.toLowerCase().includes(q) || r.itemCode.toLowerCase().includes(q));
      return HttpResponse.json(pageOf(rows, p));
    }),
  ),
];

// ---- Report downloads (RPT-16). Each export URL answers a small CSV for the person's permission; the inventory lists
// answer the same file when asked for text/csv and otherwise fall through (returning nothing) to their JSON handlers.
const CSV_HEADERS = (name: string) => ({ "Content-Type": "text/csv;charset=UTF-8", "Content-Disposition": `attachment; filename="${name}"`, "Cache-Control": "no-store" });
const csvFile = (name: string, header: string[], row: string[]) => new HttpResponse(`\uFEFF${header.join(",")}\r\n${row.join(",")}\r\n`, { status: 200, headers: CSV_HEADERS(name) });
const wantsCsv = (request: Request) => {
  const first = (request.headers.get("accept") ?? "").split(",")[0]?.trim().toLowerCase();
  return first === "text/csv";
};
const EXPORTS: { path: string; permission: string; name: string; header: string[]; row: string[] }[] = [
  { path: "/reports/purchase/export/invoices", permission: "reporting.purchase.export", name: "purchase-invoices-20261213.csv", header: ["Document no", "Supplier"], row: ["PI/1", "Sample Supplier"] },
  { path: "/reports/purchase/export/items", permission: "reporting.purchase.export", name: "purchase-items-20261213.csv", header: ["Medicine", "Quantity"], row: ["Paracetamol 500", "10.0000"] },
  { path: "/reports/purchase/export/suppliers", permission: "reporting.purchase.export", name: "purchase-suppliers-20261213.csv", header: ["Supplier", "Invoices"], row: ["Sample Supplier", "2"] },
  { path: "/reports/sales/export/items", permission: "reporting.sales.export", name: "sales-items-20261213.csv", header: ["Medicine", "Quantity"], row: ["Paracetamol 500", "10.0000"] },
  { path: "/reports/discounts/export/items", permission: "reporting.discount.export", name: "discount-items-20261213.csv", header: ["Medicine", "Discount"], row: ["Paracetamol 500", "10.0000"] },
  { path: "/reports/branches/export", permission: "reporting.branch.export", name: "branch-comparison-20261221.csv", header: ["Branch", "Sales"], row: ["Main shop", "168.00"] },
  { path: "/reports/discounts/export/users", permission: "reporting.discount.export", name: "discount-users-20261213.csv", header: ["User", "Discount"], row: ["Asha Kumar", "20.0000"] },
  { path: "/reports/sales/export/batches", permission: "reporting.batch.export", name: "sales-batches-20261213.csv", header: ["Medicine", "Batch"], row: ["Paracetamol 500", "PB-01"] },
  { path: "/reports/sales/export/batches/recipients", permission: "reporting.batch.export", name: "batch-recipients-20261213.csv", header: ["Invoice no", "Customer"], row: ["INV-1", "Ravi Medicals"] },
];
const STOCK_DOWNLOADS: { path: string; permission: string; name: string }[] = [
  { path: "/stock", permission: "inventory.stock.view", name: "stock-20261213.csv" },
  { path: "/stock/batches", permission: "inventory.stock.view", name: "stock-batches-20261213.csv" },
  { path: "/stock/expiry", permission: "inventory.stock.view", name: "stock-expiry-30-20261213.csv" },
  { path: "/stock/expiry/suppliers", permission: "inventory.stock.view", name: "stock-expiry-suppliers-30-20261213.csv" },
  { path: "/stock/low-stock", permission: "inventory.lowstock.view", name: "low-stock-20261213.csv" },
  { path: "/stock/valuation", permission: "inventory.valuation.view", name: "stock-valuation-20261213.csv" },
  { path: "/stock/non-moving", permission: "inventory.nonmoving.view", name: "non-moving-stock-20261213.csv" },
  { path: "/stock/fast-moving", permission: "inventory.fastmoving.view", name: "fast-moving-stock-20261213.csv" },
  { path: "/stock/aging", permission: "inventory.aging.view", name: "stock-aging-20261213.csv" },
];
const reportExportHandlers = [
  ...EXPORTS.map((e) =>
    http.get(`${API}${e.path}`, withAuth(({ user }) => (permissionsOf(user).includes(e.permission) ? csvFile(e.name, e.header, e.row) : denied()))),
  ),
  ...STOCK_DOWNLOADS.map((e) =>
    http.get(`${API}${e.path}`, (info) => {
      if (!wantsCsv(info.request)) return undefined; // the JSON handler of this path answers
      return withAuth(({ user }) => (permissionsOf(user).includes(e.permission) ? csvFile(e.name, ["Medicine", "Quantity"], ["Paracetamol 500", "10.0000"]) : denied()))(info);
    }),
  ),
];

// ---- Reports centre (RPT-13). In memory per page load; the catalogue follows permissions like the API.
type MockReportType = { code: string; group: string; label: string; description: string; route: string; permission: string; supportsDateRange: boolean; supportsSearch: boolean };
const REPORT_TYPES: MockReportType[] = [
  { code: "PURCHASE_HISTORY", group: "Purchase", label: "Purchase history", description: "Every purchase invoice, with item-wise totals.", route: "/reports/purchase", permission: "reporting.purchase.view", supportsDateRange: true, supportsSearch: true },
  { code: "PURCHASE_SUPPLIERS", group: "Purchase", label: "Supplier-wise purchase", description: "What you bought from each supplier.", route: "/reports/purchase/suppliers", permission: "reporting.purchase.view", supportsDateRange: true, supportsSearch: false },
  { code: "STOCK", group: "Stock", label: "Stock report", description: "Stock position by medicine and branch.", route: "/reports/stock", permission: "inventory.stock.view", supportsDateRange: false, supportsSearch: false },
  { code: "EXPIRY", group: "Stock", label: "Expiry report", description: "Batches that are expired or about to expire.", route: "/reports/expiry", permission: "inventory.stock.view", supportsDateRange: false, supportsSearch: false },
  { code: "BRANCH_COMPARISON", group: "Sales", label: "Branch comparison", description: "Sales, margin, stock and expiry of each branch side by side.", route: "/reports/branches", permission: "reporting.branch.view", supportsDateRange: true, supportsSearch: false },
  { code: "AUDIT", group: "Administration", label: "Audit report", description: "Who changed what, and when.", route: "/reports/audit", permission: "audit.log.view", supportsDateRange: false, supportsSearch: false },
];
type MockReportFilter = { id: string; userId: string; reportCode: string; name: string; from?: string; to?: string; search?: string };
const mockReportFavourites = persistedMockStorage.get<Record<string, string[]>>("report-centre.favourites", {});
const mockReportRecent = persistedMockStorage.get<Record<string, { code: string; openedAt: string }[]>>("report-centre.recent", {});
const mockReportFilters = persistedMockStorage.get<MockReportFilter[]>("report-centre.filters", []);
const visibleReports = (user: MockUser) => REPORT_TYPES.filter((t) => permissionsOf(user).includes(t.permission));
const reportCentreHandlers = [
  http.get(
    `${API}/report-centre`,
    withAuth(({ user }) => {
      // E2E only: sessionStorage "meno.mock.reportcentre" = "error" makes the centre fail (the error state and Try again).
      try {
        if (sessionStorage.getItem("meno.mock.reportcentre") === "error") return problem(500, "HTTP_500", "Server error.");
      } catch {
        // no sessionStorage: behave normally
      }
      const visible = visibleReports(user);
      const favs = mockReportFavourites[user.id] ?? [];
      const codes = new Set(visible.map((t) => t.code));
      return HttpResponse.json({
        reports: visible.map(({ permission: _p, ...t }) => ({ ...t, favourite: favs.includes(t.code) })),
        recent: (mockReportRecent[user.id] ?? []).filter((r) => codes.has(r.code)),
        filters: mockReportFilters.filter((f) => f.userId === user.id && codes.has(f.reportCode)).map(({ userId: _u, ...f }) => f),
        nameMax: 60,
        searchMax: 100,
        filtersPerReport: 20,
      });
    }),
  ),
  http.put(
    `${API}/report-centre/favourites/:code`,
    withAuth(({ user, params }) => {
      if (!visibleReports(user).some((t) => t.code === params.code)) return problem(404, "REPORTING_REPORT_UNKNOWN", "This report doesn't exist.");
      const favs = mockReportFavourites[user.id] ?? [];
      if (!favs.includes(String(params.code))) {
        mockReportFavourites[user.id] = [...favs, String(params.code)];
        persistedMockStorage.set("report-centre.favourites", mockReportFavourites);
      }
      return new HttpResponse(null, { status: 204 });
    }),
  ),
  http.delete(
    `${API}/report-centre/favourites/:code`,
    withAuth(({ user, params }) => {
      if (!visibleReports(user).some((t) => t.code === params.code)) return problem(404, "REPORTING_REPORT_UNKNOWN", "This report doesn't exist.");
      mockReportFavourites[user.id] = (mockReportFavourites[user.id] ?? []).filter((c) => c !== params.code);
      persistedMockStorage.set("report-centre.favourites", mockReportFavourites);
      return new HttpResponse(null, { status: 204 });
    }),
  ),
  http.post(
    `${API}/report-centre/recent/:code`,
    withAuth(({ user, params }) => {
      if (!visibleReports(user).some((t) => t.code === params.code)) return problem(404, "REPORTING_REPORT_UNKNOWN", "This report doesn't exist.");
      const rest = (mockReportRecent[user.id] ?? []).filter((r) => r.code !== params.code);
      mockReportRecent[user.id] = [{ code: String(params.code), openedAt: new Date().toISOString() }, ...rest].slice(0, 8);
      persistedMockStorage.set("report-centre.recent", mockReportRecent);
      return new HttpResponse(null, { status: 204 });
    }),
  ),
  http.post(
    `${API}/report-centre/saved-filters`,
    withAuth(async ({ user, request }) => {
      const b = await body(request);
      const type = visibleReports(user).find((t) => t.code === b.reportCode);
      if (!type) return problem(404, "REPORTING_REPORT_UNKNOWN", "This report doesn't exist.");
      const name = String(b.name ?? "").trim();
      const search = String(b.search ?? "").trim();
      const from = b.from ? String(b.from) : undefined;
      const to = b.to ? String(b.to) : undefined;
      if (name.length < 2 || name.length > 60) return problem(400, "REPORTING_FILTER_NAME_INVALID", "Enter a name of 2 to 60 characters.");
      if (search && (search.length < 2 || search.length > 100)) return problem(400, "REPORTING_FILTER_SEARCH_INVALID", "Search with 2 to 100 characters.");
      if (((from || to) && !type.supportsDateRange) || (search && !type.supportsSearch)) return problem(400, "REPORTING_FILTER_NOT_SUPPORTED", "This report can't be filtered that way.");
      if (from && to && from > to) return problem(400, "REPORTING_RANGE_INVALID", "The start date can't be after the end date.");
      if (!from && !to && !search) return problem(400, "REPORTING_FILTER_EMPTY", "Choose at least one thing to filter by.");
      if (mockReportFilters.some((f) => f.userId === user.id && f.reportCode === type.code && f.name.toLowerCase() === name.toLowerCase())) return problem(409, "REPORTING_FILTER_NAME_TAKEN", "You already saved a filter with this name for this report.");
      const row: MockReportFilter = { id: newId(), userId: user.id, reportCode: type.code, name, from, to, search: search || undefined };
      mockReportFilters.unshift(row);
      persistedMockStorage.set("report-centre.filters", mockReportFilters);
      const { userId: _u, ...out } = row;
      return HttpResponse.json(out, { status: 201 });
    }),
  ),
  http.delete(
    `${API}/report-centre/saved-filters/:id`,
    withAuth(({ user, params }) => {
      const i = mockReportFilters.findIndex((f) => f.id === params.id && f.userId === user.id);
      if (i < 0) return problem(404, "REPORTING_FILTER_NOT_FOUND", "We couldn't find this saved filter.");
      mockReportFilters.splice(i, 1);
      persistedMockStorage.set("report-centre.filters", mockReportFilters);
      return new HttpResponse(null, { status: 204 });
    }),
  ),
];

// ---- email notification settings (NTF-02). In memory per page load; owner only like the API.
type MockEmailSetting = { enabled: boolean; senderName?: string; replyTo?: string; invoices: boolean; reports: boolean; alerts: boolean; version: number };
const mockEmailSettings = persistedMockStorage.get<Record<string, MockEmailSetting>>("email-settings", {});
const EMAIL_RE = /^[a-z0-9._%+-]+@[a-z0-9-]+(\.[a-z0-9-]+)+$/;
const emailView = (tenantId: string) => {
  const c = mockEmailSettings[tenantId];
  return { enabled: c?.enabled ?? false, senderName: c?.senderName, replyTo: c?.replyTo, invoices: c?.invoices ?? true, reports: c?.reports ?? true, alerts: c?.alerts ?? true, serverConfigured: false, customised: Boolean(c), version: c?.version ?? 0, senderNameMax: 60, emailMax: 254 };
};
const emailSettingHandlers = [
  http.get(`${API}/email-settings`, withAuth(({ user }) => (permissionsOf(user).includes("notification.email.view") ? HttpResponse.json(emailView(user.tenantId)) : denied()))),
  http.put(
    `${API}/email-settings`,
    withAuth(async ({ user, request }) => {
      if (!permissionsOf(user).includes("notification.email.manage")) return denied();
      const b = await body(request);
      const stored = mockEmailSettings[user.tenantId];
      if ((stored?.version ?? 0) !== Number(String(request.headers.get("If-Match") ?? "").replace(/\D/g, ""))) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      const name = String(b.senderName ?? "").trim();
      const reply = String(b.replyTo ?? "").trim().toLowerCase();
      if (name && (name.length < 2 || name.length > 60 || /[<>"@,;: -]/.test(name))) return problem(400, "NOTIFICATION_EMAIL_SENDER_NAME_INVALID", 'Enter a name of 2 to 60 letters or numbers, without < > " @ , ; :');
      if (reply && (reply.length > 254 || !EMAIL_RE.test(reply))) return problem(400, "NOTIFICATION_EMAIL_ADDRESS_INVALID", "Enter a valid email address.");
      const next = { enabled: Boolean(b.enabled), senderName: name || undefined, replyTo: reply || undefined, invoices: Boolean(b.invoices), reports: Boolean(b.reports), alerts: Boolean(b.alerts) };
      const now = emailView(user.tenantId);
      const same = next.enabled === now.enabled && next.senderName === now.senderName && next.replyTo === now.replyTo && next.invoices === now.invoices && next.reports === now.reports && next.alerts === now.alerts;
      if (!same) {
        mockEmailSettings[user.tenantId] = { ...next, version: (stored?.version ?? 0) + 1 };
        persistedMockStorage.set("email-settings", mockEmailSettings);
      }
      const v = emailView(user.tenantId);
      return HttpResponse.json(v, { headers: { ETag: `"${v.version}"` } });
    }),
  ),
  http.post(
    `${API}/email-settings/test`,
    withAuth(async ({ user, request }) => {
      if (!permissionsOf(user).includes("notification.email.manage")) return denied();
      const to = String((await body(request)).to ?? "").trim().toLowerCase();
      if (!to || to.length > 254 || !EMAIL_RE.test(to)) return problem(400, "NOTIFICATION_EMAIL_ADDRESS_INVALID", "Enter a valid email address.");
      const lastTestAt = persistedMockStorage.get<number>("email-settings.last-test-at", 0);
      if (Date.now() - lastTestAt < 30_000) return problem(429, "NOTIFICATION_EMAIL_TEST_TOO_SOON", "A test email was just sent. Wait a few seconds and try again.");
      persistedMockStorage.set("email-settings.last-test-at", Date.now());
      return HttpResponse.json({ serverConfigured: false, sentTo: to });
    }),
  ),
];
// ---- the business's bank accounts and IFSC lookup (ADM-02). Kept per business in memory; only the last four digits are stored.
type MockBankAccount = { id: string; holderName: string; ifsc: string; bankName: string; branchName: string; accountLast4: string; active: boolean; version: number; fingerprint: string };
const mockBankAccounts: Record<string, MockBankAccount[]> = {};
const MOCK_IFSC: Record<string, { bank: string; branch: string }> = { HDFC0001234: { bank: "HDFC Bank", branch: "Anna Nagar" } };
const publicAccount = (a: MockBankAccount) => ({ id: a.id, holderName: a.holderName, ifsc: a.ifsc, bankName: a.bankName, branchName: a.branchName, accountLast4: a.accountLast4, active: a.active, version: a.version });
const bankHandlers = [
  http.get(
    `${API}/reference/ifsc/:ifsc`,
    withAuth(({ params }) => {
      const code = String(params.ifsc).toUpperCase();
      const found = MOCK_IFSC[code];
      return found ? HttpResponse.json({ ifsc: code, ...found }) : problem(404, "REFERENCE_IFSC_NOT_FOUND", "We don't know this IFSC.");
    }),
  ),
  // Supplier bank account (PTY-01): one per supplier, only the last four digits kept.
  http.get(
    `${API}/suppliers/:supplierId/bank-account`,
    withAuth(({ tenant, user, params }) => {
      if (!permissionsOf(user).includes("party.supplier.view")) return denied();
      const k = `${tenant.id}:${String(params.supplierId)}`;
      return HttpResponse.json(bankView(k));
    }),
  ),
  http.post(`${API}/suppliers/:supplierId/bank-account/changes/:changeId/withdraw`, withAuth(({ tenant, params }) => {
    const k = `${tenant.id}:${String(params.supplierId)}`;
    delete mockBankPending[k];
    return HttpResponse.json(bankView(k));
  })),
  http.post(`${API}/suppliers/:supplierId/bank-account/accounts`, withAuth(async ({ tenant, user, request, params }) => {
    if (!permissionsOf(user).includes("party.bank.manage")) return denied();
    const k = `${tenant.id}:${String(params.supplierId)}`;
    const b = (await request.json()) as { holderName: string; ifsc: string; bankName?: string; branchName?: string; accountNumber: string; upiId?: string };
    if (!mockSupplierBank[k]) return problem(409, "PAYMENT_BANK_PRIMARY_FIRST", "Add the main bank account first.");
    if (1 + (mockBankOthers[k]?.length ?? 0) >= 3) return problem(422, "PAYMENT_BANK_TOO_MANY", "A supplier can have up to 3 bank accounts.");
    const known = MOCK_IFSC[b.ifsc.toUpperCase()];
    (mockBankOthers[k] ??= []).push({ id: `acc-${(mockBankOthers[k]?.length ?? 0) + 1}`, holderName: b.holderName.trim(), ifsc: b.ifsc.toUpperCase(), bankName: known?.bank ?? b.bankName ?? "Bank", branchName: known?.branch ?? b.branchName ?? "Branch", accountLast4: b.accountNumber.slice(-4), upiId: b.upiId?.toLowerCase(), primary: false, updatedAt: new Date().toISOString(), version: 0 });
    return HttpResponse.json(bankView(k));
  })),
  http.delete(`${API}/suppliers/:supplierId/bank-account/accounts/:accountId`, withAuth(({ tenant, user, params }) => {
    if (!permissionsOf(user).includes("party.bank.manage")) return denied();
    const k = `${tenant.id}:${String(params.supplierId)}`;
    mockBankOthers[k] = (mockBankOthers[k] ?? []).filter((o) => o.id !== params.accountId);
    return HttpResponse.json(bankView(k));
  })),
  http.post(`${API}/suppliers/:supplierId/bank-account/accounts/:accountId/make-primary`, withAuth(({ tenant, user, params }) => {
    if (!permissionsOf(user).includes("party.bank.approve")) return denied();
    const k = `${tenant.id}:${String(params.supplierId)}`;
    const others = mockBankOthers[k] ?? [];
    const chosen = others.find((o) => o.id === params.accountId);
    const old = mockSupplierBank[k];
    if (chosen && old) {
      mockBankOthers[k] = [...others.filter((o) => o.id !== chosen.id), { ...old, id: old.id ?? "main", primary: false, upiId: old.upiId }];
      mockSupplierBank[k] = { ...chosen, id: chosen.id, version: old.version + 1 };
    }
    return HttpResponse.json(bankView(k));
  })),
  http.put(
    `${API}/suppliers/:supplierId/bank-account`,
    withAuth(async ({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("party.bank.manage")) return denied();
      const b = (await request.json()) as { holderName: string; ifsc: string; bankName?: string; branchName?: string; accountNumber: string; confirmAccountNumber: string; upiId?: string };
      if (b.accountNumber !== b.confirmAccountNumber) return invalid("PAYMENT_BANK_NUMBER_MISMATCH", "The two account numbers don't match.");
      const known = MOCK_IFSC[b.ifsc.toUpperCase()];
      const bankName = known?.bank ?? b.bankName?.trim();
      const branchName = known?.branch ?? b.branchName?.trim();
      if (!bankName) return invalid("PAYMENT_BANK_NAME_REQUIRED", "Enter the bank's name.");
      if (!branchName) return invalid("PAYMENT_BANK_BRANCH_REQUIRED", "Enter the branch.");
      const key = `${tenant.id}:${String(params.supplierId)}`;
      const current = mockSupplierBank[key];
      const shown = request.headers.get("If-Match")?.replaceAll('"', "");
      if ((current ? String(current.version) : undefined) !== shown) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      const account = { holderName: b.holderName.trim(), ifsc: b.ifsc.toUpperCase(), bankName, branchName, accountLast4: b.accountNumber.slice(-4), upiId: b.upiId?.toLowerCase(), updatedAt: new Date().toISOString(), version: current ? current.version + 1 : 0 };
      if (b.holderName.toLowerCase().includes("approval")) {
        mockBankPending[key] = { id: "chg-1", holderName: b.holderName.trim(), ifsc: b.ifsc.toUpperCase(), bankName, branchName, accountLast4: b.accountNumber.slice(-4), requestedAt: new Date().toISOString(), mine: true };
        return HttpResponse.json(bankView(key));
      }
      mockSupplierBank[key] = account;
      return HttpResponse.json(bankView(key));
    }),
  ),
  http.get(
    `${API}/bank-accounts`,
    withAuth(({ tenant, user, request }) => {
      if (!permissionsOf(user).includes("payment.bank.view")) return denied();
      return HttpResponse.json(pageOf((mockBankAccounts[tenant.id] ?? []).map(publicAccount), new URL(request.url).searchParams));
    }),
  ),
  http.post(
    `${API}/bank-accounts`,
    withAuth(async ({ tenant, user, request }) => {
      if (!permissionsOf(user).includes("payment.bank.manage")) return denied();
      const b = (await request.json()) as { holderName: string; ifsc: string; bankName?: string; branchName?: string; accountNumber: string; confirmAccountNumber: string };
      if (b.accountNumber !== b.confirmAccountNumber) return invalid("PAYMENT_BANK_NUMBER_MISMATCH", "The two account numbers don't match.");
      const known = MOCK_IFSC[b.ifsc.toUpperCase()];
      const bank = known?.bank ?? b.bankName?.trim();
      const branch = known?.branch ?? b.branchName?.trim();
      if (!bank) return invalid("PAYMENT_BANK_NAME_REQUIRED", "Enter the bank's name.");
      if (!branch) return invalid("PAYMENT_BANK_BRANCH_REQUIRED", "Enter the branch.");
      const rows = (mockBankAccounts[tenant.id] ??= []);
      const fingerprint = `${b.ifsc.toUpperCase()}:${b.accountNumber}`;
      if (rows.some((r) => r.fingerprint === fingerprint)) return problem(409, "PAYMENT_BANK_ACCOUNT_TAKEN", "This account is already in the list.");
      const row: MockBankAccount = { id: crypto.randomUUID(), holderName: b.holderName.trim(), ifsc: b.ifsc.toUpperCase(), bankName: bank, branchName: branch, accountLast4: b.accountNumber.slice(-4), active: true, version: 0, fingerprint };
      rows.push(row);
      return HttpResponse.json(publicAccount(row), { status: 201 });
    }),
  ),
  http.put(
    `${API}/bank-accounts/:id`,
    withAuth(async ({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("payment.bank.manage")) return denied();
      const row = (mockBankAccounts[tenant.id] ?? []).find((r) => r.id === params.id);
      if (!row) return problem(404, "PAYMENT_BANK_NOT_FOUND", "This bank account doesn't exist.");
      if (request.headers.get("If-Match") !== `"${row.version}"`) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now.");
      const b = (await request.json()) as { holderName: string; active: boolean };
      Object.assign(row, { holderName: b.holderName.trim(), active: b.active, version: row.version + 1 });
      return HttpResponse.json(publicAccount(row));
    }),
  ),
];
// ---- the business's license (LIC-03). One demo key works, and it is clearly fake: MOCK_LICENSE_KEY. Any other key gets the
// same neutral 422 the server gives for unknown, used, revoked and expired keys. 5 tries in 15 minutes per business, like
// the server. sessionStorage "meno.mock.license" (comma separated): "activated" (the business already has a license),
// "ratelimited" (the next try answers 429), "error" (answers 500), "noaccess" (the person isn't the owner).
const MOCK_LICENSE_KEY = "MENODEM0M0CKKEY0TEST000S";
type MockLicense = { planCode: string; planName: string; edition: string; validFrom: string; validUntil: string; keyLast4: string; activatedAt: string; version: number };
const mockLicenses: Record<string, MockLicense> = {};
const mockLicenseTries: Record<string, number[]> = {};
const demoLicense = (): MockLicense => ({ planCode: "RETAIL_STD_1Y", planName: "Retail Standard (1 year)", edition: "RETAIL", validFrom: today(), validUntil: addDays(today(), 364), keyLast4: MOCK_LICENSE_KEY.slice(-4), activatedAt: new Date().toISOString(), version: 0 });
const licenseState = (l: MockLicense | undefined) =>
  l
    ? { activated: true, licenseStatus: "ACTIVE", plan: { code: l.planCode, name: l.planName, edition: l.edition }, validFrom: l.validFrom, validUntil: l.validUntil, keyLast4: l.keyLast4, activatedAt: l.activatedAt, limits: { maxUsers: 5, maxBranches: 1, maxDevices: 2 }, features: ["OFFLINE_BILLING"], trial: false, graceDays: 15, version: l.version }
    : { activated: false, limits: {}, features: [], trial: false, graceDays: 0, version: 0 };
// ---- the home dashboard (RPT-01, DSH-01, DSH-08, ANX-05): the same widget library and landing rules the API reads from
// dashboard_widget / dashboard_landing. sessionStorage "meno.mock.home": "empty" (no insights, zeros), "error" (500).
const HOME_WIDGETS: { code: string; group: string; label: string; kind: "MONEY" | "COUNT" | "LIST"; permission: string; route: string; value?: string }[] = [
  { code: "TODAY_SALES", group: "Sales", label: "Today's sales", kind: "MONEY", permission: "reporting.sales.view", route: "/sales/invoices", value: "18450.00" },
  { code: "NET_SALES", group: "Sales", label: "Net sales", kind: "MONEY", permission: "finance.reports.view", route: "/sales/credit-notes", value: "17900.00" },
  { code: "INVOICES", group: "Sales", label: "Bills today", kind: "COUNT", permission: "sales.dashboard.view", route: "/sales/invoices", value: "42" },
  { code: "GROSS_MARGIN", group: "Sales", label: "Gross margin", kind: "MONEY", permission: "reporting.margin.view", route: "/dashboard/branches", value: "3120.00" },
  { code: "CASH_COLLECTION", group: "Money", label: "Collected today", kind: "MONEY", permission: "finance.reports.view", route: "/dashboard/finance", value: "15200.00" },
  { code: "CREDIT_SALES", group: "Money", label: "Credit sales", kind: "MONEY", permission: "finance.reports.view", route: "/dashboard/finance", value: "3250.00" },
  { code: "RECEIVABLES", group: "Money", label: "Receivables", kind: "MONEY", permission: "finance.reports.view", route: "/dashboard/finance", value: "84200.00" },
  { code: "PAYABLES", group: "Money", label: "Payables", kind: "MONEY", permission: "finance.reports.view", route: "/dashboard/finance", value: "61000.00" },
  { code: "TODAY_PURCHASES", group: "Purchase", label: "Today's purchases", kind: "MONEY", permission: "purchase.dashboard.view", route: "/purchase/invoices", value: "9800.00" },
  { code: "LOW_STOCK", group: "Stock", label: "Low stock", kind: "COUNT", permission: "inventory.dashboard.view", route: "/inventory/low-stock", value: "7" },
  { code: "NEAR_EXPIRY", group: "Stock", label: "Near expiry", kind: "COUNT", permission: "inventory.dashboard.view", route: "/inventory/expiry", value: "4" },
  { code: "EXPIRED", group: "Stock", label: "Expired", kind: "COUNT", permission: "inventory.dashboard.view", route: "/inventory/expired", value: "1" },
  { code: "FAST_MOVING", group: "Stock", label: "Fast-moving", kind: "LIST", permission: "reporting.sales.view", route: "/sales/invoices" },
  { code: "SLOW_MOVING", group: "Stock", label: "Slow-moving", kind: "COUNT", permission: "inventory.dashboard.view", route: "/inventory/stock", value: "12" },
  { code: "BRANCH_PERFORMANCE", group: "Branches", label: "Branch performance", kind: "LIST", permission: "reporting.branch.view", route: "/dashboard/branches" },
];
const HOME_LANDING: { permission: string | null; route: string }[] = [
  { permission: "reporting.dashboard.view", route: "/dashboard" },
  { permission: "sales.wholesale.view", route: "/dashboard/wholesale" },
  { permission: "finance.reports.view", route: "/dashboard/finance" },
  { permission: "inventory.dashboard.view", route: "/dashboard/inventory" },
  { permission: "sales.invoice.create", route: "/sales/pos" },
  { permission: "audit.log.view", route: "/reports/audit" },
  { permission: null, route: "/dashboard" },
];
const homeHandlers = [
  http.get(
    `${API}/dashboard/home`,
    withAuth(({ user }) => {
      if (mockSwitch("meno.mock.home", "error")) return problem(500, "HTTP_500", "Server error.");
      const has = permissionsOf(user);
      const empty = mockSwitch("meno.mock.home", "empty");
      const widgets = HOME_WIDGETS.filter((w) => has.includes(w.permission)).map((w) => ({
        code: w.code,
        group: w.group,
        label: w.label,
        kind: w.kind,
        status: "READY",
        value: w.kind === "LIST" ? undefined : empty ? (w.kind === "MONEY" ? "0.00" : "0") : w.value,
        rows: w.code === "FAST_MOVING" ? (empty ? [] : [{ label: "Paracetamol 500", value: "240" }, { label: "Cetirizine 10", value: "130" }]) : w.code === "BRANCH_PERFORMANCE" ? (empty ? [] : [{ label: "Main shop", value: "182000.00" }, { label: "Second shop", value: "64000.00" }]) : undefined,
        route: w.route,
      }));
      const insights = empty
        ? []
        : [
            ...(has.includes("reporting.sales.view") ? [{ code: "SALES_TREND", tone: "WARN", route: "/sales/invoices", params: { changePct: "-32.5", now: "54000.00", before: "80000.00" } }, { code: "ITEM_TREND", tone: "WARN", route: "/sales/invoices", params: { item: "Paracetamol 500", changePct: "-41.0", now: "1200.00", before: "2034.00" } }] : []),
            ...(has.includes("inventory.dashboard.view") ? [{ code: "NEAR_EXPIRY", tone: "WARN", route: "/inventory/expiry", params: { count: "4", value: "2300.00", days: "90" } }] : []),
          ];
      return HttpResponse.json({ date: today(), landing: (HOME_LANDING.find((r) => r.permission === null || has.includes(r.permission)) ?? { route: "/dashboard" }).route, widgets, insights });
    }),
  ),
];

// ---- the business's plan and trial (PLT-14). sessionStorage "meno.mock.plans": "paid" (already on a paid plan), "busy" (950 bills this month), "error" (500).
// Trial length 14 days like the server default; the edition is the primary company's.
type MockPlan = { id: string; code: string; name: string; edition: string; maxUsers?: number; maxBranches?: number; maxInvoicesPerMonth?: number; features: string[]; durationMonths: number; listPrice: string };
const MOCK_PLANS: MockPlan[] = [
  { id: "00000000-0000-4000-8000-000000000p01", code: "RETAIL_STARTER", name: "Retail Starter", edition: "RETAIL", maxUsers: 3, maxBranches: 1, maxInvoicesPerMonth: 1000, features: ["OFFLINE_BILLING"], durationMonths: 12, listPrice: "9999.00" },
  { id: "00000000-0000-4000-8000-000000000p02", code: "BOTH_GROWTH", name: "Growth", edition: "BOTH", maxUsers: 10, maxBranches: 3, features: ["OFFLINE_BILLING"], durationMonths: 12, listPrice: "24999.00" },
  { id: "00000000-0000-4000-8000-000000000p03", code: "BOTH_TINY", name: "Tiny", edition: "BOTH", maxUsers: 0, maxBranches: 1, features: [], durationMonths: 12, listPrice: "999.00" },
  { id: "00000000-0000-4000-8000-000000000p04", code: "WHOLESALE_PRO", name: "Wholesale Pro", edition: "WHOLESALE", maxUsers: 25, features: ["OFFLINE_BILLING"], durationMonths: 12, listPrice: "49999.00" },
];
type MockSubscription = { planId: string; startsOn: string; endsOn: string; trial: boolean; version: number };
const mockSubscriptions: Record<string, MockSubscription> = {};
const planCatalogue = (tenantId: string, user: Parameters<typeof permissionsOf>[0]) => {
  const sub = mockSubscriptions[tenantId] ?? (mockSwitch("meno.mock.plans", "paid") ? (mockSubscriptions[tenantId] = { planId: MOCK_PLANS[1]!.id, startsOn: today(), endsOn: addDays(today(), 364), trial: false, version: 0 }) : undefined);
  const edition = mockFirms.find((f) => f.primary)?.edition ?? "BOTH";
  const usage = { users: 1, branches: 0, devices: 1, invoicesThisMonth: mockSwitch("meno.mock.plans", "busy") ? 950 : 12 };
  const cur = sub ? MOCK_PLANS.find((p) => p.id === sub.planId) : undefined;
  const daysLeft = sub ? Math.max(0, Math.round((Date.parse(sub.endsOn) - Date.parse(today())) / 86_400_000)) : 0;
  return {
    current: sub && cur ? { planId: cur.id, planCode: cur.code, planName: cur.name, edition: cur.edition, maxUsers: cur.maxUsers, maxBranches: cur.maxBranches, maxInvoicesPerMonth: cur.maxInvoicesPerMonth, features: cur.features, trial: sub.trial, startsOn: sub.startsOn, endsOn: sub.endsOn, daysLeft, ended: sub.endsOn < today(), version: sub.version } : undefined,
    usage,
    meters: (["USERS", "BRANCHES", "DEVICES", "INVOICES"] as const).map((key) => {
      const used = key === "USERS" ? usage.users : key === "BRANCHES" ? usage.branches : key === "DEVICES" ? usage.devices : usage.invoicesThisMonth;
      const limit = key === "USERS" ? cur?.maxUsers : key === "BRANCHES" ? cur?.maxBranches : key === "INVOICES" ? cur?.maxInvoicesPerMonth : undefined;
      const level = limit == null ? "OK" : used >= limit ? "REACHED" : used * 100 >= limit * 80 ? "WARN" : "OK";
      return { key, used, limit, level, enforced: key === "USERS" || key === "BRANCHES" };
    }),
    trial: { enabled: true, days: 14 },
    edition,
    canManage: permissionsOf(user).includes("subscription.plan.manage"),
    plans: MOCK_PLANS.map((p) => {
      const isCurrent = sub?.planId === p.id;
      const reason = isCurrent ? "This is your plan." : sub && !sub.trial ? "Your business already has a plan. Contact MENO to change it." : p.edition !== "BOTH" && p.edition !== edition ? `For ${p.edition === "RETAIL" ? "Retail" : "Wholesale"} businesses only.` : p.maxUsers != null && usage.users > p.maxUsers ? `Your business has ${usage.users} active users; this plan allows ${p.maxUsers}.` : undefined;
      return { ...p, currency: "INR", current: isCurrent, selectable: !reason, reason };
    }),
  };
};
const planHandlers = [
  http.get(
    `${API}/subscription`,
    withAuth(({ tenant, user }) => {
      if (!permissionsOf(user).includes("subscription.plan.view")) return denied();
      if (mockSwitch("meno.mock.plans", "error")) return problem(500, "HTTP_500", "Server error.");
      const body = planCatalogue(tenant.id, user);
      return HttpResponse.json(body, body.current ? { headers: { ETag: `"${body.current.version}"` } } : undefined);
    }),
  ),
  http.post(
    `${API}/subscription/trial`,
    withAuth(async ({ tenant, user, request }) => {
      if (!permissionsOf(user).includes("subscription.plan.manage")) return denied();
      const planId = String((await body(request)).planId ?? "");
      const plan = MOCK_PLANS.find((p) => p.id === planId);
      if (!planId) return problem(400, "SUBSCRIPTION_PLAN_REQUIRED", "Choose a plan.");
      if (!plan) return problem(404, "SUBSCRIPTION_PLAN_NOT_FOUND", "This plan doesn't exist.");
      const existing = mockSubscriptions[tenant.id];
      if (existing?.planId === planId) return HttpResponse.json(planCatalogue(tenant.id, user), { headers: { ETag: `"${existing.version}"` } });
      if (existing && !existing.trial) return problem(409, "SUBSCRIPTION_ALREADY_ACTIVE", "Your business already has a plan. Contact MENO to change it.");
      const view = planCatalogue(tenant.id, user);
      const choice = view.plans.find((p) => p.id === planId);
      if (choice && !choice.selectable) return problem(plan.edition !== "BOTH" && plan.edition !== view.edition ? 422 : 409, plan.edition !== "BOTH" && plan.edition !== view.edition ? "SUBSCRIPTION_EDITION_MISMATCH" : "SUBSCRIPTION_USAGE_OVER_LIMIT", choice.reason ?? "This plan can't be chosen.");
      if (existing) {
        const v = Number(request.headers.get("If-Match")?.replace(/"/g, ""));
        if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
        if (v !== existing.version) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        existing.planId = planId;
        existing.version += 1;
      } else {
        mockSubscriptions[tenant.id] = { planId, startsOn: today(), endsOn: addDays(today(), 14), trial: true, version: 0 };
      }
      mark(tenant, "PLAN");
      const after = planCatalogue(tenant.id, user);
      return HttpResponse.json(after, { headers: { ETag: `"${after.current?.version ?? 0}"` } });
    }),
  ),
];

const licenseHandlers = [
  http.get(
    `${API}/license`,
    withAuth(({ tenant, user }) => {
      if (!permissionsOf(user).includes("subscription.license.view")) return denied();
      if (mockSwitch("meno.mock.license", "error")) return problem(500, "HTTP_500", "Server error.");
      if (mockSwitch("meno.mock.license", "activated")) mockLicenses[tenant.id] ??= demoLicense();
      return HttpResponse.json(licenseState(mockLicenses[tenant.id]));
    }),
  ),
  http.post(
    `${API}/license/activate`,
    withAuth(async ({ tenant, user, request }) => {
      if (!permissionsOf(user).includes("subscription.license.activate")) return denied();
      if (mockSwitch("meno.mock.license", "error")) return problem(500, "HTTP_500", "Server error.");
      const raw = String((await body(request)).licenseKey ?? "");
      if (!raw.trim()) return problem(400, "COMMON_VALIDATION_FAILED", "Some details need a fix. Check the highlighted fields.");
      const tries = (mockLicenseTries[tenant.id] ??= []).filter((t) => Date.now() - t < 15 * 60_000);
      if (mockSwitch("meno.mock.license", "ratelimited") || tries.length >= 5) {
        const retry = tries.length >= 5 ? Math.max(1, Math.ceil(((tries[0] ?? Date.now()) + 15 * 60_000 - Date.now()) / 1000)) : 420;
        return HttpResponse.json(
          { type: "https://meno.app/problems/subscription-license-rate-limited", title: "Too Many Requests", status: 429, detail: "Too many attempts. Try again in a few minutes.", code: "SUBSCRIPTION_LICENSE_RATE_LIMITED", retryAfterSeconds: retry },
          { status: 429, headers: { "Content-Type": "application/problem+json", "Retry-After": String(retry) } },
        );
      }
      mockLicenseTries[tenant.id] = [...tries, Date.now()];
      if (mockLicenses[tenant.id] || mockSwitch("meno.mock.license", "activated")) return problem(409, "SUBSCRIPTION_LICENSE_ALREADY_ACTIVE", "This business already has an active license. To renew or change it, contact MENO support.");
      // The server reads I, L as 1 and O as 0, ignores spaces and hyphens, and compares the check character first.
      const cleaned = raw.toUpperCase().replace(/[\s\u00a0-]/g, "").replace(/[IL]/g, "1").replace(/O/g, "0").replace(/^MEN0/, "MENO");
      if (cleaned !== MOCK_LICENSE_KEY) return problem(422, "SUBSCRIPTION_LICENSE_INVALID", "This license key could not be activated. Check it and try again, or contact support.");
      const l = (mockLicenses[tenant.id] = demoLicense());
      return HttpResponse.json(licenseState(l), { headers: { ETag: `"${l.version}"` } });
    }),
  ),
];
// ---- who gets which alert (ADM-04). A key in the set means "off".
const mockMutes = new Set<string>();
const myAlertList = (tenantId: string, userId: string, roles: string[]) => ({
  alerts: MOCK_ALERT_CHOICES.map(([code, label]) => ({
    code,
    label,
    description: "",
    enabled: !mockMutes.has(`${tenantId}:user:${userId}:${code}`),
    offForMyRoles: roles.length > 0 && roles.every((r) => mockMutes.has(`${tenantId}:role:${r}:${code}`)),
  })),
});
const roleAlertList = (tenantId: string) => ({
  roles: MOCK_ALERT_ROLES.map(([code, label]) => ({ code, label })),
  alerts: MOCK_ALERT_CHOICES.map(([code, label]) => ({ code, label, offRoles: MOCK_ALERT_ROLES.map(([r]) => r).filter((r) => mockMutes.has(`${tenantId}:role:${r}:${code}`)) })),
});
const MOCK_ALERT_CHOICES = [["LOW_STOCK", "Low stock"], ["NEAR_EXPIRY", "Near expiry"], ["CREDIT_OVERDUE", "Credit overdue"], ["LICENCE_EXPIRY", "Licence expiry"], ["DEVICE_NOT_SYNCED", "Device not synced"]] as const;
const MOCK_ALERT_ROLES = [["OWNER", "Business Owner"], ["BRANCH_MANAGER", "Branch Manager"], ["PHARMACIST", "Pharmacist"]] as const;
const setMute = (key: string, enabled: boolean) => void (enabled ? mockMutes.delete(key) : mockMutes.add(key));
const choiceHandlers = [
  http.get(`${API}/notification-choices/mine`, withAuth(({ tenant, user }) => HttpResponse.json(myAlertList(tenant.id, user.id, user.roles)))),
  http.put(
    `${API}/notification-choices/mine/:code`,
    withAuth(async ({ tenant, user, request, params }) => {
      setMute(`${tenant.id}:user:${user.id}:${params.code}`, ((await request.json()) as { enabled: boolean }).enabled);
      return HttpResponse.json(myAlertList(tenant.id, user.id, user.roles));
    }),
  ),
  http.get(`${API}/notification-choices/roles`, withAuth(({ tenant, user }) => (permissionsOf(user).includes("notification.rule.view") ? HttpResponse.json(roleAlertList(tenant.id)) : denied()))),
  http.put(
    `${API}/notification-choices/roles/:role/:code`,
    withAuth(async ({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("notification.rule.manage")) return denied();
      setMute(`${tenant.id}:role:${params.role}:${params.code}`, ((await request.json()) as { enabled: boolean }).enabled);
      return HttpResponse.json(roleAlertList(tenant.id));
    }),
  ),
];
// ---- extra channels for alerts (ADM-04). A key in the set means "on" (opt-in). Local dev has a log-only SMS provider,
// no mail server and no WhatsApp provider, so only SMS can be switched on here, like the API with application-local.yml.
const mockChannelOn = new Set<string>();
const MOCK_CHANNELS = [
  { code: "EMAIL", label: "Email", available: false, unavailableReason: "Switch on alert emails in Email settings. MENO also needs a mail server." },
  { code: "SMS", label: "SMS", available: true },
  { code: "WHATSAPP", label: "WhatsApp", available: false, unavailableReason: "No WhatsApp provider is connected yet." },
] as const;
const myChannelList = (tenantId: string, userId: string) => ({
  alerts: MOCK_ALERT_CHOICES.map(([code, label]) => ({ code, label, channels: MOCK_CHANNELS.map((c) => c.code).filter((c) => mockChannelOn.has(`${tenantId}:user:${userId}:${code}:${c}`)) })),
});
const roleChannelList = (tenantId: string) => ({
  alerts: MOCK_ALERT_CHOICES.map(([code, label]) => ({
    code,
    label,
    roles: MOCK_ALERT_ROLES.map(([role]) => ({ role, channels: MOCK_CHANNELS.map((c) => c.code).filter((c) => mockChannelOn.has(`${tenantId}:role:${role}:${code}:${c}`)) })),
  })),
});
const setChannel = (key: string, channel: string, enabled: boolean) => {
  const known = MOCK_CHANNELS.find((c) => c.code === channel);
  if (!known) return HttpResponse.json({ code: "NOTIFICATION_CHANNEL_UNKNOWN", message: "This channel doesn't exist." }, { status: 404 });
  if (enabled && !known.available) return HttpResponse.json({ code: "NOTIFICATION_CHANNEL_DISABLED", message: `This channel can't send yet. ${"unavailableReason" in known ? known.unavailableReason : ""}` }, { status: 409 });
  if (enabled) mockChannelOn.add(`${key}:${channel}`);
  else mockChannelOn.delete(`${key}:${channel}`);
  return null;
};
const channelHandlers = [
  http.get(`${API}/notification-channels`, withAuth(() => HttpResponse.json({ channels: MOCK_CHANNELS }))),
  http.get(`${API}/notification-channels/mine`, withAuth(({ tenant, user }) => HttpResponse.json(myChannelList(tenant.id, user.id)))),
  http.put(
    `${API}/notification-channels/mine/:code/:channel`,
    withAuth(async ({ tenant, user, request, params }) => {
      const failed = setChannel(`${tenant.id}:user:${user.id}:${params.code}`, String(params.channel), ((await request.json()) as { enabled: boolean }).enabled);
      return failed ?? HttpResponse.json(myChannelList(tenant.id, user.id));
    }),
  ),
  http.get(`${API}/notification-channels/roles`, withAuth(({ tenant, user }) => (permissionsOf(user).includes("notification.rule.view") ? HttpResponse.json(roleChannelList(tenant.id)) : denied()))),
  http.put(
    `${API}/notification-channels/roles/:role/:code/:channel`,
    withAuth(async ({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("notification.rule.manage")) return denied();
      const failed = setChannel(`${tenant.id}:role:${params.role}:${params.code}`, String(params.channel), ((await request.json()) as { enabled: boolean }).enabled);
      return failed ?? HttpResponse.json(roleChannelList(tenant.id));
    }),
  ),
];
// ---- financial dashboard (DSH-05). Zero figures: the mocks keep no month of bills.
const financeHandlers = [
  http.get(
    `${API}/dashboard/finance`,
    withAuth(({ user }) => {
      if (!permissionsOf(user).includes("finance.reports.view")) return denied();
      const ready = (key: string) => ({ key, status: "READY", value: "0.00", reason: null });
      const missing = (key: string, reason: string) => ({ key, status: "NOT_AVAILABLE", value: null, reason });
      const today = new Date().toISOString().slice(0, 10);
      return HttpResponse.json({
        from: `${today.slice(0, 8)}01`,
        to: today,
        tiles: [...["SALES_THIS_MONTH", "PURCHASES_THIS_MONTH", "GST_ON_SALES", "GST_ON_PURCHASES", "OPENING_DUE_TO_YOU", "OPENING_YOU_OWE", "EXPENSES", "CASH", "BANK", "PAYABLES", "GST_LIABILITY", "RECEIVABLES"].map(ready)],
        salesByPaymentMode: [],
      });
    }),
  ),
];
// ---- my keyboard shortcuts (MKT-08). Kept in memory per signed-in person.
const myShortcuts: Record<string, Map<string, string>> = {};
const shortcutsOf = (userId: string) => (myShortcuts[userId] ??= new Map());
const shortcutKeysPattern = /^(F([1-9]|1[0-2])|((Ctrl|Alt)\+){1,2}(Shift\+)?([A-Z0-9]|F([1-9]|1[0-2])|Esc|Del|Enter|Tab|Space|←|↑|→|↓|[-=,./;'\[\]\\]))$/;
const shortcutHandlers = [
  http.get(`${API}/me/shortcuts`, withAuth(({ user }) => HttpResponse.json({ items: [...shortcutsOf(user.id)].map(([shortcutId, keys]) => ({ shortcutId, keys })).sort((a, b) => a.shortcutId.localeCompare(b.shortcutId)) }))),
  http.put(
    `${API}/me/shortcuts/:id`,
    withAuth(async ({ user, request, params }) => {
      const keys = String(((await request.json()) as { keys?: string }).keys ?? "").trim();
      if (!shortcutKeysPattern.test(keys)) return problem(400, "IDENTITY_SHORTCUT_KEYS_INVALID", "Use a function key, or Ctrl or Alt with a key, for example Ctrl+Alt+B.");
      const mine = shortcutsOf(user.id);
      if ([...mine].some(([id, k]) => id !== params.id && k === keys)) return problem(409, "IDENTITY_SHORTCUT_KEYS_TAKEN", "You already use these keys for another shortcut.");
      mine.set(String(params.id), keys);
      return HttpResponse.json({ shortcutId: params.id, keys });
    }),
  ),
  http.delete(`${API}/me/shortcuts/:id`, withAuth(({ user, params }) => { shortcutsOf(user.id).delete(String(params.id)); return new HttpResponse(null, { status: 204 }); })),
  http.delete(`${API}/me/shortcuts`, withAuth(({ user }) => { shortcutsOf(user.id).clear(); return new HttpResponse(null, { status: 204 }); })),
];
// ---- reorder management (/inventory/reorder, PUR-11, MKT-01). One low medicine; the short book is kept in memory per business.
type MockShort = { id: string; itemId: string; itemCode: string; itemName: string; qty: string | null; note: string | null; status: string; createdAt: string; version: number };
const mockShortBook: Record<string, MockShort[]> = {};
const REORDER_ITEM = "00000000-0000-7000-8000-000000000001";
const reorderHandlers = [
  http.get(
    `${API}/reorder/suggestions`,
    withAuth(({ tenant, user }) => {
      if (!permissionsOf(user).includes("purchase.reorder.view")) return denied();
      const item = mockItems().find((i) => i.id === REORDER_ITEM);
      const open = (mockShortBook[tenant.id] ?? []).find((e) => e.status === "OPEN" && e.itemId === REORDER_ITEM);
      const rows = [
        { itemId: REORDER_ITEM, itemCode: item?.code ?? "", itemName: item?.name ?? "Sample medicine", onHand: "4", onOrder: "0", minQty: "10", maxQty: "50", soldQty: "60", avgDailySale: "2.0000", reorderPoint: "24", computedMin: "14", computedMax: "44", suggestedQty: "46", supplierId: "00000000-0000-4000-8000-000000000a01", supplierName: "Sample Distributors", rate: "12.5000", shortBookId: open?.id ?? null, shortBookVersion: open?.version ?? 0, reasons: open ? ["SHORT_BOOK", "BELOW_MINIMUM"] : ["BELOW_MINIMUM"] },
      ];
      const branches = tenant.branches.length ? tenant.branches.map((b) => ({ id: b.id, name: b.details.name ?? "" })) : [{ id: "00000000-0000-7000-8000-0000000000b1", name: "Main shop" }];
      return HttpResponse.json({ branches, branchId: branches[0]?.id ?? null, velocityDays: 30, leadTimeDays: 7, coverDays: 15, canManage: permissionsOf(user).includes("purchase.reorder.manage"), rows });
    }),
  ),
  http.get(`${API}/short-book`, withAuth(({ tenant, user }) => (permissionsOf(user).includes("purchase.reorder.view") ? HttpResponse.json({ items: (mockShortBook[tenant.id] ?? []).filter((e) => e.status === "OPEN") }) : denied()))),
  http.get(
    `${API}/items/search`,
    withAuth(({ request }) => {
      const q = (new URL(request.url).searchParams.get("q") ?? "").toLowerCase();
      return HttpResponse.json({ items: mockItems().filter((i) => i.active && `${i.name} ${i.composition} ${i.code ?? ""}`.toLowerCase().includes(q)).slice(0, 10).map((i) => ({ id: i.id, code: i.code, name: i.name, manufacturerName: null })) });
    }),
  ),
  http.post(
    `${API}/short-book`,
    withAuth(async ({ tenant, user, request }) => {
      if (!permissionsOf(user).includes("purchase.reorder.manage")) return denied();
      const b = (await request.json()) as { itemId: string; qty?: string; note?: string };
      const rows = (mockShortBook[tenant.id] ??= []);
      if (rows.some((e) => e.status === "OPEN" && e.itemId === b.itemId)) return problem(409, "PURCHASE_SHORTBOOK_EXISTS", "This medicine is already in the short book for this branch.");
      const item = mockItems().find((i) => i.id === b.itemId);
      const row: MockShort = { id: crypto.randomUUID(), itemId: b.itemId, itemCode: item?.code ?? "", itemName: item?.name ?? "Medicine", qty: b.qty ?? null, note: b.note ?? null, status: "OPEN", createdAt: new Date().toISOString(), version: 0 };
      rows.unshift(row);
      return HttpResponse.json(row, { status: 201 });
    }),
  ),
  http.post(
    `${API}/short-book/:id/close`,
    withAuth(async ({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("purchase.reorder.manage")) return denied();
      const row = (mockShortBook[tenant.id] ?? []).find((e) => e.id === params.id);
      if (!row) return problem(404, "PURCHASE_SHORTBOOK_NOT_FOUND", "This short book entry doesn't exist.");
      Object.assign(row, { status: ((await request.json()) as { outcome: string }).outcome, version: row.version + 1 });
      return HttpResponse.json(row);
    }),
  ),
];
// ---- purchase import mapping (/purchase/import, PUR-04). Kept in memory per business and supplier.
const mockImportMaps: Record<string, { columns: Record<string, string>; items: Record<string, string> }> = {};
const IMPORT_FIELDS = [["supplierCode", "Supplier item code", true], ["itemName", "Item name", false], ["batchNo", "Batch number", true], ["expiry", "Expiry", true], ["qty", "Quantity", true], ["freeQty", "Free quantity", false], ["rate", "Rate", true], ["mrp", "MRP", true], ["discountPct", "Discount %", false]] as const;
// ---------------------------------------------------------------- purchase inbox (PUR-21): one drafted and one waiting bill in memory
type MockInboxBill = { id: string; sender: string; subject: string; receivedAt: string; fileName: string; hasFile: boolean; supplierId?: string; supplierName?: string; status: string; reasons: string[]; rateChanges: { itemId: string; itemName: string; oldRate: string; newRate: string }[]; invoiceNo?: string; invoiceDate?: string; purchaseInvoiceId?: string; version: number };
const INBOX_BILLS: MockInboxBill[] = [
  { id: "00000000-0000-4000-8000-000000c00001", sender: "billing@sample-distributor.test", subject: "Bill", receivedAt: "2026-01-12T06:30:00Z", fileName: "bill-101.csv", hasFile: true, status: "NEEDS_REVIEW", reasons: ["Choose the supplier: this sender is new."], rateChanges: [], version: 0 },
  { id: "00000000-0000-4000-8000-000000c00002", sender: "accounts@demo-pharma.test", subject: "Invoice", receivedAt: "2026-01-11T06:30:00Z", fileName: "inv-7.pdf", hasFile: true, supplierName: "Demo Pharma", status: "DRAFTED", reasons: [], rateChanges: [{ itemId: "i1", itemName: "Sample Tablet", oldRate: "100", newRate: "110" }], invoiceNo: "DP-7", purchaseInvoiceId: "00000000-0000-4000-8000-000000c00009", version: 1 },
];
let inboxAddress: { branchId: string; token: number } | null = null;
const inboxView = (tenantId: string) => ({
  available: true,
  ...(inboxAddress ? { address: `bills+mock${inboxAddress.token}@bills.example.test`, branchId: inboxAddress.branchId } : {}),
  branches: [{ id: `${tenantId}-main`, name: "Main shop" }],
  maxFileBytes: 5242880,
});
const inboxMay = (user: Parameters<typeof permissionsOf>[0]) => permissionsOf(user).includes("purchase.inbox.manage");
const inboxHandlers = [
  http.get(`${API}/purchase-inbox`, withAuth(({ tenant, user }) => (inboxMay(user) ? HttpResponse.json(inboxView(tenant.id)) : denied()))),
  http.put(
    `${API}/purchase-inbox`,
    withAuth(async ({ tenant, user, request }) => {
      if (!inboxMay(user)) return denied();
      const b = await body(request);
      inboxAddress = { branchId: String(b.branchId), token: (inboxAddress?.token ?? 0) + (b.newAddress || !inboxAddress ? 1 : 0) };
      return HttpResponse.json(inboxView(tenant.id));
    }),
  ),
  http.get(
    `${API}/purchase-inbox/bills`,
    withAuth(({ user, request }) => {
      if (!inboxMay(user)) return denied();
      const p = new URL(request.url).searchParams;
      const status = p.get("status");
      const page = pageOf(INBOX_BILLS.filter((b) => !status || b.status === status), p);
      return HttpResponse.json({ ...page, needsReview: INBOX_BILLS.filter((b) => b.status === "NEEDS_REVIEW").length });
    }),
  ),
  http.post(
    `${API}/purchase-inbox/bills/:id/review`,
    withAuth<{ id: string }>(async ({ user, params, request }) => {
      const bill = INBOX_BILLS.find((b) => b.id === params.id);
      if (!inboxMay(user) || !bill) return denied();
      const b = await body(request);
      bill.supplierId = String(b.supplierId);
      bill.version += 1;
      if (b.invoiceNo && b.invoiceDate) {
        bill.status = "DRAFTED";
        bill.reasons = [];
        bill.invoiceNo = String(b.invoiceNo);
        bill.purchaseInvoiceId = "00000000-0000-4000-8000-000000c00010";
      } else bill.reasons = ["Enter the supplier's invoice number."];
      return HttpResponse.json(bill);
    }),
  ),
  http.post(
    `${API}/purchase-inbox/bills/:id/dismiss`,
    withAuth<{ id: string }>(({ user, params }) => {
      const bill = INBOX_BILLS.find((b) => b.id === params.id);
      if (!inboxMay(user) || !bill) return denied();
      bill.status = "DISMISSED";
      bill.version += 1;
      return HttpResponse.json(bill);
    }),
  ),
];
const importMapView = (tenantId: string, supplierId: string) => {
  const m = mockImportMaps[`${tenantId}:${supplierId}`];
  return {
    fields: IMPORT_FIELDS.map(([key, label, required]) => ({ key, label, required })),
    columns: m?.columns ?? {},
    items: Object.entries(m?.items ?? {}).map(([supplierCode, itemId]) => ({ supplierCode, itemId, itemName: mockItems().find((i) => i.id === itemId)?.name ?? "", usable: true })),
    maxItems: 1000,
  };
};
const purchaseImportHandlers = [
  http.get(`${API}/purchase-import/mappings/:supplierId`, withAuth(({ tenant, user, params }) => (permissionsOf(user).includes("purchase.import.manage") ? HttpResponse.json(importMapView(tenant.id, String(params.supplierId))) : denied()))),
  http.put(
    `${API}/purchase-import/mappings/:supplierId`,
    withAuth(async ({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("purchase.import.manage")) return denied();
      const b = (await request.json()) as { columns: Record<string, string>; items?: { supplierCode: string; itemId: string }[] };
      const key = `${tenant.id}:${String(params.supplierId)}`;
      const m = (mockImportMaps[key] ??= { columns: {}, items: {} });
      m.columns = Object.fromEntries(Object.entries(b.columns).filter(([, v]) => v));
      for (const i of b.items ?? []) m.items[i.supplierCode] = i.itemId;
      return HttpResponse.json(importMapView(tenant.id, String(params.supplierId)));
    }),
  ),
];
// ---- wholesale dashboard (DSH-03). Same shape and rules as reporting WholesaleDashboardService. E2E / dev switches,
// sessionStorage "meno.mock.wholesale" (comma separated): "empty" (a business with no sales or dues yet), "limited" (the
// viewer lacks party.outstanding.view: receivables and credit breaches are left out), "dispatch" (the challan and
// dispatch pages exist and give counts). Orders by status is real (Sales orders page, WHS-01); dispatch is NOT_AVAILABLE
// by default, as on the real API today.
const wholesaleHandlers = [
  http.get(
    `${API}/dashboard/wholesale`,
    withAuth(({ user }) => {
      if (!permissionsOf(user).includes("sales.wholesale.view")) return denied();
      const empty = mockSwitch("meno.mock.wholesale", "empty");
      const limited = mockSwitch("meno.mock.wholesale", "limited") || !permissionsOf(user).includes("party.outstanding.view");
      const withDispatch = mockSwitch("meno.mock.wholesale", "dispatch");
      const ready = (key: string, value: string) => ({ key, status: "READY", value, reason: null });
      const missing = (key: string, reason: string) => ({ key, status: "NOT_AVAILABLE", value: null, reason });
      const orderStatuses = [{ code: "DRAFT", label: "Draft", count: 4 }, { code: "CONFIRMED", label: "Confirmed", count: 2 }, { code: "CANCELLED", label: "Cancelled", count: 0 }];
      const dispatchStages = withDispatch ? [{ code: "TO_DISPATCH", label: "To dispatch", count: 3 }, { code: "DISPATCHED", label: "Dispatched", count: 1 }] : [];
      const customer = "00000000-0000-4000-8000-000000000b03";
      const receivables = empty ? { total: "0.0000", overdue: "0.0000", customers: 0, ageing: [], topDebtors: [] } : { total: "2580.0000", overdue: "200.0000", customers: 5, ageing: [{ label: "Not yet due", fromDays: null, toDays: null, amount: "2380.0000" }, { label: "1-30 days", fromDays: 1, toDays: 30, amount: "200.0000" }, { label: "31-60 days", fromDays: 31, toDays: 60, amount: "0.0000" }], topDebtors: [{ customerId: customer, name: "Ravi Medicals", outstanding: "1500.0000", overdue: "0.0000" }, { customerId: "00000000-0000-4000-8000-000000000b04", name: "Old Traders", outstanding: "200.0000", overdue: "200.0000" }] };
      const creditBreaches = empty ? { overLimit: 0, nearLimit: 0, top: [] } : { overLimit: 1, nearLimit: 1, top: [{ customerId: customer, name: "Ravi Medicals", creditLimit: "1000.0000", outstanding: "1500.0000", overBy: "500.0000" }] };
      return HttpResponse.json({
        tiles: [
          ready("SALES_TODAY", empty ? "0.00" : "2400.00"),
          ready("BILLS_TODAY", empty ? "0" : "4"),
          ready("SALES_THIS_MONTH", empty ? "0.00" : "2400.00"),
          ready("ORDERS_BY_STATUS", "6"),
          withDispatch ? ready("DISPATCH", "4") : missing("DISPATCH", "Needs delivery challans and dispatch (the Challans page DOC-01 and the Dispatch page WHS-05 aren't built yet)."),
          ...(limited ? [] : [ready("RECEIVABLES", empty ? "0.00" : "2580.00"), ready("CREDIT_LIMIT_BREACHES", empty ? "0" : "1")]),
          ready("SALESMAN_PERFORMANCE", empty ? "0" : "2"),
        ],
        topCustomers: empty ? [] : [{ partyId: customer, name: "Ravi Medicals", invoices: 1, total: "1500.00" }],
        showReceivables: !limited,
        showCreditBreaches: !limited,
        receivables: limited ? undefined : receivables,
        creditBreaches: limited ? undefined : creditBreaches,
        salesmen: empty ? [] : [{ kind: "SALESMAN", salesmanId: "00000000-0000-4000-8000-000000000d01", name: "Arun", invoices: 2, total: "1550.00", sharePct: "64.58" }, { kind: "UNASSIGNED", invoices: 1, total: "400.00", sharePct: "16.67" }],
        orderStatuses,
        dispatchStages,
      });
    }),
  ),
];
// ---- customer groups and opening balances (PTY-12, PTY-10). Terms are kept per business and party id in memory.
type MockCustomerGroup = { id: string; name: string; discountPct: string | null; maxDiscountPct: string | null; creditLimit: string | null; creditDays: number | null; active: boolean; version: number; groupType?: string; priceListId?: string };
type MockPriceList = { id: string; name: string; active: boolean; version: number; rates: Record<string, { name: string; rate: string }> };
const PRICE_LIST_STORE = "meno.mock-price-lists.v1";
const mockPriceLists = JSON.parse((typeof sessionStorage === "undefined" ? null : sessionStorage.getItem(PRICE_LIST_STORE)) ?? "{}") as Record<string, MockPriceList[]>;
const keepPriceLists = () => sessionStorage.setItem(PRICE_LIST_STORE, JSON.stringify(mockPriceLists));
const GROUP_TYPES = [{ code: "INDIVIDUAL", label: "Individual" }, { code: "RETAILER", label: "Retailer" }, { code: "HOSPITAL", label: "Hospital" }, { code: "INSTITUTION", label: "Institution" }];
const priceListView = (l: MockPriceList) => ({ id: l.id, name: l.name, active: l.active, items: Object.keys(l.rates).length, version: l.version });
const mockCustomerGroups: Record<string, MockCustomerGroup[]> = {};
const mockTerms: Record<string, { groupId: string | null; openingBalance: string | null; openingSide: string | null; version: number; discountPct?: string | null; maxDiscountPct?: string | null; cashDiscountPct?: string | null; specialDiscountPct?: string | null }> = {};
const termsOf = (tenantId: string, partyId: string) => (mockTerms[`${tenantId}:${partyId}`] ??= { groupId: null, openingBalance: null, openingSide: null, version: 0 });
const groupView = (tenantId: string, g: MockCustomerGroup) => ({ ...g, priceListName: (mockPriceLists[tenantId] ?? []).find((l) => l.id === g.priceListId)?.name, customers: Object.entries(mockTerms).filter(([k, t]) => k.startsWith(`${tenantId}:`) && t.groupId === g.id).length });
const termsView = (tenantId: string, partyId: string) => {
  const t = termsOf(tenantId, partyId);
  const group = (mockCustomerGroups[tenantId] ?? []).find((g) => g.id === t.groupId);
  return { partyId, ...t, groupName: group?.name ?? null, groupDiscountPct: group?.discountPct ?? null, groupMaxDiscountPct: group?.maxDiscountPct ?? null };
};
const twoDp = (v?: string) => (v ? (v.includes(".") ? v.padEnd(v.indexOf(".") + 3, "0") : `${v}.00`) : null);
const partyTermHandlers = [
  http.get(`${API}/customer-groups/options`, withAuth(({ tenant, user }) => (permissionsOf(user).includes("party.group.view") ? HttpResponse.json({ types: GROUP_TYPES, priceLists: (mockPriceLists[tenant.id] ?? []).filter((l) => l.active).map((l) => ({ id: l.id, name: l.name, active: true })) }) : denied()))),
  http.get(`${API}/price-lists`, withAuth(({ tenant, user }) => (permissionsOf(user).includes("pricing.pricelist.view") ? HttpResponse.json({ priceLists: (mockPriceLists[tenant.id] ?? []).map(priceListView) }) : denied()))),
  http.post(
    `${API}/price-lists`,
    withAuth(async ({ tenant, user, request }) => {
      if (!permissionsOf(user).includes("pricing.pricelist.manage")) return denied();
      const { name } = (await request.json()) as { name: string };
      const rows = (mockPriceLists[tenant.id] ??= []);
      if (rows.some((l) => l.name.toLowerCase() === name.toLowerCase())) return problem(409, "PRICING_PRICE_LIST_NAME_TAKEN", "You already have a price list with this name.");
      const row: MockPriceList = { id: crypto.randomUUID(), name, active: true, version: 0, rates: {} };
      rows.push(row);
      keepPriceLists();
      return HttpResponse.json(priceListView(row), { status: 201 });
    }),
  ),
  http.put(
    `${API}/price-lists/:id`,
    withAuth(async ({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("pricing.pricelist.manage")) return denied();
      const row = (mockPriceLists[tenant.id] ?? []).find((l) => l.id === params.id);
      if (!row) return problem(404, "PRICING_PRICE_LIST_NOT_FOUND", "This price list doesn't exist.");
      const b = (await request.json()) as { name: string; active: boolean };
      Object.assign(row, { name: b.name, active: b.active, version: row.version + 1 });
      keepPriceLists();
      return HttpResponse.json(priceListView(row));
    }),
  ),
  http.get(
    `${API}/price-lists/:id/items`,
    withAuth(({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("pricing.pricelist.view")) return denied();
      const row = (mockPriceLists[tenant.id] ?? []).find((l) => l.id === params.id);
      if (!row) return problem(404, "PRICING_PRICE_LIST_NOT_FOUND", "This price list doesn't exist.");
      const q = (new URL(request.url).searchParams.get("q") ?? "").toLowerCase();
      const items = Object.entries(row.rates).filter(([, r]) => !q || r.name.toLowerCase().includes(q)).map(([itemId, r]) => ({ itemId, itemName: r.name, rate: r.rate }));
      return HttpResponse.json({ items, page: 0, size: 25, totalItems: items.length, totalPages: items.length ? 1 : 0 });
    }),
  ),
  http.put(
    `${API}/price-lists/:id/items/:itemId`,
    withAuth(async ({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("pricing.pricelist.manage")) return denied();
      const row = (mockPriceLists[tenant.id] ?? []).find((l) => l.id === params.id);
      if (!row) return problem(404, "PRICING_PRICE_LIST_NOT_FOUND", "This price list doesn't exist.");
      const { rate } = (await request.json()) as { rate: string };
      const id = String(params.itemId);
      row.rates[id] = { name: mockItems().find((i) => i.id === id)?.name ?? "Medicine", rate: twoDp(rate) ?? rate };
      keepPriceLists();
      return new HttpResponse(null, { status: 204 });
    }),
  ),
  http.delete(
    `${API}/price-lists/:id/items/:itemId`,
    withAuth(({ tenant, user, params }) => {
      if (!permissionsOf(user).includes("pricing.pricelist.manage")) return denied();
      const row = (mockPriceLists[tenant.id] ?? []).find((l) => l.id === params.id);
      if (row) delete row.rates[String(params.itemId)];
      keepPriceLists();
      return new HttpResponse(null, { status: 204 });
    }),
  ),
  http.get(`${API}/customer-groups`, withAuth(({ tenant, user }) => (permissionsOf(user).includes("party.group.view") ? HttpResponse.json({ groups: (mockCustomerGroups[tenant.id] ?? []).map((g) => groupView(tenant.id, g)) }) : denied()))),
  http.post(
    `${API}/customer-groups`,
    withAuth(async ({ tenant, user, request }) => {
      if (!permissionsOf(user).includes("party.group.manage")) return denied();
      const b = (await request.json()) as { name: string; discountPct?: string; maxDiscountPct?: string; creditLimit?: string; creditDays?: number; active: boolean; groupType?: string; priceListId?: string };
      const rows = (mockCustomerGroups[tenant.id] ??= []);
      if (rows.some((g) => g.name.toLowerCase() === b.name.toLowerCase())) return problem(409, "PARTY_GROUP_NAME_TAKEN", "You already have a group with this name.");
      const row: MockCustomerGroup = { id: crypto.randomUUID(), name: b.name, discountPct: twoDp(b.discountPct), maxDiscountPct: twoDp(b.maxDiscountPct), creditLimit: twoDp(b.creditLimit), creditDays: b.creditDays ?? null, active: b.active, version: 0, groupType: b.groupType, priceListId: b.priceListId };
      rows.push(row);
      return HttpResponse.json(groupView(tenant.id, row), { status: 201 });
    }),
  ),
  http.put(
    `${API}/customer-groups/:id`,
    withAuth(async ({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("party.group.manage")) return denied();
      const row = (mockCustomerGroups[tenant.id] ?? []).find((g) => g.id === params.id);
      if (!row) return problem(404, "PARTY_GROUP_NOT_FOUND", "This customer group doesn't exist.");
      const b = (await request.json()) as { name: string; discountPct?: string; maxDiscountPct?: string; creditLimit?: string; creditDays?: number; active: boolean; groupType?: string; priceListId?: string };
      Object.assign(row, { name: b.name, discountPct: twoDp(b.discountPct), maxDiscountPct: twoDp(b.maxDiscountPct), creditLimit: twoDp(b.creditLimit), creditDays: b.creditDays ?? null, active: b.active, groupType: b.groupType, priceListId: b.priceListId, version: row.version + 1 });
      return HttpResponse.json(groupView(tenant.id, row));
    }),
  ),
  http.get(`${API}/parties/:id/terms`, withAuth(({ tenant, params }) => HttpResponse.json(termsView(tenant.id, String(params.id))))),
  http.put(
    `${API}/parties/:id/opening-balance`,
    withAuth(async ({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("party.opening.manage")) return denied();
      const b = (await request.json()) as { amount?: string; side?: string };
      const t = termsOf(tenant.id, String(params.id));
      const amount = twoDp(b.amount);
      Object.assign(t, { openingBalance: amount, openingSide: amount ? (b.side ?? null) : null, version: t.version + 1 });
      return HttpResponse.json(termsView(tenant.id, String(params.id)));
    }),
  ),
  http.put(
    `${API}/parties/:id/discounts`,
    withAuth(async ({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("party.discount.manage")) return denied();
      const b = (await request.json()) as { discountPct?: string; maxDiscountPct?: string; cashDiscountPct?: string; specialDiscountPct?: string };
      const t = termsOf(tenant.id, String(params.id));
      Object.assign(t, { discountPct: twoDp(b.discountPct), maxDiscountPct: twoDp(b.maxDiscountPct), cashDiscountPct: twoDp(b.cashDiscountPct), specialDiscountPct: twoDp(b.specialDiscountPct), version: t.version + 1 });
      return HttpResponse.json(termsView(tenant.id, String(params.id)));
    }),
  ),
  // Default transport (PTY-26). Options are the platform lists transport_mode / vehicle_type; "meno.mock.transport" = "off" switches the tenant setting off.
  http.get(
    `${API}/parties/:id/transport-defaults`,
    withAuth(({ tenant, user, params }) => {
      const perms = permissionsOf(user);
      if (!perms.includes("party.supplier.view") && !perms.includes("party.customer.view")) return denied();
      return HttpResponse.json(transportView(tenant.id, String(params.id)), { headers: { ETag: `"${transportOf(tenant.id, String(params.id)).version}"` } });
    }),
  ),
  http.put(
    `${API}/parties/:id/transport-defaults`,
    withAuth(async ({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("party.transport.manage")) return denied();
      const id = String(params.id);
      const t = transportOf(tenant.id, id);
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== t.version) return conflict();
      if (mockSwitch("meno.mock.transport", "off")) return problem(422, "PARTY_TRANSPORT_DEFAULTS_OFF", "Default transport is switched off. Turn it on in Settings first.");
      const b = (await request.json()) as { transporterId?: string | null; transportMode?: string | null; vehicleType?: string | null };
      if (b.transportMode && !TRANSPORT_MODES.some((o) => o.code === b.transportMode)) return problem(422, "PARTY_TRANSPORT_MODE_INVALID", "Choose a transport mode from the list.");
      if (b.vehicleType && !VEHICLE_TYPES.some((o) => o.code === b.vehicleType)) return problem(422, "PARTY_VEHICLE_TYPE_INVALID", "Choose a vehicle type from the list.");
      if (b.transporterId && b.transporterId !== t.transporterId) {
        const found = mastersOf(tenant.id, "transporters").find((m) => m.id === b.transporterId);
        if (!found?.active) return problem(422, "PARTY_TRANSPORTER_INVALID", "Choose an active transporter from your list.");
      }
      Object.assign(t, { transporterId: b.transporterId ?? null, transportMode: b.transportMode ?? null, vehicleType: b.vehicleType ?? null, version: t.version + 1 });
      return HttpResponse.json(transportView(tenant.id, id), { headers: { ETag: `"${t.version}"` } });
    }),
  ),
  http.put(
    `${API}/parties/:id/group`,
    withAuth(async ({ tenant, user, request, params }) => {
      if (!permissionsOf(user).includes("party.group.manage")) return denied();
      const t = termsOf(tenant.id, String(params.id));
      Object.assign(t, { groupId: ((await request.json()) as { groupId?: string }).groupId ?? null, version: t.version + 1 });
      return HttpResponse.json(termsView(tenant.id, String(params.id)));
    }),
  ),
];
// ---- retail dashboard (DSH-02): every tile NOT_AVAILABLE with no value until the sales tables exist (reasons copied from the backend)
const retailDashboardHandlers = [
  http.get(
    `${API}/dashboard/retail`,
    withAuth(({ user }) => {
      if (!permissionsOf(user).includes("sales.dashboard.view")) return denied();
      // E2E only: sessionStorage "meno.mock.retail" = "error" makes the dashboard fail (the error state and Try again).
      try {
        if (sessionStorage.getItem("meno.mock.retail") === "error") return problem(500, "HTTP_500", "Server error.");
      } catch {
        // no sessionStorage: behave normally
      }
      const tile = (key: string, reason: string) => ({ key, status: "NOT_AVAILABLE", reason });
      return HttpResponse.json({
        tiles: [
          tile("COUNTER_SALES", "Needs counter bills (not built yet)."),
          tile("BILLS_TODAY", "Needs counter bills (not built yet)."),
          tile("COLLECTIONS_BY_MODE", "Needs counter bills and their payment modes (not built yet)."),
          tile("RETURNS", "Needs sales returns (not built yet)."),
          tile("TOP_ITEMS", "Needs posted bill lines to rank items (no bill can be posted yet)."),
        ],
      });
    }),
  ),
];
const supplierHandlers = [
  http.get(
    `${API}/suppliers`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("party.supplier.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("PARTY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const active = p.get("active");
      const all = MOCK_SUPPLIERS.filter((s) => (!q || `${s.name} ${s.code ?? ""} ${s.gstin ?? ""} ${s.phone ?? ""}`.toLowerCase().includes(q)) && (active == null || s.active === (active === "true")))
        .sort((a, b) => Number(b.name.toLowerCase().startsWith(q)) - Number(a.name.toLowerCase().startsWith(q)) || a.name.localeCompare(b.name))
        .map((s) => ({ ...s, updatedAt: "2026-12-01T10:00:00Z", version: 0 }));
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.get(
    `${API}/suppliers/:id`,
    withAuth(({ user, params }) => {
      if (!permissionsOf(user).includes("party.supplier.view")) return denied();
      const id = String(params.id);
      if (!UUID_SHAPE.test(id)) return invalid("COMMON_VALIDATION_FAILED", "This isn't a valid supplier id.");
      const s = MOCK_SUPPLIERS.find((m) => m.id === id);
      if (!s) return problem(404, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
      const detail = { ...s, ...mergedView(s.id, s.active), stateName: s.stateCode ? MOCK_STATE_NAMES[s.stateCode] : undefined, createdAt: "2026-11-20T09:30:00Z", updatedAt: "2026-12-01T10:00:00Z", version: 0, profile: withScans(PARTY_PROFILES.get(s.id) ?? EMPTY_PROFILE) };
      return HttpResponse.json(detail, { headers: { ETag: '"0"' } });
    }),
  ),
];
// ---- Party merge (PTY-31). Sample parties only; the merge is remembered in sessionStorage so details show "Merged into".
// E2E only: sessionStorage "meno.mock.partyMerge" (comma separated) = "gstin" (every pair shows differing GSTINs), "mismatch"
// (the preview answers 422 kind mismatch), "forbidden" (merge answers 403), "error" (500), "clash" (422 document clash),
// "conflict" (409 stale version).
const MERGED_KEY = "meno.mock.partyMerged";
const mergedParties = (): Record<string, { intoId: string; intoName: string }> => {
  try {
    return JSON.parse(sessionStorage.getItem(MERGED_KEY) ?? "{}") as Record<string, { intoId: string; intoName: string }>;
  } catch {
    return {};
  }
};
/** The "Merged into" fields a detail answer carries, and that the party is inactive then. */
const mergedView = (id: string, active: boolean) => {
  const m = mergedParties()[id];
  return m ? { active: false, mergedIntoId: m.intoId, mergedIntoName: m.intoName } : { active };
};
const MOCK_CITIES: Record<string, string> = { "27": "Mumbai", "29": "Bengaluru", "32": "Kochi", "33": "Chennai", "36": "Hyderabad" };
type MergeParty = { id: string; kind: string; code?: string; name: string; gstin?: string; city?: string; phone?: string; creditDays?: number; active: boolean; groupType?: string; priceListId?: string };
function mergePartiesOf(user: MockUser, kind: string): MergeParty[] {
  const merged = mergedParties();
  const rows: MergeParty[] =
    kind === "SUPPLIER"
      ? MOCK_SUPPLIERS.map((s) => ({ ...s, kind, city: s.stateCode ? MOCK_CITIES[s.stateCode] : undefined }))
      : customersFor(user).filter((c) => c.type === kind).map((c) => ({ ...c, kind, city: c.stateCode ? MOCK_CITIES[c.stateCode] : undefined }));
  return rows.filter((r) => !merged[r.id]);
}
const findMergeParty = (user: MockUser, id: string): MergeParty | undefined =>
  (["SUPPLIER", "CUSTOMER", "RETAILER"] as const).flatMap((k) => mergePartiesOf(user, k)).find((p) => p.id === id) ??
  (mergedParties()[id] ? ({ id, kind: "", name: "", active: false } as MergeParty) : undefined);
const mergeSide = (p: MergeParty) => ({ id: p.id, code: p.code, name: p.name, gstin: p.gstin, city: p.city, active: p.active, version: 0 });
function mergeLinks(kind: string, dupId: string, keepId: string) {
  const n = (id: string, base: number) => (id.charCodeAt(id.length - 1) % 4) + base;
  const rows: [string, string, boolean, number][] =
    kind === "SUPPLIER"
      ? [["purchaseInvoices", "Purchase invoices", true, 3], ["payments", "Payments made", true, 2], ["supplierPrices", "Price list entries", true, 1], ["contacts", "Contacts", false, 1], ["addresses", "Addresses", false, 1], ["bankAccount", "Bank account", false, 1]]
      : [["salesInvoices", "Sales invoices", true, 4], ["receipts", "Receipts", true, 2], ["contacts", "Contacts", false, 1], ["addresses", "Addresses", false, 1], ["healthNotes", "Health notes", false, 1]];
  return rows.map(([key, label, moves, base]) => ({ key, label, moves, mergeCount: Math.max(1, n(dupId, base) - 1), keepCount: n(keepId, base) + 1 }));
}
const partyMergeHandlers = [
  http.get(
    `${API}/parties/merge/candidates`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("party.record.merge")) return denied();
      const p = new URL(request.url).searchParams;
      const kind = p.get("kind")?.toUpperCase() ?? "";
      if (!["SUPPLIER", "CUSTOMER", "RETAILER"].includes(kind)) return invalid("COMMON_VALIDATION_FAILED", "Choose suppliers, customers or retailers.");
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("PARTY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const all = mergePartiesOf(user, kind)
        .filter((c) => !q || `${c.name} ${c.code ?? ""} ${c.gstin ?? ""} ${c.phone ?? ""}`.toLowerCase().includes(q))
        .sort((a, b) => Number(b.name.toLowerCase().startsWith(q)) - Number(a.name.toLowerCase().startsWith(q)) || a.name.localeCompare(b.name))
        .map(mergeSide);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.get(
    `${API}/parties/merge/preview`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("party.record.merge")) return denied();
      const p = new URL(request.url).searchParams;
      const keep = findMergeParty(user, p.get("keepId") ?? "");
      const dup = findMergeParty(user, p.get("mergeId") ?? "");
      if (!keep || !dup) return problem(404, "PARTY_NOT_FOUND", "This party doesn't exist.");
      if (keep.id === dup.id) return problem(422, "PARTY_MERGE_SAME", "Pick two different parties to merge.");
      if (!keep.kind || !dup.kind) return problem(422, "PARTY_MERGE_ALREADY_MERGED", "A party that was already merged into another can't be merged again.");
      if (mockSwitch("meno.mock.partyMerge", "mismatch") || keep.kind !== dup.kind) return problem(422, "PARTY_MERGE_KIND_MISMATCH", "A supplier, a customer and a retailer can only be merged with their own kind.");
      if (!keep.active || !dup.active) return problem(422, "PARTY_MERGE_INACTIVE", "Both parties must be active to be merged.");
      const gstinDiffers = mockSwitch("meno.mock.partyMerge", "gstin") ? true : Boolean(keep.gstin && dup.gstin && keep.gstin !== dup.gstin);
      const field = (key: string, label: string, a: string | undefined, b: string | undefined) => ({ key, label, keepValue: a, mergeValue: b, differs: (a ?? "") !== (b ?? "") });
      return HttpResponse.json({
        kind: keep.kind,
        keep: mergeSide(keep),
        merge: mergeSide(dup),
        fields: [
          field("name", "Name", keep.name, dup.name),
          field("code", "Code", keep.code, dup.code),
          field("gstin", "GSTIN", keep.gstin, dup.gstin),
          field("city", "City", keep.city, dup.city),
          field("phone", "Phone", keep.phone, dup.phone),
          field("creditDays", "Credit days", keep.creditDays?.toString(), dup.creditDays?.toString()),
        ],
        gstinDiffers,
        links: mergeLinks(keep.kind, dup.id, keep.id),
      });
    }),
  ),
  http.post(
    `${API}/parties/merge`,
    withAuth(async ({ user, request }) => {
      if (!permissionsOf(user).includes("party.record.merge") || mockSwitch("meno.mock.partyMerge", "forbidden")) return denied();
      if (mockSwitch("meno.mock.partyMerge", "error")) return problem(500, "COMMON_INTERNAL_ERROR", "Something went wrong.");
      const b = await body(request);
      const keepId = str(b.keepId);
      const mergeId = str(b.mergeId);
      if (!keepId || !mergeId || typeof b.keepVersion !== "number" || typeof b.mergeVersion !== "number") return invalid("COMMON_VALIDATION_FAILED", "Choose the two parties to merge.");
      if (keepId === mergeId) return problem(422, "PARTY_MERGE_SAME", "Pick two different parties to merge.");
      const keep = findMergeParty(user, keepId);
      const dup = findMergeParty(user, mergeId);
      if (!keep || !dup) return problem(404, "PARTY_NOT_FOUND", "This party doesn't exist.");
      if (!keep.kind || !dup.kind) return problem(422, "PARTY_MERGE_ALREADY_MERGED", "A party that was already merged into another can't be merged again.");
      if (keep.kind !== dup.kind) return problem(422, "PARTY_MERGE_KIND_MISMATCH", "A supplier, a customer and a retailer can only be merged with their own kind.");
      if (!keep.active || !dup.active) return problem(422, "PARTY_MERGE_INACTIVE", "Both parties must be active to be merged.");
      if (mockSwitch("meno.mock.partyMerge", "conflict")) return conflict();
      const differs = mockSwitch("meno.mock.partyMerge", "gstin") ? true : Boolean(keep.gstin && dup.gstin && keep.gstin !== dup.gstin);
      if (differs && b.confirmGstinDiffers !== true) return problem(422, "PARTY_MERGE_GSTIN_MISMATCH", "The two GSTINs differ. Confirm they are the same business to merge them.");
      if (mockSwitch("meno.mock.partyMerge", "clash")) return problem(422, "PARTY_MERGE_DOCUMENT_CLASH", "Both suppliers booked supplier invoice INV-1001 in financial year 2026-27. Correct one of them and merge again.");
      sessionStorage.setItem(MERGED_KEY, JSON.stringify({ ...mergedParties(), [dup.id]: { intoId: keep.id, intoName: keep.name } }));
      const moved = mergeLinks(keep.kind, dup.id, keep.id).filter((l) => l.moves).map((l) => ({ key: l.key, label: l.label, count: l.mergeCount }));
      return HttpResponse.json({ kind: keep.kind, survivor: { id: keep.id, code: keep.code, name: keep.name, version: 1 }, mergedId: dup.id, moved }, { headers: { ETag: '"1"' } });
    }),
  ),
];
// ---- Add supplier / Add customer (PTY-01/02/03, PTY-16 to PTY-19, PTY-24): the options and the create calls. Parties
// are pushed into the sample lists above, so they show in the lists and details until the page is reloaded.
type MockProfile = { gstStatus?: string; gstLegalName?: string; gstCheckedAt?: string; kind?: string; registrationType?: string; rateMode?: string; creditLimit?: string; contacts: Record<string, unknown>[]; addresses: Record<string, unknown>[]; licences: Record<string, unknown>[] };
const EMPTY_PROFILE: MockProfile = { contacts: [], addresses: [], licences: [] };
const PARTY_PROFILES = new Map<string, MockProfile>();
const withScans = (profile: MockProfile) => ({
  ...profile,
  licences: profile.licences.map((l) => ({ ...l, hasScan: Object.keys(mockLicenceScans).some((k) => k.endsWith(`:${String(l.id)}`)) })),
});
const partyCounters: Record<string, number> = { SUPPLIER: 0, CUSTOMER: 0, RETAILER: 0 };
const PARTY_OPTIONS = {
  supplierTypes: [["MANUFACTURER", "Manufacturer"], ["DISTRIBUTOR", "Distributor"], ["STOCKIST", "Stockist"], ["CNF_AGENT", "C&F agent"], ["SUPER_STOCKIST", "Super stockist"], ["OTHER", "Other"]].map(([code, label]) => ({ code, label })),
  customerTypes: [["RETAIL", "Retail (person)"], ["RETAILER", "Retailer (pharmacy)"], ["HOSPITAL", "Hospital"], ["CLINIC", "Clinic"], ["INSTITUTION", "Institution"]].map(([code, label]) => ({ code, label })),
  registrationTypes: [
    { code: "REGULAR", label: "Regular", gstinRule: "REQUIRED", inputCredit: true },
    { code: "COMPOSITION", label: "Composition", gstinRule: "REQUIRED", inputCredit: false },
    { code: "UNREGISTERED", label: "Unregistered", gstinRule: "NOT_ALLOWED", inputCredit: false },
    { code: "SEZ", label: "SEZ", gstinRule: "REQUIRED" },
    { code: "OVERSEAS", label: "Overseas", gstinRule: "NOT_ALLOWED" },
  ],
  rateModes: [{ code: "EXCLUSIVE", label: "Exclusive of GST" }, { code: "INCLUSIVE", label: "Inclusive of GST" }],
  contactTypes: [["PRIMARY", "Primary"], ["ACCOUNTS", "Accounts"], ["ORDERS", "Orders"], ["SALES_REP", "Sales rep"]].map(([code, label]) => ({ code, label })),
  addressTypes: [["BILLING", "Billing"], ["SHIPPING", "Shipping"], ["GODOWN", "Godown"]].map(([code, label]) => ({ code, label })),
  licenceKinds: [["DRUG", "Drug licence"], ["FSSAI", "FSSAI licence"], ["NDPS", "Narcotic (NDPS) licence"]].map(([code, label]) => ({ code, label })),
  drugLicenceForms: ["20", "21", "20B", "21B", "20C", "21C"].map((code) => ({ code, label: `Form ${code}` })),
};
/** Mirrors PartyAddService: the rules that need more than the shape of a field. Returns a Problem response or null. */
function checkNewParty(b: Record<string, unknown>, list: { name: string; gstin?: string; code?: string }[], noun: string) {
  const bad = (status: number, code: string, message: string, field: string) => HttpResponse.json({ type: "about:blank", title: "Error", status, code, detail: message, field }, { status, headers: { "Content-Type": "application/problem+json" } });
  const reg = PARTY_OPTIONS.registrationTypes.find((r) => r.code === b.registrationType);
  if (!reg) return bad(422, "PARTY_OPTION_INVALID", "Choose the GST registration type from the list.", "registrationType");
  const gstin = b.gstin ? String(b.gstin).toUpperCase() : "";
  if (!gstin && reg.gstinRule === "REQUIRED") return bad(422, "PARTY_GSTIN_REQUIRED", `A ${reg.label} party needs a GSTIN.`, "gstin");
  if (gstin && reg.gstinRule === "NOT_ALLOWED") return bad(422, "PARTY_GSTIN_NOT_ALLOWED", `A ${reg.label} party has no GSTIN. Clear it or change the registration type.`, "gstin");
  if (gstin && checkGstin(gstin)) return bad(422, "PARTY_GSTIN_INVALID", "This GSTIN has a typing mistake: the last character doesn't match.", "gstin");
  const contacts = (b.contacts as { type: string; mobile?: string }[]) ?? [];
  const primaries = contacts.filter((c) => c.type === "PRIMARY");
  if (primaries.length !== 1) return bad(422, primaries.length ? "PARTY_PRIMARY_CONTACT_DUPLICATE" : "PARTY_PRIMARY_CONTACT_REQUIRED", primaries.length ? "Only one contact can be the primary contact." : "Add one primary contact.", "contacts");
  if (!primaries[0]?.mobile) return bad(422, "PARTY_CONTACT_MOBILE_REQUIRED", "The primary contact needs a mobile number.", `contacts.${contacts.indexOf(primaries[0]!)}.mobile`);
  const addresses = (b.addresses as { type: string; stateCode: string }[]) ?? [];
  const billings = addresses.filter((a) => a.type === "BILLING");
  if (billings.length !== 1) return bad(422, billings.length ? "PARTY_BILLING_ADDRESS_DUPLICATE" : "PARTY_BILLING_ADDRESS_REQUIRED", billings.length ? "A party has one billing address." : "Add the billing address.", "addresses");
  if (gstin && billings[0]!.stateCode !== gstin.slice(0, 2)) return bad(422, "PARTY_GSTIN_STATE_MISMATCH", "The billing address state doesn't match the GSTIN state.", `addresses.${addresses.indexOf(billings[0]!)}.stateCode`);
  const name = tidyName(String(b.name ?? "")).toLowerCase();
  if (list.some((p) => p.name.toLowerCase() === name)) return bad(409, `PARTY_${noun}_NAME_TAKEN`, `A ${noun.toLowerCase()} with this name already exists.`, "name");
  if (gstin && list.some((p) => p.gstin === gstin)) return bad(409, `PARTY_${noun}_GSTIN_TAKEN`, `A ${noun.toLowerCase()} with this GSTIN already exists.`, "gstin");
  if (b.code && [...MOCK_SUPPLIERS, ...MOCK_CUSTOMERS].some((p) => p.code?.toLowerCase() === String(b.code).toLowerCase())) return bad(409, "PARTY_CODE_TAKEN", "This code is already used. Pick another.", "code");
  return null;
}
function profileOf(b: Record<string, unknown>): MockProfile {
  const withId = (rows: unknown) => ((rows as Record<string, unknown>[]) ?? []).map((r) => ({ id: newId(), ...r }));
  return { kind: String(b.kind), registrationType: String(b.registrationType), rateMode: b.rateMode ? String(b.rateMode) : undefined, creditLimit: b.creditLimit ? Number(b.creditLimit).toFixed(2) : undefined, contacts: withId(b.contacts), addresses: withId(b.addresses), licences: withId(b.licences) };
}
const nextPartyCode = (type: string, prefix: string) => `${prefix}-${String(++partyCounters[type]!).padStart(6, "0")}`;
/** E2E only: sessionStorage "meno.mock.gstin" = "cancelled" | "suspended" | "down" changes what the GST portal answers (PTY-15). */
const gstinMode = () => {
  try {
    return sessionStorage.getItem("meno.mock.gstin") ?? "";
  } catch {
    return "";
  }
};
const gstStatusOf = () => (gstinMode() === "cancelled" ? "CANCELLED" : gstinMode() === "suspended" ? "SUSPENDED" : "ACTIVE");
const partyAddHandlers = [
  http.get(`${API}/party-options`, withAuth(({ user }) => {
    const p = permissionsOf(user);
    if (!["party.supplier.create", "party.customer.create", "party.supplier.view", "party.customer.view"].some((c) => p.includes(c))) return denied();
    return HttpResponse.json({ ...PARTY_OPTIONS, states: STATES.map((s) => ({ code: s.code, name: s.name })) });
  })),
  http.post(`${API}/suppliers`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("party.supplier.create")) return denied();
    const b = await body(request);
    const failed = checkNewParty(b, MOCK_SUPPLIERS, "SUPPLIER");
    if (failed) return failed;
    if (b.gstin && gstStatusOf() === "CANCELLED" && gstinMode() === "cancelled") return problem(422, "PARTY_GSTIN_CANCELLED", "The GST portal shows this GSTIN as cancelled, so it can't be saved.", { field: "gstin" });
    const contacts = b.contacts as { type: string; mobile?: string }[];
    const billing = (b.addresses as { type: string; stateCode: string }[]).find((a) => a.type === "BILLING")!;
    const id = newId();
    const code = b.code ? String(b.code) : nextPartyCode("SUPPLIER", "SUP");
    MOCK_SUPPLIERS.push({ id, code, name: tidyName(String(b.name)), printName: b.printName ? String(b.printName) : undefined, gstin: b.gstin ? String(b.gstin).toUpperCase() : undefined, stateCode: billing.stateCode, phone: contacts.find((c) => c.type === "PRIMARY")?.mobile, creditDays: b.creditDays == null ? undefined : Number(b.creditDays), active: true });
    PARTY_PROFILES.set(id, { ...profileOf(b), ...(b.gstin && gstStatusOf() !== "ACTIVE" ? { gstStatus: gstStatusOf(), gstLegalName: "Demo Pharma Private Limited", gstCheckedAt: new Date().toISOString() } : {}) });
    return HttpResponse.json({ id, type: "SUPPLIER", code, name: tidyName(String(b.name)), version: 0 }, { status: 201, headers: { ETag: '"0"', Location: `/api/v1/suppliers/${id}` } });
  })),
  http.post(`${API}/customers`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("party.customer.create")) return denied();
    const b = await body(request);
    if (!PARTY_OPTIONS.customerTypes.some((t) => t.code === b.kind)) return invalid("PARTY_OPTION_INVALID", "Choose the customer type from the list.");
    const type = b.kind === "RETAILER" ? "RETAILER" : "CUSTOMER";
    const failed = checkNewParty(b, MOCK_CUSTOMERS.filter((c) => c.type === type), "CUSTOMER");
    if (failed) return failed;
    if (b.gstin && gstinMode() === "cancelled") return problem(422, "PARTY_GSTIN_CANCELLED", "The GST portal shows this GSTIN as cancelled, so it can't be saved.", { field: "gstin" });
    const contacts = b.contacts as { type: string; mobile?: string }[];
    const billing = (b.addresses as { type: string; stateCode: string }[]).find((a) => a.type === "BILLING")!;
    const id = newId();
    const code = b.code ? String(b.code) : nextPartyCode(type, type === "RETAILER" ? "RET" : "CUS");
    MOCK_CUSTOMERS.push({ id, type, code, name: tidyName(String(b.name)), gstin: b.gstin ? String(b.gstin).toUpperCase() : undefined, stateCode: billing.stateCode, phone: contacts.find((c) => c.type === "PRIMARY")?.mobile, creditDays: b.creditDays == null ? undefined : Number(b.creditDays), active: true });
    PARTY_PROFILES.set(id, profileOf(b));
    return HttpResponse.json({ id, type, code, name: tidyName(String(b.name)), version: 0 }, { status: 201, headers: { ETag: '"0"', Location: `/api/v1/customers/${id}` } });
  })),
];
// ---- supplier purchase register (RPT-03): synthetic invoices for the first supplier only; the rest have no purchases yet
type MockPurchase = { id: string; docNo: string; docDate: string; supplierInvoiceNo: string; supplierInvoiceDate: string; status: "POSTED" | "REVERSED"; branchName: string; lineCount: number; taxable: string; tax: string; grandTotal: string };
const MOCK_PURCHASE_SUPPLIER = "00000000-0000-4000-8000-000000000a01";
const MOCK_PURCHASES: MockPurchase[] = [
  { id: "00000000-0000-4000-8000-000000000b03", docNo: "PI/26-27/000003", docDate: "2026-06-01", supplierInvoiceNo: "SD-0903", supplierInvoiceDate: "2026-05-30", status: "REVERSED", branchName: "Main shop", lineCount: 1, taxable: "500.0000", tax: "25.0000", grandTotal: "525.0000" },
  { id: "00000000-0000-4000-8000-000000000b02", docNo: "PI/26-27/000002", docDate: "2026-05-20", supplierInvoiceNo: "SD-0871", supplierInvoiceDate: "2026-05-18", status: "POSTED", branchName: "Main shop", lineCount: 2, taxable: "2000.0000", tax: "100.0000", grandTotal: "2100.0000" },
  { id: "00000000-0000-4000-8000-000000000b01", docNo: "PI/26-27/000001", docDate: "2026-04-10", supplierInvoiceNo: "SD-0812", supplierInvoiceDate: "2026-04-09", status: "POSTED", branchName: "Main shop", lineCount: 1, taxable: "1000.0000", tax: "50.0000", grandTotal: "1050.0000" },
];
const MOCK_PURCHASE_ITEMS = [
  { itemId: "00000000-0000-4000-8000-000000000c01", itemCode: "MED-001", itemName: "Paracetamol 500 mg Tablet", qty: "30.000", freeQty: "3.000", invoiceCount: 2, taxable: "3000.0000", tax: "150.0000", total: "3150.0000", lastPurchaseDate: "2026-05-20" },
];
// ---- supplier payments (ACC-02): a mutable in-memory store, in whole paise, feeding the ledger and outstanding mocks below
// so a payment recorded on the Payments page changes them at once (as the API does). Reversed payments never count; a post-dated
// cheque counts from its payment date (the API default). sessionStorage "meno.mock.supplierpayments" (comma separated): "empty" (no
// seeded payments), "many" (60 more small payments for the sample supplier, so there is a second page), "conflict" (clear and
// reverse answer 409), "no-series" (recording answers 409 TENANCY_NUMBER_SERIES_MISSING), "error" (list is a 500); "sample" is the default.
type PaymentStatus = "RECORDED" | "CLEARED" | "REVERSED";
type MockPayment = {
  id: string; docNo: string; supplierId: string; branchId: string; date: string; paise: number; modeCode: string; reference?: string;
  chequeNo?: string; chequeDate?: string; chequeBank?: string; status: PaymentStatus; clearedAt?: string; reversedAt?: string; reason?: string;
  createdAt: string; version: number; allocs: { invoiceId: string; paise: number }[]; seed?: boolean;
};
const PAY_SUPPLIER = "00000000-0000-4000-8000-000000000a05";
const PAY_MODES = [{ code: "CASH", name: "Cash", cheque: false }, { code: "BANK", name: "Bank transfer", cheque: false }, { code: "UPI", name: "UPI", cheque: false }, { code: "CHQ", name: "Cheque", cheque: true }];
const payMode = (name: string) => mockSwitch("meno.mock.supplierpayments", name);
const payId = (n: number) => `00000000-0000-4000-8000-0000000f${String(n).padStart(4, "0")}`;
const PAY_INV_1 = "00000000-0000-4000-8000-0000000e0201";
const PAY_INV_2 = "00000000-0000-4000-8000-0000000e0202";
const mockPayments: MockPayment[] = [
  { id: payId(1), docNo: "PAY/26-27/000001", supplierId: PAY_SUPPLIER, branchId: MOCK_BRANCH_MAIN, date: "2026-11-20", paise: 30000, modeCode: "BANK", reference: "UTR 3300012345", status: "RECORDED", createdAt: "2026-11-20T10:00:00Z", version: 0, allocs: [{ invoiceId: PAY_INV_1, paise: 30000 }], seed: true },
  { id: payId(2), docNo: "PAY/26-27/000002", supplierId: PAY_SUPPLIER, branchId: MOCK_BRANCH_MAIN, date: "2026-12-05", paise: 20000, modeCode: "CHQ", chequeNo: "000123", chequeDate: "2026-12-30", chequeBank: "Test Bank", status: "RECORDED", createdAt: "2026-12-05T10:00:00Z", version: 0, allocs: [], seed: true },
  { id: payId(3), docNo: "PAY/26-27/000003", supplierId: PAY_SUPPLIER, branchId: MOCK_BRANCH_MAIN, date: "2026-11-25", paise: 10000, modeCode: "CASH", status: "REVERSED", reason: "Paid twice by mistake", reversedAt: "2026-11-26T09:00:00Z", createdAt: "2026-11-25T10:00:00Z", version: 1, allocs: [{ invoiceId: PAY_INV_1, paise: 10000 }], seed: true },
];
let paySeq = 100;
const payList = (): MockPayment[] => {
  const seeded = payMode("empty") ? mockPayments.filter((p) => !p.seed) : mockPayments;
  if (!payMode("many")) return seeded;
  const extra: MockPayment[] = Array.from({ length: 60 }, (_, i) => ({ id: payId(500 + i), docNo: `PAY/26-27/${String(900 + i).padStart(6, "0")}`, supplierId: PAY_SUPPLIER, branchId: MOCK_BRANCH_MAIN, date: addDays("2026-09-01", i), paise: 100, modeCode: "CASH", status: "RECORDED" as const, createdAt: `${addDays("2026-09-01", i)}T10:00:00Z`, version: 0, allocs: [], seed: true }));
  return [...seeded, ...extra];
};
const payCounted = (supplierId: string) => payList().filter((p) => p.supplierId === supplierId && p.status !== "REVERSED");
const payAllocated = (p: MockPayment) => p.allocs.reduce((a, x) => a + x.paise, 0);
const payToPaise = (text: string) => Math.round(Number(text) * 100);
const payIsPdc = (p: MockPayment) => Boolean(p.chequeDate && p.chequeDate > p.date);
const payPending = (p: MockPayment) => p.status === "RECORDED" && payIsPdc(p);
const payBase = (p: MockPayment) => ({
  id: p.id, docNo: p.docNo, branchId: p.branchId, branchName: MOCK_BRANCH_NAMES[p.branchId], supplierId: p.supplierId, supplierName: MOCK_SUPPLIERS.find((s) => s.id === p.supplierId)?.name,
  paymentDate: p.date, amount: paise4(p.paise), allocated: paise4(payAllocated(p)), onAccount: paise4(p.paise - payAllocated(p)), modeCode: p.modeCode, modeLabel: PAY_MODES.find((m) => m.code === p.modeCode)?.name ?? p.modeCode,
  reference: p.reference, chequeNo: p.chequeNo, chequeDate: p.chequeDate, chequeBank: p.chequeBank, pdc: payIsPdc(p), pendingClearance: payPending(p), status: p.status,
  clearedAt: p.clearedAt, reversedAt: p.reversedAt, reversalReason: p.reason, createdAt: p.createdAt, version: p.version,
});
const payDetail = (p: MockPayment) => ({
  ...payBase(p), createdByName: "Sample Owner", updatedAt: p.createdAt,
  allocations: p.allocs.map((a) => { const doc = Object.values(LEDGER_DOCS).flat().find((d) => d.id === a.invoiceId); return { invoiceId: a.invoiceId, docNo: doc?.docNo, docDate: doc?.date, amount: paise4(a.paise) }; }),
});
const payHeaders = (p: MockPayment) => ({ ETag: `"${p.version}"` });
const payIdem: Record<string, { hash: string; id: string }> = {};
const payField = (field: string, message: string) => problem(400, "COMMON_VALIDATION_FAILED", message, { errors: [{ field, message }] });
// ---- customer receipts (ACC-01): an in-memory list for the Receipts page; on-account only needs no invoice rows.
type MockReceipt = { id: string; docNo: string; customerId: string; customerName: string; branchId: string; date: string; amount: string; modeCode: string; reference?: string; status: "RECORDED" | "REVERSED"; reason?: string; createdAt: string; version: number };
const mockReceipts: MockReceipt[] = [];
const receiptView = (r: MockReceipt) => ({
  id: r.id, docNo: r.docNo, branchId: r.branchId, branchName: MOCK_BRANCH_NAMES[r.branchId], customerId: r.customerId, customerName: r.customerName, receiptDate: r.date,
  amount: r.amount, allocated: "0.0000", onAccount: r.amount, modeCode: r.modeCode, modeLabel: PAY_MODES.find((m) => m.code === r.modeCode)?.name ?? r.modeCode,
  reference: r.reference, pdc: false, pendingClearance: false, status: r.status, reversalReason: r.reason, createdAt: r.createdAt, updatedAt: r.createdAt, createdByName: "Sample Owner", allocations: [], version: r.version,
});
const receiptTotal = (rows: MockReceipt[]) => paise4(rows.reduce((a, r) => a + payToPaise(r.amount), 0));
// ---- branch dashboard (DSH-06): two fixed branches. sessionStorage "meno.mock.branchdashboard": "error" answers 500.
const branchRow = (branchId: string | null, name: string, bills: number, sales: string, share: string, margin: string | null, marginPct: string | null, stockValue: string) => ({
  branchId, name, headOffice: branchId === MOCK_BRANCH_MAIN, bills, sales, salesSharePct: share, margin, marginPct, uncostedBills: margin === null ? bills : 0,
  stockValue, nearExpiryBatches: 1, nearExpiryValue: "120.00", expiredBatches: 0, expiredValue: "0.00",
});
const branchDashboardHandlers = [
  http.get(`${API}/dashboard/branches`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("reporting.branch.view")) return denied();
    if (mockSwitch("meno.mock.branchdashboard", "error")) return problem(500, "HTTP_500", "Server error.");
    const p = new URL(request.url).searchParams;
    return HttpResponse.json({
      from: p.get("from") ?? `${LEDGER_TODAY.slice(0, 8)}01`, to: p.get("to") ?? LEDGER_TODAY, nearExpiryDays: 90, maxRangeDays: 366,
      branches: [branchRow(MOCK_BRANCH_MAIN, "Main shop", 12, "8400.00", "80.00", "1900.00", "25.33", "54000.00"), branchRow(MOCK_BRANCH_ANNA, "Anna Nagar shop", 3, "2100.00", "20.00", null, null, "61000.00")],
      total: branchRow(null, "All branches", 15, "10500.00", "100.00", "1900.00", "25.33", "115000.00"),
    });
  })),
];
const customerReceiptHandlers = [
  http.get(`${API}/customer-receipts/options`, withAuth(({ user }) => {
    if (!permissionsOf(user).includes("payment.customer.view")) return denied();
    return HttpResponse.json({ modes: PAY_MODES, chequeModesConfigured: false, branches: [{ id: MOCK_BRANCH_MAIN, name: "Main shop", headOffice: true }], limits: { maxFutureDays: 0, maxPdcDays: 365, maxAllocations: 200, referenceMax: 200, chequeNoMax: 40, chequeBankMax: 100, reasonMax: 200 }, today: LEDGER_TODAY, countPdcBeforeClearance: true });
  })),
  http.get(`${API}/customer-receipts`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("payment.customer.view")) return denied();
    const p = new URL(request.url).searchParams;
    const scope = mockReceipts.filter((r) => !p.get("customerId") || r.customerId === p.get("customerId"));
    const rows = scope.filter((r) => !p.get("status") || r.status === p.get("status")).map(receiptView);
    const live = scope.filter((r) => r.status !== "REVERSED");
    return HttpResponse.json({ ...pageOf(rows, p), totals: { all: scope.length, recorded: live.length, cleared: 0, reversed: scope.length - live.length, paid: receiptTotal(live), onAccount: receiptTotal(live), pendingClearanceCount: 0, pendingClearanceAmount: "0.0000" } });
  })),
  http.get(`${API}/customer-receipts/:id`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("payment.customer.view")) return denied();
    const r = mockReceipts.find((x) => x.id === params.id);
    return r ? HttpResponse.json(receiptView(r), { headers: { ETag: `"${r.version}"` } }) : problem(404, "RECEIPT_NOT_FOUND", "This receipt doesn't exist.");
  })),
  http.post(`${API}/customer-receipts`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("payment.customer.manage")) return denied();
    const b = await body(request);
    const customer = customersFor(user).find((c) => c.id === b.customerId);
    if (!customer) return problem(404, "RECEIPT_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
    const r: MockReceipt = { id: newId(), docNo: `RCT${String(mockReceipts.length + 1).padStart(6, "0")}`, customerId: customer.id, customerName: customer.name, branchId: String(b.branchId), date: String(b.receiptDate), amount: paise4(payToPaise(String(b.amount))), modeCode: String(b.modeCode), reference: str(b.reference), status: "RECORDED", createdAt: new Date().toISOString(), version: 0 };
    mockReceipts.unshift(r);
    return HttpResponse.json(receiptView(r), { status: 201, headers: { ETag: `"0"` } });
  })),
  http.post(`${API}/customer-receipts/:id/reverse`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("payment.customer.manage")) return denied();
    const r = mockReceipts.find((x) => x.id === params.id);
    if (!r) return problem(404, "RECEIPT_NOT_FOUND", "This receipt doesn't exist.");
    Object.assign(r, { status: "REVERSED", reason: str((await body(request)).reason), version: r.version + 1 });
    return HttpResponse.json(receiptView(r), { headers: { ETag: `"${r.version}"` } });
  })),
];
const supplierPaymentHandlers = [
  http.get(`${API}/supplier-payments/options`, withAuth(({ user }) => {
    if (!permissionsOf(user).includes("payment.supplier.view")) return denied();
    return HttpResponse.json({
      modes: PAY_MODES, chequeModesConfigured: false, branches: [{ id: MOCK_BRANCH_MAIN, name: "Main shop", headOffice: true }, { id: MOCK_BRANCH_ANNA, name: "Anna Nagar shop", headOffice: false }],
      limits: { maxFutureDays: 0, maxPdcDays: 365, maxAllocations: 200, referenceMax: 200, chequeNoMax: 40, chequeBankMax: 100, reasonMax: 200 }, today: LEDGER_TODAY, countPdcBeforeClearance: true,
    });
  })),
  http.get(`${API}/supplier-payments`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("payment.supplier.view")) return denied();
    if (payMode("error")) return problem(500, "HTTP_500", "Server error.");
    const p = new URL(request.url).searchParams;
    const q = (p.get("q") ?? "").trim().toLowerCase();
    if (q && q.length < 2) return invalid("PAYMENT_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
    const from = p.get("from");
    const to = p.get("to");
    if (from && to && from > to) return invalid("PAYMENT_DATE_RANGE_INVALID", "The From date must be on or before the To date.");
    const status = p.get("status");
    const supplierId = p.get("supplierId");
    const scope = payList().filter((x) => (!supplierId || x.supplierId === supplierId) && (!from || x.date >= from) && (!to || x.date <= to) && (!q || `${x.docNo} ${x.reference ?? ""} ${x.chequeNo ?? ""}`.toLowerCase().includes(q)));
    const live = scope.filter((x) => x.status !== "REVERSED");
    const pending = scope.filter(payPending);
    const sum = (rows: MockPayment[], f: (x: MockPayment) => number) => paise4(rows.reduce((a, x) => a + f(x), 0));
    const rows = scope.filter((x) => !status || x.status === status).sort((a, b) => b.date.localeCompare(a.date) || b.docNo.localeCompare(a.docNo)).map(payBase);
    return HttpResponse.json({
      ...pageOf(rows, p),
      totals: { all: scope.length, recorded: scope.filter((x) => x.status === "RECORDED").length, cleared: scope.filter((x) => x.status === "CLEARED").length, reversed: scope.filter((x) => x.status === "REVERSED").length,
        paid: sum(live, (x) => x.paise), onAccount: sum(live, (x) => x.paise - payAllocated(x)), pendingClearanceCount: pending.length, pendingClearanceAmount: sum(pending, (x) => x.paise) },
    });
  })),
  http.get(`${API}/supplier-payments/:id`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("payment.supplier.view")) return denied();
    const x = payList().find((m) => m.id === params.id);
    return x ? HttpResponse.json(payDetail(x), { headers: payHeaders(x) }) : problem(404, "PAYMENT_NOT_FOUND", "This payment doesn't exist.");
  })),
  http.post(`${API}/supplier-payments`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("payment.supplier.manage")) return denied();
    const key = request.headers.get("Idempotency-Key");
    if (!key) return invalid("COMMON_IDEMPOTENCY_KEY_REQUIRED", "The Idempotency-Key header is required.");
    const b = await body(request);
    const hash = JSON.stringify([b.supplierId, b.branchId, b.paymentDate, b.amount, b.modeCode, b.reference ?? null, b.chequeNo ?? null, b.chequeDate ?? null, b.chequeBank ?? null, b.allocations ?? []]);
    const seen = payIdem[key];
    if (seen) {
      if (seen.hash !== hash) return problem(422, "COMMON_IDEMPOTENCY_MISMATCH", "This payment was already sent with different details.");
      const first = mockPayments.find((x) => x.id === seen.id)!;
      return HttpResponse.json(payDetail(first), { status: 201, headers: { ...payHeaders(first), "Idempotent-Replayed": "true" } });
    }
    const supplier = MOCK_SUPPLIERS.find((s) => s.id === b.supplierId);
    if (!supplier) return problem(404, "PAYMENT_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
    const branchId = String(b.branchId);
    if (!MOCK_BRANCH_NAMES[branchId]) return problem(404, "PAYMENT_BRANCH_NOT_FOUND", "This branch doesn't exist.");
    if (typeof b.amount !== "string" || !/^[0-9]{1,14}(\.[0-9]{1,4})?$/.test(b.amount) || Number(b.amount) <= 0) return payField("amount", "Enter an amount above 0, with up to 4 decimals.");
    if (!PAY_MODES.some((m) => m.code === b.modeCode)) return problem(422, "PAYMENT_MODE_UNKNOWN", "This payment mode isn't available.");
    if (typeof b.paymentDate !== "string" || b.paymentDate > LEDGER_TODAY) return problem(422, "PAYMENT_DATE_INVALID", "The payment date can't be in the future.");
    const cheque = [b.chequeNo, b.chequeDate, b.chequeBank].filter(Boolean).length;
    if (cheque !== 0 && cheque !== 3) return problem(422, "PAYMENT_CHEQUE_INVALID", "Give the cheque number, date and bank together, or none of them.");
    const paise = payToPaise(b.amount);
    const rows = Array.isArray(b.allocations) ? (b.allocations as { invoiceId?: string; amount?: string }[]) : [];
    if (new Set(rows.map((r) => r.invoiceId)).size !== rows.length) return problem(422, "PAYMENT_DUPLICATE_INVOICE", "Each bill can appear once on a payment.");
    const allocs: { invoiceId: string; paise: number }[] = [];
    for (const r of rows) {
      const doc = ledgerDocsOf(supplier.id, false, false).find((d) => d.id === r.invoiceId && d.type === "PURCHASE_INVOICE");
      if (!doc) return problem(422, "PAYMENT_INVOICE_INVALID", "A bill isn't a posted bill of this supplier.");
      if (doc.branchId !== branchId) return problem(422, "PAYMENT_INVOICE_BRANCH_MISMATCH", `Bill ${doc.docNo} belongs to another branch than this payment.`);
      const ap = payToPaise(String(r.amount));
      const taken = payCounted(supplier.id).reduce((a, x) => a + (x.allocs.find((y) => y.invoiceId === doc.id)?.paise ?? 0), 0);
      if (!(ap > 0)) return payField("allocations", "Enter an amount above 0 for each bill.");
      if (ap > doc.paise - taken) return problem(422, "PAYMENT_ALLOCATION_EXCEEDS_OPEN", `Bill ${doc.docNo} has only ${paise4(doc.paise - taken)} still open.`);
      allocs.push({ invoiceId: doc.id, paise: ap });
    }
    if (allocs.reduce((a, x) => a + x.paise, 0) > paise) return problem(422, "PAYMENT_OVER_ALLOCATED", "The bills add up to more than the payment.");
    if (payMode("no-series")) return problem(409, "TENANCY_NUMBER_SERIES_MISSING", "No number series.");
    paySeq += 1;
    const doc: MockPayment = {
      id: newId(), docNo: `PAY/26-27/${String(paySeq).padStart(6, "0")}`, supplierId: supplier.id, branchId, date: b.paymentDate, paise, modeCode: String(b.modeCode), reference: str(b.reference),
      chequeNo: str(b.chequeNo), chequeDate: str(b.chequeDate), chequeBank: str(b.chequeBank), status: "RECORDED", createdAt: new Date().toISOString(), version: 0, allocs,
    };
    mockPayments.unshift(doc);
    payIdem[key] = { hash, id: doc.id };
    return HttpResponse.json(payDetail(doc), { status: 201, headers: { ...payHeaders(doc), Location: `/api/v1/supplier-payments/${doc.id}` } });
  })),
  http.post(`${API}/supplier-payments/:id/clear`, withAuth(({ user, params, request }) => {
    if (!permissionsOf(user).includes("payment.supplier.manage")) return denied();
    const x = payList().find((m) => m.id === params.id);
    if (!x) return problem(404, "PAYMENT_NOT_FOUND", "This payment doesn't exist.");
    if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
    if (payMode("conflict") || ifMatchOf(request) !== x.version) return conflict();
    if (x.status !== "RECORDED" || !x.chequeNo) return problem(409, "PAYMENT_STATE_INVALID", "Only a recorded cheque can be marked cleared.");
    Object.assign(x, { status: "CLEARED", clearedAt: new Date().toISOString(), version: x.version + 1 });
    return HttpResponse.json(payDetail(x), { headers: payHeaders(x) });
  })),
  http.post(`${API}/supplier-payments/:id/reverse`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("payment.supplier.manage")) return denied();
    const x = payList().find((m) => m.id === params.id);
    if (!x) return problem(404, "PAYMENT_NOT_FOUND", "This payment doesn't exist.");
    if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
    if (payMode("conflict") || ifMatchOf(request) !== x.version) return conflict();
    if (x.status === "REVERSED") return problem(409, "PAYMENT_STATE_INVALID", "This payment is already reversed.");
    const reason = str((await request.json().catch(() => ({}))).reason);
    if (!reason || reason.length > 200) return payField("reason", "Give a reason of 1 to 200 characters.");
    Object.assign(x, { status: "REVERSED", reversedAt: new Date().toISOString(), reason, version: x.version + 1 });
    return HttpResponse.json(payDetail(x), { headers: payHeaders(x) });
  })),
];
// ---- supplier ledger (PTY-06): synthetic posted invoices and debit notes, with the same running balance and FIFO ageing as the
// API (money in whole paise here). "Today" is fixed so the ageing is the same on every run. E2E / dev switches, sessionStorage
// "meno.mock.supplierledger" (comma separated): "empty" (every ledger is empty), "many" (the first supplier gets 120 more
// older bills, so there is a second page), "error" (the ledger fails with a 500), "sample" is the default.
type LedgerDoc = { type: "PURCHASE_INVOICE" | "DEBIT_NOTE" | "PAYMENT"; id: string; docNo: string; date: string; branchId: string; branchName: string; paise: number; /** a payment: what it settles on named bills (paise) */ allocs?: { invoiceId: string; paise: number }[] };
const LEDGER_TODAY = "2026-12-15";
const ledgerDoc = (type: LedgerDoc["type"], n: number, docNo: string, date: string, paise: number, anna = false): LedgerDoc => ({
  type,
  id: `00000000-0000-4000-8000-0000000e${String(n).padStart(4, "0")}`,
  docNo,
  date,
  branchId: anna ? MOCK_BRANCH_ANNA : MOCK_BRANCH_MAIN,
  branchName: anna ? "Anna Nagar shop" : "Main shop",
  paise,
});
const LEDGER_DOCS: Record<string, LedgerDoc[]> = {
  "00000000-0000-4000-8000-000000000a01": [
    ledgerDoc("PURCHASE_INVOICE", 1, "PI/26-27/000001", "2026-04-10", 100000),
    ledgerDoc("PURCHASE_INVOICE", 2, "PI/26-27/000002", "2026-05-20", 200000),
    ledgerDoc("DEBIT_NOTE", 3, "DN/26-27/000001", "2026-06-01", 30000),
    ledgerDoc("PURCHASE_INVOICE", 4, "PI/26-27/000004", "2026-11-05", 50000, true),
    ledgerDoc("PURCHASE_INVOICE", 5, "PI/26-27/000005", "2026-12-10", 25000),
  ],
};
LEDGER_DOCS[PAY_SUPPLIER] = [
  ledgerDoc("PURCHASE_INVOICE", 201, "PI/26-27/000011", "2026-10-01", 80000),
  ledgerDoc("PURCHASE_INVOICE", 202, "PI/26-27/000012", "2026-11-10", 40000),
];
const LEDGER_OPENING: Record<string, { paise: number; side: "CR" | "DR" }> = { "00000000-0000-4000-8000-000000000a03": { paise: 150000, side: "CR" } };
const ledgerMode = (name: string) => mockSwitch("meno.mock.supplierledger", name);
const ledgerDocsOf = (id: string, empty = ledgerMode("empty"), many = ledgerMode("many")): LedgerDoc[] => {
  if (empty) return [];
  const docs = [...(LEDGER_DOCS[id] ?? [])];
  // recorded payments (not reversed) are debit entries, like debit notes
  for (const p of payCounted(id)) docs.push({ type: "PAYMENT", id: p.id, docNo: p.docNo, date: p.date, branchId: p.branchId, branchName: MOCK_BRANCH_NAMES[p.branchId]!, paise: p.paise, allocs: p.allocs });
  if (many && id === "00000000-0000-4000-8000-000000000a01") {
    const start = Date.parse("2026-01-01T00:00:00Z");
    for (let i = 0; i < 120; i++) docs.push(ledgerDoc("PURCHASE_INVOICE", 100 + i, `PI/26-27/${String(900 + i).padStart(6, "0")}`, new Date(start + i * 864e5).toISOString().slice(0, 10), 1000));
  }
  return docs.sort((a, b) => a.date.localeCompare(b.date) || (a.type === b.type ? a.id.localeCompare(b.id) : a.type === "PURCHASE_INVOICE" ? -1 : 1));
};
/** What payments settle on named bills (paise per bill) and what stays on account, for the documents up to the as-of date. */
const paymentsApplied = (docs: LedgerDoc[]) => {
  const byBill = new Map<string, number>();
  let onAccount = 0;
  for (const p of docs.filter((d) => d.type === "PAYMENT")) {
    const named = (p.allocs ?? []).reduce((a, x) => a + x.paise, 0);
    for (const x of p.allocs ?? []) byBill.set(x.invoiceId, (byBill.get(x.invoiceId) ?? 0) + x.paise);
    onAccount += p.paise - named;
  }
  return { byBill, onAccount };
};
const paise4 = (p: number) => (Math.abs(p) / 100).toFixed(4);
const sideOf = (p: number) => (p > 0 ? "CR" : p < 0 ? "DR" : "NIL");
const daysBetween = (a: string, b: string) => Math.round((Date.parse(b) - Date.parse(a)) / 864e5);
const supplierLedgerHandlers = [
  http.get(
    `${API}/suppliers/:id/ledger`,
    withAuth(({ user, params, request }) => {
      if (!permissionsOf(user).includes("party.ledger.view")) return denied();
      const id = String(params.id);
      if (!UUID_SHAPE.test(id)) return invalid("COMMON_VALIDATION_FAILED", "This isn't a valid supplier id.");
      const supplier = MOCK_SUPPLIERS.find((m) => m.id === id);
      if (!supplier) return problem(404, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
      if (ledgerMode("error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const from = p.get("from");
      const to = p.get("to");
      const branchId = p.get("branchId");
      const asOf = p.get("asOf") ?? LEDGER_TODAY;
      if (from && to && from > to) return invalid("PARTY_LEDGER_RANGE_INVALID", "The From date must be on or before the To date.");
      if (from && to && daysBetween(from, to) + 1 > 1100) return invalid("PARTY_LEDGER_RANGE_TOO_LONG", "Choose a period of at most 1100 days.");
      if (asOf > LEDGER_TODAY) return invalid("PARTY_LEDGER_ASOF_INVALID", "The as-of date can't be in the future.");
      const all = ledgerDocsOf(id);
      const branches = [...new Map(all.map((d) => [d.branchId, d.branchName])).entries()].map(([bid, name]) => ({ id: bid, name })).sort((a, b) => a.name.localeCompare(b.name));
      const scope = branchId ? all.filter((d) => d.branchId === branchId) : all;
      const rec = (!ledgerMode("empty") && LEDGER_OPENING[id]) || undefined;
      const partyOpening = branchId || !rec ? 0 : rec.side === "CR" ? rec.paise : -rec.paise;
      const signed = (d: LedgerDoc) => (d.type === "PURCHASE_INVOICE" ? d.paise : -d.paise);
      const windowOpening = partyOpening + scope.filter((d) => from && d.date < from).reduce((a, d) => a + signed(d), 0);
      const window = scope.filter((d) => (!from || d.date >= from) && (!to || d.date <= to));
      let balance = windowOpening;
      const rows = window.map((d) => {
        balance += signed(d);
        return { date: d.date, docType: d.type, docNo: d.docNo, docId: d.id, branchId: d.branchId, branchName: d.branchName, debit: paise4(d.type !== "PURCHASE_INVOICE" ? d.paise : 0), credit: paise4(d.type === "PURCHASE_INVOICE" ? d.paise : 0), balance: paise4(balance), balanceSide: sideOf(balance) };
      });
      const billed = window.filter((d) => d.type === "PURCHASE_INVOICE").reduce((a, d) => a + d.paise, 0);
      const debited = window.filter((d) => d.type === "DEBIT_NOTE").reduce((a, d) => a + d.paise, 0);
      const paidOut = window.filter((d) => d.type === "PAYMENT").reduce((a, d) => a + d.paise, 0);
      // ageing: payments settle the bills they name first; debit notes, payments on account (and a Dr opening) clear the oldest bills first; a Cr opening is the oldest, undated amount
      const aged = scope.filter((d) => d.date <= asOf);
      const applied = paymentsApplied(aged);
      const creditDays = supplier.creditDays;
      const bills = [...(partyOpening > 0 ? [{ due: null as string | null, paise: partyOpening }] : []), ...aged.filter((d) => d.type === "PURCHASE_INVOICE").map((d) => ({ due: addDays(d.date, creditDays ?? 0) as string | null, paise: d.paise - Math.min(d.paise, applied.byBill.get(d.id) ?? 0) }))].sort((a, b) => (a.due ?? "").localeCompare(b.due ?? ""));
      let credit = aged.filter((d) => d.type === "DEBIT_NOTE").reduce((a, d) => a + d.paise, 0) + applied.onAccount + (partyOpening < 0 ? -partyOpening : 0);
      const sums = [0, 0, 0, 0, 0];
      for (const b of bills) {
        const take = Math.min(credit, b.paise);
        credit -= take;
        const open = b.paise - take;
        if (open <= 0) continue;
        const late = b.due == null ? 9999 : daysBetween(b.due, asOf);
        const at = late <= 0 ? 0 : late <= 30 ? 1 : late <= 60 ? 2 : late <= 90 ? 3 : 4;
        sums[at] = (sums[at] ?? 0) + open;
      }
      const labels = [["Not yet due", null, 0], ["1 to 30 days", 1, 30], ["31 to 60 days", 31, 60], ["61 to 90 days", 61, 90], ["Over 90 days", 91, null]] as const;
      const page = pageOf(rows, p);
      return HttpResponse.json({
        supplier: { id: supplier.id, name: supplier.name, gstin: supplier.gstin },
        openingBalance: { amount: paise4(windowOpening), side: sideOf(windowOpening) },
        openingRecorded: Boolean(rec),
        entries: page.items,
        totals: { billed: paise4(billed), debitNotes: paise4(debited), payments: paise4(paidOut), outstanding: paise4(balance), outstandingSide: sideOf(balance) },
        ageing: { asOf, basis: creditDays == null ? "INVOICE_DATE" : "INVOICE_DATE_PLUS_CREDIT_DAYS", ...(creditDays == null ? {} : { creditDays }), buckets: labels.map(([label, fromDays, toDays], i) => ({ label, ...(fromDays == null ? {} : { fromDays }), ...(toDays == null ? {} : { toDays }), amount: paise4(sums[i]!) })), total: paise4(sums.reduce((a, b) => a + b, 0)), unappliedCredit: paise4(credit) },
        branches,
        notes: [
          "Payments recorded on the Payments page are included; reversed payments are not.",
          ...(rec ? [] : ["No opening balance is recorded for this supplier."]),
          ...(branchId ? ["The opening balance belongs to the supplier, not to a branch, so a branch view leaves it out."] : []),
          "A payment settles the bills it names first; debit notes and what stays on account are applied to the oldest bills first when ageing the outstanding.",
        ],
        page: page.page,
        size: page.size,
        totalItems: page.totalItems,
        totalPages: page.totalPages,
      });
    }),
  ),
];
// ---- customer ledger (PTY-06, customer side): synthetic posted sales invoices (Dr) and credit notes (Cr) for a few of the sample
// customers, same running balance as the API (whole paise). The mock's sample customers have no receipts.
// E2E / dev switches, sessionStorage "meno.mock.customerledger" (comma separated): "empty" (every ledger is empty), "many" (the
// retailer gets 120 more older invoices, so there is a second page), "forbidden" (403), "error" (500), "notfound" (404),
// "merged" (the customer reads as merged into Demo Regular Customer, with nothing to list); "sample" is the default.
type CustomerLedgerDoc = { type: "SALES_INVOICE" | "CREDIT_NOTE"; id: string; docNo: string; date: string; branchId: string; branchName: string; paise: number };
const CUSTOMER_RETAILER = "00000000-0000-4000-8000-000000000b03";
const CUSTOMER_REGULAR = "00000000-0000-4000-8000-000000000b02";
const CUSTOMER_OPENING_ONLY = "00000000-0000-4000-8000-000000000b04";
const customerLedgerDoc = (type: CustomerLedgerDoc["type"], n: number, docNo: string, date: string, paise: number, anna = false): CustomerLedgerDoc => ({
  type,
  id: `00000000-0000-4000-8000-0000000f${String(n).padStart(4, "0")}`,
  docNo,
  date,
  branchId: anna ? MOCK_BRANCH_ANNA : MOCK_BRANCH_MAIN,
  branchName: anna ? "Anna Nagar shop" : "Main shop",
  paise,
});
const CUSTOMER_LEDGER_DOCS: Record<string, CustomerLedgerDoc[]> = {
  [CUSTOMER_RETAILER]: [
    customerLedgerDoc("SALES_INVOICE", 1, "INV/26-27/000001", "2026-04-10", 100000),
    customerLedgerDoc("SALES_INVOICE", 2, "INV/26-27/000002", "2026-05-20", 200000),
    customerLedgerDoc("CREDIT_NOTE", 3, "CN/26-27/000001", "2026-06-01", 30000),
    customerLedgerDoc("SALES_INVOICE", 4, "INV/26-27/000004", "2026-11-05", 50000, true),
    customerLedgerDoc("SALES_INVOICE", 5, "INV/26-27/000005", "2026-12-10", 25000),
  ],
  [CUSTOMER_REGULAR]: [customerLedgerDoc("SALES_INVOICE", 11, "INV/26-27/000011", "2026-12-01", 12550)],
};
const CUSTOMER_LEDGER_OPENING: Record<string, { paise: number; side: "DR" | "CR" }> = { [CUSTOMER_OPENING_ONLY]: { paise: 150000, side: "DR" } };
const customerLedgerMode = (name: string) => mockSwitch("meno.mock.customerledger", name);
const customerDocsFor = (id: string, none: boolean, many: boolean): CustomerLedgerDoc[] => {
  if (none) return [];
  const docs = [...(CUSTOMER_LEDGER_DOCS[id] ?? [])];
  if (many && id === CUSTOMER_RETAILER) {
    const start = Date.parse("2026-01-01T00:00:00Z");
    for (let i = 0; i < 120; i++) docs.push(customerLedgerDoc("SALES_INVOICE", 100 + i, `INV/26-27/${String(900 + i).padStart(6, "0")}`, new Date(start + i * 864e5).toISOString().slice(0, 10), 1000));
  }
  return docs.sort((a, b) => a.date.localeCompare(b.date) || (a.type === b.type ? a.id.localeCompare(b.id) : a.type === "SALES_INVOICE" ? -1 : 1));
};
const customerLedgerDocsOf = (id: string): CustomerLedgerDoc[] => customerDocsFor(id, customerLedgerMode("empty") || customerLedgerMode("merged"), customerLedgerMode("many"));
const customerLedgerHandlers = [
  http.get(
    `${API}/customers/:id/ledger`,
    withAuth(({ user, params, request }) => {
      if (!permissionsOf(user).includes("party.ledger.view") || customerLedgerMode("forbidden")) return denied();
      const id = String(params.id);
      if (!UUID_SHAPE.test(id)) return invalid("COMMON_VALIDATION_FAILED", "This isn't a valid customer id.");
      const customer = customersFor(user).find((m) => m.id === id);
      if (!customer || customerLedgerMode("notfound")) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
      if (customerLedgerMode("error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const from = p.get("from");
      const to = p.get("to");
      const branchId = p.get("branchId");
      if (from && to && from > to) return invalid("PARTY_LEDGER_RANGE_INVALID", "The From date must be on or before the To date.");
      if (from && to && daysBetween(from, to) + 1 > 1100) return invalid("PARTY_LEDGER_RANGE_TOO_LONG", "Choose a period of at most 1100 days.");
      const merged = customerLedgerMode("merged") ? { intoId: CUSTOMER_REGULAR, intoName: "Demo Regular Customer" } : mergedParties()[id];
      const all = customerLedgerDocsOf(id);
      const branches = [...new Map(all.map((d) => [d.branchId, d.branchName])).entries()].map(([bid, name]) => ({ id: bid, name })).sort((a, b) => a.name.localeCompare(b.name));
      const scope = branchId ? all.filter((d) => d.branchId === branchId) : all;
      const rec = (!customerLedgerMode("empty") && CUSTOMER_LEDGER_OPENING[id]) || undefined;
      const partyOpening = branchId || !rec ? 0 : rec.side === "DR" ? rec.paise : -rec.paise;
      const signed = (d: CustomerLedgerDoc) => (d.type === "SALES_INVOICE" ? d.paise : -d.paise);
      const windowOpening = partyOpening + scope.filter((d) => from && d.date < from).reduce((a, d) => a + signed(d), 0);
      const window = scope.filter((d) => (!from || d.date >= from) && (!to || d.date <= to));
      let balance = windowOpening;
      const rows = window.map((d) => {
        balance += signed(d);
        return { date: d.date, docType: d.type, docNo: d.docNo, docId: d.id, branchId: d.branchId, branchName: d.branchName, debit: paise4(d.type === "SALES_INVOICE" ? d.paise : 0), credit: paise4(d.type === "CREDIT_NOTE" ? d.paise : 0), balance: paise4(balance), balanceSide: customerSideOf(balance) };
      });
      const invoiced = window.filter((d) => d.type === "SALES_INVOICE").reduce((a, d) => a + d.paise, 0);
      const credited = window.filter((d) => d.type === "CREDIT_NOTE").reduce((a, d) => a + d.paise, 0);
      const page = pageOf(rows, p);
      return HttpResponse.json({
        customer: { id: customer.id, name: customer.name, gstin: customer.gstin, type: customer.type, ...(merged ? { mergedIntoId: merged.intoId, mergedIntoName: merged.intoName } : {}) },
        openingBalance: { amount: paise4(windowOpening), side: customerSideOf(windowOpening) },
        openingRecorded: Boolean(rec),
        entries: page.items,
        totals: { invoiced: paise4(invoiced), creditNotes: paise4(credited), outstanding: paise4(balance), outstandingSide: customerSideOf(balance) },
        branches,
        notes: [
          "Receipts and money paid when the bill was made are included; reversed receipts are not.",
          ...(rec ? [] : ["No opening balance is recorded for this customer."]),
          ...(branchId ? ["The opening balance belongs to the customer, not to a branch, so a branch view leaves it out."] : []),
          "Every posted invoice made out to this customer counts as owed; bills with no customer on them are not listed. Credit notes settled by refund are left out.",
        ],
        page: page.page,
        size: page.size,
        totalItems: page.totalItems,
        totalPages: page.totalPages,
      });
    }),
  ),
];
/** A customer's balance is what they owe us: Dr when positive, Cr when negative. */
const customerSideOf = (p: number) => (p > 0 ? "DR" : p < 0 ? "CR" : "NIL");
// ---- supplier outstanding (PTY-06 + ACC-09): the open bills of the same synthetic documents (debit notes clear the oldest bills
// first, due date = bill date + credit days). sessionStorage "meno.mock.supplieroutstanding" (comma separated): "empty", "many"
// (the first supplier gets 120 more older bills, so there is a second page), "error" (a 500); "sample" is the default.
const outstandingMode = (name: string) => mockSwitch("meno.mock.supplieroutstanding", name);
const outstandingLabel = (late: number | null) => (late == null || late > 90 ? "Over 90 days" : late <= 0 ? "Not yet due" : late <= 30 ? "1 to 30 days" : late <= 60 ? "31 to 60 days" : "61 to 90 days");
const supplierOutstandingHandlers = [
  http.get(
    `${API}/suppliers/:id/outstanding`,
    withAuth(({ user, params, request }) => {
      if (!permissionsOf(user).includes("party.outstanding.view")) return denied();
      const id = String(params.id);
      if (!UUID_SHAPE.test(id)) return invalid("COMMON_VALIDATION_FAILED", "This isn't a valid supplier id.");
      const supplier = MOCK_SUPPLIERS.find((m) => m.id === id);
      if (!supplier) return problem(404, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
      if (outstandingMode("error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const branchId = p.get("branchId");
      const asOf = p.get("asOf") ?? LEDGER_TODAY;
      if (asOf > LEDGER_TODAY) return invalid("PARTY_LEDGER_ASOF_INVALID", "The as-of date can't be in the future.");
      const all = ledgerDocsOf(id, outstandingMode("empty"), outstandingMode("many"));
      const branches = [...new Map(all.map((d) => [d.branchId, d.branchName])).entries()].map(([bid, name]) => ({ id: bid, name })).sort((a, b) => a.name.localeCompare(b.name));
      const scope = branchId ? all.filter((d) => d.branchId === branchId) : all;
      const rec = (!outstandingMode("empty") && LEDGER_OPENING[id]) || undefined;
      const opening = branchId || !rec ? 0 : rec.side === "CR" ? rec.paise : -rec.paise;
      const aged = scope.filter((d) => d.date <= asOf);
      const creditDays = supplier.creditDays;
      type Owed = { doc: LedgerDoc | null; due: string | null; paise: number; open: number };
      const owed: Owed[] = [
        ...(opening > 0 ? [{ doc: null, due: null, paise: opening, open: opening }] : []),
        ...aged.filter((d) => d.type === "PURCHASE_INVOICE").map((d) => ({ doc: d, due: addDays(d.date, creditDays ?? 0) as string | null, paise: d.paise, open: d.paise })).sort((a, b) => (a.due ?? "").localeCompare(b.due ?? "") || a.doc!.date.localeCompare(b.doc!.date) || a.doc!.id.localeCompare(b.doc!.id)),
      ];
      const applied = paymentsApplied(aged);
      const paidOn = new Map<string, number>();
      for (const o of owed) if (o.doc) {
        const named = Math.min(o.paise, applied.byBill.get(o.doc.id) ?? 0);
        paidOn.set(o.doc.id, named);
        o.open = o.paise - named;
      }
      let credit = aged.filter((d) => d.type === "DEBIT_NOTE").reduce((a, d) => a + d.paise, 0) + applied.onAccount + (opening < 0 ? -opening : 0);
      for (const o of owed) {
        const take = Math.min(credit, o.open);
        credit -= take;
        o.open -= take;
      }
      const lateOf = (due: string | null) => (due == null ? null : daysBetween(due, asOf));
      const sums = [0, 0, 0, 0, 0];
      for (const o of owed) if (o.open > 0) {
        const late = lateOf(o.due);
        const at = late == null || late > 90 ? 4 : late <= 0 ? 0 : late <= 30 ? 1 : late <= 60 ? 2 : 3;
        sums[at] = (sums[at] ?? 0) + o.open;
      }
      const bills = owed
        .filter((o) => o.doc && o.open > 0)
        .map((o) => ({ docId: o.doc!.id, docNo: o.doc!.docNo, docDate: o.doc!.date, dueDate: o.due!, branchId: o.doc!.branchId, branchName: o.doc!.branchName, billAmount: paise4(o.paise), paidByPayments: paise4(paidOn.get(o.doc!.id) ?? 0), settledByDebitNotes: paise4(o.paise - o.open - (paidOn.get(o.doc!.id) ?? 0)), openAmount: paise4(o.open), daysOverdue: Math.max(0, lateOf(o.due)!), bucketLabel: outstandingLabel(lateOf(o.due)) }))
        .sort((a, b) => a.dueDate.localeCompare(b.dueDate) || a.docNo.localeCompare(b.docNo));
      const billed = aged.filter((d) => d.type === "PURCHASE_INVOICE").reduce((a, d) => a + d.paise, 0);
      const debited = aged.filter((d) => d.type === "DEBIT_NOTE").reduce((a, d) => a + d.paise, 0);
      const paidOut = aged.filter((d) => d.type === "PAYMENT").reduce((a, d) => a + d.paise, 0);
      const balance = opening + billed - debited - paidOut;
      const ageTotal = sums.reduce((a, b) => a + b, 0);
      const labels = [["Not yet due", null, 0], ["1 to 30 days", 1, 30], ["31 to 60 days", 31, 60], ["61 to 90 days", 61, 90], ["Over 90 days", 91, null]] as const;
      const openingOpen = owed.find((o) => !o.doc)?.open ?? 0;
      const page = pageOf(bills, p);
      return HttpResponse.json({
        supplier: { id: supplier.id, name: supplier.name, gstin: supplier.gstin, ...(creditDays == null ? {} : { creditDays }) },
        asOf,
        basis: creditDays == null ? "INVOICE_DATE" : "INVOICE_DATE_PLUS_CREDIT_DAYS",
        openingBalance: { amount: paise4(opening), side: sideOf(opening) },
        openingRecorded: Boolean(rec),
        openingStillOpen: paise4(openingOpen),
        bills: page.items,
        totals: { billed: paise4(billed), debitNotes: paise4(debited), payments: paise4(paidOut), outstanding: paise4(balance), outstandingSide: sideOf(balance), overdue: paise4(ageTotal - (sums[0] ?? 0)), notYetDue: paise4(sums[0] ?? 0), unappliedCredit: paise4(credit) },
        ageing: { buckets: labels.map(([label, fromDays, toDays], i) => ({ label, ...(fromDays == null ? {} : { fromDays }), ...(toDays == null ? {} : { toDays }), amount: paise4(sums[i]!) })), total: paise4(ageTotal) },
        branches,
        notes: [
          "Payments recorded on the Payments page are included; reversed payments are not.",
          ...(rec ? [] : ["No opening balance is recorded for this supplier."]),
          ...(branchId ? ["The opening balance belongs to the supplier, not to a branch, so a branch view leaves it out."] : []),
          ...(openingOpen > 0 ? ["The supplier's opening balance has no date, so it counts as the oldest amount: it is not a bill, and sits in the oldest age bucket until it is cleared."] : []),
          "A payment settles the bills it names first; debit notes and what stays on account are applied to the oldest bills first, so a bill's open amount is its amount less what they cleared.",
          "Payment reminders are not available yet: they need a messaging provider.",
        ],
        page: page.page,
        size: page.size,
        totalItems: page.totalItems,
        totalPages: page.totalPages,
      });
    }),
  ),
];
// ---- customer outstanding (PTY-06 + ACC-09, customer side): the open invoices of the same synthetic documents (credit notes and a
// Cr opening balance clear the oldest invoices first, a Dr opening balance is the oldest amount; due date = invoice date + the
// customer's credit days). sessionStorage "meno.mock.customeroutstanding" (comma separated): "empty", "many" (the first retailer
// gets 120 more older invoices, so there is a second page), "merged", "forbidden", "notfound", "error"; "sample" is the default.
const customerOutstandingMode = (name: string) => mockSwitch("meno.mock.customeroutstanding", name);
const customerOutstandingHandlers = [
  http.get(
    `${API}/customers/:id/outstanding`,
    withAuth(({ user, params, request }) => {
      if (!permissionsOf(user).includes("party.outstanding.view") || customerOutstandingMode("forbidden")) return denied();
      const id = String(params.id);
      if (!UUID_SHAPE.test(id)) return invalid("COMMON_VALIDATION_FAILED", "This isn't a valid customer id.");
      const customer = customersFor(user).find((m) => m.id === id);
      if (!customer || customerOutstandingMode("notfound")) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
      if (customerOutstandingMode("error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const branchId = p.get("branchId");
      const asOf = p.get("asOf") ?? LEDGER_TODAY;
      if (asOf > LEDGER_TODAY) return invalid("PARTY_LEDGER_ASOF_INVALID", "The as-of date can't be in the future.");
      const merged = customerOutstandingMode("merged") ? { intoId: CUSTOMER_REGULAR, intoName: "Demo Regular Customer" } : mergedParties()[id];
      const all = customerDocsFor(id, customerOutstandingMode("empty") || customerOutstandingMode("merged"), customerOutstandingMode("many"));
      const branches = [...new Map(all.map((d) => [d.branchId, d.branchName])).entries()].map(([bid, name]) => ({ id: bid, name })).sort((a, b) => a.name.localeCompare(b.name));
      const scope = branchId ? all.filter((d) => d.branchId === branchId) : all;
      const rec = (!customerOutstandingMode("empty") && CUSTOMER_LEDGER_OPENING[id]) || undefined;
      const opening = branchId || !rec ? 0 : rec.side === "DR" ? rec.paise : -rec.paise;
      const aged = scope.filter((d) => d.date <= asOf);
      const creditDays = customer.creditDays;
      type Owed = { doc: CustomerLedgerDoc | null; due: string | null; paise: number; open: number };
      const owed: Owed[] = [
        ...(opening > 0 ? [{ doc: null, due: null, paise: opening, open: opening }] : []),
        ...aged.filter((d) => d.type === "SALES_INVOICE").map((d) => ({ doc: d, due: addDays(d.date, creditDays ?? 0) as string | null, paise: d.paise, open: d.paise })).sort((a, b) => (a.due ?? "").localeCompare(b.due ?? "") || a.doc!.date.localeCompare(b.doc!.date) || a.doc!.id.localeCompare(b.doc!.id)),
      ];
      let credit = aged.filter((d) => d.type === "CREDIT_NOTE").reduce((a, d) => a + d.paise, 0) + (opening < 0 ? -opening : 0);
      for (const o of owed) {
        const take = Math.min(credit, o.open);
        credit -= take;
        o.open -= take;
      }
      const lateOf = (due: string | null) => (due == null ? null : daysBetween(due, asOf));
      const sums = [0, 0, 0, 0, 0];
      for (const o of owed) if (o.open > 0) {
        const late = lateOf(o.due);
        const at = late == null || late > 90 ? 4 : late <= 0 ? 0 : late <= 30 ? 1 : late <= 60 ? 2 : 3;
        sums[at] = (sums[at] ?? 0) + o.open;
      }
      const invoices = owed
        .filter((o) => o.doc && o.open > 0)
        .map((o) => ({ docId: o.doc!.id, docNo: o.doc!.docNo, docDate: o.doc!.date, dueDate: o.due!, branchId: o.doc!.branchId, branchName: o.doc!.branchName, invoiceAmount: paise4(o.paise), settledByCreditNotes: paise4(o.paise - o.open), openAmount: paise4(o.open), daysOverdue: Math.max(0, lateOf(o.due)!), bucketLabel: outstandingLabel(lateOf(o.due)) }))
        .sort((a, b) => a.dueDate.localeCompare(b.dueDate) || a.docNo.localeCompare(b.docNo));
      const invoiced = aged.filter((d) => d.type === "SALES_INVOICE").reduce((a, d) => a + d.paise, 0);
      const credited = aged.filter((d) => d.type === "CREDIT_NOTE").reduce((a, d) => a + d.paise, 0);
      const balance = opening + invoiced - credited;
      const ageTotal = sums.reduce((a, b) => a + b, 0);
      const labels = [["Not yet due", null, 0], ["1 to 30 days", 1, 30], ["31 to 60 days", 31, 60], ["61 to 90 days", 61, 90], ["Over 90 days", 91, null]] as const;
      const openingOpen = owed.find((o) => !o.doc)?.open ?? 0;
      const page = pageOf(invoices, p);
      return HttpResponse.json({
        customer: { id: customer.id, name: customer.name, gstin: customer.gstin, type: customer.type, ...(creditDays == null ? {} : { creditDays }), ...(merged ? { mergedIntoId: merged.intoId, mergedIntoName: merged.intoName } : {}) },
        asOf,
        basis: creditDays == null ? "INVOICE_DATE" : "INVOICE_DATE_PLUS_CREDIT_DAYS",
        openingBalance: { amount: paise4(opening), side: customerSideOf(opening) },
        openingRecorded: Boolean(rec),
        openingStillOpen: paise4(openingOpen),
        invoices: page.items,
        totals: { invoiced: paise4(invoiced), creditNotes: paise4(credited), outstanding: paise4(balance), outstandingSide: customerSideOf(balance), overdue: paise4(ageTotal - (sums[0] ?? 0)), notYetDue: paise4(sums[0] ?? 0), unappliedCredit: paise4(credit) },
        ageing: { buckets: labels.map(([label, fromDays, toDays], i) => ({ label, ...(fromDays == null ? {} : { fromDays }), ...(toDays == null ? {} : { toDays }), amount: paise4(sums[i]!) })), total: paise4(ageTotal) },
        branches,
        notes: [
          "Receipts and money paid when the bill was made are taken off; reversed receipts are not counted.",
          ...(rec ? [] : ["No opening balance is recorded for this customer."]),
          ...(branchId ? ["The opening balance belongs to the customer, not to a branch, so a branch view leaves it out."] : []),
          ...(openingOpen > 0 ? ["The customer's opening balance has no date, so it counts as the oldest amount: it is not an invoice, and sits in the oldest age bucket until it is cleared."] : []),
          "Credit notes clear the oldest invoices first, so an invoice's open amount is its amount less the credit notes applied. Credit notes settled by refund are left out.",
          "Payment reminders are not available yet: they need a messaging provider.",
        ],
        page: page.page,
        size: page.size,
        totalItems: page.totalItems,
        totalPages: page.totalPages,
      });
    }),
  ),
];
// ---- customer history, "customer 360" (CRM-01): one retail customer's bills, returns, prescriptions, outstanding and refill pattern.
// Only the sample retail customer "Demo Regular Customer" has documents (a retailer is a 404, as the API answers). sessionStorage
// "meno.mock.customerhistory" (comma separated): "empty" (nothing to list), "many" (60 more older bills, so there is a second page),
// "noprescriptions" (the viewer lacks the prescription view permission: the section is absent, the endpoint is 403), "merged" (the
// customer reads as merged into Demo Regular Customer), "forbidden" (403), "error" (500), "notfound" (404); "sample" is the default.
const customerHistoryMode = (name: string) => mockSwitch("meno.mock.customerhistory", name);
type HistoryBill = { id: string; docNo: string; docDate: string; branchId: string; branchName: string; paise: number; paymentMode?: string };
const hbill = (n: number, docNo: string, docDate: string, paise: number, paymentMode: string | undefined, anna = false): HistoryBill => ({
  id: `00000000-0000-4000-8000-0000000e${String(n).padStart(4, "0")}`,
  docNo,
  docDate,
  branchId: anna ? MOCK_BRANCH_ANNA : MOCK_BRANCH_MAIN,
  branchName: anna ? "Anna Nagar shop" : "Main shop",
  paise,
  ...(paymentMode ? { paymentMode } : {}),
});
const HISTORY_BILLS: HistoryBill[] = [
  hbill(11, "INV/26-27/000011", "2026-12-01", 12550, "Cash"),
  hbill(12, "INV/26-27/000012", "2026-10-30", 48000, "UPI"),
  hbill(13, "INV/26-27/000013", "2026-10-01", 31025, "Cash", true),
  hbill(14, "INV/26-27/000014", "2026-08-31", 29500, "Cash"),
  hbill(15, "INV/26-27/000015", "2026-08-01", 15000, undefined),
];
type HistoryNote = { id: string; docNo: string; docDate: string; branchId: string; branchName: string; paise: number; settleMode: string };
const HISTORY_NOTES: HistoryNote[] = [
  { id: "00000000-0000-4000-8000-0000000e0021", docNo: "CN/26-27/000021", docDate: "2026-11-05", branchId: MOCK_BRANCH_MAIN, branchName: "Main shop", paise: 8000, settleMode: "ADJUST_OUTSTANDING" },
  { id: "00000000-0000-4000-8000-0000000e0022", docNo: "CN/26-27/000022", docDate: "2026-09-10", branchId: MOCK_BRANCH_ANNA, branchName: "Anna Nagar shop", paise: 4500, settleMode: "REFUND" },
];
const HISTORY_DOCTORS = [
  { doctorId: "00000000-0000-4000-8000-0000000d0001", doctorName: "Dr Sample Physician" },
  { doctorId: "00000000-0000-4000-8000-0000000d0002", doctorName: "Dr Example Surgeon" },
];
const HISTORY_RX = [
  { id: "00000000-0000-4000-8000-0000000c0003", rxDate: "2026-10-30", schedule: "H", rxNumber: "RX-1003", bill: HISTORY_BILLS[1]!, doctor: HISTORY_DOCTORS[0]! },
  { id: "00000000-0000-4000-8000-0000000c0002", rxDate: "2026-08-31", schedule: "H", rxNumber: "RX-1002", bill: HISTORY_BILLS[3]!, doctor: HISTORY_DOCTORS[0]! },
  { id: "00000000-0000-4000-8000-0000000c0001", rxDate: "2026-08-01", schedule: "H1", rxNumber: "RX-1001", bill: HISTORY_BILLS[4]!, doctor: HISTORY_DOCTORS[1]! },
];
const HISTORY_REFILL = [
  { itemId: "00000000-0000-4000-8000-000000000c01", itemName: "Sample Paracetamol 500 mg Tablet", purchases: 4, lastPurchaseDate: "2026-10-30", typicalGapDays: 30, expectedNext: "2026-11-29" },
  { itemId: "00000000-0000-4000-8000-000000000c02", itemName: "Sample Cough Syrup 100 ml", purchases: 2, lastPurchaseDate: "2026-10-30", typicalGapDays: 60, expectedNext: "2026-12-29" },
];
const historyBillsOf = (id: string): HistoryBill[] => {
  if (id !== CUSTOMER_REGULAR || customerHistoryMode("empty") || customerHistoryMode("merged")) return [];
  const bills = [...HISTORY_BILLS];
  if (customerHistoryMode("many")) {
    const start = Date.parse("2026-01-01T00:00:00Z");
    for (let i = 0; i < 60; i++) bills.push(hbill(100 + i, `INV/26-27/${String(900 + i).padStart(6, "0")}`, new Date(start + i * 864e5).toISOString().slice(0, 10), 1000, "Cash"));
  }
  return bills.sort((a, b) => b.docDate.localeCompare(a.docDate) || b.id.localeCompare(a.id));
};
const historyNotesOf = (id: string): HistoryNote[] => (id !== CUSTOMER_REGULAR || customerHistoryMode("empty") || customerHistoryMode("merged") ? [] : [...HISTORY_NOTES].sort((a, b) => b.docDate.localeCompare(a.docDate)));
const historyRange = (p: URLSearchParams) => {
  const from = p.get("from");
  const to = p.get("to");
  return { from, to, bad: from && to && from > to ? invalid("PARTY_HISTORY_RANGE_INVALID", "The From date must be on or before the To date.") : null };
};
/** The checks every history endpoint shares: permission, shape of the id, the switches, and the customer (retail customers only). */
const historyGate = (user: MockUser, id: string, needs: string[]) => {
  const perms = permissionsOf(user);
  if (!perms.includes("party.customer.view") || needs.some((n) => !perms.includes(n)) || customerHistoryMode("forbidden")) return denied();
  if (!UUID_SHAPE.test(id)) return invalid("COMMON_VALIDATION_FAILED", "This isn't a valid customer id.");
  const customer = customersFor(user).find((m) => m.id === id && m.type === "CUSTOMER");
  if (!customer || customerHistoryMode("notfound")) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
  if (customerHistoryMode("error")) return problem(500, "HTTP_500", "Server error.");
  return customer;
};
const customerHistoryHandlers = [
  http.get(
    `${API}/customers/:id/history/summary`,
    withAuth(({ user, params }) => {
      const id = String(params.id);
      const customer = historyGate(user, id, ["sales.invoice.view"]);
      if (customer instanceof Response) return customer;
      const perms = permissionsOf(user);
      const merged = customerHistoryMode("merged") ? { intoId: CUSTOMER_REGULAR, intoName: "Demo Regular Customer" } : mergedParties()[id];
      const bills = merged ? [] : historyBillsOf(id);
      const notes = merged ? [] : historyNotesOf(id);
      const invoiced = bills.reduce((a, b) => a + b.paise, 0);
      const credited = notes.reduce((a, n) => a + n.paise, 0);
      const owed = invoiced - notes.filter((n) => n.settleMode !== "REFUND").reduce((a, n) => a + n.paise, 0);
      const oldest = bills[bills.length - 1];
      const showOutstanding = perms.includes("party.outstanding.view") && !merged;
      return HttpResponse.json({
        customer: { id: customer.id, code: customer.code, name: customer.name, phone: customer.phone, groupName: "Regulars", ...(customer.creditDays == null ? {} : { creditDays: customer.creditDays }), creditLimit: "5000.0000", active: customer.active, ...(merged ? { mergedIntoId: merged.intoId, mergedIntoName: merged.intoName } : {}) },
        figures: {
          billCount: bills.length,
          invoicedTotal: paise4(invoiced),
          returnCount: notes.length,
          creditNotesTotal: paise4(credited),
          totalBilled: paise4(invoiced - credited),
          averageBill: paise4(bills.length ? Math.round(invoiced / bills.length) : 0),
          ...(oldest ? { firstPurchaseDate: oldest.docDate, lastPurchaseDate: bills[0]!.docDate } : {}),
        },
        ...(showOutstanding ? { outstanding: { amount: paise4(owed), side: customerSideOf(owed), overdue: paise4(owed), asOf: LEDGER_TODAY } } : {}),
        refill: { windowFrom: "2025-12-15", windowTo: LEDGER_TODAY, windowMonths: 12, minPurchases: 2, top: 10, items: merged || customerHistoryMode("empty") || id !== CUSTOMER_REGULAR ? [] : HISTORY_REFILL },
        access: { billsVisible: true, returnsVisible: perms.includes("returns.sales.view"), prescriptionsVisible: perms.includes("compliance.prescription.view") && !customerHistoryMode("noprescriptions"), outstandingVisible: showOutstanding, branchLimited: false },
        notes: merged
          ? ["This customer was merged into another one. Its bills and returns are listed under that customer."]
          : [
              "Bills are posted invoices made out to this customer. Drafts, cancelled invoices and walk-in bills are not counted.",
              "Returns are posted credit notes given to this customer, including those paid back as a refund. Total billed is invoices minus credit notes.",
              "Prescriptions belong to a customer only through the sale they were linked to.",
            ],
      });
    }),
  ),
  http.get(
    `${API}/customers/:id/history/bills`,
    withAuth(({ user, params, request }) => {
      const id = String(params.id);
      const customer = historyGate(user, id, ["sales.invoice.view"]);
      if (customer instanceof Response) return customer;
      const p = new URL(request.url).searchParams;
      const range = historyRange(p);
      if (range.bad) return range.bad;
      const merged = customerHistoryMode("merged") ? CUSTOMER_REGULAR : mergedParties()[id]?.intoId;
      const rows = historyBillsOf(id).filter((b) => (!range.from || b.docDate >= range.from) && (!range.to || b.docDate <= range.to));
      const page = pageOf(rows, p);
      return HttpResponse.json({
        customerId: id,
        ...(merged ? { mergedIntoId: merged } : {}),
        ...(range.from ? { from: range.from } : {}),
        ...(range.to ? { to: range.to } : {}),
        items: page.items.map((b) => ({ id: b.id, docNo: b.docNo, docDate: b.docDate, branchId: b.branchId, branchName: b.branchName, total: paise4(b.paise), ...(b.paymentMode ? { paymentMode: b.paymentMode } : {}) })),
        filteredTotal: paise4(rows.reduce((a, b) => a + b.paise, 0)),
        page: page.page,
        size: page.size,
        totalItems: page.totalItems,
        totalPages: page.totalPages,
      });
    }),
  ),
  http.get(
    `${API}/customers/:id/history/returns`,
    withAuth(({ user, params, request }) => {
      const id = String(params.id);
      const customer = historyGate(user, id, ["returns.sales.view"]);
      if (customer instanceof Response) return customer;
      const p = new URL(request.url).searchParams;
      const range = historyRange(p);
      if (range.bad) return range.bad;
      const rows = historyNotesOf(id).filter((n) => (!range.from || n.docDate >= range.from) && (!range.to || n.docDate <= range.to));
      const page = pageOf(rows, p);
      return HttpResponse.json({
        customerId: id,
        ...(range.from ? { from: range.from } : {}),
        ...(range.to ? { to: range.to } : {}),
        items: page.items.map((n) => ({ id: n.id, docNo: n.docNo, docDate: n.docDate, branchId: n.branchId, branchName: n.branchName, total: paise4(n.paise), settleMode: n.settleMode })),
        filteredTotal: paise4(rows.reduce((a, n) => a + n.paise, 0)),
        page: page.page,
        size: page.size,
        totalItems: page.totalItems,
        totalPages: page.totalPages,
      });
    }),
  ),
  http.get(
    `${API}/customers/:id/history/prescriptions`,
    withAuth(({ user, params, request }) => {
      const id = String(params.id);
      const customer = historyGate(user, id, []);
      if (customer instanceof Response) return customer;
      if (!permissionsOf(user).includes("compliance.prescription.view") || customerHistoryMode("noprescriptions")) return denied();
      const bad = rxPurpose(request);
      if (bad) return bad;
      const p = new URL(request.url).searchParams;
      const rows = id === CUSTOMER_REGULAR && !customerHistoryMode("empty") && !customerHistoryMode("merged") ? HISTORY_RX : [];
      const page = pageOf(rows, p);
      const counts = new Map<string, { doctorId: string; doctorName: string; prescriptions: number }>();
      for (const r of rows) counts.set(r.doctor.doctorId, { ...r.doctor, prescriptions: (counts.get(r.doctor.doctorId)?.prescriptions ?? 0) + 1 });
      return HttpResponse.json({
        customerId: id,
        purpose: p.get("purpose"),
        items: page.items.map((r) => ({ id: r.id, rxDate: r.rxDate, schedule: r.schedule, rxNumber: r.rxNumber, branchId: r.bill.branchId, invoiceId: r.bill.id, invoiceNumber: r.bill.docNo, doctorId: r.doctor.doctorId, doctorName: r.doctor.doctorName })),
        doctors: [...counts.values()].sort((a, b) => b.prescriptions - a.prescriptions || a.doctorName.localeCompare(b.doctorName)),
        withoutDoctor: 0,
        page: page.page,
        size: page.size,
        totalItems: page.totalItems,
        totalPages: page.totalPages,
      });
    }),
  ),
];
const money = (n: number) => n.toFixed(4);
const purchaseHandlers = [
  http.get(
    `${API}/reports/purchase/suppliers/:id/invoices`,
    withAuth(({ user, params, request }) => {
      if (!permissionsOf(user).includes("reporting.purchase.view")) return denied();
      const id = String(params.id);
      if (!UUID_SHAPE.test(id)) return invalid("COMMON_VALIDATION_FAILED", "This isn't a valid supplier id.");
      const supplier = MOCK_SUPPLIERS.find((m) => m.id === id);
      if (!supplier) return problem(404, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
      const p = new URL(request.url).searchParams;
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("REPORTING_RANGE_INVALID", "The From date must be on or before the To date.");
      const status = p.get("status")?.toUpperCase();
      const inRange = (MOCK_PURCHASE_SUPPLIER === id ? MOCK_PURCHASES : []).filter((i) => (!from || i.docDate >= from) && (!to || i.docDate <= to));
      const posted = inRange.filter((i) => i.status === "POSTED");
      const sum = (f: (i: MockPurchase) => string) => money(posted.reduce((a, i) => a + Number(f(i)), 0));
      const page = pageOf(inRange.filter((i) => !status || i.status === status), p);
      return HttpResponse.json({ supplier: { id: supplier.id, code: supplier.code, name: supplier.name, gstin: supplier.gstin, active: supplier.active }, summary: { invoiceCount: posted.length, taxable: sum((i) => i.taxable), tax: sum((i) => i.tax), discount: money(0), grandTotal: sum((i) => i.grandTotal) }, ...page });
    }),
  ),
  http.get(
    `${API}/reports/purchase/suppliers/:id/items`,
    withAuth(({ user, params, request }) => {
      if (!permissionsOf(user).includes("reporting.purchase.view")) return denied();
      const id = String(params.id);
      if (!UUID_SHAPE.test(id)) return invalid("COMMON_VALIDATION_FAILED", "This isn't a valid supplier id.");
      const supplier = MOCK_SUPPLIERS.find((m) => m.id === id);
      if (!supplier) return problem(404, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
      const p = new URL(request.url).searchParams;
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("REPORTING_RANGE_INVALID", "The From date must be on or before the To date.");
      const rows = MOCK_PURCHASE_SUPPLIER === id && (!to || to >= "2026-04-10") && (!from || from <= "2026-05-20") ? MOCK_PURCHASE_ITEMS : [];
      return HttpResponse.json({ supplier: { id: supplier.id, code: supplier.code, name: supplier.name, gstin: supplier.gstin, active: supplier.active }, ...pageOf(rows, p) });
    }),
  ),
];
// ---- purchase history, all suppliers (RPT-03): empty by default (nothing writes purchase invoices yet); sessionStorage
// "meno.mock.purchasereport" = "sample" returns a few obviously fake rows (one reversed, two branches), = "error" fails with a 500.
type MockHistoryRow = MockPurchase & { supplierId: string; supplierName: string };
const MOCK_HISTORY: MockHistoryRow[] = [
  { id: "00000000-0000-4000-8000-000000000d03", docNo: "PI/26-27/000003", docDate: "2026-06-01", supplierId: "00000000-0000-4000-8000-000000000a02", supplierName: "Sample Wholesale Co", supplierInvoiceNo: "SW-0903", supplierInvoiceDate: "2026-05-30", status: "REVERSED", branchName: "Second shop", lineCount: 1, taxable: "500.0000", tax: "25.0000", grandTotal: "525.0000" },
  { id: "00000000-0000-4000-8000-000000000d02", docNo: "PI/26-27/000002", docDate: "2026-05-20", supplierId: "00000000-0000-4000-8000-000000000a01", supplierName: "Sample Distributors", supplierInvoiceNo: "SD-0871", supplierInvoiceDate: "2026-05-18", status: "POSTED", branchName: "Main shop", lineCount: 2, taxable: "2000.0000", tax: "100.0000", grandTotal: "2100.0000" },
  { id: "00000000-0000-4000-8000-000000000d01", docNo: "PI/26-27/000001", docDate: "2026-04-10", supplierId: "00000000-0000-4000-8000-000000000a01", supplierName: "Sample Distributors", supplierInvoiceNo: "SD-0812", supplierInvoiceDate: "2026-04-09", status: "POSTED", branchName: "Main shop", lineCount: 1, taxable: "1000.0000", tax: "50.0000", grandTotal: "1050.0000" },
];
const MOCK_HISTORY_ITEMS = [
  { itemId: "00000000-0000-4000-8000-000000000c01", itemCode: "MED-001", itemName: "Sample Paracetamol 500 mg Tablet", qty: "30.000", freeQty: "3.000", invoiceCount: 2, amount: "3000.0000" },
  { itemId: "00000000-0000-4000-8000-000000000c02", itemCode: "MED-002", itemName: "Sample Cough Syrup 100 ml", qty: "10.000", freeQty: "0.000", invoiceCount: 1, amount: "1000.0000" },
];
const purchaseHistoryMode = () => {
  try {
    return sessionStorage.getItem("meno.mock.purchasereport");
  } catch {
    return null; // no sessionStorage: behave normally
  }
};
const purchaseHistoryHandlers = [
  http.get(
    `${API}/reports/purchase`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("reporting.purchase.view")) return denied();
      const mode = purchaseHistoryMode();
      if (mode === "error") return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("REPORTING_RANGE_INVALID", "The From date must be on or before the To date.");
      const status = p.get("status");
      if (status && status !== "POSTED" && status !== "REVERSED") return invalid("REPORTING_STATUS_INVALID", "Status must be POSTED or REVERSED.");
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("REPORTING_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const base = mode === "sample" ? MOCK_HISTORY : [];
      const inRange = base.filter((i) => (!from || i.docDate >= from) && (!to || i.docDate <= to) && (!status || i.status === status) && (!q || [i.docNo, i.supplierInvoiceNo, i.supplierName].some((t) => t.toLowerCase().includes(q))));
      const posted = inRange.filter((i) => i.status === "POSTED");
      const sum = (f: (i: MockPurchase) => string) => money(posted.reduce((a, i) => a + Number(f(i)), 0));
      return HttpResponse.json({ totals: { invoiceCount: posted.length, taxable: sum((i) => i.taxable), tax: sum((i) => i.tax), discount: money(0), grandTotal: sum((i) => i.grandTotal) }, ...pageOf(inRange, p) });
    }),
  ),
  http.get(
    `${API}/reports/purchase/items`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("reporting.purchase.view")) return denied();
      const mode = purchaseHistoryMode();
      if (mode === "error") return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("REPORTING_RANGE_INVALID", "The From date must be on or before the To date.");
      const rows = mode === "sample" && (!to || to >= "2026-04-10") && (!from || from <= "2026-05-20") ? MOCK_HISTORY_ITEMS : [];
      return HttpResponse.json(pageOf(rows, p));
    }),
  ),
  http.get(
    `${API}/reports/purchase/suppliers`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("reporting.purchase.view")) return denied();
      const mode = purchaseHistoryMode();
      if (mode === "error") return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("REPORTING_RANGE_INVALID", "The From date must be on or before the To date.");
      const posted = (mode === "sample" ? MOCK_HISTORY : []).filter((i) => i.status === "POSTED" && (!from || i.docDate >= from) && (!to || i.docDate <= to));
      const by = new Map<string, { supplierId: string; supplierName: string; invoiceCount: number; taxable: number; tax: number; grandTotal: number; lastPurchaseDate: string }>();
      for (const i of posted) {
        const r = by.get(i.supplierId) ?? { supplierId: i.supplierId, supplierName: i.supplierName, invoiceCount: 0, taxable: 0, tax: 0, grandTotal: 0, lastPurchaseDate: i.docDate };
        r.invoiceCount += 1;
        r.taxable += Number(i.taxable);
        r.tax += Number(i.tax);
        r.grandTotal += Number(i.grandTotal);
        if (i.docDate > r.lastPurchaseDate) r.lastPurchaseDate = i.docDate;
        by.set(i.supplierId, r);
      }
      const rows = [...by.values()].sort((a, b) => b.grandTotal - a.grandTotal).map((r) => ({ ...r, taxable: money(r.taxable), tax: money(r.tax), grandTotal: money(r.grandTotal) }));
      return HttpResponse.json(pageOf(rows, p));
    }),
  ),
];
// ---- supplier price list (PTY-11): synthetic agreed rates and last purchase rates for the first supplier; edits live in memory
type MockPrice = { rate: string; version: number };
const MOCK_PRICE_SUPPLIER = "00000000-0000-4000-8000-000000000a01";
const MOCK_LAST_RATES: Record<string, { lastRate: string; lastDate: string; lastDocNo: string }> = {
  "00000000-0000-7000-8000-000000000001": { lastRate: "12.5000", lastDate: "2026-05-20", lastDocNo: "PI/26-27/000002" },
  "00000000-0000-7000-8000-000000000003": { lastRate: "97.0000", lastDate: "2026-04-10", lastDocNo: "PI/26-27/000001" },
};
let priceState: Record<string, MockPrice> | null = null;
const mockPrices = () => (priceState ??= { "00000000-0000-7000-8000-000000000003": { rate: "98.5000", version: 0 } });
const priceRow = (itemId: string) => {
  const item = mockItems().find((i) => i.id === itemId)!;
  const agreed = mockPrices()[itemId];
  return { itemId, itemCode: item.code, itemName: item.name, agreedRate: agreed?.rate, version: agreed?.version, agreedUpdatedAt: agreed ? "2026-12-01T10:00:00Z" : undefined, ...MOCK_LAST_RATES[itemId] };
};
const RATE_SHAPE = /^(0|[1-9][0-9]{0,9})(\.[0-9]{1,4})?$/;
const supplierPriceHandlers = [
  http.get(
    `${API}/suppliers/:id/prices`,
    withAuth(({ user, params, request }) => {
      if (!permissionsOf(user).includes("purchase.supplierprice.view")) return denied();
      const id = String(params.id);
      if (!UUID_SHAPE.test(id)) return invalid("COMMON_VALIDATION_FAILED", "This isn't a valid supplier id.");
      const supplier = MOCK_SUPPLIERS.find((m) => m.id === id);
      if (!supplier) return problem(404, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("PURCHASE_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const ids = id === MOCK_PRICE_SUPPLIER ? [...new Set([...Object.keys(mockPrices()), ...Object.keys(MOCK_LAST_RATES)])] : [];
      const rows = ids.map(priceRow).filter((r) => !q || `${r.itemName} ${r.itemCode ?? ""}`.toLowerCase().includes(q)).sort((a, b) => a.itemName.localeCompare(b.itemName));
      return HttpResponse.json({ supplier: { id: supplier.id, code: supplier.code, name: supplier.name, active: supplier.active }, ...pageOf(rows, p) });
    }),
  ),
  http.put(
    `${API}/suppliers/:id/prices/:itemId`,
    withAuth(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("purchase.supplierprice.manage")) return denied();
      const id = String(params.id);
      const itemId = String(params.itemId);
      if (!MOCK_SUPPLIERS.some((m) => m.id === id)) return problem(404, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
      const text = String(((await request.json()) as { agreedRate?: string }).agreedRate ?? "");
      if (!RATE_SHAPE.test(text) || !/[1-9]/.test(text)) return problem(400, "PURCHASE_RATE_INVALID", "Enter a rate above 0, with up to 4 decimals.");
      const item = mockItems().find((i) => i.id === itemId);
      if (!item) return problem(404, "PURCHASE_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      const rate = text.includes(".") ? text.replace(/\.(\d+)$/, (_, f: string) => "." + f.padEnd(4, "0")) : `${text}.0000`;
      const current = mockPrices()[itemId];
      if (current) {
        const ifMatch = request.headers.get("If-Match");
        if (!ifMatch) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
        if (Number(ifMatch.replace(/^W\//, "").replace(/"/g, "")) !== current.version) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        if (current.rate !== rate) mockPrices()[itemId] = { rate, version: current.version + 1 };
      } else {
        mockPrices()[itemId] = { rate, version: 0 };
      }
      const saved = mockPrices()[itemId]!;
      return HttpResponse.json(priceRow(itemId), { headers: { ETag: `"${saved.version}"` } });
    }),
  ),
  http.delete(
    `${API}/suppliers/:id/prices/:itemId`,
    withAuth(({ user, params, request }) => {
      if (!permissionsOf(user).includes("purchase.supplierprice.manage")) return denied();
      const itemId = String(params.itemId);
      const current = mockPrices()[itemId];
      if (!current) return problem(404, "PURCHASE_PRICE_NOT_FOUND", "There is no agreed rate to remove.");
      const ifMatch = request.headers.get("If-Match");
      if (!ifMatch) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (Number(ifMatch.replace(/^W\//, "").replace(/"/g, "")) !== current.version) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      delete mockPrices()[itemId];
      return new HttpResponse(null, { status: 204 });
    }),
  ),
];
// ---- purchase invoices (PUR-02 list, read only): no invoice can exist until invoice entry is built, so the default answer is an
// empty page. E2E only: sessionStorage "meno.mock.purchaseinvoices" = "sample" (three fake invoices, one per status) or "error" (500).
const SAMPLE_INVOICES = [
  { id: "00000000-0000-4000-8000-000000000e01", branchId: "00000000-0000-4000-8000-0000000000b1", branchName: "Main shop", docNo: "PI/26-27/900003", docDate: "2026-12-02", supplierId: "00000000-0000-4000-8000-000000000a01", supplierName: "Sample Distributors", supplierInvoiceNo: "SD-2201", supplierInvoiceDate: "2026-12-01", status: "DRAFT", taxableTotal: "1000.0000", taxTotal: "120.0000", discountTotal: "0.0000", grandTotal: "1120.0000", version: 0 },
  { id: "00000000-0000-4000-8000-000000000e02", branchId: "00000000-0000-4000-8000-0000000000b1", branchName: "Main shop", docNo: "PI/26-27/900002", docDate: "2026-11-25", supplierId: "00000000-0000-4000-8000-000000000a02", supplierName: "Example Pharma Traders", supplierInvoiceNo: "EPT-0457", supplierInvoiceDate: "2026-11-24", status: "POSTED", taxableTotal: "12345.5000", taxTotal: "1481.4600", discountTotal: "100.0000", grandTotal: "13826.9600", version: 1 },
  { id: "00000000-0000-4000-8000-000000000e03", branchId: "00000000-0000-4000-8000-0000000000b1", branchName: "Main shop", docNo: "PI/26-27/900001", docDate: "2026-11-10", supplierId: "00000000-0000-4000-8000-000000000a01", supplierName: "Sample Distributors", supplierInvoiceNo: "SD-2188", supplierInvoiceDate: "2026-11-09", status: "REVERSED", taxableTotal: "250.0000", taxTotal: "30.0000", discountTotal: "0.0000", grandTotal: "280.0000", version: 2 },
];
const invoiceFlag = () => {
  try {
    return sessionStorage.getItem("meno.mock.purchaseinvoices") ?? "";
  } catch {
    return "";
  }
};
// ---- purchase invoice entry (/purchase/invoices/new). Mock totals only: one rate, same state.
type MockEntry = Record<string, unknown> & { id: string; status: string; version: number };
const mockEntries: MockEntry[] = [];
const mockAttachments: Record<string, unknown>[] & { ownerId?: string }[] = [];
const mockContracts: Record<string, string | number | undefined>[] = [];
const paise = (n: number) => n.toFixed(2);
// ---- the books (/finance/accounts, /finance/ledger, /finance/trial-balance): a made-up purchase of 1,008.00 on one supplier.
const mockLedgers: Record<string, unknown>[] = [
  { id: "00000000-0000-4000-8000-0000000000c1", code: "PURCHASE", name: "Purchase", kind: "EXPENSE", system: true, supplier: false, balance: { amount: "900.00", side: "DR" } },
  { id: "00000000-0000-4000-8000-0000000000c2", code: "INPUT_CGST", name: "Input CGST", kind: "ASSET", system: true, supplier: false, balance: { amount: "54.00", side: "DR" } },
  { id: "00000000-0000-4000-8000-0000000000c3", code: "SUP-S1", name: "Sample Distributors", kind: "LIABILITY", system: false, supplier: true, balance: { amount: "1008.00", side: "CR" } },
];
const mockChart = {
  groups: [
    { id: "00000000-0000-4000-8000-0000000000d1", name: "Current Assets", nature: "ASSET", affectsGrossProfit: false, system: true },
    { id: "00000000-0000-4000-8000-0000000000d2", name: "Cash-in-hand", parentId: "00000000-0000-4000-8000-0000000000d1", nature: "ASSET", affectsGrossProfit: false, system: true },
  ],
  ledgers: [
    { id: "00000000-0000-4000-8000-0000000000e1", code: "CASH", name: "Cash", kind: "ASSET", groupId: "00000000-0000-4000-8000-0000000000d2", system: true, party: false, openingAmount: "0.00", openingSide: undefined as string | undefined },
    { id: "00000000-0000-4000-8000-0000000000e2", code: "PETTY_CASH", name: "Petty Cash", kind: "ASSET", groupId: "00000000-0000-4000-8000-0000000000d2", system: true, party: false, openingAmount: "0.00", openingSide: undefined as string | undefined },
  ],
};
function renameInChart(rows: { id: string; name: string }[], id: string, name: string) {
  const row = rows.find((r) => r.id === id);
  if (!row) return problem(404, "ACCOUNTING_LEDGER_NOT_FOUND", "That ledger does not exist.");
  if (rows.some((r) => r.id !== id && r.name.toLowerCase() === name.trim().toLowerCase())) return problem(409, "ACCOUNTING_LEDGER_NAME_TAKEN", "There is already one with this name.");
  row.name = name.trim();
  return HttpResponse.json(row);
}
const mockCashEntries: { id: string; type: string; date: string; accountId: string; account: string; moneyId: string; paidThrough: string; amount: string; narration?: string; reversed: boolean }[] = [];
const mockEntryAccounts: Record<string, { id: string; name: string }[]> = { EXPENSE: [{ id: "00000000-0000-4000-8000-0000000000e1", name: "Rent" }], INCOME: [{ id: "00000000-0000-4000-8000-0000000000e2", name: "Discount Received" }] };
const mockMoneyLedgers = [{ id: "00000000-0000-4000-8000-0000000000e3", name: "Cash" }];

const booksHandlers = [
  http.get(`${API}/accounting/cash-entries`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("accounting.books.view")) return denied();
    const url = new URL(request.url);
    const type = url.searchParams.get("type") ?? "EXPENSE";
    const from = url.searchParams.get("from") ?? "";
    const to = url.searchParams.get("to") ?? "9999-12-31";
    const items = mockCashEntries.filter((e) => e.type === type && e.date >= from && e.date <= to).reverse();
    const total = items.filter((e) => !e.reversed).reduce((sum, e) => sum + Math.round(Number(e.amount) * 100), 0);
    return HttpResponse.json({ from, to, items, total: (total / 100).toFixed(2), truncated: false, accounts: mockEntryAccounts[type], moneyLedgers: mockMoneyLedgers });
  })),
  http.post(`${API}/accounting/cash-entries`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("accounting.ledger.manage")) return denied();
    const b = (await request.json()) as { id: string; type: string; date: string; accountId: string; moneyId: string; amount: string; narration?: string };
    const row = { ...b, amount: Number(b.amount).toFixed(2), account: mockEntryAccounts[b.type]?.find((a) => a.id === b.accountId)?.name ?? "", paidThrough: mockMoneyLedgers[0]?.name ?? "", reversed: false };
    if (!mockCashEntries.some((e) => e.id === b.id)) mockCashEntries.push(row);
    return HttpResponse.json(row);
  })),
  http.post(`${API}/accounting/cash-entries/:id/reverse`, withAuth(async ({ user, params }) => {
    if (!permissionsOf(user).includes("accounting.ledger.manage")) return denied();
    const row = mockCashEntries.find((e) => e.id === params.id);
    if (!row) return problem(404, "ACCOUNTING_ENTRY_NOT_FOUND", "That entry does not exist.");
    row.reversed = true;
    return HttpResponse.json(row);
  })),
  http.post(`${API}/accounting/ledger-groups`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("accounting.ledger.manage")) return denied();
    const b = (await request.json()) as { parentId: string; name: string };
    const parent = mockChart.groups.find((g) => g.id === b.parentId);
    if (!parent) return problem(404, "ACCOUNTING_GROUP_NOT_FOUND", "That group does not exist.");
    if (mockChart.groups.some((g) => g.name.toLowerCase() === b.name.trim().toLowerCase())) return problem(409, "ACCOUNTING_LEDGER_NAME_TAKEN", "There is already one with this name.");
    const row = { ...parent, id: crypto.randomUUID(), name: b.name.trim(), parentId: parent.id, system: false };
    mockChart.groups.push(row);
    return HttpResponse.json(row, { status: 201 });
  })),
  http.put(`${API}/accounting/ledgers/:id/opening`, withAuth(async ({ user, params, request }) => {
    if (!permissionsOf(user).includes("accounting.opening.manage")) return denied();
    const b = (await request.json()) as { amount: string; side?: string };
    const row = mockChart.ledgers.find((l) => l.id === params.id);
    if (!row) return problem(404, "ACCOUNTING_LEDGER_NOT_FOUND", "That ledger does not exist.");
    row.openingAmount = b.amount.includes(".") ? b.amount : `${b.amount}.00`;
    row.openingSide = b.side;
    return HttpResponse.json(row);
  })),
  http.get(`${API}/accounting/chart`, withAuth(({ user }) => (permissionsOf(user).includes("accounting.books.view") ? HttpResponse.json(mockChart) : denied()))),
  http.put(`${API}/accounting/ledgers/:id`, withAuth(async ({ user, params, request }) => (permissionsOf(user).includes("accounting.ledger.manage") ? renameInChart(mockChart.ledgers, String(params.id), ((await request.json()) as { name: string }).name) : denied()))),
  http.put(`${API}/accounting/ledger-groups/:id`, withAuth(async ({ user, params, request }) => (permissionsOf(user).includes("accounting.ledger.manage") ? renameInChart(mockChart.groups, String(params.id), ((await request.json()) as { name: string }).name) : denied()))),
  http.get(`${API}/accounting/ledgers`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("accounting.books.view")) return denied();
    const q = (new URL(request.url).searchParams.get("q") ?? "").toLowerCase();
    return HttpResponse.json({ asOn: "2026-12-18", kinds: ["ASSET", "LIABILITY", "EQUITY", "INCOME", "EXPENSE"], items: mockLedgers.filter((l) => !q || String(l.name).toLowerCase().includes(q)) });
  })),
  http.post(`${API}/accounting/ledgers`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("accounting.ledger.manage")) return denied();
    const b = (await request.json()) as { name: string; kind: string; code?: string; groupId?: string };
    if (mockLedgers.some((l) => String(l.name).toLowerCase() === b.name.trim().toLowerCase())) return problem(409, "ACCOUNTING_LEDGER_NAME_TAKEN", "There is already a ledger with this name.");
    const row = { id: crypto.randomUUID(), code: b.code || `L${String(mockLedgers.length + 1).padStart(4, "0")}`, name: b.name.trim(), kind: b.kind, system: false, supplier: false, balance: { amount: "0.00", side: null } };
    mockLedgers.push(row);
    if (b.groupId) mockChart.ledgers.push({ id: row.id, code: row.code, name: row.name, kind: row.kind, groupId: b.groupId, system: false, party: false, openingAmount: "0.00", openingSide: undefined });
    return HttpResponse.json(row, { status: 201 });
  })),
  http.get(`${API}/accounting/ledgers/:id/entries`, withAuth(({ params }) => {
    const l = mockLedgers.find((x) => x.id === params.id);
    if (!l) return problem(404, "ACCOUNTING_LEDGER_NOT_FOUND", "This ledger doesn't exist.");
    const cr = l.name === "Sample Distributors";
    return HttpResponse.json({ id: l.id, code: l.code, name: l.name, kind: l.kind, from: "2026-12-01", to: "2026-12-18", opening: { amount: "0.00", side: null }, truncated: false, closing: l.balance,
      entries: [{ date: "2026-12-18", voucherId: "00000000-0000-4000-8000-0000000000d1", voucherType: "PURCHASE", narration: "Purchase PI/26-27/00001", sourceType: "PURCHASE_INVOICE", debit: cr ? null : (l.balance as { amount: string }).amount, credit: cr ? "1008.00" : null, running: l.balance }] });
  })),
  http.get(`${API}/accounting/trial-balance`, withAuth(({ user }) => {
    if (!permissionsOf(user).includes("accounting.books.view")) return denied();
    return HttpResponse.json({ asOn: "2026-12-18", balanced: true, totalDebit: "954.00", totalCredit: "954.00",
      rows: mockLedgers.map((l) => ({ id: l.id, code: l.code, name: l.name, kind: l.kind, debit: (l.balance as { side: string }).side === "DR" ? (l.balance as { amount: string }).amount : null, credit: (l.balance as { side: string }).side === "CR" ? "954.00" : null })) });
  })),
];
const purchaseEntryHandlers = [
  http.get(
    `${API}/items/search`,
    withAuth(({ request }) => {
      const q = (new URL(request.url).searchParams.get("q") ?? "").toLowerCase();
      return HttpResponse.json({ items: mockItems().filter((i) => i.active && `${i.name} ${i.composition} ${i.code ?? ""}`.toLowerCase().includes(q)).slice(0, 10).map((i) => ({ id: i.id, code: i.code, name: i.name })) });
    }),
  ),
  http.post(
    `${API}/purchase-invoices`,
    withAuth(async ({ user, request }) => {
      if (!permissionsOf(user).includes("purchase.invoice.create")) return denied();
      const b = (await request.json()) as { supplierInvoiceNo: string; supplierInvoiceDate: string; lines: Record<string, string>[] };
      if (mockEntries.some((e) => e.supplierInvoiceNo === b.supplierInvoiceNo && e.status !== "REVERSED")) return problem(409, "PURCHASE_DUPLICATE_SUPPLIER_INVOICE", "This supplier invoice number has already been entered this year.");
      const lines = b.lines.map((l, i) => {
        const taxable = Number(l.qty) * Number(l.rate);
        return { ...l, lineNo: i + 1, itemName: mockItems().find((m) => m.id === l.itemId)?.name ?? "Medicine", freeQty: l.freeQty ?? "0", gstRate: "12", taxable: paise(taxable), total: paise(taxable * 1.12) };
      });
      const taxable = lines.reduce((a, l) => a + Number(l.taxable), 0);
      const entry: MockEntry = { id: crypto.randomUUID(), docNo: `PI/${mockEntries.length + 1}`, supplierName: "Sample Distributors", branchName: "Main shop", supplierInvoiceNo: b.supplierInvoiceNo, supplierInvoiceDate: b.supplierInvoiceDate, status: "DRAFT", version: 0, discount: "0.00", taxable: paise(taxable), cgst: paise(taxable * 0.06), sgst: paise(taxable * 0.06), igst: "0.00", roundOff: "0.00", grandTotal: paise(taxable * 1.12), lines };
      mockEntries.push(entry);
      return HttpResponse.json(entry, { status: 201 });
    }),
  ),
  http.get(`${API}/purchase-invoices/:id`, withAuth(({ params }) => {
    const e = mockEntries.find((x) => x.id === params.id);
    return e ? HttpResponse.json(e) : problem(404, "PURCHASE_INVOICE_NOT_FOUND", "This purchase invoice doesn't exist.");
  })),
  http.get(`${API}/purchase-invoices/:id/attachments`, withAuth(({ params }) => HttpResponse.json(mockAttachments.filter((a) => a.ownerId === params.id)))),
  http.post(`${API}/purchase-invoices/:id/attachments`, withAuth(async ({ params, request }) => {
    const file = (await request.formData()).get("file");
    if (!(file instanceof File)) return problem(400, "FILES_TYPE_NOT_ALLOWED", "This file isn't a type we accept here.");
    const row = { id: crypto.randomUUID(), ownerType: "PURCHASE_INVOICE", ownerId: String(params.id), label: "Supplier bill", file: { id: crypto.randomUUID(), originalName: file.name, kind: "PDF", sizeBytes: file.size } };
    mockAttachments.push(row);
    return HttpResponse.json(row, { status: 201 });
  })),
  http.delete(`${API}/purchase-invoices/:id/attachments/:attachmentId`, withAuth(({ params }) => {
    const at = mockAttachments.findIndex((a) => a.id === params.attachmentId);
    if (at < 0) return problem(404, "PURCHASE_ATTACHMENT_NOT_FOUND", "This attachment doesn't exist.");
    mockAttachments.splice(at, 1);
    return new HttpResponse(null, { status: 204 });
  })),
  http.get(`${API}/rate-contracts`, withAuth(() => HttpResponse.json(mockContracts))),
  http.post(`${API}/rate-contracts`, withAuth(async ({ request }) => {
    const b = (await request.json()) as Record<string, string>;
    const row = { id: crypto.randomUUID(), itemName: mockItems().find((m) => m.id === b.itemId)?.name ?? "Medicine", discountPct: b.discountPct ?? "0", version: 0, ...b };
    mockContracts.push(row);
    return HttpResponse.json(row, { status: 201 });
  })),
  http.delete(`${API}/rate-contracts/:id`, withAuth(({ params }) => {
    const at = mockContracts.findIndex((c) => c.id === params.id);
    if (at >= 0) mockContracts.splice(at, 1);
    return new HttpResponse(null, { status: 204 });
  })),
  http.post(`${API}/purchase-invoices/:id/post`, withAuth(({ params }) => {
    const e = mockEntries.find((x) => x.id === params.id);
    if (!e) return problem(404, "PURCHASE_INVOICE_NOT_FOUND", "This purchase invoice doesn't exist.");
    Object.assign(e, { status: "POSTED", version: e.version + 1 });
    return HttpResponse.json(e);
  })),
  http.post(`${API}/purchase-invoices/:id/reverse`, withAuth(async ({ params, request }) => {
    const e = mockEntries.find((x) => x.id === params.id);
    if (!e) return problem(404, "PURCHASE_INVOICE_NOT_FOUND", "This purchase invoice doesn't exist.");
    Object.assign(e, { status: "REVERSED", version: e.version + 1, reverseReason: ((await request.json()) as { reason: string }).reason });
    return HttpResponse.json(e);
  })),
];
const purchaseInvoiceHandlers = [
  http.get(
    `${API}/purchase-invoices`,
    withAuth(({ user, request }) => {
      if (invoiceFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("purchase.invoice.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("PURCHASE_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = p.get("status");
      if (status && !["DRAFT", "POSTED", "REVERSED"].includes(status)) return invalid("PURCHASE_INVOICE_STATUS_INVALID", "Choose Draft, Posted or Reversed.");
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("PURCHASE_INVOICE_DATE_RANGE_INVALID", "The From date must be on or before the To date.");
      const all = (invoiceFlag() === "sample" ? SAMPLE_INVOICES : [])
        .filter((i) => (!status || i.status === status) && (!p.get("supplierId") || i.supplierId === p.get("supplierId")) && (!p.get("branchId") || i.branchId === p.get("branchId")) && (!q || `${i.docNo} ${i.supplierInvoiceNo} ${i.supplierName}`.toLowerCase().includes(q)) && (!from || i.docDate >= from) && (!to || i.docDate <= to))
        .sort((a, b) => b.docDate.localeCompare(a.docDate) || b.docNo.localeCompare(a.docNo));
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
];
// ---- sales invoices (POS-20 list and details, read only): no invoice can exist until counter billing is built, so the default answer is an
// empty page. E2E only: sessionStorage "meno.mock.salesinvoices" = "empty" (the default), "many" (30 fake invoices: three
// cancelled, every third a walk-in; 25 + 5 over two pages) or "error" (500). Honours q, status, from, to, page and size, and answers
// the API's 400s (short search, bad status, from after to, period over 366 days). The details (GET /sales/invoices/{id}) resolve
// the same 30 invoices (every list id), with 1 to 4 lines whose money adds up to the row; any other id is the API's 404 and
// "error" answers 500. All names and numbers are made up.
const SALES_MAX_RANGE_DAYS = 366;
const SALES_ACTION_REASONS: [string, string][] = [
  ["REPRINT", "Only a posted invoice can be printed. A cancelled invoice is reversed by its credit note."],
  ["SHARE", "Sharing an invoice is not built yet."],
  ["CANCEL", "Cancelling an invoice needs credit notes, which are not built yet."],
];
const salesInvoiceFlag = () => {
  try {
    return sessionStorage.getItem("meno.mock.salesinvoices") ?? "";
  } catch {
    return "";
  }
};
const SAMPLE_SALES_INVOICES = Array.from({ length: 30 }, (_, k) => {
  const i = k + 1; // 1 = newest
  const day = new Date(Date.UTC(2026, 11, 5) - (i - 1) * 86_400_000).toISOString().slice(0, 10);
  const net = 100 + i * 10;
  const tax = i * 1.5;
  const named = i % 3 !== 0;
  return {
    id: `00000000-0000-4000-8000-0000000100${String(i).padStart(2, "0")}`,
    docNo: `INV/26-27/${2000 + (31 - i)}`,
    docDate: day,
    branchId: "00000000-0000-4000-8000-0000000000b1",
    branchName: "Main shop",
    customerName: !named ? null : i % 3 === 1 ? "Sample Customer" : "Example Retailers",
    customerGstin: named && i % 3 === 2 ? "33ABCDE1234F1Z5" : null,
    partyId: named ? `00000000-0000-4000-8000-0000000200${i % 3}` : null,
    status: i % 10 === 0 ? "CANCELLED" : "POSTED",
    lineCount: (i % 4) + 1,
    gross: (net + 5).toFixed(4),
    discount: "5.0000",
    taxable: (net - tax).toFixed(4),
    tax: tax.toFixed(4),
    roundOff: "0.0000",
    net: net.toFixed(4),
    postedAt: `${day}T05:30:00Z`,
  };
});
const SALES_DETAIL_ACTION_REASONS: [string, string][] = [
  ["REPRINT", "Only a posted invoice can be printed. A cancelled invoice is reversed by its credit note."],
  ["SHARE_WHATSAPP", "Sharing on WhatsApp needs a WhatsApp provider, which is not set up yet."],
  ["SHARE_SMS", "Sharing by SMS needs an SMS provider, which is not set up yet."],
  ["CANCEL", "Cancelling an invoice needs credit notes, which are not built yet."],
];
const salesInvoiceDetail = (row: (typeof SAMPLE_SALES_INVOICES)[number]) => {
  const n = row.lineCount;
  const taxable = Number(row.taxable);
  const tax = Number(row.tax);
  const lines = Array.from({ length: n }, (_, k) => {
    const share = (v: number) => (v / n).toFixed(4);
    return {
      id: `${row.id}-l${k + 1}`,
      lineNo: k + 1,
      itemId: `00000000-0000-4000-8000-0000000000d${k + 1}`,
      itemName: ["Amoxycillin 500 Capsule", "Paracetamol 650 Tablet", "Cetirizine 10 Tablet", "ORS Powder"][k]!,
      batchNo: `B${k + 1}-2601`,
      expiryDate: "2027-06-30",
      qty: (k + 1).toFixed(4),
      freeQty: k === 0 ? "1.0000" : "0.0000",
      mrp: (Number(share(taxable)) + 5).toFixed(4),
      rate: share(taxable),
      discountPct: "0.0000",
      discount: "0.0000",
      gstRate: "12.0000",
      taxable: share(taxable),
      cgst: share(tax / 2),
      sgst: share(tax / 2),
      igst: "0.0000",
      lineTotal: share(taxable + tax),
    };
  });
  const walkIn = row.partyId === null;
  const cancelled = row.status === "CANCELLED";
  return {
    id: row.id,
    docNo: row.docNo,
    docDate: row.docDate,
    branchId: row.branchId,
    branchName: row.branchName,
    companyId: "00000000-0000-4000-8000-0000000000c1",
    companyName: "Sample Medicals",
    status: row.status,
    saleType: "RETAIL",
    customer: { partyId: row.partyId, name: row.customerName, gstin: row.customerGstin },
    paymentMode: walkIn ? "Cash" : null,
    lines,
    totals: { gross: row.gross, discount: row.discount, taxable: row.taxable, cgst: (tax / 2).toFixed(4), sgst: (tax / 2).toFixed(4), igst: "0.0000", cess: "0.0000", tax: row.tax, roundOff: row.roundOff, net: row.net },
    postedAt: row.postedAt,
    cancelledAt: cancelled ? `${row.docDate}T10:00:00Z` : null,
    cancelReason: cancelled ? "Returned by the customer" : null,
    createdByName: "Sample Cashier",
    version: 0,
    actions: SALES_DETAIL_ACTION_REASONS.map(([key, reason]) => ({ key, available: key === "REPRINT" && !cancelled, reason })),
  };
};
// Bill reprint: copies printed so far per invoice (in memory, a reload resets it). Copy 1 is the original, later ones are duplicates.
const mockPrints = new Map<string, { copyNo: number; template: string; printedByName: string; printedAt: string }[]>();
const mockPrintKeys = new Map<string, string>();
const PRINT_TEMPLATES = [
  { code: "THERMAL_2", name: "Thermal 2 inch", paperSize: "58_MM" },
  { code: "THERMAL_3", name: "Thermal 3 inch", paperSize: "80_MM" },
  { code: "A4", name: "A4 invoice", paperSize: "A4" },
  { code: "A5", name: "A5 invoice", paperSize: "A5" },
];
const mockToken = (id: string) => id.replace(/[^0-9a-f]/g, "").padEnd(32, "0").slice(0, 32);
const printCopy = (c: { copyNo: number; template: string; printedByName: string; printedAt: string }) => ({ ...c, duplicate: c.copyNo > 1 });
const salesInvoiceHandlers = [
  http.get(
    `${API}/sales/invoices/:id/print`,
    withAuth(({ user, params }) => {
      if (!permissionsOf(user).includes("sales.invoice.print")) return denied();
      const id = String(params.id);
      const row = salesInvoiceFlag() === "many" ? SAMPLE_SALES_INVOICES.find((i) => i.id === id) : undefined;
      if (!row) return problem(404, "SALES_INVOICE_NOT_FOUND", "This invoice doesn't exist.");
      if (row.status !== "POSTED") return problem(422, "SALES_PRINT_NOT_POSTED", "Only a posted invoice can be printed. A cancelled invoice is reversed by its credit note.");
      const done = mockPrints.get(id) ?? [];
      const detail = salesInvoiceDetail(row);
      const byRate = { gstRate: "12.00", taxable: detail.totals.taxable, cgst: detail.totals.cgst, sgst: detail.totals.sgst, igst: "0.0000" };
      return HttpResponse.json({
        invoice: { ...detail, printTemplate: "A4", billOfSupply: false, compositionScheme: false, sellerDl: "TN-1234/20", buyerDl: null, pharmacistName: "Sample Pharmacist", pharmacistRegNo: "12345" },
        letterhead: { companyName: "Sample Medicals", tradeName: "Sample Medicals", gstin: "33ABCDE1234F1Z5", companyAddress: "1 Example Street, Chennai, 600001", branchAddress: "1 Example Street, Chennai, 600001", branchPhone: "+919876543210" },
        wording: { headerLines: "Open 8 am to 10 pm", terms: "Goods once sold are not taken back without the bill.", bankDetails: "Sample Bank, A/c 000111222", declaration: "We declare the particulars are true and correct." },
        upiUri: `upi://pay?pa=shop%40samplebank&pn=Sample%20Medicals&am=${Number(detail.totals.net).toFixed(2)}&cu=INR&tr=${encodeURIComponent(row.docNo)}&tn=${encodeURIComponent(row.docNo)}`,
        // Every fifth invoice carries the portal's answer, so the e-invoice block can be seen.
        einvoice: row.id.endsWith("05") ? { irn: "a".repeat(64), ackNo: "112010000123", ackAt: "2026-12-05T05:30:00Z", signedQr: "signed.qr.payload.sample" } : null,
        templates: PRINT_TEMPLATES,
        suggestedTemplate: "A4",
        verifyToken: done.length > 0 ? mockToken(id) : null,
        printCount: done.length,
        nextCopyNo: done.length + 1,
        taxSummary: [byRate],
        history: [...done].reverse().map(printCopy),
      });
    }),
  ),
  http.post(
    `${API}/sales/invoices/:id/prints`,
    withAuth(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("sales.invoice.print")) return denied();
      const id = String(params.id);
      const row = salesInvoiceFlag() === "many" ? SAMPLE_SALES_INVOICES.find((i) => i.id === id) : undefined;
      if (!row) return problem(404, "SALES_INVOICE_NOT_FOUND", "This invoice doesn't exist.");
      if (row.status !== "POSTED") return problem(422, "SALES_PRINT_NOT_POSTED", "Only a posted invoice can be printed. A cancelled invoice is reversed by its credit note.");
      const b = await body(request);
      const template = (str(b.template) ?? "").toUpperCase();
      if (!PRINT_TEMPLATES.some((t) => t.code === template)) return problem(400, "SALES_PRINT_TEMPLATE_INVALID", "Choose one of the print layouts shown.", { field: "template" });
      const key = request.headers.get("Idempotency-Key");
      const done = mockPrints.get(id) ?? [];
      const seen = key ? mockPrintKeys.get(key) : undefined;
      if (seen) return HttpResponse.json({ copy: printCopy(done[Number(seen) - 1]!), verifyToken: mockToken(id), printCount: done.length, replayed: true });
      const copy = { copyNo: done.length + 1, template, printedByName: user.fullName ?? "You", printedAt: new Date().toISOString() };
      mockPrints.set(id, [...done, copy]);
      if (key) mockPrintKeys.set(key, String(copy.copyNo));
      return HttpResponse.json({ copy: printCopy(copy), verifyToken: mockToken(id), printCount: copy.copyNo, replayed: false }, { status: 201 });
    }),
  ),
  http.get(`${API}/public/invoice-verification/:token`, ({ params }) => {
    const token = String(params.token);
    const row = SAMPLE_SALES_INVOICES.find((i) => mockToken(i.id) === token);
    if (!row) return problem(404, "SALES_VERIFICATION_NOT_FOUND", "We could not find an invoice for this code.");
    return HttpResponse.json({ docNo: row.docNo, docDate: row.docDate, status: row.status, net: row.net, branchName: row.branchName, companyName: "Sample Medicals" });
  }),
  http.get(
    `${API}/sales/invoices/:id`,
    withAuth(({ user, params }) => {
      if (salesInvoiceFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.invoice.view")) return denied();
      const id = String(params.id);
      if (!/^[0-9a-f-]{36}$/i.test(id)) return problem(400, "HTTP_400", "Bad request.");
      const row = salesInvoiceFlag() === "many" ? SAMPLE_SALES_INVOICES.find((i) => i.id === id) : undefined;
      if (!row) return problem(404, "SALES_INVOICE_NOT_FOUND", "This invoice doesn't exist.");
      return HttpResponse.json(salesInvoiceDetail(row), { headers: { ETag: '"0"' } });
    }),
  ),
  http.get(
    `${API}/sales/invoices`,
    withAuth(({ user, request }) => {
      if (salesInvoiceFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.invoice.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("SALES_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = (p.get("status") ?? "ALL").toUpperCase();
      if (!["ALL", "POSTED", "CANCELLED"].includes(status)) return invalid("SALES_STATUS_INVALID", "Status must be one of ALL, POSTED, CANCELLED.");
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("SALES_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.");
      if (from && to && (Date.parse(to) - Date.parse(from)) / 86_400_000 + 1 > SALES_MAX_RANGE_DAYS) return invalid("SALES_DATE_RANGE_INVALID", `Pick a period of at most ${SALES_MAX_RANGE_DAYS} days.`);
      const all = (salesInvoiceFlag() === "many" ? SAMPLE_SALES_INVOICES : [])
        .filter((i) => (status === "ALL" || i.status === status) && (!q || `${i.docNo} ${i.customerName ?? ""} ${i.customerGstin ?? ""}`.toLowerCase().includes(q)) && (!from || i.docDate >= from) && (!to || i.docDate <= to))
        .sort((a, b) => b.docDate.localeCompare(a.docDate) || b.docNo.localeCompare(a.docNo));
      const net = all.filter((i) => i.status !== "CANCELLED").reduce((sum, i) => sum + Number(i.net), 0);
      return HttpResponse.json({
        ...pageOf(all, p),
        summary: { invoiceCount: all.length, netTotal: net.toFixed(4), cancelledCount: all.filter((i) => i.status === "CANCELLED").length },
        actions: SALES_ACTION_REASONS.map(([key, reason]) => ({ key, available: key === "REPRINT", reason })),
      });
    }),
  ),
];
// ---- sales returns, the history (RET-01, read only): no posted sales invoice exists until counter billing is built, so the
// default answer is an empty page. E2E only: sessionStorage "meno.mock.salesreturns" = "empty" (the default), "many" (30 fake
// returns: three cancelled, three drafts, every third a walk-in; 25 + 5 over two pages) or "error" (500). Honours q, status,
// reason, from, to, page and size, and answers the API's 400s (short search, bad status, bad reason, from after to) and the 404
// of a return that isn't there. All names and numbers are made up.
const SALES_RETURN_REASONS: [string, string][] = [
  ["CUSTOMER_CHANGED_MIND", "Customer changed mind"],
  ["WRONG_ITEM", "Wrong item given"],
  ["DAMAGED", "Damaged"],
  ["EXPIRED", "Expired"],
];
const SALES_RETURN_ACTION_REASONS: [string, string][] = [
  ["NEW_RETURN", "You don't have permission to make a sales return."],
  ["EXCHANGE", "An exchange needs counter billing and sales returns, which are not built yet."],
];
const salesReturnFlag = () => {
  try {
    return sessionStorage.getItem("meno.mock.salesreturns") ?? "";
  } catch {
    return "";
  }
};
const SAMPLE_SALES_RETURNS = Array.from({ length: 30 }, (_, k) => {
  const i = k + 1; // 1 = newest
  const day = new Date(Date.UTC(2026, 11, 5) - (i - 1) * 86_400_000).toISOString().slice(0, 10);
  const status = i % 10 === 0 ? "CANCELLED" : i % 10 === 5 ? "DRAFT" : "POSTED";
  const net = 50 + i * 5;
  const named = i % 3 !== 0;
  const [reasonCode, reasonLabel] = SALES_RETURN_REASONS[i % 4]!;
  return {
    id: `00000000-0000-4000-8000-0000000300${String(i).padStart(2, "0")}`,
    returnNo: `SR/26-27/${3000 + (31 - i)}`,
    returnDate: day,
    branchId: "00000000-0000-4000-8000-0000000000b1",
    branchName: "Main shop",
    customerName: named ? (i % 3 === 1 ? "Sample Customer" : "Example Retailers") : null,
    partyId: named ? `00000000-0000-4000-8000-0000000200${i % 3}` : null,
    salesInvoiceId: i % 2 === 0 ? null : `00000000-0000-4000-8000-0000000100${String(i).padStart(2, "0")}`,
    salesInvoiceNo: i % 2 === 0 ? null : `INV/26-27/${2000 + (31 - i)}`,
    status,
    reasonCode,
    reasonLabel,
    lineCount: (i % 3) + 1,
    net: net.toFixed(4),
    postedAt: status === "DRAFT" ? null : `${day}T05:30:00Z`,
  };
});
const salesReturnDetail = (r: (typeof SAMPLE_SALES_RETURNS)[number]) => {
  const lines = Array.from({ length: r.lineCount }, (_, n) => ({
    lineNo: n + 1,
    salesLineId: null,
    itemId: `00000000-0000-4000-8000-00000004000${n + 1}`,
    itemName: n === 0 ? "Sample Tablet 500" : "Example Syrup 100 ml",
    batchId: n === 1 ? null : "00000000-0000-4000-8000-000000000501",
    batchNo: n === 1 ? null : "B-1001",
    qty: n === 0 ? "2.0000" : "1.5000",
    rate: "10.0000",
    gstRate: "12.0000",
    taxable: "10.0000",
    cgst: "0.6000",
    sgst: "0.6000",
    igst: "0.0000",
    lineTotal: "11.2000",
    restockState: ["SALEABLE", "NOT_SALEABLE", "PENDING"][n % 3],
  }));
  return {
    id: r.id,
    returnNo: r.returnNo,
    returnDate: r.returnDate,
    branchId: r.branchId,
    branchName: r.branchName,
    fyId: "00000000-0000-4000-8000-0000000000f1",
    partyId: r.partyId,
    customerName: r.customerName,
    invoice: r.salesInvoiceId ? { id: r.salesInvoiceId, docNo: r.salesInvoiceNo, docDate: r.returnDate } : null,
    reasonCode: r.reasonCode,
    reasonLabel: r.reasonLabel,
    notes: r.status === "DRAFT" ? "Customer will come back tomorrow." : null,
    status: r.status,
    taxableTotal: "20.0000",
    cgstTotal: "1.2000",
    sgstTotal: "1.2000",
    igstTotal: "0.0000",
    cessTotal: "0.0000",
    roundOff: "0.0000",
    net: r.net,
    postedAt: r.postedAt,
    cancelledAt: r.status === "CANCELLED" ? `${r.returnDate}T06:00:00Z` : null,
    cancelReason: r.status === "CANCELLED" ? "Entered by mistake." : null,
    createdAt: `${r.returnDate}T05:00:00Z`,
    version: 0,
    lines,
  };
};
// ---- new sales return (RET-01, returns.sales.manage): a draft against a posted invoice. No posted invoice exists until
// counter billing is built, so the search is empty unless sessionStorage "meno.mock.salesreturns" is "many" or "invoices"
// (three made-up posted invoices; INV/26-27/2001 has a line already fully returned). Drafts are kept per tenant in
// sessionStorage, and the same Idempotency-Key returns the same draft. Answers the API's 4xx for a short search, an unknown
// invoice, reason or line, a quantity over what is returnable and a reused key with other details.
type MockReturnableLine = { salesLineId: string; lineNo: number; itemId: string; itemName: string; batchId: string; batchNo: string; expiryDate: string; soldQty: string; returnedQty: string; returnableQty: string; rate: string; gstRate: string };
const RETURNABLE_INVOICES = [
  { id: "00000000-0000-4000-8000-0000000b0001", docNo: "INV/26-27/2001", docDate: "2026-12-02", partyId: "00000000-0000-4000-8000-0000000200a1", customerName: "Sample Customer", branchId: "00000000-0000-4000-8000-0000000000b1", branchName: "Main shop", grandTotal: "245.6000" },
  { id: "00000000-0000-4000-8000-0000000b0002", docNo: "INV/26-27/2002", docDate: "2026-12-04", partyId: "00000000-0000-4000-8000-0000000200a2", customerName: "Example Retailers", branchId: "00000000-0000-4000-8000-0000000000b1", branchName: "Main shop", grandTotal: "1180.0000" },
  { id: "00000000-0000-4000-8000-0000000b0003", docNo: "INV/26-27/2003", docDate: "2026-12-05", partyId: "00000000-0000-4000-8000-0000000200a1", customerName: "Sample Customer", branchId: "00000000-0000-4000-8000-0000000000b1", branchName: "Main shop", grandTotal: "56.0000" },
];
const RETURNABLE_LINES: Record<string, MockReturnableLine[]> = {
  [RETURNABLE_INVOICES[0]!.id]: [
    { salesLineId: "00000000-0000-4000-8000-0000000c0101", lineNo: 1, itemId: "00000000-0000-4000-8000-00000004000a", itemName: "Sample Tablet 500", batchId: "00000000-0000-4000-8000-000000000501", batchNo: "B-1001", expiryDate: "2027-08-31", soldQty: "10.0000", returnedQty: "2.0000", returnableQty: "8.0000", rate: "10.0000", gstRate: "12.0000" },
    { salesLineId: "00000000-0000-4000-8000-0000000c0102", lineNo: 2, itemId: "00000000-0000-4000-8000-00000004000b", itemName: "Example Syrup 100 ml", batchId: "00000000-0000-4000-8000-000000000502", batchNo: "S-77", expiryDate: "2027-03-31", soldQty: "3.0000", returnedQty: "0.0000", returnableQty: "3.0000", rate: "45.5000", gstRate: "5.0000" },
    { salesLineId: "00000000-0000-4000-8000-0000000c0103", lineNo: 3, itemId: "00000000-0000-4000-8000-00000004000c", itemName: "Sample Ointment 15 g", batchId: "00000000-0000-4000-8000-000000000503", batchNo: "O-12", expiryDate: "2027-01-31", soldQty: "1.0000", returnedQty: "1.0000", returnableQty: "0.0000", rate: "30.0000", gstRate: "12.0000" },
  ],
  [RETURNABLE_INVOICES[1]!.id]: [
    { salesLineId: "00000000-0000-4000-8000-0000000c0201", lineNo: 1, itemId: "00000000-0000-4000-8000-00000004000a", itemName: "Sample Tablet 500", batchId: "00000000-0000-4000-8000-000000000501", batchNo: "B-1001", expiryDate: "2027-08-31", soldQty: "100.0000", returnedQty: "0.0000", returnableQty: "100.0000", rate: "10.0000", gstRate: "12.0000" },
  ],
  [RETURNABLE_INVOICES[2]!.id]: [
    { salesLineId: "00000000-0000-4000-8000-0000000c0301", lineNo: 1, itemId: "00000000-0000-4000-8000-00000004000b", itemName: "Example Syrup 100 ml", batchId: "00000000-0000-4000-8000-000000000502", batchNo: "S-77", expiryDate: "2027-03-31", soldQty: "1.0000", returnedQty: "0.0000", returnableQty: "1.0000", rate: "50.0000", gstRate: "12.0000" },
  ],
};
const hasReturnableInvoices = () => ["many", "invoices"].includes(salesReturnFlag());
const SALES_RETURN_STORE_KEY = "meno.mock-sales-returns.v1";
type SavedSalesReturns = Record<string, { returns: Json[]; keys: Record<string, { id: string; fingerprint: string }> }>;
const savedSalesReturns = (): SavedSalesReturns => {
  try {
    return JSON.parse(sessionStorage.getItem(SALES_RETURN_STORE_KEY) ?? "{}") as SavedSalesReturns;
  } catch {
    return {};
  }
};
const salesReturnWriteHandlers = [
  http.get(
    `${API}/sales-returns/returnable-invoices`,
    withAuth(({ user, request }) => {
      if (salesReturnFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.sales.manage")) return denied();
      const q = tidyName(new URL(request.url).searchParams.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("RETURNS_SALES_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const items = (hasReturnableInvoices() ? RETURNABLE_INVOICES : []).filter((i) => !q || `${i.docNo} ${i.customerName}`.toLowerCase().includes(q)).sort((a, b) => b.docDate.localeCompare(a.docDate));
      return HttpResponse.json({ items, limit: 20 });
    }),
  ),
  http.get(
    `${API}/sales-returns/returnable-invoices/:invoiceId`,
    withAuth(({ user, params }) => {
      if (salesReturnFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.sales.manage")) return denied();
      const invoice = hasReturnableInvoices() ? RETURNABLE_INVOICES.find((i) => i.id === params.invoiceId) : undefined;
      return invoice ? HttpResponse.json({ invoice, lines: RETURNABLE_LINES[invoice.id] ?? [] }) : problem(404, "RETURNS_SALES_INVOICE_NOT_FOUND", "This invoice isn't there, or it isn't posted.");
    }),
  ),
  http.post(
    `${API}/sales-returns`,
    withAuth(async ({ user, tenant, request }) => {
      if (!permissionsOf(user).includes("returns.sales.manage")) return denied();
      const b = (await request.json()) as { salesInvoiceId?: string; reasonCode?: string; notes?: string; lines?: { salesLineId?: string; qty?: string; restockState?: string }[] };
      const mine = savedSalesReturns()[tenant.id] ?? { returns: [], keys: {} };
      const key = request.headers.get("Idempotency-Key");
      const fingerprint = JSON.stringify(b);
      const earlier = key ? mine.keys[key] : undefined;
      if (earlier) {
        if (earlier.fingerprint !== fingerprint) return returnProblem(409, "COMMON_IDEMPOTENCY_MISMATCH", "This Idempotency-Key was used with a different request.");
        return HttpResponse.json(mine.returns.find((r) => r.id === earlier.id), { status: 200, headers: { ETag: '"0"' } });
      }
      const invoice = hasReturnableInvoices() ? RETURNABLE_INVOICES.find((i) => i.id === b.salesInvoiceId) : undefined;
      if (!b.salesInvoiceId) return returnProblem(400, "RETURNS_SALES_INVOICE_REQUIRED", "Choose the invoice to return.", "salesInvoiceId");
      if (!invoice) return returnProblem(404, "RETURNS_SALES_INVOICE_NOT_FOUND", "This invoice isn't there, or it isn't posted.");
      if (!SALES_RETURN_REASONS.some(([c]) => c === b.reasonCode)) return returnProblem(400, "RETURNS_SALES_REASON_INVALID", "Choose a reason from the list.", "reasonCode");
      if (!b.lines?.length) return returnProblem(400, "RETURNS_SALES_LINES_REQUIRED", "Add at least one line to the return.", "lines");
      if ((b.notes ?? "").length > 500) return returnProblem(400, "RETURNS_SALES_NOTES_INVALID", "Notes can be up to 500 characters.", "notes");
      const sold = RETURNABLE_LINES[invoice.id] ?? [];
      const lines = [];
      let net = d(0);
      for (const [n, l] of b.lines.entries()) {
        const s = sold.find((x) => x.salesLineId === l.salesLineId);
        if (!s) return returnProblem(404, "RETURNS_SALES_LINE_NOT_ON_INVOICE", "This line is not on the invoice.", `lines[${n}].salesLineId`);
        if (!/^(0|[1-9][0-9]{0,4})(\.[0-9]{1,4})?$/.test(l.qty ?? "") || !/[1-9]/.test(l.qty ?? "")) return returnProblem(400, "RETURNS_SALES_QTY_INVALID", "Enter a quantity above 0 and below 100000, with up to 4 decimals.", `lines[${n}].qty`);
        if (d(l.qty ?? "0").gt(s.returnableQty)) return returnProblem(422, "RETURNS_QTY_EXCEEDS_SOLD", `${s.itemName}: only ${d(s.returnableQty).toString()} can still be returned (sold ${d(s.soldQty).toString()}, already returned ${d(s.returnedQty).toString()}).`, `lines[${n}].qty`);
        const state = l.restockState ?? "PENDING";
        if (!["SALEABLE", "NOT_SALEABLE", "PENDING"].includes(state)) return returnProblem(400, "RETURNS_SALES_RESTOCK_STATE_INVALID", "Choose saleable, not saleable or decide later.", `lines[${n}].restockState`);
        const taxable = d(l.qty ?? "0").times(s.rate);
        const lineTotal = taxable.times(d(1).plus(d(s.gstRate).div(100)));
        net = net.plus(lineTotal);
        lines.push({ lineNo: n + 1, salesLineId: s.salesLineId, itemId: s.itemId, itemName: s.itemName, batchId: s.batchId, batchNo: s.batchNo, qty: fixed(d(l.qty ?? "0"), 4), rate: s.rate, gstRate: s.gstRate, taxable: fixed(taxable, 4), cgst: "0.0000", sgst: "0.0000", igst: "0.0000", lineTotal: fixed(lineTotal, 4), restockState: state });
      }
      const reason = SALES_RETURN_REASONS.find(([c]) => c === b.reasonCode)!;
      const saved = {
        id: newId(), returnNo: `SR/26-27/${String(mine.returns.length + 1).padStart(6, "0")}`, returnDate: today(), branchId: invoice.branchId, branchName: invoice.branchName, fyId: "00000000-0000-4000-8000-0000000000f1",
        partyId: invoice.partyId, customerName: invoice.customerName, invoice: { id: invoice.id, docNo: invoice.docNo, docDate: invoice.docDate }, reasonCode: reason[0], reasonLabel: reason[1], notes: b.notes || undefined, status: "DRAFT",
        taxableTotal: fixed(net, 4), cgstTotal: "0.0000", sgstTotal: "0.0000", igstTotal: "0.0000", cessTotal: "0.0000", roundOff: "0.0000", net: fixed(net, 4), createdAt: new Date().toISOString(), version: 0, lines,
      };
      sessionStorage.setItem(SALES_RETURN_STORE_KEY, JSON.stringify({ ...savedSalesReturns(), [tenant.id]: { returns: [...mine.returns, saved], keys: key ? { ...mine.keys, [key]: { id: saved.id as string, fingerprint } } : mine.keys } }));
      return HttpResponse.json(saved, { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
];
const salesReturnHandlers = [
  http.get(
    `${API}/sales-returns/options`,
    withAuth(({ user }) => {
      if (salesReturnFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.sales.view")) return denied();
      return HttpResponse.json({ reasons: SALES_RETURN_REASONS.map(([code, label]) => ({ code, label })), statuses: ["DRAFT", "POSTED", "CANCELLED"], restockStates: ["SALEABLE", "NOT_SALEABLE", "PENDING"], maxLines: 200, invoiceSearchLimit: 20, notesMaxLength: 500, cancelReasonMaxLength: 200 });
    }),
  ),
  http.get(
    `${API}/sales-returns`,
    withAuth(({ user, request }) => {
      if (salesReturnFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.sales.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("RETURNS_SALES_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = (p.get("status") ?? "").toUpperCase();
      if (status && !["DRAFT", "POSTED", "CANCELLED"].includes(status)) return invalid("RETURNS_SALES_STATUS_INVALID", "Choose a status from the list.");
      const reason = p.get("reason");
      if (reason && !SALES_RETURN_REASONS.some(([c]) => c === reason)) return invalid("RETURNS_SALES_REASON_INVALID", "Choose a reason from the list.");
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("RETURNS_SALES_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.");
      const all = (salesReturnFlag() === "many" ? SAMPLE_SALES_RETURNS : [])
        .filter((r) => (!status || r.status === status) && (!reason || r.reasonCode === reason) && (!q || `${r.returnNo} ${r.customerName ?? ""} ${r.salesInvoiceNo ?? ""}`.toLowerCase().includes(q)) && (!from || r.returnDate >= from) && (!to || r.returnDate <= to))
        .sort((a, b) => b.returnDate.localeCompare(a.returnDate) || b.returnNo.localeCompare(a.returnNo));
      const net = all.filter((r) => r.status === "POSTED").reduce((sum, r) => sum + Number(r.net), 0);
      return HttpResponse.json({
        ...pageOf(all, p),
        summary: { returnCount: all.length, netTotal: net.toFixed(4), draftCount: all.filter((r) => r.status === "DRAFT").length },
        actions: SALES_RETURN_ACTION_REASONS.map(([key, reason]) => (key === "NEW_RETURN" ? { key, available: permissionsOf(user).includes("returns.sales.manage"), reason: permissionsOf(user).includes("returns.sales.manage") ? undefined : "You don't have permission to make a sales return." } : { key, available: false, reason })),
      });
    }),
  ),
  ...salesReturnWriteHandlers,
  http.get(
    `${API}/sales-returns/:id`,
    withAuth(({ user, params }) => {
      if (salesReturnFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.sales.view")) return denied();
      const r = salesReturnFlag() === "many" ? SAMPLE_SALES_RETURNS.find((x) => x.id === params.id) : undefined;
      return r ? HttpResponse.json(salesReturnDetail(r), { headers: { ETag: '"0"' } }) : problem(404, "RETURNS_SALES_RETURN_NOT_FOUND", "This return isn't there.");
    }),
  ),
];
// ---- return inspection (RET-08, /return-inspections): the pharmacist records saleable / damaged / expired per returned line before
// stock goes back; the decision is all that is recorded (no stock moves). Default answer: an empty worklist. E2E only: sessionStorage
// "meno.mock.returninspection" = "sample" (six made-up lines: three on one draft return, two on another, plus a line of a posted
// return that was inspected earlier), or "error" (500); sessionStorage "meno.mock.returninspection.conflict" = "1" makes the next save answer 409 (someone else saved first). Saved results
// are kept in sessionStorage "meno.mock.returninspection.saved" so a reload resumes. Honours status (PENDING / INSPECTED / ALL), q,
// page and size, If-Match, and the API's 400s / 404 / 409 (not draft). All names and numbers are made up.
const INSPECTION_RESULTS: [string, string, string][] = [
  ["SALEABLE", "Saleable", "SALEABLE"],
  ["DAMAGED", "Damaged", "NOT_SALEABLE"],
  ["EXPIRED", "Expired", "NOT_SALEABLE"],
];
const INSPECTION_NOTE_MAX = 200;
const returnInspectionFlag = () => {
  try {
    return sessionStorage.getItem("meno.mock.returninspection") ?? "";
  } catch {
    return "";
  }
};
type InspectionSaved = { result: string; note: string | null; version: number; inspectedAt: string };
const INSPECTION_SAVED_KEY = "meno.mock.returninspection.saved";
const inspectionSaved = (): Record<string, InspectionSaved> => {
  try {
    return JSON.parse(sessionStorage.getItem(INSPECTION_SAVED_KEY) ?? "{}") as Record<string, InspectionSaved>;
  } catch {
    return {};
  }
};
const INSPECTION_BRANCH = { branchId: "00000000-0000-4000-8000-0000000000b1", branchName: "Main shop" };
const SAMPLE_INSPECTION_LINES = [
  { n: 1, returnNo: "SR/26-27/3101", returnDate: "2026-12-07", returnStatus: "DRAFT", customerName: "Sample Customer", salesInvoiceNo: "INV/26-27/2101", itemName: "Sample Tablet 500", batchNo: "B-1001", batchExpiry: "2027-03-31", qty: "2.0000" },
  { n: 2, returnNo: "SR/26-27/3101", returnDate: "2026-12-07", returnStatus: "DRAFT", customerName: "Sample Customer", salesInvoiceNo: "INV/26-27/2101", itemName: "Example Syrup 100 ml", batchNo: "B-2002", batchExpiry: "2026-11-30", qty: "1.0000" },
  { n: 3, returnNo: "SR/26-27/3101", returnDate: "2026-12-07", returnStatus: "DRAFT", customerName: "Sample Customer", salesInvoiceNo: "INV/26-27/2101", itemName: "Demo Ointment 15 g", batchNo: null, batchExpiry: null, qty: "3.0000" },
  { n: 4, returnNo: "SR/26-27/3102", returnDate: "2026-12-06", returnStatus: "DRAFT", customerName: "Example Retailers", salesInvoiceNo: null, itemName: "Sample Capsule 250", batchNo: "B-3003", batchExpiry: "2028-01-31", qty: "10.0000" },
  { n: 5, returnNo: "SR/26-27/3102", returnDate: "2026-12-06", returnStatus: "DRAFT", customerName: "Example Retailers", salesInvoiceNo: null, itemName: "Example Drops 10 ml", batchNo: "B-4004", batchExpiry: "2027-06-30", qty: "4.0000" },
  { n: 6, returnNo: "SR/26-27/3090", returnDate: "2026-12-01", returnStatus: "POSTED", customerName: "Sample Customer", salesInvoiceNo: "INV/26-27/2090", itemName: "Demo Cream 30 g", batchNo: "B-5005", batchExpiry: "2026-10-31", qty: "1.0000" },
];
const inspectionLine = (l: (typeof SAMPLE_INSPECTION_LINES)[number]) => {
  const saved = inspectionSaved()[String(l.n)];
  const result = saved?.result ?? (l.returnStatus === "POSTED" ? "EXPIRED" : null);
  const meta = INSPECTION_RESULTS.find(([c]) => c === result);
  return {
    lineId: `00000000-0000-4000-8000-0000000900${String(l.n).padStart(2, "0")}`,
    version: saved?.version ?? 0,
    lineNo: l.n,
    returnId: `00000000-0000-4000-8000-0000000310${l.returnNo.slice(-1)}`,
    returnNo: l.returnNo,
    returnDate: l.returnDate,
    returnStatus: l.returnStatus,
    ...INSPECTION_BRANCH,
    customerName: l.customerName,
    salesInvoiceNo: l.salesInvoiceNo,
    itemId: `00000000-0000-4000-8000-00000004000${l.n}`,
    itemName: l.itemName,
    batchNo: l.batchNo,
    batchExpiry: l.batchExpiry,
    qty: l.qty,
    restockState: meta ? meta[2] : "PENDING",
    inspectionResult: result,
    inspectedAt: result ? (saved?.inspectedAt ?? "2026-12-02T05:30:00Z") : null,
    inspectedBy: result ? "00000000-0000-4000-8000-0000000000a1" : null,
    inspectedByName: result ? "Sample Pharmacist" : null,
    inspectionNote: saved ? saved.note : result ? "Past its date." : null,
    canInspect: l.returnStatus === "DRAFT",
  };
};
const returnInspectionHandlers = [
  http.get(
    `${API}/return-inspections/options`,
    withAuth(({ user }) => {
      if (returnInspectionFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.inspection.view")) return denied();
      return HttpResponse.json({ results: INSPECTION_RESULTS.map(([code, label, restockState]) => ({ code, label, restockState })), noteMaxLength: INSPECTION_NOTE_MAX, statuses: ["PENDING", "INSPECTED", "ALL"] });
    }),
  ),
  http.get(
    `${API}/return-inspections`,
    withAuth(({ user, request }) => {
      if (returnInspectionFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.inspection.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("RETURNS_INSPECTION_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = (p.get("status") ?? "").toUpperCase() || "PENDING";
      if (!["PENDING", "INSPECTED", "ALL"].includes(status)) return invalid("RETURNS_INSPECTION_STATUS_INVALID", "Choose Pending, Inspected or All.");
      const lines = (returnInspectionFlag() === "sample" ? SAMPLE_INSPECTION_LINES : []).map(inspectionLine).filter((l) => !q || `${l.returnNo} ${l.customerName} ${l.salesInvoiceNo ?? ""} ${l.itemName} ${l.batchNo ?? ""}`.toLowerCase().includes(q));
      const pending = lines.filter((l) => l.returnStatus === "DRAFT" && !l.inspectionResult).length;
      const inspected = lines.filter((l) => l.inspectionResult).length;
      const shown = lines.filter((l) => (status === "PENDING" ? l.returnStatus === "DRAFT" && !l.inspectionResult : status === "INSPECTED" ? Boolean(l.inspectionResult) : l.returnStatus === "DRAFT" || Boolean(l.inspectionResult)));
      return HttpResponse.json({ ...pageOf(shown, p), summary: { pending, inspected } });
    }),
  ),
  http.post(
    `${API}/return-inspections/lines/:lineId`,
    withAuth(async ({ user, params, request }) => {
      if (returnInspectionFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.inspection.manage")) return denied();
      const line = (returnInspectionFlag() === "sample" ? SAMPLE_INSPECTION_LINES : []).find((l) => inspectionLine(l).lineId === params.lineId);
      if (!line) return problem(404, "RETURNS_INSPECTION_LINE_NOT_FOUND", "This returned item isn't there.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      const before = inspectionLine(line);
      if (returnInspectionFlag() === "sample" && sessionStorage.getItem("meno.mock.returninspection.conflict") === "1") {
        sessionStorage.removeItem("meno.mock.returninspection.conflict");
        return conflict();
      }
      if (ifMatchOf(request) !== before.version) return conflict();
      if (before.returnStatus !== "DRAFT") return problem(409, "RETURNS_INSPECTION_NOT_DRAFT", "This return is already closed, so its items can't be inspected again.");
      const body = (await request.json()) as { result?: string; note?: string };
      const result = String(body.result ?? "").toUpperCase();
      if (!INSPECTION_RESULTS.some(([c]) => c === result)) return invalid("RETURNS_INSPECTION_RESULT_INVALID", "Choose Saleable, Damaged or Expired.");
      const note = (body.note ?? "").trim();
      if (note.length > INSPECTION_NOTE_MAX) return invalid("RETURNS_INSPECTION_NOTE_INVALID", `The note can be up to ${INSPECTION_NOTE_MAX} characters.`);
      sessionStorage.setItem(INSPECTION_SAVED_KEY, JSON.stringify({ ...inspectionSaved(), [String(line.n)]: { result, note: note || null, version: before.version + 1, inspectedAt: new Date().toISOString() } }));
      const after = inspectionLine(line);
      return HttpResponse.json(after, { headers: { ETag: `"${after.version}"` } });
    }),
  ),
];
// ---- sales credit notes (RET-02, read only): no posted sales return exists until counter billing and returns are built, so the
// default answer is an empty page. E2E only: sessionStorage "meno.mock.salescreditnotes" = "empty" (the default), "many" (30
// fake notes: three cancelled, three drafts, every third a walk-in; 25 + 5 over two pages) or "error" (500). Honours q, status,
// settleMode, from, to, page and size, and answers the API's 400s (short search, bad status, bad settlement, from after to) and
// the 404 of a note that isn't there. All names and numbers are made up.
const SALES_CREDIT_NOTE_SETTLES: [string, string][] = [
  ["REFUND", "Refund"],
  ["ADJUST_OUTSTANDING", "Adjust against outstanding"],
  ["CARRY_FORWARD", "Use on future bills"],
];
const SALES_CREDIT_NOTE_ACTION_REASONS: [string, string][] = [
  ["NEW_CREDIT_NOTE", "A credit note is raised from a posted sales return, and returns are not posted yet."],
  ["REFUND", "Refunds need posted credit notes and the cash and bank books, which are not built yet."],
  ["ADJUST_OUTSTANDING", "Adjusting against what the customer owes needs posted credit notes and the customer ledger, which are not built yet."],
  ["CARRY_FORWARD", "Keeping the credit for future bills needs posted credit notes and counter billing, which are not built yet."],
  ["PRINT", "Printing needs posted credit notes and the print templates, which are not built yet."],
];
const salesCreditNoteFlag = () => {
  try {
    return sessionStorage.getItem("meno.mock.salescreditnotes") ?? "";
  } catch {
    return "";
  }
};
const SAMPLE_SALES_CREDIT_NOTES = Array.from({ length: 30 }, (_, k) => {
  const i = k + 1; // 1 = newest
  const day = new Date(Date.UTC(2026, 11, 5) - (i - 1) * 86_400_000).toISOString().slice(0, 10);
  const status = i % 10 === 0 ? "CANCELLED" : i % 10 === 5 ? "DRAFT" : "POSTED";
  const named = i % 3 !== 0;
  const settle = status === "DRAFT" ? null : SALES_CREDIT_NOTE_SETTLES[i % 3]!;
  return {
    id: `00000000-0000-4000-8000-0000000700${String(i).padStart(2, "0")}`,
    creditNoteNo: `CN/26-27/${4000 + (31 - i)}`,
    noteDate: day,
    branchId: "00000000-0000-4000-8000-0000000000b1",
    branchName: "Main shop",
    customerName: named ? (i % 3 === 1 ? "Sample Customer" : "Example Retailers") : null,
    partyId: named ? `00000000-0000-4000-8000-0000000200${i % 3}` : null,
    salesReturnId: i % 2 === 0 ? null : `00000000-0000-4000-8000-0000000300${String(i).padStart(2, "0")}`,
    salesReturnNo: i % 2 === 0 ? null : `SR/26-27/${3000 + (31 - i)}`,
    salesInvoiceId: i % 4 === 1 ? `00000000-0000-4000-8000-0000000100${String(i).padStart(2, "0")}` : null,
    salesInvoiceNo: i % 4 === 1 ? `INV/26-27/${2000 + (31 - i)}` : null,
    status,
    settleMode: settle ? settle[0] : null,
    settleLabel: settle ? settle[1] : null,
    net: (50 + i * 5).toFixed(4),
    postedAt: status === "DRAFT" ? null : `${day}T05:30:00Z`,
  };
});
const salesCreditNoteDetail = (n: (typeof SAMPLE_SALES_CREDIT_NOTES)[number]) => ({
  id: n.id,
  creditNoteNo: n.creditNoteNo,
  noteDate: n.noteDate,
  branchId: n.branchId,
  branchName: n.branchName,
  fyId: "00000000-0000-4000-8000-0000000000f1",
  partyId: n.partyId,
  customerName: n.customerName,
  customerGstin: null,
  salesReturn: n.salesReturnId ? { id: n.salesReturnId, returnNo: n.salesReturnNo, returnDate: n.noteDate } : null,
  invoice: n.salesInvoiceId ? { id: n.salesInvoiceId, docNo: n.salesInvoiceNo, docDate: n.noteDate } : null,
  settleMode: n.settleMode,
  settleLabel: n.settleLabel,
  notes: n.status === "DRAFT" ? "Customer will come back tomorrow." : null,
  status: n.status,
  taxableTotal: "20.0000",
  cgstTotal: "1.2000",
  sgstTotal: "1.2000",
  igstTotal: "0.0000",
  cessTotal: "0.0000",
  roundOff: "0.0000",
  net: n.net,
  postedAt: n.postedAt,
  cancelledAt: n.status === "CANCELLED" ? `${n.noteDate}T06:00:00Z` : null,
  cancelReason: n.status === "CANCELLED" ? "Entered by mistake." : null,
  createdAt: `${n.noteDate}T05:00:00Z`,
  version: 0,
});
const salesCreditNoteHandlers = [
  http.get(
    `${API}/sales-credit-notes/options`,
    withAuth(({ user }) => {
      if (salesCreditNoteFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.creditnote.view")) return denied();
      return HttpResponse.json({ statuses: ["DRAFT", "POSTED", "CANCELLED"], settleModes: SALES_CREDIT_NOTE_SETTLES.map(([code, label]) => ({ code, label })) });
    }),
  ),
  http.get(
    `${API}/sales-credit-notes`,
    withAuth(({ user, request }) => {
      if (salesCreditNoteFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.creditnote.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("RETURNS_CREDIT_NOTE_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = (p.get("status") ?? "").toUpperCase();
      if (status && !["DRAFT", "POSTED", "CANCELLED"].includes(status)) return invalid("RETURNS_CREDIT_NOTE_STATUS_INVALID", "Choose a status from the list.");
      const settle = p.get("settleMode");
      if (settle && !SALES_CREDIT_NOTE_SETTLES.some(([c]) => c === settle)) return invalid("RETURNS_CREDIT_NOTE_SETTLE_MODE_INVALID", "Choose a settlement from the list.");
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("RETURNS_CREDIT_NOTE_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.");
      const all = (salesCreditNoteFlag() === "many" ? SAMPLE_SALES_CREDIT_NOTES : [])
        .filter((n) => (!status || n.status === status) && (!settle || n.settleMode === settle) && (!q || `${n.creditNoteNo} ${n.customerName ?? ""} ${n.salesReturnNo ?? ""}`.toLowerCase().includes(q)) && (!from || n.noteDate >= from) && (!to || n.noteDate <= to))
        .sort((a, b) => b.noteDate.localeCompare(a.noteDate) || b.creditNoteNo.localeCompare(a.creditNoteNo));
      const net = all.filter((n) => n.status === "POSTED").reduce((sum, n) => sum + Number(n.net), 0);
      return HttpResponse.json({
        ...pageOf(all, p),
        summary: { noteCount: all.length, netTotal: net.toFixed(4), draftCount: all.filter((n) => n.status === "DRAFT").length },
        actions: SALES_CREDIT_NOTE_ACTION_REASONS.map(([key, reason]) => ({ key, available: false, reason })),
      });
    }),
  ),
  http.get(
    `${API}/sales-credit-notes/:id`,
    withAuth(({ user, params }) => {
      if (salesCreditNoteFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.creditnote.view")) return denied();
      const n = salesCreditNoteFlag() === "many" ? SAMPLE_SALES_CREDIT_NOTES.find((x) => x.id === params.id) : undefined;
      return n ? HttpResponse.json(salesCreditNoteDetail(n), { headers: { ETag: '"0"' } }) : problem(404, "RETURNS_CREDIT_NOTE_NOT_FOUND", "This credit note isn't there.");
    }),
  ),
];
// ---- purchase returns, the history (RET-03). Nothing can create a return yet (posting is the Purchase return page), so the
// list is empty unless an E2E / demo sets sessionStorage "meno.mock.purchasereturns" = "sample" (three returns, one with lines)
// or "error" (every call answers 500).
const RETURN_REASONS: [string, string][] = [["EXPIRED", "Expired"], ["BREAKAGE", "Breakage"], ["SHORT_DATED", "Short-dated"], ["WRONG_ITEM", "Wrong item"], ["RATE_DIFFERENCE", "Rate difference"]];
const returnFlag = () => {
  try {
    return sessionStorage.getItem("meno.mock.purchasereturns") ?? "";
  } catch {
    return "";
  }
};
type MockReturn = { id: string; branchId: string; branchName: string; docNo: string; docDate: string; supplierId: string; supplierName: string; supplierCode: string; invoiceId?: string; invoiceDocNo?: string; supplierInvoiceNo?: string; reason: string; status: "DRAFT" | "POSTED" | "CANCELLED"; notes?: string; cancelReason?: string; grandTotal: string; version: number; lines: { lineNo: number; itemId: string; itemCode: string; itemName: string; batchId: string; batchNo: string; expiryDate: string; qty: string; rate: string; taxable: string; gstRate: string; cgst: string; sgst: string; igst: string; lineTotal: string }[] };
const SAMPLE_RETURNS: MockReturn[] = [
  {
    id: "00000000-0000-4000-8000-000000000f01", branchId: "00000000-0000-4000-8000-0000000000b1", branchName: "Main shop", docNo: "PR/26-27/900002", docDate: "2026-12-03",
    supplierId: "00000000-0000-4000-8000-000000000a01", supplierName: "Sample Distributors", supplierCode: "SUP-001", invoiceId: "00000000-0000-4000-8000-000000000e03", invoiceDocNo: "PI/26-27/900001", supplierInvoiceNo: "SD-4471",
    reason: "EXPIRED", status: "POSTED", notes: "Expired lot, picked up by the supplier.", grandTotal: "1180.0000", version: 1,
    lines: [
      { lineNo: 1, itemId: "00000000-0000-4000-8000-000000000d01", itemCode: "MED-0001", itemName: "Amoxycillin 500 Capsule", batchId: "00000000-0000-4000-8000-000000000b01", batchNo: "AMX-2301", expiryDate: "2026-11-30", qty: "10.000", rate: "98.5000", taxable: "985.0000", gstRate: "12.0000", cgst: "59.1000", sgst: "59.1000", igst: "0.0000", lineTotal: "1103.2000" },
      { lineNo: 2, itemId: "00000000-0000-4000-8000-000000000d02", itemCode: "MED-0002", itemName: "Paracetamol 650 Tablet", batchId: "00000000-0000-4000-8000-000000000b02", batchNo: "PCM-0912", expiryDate: "2026-12-31", qty: "5.000", rate: "12.2500", taxable: "61.2500", gstRate: "12.0000", cgst: "3.6750", sgst: "3.6750", igst: "0.0000", lineTotal: "68.6000" },
    ],
  },
  {
    id: "00000000-0000-4000-8000-000000000f02", branchId: "00000000-0000-4000-8000-0000000000b1", branchName: "Main shop", docNo: "PR/26-27/900001", docDate: "2026-11-28",
    supplierId: "00000000-0000-4000-8000-000000000a02", supplierName: "Example Pharma Traders", supplierCode: "SUP-002", reason: "BREAKAGE", status: "DRAFT", grandTotal: "0.0000", version: 0, lines: [],
  },
  {
    id: "00000000-0000-4000-8000-000000000f03", branchId: "00000000-0000-4000-8000-0000000000b1", branchName: "Main shop", docNo: "PR/26-27/900000", docDate: "2026-11-12",
    supplierId: "00000000-0000-4000-8000-000000000a01", supplierName: "Sample Distributors", supplierCode: "SUP-001", reason: "WRONG_ITEM", status: "CANCELLED", cancelReason: "Raised against the wrong supplier.", grandTotal: "0.0000", version: 1, lines: [],
  },
];
const returnSummary = (r: MockReturn) => ({ id: r.id, branchId: r.branchId, branchName: r.branchName, docNo: r.docNo, docDate: r.docDate, supplierId: r.supplierId, supplierName: r.supplierName, invoiceDocNo: r.invoiceDocNo, reason: r.reason, reasonLabel: RETURN_REASONS.find(([c]) => c === r.reason)?.[1] ?? r.reason, status: r.status, lineCount: r.lines.length, grandTotal: r.grandTotal, version: r.version });
const RETURN_STORE_KEY = "meno.mock-purchase-returns.v1";
type SavedReturns = Record<string, { returns: MockReturn[]; keys: Record<string, string> }>;
const savedReturns = (): SavedReturns => {
  try {
    return JSON.parse(sessionStorage.getItem(RETURN_STORE_KEY) ?? "{}") as SavedReturns;
  } catch {
    return {};
  }
};
const returnsOf = (t: MockTenant) => [...(savedReturns()[t.id]?.returns ?? []), ...(returnFlag() === "sample" ? SAMPLE_RETURNS : [])];
const returnDetail = (r: MockReturn) => {
  const posted = r.status === "POSTED";
  return {
    ...returnSummary(r),
    fyId: "00000000-0000-4000-8000-0000000000f1",
    supplier: { id: r.supplierId, code: r.supplierCode, name: r.supplierName },
    invoice: r.invoiceId ? { id: r.invoiceId, docNo: r.invoiceDocNo, supplierInvoiceNo: r.supplierInvoiceNo } : undefined,
    notes: r.notes,
    taxableTotal: posted ? "1046.2500" : r.grandTotal,
    cgstTotal: posted ? "62.7750" : "0.0000",
    sgstTotal: posted ? "62.7750" : "0.0000",
    igstTotal: "0.0000",
    cessTotal: "0.0000",
    roundOff: "0.0000",
    postedAt: posted ? "2026-12-03T10:00:00.000Z" : undefined,
    cancelledAt: r.status === "CANCELLED" ? new Date().toISOString() : undefined,
    cancelReason: r.cancelReason,
    createdAt: "2026-11-12T09:00:00.000Z",
    lines: r.lines,
  };
};
const returnReply = (r: MockReturn, status = 200) => HttpResponse.json(returnDetail(r), { status, headers: { ETag: `"${r.version}"` } });
const returnProblem = (status: number, code: string, detail: string, field?: string) => problem(status, code, detail, field ? { field } : undefined);
// ---- supplier debit notes (RET-03). Nothing can raise one yet, so the list is empty unless an E2E / demo sets
// sessionStorage "meno.mock.debitnotes" = "sample" (two notes) or "error".
const debitNoteFlag = () => {
  try {
    return sessionStorage.getItem("meno.mock.debitnotes") ?? "";
  } catch {
    return "";
  }
};
const SAMPLE_DEBIT_NOTES = [
  {
    id: "00000000-0000-4000-8000-000000000dc1", branchId: "00000000-0000-4000-8000-0000000000b1", branchName: "Main shop", docNo: "DN/26-27/900002", docDate: "2026-12-04",
    supplier: { id: "00000000-0000-4000-8000-000000000a01", code: "SUP-001", name: "Sample Distributors" }, purchaseReturn: { id: "00000000-0000-4000-8000-000000000f01", docNo: "PR/26-27/900002", reasonLabel: "Expired" },
    status: "POSTED", taxableTotal: "1046.2500", cgstTotal: "62.7750", sgstTotal: "62.7750", igstTotal: "0.0000", cessTotal: "0.0000", roundOff: "0.2000", grandTotal: "1172.0000", postedAt: "2026-12-04T10:00:00.000Z", createdAt: "2026-12-04T09:00:00.000Z", version: 1,
  },
  {
    id: "00000000-0000-4000-8000-000000000dc2", branchId: "00000000-0000-4000-8000-0000000000b1", branchName: "Main shop", docNo: "DN/26-27/900001", docDate: "2026-11-20",
    supplier: { id: "00000000-0000-4000-8000-000000000a02", code: "SUP-002", name: "Example Pharma Traders" }, purchaseReturn: undefined,
    status: "DRAFT", taxableTotal: "0.0000", cgstTotal: "0.0000", sgstTotal: "0.0000", igstTotal: "0.0000", cessTotal: "0.0000", roundOff: "0.0000", grandTotal: "0.0000", createdAt: "2026-11-20T09:00:00.000Z", version: 0,
  },
];
/** The 500 / 403 answer shared by the three debit note mocks, or null when the call may go on. */
const debitNoteRefusal = (user: Parameters<typeof permissionsOf>[0]) =>
  debitNoteFlag() === "error" ? problem(500, "HTTP_500", "Server error.") : permissionsOf(user).includes("returns.debitnote.view") ? null : denied();
const debitNoteHandlers = [
  http.get(`${API}/purchase-debit-notes/options`, withAuth(({ user }) => debitNoteRefusal(user) ?? HttpResponse.json({ statuses: ["DRAFT", "POSTED", "CANCELLED"] }))),
  http.get(
    `${API}/purchase-debit-notes`,
    withAuth(({ user, request }) => {
      const refused = debitNoteRefusal(user);
      if (refused) return refused;
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      const status = p.get("status");
      const from = p.get("from");
      const to = p.get("to");
      const all = (debitNoteFlag() === "sample" ? SAMPLE_DEBIT_NOTES : [])
        .filter((n) => (!status || n.status === status) && (!q || `${n.docNo} ${n.supplier.name}`.toLowerCase().includes(q)) && (!from || n.docDate >= from) && (!to || n.docDate <= to))
        .map((n) => ({ id: n.id, branchName: n.branchName, docNo: n.docNo, docDate: n.docDate, supplierId: n.supplier.id, supplierName: n.supplier.name, returnDocNo: n.purchaseReturn?.docNo, status: n.status, grandTotal: n.grandTotal }));
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.get(
    `${API}/purchase-debit-notes/:id`,
    withAuth(({ user, params }) => {
      const refused = debitNoteRefusal(user);
      if (refused) return refused;
      const n = (debitNoteFlag() === "sample" ? SAMPLE_DEBIT_NOTES : []).find((x) => x.id === params.id);
      return n ? HttpResponse.json(n, { headers: { ETag: `"${n.version}"` } }) : problem(404, "RETURNS_DEBIT_NOTE_NOT_FOUND", "This debit note isn't there.");
    }),
  ),
];
const purchaseReturnHandlers = [
  http.get(
    `${API}/purchase-returns/options`,
    withAuth(({ user, tenant }) => {
      if (returnFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.purchase.view")) return denied();
      return HttpResponse.json({ reasons: RETURN_REASONS.map(([code, label]) => ({ code, label })), statuses: ["DRAFT", "POSTED", "CANCELLED"], branches: [{ id: MOCK_BRANCH_MAIN, name: "Main shop", code: "HO", headOffice: true }], maxLines: 200, notesMaxLength: 500, cancelReasonMaxLength: 200 });
    }),
  ),
  http.get(
    `${API}/purchase-returns`,
    withAuth(({ user, tenant, request }) => {
      if (returnFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.purchase.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("RETURNS_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = p.get("status");
      if (status && !["DRAFT", "POSTED", "CANCELLED"].includes(status)) return invalid("RETURNS_STATUS_INVALID", "Choose a status from the list.");
      const reason = p.get("reason");
      if (reason && !RETURN_REASONS.some(([c]) => c === reason)) return invalid("RETURNS_REASON_INVALID", "Choose a reason from the list.");
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("RETURNS_DATE_RANGE_INVALID", "The From date must be on or before the To date.");
      const all = returnsOf(tenant)
        .filter((r) => (!status || r.status === status) && (!reason || r.reason === reason) && (!p.get("supplierId") || r.supplierId === p.get("supplierId")) && (!p.get("branchId") || r.branchId === p.get("branchId")) && (!q || `${r.docNo} ${r.supplierName}`.toLowerCase().includes(q)) && (!from || r.docDate >= from) && (!to || r.docDate <= to))
        .sort((a, b) => b.docDate.localeCompare(a.docDate) || b.docNo.localeCompare(a.docNo))
        .map(returnSummary);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.get(
    `${API}/purchase-returns/:id`,
    withAuth(({ user, tenant, params }) => {
      if (returnFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.purchase.view")) return denied();
      const r = returnsOf(tenant).find((x) => x.id === params.id);
      return r ? returnReply(r) : problem(404, "RETURNS_PURCHASE_RETURN_NOT_FOUND", "This return isn't there.");
    }),
  ),
  http.post(
    `${API}/purchase-returns`,
    withAuth(async ({ user, tenant, request }) => {
      if (!permissionsOf(user).includes("returns.purchase.manage")) return denied();
      const b = (await request.json()) as { supplierId?: string; reason?: string; notes?: string; lines?: { batchId?: string; qty?: string; rate?: string }[] };
      const mine = savedReturns()[tenant.id] ?? { returns: [], keys: {} };
      const key = request.headers.get("Idempotency-Key");
      const earlier = key ? mine.returns.find((r) => r.id === mine.keys[key]) : undefined;
      if (earlier) return returnReply(earlier);
      const supplier = MOCK_SUPPLIERS.find((m) => m.id === b.supplierId);
      if (!supplier) return returnProblem(404, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
      if (!supplier.active) return returnProblem(422, "RETURNS_SUPPLIER_INACTIVE", `${supplier.name} is not active, so you can't return goods to them.`);
      if (!RETURN_REASONS.some(([c]) => c === b.reason)) return returnProblem(400, "RETURNS_REASON_INVALID", "Choose a reason from the list.", "reason");
      if (!b.lines?.length) return returnProblem(400, "RETURNS_LINES_REQUIRED", "Add at least one batch to the return.", "lines");
      const batches = stockItems().flatMap((i) => i.batches.map((x) => ({ i, x })));
      const lines = [];
      let total = d(0);
      for (const [n, l] of b.lines.entries()) {
        const found = batches.find((y) => y.x.id === l.batchId);
        if (!found) return returnProblem(404, "RETURNS_BATCH_NOT_FOUND", "This batch doesn't exist.", `lines[${n}].batchId`);
        if (d(l.qty || "0").gt(found.x.qty.toFixed(4))) return returnProblem(422, "RETURNS_QTY_EXCEEDS_STOCK", `Batch ${found.x.batchNo} has only ${found.x.qty} in stock.`, `lines[${n}].qty`);
        const amount = d(l.qty || "0").times(l.rate || "0");
        total = total.plus(amount);
        lines.push({ lineNo: n + 1, itemId: found.i.id, itemCode: found.i.code, itemName: found.i.name, batchId: found.x.id, batchNo: found.x.batchNo, expiryDate: stockDay(found.x.expiryInDays), qty: fixed(d(l.qty || "0"), 3), rate: fixed(d(l.rate || "0"), 4), taxable: fixed(amount, 4), gstRate: "0.0000", cgst: "0.0000", sgst: "0.0000", igst: "0.0000", lineTotal: fixed(amount, 4) });
      }
      const saved: MockReturn = {
        id: newId(), branchId: MOCK_BRANCH_MAIN, branchName: "Main shop", docNo: `PR/26-27/${String(mine.returns.length + 1).padStart(6, "0")}`, docDate: today(),
        supplierId: supplier.id, supplierName: supplier.name, supplierCode: supplier.code ?? "", reason: b.reason ?? "", notes: b.notes, status: "DRAFT", grandTotal: fixed(total, 4), version: 0, lines,
      };
      sessionStorage.setItem(RETURN_STORE_KEY, JSON.stringify({ ...savedReturns(), [tenant.id]: { returns: [...mine.returns, saved], keys: key ? { ...mine.keys, [key]: saved.id } : mine.keys } }));
      return returnReply(saved, 201);
    }),
  ),
  http.post(
    `${API}/purchase-returns/:id/cancel`,
    withAuth(async ({ user, tenant, params, request }) => {
      if (!permissionsOf(user).includes("returns.purchase.manage")) return denied();
      const mine = savedReturns()[tenant.id] ?? { returns: [], keys: {} };
      const r = mine.returns.find((x) => x.id === params.id);
      if (!r) return problem(404, "RETURNS_PURCHASE_RETURN_NOT_FOUND", "This return isn't there.");
      if (r.status !== "DRAFT") return returnProblem(409, "RETURNS_NOT_CANCELLABLE", "Only a draft return can be cancelled.");
      const { reason } = (await request.json()) as { reason?: string };
      const next: MockReturn = { ...r, status: "CANCELLED", cancelReason: reason, version: r.version + 1 };
      sessionStorage.setItem(RETURN_STORE_KEY, JSON.stringify({ ...savedReturns(), [tenant.id]: { ...mine, returns: mine.returns.map((x) => (x.id === r.id ? next : x)) } }));
      return returnReply(next);
    }),
  ),
];
// ---- purchase orders (PUR-01): kept in sessionStorage per tenant so a reload keeps them. E2E only: sessionStorage
// "meno.mock.purchaseorders" (comma separated) = "error" (every call answers 500), "noseries" (create answers 409, no Purchase
// order series), "branches" (the person works at two branches), "conflict" (the next issue / cancel answers 409, stale).
type MockOrderLine = { lineNo: number; itemId: string; itemCode?: string; itemName: string; qty: string; rate: string; amount: string };
type MockOrder = { id: string; branchId: string; branchName: string; docNo: string; docDate: string; supplierId: string; supplierName: string; supplierCode?: string; expectedDate?: string; status: "DRAFT" | "ISSUED" | "CANCELLED"; notes?: string; lines: MockOrderLine[]; subtotal: string; issuedAt?: string; cancelledAt?: string; cancelReason?: string; version: number; createdAt: string };
type OrderStore = { orders: MockOrder[]; counter: number; keys: Record<string, string> };
const ORDER_KEY = "meno.mock-purchase-orders.v1";
const ORDER_MAX_LINES = 200;
const ORDER_NOTES_MAX = 500;
const ORDER_REASON_MAX = 200;
const ORDER_QTY = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
const ORDER_RATE = /^(0|[1-9][0-9]{0,5})(\.[0-9]{1,4})?$/;
const orderFlag = (name: string) => {
  try {
    return (sessionStorage.getItem("meno.mock.purchaseorders") ?? "").split(",").includes(name);
  } catch {
    return false;
  }
};
const orderStores = (): Record<string, OrderStore> => {
  try {
    return JSON.parse(sessionStorage.getItem(ORDER_KEY) ?? "{}") as Record<string, OrderStore>;
  } catch {
    return {};
  }
};
const orderStore = (t: MockTenant) => orderStores()[t.id] ?? { orders: [], counter: 0, keys: {} };
const saveOrderStore = (t: MockTenant, store: OrderStore) => sessionStorage.setItem(ORDER_KEY, JSON.stringify({ ...orderStores(), [t.id]: store }));
const orderBranches = (t: MockTenant) => {
  const own = teamBranches(t);
  const base = own.length ? own : [{ id: "00000000-0000-4000-8000-0000000000b1", name: "Main shop", code: "HO", headOffice: true }];
  return orderFlag("branches") && base.length < 2 ? [...base, { id: "00000000-0000-4000-8000-0000000000b2", name: "City branch", code: "CB", headOffice: false }] : base;
};
const orderYear = (iso: string) => {
  const y = Number(iso.slice(0, 4));
  const start = Number(iso.slice(5, 7)) >= FY_START_MONTH ? y : y - 1;
  return `${String(start).slice(-2)}-${String(start + 1).slice(-2)}`;
};
// A stable sample order for layout and demos: answered by GET /purchase-orders/{id} (and issue / cancel) without being in the
// list, so the empty list and the numbering the other tests expect are unchanged. It joins the store once someone changes it.
const SAMPLE_ORDER_ID = "00000000-0000-4000-8000-000000000c01";
const sampleOrder = (): MockOrder => ({
  id: SAMPLE_ORDER_ID,
  branchId: "00000000-0000-4000-8000-0000000000b1",
  branchName: "Main shop",
  docNo: "HO/26-27/900001",
  docDate: "2026-11-20",
  supplierId: "00000000-0000-4000-8000-000000000a01",
  supplierName: "Sample Distributors",
  supplierCode: "SUP-001",
  expectedDate: "2026-11-27",
  status: "DRAFT",
  notes: "Sample order for the layout check.",
  lines: [
    { lineNo: 1, itemId: "00000000-0000-4000-8000-000000000d01", itemCode: "MED-0001", itemName: "Amoxycillin 500 Capsule", qty: "10.000", rate: "98.5000", amount: "985.0000" },
    { lineNo: 2, itemId: "00000000-0000-4000-8000-000000000d02", itemCode: "MED-0002", itemName: "Paracetamol 650 Tablet", qty: "20.000", rate: "12.2500", amount: "245.0000" },
  ],
  subtotal: "1230.0000",
  version: 0,
  createdAt: "2026-11-20T09:30:00.000Z",
});
const findOrder = (store: OrderStore, id: string | readonly string[] | undefined) => store.orders.find((x) => x.id === id) ?? (id === SAMPLE_ORDER_ID ? sampleOrder() : undefined);
const upsertOrder = (store: OrderStore, next: MockOrder): OrderStore => ({ ...store, orders: store.orders.some((x) => x.id === next.id) ? store.orders.map((x) => (x.id === next.id ? next : x)) : [...store.orders, next] });
const orderSummary = (o: MockOrder) => ({ id: o.id, branchId: o.branchId, branchName: o.branchName, docNo: o.docNo, docDate: o.docDate, supplierId: o.supplierId, supplierName: o.supplierName, expectedDate: o.expectedDate, status: o.status, lineCount: o.lines.length, subtotal: o.subtotal, version: o.version });
const orderDetail = (o: MockOrder) => ({
  ...orderSummary(o),
  supplier: { id: o.supplierId, code: o.supplierCode, name: o.supplierName },
  lines: o.lines,
  notes: o.notes,
  issuedAt: o.issuedAt,
  cancelledAt: o.cancelledAt,
  cancelReason: o.cancelReason,
  createdAt: o.createdAt,
});
const orderReply = (o: MockOrder, status = 200) => HttpResponse.json(orderDetail(o), { status, headers: { ETag: `"${o.version}"` } });
const orderVersion = (request: Request) => {
  const h = request.headers.get("If-Match");
  return h === null ? null : Number(h.replace(/^W\//, "").replace(/"/g, ""));
};
const purchaseOrderHandlers = [
  http.get(
    `${API}/purchase-orders/options`,
    withAuth(({ user, tenant }) => {
      if (orderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("purchase.order.manage")) return denied();
      return HttpResponse.json({ branches: orderBranches(tenant), maxLines: ORDER_MAX_LINES, notesMaxLength: ORDER_NOTES_MAX, reasonMaxLength: ORDER_REASON_MAX, statuses: ["DRAFT", "ISSUED", "CANCELLED"] });
    }),
  ),
  http.get(
    `${API}/purchase-orders`,
    withAuth(({ user, tenant, request }) => {
      if (orderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("purchase.order.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("PURCHASE_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = p.get("status");
      if (status && !["DRAFT", "ISSUED", "CANCELLED"].includes(status)) return invalid("PURCHASE_ORDER_STATUS_INVALID", "Choose Draft, Issued or Cancelled.");
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("PURCHASE_ORDER_DATE_RANGE_INVALID", "The From date must be on or before the To date.");
      const all = orderStore(tenant)
        .orders.filter((o) => (!status || o.status === status) && (!p.get("supplierId") || o.supplierId === p.get("supplierId")) && (!p.get("branchId") || o.branchId === p.get("branchId")) && (!q || `${o.docNo} ${o.supplierName}`.toLowerCase().includes(q)) && (!from || o.docDate >= from) && (!to || o.docDate <= to))
        .sort((a, b) => b.docDate.localeCompare(a.docDate) || b.docNo.localeCompare(a.docNo))
        .map(orderSummary);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.get(
    `${API}/purchase-orders/pending-lines`,
    withAuth(({ user, tenant, request }) => {
      if (orderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("purchase.order.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("PURCHASE_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const ids = p.getAll("orderId").flatMap((v) => v.split(",")).filter(Boolean);
      const all = pendingOrderLines(tenant, orderStore(tenant).orders).filter(
        (l) => (!p.get("supplierId") || l.supplierId === p.get("supplierId")) && (!p.get("branchId") || l.branchId === p.get("branchId")) && (ids.length === 0 || ids.includes(l.orderId)) && (!q || `${l.orderNo} ${l.itemName} ${l.itemCode ?? ""}`.toLowerCase().includes(q)),
      );
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.get(
    `${API}/purchase-orders/:id`,
    withAuth(({ user, tenant, params }) => {
      if (orderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("purchase.order.view")) return denied();
      const o = findOrder(orderStore(tenant), params.id);
      return o ? orderReply(o) : problem(404, "PURCHASE_ORDER_NOT_FOUND", "This purchase order doesn't exist.");
    }),
  ),
  http.post(
    `${API}/purchase-orders`,
    withAuth(async ({ user, tenant, request }) => {
      if (orderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("purchase.order.manage")) return denied();
      const store = orderStore(tenant);
      const key = request.headers.get("Idempotency-Key");
      const replay = key ? store.orders.find((o) => o.id === store.keys[key]) : undefined;
      if (replay) return orderReply(replay, 200);
      const b = (await request.json()) as { supplierId?: string; branchId?: string; expectedDate?: string; notes?: string; lines?: { itemId?: string; qty?: string; rate?: string }[] };
      const lines = b.lines ?? [];
      if (lines.length === 0) return problem(400, "PURCHASE_ORDER_LINES_REQUIRED", "Add at least one medicine to the order.", { field: "lines" });
      if (lines.length > ORDER_MAX_LINES) return problem(400, "PURCHASE_ORDER_TOO_MANY_LINES", `An order can have at most ${ORDER_MAX_LINES} medicines. Split it into two orders.`, { field: "lines" });
      const seen = new Set<string>();
      for (const [i, l] of lines.entries()) {
        if (!ORDER_QTY.test(l.qty ?? "") || !/[1-9]/.test(l.qty ?? "")) return problem(400, "PURCHASE_ORDER_QTY_INVALID", "Enter a quantity above 0 and below 100000, with up to 3 decimals.", { field: `lines[${i}].qty` });
        if (!ORDER_RATE.test(l.rate ?? "")) return problem(400, "PURCHASE_ORDER_RATE_INVALID", "Enter a rate of 0 or more and below 1000000, with up to 4 decimals.", { field: `lines[${i}].rate` });
        if (!l.itemId || seen.has(l.itemId)) return problem(422, "PURCHASE_ORDER_DUPLICATE_ITEM", "This medicine is already on the order. Change its quantity instead.", { field: `lines[${i}].itemId` });
        seen.add(l.itemId);
      }
      const branches = orderBranches(tenant);
      const branch = b.branchId ? branches.find((x) => x.id === b.branchId) : branches.length === 1 ? branches[0] : undefined;
      if (b.branchId && !branch) return problem(400, "PURCHASE_ORDER_BRANCH_INVALID", "Choose one of the branches you work at.", { field: "branchId" });
      if (!branch) return problem(400, "PURCHASE_ORDER_BRANCH_REQUIRED", "Choose the branch this order is for.", { field: "branchId" });
      const docDate = today();
      if (b.expectedDate && b.expectedDate < docDate) return problem(400, "PURCHASE_ORDER_EXPECTED_DATE_INVALID", "The expected date can't be before the order date.", { field: "expectedDate" });
      if ((b.notes ?? "").length > ORDER_NOTES_MAX) return problem(400, "COMMON_VALIDATION_FAILED", "Check the notes.", { errors: [{ field: "notes", code: "Size", message: `Notes can be at most ${ORDER_NOTES_MAX} characters.` }] });
      const supplier = MOCK_SUPPLIERS.find((m) => m.id === b.supplierId);
      if (!supplier) return problem(404, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
      if (!supplier.active) return problem(422, "PURCHASE_ORDER_SUPPLIER_INACTIVE", `${supplier.name} is not active, so you can't order from them.`);
      const built: MockOrderLine[] = [];
      for (const [i, l] of lines.entries()) {
        const item = mockItems().find((x) => x.id === l.itemId);
        const field = `lines[${i}].itemId`;
        if (!item) return problem(404, "PURCHASE_ORDER_ITEM_NOT_FOUND", "This medicine doesn't exist.", { field });
        if (!item.active) return problem(422, "PURCHASE_ORDER_ITEM_INACTIVE", `${item.name} is not active, so it can't be ordered.`, { field });
        if (item.discontinuedAt) return problem(422, "CATALOG_ITEM_DISCONTINUED", `${item.name} is discontinued, so it can't be ordered.`, { field });
        built.push({ lineNo: i + 1, itemId: item.id, itemCode: item.code, itemName: item.name, qty: fixed(d(l.qty ?? "0"), 3), rate: fixed(d(l.rate ?? "0"), 4), amount: fixed(d(l.qty ?? "0").times(d(l.rate ?? "0")), 4) });
      }
      if (orderFlag("noseries")) return problem(409, "TENANCY_NUMBER_SERIES_MISSING", "There is no Purchase order series for this branch and financial year.");
      const counter = store.counter + 1;
      const order: MockOrder = {
        id: newId(),
        branchId: branch.id,
        branchName: branch.name,
        docNo: `${branch.code}/${orderYear(docDate)}/${String(counter).padStart(6, "0")}`,
        docDate,
        supplierId: supplier.id,
        supplierName: supplier.name,
        supplierCode: supplier.code,
        expectedDate: b.expectedDate || undefined,
        status: "DRAFT",
        notes: (b.notes ?? "").trim() || undefined,
        lines: built,
        subtotal: fixed(built.reduce((sum, l) => sum.plus(l.amount), d(0)), 4),
        version: 0,
        createdAt: new Date().toISOString(),
      };
      saveOrderStore(tenant, { orders: [...store.orders, order], counter, keys: key ? { ...store.keys, [key]: order.id } : store.keys });
      return orderReply(order, 201);
    }),
  ),
  http.post(
    `${API}/purchase-orders/:id/issue`,
    withAuth(({ user, tenant, request, params }) => {
      if (orderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("purchase.order.manage")) return denied();
      const store = orderStore(tenant);
      const o = findOrder(store, params.id);
      if (!o) return problem(404, "PURCHASE_ORDER_NOT_FOUND", "This purchase order doesn't exist.");
      const v = orderVersion(request);
      if (v === null) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (orderFlag("conflict") || v !== o.version) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      if (o.status !== "DRAFT") return problem(409, "PURCHASE_ORDER_NOT_DRAFT", `Only a draft order can be issued. This one is ${o.status.toLowerCase()}.`);
      const next: MockOrder = { ...o, status: "ISSUED", issuedAt: new Date().toISOString(), version: o.version + 1 };
      saveOrderStore(tenant, upsertOrder(store, next));
      return orderReply(next);
    }),
  ),
  http.post(
    `${API}/purchase-orders/:id/cancel`,
    withAuth(async ({ user, tenant, request, params }) => {
      if (orderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("purchase.order.manage")) return denied();
      const store = orderStore(tenant);
      const o = findOrder(store, params.id);
      if (!o) return problem(404, "PURCHASE_ORDER_NOT_FOUND", "This purchase order doesn't exist.");
      const v = orderVersion(request);
      if (v === null) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (orderFlag("conflict") || v !== o.version) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      if (o.status === "CANCELLED") return problem(409, "PURCHASE_ORDER_NOT_CANCELLABLE", "This order is already cancelled.");
      const reason = String(((await request.json()) as { reason?: string }).reason ?? "").trim();
      if (!reason || reason.length > ORDER_REASON_MAX) return problem(400, "PURCHASE_ORDER_REASON_INVALID", `Say why you are cancelling, in up to ${ORDER_REASON_MAX} characters.`, { field: "reason" });
      const next: MockOrder = { ...o, status: "CANCELLED", cancelledAt: new Date().toISOString(), cancelReason: reason, version: o.version + 1 };
      saveOrderStore(tenant, upsertOrder(store, next));
      return orderReply(next);
    }),
  ),
];
// ---- sales orders (WHS-01): kept in sessionStorage per tenant so a reload keeps them. E2E only: sessionStorage
// "meno.mock.salesorders" (comma separated) = "error" (every call answers 500), "noseries" (create answers 409, no Sales order
// series), "branches" (the person works at two branches), "conflict" (the next confirm / cancel answers 409, stale),
// "overlimit" (the next confirm answers 422, over the credit limit).
type MockSalesLine = { lineNo: number; itemId: string; itemCode?: string; itemName: string; qty: string; freeQty: string; rate: string; discountPct: string; amount: string };
type MockSalesOrder = { id: string; branchId: string; branchName: string; docNo: string; docDate: string; customerId: string; customerName: string; customerCode?: string; source: string; expectedDate?: string; status: "DRAFT" | "CONFIRMED" | "CANCELLED"; notes?: string; lines: MockSalesLine[]; subtotal: string; confirmedAt?: string; creditExposure?: string; cancelledAt?: string; cancelReason?: string; version: number; createdAt: string };
type SalesOrderStore = { orders: MockSalesOrder[]; counter: number; keys: Record<string, string> };
const SALES_ORDER_KEY = "meno.mock-sales-orders.v1";
const SALES_ORDER_SOURCES = [
  { code: "PHONE", label: "Phone" },
  { code: "WHATSAPP", label: "WhatsApp" },
  { code: "VISIT", label: "Visit" },
  { code: "OTHER", label: "Other" },
];
const SO_PATTERN_QTY = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
const SO_PATTERN_RATE = /^(0|[1-9][0-9]{0,5})(\.[0-9]{1,4})?$/;
const SO_PATTERN_DISCOUNT = /^(100(\.0{1,2})?|(0|[1-9][0-9]?)(\.[0-9]{1,2})?)$/;
// The mock retailer "Example Medicals" has a 10 % discount cap and a 1,000 credit limit, so the cap and the credit check can be tried.
const SO_TERMS: Record<string, { creditLimit: string | null; maxDiscountPct: string | null; discountPct: string | null }> = {
  "00000000-0000-4000-8000-000000000b03": { creditLimit: "1000.0000", maxDiscountPct: "10.00", discountPct: "5.00" },
};
const salesOrderFlag = (name: string) => {
  try {
    return (sessionStorage.getItem("meno.mock.salesorders") ?? "").split(",").includes(name);
  } catch {
    return false;
  }
};
const salesOrderStores = (): Record<string, SalesOrderStore> => {
  try {
    return JSON.parse(sessionStorage.getItem(SALES_ORDER_KEY) ?? "{}") as Record<string, SalesOrderStore>;
  } catch {
    return {};
  }
};
const salesOrderStore = (t: MockTenant) => salesOrderStores()[t.id] ?? { orders: [], counter: 0, keys: {} };
const saveSalesOrderStore = (t: MockTenant, store: SalesOrderStore) => sessionStorage.setItem(SALES_ORDER_KEY, JSON.stringify({ ...salesOrderStores(), [t.id]: store }));
const findSalesOrder = (store: SalesOrderStore, id: string | readonly string[] | undefined) => store.orders.find((x) => x.id === id);
const upsertSalesOrder = (store: SalesOrderStore, next: MockSalesOrder): SalesOrderStore => ({ ...store, orders: store.orders.map((x) => (x.id === next.id ? next : x)) });
const salesOrderSummary = (o: MockSalesOrder) => ({ id: o.id, branchId: o.branchId, branchName: o.branchName, docNo: o.docNo, docDate: o.docDate, customerId: o.customerId, customerName: o.customerName, source: o.source, expectedDate: o.expectedDate, status: o.status, lineCount: o.lines.length, subtotal: o.subtotal, version: o.version });
const salesOrderDetail = (o: MockSalesOrder) => ({
  ...salesOrderSummary(o),
  customer: { id: o.customerId, code: o.customerCode, name: o.customerName },
  fyId: "00000000-0000-4000-8000-0000000000f1",
  lines: o.lines,
  notes: o.notes,
  confirmedAt: o.confirmedAt,
  creditExposure: o.creditExposure,
  creditOverrideUsed: o.creditExposure ? false : undefined,
  cancelledAt: o.cancelledAt,
  cancelReason: o.cancelReason,
  createdAt: o.createdAt,
});
const salesOrderReply = (o: MockSalesOrder, status = 200) => HttpResponse.json(salesOrderDetail(o), { status, headers: { ETag: `"${o.version}"` } });
const salesOrderVersion = (request: Request) => {
  const h = request.headers.get("If-Match");
  return h === null ? null : Number(h.replace(/^W\//, "").replace(/"/g, ""));
};
const SALES_ORDER_STATUSES = ["DRAFT", "CONFIRMED", "CANCELLED"];
const salesOrderHandlers = [
  http.get(
    `${API}/sales-orders/options`,
    withAuth(({ user, tenant }) => {
      if (salesOrderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.order.manage")) return denied();
      return HttpResponse.json({ branches: orderBranches(tenant), maxLines: ORDER_MAX_LINES, notesMaxLength: ORDER_NOTES_MAX, reasonMaxLength: ORDER_REASON_MAX, statuses: SALES_ORDER_STATUSES, sources: SALES_ORDER_SOURCES });
    }),
  ),
  http.get(
    `${API}/sales-orders/sources`,
    withAuth(({ user }) => (permissionsOf(user).includes("sales.order.view") ? HttpResponse.json(SALES_ORDER_SOURCES.map((s) => ({ ...s, incoming: s.code === "PHONE" || s.code === "WHATSAPP" }))) : denied())),
  ),
  http.get(
    `${API}/sales-orders/customer-terms/:customerId/rate`,
    withAuth(({ user }) => (permissionsOf(user).includes("sales.order.manage") ? HttpResponse.json({}) : denied())),
  ),
  http.get(
    `${API}/sales-orders/customer-terms/:customerId`,
    withAuth(({ user, tenant, params }) => {
      if (salesOrderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.order.manage")) return denied();
      const c = MOCK_CUSTOMERS.find((m) => m.id === params.customerId);
      if (!c) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
      const terms = SO_TERMS[c.id] ?? { creditLimit: null, maxDiscountPct: null, discountPct: null };
      const open = salesOrderStore(tenant)
        .orders.filter((o) => o.customerId === c.id && o.status === "CONFIRMED")
        .reduce((sum, o) => sum.plus(o.subtotal), d(0));
      const available = terms.creditLimit ? fixed(d(terms.creditLimit).minus(open), 4) : undefined;
      return HttpResponse.json({ customerId: c.id, name: c.name, creditLimit: terms.creditLimit ?? undefined, outstanding: "0.0000", openOrders: fixed(open, 4), available, discountPct: terms.discountPct ?? undefined, maxDiscountPct: terms.maxDiscountPct ?? undefined });
    }),
  ),
  http.get(
    `${API}/sales-orders`,
    withAuth(({ user, tenant, request }) => {
      if (salesOrderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.order.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("SALES_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = p.get("status");
      if (status && !SALES_ORDER_STATUSES.includes(status)) return invalid("SALES_ORDER_STATUS_INVALID", "Choose Draft, Confirmed or Cancelled.");
      const source = p.get("source");
      if (source && !SALES_ORDER_SOURCES.some((s) => s.code === source)) return invalid("SALES_ORDER_SOURCE_INVALID", "Choose how the order came in.");
      const wanted = source ? [source] : p.get("incoming") === "true" ? ["PHONE", "WHATSAPP"] : null;
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("SALES_ORDER_DATE_RANGE_INVALID", "The From date must be on or before the To date.");
      const all = salesOrderStore(tenant)
        .orders.filter((o) => (!status || o.status === status) && (!wanted || wanted.includes(o.source)) && (!p.get("customerId") || o.customerId === p.get("customerId")) && (!p.get("branchId") || o.branchId === p.get("branchId")) && (!q || `${o.docNo} ${o.customerName}`.toLowerCase().includes(q)) && (!from || o.docDate >= from) && (!to || o.docDate <= to))
        .sort((a, b) => b.docDate.localeCompare(a.docDate) || b.docNo.localeCompare(a.docNo))
        .map(salesOrderSummary);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.get(
    `${API}/sales-orders/:id`,
    withAuth(({ user, tenant, params }) => {
      if (salesOrderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.order.view")) return denied();
      const o = findSalesOrder(salesOrderStore(tenant), params.id);
      return o ? salesOrderReply(o) : problem(404, "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist.");
    }),
  ),
  http.post(
    `${API}/sales-orders`,
    withAuth(async ({ user, tenant, request }) => {
      if (salesOrderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.order.manage")) return denied();
      const store = salesOrderStore(tenant);
      const key = request.headers.get("Idempotency-Key");
      const replay = key ? store.orders.find((o) => o.id === store.keys[key]) : undefined;
      if (replay) return salesOrderReply(replay, 200);
      const b = (await request.json()) as { customerId?: string; branchId?: string; source?: string; expectedDate?: string; notes?: string; lines?: { itemId?: string; qty?: string; freeQty?: string; rate?: string; discountPct?: string }[] };
      const lines = b.lines ?? [];
      if (lines.length === 0) return problem(400, "SALES_ORDER_LINES_REQUIRED", "Add at least one medicine to the order.", { field: "lines" });
      if (lines.length > ORDER_MAX_LINES) return problem(400, "SALES_ORDER_TOO_MANY_LINES", `An order can have at most ${ORDER_MAX_LINES} medicines. Split it into two orders.`, { field: "lines" });
      if (!SALES_ORDER_SOURCES.some((s) => s.code === b.source)) return problem(400, "SALES_ORDER_SOURCE_INVALID", "Choose how the order came in.", { field: "source" });
      const seen = new Set<string>();
      for (const [i, l] of lines.entries()) {
        if (!SO_PATTERN_QTY.test(l.qty ?? "") || !/[1-9]/.test(l.qty ?? "")) return problem(400, "SALES_ORDER_QTY_INVALID", "Enter a quantity above 0 and below 100000, with up to 3 decimals.", { field: `lines[${i}].qty` });
        if (l.freeQty && !SO_PATTERN_QTY.test(l.freeQty)) return problem(400, "SALES_ORDER_FREE_QTY_INVALID", "Enter a free quantity of 0 or more and below 100000, with up to 3 decimals.", { field: `lines[${i}].freeQty` });
        if (!SO_PATTERN_RATE.test(l.rate ?? "")) return problem(400, "SALES_ORDER_RATE_INVALID", "Enter a rate of 0 or more and below 1000000, with up to 4 decimals.", { field: `lines[${i}].rate` });
        if (l.discountPct && !SO_PATTERN_DISCOUNT.test(l.discountPct)) return problem(400, "SALES_ORDER_DISCOUNT_INVALID", "Enter a discount from 0 to 100 %, with up to 2 decimals.", { field: `lines[${i}].discountPct` });
        if (!l.itemId || seen.has(l.itemId)) return problem(422, "SALES_ORDER_DUPLICATE_ITEM", "This medicine is already on the order. Change its quantity instead.", { field: `lines[${i}].itemId` });
        seen.add(l.itemId);
      }
      const branches = orderBranches(tenant);
      const branch = b.branchId ? branches.find((x) => x.id === b.branchId) : branches.length === 1 ? branches[0] : undefined;
      if (b.branchId && !branch) return problem(400, "SALES_ORDER_BRANCH_INVALID", "Choose one of the branches you work at.", { field: "branchId" });
      if (!branch) return problem(400, "SALES_ORDER_BRANCH_REQUIRED", "Choose the branch this order is for.", { field: "branchId" });
      const docDate = today();
      if (b.expectedDate && b.expectedDate < docDate) return problem(400, "SALES_ORDER_EXPECTED_DATE_INVALID", "The expected date can't be before the order date.", { field: "expectedDate" });
      if ((b.notes ?? "").length > ORDER_NOTES_MAX) return problem(400, "COMMON_VALIDATION_FAILED", "Check the notes.", { errors: [{ field: "notes", code: "Size", message: `Notes can be at most ${ORDER_NOTES_MAX} characters.` }] });
      const customer = MOCK_CUSTOMERS.find((m) => m.id === b.customerId);
      if (!customer) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
      if (!customer.active) return problem(422, "SALES_ORDER_CUSTOMER_INACTIVE", `${customer.name} is not active, so you can't take an order from them.`);
      const cap = SO_TERMS[customer.id]?.maxDiscountPct;
      const built: MockSalesLine[] = [];
      for (const [i, l] of lines.entries()) {
        const item = mockItems().find((x) => x.id === l.itemId);
        const field = `lines[${i}].itemId`;
        if (!item) return problem(404, "SALES_ORDER_ITEM_NOT_FOUND", "This medicine doesn't exist.", { field });
        if (!item.active) return problem(422, "SALES_ORDER_ITEM_INACTIVE", `${item.name} is not active, so it can't be ordered.`, { field });
        if (item.discontinuedAt) return problem(422, "CATALOG_ITEM_DISCONTINUED", `${item.name} is discontinued, so it can't be ordered.`, { field });
        const discount = d(l.discountPct || "0");
        if (cap && discount.gt(d(cap))) return problem(422, "SALES_ORDER_DISCOUNT_ABOVE_CAP", `${customer.name}'s discount can't go above ${cap} %.`, { field: `lines[${i}].discountPct` });
        const amount = d(l.qty ?? "0").times(d(l.rate ?? "0")).times(d(100).minus(discount)).div(100);
        built.push({ lineNo: i + 1, itemId: item.id, itemCode: item.code, itemName: item.name, qty: fixed(d(l.qty ?? "0"), 3), freeQty: fixed(d(l.freeQty || "0"), 3), rate: fixed(d(l.rate ?? "0"), 4), discountPct: fixed(discount, 2), amount: fixed(amount, 4) });
      }
      if (salesOrderFlag("noseries")) return problem(409, "TENANCY_NUMBER_SERIES_MISSING", "There is no Sales order series for this branch and financial year.");
      const counter = store.counter + 1;
      const order: MockSalesOrder = {
        id: newId(),
        branchId: branch.id,
        branchName: branch.name,
        docNo: `SO/${orderYear(docDate)}/${String(counter).padStart(5, "0")}`,
        docDate,
        customerId: customer.id,
        customerName: customer.name,
        customerCode: customer.code,
        source: b.source ?? "OTHER",
        expectedDate: b.expectedDate || undefined,
        status: "DRAFT",
        notes: (b.notes ?? "").trim() || undefined,
        lines: built,
        subtotal: fixed(built.reduce((sum, l) => sum.plus(l.amount), d(0)), 4),
        version: 0,
        createdAt: new Date().toISOString(),
      };
      saveSalesOrderStore(tenant, { orders: [...store.orders, order], counter, keys: key ? { ...store.keys, [key]: order.id } : store.keys });
      return salesOrderReply(order, 201);
    }),
  ),
  http.post(
    `${API}/sales-orders/:id/confirm`,
    withAuth(({ user, tenant, request, params }) => {
      if (salesOrderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.order.manage")) return denied();
      const store = salesOrderStore(tenant);
      const o = findSalesOrder(store, params.id);
      if (!o) return problem(404, "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist.");
      const v = salesOrderVersion(request);
      if (v === null) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (salesOrderFlag("conflict") || v !== o.version) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      if (o.status !== "DRAFT") return problem(409, "SALES_ORDER_NOT_DRAFT", `Only a draft order can be confirmed. This one is ${o.status.toLowerCase()}.`);
      const limit = SO_TERMS[o.customerId]?.creditLimit;
      const others = store.orders.filter((x) => x.customerId === o.customerId && x.status === "CONFIRMED").reduce((sum, x) => sum.plus(x.subtotal), d(0));
      if (salesOrderFlag("overlimit") || (limit && others.plus(o.subtotal).gt(d(limit)))) return problem(422, "SALES_CREDIT_LIMIT_EXCEEDED", `${o.customerName} is over their credit limit. Collect a payment or ask the owner for an override.`);
      const next: MockSalesOrder = { ...o, status: "CONFIRMED", confirmedAt: new Date().toISOString(), creditExposure: fixed(others.plus(o.subtotal), 4), version: o.version + 1 };
      saveSalesOrderStore(tenant, upsertSalesOrder(store, next));
      return salesOrderReply(next);
    }),
  ),
  http.post(
    `${API}/sales-orders/:id/cancel`,
    withAuth(async ({ user, tenant, request, params }) => {
      if (salesOrderFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.order.manage")) return denied();
      const store = salesOrderStore(tenant);
      const o = findSalesOrder(store, params.id);
      if (!o) return problem(404, "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist.");
      const v = salesOrderVersion(request);
      if (v === null) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (salesOrderFlag("conflict") || v !== o.version) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      if (o.status === "CANCELLED") return problem(409, "SALES_ORDER_NOT_CANCELLABLE", "This order is already cancelled.");
      const reason = String(((await request.json()) as { reason?: string }).reason ?? "").trim();
      if (!reason || reason.length > ORDER_REASON_MAX) return problem(400, "SALES_ORDER_REASON_INVALID", `Say why you are cancelling, in up to ${ORDER_REASON_MAX} characters.`, { field: "reason" });
      const next: MockSalesOrder = { ...o, status: "CANCELLED", cancelledAt: new Date().toISOString(), cancelReason: reason, version: o.version + 1 };
      saveSalesOrderStore(tenant, upsertSalesOrder(store, next));
      return salesOrderReply(next);
    }),
  ),
];
// ---- delivery challans (DOC-01, WHS-05): per tenant in sessionStorage, packed from the confirmed mock sales orders. E2E only:
// sessionStorage "meno.mock.challans" (comma separated) = "error" (every call answers 500), "noseries" (create answers 409),
// "conflict" (the next dispatch / lr / deliver / cancel answers 409, stale).
type MockChallanLine = { lineNo: number; orderLineId: string; itemId: string; itemName: string; itemCode?: string; qty: string; freeQty: string };
type MockChallan = { id: string; branchId: string; branchName: string; docNo: string; docDate: string; orderId: string; orderNo: string; customerId: string; customerName: string; status: "PACKED" | "DISPATCHED" | "DELIVERED" | "CANCELLED"; parcels: number; notes?: string; transporterId?: string; transporterName?: string; vehicleNo?: string; lrNo?: string; lrDate?: string; packedAt: string; dispatchedAt?: string; deliveredAt?: string; receivedBy?: string; cancelledAt?: string; cancelReason?: string; lines: MockChallanLine[]; version: number };
type ChallanStore = { challans: MockChallan[]; counter: number; keys: Record<string, string> };
const CHALLAN_KEY = "meno.mock-challans.v1";
const CHALLAN_STATUSES = ["PACKED", "DISPATCHED", "DELIVERED", "CANCELLED"];
const challanFlag = (name: string) => {
  try {
    return (sessionStorage.getItem("meno.mock.challans") ?? "").split(",").includes(name);
  } catch {
    return false;
  }
};
const challanStores = (): Record<string, ChallanStore> => {
  try {
    return JSON.parse(sessionStorage.getItem(CHALLAN_KEY) ?? "{}") as Record<string, ChallanStore>;
  } catch {
    return {};
  }
};
const challanStore = (t: MockTenant) => challanStores()[t.id] ?? { challans: [], counter: 0, keys: {} };
const saveChallanStore = (t: MockTenant, store: ChallanStore) => sessionStorage.setItem(CHALLAN_KEY, JSON.stringify({ ...challanStores(), [t.id]: store }));
const challanSummary = (c: MockChallan) => ({ id: c.id, branchId: c.branchId, branchName: c.branchName, docNo: c.docNo, docDate: c.docDate, orderId: c.orderId, orderNo: c.orderNo, customerId: c.customerId, customerName: c.customerName, status: c.status, parcels: c.parcels, lineCount: c.lines.length, transporterName: c.transporterName, vehicleNo: c.vehicleNo, lrNo: c.lrNo, dispatchedAt: c.dispatchedAt, deliveredAt: c.deliveredAt, version: c.version });
const challanDetail = (c: MockChallan) => ({ ...challanSummary(c), customer: { id: c.customerId, name: c.customerName }, fyId: "00000000-0000-4000-8000-0000000000f1", notes: c.notes, transporterId: c.transporterId, lrDate: c.lrDate, packedAt: c.packedAt, receivedBy: c.receivedBy, cancelledAt: c.cancelledAt, cancelReason: c.cancelReason, lines: c.lines });
const challanReply = (c: MockChallan, status = 200) => HttpResponse.json(challanDetail(c), { status, headers: { ETag: `"${c.version}"` } });
/** What is left of each line of an order: ordered minus what live (not cancelled) challans took. */
const challanLeft = (orders: MockSalesOrder[], challans: MockChallan[], orderId: string) => {
  const o = orders.find((x) => x.id === orderId);
  if (!o) return null;
  const live = challans.filter((c) => c.orderId === orderId && c.status !== "CANCELLED");
  return {
    order: o,
    lines: o.lines.map((l) => {
      const taken = live.flatMap((c) => c.lines).filter((x) => x.orderLineId === `${o.id}-${l.lineNo}`);
      const packed = taken.reduce((sum, x) => sum.plus(x.qty), d(0));
      const packedFree = taken.reduce((sum, x) => sum.plus(x.freeQty), d(0));
      return { orderLineId: `${o.id}-${l.lineNo}`, lineNo: l.lineNo, itemId: l.itemId, itemCode: l.itemCode, itemName: l.itemName, ordered: l.qty, orderedFree: l.freeQty, packed: fixed(packed, 3), packedFree: fixed(packedFree, 3), left: fixed(d(l.qty).minus(packed), 3), leftFree: fixed(d(l.freeQty).minus(packedFree), 3) };
    }),
  };
};
const challanHandlers = [
  http.get(
    `${API}/delivery-challans/options`,
    withAuth(({ user, tenant }) => {
      if (challanFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.challan.manage")) return denied();
      return HttpResponse.json({ branches: orderBranches(tenant), maxLines: 200, maxParcels: 999, notesMaxLength: 500, reasonMaxLength: 200, statuses: CHALLAN_STATUSES });
    }),
  ),
  http.get(
    `${API}/delivery-challans/pending/:orderId`,
    withAuth(({ user, tenant, params }) => {
      if (challanFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.challan.manage")) return denied();
      const left = challanLeft(salesOrderStore(tenant).orders, challanStore(tenant).challans, String(params.orderId));
      if (!left) return problem(404, "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist.");
      return HttpResponse.json({ orderId: left.order.id, orderNo: left.order.docNo, customerName: left.order.customerName, orderStatus: left.order.status, branchId: left.order.branchId, lines: left.lines });
    }),
  ),
  http.get(
    `${API}/delivery-challans`,
    withAuth(({ user, tenant, request }) => {
      if (challanFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.challan.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("SALES_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = p.get("status");
      if (status && !CHALLAN_STATUSES.includes(status)) return invalid("SALES_CHALLAN_STATUS_INVALID", "Choose a valid status.");
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("SALES_CHALLAN_DATE_RANGE_INVALID", "The From date must be on or before the To date.");
      const all = challanStore(tenant)
        .challans.filter((c) => (!status || c.status === status) && (!p.get("orderId") || c.orderId === p.get("orderId")) && (!q || `${c.docNo} ${c.orderNo} ${c.customerName} ${c.lrNo ?? ""}`.toLowerCase().includes(q)) && (!from || c.docDate >= from) && (!to || c.docDate <= to))
        .sort((a, b) => b.docNo.localeCompare(a.docNo))
        .map(challanSummary);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.get(
    `${API}/delivery-challans/:id`,
    withAuth(({ user, tenant, params }) => {
      if (challanFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.challan.view")) return denied();
      const c = challanStore(tenant).challans.find((x) => x.id === params.id);
      return c ? challanReply(c) : problem(404, "SALES_CHALLAN_NOT_FOUND", "This delivery challan doesn't exist.");
    }),
  ),
  http.post(
    `${API}/delivery-challans`,
    withAuth(async ({ user, tenant, request }) => {
      if (challanFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.challan.manage")) return denied();
      const body = (await request.json()) as { orderId?: string; parcels?: number; notes?: string; lines?: { orderLineId: string; qty: string; freeQty?: string }[] };
      const store = challanStore(tenant);
      const key = request.headers.get("Idempotency-Key");
      const earlier = key ? store.challans.find((c) => c.id === store.keys[key]) : undefined;
      if (earlier) return challanReply(earlier, 200);
      if (challanFlag("noseries")) return problem(409, "TENANCY_NUMBER_SERIES_MISSING", "No Delivery challan series for this branch and year.");
      if (!body.parcels || body.parcels < 1 || body.parcels > 999) return problem(400, "SALES_CHALLAN_PARCELS_INVALID", "Enter the number of parcels, from 1 to 999.", { field: "parcels" });
      if (!body.lines?.length) return problem(400, "SALES_CHALLAN_LINES_REQUIRED", "Choose at least one medicine to pack.", { field: "lines" });
      const left = challanLeft(salesOrderStore(tenant).orders, store.challans, String(body.orderId));
      if (!left) return problem(404, "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist.");
      if (left.order.status !== "CONFIRMED") return problem(422, "SALES_CHALLAN_ORDER_NOT_CONFIRMED", "Only a confirmed order can be packed.");
      const lines: MockChallanLine[] = [];
      for (const [i, l] of body.lines.entries()) {
        const ol = left.lines.find((x) => x.orderLineId === l.orderLineId);
        if (!ol) return problem(404, "SALES_CHALLAN_LINE_NOT_FOUND", "This line isn't on the order.", { field: `lines[${i}].orderLineId` });
        if (!SO_PATTERN_QTY.test(l.qty) || d(l.qty).lte(0)) return problem(400, "SALES_ORDER_QTY_INVALID", "Enter a quantity above 0 and below 100000, with up to 3 decimals.", { field: `lines[${i}].qty` });
        if (d(l.qty).gt(d(ol.left))) return problem(422, "SALES_CHALLAN_QTY_EXCEEDS_ORDER", `${ol.itemName}: only ${ol.left} is left to pack on the order.`, { field: `lines[${i}].qty` });
        if (d(l.freeQty ?? "0").gt(d(ol.leftFree))) return problem(422, "SALES_CHALLAN_QTY_EXCEEDS_ORDER", `${ol.itemName}: only ${ol.leftFree} free is left to pack on the order.`, { field: `lines[${i}].freeQty` });
        lines.push({ lineNo: i + 1, orderLineId: ol.orderLineId, itemId: ol.itemId, itemCode: ol.itemCode, itemName: ol.itemName, qty: fixed(d(l.qty), 3), freeQty: fixed(d(l.freeQty ?? "0"), 3) });
      }
      const counter = store.counter + 1;
      const c: MockChallan = { id: newId(), branchId: left.order.branchId, branchName: left.order.branchName, docNo: `DC/26-27/${String(counter).padStart(5, "0")}`, docDate: new Date().toISOString().slice(0, 10), orderId: left.order.id, orderNo: left.order.docNo, customerId: left.order.customerId, customerName: left.order.customerName, status: "PACKED", parcels: body.parcels, notes: body.notes, packedAt: new Date().toISOString(), lines, version: 0 };
      saveChallanStore(tenant, { challans: [...store.challans, c], counter, keys: key ? { ...store.keys, [key]: c.id } : store.keys });
      return challanReply(c, 201);
    }),
  ),
  ...(["dispatch", "lr", "deliver", "cancel"] as const).map((action) =>
    http.post(
      `${API}/delivery-challans/:id/${action}`,
      withAuth(async ({ user, tenant, request, params }) => {
        if (challanFlag("error")) return problem(500, "HTTP_500", "Server error.");
        if (!permissionsOf(user).includes("sales.challan.manage")) return denied();
        const store = challanStore(tenant);
        const c = store.challans.find((x) => x.id === params.id);
        if (!c) return problem(404, "SALES_CHALLAN_NOT_FOUND", "This delivery challan doesn't exist.");
        const h = request.headers.get("If-Match");
        if (h === null) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
        if (challanFlag("conflict") || Number(h.replace(/"/g, "")) !== c.version) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        const b = (await request.json()) as { transporterId?: string; vehicleNo?: string; lrNo?: string; lrDate?: string; receivedBy?: string; reason?: string };
        let next: MockChallan;
        const now = new Date().toISOString();
        if (action === "dispatch") {
          if (c.status !== "PACKED") return problem(409, "SALES_CHALLAN_NOT_PACKED", "Only a packed challan can be dispatched.");
          const vehicle = (b.vehicleNo ?? "").trim().replace(/\s+/g, " ").toUpperCase();
          if (vehicle && !/^[A-Z0-9][A-Z0-9 -]{3,14}$/.test(vehicle)) return problem(400, "SALES_CHALLAN_VEHICLE_INVALID", "Enter the vehicle number with 4 to 15 letters or digits.", { field: "vehicleNo" });
          const transporter = b.transporterId ? mastersOf(tenant.id, "transporters").find((m) => m.id === b.transporterId) : undefined;
          if (b.transporterId && !transporter) return problem(422, "SALES_CHALLAN_TRANSPORTER_INVALID", "This transporter doesn't exist.", { field: "transporterId" });
          next = { ...c, status: "DISPATCHED", dispatchedAt: now, transporterId: b.transporterId, transporterName: transporter?.name, vehicleNo: vehicle || undefined, lrNo: b.lrNo?.trim() || undefined, lrDate: b.lrDate || undefined };
        } else if (action === "lr") {
          if (c.status !== "DISPATCHED") return problem(409, "SALES_CHALLAN_NOT_DISPATCHED", "The L.R. number can be changed only while the challan is dispatched.");
          if (!b.lrNo?.trim()) return problem(400, "SALES_CHALLAN_LR_INVALID", "Enter the L.R. number.", { field: "lrNo" });
          next = { ...c, lrNo: b.lrNo.trim(), lrDate: b.lrDate || undefined };
        } else if (action === "deliver") {
          if (c.status !== "DISPATCHED") return problem(409, "SALES_CHALLAN_NOT_DISPATCHED", "Only a dispatched challan can be marked delivered.");
          if (!b.receivedBy?.trim()) return problem(400, "SALES_CHALLAN_RECEIVED_BY_INVALID", "Enter who received the parcels.", { field: "receivedBy" });
          next = { ...c, status: "DELIVERED", deliveredAt: now, receivedBy: b.receivedBy.trim() };
        } else {
          if (c.status !== "PACKED") return problem(409, "SALES_CHALLAN_NOT_CANCELLABLE", "Only a packed challan can be cancelled.");
          if (!b.reason?.trim() || b.reason.trim().length > 200) return problem(400, "SALES_CHALLAN_REASON_INVALID", "Say why you are cancelling, in up to 200 characters.", { field: "reason" });
          next = { ...c, status: "CANCELLED", cancelledAt: now, cancelReason: b.reason.trim() };
        }
        next = { ...next, version: c.version + 1 };
        saveChallanStore(tenant, { ...store, challans: store.challans.map((x) => (x.id === next.id ? next : x)) });
        return challanReply(next);
      }),
    ),
  ),
];
const unitHandlers = [
  http.get(
    `${API}/units`,
    withAuth(({ user, request }) => {
      if (!canViewItems(user)) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      const active = p.get("active");
      const all = [...mockUnitList]
        .filter((u) => (!q || `${u.code} ${u.name}`.toLowerCase().includes(q)) && (active == null || u.active === (active === "true")))
        .sort((a, b) => a.name.localeCompare(b.name));
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.post(
    `${API}/units`,
    withAuth(async ({ user, request }) => {
      if (!canManageItems(user)) return denied();
      const checked = checkUnit(await body(request));
      if (checked instanceof Response) return checked;
      const unit: MockUnit = { id: newId(), ...checked, active: true, updatedAt: new Date().toISOString(), version: 0 };
      mockUnitList.push(unit);
      return HttpResponse.json(unit, { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/units/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canManageItems(user)) return denied();
      const unit = mockUnitList.find((u) => u.id === params.id);
      if (!unit) return problem(404, "CATALOG_UNIT_NOT_FOUND", "This unit doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== unit.version) return conflict();
      const checked = checkUnit(await body(request), unit.id);
      if (checked instanceof Response) return checked;
      const same = (Object.keys(checked) as (keyof typeof checked)[]).every((k) => checked[k] === unit[k]);
      if (same) return HttpResponse.json(unit, { headers: { ETag: `"${unit.version}"` } });
      Object.assign(unit, checked, { updatedAt: new Date().toISOString(), version: unit.version + 1 });
      return HttpResponse.json(unit, { headers: { ETag: `"${unit.version}"` } });
    }),
  ),
];

// ---- unit conversions (CAT-17, UnitConversionService): one conversion per larger unit, factor above 1, no loops,
// a fraction only into a unit that allows decimals, both units active. Synthetic and in memory.
type MockConversion = { id: string; fromUnitId: string; toUnitId: string; factor: string; updatedAt: string; version: number };
const mockConversionList: MockConversion[] = [];
const conversionUnit = (id: string) => {
  const u = mockUnitList.find((x) => x.id === id);
  return u ? { id: u.id, code: u.code, name: u.name } : { id, code: "?", name: "?" };
};
const conversionFactorText = (n: number) => String(Number(n.toFixed(3)));
const conversionView = (c: MockConversion) => ({ id: c.id, fromUnit: conversionUnit(c.fromUnitId), toUnit: conversionUnit(c.toUnitId), factor: c.factor, updatedAt: c.updatedAt, version: c.version });
function conversionChains() {
  const below = new Set(mockConversionList.map((c) => c.toUnitId));
  return mockConversionList
    .filter((c) => !below.has(c.fromUnitId))
    .map((start) => {
      const units = [conversionUnit(start.fromUnitId)];
      const factors: string[] = [];
      let total = 1;
      for (let step: MockConversion | undefined = start; step; step = mockConversionList.find((c) => c.fromUnitId === step!.toUnitId)) {
        units.push(conversionUnit(step.toUnitId));
        factors.push(step.factor);
        total *= Number(step.factor);
      }
      return { units, factors, total: conversionFactorText(total) };
    });
}
/** The factor as the API reads it: text, above 1, up to 11 whole digits and 3 decimals. */
function checkFactor(raw: unknown, smallerUnitId: string) {
  const text = typeof raw === "string" ? raw.trim() : "";
  if (!/^\d{1,11}(\.\d{1,3})?$/.test(text)) return invalid("COMMON_VALIDATION_FAILED", "Enter a number above 1, with up to 3 decimals.");
  if (Number(text) <= 1) return problem(400, "CATALOG_UNIT_CONVERSION_FACTOR", "Enter a number above 1, with up to 3 decimals.");
  const smaller = mockUnitList.find((u) => u.id === smallerUnitId);
  if (!Number.isInteger(Number(text)) && !smaller?.allowsDecimal) return problem(409, "CATALOG_UNIT_CONVERSION_FRACTION", `${smaller?.name ?? "That unit"} is counted in whole numbers, so the factor must be a whole number.`);
  return conversionFactorText(Number(text));
}
const unitConversionHandlers = [
  // E2E only: sessionStorage "meno.mock.conversions" = "error" makes the list fail (the error state and Try again).
  http.get(`${API}/unit-conversions`, withAuth(({ user }) => (sessionStorage.getItem("meno.mock.conversions") === "error" ? problem(500, "HTTP_500", "Server error.") : canViewItems(user) ? HttpResponse.json({ items: mockConversionList.map(conversionView), chains: conversionChains() }) : denied()))),
  http.post(
    `${API}/unit-conversions`,
    withAuth(async ({ user, request }) => {
      if (!canManageItems(user)) return denied();
      const b = await body(request);
      const from = mockUnitList.find((u) => u.id === b.fromUnitId);
      const to = mockUnitList.find((u) => u.id === b.toUnitId);
      if (!from || !to) return problem(404, "CATALOG_UNIT_NOT_FOUND", "This unit doesn't exist.");
      const factor = checkFactor(b.factor, to.id);
      if (factor instanceof Response) return factor;
      if (from.id === to.id) return problem(400, "CATALOG_UNIT_CONVERSION_SAME_UNIT", "Choose two different units.");
      if (!from.active || !to.active) return problem(409, "CATALOG_UNIT_INACTIVE", "Both units must be active. Make the unit active first.");
      if (mockConversionList.some((c) => c.fromUnitId === from.id)) return problem(409, "CATALOG_UNIT_CONVERSION_EXISTS", `${from.name} already has a conversion. Change or remove it first.`);
      for (let at: string | undefined = to.id; at; at = mockConversionList.find((c) => c.fromUnitId === at)?.toUnitId) {
        if (at === from.id) return problem(409, "CATALOG_UNIT_CONVERSION_LOOP", `${to.name} already holds ${from.name}, so this would go in a circle.`);
      }
      const c: MockConversion = { id: newId(), fromUnitId: from.id, toUnitId: to.id, factor, updatedAt: new Date().toISOString(), version: 0 };
      mockConversionList.push(c);
      return HttpResponse.json(conversionView(c), { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/unit-conversions/:id`,
    withAuth(async ({ user, params, request }) => {
      if (!canManageItems(user)) return denied();
      const c = mockConversionList.find((x) => x.id === params.id);
      if (!c) return problem(404, "CATALOG_UNIT_CONVERSION_NOT_FOUND", "This conversion doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== c.version) return conflict();
      const factor = checkFactor((await body(request)).factor, c.toUnitId);
      if (factor instanceof Response) return factor;
      if (factor !== c.factor) Object.assign(c, { factor, updatedAt: new Date().toISOString(), version: c.version + 1 });
      return HttpResponse.json(conversionView(c), { headers: { ETag: `"${c.version}"` } });
    }),
  ),
  http.delete(
    `${API}/unit-conversions/:id`,
    withAuth(({ user, params }) => {
      if (!canManageItems(user)) return denied();
      const i = mockConversionList.findIndex((x) => x.id === params.id);
      if (i < 0) return problem(404, "CATALOG_UNIT_CONVERSION_NOT_FOUND", "This conversion doesn't exist.");
      mockConversionList.splice(i, 1);
      return new HttpResponse(null, { status: 204 });
    }),
  ),
];

// ---- document masters (DOC-04, DocumentMasterService): salesmen, transporters, terms, narrations, payment modes.
// Same rules as the API: unique code and name, +91 mobile, commission 0 to 100, GSTIN checks, If-Match. Synthetic, in memory per business.
type MockMaster = { id: string; code?: string; name: string; mobile?: string; email?: string; commissionPercent?: string; gstin?: string; body?: string; active: boolean; updatedAt: string; version: number };
const MASTER_KINDS: Record<string, { noun: string; key: string; nameMax: number; code?: boolean; mobile?: boolean; email?: boolean; commission?: boolean; gstin?: boolean; body?: boolean }> = {
  salesmen: { noun: "salesman or agent", key: "SALESMAN", nameMax: 100, code: true, mobile: true, email: true, commission: true },
  transporters: { noun: "transporter", key: "TRANSPORTER", nameMax: 200, gstin: true, mobile: true },
  "terms-and-conditions": { noun: "terms and conditions entry", key: "TERMS", nameMax: 100, body: true },
  narrations: { noun: "narration", key: "NARRATION", nameMax: 200 },
  "payment-modes": { noun: "payment mode", key: "PAYMENT_MODE", nameMax: 60, code: true },
  routes: { noun: "route", key: "ROUTE", nameMax: 100 },
};
const mockMasters = new Map<string, MockMaster[]>(); // key: tenant id + kind
const mastersOf = (tenantId: string, kind: string) => {
  const k = `${tenantId}|${kind}`;
  if (!mockMasters.has(k)) mockMasters.set(k, []);
  return mockMasters.get(k)!;
};
const masterView = (m: MockMaster) => ({ id: m.id, code: m.code, name: m.name, mobile: m.mobile, email: m.email, commissionPercent: m.commissionPercent, gstin: m.gstin, body: m.body, active: m.active, updatedAt: m.updatedAt, version: m.version });
/** The values of one master as the API tidies and checks them, or the problem to answer. */
function checkMaster(kindName: string, b: Json): MockMaster | Response {
  const kind = MASTER_KINDS[kindName]!;
  const name = typeof b.name === "string" ? b.name.trim().replace(/\s+/g, " ") : "";
  if (!name) return invalid("COMMON_VALIDATION_FAILED", "Enter a name.");
  if (name.length > kind.nameMax || /[\u0000-\u001f]/.test(name)) return invalid("SALES_MASTER_NAME_INVALID", `Keep it under ${kind.nameMax} characters, with no special characters.`);
  const out: MockMaster = { id: "", name, active: b.active !== false, updatedAt: "", version: 0 };
  if (kind.code) {
    const code = String(b.code ?? "").trim().toUpperCase();
    if (!code) return invalid("SALES_MASTER_CODE_REQUIRED", "Enter a code.");
    if (!/^[A-Z0-9]{1,10}$/.test(code)) return invalid("SALES_MASTER_CODE_INVALID", "Use 1 to 10 letters or digits.");
    out.code = code;
  }
  const mobile = String(b.mobile ?? "").trim();
  if (kind.mobile && mobile) {
    const digits = mobile.replace(/[\s-]/g, "").replace(/^(\+91|0)/, "");
    if (!/^[6-9][0-9]{9}$/.test(digits)) return invalid("SALES_MASTER_MOBILE_INVALID", "Enter a 10-digit mobile number starting with 6, 7, 8 or 9.");
    out.mobile = `+91${digits}`;
  }
  const email = String(b.email ?? "").trim().toLowerCase();
  if (kind.email && email) {
    if (!/^[^@\s]+@[^@\s]+$/.test(email)) return invalid("SALES_MASTER_EMAIL_INVALID", "Enter a valid email address.");
    out.email = email;
  }
  const commission = String(b.commissionPercent ?? "").trim();
  if (kind.commission && commission) {
    if (!/^\d{1,3}(\.\d{1,2})?$/.test(commission) || Number(commission) > 100) return invalid("SALES_MASTER_COMMISSION_INVALID", "Enter a percent from 0 to 100, with up to 2 decimals.");
    out.commissionPercent = Number(commission).toFixed(2);
  }
  const gstin = String(b.gstin ?? "").trim().toUpperCase();
  if (kind.gstin && gstin) {
    const gstinProblem = checkGstin(gstin);
    if (gstinProblem) return invalid("SALES_MASTER_GSTIN_INVALID", GSTIN_MESSAGES[gstinProblem]);
    out.gstin = gstin;
  }
  if (kind.body) {
    const text = String(b.body ?? "").trim();
    if (!text) return invalid("SALES_MASTER_BODY_REQUIRED", "Enter the terms.");
    if (text.length > 2000) return invalid("SALES_MASTER_BODY_INVALID", "Keep it under 2000 characters.");
    out.body = text;
  }
  return out;
}
const masterClash = (kindName: string, list: MockMaster[], next: MockMaster, exceptId?: string) => {
  const kind = MASTER_KINDS[kindName]!;
  const others = list.filter((m) => m.id !== exceptId);
  if (kind.code && others.some((m) => m.code === next.code)) return problem(409, `SALES_${kind.key}_CODE_TAKEN`, `Another ${kind.noun} already has this code.`);
  if (others.some((m) => sameName(m.name, next.name))) return problem(409, `SALES_${kind.key}_NAME_TAKEN`, `A ${kind.noun} with this ${kindName === "terms-and-conditions" ? "title" : kindName === "narrations" ? "text" : "name"} already exists.`);
  return null;
};
const unknownKind = () => problem(404, "SALES_MASTER_KIND_UNKNOWN", "This list doesn't exist.");
const mockSalesSetups: Record<string, { rateLevel?: string; routeId?: string; salesmanId?: string; version: number }> = {};
function salesSetupView(tenantId: string, id: string) {
  const choices = (kind: string, kept?: string) => mastersOf(tenantId, kind).filter((m) => m.active || m.id === kept).map((m) => ({ id: m.id, name: m.name, active: m.active }));
  const set = mockSalesSetups[`${tenantId}:${id}`];
  return { ...set, rateLevels: ["A", "B", "C"].map((code) => ({ code, label: `Level ${code}` })), routes: choices("routes", set?.routeId), salesmen: choices("salesmen", set?.salesmanId) };
}
const TRANSPORT_MODES = [{ code: "ROAD", label: "Road" }, { code: "RAIL", label: "Rail" }, { code: "AIR", label: "Air" }, { code: "SHIP", label: "Ship" }];
const VEHICLE_TYPES = [{ code: "REGULAR", label: "Regular" }, { code: "ODC", label: "Over dimensional cargo" }];
const mockTransport: Record<string, { transporterId: string | null; transportMode: string | null; vehicleType: string | null; version: number }> = {};
const transportOf = (tenantId: string, partyId: string) => (mockTransport[`${tenantId}:${partyId}`] ??= { transporterId: null, transportMode: null, vehicleType: null, version: 0 });
function transportView(tenantId: string, partyId: string) {
  const t = transportOf(tenantId, partyId);
  const transporter = t.transporterId ? mastersOf(tenantId, "transporters").find((m) => m.id === t.transporterId) : undefined;
  return {
    partyId, enabled: !mockSwitch("meno.mock.transport", "off"), transporterId: t.transporterId ?? undefined, transporterName: transporter?.name, transporterActive: transporter?.active,
    transportMode: t.transportMode ?? undefined, transportModeLabel: TRANSPORT_MODES.find((o) => o.code === t.transportMode)?.label,
    vehicleType: t.vehicleType ?? undefined, vehicleTypeLabel: VEHICLE_TYPES.find((o) => o.code === t.vehicleType)?.label,
    version: t.version, transportModes: TRANSPORT_MODES, vehicleTypes: VEHICLE_TYPES,
  };
}
// E2E / dev switches, sessionStorage "meno.mock.transporters" (comma separated): "sample" (a few transporters are already there),
// "empty" (the default), "forbidden" (no access to the lists), "error" (the list answers 500), "conflict" (the next change answers 409).
const MOCK_SAMPLE_TRANSPORTERS: ReadonlyArray<Pick<MockMaster, "name" | "gstin" | "mobile" | "active">> = [
  { name: "Speed Cargo", gstin: "33ABCDE1234F1Z7", mobile: "+919876543210", active: true },
  { name: "Southern Roadways", active: true },
  { name: "Old Carriers", mobile: "+919123456780", active: false },
];
const sampledTransporters = new Set<string>();
function transporterSwitches(tenantId: string, kind: string | undefined, write: boolean): Response | null {
  if (kind !== "transporters") return null;
  if (mockSwitch("meno.mock.transporters", "forbidden")) return denied();
  if (!write && mockSwitch("meno.mock.transporters", "error")) return problem(500, "HTTP_500", "Server error.");
  if (write && mockSwitch("meno.mock.transporters", "conflict")) return conflict();
  if (mockSwitch("meno.mock.transporters", "sample") && !sampledTransporters.has(tenantId)) {
    sampledTransporters.add(tenantId);
    mastersOf(tenantId, "transporters").push(...MOCK_SAMPLE_TRANSPORTERS.map((m) => ({ ...m, id: newId(), updatedAt: new Date().toISOString(), version: 0 })));
  }
  return null;
}
const documentMasterHandlers = [
  // A wholesale customer's price level, route and salesman (PTY-03).
  http.get(
    `${API}/customers/:id/sales-setup`,
    withAuth(({ tenant, user, params }) => (permissionsOf(user).includes("party.customer.view") ? HttpResponse.json(salesSetupView(tenant.id, String(params.id))) : denied())),
  ),
  http.put(
    `${API}/customers/:id/sales-setup`,
    withAuth(async ({ tenant, user, params, request }) => {
      if (!permissionsOf(user).includes("party.customer.create")) return denied();
      const key = `${tenant.id}:${String(params.id)}`;
      const current = mockSalesSetups[key];
      const shown = request.headers.get("If-Match")?.replaceAll('"', "");
      if ((current ? String(current.version) : undefined) !== shown) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      const b = (await request.json()) as { rateLevel?: string; routeId?: string; salesmanId?: string };
      mockSalesSetups[key] = { ...b, version: current ? current.version + 1 : 0 };
      return HttpResponse.json(salesSetupView(tenant.id, String(params.id)));
    }),
  ),
  http.get(
    `${API}/document-masters/:kind`,
    withAuth(({ user, tenant, params, request }) => {
      if (!permissionsOf(user).includes("sales.master.view")) return denied();
      if (!MASTER_KINDS[params.kind!]) return unknownKind();
      const switched = transporterSwitches(tenant.id, params.kind, false);
      if (switched) return switched;
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      const active = p.get("active");
      const all = mastersOf(tenant.id, params.kind!)
        .filter((m) => (!q || m.name.toLowerCase().includes(q) || (m.code ?? "").toLowerCase().includes(q)) && (active == null || m.active === (active === "true")))
        .sort((a, b) => Number(b.name.toLowerCase().startsWith(q)) - Number(a.name.toLowerCase().startsWith(q)) || a.name.localeCompare(b.name));
      const page = pageOf(all, p);
      return HttpResponse.json({ ...page, items: page.items.map(masterView) });
    }),
  ),
  http.post(
    `${API}/document-masters/:kind`,
    withAuth(async ({ user, tenant, params, request }) => {
      if (!permissionsOf(user).includes("sales.master.manage")) return denied();
      if (!MASTER_KINDS[params.kind!]) return unknownKind();
      const switched = transporterSwitches(tenant.id, params.kind, true);
      if (switched) return switched;
      const next = checkMaster(params.kind!, { ...(await body(request)), active: true });
      if (next instanceof Response) return next;
      const list = mastersOf(tenant.id, params.kind!);
      const clash = masterClash(params.kind!, list, next);
      if (clash) return clash;
      const row: MockMaster = { ...next, id: newId(), updatedAt: new Date().toISOString(), version: 0 };
      list.push(row);
      return HttpResponse.json(masterView(row), { status: 201, headers: { ETag: '"0"' } });
    }),
  ),
  http.put(
    `${API}/document-masters/:kind/:id`,
    withAuth(async ({ user, tenant, params, request }) => {
      if (!permissionsOf(user).includes("sales.master.manage")) return denied();
      const kind = MASTER_KINDS[params.kind!];
      if (!kind) return unknownKind();
      const switched = transporterSwitches(tenant.id, params.kind, true);
      if (switched) return switched;
      const list = mastersOf(tenant.id, params.kind!);
      const row = list.find((m) => m.id === params.id);
      if (!row) return problem(404, `SALES_${kind.key}_NOT_FOUND`, `This ${kind.noun} doesn't exist.`);
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== row.version) return conflict();
      const next = checkMaster(params.kind!, await body(request));
      if (next instanceof Response) return next;
      const same = (["code", "name", "mobile", "email", "commissionPercent", "gstin", "body", "active"] as const).every((k) => next[k] === row[k]);
      if (!same) {
        const clash = masterClash(params.kind!, list, next, row.id);
        if (clash) return clash;
        Object.assign(row, { ...next, id: row.id, updatedAt: new Date().toISOString(), version: row.version + 1 });
      }
      return HttpResponse.json(masterView(row), { headers: { ETag: `"${row.version}"` } });
    }),
  ),
];

const ifMatchOf = (request: Request) => Number((request.headers.get("If-Match") ?? "").replace(/^W\//, "").replace(/"/g, "") || NaN);
const conflict = () => problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
function holders(t: MockTenant, code: string) {
  const people = db.get().users.filter((u) => u.tenantId === t.id && u.roles.includes(code));
  return { activeUsers: people.filter((u) => !u.disabled).length, totalUsers: people.length };
}
function roleDetail(t: MockTenant, code: string) {
  const r = tenantRoles(t).find((x) => x.code === code);
  if (!r) return problem(404, "IDENTITY_ROLE_NOT_FOUND", "Role not found.");
  const own = t.rolePermissions?.[code];
  return {
    code: r.code, label: r.label, description: r.description, custom: r.custom, customised: !r.custom && Boolean(own), locked: r.locked, allBranches: r.allBranches,
    permissionCodes: [...effectivePerms(t, code)].sort(), ...holders(t, code), version: r.version, permissionsVersion: own?.version ?? 0,
  };
}
const canRoles = (u: MockUser, manage = false) => permissionsOf(u).includes(manage ? "identity.role.manage" : "identity.role.view");
const labelTaken = (t: MockTenant, label: string, except = "") => tenantRoles(t).some((r) => r.code !== except && r.label.toLowerCase() === label.trim().toLowerCase());

// ---- Settings home (PLT-13): business settings and the discount limit per role. Labels and help are the same data the
// real API serves from setting_definition; values live on the tenant (shared with onboarding's configuration step).
const SETTING_GROUPS = [["STOCK", "Stock"], ["PRICING", "Pricing and rounding"], ["PRINTING", "Printing"], ["IMPORTS", "Data import"]] as const;
const SETTING_DEFS = [
  { key: "stock.negative_policy", group: "STOCK", label: "Negative stock", help: "What happens when a sale needs more than the stock on hand." },
  { key: "stock.fefo_default", group: "STOCK", label: "Sell earliest-expiry batch first", help: "Billing picks the batch that expires first (FEFO) unless the operator chooses another." },
  { key: "stock.near_expiry_days", group: "STOCK", label: "Near-expiry warning (days)", help: "Stock expiring within this many days is flagged as near expiry." },
  { key: "stock.expiry_block_days", group: "STOCK", label: "Stop selling this many days before expiry", help: "Billing refuses a batch this many days before it expires. 0 blocks only stock that has already expired.", type: "INTEGER", defaultValue: "0", min: 0, max: 365 },
  { key: "pricing.round_grand_total", group: "PRICING", label: "Round the invoice total to the nearest rupee", help: "The difference is shown on the invoice as a round-off line." },
  { key: "pricing.mrp_inclusive", group: "PRICING", label: "Bill at MRP, tax included", help: "The selling price already contains GST (MRP-inclusive, as retail pharmacies bill). Turn off to add GST on top.", type: "BOOLEAN", defaultValue: "true" },
  { key: "imports.sources_enabled", group: "IMPORTS", label: "Import files from other pharmacy software", help: "Lets the Import centre read column names used by Marg, Tally, Busy, Vyapar and GoFrugal exports. The names are not confirmed against real exports yet: check the dry run before approving.", type: "BOOLEAN", defaultValue: "false" },
  { key: "invoice.paper_size", group: "PRINTING", label: "Print format (paper size)", help: "The paper the invoice prints on by default." },
  ...SETTINGS.filter((d) => ["stock.low_stock_alerts", "pricing.loose_sale", "pricing.max_discount_percent", "pricing.discount_caps_enabled", "invoice.header_lines", "invoice.terms", "invoice.bank_details", "invoice.upi_id", "invoice.declaration"].includes(d.key)).map((d) => ({ key: d.key, group: d.groupCode, label: d.label, help: d.help })),
].map((d) => ({ ...(SETTINGS.find((s) => s.key === d.key) ?? {}), ...d }) as { key: string; group: string; label: string; help: string; type: string; defaultValue: string; min?: number; max?: number; listCode?: string; pattern?: string });
/** Mock settings version per tenant (the real one counts stored rows); a reload of the mock starts again at 0. */
const settingsVersion: Record<string, number> = {};
const settingValue = (t: MockTenant, d: (typeof SETTING_DEFS)[number]) => t.settings[d.key] ?? d.defaultValue;
function settingsPage(t: MockTenant) {
  return {
    version: settingsVersion[t.id] ?? 0,
    groups: SETTING_GROUPS.map(([code, label]) => ({
      code,
      label,
      settings: SETTING_DEFS.filter((d) => d.group === code).map((d) => ({ key: d.key, label: d.label, help: d.help, type: d.type, listCode: d.listCode, options: d.listCode ? (LISTS[d.listCode as keyof typeof LISTS] ?? []) : [], defaultValue: d.defaultValue, min: d.min, max: d.max, pattern: d.pattern, value: settingValue(t, d) })),
    })),
  };
}
const settingsHandlers = [
  http.get(`${API}/settings`, withAuth(({ tenant, user }) => (permissionsOf(user).some((p) => p.startsWith("tenancy.settings.")) ? HttpResponse.json(settingsPage(tenant), { headers: { ETag: `"${settingsVersion[tenant.id] ?? 0}"` } }) : denied()))),
  http.put(
    `${API}/settings`,
    withAuth(async ({ tenant, user, request }) => {
      if (!permissionsOf(user).includes("tenancy.settings.manage")) return denied();
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      const values = ((await body(request)).values ?? {}) as Record<string, string>;
      for (const [k, v] of Object.entries(values)) {
        const d = SETTING_DEFS.find((x) => x.key === k);
        if (!d) return problem(400, "TENANCY_SETTING_UNKNOWN", `Unknown setting ${k}.`, { field: k });
        const ok = settingOk(d, v);
        if (!ok) return problem(400, "TENANCY_SETTING_INVALID", `Invalid value for ${d.label}.`, { field: k });
      }
      if (ifMatchOf(request) !== (settingsVersion[tenant.id] ?? 0)) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed the settings just now. Reload to see the latest and try again.");
      const changed = Object.entries(values).filter(([k, v]) => v !== settingValue(tenant, SETTING_DEFS.find((x) => x.key === k)!));
      if (changed.length > 0) {
        tenant.settings = { ...tenant.settings, ...Object.fromEntries(changed) };
        settingsVersion[tenant.id] = (settingsVersion[tenant.id] ?? 0) + changed.length;
        db.save();
      }
      return HttpResponse.json(settingsPage(tenant), { headers: { ETag: `"${settingsVersion[tenant.id] ?? 0}"` } });
    }),
  ),
];
const discountLimits: Record<string, { pct: string | null; version: number }> = {};
const limitView = (t: MockTenant, r: { code: string; label: string }) => ({ roleCode: r.code, roleLabel: r.label, maxDiscountPct: discountLimits[`${t.id}:${r.code}`]?.pct ?? null, version: discountLimits[`${t.id}:${r.code}`]?.version ?? 0 });
const discountLimitHandlers = [
  http.get(`${API}/admin/roles/discount-limits`, withAuth(({ tenant, user }) => (canRoles(user) ? HttpResponse.json(tenantRoles(tenant).map((r) => limitView(tenant, r))) : denied()))),
  http.put(
    `${API}/admin/roles/:code/discount-limit`,
    withAuth<{ code: string }>(async ({ tenant, user, params, request }) => {
      if (!canRoles(user, true)) return denied();
      const role = tenantRoles(tenant).find((r) => r.code === params.code);
      if (!role) return problem(404, "IDENTITY_ROLE_NOT_FOUND", "This role doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      const raw = (await body(request)).maxDiscountPct;
      const pct = raw == null ? null : Number(raw);
      if (pct !== null && !(Number.isFinite(pct) && pct >= 0 && pct <= 100 && /^\d+(\.\d{1,2})?$/.test(String(raw)))) return problem(400, "IDENTITY_DISCOUNT_LIMIT_INVALID", "Enter a percentage from 0 to 100 with at most 2 decimals.", { field: "maxDiscountPct" });
      const key = `${tenant.id}:${role.code}`;
      const current = limitView(tenant, role);
      if (ifMatchOf(request) !== current.version) return conflict();
      const text = pct === null ? null : pct.toFixed(2);
      if (text !== current.maxDiscountPct) discountLimits[key] = { pct: text, version: current.version + 1 };
      const view = limitView(tenant, role);
      return HttpResponse.json(view, { headers: { ETag: `"${view.version}"` } });
    }),
  ),
];
const roleHandlers = [
  http.get(
    `${API}/admin/roles`,
    withAuth(({ tenant, user }) => {
      if (!canRoles(user)) return denied();
      return HttpResponse.json(
        tenantRoles(tenant).map((r) => ({ code: r.code, label: r.label, description: r.description, custom: r.custom, customised: !r.custom && Boolean(tenant.rolePermissions?.[r.code]), locked: r.locked, allBranches: r.allBranches, permissionCount: effectivePerms(tenant, r.code).length, ...holders(tenant, r.code) })),
      );
    }),
  ),
  http.get(
    `${API}/admin/permissions`,
    withAuth(({ tenant, user }) => {
      if (!canRoles(user)) return denied();
      const roles = tenantRoles(tenant);
      return HttpResponse.json({
        modules: PERMISSION_MODULES.map((m) => ({ code: m.code, label: m.label, permissions: m.permissions.map(([code, description]) => ({ code, description, roleCodes: roles.filter((r) => effectivePerms(tenant, r.code).includes(code)).map((r) => r.code) })) })),
        roles: roles.map((r) => ({ code: r.code, label: r.label, custom: r.custom, locked: r.locked })),
      });
    }),
  ),
  ...(["put", "delete"] as const).map((method) =>
    http[method](
      `${API}/admin/permissions/:permission/roles/:role`,
      withAuth<{ permission: string; role: string }>(({ tenant, user, params }) => {
        if (!canRoles(user, true)) return denied();
        const all: readonly (readonly [string, string])[] = PERMISSION_MODULES.flatMap((m): readonly (readonly [string, string])[] => m.permissions);
        const entry = all.find(([code]) => code === params.permission);
        if (!entry) return problem(404, "IDENTITY_PERMISSION_NOT_FOUND", "Permission not found.");
        const d = roleDetail(tenant, params.role);
        if (d instanceof Response) return d;
        if (d.locked) return problem(409, "IDENTITY_ROLE_LOCKED", `${d.label} always has every permission, so it can't be changed.`);
        const codes = new Set(effectivePerms(tenant, params.role));
        const changed = method === "put" ? !codes.has(params.permission) : codes.has(params.permission);
        if (changed) {
          if (method === "put") codes.add(params.permission);
          else codes.delete(params.permission);
          (tenant.rolePermissions ??= {})[params.role] = { codes: [...codes].sort(), version: d.permissionsVersion + 1 };
          db.save();
        }
        return HttpResponse.json({ code: entry[0], description: entry[1], roleCodes: tenantRoles(tenant).filter((r) => effectivePerms(tenant, r.code).includes(params.permission)).map((r) => r.code) });
      }),
    ),
  ),
  http.get(
    `${API}/admin/roles/:code`,
    withAuth<{ code: string }>(({ tenant, user, params }) => {
      if (!canRoles(user)) return denied();
      const d = roleDetail(tenant, params.code);
      return d instanceof Response ? d : HttpResponse.json(d);
    }),
  ),
  http.post(
    `${API}/admin/roles`,
    withAuth(async ({ tenant, user, request }) => {
      if (!canRoles(user, true)) return denied();
      const b = await body(request);
      const label = str(b.label);
      if (!label) return invalid("HTTP_400", "Enter a name for the role.");
      if (labelTaken(tenant, label)) return problem(409, "IDENTITY_ROLE_NAME_TAKEN", "A role with this name already exists.");
      if (str(b.copyFrom) && !tenantRoles(tenant).some((r) => r.code === b.copyFrom)) return problem(404, "IDENTITY_ROLE_NOT_FOUND", "Role not found.");
      const code = `CUSTOM_${newId().replace(/-/g, "").slice(0, 12).toUpperCase()}`;
      (tenant.customRoles ??= []).push({ code, label, description: str(b.description), version: 0 });
      (tenant.rolePermissions ??= {})[code] = { codes: str(b.copyFrom) ? [...effectivePerms(tenant, String(b.copyFrom))] : [], version: 1 };
      db.save();
      return HttpResponse.json(roleDetail(tenant, code), { status: 201 });
    }),
  ),
  http.put(
    `${API}/admin/roles/:code`,
    withAuth<{ code: string }>(async ({ tenant, user, params, request }) => {
      if (!canRoles(user, true)) return denied();
      const role = (tenant.customRoles ?? []).find((r) => r.code === params.code && !r.archived);
      if (!role) return tenantRoles(tenant).some((r) => r.code === params.code) ? problem(409, "IDENTITY_ROLE_NOT_EDITABLE", "MENO's default roles keep their names. Create your own role to use another name.") : problem(404, "IDENTITY_ROLE_NOT_FOUND", "Role not found.");
      const b = await body(request);
      if (ifMatchOf(request) !== role.version) return conflict();
      if (labelTaken(tenant, String(b.label ?? ""), role.code)) return problem(409, "IDENTITY_ROLE_NAME_TAKEN", "A role with this name already exists.");
      Object.assign(role, { label: String(b.label).trim(), description: str(b.description), version: role.version + 1 });
      db.save();
      return HttpResponse.json(roleDetail(tenant, role.code));
    }),
  ),
  http.put(
    `${API}/admin/roles/:code/permissions`,
    withAuth<{ code: string }>(async ({ tenant, user, params, request }) => {
      if (!canRoles(user, true)) return denied();
      const d = roleDetail(tenant, params.code);
      if (d instanceof Response) return d;
      if (d.locked) return problem(409, "IDENTITY_ROLE_LOCKED", `${d.label} always has every permission, so it can't be changed.`);
      const b = await body(request);
      if (ifMatchOf(request) !== d.permissionsVersion) return conflict();
      (tenant.rolePermissions ??= {})[params.code] = { codes: Array.isArray(b.permissionCodes) ? (b.permissionCodes as string[]) : [], version: d.permissionsVersion + 1 };
      db.save();
      return HttpResponse.json(roleDetail(tenant, params.code));
    }),
  ),
  http.post(
    `${API}/admin/roles/:code/reset`,
    withAuth<{ code: string }>(({ tenant, user, params }) => {
      if (!canRoles(user, true)) return denied();
      const d = roleDetail(tenant, params.code);
      if (d instanceof Response) return d;
      if (d.custom) return problem(409, "IDENTITY_ROLE_NOT_EDITABLE", "Only MENO's default roles can be reset.");
      delete tenant.rolePermissions?.[params.code];
      db.save();
      return HttpResponse.json(roleDetail(tenant, params.code));
    }),
  ),
  http.delete(
    `${API}/admin/roles/:code`,
    withAuth<{ code: string }>(({ tenant, user, params }) => {
      if (!canRoles(user, true)) return denied();
      const role = (tenant.customRoles ?? []).find((r) => r.code === params.code && !r.archived);
      if (!role) return problem(409, "IDENTITY_ROLE_NOT_EDITABLE", "MENO's default roles can't be removed.");
      if (holders(tenant, role.code).activeUsers > 0) return problem(409, "IDENTITY_ROLE_IN_USE", "People still have this role or are invited with it. Give them another role first.");
      role.archived = true;
      db.save();
      return new HttpResponse(null, { status: 204 });
    }),
  ),
];

// ---------------------------------------------------------------- import centre (imports ImportController, PLT-16 / ADM-06)
// Jobs live in sessionStorage so a reload keeps them. The check and the import take a moment (like the real worker), so
// the screen's polling is exercised: a job's status is worked out from the time since it was uploaded / approved.
type MockImportRow = { rowNumber: number; values: Record<string, string>; errors: { field: string; code: string; message: string }[] };
type MockImportJob = {
  id: string; type?: string; originalName: string; rows: MockImportRow[]; warnings: string[]; createdAtMs: number; approvedAtMs?: number; discarded?: boolean;
  rerunOf?: string; version: number; userId: string; tenantId: string; createMissing?: boolean; source?: string;
};
/** CAT-29 in the mock: manufacturer names (lower case) the business already has. */
const knownMakers = () => new Set(allMakers().map((m) => m.name.toLowerCase()));
const IMPORT_KEY = "meno.mock-imports.v1";
const IMPORT_CHECK_MS = 1200;
const IMPORT_COMMIT_MS = 1000;
const IMPORT_MAX_BYTES = 5 * 1024 * 1024;
const IMPORT_MAX_ROWS = 5000;
const ITEM_IMPORT_COLUMNS = [
  { key: "manufacturerName", label: "Manufacturer", required: false, help: "Must be in your manufacturers, or switch on creating missing ones.", example: "Example Pharma Ltd" },
  { key: "name", label: "Medicine name", required: true, help: "The name as printed on the pack.", example: "Paracetamol 500 mg" },
  { key: "dosage_form", label: "Dosage form", required: false, help: "Tablet, syrup, injection and so on.", example: "Tablet" },
  { key: "pack_size", label: "Pack size", required: false, help: "Units in one pack.", example: "15" },
  { key: "hsn_code", label: "HSN code", required: false, help: "4, 6 or 8 digits.", example: "30049099" },
  { key: "mrp", label: "MRP", required: false, help: "Maximum retail price of one pack.", example: "32.50" },
];
const SUPPLIER_IMPORT_COLUMNS = [
  { key: "name", label: "Supplier name", required: true, help: "The firm's name. Up to 200 characters; must be new.", example: "Example Distributors" },
  { key: "code", label: "Code", required: false, help: "Your own supplier code. Letters, digits, / _ - only; must be new.", example: "SUP001" },
  { key: "printName", label: "Print name", required: false, help: "Shown on documents if different from the name.", example: "" },
  { key: "gstin", label: "GSTIN", required: false, help: "15 characters. Leave empty for an unregistered supplier.", example: "33ABCDE1234F1Z5" },
  { key: "stateCode", label: "State code", required: false, help: "2 digit GST state code, for example 33. Taken from the GSTIN when that is given.", example: "33" },
  { key: "phone", label: "Phone", required: false, help: "10 digit mobile number starting with 6 to 9.", example: "9876543210" },
  { key: "creditDays", label: "Credit days", required: false, help: "Days of credit the supplier gives. 0 or more.", example: "30" },
];
const CUSTOMER_IMPORT_COLUMNS = [
  { key: "name", label: "Customer name", required: true, help: "The person's or firm's name. Up to 200 characters; must be new.", example: "Example Customer" },
  { key: "code", label: "Code", required: false, help: "Your own customer code. Letters, digits, / _ - only; must be new.", example: "CUS001" },
  { key: "printName", label: "Print name", required: false, help: "Shown on documents if different from the name.", example: "" },
  { key: "type", label: "Type", required: false, help: "Customer (walk-in or regular) or Retailer. Empty means Customer.", example: "Customer" },
  { key: "gstin", label: "GSTIN", required: false, help: "15 characters. Leave empty for an unregistered customer.", example: "33ABCDE1234F1Z5" },
  { key: "stateCode", label: "State code", required: false, help: "2 digit GST state code, for example 33. Taken from the GSTIN when that is given.", example: "33" },
  { key: "phone", label: "Phone", required: false, help: "10 digit mobile number starting with 6 to 9.", example: "9876543210" },
  { key: "creditDays", label: "Credit days", required: false, help: "Days of credit you give. 0 or more.", example: "0" },
];
const OPENING_STOCK_IMPORT_COLUMNS = [
  { key: "itemCode", label: "Medicine code", required: true, help: "The code of an active medicine.", example: "MED001" },
  { key: "branchCode", label: "Branch code", required: false, help: "The branch's code. Empty is fine when you have one branch.", example: "MAIN" },
  { key: "batchNo", label: "Batch number", required: true, help: "Up to 40 characters, as printed on the strip.", example: "B2401" },
  { key: "expiry", label: "Expiry", required: true, help: "MM/YYYY or YYYY-MM-DD: the last day of that month.", example: "12/2027" },
  { key: "mrp", label: "MRP", required: true, help: "Rupees per pack, above 0, up to 2 decimals.", example: "45.50" },
  { key: "purchaseRate", label: "Purchase rate", required: false, help: "Rupees per pack you paid. Used for stock value.", example: "32.00" },
  { key: "quantity", label: "Quantity", required: true, help: "Packs in stock (a part pack as a decimal), above 0, up to 4 decimals.", example: "120" },
];
const OPENING_BALANCE_IMPORT_COLUMNS = [
  { key: "partyType", label: "Type", required: true, help: "Supplier, Customer or Retailer.", example: "Supplier" },
  { key: "code", label: "Code", required: false, help: "The party's code. Use this or the name.", example: "SUP001" },
  { key: "name", label: "Name", required: false, help: "The party's exact name, if there is no code.", example: "Example Distributors" },
  { key: "amount", label: "Amount", required: true, help: "Rupees, above 0, up to 2 decimals.", example: "12500.50" },
  { key: "side", label: "Dr or Cr", required: true, help: "Dr: they owe you. Cr: you owe them.", example: "Cr" },
];
const OPENING_BILL_IMPORT_COLUMNS = [
  { key: "partyType", label: "Type", required: true, help: "Supplier, Customer or Retailer.", example: "Supplier" },
  { key: "code", label: "Code", required: false, help: "The party's code. Use this or the name.", example: "SUP001" },
  { key: "name", label: "Name", required: false, help: "The party's exact name, if there is no code.", example: "Example Distributors" },
  { key: "billNo", label: "Bill number", required: true, help: "Up to 40 characters, as on the bill.", example: "INV/24-25/0123" },
  { key: "billDate", label: "Bill date", required: true, help: "YYYY-MM-DD or DD/MM/YYYY, not in the future.", example: "15/03/2026" },
  { key: "dueDate", label: "Due date", required: false, help: "YYYY-MM-DD or DD/MM/YYYY. Empty: the bill date.", example: "14/04/2026" },
  { key: "amount", label: "Amount", required: true, help: "Rupees still unpaid, above 0, up to 2 decimals.", example: "12500.50" },
];
const LEDGER_OPENING_IMPORT_COLUMNS = [
  { key: "code", label: "Code", required: true, help: "Up to 20 letters, digits or . _ / -.", example: "CASH" },
  { key: "name", label: "Name", required: true, help: "The account's name, up to 120 characters.", example: "Cash in hand" },
  { key: "kind", label: "Group", required: true, help: "Asset, Liability, Capital and reserves, Income or Expense.", example: "Asset" },
  { key: "amount", label: "Amount", required: true, help: "Rupees, above 0, up to 2 decimals.", example: "25000.00" },
  { key: "side", label: "Dr or Cr", required: true, help: "Dr: debit balance. Cr: credit balance.", example: "Dr" },
];
const IMPORT_TYPES: Record<string, { label: string; permission: string; columns: typeof ITEM_IMPORT_COLUMNS }> = {
  items: { label: "Medicines", permission: "catalog.item.manage", columns: ITEM_IMPORT_COLUMNS },
  suppliers: { label: "Suppliers", permission: "party.supplier.create", columns: SUPPLIER_IMPORT_COLUMNS },
  customers: { label: "Customers", permission: "party.customer.create", columns: CUSTOMER_IMPORT_COLUMNS },
  "opening_stock": { label: "Opening stock", permission: "inventory.opening.manage", columns: OPENING_STOCK_IMPORT_COLUMNS },
  "ledger_openings": { label: "Ledger opening balances", permission: "accounting.opening.manage", columns: LEDGER_OPENING_IMPORT_COLUMNS },
  "opening_bills": { label: "Outstanding bills", permission: "party.opening.manage", columns: OPENING_BILL_IMPORT_COLUMNS },
  "opening_balances": { label: "Opening balances", permission: "party.opening.manage", columns: OPENING_BALANCE_IMPORT_COLUMNS },
};
const jobType = (job: { type?: string }) => job.type ?? "items";
const loadImportJobs = (): MockImportJob[] => {
  try {
    return JSON.parse(sessionStorage.getItem(IMPORT_KEY) ?? "[]") as MockImportJob[];
  } catch {
    return [];
  }
};
let importJobs: MockImportJob[] | null = null;
const jobsOf = () => (importJobs ??= loadImportJobs());
const saveJobs = () => {
  try {
    sessionStorage.setItem(IMPORT_KEY, JSON.stringify(jobsOf()));
  } catch {
    /* storage blocked: the mock keeps working in memory */
  }
};
const canViewImports = (u: MockUser) => permissionsOf(u).includes("imports.job.view");
const canManageImports = (u: MockUser, type = "items") => permissionsOf(u).includes("imports.job.manage") && permissionsOf(u).includes(IMPORT_TYPES[type]?.permission ?? "");
const normKey = (v: string) => v.toLowerCase().replace(/[^a-z0-9]/g, "");
/** Comma separated text with "quoted, cells"; enough for the mock's own template and test files. */
function parseCsv(text: string): string[][] {
  const out: string[][] = [];
  let row: string[] = [];
  let cell = "";
  let quoted = false;
  const src = text.replace(/^﻿/, "");
  for (let i = 0; i < src.length; i++) {
    const c = src[i]!;
    if (quoted) {
      if (c === '"' && src[i + 1] === '"') {
        cell += '"';
        i++;
      } else if (c === '"') quoted = false;
      else cell += c;
    } else if (c === '"') quoted = true;
    else if (c === ",") {
      row.push(cell);
      cell = "";
    } else if (c === "\n" || c === "\r") {
      if (c === "\r" && src[i + 1] === "\n") i++;
      row.push(cell);
      out.push(row);
      row = [];
      cell = "";
    } else cell += c;
  }
  if (cell !== "" || row.length > 0) {
    row.push(cell);
    out.push(row);
  }
  return out.filter((r) => r.some((c) => c.trim() !== ""));
}
const csvCell = (v: string) => (/[",\n\r]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v);
function validateSupplierRow(values: Record<string, string>, seen: Set<string>): MockImportRow["errors"] {
  const errors: MockImportRow["errors"] = [];
  const name = (values.name ?? "").trim().replace(/\s+/g, " ");
  if (!name) errors.push({ field: "name", code: "NOT_BLANK", message: "Supplier name is required." });
  else if (seen.has(name.toLowerCase())) errors.push({ field: "name", code: "IMPORTS_DUPLICATE_IN_FILE", message: "This supplier appears more than once in the file." });
  seen.add(name.toLowerCase());
  if (values.code && !/^[A-Za-z0-9/_-]{1,30}$/.test(values.code)) errors.push({ field: "code", code: "PATTERN", message: "Code can use letters, digits, / _ - only, up to 30 characters." });
  if (values.gstin && !/^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/.test(values.gstin.toUpperCase())) errors.push({ field: "gstin", code: "PATTERN", message: "Enter a valid 15 character GSTIN." });
  if (values.stateCode && !/^[0-9]{2}$/.test(values.stateCode)) errors.push({ field: "stateCode", code: "PATTERN", message: "State code is the 2 digit GST state code, for example 33." });
  if (values.phone && !/^[6-9][0-9]{9}$/.test(values.phone)) errors.push({ field: "phone", code: "PATTERN", message: "Enter a 10 digit mobile number starting with 6 to 9." });
  if (values.creditDays && !/^[0-9]{1,4}$/.test(values.creditDays)) errors.push({ field: "creditDays", code: "PATTERN", message: "Credit days is a whole number from 0 to 9999." });
  return errors;
}
/** Customer / Retailer from the Type column; empty means Customer, anything else is undefined. */
const importCustomerType = (v: string | undefined): "CUSTOMER" | "RETAILER" | undefined => {
  const t = (v ?? "").trim().toLowerCase();
  return t === "" || t === "customer" ? "CUSTOMER" : t === "retailer" ? "RETAILER" : undefined;
};
function validateCustomerRow(values: Record<string, string>, seen: Set<string>): MockImportRow["errors"] {
  const errors: MockImportRow["errors"] = [];
  const kind = importCustomerType(values.type);
  if (!kind) errors.push({ field: "type", code: "PARTY_TYPE_INVALID", message: "Type must be Customer or Retailer, or left empty." });
  const name = (values.name ?? "").trim().replace(/\s+/g, " ");
  if (!name) errors.push({ field: "name", code: "NOT_BLANK", message: "Customer name is required." });
  else if (kind && seen.has(`n:${kind}:${name.toLowerCase()}`)) errors.push({ field: "name", code: "IMPORTS_DUPLICATE_IN_FILE", message: "This customer appears more than once in the file." });
  if (name && kind) seen.add(`n:${kind}:${name.toLowerCase()}`);
  if (values.code && !/^[A-Za-z0-9/_-]{1,30}$/.test(values.code)) errors.push({ field: "code", code: "PATTERN", message: "Code can use letters, digits, / _ - only, up to 30 characters." });
  else if (values.code && seen.has(`c:${values.code.toLowerCase()}`)) errors.push({ field: "code", code: "IMPORTS_DUPLICATE_IN_FILE", message: "This code appears more than once in the file." });
  if (values.code) seen.add(`c:${values.code.toLowerCase()}`);
  if (values.gstin && !/^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/.test(values.gstin.toUpperCase())) errors.push({ field: "gstin", code: "PATTERN", message: "Enter a valid 15 character GSTIN." });
  else if (values.gstin && kind && seen.has(`g:${kind}:${values.gstin.toUpperCase()}`)) errors.push({ field: "gstin", code: "IMPORTS_DUPLICATE_IN_FILE", message: "This GSTIN appears more than once in the file." });
  if (values.gstin && kind) seen.add(`g:${kind}:${values.gstin.toUpperCase()}`);
  if (values.stateCode && !/^[0-9]{2}$/.test(values.stateCode)) errors.push({ field: "stateCode", code: "PATTERN", message: "State code is the 2 digit GST state code, for example 33." });
  if (values.phone && !/^[6-9][0-9]{9}$/.test(values.phone)) errors.push({ field: "phone", code: "PATTERN", message: "Enter a 10 digit mobile number starting with 6 to 9." });
  if (values.creditDays && !/^[0-9]{1,4}$/.test(values.creditDays)) errors.push({ field: "creditDays", code: "PATTERN", message: "Credit days is a whole number from 0 to 9999." });
  return errors;
}
function validateImportRow(type: string, values: Record<string, string>, seen: Set<string>): MockImportRow["errors"] {
  if (type === "suppliers") return validateSupplierRow(values, seen);
  if (type === "customers") return validateCustomerRow(values, seen);
  const errors: MockImportRow["errors"] = [];
  const name = (values.name ?? "").trim();
  if (!name) errors.push({ field: "name", code: "CATALOG_ITEM_NAME_REQUIRED", message: "Enter the medicine name." });
  else if (seen.has(name.toLowerCase())) errors.push({ field: "name", code: "IMPORTS_DUPLICATE_IN_FILE", message: "This medicine appears more than once in the file." });
  seen.add(name.toLowerCase());
  if (values.mrp && !/^\d+(\.\d{1,2})?$/.test(values.mrp.trim())) errors.push({ field: "mrp", code: "CATALOG_ITEM_MRP_INVALID", message: "MRP must be an amount like 32.50." });
  if (values.hsn_code && !/^(\d{4}|\d{6}|\d{8})$/.test(values.hsn_code.trim())) errors.push({ field: "hsn_code", code: "CATALOG_ITEM_HSN_INVALID", message: "HSN code must be 4, 6 or 8 digits." });
  return errors;
}
/** Reads a file into rows, or the Problem answer for a file that can never work. */
async function readImportFile(type: string, file: File, source?: string): Promise<{ rows: MockImportRow[]; warnings: string[] } | Response> {
  if (file.size === 0) return problem(400, "IMPORTS_FILE_EMPTY", "This file has no rows to import.");
  if (file.size > IMPORT_MAX_BYTES) return problem(400, "FILES_TOO_LARGE", "This file is too large.");
  if (!/\.csv$/i.test(file.name)) return problem(400, "FILES_TYPE_NOT_ALLOWED", "Upload a CSV file.");
  const grid = parseCsv(await file.text());
  const [head, ...body] = grid;
  if (!head) return problem(400, "IMPORTS_FILE_EMPTY", "This file has no rows to import.");
  const columns = IMPORT_TYPES[type]?.columns ?? ITEM_IMPORT_COLUMNS;
  const aliases = (source && IMPORT_SOURCE_ALIASES[source]) || {};
  const map = head.map((h) => columns.find((c) => normKey(c.key) === normKey(h) || normKey(c.label) === normKey(h))?.key ?? Object.entries(aliases).find(([a, key]) => normKey(a) === normKey(h) && columns.some((c) => c.key === key))?.[1]);
  const missing = columns.filter((c) => c.required && !map.includes(c.key));
  if (missing.length > 0) return problem(400, "IMPORTS_COLUMNS_MISSING", `The file is missing the column ${missing.map((c) => c.label).join(", ")}.`);
  if (body.length === 0) return problem(400, "IMPORTS_FILE_EMPTY", "This file has no rows to import.");
  if (body.length > IMPORT_MAX_ROWS) return problem(400, "IMPORTS_TOO_MANY_ROWS", "This file has too many rows.");
  const warnings = head.filter((_, i) => !map[i]).map((h) => `The column "${h}" is not used and was ignored.`);
  const seen = new Set<string>();
  const rows = body.map((cells, i) => {
    const values: Record<string, string> = {};
    map.forEach((key, c) => key && (values[key] = (cells[c] ?? "").trim()));
    return { rowNumber: i + 2, values, errors: validateImportRow(type, values, seen) };
  });
  return { rows, warnings };
}
function importJobView(job: MockImportJob) {
  const now = Date.now();
  const checked = now - job.createdAtMs >= IMPORT_CHECK_MS;
  let status: string = job.discarded ? "DISCARDED" : now - job.createdAtMs < IMPORT_CHECK_MS / 2 ? "UPLOADED" : checked ? "VALIDATED" : "VALIDATING";
  if (job.approvedAtMs) status = now - job.approvedAtMs >= IMPORT_COMMIT_MS ? "COMPLETED" : "COMMITTING";
  const known = status !== "UPLOADED" && status !== "VALIDATING";
  const valid = job.rows.filter((r) => r.errors.length === 0).length;
  return {
    id: job.id, type: jobType(job), typeLabel: IMPORT_TYPES[jobType(job)]?.label ?? "Import", status, originalName: job.originalName,
    totalRows: job.rows.length, validRows: known ? valid : 0, errorRows: known ? job.rows.length - valid : 0, createdRows: status === "COMPLETED" ? valid : 0,
    createMissing: job.createMissing ?? false,
    source: job.source ?? null,
    newMasters: known && job.createMissing ? Object.values(job.rows.filter((r) => r.errors.length === 0 && r.values.manufacturerName && !knownMakers().has(r.values.manufacturerName.toLowerCase())).reduce<Record<string, { kind: string; name: string; rows: number }>>((all, r) => {
      const name = r.values.manufacturerName!;
      const entry = (all[name.toLowerCase()] ??= { kind: "MANUFACTURER", name, rows: 0 });
      entry.rows += 1;
      return all;
    }, {})) : [],
    rerunOf: job.rerunOf, startedAt: new Date(job.createdAtMs).toISOString(), finishedAt: known ? new Date(job.createdAtMs + IMPORT_CHECK_MS).toISOString() : undefined,
    message: undefined, warnings: known ? job.warnings : [], createdAt: new Date(job.createdAtMs).toISOString(), createdBy: job.userId,
    updatedAt: new Date(job.approvedAtMs ?? job.createdAtMs).toISOString(), version: job.version,
  };
}
type ImportJobStatusView = ReturnType<typeof importJobView>;
const jobHeaders = (v: ImportJobStatusView) => ({ ETag: `"${v.version}"` });
const importRowView = (r: MockImportRow, status: "VALID" | "ERROR" | "CREATED") => ({
  rowNumber: r.rowNumber, status, values: r.values, field: r.errors[0]?.field, code: r.errors[0]?.code, message: r.errors[0]?.message, errors: r.errors,
});
const findJob = (id: string, user: MockUser) => jobsOf().find((j) => j.id === id && j.tenantId === user.tenantId);
const jobNotFound = () => problem(404, "IMPORTS_JOB_NOT_FOUND", "We couldn't find this import.");
const stateConflict = (message: string) => problem(409, "IMPORTS_STATE_CONFLICT", message);
const IMPORT_SOURCES = [["marg", "Marg ERP"], ["tally", "TallyPrime"], ["busy", "BUSY"], ["vyapar", "Vyapar"], ["gofrugal", "GoFrugal"]] as const;
/** Header names of one source in the mock: just enough to show the feature. The server holds the real list. */
const IMPORT_SOURCE_ALIASES: Record<string, Record<string, string>> = { marg: { "item name": "name", company: "manufacturerName", "salt name": "genericName", hsn: "hsnCode" } };
const complianceGateHandlers = [
  http.post(`${API}/compliance/prescription-gate/check`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("compliance.prescription.link")) return denied();
    const body = (await request.json()) as { itemIds?: string[]; prescriptionId?: string };
    const ids = body.itemIds ?? [];
    if (ids.length === 0) return problem(400, "HTTP_400", "Bad request.");
    // The first medicine of the sale is the one that needs a prescription; the prescription given satisfies the check.
    const first = { itemId: ids[0], itemName: "Synthetic Tablet", scheduleCode: "H" };
    return HttpResponse.json({ required: true, satisfied: Boolean(body.prescriptionId), problemCode: null, problem: null, requirements: [first], unconfirmed: [], validityDays: null });
  })),
];
// Outstanding bills and ledger openings are offered only when the business switched them on (R-59).
const SWITCHED_IMPORT_TYPES = ["opening_bills", "ledger_openings"];
const importHandlers = [
  http.get(`${API}/accounting/opening-balance-check`, withAuth(({ user }) => (permissionsOf(user).includes("accounting.opening.view") || permissionsOf(user).includes("accounting.opening.manage") ? HttpResponse.json({ ledgerAccounts: { debit: "0.0000", credit: "0.0000" }, parties: { debit: "0.0000", credit: "0.0000" }, total: { debit: "0.0000", credit: "0.0000" }, difference: "0.0000", differenceSide: "NIL", balanced: true, anyRecorded: false }) : denied()))),
  http.get(`${API}/imports/sources`, withAuth(({ tenant, user }) => {
    if (!canViewImports(user)) return denied();
    const on = tenant.settings["imports.sources_enabled"] === "true";
    return HttpResponse.json({ enabled: on, items: on ? IMPORT_SOURCES.map(([code, label]) => ({ code, label })) : [] });
  })),
  http.get(`${API}/imports/types`, withAuth(({ tenant, user }) => (canViewImports(user) ? HttpResponse.json(Object.entries(IMPORT_TYPES).filter(([type]) => !SWITCHED_IMPORT_TYPES.includes(type) || tenant.settings["imports.opening_ledger_enabled"] === "true").map(([type, t]) => ({ type, label: t.label, columns: t.columns, maxFileBytes: IMPORT_MAX_BYTES, maxRows: IMPORT_MAX_ROWS, permission: t.permission, allowed: permissionsOf(user).includes(t.permission), canCreateMasters: type === "items" }))) : denied()))),
  http.get(
    `${API}/imports/types/:type/template`,
    withAuth(({ user, params }) => {
      if (!canViewImports(user)) return denied();
      const columns = IMPORT_TYPES[String(params.type)]?.columns;
      if (!columns) return problem(404, "IMPORTS_TYPE_UNKNOWN", "We don't know this kind of import.");
      const csv = `${columns.map((c) => csvCell(c.label)).join(",")}\n${columns.map((c) => csvCell(c.example)).join(",")}\n`;
      return new HttpResponse(csv, { headers: { "Content-Type": "text/csv; charset=utf-8" } });
    }),
  ),
  http.get(
    `${API}/imports`,
    withAuth(({ user, request }) => {
      if (!canViewImports(user)) return denied();
      const p = new URL(request.url).searchParams;
      const all = jobsOf().filter((j) => j.tenantId === user.tenantId).map(importJobView).filter((j) => (!p.get("type") || j.type === p.get("type")) && (!p.get("status") || j.status === p.get("status"))).reverse();
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.post(
    `${API}/imports`,
    withAuth(async ({ user, tenant, request }) => {
      const form = await request.formData();
      const file = form.get("file");
      const type = String(form.get("type") ?? "");
      if (!IMPORT_TYPES[type]) return problem(400, "IMPORTS_TYPE_UNKNOWN", "We don't know this kind of import.");
      if (!canManageImports(user, type)) return denied();
      if (!(file instanceof File)) return problem(400, "IMPORTS_FILE_EMPTY", "Choose a file to upload.");
      const source = String(form.get("source") ?? "");
      if (source && tenant.settings["imports.sources_enabled"] !== "true") return problem(400, "IMPORTS_SOURCE_OFF", "Importing files from other software is not switched on for this business.");
      if (source && !IMPORT_SOURCES.some(([code]) => code === source)) return problem(400, "IMPORTS_SOURCE_UNKNOWN", "We can't read files from this software.");
      const read = await readImportFile(type, file, source || undefined);
      if (read instanceof Response) return read;
      const createMissing = type === "items" && form.get("createMissing") === "true";
      if (type === "items" && !createMissing) {
        const makers = knownMakers();
        for (const r of read.rows) {
          const maker = r.values.manufacturerName;
          if (maker && !makers.has(maker.toLowerCase())) r.errors.push({ field: "manufacturerName", code: "CATALOG_MANUFACTURER_UNKNOWN", message: `There is no manufacturer named "${maker}".` });
        }
      }
      const job: MockImportJob = { id: newId(), type, originalName: file.name, ...read, createdAtMs: Date.now(), version: 0, userId: user.id, tenantId: user.tenantId, createMissing, source: source || undefined };
      jobsOf().push(job);
      saveJobs();
      const view = importJobView(job);
      return HttpResponse.json(view, { status: 202, headers: jobHeaders(view) });
    }),
  ),
  http.get(
    `${API}/imports/:id`,
    withAuth(({ user, params }) => {
      if (!canViewImports(user)) return denied();
      const job = findJob(String(params.id), user);
      if (!job) return jobNotFound();
      const view = importJobView(job);
      return HttpResponse.json(view, { headers: jobHeaders(view) });
    }),
  ),
  http.get(
    `${API}/imports/:id/rows`,
    withAuth(({ user, params, request }) => {
      if (!canViewImports(user)) return denied();
      const job = findJob(String(params.id), user);
      if (!job) return jobNotFound();
      const p = new URL(request.url).searchParams;
      const done = importJobView(job).status === "COMPLETED";
      const all = job.rows.map((r) => importRowView(r, r.errors.length > 0 ? "ERROR" : done ? "CREATED" : "VALID")).filter((r) => !p.get("status") || r.status === p.get("status"));
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.get(
    `${API}/imports/:id/errors`,
    withAuth(({ user, params }) => {
      if (!canViewImports(user)) return denied();
      const job = findJob(String(params.id), user);
      if (!job) return jobNotFound();
      const columns = IMPORT_TYPES[jobType(job)]?.columns ?? ITEM_IMPORT_COLUMNS;
      const lines = job.rows.filter((r) => r.errors.length > 0).map((r) => [...columns.map((c) => csvCell(r.values[c.key] ?? "")), csvCell(r.errors.map((e) => e.message).join(" "))].join(","));
      const csv = `${[...columns.map((c) => csvCell(c.label)), "error"].join(",")}\n${lines.join("\n")}\n`;
      return new HttpResponse(`﻿${csv}`, { headers: { "Content-Type": "text/csv; charset=utf-8" } });
    }),
  ),
  http.post(
    `${API}/imports/:id/approve`,
    withAuth(({ user, params, request }) => {
      const job = findJob(String(params.id), user);
      if (!canManageImports(user, job ? jobType(job) : "items")) return denied();
      if (!job) return jobNotFound();
      const now = importJobView(job);
      if (now.status === "COMPLETED") return HttpResponse.json(now, { headers: jobHeaders(now) });
      if (now.status === "COMMITTING") return HttpResponse.json(now, { status: 202, headers: jobHeaders(now) });
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== job.version) return conflict();
      if (now.status !== "VALIDATED") return stateConflict("This import isn't ready to be approved.");
      if (now.validRows === 0) return problem(409, "IMPORTS_NO_VALID_ROWS", "There are no valid rows to import.");
      job.approvedAtMs = Date.now();
      job.version += 1;
      saveJobs();
      const view = importJobView(job);
      return HttpResponse.json(view, { status: 202, headers: jobHeaders(view) });
    }),
  ),
  http.post(
    `${API}/imports/:id/discard`,
    withAuth(({ user, params, request }) => {
      const job = findJob(String(params.id), user);
      if (!canManageImports(user, job ? jobType(job) : "items")) return denied();
      if (!job) return jobNotFound();
      const now = importJobView(job);
      if (now.status === "DISCARDED") return HttpResponse.json(now, { headers: jobHeaders(now) });
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== job.version) return conflict();
      if (!["UPLOADED", "VALIDATED", "FAILED"].includes(now.status)) return stateConflict("This import can't be discarded now.");
      job.discarded = true;
      job.version += 1;
      saveJobs();
      const view = importJobView(job);
      return HttpResponse.json(view, { headers: jobHeaders(view) });
    }),
  ),
  http.post(
    `${API}/imports/:id/rerun`,
    withAuth(({ user, params }) => {
      const job = findJob(String(params.id), user);
      if (!canManageImports(user, job ? jobType(job) : "items")) return denied();
      if (!job) return jobNotFound();
      const status = importJobView(job).status;
      if (!["VALIDATED", "COMPLETED", "FAILED", "DISCARDED"].includes(status)) return stateConflict("This import can't be run again now.");
      const seen = new Set<string>();
      const rows = job.rows.map((r) => ({ ...r, errors: validateImportRow(jobType(job), r.values, seen) }));
      const next: MockImportJob = { id: newId(), type: jobType(job), originalName: job.originalName, rows, warnings: job.warnings, createdAtMs: Date.now(), version: 0, userId: user.id, tenantId: user.tenantId, rerunOf: job.id };
      jobsOf().push(next);
      saveJobs();
      const view = importJobView(next);
      return HttpResponse.json(view, { status: 202, headers: jobHeaders(view) });
    }),
  ),
];

// ---------------------------------------------------------------- master bulk update (catalog BulkUpdateController, PLT-25)
// Local dev only, over the synthetic medicines above. Jobs live in memory with the medicines. E2E / dev switch, sessionStorage
// "meno.mock.bulk" (one or several, comma separated): "approval" (threshold 1, so two medicines need a second owner), "other-creator" (new jobs are made by
// someone else, so the signed-in owner can approve them), "conflict" (the selection always moved: 409), "too-many" (cap of 1 row).
type MockBulkJob = {
  id: string; number: string; jobNumber: number; entity: string; status: "PENDING_APPROVAL" | "APPLIED" | "REJECTED";
  filter: Record<string, string | undefined>; changes: Record<string, string>; affectedCount: number; rejectReason?: string;
  createdBy: string; createdByName: string; createdAt: string; approvedBy?: string; approvedByName?: string; approvedAt?: string;
  rejectedBy?: string; rejectedByName?: string; rejectedAt?: string; appliedAt?: string; updatedAt: string; version: number; tenantId: string;
};
const BULK_THRESHOLD = 50; // the backend's default (meno.catalog.bulk-update.approval-threshold)
const BULK_MAX_ROWS = 5000;
const BULK_FIELDS = { hsnCode: "hsnCode", brand: "brand", dosageForm: "dosageForm" } as const;
const BULK_OTHER_ID = "00000000-0000-7000-8000-0000000000ee";
const bulkJobs: MockBulkJob[] = [];
/** True when the switch is on; several can be set together, comma separated ("approval,other-creator"). */
const bulkSwitch = (name: string): boolean => {
  try {
    return (sessionStorage.getItem("meno.mock.bulk") ?? "").split(",").includes(name);
  } catch {
    return false;
  }
};
const canBulk = (u: MockUser) => permissionsOf(u).includes("catalog.bulk.update");
const canBulkApprove = (u: MockUser) => permissionsOf(u).includes("catalog.bulk.approve");
const bulkJobView = (j: MockBulkJob) => {
  const { tenantId: _tenant, ...view } = j;
  return view;
};
const bulkHeaders = (j: MockBulkJob) => ({ ETag: `"${j.version}"` });
const bulkNotFound = () => problem(404, "BULK_JOB_NOT_FOUND", "This update doesn't exist.");

/** Field problems as the API words them (errors[].field = changes.<name>). */
function bulkChangeErrors(changes: Record<string, unknown>): { field: string; message: string }[] {
  const out: { field: string; message: string }[] = [];
  const hsn = changes.hsnCode;
  if (typeof hsn === "string" && hsn.trim() && !/^[0-9]{4}([0-9]{2}){0,2}$/.test(hsn.trim())) out.push({ field: "changes.hsnCode", message: "HSN codes have 4, 6 or 8 digits." });
  if (typeof changes.brand === "string" && changes.brand.trim().length > 120) out.push({ field: "changes.brand", message: "Use up to 120 characters." });
  if (typeof changes.dosageForm === "string" && changes.dosageForm.trim().length > 60) out.push({ field: "changes.dosageForm", message: "Use up to 60 characters." });
  return out;
}

/** The medicines a filter matches, with what each would become. Same filter rules as the medicine list. */
function bulkSelect(filter: Record<string, string | undefined>, changes: Record<string, string>) {
  const q = (filter.q ?? "").trim().toLowerCase();
  const status = filter.status ?? "ACTIVE";
  const matched = mockItems().filter(
    (i) =>
      (!q || `${i.name} ${i.composition} ${i.code ?? ""}`.toLowerCase().includes(q)) &&
      (!filter.manufacturerId || i.manufacturerId === filter.manufacturerId) &&
      (!filter.dosageForm || i.dosageForm.toLowerCase() === filter.dosageForm.toLowerCase()) &&
      (!filter.schedule || (filter.schedule === "NONE" ? !i.schedule : i.schedule === filter.schedule)) &&
      (status === "ALL" || i.active === (status === "ACTIVE")),
  );
  const keys = Object.keys(changes);
  const valueOf = (i: MockItem, k: string): string => String((i as Record<string, unknown>)[BULK_FIELDS[k as keyof typeof BULK_FIELDS]] ?? "");
  const differs = (i: MockItem) => keys.some((k) => valueOf(i, k) !== changes[k]!.trim());
  const changing = matched.filter(differs);
  return { matched, changing, valueOf };
}

/** Checks shared by preview and start; a Response when the request is refused. */
async function bulkParse(request: Request): Promise<{ entity: string; filter: Record<string, string | undefined>; changes: Record<string, string>; expectedCount?: number } | Response> {
  const b = await body(request);
  if (b.entity !== "ITEM") return problem(422, "BULK_ENTITY_NOT_SUPPORTED", "Only medicines can be changed in bulk for now.");
  const changes = (b.changes && typeof b.changes === "object" ? b.changes : {}) as Record<string, unknown>;
  const names = Object.keys(changes);
  if (names.some((n) => !(n in BULK_FIELDS))) return problem(422, "BULK_FIELD_NOT_ALLOWED", "Only HSN code, brand and dosage form can be changed in bulk.");
  if (names.length === 0) return problem(422, "BULK_NOTHING_TO_CHANGE", "Choose at least one field to change.");
  const errs = bulkChangeErrors(changes);
  if (errs.length) return problem(400, "COMMON_VALIDATION_FAILED", "Some details need a fix.", { errors: errs.map((e) => ({ ...e, code: "INVALID" })) });
  const filter = (b.filter && typeof b.filter === "object" ? b.filter : {}) as Record<string, string | undefined>;
  if (filter.q && filter.q.trim().length === 1) return invalid("CATALOG_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
  return { entity: "ITEM", filter, changes: Object.fromEntries(names.map((n) => [n, String(changes[n] ?? "")])), expectedCount: typeof b.expectedCount === "number" ? b.expectedCount : undefined };
}

/** Writes the changes to the medicines and a history line for each (every changed medicine is audited). */
function bulkApply(job: MockBulkJob, user: MockUser): number {
  const { changing, valueOf } = bulkSelect(job.filter, job.changes);
  for (const item of changing) {
    const before: Record<string, unknown> = {};
    const after: Record<string, unknown> = {};
    for (const [k, v] of Object.entries(job.changes)) {
      before[k] = valueOf(item, k) || null;
      after[k] = v.trim() || null;
      (item as Record<string, unknown>)[BULK_FIELDS[k as keyof typeof BULK_FIELDS]] = v.trim() || undefined;
    }
    item.version += 1;
    item.updatedAt = new Date().toISOString();
    const entry: MockHistory = {
      id: `00000000-0000-7000-8000-${String((itemHistory.get(item.id)?.length ?? 0) + 1).padStart(12, "0")}`,
      at: new Date().toISOString(), userName: user.fullName, action: "UPDATE", actionLabel: "Changed", summary: `Changed medicine ${item.name} (${job.number})`, before, after,
    };
    itemHistory.set(item.id, [entry, ...(itemHistory.get(item.id) ?? [])]);
  }
  return changing.length;
}

const bulkHandlers = [
  http.post(
    `${API}/bulk-updates/preview`,
    withAuth(async ({ user, request }) => {
      if (!canBulk(user)) return denied();
      const parsed = await bulkParse(request);
      if (parsed instanceof Response) return parsed;
      const { matched, changing, valueOf } = bulkSelect(parsed.filter, parsed.changes);
      const maxRows = bulkSwitch("too-many") ? 1 : BULK_MAX_ROWS;
      if (changing.length > maxRows) return problem(422, "BULK_TOO_MANY", `More than ${maxRows} medicines match. Narrow the filters and preview again.`);
      const threshold = bulkSwitch("approval") ? 1 : BULK_THRESHOLD;
      const sample = changing.slice(0, 20).map((i) => ({
        id: i.id, name: i.name, code: i.code,
        before: Object.fromEntries(Object.keys(parsed.changes).map((k) => [k, valueOf(i, k)])),
        after: Object.fromEntries(Object.entries(parsed.changes).map(([k, v]) => [k, v.trim()])),
      }));
      return HttpResponse.json({ affectedCount: changing.length, unchangedCount: matched.length - changing.length, approvalRequired: changing.length > threshold, threshold, maxRows, sample });
    }),
  ),
  http.post(
    `${API}/bulk-updates`,
    withAuth(async ({ user, request }) => {
      if (!canBulk(user)) return denied();
      const parsed = await bulkParse(request);
      if (parsed instanceof Response) return parsed;
      const { changing } = bulkSelect(parsed.filter, parsed.changes);
      if (changing.length > (bulkSwitch("too-many") ? 1 : BULK_MAX_ROWS)) return problem(422, "BULK_TOO_MANY", "Too many medicines match. Narrow the filters and preview again.");
      if (bulkSwitch("conflict") || parsed.expectedCount !== changing.length) return problem(409, "BULK_SELECTION_CHANGED", "The medicines changed since the preview. Preview again.");
      const other = bulkSwitch("other-creator");
      const now = new Date().toISOString();
      const job: MockBulkJob = {
        id: newId(), jobNumber: bulkJobs.length + 1, number: `BU-${String(bulkJobs.length + 1).padStart(6, "0")}`, entity: "ITEM", status: "PENDING_APPROVAL",
        filter: parsed.filter, changes: parsed.changes, affectedCount: changing.length,
        createdBy: other ? BULK_OTHER_ID : user.id, createdByName: other ? "Another Owner" : user.fullName, createdAt: now, updatedAt: now, version: 0, tenantId: user.tenantId,
      };
      if (changing.length <= (bulkSwitch("approval") ? 1 : BULK_THRESHOLD)) {
        bulkApply(job, user);
        job.status = "APPLIED";
        job.approvedBy = job.createdBy;
        job.approvedByName = job.createdByName;
        job.approvedAt = now;
        job.appliedAt = now;
      }
      bulkJobs.unshift(job);
      return HttpResponse.json(bulkJobView(job), { status: 201, headers: bulkHeaders(job) });
    }),
  ),
  http.get(
    `${API}/bulk-updates`,
    withAuth(({ user, request }) => {
      if (!canBulk(user)) return denied();
      const p = new URL(request.url).searchParams;
      const status = p.get("status");
      const page = Number(p.get("page") ?? 0);
      const size = Number(p.get("size") ?? 20);
      const all = bulkJobs.filter((j) => j.tenantId === user.tenantId && (!status || j.status === status));
      return HttpResponse.json({ items: all.slice(page * size, page * size + size).map(bulkJobView), page, size, totalItems: all.length, totalPages: Math.ceil(all.length / size) });
    }),
  ),
  http.get(
    `${API}/bulk-updates/:id`,
    withAuth(({ user, params }) => {
      if (!canBulk(user)) return denied();
      const job = bulkJobs.find((j) => j.id === params.id && j.tenantId === user.tenantId);
      return job ? HttpResponse.json(bulkJobView(job), { headers: bulkHeaders(job) }) : bulkNotFound();
    }),
  ),
  http.post(
    `${API}/bulk-updates/:id/approve`,
    withAuth(({ user, params, request }) => {
      if (!canBulkApprove(user)) return denied();
      const job = bulkJobs.find((j) => j.id === params.id && j.tenantId === user.tenantId);
      if (!job) return bulkNotFound();
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== job.version) return conflict();
      if (job.status !== "PENDING_APPROVAL") return problem(409, "BULK_JOB_NOT_PENDING", "This update was already decided.");
      if (job.createdBy === user.id) return problem(422, "BULK_SELF_APPROVAL_NOT_ALLOWED", "You started this update, so another owner has to approve it.");
      if (bulkSwitch("conflict")) return problem(409, "BULK_SELECTION_CHANGED", "The medicines changed since the preview. Preview again.");
      const now = new Date().toISOString();
      job.affectedCount = bulkApply(job, user);
      Object.assign(job, { status: "APPLIED", approvedBy: user.id, approvedByName: user.fullName, approvedAt: now, appliedAt: now, updatedAt: now, version: job.version + 1 });
      return HttpResponse.json(bulkJobView(job), { headers: bulkHeaders(job) });
    }),
  ),
  http.post(
    `${API}/bulk-updates/:id/reject`,
    withAuth(async ({ user, params, request }) => {
      if (!canBulkApprove(user)) return denied();
      const job = bulkJobs.find((j) => j.id === params.id && j.tenantId === user.tenantId);
      if (!job) return bulkNotFound();
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== job.version) return conflict();
      if (job.status !== "PENDING_APPROVAL") return problem(409, "BULK_JOB_NOT_PENDING", "This update was already decided.");
      const raw = await request.text();
      const reason = raw ? str((JSON.parse(raw) as Json).reason) : undefined;
      if (reason && reason.length > 200) return problem(400, "COMMON_VALIDATION_FAILED", "Some details need a fix.", { errors: [{ field: "reason", code: "SIZE", message: "Use up to 200 characters." }] });
      const now = new Date().toISOString();
      Object.assign(job, { status: "REJECTED", rejectedBy: user.id, rejectedByName: user.fullName, rejectedAt: now, rejectReason: reason, updatedAt: now, version: job.version + 1 });
      return HttpResponse.json(bulkJobView(job), { headers: bulkHeaders(job) });
    }),
  ),
];

// ---- goods received notes (PUR-03): kept in sessionStorage per tenant so a reload keeps them. A note is a record only
// (no stock, no batch). E2E only: sessionStorage "meno.mock.grn" (comma separated) = "error" (every call answers 500),
// "noseries" (create answers 409, no Goods received note series), "branches" (the person works at two branches),
// "conflict" (the next cancel answers 409, stale). Quantities are added as whole thousandths (BigInt), never as JS numbers.
type MockGrnLine = { lineNo: number; itemId: string; itemCode?: string; itemName: string; batchNo: string; mfgDate?: string; expiryDate: string; expired: boolean; mrp: string; receivedQty: string; freeQty: string; shortQty: string; excessQty: string; damagedQty: string; notes?: string };
type MockGrn = { id: string; branchId: string; branchName: string; docNo: string; docDate: string; supplierId: string; supplierName: string; supplierCode?: string; challanNo?: string; challanDate?: string; notes?: string; status: "DRAFT" | "CANCELLED"; lines: MockGrnLine[]; cancelledAt?: string; cancelReason?: string; version: number; createdAt: string; orders?: { id: string; docNo: string }[]; allocations?: { orderLineId: string; qty: string }[] };
type GrnStore = { notes: MockGrn[]; counter: number; keys: Record<string, string> };
const GRN_KEY = "meno.mock-goods-receipts.v1";
const GRN_MAX_LINES = 200;
const GRN_NOTES_MAX = 500;
const GRN_MAX_ORDERS = 20;
const GRN_LINE_NOTES_MAX = 200;
const GRN_CHALLAN_MAX = 40;
const GRN_BATCH_MAX = 30;
const GRN_REASON_MAX = 200;
const GRN_QTY = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
const GRN_MRP = /^(0|[1-9][0-9]{0,5})(\.[0-9]{1,4})?$/;
const grnFlag = (name: string) => {
  try {
    return (sessionStorage.getItem("meno.mock.grn") ?? "").split(",").includes(name);
  } catch {
    return false;
  }
};
const grnStores = (): Record<string, GrnStore> => {
  try {
    return JSON.parse(sessionStorage.getItem(GRN_KEY) ?? "{}") as Record<string, GrnStore>;
  } catch {
    return {};
  }
};
const grnStore = (t: MockTenant) => grnStores()[t.id] ?? { notes: [], counter: 0, keys: {} };
const saveGrnStore = (t: MockTenant, store: GrnStore) => sessionStorage.setItem(GRN_KEY, JSON.stringify({ ...grnStores(), [t.id]: store }));
const grnBranches = (t: MockTenant) => {
  const own = teamBranches(t);
  const base = own.length ? own : [{ id: "00000000-0000-4000-8000-0000000000b1", name: "Main shop", code: "HO", headOffice: true }];
  return grnFlag("branches") && base.length < 2 ? [...base, { id: "00000000-0000-4000-8000-0000000000b2", name: "City branch", code: "CB", headOffice: false }] : base;
};
const grnYear = (iso: string) => {
  const y = Number(iso.slice(0, 4));
  const start = Number(iso.slice(5, 7)) >= FY_START_MONTH ? y : y - 1;
  return `${String(start).slice(-2)}-${String(start + 1).slice(-2)}`;
};
const grnMilli = (v: string | undefined) => {
  const t = (v ?? "").trim();
  if (!GRN_QTY.test(t)) return 0n;
  const [whole = "0", frac = ""] = t.split(".");
  return BigInt(whole) * 1000n + BigInt(frac.padEnd(3, "0"));
};
const grnQty = (m: bigint) => `${m / 1000n}.${String(m % 1000n).padStart(3, "0")}`;
const grnMrp = (v: string) => {
  const [whole = "0", frac = ""] = v.split(".");
  return `${whole}.${frac.padEnd(4, "0")}`;
};
const grnTotal = (n: MockGrn, field: "receivedQty" | "damagedQty") => grnQty(n.lines.reduce((sum, l) => sum + grnMilli(l[field]), 0n));
const grnSummary = (n: MockGrn) => ({ id: n.id, branchId: n.branchId, branchName: n.branchName, docNo: n.docNo, docDate: n.docDate, supplierId: n.supplierId, supplierName: n.supplierName, challanNo: n.challanNo, status: n.status, lineCount: n.lines.length, receivedQty: grnTotal(n, "receivedQty"), damagedQty: grnTotal(n, "damagedQty"), version: n.version });
const grnDetail = (n: MockGrn) => ({
  ...grnSummary(n),
  supplier: { id: n.supplierId, code: n.supplierCode, name: n.supplierName },
  challanDate: n.challanDate,
  notes: n.notes,
  lines: n.lines,
  orders: n.orders ?? [],
  cancelledAt: n.cancelledAt,
  cancelReason: n.cancelReason,
  createdAt: n.createdAt,
});
// Pending = ordered less what live (not cancelled) notes counted against the order line.
const orderLineKey = (o: MockOrder, lineNo: number) => `${o.id}:${lineNo}`;
const pendingOrderLines = (t: MockTenant, orders: MockOrder[]) => {
  const shares = grnStore(t).notes.filter((n) => n.status !== "CANCELLED").flatMap((n) => n.allocations ?? []);
  return orders
    .filter((o) => o.status === "ISSUED")
    .sort((a, b) => a.docDate.localeCompare(b.docDate) || a.docNo.localeCompare(b.docNo))
    .flatMap((o) =>
      o.lines.flatMap((l) => {
        const orderLineId = orderLineKey(o, l.lineNo);
        const got = shares.filter((x) => x.orderLineId === orderLineId).reduce((sum, x) => sum + grnMilli(x.qty), 0n);
        const pending = grnMilli(l.qty) - got;
        if (pending <= 0n) return [];
        return [{ orderLineId, orderId: o.id, orderNo: o.docNo, orderDate: o.docDate, expectedDate: o.expectedDate, supplierId: o.supplierId, supplierName: o.supplierName, branchId: o.branchId, branchName: o.branchName, itemId: l.itemId, itemCode: l.itemCode, itemName: l.itemName, orderedQty: l.qty, receivedQty: grnQty(got), pendingQty: grnQty(pending), rate: l.rate }];
      }),
    );
};
const orderProblem = (status: number, code: string, detail: string) => problem(status, code, detail, { field: "purchaseOrderIds" });
const grnReply = (n: MockGrn, status = 200) => HttpResponse.json(grnDetail(n), { status, headers: { ETag: `"${n.version}"` } });
const grnVersion = (request: Request) => {
  const h = request.headers.get("If-Match");
  return h === null ? null : Number(h.replace(/^W\//, "").replace(/"/g, ""));
};
type GrnLineBody = { itemId?: string; batchNo?: string; mfgDate?: string; expiryDate?: string; mrp?: string; receivedQty?: string; freeQty?: string; shortQty?: string; excessQty?: string; damagedQty?: string; notes?: string };
const goodsReceiptHandlers = [
  http.get(
    `${API}/goods-receipts/options`,
    withAuth(({ user, tenant }) => {
      if (grnFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("purchase.grn.manage")) return denied();
      return HttpResponse.json({ branches: grnBranches(tenant), maxLines: GRN_MAX_LINES, maxOrders: GRN_MAX_ORDERS, notesMaxLength: GRN_NOTES_MAX, lineNotesMaxLength: GRN_LINE_NOTES_MAX, challanNoMaxLength: GRN_CHALLAN_MAX, batchNoMaxLength: GRN_BATCH_MAX, reasonMaxLength: GRN_REASON_MAX, statuses: ["DRAFT", "CANCELLED"] });
    }),
  ),
  http.get(
    `${API}/goods-receipts`,
    withAuth(({ user, tenant, request }) => {
      if (grnFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("purchase.grn.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("PURCHASE_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = p.get("status");
      if (status && !["DRAFT", "CANCELLED"].includes(status)) return invalid("PURCHASE_GRN_STATUS_INVALID", "Status must be one of DRAFT, CANCELLED.");
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("PURCHASE_GRN_DATE_RANGE_INVALID", "The From date must be on or before the To date.");
      const all = grnStore(tenant)
        .notes.filter((n) => (!status || n.status === status) && (!p.get("supplierId") || n.supplierId === p.get("supplierId")) && (!p.get("branchId") || n.branchId === p.get("branchId")) && (!q || `${n.docNo} ${n.challanNo ?? ""} ${n.supplierName}`.toLowerCase().includes(q)) && (!from || n.docDate >= from) && (!to || n.docDate <= to))
        .sort((a, b) => b.docDate.localeCompare(a.docDate) || b.docNo.localeCompare(a.docNo))
        .map(grnSummary);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.get(
    `${API}/goods-receipts/:id`,
    withAuth(({ user, tenant, params }) => {
      if (grnFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("purchase.grn.view")) return denied();
      const n = grnStore(tenant).notes.find((x) => x.id === params.id);
      return n ? grnReply(n) : problem(404, "PURCHASE_GRN_NOT_FOUND", "This goods received note doesn't exist.");
    }),
  ),
  http.post(
    `${API}/goods-receipts`,
    withAuth(async ({ user, tenant, request }) => {
      if (grnFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("purchase.grn.manage")) return denied();
      const store = grnStore(tenant);
      const b = (await request.json()) as { supplierId?: string; branchId?: string; challanNo?: string; challanDate?: string; notes?: string; lines?: GrnLineBody[]; purchaseOrderIds?: string[] };
      const key = request.headers.get("Idempotency-Key");
      const earlier = key ? store.notes.find((n) => n.id === store.keys[key]) : undefined;
      if (earlier) {
        if (earlier.supplierId !== b.supplierId || earlier.lines.length !== (b.lines ?? []).length) return problem(422, "COMMON_IDEMPOTENCY_MISMATCH", "This request was already used for a different goods received note.");
        return grnReply(earlier, 200);
      }
      const lines = b.lines ?? [];
      const docDate = today();
      if (lines.length === 0) return problem(400, "PURCHASE_GRN_LINES_REQUIRED", "Add at least one medicine to the goods received note.", { field: "lines" });
      if (lines.length > GRN_MAX_LINES) return problem(400, "PURCHASE_GRN_TOO_MANY_LINES", `A goods received note can have at most ${GRN_MAX_LINES} lines. Split it into two notes.`, { field: "lines" });
      const seen = new Set<string>();
      for (const [i, l] of lines.entries()) {
        const at = `lines[${i}]`;
        const batch = (l.batchNo ?? "").trim();
        if (!l.itemId) return problem(400, "PURCHASE_GRN_ITEM_REQUIRED", "Choose the medicine.", { field: `${at}.itemId` });
        if (!batch || batch.length > GRN_BATCH_MAX) return problem(400, "PURCHASE_GRN_BATCH_INVALID", `Enter the batch number, up to ${GRN_BATCH_MAX} characters.`, { field: `${at}.batchNo` });
        if (!l.expiryDate) return problem(400, "PURCHASE_GRN_EXPIRY_REQUIRED", "Enter the expiry date.", { field: `${at}.expiryDate` });
        if (l.mfgDate && l.expiryDate <= l.mfgDate) return problem(400, "PURCHASE_GRN_EXPIRY_BEFORE_MFG", "The expiry date must be after the manufacturing date.", { field: `${at}.expiryDate` });
        if (l.mfgDate && l.mfgDate > docDate) return problem(400, "PURCHASE_GRN_MFG_IN_FUTURE", "The manufacturing date can't be after today.", { field: `${at}.mfgDate` });
        if (!GRN_MRP.test(l.mrp ?? "") || !/[1-9]/.test(l.mrp ?? "")) return problem(400, "PURCHASE_GRN_MRP_INVALID", "Enter an MRP above 0 and below 1000000, with up to 4 decimals.", { field: `${at}.mrp` });
        for (const f of ["receivedQty", "freeQty", "shortQty", "excessQty", "damagedQty"] as const) {
          const v = (l[f] ?? "").trim();
          if (v !== "" && !GRN_QTY.test(v)) return problem(400, "PURCHASE_GRN_QTY_INVALID", "Enter a quantity of 0 or more and below 100000, with up to 3 decimals.", { field: `${at}.${f}` });
        }
        const received = grnMilli(l.receivedQty);
        const damaged = grnMilli(l.damagedQty);
        if (received + grnMilli(l.freeQty) + damaged <= 0n) return problem(422, "PURCHASE_GRN_NOTHING_RECEIVED", "Enter a received, free or damaged quantity above 0 for this medicine.", { field: `${at}.receivedQty` });
        if (damaged > received) return problem(422, "PURCHASE_GRN_DAMAGED_EXCEEDS_RECEIVED", "Damaged quantity can't be more than the quantity received.", { field: `${at}.damagedQty` });
        if (grnMilli(l.shortQty) > 0n && grnMilli(l.excessQty) > 0n) return problem(422, "PURCHASE_GRN_SHORT_AND_EXCESS", "A medicine can be short or excess, not both. Clear one of them.", { field: `${at}.excessQty` });
        if ((l.notes ?? "").trim().length > GRN_LINE_NOTES_MAX) return problem(400, "PURCHASE_GRN_NOTES_INVALID", `Notes can be up to ${GRN_LINE_NOTES_MAX} characters.`, { field: `${at}.notes` });
        const dupKey = `${l.itemId}|${batch.toLowerCase()}|${l.expiryDate}`;
        if (seen.has(dupKey)) return problem(422, "PURCHASE_GRN_DUPLICATE_BATCH", "This medicine with the same batch and expiry is already on the note. Add its quantities to that line instead.", { field: `${at}.batchNo` });
        seen.add(dupKey);
      }
      if ((b.challanNo ?? "").trim().length > GRN_CHALLAN_MAX) return problem(400, "PURCHASE_GRN_CHALLAN_NO_INVALID", `The challan / bill number can be up to ${GRN_CHALLAN_MAX} characters.`, { field: "challanNo" });
      if ((b.notes ?? "").trim().length > GRN_NOTES_MAX) return problem(400, "PURCHASE_GRN_NOTES_INVALID", `Notes can be up to ${GRN_NOTES_MAX} characters.`, { field: "notes" });
      if (b.challanDate && b.challanDate > docDate) return problem(400, "PURCHASE_GRN_CHALLAN_DATE_INVALID", "The challan date can't be after today.", { field: "challanDate" });
      const supplier = MOCK_SUPPLIERS.find((m) => m.id === b.supplierId);
      if (!supplier) return problem(404, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
      if (!supplier.active) return problem(422, "PURCHASE_GRN_SUPPLIER_INACTIVE", `${supplier.name} is not active, so you can't receive goods from them.`);
      const branches = grnBranches(tenant);
      const branch = b.branchId ? branches.find((x) => x.id === b.branchId) : branches.length === 1 ? branches[0] : undefined;
      if (b.branchId && !branch) return problem(400, "PURCHASE_GRN_BRANCH_INVALID", "Choose one of the branches you work at.", { field: "branchId" });
      if (!branch) return problem(400, "PURCHASE_GRN_BRANCH_REQUIRED", "Choose the branch the goods arrived at.", { field: "branchId" });
      const built: MockGrnLine[] = [];
      for (const [i, l] of lines.entries()) {
        const item = mockItems().find((x) => x.id === l.itemId);
        const field = `lines[${i}].itemId`;
        if (!item) return problem(404, "PURCHASE_GRN_ITEM_NOT_FOUND", "This medicine doesn't exist.", { field });
        if (!item.active) return problem(422, "PURCHASE_GRN_ITEM_INACTIVE", `${item.name} is not active, so it can't be received.`, { field });
        if (item.discontinuedAt) return problem(422, "CATALOG_ITEM_DISCONTINUED", `${item.name} is discontinued, so it can't be received.`, { field });
        built.push({
          lineNo: i + 1,
          itemId: item.id,
          itemCode: item.code,
          itemName: item.name,
          batchNo: (l.batchNo ?? "").trim(),
          mfgDate: l.mfgDate || undefined,
          expiryDate: l.expiryDate ?? "",
          expired: (l.expiryDate ?? "") < docDate,
          mrp: grnMrp(l.mrp ?? "0"),
          receivedQty: grnQty(grnMilli(l.receivedQty)),
          freeQty: grnQty(grnMilli(l.freeQty)),
          shortQty: grnQty(grnMilli(l.shortQty)),
          excessQty: grnQty(grnMilli(l.excessQty)),
          damagedQty: grnQty(grnMilli(l.damagedQty)),
          notes: (l.notes ?? "").trim() || undefined,
        });
      }
      // PUR-19: check the chosen orders and share the usable quantity (received less damaged), oldest order first.
      const orderIds = [...new Set((b.purchaseOrderIds ?? []).filter(Boolean))];
      if (orderIds.length > GRN_MAX_ORDERS) return orderProblem(400, "PURCHASE_GRN_TOO_MANY_ORDERS", `Receive at most ${GRN_MAX_ORDERS} purchase orders in one note.`);
      const known = orderStore(tenant).orders;
      const chosen = known.filter((o) => orderIds.includes(o.id));
      const allocations: { orderLineId: string; qty: string }[] = [];
      if (orderIds.length) {
        if (chosen.length !== orderIds.length) return orderProblem(404, "PURCHASE_ORDER_NOT_FOUND", "This purchase order doesn't exist.");
        for (const o of chosen) {
          if (o.status !== "ISSUED") return orderProblem(422, "PURCHASE_GRN_ORDER_NOT_OPEN", `${o.docNo} is not an issued order, so goods can't be received against it.`);
          if (o.supplierId !== supplier.id) return orderProblem(422, "PURCHASE_GRN_ORDER_SUPPLIER_MISMATCH", `${o.docNo} is for a different supplier. One note takes the orders of one supplier.`);
          if (o.branchId !== branch.id) return orderProblem(422, "PURCHASE_GRN_ORDER_BRANCH_MISMATCH", `${o.docNo} was ordered for a different branch.`);
        }
        const open = pendingOrderLines(tenant, chosen);
        const done = chosen.find((o) => !open.some((l) => l.orderId === o.id));
        if (done) return orderProblem(422, "PURCHASE_GRN_ORDER_NOTHING_PENDING", `Everything on ${done.docNo} has already been received.`);
        const left = new Map(open.map((l) => [l.orderLineId, grnMilli(l.pendingQty)]));
        for (const line of built) {
          let usable = grnMilli(line.receivedQty) - grnMilli(line.damagedQty);
          for (const l of open.filter((x) => x.itemId === line.itemId)) {
            const room = left.get(l.orderLineId) ?? 0n;
            const take = room < usable ? room : usable;
            if (take <= 0n) continue;
            allocations.push({ orderLineId: l.orderLineId, qty: grnQty(take) });
            left.set(l.orderLineId, room - take);
            usable -= take;
          }
        }
        if (!allocations.length) return orderProblem(422, "PURCHASE_GRN_ORDER_NO_MATCH", "None of the medicines received is pending on the chosen orders.");
      }
      if (grnFlag("noseries")) return problem(409, "TENANCY_NUMBER_SERIES_MISSING", "There is no Goods received note series for this branch and financial year.");
      const counter = store.counter + 1;
      const note: MockGrn = {
        id: newId(),
        branchId: branch.id,
        branchName: branch.name,
        docNo: `${branch.code}/${grnYear(docDate)}/${String(counter).padStart(6, "0")}`,
        docDate,
        supplierId: supplier.id,
        supplierName: supplier.name,
        supplierCode: supplier.code,
        challanNo: (b.challanNo ?? "").trim() || undefined,
        challanDate: b.challanDate || undefined,
        notes: (b.notes ?? "").trim() || undefined,
        status: "DRAFT",
        lines: built,
        orders: chosen.map((o) => ({ id: o.id, docNo: o.docNo })),
        allocations,
        version: 0,
        createdAt: new Date().toISOString(),
      };
      saveGrnStore(tenant, { notes: [...store.notes, note], counter, keys: key ? { ...store.keys, [key]: note.id } : store.keys });
      return grnReply(note, 201);
    }),
  ),
  http.post(
    `${API}/goods-receipts/:id/cancel`,
    withAuth(async ({ user, tenant, request, params }) => {
      if (grnFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("purchase.grn.manage")) return denied();
      const store = grnStore(tenant);
      const n = store.notes.find((x) => x.id === params.id);
      if (!n) return problem(404, "PURCHASE_GRN_NOT_FOUND", "This goods received note doesn't exist.");
      const v = grnVersion(request);
      if (v === null) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (grnFlag("conflict") || v !== n.version) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      if (n.status !== "DRAFT") return problem(409, "PURCHASE_GRN_NOT_CANCELLABLE", "This goods received note is already cancelled.");
      const reason = String(((await request.json()) as { reason?: string }).reason ?? "").trim();
      if (!reason || reason.length > GRN_REASON_MAX) return problem(400, "PURCHASE_GRN_REASON_INVALID", `Say why you are cancelling, in up to ${GRN_REASON_MAX} characters.`, { field: "reason" });
      const next: MockGrn = { ...n, status: "CANCELLED", cancelledAt: new Date().toISOString(), cancelReason: reason, version: n.version + 1 };
      saveGrnStore(tenant, { ...store, notes: store.notes.map((x) => (x.id === n.id ? next : x)) });
      return grnReply(next);
    }),
  ),
];

// ---- supplier claims (RET-04): kept in sessionStorage per tenant so a reload keeps them. A claim is a record only (no
// stock, no voucher). E2E only: sessionStorage "meno.mock.claims" (comma separated) = "error" (every call answers 500),
// "noseries" (create answers 409, no Supplier claim series), "branches" (the person works at two branches), "conflict"
// (the next change answers 409, stale). Quantities are whole thousandths and money whole ten-thousandths (BigInt).
type MockClaimLine = { lineNo: number; itemId: string; itemCode?: string; itemName: string; batchNo: string; expiryDate: string; expired: boolean; qty: string; rate: string; amount: string; notes?: string };
type MockClaim = { id: string; branchId: string; branchName: string; docNo: string; docDate: string; supplierId: string; supplierName: string; supplierCode?: string; claimType: string; claimTypeLabel: string; notes?: string; status: "OPEN" | "SUBMITTED" | "SETTLED" | "REJECTED" | "CANCELLED"; claimedTotal: string; submittedAt?: string; creditNoteNo?: string; creditNoteDate?: string; creditAmount?: string; settledAt?: string; closedAt?: string; closeReason?: string; lines: MockClaimLine[]; version: number; createdAt: string };
type ClaimStore = { claims: MockClaim[]; counter: number; keys: Record<string, string> };
const CLAIM_KEY = "meno.mock-supplier-claims.v1";
const CLAIM_TYPES: [string, string][] = [["EXPIRY", "Expiry"], ["BREAKAGE", "Breakage"]];
const CLAIM_STATUSES = ["OPEN", "SUBMITTED", "SETTLED", "REJECTED", "CANCELLED"];
const CLAIM_MAX_LINES = 200;
const CLAIM_NOTES_MAX = 500;
const CLAIM_LINE_NOTES_MAX = 200;
const CLAIM_BATCH_MAX = 30;
const CLAIM_REASON_MAX = 200;
const CLAIM_CREDIT_NO_MAX = 40;
const CLAIM_QTY = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
const CLAIM_RATE = /^(0|[1-9][0-9]{0,5})(\.[0-9]{1,4})?$/;
const CLAIM_AMOUNT = /^(0|[1-9][0-9]{0,9})(\.[0-9]{1,4})?$/;
const claimFlag = (name: string) => {
  try {
    return (sessionStorage.getItem("meno.mock.claims") ?? "").split(",").includes(name);
  } catch {
    return false;
  }
};
const claimStores = (): Record<string, ClaimStore> => {
  try {
    return JSON.parse(sessionStorage.getItem(CLAIM_KEY) ?? "{}") as Record<string, ClaimStore>;
  } catch {
    return {};
  }
};
const claimStore = (t: MockTenant) => claimStores()[t.id] ?? { claims: [], counter: 0, keys: {} };
const saveClaimStore = (t: MockTenant, store: ClaimStore) => sessionStorage.setItem(CLAIM_KEY, JSON.stringify({ ...claimStores(), [t.id]: store }));
const claimBranches = (t: MockTenant) => {
  const own = teamBranches(t);
  const base = own.length ? own : [{ id: "00000000-0000-4000-8000-0000000000b1", name: "Main shop", code: "HO", headOffice: true }];
  return claimFlag("branches") && base.length < 2 ? [...base, { id: "00000000-0000-4000-8000-0000000000b2", name: "City branch", code: "CB", headOffice: false }] : base;
};
const claimMilli = (v: string | undefined) => {
  const t = (v ?? "").trim();
  if (!CLAIM_QTY.test(t)) return 0n;
  const [whole = "0", frac = ""] = t.split(".");
  return BigInt(whole) * 1000n + BigInt(frac.padEnd(3, "0"));
};
const claimTenThousandths = (v: string | undefined) => {
  const t = (v ?? "").trim();
  if (!/^\d+(\.\d{1,4})?$/.test(t)) return 0n;
  const [whole = "0", frac = ""] = t.split(".");
  return BigInt(whole) * 10000n + BigInt(frac.padEnd(4, "0"));
};
const claimQty = (m: bigint) => `${m / 1000n}.${String(m % 1000n).padStart(3, "0")}`;
const claimMoney = (m: bigint) => `${m / 10000n}.${String(m % 10000n).padStart(4, "0")}`;
/** quantity (thousandths) times rate (ten-thousandths) is in ten-millionths; keep ten-thousandths, half up. */
const claimAmount = (qtyMilli: bigint, rateTt: bigint) => (qtyMilli * rateTt + 500n) / 1000n;
const claimSummary = (c: MockClaim) => ({ id: c.id, branchId: c.branchId, branchName: c.branchName, docNo: c.docNo, docDate: c.docDate, supplierId: c.supplierId, supplierName: c.supplierName, claimType: c.claimType, claimTypeLabel: c.claimTypeLabel, status: c.status, lineCount: c.lines.length, claimedTotal: c.claimedTotal, creditAmount: c.creditAmount, version: c.version });
const claimDetail = (c: MockClaim) => ({ ...claimSummary(c), supplier: { id: c.supplierId, code: c.supplierCode, name: c.supplierName }, notes: c.notes, submittedAt: c.submittedAt, creditNoteNo: c.creditNoteNo, creditNoteDate: c.creditNoteDate, settledAt: c.settledAt, closedAt: c.closedAt, closeReason: c.closeReason, lines: c.lines, createdAt: c.createdAt });
const claimReply = (c: MockClaim, status = 200) => HttpResponse.json(claimDetail(c), { status, headers: { ETag: `"${c.version}"` } });
type ClaimLineBody = { itemId?: string; batchNo?: string; expiryDate?: string; qty?: string; rate?: string; notes?: string };

/** The checks every change shares: permission, the claim, the version the person saw. */
const claimChange = async (ctx: { user: MockUser; tenant: MockTenant; request: Request; params: Record<string, string | readonly string[] | undefined> }) => {
  if (claimFlag("error")) return { error: problem(500, "HTTP_500", "Server error.") };
  if (!permissionsOf(ctx.user).includes("returns.claim.manage")) return { error: denied() };
  const store = claimStore(ctx.tenant);
  const claim = store.claims.find((x) => x.id === ctx.params.id);
  if (!claim) return { error: problem(404, "RETURNS_CLAIM_NOT_FOUND", "This supplier claim doesn't exist.") };
  const v = grnVersion(ctx.request);
  if (v === null) return { error: problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.") };
  if (claimFlag("conflict") || v !== claim.version) return { error: problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.") };
  return { store, claim };
};
const claimSave = (tenant: MockTenant, store: ClaimStore, next: MockClaim) => {
  saveClaimStore(tenant, { ...store, claims: store.claims.map((x) => (x.id === next.id ? next : x)) });
  return claimReply(next);
};
const claimReason = async (request: Request) => String(((await request.json()) as { reason?: string }).reason ?? "").trim();

const supplierClaimHandlers = [
  http.get(
    `${API}/supplier-claims/options`,
    withAuth(({ user, tenant }) => {
      if (claimFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.claim.manage")) return denied();
      return HttpResponse.json({ branches: claimBranches(tenant), types: CLAIM_TYPES.map(([code, label]) => ({ code, label })), maxLines: CLAIM_MAX_LINES, notesMaxLength: CLAIM_NOTES_MAX, lineNotesMaxLength: CLAIM_LINE_NOTES_MAX, batchNoMaxLength: CLAIM_BATCH_MAX, reasonMaxLength: CLAIM_REASON_MAX, creditNoteNoMaxLength: CLAIM_CREDIT_NO_MAX, statuses: CLAIM_STATUSES });
    }),
  ),
  http.get(
    `${API}/supplier-claims`,
    withAuth(({ user, tenant, request }) => {
      if (claimFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.claim.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("RETURNS_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = p.get("status");
      if (status && !CLAIM_STATUSES.includes(status)) return invalid("RETURNS_STATUS_INVALID", `Status must be one of ${CLAIM_STATUSES.join(", ")}.`);
      const type = p.get("claimType");
      if (type && !CLAIM_TYPES.some(([c]) => c === type)) return invalid("RETURNS_CLAIM_TYPE_INVALID", "Choose what the claim is for.");
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("RETURNS_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.");
      const all = claimStore(tenant)
        .claims.filter((c) => (!status || c.status === status) && (!type || c.claimType === type) && (!p.get("supplierId") || c.supplierId === p.get("supplierId")) && (!p.get("branchId") || c.branchId === p.get("branchId")) && (!q || `${c.docNo} ${c.creditNoteNo ?? ""} ${c.supplierName}`.toLowerCase().includes(q)) && (!from || c.docDate >= from) && (!to || c.docDate <= to))
        .sort((a, b) => b.docDate.localeCompare(a.docDate) || b.docNo.localeCompare(a.docNo))
        .map(claimSummary);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.get(
    `${API}/supplier-claims/:id`,
    withAuth(({ user, tenant, params }) => {
      if (claimFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.claim.view")) return denied();
      const c = claimStore(tenant).claims.find((x) => x.id === params.id);
      return c ? claimReply(c) : problem(404, "RETURNS_CLAIM_NOT_FOUND", "This supplier claim doesn't exist.");
    }),
  ),
  http.post(
    `${API}/supplier-claims`,
    withAuth(async ({ user, tenant, request }) => {
      if (claimFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.claim.manage")) return denied();
      const store = claimStore(tenant);
      const b = (await request.json()) as { supplierId?: string; branchId?: string; claimType?: string; notes?: string; lines?: ClaimLineBody[] };
      const key = request.headers.get("Idempotency-Key");
      const earlier = key ? store.claims.find((c) => c.id === store.keys[key]) : undefined;
      if (earlier) {
        if (earlier.supplierId !== b.supplierId || earlier.lines.length !== (b.lines ?? []).length) return problem(422, "COMMON_IDEMPOTENCY_MISMATCH", "This request was already used for a different supplier claim.");
        return claimReply(earlier, 200);
      }
      const type = CLAIM_TYPES.find(([c]) => c === (b.claimType ?? "").toUpperCase());
      if (!type) return problem(400, "RETURNS_CLAIM_TYPE_INVALID", "Choose what the claim is for: Expiry or Breakage.", { field: "claimType" });
      const lines = b.lines ?? [];
      const docDate = today();
      if (lines.length === 0) return problem(400, "RETURNS_CLAIM_LINES_REQUIRED", "Add at least one batch to the claim.", { field: "lines" });
      if (lines.length > CLAIM_MAX_LINES) return problem(400, "RETURNS_CLAIM_TOO_MANY_LINES", `A claim can have at most ${CLAIM_MAX_LINES} lines. Split it into two claims.`, { field: "lines" });
      const seen = new Set<string>();
      for (const [i, l] of lines.entries()) {
        const at = `lines[${i}]`;
        const batch = (l.batchNo ?? "").trim();
        if (!l.itemId) return problem(400, "RETURNS_CLAIM_ITEM_REQUIRED", "Choose the medicine.", { field: `${at}.itemId` });
        if (!batch || batch.length > CLAIM_BATCH_MAX) return problem(400, "RETURNS_CLAIM_BATCH_INVALID", `Enter the batch number, up to ${CLAIM_BATCH_MAX} characters.`, { field: `${at}.batchNo` });
        if (!l.expiryDate) return problem(400, "RETURNS_CLAIM_EXPIRY_REQUIRED", "Enter the expiry date.", { field: `${at}.expiryDate` });
        if (!CLAIM_QTY.test(l.qty ?? "") || !/[1-9]/.test(l.qty ?? "")) return problem(400, "RETURNS_CLAIM_QTY_INVALID", "Enter a quantity above 0 and below 100000, with up to 3 decimals.", { field: `${at}.qty` });
        if (!CLAIM_RATE.test(l.rate ?? "") || !/[1-9]/.test(l.rate ?? "")) return problem(400, "RETURNS_CLAIM_RATE_INVALID", "Enter a rate above 0 and below 1000000, with up to 4 decimals.", { field: `${at}.rate` });
        if ((l.notes ?? "").trim().length > CLAIM_LINE_NOTES_MAX) return problem(400, "RETURNS_CLAIM_NOTES_INVALID", `Notes can be up to ${CLAIM_LINE_NOTES_MAX} characters.`, { field: `${at}.notes` });
        const dupKey = `${l.itemId}|${batch.toLowerCase()}|${l.expiryDate}`;
        if (seen.has(dupKey)) return problem(422, "RETURNS_CLAIM_DUPLICATE_BATCH", "This medicine with the same batch and expiry is already on the claim. Add its quantity to that line instead.", { field: `${at}.batchNo` });
        seen.add(dupKey);
      }
      if ((b.notes ?? "").trim().length > CLAIM_NOTES_MAX) return problem(400, "RETURNS_CLAIM_NOTES_INVALID", `Notes can be up to ${CLAIM_NOTES_MAX} characters.`, { field: "notes" });
      const supplier = MOCK_SUPPLIERS.find((m) => m.id === b.supplierId);
      if (!supplier) return problem(404, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist.");
      if (!supplier.active) return problem(422, "RETURNS_CLAIM_SUPPLIER_INACTIVE", `${supplier.name} is not active, so you can't raise a claim on them.`);
      const branches = claimBranches(tenant);
      const branch = b.branchId ? branches.find((x) => x.id === b.branchId) : branches.length === 1 ? branches[0] : undefined;
      if (b.branchId && !branch) return problem(400, "RETURNS_CLAIM_BRANCH_INVALID", "Choose one of the branches you work at.", { field: "branchId" });
      if (!branch) return problem(400, "RETURNS_CLAIM_BRANCH_REQUIRED", "Choose the branch the claim is raised from.", { field: "branchId" });
      const built: MockClaimLine[] = [];
      let total = 0n;
      for (const [i, l] of lines.entries()) {
        const item = mockItems().find((x) => x.id === l.itemId);
        const field = `lines[${i}].itemId`;
        if (!item) return problem(404, "RETURNS_CLAIM_ITEM_NOT_FOUND", "This medicine doesn't exist.", { field });
        if (!item.active) return problem(422, "RETURNS_CLAIM_ITEM_INACTIVE", `${item.name} is not active, so it can't be claimed.`, { field });
        const amount = claimAmount(claimMilli(l.qty), claimTenThousandths(l.rate));
        total += amount;
        built.push({ lineNo: i + 1, itemId: item.id, itemCode: item.code, itemName: item.name, batchNo: (l.batchNo ?? "").trim(), expiryDate: l.expiryDate ?? "", expired: (l.expiryDate ?? "") < docDate, qty: claimQty(claimMilli(l.qty)), rate: claimMoney(claimTenThousandths(l.rate)), amount: claimMoney(amount), notes: (l.notes ?? "").trim() || undefined });
      }
      if (claimFlag("noseries")) return problem(409, "TENANCY_NUMBER_SERIES_MISSING", "There is no Supplier claim series for this branch and financial year.");
      const counter = store.counter + 1;
      const claim: MockClaim = {
        id: newId(),
        branchId: branch.id,
        branchName: branch.name,
        docNo: `CLM/${grnYear(docDate)}/${String(counter).padStart(5, "0")}`,
        docDate,
        supplierId: supplier.id,
        supplierName: supplier.name,
        supplierCode: supplier.code,
        claimType: type[0],
        claimTypeLabel: type[1],
        notes: (b.notes ?? "").trim() || undefined,
        status: "OPEN",
        claimedTotal: claimMoney(total),
        lines: built,
        version: 0,
        createdAt: new Date().toISOString(),
      };
      saveClaimStore(tenant, { claims: [...store.claims, claim], counter, keys: key ? { ...store.keys, [key]: claim.id } : store.keys });
      return claimReply(claim, 201);
    }),
  ),
  http.post(
    `${API}/supplier-claims/:id/submit`,
    withAuth(async (ctx) => {
      const r = await claimChange(ctx);
      if (r.error) return r.error;
      if (r.claim.status !== "OPEN") return problem(409, "RETURNS_CLAIM_NOT_SUBMITTABLE", "Only a claim that is still open can be marked as sent to the supplier.");
      return claimSave(ctx.tenant, r.store, { ...r.claim, status: "SUBMITTED", submittedAt: new Date().toISOString(), version: r.claim.version + 1 });
    }),
  ),
  http.post(
    `${API}/supplier-claims/:id/settle`,
    withAuth(async (ctx) => {
      const r = await claimChange(ctx);
      if (r.error) return r.error;
      if (r.claim.status !== "SUBMITTED") return problem(409, "RETURNS_CLAIM_NOT_ANSWERABLE", "A credit note can only be recorded for a claim that was sent to the supplier and is still waiting.");
      const b = (await ctx.request.json()) as { creditNoteNo?: string; creditNoteDate?: string; creditAmount?: string };
      const no = (b.creditNoteNo ?? "").trim();
      if (!no || no.length > CLAIM_CREDIT_NO_MAX) return problem(400, "RETURNS_CLAIM_CREDIT_NO_INVALID", `Enter the credit note number, up to ${CLAIM_CREDIT_NO_MAX} characters.`, { field: "creditNoteNo" });
      if (!b.creditNoteDate || b.creditNoteDate > today() || b.creditNoteDate < r.claim.docDate) return problem(400, "RETURNS_CLAIM_CREDIT_DATE_INVALID", "Check the credit note date: not after today and not before the claim was raised.", { field: "creditNoteDate" });
      if (!CLAIM_AMOUNT.test(b.creditAmount ?? "") || !/[1-9]/.test(b.creditAmount ?? "")) return problem(400, "RETURNS_CLAIM_CREDIT_AMOUNT_INVALID", "Enter an amount above 0, with up to 4 decimals.", { field: "creditAmount" });
      const now = new Date().toISOString();
      return claimSave(ctx.tenant, r.store, { ...r.claim, status: "SETTLED", creditNoteNo: no, creditNoteDate: b.creditNoteDate, creditAmount: claimMoney(claimTenThousandths(b.creditAmount)), settledAt: now, version: r.claim.version + 1 });
    }),
  ),
  http.post(
    `${API}/supplier-claims/:id/reject`,
    withAuth(async (ctx) => {
      const r = await claimChange(ctx);
      if (r.error) return r.error;
      if (r.claim.status !== "SUBMITTED") return problem(409, "RETURNS_CLAIM_NOT_ANSWERABLE", "Only a claim that was sent to the supplier and is still waiting can be marked as refused.");
      const reason = await claimReason(ctx.request);
      if (!reason || reason.length > CLAIM_REASON_MAX) return problem(400, "RETURNS_CLAIM_REASON_INVALID", `Say why, in up to ${CLAIM_REASON_MAX} characters.`, { field: "reason" });
      return claimSave(ctx.tenant, r.store, { ...r.claim, status: "REJECTED", closedAt: new Date().toISOString(), closeReason: reason, version: r.claim.version + 1 });
    }),
  ),
  http.post(
    `${API}/supplier-claims/:id/cancel`,
    withAuth(async (ctx) => {
      const r = await claimChange(ctx);
      if (r.error) return r.error;
      if (r.claim.status !== "OPEN") return problem(409, "RETURNS_CLAIM_NOT_CANCELLABLE", "Only a claim that has not been sent to the supplier can be cancelled.");
      const reason = await claimReason(ctx.request);
      if (!reason || reason.length > CLAIM_REASON_MAX) return problem(400, "RETURNS_CLAIM_REASON_INVALID", `Say why, in up to ${CLAIM_REASON_MAX} characters.`, { field: "reason" });
      return claimSave(ctx.tenant, r.store, { ...r.claim, status: "CANCELLED", closedAt: new Date().toISOString(), closeReason: reason, version: r.claim.version + 1 });
    }),
  ),
];

// ---- customer claims (WHS-13): kept in sessionStorage per tenant so a reload keeps them. A claim is a record only (no
// stock, no credit note). E2E only: sessionStorage "meno.mock.customerclaims" (comma separated) = "error" (every call answers
// 500), "noseries" (create answers 409, no Customer claim series), "branches" (the person works at two branches),
// "conflict" (the next change answers 409, stale). Money and quantities reuse the supplier claim helpers above.
type MockCustomerClaimLine = { lineNo: number; itemId: string; itemCode?: string; itemName: string; batchNo?: string; expiryDate?: string; qty: string; rate: string; amount: string; notes?: string };
type MockCustomerClaim = { id: string; branchId: string; branchName: string; docNo: string; docDate: string; customerId: string; customerName: string; customerCode?: string; claimType: string; claimTypeLabel: string; invoiceRef?: string; invoiceDate?: string; notes?: string; status: "OPEN" | "RESOLVED" | "REJECTED" | "CANCELLED"; claimedTotal: string; creditNoteNo?: string; creditNoteDate?: string; creditAmount?: string; resolvedAt?: string; closedAt?: string; closeReason?: string; lines: MockCustomerClaimLine[]; version: number; createdAt: string };
type CustomerClaimStore = { claims: MockCustomerClaim[]; counter: number; keys: Record<string, string> };
const CUSTOMER_CLAIM_KEY = "meno.mock-customer-claims.v1";
const CUSTOMER_CLAIM_TYPES: [string, string][] = [["SHORT_SUPPLY", "Short supply"], ["DAMAGE", "Damaged goods"], ["RATE_DIFFERENCE", "Rate difference"], ["EXPIRY_RETURN", "Expiry return"], ["BREAKAGE_RETURN", "Breakage return"]];
/** The tenant's return policy: off like the real default; the flag "policy" switches both returns on. */
const customerClaimPolicy = () => {
  const on = customerClaimFlag("policy");
  return { expiryEnabled: on, expiryDaysBefore: 90, expiryDaysAfter: 90, breakageEnabled: on, breakageDays: 7 };
};
const shiftDay = (iso: string, days: number) => {
  const d = new Date(`${iso}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
};
const CUSTOMER_CLAIM_STATUSES = ["OPEN", "RESOLVED", "REJECTED", "CANCELLED"];
const CUSTOMER_CLAIM_REF_MAX = 40;
const customerClaimFlag = (name: string) => {
  try {
    return (sessionStorage.getItem("meno.mock.customerclaims") ?? "").split(",").includes(name);
  } catch {
    return false;
  }
};
const customerClaimStores = (): Record<string, CustomerClaimStore> => {
  try {
    return JSON.parse(sessionStorage.getItem(CUSTOMER_CLAIM_KEY) ?? "{}") as Record<string, CustomerClaimStore>;
  } catch {
    return {};
  }
};
const customerClaimStore = (t: MockTenant) => customerClaimStores()[t.id] ?? { claims: [], counter: 0, keys: {} };
const saveCustomerClaimStore = (t: MockTenant, store: CustomerClaimStore) => sessionStorage.setItem(CUSTOMER_CLAIM_KEY, JSON.stringify({ ...customerClaimStores(), [t.id]: store }));
const customerClaimBranches = (t: MockTenant) => {
  const own = teamBranches(t);
  const base = own.length ? own : [{ id: "00000000-0000-4000-8000-0000000000b1", name: "Main shop", code: "HO", headOffice: true }];
  return customerClaimFlag("branches") && base.length < 2 ? [...base, { id: "00000000-0000-4000-8000-0000000000b2", name: "City branch", code: "CB", headOffice: false }] : base;
};
const customerClaimSummary = (c: MockCustomerClaim) => ({ id: c.id, branchId: c.branchId, branchName: c.branchName, docNo: c.docNo, docDate: c.docDate, customerId: c.customerId, customerName: c.customerName, claimType: c.claimType, claimTypeLabel: c.claimTypeLabel, invoiceRef: c.invoiceRef, status: c.status, lineCount: c.lines.length, claimedTotal: c.claimedTotal, creditAmount: c.creditAmount, version: c.version });
const customerClaimDetail = (c: MockCustomerClaim) => ({ ...customerClaimSummary(c), invoiceDate: c.invoiceDate, customer: { id: c.customerId, code: c.customerCode, name: c.customerName }, notes: c.notes, creditNoteNo: c.creditNoteNo, creditNoteDate: c.creditNoteDate, resolvedAt: c.resolvedAt, closedAt: c.closedAt, closeReason: c.closeReason, lines: c.lines, createdAt: c.createdAt });
const customerClaimReply = (c: MockCustomerClaim, status = 200) => HttpResponse.json(customerClaimDetail(c), { status, headers: { ETag: `"${c.version}"` } });
type CustomerClaimLineBody = { itemId?: string; batchNo?: string; expiryDate?: string; qty?: string; rate?: string; notes?: string };

/** The checks every change shares: permission, the claim, the version the person saw, and that it is still open. */
const customerClaimChange = async (ctx: { user: MockUser; tenant: MockTenant; request: Request; params: Record<string, string | readonly string[] | undefined> }) => {
  if (customerClaimFlag("error")) return { error: problem(500, "HTTP_500", "Server error.") };
  if (!permissionsOf(ctx.user).includes("returns.customerclaim.manage")) return { error: denied() };
  const store = customerClaimStore(ctx.tenant);
  const claim = store.claims.find((x) => x.id === ctx.params.id);
  if (!claim) return { error: problem(404, "RETURNS_CUSTOMER_CLAIM_NOT_FOUND", "This customer claim doesn't exist.") };
  const v = grnVersion(ctx.request);
  if (v === null) return { error: problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.") };
  if (customerClaimFlag("conflict") || v !== claim.version) return { error: problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.") };
  if (claim.status !== "OPEN") return { error: problem(409, "RETURNS_CUSTOMER_CLAIM_NOT_OPEN", "This claim is already closed, so it can't be changed.") };
  return { store, claim };
};
const customerClaimSave = (tenant: MockTenant, store: CustomerClaimStore, next: MockCustomerClaim) => {
  saveCustomerClaimStore(tenant, { ...store, claims: store.claims.map((x) => (x.id === next.id ? next : x)) });
  return customerClaimReply(next);
};

const customerClaimHandlers = [
  http.get(
    `${API}/customer-claims/options`,
    withAuth(({ user, tenant }) => {
      if (customerClaimFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.customerclaim.manage")) return denied();
      return HttpResponse.json({ branches: customerClaimBranches(tenant), types: CUSTOMER_CLAIM_TYPES.map(([code, label]) => ({ code, label })), maxLines: CLAIM_MAX_LINES, notesMaxLength: CLAIM_NOTES_MAX, lineNotesMaxLength: CLAIM_LINE_NOTES_MAX, batchNoMaxLength: CLAIM_BATCH_MAX, invoiceRefMaxLength: CUSTOMER_CLAIM_REF_MAX, reasonMaxLength: CLAIM_REASON_MAX, creditNoteNoMaxLength: CLAIM_CREDIT_NO_MAX, statuses: CUSTOMER_CLAIM_STATUSES, policy: customerClaimPolicy() });
    }),
  ),
  http.get(
    `${API}/customer-claims`,
    withAuth(({ user, tenant, request }) => {
      if (customerClaimFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.customerclaim.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("RETURNS_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = p.get("status");
      if (status && !CUSTOMER_CLAIM_STATUSES.includes(status)) return invalid("RETURNS_STATUS_INVALID", `Status must be one of ${CUSTOMER_CLAIM_STATUSES.join(", ")}.`);
      const type = p.get("claimType");
      if (type && !CUSTOMER_CLAIM_TYPES.some(([c]) => c === type)) return invalid("RETURNS_CLAIM_TYPE_INVALID", "Choose what the claim is for.");
      const from = p.get("from");
      const to = p.get("to");
      if (from && to && from > to) return invalid("RETURNS_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.");
      const all = customerClaimStore(tenant)
        .claims.filter((c) => (!status || c.status === status) && (!type || c.claimType === type) && (!p.get("customerId") || c.customerId === p.get("customerId")) && (!p.get("branchId") || c.branchId === p.get("branchId")) && (!q || `${c.docNo} ${c.creditNoteNo ?? ""} ${c.invoiceRef ?? ""} ${c.customerName}`.toLowerCase().includes(q)) && (!from || c.docDate >= from) && (!to || c.docDate <= to))
        .sort((a, b) => b.docDate.localeCompare(a.docDate) || b.docNo.localeCompare(a.docNo))
        .map(customerClaimSummary);
      return HttpResponse.json(pageOf(all, p));
    }),
  ),
  http.get(
    `${API}/customer-claims/:id`,
    withAuth(({ user, tenant, params }) => {
      if (customerClaimFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.customerclaim.view")) return denied();
      const c = customerClaimStore(tenant).claims.find((x) => x.id === params.id);
      return c ? customerClaimReply(c) : problem(404, "RETURNS_CUSTOMER_CLAIM_NOT_FOUND", "This customer claim doesn't exist.");
    }),
  ),
  http.post(
    `${API}/customer-claims`,
    withAuth(async ({ user, tenant, request }) => {
      if (customerClaimFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("returns.customerclaim.manage")) return denied();
      const store = customerClaimStore(tenant);
      const b = (await request.json()) as { customerId?: string; branchId?: string; claimType?: string; invoiceRef?: string; invoiceDate?: string; notes?: string; lines?: CustomerClaimLineBody[] };
      const key = request.headers.get("Idempotency-Key");
      const earlier = key ? store.claims.find((c) => c.id === store.keys[key]) : undefined;
      if (earlier) {
        if (earlier.customerId !== b.customerId || earlier.lines.length !== (b.lines ?? []).length) return problem(422, "COMMON_IDEMPOTENCY_MISMATCH", "This request was already used for a different customer claim.");
        return customerClaimReply(earlier, 200);
      }
      const type = CUSTOMER_CLAIM_TYPES.find(([c]) => c === (b.claimType ?? "").toUpperCase());
      if (!type) return problem(400, "RETURNS_CLAIM_TYPE_INVALID", "Choose what the claim is for: Short supply, Damaged goods, Rate difference.", { field: "claimType" });
      const lines = b.lines ?? [];
      const docDate = today();
      if (lines.length === 0) return problem(400, "RETURNS_CLAIM_LINES_REQUIRED", "Add at least one medicine to the claim.", { field: "lines" });
      if (lines.length > CLAIM_MAX_LINES) return problem(400, "RETURNS_CLAIM_TOO_MANY_LINES", `A claim can have at most ${CLAIM_MAX_LINES} lines. Split it into two claims.`, { field: "lines" });
      if ((b.invoiceRef ?? "").trim().length > CUSTOMER_CLAIM_REF_MAX) return problem(400, "RETURNS_CUSTOMER_CLAIM_INVOICE_REF_INVALID", `The bill number can be up to ${CUSTOMER_CLAIM_REF_MAX} characters.`, { field: "invoiceRef" });
      const policy = customerClaimPolicy();
      if (type[0] === "EXPIRY_RETURN") {
        if (!policy.expiryEnabled) return problem(422, "RETURNS_CUSTOMER_CLAIM_POLICY_OFF", "Expiry returns from retailers are not switched on. Ask the owner to turn them on in Settings.", { field: "claimType" });
        for (const [i, l] of lines.entries()) {
          const field = `lines[${i}].expiryDate`;
          if (!l.expiryDate) return problem(400, "RETURNS_CUSTOMER_CLAIM_EXPIRY_REQUIRED", "Enter the expiry date of the batch.", { field });
          if (l.expiryDate > shiftDay(docDate, policy.expiryDaysBefore)) return problem(422, "RETURNS_CUSTOMER_CLAIM_POLICY_TOO_EARLY", `We take back stock that expires within ${policy.expiryDaysBefore} days. This batch expires later than that.`, { field });
          if (l.expiryDate < shiftDay(docDate, -policy.expiryDaysAfter)) return problem(422, "RETURNS_CUSTOMER_CLAIM_POLICY_TOO_LATE", `We take back stock that expired up to ${policy.expiryDaysAfter} days ago. This batch expired earlier than that.`, { field });
        }
      }
      if (type[0] === "BREAKAGE_RETURN") {
        if (!policy.breakageEnabled) return problem(422, "RETURNS_CUSTOMER_CLAIM_POLICY_OFF", "Breakage returns from retailers are not switched on. Ask the owner to turn them on in Settings.", { field: "claimType" });
        if (!b.invoiceDate) return problem(400, "RETURNS_CUSTOMER_CLAIM_INVOICE_DATE_REQUIRED", "Enter the date of the retailer's bill.", { field: "invoiceDate" });
        if (b.invoiceDate > docDate) return problem(400, "RETURNS_CUSTOMER_CLAIM_INVOICE_DATE_INVALID", "The bill date can't be after today.", { field: "invoiceDate" });
        if (shiftDay(b.invoiceDate, policy.breakageDays) < docDate) return problem(422, "RETURNS_CUSTOMER_CLAIM_POLICY_TOO_LATE", `Breakage must be reported within ${policy.breakageDays} days of the bill.`, { field: "invoiceDate" });
      }
      const seen = new Set<string>();
      for (const [i, l] of lines.entries()) {
        const at = `lines[${i}]`;
        const batch = (l.batchNo ?? "").trim();
        if (!l.itemId) return problem(400, "RETURNS_CLAIM_ITEM_REQUIRED", "Choose the medicine.", { field: `${at}.itemId` });
        if (batch.length > CLAIM_BATCH_MAX) return problem(400, "RETURNS_CLAIM_BATCH_INVALID", `The batch number can be up to ${CLAIM_BATCH_MAX} characters.`, { field: `${at}.batchNo` });
        if (!CLAIM_QTY.test(l.qty ?? "") || !/[1-9]/.test(l.qty ?? "")) return problem(400, "RETURNS_CLAIM_QTY_INVALID", "Enter a quantity above 0 and below 100000, with up to 3 decimals.", { field: `${at}.qty` });
        if (!CLAIM_RATE.test(l.rate ?? "") || !/[1-9]/.test(l.rate ?? "")) return problem(400, "RETURNS_CLAIM_RATE_INVALID", "Enter a rate above 0 and below 1000000, with up to 4 decimals.", { field: `${at}.rate` });
        if ((l.notes ?? "").trim().length > CLAIM_LINE_NOTES_MAX) return problem(400, "RETURNS_CLAIM_NOTES_INVALID", `Notes can be up to ${CLAIM_LINE_NOTES_MAX} characters.`, { field: `${at}.notes` });
        const dupKey = `${l.itemId}|${batch.toLowerCase()}`;
        if (seen.has(dupKey)) return problem(422, "RETURNS_CLAIM_DUPLICATE_BATCH", "This medicine with the same batch is already on the claim. Add its quantity to that line instead.", { field: `${at}.itemId` });
        seen.add(dupKey);
      }
      if ((b.notes ?? "").trim().length > CLAIM_NOTES_MAX) return problem(400, "RETURNS_CLAIM_NOTES_INVALID", `Notes can be up to ${CLAIM_NOTES_MAX} characters.`, { field: "notes" });
      const customer = MOCK_CUSTOMERS.find((m) => m.id === b.customerId);
      if (!customer) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
      if (!customer.active) return problem(422, "RETURNS_CUSTOMER_CLAIM_CUSTOMER_INACTIVE", `${customer.name} is not active, so you can't record a claim for them.`);
      const branches = customerClaimBranches(tenant);
      const branch = b.branchId ? branches.find((x) => x.id === b.branchId) : branches.length === 1 ? branches[0] : undefined;
      if (b.branchId && !branch) return problem(400, "RETURNS_CLAIM_BRANCH_INVALID", "Choose one of the branches you work at.", { field: "branchId" });
      if (!branch) return problem(400, "RETURNS_CLAIM_BRANCH_REQUIRED", "Choose the branch the claim is recorded at.", { field: "branchId" });
      const built: MockCustomerClaimLine[] = [];
      let total = 0n;
      for (const [i, l] of lines.entries()) {
        const item = mockItems().find((x) => x.id === l.itemId);
        const field = `lines[${i}].itemId`;
        if (!item) return problem(404, "RETURNS_CLAIM_ITEM_NOT_FOUND", "This medicine doesn't exist.", { field });
        if (!item.active) return problem(422, "RETURNS_CLAIM_ITEM_INACTIVE", `${item.name} is not active, so it can't be claimed.`, { field });
        const amount = claimAmount(claimMilli(l.qty), claimTenThousandths(l.rate));
        total += amount;
        built.push({ lineNo: i + 1, itemId: item.id, itemCode: item.code, itemName: item.name, batchNo: (l.batchNo ?? "").trim() || undefined, expiryDate: l.expiryDate || undefined, qty: claimQty(claimMilli(l.qty)), rate: claimMoney(claimTenThousandths(l.rate)), amount: claimMoney(amount), notes: (l.notes ?? "").trim() || undefined });
      }
      if (customerClaimFlag("noseries")) return problem(409, "TENANCY_NUMBER_SERIES_MISSING", "There is no Customer claim series for this branch and financial year.");
      const counter = store.counter + 1;
      const claim: MockCustomerClaim = {
        id: newId(),
        branchId: branch.id,
        branchName: branch.name,
        docNo: `CCL/${grnYear(docDate)}/${String(counter).padStart(5, "0")}`,
        docDate,
        customerId: customer.id,
        customerName: customer.name,
        customerCode: customer.code,
        claimType: type[0],
        claimTypeLabel: type[1],
        invoiceRef: (b.invoiceRef ?? "").trim() || undefined,
        invoiceDate: b.invoiceDate || undefined,
        notes: (b.notes ?? "").trim() || undefined,
        status: "OPEN",
        claimedTotal: claimMoney(total),
        lines: built,
        version: 0,
        createdAt: new Date().toISOString(),
      };
      saveCustomerClaimStore(tenant, { claims: [...store.claims, claim], counter, keys: key ? { ...store.keys, [key]: claim.id } : store.keys });
      return customerClaimReply(claim, 201);
    }),
  ),
  http.post(
    `${API}/customer-claims/:id/resolve`,
    withAuth(async (ctx) => {
      const r = await customerClaimChange(ctx);
      if (r.error) return r.error;
      const b = (await ctx.request.json()) as { creditNoteNo?: string; creditNoteDate?: string; creditAmount?: string };
      const no = (b.creditNoteNo ?? "").trim();
      if (!no || no.length > CLAIM_CREDIT_NO_MAX) return problem(400, "RETURNS_CLAIM_CREDIT_NO_INVALID", `Enter the credit note number, up to ${CLAIM_CREDIT_NO_MAX} characters.`, { field: "creditNoteNo" });
      if (!b.creditNoteDate || b.creditNoteDate > today() || b.creditNoteDate < r.claim.docDate) return problem(400, "RETURNS_CLAIM_CREDIT_DATE_INVALID", "Check the credit note date: not after today and not before the claim was recorded.", { field: "creditNoteDate" });
      if (!CLAIM_AMOUNT.test(b.creditAmount ?? "") || !/[1-9]/.test(b.creditAmount ?? "")) return problem(400, "RETURNS_CLAIM_CREDIT_AMOUNT_INVALID", "Enter an amount above 0, with up to 4 decimals.", { field: "creditAmount" });
      return customerClaimSave(ctx.tenant, r.store, { ...r.claim, status: "RESOLVED", creditNoteNo: no, creditNoteDate: b.creditNoteDate, creditAmount: claimMoney(claimTenThousandths(b.creditAmount)), resolvedAt: new Date().toISOString(), version: r.claim.version + 1 });
    }),
  ),
  http.post(
    `${API}/customer-claims/:id/reject`,
    withAuth(async (ctx) => {
      const r = await customerClaimChange(ctx);
      if (r.error) return r.error;
      const reason = await claimReason(ctx.request);
      if (!reason || reason.length > CLAIM_REASON_MAX) return problem(400, "RETURNS_CLAIM_REASON_INVALID", `Say why, in up to ${CLAIM_REASON_MAX} characters.`, { field: "reason" });
      return customerClaimSave(ctx.tenant, r.store, { ...r.claim, status: "REJECTED", closedAt: new Date().toISOString(), closeReason: reason, version: r.claim.version + 1 });
    }),
  ),
  http.post(
    `${API}/customer-claims/:id/cancel`,
    withAuth(async (ctx) => {
      const r = await customerClaimChange(ctx);
      if (r.error) return r.error;
      const reason = await claimReason(ctx.request);
      if (!reason || reason.length > CLAIM_REASON_MAX) return problem(400, "RETURNS_CLAIM_REASON_INVALID", `Say why, in up to ${CLAIM_REASON_MAX} characters.`, { field: "reason" });
      return customerClaimSave(ctx.tenant, r.store, { ...r.claim, status: "CANCELLED", closedAt: new Date().toISOString(), closeReason: reason, version: r.claim.version + 1 });
    }),
  ),
];

// ---- suspended / held bills (POS-09): kept in sessionStorage per tenant so a discard survives a reload. Synthetic bills are
// seeded on first use. A held bill reserves no stock and works out no price or tax; lines are kept as the counter sent them.
// E2E only: sessionStorage "meno.mock.heldbills" (comma separated) = "empty" (no bills), "many" (60 open bills, for paging),
// "error" (every call answers 500), "noaccess" (the person has no suspended-bills permission), "viewonly" (may look, not discard).
// "empty" and "many" are read when the tenant's bills are first created (or when they change).
type MockHeldLine = { lineNo: number; itemId: string; itemName: string; batchId?: string; batchNo?: string; qty: string; freeQty: string; mrp?: string; rate?: string; discountPct?: string };
type MockHeldBill = { id: string; branchId: string; branchName: string; label?: string; partyId?: string; customerName?: string; notes?: string; status: "HELD" | "DISCARDED" | "RESUMED"; heldAt: string; heldById: string; heldByName: string; discardedAt?: string; discardedById?: string; discardedByName?: string; lines: MockHeldLine[]; version: number };
type HeldStore = { mode: string; bills: MockHeldBill[]; keys: Record<string, string> };
const HELD_KEY = "meno.mock-held-bills.v1";
const HELD_MAX_LINES = 100;
const HELD_MAX_OPEN = 50;
const HELD_OTHER = { id: "00000000-0000-4000-8000-0000000000e1", name: "Priya Nair" };
const HELD_ITEMS: [string, string, string, string][] = [
  ["00000000-0000-4000-8000-0000000000f1", "Amoxycillin 500 Capsule", "AX-2201", "112.5"],
  ["00000000-0000-4000-8000-0000000000f2", "Cetirizine 10 mg Tablet", "CT-0412", "34"],
  ["00000000-0000-4000-8000-0000000000f3", "Paracetamol 650 mg Tablet", "PC-7710", "30.55"],
  ["00000000-0000-4000-8000-0000000000f4", "Pantoprazole 40 mg Tablet", "PN-3308", "98.4"],
];
const HELD_QTY = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,4})?$/;
const HELD_MONEY = /^(0|[1-9][0-9]{0,6})(\.[0-9]{1,4})?$/;
const HELD_PERCENT = /^(100(\.0{1,4})?|(0|[1-9][0-9]?)(\.[0-9]{1,4})?)$/;
const heldFlags = () => {
  try {
    return (sessionStorage.getItem("meno.mock.heldbills") ?? "").split(",");
  } catch {
    return [];
  }
};
const heldFlag = (name: string) => heldFlags().includes(name);
const heldStores = (): Record<string, HeldStore> => {
  try {
    return JSON.parse(sessionStorage.getItem(HELD_KEY) ?? "{}") as Record<string, HeldStore>;
  } catch {
    return {};
  }
};
const heldBranch = (t: MockTenant) => teamBranches(t)[0] ?? { id: "00000000-0000-4000-8000-0000000000b1", name: "Main shop", code: "HO", headOffice: true };
const heldLines = (n: number, seed: number): MockHeldLine[] =>
  Array.from({ length: n }, (_, i) => {
    const item = HELD_ITEMS[(seed + i) % HELD_ITEMS.length]!;
    return { lineNo: i + 1, itemId: item[0], itemName: item[1], batchNo: i % 2 === 0 ? item[2] : undefined, qty: String(10 + i * 5), freeQty: i === 0 ? "1" : "0", mrp: item[3], rate: i % 2 === 0 ? "10.5" : undefined, discountPct: i === 0 ? "10" : undefined };
  });
const seedHeld = (t: MockTenant, mode: string): MockHeldBill[] => {
  if (mode.includes("empty")) return [];
  const b = heldBranch(t);
  const me = owner(t);
  const minutes = (m: number) => new Date(Date.now() - m * 60_000).toISOString();
  const mk = (n: number, over: Partial<MockHeldBill>): MockHeldBill => ({ id: newId(), branchId: b.id, branchName: b.name, status: "HELD", heldAt: minutes(30), heldById: me?.id ?? HELD_OTHER.id, heldByName: me?.fullName ?? "Counter staff", lines: heldLines(2, n), version: 0, ...over });
  const other = { heldById: HELD_OTHER.id, heldByName: HELD_OTHER.name };
  if (mode.includes("many")) {
    return [
      ...Array.from({ length: 60 }, (_, i) => mk(i, { label: `Bill ${String(i + 1).padStart(2, "0")}`, heldAt: minutes(5 + i * 7), ...(i % 3 === 0 ? other : {}) })),
      ...Array.from({ length: 3 }, (_, i) => mk(i, { label: `Old bill ${i + 1}`, status: "DISCARDED", heldAt: minutes(3000 + i), discardedAt: minutes(2900), discardedById: HELD_OTHER.id, discardedByName: HELD_OTHER.name })),
    ];
  }
  return [
    mk(0, { label: "Counter 2 / lady in red", partyId: "00000000-0000-4000-8000-0000000000d1", customerName: "Asha Devi", heldAt: minutes(5) }),
    mk(1, { ...other, heldAt: minutes(65), lines: heldLines(1, 1) }),
    mk(2, { label: "Rack 3 customer", customerName: "Meena Kumari", heldAt: minutes(60 * 26), lines: heldLines(3, 2) }),
    mk(3, { ...other, label: "Waiting for card", notes: "Gone to the car for the prescription.", heldAt: minutes(60 * 24 * 3), lines: heldLines(2, 3) }),
    mk(1, { ...other, label: "Left without buying", status: "DISCARDED", heldAt: minutes(60 * 24 * 4), discardedAt: minutes(60 * 24 * 4 - 20), discardedById: HELD_OTHER.id, discardedByName: HELD_OTHER.name, version: 1 }),
  ];
};
const heldStore = (t: MockTenant): HeldStore => {
  const mode = heldFlags().filter((f) => f === "empty" || f === "many").join(",");
  const stored = heldStores()[t.id];
  if (stored && stored.mode === mode) return stored;
  const fresh: HeldStore = { mode, bills: seedHeld(t, mode), keys: {} };
  saveHeldStore(t, fresh);
  return fresh;
};
const saveHeldStore = (t: MockTenant, store: HeldStore) => sessionStorage.setItem(HELD_KEY, JSON.stringify({ ...heldStores(), [t.id]: store }));
const heldQtyTotal = (b: MockHeldBill) => b.lines.reduce((sum, l) => sum + Number(l.qty), 0).toString();
const heldSummary = (b: MockHeldBill) => ({ id: b.id, branchId: b.branchId, branchName: b.branchName, label: b.label, customerName: b.customerName, partyId: b.partyId, heldById: b.heldById, heldByName: b.heldByName, heldAt: b.heldAt, lineCount: b.lines.length, qtyTotal: heldQtyTotal(b), status: b.status, notes: b.notes, version: b.version });
const HELD_ACTIONS = [{ key: "RESUME", available: false, reason: "Resuming a held bill needs the POS billing screen, which is not built yet." }];
const heldDetail = (b: MockHeldBill) => ({ ...heldSummary(b), discardedAt: b.discardedAt, discardedById: b.discardedById, discardedByName: b.discardedByName, lines: b.lines, actions: HELD_ACTIONS });
const heldReply = (b: MockHeldBill, status = 200) => HttpResponse.json(heldDetail(b), { status, headers: { ETag: `"${b.version}"` } });

// Counter billing (/sales/pos): two synthetic medicines, priced in whole paise, MRP including GST.
const POS_ITEMS = [
  { id: "a1000000-0000-4000-8000-000000000001", name: "Feverfix 500", composition: "Paracetamol 500 mg", manufacturerName: "Acme Labs", barcode: "8901234567890", packLabel: "Strip of 10", unitsPerPack: "10", hsnCode: "30049099", schedule: "OTC", gstRate: "12",
    batches: [{ id: "b1000000-0000-4000-8000-000000000001", batchNo: "EARLY", expiryDate: "2027-06-30", mrp: "112.00", rate: "112.00", onHandQty: "10" }, { id: "b1000000-0000-4000-8000-000000000002", batchNo: "LATE", expiryDate: "2028-03-31", mrp: "112.00", rate: "112.00", onHandQty: "10" }] },
  { id: "a1000000-0000-4000-8000-000000000002", name: "Coughaway Syrup", composition: "Dextromethorphan", manufacturerName: "Zenith Remedies", barcode: "8901234567906", packLabel: "Bottle 100 ml", unitsPerPack: "1", hsnCode: "30049099", schedule: "OTC", gstRate: "12",
    batches: [{ id: "b1000000-0000-4000-8000-000000000003", batchNo: "CA1", expiryDate: "2027-12-31", mrp: "84.00", rate: "84.00", onHandQty: "4" }] },
];
type PosMockBill = { branchId?: string; partyId?: string; customerName?: string; billDiscountPct?: string; lines: { itemId: string; batchId: string; qty?: string; looseQty?: string; discountPct?: string; fefoReason?: string }[]; payments?: { tender: string; amount: string }[] };
const posPaise = (v: string) => {
  const [r = "0", f = ""] = v.split(".");
  return BigInt(r) * 100n + BigInt((f + "00").slice(0, 2));
};
const posText = (v: bigint) => `${v < 0n ? "-" : ""}${(v < 0n ? -v : v) / 100n}.${String((v < 0n ? -v : v) % 100n).padStart(2, "0")}`;
const posRound = (n: bigint, d: bigint) => (n * 2n + d) / (d * 2n);
function posPrice(body: PosMockBill) {
  const lines = [];
  let sub = 0n, itemDisc = 0n, billDisc = 0n, taxableSum = 0n, gstSum = 0n, total = 0n;
  for (const l of body.lines) {
    const item = POS_ITEMS.find((i) => i.id === l.itemId);
    const batch = item?.batches.find((b) => b.id === l.batchId);
    if (!item || !batch) return { error: problem(422, "SALES_POS_BATCH_NOT_SELLABLE", "This batch can't be sold here.") };
    const units = BigInt(item.unitsPerPack);
    const qty = l.looseQty ?? l.qty ?? "0";
    const gross = l.looseQty ? posRound(posPaise(batch.rate) * BigInt(qty), units) : posRound(posPaise(batch.rate) * posPaise(qty), 100n);
    const packs = l.looseQty ? posRound(BigInt(qty) * 100n, units) : posPaise(qty);
    if (packs > posPaise(batch.onHandQty)) return { error: problem(409, "INVENTORY_STOCK_SHORT", `Batch ${batch.batchNo} has only ${batch.onHandQty} left.`) };
    const d = posRound(gross * posPaise(l.discountPct || "0"), 10000n);
    const b = posRound((gross - d) * posPaise(body.billDiscountPct || "0"), 10000n);
    const amount = gross - d - b;
    const gst = amount - posRound(amount * 100n, 100n + BigInt(item.gstRate));
    sub += gross; itemDisc += d; billDisc += b; taxableSum += amount - gst; gstSum += gst; total += amount;
    lines.push({ itemId: item.id, batchId: batch.id, itemName: item.name, discount: posText(d), billDiscount: posText(b), taxable: posText(amount - gst), gstRate: item.gstRate, gst: posText(gst), cess: "0.00", total: posText(amount) });
  }
  const grand = posRound(total, 100n) * 100n;
  const cgst = posRound(gstSum, 2n);
  return { lines, grand, totals: { subTotal: posText(sub), itemDiscount: posText(itemDisc), billDiscount: posText(billDisc), taxable: posText(taxableSum), cgst: posText(cgst), sgst: posText(gstSum - cgst), igst: "0.00", cess: "0.00", roundOff: posText(grand - total), grandTotal: posText(grand) } };
}
const posBillsByKey = new Map<string, unknown>();
const canBill = (user: MockUser) => permissionsOf(user).includes("sales.bill.create");
const posHandlers = [
  http.get(`${API}/pos/options`, withAuth(({ tenant, user }) => (canBill(user)
    ? HttpResponse.json({ branches: [{ code: tenant.counters?.[0]?.branchId ?? "c1000000-0000-4000-8000-000000000001", label: "Main shop" }], tenders: [["CASH", "Cash"], ["UPI", "UPI"], ["CARD", "Card"], ["WALLET", "Wallet"], ["CREDIT", "Credit (pay later)"]].map(([code, label]) => ({ code, label })), looseSale: true, fefoOverride: true, maxDiscountPct: "100", upiId: "" })
    : denied()))),
  http.get(`${API}/pos/items`, withAuth(({ user, request }) => {
    if (!canBill(user)) return denied();
    const q = (new URL(request.url).searchParams.get("q") ?? "").toLowerCase();
    if (q.length < 2) return problem(400, "SALES_POS_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
    const items = POS_ITEMS.filter((i) => `${i.name} ${i.composition} ${i.manufacturerName}`.toLowerCase().includes(q) || i.barcode === q)
      .map(({ barcode, ...i }) => ({ ...i, discontinued: false, barcodeMatch: barcode === q }));
    // A kit (CAT-26): found by name; its parts are the mock medicines, so adding it adds one line per component.
    const kitParts = POS_ITEMS.slice(0, 2).map(({ barcode: _b, ...i }) => ({ qty: "1", item: { ...i, discontinued: false, barcodeMatch: false } }));
    const bundles = "kit".includes(q) || q.includes("kit") ? [{ id: "00000000-0000-4000-8000-0000000000f1", code: "KIT1", name: "Fever care kit", barcodeMatch: false, sellable: kitParts.every((p) => (p.item.batches ?? []).length > 0), parts: kitParts }] : [];
    return HttpResponse.json({ items, bundles });
  })),
  http.post(`${API}/pos/quote`, withAuth(async ({ user, request }) => {
    if (!canBill(user)) return denied();
    const priced = posPrice((await request.json()) as PosMockBill);
    return "error" in priced ? priced.error! : HttpResponse.json({ lines: priced.lines, totals: priced.totals });
  })),
  http.post(`${API}/pos/bills`, withAuth(async ({ user, request }) => {
    if (!canBill(user)) return denied();
    const key = request.headers.get("Idempotency-Key") ?? "";
    if (posBillsByKey.has(key)) return HttpResponse.json(posBillsByKey.get(key) as object);
    const body = (await request.json()) as PosMockBill;
    const priced = posPrice(body);
    if ("error" in priced) return priced.error!;
    const tendered = (body.payments ?? []).reduce((sum, p) => sum + posPaise(p.amount), 0n);
    if (tendered < priced.grand) return problem(400, "SALES_POS_UNDERPAID", "The payments are less than the bill.");
    const labels = [...new Set((body.payments ?? []).map((p) => (p.tender === "CASH" ? "Cash" : p.tender === "UPI" ? "UPI" : p.tender)))].join(" + ");
    const bill = { id: newId(), docNo: `INV/26-27/${String(posBillsByKey.size + 1).padStart(6, "0")}`, docDate: new Date().toISOString().slice(0, 10), grandTotal: posText(priced.grand), tendered: posText(tendered), changeDue: posText(tendered - priced.grand), paymentLabel: labels, replayed: false };
    posBillsByKey.set(key, bill);
    return HttpResponse.json(bill, { status: 201 });
  })),
];

const heldBillHandlers = [
  http.get(
    `${API}/sales/held-bills`,
    withAuth(({ user, tenant, request }) => {
      if (heldFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.held.view")) return denied();
      const p = new URL(request.url).searchParams;
      const q = tidyName(p.get("q") ?? "").toLowerCase();
      if (q && q.length < 2) return invalid("SALES_HELD_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const status = (p.get("status") || "HELD").toUpperCase();
      if (!["HELD", "DISCARDED", "ALL"].includes(status)) return invalid("SALES_HELD_STATUS_INVALID", "Status must be HELD, DISCARDED or ALL.");
      const size = Number(p.get("size") ?? 25);
      if (!(size >= 1 && size <= 100) || Number(p.get("page") ?? 0) < 0) return invalid("COMMON_VALIDATION_FAILED", "Some request values are not valid.");
      const mine = p.get("mine") === "true";
      const scoped = heldStore(tenant).bills.filter((b) => (!p.get("branchId") || b.branchId === p.get("branchId")) && (!mine || b.heldById === user.id));
      const all = scoped
        .filter((b) => (status === "ALL" || b.status === status) && (!q || `${b.label ?? ""} ${b.customerName ?? ""} ${b.lines.map((l) => l.itemName).join(" ")}`.toLowerCase().includes(q)))
        .sort((a, b) => b.heldAt.localeCompare(a.heldAt))
        .map(heldSummary);
      return HttpResponse.json({
        ...pageOf(all, p),
        size,
        summary: { openCount: scoped.filter((b) => b.status === "HELD").length, discardedCount: scoped.filter((b) => b.status === "DISCARDED").length },
        actions: HELD_ACTIONS,
        limits: { maxLines: HELD_MAX_LINES, maxOpenPerBranch: HELD_MAX_OPEN },
      });
    }),
  ),
  http.get(
    `${API}/sales/held-bills/:id`,
    withAuth(({ user, tenant, params }) => {
      if (heldFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.held.view")) return denied();
      const b = heldStore(tenant).bills.find((x) => x.id === params.id);
      return b ? heldReply(b) : problem(404, "SALES_HELD_NOT_FOUND", "This suspended bill doesn't exist.");
    }),
  ),
  http.post(
    `${API}/sales/held-bills`,
    withAuth(async ({ user, tenant, request }) => {
      if (heldFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.held.manage")) return denied();
      const store = heldStore(tenant);
      const key = request.headers.get("Idempotency-Key") ?? "";
      const earlier = key ? store.bills.find((x) => x.id === store.keys[`${user.id}:${key}`]) : undefined;
      if (earlier) return HttpResponse.json(heldDetail(earlier), { status: 200, headers: { ETag: `"${earlier.version}"`, "Idempotent-Replayed": "true" } });
      const b = (await request.json()) as { label?: string; customerName?: string; notes?: string; lines?: { itemId?: string; qty?: string; freeQty?: string; mrp?: string; rate?: string; discountPct?: string }[] };
      const label = tidyName(b.label ?? "");
      const notes = tidyName(b.notes ?? "");
      if (label.length > 60) return problem(400, "SALES_HELD_LABEL_INVALID", "Keep the label under 61 characters.", { field: "label" });
      if (notes.length > 200) return problem(400, "SALES_HELD_NOTES_INVALID", "Keep the notes under 201 characters.", { field: "notes" });
      const lines = b.lines ?? [];
      if (lines.length === 0) return problem(400, "SALES_HELD_LINES_REQUIRED", "Add at least one medicine to the bill.", { field: "lines" });
      if (lines.length > HELD_MAX_LINES) return problem(422, "SALES_HELD_TOO_MANY_LINES", `A suspended bill can have at most ${HELD_MAX_LINES} medicines. Bill part of it first.`, { field: "lines" });
      for (const [i, l] of lines.entries()) {
        if (!HELD_QTY.test(l.qty ?? "") || !/[1-9]/.test(l.qty ?? "")) return problem(400, "SALES_HELD_QTY_INVALID", "Enter a quantity below 100000, with up to 4 decimals.", { field: `lines[${i}].qty` });
        if (l.freeQty && !HELD_QTY.test(l.freeQty)) return problem(400, "SALES_HELD_FREE_QTY_INVALID", "Enter a quantity below 100000, with up to 4 decimals.", { field: `lines[${i}].freeQty` });
        if ((l.mrp && !HELD_MONEY.test(l.mrp)) || (l.rate && !HELD_MONEY.test(l.rate))) return problem(400, "SALES_HELD_AMOUNT_INVALID", "Enter an amount of 0 or more and below 10000000, with up to 4 decimals.", { field: `lines[${i}].mrp` });
        if (l.discountPct && !HELD_PERCENT.test(l.discountPct)) return problem(400, "SALES_HELD_DISCOUNT_INVALID", "Enter a discount from 0 to 100, with up to 4 decimals.", { field: `lines[${i}].discountPct` });
      }
      const branch = heldBranch(tenant);
      if (store.bills.filter((x) => x.branchId === branch.id && x.status === "HELD").length >= HELD_MAX_OPEN) return problem(409, "SALES_HELD_LIMIT_REACHED", `This branch already has ${HELD_MAX_OPEN} suspended bills. Finish or discard one before holding another.`);
      const bill: MockHeldBill = {
        id: newId(), branchId: branch.id, branchName: branch.name, label: label || undefined, customerName: tidyName(b.customerName ?? "") || undefined, notes: notes || undefined, status: "HELD", heldAt: new Date().toISOString(), heldById: user.id, heldByName: user.fullName, version: 0,
        lines: lines.map((l, i) => ({ lineNo: i + 1, itemId: l.itemId ?? "", itemName: HELD_ITEMS.find((x) => x[0] === l.itemId)?.[1] ?? "Medicine", qty: String(l.qty), freeQty: l.freeQty || "0", mrp: l.mrp || undefined, rate: l.rate || undefined, discountPct: l.discountPct || undefined })),
      };
      saveHeldStore(tenant, { ...store, bills: [...store.bills, bill], keys: key ? { ...store.keys, [`${user.id}:${key}`]: bill.id } : store.keys });
      return HttpResponse.json(heldDetail(bill), { status: 201, headers: { ETag: `"${bill.version}"`, Location: `/api/v1/sales/held-bills/${bill.id}` } });
    }),
  ),
  http.post(
    `${API}/sales/held-bills/:id/discard`,
    withAuth(({ user, tenant, request, params }) => {
      if (heldFlag("error")) return problem(500, "HTTP_500", "Server error.");
      if (!permissionsOf(user).includes("sales.held.manage")) return denied();
      const store = heldStore(tenant);
      const bill = store.bills.find((x) => x.id === params.id);
      if (!bill) return problem(404, "SALES_HELD_NOT_FOUND", "This suspended bill doesn't exist.");
      const v = grnVersion(request);
      if (v === null) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (bill.status !== "HELD") return problem(409, "SALES_HELD_NOT_HELD", `Only a suspended bill can be discarded. This one is ${bill.status.toLowerCase()}.`);
      if (v !== bill.version) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      const next: MockHeldBill = { ...bill, status: "DISCARDED", discardedAt: new Date().toISOString(), discardedById: user.id, discardedByName: user.fullName, version: bill.version + 1 };
      saveHeldStore(tenant, { ...store, bills: store.bills.map((x) => (x.id === next.id ? next : x)) });
      return heldReply(next);
    }),
  ),
];

// Free-quantity schemes (PRC-04, /wholesale/free-quantity). Same rules as FreeQtySchemeService: quantities above 0 and
// below 100000 with up to 3 decimals, no two active schemes of one medicine overlapping in use and dates.
type MockScheme = { id: string; itemId: string; appliesTo: "SALE" | "PURCHASE" | "BOTH"; buyQty: string; freeQty: string; validFrom: string; validTo?: string; active: boolean; notes?: string; updatedAt: string; version: number };
const SCHEME_QTY = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
const schemeDay = (offset: number) => {
  const d = new Date();
  d.setDate(d.getDate() + offset);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
};
const qty3 = (t: string) => Number(t).toFixed(3);
let schemeState: MockScheme[] | null = null;
/** E2E only: sessionStorage "meno.mock.schemes" = "empty" (none yet) or "error". */
const schemeMode = () => {
  try {
    return sessionStorage.getItem("meno.mock.schemes");
  } catch {
    return null;
  }
};
const mockSchemes = (): MockScheme[] => {
  if (schemeMode() === "empty") return [];
  const items = mockItems();
  const at = new Date().toISOString();
  return (schemeState ??= [
    { id: "00000000-0000-7000-8000-5c4e00000001", itemId: items[0]!.id, appliesTo: "SALE", buyQty: "10.000", freeQty: "1.000", validFrom: schemeDay(-30), active: true, notes: "Distributor offer", updatedAt: at, version: 0 },
    { id: "00000000-0000-7000-8000-5c4e00000002", itemId: items[1]!.id, appliesTo: "PURCHASE", buyQty: "20.000", freeQty: "2.000", validFrom: schemeDay(10), validTo: schemeDay(40), active: true, updatedAt: at, version: 0 },
    { id: "00000000-0000-7000-8000-5c4e00000003", itemId: items[2]!.id, appliesTo: "BOTH", buyQty: "5.000", freeQty: "0.500", validFrom: schemeDay(-90), validTo: schemeDay(-10), active: true, updatedAt: at, version: 0 },
    { id: "00000000-0000-7000-8000-5c4e00000004", itemId: items[3]!.id, appliesTo: "SALE", buyQty: "12.000", freeQty: "1.000", validFrom: schemeDay(-5), active: false, updatedAt: at, version: 1 },
  ]);
};
const schemeStateOf = (s: MockScheme) => {
  const today = schemeDay(0);
  if (!s.active) return "OFF";
  if (s.validFrom > today) return "UPCOMING";
  return s.validTo && s.validTo < today ? "ENDED" : "CURRENT";
};
const schemeView = (s: MockScheme) => {
  const item = mockItems().find((i) => i.id === s.itemId);
  return { ...s, itemCode: item?.code, itemName: item?.name ?? "", state: schemeStateOf(s) };
};
const usesOverlap = (a: string, b: string) => a === "BOTH" || b === "BOTH" || a === b;
const schemeOverlap = (s: Omit<MockScheme, "id" | "updatedAt" | "version">, exceptId?: string) =>
  s.active &&
  mockSchemes().find(
    (o) => o.id !== exceptId && o.active && o.itemId === s.itemId && usesOverlap(o.appliesTo, s.appliesTo) && (!o.validTo || s.validFrom <= o.validTo) && (!s.validTo || o.validFrom <= s.validTo),
  );
/** The body's field rules, as the API checks them; null when it is fine. */
function schemeFieldProblem(b: Record<string, unknown>) {
  const field = (name: string, message: string) => problem(400, "COMMON_VALIDATION_FAILED", message, { errors: [{ field: name, message }] });
  const qtyMessage = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
  for (const f of ["buyQty", "freeQty"]) {
    const v = String(b[f] ?? "").trim();
    if (!SCHEME_QTY.test(v)) return field(f, qtyMessage);
    if (Number(v) <= 0) return problem(400, "PRICING_QTY_INVALID", qtyMessage, { errors: [{ field: f, message: qtyMessage }] });
  }
  if (!["SALE", "PURCHASE", "BOTH"].includes(String(b.appliesTo))) return field("appliesTo", "Choose where the scheme is used.");
  if (typeof b.validFrom !== "string" || !b.validFrom) return field("validFrom", "Pick the first day.");
  if (b.validTo && String(b.validTo) < b.validFrom) return problem(400, "PRICING_DATES_INVALID", "The last day can't be before the first day.");
  if (b.notes && String(b.notes).length > 200) return field("notes", "Keep notes to 200 characters.");
  return null;
}
const schemeHandlers = [
  http.get(
    `${API}/free-qty-schemes`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("pricing.scheme.view")) return denied();
      if (schemeMode() === "error") return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("PRICING_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const use = p.get("use");
      const state = p.get("state");
      const all = mockSchemes()
        .map(schemeView)
        .filter((s) => (!q || `${s.itemName} ${s.itemCode ?? ""}`.toLowerCase().includes(q)) && (!use || s.appliesTo === use || (use !== "BOTH" && s.appliesTo === "BOTH")) && (!state || s.state === state))
        .sort((a, b) => a.itemName.localeCompare(b.itemName) || b.validFrom.localeCompare(a.validFrom));
      return HttpResponse.json(pageOf(all, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])));
    }),
  ),
  http.get(
    `${API}/free-qty-schemes/:id`,
    withAuth(({ user, params }) => {
      if (!permissionsOf(user).includes("pricing.scheme.view")) return denied();
      const s = mockSchemes().find((x) => x.id === params.id);
      return s ? HttpResponse.json(schemeView(s), { headers: { ETag: `"${s.version}"` } }) : problem(404, "PRICING_SCHEME_NOT_FOUND", "This scheme doesn't exist.");
    }),
  ),
  http.post(
    `${API}/free-qty-schemes`,
    withAuth(async ({ user, request }) => {
      if (!permissionsOf(user).includes("pricing.scheme.manage")) return denied();
      const b = (await request.json()) as Record<string, unknown>;
      const item = mockItems().find((i) => i.id === b.itemId);
      if (!item) return problem(404, "PRICING_ITEM_NOT_FOUND", "This medicine doesn't exist.");
      const bad = schemeFieldProblem(b);
      if (bad) return bad;
      if (!item.active) return problem(422, "PRICING_ITEM_INACTIVE", "This medicine is inactive. Make it active first.");
      const next = { itemId: item.id, appliesTo: b.appliesTo as MockScheme["appliesTo"], buyQty: qty3(String(b.buyQty)), freeQty: qty3(String(b.freeQty)), validFrom: String(b.validFrom), validTo: (b.validTo as string | undefined) || undefined, active: true, notes: (b.notes as string | undefined)?.trim() || undefined };
      const other = schemeOverlap(next);
      if (other) return problem(409, "PRICING_SCHEME_OVERLAP", "This medicine already has an active scheme for these dates. Change or switch off that one first.", { otherSchemeId: other.id });
      const s: MockScheme = { ...next, id: newId(), updatedAt: new Date().toISOString(), version: 0 };
      mockSchemes().push(s);
      return HttpResponse.json(schemeView(s), { status: 201, headers: { ETag: `"${s.version}"` } });
    }),
  ),
  http.put(
    `${API}/free-qty-schemes/:id`,
    withAuth(async ({ user, request, params }) => {
      if (!permissionsOf(user).includes("pricing.scheme.manage")) return denied();
      const s = mockSchemes().find((x) => x.id === params.id);
      if (!s) return problem(404, "PRICING_SCHEME_NOT_FOUND", "This scheme doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== s.version) return conflict();
      const b = (await request.json()) as Record<string, unknown>;
      const bad = schemeFieldProblem(b);
      if (bad) return bad;
      const next = { itemId: s.itemId, appliesTo: b.appliesTo as MockScheme["appliesTo"], buyQty: qty3(String(b.buyQty)), freeQty: qty3(String(b.freeQty)), validFrom: String(b.validFrom), validTo: (b.validTo as string | undefined) || undefined, active: b.active !== false, notes: (b.notes as string | undefined)?.trim() || undefined };
      const other = schemeOverlap(next, s.id);
      if (other) return problem(409, "PRICING_SCHEME_OVERLAP", "This medicine already has an active scheme for these dates. Change or switch off that one first.", { otherSchemeId: other.id });
      const same = (Object.keys(next) as (keyof typeof next)[]).every((k) => next[k] === s[k]);
      if (!same) Object.assign(s, next, { updatedAt: new Date().toISOString(), version: s.version + 1 });
      return HttpResponse.json(schemeView(s), { headers: { ETag: `"${s.version}"` } });
    }),
  ),
];

// Trade schemes (PRC-05, PRC-10, WHS-08, /wholesale/schemes). Same rules as TradeSchemeService: shape per kind, percentages
// above 0 up to 100, amounts above 0, no two active schemes of one scope overlapping, a retailer's scheme replacing the
// general one, the highest spend reached winning, free goods once per bill.
type MockTradeKind = "ITEM_PERCENT" | "VALUE_PERCENT" | "VALUE_FREE_GOODS";
type MockTrade = { id: string; name: string; kind: MockTradeKind; itemId?: string; partyId?: string; minSpend?: string; discountPct?: string; freeItemId?: string; freeQty?: string; validFrom: string; validTo?: string; active: boolean; notes?: string; updatedAt: string; version: number };
const TRADE_PCT = /^(0|[1-9][0-9]{0,2})(\.[0-9]{1,2})?$/;
const TRADE_AMOUNT = /^(0|[1-9][0-9]{0,9})(\.[0-9]{1,2})?$/;
const TRADE_PARTY = "00000000-0000-4000-8000-000000000b03";
let tradeState: MockTrade[] | null = null;
/** E2E only: sessionStorage "meno.mock.trade" = "empty" (none yet) or "error". */
const tradeMode = () => {
  try {
    return sessionStorage.getItem("meno.mock.trade");
  } catch {
    return null;
  }
};
const mockTrade = (): MockTrade[] => {
  if (tradeMode() === "empty") return [];
  const items = mockItems();
  const at = new Date().toISOString();
  const id = (n: number) => `00000000-0000-7000-8000-7a4e0000000${n}`;
  return (tradeState ??= [
    { id: id(1), name: "Paracetamol festival", kind: "ITEM_PERCENT", itemId: items[0]!.id, discountPct: "5.00", validFrom: schemeDay(-30), active: true, notes: "Diwali", updatedAt: at, version: 0 },
    { id: id(2), name: "Spend 10k get 4% off", kind: "VALUE_PERCENT", minSpend: "10000.00", discountPct: "4.00", validFrom: schemeDay(-10), active: true, updatedAt: at, version: 0 },
    { id: id(3), name: "Gift on 5k", kind: "VALUE_FREE_GOODS", minSpend: "5000.00", freeItemId: items[1]!.id, freeQty: "2.000", validFrom: schemeDay(10), active: true, updatedAt: at, version: 0 },
    { id: id(4), name: "Old spend offer", kind: "VALUE_PERCENT", minSpend: "2000.00", discountPct: "1.00", validFrom: schemeDay(-90), validTo: schemeDay(-5), active: true, updatedAt: at, version: 0 },
    { id: id(5), name: "Example Medicals 8k deal", kind: "VALUE_PERCENT", partyId: TRADE_PARTY, minSpend: "8000.00", discountPct: "6.00", validFrom: schemeDay(-5), active: false, updatedAt: at, version: 1 },
    { id: id(6), name: "Para for Example Medicals", kind: "ITEM_PERCENT", itemId: items[0]!.id, partyId: TRADE_PARTY, discountPct: "3.00", validFrom: schemeDay(-20), active: true, updatedAt: at, version: 0 },
  ]);
};
const tradeStateOf = (s: MockTrade) => {
  const today = schemeDay(0);
  if (!s.active) return "OFF";
  if (s.validFrom > today) return "UPCOMING";
  return s.validTo && s.validTo < today ? "ENDED" : "CURRENT";
};
const tradeView = (s: MockTrade) => ({
  ...s,
  itemName: s.itemId ? mockItems().find((i) => i.id === s.itemId)?.name : undefined,
  partyName: s.partyId ? MOCK_CUSTOMERS.find((c) => c.id === s.partyId)?.name : undefined,
  freeItemName: s.freeItemId ? mockItems().find((i) => i.id === s.freeItemId)?.name : undefined,
  state: tradeStateOf(s),
});
const tradeOverlap = (s: Pick<MockTrade, "kind" | "itemId" | "partyId" | "minSpend" | "validFrom" | "validTo" | "active">, exceptId?: string) =>
  s.active &&
  mockTrade().find(
    (o) =>
      o.id !== exceptId && o.active && o.kind === s.kind && o.itemId === s.itemId && o.partyId === s.partyId && Number(o.minSpend ?? -1) === Number(s.minSpend ?? -1) &&
      (!o.validTo || s.validFrom <= o.validTo) && (!s.validTo || o.validFrom <= s.validTo),
  );
const tradeMoney = (n: number) => n.toFixed(2);
/** The body's field rules, as the API checks them; null when it is fine. `kind` is the saved kind on a change. */
function tradeProblem(kind: string, b: Record<string, unknown>) {
  const field = (name: string, message: string, code = "COMMON_VALIDATION_FAILED") => problem(400, code, message, { errors: [{ field: name, message }] });
  const name = String(b.name ?? "").trim();
  if (!name || name.length > 80) return field("name", "Give the scheme a name of up to 80 characters.", "PRICING_SCHEME_NAME_INVALID");
  if (typeof b.validFrom !== "string" || !b.validFrom) return field("validFrom", "Choose the first day.");
  if (b.validTo && String(b.validTo) < b.validFrom) return problem(400, "PRICING_DATES_INVALID", "The last day can't be before the first day.");
  if (b.notes && String(b.notes).length > 200) return field("notes", "Keep notes to 200 characters.");
  const pct = (v: unknown) => typeof v === "string" && TRADE_PCT.test(v) && Number(v) > 0 && Number(v) <= 100;
  const amount = (v: unknown) => typeof v === "string" && TRADE_AMOUNT.test(v) && Number(v) > 0;
  if (kind !== "VALUE_FREE_GOODS" && !pct(b.discountPct)) return field("discountPct", "Enter a percentage above 0 and up to 100, with up to 2 decimals.", "PRICING_DISCOUNT_INVALID");
  if (kind !== "ITEM_PERCENT" && !amount(b.minSpend)) return field("minSpend", "Enter an amount above 0, with up to 2 decimals.", "PRICING_AMOUNT_INVALID");
  if (kind === "VALUE_FREE_GOODS") {
    if (!b.freeItemId) return field("freeItemId", "Choose the medicine given free.", "PRICING_SCHEME_SHAPE_INVALID");
    if (!SCHEME_QTY.test(String(b.freeQty ?? "")) || Number(b.freeQty) <= 0) return field("freeQty", "Enter a quantity above 0 and below 100000, with up to 3 decimals.", "PRICING_QTY_INVALID");
  }
  return null;
}
const tradeHandlers = [
  http.get(
    `${API}/trade-schemes`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("pricing.scheme.view")) return denied();
      if (tradeMode() === "error") return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return invalid("PRICING_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
      const kind = p.get("kind");
      const state = p.get("state");
      const all = mockTrade()
        .map(tradeView)
        .filter((s) => (!q || `${s.name} ${s.itemName ?? ""} ${s.partyName ?? ""}`.toLowerCase().includes(q)) && (!kind || s.kind === kind) && (!state || s.state === state))
        .sort((a, b) => a.name.localeCompare(b.name) || b.validFrom.localeCompare(a.validFrom));
      return HttpResponse.json(pageOf(all, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])));
    }),
  ),
  http.get(
    `${API}/trade-schemes/:id`,
    withAuth(({ user, params }) => {
      if (!permissionsOf(user).includes("pricing.scheme.view")) return denied();
      const s = mockTrade().find((x) => x.id === params.id);
      return s ? HttpResponse.json(tradeView(s), { headers: { ETag: `"${s.version}"` } }) : problem(404, "PRICING_SCHEME_NOT_FOUND", "This scheme doesn't exist.");
    }),
  ),
  http.post(
    `${API}/trade-schemes`,
    withAuth(async ({ user, request }) => {
      if (!permissionsOf(user).includes("pricing.scheme.manage")) return denied();
      const b = (await request.json()) as Record<string, unknown>;
      const kind = String(b.kind);
      if (!["ITEM_PERCENT", "VALUE_PERCENT", "VALUE_FREE_GOODS"].includes(kind)) return problem(400, "COMMON_VALIDATION_FAILED", "Choose the kind of scheme.", { errors: [{ field: "kind", message: "Choose the kind of scheme." }] });
      if (kind === "ITEM_PERCENT" && !b.itemId) return problem(400, "PRICING_SCHEME_SHAPE_INVALID", "Choose the medicine this scheme is for.", { field: "itemId" });
      for (const f of ["itemId", "freeItemId"] as const) {
        if (!b[f]) continue;
        const it = mockItems().find((i) => i.id === b[f]);
        if (!it) return problem(404, "PRICING_ITEM_NOT_FOUND", "This medicine doesn't exist.", { field: f });
        if (!it.active) return problem(422, "PRICING_ITEM_INACTIVE", "This medicine is not active, so it can't be used in a new scheme.", { field: f });
      }
      if (b.partyId && !MOCK_CUSTOMERS.some((c) => c.id === b.partyId)) return problem(404, "PRICING_PARTY_NOT_FOUND", "This retailer doesn't exist.", { field: "partyId" });
      const bad = tradeProblem(kind, b);
      if (bad) return bad;
      const next = { name: String(b.name).trim(), kind: kind as MockTradeKind, itemId: (b.itemId as string) || undefined, partyId: (b.partyId as string) || undefined, minSpend: kind === "ITEM_PERCENT" ? undefined : tradeMoney(Number(b.minSpend)), discountPct: kind === "VALUE_FREE_GOODS" ? undefined : tradeMoney(Number(b.discountPct)), freeItemId: kind === "VALUE_FREE_GOODS" ? String(b.freeItemId) : undefined, freeQty: kind === "VALUE_FREE_GOODS" ? Number(b.freeQty).toFixed(3) : undefined, validFrom: String(b.validFrom), validTo: (b.validTo as string | undefined) || undefined, active: true, notes: (b.notes as string | undefined)?.trim() || undefined };
      const other = tradeOverlap(next);
      if (other) return problem(409, "PRICING_SCHEME_OVERLAP", "A scheme with the same scope is already active on some of these dates. Change the dates or switch the other scheme off first.", { otherSchemeId: other.id });
      const s: MockTrade = { ...next, id: newId(), updatedAt: new Date().toISOString(), version: 0 };
      mockTrade().push(s);
      return HttpResponse.json(tradeView(s), { status: 201, headers: { ETag: `"${s.version}"` } });
    }),
  ),
  http.put(
    `${API}/trade-schemes/:id`,
    withAuth(async ({ user, request, params }) => {
      if (!permissionsOf(user).includes("pricing.scheme.manage")) return denied();
      const s = mockTrade().find((x) => x.id === params.id);
      if (!s) return problem(404, "PRICING_SCHEME_NOT_FOUND", "This scheme doesn't exist.");
      if (!request.headers.get("If-Match")) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (ifMatchOf(request) !== s.version) return conflict();
      const b = (await request.json()) as Record<string, unknown>;
      const bad = tradeProblem(s.kind, b);
      if (bad) return bad;
      const next = { ...s, name: String(b.name).trim(), minSpend: s.kind === "ITEM_PERCENT" ? undefined : tradeMoney(Number(b.minSpend)), discountPct: s.kind === "VALUE_FREE_GOODS" ? undefined : tradeMoney(Number(b.discountPct)), freeItemId: s.kind === "VALUE_FREE_GOODS" ? String(b.freeItemId) : undefined, freeQty: s.kind === "VALUE_FREE_GOODS" ? Number(b.freeQty).toFixed(3) : undefined, validFrom: String(b.validFrom), validTo: (b.validTo as string | undefined) || undefined, active: b.active !== false, notes: (b.notes as string | undefined)?.trim() || undefined };
      const other = tradeOverlap(next, s.id);
      if (other) return problem(409, "PRICING_SCHEME_OVERLAP", "A scheme with the same scope is already active on some of these dates. Change the dates or switch the other scheme off first.", { otherSchemeId: other.id });
      const keys = ["name", "minSpend", "discountPct", "freeItemId", "freeQty", "validFrom", "validTo", "active", "notes"] as const;
      if (!keys.every((k) => next[k] === s[k])) Object.assign(s, next, { updatedAt: new Date().toISOString(), version: s.version + 1 });
      return HttpResponse.json(tradeView(s), { headers: { ETag: `"${s.version}"` } });
    }),
  ),
  http.post(
    `${API}/trade-schemes/evaluate`,
    withAuth(async ({ user, request }) => {
      if (!permissionsOf(user).includes("pricing.scheme.view")) return denied();
      const b = (await request.json()) as { partyId?: string; date?: string; lines?: { itemId: string; amount: string }[] };
      const lines = b.lines ?? [];
      if (lines.length === 0 || lines.some((l) => !TRADE_AMOUNT.test(String(l.amount)))) return problem(400, "COMMON_VALIDATION_FAILED", "Add at least one line, with an amount of up to 2 decimals.");
      if (b.partyId && !MOCK_CUSTOMERS.some((c) => c.id === b.partyId)) return problem(404, "PRICING_PARTY_NOT_FOUND", "This retailer doesn't exist.", { field: "partyId" });
      const day = b.date ?? schemeDay(0);
      const usable = mockTrade().filter((s) => s.active && s.validFrom <= day && (!s.validTo || s.validTo >= day) && (!s.partyId || s.partyId === b.partyId));
      const spec = (s: MockTrade) => (s.partyId ? 2 : 0) + (s.itemId ? 1 : 0);
      const best = (list: MockTrade[]) => [...list].sort((a, c) => spec(c) - spec(a) || Number(c.minSpend ?? 0) - Number(a.minSpend ?? 0))[0];
      const spendOf = (s: MockTrade) => lines.filter((l) => !s.itemId || s.itemId === l.itemId).reduce((n, l) => n + Number(l.amount), 0);
      const reached = (kind: MockTradeKind) => best(usable.filter((s) => s.kind === kind && spendOf(s) >= Number(s.minSpend)));
      const value = reached("VALUE_PERCENT");
      const free = reached("VALUE_FREE_GOODS");
      const order = "SCHEME_FIRST"; // the tenant default; the mock settings page owns changing it
      const party = b.partyId === TRADE_PARTY ? { tradeDiscountPct: "2.50", cashDiscountPct: "1.50" } : {};
      return HttpResponse.json({
        date: day,
        billSpend: tradeMoney(lines.reduce((n, l) => n + Number(l.amount), 0)),
        lines: lines.map((l, index) => {
          const s = best(usable.filter((x) => x.kind === "ITEM_PERCENT" && x.itemId === l.itemId));
          return { index, itemId: l.itemId, schemeId: s?.id, schemeName: s?.name, schemePct: s?.discountPct, retailerWise: Boolean(s?.partyId) };
        }),
        valueDiscount: value && { schemeId: value.id, schemeName: value.name, discountPct: value.discountPct, spend: tradeMoney(spendOf(value)), minSpend: value.minSpend, retailerWise: Boolean(value.partyId) },
        freeGoods: free && { schemeId: free.id, schemeName: free.name, freeItemId: free.freeItemId, freeItemName: mockItems().find((i) => i.id === free.freeItemId)?.name, freeQty: free.freeQty, spend: tradeMoney(spendOf(free)), minSpend: free.minSpend, retailerWise: Boolean(free.partyId) },
        discountOrder: order,
        ...party,
      });
    }),
  ),
];

// GST rate changes (GST-15, /gst/rate-changes). Same rules as RateChangeService: a date of today or later, 1 to 200
// HSNs each once, a rate valid on that date; per HSN CHANGE / NEW / SAME / LATER_RATE, only the first two apply.
type MockChangeLine = { hsn: string; status: string; oldRate?: string; oldCess?: string; medicineCount: number; batchCount: number; stockQty: string; stockValue: string; openOrderCount: number };
type MockRateChange = { id: string; effectiveFrom: string; taxRateId: string; rate: string; cess: string; hsnCount: number; notes?: string; createdAt: string; createdByName: string; lines: MockChangeLine[] };
const mockRateChanges: MockRateChange[] = [];
/** Synthetic impact per HSN (the mock medicines carry no HSN): codes starting 1234 touch some stock, others none. */
const mockImpact = (hsn: string) =>
  hsn.startsWith("1234") ? { medicineCount: 3, batchCount: 2, stockQty: "120.0000", stockValue: "1500.5000", openOrderCount: 1 } : { medicineCount: 0, batchCount: 0, stockQty: "0.0000", stockValue: "0.0000", openOrderCount: 0 };
/** E2E only: sessionStorage "meno.mock.rateChanges" = "error" fails the history list. */
const rateChangeMode = () => {
  try {
    return sessionStorage.getItem("meno.mock.rateChanges");
  } catch {
    return null;
  }
};
function checkRateChange(b: Record<string, unknown>) {
  const hsns = Array.isArray(b.hsns) ? (b.hsns as unknown[]).map((h) => String(h).trim()) : [];
  if (hsns.length < 1 || hsns.length > 200) return problem(400, "COMMON_VALIDATION_FAILED", "Choose 1 to 200 HSN codes.", { errors: [{ field: "hsns", message: "Choose 1 to 200 HSN codes." }] });
  const bad = hsns.find((h) => !/^[0-9]{4}([0-9]{2}){0,2}$/.test(h));
  if (bad) return problem(400, "COMMON_VALIDATION_FAILED", "Enter a 4, 6 or 8 digit HSN code.", { errors: [{ field: "hsns[0]", message: "Enter a 4, 6 or 8 digit HSN code." }] });
  const dup = hsns.find((h, i) => hsns.indexOf(h) !== i);
  if (dup) return fieldProblem(400, "TAX_CHANGE_HSN_DUPLICATE", `HSN ${dup} is in the list twice. Keep it once.`, "hsns");
  const from = String(b.effectiveFrom ?? "");
  if (!/^\d{4}-\d{2}-\d{2}$/.test(from)) return invalid("COMMON_VALIDATION_FAILED", "Pick a date.");
  if (from < localToday()) return fieldProblem(400, "TAX_CHANGE_DATE_PAST", "The change date can't be in the past.", "effectiveFrom");
  const rate = mockTaxRates.find((r) => r.id === b.taxRateId);
  if (!rate) return fieldProblem(400, "TAX_RATE_NOT_FOUND", "Choose one of your tax rates.", "taxRateId");
  if (from < rate.validFrom || (rate.validTo && from > rate.validTo)) return fieldProblem(409, "TAX_RATE_PERIOD_MISMATCH", `This rate applies from ${rate.validFrom}${rate.validTo ? ` to ${rate.validTo}` : ""}. Pick a change date inside that period.`, "effectiveFrom");
  const lines = hsns.map((hsn) => {
    const current = mockHsnRates.find((h) => h.hsn === hsn && h.validFrom <= from && (!h.validTo || h.validTo >= from));
    const currentRate = current && mockTaxRates.find((r) => r.id === current.taxRateId);
    const later = mockHsnRates.some((h) => h.hsn === hsn && h.validFrom >= from);
    const status = later ? "LATER_RATE" : !currentRate ? "NEW" : currentRate.rate === rate.rate && currentRate.cess === rate.cess ? "SAME" : "CHANGE";
    return { line: { hsn, status, oldRate: currentRate?.rate, oldCess: currentRate?.cess, ...mockImpact(hsn) } as MockChangeLine, current };
  });
  return { hsns, from, rate, lines };
}
const sumLines = (lines: MockChangeLine[]) => ({
  medicineCount: lines.reduce((n, l) => n + l.medicineCount, 0),
  batchCount: lines.reduce((n, l) => n + l.batchCount, 0),
  stockQty: d(lines.reduce((n, l) => n + Number(l.stockQty), 0)).toFixed(4),
  stockValue: d(lines.reduce((n, l) => n + Number(l.stockValue), 0)).toFixed(4),
  openOrderCount: lines.reduce((n, l) => n + l.openOrderCount, 0),
});
const rateChangeHandlers = [
  http.get(
    `${API}/gst/rate-changes`,
    withAuth(({ user, request }) => {
      if (!canTax(user)) return denied();
      if (rateChangeMode() === "error") return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const hsn = p.get("hsn");
      const all = mockRateChanges
        .filter((c) => !hsn || c.lines.some((l) => l.hsn.includes(hsn)))
        .sort((a, b) => b.effectiveFrom.localeCompare(a.effectiveFrom) || b.id.localeCompare(a.id))
        .map(({ lines: _lines, ...summary }) => summary);
      return HttpResponse.json(pageOf(all, new URLSearchParams([["page", p.get("page") ?? "0"], ["size", p.get("size") ?? "25"]])));
    }),
  ),
  http.post(
    `${API}/gst/rate-changes/preview`,
    withAuth(async ({ user, request }) => {
      if (!canTax(user)) return denied();
      const c = checkRateChange((await request.json()) as Record<string, unknown>);
      if (c instanceof Response) return c;
      const lines = c.lines.map((l) => l.line);
      return HttpResponse.json({ effectiveFrom: c.from, taxRateId: c.rate.id, rate: c.rate.rate, cess: c.rate.cess, applicable: lines.every((l) => l.status === "CHANGE" || l.status === "NEW"), lines, totals: sumLines(lines) });
    }),
  ),
  http.get(
    `${API}/gst/rate-changes/:id`,
    withAuth(({ user, params }) => {
      if (!canTax(user)) return denied();
      const c = mockRateChanges.find((x) => x.id === params.id);
      return c ? HttpResponse.json({ ...c, totals: sumLines(c.lines) }) : problem(404, "TAX_CHANGE_NOT_FOUND", "This GST rate change doesn't exist.");
    }),
  ),
  http.post(
    `${API}/gst/rate-changes`,
    withAuth(async ({ user, request }) => {
      if (!canTax(user)) return denied();
      const b = (await request.json()) as Record<string, unknown>;
      const c = checkRateChange(b);
      if (c instanceof Response) return c;
      const refused = c.lines.filter((l) => l.line.status !== "CHANGE" && l.line.status !== "NEW").map((l) => l.line.hsn);
      if (refused.length) return problem(409, "TAX_CHANGE_NOT_APPLICABLE", `Some HSN codes can't take this change: ${refused.join(", ")}. Remove them, or end their later rate first.`, { hsns: refused });
      const at = new Date().toISOString();
      const dayBefore = (() => {
        const t = new Date(`${c.from}T00:00:00`);
        t.setDate(t.getDate() - 1);
        return `${t.getFullYear()}-${String(t.getMonth() + 1).padStart(2, "0")}-${String(t.getDate()).padStart(2, "0")}`;
      })();
      for (const { line, current } of c.lines) {
        if (current) Object.assign(current, { validTo: dayBefore, version: current.version + 1, updatedAt: at });
        mockHsnRates.push({ id: newId(), hsn: line.hsn, taxRateId: c.rate.id, validFrom: c.from, updatedAt: at, version: 0 });
      }
      const notes = typeof b.notes === "string" && b.notes.trim() ? b.notes.trim() : undefined;
      const lines = c.lines.map((l) => l.line).sort((x, y) => x.hsn.localeCompare(y.hsn));
      const saved: MockRateChange = { id: newId(), effectiveFrom: c.from, taxRateId: c.rate.id, rate: c.rate.rate, cess: c.rate.cess, hsnCount: lines.length, notes, createdAt: at, createdByName: user.fullName ?? "Owner", lines };
      mockRateChanges.push(saved);
      return HttpResponse.json({ ...saved, totals: sumLines(lines) }, { status: 201 });
    }),
  ),
];

// ---- Invoice validation (GST-11): synthetic checked purchase invoices, dated today so the default range shows them.
// Amounts and rates are placeholders; the issues are what InvoiceGstCheck would say about these numbers.
type MockIssue = { code: string; severity: "ERROR" | "WARNING"; lineNo?: number; message: string };
type MockInvoiceCheck = { id: string; docNo: string; status: string; supplierName: string; supplierGstin?: string; supplyType: string; taxable: string; cgst: string; sgst: string; igst: string; grand: string; tax: string; hsn?: string; rate: string; expected?: string; issues: MockIssue[] };
const MOCK_INVOICE_CHECKS: MockInvoiceCheck[] = [
  { id: "00000000-0000-4000-8000-000000000f01", docNo: "PI/26-27/000001", status: "POSTED", supplierName: "Sample Distributors", supplierGstin: "33AAAAA1111A1Z3", supplyType: "INTRA_STATE", taxable: "1000.0000", cgst: "11.2500", sgst: "11.2500", igst: "0.0000", grand: "1022.5000", tax: "22.5000",  hsn: "1234", rate: "2.25", expected: "2.25", issues: [] },
  { id: "00000000-0000-4000-8000-000000000f02", docNo: "PI/26-27/000002", status: "DRAFT", supplierName: "Outstate Pharma", supplierGstin: "29BBBBB2222B1ZD", supplyType: "INTER_STATE", taxable: "1000.0000", cgst: "11.2500", sgst: "11.2500", igst: "0.0000", grand: "1022.5000", tax: "22.5000",  hsn: "1234", rate: "2.25", expected: "2.25", issues: [{ code: "WRONG_TAX_TYPE", severity: "ERROR", lineNo: 1, message: "Line 1 (Sample Syrup): the supplier is in another state, so the tax is IGST, not CGST + SGST." }] },
  { id: "00000000-0000-4000-8000-000000000f03", docNo: "PI/26-27/000003", status: "DRAFT", supplierName: "Sample Distributors", supplierGstin: "33AAAAA1111A1Z3", supplyType: "INTRA_STATE", taxable: "500.0000", cgst: "5.6300", sgst: "5.6300", igst: "0.0000", grand: "511.2600", tax: "11.2600",  hsn: "1234", rate: "2.25", expected: "6.75", issues: [{ code: "RATE_MISMATCH", severity: "ERROR", lineNo: 1, message: "Line 1 (Sample Cream): charged 2.25% but HSN 1234 is 6.75% on this date." }, { code: "ROUND_OFF_LIMIT", severity: "ERROR", message: "Round-off 0.74 is more than 0.50." }] },
  { id: "00000000-0000-4000-8000-000000000f04", docNo: "PI/26-27/000004", status: "POSTED", supplierName: "Local Wholesaler", supplyType: "INTRA_STATE", taxable: "200.0000", cgst: "2.2500", sgst: "2.2500", igst: "0.0000", grand: "204.5000", tax: "4.5000",  hsn: "1234", rate: "2.25", expected: "2.25", issues: [{ code: "UNREGISTERED_SUPPLIER_TAX", severity: "WARNING", message: "The supplier has no GSTIN but GST is charged. Add the GSTIN or check the bill." }] },
];
const errorsOf = (c: MockInvoiceCheck) => c.issues.filter((i) => i.severity === "ERROR").length;
const warningsOf = (c: MockInvoiceCheck) => c.issues.filter((i) => i.severity === "WARNING").length;
const outcomeOf = (c: MockInvoiceCheck) => (errorsOf(c) > 0 ? "ERRORS" : warningsOf(c) > 0 ? "WARNINGS" : "CLEAN");
const invoiceCheckView = (c: MockInvoiceCheck, day: string) => ({
  id: c.id, docNo: c.docNo, docDate: day, supplierInvoiceNo: `S-${c.docNo.slice(-3)}`, supplierInvoiceDate: day, status: c.status, branchName: "Head office",
  supplierId: newId(), supplierName: c.supplierName, supplierGstin: c.supplierGstin, supplyType: c.supplyType, lineCount: 1, taxableTotal: c.taxable,
  taxTotal: c.tax, grandTotal: c.grand, errorCount: errorsOf(c), warningCount: warningsOf(c), issues: c.issues,
});
const validationHandlers = [
  http.get(
    `${API}/gst/validation/invoices`,
    withAuth(({ user, request }) => {
      if (!canTax(user)) return denied();
      const p = new URL(request.url).searchParams;
      const from = p.get("from") ?? "";
      const to = p.get("to") ?? "";
      if (!from || !to) return invalid("COMMON_VALIDATION_FAILED", "Pick the dates.");
      if (to < from) return fieldProblem(400, "TAX_VALIDATION_RANGE_INVALID", "The end date can't be before the start date.", "to");
      if ((Date.parse(to) - Date.parse(from)) / 86_400_000 >= 366) return fieldProblem(400, "TAX_VALIDATION_RANGE_INVALID", "Choose at most 366 days.", "to");
      const status = p.get("status")?.toUpperCase();
      if (status && !["DRAFT", "POSTED", "REVERSED"].includes(status)) return fieldProblem(400, "TAX_VALIDATION_STATUS_INVALID", "Choose draft, posted or reversed.", "status");
      const outcome = p.get("outcome")?.toUpperCase();
      if (outcome && !["ERRORS", "WARNINGS", "CLEAN"].includes(outcome)) return fieldProblem(400, "TAX_VALIDATION_OUTCOME_INVALID", "Choose errors, warnings or clean.", "outcome");
      const day = localToday();
      const inRange = day >= from && day <= to ? MOCK_INVOICE_CHECKS.filter((c) => (status ? c.status === status : c.status !== "REVERSED")) : [];
      const shown = inRange.filter((c) => !outcome || outcomeOf(c) === outcome).sort((a, b) => errorsOf(b) - errorsOf(a) || warningsOf(b) - warningsOf(a) || b.docNo.localeCompare(a.docNo));
      const withErrors = inRange.filter((c) => errorsOf(c) > 0).length;
      const warningsOnly = inRange.filter((c) => outcomeOf(c) === "WARNINGS").length;
      return HttpResponse.json({ ...pageOf(shown.map((c) => invoiceCheckView(c, day)), p), summary: { checked: inRange.length, withErrors, warningsOnly, clean: inRange.length - withErrors - warningsOnly } });
    }),
  ),
  http.get(
    `${API}/gst/validation/invoices/:id`,
    withAuth(({ user, params }) => {
      if (!canTax(user)) return denied();
      const c = MOCK_INVOICE_CHECKS.find((x) => x.id === params.id);
      if (!c) return problem(404, "TAX_VALIDATION_INVOICE_NOT_FOUND", "This invoice doesn't exist.");
      const line = { lineNo: 1, itemId: newId(), itemName: "Sample Syrup", hsn: c.hsn, taxable: c.taxable, gstRate: c.rate, expectedRate: c.expected, rateHsn: c.expected ? c.hsn : undefined, cgst: c.cgst, sgst: c.sgst, igst: c.igst, lineTotal: c.grand };
      return HttpResponse.json({ invoice: invoiceCheckView(c, localToday()), cgstTotal: c.cgst, sgstTotal: c.sgst, igstTotal: c.igst, cessTotal: "0.0000", roundOff: "0.0000", lines: [line] });
    }),
  ),
  http.get(
    `${API}/gst/validation/masters`,
    withAuth(({ user }) => {
      if (!canTax(user)) return denied();
      return HttpResponse.json({
        checkedOn: localToday(),
        itemsWithoutHsnCount: 2,
        itemsWithoutHsn: [
          { id: "00000000-0000-4000-8000-000000000f11", name: "Sample Lotion" },
          { id: "00000000-0000-4000-8000-000000000f12", name: "Sample Tablet" },
        ],
        unratedHsns: [{ hsn: "3401", itemCount: 3 }],
        partyIssues: [{ id: "00000000-0000-4000-8000-000000000f21", partyType: "SUPPLIER", code: "SUP-9", name: "Mismatch Traders", gstin: "29BBBBB2222B1ZD", stateCode: "33", issue: "STATE_MISMATCH", message: "The GSTIN starts with 29 but the state is 33." }],
      });
    }),
  ),
];

// ---- HSN summary (GST-02): synthetic grouped rows of this month's posted sales, dated today so the default range shows them.
// Rates, HSN codes and amounts are placeholders. E2E / dev switch, sessionStorage "meno.mock.hsn": "empty" (no posted invoices),
// "clean" (every medicine has an HSN), "error" (the report fails with a 500).
const MOCK_HSN_MAX_DAYS = 366;
const MOCK_HSN_BRANCHES = [
  { id: "00000000-0000-4000-8000-000000000d01", companyId: "00000000-0000-4000-8000-000000000e01", name: "Head office", code: "HO", headOffice: true },
  { id: "00000000-0000-4000-8000-000000000d02", companyId: "00000000-0000-4000-8000-000000000e02", name: "Dispensary counter", code: "DC", headOffice: false },
];
const MOCK_HSN_ROWS = [
  { hsn: "1234", missing: false, description: "2 medicines", itemCount: 2, unitCode: "STRIP", unitLabel: "Strip", rate: "2.25", lineCount: 3, totalQty: "16.0000", totalValue: "1022.5000", taxable: "1000.0000", cgst: "11.2500", sgst: "11.2500", igst: "0.0000", cess: "0.0000" },
  { hsn: "1234", missing: false, description: "Sample Syrup", itemCount: 1, unitCode: "BTL", unitLabel: "Bottle", rate: "6.75", lineCount: 1, totalQty: "2.5000", totalValue: "533.7500", taxable: "500.0000", cgst: "0.0000", sgst: "0.0000", igst: "33.7500", cess: "0.0000" },
  { hsn: "5678", missing: false, description: "Sample Cream", itemCount: 1, unitCode: "TUBE", unitLabel: "Tube", rate: "9.00", lineCount: 1, totalQty: "4.0000", totalValue: "218.0000", taxable: "200.0000", cgst: "9.0000", sgst: "9.0000", igst: "0.0000", cess: "0.0000" },
  { missing: true, description: "Sample Lotion", itemCount: 1, rate: "2.25", lineCount: 2, totalQty: "3.0000", totalValue: "102.2500", taxable: "100.0000", cgst: "1.1250", sgst: "1.1250", igst: "0.0000", cess: "0.0000" },
];
const hsnSumMoney = (rows: typeof MOCK_HSN_ROWS, key: "taxable" | "cgst" | "sgst" | "igst" | "totalValue") => {
  // cents in integers: the amounts are 4 dp strings and are never added as JS floats
  const cents = rows.reduce((n, r) => n + Math.round(Number(r[key]) * 10_000), 0);
  return `${Math.floor(cents / 10_000)}.${String(cents % 10_000).padStart(4, "0")}`;
};
const hsnSummaryHandlers = [
  http.get(
    `${API}/gst/hsn-summary/options`,
    withAuth(({ user }) => {
      if (!permissionsOf(user).includes("taxation.report.view")) return denied();
      return HttpResponse.json({
        maxDays: MOCK_HSN_MAX_DAYS,
        companies: MOCK_REGISTRATIONS.map((r) => ({ id: r.id, name: r.tradeName ?? r.legalName, gstin: r.gstin, primary: r.primary })),
        branches: MOCK_HSN_BRANCHES,
      });
    }),
  ),
  http.get(
    `${API}/gst/hsn-summary`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("taxation.report.view")) return denied();
      const p = new URL(request.url).searchParams;
      const from = p.get("from") ?? "";
      const to = p.get("to") ?? "";
      if (!from || !to) return invalid("COMMON_VALIDATION_FAILED", "Pick the dates.");
      if (from > to) return fieldProblem(400, "TAX_HSN_SUMMARY_RANGE_INVALID", "The 'from' date can't be after the 'to' date.", "from");
      if ((Date.parse(to) - Date.parse(from)) / 86_400_000 + 1 > MOCK_HSN_MAX_DAYS) return fieldProblem(400, "TAX_HSN_SUMMARY_WINDOW_TOO_LONG", `Pick a period of at most ${MOCK_HSN_MAX_DAYS} days.`, "to");
      const companyId = p.get("companyId");
      const branchId = p.get("branchId");
      if (companyId && !MOCK_REGISTRATIONS.some((r) => r.id === companyId)) return problem(404, "TAX_HSN_SUMMARY_COMPANY_NOT_FOUND", "This company doesn't exist.");
      const branch = branchId ? MOCK_HSN_BRANCHES.find((b) => b.id === branchId) : undefined;
      if (branchId && (!branch || (companyId && branch.companyId !== companyId))) return problem(404, "TAX_HSN_SUMMARY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
      const mode = sessionStorage.getItem("meno.mock.hsn");
      if (mode === "error") return problem(500, "HTTP_500", "Server error.");
      const day = localToday();
      // The sample sales belong to the head office of the primary company.
      const home = MOCK_HSN_BRANCHES[0];
      const mine = (!companyId || companyId === home?.companyId) && (!branchId || branchId === home?.id);
      const shown = mode === "empty" || day < from || day > to || !mine ? [] : MOCK_HSN_ROWS.filter((r) => mode !== "clean" || !r.missing);
      return HttpResponse.json({
        from,
        to,
        companyId: companyId ?? undefined,
        branchId: branchId ?? undefined,
        items: shown,
        totals: {
          totalValue: hsnSumMoney(shown, "totalValue"),
          taxable: hsnSumMoney(shown, "taxable"),
          cgst: hsnSumMoney(shown, "cgst"),
          sgst: hsnSumMoney(shown, "sgst"),
          igst: hsnSumMoney(shown, "igst"),
          cess: "0.0000",
          totalTax: hsnSumMoney(shown.map((r) => ({ ...r, taxable: String(Number(r.cgst) + Number(r.sgst) + Number(r.igst)) })), "taxable"),
          invoiceCount: shown.length ? 2 : 0,
          lineCount: shown.reduce((n, r) => n + r.lineCount, 0),
          missingHsnLines: shown.filter((r) => r.missing).reduce((n, r) => n + r.lineCount, 0),
        },
      });
    }),
  ),
];

// ---------------------------------------------------------------- doctor master (compliance DoctorController, PTY-05/32)
type MockDoctor = { id: string; tenantId: string; name: string } & Partial<Record<"qualification" | "regNo" | "councilState" | "specialisation" | "clinic" | "phone" | "line1" | "line2" | "pincode" | "stateCode" | "district" | "city", string | undefined>>;
const mockDoctors: (MockDoctor & { active: boolean; version: number; updatedAt: string })[] = [];
const DOCTOR_FIELDS = ["name", "qualification", "regNo", "councilState", "specialisation", "clinic", "phone", "line1", "line2", "pincode", "stateCode", "district", "city"] as const;
const doctorStateName = (code?: string) => STATES.find((s) => s.code === code)?.name;
const doctorView = (d: (typeof mockDoctors)[number]) => {
  const { tenantId: _tenantId, ...rest } = d;
  return { ...rest, councilStateName: doctorStateName(d.councilState), stateName: doctorStateName(d.stateCode) };
};
const regKey = (v?: string) => (v ?? "").replace(/\s/g, "").toLowerCase();
async function saveDoctor(request: Request, tenantId: string, id?: string) {
  const existing = id ? mockDoctors.find((d) => d.id === id && d.tenantId === tenantId) : undefined;
  if (id && !existing) return problem(404, "COMPLIANCE_DOCTOR_NOT_FOUND", "This doctor doesn't exist.");
  if (existing && ifMatchOf(request) !== existing.version) return conflict();
  const b = await body(request);
  const values = Object.fromEntries(DOCTOR_FIELDS.map((f) => [f, str(b[f])])) as Record<(typeof DOCTOR_FIELDS)[number], string | undefined>;
  if (!values.name) return invalid("COMMON_VALIDATION_FAILED", "Enter the doctor's name.");
  if (values.regNo && mockDoctors.some((d) => d.tenantId === tenantId && d.id !== id && d.councilState === values.councilState && regKey(d.regNo) === regKey(values.regNo)))
    return problem(409, "COMPLIANCE_DOCTOR_REGISTRATION_TAKEN", "A doctor with this registration number is already saved for this state council.", { field: "regNo" });
  const next = { ...values, name: values.name, id: existing?.id ?? newId(), tenantId, active: existing ? b.active !== false : true, version: existing ? existing.version + 1 : 0, updatedAt: new Date().toISOString() };
  if (existing) mockDoctors[mockDoctors.indexOf(existing)] = next;
  else mockDoctors.push(next);
  return HttpResponse.json(doctorView(next), { status: existing ? 200 : 201, headers: { ETag: `"${next.version}"` } });
}
const doctorHandlers = [
  http.get(
    `${API}/doctors/options`,
    withAuth(({ user }) => (permissionsOf(user).includes("compliance.doctor.view") ? HttpResponse.json({ states: STATES.map(({ code, name }) => ({ code, name })) }) : denied())),
  ),
  http.get(
    `${API}/doctors`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("compliance.doctor.view")) return denied();
      const query = new URL(request.url).searchParams;
      const q = (query.get("q") ?? "").toLowerCase();
      const active = query.get("active");
      const page = Number(query.get("page") ?? 0);
      const size = Number(query.get("size") ?? 25);
      const rows = mockDoctors
        .filter((d) => d.tenantId === user.tenantId && (active === null || String(d.active) === active))
        .filter((d) => !q || [d.name, d.regNo, d.clinic, d.phone].some((v) => v?.toLowerCase().includes(q)))
        .sort((a, b) => a.name.toLowerCase().localeCompare(b.name.toLowerCase()));
      return HttpResponse.json({ items: rows.slice(page * size, (page + 1) * size).map(doctorView), page, size, totalItems: rows.length, totalPages: Math.ceil(rows.length / size) });
    }),
  ),
  http.post(`${API}/doctors`, withAuth(({ user, request }) => (permissionsOf(user).includes("compliance.doctor.manage") ? saveDoctor(request, user.tenantId) : denied()))),
  http.put(`${API}/doctors/:id`, withAuth(({ user, request, params }) => (permissionsOf(user).includes("compliance.doctor.manage") ? saveDoctor(request, user.tenantId, String(params.id)) : denied()))),
];

// ---------------------------------------------------------------- pharmacist master (compliance PharmacistController, CMP-04)
// Starts EMPTY, like the real API. E2E / dev switches, sessionStorage (comma separated): "meno.mock.pharmacists" = "sample" (a few
// pharmacists, one inactive, one expired, one ending soon) / "many" (60 more, to test paging) / "conflict" (the next change answers a
// version conflict) / "error" (the list answers 500) / "empty" (explicitly nothing, the default).
type MockPharmacist = { id: string; tenantId: string; name: string; regNo: string; councilState: string; qualification?: string; phone?: string; branchId?: string; validUntil?: string; notes?: string; active: boolean; version: number; updatedAt: string };
const mockPharmacists: MockPharmacist[] = [];
let pharmacistsSeeded = false;
const PHARMACIST_WARNING_DAYS = 60;
const phDay = (offset: number) => new Date(Date.now() + offset * 86_400_000).toISOString().slice(0, 10);
const phId = (n: number) => `00000000-0000-4000-8000-0000000e${String(n).padStart(4, "0")}`;
/** Sample rows are loaded once, when the switch is on at the first request. */
function seedPharmacists(tenantId: string) {
  if (pharmacistsSeeded) return;
  pharmacistsSeeded = true;
  const base = { tenantId, active: true, version: 0, updatedAt: new Date().toISOString() };
  if (mockSwitch("meno.mock.pharmacists", "sample")) {
    mockPharmacists.push(
      { ...base, id: phId(1), name: "Test Priya", regNo: "TNPC 1001", councilState: "33", qualification: "B.Pharm", phone: "9876500001", validUntil: phDay(400) },
      { ...base, id: phId(2), name: "Test Mani", regNo: "TNPC 2002", councilState: "33", qualification: "D.Pharm", branchId: MOCK_BRANCH_MAIN, validUntil: phDay(20) },
      { ...base, id: phId(3), name: "Test Old", regNo: "KSPC 3003", councilState: "29", validUntil: phDay(-5) },
      { ...base, id: phId(4), name: "Test Retired", regNo: "TNPC 4004", councilState: "33", active: false, version: 1 },
    );
  }
  if (mockSwitch("meno.mock.pharmacists", "many")) {
    for (let n = 0; n < 60; n++) mockPharmacists.push({ ...base, id: phId(100 + n), name: `Test Pharmacist ${String(n).padStart(2, "0")}`, regNo: `TNPC ${5000 + n}`, councilState: "33" });
  }
}
const phExpiry = (p: MockPharmacist) => (!p.validUntil ? undefined : p.validUntil < phDay(0) ? "EXPIRED" : p.validUntil <= phDay(PHARMACIST_WARNING_DAYS) ? "EXPIRING" : undefined);
const pharmacistView = (p: MockPharmacist) => {
  const { tenantId: _tenantId, active, ...rest } = p;
  return { ...rest, councilStateName: doctorStateName(p.councilState), branchName: p.branchId ? MOCK_BRANCH_NAMES[p.branchId] : undefined, expiry: active ? phExpiry(p) : undefined, status: active ? "ACTIVE" : "INACTIVE" };
};
const canPharmacist = (u: MockUser, manage = false) => permissionsOf(u).includes(manage ? "compliance.pharmacist.manage" : "compliance.pharmacist.view");
async function savePharmacist(request: Request, tenantId: string, id?: string) {
  seedPharmacists(tenantId);
  const existing = id ? mockPharmacists.find((x) => x.id === id && x.tenantId === tenantId) : undefined;
  if (id && !existing) return problem(404, "COMPLIANCE_PHARMACIST_NOT_FOUND", "This pharmacist doesn't exist.");
  if (existing && mockSwitch("meno.mock.pharmacists", "conflict")) {
    // Someone else saved first: the stored version moves on, so reloading shows a current one.
    existing.version += 1;
    return conflict();
  }
  if (existing && ifMatchOf(request) !== existing.version) return conflict();
  const b = await body(request);
  const tidy = (v: unknown) => str(v)?.replace(/\s+/g, " ");
  const name = tidy(b.name);
  const regNo = tidy(b.regNo);
  const councilState = str(b.councilState);
  const branchId = str(b.branchId);
  const validUntil = str(b.validUntil);
  const phone = str(b.phone);
  if (!name) return invalid("COMMON_VALIDATION_FAILED", "Enter the pharmacist's name.");
  if (!regNo) return invalid("COMMON_VALIDATION_FAILED", "Enter the registration number.");
  if (!councilState) return invalid("COMMON_VALIDATION_FAILED", "Choose the state council.");
  if (phone && !/^[6-9][0-9]{9}$/.test(phone)) return invalid("COMMON_VALIDATION_FAILED", "Enter a 10-digit mobile number starting with 6, 7, 8 or 9.");
  if (!STATES.some((s) => s.code === councilState)) return problem(422, "COMPLIANCE_STATE_UNKNOWN", "Choose a state from the list.", { field: "councilState" });
  if (branchId && !MOCK_BRANCH_NAMES[branchId]) return problem(422, "COMPLIANCE_BRANCH_UNAVAILABLE", "Choose a branch from the list.", { field: "branchId" });
  if (validUntil && (validUntil < "1950-01-01" || validUntil > phDay(50 * 365))) return problem(422, "COMPLIANCE_PHARMACIST_DATE_INVALID", "Enter a valid-until date between 1950-01-01 and " + phDay(50 * 365) + ".", { field: "validUntil" });
  if (mockPharmacists.some((x) => x.tenantId === tenantId && x.id !== id && x.councilState === councilState && regKey(x.regNo) === regKey(regNo)))
    return problem(409, "COMPLIANCE_PHARMACIST_REGISTRATION_TAKEN", "A pharmacist with this registration number is already saved for this state council.", { field: "regNo" });
  const values = { name, regNo, councilState, qualification: tidy(b.qualification), phone, branchId, validUntil, notes: tidy(b.notes), active: existing ? b.active !== false : true };
  const same = existing && (Object.keys(values) as (keyof typeof values)[]).every((k) => values[k] === existing[k]);
  const next: MockPharmacist = same ? existing : { ...values, id: existing?.id ?? newId(), tenantId, version: existing ? existing.version + 1 : 0, updatedAt: new Date().toISOString() };
  if (existing && !same) mockPharmacists[mockPharmacists.indexOf(existing)] = next;
  else if (!existing) mockPharmacists.push(next);
  return HttpResponse.json(pharmacistView(next), { status: existing ? 200 : 201, headers: { ETag: `"${next.version}"` } });
}
const pharmacistHandlers = [
  http.get(
    `${API}/pharmacists/options`,
    withAuth(({ user }) =>
      canPharmacist(user)
        ? HttpResponse.json({
            states: STATES.map(({ code, name }) => ({ code, name })),
            branches: Object.entries(MOCK_BRANCH_NAMES).map(([id, name]) => ({ id, name, code: name.slice(0, 4).toUpperCase() })),
            limits: { nameMax: 100, regNoMax: 40, qualificationMax: 40, notesMax: 200, expiryWarningDays: PHARMACIST_WARNING_DAYS, minSearchLength: 2, earliestValidUntil: "1950-01-01", latestValidUntil: phDay(50 * 365) },
          })
        : denied(),
    ),
  ),
  http.get(
    `${API}/pharmacists`,
    withAuth(({ user, request }) => {
      if (!canPharmacist(user)) return denied();
      if (mockSwitch("meno.mock.pharmacists", "error")) return problem(500, "HTTP_500", "Server error.");
      seedPharmacists(user.tenantId);
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      if (q && q.length < 2) return problem(400, "COMPLIANCE_SEARCH_TOO_SHORT", "Type at least 2 characters to search.", { field: "q" });
      const status = p.get("status") ?? "ACTIVE";
      const branchId = p.get("branchId");
      const matching = mockPharmacists
        .filter((x) => x.tenantId === user.tenantId)
        .filter((x) => !q || [x.name, x.regNo].some((v) => v.toLowerCase().includes(q)))
        .filter((x) => !branchId || !x.branchId || x.branchId === branchId);
      const rows = matching.filter((x) => status === "ALL" || (status === "ACTIVE") === x.active).sort((a, b) => a.name.toLowerCase().localeCompare(b.name.toLowerCase()));
      const live = matching.filter((x) => x.active).map(phExpiry);
      const summary = { active: live.length, inactive: matching.length - live.length, expiring: live.filter((e) => e === "EXPIRING").length, expired: live.filter((e) => e === "EXPIRED").length };
      return HttpResponse.json({ ...pageOf(rows.map(pharmacistView), p), summary });
    }),
  ),
  http.get(
    `${API}/pharmacists/:id`,
    withAuth(({ user, params }) => {
      if (!canPharmacist(user)) return denied();
      seedPharmacists(user.tenantId);
      const x = mockPharmacists.find((r) => r.id === params.id && r.tenantId === user.tenantId);
      return x ? HttpResponse.json(pharmacistView(x), { headers: { ETag: `"${x.version}"` } }) : problem(404, "COMPLIANCE_PHARMACIST_NOT_FOUND", "This pharmacist doesn't exist.");
    }),
  ),
  http.post(`${API}/pharmacists`, withAuth(({ user, request }) => (canPharmacist(user, true) ? savePharmacist(request, user.tenantId) : denied()))),
  http.put(`${API}/pharmacists/:id`, withAuth(({ user, request, params }) => (canPharmacist(user, true) ? savePharmacist(request, user.tenantId, String(params.id)) : denied()))),
];

// ---------------------------------------------------------------- prescription register (compliance PrescriptionController, CMP-03)
// Local-only stand-in for the encrypted vault: records live in memory for the session. Every name, address, drug and batch is
// synthetic test text typed by the tester; nothing is seeded. Reads need a purpose, like the API.
type MockRxLine = { lineNo: number; drugName: string; quantity: number; manufacturer: string; batchNo: string; expiryDate: string };
type MockRx = { id: string; tenantId: string; branchId: string; schedule: string; rxNumber?: string; rxDate?: string; patientName: string; patientAddress?: string; doctorId?: string; doctorName?: string; invoiceId?: string; invoiceNumber?: string; version?: number; lines: MockRxLine[]; createdAt: string; attachments: { id: string; originalName: string; contentType: string; sizeBytes: number; sha256: string; createdAt: string }[] };
const mockPrescriptions: MockRx[] = [];
const RX_PURPOSES = ["DISPENSING", "CUSTOMER_REQUEST", "LEGAL_INSPECTION", "PHARMACY_AUDIT", "OTHER"];
const rxCan = (user: MockUser, code: string) => permissionsOf(user).includes(`compliance.prescription.${code}`);
const rxSummary = (r: MockRx) => ({
  id: r.id, branchId: r.branchId, invoiceId: r.invoiceId, schedule: r.schedule, rxNumber: r.rxNumber, rxDate: r.rxDate, attachments: r.attachments.length,
  doctorId: r.doctorId, doctorName: r.doctorName, invoiceNumber: r.invoiceNumber, createdAt: r.createdAt, version: r.version ?? 1,
});
const rxPurpose = (request: Request) => {
  const purpose = new URL(request.url).searchParams.get("purpose") ?? "";
  return RX_PURPOSES.includes(purpose) ? null : problem(400, "COMPLIANCE_ACCESS_PURPOSE_INVALID", "Choose a purpose for viewing restricted prescription data.");
};
const prescriptionHandlers = [
  http.get(
    `${API}/prescriptions/options`,
    withAuth(({ user }) => {
      if (!rxCan(user, "view")) return denied();
      return HttpResponse.json({
        schedules: MOCK_SCHEDULES.map(([code, label]) => ({ code, label })),
        branches: MOCK_HSN_BRANCHES.map(({ id, name, code }) => ({ id, name, code })),
        accessPurposes: RX_PURPOSES,
      });
    }),
  ),
  http.get(`${API}/prescriptions/policy`, withAuth(({ user }) => (rxCan(user, "view") ? HttpResponse.json({ legalHold: false }) : denied()))),
  http.get(
    `${API}/prescriptions`,
    withAuth(({ user, request }) => {
      if (!rxCan(user, "view")) return denied();
      const bad = rxPurpose(request);
      if (bad) return bad;
      const p = new URL(request.url).searchParams;
      const page = Number(p.get("page") ?? 0);
      const size = Number(p.get("size") ?? 25);
      const q = (p.get("q") ?? "").toLowerCase();
      const rows = mockPrescriptions.filter((r) => r.tenantId === user.tenantId && (!q || (r.rxNumber ?? "").toLowerCase().includes(q))).reverse();
      return HttpResponse.json({ items: rows.slice(page * size, (page + 1) * size).map(rxSummary), page, size, totalItems: rows.length, totalPages: Math.ceil(rows.length / size), legalHold: false });
    }),
  ),
  http.post(
    `${API}/prescriptions`,
    withAuth(async ({ user, request }) => {
      if (!rxCan(user, "manage")) return denied();
      const b = await body(request);
      const patientName = str(b.patientName);
      if (!patientName) return invalid("COMMON_VALIDATION_FAILED", "Enter the patient name.");
      const branchId = str(b.branchId);
      if (!branchId || !MOCK_HSN_BRANCHES.some((x) => x.id === branchId)) return problem(422, "COMPLIANCE_BRANCH_UNAVAILABLE", "Choose a branch you work at.");
      const schedule = str(b.schedule)?.toUpperCase();
      if (!schedule || !MOCK_SCHEDULES.some(([c]) => c === schedule)) return problem(422, "COMPLIANCE_SCHEDULE_NOT_FOUND", "Choose a drug schedule from the configured list.");
      const rawLines = Array.isArray(b.lines) ? (b.lines as Json[]) : [];
      const lines: MockRxLine[] = [];
      for (const [i, l] of rawLines.entries()) {
        const quantity = typeof l.quantity === "number" ? l.quantity : Number.NaN;
        if (!str(l.drugName) || !str(l.manufacturer) || !str(l.batchNo) || !str(l.expiryDate) || !(quantity > 0))
          return invalid("COMMON_VALIDATION_FAILED", `Drug ${i + 1}: enter the drug, quantity, manufacturer, batch number and expiry date.`);
        lines.push({ lineNo: i + 1, drugName: str(l.drugName)!, quantity, manufacturer: str(l.manufacturer)!, batchNo: str(l.batchNo)!, expiryDate: str(l.expiryDate)! });
      }
      const doctorId = str(b.doctorId);
      const doctor = doctorId ? mockDoctors.find((d) => d.id === doctorId && d.tenantId === user.tenantId) : undefined;
      if (doctorId && !doctor) return problem(422, "COMPLIANCE_DOCTOR_NOT_FOUND", "Choose a doctor from your doctor list.");
      const row: MockRx = {
        id: newId(), tenantId: user.tenantId, branchId, schedule, rxNumber: str(b.rxNumber), rxDate: str(b.rxDate), patientName, patientAddress: str(b.patientAddress),
        doctorId, doctorName: doctor?.name, invoiceId: str(b.invoiceId), lines, createdAt: new Date().toISOString(), attachments: [],
      };
      mockPrescriptions.push(row);
      return HttpResponse.json(rxSummary(row), { status: 201 });
    }),
  ),
  http.get(
    `${API}/prescriptions/:id`,
    withAuth(({ user, request, params }) => {
      if (!rxCan(user, "read")) return denied();
      const bad = rxPurpose(request);
      if (bad) return bad;
      const r = mockPrescriptions.find((x) => x.id === params.id && x.tenantId === user.tenantId);
      if (!r) return problem(404, "COMPLIANCE_PRESCRIPTION_NOT_FOUND", "This prescription record wasn't found.");
      return HttpResponse.json({ ...rxSummary(r), patientName: r.patientName, patientAddress: r.patientAddress, lines: r.lines, attachments: r.attachments });
    }),
  ),
  http.post(
    `${API}/prescriptions/:id/attachments`,
    withAuth(async ({ user, request, params }) => {
      if (!rxCan(user, "attach")) return denied();
      const r = mockPrescriptions.find((x) => x.id === params.id && x.tenantId === user.tenantId);
      if (!r) return problem(404, "COMPLIANCE_PRESCRIPTION_NOT_FOUND", "This prescription record wasn't found.");
      const file = (await request.formData()).get("file") as File | null;
      const att = { id: newId(), originalName: "prescription.pdf", contentType: file?.type || "application/pdf", sizeBytes: file?.size ?? 1, sha256: "0".repeat(64), createdAt: new Date().toISOString() };
      r.attachments.push(att);
      return HttpResponse.json(att, { status: 201 });
    }),
  ),
];

// Prescription-linked billing (POS-06). E2E only: sessionStorage "meno.mock.rxbilling" = "error" makes the billing view answer 500, "conflict" makes
// the next link answer 409 COMMON_VERSION_CONFLICT, "linked-elsewhere" answers COMPLIANCE_PRESCRIPTION_ALREADY_LINKED. Sales to pick come from
// "meno.mock.salesinvoices" = "many" (posted ones of "Main shop"; the 30 sample sales are the same list the invoices page shows).
const rxBillingFlag = () => {
  try {
    return sessionStorage.getItem("meno.mock.rxbilling") ?? "";
  } catch {
    return "";
  }
};
const rxBillingView = (r: MockRx, canLink: boolean) => ({
  id: r.id, branchId: r.branchId, branchName: MOCK_HSN_BRANCHES.find((b) => b.id === r.branchId)?.name, rxNumber: r.rxNumber, rxDate: r.rxDate,
  schedule: r.schedule, scheduleLabel: MOCK_SCHEDULES.find(([c]) => c === r.schedule)?.[1], doctorName: r.doctorName,
  lines: r.lines.map((l) => ({ lineNo: l.lineNo, drugName: l.drugName, quantity: l.quantity })),
  linkedInvoice: r.invoiceId ? { invoiceId: r.invoiceId, docNo: r.invoiceNumber } : null, canLink: !r.invoiceId && canLink, version: r.version ?? 1,
});
const prescriptionBillingHandlers = [
  http.get(
    `${API}/prescriptions/:id/billing`,
    withAuth(({ user, params }) => {
      if (!rxCan(user, "view") && !rxCan(user, "link")) return denied();
      if (rxBillingFlag() === "error") return problem(500, "HTTP_500", "Server error.");
      const r = mockPrescriptions.find((x) => x.id === params.id && x.tenantId === user.tenantId);
      if (!r) return problem(404, "COMPLIANCE_PRESCRIPTION_NOT_FOUND", "This prescription record wasn't found.");
      return HttpResponse.json(rxBillingView(r, rxCan(user, "link")), { headers: { ETag: `"${r.version ?? 1}"` } });
    }),
  ),
  http.post(
    `${API}/prescriptions/:id/invoice-link`,
    withAuth(async ({ user, request, params }) => {
      if (!rxCan(user, "link")) return denied();
      const r = mockPrescriptions.find((x) => x.id === params.id && x.tenantId === user.tenantId);
      if (!r) return problem(404, "COMPLIANCE_PRESCRIPTION_NOT_FOUND", "This prescription record wasn't found.");
      const invoiceId = str((await body(request)).invoiceId);
      if (!invoiceId) return invalid("COMMON_VALIDATION_FAILED", "Choose the sale to link.");
      if (r.invoiceId) return r.invoiceId === invoiceId ? HttpResponse.json(rxBillingView(r, true)) : problem(409, "COMPLIANCE_PRESCRIPTION_ALREADY_LINKED", "This prescription is already linked to another sale.");
      if (rxBillingFlag() === "linked-elsewhere") return problem(409, "COMPLIANCE_PRESCRIPTION_ALREADY_LINKED", "This prescription is already linked to another sale.");
      if (rxBillingFlag() === "conflict" || ifMatchOf(request) !== (r.version ?? 1)) return problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
      const sale = SAMPLE_SALES_INVOICES.find((i) => i.id === invoiceId && i.status === "POSTED");
      if (!sale || salesInvoiceFlag() !== "many") return problem(422, "COMPLIANCE_INVOICE_NOT_FOUND", "That invoice wasn't found. Choose an invoice from this pharmacy.");
      // The sample sales carry one fixed branch id that no capture branch shares, so the same-branch rule is the API's (and its tests'), not mocked.
      r.invoiceId = sale.id;
      r.invoiceNumber = sale.docNo;
      r.version = (r.version ?? 1) + 1;
      return HttpResponse.json(rxBillingView(r, true), { headers: { ETag: `"${r.version}"` } });
    }),
  ),
];

// ---------------------------------------------------------------- NPPA ceiling prices (compliance CeilingPriceController, CMP-12)
// E2E / dev switch: sessionStorage "meno.mock.ceiling" = "sample" starts with three entries and three batches in stock (one OVER,
// one WITHIN, one NO_RATE); otherwise the list starts empty (the pharmacy records every price itself). Synthetic numbers only.
type MockCeiling = { id: string; tenantId: string; itemId: string; itemName: string; ceilingPrice: string; validFrom: string; validTo?: string; notificationNo: string; notificationDate: string; note?: string; version: number; updatedAt: string };
const mockCeilings: MockCeiling[] = [];
const ceilingKeys = new Map<string, string>();
const seededCeilingTenants = new Set<string>();
const CEILING_TODAY = () => new Date().toISOString().slice(0, 10);
const ceilingStatus = (c: MockCeiling) => (c.validFrom > CEILING_TODAY() ? "UPCOMING" : c.validTo && c.validTo < CEILING_TODAY() ? "ENDED" : "ACTIVE");
const ceilingView = (c: MockCeiling) => {
  const { tenantId: _tenantId, ...rest } = c;
  return { ...rest, status: ceilingStatus(c) };
};
const CEILING_SAMPLE_BATCHES = [
  { itemIndex: 0, batchNo: "PCM-B1", mrp: "224.0000", gstRate: "12.0000", mrpExGst: "200.0000", ceilingPrice: "100.0000", excess: "100.0000", result: "OVER" },
  { itemIndex: 3, batchNo: "CTZ-B1", mrp: "100.0000", gstRate: "12.0000", mrpExGst: "89.2857", ceilingPrice: "100.0000", excess: "0.0000", result: "WITHIN" },
  { itemIndex: 5, batchNo: "ORS-B1", mrp: "30.0000", gstRate: undefined, mrpExGst: undefined, ceilingPrice: "25.0000", excess: undefined, result: "NO_RATE" },
] as const;
function seedCeilings(tenantId: string) {
  if (seededCeilingTenants.has(tenantId)) return;
  seededCeilingTenants.add(tenantId);
  if (sessionStorage.getItem("meno.mock.ceiling") !== "sample") return;
  for (const b of CEILING_SAMPLE_BATCHES) {
    const item = mockItems()[b.itemIndex]!;
    mockCeilings.push({ id: newId(), tenantId, itemId: item.id, itemName: item.name, ceilingPrice: b.ceilingPrice, validFrom: "2026-04-01", notificationNo: "S.O. 1234(E) SAMPLE", notificationDate: "2026-03-20", version: 0, updatedAt: new Date().toISOString() });
  }
}
const ceilingFieldProblem = (status: number, code: string, detail: string, field: string) => problem(status, code, detail, { field });
async function createCeiling(request: Request, tenantId: string) {
  const key = request.headers.get("Idempotency-Key");
  if (key && ceilingKeys.has(`${tenantId}:${key}`)) {
    const earlier = mockCeilings.find((c) => c.id === ceilingKeys.get(`${tenantId}:${key}`));
    if (earlier) return HttpResponse.json(ceilingView(earlier), { status: 200, headers: { ETag: `"${earlier.version}"`, "Idempotent-Replayed": "true" } });
  }
  const b = await body(request);
  const item = mockItems().find((i) => i.id === b.itemId);
  const notificationNo = str(b.notificationNo);
  if (!item) return ceilingFieldProblem(404, "COMPLIANCE_CEILING_ITEM_NOT_FOUND", "This medicine doesn't exist.", "itemId");
  if (!notificationNo || !str(b.validFrom) || !str(b.notificationDate) || b.ceilingPrice === undefined) return invalid("COMMON_VALIDATION_FAILED", "Some details need a fix. Check the highlighted fields.");
  const price = String(b.ceilingPrice).trim();
  if (!/^\d{1,10}(\.\d{1,4})?$/.test(price) || !/[1-9]/.test(price)) return ceilingFieldProblem(422, "COMPLIANCE_CEILING_PRICE_INVALID", "Enter a ceiling price above zero.", "ceilingPrice");
  const from = String(b.validFrom);
  if (from < "2000-01-01") return ceilingFieldProblem(422, "COMPLIANCE_CEILING_DATE_INVALID", "Choose a start date from 2000 onwards.", "validFrom");
  if (mockCeilings.some((c) => c.tenantId === tenantId && c.itemId === item.id && (c.validTo ?? "9999-12-31") >= from))
    return ceilingFieldProblem(409, "COMPLIANCE_CEILING_OVERLAP", "This medicine already has a ceiling price for these dates. End the current entry first.", "validFrom");
  const row: MockCeiling = { id: newId(), tenantId, itemId: item.id, itemName: item.name, ceilingPrice: Number(price).toFixed(4), validFrom: from, notificationNo, notificationDate: String(b.notificationDate), note: str(b.note), version: 0, updatedAt: new Date().toISOString() };
  mockCeilings.push(row);
  if (key) ceilingKeys.set(`${tenantId}:${key}`, row.id);
  return HttpResponse.json(ceilingView(row), { status: 201, headers: { ETag: `"0"` } });
}
const ceilingHandlers = [
  http.get(
    `${API}/compliance/ceiling-prices/options`,
    withAuth(({ user }) => (permissionsOf(user).includes("compliance.ceiling.view") ? HttpResponse.json({ mode: "ADVISORY", limits: { notificationNoMax: 100, noteMax: 300, maxPrice: "10000000", earliestDate: "2000-01-01", maxFutureDays: 366, searchMinChars: 2 } }) : denied())),
  ),
  http.get(
    `${API}/compliance/ceiling-prices/mrp-check`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("compliance.ceiling.view")) return denied();
      seedCeilings(user.tenantId);
      const query = new URL(request.url).searchParams;
      const status = query.get("status");
      const page = Number(query.get("page") ?? 0);
      const size = Number(query.get("size") ?? 25);
      const all = mockCeilings.some((c) => c.tenantId === user.tenantId && ceilingStatus(c) === "ACTIVE")
        ? CEILING_SAMPLE_BATCHES.map((b, i) => ({ itemId: mockItems()[b.itemIndex]!.id, itemName: mockItems()[b.itemIndex]!.name, batchId: `00000000-0000-4000-8000-0000000c1${i}`, branchId: MOCK_BRANCH_MAIN, branchName: "Main shop", batchNo: b.batchNo, expiryDate: "2027-12-31", qty: "10.0000", mrp: b.mrp, gstRate: b.gstRate, mrpExGst: b.mrpExGst, ceilingPrice: b.ceilingPrice, excess: b.excess, result: b.result }))
        : [];
      const rows = all.filter((r) => !status || r.result === status);
      const count = (result: string) => all.filter((r) => r.result === result).length;
      return HttpResponse.json({ mode: "ADVISORY", asOf: CEILING_TODAY(), items: rows.slice(page * size, (page + 1) * size), page, size, totalItems: rows.length, totalPages: Math.ceil(rows.length / size), summary: { overCount: count("OVER"), withinCount: count("WITHIN"), noRateCount: count("NO_RATE") } });
    }),
  ),
  http.get(
    `${API}/compliance/ceiling-prices`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("compliance.ceiling.view")) return denied();
      seedCeilings(user.tenantId);
      const query = new URL(request.url).searchParams;
      const q = (query.get("q") ?? "").toLowerCase();
      const active = query.get("active");
      const page = Number(query.get("page") ?? 0);
      const size = Number(query.get("size") ?? 25);
      const mine = mockCeilings.filter((c) => c.tenantId === user.tenantId);
      const rows = mine
        .filter((c) => active === null || (ceilingStatus(c) === "ACTIVE") === (active === "true"))
        .filter((c) => !q || c.itemName.toLowerCase().includes(q) || c.notificationNo.toLowerCase().includes(q))
        .sort((a, b) => b.validFrom.localeCompare(a.validFrom) || a.itemName.localeCompare(b.itemName));
      const count = (s: string) => mine.filter((c) => ceilingStatus(c) === s).length;
      return HttpResponse.json({ items: rows.slice(page * size, (page + 1) * size).map(ceilingView), page, size, totalItems: rows.length, totalPages: Math.ceil(rows.length / size), summary: { activeCount: count("ACTIVE"), upcomingCount: count("UPCOMING"), endedCount: count("ENDED") } });
    }),
  ),
  http.post(`${API}/compliance/ceiling-prices/:id/end`, withAuth(async ({ user, request, params }) => {
    if (!permissionsOf(user).includes("compliance.ceiling.manage")) return denied();
    const row = mockCeilings.find((c) => c.id === params.id && c.tenantId === user.tenantId);
    if (!row) return problem(404, "COMPLIANCE_CEILING_NOT_FOUND", "This ceiling price doesn't exist.");
    if (row.validTo) return problem(409, "COMPLIANCE_CEILING_ALREADY_ENDED", "This ceiling price has already ended.");
    if (ifMatchOf(request) !== row.version) return conflict();
    const validTo = str((await body(request)).validTo);
    if (!validTo) return invalid("COMMON_VALIDATION_FAILED", "Choose the last day this ceiling price applies.");
    if (validTo < row.validFrom) return ceilingFieldProblem(422, "COMPLIANCE_CEILING_END_DATE_INVALID", `The end date can't be before the start date (${row.validFrom}).`, "validTo");
    row.validTo = validTo;
    row.version += 1;
    row.updatedAt = new Date().toISOString();
    return HttpResponse.json(ceilingView(row), { headers: { ETag: `"${row.version}"` } });
  })),
  http.post(`${API}/compliance/ceiling-prices`, withAuth(({ user, request }) => (permissionsOf(user).includes("compliance.ceiling.manage") ? createCeiling(request, user.tenantId) : denied()))),
];

// ---------------------------------------------------------------- Schedule H / H1 register (compliance ScheduleRegisterController, CMP-01, RPT-09)
// Built from the prescriptions captured in this session, like the API. E2E / dev switch: sessionStorage "meno.mock.register" =
// "many" adds 60 synthetic H1 entries (paging, printing), "sample" adds 3 (one with a formula-like drug name for the CSV),
// "error" makes every read fail (error state, Try again). Names and drugs are synthetic test text.
const REGISTER_SCHEDULES = ["H", "H1", "NDPS"];
const registerFlag = () => {
  try {
    return sessionStorage.getItem("meno.mock.register");
  } catch {
    return null;
  }
};
type MockRegisterEntry = { id: string; rxNumber?: string; rxDate?: string; schedule: string; branchId: string; prescriberName?: string; prescriberAddress?: string; patientName: string; patientAddress?: string; lines: { drugName: string; quantity: string; manufacturer?: string; batchNo?: string; expiryDate?: string }[]; saleNumber?: string };
const registerEntries = (tenantId: string): MockRegisterEntry[] => {
  const own: MockRegisterEntry[] = mockPrescriptions
    .filter((r) => r.tenantId === tenantId)
    .map((r) => ({ id: r.id, rxNumber: r.rxNumber, rxDate: r.rxDate, schedule: r.schedule, branchId: r.branchId, prescriberName: r.doctorName, patientName: r.patientName, patientAddress: r.patientAddress, lines: r.lines.map((l) => ({ drugName: l.drugName, quantity: String(l.quantity), manufacturer: l.manufacturer, batchNo: l.batchNo, expiryDate: l.expiryDate })) }));
  const flag = registerFlag();
  const count = flag === "many" ? 60 : flag === "sample" ? 3 : 0;
  const seeded: MockRegisterEntry[] = Array.from({ length: count }, (_, i) => {
    const day = new Date(Date.UTC(2026, 11, 15 - i));
    return {
      id: `00000000-0000-4000-8000-0000000f${String(i).padStart(4, "0")}`, rxNumber: `RX-TEST-${String(i + 1).padStart(3, "0")}`, rxDate: day.toISOString().slice(0, 10), schedule: "H1", branchId: MOCK_HSN_BRANCHES[0]!.id,
      prescriberName: "Dr Synthetic Prescriber", prescriberAddress: i % 2 === 0 ? "12 Test Road, Test Town, 600001" : undefined, patientName: `Synthetic Patient ${i + 1}`, patientAddress: "9 Synthetic Lane, Test Town",
      lines: i === 1 && flag === "sample" ? [{ drugName: "=SUM(1)+Synthetic Tablet", quantity: "2.5", manufacturer: "Synthetic Labs", batchNo: "SB-001", expiryDate: "2028-03-31" }, { drugName: "Synthetic Syrup", quantity: "10", manufacturer: "Synthetic Labs", batchNo: "SB-002", expiryDate: "2028-06-30" }] : [{ drugName: `Synthetic Tablet ${i + 1}`, quantity: String(10 + i), manufacturer: "Synthetic Labs", batchNo: `SB-${String(i + 1).padStart(3, "0")}`, expiryDate: "2028-03-31" }],
      saleNumber: i % 3 === 0 ? `INV/26-27/${String(i + 1).padStart(6, "0")}` : undefined,
    };
  });
  return [...own, ...seeded];
};
const registerCheck = (user: MockUser, request: Request) => {
  if (!permissionsOf(user).includes("compliance.register.view")) return { error: denied() };
  if (registerFlag() === "error") return { error: problem(500, "COMMON_INTERNAL_ERROR", "Couldn't load the register.") };
  const p = new URL(request.url).searchParams;
  const purpose = p.get("purpose") ?? "";
  if (!RX_PURPOSES.includes(purpose)) return { error: problem(400, "COMPLIANCE_ACCESS_PURPOSE_INVALID", "Choose a purpose for viewing restricted prescription data.") };
  const schedule = (p.get("schedule") || "H1").toUpperCase();
  if (!REGISTER_SCHEDULES.includes(schedule)) return { error: problem(400, "COMPLIANCE_REGISTER_SCHEDULE_INVALID", "Choose a schedule from the register list.") };
  const from = p.get("from") ?? "";
  const to = p.get("to") ?? "";
  if (from && to && from > to) return { error: problem(400, "COMPLIANCE_DATE_RANGE_INVALID", "The start date must be on or before the end date.") };
  if (from && to && (Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86_400_000 + 1 > 1096) return { error: problem(400, "COMPLIANCE_REGISTER_RANGE_TOO_LONG", "Choose a date range of 1096 days or fewer.") };
  const q = (p.get("q") ?? "").trim().toLowerCase();
  if (q && q.length < 2) return { error: problem(400, "COMPLIANCE_SEARCH_TOO_SHORT", "Type at least 2 characters to search.") };
  const branchId = p.get("branchId") ?? "";
  if (branchId && !MOCK_HSN_BRANCHES.some((b) => b.id === branchId)) return { error: problem(422, "COMPLIANCE_BRANCH_UNAVAILABLE", "Choose a branch you work at.") };
  const rows = registerEntries(user.tenantId)
    .filter((r) => r.schedule === schedule && (!branchId || r.branchId === branchId) && (!from || (r.rxDate ?? "") >= from) && (!to || (r.rxDate !== undefined && r.rxDate <= to)))
    .filter((r) => !q || (r.rxNumber ?? "").toLowerCase().includes(q) || r.lines.some((l) => l.drugName.toLowerCase().includes(q)))
    .sort((a, b) => (b.rxDate ?? "").localeCompare(a.rxDate ?? ""));
  return { rows, schedule, p };
};
const registerView = (r: MockRegisterEntry) => {
  const keep = r.rxDate ? `${Number(r.rxDate.slice(0, 4)) + 3}${r.rxDate.slice(4)}` : undefined;
  return { id: r.id, rxNumber: r.rxNumber, rxDate: r.rxDate, schedule: r.schedule, branchId: r.branchId, branchName: MOCK_HSN_BRANCHES.find((b) => b.id === r.branchId)?.name, prescriberName: r.prescriberName, prescriberAddress: r.prescriberAddress, patientName: r.patientName, patientAddress: r.patientAddress, lines: r.lines, saleNumber: r.saleNumber, keepUntil: keep };
};
const registerCsvCell = (v?: string) => {
  const t = v ?? "";
  const safe = /^[=+\-@\t\r]/.test(t) && !/^-?\d+(\.\d+)?$/.test(t) ? `'${t}` : t;
  return /[",\r\n]/.test(safe) ? `"${safe.replace(/"/g, '""')}"` : safe;
};
const registerHandlers = [
  http.get(`${API}/compliance/registers/options`, withAuth(({ user }) => {
    if (!permissionsOf(user).includes("compliance.register.view")) return denied();
    return HttpResponse.json({
      schedules: MOCK_SCHEDULES.filter(([c]) => REGISTER_SCHEDULES.includes(c)).map(([code, label]) => ({ code, label })), defaultSchedule: "H1",
      branches: MOCK_HSN_BRANCHES.map(({ id, name, code, headOffice }) => ({ id, name, code, headOffice })), accessPurposes: RX_PURPOSES, defaultPurpose: "PHARMACY_AUDIT",
      limits: { searchMinChars: 2, maxRangeDays: 1096, defaultPageSize: 25, maxPageSize: 100, exportMaxRows: 5000 },
    });
  })),
  http.get(`${API}/compliance/registers/entries/export`, withAuth(({ user, request }) => {
    const r = registerCheck(user, request);
    if (r.error) return r.error;
    const header = ["Date", "Rx number", "Schedule", "Branch", "Prescriber", "Prescriber address", "Patient", "Patient address", "Drug", "Quantity", "Manufacturer", "Batch", "Expiry", "Sale number", "Keep until"];
    const lines = [header.map(registerCsvCell).join(",")];
    for (const e of r.rows.map(registerView)) {
      for (const l of e.lines.length ? e.lines : [undefined]) {
        lines.push([e.rxDate, e.rxNumber, e.schedule, e.branchName, e.prescriberName, e.prescriberAddress, e.patientName, e.patientAddress, l?.drugName, l?.quantity, l?.manufacturer, l?.batchNo, l?.expiryDate, e.saleNumber, e.keepUntil].map(registerCsvCell).join(","));
      }
    }
    const stamp = new Date().toISOString().slice(0, 10).replace(/-/g, "");
    return new HttpResponse("\uFEFF" + lines.join("\r\n") + "\r\n", { headers: CSV_HEADERS(`schedule-${r.schedule.toLowerCase()}-register-${stamp}.csv`) });
  })),
  http.get(`${API}/compliance/registers/entries`, withAuth(({ user, request }) => {
    const r = registerCheck(user, request);
    if (r.error) return r.error;
    const page = Number(r.p.get("page") ?? 0);
    const size = Number(r.p.get("size") ?? 25);
    const items = r.rows.slice(page * size, (page + 1) * size).map(registerView);
    return HttpResponse.json({ items, page, size, totalItems: r.rows.length, totalPages: Math.ceil(r.rows.length / size), summary: { entries: items.length, lines: items.reduce((n, e) => n + e.lines.length, 0) } });
  })),
];

// ---------------------------------------------------------------- restricted medicine alerts (compliance RestrictedAlertController, CMP-09)
// Built from the mock medicines, the drug classification the person recorded and the banned list, like the API. E2E only:
// sessionStorage "meno.mock.alerts" = "empty" (no restricted medicines), "many" (60 more, to page), or "error" (the list fails).
const alertFlag = () => {
  try {
    return sessionStorage.getItem("meno.mock.alerts");
  } catch {
    return null;
  }
};
type AlertItem = { id: string; name: string; genericName?: string; dosageForm?: string; packLabel?: string; schedule?: string; rxRequired?: boolean };
const alertItems = (): AlertItem[] => {
  const flag = alertFlag();
  if (flag === "empty") return [];
  const base: AlertItem[] = mockItems().filter((i) => i.active).map((i) => ({ id: i.id, name: i.name, genericName: i.genericName ?? i.composition, dosageForm: i.dosageForm, packLabel: i.packLabel, schedule: i.schedule, rxRequired: i.rxRequired }));
  if (flag !== "many") return base;
  const more: AlertItem[] = Array.from({ length: 60 }, (_, n) => ({ id: `00000000-0000-7000-8000-${String(900 + n).padStart(12, "0")}`, name: `Sample Restricted Medicine ${String(n + 1).padStart(2, "0")}`, dosageForm: "Tablet", packLabel: "strip of 10", schedule: "H", rxRequired: true }));
  return [...base, ...more];
};
const isRestricted = (i: AlertItem) => i.rxRequired === true || (!!i.schedule && i.schedule !== "OTC");
const alertWarnings = (i: AlertItem) => {
  const r = i.schedule ? mockRules.get(i.schedule) : undefined;
  const rx = i.rxRequired === true || r?.rxRequired === true ? "REQUIRED" : r?.rxRequired === false ? "NOT_REQUIRED" : "NOT_CONFIRMED";
  const reg = r?.registerRequired == null ? "NOT_CONFIRMED" : r.registerRequired ? "REQUIRED" : "NOT_REQUIRED";
  const years = r?.retentionYears;
  const ret = years == null ? "NOT_CONFIRMED" : years === 0 ? "NOT_REQUIRED" : "REQUIRED";
  return [
    { key: "PRESCRIPTION_REQUIRED", status: rx, text: rx === "REQUIRED" ? "A prescription is required." : rx === "NOT_REQUIRED" ? "No prescription is needed." : "Not confirmed yet: whether a prescription is needed is not recorded in Drug classification." },
    { key: "REGISTER_REQUIRED", status: reg, text: reg === "REQUIRED" ? "The sale must be entered in the register." : reg === "NOT_REQUIRED" ? "No register entry is needed." : "Not confirmed yet: whether a register entry is needed is not recorded in Drug classification." },
    { key: "RETENTION", status: ret, years: years ?? undefined, text: ret === "REQUIRED" ? `Keep the records for ${years} ${years === 1 ? "year" : "years"}.` : ret === "NOT_REQUIRED" ? "No retention period is recorded (0 years)." : "Not confirmed yet: how long to keep the records is not recorded in Drug classification." },
  ];
};
const alertRow = (i: AlertItem, tenantId: string) => {
  seedCeilings(tenantId);
  const today = new Date().toISOString().slice(0, 10);
  const cap = mockCeilings.find((c) => c.tenantId === tenantId && c.itemId === i.id && c.validFrom <= today && (c.validTo ?? "9999-12-31") >= today);
  const hit = mockBanned.filter((e) => e.tenantId === tenantId && e.status === "ACTIVE" && e.itemId === i.id).sort((a, b) => b.notifiedOn.localeCompare(a.notifiedOn))[0];
  const restricted = isRestricted(i);
  return {
    itemId: i.id,
    name: i.name,
    genericName: i.genericName,
    dosageForm: i.dosageForm,
    packLabel: i.packLabel,
    scheduleCode: i.schedule,
    scheduleLabel: MOCK_SCHEDULES.find(([c]) => c === i.schedule)?.[1] ?? i.schedule,
    restricted,
    rxRequired: i.rxRequired,
    warnings: restricted ? alertWarnings(i) : [],
    banned: hit ? { active: true, kind: hit.kind, title: hit.title, batchNo: hit.batchNo, referenceNo: hit.referenceNo, entryCount: 1 } : undefined,
    ceiling: cap ? { ceilingPrice: cap.ceilingPrice, validFrom: cap.validFrom, validTo: cap.validTo, notificationNo: cap.notificationNo } : undefined,
    source: i.schedule ? mockRules.get(i.schedule)?.source : undefined,
  };
};
const alertHandlers = [
  http.get(`${API}/compliance/restricted-alerts/options`, withAuth(({ user }) => {
    if (!permissionsOf(user).includes("compliance.alerts.view")) return denied();
    const recorded = (code: string) => {
      const r = mockRules.get(code);
      const n = [r?.rxRequired, r?.registerRequired, r?.retentionYears].filter((v) => v != null).length;
      return n === 3 ? "RECORDED" : n === 0 ? "NOT_CONFIRMED" : "PARTLY_RECORDED";
    };
    return HttpResponse.json({ schedules: MOCK_SCHEDULES.map(([code, label]) => ({ code, label, status: recorded(code) })), limits: { minSearchLength: 2, defaultPageSize: 25, maxPageSize: 100 }, mode: "ADVISORY" });
  })),
  http.get(`${API}/compliance/restricted-alerts/check`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("compliance.alerts.view")) return denied();
    const itemId = new URL(request.url).searchParams.get("itemId") ?? "";
    const item = alertItems().find((i) => i.id === itemId);
    return item ? HttpResponse.json({ itemId, mode: "ADVISORY", alert: alertRow(item, user.tenantId) }) : problem(404, "COMPLIANCE_ALERT_ITEM_NOT_FOUND", "We couldn't find that medicine.");
  })),
  http.get(`${API}/compliance/restricted-alerts`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("compliance.alerts.view")) return denied();
    if (alertFlag() === "error") return problem(500, "HTTP_500", "Server error.");
    const query = new URL(request.url).searchParams;
    const q = (query.get("q") ?? "").trim().toLowerCase();
    if (q && q.length < 2) return problem(400, "COMPLIANCE_ALERT_SEARCH_TOO_SHORT", "Type at least 2 characters to search.", { field: "q" });
    const schedule = (query.get("schedule") ?? "").toUpperCase();
    if (schedule && !MOCK_SCHEDULES.some(([c]) => c === schedule)) return problem(400, "COMPLIANCE_ALERT_SCHEDULE_INVALID", "Choose a drug schedule from the list.", { field: "schedule" });
    const page = Number(query.get("page") ?? 0);
    const size = Number(query.get("size") ?? 25);
    if (!(size >= 1 && size <= 100) || page < 0) return problem(400, "COMMON_VALIDATION_FAILED", "Choose a page size from 1 to 100.", { field: "size" });
    const onlyBanned = query.get("onlyBanned") === "true";
    const order = (c?: string) => (c ? MOCK_SCHEDULES.findIndex(([x]) => x === c) : 99);
    const all = alertItems().filter(isRestricted).map((i) => ({ i, row: alertRow(i, user.tenantId) }));
    const rows = all
      .filter(({ i, row }) => (!schedule || i.schedule === schedule) && (!onlyBanned || row.banned) && (!q || [i.name, i.genericName].some((v) => v?.toLowerCase().includes(q))))
      .sort((a, b) => order(a.i.schedule) - order(b.i.schedule) || a.i.name.localeCompare(b.i.name));
    return HttpResponse.json({
      items: rows.slice(page * size, (page + 1) * size).map((r) => r.row),
      page,
      size,
      totalItems: rows.length,
      totalPages: Math.ceil(rows.length / size),
      summary: { restrictedMedicines: all.length, withBannedMatch: all.filter((r) => r.row.banned).length, withUnconfirmedRules: all.filter((r) => r.row.warnings.some((w) => w.status === "NOT_CONFIRMED")).length },
    });
  })),
];

// ---------------------------------------------------------------- banned and recalled drugs (compliance BannedDrugController, CAT-12)
// The list starts empty: MENO ships no statutory entries. E2E only: sessionStorage "meno.mock.banned" = "error" makes the list fail
// (the error state and Try again); "conflict" makes the next lift answer 409 (someone else changed the entry first).
type MockBanned = { id: string; tenantId: string; kind: "BANNED" | "RECALLED"; title: string; itemId?: string; itemName?: string; batchNo?: string; referenceNo: string; notifiedOn: string; sourceNote?: string; reason?: string; status: "ACTIVE" | "LIFTED"; liftedOn?: string; liftedNote?: string; key?: string; createdAt: string; updatedAt: string; version: number };
const mockBanned: MockBanned[] = [];
const bannedFlag = () => {
  try {
    return sessionStorage.getItem("meno.mock.banned");
  } catch {
    return null;
  }
};
const bannedView = ({ tenantId: _t, key: _k, ...rest }: MockBanned) => rest;
// The calendar day in the browser's zone (the API uses the business day, Asia/Kolkata): toISOString would be UTC.
const bannedToday = () => {
  const d = new Date();
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
};
const bannedHandlers = [
  http.get(`${API}/compliance/banned-drugs/options`, withAuth(({ user }) => !permissionsOf(user).includes("compliance.banned.view") ? denied() : HttpResponse.json({
    kinds: [{ code: "BANNED", label: "Banned" }, { code: "RECALLED", label: "Recalled" }],
    statuses: [{ code: "ACTIVE", label: "Active" }, { code: "LIFTED", label: "Lifted" }],
    limits: { minSearchLength: 2, defaultPageSize: 25, maxPageSize: 100, titleMax: 200, batchNoMax: 40, referenceNoMax: 100, sourceNoteMax: 300, reasonMax: 300, liftNoteMin: 3, liftNoteMax: 200 },
    mode: "ADVISORY",
  }))),
  http.get(`${API}/compliance/banned-drugs/check`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("compliance.banned.view")) return denied();
    const query = new URL(request.url).searchParams;
    const itemId = query.get("itemId") ?? "";
    const batchNo = query.get("batchNo")?.trim() || undefined;
    const matches = mockBanned.filter((e) => e.tenantId === user.tenantId && e.status === "ACTIVE" && e.itemId === itemId && (!e.batchNo || e.batchNo.toLowerCase() === batchNo?.toLowerCase()));
    return HttpResponse.json({ itemId, batchNo, blocked: matches.length > 0, mode: "ADVISORY", matches: matches.map(bannedView) });
  })),
  http.get(`${API}/compliance/banned-drugs`, withAuth(({ user, request }) => {
    if (!permissionsOf(user).includes("compliance.banned.view")) return denied();
    if (bannedFlag() === "error") return problem(500, "HTTP_500", "Server error.");
    const query = new URL(request.url).searchParams;
    const q = (query.get("q") ?? "").trim().toLowerCase();
    if (q && q.length < 2) return problem(400, "COMPLIANCE_BANNED_SEARCH_TOO_SHORT", "Type at least 2 characters to search.", { field: "q" });
    const kind = (query.get("kind") ?? "").toUpperCase();
    const status = (query.get("status") ?? "ACTIVE").toUpperCase();
    const page = Number(query.get("page") ?? 0);
    const size = Number(query.get("size") ?? 25);
    const mine = mockBanned.filter((e) => e.tenantId === user.tenantId);
    const rows = mine
      .filter((e) => (status === "ALL" || e.status === status) && (!kind || e.kind === kind))
      .filter((e) => !q || [e.title, e.referenceNo, e.batchNo, e.itemName].some((v) => v?.toLowerCase().includes(q)))
      .sort((a, b) => b.notifiedOn.localeCompare(a.notifiedOn) || b.createdAt.localeCompare(a.createdAt));
    return HttpResponse.json({
      items: rows.slice(page * size, (page + 1) * size).map(bannedView),
      page,
      size,
      totalItems: rows.length,
      totalPages: Math.ceil(rows.length / size),
      summary: { activeBanned: mine.filter((e) => e.status === "ACTIVE" && e.kind === "BANNED").length, activeRecalled: mine.filter((e) => e.status === "ACTIVE" && e.kind === "RECALLED").length, lifted: mine.filter((e) => e.status === "LIFTED").length },
    });
  })),
  http.get(`${API}/compliance/banned-drugs/:id`, withAuth(({ user, params }) => {
    if (!permissionsOf(user).includes("compliance.banned.view")) return denied();
    const e = mockBanned.find((x) => x.id === params.id && x.tenantId === user.tenantId);
    return e ? HttpResponse.json(bannedView(e), { headers: { ETag: `"${e.version}"` } }) : problem(404, "COMPLIANCE_BANNED_NOT_FOUND", "This entry doesn't exist.");
  })),
  http.post(`${API}/compliance/banned-drugs`, withAuth(async ({ user, request }) => {
    if (!permissionsOf(user).includes("compliance.banned.manage")) return denied();
    const b = await body(request);
    const key = request.headers.get("Idempotency-Key") ?? undefined;
    const earlier = key ? mockBanned.find((e) => e.tenantId === user.tenantId && e.key === key) : undefined;
    if (earlier) return HttpResponse.json(bannedView(earlier), { status: 200, headers: { ETag: `"${earlier.version}"`, "Idempotent-Replayed": "true" } });
    const kind = String(b.kind ?? "").toUpperCase();
    if (kind !== "BANNED" && kind !== "RECALLED") return invalid("COMMON_VALIDATION_FAILED", "Choose banned or recalled.");
    const title = str(b.title);
    const referenceNo = str(b.referenceNo);
    const notifiedOn = str(b.notifiedOn);
    if (!title || !referenceNo || !notifiedOn) return invalid("COMMON_VALIDATION_FAILED", "Some request values are not valid.");
    const batchNo = str(b.batchNo);
    if (batchNo && kind !== "RECALLED") return problem(422, "COMPLIANCE_BANNED_BATCH_ONLY_FOR_RECALL", "A batch number can only be given for a recall.", { field: "batchNo" });
    if (notifiedOn > bannedToday()) return problem(422, "COMPLIANCE_BANNED_NOTIFIED_DATE_INVALID", "The notice date can't be in the future.", { field: "notifiedOn" });
    const itemId = str(b.itemId);
    const item = itemId ? mockItems().find((i) => i.id === itemId) : undefined;
    if (itemId && !item) return problem(404, "COMPLIANCE_BANNED_ITEM_NOT_FOUND", "This medicine doesn't exist.", { field: "itemId" });
    if (mockBanned.some((e) => e.tenantId === user.tenantId && e.status === "ACTIVE" && e.kind === kind && e.title.toLowerCase() === title.toLowerCase() && (e.batchNo ?? "") === (batchNo ?? "") && e.referenceNo.toLowerCase() === referenceNo.toLowerCase()))
      return problem(409, "COMPLIANCE_BANNED_DUPLICATE", "This notice is already on the list for this medicine and batch.");
    const now = new Date().toISOString();
    const next: MockBanned = { id: newId(), tenantId: user.tenantId, kind, title, itemId, itemName: item?.name, batchNo, referenceNo, notifiedOn, sourceNote: str(b.sourceNote), reason: str(b.reason), status: "ACTIVE", key, createdAt: now, updatedAt: now, version: 0 };
    mockBanned.push(next);
    return HttpResponse.json(bannedView(next), { status: 201, headers: { ETag: `"0"`, Location: `/api/v1/compliance/banned-drugs/${next.id}` } });
  })),
  http.post(`${API}/compliance/banned-drugs/:id/lift`, withAuth(async ({ user, request, params }) => {
    if (!permissionsOf(user).includes("compliance.banned.manage")) return denied();
    const e = mockBanned.find((x) => x.id === params.id && x.tenantId === user.tenantId);
    if (!e) return problem(404, "COMPLIANCE_BANNED_NOT_FOUND", "This entry doesn't exist.");
    if (e.status === "LIFTED") return problem(409, "COMPLIANCE_BANNED_ALREADY_LIFTED", "This entry has already been lifted.");
    if (bannedFlag() === "conflict" || ifMatchOf(request) !== e.version) return conflict();
    const b = await body(request);
    const liftedOn = str(b.liftedOn);
    const note = str(b.note);
    if (!liftedOn || !note || note.length < 3 || note.length > 200) return invalid("COMMON_VALIDATION_FAILED", "Write a note of 3 to 200 characters.");
    if (liftedOn > bannedToday()) return problem(422, "COMPLIANCE_BANNED_LIFT_DATE_INVALID", "The date it was lifted can't be in the future.", { field: "liftedOn" });
    if (liftedOn < e.notifiedOn) return problem(422, "COMPLIANCE_BANNED_LIFT_DATE_INVALID", "The date it was lifted can't be before the notice date.", { field: "liftedOn" });
    Object.assign(e, { status: "LIFTED", liftedOn, liftedNote: note, version: e.version + 1, updatedAt: new Date().toISOString() });
    return HttpResponse.json(bannedView(e), { headers: { ETag: `"${e.version}"` } });
  })),
];

// ---- customer credit limit (PTY-07, /wholesale/credit): synthetic customers with a limit, days, what they owe and their oldest
// invoice; changing the terms and overrides work in memory (a reload resets them). sessionStorage "meno.mock.credit" (comma
// separated): "empty" (no customers), "forbidden", "error" (a 500), "conflict" (the next change answers 409: someone saved
// first), "noaccess" (the person has no credit permissions); "sample" is the default.
const creditMode = (name: string) => mockSwitch("meno.mock.credit", name);
type MockCreditRow = { id: string; code: string; name: string; type: "CUSTOMER" | "RETAILER"; limit: number | null; days: number | null; owes: number; overdue: number; age: number | null; version: number; group?: { name: string; limit: number | null; days: number | null }; maxOpenBills?: number; maxBillAgeDays?: number };
type MockCreditOverride = { id: string; amount: number; validUntil: string; reason: string; grantedAt: string; status: "ACTIVE" | "REVOKED" };
type MockCreditHistory = { id: string; at: string; by: string; kind: string; summary: string; oldLimit?: string; newLimit?: string; oldDays?: number; newDays?: number; amount?: string; reason?: string };
const creditId = (n: number) => `00000000-0000-4000-8000-0000000c${String(n).padStart(4, "0")}`;
const CREDIT_ROWS: MockCreditRow[] = [
  { id: creditId(1), code: "CUS-000101", name: "Alpha Medicals", type: "RETAILER", limit: 100000, days: 30, owes: 124500, overdue: 40500, age: 52, version: 0 },
  { id: creditId(2), code: "CUS-000102", name: "Beta Pharmacy", type: "RETAILER", limit: 200000, days: 45, owes: 172000, overdue: 0, age: 21, version: 0 },
  { id: creditId(3), code: "CUS-000103", name: "Gamma Clinic Stores", type: "RETAILER", limit: 50000, days: 30, owes: 31000, overdue: 12000, age: 38, version: 0 },
  { id: creditId(4), code: "CUS-000104", name: "Delta Health Mart", type: "RETAILER", limit: 75000, days: 15, owes: 9000, overdue: 0, age: 6, version: 0 },
  { id: creditId(5), code: "CUS-000105", name: "Epsilon Chemists", type: "RETAILER", limit: null, days: 30, owes: 18000, overdue: 18000, age: 70, version: 0 },
  { id: creditId(6), code: "CUS-000106", name: "Demo Regular Customer", type: "CUSTOMER", limit: 5000, days: null, owes: 0, overdue: 0, age: null, version: 0 },
  // No terms of its own: the customer group's limit and days apply (PTY-12).
  { id: creditId(7), code: "CUS-000107", name: "Sample Hospital Wing", type: "CUSTOMER", limit: null, days: null, owes: 10000, overdue: 0, age: 4, version: 0, group: { name: "Hospitals", limit: 40000, days: 30 } },
];
const creditOverrides: Record<string, MockCreditOverride | undefined> = {};
const creditHistory: Record<string, MockCreditHistory[]> = {};
const money4 = (n: number) => n.toFixed(4);
const money2 = (n: number) => n.toFixed(2);
// The customer's own limit and days, else the group's (an own 0 is set and does not fall back), else none.
const creditEff = (r: MockCreditRow) => ({
  limit: r.limit ?? r.group?.limit ?? null,
  days: r.days ?? r.group?.days ?? null,
  limitSource: r.limit != null ? "OWN" : r.group?.limit != null ? "GROUP" : "NONE",
  daysSource: r.days != null ? "OWN" : r.group?.days != null ? "GROUP" : "NONE",
});
const creditStatus = (r: MockCreditRow) => {
  const { limit, days } = creditEff(r);
  return limit == null ? "NO_LIMIT" : r.owes > limit ? "OVER_LIMIT" : r.overdue > 0 && days != null ? "OVERDUE" : r.owes > 0 && r.owes * 100 >= limit * 80 ? "NEAR_LIMIT" : "OK";
};
const creditKey = (r: MockCreditRow) => {
  const { limit } = creditEff(r);
  return limit == null ? -1 : limit === 0 ? (r.owes > 0 ? 1e9 : 0) : (r.owes * 100) / limit;
};
const liveOverride = (id: string) => {
  const o = creditOverrides[id];
  return o && o.status === "ACTIVE" && o.validUntil > new Date().toISOString() ? o : undefined;
};
const creditOverrideView = (o: MockCreditOverride) => ({ id: o.id, amount: money2(o.amount), validUntil: o.validUntil, reason: o.reason, status: o.validUntil <= new Date().toISOString() && o.status === "ACTIVE" ? "EXPIRED" : o.status, grantedBy: "Demo Owner", grantedAt: o.grantedAt });
const creditRowView = (r: MockCreditRow) => {
  const o = liveOverride(r.id);
  const e = creditEff(r);
  return {
    id: r.id,
    code: r.code,
    name: r.name,
    type: r.type,
    ...(e.limit == null ? {} : { creditLimit: money4(e.limit), availableCredit: (e.limit - r.owes).toFixed(4), ...(e.limit > 0 ? { utilisationPct: ((r.owes * 100) / e.limit).toFixed(2) } : {}) }),
    ...(e.days == null ? {} : { creditDays: e.days }),
    ...(r.limit == null ? {} : { ownCreditLimit: money4(r.limit) }),
    ...(r.days == null ? {} : { ownCreditDays: r.days }),
    creditLimitSource: e.limitSource,
    creditDaysSource: e.daysSource,
    ...(r.group ? { groupName: r.group.name } : {}),
    outstanding: money4(r.owes),
    ...(r.age == null ? {} : { oldestInvoiceAgeDays: r.age }),
    overdueAmount: money4(e.days == null ? 0 : r.overdue),
    openBills: r.owes > 0 ? 1 : 0,
    ...(r.maxOpenBills == null ? {} : { maxOpenBills: r.maxOpenBills }),
    ...(r.maxBillAgeDays == null ? {} : { maxBillAgeDays: r.maxBillAgeDays }),
    status: creditStatus(r),
    version: r.version,
    ...(o ? { override: { id: o.id, amount: money4(o.amount), validUntil: o.validUntil, reason: o.reason } } : {}),
  };
};
const creditMoney = /^\d{1,12}(\.\d{1,2})?$/;
const creditHandlers = [
  http.get(
    `${API}/credit/customers`,
    withAuth(({ user, request }) => {
      if (!permissionsOf(user).includes("party.outstanding.view") || creditMode("forbidden") || creditMode("noaccess")) return denied();
      if (creditMode("error")) return problem(500, "HTTP_500", "Server error.");
      const p = new URL(request.url).searchParams;
      const q = (p.get("q") ?? "").trim().toLowerCase();
      const status = (p.get("status") ?? "ALL").toUpperCase();
      const all = creditMode("empty") ? [] : CREDIT_ROWS.filter((r) => !q || r.name.toLowerCase().includes(q) || r.code.toLowerCase().includes(q));
      const count = (s: string) => all.filter((r) => creditStatus(r) === s).length;
      const rows = all
        .filter((r) => status === "ALL" || creditStatus(r) === status)
        .sort((a, b) => creditKey(b) - creditKey(a) || a.name.localeCompare(b.name));
      const page = pageOf(rows, p);
      return HttpResponse.json({
        items: page.items.map(creditRowView),
        summary: { okCount: count("OK"), nearLimitCount: count("NEAR_LIMIT"), overLimitCount: count("OVER_LIMIT"), overdueCount: count("OVERDUE"), noLimitCount: count("NO_LIMIT") },
        limits: { maxLimit: "999999999.99", maxDays: 365, overrideMaxHours: 24, nearLimitPct: "80" },
        asOf: today(),
        notes: ["Receipts and money paid when the bill was made are taken off; reversed receipts are not counted.", "Held bills and orders are not counted: a held bill has no price or tax yet and orders do not exist yet."],
        page: page.page,
        size: page.size,
        totalItems: page.totalItems,
        totalPages: page.totalPages,
      });
    }),
  ),
  http.get(
    `${API}/credit/customers/:id/standing`,
    withAuth<{ id: string }>(({ params }) => {
      const r = CREDIT_ROWS.find((x) => x.id === params.id);
      if (!r || creditMode("noaccess")) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
      const view = creditRowView(r);
      return HttpResponse.json({ outstanding: view.outstanding, overdue: view.overdueAmount, creditLimit: view.creditLimit, openBills: view.openBills, maxOpenBills: r.maxOpenBills, oldestBillDays: r.age ?? undefined, maxBillAgeDays: r.maxBillAgeDays, warnings: view.status === "OVER_LIMIT" ? ["Customer is over their credit limit."] : [] });
    }),
  ),
  http.put(
    `${API}/credit/customers/:id/terms`,
    withAuth<{ id: string }>(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("party.credit.manage") || creditMode("noaccess")) return denied();
      const r = CREDIT_ROWS.find((x) => x.id === params.id);
      if (!r) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
      const ifMatch = request.headers.get("If-Match");
      if (!ifMatch) return problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
      if (creditMode("conflict") || Number(ifMatch.replace(/^W\//, "").replace(/"/g, "")) !== r.version) return conflict();
      const b = await body(request);
      const limitText = typeof b.creditLimit === "string" ? b.creditLimit.trim() : "";
      const reason = typeof b.reason === "string" ? b.reason.trim() : "";
      if (limitText && !creditMoney.test(limitText)) return invalid("PARTY_CREDIT_LIMIT_INVALID", "Enter a credit limit from 0 to 999999999.99, with up to 2 decimals, or leave it empty.");
      const days = typeof b.creditDays === "number" ? b.creditDays : null;
      if (days != null && (days < 0 || days > 365)) return invalid("PARTY_CREDIT_DAYS_INVALID", "Enter credit days from 0 to 365.");
      const maxOpenBills = typeof b.maxOpenBills === "number" ? b.maxOpenBills : undefined;
      const maxBillAgeDays = typeof b.maxBillAgeDays === "number" ? b.maxBillAgeDays : undefined;
      if (reason.length < 3 || reason.length > 200) return invalid("PARTY_CREDIT_REASON_INVALID", "Give a reason of 3 to 200 characters.");
      const limit = limitText ? Number(limitText) : null;
      if (limit !== r.limit || days !== r.days || maxOpenBills !== r.maxOpenBills || maxBillAgeDays !== r.maxBillAgeDays) {
        (creditHistory[r.id] ??= []).unshift({ id: `${r.id}-h${r.version}`, at: new Date().toISOString(), by: user.fullName, kind: "TERMS_CHANGED", summary: `Changed the credit terms of ${r.name}`, oldLimit: r.limit == null ? undefined : money2(r.limit), newLimit: limit == null ? undefined : money2(limit), oldDays: r.days ?? undefined, newDays: days ?? undefined, reason });
        r.limit = limit;
        r.days = days;
        r.maxOpenBills = maxOpenBills;
        r.maxBillAgeDays = maxBillAgeDays;
        r.version += 1;
      }
      return HttpResponse.json({ customerId: r.id, name: r.name, ...(r.limit == null ? {} : { creditLimit: money2(r.limit) }), ...(r.days == null ? {} : { creditDays: r.days }), version: r.version }, { headers: { ETag: `"${r.version}"` } });
    }),
  ),
  http.get(
    `${API}/credit/customers/:id/history`,
    withAuth<{ id: string }>(({ user, params }) => {
      if (!permissionsOf(user).includes("party.outstanding.view") || creditMode("noaccess")) return denied();
      if (!CREDIT_ROWS.some((x) => x.id === params.id)) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
      if (creditMode("error")) return problem(500, "HTTP_500", "Server error.");
      return HttpResponse.json(creditHistory[params.id] ?? []);
    }),
  ),
  http.get(
    `${API}/credit/customers/:id/overrides`,
    withAuth<{ id: string }>(({ user, params }) => {
      if (!permissionsOf(user).includes("party.outstanding.view") || creditMode("noaccess")) return denied();
      if (!CREDIT_ROWS.some((x) => x.id === params.id)) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
      const o = creditOverrides[params.id];
      return HttpResponse.json(o ? [creditOverrideView(o)] : []);
    }),
  ),
  http.post(
    `${API}/credit/customers/:id/overrides`,
    withAuth<{ id: string }>(async ({ user, params, request }) => {
      if (!permissionsOf(user).includes("credit.override.grant") || creditMode("noaccess")) return denied();
      const r = CREDIT_ROWS.find((x) => x.id === params.id);
      if (!r) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
      const b = await body(request);
      const amount = typeof b.amount === "string" ? b.amount.trim() : "";
      const reason = typeof b.reason === "string" ? b.reason.trim() : "";
      const until = typeof b.validUntil === "string" ? b.validUntil : "";
      if (creditEff(r).limit == null) return problem(422, "PARTY_CREDIT_NO_LIMIT", "This customer has no credit limit, so there is nothing to override.");
      if (!creditMoney.test(amount) || Number(amount) <= 0) return invalid("PARTY_CREDIT_OVERRIDE_AMOUNT_INVALID", "Enter the bill value you allow, above 0, with up to 2 decimals.");
      if (reason.length < 3 || reason.length > 200) return invalid("PARTY_CREDIT_REASON_INVALID", "Give a reason of 3 to 200 characters.");
      const now = new Date();
      if (!until || until <= now.toISOString() || Date.parse(until) > now.getTime() + 24 * 3_600_000) return invalid("PARTY_CREDIT_OVERRIDE_UNTIL_INVALID", "Choose a time in the future, at most 24 hours from now.");
      if (liveOverride(r.id)) return problem(409, "PARTY_CREDIT_OVERRIDE_EXISTS", "This customer already has an override in force. Revoke it before granting another.");
      const o: MockCreditOverride = { id: `${r.id}-o${Date.now()}`, amount: Number(amount), validUntil: until, reason, grantedAt: now.toISOString(), status: "ACTIVE" };
      creditOverrides[r.id] = o;
      (creditHistory[r.id] ??= []).unshift({ id: `${o.id}-h`, at: o.grantedAt, by: user.fullName, kind: "OVERRIDE_GRANTED", summary: `Allowed one bill above the credit limit of ${r.name}`, amount: money2(o.amount), reason });
      return HttpResponse.json(creditOverrideView(o), { status: 201 });
    }),
  ),
  http.post(
    `${API}/credit/customers/:id/overrides/:overrideId/revoke`,
    withAuth<{ id: string; overrideId: string }>(({ user, params }) => {
      if (!permissionsOf(user).includes("credit.override.grant") || creditMode("noaccess")) return denied();
      const r = CREDIT_ROWS.find((x) => x.id === params.id);
      if (!r) return problem(404, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
      const o = creditOverrides[r.id];
      if (!o || o.id !== params.overrideId) return problem(404, "PARTY_CREDIT_OVERRIDE_NOT_FOUND", "This override doesn't exist.");
      if (!liveOverride(r.id)) return problem(409, "PARTY_CREDIT_OVERRIDE_NOT_ACTIVE", "This override is already used, revoked or expired.");
      o.status = "REVOKED";
      (creditHistory[r.id] ??= []).unshift({ id: `${o.id}-r`, at: new Date().toISOString(), by: user.fullName, kind: "OVERRIDE_REVOKED", summary: `Took back the credit override of ${r.name}`, amount: money2(o.amount), reason: o.reason });
      return HttpResponse.json(creditOverrideView(o));
    }),
  ),
];
export const builtHandlers = [
  ...posHandlers,
  ...purchaseImportHandlers,
  ...shortcutHandlers,
  // before the item routes: /items/search must not be read as /items/:id
  ...purchaseEntryHandlers,
  ...booksHandlers,
  ...reorderHandlers,
  ...platformHandlers,
  ...platformPlanHandlers,
  ...platformCustomerHandlers,
  ...platformReleaseHandlers,
  ...platformSecurityHandlers,
  // ---------------------------------------------------------------- auth
  http.post(`${API}/auth/login`, async ({ request }) => {
    const b = await body(request);
    // Same matching as meno-api: email (lower-cased) or the 10 mobile digits in any common form.
    const id = String(b.identifier ?? "").trim().toLowerCase();
    const digits = id.replace(/[\s-]/g, "").replace(/^(\+?91|0)(?=\d{10}$)/, "");
    const user = db.get().users.find((u) => (id.includes("@") ? u.email === id : u.mobile === digits) && u.password === b.password && !u.disabled);
    return user ? signIn(user) : problem(401, "AUTH_INVALID_CREDENTIALS", "Email, mobile or password is wrong.");
  }),
  http.post(`${API}/auth/refresh`, () => {
    const user = db.get().users.find((u) => u.id === db.get().sessionUserId);
    return user ? signIn(user) : problem(401, "AUTH_REFRESH_INVALID", "Session expired. Please sign in again.");
  }),
  http.post(`${API}/auth/logout`, () => {
    db.get().sessionUserId = null;
    db.save();
    return new HttpResponse(null, { status: 204 });
  }),
  // The mock keeps one session per tab, so "all devices" ends just that one.
  http.post(
    `${API}/auth/logout-all`,
    withAuth(() => {
      db.get().sessionUserId = null;
      db.save();
      return new HttpResponse(null, { status: 204 });
    }),
  ),
  http.get(
    `${API}/auth/me`,
    withAuth(({ user }) => HttpResponse.json({ userId: user.id, tenantId: user.tenantId, email: user.email, roles: user.roles, permissions: permissionsOf(user) })),
  ),
  http.get(`${API}/auth/signup/options`, () =>
    HttpResponse.json({ open: true, states: STATES, startOptions: START_OPTIONS, termsVersion: TERMS_VERSION, minPasswordLength: MIN_PASSWORD_LENGTH }),
  ),
  http.post(`${API}/auth/signup`, async ({ request }) => {
    const b = await body(request);
    const key = request.headers.get("Idempotency-Key");
    const s = db.get();
    if (key && s.idempotency[key]) {
      const replay = s.users.find((u) => u.id === s.idempotency[key]);
      if (replay) return signIn(replay, 200);
    }
    if (str(b.website)) return invalid("IDENTITY_SIGNUP_REJECTED", "We couldn't create the account. Please try again.");
    if (String(b.password ?? "").length < MIN_PASSWORD_LENGTH) return invalid("IDENTITY_PASSWORD_TOO_SHORT", `Use at least ${MIN_PASSWORD_LENGTH} characters.`);
    if (!START_OPTIONS.includes(String(b.startWith))) return invalid("IDENTITY_START_OPTION_INVALID", "Choose how you want to start.");
    if (b.acceptedTermsVersion !== TERMS_VERSION) return invalid("IDENTITY_TERMS_NOT_ACCEPTED", "Accept the current terms and privacy notice.");
    if (!STATES.some((st) => st.code === b.stateCode)) return invalid("TENANCY_STATE_UNKNOWN", "Choose your state.");
    const email = String(b.email).trim().toLowerCase();
    if (s.users.some((u) => u.email === email)) return problem(409, "IDENTITY_EMAIL_TAKEN", "This email already has a MENO account. Sign in instead.");
    if (s.users.some((u) => u.mobile === String(b.mobile))) return problem(409, "IDENTITY_MOBILE_TAKEN", "An account with this mobile number already exists. Sign in instead.");
    const tenantId = newId();
    s.tenants[tenantId] = { id: tenantId, name: String(b.businessName), stateCode: String(b.stateCode), licences: {}, branches: [], settings: {}, progress: {}, live: false };
    const user: MockUser = { id: newId(), tenantId, email, password: String(b.password), fullName: String(b.ownerName), mobile: String(b.mobile), roles: ["OWNER"], emailVerified: false, mobileVerified: false };
    s.users.push(user);
    if (key) s.idempotency[key] = user.id;
    return signIn(user, 201);
  }),
  http.get(`${API}/auth/verification`, withAuth(({ user }) => HttpResponse.json({ emailVerified: user.emailVerified, mobileVerified: user.mobileVerified }))),
  http.post(`${API}/auth/verify-email`, async ({ request }) => {
    const token = String((await body(request)).token ?? "");
    const user = db.get().users.find((u) => `mock-${u.id}` === token);
    if (!user) return invalid("IDENTITY_VERIFICATION_INVALID", "This link isn't valid. Ask for a new one.");
    user.emailVerified = true;
    db.save();
    return new HttpResponse(null, { status: 204 });
  }),
  http.post(
    `${API}/auth/verify-email/resend`,
    withAuth(({ user }) => (user.emailVerified ? problem(409, "IDENTITY_ALREADY_VERIFIED", "Your email is already confirmed.") : new HttpResponse(null, { status: 202 }))),
  ),

  // password reset (AUT-01, PR #55)
  http.post(`${API}/auth/password/forgot`, () => new HttpResponse(null, { status: 202 })),
  http.post(`${API}/auth/password/reset`, async ({ request }) => {
    const b = await body(request);
    if (b.token !== MOCK_RESET_TOKEN) return problem(410, "AUTH_RESET_TOKEN_INVALID", "This reset link has expired or was already used. Ask for a new one.");
    if (String(b.password ?? "").length < MIN_PASSWORD_LENGTH) return invalid("IDENTITY_PASSWORD_TOO_SHORT", `Use at least ${MIN_PASSWORD_LENGTH} characters.`);
    return new HttpResponse(null, { status: 204 });
  }),

  // ---------------------------------------------------------------- PIN lookup (PLT-22, ADR-0021)
  http.get(
    `${API}/reference/pincodes/:pincode`,
    withAuth<{ pincode: string }>(({ params }) => {
      const known: Record<string, { stateCode: string; district: string; localities: string[] }> = {
        "600001": { stateCode: "33", district: "Chennai", localities: ["Parrys", "George Town"] },
        "110001": { stateCode: "07", district: "Central Delhi", localities: ["Baroda House", "Connaught Place"] },
      };
      const hit = known[params.pincode];
      return hit ? HttpResponse.json({ pincode: params.pincode, ...hit }) : problem(404, "REFERENCE_PINCODE_NOT_FOUND", "We don't know this PIN code. Type the district and city.");
    }),
  ),

  // ---------------------------------------------------------------- GSTIN (PTY-15)
  http.get(
    `${API}/gstin-verifications/:gstin`,
    withAuth<{ gstin: string }>(({ params }) => {
      const g = params.gstin.toUpperCase();
      const failed = checkGstin(g);
      if (failed) return problem(422, "PARTY_GSTIN_INVALID", "Check the GSTIN: it doesn't pass the format check.", { failedCheck: failed });
      if (!STATES.some((s) => s.code === g.slice(0, 2))) return problem(422, "PARTY_GSTIN_INVALID", "Check the GSTIN: the state code is unknown.", { failedCheck: "STATE" });
      if (gstinMode() === "down") return problem(503, "PARTY_GSTIN_SERVICE_UNAVAILABLE", "Couldn't verify now. Enter the details by hand.");
      return HttpResponse.json({
        gstin: g,
        legalName: "Demo Pharma Private Limited",
        tradeName: "Demo Medicals",
        status: gstStatusOf(),
        cancelledOn: gstStatusOf() === "CANCELLED" ? "2025-05-05" : undefined,
        registrationType: "REGULAR",
        registeredOn: "2023-12-12",
        constitution: "Private Limited Company",
        natureOfBusiness: ["Retail Business"],
        eInvoiceEnabled: false,
        stateCode: g.slice(0, 2),
        pan: g.slice(2, 12),
        address: { line1: "12 Demo Street", line2: "Demo Nagar", city: "Demo City", pin: "600001" },
        source: "mock",
        fetchedAt: new Date().toISOString(),
      });
    }),
  ),

  // ---------------------------------------------------------------- onboarding
  http.get(`${API}/onboarding`, withAuth(({ tenant }) => HttpResponse.json(checklist(tenant)))),
  http.get(
    `${API}/onboarding/options`,
    withAuth(() => HttpResponse.json({ lists: LISTS, settings: SETTINGS, states: STATES.map(({ code, name }) => ({ code, name })), financialYearStartMonth: FY_START_MONTH })),
  ),
  http.post(
    `${API}/onboarding/steps/:step/skip`,
    withAuth<{ step: string }>(({ tenant, params }) => {
      const blocked = editable(tenant);
      if (blocked) return blocked;
      const def = STEPS.find((s) => s.code === params.step);
      if (!def) return problem(404, "TENANCY_STEP_UNKNOWN", "Unknown onboarding step.");
      if (def.required) return problem(409, "TENANCY_STEP_REQUIRED", "This step can't be skipped.");
      mark(tenant, def.code, "SKIPPED");
      return HttpResponse.json(checklist(tenant));
    }),
  ),
  http.post(
    `${API}/onboarding/data`,
    withAuth(async ({ tenant, request }) => {
      const blocked = editable(tenant);
      if (blocked) return blocked;
      const path = String(((await request.json()) as { path?: string }).path ?? "");
      if (!LISTS.onboarding_data_path.some((o) => o.code === path)) return problem(400, "TENANCY_OPTION_INVALID", "Choose a valid value for path.");
      mark(tenant, "DATA", "DONE");
      return HttpResponse.json(checklist(tenant));
    }),
  ),
  http.get(`${API}/onboarding/business`, withAuth(({ tenant }) => HttpResponse.json(tenant.business ?? {}))),
  http.put(
    `${API}/onboarding/business`,
    withAuth(async ({ tenant, request }) => {
      const blocked = editable(tenant);
      if (blocked) return blocked;
      const b = await body(request);
      const pairs: [string, keyof typeof LISTS][] = [["businessType", "business_type"], ["branchCount", "branch_count"], ["catalogueSize", "catalogue_size"], ["currentSoftware", "current_software"], ["language", "language"]];
      for (const [field, listCode] of pairs) if (!LISTS[listCode].some((o) => o.code === b[field])) return invalid("TENANCY_OPTION_INVALID", `Choose a valid option for ${field}.`);
      tenant.business = Object.fromEntries(pairs.map(([f]) => [f, String(b[f])]));
      mark(tenant, "BUSINESS");
      return HttpResponse.json(tenant.business);
    }),
  ),
  http.get(`${API}/onboarding/company`, withAuth(({ tenant }) => (tenant.company ? HttpResponse.json(tenant.company) : new HttpResponse(null, { status: 204 })))),
  http.put(
    `${API}/onboarding/company`,
    withAuth(async ({ tenant, request }) => {
      const blocked = editable(tenant);
      if (blocked) return blocked;
      const b = await body(request);
      const gstin = str(b.gstin)?.toUpperCase();
      const reg = String(b.registrationType ?? "");
      if (!STATES.some((s) => s.code === b.stateCode)) return invalid("TENANCY_STATE_UNKNOWN", "Choose your state.");
      if (!(reg in GSTIN_REQUIRED)) return invalid("TENANCY_OPTION_INVALID", "Choose the GST registration type.");
      if (GSTIN_REQUIRED[reg] && !gstin) return invalid("TENANCY_GSTIN_REQUIRED", "Enter the GSTIN for a registered business.");
      if (!GSTIN_REQUIRED[reg] && gstin) return invalid("TENANCY_GSTIN_NOT_ALLOWED", "Remove the GSTIN or choose a registered type.");
      if (gstin) {
        if (checkGstin(gstin)) return invalid("TENANCY_GSTIN_INVALID", "This GSTIN is not valid. Check it on the GST certificate.");
        if (gstin.slice(0, 2) !== b.stateCode) return invalid("TENANCY_GSTIN_STATE_MISMATCH", "The state must match the GSTIN (first two digits).");
        if (gstin.slice(2, 12) !== b.pan) return invalid("TENANCY_PAN_GSTIN_MISMATCH", "PAN must match characters 3–12 of the GSTIN.");
      }
      const keys = ["registrationType", "legalName", "tradeName", "pan", "addressLine1", "addressLine2", "pin", "city", "district", "stateCode", "email"];
      tenant.company = { ...Object.fromEntries(keys.map((k) => [k, str(b[k])])), gstin, phone: str(b.phone) ? `+91${String(b.phone)}` : undefined };
      mark(tenant, "COMPANY");
      return HttpResponse.json(tenant.company);
    }),
  ),
  http.get(
    `${API}/onboarding/licences`,
    withAuth(({ tenant }) => HttpResponse.json({ licences: tenant.licences, ...(tenant.pharmacist ?? {}), required: requiredLicences(tenant) })),
  ),
  http.put(
    `${API}/onboarding/licences`,
    withAuth(async ({ tenant, request }) => {
      const blocked = editable(tenant);
      if (blocked) return blocked;
      if (!tenant.company) return stepOrder("Complete the company & GST step first.");
      if (!tenant.business) return stepOrder("Complete the business profile first.");
      const b = await body(request);
      const map: Record<string, string> = { DRUG_RETAIL: "drugRetail", DRUG_WHOLESALE: "drugWholesale", FSSAI: "fssai", NARCOTIC: "narcotic" };
      const labels: Record<string, string> = { DRUG_RETAIL: "retail drug licence", DRUG_WHOLESALE: "wholesale drug licence", FSSAI: "FSSAI licence", NARCOTIC: "narcotic licence" };
      const licences: Record<string, { number: string; validTo?: string }> = {};
      for (const [kind, field] of Object.entries(map)) {
        const l = b[field] as { number?: string; validTo?: string } | undefined;
        if (l?.number) licences[kind] = { number: l.number, validTo: l.validTo };
      }
      for (const kind of requiredLicences(tenant)) if (!licences[kind]) return invalid("TENANCY_LICENCE_REQUIRED", `Enter the ${labels[kind]} for this business type.`);
      for (const [kind, l] of Object.entries(licences)) {
        if (kind.startsWith("DRUG") && !l.validTo) return invalid("TENANCY_LICENCE_EXPIRY_REQUIRED", `Enter the expiry date of the ${labels[kind]}.`);
        if (l.validTo && l.validTo <= today()) return invalid("TENANCY_LICENCE_EXPIRED", `The ${labels[kind]} has expired. Renew it first.`);
        if (kind === "FSSAI" && !/^[0-9]{14}$/.test(l.number)) return invalid("TENANCY_FSSAI_INVALID", "FSSAI licence numbers have 14 digits.");
      }
      tenant.licences = licences;
      tenant.pharmacist = { pharmacistName: String(b.pharmacistName), pharmacistRegNo: String(b.pharmacistRegNo), pharmacistCouncilState: String(b.pharmacistCouncilState) };
      mark(tenant, "LICENCES");
      return HttpResponse.json({ licences, ...tenant.pharmacist, required: requiredLicences(tenant) });
    }),
  ),
  http.get(
    `${API}/onboarding/branches`,
    withAuth(({ tenant }) => {
      const c = tenant.company;
      const suggestion =
        tenant.branches.length === 0 && c
          ? { name: c.tradeName ?? c.legalName, code: "HO", addressLine1: c.addressLine1, addressLine2: c.addressLine2, pin: c.pin, city: c.city, district: c.district, stateCode: c.stateCode }
          : undefined;
      return HttpResponse.json({ branches: tenant.branches, suggestion });
    }),
  ),
  http.post(
    `${API}/onboarding/branches`,
    withAuth(async ({ tenant, request }) => {
      const blocked = editable(tenant);
      if (blocked) return blocked;
      if (!tenant.company) return stepOrder("Complete the company & GST step first.");
      const b = await body(request);
      if (b.stateCode !== tenant.company.stateCode) return invalid("TENANCY_BRANCH_STATE_MISMATCH", "A branch must be in the company's state.");
      if (tenant.branches.some((x) => x.details.code === b.code)) return problem(409, "TENANCY_BRANCH_CODE_TAKEN", "This branch code is in use.");
      const row = { id: newId(), headOffice: tenant.branches.length === 0, details: Object.fromEntries(Object.entries(b).map(([k, v]) => [k, str(v)])) };
      tenant.branches.push(row);
      mark(tenant, "BRANCHES");
      return HttpResponse.json(row, { status: 201 });
    }),
  ),
  http.put(
    `${API}/onboarding/branches/:id`,
    withAuth<{ id: string }>(async ({ tenant, request, params }) => {
      const blocked = editable(tenant);
      if (blocked) return blocked;
      const row = tenant.branches.find((x) => x.id === params.id);
      if (!row) return problem(404, "TENANCY_BRANCH_NOT_FOUND", "Branch not found.");
      const b = await body(request);
      if (b.stateCode !== tenant.company?.stateCode) return invalid("TENANCY_BRANCH_STATE_MISMATCH", "A branch must be in the company's state.");
      if (tenant.branches.some((x) => x.id !== row.id && x.details.code === b.code)) return problem(409, "TENANCY_BRANCH_CODE_TAKEN", "This branch code is in use.");
      row.details = Object.fromEntries(Object.entries(b).map(([k, v]) => [k, str(v)]));
      db.save();
      return HttpResponse.json(row);
    }),
  ),
  http.get(`${API}/onboarding/books`, withAuth(({ tenant }) => (tenant.books ? HttpResponse.json(tenant.books) : new HttpResponse(null, { status: 204 })))),
  http.put(
    `${API}/onboarding/books`,
    withAuth(async ({ tenant, request }) => {
      const blocked = editable(tenant);
      if (blocked) return blocked;
      if (!tenant.company) return stepOrder("Complete the company & GST step first.");
      const b = await body(request);
      const start = String(b.financialYearStart);
      const booksStart = String(b.booksStartDate);
      if (!start.endsWith("-01") || Number(start.slice(5, 7)) !== FY_START_MONTH) return invalid("TENANCY_FY_START_INVALID", "The financial year starts on 1 April.");
      const end = financialYearEnd(start);
      if (booksStart < start || booksStart > end) return invalid("TENANCY_BOOKS_START_OUTSIDE_FY", "The books start date must be inside the financial year.");
      tenant.books = { financialYearStart: start, financialYearEnd: end, booksStartDate: booksStart, label: `FY ${start.slice(0, 4)}-${end.slice(2, 4)}` };
      mark(tenant, "BOOKS");
      return HttpResponse.json(tenant.books);
    }),
  ),
  http.get(
    `${API}/onboarding/configuration`,
    withAuth(({ tenant }) => HttpResponse.json(Object.fromEntries(SETTINGS.map((d) => [d.key, tenant.settings[d.key] ?? d.defaultValue])))),
  ),
  http.put(
    `${API}/onboarding/configuration`,
    withAuth(async ({ tenant, request }) => {
      const blocked = editable(tenant);
      if (blocked) return blocked;
      const settings = ((await body(request)).settings ?? {}) as Record<string, string>;
      for (const [k, v] of Object.entries(settings)) {
        const d = SETTINGS.find((x) => x.key === k);
        if (!d) return invalid("TENANCY_SETTING_UNKNOWN", `Unknown setting ${k}.`);
        const ok = settingOk(d, v);
        if (!ok) return invalid("TENANCY_SETTING_INVALID", `Invalid value for ${k}.`);
      }
      tenant.settings = { ...tenant.settings, ...settings };
      mark(tenant, "CONFIGURATION");
      return HttpResponse.json(Object.fromEntries(SETTINGS.map((d) => [d.key, tenant.settings[d.key] ?? d.defaultValue])));
    }),
  ),
  http.get(`${API}/onboarding/go-live`, withAuth(({ tenant }) => HttpResponse.json(readiness(tenant, owner(tenant))))),
  http.post(
    `${API}/onboarding/go-live`,
    withAuth(async ({ tenant, request }) => {
      const blocked = editable(tenant);
      if (blocked) return blocked;
      const r = readiness(tenant, owner(tenant));
      if (!r.ready) return problem(409, "TENANCY_NOT_READY", "Some set-up steps are not finished yet.");
      const date = String((await body(request)).goLiveDate);
      if (date < r.earliestDate || date > r.latestDate) return invalid("TENANCY_GO_LIVE_DATE_INVALID", `Pick a go-live date between ${r.earliestDate} and ${r.latestDate}.`);
      tenant.live = true;
      tenant.goLiveDate = date;
      db.save();
      return HttpResponse.json(readiness(tenant, owner(tenant)));
    }),
  ),

  // ---------------------------------------------------------------- imports (PLT-32)
  http.get(
    `${API}/imports/templates`,
    withAuth(({ tenant }) => {
      const jobs = (db.get().importJobs ?? [])
        .filter((j) => j.tenantId === tenant.id)
        .map((j) => ({
          jobId: j.jobId,
          templateCode: j.templateCode,
          fileName: j.fileName,
          totalRows: j.totalRows,
          validRows: j.validRows,
          failedRows: j.failedRows,
          createdAt: j.createdAt,
        }));
      return HttpResponse.json({ templates: MOCK_IMPORT_TEMPLATES, recentJobs: jobs });
    }),
  ),
  http.get(
    `${API}/imports/templates/:code/download`,
    withAuth(({ params }) => {
      const code = String(params.code ?? "").toUpperCase();
      const tpl = MOCK_IMPORT_TEMPLATES.find((t) => t.code === code);
      if (!tpl) return problem(404, "TENANCY_IMPORT_TEMPLATE_UNKNOWN", "Unknown import template.");
      return new HttpResponse(mockXlsxBytes(tpl.fileName ?? code), {
        status: 200,
        headers: {
          "Content-Type": "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
          "Content-Disposition": `attachment; filename="${tpl.fileName}"`,
        },
      });
    }),
  ),
  http.post(
    `${API}/imports/templates/:code/validate`,
    withAuth(async ({ tenant, params, request }) => {
      const code = String(params.code ?? "").toUpperCase();
      const tpl = MOCK_IMPORT_TEMPLATES.find((t) => t.code === code);
      if (!tpl) return problem(404, "TENANCY_IMPORT_TEMPLATE_UNKNOWN", "Unknown import template.");
      const formData = await request.formData();
      const file = formData.get("file");
      if (!(file instanceof File) || !file.name.toLowerCase().endsWith(".xlsx")) {
        return invalid("TENANCY_IMPORT_FILE_INVALID", "Upload a valid .xlsx Excel workbook generated from a MENO import template.");
      }
      const head = new Uint8Array(await file.slice(0, 2).arrayBuffer());
      if (head.length < 2 || head[0] !== 0x50 || head[1] !== 0x4b) {
        return invalid("TENANCY_IMPORT_FILE_INVALID", "Upload a valid .xlsx Excel workbook generated from a MENO import template.");
      }

      const allValid = file.name.toLowerCase().includes("valid");
      const cols = tpl.columns ?? [];
      const errors = allValid
        ? []
        : [
            {
              rowNumber: 3,
              columnKey: cols[0]?.key ?? "name",
              columnLabel: cols[0]?.label ?? "Name",
              value: "",
              code: "IMPORT_REQUIRED",
              message: `${cols[0]?.label ?? "Field"} is required.`,
            },
            {
              rowNumber: 4,
              columnKey: cols[Math.min(2, cols.length - 1)]?.key ?? "code",
              columnLabel: cols[Math.min(2, cols.length - 1)]?.label ?? "Code",
              value: "BAD",
              code: "IMPORT_INVALID_VALUE",
              message: "Check format against the column hint and tooltip.",
            },
          ];

      const job: MockTemplateImportJob = {
        jobId: newId(),
        tenantId: tenant.id,
        templateCode: code,
        fileName: file.name,
        totalRows: 3,
        validRows: allValid ? 3 : 1,
        failedRows: allValid ? 0 : 2,
        createdAt: new Date().toISOString(),
        errors,
      };
      db.get().importJobs = [job, ...(db.get().importJobs ?? [])].slice(0, 20);
      db.save();

      return HttpResponse.json({
        jobId: job.jobId,
        templateCode: job.templateCode,
        fileName: job.fileName,
        totalRows: job.totalRows,
        validRows: job.validRows,
        failedRows: job.failedRows,
        failedRowsDownloadAvailable: job.failedRows > 0,
        errors: job.errors,
      });
    }),
  ),
  http.get(
    `${API}/imports/jobs/:jobId/failed-rows`,
    withAuth(({ tenant, params }) => {
      const job = (db.get().importJobs ?? []).find((j) => j.jobId === params.jobId && j.tenantId === tenant.id);
      if (!job) return problem(404, "TENANCY_IMPORT_JOB_NOT_FOUND", "Import validation job not found.");
      if (job.failedRows === 0) return problem(409, "TENANCY_IMPORT_NO_FAILED_ROWS", "Every row in this upload is valid — there are no failed rows to download.");
      const outName = `meno-${job.templateCode.toLowerCase().replace(/_/g, "-")}-failed-rows.xlsx`;
      return new HttpResponse(mockXlsxBytes(outName), {
        status: 200,
        headers: {
          "Content-Type": "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
          "Content-Disposition": `attachment; filename="${outName}"`,
        },
      });
    }),
  ),
  // Mobile OTP (meno-api VerificationController); local code is MOCK_OTP.
  http.post(`${API}/auth/verify-mobile/send`, () => new HttpResponse(null, { status: 202 })),
  http.post(`${API}/auth/verify-mobile`, async ({ request }) => {
    const code = String((await body(request)).code ?? "");
    if (code !== MOCK_OTP) return problem(400, "IDENTITY_VERIFICATION_INVALID", "That code isn't right. Check the SMS and try again.", { attemptsLeft: 2 });
    const user = auth(request);
    if (!(user instanceof Response)) {
      user.user.mobileVerified = true;
      db.save();
    }
    return new HttpResponse(null, { status: 204 });
  }),
  ...teamHandlers,
  ...deviceHandlers,
  ...practiceHandlers,
  ...helpHandlers,
  ...printerHandlers,
  ...userHandlers,
  ...discountLimitHandlers, // before roleHandlers: /admin/roles/discount-limits must not match /admin/roles/:code
  ...roleHandlers,
  ...auditHandlers,
  ...activityHandlers,
  ...discontinuedHandlers, // before itemHandlers: /items/discontinued must not match /items/:id
  ...addItemHandlers, // before itemHandlers: /items/add-options and /items/hsn-tax must not match /items/:id
  ...itemHandlers,
  ...categoryHandlers,
  ...warehouseHandlers,
  ...imageHandlers,
  ...saltHandlers,
  ...brandHandlers,
  ...manufacturerHandlers,
  ...unitHandlers,
  ...unitConversionHandlers,
  ...documentMasterHandlers,
  ...numberSeriesHandlers,
  ...firmHandlers,
  ...companyProfileHandlers,
  ...branchHandlers,
  ...bulkHandlers, // /bulk-updates/preview is registered before /bulk-updates/:id
  ...complianceGateHandlers,
  ...importHandlers, // /imports/types and /imports/:id/... are distinct paths; none shadows another
  ...settingsHandlers,
  ...bankHandlers,
  ...licenseHandlers,
  ...planHandlers,
  ...homeHandlers,
  ...choiceHandlers,
  ...channelHandlers,
  ...wholesaleHandlers,
  ...financeHandlers,
  ...partyTermHandlers,
  ...gstHandlers,
  ...validationHandlers,
  ...hsnSummaryHandlers,
  ...rateChangeHandlers, // /gst/rate-changes/preview is registered before /gst/rate-changes/:id
  ...supplierHandlers,
  ...partyMergeHandlers,
  ...partyAddHandlers,
  ...purchaseHandlers,
  ...supplierPaymentHandlers,
  ...customerReceiptHandlers,
  ...branchDashboardHandlers,
  ...supplierLedgerHandlers,
  ...customerLedgerHandlers,
  ...supplierOutstandingHandlers,
  ...customerOutstandingHandlers,
  ...creditHandlers,
  ...inboxHandlers,
  ...customerHistoryHandlers,
  ...supplierPriceHandlers,
  ...purchaseOrderHandlers,
  ...salesOrderHandlers,
  ...challanHandlers,
  ...purchaseInvoiceHandlers,
  ...salesInvoiceHandlers,
  ...salesReturnHandlers,
  ...returnInspectionHandlers,
  ...salesCreditNoteHandlers,
  ...purchaseReturnHandlers,
  ...debitNoteHandlers,
  ...customerHandlers,
  ...reportExportHandlers,
  ...stockHandlers,
  ...expiryHandlers,
  ...damagedHandlers,
  ...adjustmentHandlers,
  ...rackHandlers,
  ...batchCategoryHandlers,
  ...bundleHandlers,
  ...lowStockHandlers,
  ...nonMovingHandlers,
  ...fastMovingHandlers,
  ...agingHandlers,
  ...reservationHandlers,
  ...quotationHandlers,
  ...valuationHandlers,
  ...movementHandlers,
  ...reconciliationHandlers,
  ...inventoryDashboardHandlers,
  ...purchaseDashboardHandlers,
  ...notificationHandlers,
  ...salesReportHandlers,
  ...batchSalesHandlers,
  ...discountHandlers,
  ...reportCentreHandlers,
  ...emailSettingHandlers,
  ...retailDashboardHandlers,
  ...purchaseHistoryHandlers,
  ...scheduleHandlers,
  ...goodsReceiptHandlers,
  ...supplierClaimHandlers,
  ...customerClaimHandlers,
  ...heldBillHandlers,
  ...doctorHandlers,
  ...pharmacistHandlers,
  ...prescriptionHandlers,
  ...registerHandlers,
  ...prescriptionBillingHandlers,
  ...ceilingHandlers,
  ...bannedHandlers,
  ...alertHandlers,
  ...schemeHandlers,
  ...tradeHandlers,
  ...batchDetailHandlers,
  // ---------------------------------------------------------------- accept invitation (auth InvitationController)
  http.get(`${API}/invitations/:token`, ({ params }) =>
    params.token === MOCK_INVITE_TOKEN && !db.get().usedInvites.includes(String(params.token))
      ? HttpResponse.json({
          businessName: "Demo Medicals",
          roleName: "Billing operator",
          branchNames: ["Head office"],
          invitedByName: "Demo Owner",
          contactMasked: "+91 98•••••210",
          expiresAt: new Date(Date.now() + 3 * 86_400_000).toISOString(),
          minPasswordLength: MIN_PASSWORD_LENGTH,
        })
      : problem(410, "IDENTITY_INVITATION_INVALID", "This invitation has expired or was already used. Ask the owner to send a new one."),
  ),
  http.post(`${API}/invitations/:token/accept`, async ({ params, request }) => {
    const s = db.get();
    if (params.token !== MOCK_INVITE_TOKEN || s.usedInvites.includes(String(params.token)))
      return problem(410, "IDENTITY_INVITATION_INVALID", "This invitation has expired or was already used. Ask the owner to send a new one.");
    const b = await body(request);
    let tenantId = Object.keys(s.tenants)[0];
    if (!tenantId) {
      tenantId = newId();
      s.tenants[tenantId] = { id: tenantId, name: "Demo Medicals", stateCode: "33", licences: {}, branches: [], settings: {}, progress: {}, live: false };
    }
    const user: MockUser = { id: newId(), tenantId, email: `staff-${s.users.length + 1}@example.test`, password: String(b.password), fullName: String(b.fullName), mobile: String(b.mobile), roles: ["BILLING_OPERATOR"], emailVerified: true, mobileVerified: false };
    s.users.push(user);
    s.usedInvites.push(String(params.token));
    return signIn(user);
  }),
];

export const proposedHandlers: typeof builtHandlers = [];
