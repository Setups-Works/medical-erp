/**
 * MSW handlers for /platform/security (PLT-44, SEC-07): findings with severity deadlines, incidents with the CERT-In
 * clock, ASVS release reviews, certifications, controls, detection rules and alerts. Local dev and e2e only; same
 * paths, codes and rules as marunthagam-api's SecurityAssuranceService / SecurityMonitoringService. In memory: a reload
 * starts again.
 */
import { http, HttpResponse } from "msw";
import { STAFF, problem, staffToken } from "./platform";
import { logPlatformChange } from "./platformReleases";

const API = "*/api/v1/platform/security";
const SEVERITIES = [
  { code: "CRITICAL", label: "Critical", patchDays: 7 },
  { code: "HIGH", label: "High", patchDays: 30 },
  { code: "MEDIUM", label: "Medium", patchDays: 90 },
  { code: "LOW", label: "Low", patchDays: 180 },
];
const SOURCES = [
  { code: "VAPT", label: "VAPT by a CERT-In empanelled auditor" },
  { code: "DEPENDENCY", label: "Dependency scan" },
  { code: "SAST", label: "Code scan (SAST)" },
];
const CHAPTERS = ["Architecture, design and threat modelling", "Authentication", "Session management", "Access control", "Validation, sanitization and encoding", "Stored cryptography", "Error handling and logging", "Data protection", "Communication", "Malicious code", "Business logic", "Files and resources", "API and web service", "Configuration"].map((label, i) => ({ code: `V${i + 1}`, label }));

type Finding = { id: string; source: string; severity: string; title: string; detail: string; reference: string; status: string; foundOn: string; dueOn: string; resolvedOn?: string; version: number; updatedAt: string };
type Incident = { id: string; title: string; summary: string; severity: string; status: string; detectedAt: string; certinReportable: boolean; certinDueAt?: string; certinReportedAt?: string; certinReference?: string; resolvedAt?: string; version: number };
type Check = { chapter: string; chapterLabel: string; result: string; note: string; checkedAt?: string };
type Review = { id: string; releaseLabel: string; createdAt: string; checks: Check[] };

const state = {
  settings: [
    { code: "certin_report_hours", label: "Hours to report a CERT-In incident after noticing it (R-24)", value: 6, unit: "hours", version: 1 },
    { code: "log_retention_days", label: "Days of ICT logs kept, in India (R-24, at least)", value: 180, unit: "days", version: 1 },
    { code: "security_event_keep_days", label: "Days a security event row is kept before it is purged", value: 365, unit: "days", version: 1 },
    { code: "vapt_interval_days", label: "Days between VAPT rounds by a CERT-In empanelled auditor", value: 365, unit: "days", version: 1 },
  ],
  findings: [] as Finding[],
  incidents: [] as Incident[],
  reviews: [] as Review[],
  certifications: [
    { code: "ISO27001", label: "ISO 27001 readiness (certification audit when the first enterprise customer requires it, R-43)", status: "NOT_STARTED", note: "", version: 1 },
    { code: "VAPT", label: "VAPT by a CERT-In empanelled auditor (before the Standard tier)", status: "NOT_STARTED", note: "", version: 1 },
    { code: "ASVS_L2", label: "OWASP ASVS Level 2, checked for every release", status: "IN_PROGRESS", note: "", version: 1 },
  ] as { code: string; label: string; status: string; targetOn?: string; lastOn?: string; note: string; version: number }[],
  controls: [
    { code: "pinned_dependencies", area: "SUPPLY_CHAIN", label: "Actions pinned to a commit, base images to a digest, lockfiles frozen", status: "IN_PLACE", evidence: "check-supply-chain guard in CI", version: 1 },
    { code: "protected_branches", area: "SUPPLY_CHAIN", label: "Protected branches with required reviews", status: "NOT_YET", evidence: "Ruleset file ready; a repository admin must import it", version: 1 },
    { code: "waf", area: "EDGE", label: "WAF rules in front of the API", status: "IN_PLACE", evidence: "WAF policy in infrastructure/azure", version: 1 },
    { code: "sast", area: "SDLC", label: "CodeQL static analysis on every pull request", status: "IN_PLACE", evidence: ".github/workflows/codeql.yml", version: 1 },
  ],
  rules: [
    { code: "BRUTE_FORCE", label: "Brute force", description: "Many failed sign-ins from one IP address.", source: "EVENT", match: "LOGIN_FAILED", measure: "COUNT", groupBy: "IP", threshold: 10, windowMinutes: 10, severity: "HIGH", enabled: true, version: 1 },
    { code: "MASS_EXPORT", label: "Mass export", description: "One person downloaded many exports within an hour.", source: "AUDIT", match: "EXPORT", measure: "COUNT", groupBy: "USER", threshold: 20, windowMinutes: 60, severity: "HIGH", enabled: true, version: 1 },
  ],
  alerts: [{ id: "0192f3a4-2000-7000-8000-000000000001", ruleCode: "BRUTE_FORCE", ruleLabel: "Brute force", severity: "HIGH", at: new Date().toISOString(), subject: "203.0.113.9", hits: 12, detail: "Brute force: 12 events from ip 203.0.113.9 within 10 minutes (limit 10).", status: "OPEN", version: 1 }] as { id: string; ruleCode: string; ruleLabel: string; severity: string; at: string; subject: string; hits: number; detail: string; status: string; handledAt?: string; version: number }[],
};

const gate = (request: Request, permission: string) => {
  if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
  if (!STAFF.permissions.includes(permission)) return problem(403, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
  return null;
};
const VIEW = "platform.security.view";
const MANAGE = "platform.security.manage";
const log = logPlatformChange;
const etag = (v: number) => ({ ETag: `"${v}"` });
const ifMatch = (request: Request) => {
  const h = request.headers.get("If-Match");
  return h ? Number(h.replace(/[^0-9]/g, "")) : null;
};
const missingIfMatch = () => problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
const stale = () => problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this. Reload and try again.");
const today = () => new Date().toISOString().slice(0, 10);
const plusDays = (d: string, n: number) => new Date(new Date(`${d}T00:00:00Z`).getTime() + n * 86_400_000).toISOString().slice(0, 10);
const hours = () => state.settings.find((s) => s.code === "certin_report_hours")?.value ?? 6;
const certinState = (i: Incident) => {
  if (!i.certinReportable) return "NOT_REPORTABLE";
  if (i.certinReportedAt) return i.certinReportedAt > (i.certinDueAt ?? "") ? "REPORTED_LATE" : "REPORTED_IN_TIME";
  return Date.now() > Date.parse(i.certinDueAt ?? "") ? "OVERDUE" : "DUE";
};
const incidentView = (i: Incident) => {
  const s = certinState(i);
  return { ...i, certinState: s, certinMinutesLeft: s === "DUE" || s === "OVERDUE" ? Math.trunc((Date.parse(i.certinDueAt ?? "") - Date.now()) / 60_000) : undefined };
};
const findingView = (f: Finding) => ({ ...f, overdue: (f.status === "OPEN" || f.status === "IN_PROGRESS") && f.dueOn < today() });
const summary = (r: Review) => {
  const passed = r.checks.filter((c) => c.result === "PASS" || c.result === "NOT_APPLICABLE").length;
  const failed = r.checks.filter((c) => c.result === "FAIL").length;
  const pending = r.checks.filter((c) => c.result === "PENDING").length;
  return { id: r.id, releaseLabel: r.releaseLabel, createdAt: r.createdAt, passed, failed, pending, cleared: failed === 0 && pending === 0 };
};
const certView = (c: (typeof state.certifications)[number]) => {
  const interval = state.settings.find((s) => s.code === "vapt_interval_days")?.value ?? 365;
  const next = c.code === "VAPT" && c.lastOn ? plusDays(c.lastOn, interval) : undefined;
  return { ...c, nextDueOn: next, overdue: !!next && next < today() };
};
const FINDING_STATUS = ["OPEN", "IN_PROGRESS", "FIXED", "ACCEPTED_RISK"];

type Credit = { id: string; reporterName: string; reporterLink?: string; title: string; severity: string; reportedOn: string; fixedOn?: string; published: boolean; version: number };
const credits: Credit[] = [{ id: "0192f3a4-3000-7000-8000-000000000001", reporterName: "Sample Reporter", reporterLink: "https://reporter.example.test", title: "Missing rate limit on a public page", severity: "MEDIUM", reportedOn: "2026-10-01", fixedOn: "2026-10-20", published: true, version: 1 }];
/** What the public /security/disclosure page shows: published credits only, newest fix first. */
export const publishedCredits = () =>
  credits.filter((c) => c.published).sort((a, b) => (b.fixedOn ?? "").localeCompare(a.fixedOn ?? "")).map((c) => ({ reporterName: c.reporterName, reporterLink: c.reporterLink, title: c.title, severity: c.severity, fixedOn: c.fixedOn }));
export const fixTargets = () => SEVERITIES.map((s) => ({ severity: s.code, label: s.label, days: s.patchDays }));
const creditRules = (b: { reporterLink?: string; severity: string; reportedOn: string; fixedOn?: string; published: boolean }) => {
  if (!SEVERITIES.some((s) => s.code === b.severity)) return problem(400, "SECURITY_SEVERITY_UNKNOWN", "Choose a severity.");
  if (b.reportedOn > today() || (b.fixedOn ?? "") > today()) return problem(400, "SECURITY_DATE_FUTURE", "The date can't be in the future.");
  if (b.fixedOn && b.fixedOn < b.reportedOn) return problem(400, "DISCLOSURE_FIXED_BEFORE_REPORTED", "It can't be fixed before it was reported.");
  if (b.published && !b.fixedOn) return problem(400, "DISCLOSURE_FIX_REQUIRED", "Only a fixed issue can be credited. Enter the day it was fixed.");
  if (b.reporterLink && !/^https:\/\/\S{3,190}$/.test(b.reporterLink)) return problem(400, "DISCLOSURE_LINK_INVALID", "Use a link that starts with https://.");
  return null;
};

type Upd = { state: string; message: string; at: string };
type Notice = { id: string; kind: string; title: string; impact: string; state: string; startsAt: string; endsAt?: string; published: boolean; version: number; updates: Upd[] };
const LEAD_HOURS = 72;
const hoursFromNow = (h: number) => new Date(Date.now() + h * 3_600_000).toISOString();
const notices: Notice[] = [
  { id: "0192f3a4-4000-7000-8000-000000000001", kind: "INCIDENT", title: "Slow billing screen", impact: "MINOR", state: "RESOLVED", startsAt: hoursFromNow(-30), endsAt: hoursFromNow(-28), published: true, version: 2,
    updates: [{ state: "INVESTIGATING", message: "We are looking into slow saves.", at: hoursFromNow(-30) }, { state: "RESOLVED", message: "A slow query was fixed.", at: hoursFromNow(-28) }] },
];
const phaseOf = (n: Notice) => (n.kind === "INCIDENT" || n.state === "CANCELLED" ? n.state : Date.now() < Date.parse(n.startsAt) ? "UPCOMING" : Date.now() < Date.parse(n.endsAt ?? n.startsAt) ? "IN_PROGRESS" : "COMPLETED");
/** What the public /status page and the in-app banner read: published notices, grouped by phase. */
export const publicStatus = () => {
  const pub = notices.filter((n) => n.published).map((n) => ({ id: n.id, kind: n.kind, title: n.title, impact: n.impact, state: n.state, phase: phaseOf(n), startsAt: n.startsAt, endsAt: n.endsAt, updates: n.updates }));
  const active = pub.filter((n) => ["IN_PROGRESS", "INVESTIGATING", "IDENTIFIED", "MONITORING"].includes(n.phase));
  const overall = active.some((n) => n.kind === "INCIDENT" && n.impact === "MAJOR") ? "OUTAGE" : active.some((n) => n.kind === "INCIDENT") ? "DEGRADED" : active.length ? "MAINTENANCE" : "OPERATIONAL";
  return { overall, generatedAt: new Date().toISOString(), maintenanceLeadHours: LEAD_HOURS, bannerHours: 72, active, upcoming: pub.filter((n) => n.phase === "UPCOMING"), history: pub.filter((n) => ["RESOLVED", "COMPLETED", "CANCELLED"].includes(n.phase)) };
};
type NoticeBody = { kind: string; title: string; impact: string; startsAt?: string; endsAt?: string; published?: boolean; message: string };
const noticeRules = (kind: string, b: { startsAt?: string; endsAt?: string; published?: boolean }, prev?: Notice) => {
  if (!b.startsAt) return problem(400, "STATUS_SCHEDULE_REQUIRED", "Enter when it starts.");
  if (kind === "INCIDENT") return Date.parse(b.startsAt) > Date.now() ? problem(400, "STATUS_DATE_FUTURE", "An incident can't start in the future.") : null;
  if (!b.endsAt) return problem(400, "STATUS_SCHEDULE_REQUIRED", "Enter when the maintenance ends.");
  if (Date.parse(b.endsAt) <= Date.parse(b.startsAt)) return problem(400, "STATUS_SCHEDULE_ORDER", "It must end after it starts.");
  const moved = !prev || prev.startsAt !== b.startsAt || !prev.published;
  if (b.published && moved && Date.parse(b.startsAt) < Date.now() + LEAD_HOURS * 3_600_000) return problem(400, "STATUS_NOTICE_TOO_SHORT", `Planned maintenance must be announced at least ${LEAD_HOURS} hours ahead.`);
  return null;
};

export const platformSecurityHandlers = [
  http.get("*/api/v1/platform/status/notices", ({ request }) => gate(request, VIEW) ?? HttpResponse.json({ items: [...notices].sort((a, b) => b.startsAt.localeCompare(a.startsAt)) })),
  http.post("*/api/v1/platform/status/notices", async ({ request }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const b = (await request.json()) as NoticeBody;
    const bad = noticeRules(b.kind, b);
    if (bad) return bad;
    const state = b.kind === "INCIDENT" ? "INVESTIGATING" : "SCHEDULED";
    const n: Notice = { id: crypto.randomUUID(), kind: b.kind, title: b.title.trim(), impact: b.impact, state, startsAt: b.startsAt!, endsAt: b.kind === "INCIDENT" ? undefined : b.endsAt, published: !!b.published, version: 1, updates: [{ state, message: b.message.trim(), at: new Date().toISOString() }] };
    notices.push(n);
    log("STATUS_NOTICE_ADD", n.id, `Recorded ${n.kind.toLowerCase()}: ${n.title}${n.published ? " (published)" : ""}`);
    return HttpResponse.json(n, { status: 201, headers: etag(1) });
  }),
  http.put("*/api/v1/platform/status/notices/:id", async ({ request, params }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const n = notices.find((x) => x.id === params.id);
    if (!n) return problem(404, "STATUS_NOTICE_NOT_FOUND", "That notice doesn't exist.");
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    if (v !== n.version) return stale();
    const b = (await request.json()) as NoticeBody;
    const bad = noticeRules(n.kind, b, n);
    if (bad) return bad;
    Object.assign(n, { title: b.title.trim(), impact: b.impact, startsAt: b.startsAt, endsAt: n.kind === "INCIDENT" ? n.endsAt : b.endsAt, published: !!b.published, version: n.version + 1 });
    log("STATUS_NOTICE_UPDATE", n.id, `${b.published ? "Published" : "Changed"} ${n.kind.toLowerCase()}: ${n.title}`);
    return HttpResponse.json(n, { headers: etag(n.version) });
  }),
  http.post("*/api/v1/platform/status/notices/:id/updates", async ({ request, params }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const n = notices.find((x) => x.id === params.id);
    if (!n) return problem(404, "STATUS_NOTICE_NOT_FOUND", "That notice doesn't exist.");
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    if (v !== n.version) return stale();
    const b = (await request.json()) as { state: string; message: string };
    const allowed = n.kind === "INCIDENT" ? ["INVESTIGATING", "IDENTIFIED", "MONITORING", "RESOLVED"] : ["SCHEDULED", "CANCELLED"];
    if (!allowed.includes(b.state)) return problem(400, "STATUS_STATE_INVALID", "Choose a valid state.");
    if (n.state === "RESOLVED") return problem(409, "STATUS_ALREADY_RESOLVED", "This incident is resolved. Record a new incident instead.");
    n.state = b.state;
    if (b.state === "RESOLVED") n.endsAt = new Date().toISOString();
    n.updates.push({ state: b.state, message: b.message.trim(), at: new Date().toISOString() });
    n.version += 1;
    log("STATUS_NOTICE_UPDATE", n.id, `Posted an update (${b.state.toLowerCase()}) on: ${n.title}`);
    return HttpResponse.json(n, { headers: etag(n.version) });
  }),
  http.get(`${API}/disclosure-credits`, ({ request }) => gate(request, VIEW) ?? HttpResponse.json({ items: credits })),
  http.post(`${API}/disclosure-credits`, async ({ request }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const b = (await request.json()) as Omit<Credit, "id" | "version">;
    const bad = creditRules(b);
    if (bad) return bad;
    const c: Credit = { ...b, id: crypto.randomUUID(), reporterName: b.reporterName.trim(), title: b.title.trim(), version: 1 };
    credits.push(c);
    log("DISCLOSURE_CREDIT_ADD", c.id, `Recorded a reporter credit: ${c.title}${c.published ? " (published)" : ""}`);
    return HttpResponse.json(c, { status: 201, headers: etag(1) });
  }),
  http.put(`${API}/disclosure-credits/:id`, async ({ request, params }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const c = credits.find((x) => x.id === params.id);
    if (!c) return problem(404, "DISCLOSURE_CREDIT_NOT_FOUND", "That credit doesn't exist.");
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    if (v !== c.version) return stale();
    const b = (await request.json()) as Omit<Credit, "id" | "version">;
    const bad = creditRules(b);
    if (bad) return bad;
    Object.assign(c, { ...b, reporterName: b.reporterName.trim(), title: b.title.trim(), version: c.version + 1 });
    log("DISCLOSURE_CREDIT_UPDATE", c.id, `${b.published ? "Published" : "Changed"} the reporter credit: ${c.title}`);
    return HttpResponse.json(c, { headers: etag(c.version) });
  }),
  http.get(`${API}/options`, ({ request }) =>
    gate(request, VIEW) ?? HttpResponse.json({ severities: SEVERITIES, sources: SOURCES, chapters: CHAPTERS, findingStatuses: FINDING_STATUS, incidentStatuses: ["OPEN", "CONTAINED", "RESOLVED"], certificationStatuses: [], controlStatuses: [], checkResults: [] }),
  ),
  http.get(`${API}/overview`, ({ request }) => {
    const denied = gate(request, VIEW);
    if (denied) return denied;
    const open = state.findings.filter((f) => f.status === "OPEN" || f.status === "IN_PROGRESS");
    const incidents = state.incidents.map(incidentView);
    const controlsByStatus: Record<string, number> = {};
    for (const c of state.controls) controlsByStatus[c.status] = (controlsByStatus[c.status] ?? 0) + 1;
    const keep = state.settings.find((s) => s.code === "security_event_keep_days")?.value ?? 365;
    const required = state.settings.find((s) => s.code === "log_retention_days")?.value ?? 180;
    return HttpResponse.json({
      openFindings: open.length,
      overdueFindings: open.filter((f) => f.dueOn < today()).length,
      openBySeverity: Object.fromEntries(SEVERITIES.map((s) => [s.code, open.filter((f) => f.severity === s.code).length])),
      openIncidents: incidents.filter((i) => i.status !== "RESOLVED").length,
      reportsDue: incidents.filter((i) => i.certinState === "DUE").length,
      reportsOverdue: incidents.filter((i) => i.certinState === "OVERDUE").length,
      openAlerts: state.alerts.filter((a) => a.status === "OPEN").length,
      controlsByStatus,
      certifications: state.certifications.map(certView),
      settings: state.settings,
      retention: { keepDays: keep, requiredDays: required, events: 41, oldestEvent: new Date(Date.now() - 20 * 86_400_000).toISOString(), meetsRequirement: keep >= required },
    });
  }),
  http.get(`${API}/findings`, ({ request }) => {
    const denied = gate(request, VIEW);
    if (denied) return denied;
    const u = new URL(request.url).searchParams;
    const q = (u.get("q") ?? "").toLowerCase();
    const items = state.findings
      .filter((f) => (!u.get("status") || f.status === u.get("status")) && (!u.get("source") || f.source === u.get("source")) && (!u.get("severity") || f.severity === u.get("severity")) && (!q || f.title.toLowerCase().includes(q) || f.reference.toLowerCase().includes(q)))
      .sort((a, b) => Number(a.status === "FIXED" || a.status === "ACCEPTED_RISK") - Number(b.status === "FIXED" || b.status === "ACCEPTED_RISK") || a.dueOn.localeCompare(b.dueOn))
      .map(findingView);
    return HttpResponse.json({ items });
  }),
  http.post(`${API}/findings`, async ({ request }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const b = (await request.json()) as { source: string; severity: string; title: string; detail?: string; reference?: string; foundOn?: string };
    const sev = SEVERITIES.find((s) => s.code === b.severity);
    if (!sev) return problem(400, "SECURITY_SEVERITY_UNKNOWN", "Choose a severity.");
    if (!SOURCES.some((s) => s.code === b.source)) return problem(400, "SECURITY_SOURCE_UNKNOWN", "Choose where this finding came from.");
    const foundOn = b.foundOn || today();
    if (foundOn > today()) return problem(400, "SECURITY_DATE_FUTURE", "The date can't be in the future.");
    const f: Finding = { id: crypto.randomUUID(), source: b.source, severity: b.severity, title: b.title.trim(), detail: (b.detail ?? "").trim(), reference: (b.reference ?? "").trim(), status: "OPEN", foundOn, dueOn: plusDays(foundOn, sev.patchDays), version: 1, updatedAt: new Date().toISOString() };
    state.findings.push(f);
    log("SECURITY_FINDING_ADD", f.id, `Recorded a ${f.severity.toLowerCase()} finding: ${f.title}`);
    return HttpResponse.json(findingView(f), { status: 201, headers: etag(1) });
  }),
  http.put(`${API}/findings/:id`, async ({ request, params }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const f = state.findings.find((x) => x.id === params.id);
    if (!f) return problem(404, "SECURITY_FINDING_NOT_FOUND", "That finding doesn't exist.");
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    if (v !== f.version) return stale();
    const b = (await request.json()) as { severity: string; title: string; detail?: string; reference?: string; status: string };
    const sev = SEVERITIES.find((s) => s.code === b.severity);
    if (!sev) return problem(400, "SECURITY_SEVERITY_UNKNOWN", "Choose a severity.");
    if (!FINDING_STATUS.includes(b.status)) return problem(400, "SECURITY_STATUS_INVALID", "Choose a status.");
    const detail = (b.detail ?? "").trim();
    if (b.status === "ACCEPTED_RISK" && detail.length < 10) return problem(400, "SECURITY_RISK_REASON_REQUIRED", "Say why the risk is accepted (at least 10 characters in the details).");
    const closed = b.status === "FIXED" || b.status === "ACCEPTED_RISK";
    Object.assign(f, { severity: b.severity, title: b.title.trim(), detail, reference: (b.reference ?? "").trim(), status: b.status, dueOn: plusDays(f.foundOn, sev.patchDays), resolvedOn: closed ? (f.resolvedOn ?? today()) : undefined, version: f.version + 1, updatedAt: new Date().toISOString() });
    log("SECURITY_FINDING_UPDATE", f.id, `Finding "${f.title}" is now ${f.status}`);
    return HttpResponse.json(findingView(f), { headers: etag(f.version) });
  }),
  http.get(`${API}/incidents`, ({ request }) => {
    const denied = gate(request, VIEW);
    if (denied) return denied;
    const status = new URL(request.url).searchParams.get("status");
    return HttpResponse.json({ items: state.incidents.filter((i) => !status || i.status === status).map(incidentView) });
  }),
  http.post(`${API}/incidents`, async ({ request }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const b = (await request.json()) as { title: string; summary?: string; severity: string; detectedAt?: string; certinReportable: boolean };
    if (!SEVERITIES.some((s) => s.code === b.severity)) return problem(400, "SECURITY_SEVERITY_UNKNOWN", "Choose a severity.");
    const detectedAt = b.detectedAt ?? new Date().toISOString();
    if (Date.parse(detectedAt) > Date.now() + 60_000) return problem(400, "SECURITY_DATE_FUTURE", "The time can't be in the future.");
    const i: Incident = { id: crypto.randomUUID(), title: b.title.trim(), summary: (b.summary ?? "").trim(), severity: b.severity, status: "OPEN", detectedAt, certinReportable: b.certinReportable, certinDueAt: b.certinReportable ? new Date(Date.parse(detectedAt) + hours() * 3_600_000).toISOString() : undefined, version: 1 };
    state.incidents.unshift(i);
    log("SECURITY_INCIDENT_ADD", i.id, `Opened incident: ${i.title}`);
    return HttpResponse.json(incidentView(i), { status: 201, headers: etag(1) });
  }),
  http.put(`${API}/incidents/:id`, async ({ request, params }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const i = state.incidents.find((x) => x.id === params.id);
    if (!i) return problem(404, "SECURITY_INCIDENT_NOT_FOUND", "That incident doesn't exist.");
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    if (v !== i.version) return stale();
    const b = (await request.json()) as { title: string; summary?: string; severity: string; status: string; certinReportable: boolean };
    if (b.status === "RESOLVED" && b.certinReportable && !i.certinReportedAt) return problem(409, "SECURITY_INCIDENT_REPORT_FIRST", "Report this incident to CERT-In before resolving it.");
    Object.assign(i, { title: b.title.trim(), summary: (b.summary ?? "").trim(), severity: b.severity, status: b.status, certinReportable: b.certinReportable, resolvedAt: b.status === "RESOLVED" ? (i.resolvedAt ?? new Date().toISOString()) : undefined, version: i.version + 1 });
    log("SECURITY_INCIDENT_UPDATE", i.id, `Incident "${i.title}" is now ${i.status}`);
    return HttpResponse.json(incidentView(i), { headers: etag(i.version) });
  }),
  http.post(`${API}/incidents/:id/certin-report`, async ({ request, params }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const i = state.incidents.find((x) => x.id === params.id);
    if (!i) return problem(404, "SECURITY_INCIDENT_NOT_FOUND", "That incident doesn't exist.");
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    if (v !== i.version) return stale();
    if (!i.certinReportable) return problem(409, "SECURITY_INCIDENT_NOT_REPORTABLE", "This incident isn't marked as reportable to CERT-In.");
    if (i.certinReportedAt) return problem(409, "SECURITY_INCIDENT_ALREADY_REPORTED", "This incident was already reported to CERT-In.");
    const b = (await request.json()) as { reportedAt?: string; reference: string };
    const when = b.reportedAt ?? new Date().toISOString();
    if (when < i.detectedAt) return problem(400, "SECURITY_REPORT_BEFORE_DETECTION", "The report can't be earlier than the time it was noticed.");
    Object.assign(i, { certinReportedAt: when, certinReference: b.reference.trim(), version: i.version + 1 });
    log("SECURITY_INCIDENT_REPORT", i.id, `Reported incident "${i.title}" to CERT-In`);
    return HttpResponse.json(incidentView(i), { headers: etag(i.version) });
  }),
  http.get(`${API}/certifications`, ({ request }) => gate(request, VIEW) ?? HttpResponse.json({ items: state.certifications.map(certView) })),
  http.put(`${API}/certifications/:code`, async ({ request, params }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const c = state.certifications.find((x) => x.code === params.code);
    if (!c) return problem(404, "SECURITY_CERTIFICATION_NOT_FOUND", "That certification doesn't exist.");
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    if (v !== c.version) return stale();
    const b = (await request.json()) as { status: string; targetOn?: string; lastOn?: string; note?: string };
    if (b.lastOn && b.lastOn > today()) return problem(400, "SECURITY_DATE_FUTURE", "The date can't be in the future.");
    Object.assign(c, { status: b.status, targetOn: b.targetOn, lastOn: b.lastOn, note: (b.note ?? "").trim(), version: c.version + 1 });
    log("SECURITY_CERTIFICATION_UPDATE", c.code, `${c.code} is now ${c.status}`);
    return HttpResponse.json(certView(c), { headers: etag(c.version) });
  }),
  http.get(`${API}/controls`, ({ request }) => gate(request, VIEW) ?? HttpResponse.json({ items: state.controls })),
  http.put(`${API}/controls/:code`, async ({ request, params }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const c = state.controls.find((x) => x.code === params.code);
    if (!c) return problem(404, "SECURITY_CONTROL_NOT_FOUND", "That control doesn't exist.");
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    if (v !== c.version) return stale();
    const b = (await request.json()) as { status: string; evidence?: string };
    Object.assign(c, { status: b.status, evidence: (b.evidence ?? "").trim(), version: c.version + 1 });
    log("SECURITY_CONTROL_UPDATE", c.code, `Control ${c.code} is now ${c.status}`);
    return HttpResponse.json(c, { headers: etag(c.version) });
  }),
  http.put(`${API}/settings/:code`, async ({ request, params }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const s = state.settings.find((x) => x.code === params.code);
    if (!s) return problem(404, "SECURITY_SETTING_NOT_FOUND", "That setting doesn't exist.");
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    if (v !== s.version) return stale();
    const { value } = (await request.json()) as { value: number };
    if (!Number.isInteger(value) || value < 1 || value > 3650) return problem(400, "SECURITY_SETTING_RANGE", "Use a number from 1 to 3650.");
    const required = state.settings.find((x) => x.code === "log_retention_days")!.value;
    if (s.code === "security_event_keep_days" && value < required) return problem(400, "SECURITY_RETENTION_BELOW_REQUIRED", "Keep events at least as long as the log retention requirement.");
    s.value = value;
    s.version += 1;
    log("SECURITY_SETTING_UPDATE", s.code, `Changed ${s.code} to ${value}`);
    return HttpResponse.json({ items: state.settings });
  }),
  http.get(`${API}/release-reviews`, ({ request }) => gate(request, VIEW) ?? HttpResponse.json({ items: state.reviews.map(summary) })),
  http.post(`${API}/release-reviews`, async ({ request }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const { releaseLabel } = (await request.json()) as { releaseLabel: string };
    if (!/^[A-Za-z0-9][A-Za-z0-9._-]{0,39}$/.test(releaseLabel ?? "")) return problem(400, "COMMON_VALIDATION_FAILED", "Use letters, digits, dots, dashes or underscores, up to 40.");
    if (state.reviews.some((r) => r.releaseLabel === releaseLabel.trim())) return problem(409, "SECURITY_REVIEW_EXISTS", "This release already has a review.");
    const r: Review = { id: crypto.randomUUID(), releaseLabel: releaseLabel.trim(), createdAt: new Date().toISOString(), checks: CHAPTERS.map((c) => ({ chapter: c.code, chapterLabel: c.label, result: "PENDING", note: "" })) };
    state.reviews.unshift(r);
    log("SECURITY_REVIEW_ADD", r.releaseLabel, `Started the ASVS L2 review for ${r.releaseLabel}`);
    return HttpResponse.json({ summary: summary(r), checks: r.checks, version: 1 }, { status: 201 });
  }),
  http.get(`${API}/release-reviews/:id`, ({ request, params }) => {
    const denied = gate(request, VIEW);
    if (denied) return denied;
    const r = state.reviews.find((x) => x.id === params.id);
    return r ? HttpResponse.json({ summary: summary(r), checks: r.checks, version: 1 }) : problem(404, "SECURITY_REVIEW_NOT_FOUND", "That review doesn't exist.");
  }),
  http.put(`${API}/release-reviews/:id/checks/:chapter`, async ({ request, params }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const r = state.reviews.find((x) => x.id === params.id);
    if (!r) return problem(404, "SECURITY_REVIEW_NOT_FOUND", "That review doesn't exist.");
    const c = r.checks.find((x) => x.chapter === params.chapter);
    if (!c) return problem(404, "SECURITY_CHAPTER_NOT_FOUND", "That ASVS chapter doesn't exist.");
    const b = (await request.json()) as { result: string; note?: string };
    const note = (b.note ?? "").trim();
    if (b.result === "FAIL" && !note) return problem(400, "SECURITY_CHECK_NOTE_REQUIRED", "Say what failed.");
    Object.assign(c, { result: b.result, note, checkedAt: b.result === "PENDING" ? undefined : new Date().toISOString() });
    log("SECURITY_REVIEW_CHECK", r.releaseLabel, `${r.releaseLabel} ${c.chapter}: ${b.result}`);
    return HttpResponse.json({ summary: summary(r), checks: r.checks, version: 1 });
  }),
  http.get(`${API}/detection-rules`, ({ request }) => gate(request, VIEW) ?? HttpResponse.json({ items: state.rules })),
  http.put(`${API}/detection-rules/:code`, async ({ request, params }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const r = state.rules.find((x) => x.code === params.code);
    if (!r) return problem(404, "SECURITY_RULE_NOT_FOUND", "That detection rule doesn't exist.");
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    if (v !== r.version) return stale();
    const b = (await request.json()) as { enabled: boolean; threshold: number; windowMinutes: number };
    if (b.threshold < 1 || b.threshold > 100000 || b.windowMinutes < 1 || b.windowMinutes > 10080) return problem(400, "SECURITY_RULE_RANGE", "Use a limit from 1 to 100000 and a window from 1 minute to 7 days.");
    Object.assign(r, { enabled: b.enabled, threshold: b.threshold, windowMinutes: b.windowMinutes, version: r.version + 1 });
    log("SECURITY_RULE_UPDATE", r.code, `Rule ${r.label} ${r.enabled ? "on" : "off"}, limit ${r.threshold} in ${r.windowMinutes} minutes`);
    return HttpResponse.json(r, { headers: etag(r.version) });
  }),
  http.get(`${API}/alerts`, ({ request }) => {
    const denied = gate(request, VIEW);
    if (denied) return denied;
    const status = new URL(request.url).searchParams.get("status");
    return HttpResponse.json({ items: state.alerts.filter((a) => !status || a.status === status) });
  }),
  http.post(`${API}/alerts/:id/handle`, async ({ request, params }) => {
    const denied = gate(request, MANAGE);
    if (denied) return denied;
    const a = state.alerts.find((x) => x.id === params.id);
    if (!a) return problem(404, "SECURITY_ALERT_NOT_FOUND", "That alert doesn't exist.");
    const { status } = (await request.json()) as { status: string };
    if (status !== "ACKNOWLEDGED" && status !== "RESOLVED") return problem(400, "SECURITY_STATUS_INVALID", "Choose acknowledge or resolve.");
    if (a.status === "RESOLVED" || a.status === status) return problem(409, "SECURITY_ALERT_CLOSED", `This alert is already ${a.status.toLowerCase()}.`);
    Object.assign(a, { status, handledAt: new Date().toISOString(), version: a.version + 1 });
    log(`SECURITY_ALERT_${status}`, a.id, `${a.ruleLabel} alert ${status.toLowerCase()}`);
    return HttpResponse.json(a);
  }),
];
