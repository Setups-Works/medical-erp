/**
 * MSW handlers for /platform/privileged-access (SEC-06): hardware keys, just-in-time elevation, the two-person rule and
 * the break-glass account. Local dev and e2e only; same paths, codes and rules as marunthagam-api's PrivilegedAccessService.
 * In memory: a reload starts again. The signed-in mock staff member is "Marunthagam Admin"; the others are seeded so there is
 * someone else to approve (a request is never decided by the person who made it).
 */
import { http, HttpResponse } from "msw";
import { STAFF, problem, staffToken } from "./platform";
import { logPlatformChange } from "./platformReleases";

const API = "*/api/v1/platform";
const OTHER = "0192f3a4-0000-7000-8000-0000000000aa";
const BG_ID = "0192f3a4-0000-7000-8000-0000000000bb";
const etag = (v: number) => ({ ETag: `"${v}"` });
const ifMatch = (request: Request) => {
  const h = request.headers.get("If-Match");
  return h ? Number(h.replace(/[^0-9]/g, "")) : null;
};
const missingIfMatch = () => problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
const stale = () => problem(409, "COMMON_VERSION_CONFLICT", "Someone else changed this. Reload and try again.");
const now = () => new Date().toISOString();
const plusMin = (n: number) => new Date(Date.now() + n * 60_000).toISOString();
const id = () => crypto.randomUUID();

type Req = { id: string; requestedBy: string; requestedByName: string; actionCode: string; actionLabel: string; reason: string; status: string; requestedAt: string; decidedBy?: string; decidedByName?: string; decidedAt?: string; decisionNote?: string; version: number };
type Elevation = Req & { minutes: number; startsAt?: string; expiresAt?: string };
type Approval = Req & { subjectId: string; subjectLabel: string; validUntil?: string };

const state = {
  settings: [
    { code: "mfa_required", label: "Staff must sign in with a hardware key", value: 0, unit: "on/off", version: 1 },
    { code: "elevation_enforced", label: "Privileged actions need an approved elevation", value: 0, unit: "on/off", version: 1 },
    { code: "two_person_enforced", label: "Destructive actions need a second person's approval", value: 0, unit: "on/off", version: 1 },
    { code: "elevation_default_minutes", label: "Length offered when asking for elevation", value: 60, unit: "minutes", version: 1 },
    { code: "elevation_max_minutes", label: "Longest elevation an approver may grant", value: 480, unit: "minutes", version: 1 },
    { code: "request_valid_minutes", label: "A pending request lapses after", value: 1440, unit: "minutes", version: 1 },
    { code: "approval_valid_minutes", label: "An approved two-person request can be used for", value: 60, unit: "minutes", version: 1 },
    { code: "break_glass_minutes", label: "Length of a break-glass session", value: 30, unit: "minutes", version: 1 },
    { code: "break_glass_review_hours", label: "Remind staff when a break-glass use is still unreviewed after", value: 24, unit: "hours", version: 1 },
    { code: "mfa_challenge_seconds", label: "Time to touch the key after the challenge is issued", value: 300, unit: "seconds", version: 1 },
  ],
  actions: [
    { code: "TENANT_SUSPEND", label: "Suspend a business", permissionCode: "platform.customer.manage", destructive: true, elevationRequired: true, twoPerson: true, version: 1 },
    { code: "TENANT_RESUME", label: "Resume a business", permissionCode: "platform.customer.manage", destructive: false, elevationRequired: true, twoPerson: false, version: 1 },
    { code: "SUPPORT_SESSION", label: "Open a read-only support session", permissionCode: "platform.support.start", destructive: false, elevationRequired: true, twoPerson: false, version: 1 },
  ],
  elevations: [
    { id: "0192f3a4-3000-7000-8000-000000000001", requestedBy: OTHER, requestedByName: "Second Staff", actionCode: "SUPPORT_SESSION", actionLabel: "Open a read-only support session", reason: "Customer asked us to look at their set-up", minutes: 30, status: "PENDING", requestedAt: now(), version: 1 },
  ] as Elevation[],
  approvals: [
    { id: "0192f3a4-3100-7000-8000-000000000001", requestedBy: OTHER, requestedByName: "Second Staff", actionCode: "TENANT_SUSPEND", actionLabel: "Suspend a business", subjectId: "0192f3a4-1000-7000-8000-000000000001", subjectLabel: "Sample Medicals", reason: "Unpaid for 60 days, owner not reachable", status: "PENDING", requestedAt: now(), version: 1 },
  ] as Approval[],
  keys: [] as { credentialId?: string; id: string; userId: string; staffName: string; label: string; createdAt: string; lastUsedAt?: string }[],
  accounts: [] as { id: string; email: string; fullName: string; active: boolean; breakGlass: boolean; lastLoginAt?: string; keys: number }[],
  events: [{ id: "0192f3a4-3200-7000-8000-000000000001", userId: BG_ID, staffName: "Emergency", at: new Date(Date.now() - 86_400_000).toISOString(), ip: "203.0.113.5", reason: "Staff console down during an outage", expiresAt: new Date(Date.now() - 86_400_000 + 1_800_000).toISOString(), version: 1 }] as { id: string; userId: string; staffName: string; at: string; ip?: string; reason: string; expiresAt: string; reviewedBy?: string; reviewedByName?: string; reviewedAt?: string; reviewNote?: string; version: number }[],
  challenges: new Set<string>(),
};

const gate = (request: Request, permission: string) => {
  if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
  if (!STAFF.permissions.includes(permission)) return problem(403, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
  return null;
};
const flag = (code: string) => state.settings.find((s) => s.code === code)?.value === 1;
const setting = (code: string) => state.settings.find((s) => s.code === code)?.value ?? 0;
const clean = (t: unknown, min: number, max: number) => {
  const v = String(t ?? "").trim();
  return v.length < min || v.length > max ? null : v;
};
const session = (accessToken: string) => {
  const { password: _p, ...staff } = STAFF;
  return { accessToken, tokenType: "Bearer", expiresIn: 3600, expiresAt: new Date(Date.now() + 3_600_000).toISOString(), staff, mfaRequired: false, enrolmentRequired: false };
};
/** The credential id inside a real attestation object (the e2e run uses a virtual authenticator), as base64url. */
function credentialIdOf(attestationObject: string): string | null {
  try {
    const bin = atob(attestationObject.replace(/-/g, "+").replace(/_/g, "/"));
    const bytes = Uint8Array.from(bin, (c) => c.charCodeAt(0));
    const marker = new TextEncoder().encode("authData");
    let at = -1;
    for (let i = 0; i + marker.length < bytes.length && at < 0; i++) if (marker.every((m, j) => bytes[i + j] === m)) at = i + marker.length;
    if (at < 0) return null;
    const head = bytes[at]!;
    const start = at + (head === 0x58 ? 2 : head === 0x59 ? 3 : 1);
    const len = (bytes[start + 53]! << 8) | bytes[start + 54]!;
    const id = bytes.slice(start + 55, start + 55 + len);
    return btoa(String.fromCharCode(...id)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  } catch {
    return null;
  }
}
const token = () => `mock-platform.${crypto.randomUUID()}`;

export const platformPrivilegedHandlers = [
  // Sign-in with a key on the account: ask for the key first. Without one this falls through to the plain login mock.
  http.post(`${API}/auth/login`, async ({ request }) => {
    const b = (await request.clone().json()) as { email?: string; password?: string };
    const ok = String(b.email ?? "").trim().toLowerCase() === STAFF.email && b.password === STAFF.password;
    if (!ok) return undefined;
    if (state.keys.length > 0) {
      const challengeId = id();
      state.challenges.add(challengeId);
      return HttpResponse.json({ tokenType: "Bearer", expiresIn: 0, mfaRequired: true, enrolmentRequired: false, mfa: { challengeId, challenge: "bW9jay1jaGFsbGVuZ2U", rpId: "localhost", credentialIds: state.keys.map((k) => k.credentialId ?? k.id), timeoutSeconds: 300 } });
    }
    if (flag("mfa_required")) {
      const t = token();
      const { password: _p, ...staff } = STAFF;
      return HttpResponse.json({ ...session(t), staff: { ...staff, permissions: [] }, enrolmentRequired: true });
    }
    return undefined;
  }),
  http.post(`${API}/auth/mfa/verify`, async ({ request }) => {
    const b = (await request.json()) as { challengeId?: string };
    if (!b.challengeId || !state.challenges.delete(b.challengeId)) return problem(401, "PLATFORM_MFA_FAILED", "The key check expired or did not match. Sign in again.");
    const t = token();
    const s = JSON.parse(sessionStorage.getItem("meno.mock-platform.v1") ?? "{}") as { sessions?: string[] };
    sessionStorage.setItem("meno.mock-platform.v1", JSON.stringify({ ...s, sessions: [...(s.sessions ?? []), t] }));
    return HttpResponse.json(session(t));
  }),
  http.post(`${API}/auth/break-glass`, async ({ request }) => {
    const b = (await request.json()) as { email?: string; password?: string; reason?: string };
    const acc = state.accounts.find((a) => a.email === String(b.email ?? "").trim().toLowerCase());
    if (!acc || b.password !== "sealed-emergency-password-1") return problem(401, "PLATFORM_INVALID_CREDENTIALS", "Email or password is wrong.");
    if (!acc.active) return problem(403, "PLATFORM_ACCOUNT_DISABLED", "This account is switched off.");
    const reason = clean(b.reason, 10, 300);
    if (!reason) return problem(400, "PRIVILEGED_REASON_INVALID", "Give a reason of 10 to 300 characters.");
    const t = token();
    const s = JSON.parse(sessionStorage.getItem("meno.mock-platform.v1") ?? "{}") as { sessions?: string[] };
    sessionStorage.setItem("meno.mock-platform.v1", JSON.stringify({ ...s, sessions: [...(s.sessions ?? []), t] }));
    state.events.unshift({ id: id(), userId: acc.id, staffName: acc.fullName, at: now(), reason, expiresAt: plusMin(setting("break_glass_minutes")), version: 1 });
    acc.lastLoginAt = now();
    return HttpResponse.json({ ...session(t), expiresIn: setting("break_glass_minutes") * 60 });
  }),
  http.get(`${API}/auth/mfa/keys`, ({ request }) => {
    if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
    return HttpResponse.json({ items: state.keys.filter((k) => k.userId === STAFF.id).map(({ credentialId: _c, ...k }) => k) });
  }),
  http.post(`${API}/auth/mfa/keys/options`, ({ request }) => {
    if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
    if (state.keys.length >= 5) return problem(409, "PRIVILEGED_KEY_LIMIT", "You can register up to 5 keys.");
    return HttpResponse.json({ challengeId: id(), publicKey: { challenge: "bW9jay1jaGFsbGVuZ2U", rp: { id: "localhost", name: "Marunthagam staff" }, user: { id: "dXNlcg", name: STAFF.email, displayName: STAFF.fullName }, pubKeyCredParams: [{ type: "public-key", alg: -7 }], timeout: 300000, attestation: "none", excludeCredentials: [], authenticatorSelection: { authenticatorAttachment: "cross-platform", residentKey: "discouraged", userVerification: "discouraged" } } });
  }),
  http.post(`${API}/auth/mfa/keys`, async ({ request }) => {
    if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
    const b = (await request.json()) as { label?: string; attestationObject?: string };
    const label = clean(b.label, 1, 60);
    if (!label) return problem(400, "COMMON_VALIDATION_FAILED", "Some request values are not valid.", { errors: [{ field: "label", message: "Use up to 60 characters." }] });
    const k = { id: id(), credentialId: credentialIdOf(b.attestationObject ?? "") ?? undefined, userId: STAFF.id, staffName: STAFF.fullName, label, createdAt: now() };
    state.keys.push(k);
    logPlatformChange("SECURITY_KEY_ADD", k.id, `Registered a hardware key: ${label}`);
    const { credentialId: _c, ...shown } = k;
    return HttpResponse.json(shown, { status: 201 });
  }),
  http.delete(`${API}/auth/mfa/keys/:id`, ({ request, params }) => {
    if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
    const i = state.keys.findIndex((k) => k.id === params.id);
    if (i < 0) return problem(404, "PRIVILEGED_KEY_NOT_FOUND", "That key doesn't exist.");
    if (flag("mfa_required") && state.keys.length <= 1) return problem(409, "PRIVILEGED_LAST_KEY", "This is your only key and keys are required. Register another one first.");
    const [k] = state.keys.splice(i, 1);
    logPlatformChange("SECURITY_KEY_REMOVE", k!.id, `Removed the key '${k!.label}' of ${k!.staffName}`);
    return new HttpResponse(null, { status: 204 });
  }),

  http.get(`${API}/privileged/options`, ({ request }) => {
    const denied = gate(request, "platform.privileged.view");
    if (denied) return denied;
    return HttpResponse.json({ settings: state.settings, actions: state.actions, webauthnConfigured: true, mfaRequired: flag("mfa_required"), elevationEnforced: flag("elevation_enforced"), twoPersonEnforced: flag("two_person_enforced"), permissions: STAFF.permissions, hardwareKeySession: false, breakGlassSession: false });
  }),
  http.get(`${API}/privileged/overview`, ({ request }) => {
    const denied = gate(request, "platform.privileged.view");
    if (denied) return denied;
    const live = (e: Elevation) => e.status === "APPROVED" && !!e.expiresAt && e.expiresAt > now();
    return HttpResponse.json({
      counts: { pendingElevations: state.elevations.filter((e) => e.status === "PENDING").length, activeElevations: state.elevations.filter(live).length, pendingApprovals: state.approvals.filter((a) => a.status === "PENDING").length, unreviewedBreakGlass: state.events.filter((e) => !e.reviewedBy).length, staff: 2, staffWithKey: state.keys.length > 0 ? 1 : 0, breakGlassAccounts: state.accounts.length },
      mfaRequired: flag("mfa_required"), elevationEnforced: flag("elevation_enforced"), twoPersonEnforced: flag("two_person_enforced"), webauthnConfigured: true, myKeys: state.keys.length,
    });
  }),
  http.get(`${API}/privileged/staff`, ({ request }) => {
    const denied = gate(request, "platform.privileged.view");
    if (denied) return denied;
    return HttpResponse.json({ items: [{ id: STAFF.id, email: STAFF.email, fullName: STAFF.fullName, active: true, breakGlass: false, keys: state.keys.length }, ...state.accounts] });
  }),
  http.put(`${API}/privileged/settings/:code`, async ({ request, params }) => {
    const denied = gate(request, "platform.privileged.manage");
    if (denied) return denied;
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    const s = state.settings.find((x) => x.code === params.code);
    if (!s) return problem(404, "PRIVILEGED_SETTING_NOT_FOUND", "That setting doesn't exist.");
    if (s.version !== v) return stale();
    const value = Number(((await request.json()) as { value?: number }).value);
    if (s.unit === "on/off") {
      if (value !== 0 && value !== 1) return problem(400, "PRIVILEGED_SETTING_RANGE", "Choose on or off.");
      if (value === 1 && s.code === "mfa_required" && state.keys.length === 0) return problem(409, "PRIVILEGED_MFA_NEEDS_OWN_KEY", "Register your own key first, or switching this on would lock you out.");
      if (value === 1 && s.code !== "mfa_required") return problem(409, "PRIVILEGED_NEEDS_SECOND_PERSON", "Add a second staff member first: nobody could approve anything.");
    } else {
      const max = s.code === "elevation_default_minutes" ? setting("elevation_max_minutes") : s.code === "break_glass_minutes" ? 240 : s.code === "break_glass_review_hours" ? 720 : 10080;
      const min = s.code === "break_glass_review_hours" ? 0 : 5;
      if (!Number.isInteger(value) || value < min || value > max) return problem(400, "PRIVILEGED_SETTING_RANGE", `Use a number from ${min} to ${max}.`);
    }
    logPlatformChange("PRIVILEGED_SETTING", s.code, `${s.label}: ${s.value} to ${value}`);
    s.value = value;
    s.version += 1;
    return HttpResponse.json({ items: state.settings });
  }),
  http.get(`${API}/privileged/actions`, ({ request }) => {
    const denied = gate(request, "platform.privileged.view");
    if (denied) return denied;
    return HttpResponse.json({ items: state.actions });
  }),
  http.put(`${API}/privileged/actions/:code`, async ({ request, params }) => {
    const denied = gate(request, "platform.privileged.manage");
    if (denied) return denied;
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    const a = state.actions.find((x) => x.code === params.code);
    if (!a) return problem(404, "PRIVILEGED_ACTION_NOT_FOUND", "That action isn't gated.");
    if (a.version !== v) return stale();
    const b = (await request.json()) as { elevationRequired: boolean; twoPerson: boolean };
    if (b.twoPerson && !a.destructive) return problem(400, "PRIVILEGED_ACTION_NOT_DESTRUCTIVE", "Only a destructive action can need a second person.");
    Object.assign(a, { elevationRequired: b.elevationRequired, twoPerson: b.twoPerson, version: a.version + 1 });
    logPlatformChange("PRIVILEGED_ACTION", a.code, `${a.label}: elevation ${b.elevationRequired ? "needed" : "not needed"}, second person ${b.twoPerson ? "needed" : "not needed"}`);
    return HttpResponse.json(a, { headers: etag(a.version) });
  }),

  http.get(`${API}/privileged/elevations`, ({ request }) => {
    const denied = gate(request, "platform.privileged.view");
    if (denied) return denied;
    const status = new URL(request.url).searchParams.get("status") ?? "";
    return HttpResponse.json({ items: state.elevations.filter((e) => !status || e.status === status) });
  }),
  http.post(`${API}/privileged/elevations`, async ({ request }) => {
    const denied = gate(request, "platform.privileged.request");
    if (denied) return denied;
    const b = (await request.json()) as { actionCode?: string; minutes?: number; reason?: string };
    const a = state.actions.find((x) => x.code === b.actionCode);
    if (!a) return problem(400, "PRIVILEGED_ACTION_NOT_FOUND", "Choose an action from the list.");
    const reason = clean(b.reason, 10, 300);
    if (!reason) return problem(400, "PRIVILEGED_REASON_INVALID", "Give a reason of 10 to 300 characters.");
    const minutes = b.minutes ?? setting("elevation_default_minutes");
    if (minutes < 5 || minutes > setting("elevation_max_minutes")) return problem(400, "PRIVILEGED_MINUTES_INVALID", `Ask for 5 to ${setting("elevation_max_minutes")} minutes.`);
    if (state.elevations.some((e) => e.requestedBy === STAFF.id && e.actionCode === a.code && e.status === "PENDING")) return problem(409, "PRIVILEGED_REQUEST_PENDING", "You already have a request waiting for this action.");
    const e: Elevation = { id: id(), requestedBy: STAFF.id, requestedByName: STAFF.fullName, actionCode: a.code, actionLabel: a.label, reason, minutes, status: "PENDING", requestedAt: now(), version: 1 };
    state.elevations.unshift(e);
    logPlatformChange("ELEVATION_REQUEST", e.id, `Asked for ${minutes} minutes: ${a.label} (${reason})`);
    return HttpResponse.json(e, { status: 201, headers: etag(1) });
  }),
  http.post(`${API}/privileged/elevations/:id/decision`, async ({ request, params }) => {
    const denied = gate(request, "platform.privileged.approve");
    if (denied) return denied;
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    const e = state.elevations.find((x) => x.id === params.id);
    if (!e) return problem(404, "PRIVILEGED_REQUEST_NOT_FOUND", "That request doesn't exist.");
    if (e.requestedBy === STAFF.id) return problem(403, "PRIVILEGED_SELF_APPROVAL", "Someone else must decide your request.");
    if (e.status !== "PENDING") return problem(409, "PRIVILEGED_REQUEST_CLOSED", `This request is already ${e.status.toLowerCase()}.`);
    if (e.version !== v) return stale();
    const b = (await request.json()) as { approve: boolean; minutes?: number; note?: string };
    const note = b.note?.trim() || undefined;
    if (!b.approve) {
      if (!note) return problem(400, "PRIVILEGED_NOTE_REQUIRED", "Say why you are refusing.");
      Object.assign(e, { status: "DENIED", decidedBy: STAFF.id, decidedByName: STAFF.fullName, decidedAt: now(), decisionNote: note, version: e.version + 1 });
    } else {
      const minutes = b.minutes ?? e.minutes;
      if (minutes < 5 || minutes > e.minutes || minutes > setting("elevation_max_minutes")) return problem(400, "PRIVILEGED_MINUTES_INVALID", `Grant 5 to ${Math.min(e.minutes, setting("elevation_max_minutes"))} minutes.`);
      Object.assign(e, { status: "APPROVED", decidedBy: STAFF.id, decidedByName: STAFF.fullName, decidedAt: now(), decisionNote: note, startsAt: now(), expiresAt: plusMin(minutes), version: e.version + 1 });
    }
    logPlatformChange(b.approve ? "ELEVATION_APPROVE" : "ELEVATION_DENY", e.id, `${b.approve ? "Let" : "Refused"} ${e.requestedByName}: ${e.actionLabel}`);
    return HttpResponse.json(e, { headers: etag(e.version) });
  }),
  http.post(`${API}/privileged/elevations/:id/cancel`, ({ request, params }) => {
    const denied = gate(request, "platform.privileged.request");
    if (denied) return denied;
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    const e = state.elevations.find((x) => x.id === params.id);
    if (!e) return problem(404, "PRIVILEGED_REQUEST_NOT_FOUND", "That request doesn't exist.");
    if (e.requestedBy !== STAFF.id) return problem(403, "COMMON_PERMISSION_DENIED", "You can cancel only your own request.");
    if (e.status !== "PENDING") return problem(409, "PRIVILEGED_REQUEST_CLOSED", "This request is no longer waiting.");
    if (e.version !== v) return stale();
    Object.assign(e, { status: "CANCELLED", version: e.version + 1 });
    return HttpResponse.json(e, { headers: etag(e.version) });
  }),
  http.post(`${API}/privileged/elevations/:id/revoke`, ({ request, params }) => {
    const denied = gate(request, "platform.privileged.approve");
    if (denied) return denied;
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    const e = state.elevations.find((x) => x.id === params.id);
    if (!e) return problem(404, "PRIVILEGED_REQUEST_NOT_FOUND", "That request doesn't exist.");
    if (e.status !== "APPROVED" || !e.expiresAt || e.expiresAt <= now()) return problem(409, "PRIVILEGED_NOT_ACTIVE", "This elevation is not running.");
    if (e.version !== v) return stale();
    Object.assign(e, { status: "REVOKED", expiresAt: now(), version: e.version + 1 });
    logPlatformChange("ELEVATION_REVOKE", e.id, `Ended the elevation of ${e.requestedByName}: ${e.actionLabel}`);
    return HttpResponse.json(e, { headers: etag(e.version) });
  }),

  http.get(`${API}/privileged/approvals`, ({ request }) => {
    const denied = gate(request, "platform.privileged.view");
    if (denied) return denied;
    const status = new URL(request.url).searchParams.get("status") ?? "";
    return HttpResponse.json({ items: state.approvals.filter((a) => !status || a.status === status) });
  }),
  http.post(`${API}/privileged/approvals`, async ({ request }) => {
    const denied = gate(request, "platform.privileged.request");
    if (denied) return denied;
    const b = (await request.json()) as { actionCode?: string; subjectId?: string; reason?: string };
    const a = state.actions.find((x) => x.code === b.actionCode);
    if (!a) return problem(400, "PRIVILEGED_ACTION_NOT_FOUND", "Choose an action from the list.");
    if (!a.twoPerson) return problem(400, "PRIVILEGED_ACTION_NO_SECOND_PERSON", "This action does not need a second person.");
    const reason = clean(b.reason, 10, 300);
    if (!reason) return problem(400, "PRIVILEGED_REASON_INVALID", "Give a reason of 10 to 300 characters.");
    const names: Record<string, string> = { "0192f3a4-1000-7000-8000-000000000001": "Sample Medicals", "0192f3a4-1000-7000-8000-000000000002": "Demo Pharmacy" };
    const label = names[b.subjectId ?? ""];
    if (!label) return problem(404, "PLATFORM_TENANT_NOT_FOUND", "This business doesn't exist.");
    if (state.approvals.some((x) => x.requestedBy === STAFF.id && x.actionCode === a.code && x.subjectId === b.subjectId && x.status === "PENDING")) return problem(409, "PRIVILEGED_REQUEST_PENDING", "You already asked for this one.");
    const p: Approval = { id: id(), requestedBy: STAFF.id, requestedByName: STAFF.fullName, actionCode: a.code, actionLabel: a.label, subjectId: b.subjectId!, subjectLabel: label, reason, status: "PENDING", requestedAt: now(), version: 1 };
    state.approvals.unshift(p);
    logPlatformChange("APPROVAL_REQUEST", p.id, `Asked a second person to approve: ${a.label} (${label})`);
    return HttpResponse.json(p, { status: 201, headers: etag(1) });
  }),
  http.post(`${API}/privileged/approvals/:id/decision`, async ({ request, params }) => {
    const denied = gate(request, "platform.privileged.approve");
    if (denied) return denied;
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    const p = state.approvals.find((x) => x.id === params.id);
    if (!p) return problem(404, "PRIVILEGED_REQUEST_NOT_FOUND", "That request doesn't exist.");
    if (p.requestedBy === STAFF.id) return problem(403, "PRIVILEGED_SELF_APPROVAL", "Someone else must decide your request.");
    if (p.status !== "PENDING") return problem(409, "PRIVILEGED_REQUEST_CLOSED", `This request is already ${p.status.toLowerCase()}.`);
    if (p.version !== v) return stale();
    const b = (await request.json()) as { approve: boolean; note?: string };
    const note = b.note?.trim() || undefined;
    if (!b.approve && !note) return problem(400, "PRIVILEGED_NOTE_REQUIRED", "Say why you are refusing.");
    Object.assign(p, { status: b.approve ? "APPROVED" : "DENIED", decidedBy: STAFF.id, decidedByName: STAFF.fullName, decidedAt: now(), decisionNote: note, validUntil: b.approve ? plusMin(setting("approval_valid_minutes")) : undefined, version: p.version + 1 });
    logPlatformChange(b.approve ? "APPROVAL_APPROVE" : "APPROVAL_DENY", p.id, `${b.approve ? "Approved" : "Refused"} for ${p.requestedByName}: ${p.actionLabel} (${p.subjectLabel})`);
    return HttpResponse.json(p, { headers: etag(p.version) });
  }),
  http.post(`${API}/privileged/approvals/:id/cancel`, ({ request, params }) => {
    const denied = gate(request, "platform.privileged.request");
    if (denied) return denied;
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    const p = state.approvals.find((x) => x.id === params.id);
    if (!p) return problem(404, "PRIVILEGED_REQUEST_NOT_FOUND", "That request doesn't exist.");
    if (p.requestedBy !== STAFF.id) return problem(403, "COMMON_PERMISSION_DENIED", "You can cancel only your own request.");
    if (p.status !== "PENDING" && p.status !== "APPROVED") return problem(409, "PRIVILEGED_REQUEST_CLOSED", "This request is already closed.");
    if (p.version !== v) return stale();
    Object.assign(p, { status: "CANCELLED", version: p.version + 1 });
    return HttpResponse.json(p, { headers: etag(p.version) });
  }),

  http.get(`${API}/privileged/keys`, ({ request }) => {
    const denied = gate(request, "platform.privileged.view");
    if (denied) return denied;
    return HttpResponse.json({ items: state.keys.map(({ credentialId: _c, ...k }) => k) });
  }),
  http.post(`${API}/privileged/break-glass/accounts`, async ({ request }) => {
    const denied = gate(request, "platform.privileged.manage");
    if (denied) return denied;
    const b = (await request.json()) as { email?: string; fullName?: string; password?: string };
    const email = String(b.email ?? "").trim().toLowerCase();
    if (!/^[^@\s]+@[^@\s]+\.[^@\s]{2,}$/.test(email)) return problem(400, "PRIVILEGED_EMAIL_INVALID", "Enter a valid email address.");
    if (String(b.password ?? "").length < 20) return problem(400, "PRIVILEGED_PASSWORD_INVALID", "Use a password of 20 to 200 characters. Keep it sealed, offline.");
    if (email === STAFF.email || state.accounts.some((a) => a.email === email)) return problem(409, "PRIVILEGED_EMAIL_TAKEN", "A staff account with this email already exists.");
    const acc = { id: id(), email, fullName: String(b.fullName ?? "").trim(), active: true, breakGlass: true, keys: 0 };
    state.accounts.push(acc);
    logPlatformChange("BREAK_GLASS_ACCOUNT_ADD", acc.id, `Created the break-glass account ${acc.fullName}`);
    return HttpResponse.json(acc, { status: 201 });
  }),
  http.put(`${API}/privileged/break-glass/accounts/:id`, async ({ request, params }) => {
    const denied = gate(request, "platform.privileged.manage");
    if (denied) return denied;
    const acc = state.accounts.find((a) => a.id === params.id);
    if (!acc) return problem(404, "PRIVILEGED_ACCOUNT_NOT_FOUND", "That break-glass account doesn't exist.");
    acc.active = ((await request.json()) as { active: boolean }).active;
    logPlatformChange("BREAK_GLASS_ACCOUNT", acc.id, `${acc.active ? "Switched on" : "Switched off"} the break-glass account ${acc.fullName}`);
    return HttpResponse.json(acc);
  }),
  http.get(`${API}/privileged/break-glass/events`, ({ request }) => {
    const denied = gate(request, "platform.privileged.view");
    if (denied) return denied;
    return HttpResponse.json({ items: [...state.events].sort((a, b) => Number(!!a.reviewedBy) - Number(!!b.reviewedBy) || b.at.localeCompare(a.at)) });
  }),
  http.post(`${API}/privileged/break-glass/events/:id/review`, async ({ request, params }) => {
    const denied = gate(request, "platform.privileged.approve");
    if (denied) return denied;
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    const e = state.events.find((x) => x.id === params.id);
    if (!e) return problem(404, "PRIVILEGED_EVENT_NOT_FOUND", "That break-glass use doesn't exist.");
    if (e.reviewedBy) return problem(409, "PRIVILEGED_ALREADY_REVIEWED", "This use was already reviewed.");
    if (e.version !== v) return stale();
    const note = clean(((await request.json()) as { note?: string }).note, 10, 300);
    if (!note) return problem(400, "PRIVILEGED_NOTE_INVALID", "Write what you checked, 10 to 300 characters.");
    Object.assign(e, { reviewedBy: STAFF.id, reviewedByName: STAFF.fullName, reviewedAt: now(), reviewNote: note, version: e.version + 1 });
    logPlatformChange("BREAK_GLASS_REVIEW", e.id, `Reviewed the break-glass use by ${e.staffName}`);
    return HttpResponse.json(e, { headers: etag(e.version) });
  }),
];
