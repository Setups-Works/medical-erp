/**
 * MSW handlers for /platform/releases (PLT-39): feature flags, per-business settings, release channels, the staged
 * desktop rollout and the change log. Local dev and e2e only; same paths, codes and rules as marunthagam-api's
 * ReleaseAdminService. Kept in memory: a reload starts again (staff sessions are memory only too).
 */
import { http, HttpResponse } from "msw";
import { STAFF, problem, staffToken } from "./platform";

const API = "*/api/v1/platform/releases";
const FLAG_CODE = /^[a-z][a-z0-9_.-]{2,59}$/;
const APP_VERSION = /^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$/;
const STAGES = [5, 25, 100];
const CHANNELS = [
  { code: "STABLE", label: "Stable" },
  { code: "EARLY_ACCESS", label: "Early access" },
];

type Flag = { code: string; name: string; description: string; enabled: boolean; earlyAccessEnabled: boolean; version: number; updatedAt: string };
type Tenant = { id: string; name: string; code: string; channel: string };
type Release = { id: string; appVersion: string; channel: string; notes: string; status: string; rolloutPercent: number; haltReason?: string; createdAt: string; updatedAt: string; version: number };

const state = {
  flags: [] as Flag[],
  overrides: [] as { flagCode: string; tenantId: string; enabled: boolean; setAt: string }[],
  tenants: [
    { id: "0192f3a4-1000-7000-8000-000000000001", name: "Sample Medicals", code: "sample-medicals", channel: "STABLE" },
    { id: "0192f3a4-1000-7000-8000-000000000002", name: "Demo Pharmacy", code: "demo-pharmacy", channel: "STABLE" },
  ] as Tenant[],
  releases: [] as Release[],
  changes: [] as { id: string; at: string; staffName: string; action: string; subject: string; summary: string }[],
};

const gate = (request: Request, permission: string) => {
  if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
  if (!STAFF.permissions.includes(permission)) return problem(403, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
  return null;
};
/** Every staff write lands in the one change log (platform_change); other staff pages log through this. */
export const logPlatformChange = (action: string, subject: string, summary: string) => log(action, subject, summary);
const log = (action: string, subject: string, summary: string) => state.changes.unshift({ id: crypto.randomUUID(), at: new Date().toISOString(), staffName: STAFF.fullName, action, subject, summary });
const flagView = (f: Flag) => ({ ...f, overrides: state.overrides.filter((o) => o.flagCode === f.code).length });
const etag = (v: number) => ({ ETag: `"${v}"` });
const ifMatch = (request: Request) => {
  const h = request.headers.get("If-Match");
  return h ? Number(h.replace(/[^0-9]/g, "")) : null;
};
const missingIfMatch = () => problem(428, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
const stale = () => problem(409, "COMMON_VERSION_CONFLICT", "Someone changed this just now. Reload and try again.");
const describe = (e: boolean, ea: boolean) => ` (everyone ${e ? "on" : "off"}, early access ${ea ? "on" : "off"})`;

export const platformReleaseHandlers = [
  http.get(`${API}/options`, ({ request }) => gate(request, "platform.release.view") ?? HttpResponse.json({ channels: CHANNELS, stages: STAGES })),
  http.get(`${API}/flags`, ({ request }) => gate(request, "platform.release.view") ?? HttpResponse.json({ items: [...state.flags].sort((a, b) => a.code.localeCompare(b.code)).map(flagView) })),
  http.post(`${API}/flags`, async ({ request }) => {
    const denied = gate(request, "platform.release.manage");
    if (denied) return denied;
    const b = (await request.json()) as { code: string; name: string; description?: string; enabled: boolean; earlyAccessEnabled: boolean };
    if (!FLAG_CODE.test(b.code ?? "")) return problem(400, "PLATFORM_FLAG_CODE_INVALID", "Use 3 to 60 lower-case letters, digits, dots, dashes or underscores, starting with a letter.");
    if (state.flags.some((f) => f.code === b.code)) return problem(409, "PLATFORM_FLAG_EXISTS", "A flag with this code already exists.");
    const f: Flag = { code: b.code, name: b.name.trim(), description: (b.description ?? "").trim(), enabled: b.enabled, earlyAccessEnabled: b.earlyAccessEnabled, version: 1, updatedAt: new Date().toISOString() };
    state.flags.push(f);
    log("FLAG_CREATE", f.code, `Created flag ${f.code}${describe(f.enabled, f.earlyAccessEnabled)}`);
    return HttpResponse.json(flagView(f), { status: 201, headers: etag(1) });
  }),
  http.put(`${API}/flags/:code`, async ({ request, params }) => {
    const denied = gate(request, "platform.release.manage");
    if (denied) return denied;
    const f = state.flags.find((x) => x.code === params.code);
    if (!f) return problem(404, "PLATFORM_FLAG_NOT_FOUND", "We couldn't find that flag.");
    const v = ifMatch(request);
    if (v === null) return missingIfMatch();
    if (v !== f.version) return stale();
    const b = (await request.json()) as { name: string; description?: string; enabled: boolean; earlyAccessEnabled: boolean };
    Object.assign(f, { name: b.name.trim(), description: (b.description ?? "").trim(), enabled: b.enabled, earlyAccessEnabled: b.earlyAccessEnabled, version: f.version + 1, updatedAt: new Date().toISOString() });
    log("FLAG_UPDATE", f.code, `Changed flag ${f.code}${describe(f.enabled, f.earlyAccessEnabled)}`);
    return HttpResponse.json(flagView(f), { headers: etag(f.version) });
  }),
  http.get(`${API}/flags/:code/tenants`, ({ request, params }) => {
    const denied = gate(request, "platform.release.view");
    if (denied) return denied;
    if (!state.flags.some((x) => x.code === params.code)) return problem(404, "PLATFORM_FLAG_NOT_FOUND", "We couldn't find that flag.");
    const items = state.overrides
      .filter((o) => o.flagCode === params.code)
      .map((o) => {
        const t = state.tenants.find((x) => x.id === o.tenantId)!;
        return { tenantId: o.tenantId, tenantName: t.name, tenantCode: t.code, enabled: o.enabled, setAt: o.setAt };
      });
    return HttpResponse.json({ items });
  }),
  http.put(`${API}/flags/:code/tenants/:tenantId`, async ({ request, params }) => {
    const denied = gate(request, "platform.release.manage");
    if (denied) return denied;
    if (!state.flags.some((x) => x.code === params.code)) return problem(404, "PLATFORM_FLAG_NOT_FOUND", "We couldn't find that flag.");
    const t = state.tenants.find((x) => x.id === params.tenantId);
    if (!t) return problem(404, "PLATFORM_TENANT_NOT_FOUND", "We couldn't find that business.");
    const { enabled } = (await request.json()) as { enabled: boolean };
    state.overrides = state.overrides.filter((o) => !(o.flagCode === params.code && o.tenantId === t.id));
    state.overrides.push({ flagCode: String(params.code), tenantId: t.id, enabled, setAt: new Date().toISOString() });
    log("FLAG_OVERRIDE", String(params.code), `Turned ${params.code} ${enabled ? "on" : "off"} for ${t.name}`);
    return new HttpResponse(null, { status: 204 });
  }),
  http.delete(`${API}/flags/:code/tenants/:tenantId`, ({ request, params }) => {
    const denied = gate(request, "platform.release.manage");
    if (denied) return denied;
    if (!state.flags.some((x) => x.code === params.code)) return problem(404, "PLATFORM_FLAG_NOT_FOUND", "We couldn't find that flag.");
    const t = state.tenants.find((x) => x.id === params.tenantId);
    if (!t) return problem(404, "PLATFORM_TENANT_NOT_FOUND", "We couldn't find that business.");
    const before = state.overrides.length;
    state.overrides = state.overrides.filter((o) => !(o.flagCode === params.code && o.tenantId === t.id));
    if (state.overrides.length === before) return problem(404, "PLATFORM_OVERRIDE_NOT_FOUND", "This business has no override for the flag.");
    log("FLAG_OVERRIDE_CLEAR", String(params.code), `Removed the ${params.code} override for ${t.name}`);
    return new HttpResponse(null, { status: 204 });
  }),
  http.get(`${API}/tenants`, ({ request }) => {
    const denied = gate(request, "platform.release.view");
    if (denied) return denied;
    const q = (new URL(request.url).searchParams.get("q") ?? "").trim().toLowerCase();
    return HttpResponse.json({ items: state.tenants.filter((t) => !q || t.name.toLowerCase().includes(q) || t.code.toLowerCase().includes(q)) });
  }),
  http.put(`${API}/tenants/:tenantId/channel`, async ({ request, params }) => {
    const denied = gate(request, "platform.release.manage");
    if (denied) return denied;
    const t = state.tenants.find((x) => x.id === params.tenantId);
    if (!t) return problem(404, "PLATFORM_TENANT_NOT_FOUND", "We couldn't find that business.");
    const { channel } = (await request.json()) as { channel: string };
    if (!CHANNELS.some((c) => c.code === channel)) return problem(400, "PLATFORM_CHANNEL_UNKNOWN", "Choose a release channel.");
    t.channel = channel;
    log("CHANNEL", t.name, `Moved ${t.name} to ${channel}`);
    return HttpResponse.json(t);
  }),
  http.get(`${API}/desktop-releases`, ({ request }) => gate(request, "platform.release.view") ?? HttpResponse.json({ items: state.releases })),
  http.post(`${API}/desktop-releases`, async ({ request }) => {
    const denied = gate(request, "platform.release.manage");
    if (denied) return denied;
    const b = (await request.json()) as { appVersion: string; channel: string; notes?: string };
    if (!APP_VERSION.test(b.appVersion ?? "")) return problem(400, "PLATFORM_RELEASE_VERSION_INVALID", "Use a version like 1.4.0 or 1.4.0-beta.1.");
    if (!CHANNELS.some((c) => c.code === b.channel)) return problem(400, "PLATFORM_CHANNEL_UNKNOWN", "Choose a release channel.");
    if (state.releases.some((r) => r.appVersion === b.appVersion && r.channel === b.channel)) return problem(409, "PLATFORM_RELEASE_EXISTS", "This version is already listed on that channel.");
    const now = new Date().toISOString();
    const r: Release = { id: crypto.randomUUID(), appVersion: b.appVersion, channel: b.channel, notes: (b.notes ?? "").trim(), status: "DRAFT", rolloutPercent: 0, createdAt: now, updatedAt: now, version: 1 };
    state.releases.unshift(r);
    log("RELEASE_CREATE", r.appVersion, `Listed desktop ${r.appVersion} on ${r.channel}`);
    return HttpResponse.json(r, { status: 201, headers: etag(1) });
  }),
  ...(["advance", "halt", "resume"] as const).map((verb) =>
    http.post(`${API}/desktop-releases/:id/${verb}`, async ({ request, params }) => {
      const denied = gate(request, "platform.release.manage");
      if (denied) return denied;
      const r = state.releases.find((x) => x.id === params.id);
      if (!r) return problem(404, "PLATFORM_RELEASE_NOT_FOUND", "We couldn't find that release.");
      const v = ifMatch(request);
      if (v === null) return missingIfMatch();
      let summary: string;
      if (verb === "advance") {
        if (r.status !== "DRAFT" && r.status !== "ROLLING_OUT") return problem(409, "PLATFORM_RELEASE_NOT_ADVANCEABLE", r.status === "HALTED" ? "Resume the release before moving it on." : "This release is already at everyone.");
        if (v !== r.version) return stale();
        const next = STAGES.find((p) => p > r.rolloutPercent)!;
        Object.assign(r, { rolloutPercent: next, status: next === STAGES[STAGES.length - 1] ? "COMPLETE" : "ROLLING_OUT" });
        summary = `Moved desktop ${r.appVersion} to ${next} %`;
      } else if (verb === "halt") {
        const { reason } = (await request.json()) as { reason: string };
        if (r.status !== "ROLLING_OUT") return problem(409, "PLATFORM_RELEASE_NOT_HALTABLE", "Only a release that is rolling out can be halted.");
        if (v !== r.version) return stale();
        Object.assign(r, { status: "HALTED", haltReason: reason.trim() });
        summary = `Halted desktop ${r.appVersion} at ${r.rolloutPercent} %: ${reason.trim()}`;
      } else {
        if (r.status !== "HALTED") return problem(409, "PLATFORM_RELEASE_NOT_HALTED", "This release isn't halted.");
        if (v !== r.version) return stale();
        Object.assign(r, { status: "ROLLING_OUT", haltReason: undefined });
        summary = `Resumed desktop ${r.appVersion} at ${r.rolloutPercent} %`;
      }
      r.version += 1;
      r.updatedAt = new Date().toISOString();
      log(`RELEASE_${verb.toUpperCase()}`, r.appVersion, summary);
      return HttpResponse.json(r, { headers: etag(r.version) });
    }),
  ),
  http.get(`${API}/changes`, ({ request }) => gate(request, "platform.release.view") ?? HttpResponse.json({ items: state.changes.slice(0, 50) })),
];
