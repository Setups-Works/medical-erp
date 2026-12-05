/**
 * MSW handlers. `builtHandlers` imitate meno-api as built on feature/7-tenancy-onboarding (same paths, codes and
 * rules, so screens behave the same against the real API). `proposedHandlers` serve the endpoints that only exist
 * in contracts/openapi/proposed/auth.yaml. Mode "missing" uses only the proposed ones.
 */
import { http, HttpResponse, type HttpResponseResolver } from "msw";
import { checkGstin, financialYearEnd } from "@meno/validation";
import { db, newId, type MockImportJob, type MockTenant, type MockUser } from "./db";
import { MOCK_IMPORT_TEMPLATES, mockXlsxBytes } from "./imports";
import {
  BUSINESS_TYPE_LICENCES,
  FY_START_MONTH,
  GO_LIVE_MAX_DAYS_AHEAD,
  GSTIN_REQUIRED,
  LISTS,
  MIN_PASSWORD_LENGTH,
  MOCK_INVITE_TOKEN,
  MOCK_OTP,
  MOCK_RESET_TOKEN,
  SETTINGS,
  START_OPTIONS,
  STATES,
  STEPS,
  TERMS_VERSION,
} from "./seed";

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

export const builtHandlers = [
  // ---------------------------------------------------------------- auth
  http.post(`${API}/auth/login`, async ({ request }) => {
    const b = await body(request);
    // Same matching as meno-api: email (lower-cased) or the 10 mobile digits in any common form.
    const id = String(b.identifier ?? "").trim().toLowerCase();
    const digits = id.replace(/[\s-]/g, "").replace(/^(\+?91|0)(?=\d{10}$)/, "");
    const user = db.get().users.find((u) => (id.includes("@") ? u.email === id : u.mobile === digits) && u.password === b.password);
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
    withAuth(({ user }) => HttpResponse.json({ userId: user.id, tenantId: user.tenantId, email: user.email, roles: user.roles })),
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

  // ---------------------------------------------------------------- GSTIN (PTY-15)
  http.get(
    `${API}/gstin-verifications/:gstin`,
    withAuth<{ gstin: string }>(({ params }) => {
      const g = params.gstin.toUpperCase();
      const failed = checkGstin(g);
      if (failed) return problem(422, "PARTY_GSTIN_INVALID", "Check the GSTIN: it doesn't pass the format check.", { failedCheck: failed });
      if (!STATES.some((s) => s.code === g.slice(0, 2))) return problem(422, "PARTY_GSTIN_INVALID", "Check the GSTIN: the state code is unknown.", { failedCheck: "STATE" });
      return HttpResponse.json({
        gstin: g,
        legalName: "Demo Pharma Private Limited",
        tradeName: "Demo Medicals",
        status: "ACTIVE",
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
        const ok =
          d.type === "BOOLEAN" ? v === "true" || v === "false"
          : d.type === "INTEGER" ? /^\d+$/.test(v) && Number(v) >= (d.min ?? 0) && Number(v) <= (d.max ?? Infinity)
          : d.type === "LIST" ? (LISTS[d.listCode as keyof typeof LISTS] ?? []).some((o) => o.code === v)
          : true;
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

      const job: MockImportJob = {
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
];

export const proposedHandlers = [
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
