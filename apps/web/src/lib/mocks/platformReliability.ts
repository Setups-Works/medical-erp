/**
 * MSW handlers for /platform/reliability (PLT-41, PLT-43, SEC-15): recovery settings, the newest backups and their copies, restore drills and performance budgets. Local dev and e2e only; same paths and rules as
 * marunthagam-api's ReliabilityService, in memory (a reload starts again).
 */
import { http, HttpResponse } from "msw";
import { STAFF, problem, staffToken } from "./platform";
import { logPlatformChange } from "./platformReleases";

const API = "*/api/v1/platform/reliability";
const gate = (request: Request, permission: string) => {
  if (!staffToken(request)) return new HttpResponse(null, { status: 401 });
  if (!STAFF.permissions.includes(permission)) return problem(403, "COMMON_PERMISSION_DENIED", "You don't have permission to do this.");
  return null;
};
const day = 86_400_000;
const iso = (offset: number) => new Date(Date.now() + offset).toISOString();

type Copy = { id: string; region: string; encrypted: boolean; keyRef?: string; immutableUntil?: string; deletionProtected: boolean; separateCredentials: boolean };
type Drill = { id: string; startedAt: string; finishedAt: string; durationSeconds: number; passed: boolean; rtoTargetMinutes: number; withinRto: boolean; note?: string; by: string };

const tiers = [{ code: "PILOT", label: "Pilot", availabilityPct: 99, rpoMinutes: 15, rtoMinutes: 240 }, { code: "STANDARD", label: "Standard", availabilityPct: 99.5, rpoMinutes: 15, rtoMinutes: 120 }, { code: "ENTERPRISE", label: "Enterprise", availabilityPct: 99.9, rpoMinutes: 5, rtoMinutes: 60 }];
const state = {
  settings: [
    { code: "active_tier", label: "The tier this service is run at", textValue: "PILOT", unit: "tier", version: 1 },
    { code: "drill_interval_days", label: "A timed restore drill is due every", intValue: 31, unit: "days", version: 1 },
    { code: "pitr_enabled", label: "Point-in-time recovery is switched on at the database", intValue: 0, unit: "on/off", version: 1 },
    { code: "primary_region", label: "Region of the database", textValue: "centralindia", unit: "region", version: 1 },
  ] as { code: string; label: string; intValue?: number; textValue?: string; unit: string; version: number }[],
  backups: [{ id: "bk-1", status: "SUCCEEDED", finishedAt: iso(-3_600_000), sizeBytes: 52_428_800, uploaded: true, copies: [] as Copy[] }],
  drills: [] as Drill[],
  measurements: {} as Record<string, number>,
};
const budgets = [{ code: "ITEM_SEARCH", label: "Item search (name, salt or barcode)", percentile: 95, thresholdMs: 150, measuredOn: "API, 50k items per business" }, { code: "PAGE_LOAD", label: "Page first load", thresholdMs: 2000, measuredOn: "4 GB PC, 10 Mbps" }];

function overview() {
  const active = state.settings.find((s) => s.code === "active_tier")?.textValue ?? "PILOT";
  const tier = tiers.find((t) => t.code === active) ?? tiers[0]!;
  const copy = state.backups[0]?.copies[0];
  const last = state.drills[0];
  const checks = [
    { code: "PITR", label: "Point-in-time recovery", status: "WARN", detail: "Point-in-time recovery is not switched on at the database." },
    { code: "COPY", label: "Second-region copy", status: copy ? "OK" : "FAIL", detail: copy ? `Copied to ${copy.region}.` : "The newest backup has no copy outside centralindia." },
    { code: "IMMUTABLE", label: "Copy is locked (immutable)", status: copy?.immutableUntil ? "OK" : "FAIL", detail: copy?.immutableUntil ? "Locked." : "There is no locked second-region copy." },
    { code: "DRILL", label: "Restore drill", status: !last ? "WARN" : last.withinRto && last.passed ? "OK" : "FAIL", detail: !last ? "No restore drill has been recorded." : `Last drill took ${Math.round(last.durationSeconds / 60)} minutes.` },
  ];
  return {
    tier: { ...tier, active: true }, tiers: tiers.map((t) => ({ ...t, active: t.code === tier.code })), checks,
    pitr: { enabled: false, retentionDays: 7 }, settings: state.settings, backups: state.backups, drills: state.drills,
    budgets: budgets.map((b) => { const v = state.measurements[b.code]; return { ...b, latest: v === undefined ? undefined : { valueMs: v, source: "CI", measuredAt: iso(0) }, passed: v !== undefined && v <= b.thresholdMs, stale: false, trend: [] }; }),
    canManage: STAFF.permissions.includes("platform.reliability.manage"),
  };
}

export const platformReliabilityHandlers = [
  http.get(API, ({ request }) => gate(request, "platform.reliability.view") ?? HttpResponse.json(overview())),
  http.put(`${API}/settings/:code`, async ({ request, params }) => {
    const denied = gate(request, "platform.reliability.manage");
    if (denied) return denied;
    const s = state.settings.find((x) => x.code === params.code);
    if (!s) return problem(404, "RELIABILITY_SETTING_NOT_FOUND", "That setting doesn't exist.");
    const b = (await request.json()) as { intValue?: number; textValue?: string };
    if (s.unit === "tier" && !tiers.some((t) => t.code === b.textValue)) return problem(400, "RELIABILITY_INVALID", "Choose one of the tiers.", { field: "textValue" });
    if (s.unit === "region" && b.textValue && !/^[a-z0-9-]{2,40}$/.test(b.textValue)) return problem(400, "RELIABILITY_INVALID", "Use 2 to 40 lower-case letters, digits or dashes, as the provider names the region.", { field: "textValue" });
    if (b.intValue !== undefined) s.intValue = b.intValue;
    if (b.textValue !== undefined) s.textValue = b.textValue;
    s.version += 1;
    logPlatformChange("RELIABILITY_SETTING", s.code, s.label);
    return HttpResponse.json(state.settings);
  }),
  http.post(`${API}/copies`, async ({ request }) => {
    const denied = gate(request, "platform.reliability.manage");
    if (denied) return denied;
    const b = (await request.json()) as Copy & { backupRunId: string };
    if (b.encrypted && !b.keyRef) return problem(400, "RELIABILITY_INVALID", "Name the key the copy is encrypted with (the name, never the key).", { field: "keyRef" });
    const run = state.backups.find((x) => x.id === b.backupRunId);
    if (!run) return problem(400, "RELIABILITY_INVALID", "Choose one of the recorded backups.", { field: "backupRunId" });
    run.copies = [...run.copies.filter((c) => c.region !== b.region), { id: b.id, region: b.region, encrypted: b.encrypted, keyRef: b.keyRef, immutableUntil: b.immutableUntil, deletionProtected: b.deletionProtected, separateCredentials: b.separateCredentials }];
    logPlatformChange("BACKUP_COPY", run.id, `Recorded a backup copy in ${b.region}`);
    return HttpResponse.json(run.copies[run.copies.length - 1], { status: 201 });
  }),
  http.post(`${API}/drills`, async ({ request }) => {
    const denied = gate(request, "platform.reliability.manage");
    if (denied) return denied;
    const b = (await request.json()) as { id: string; startedAt: string; finishedAt: string; passed: boolean; note?: string };
    if (new Date(b.finishedAt) < new Date(b.startedAt)) return problem(400, "RELIABILITY_INVALID", "The drill can't finish before it started.", { field: "finishedAt" });
    const rto = tiers.find((t) => t.code === state.settings.find((s) => s.code === "active_tier")?.textValue)?.rtoMinutes ?? 240;
    const seconds = Math.round((new Date(b.finishedAt).getTime() - new Date(b.startedAt).getTime()) / 1000);
    const row: Drill = { id: b.id, startedAt: b.startedAt, finishedAt: b.finishedAt, durationSeconds: seconds, passed: b.passed, rtoTargetMinutes: rto, withinRto: seconds <= rto * 60, note: b.note, by: STAFF.fullName };
    state.drills.unshift(row);
    logPlatformChange("RESTORE_DRILL", b.id, "Recorded a restore drill");
    return HttpResponse.json(row, { status: 201 });
  }),
  http.put(`${API}/pitr`, async ({ request }) => {
    const denied = gate(request, "platform.reliability.manage");
    if (denied) return denied;
    return HttpResponse.json({ enabled: false, retentionDays: 7 });
  }),
  http.post(`${API}/measurements`, async ({ request }) => {
    const denied = gate(request, "platform.reliability.manage");
    if (denied) return denied;
    const b = (await request.json()) as { items: { code: string; valueMs: number }[] };
    b.items.forEach((i) => { state.measurements[i.code] = i.valueMs; });
    return HttpResponse.json({ saved: b.items.length }, { status: 201 });
  }),
];
