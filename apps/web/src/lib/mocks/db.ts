/**
 * Mock backend state for MSW, kept in sessionStorage so a reload resumes where you were (like the real API).
 * Only fake data: never put real customer or patient details here (AGENTS.md §9).
 */
type Licence = { number: string; validTo?: string };

export type MockTemplateImportJob = {
  jobId: string;
  tenantId: string;
  templateCode: string;
  fileName: string;
  totalRows: number;
  validRows: number;
  failedRows: number;
  createdAt: string;
  errors: { rowNumber: number; columnKey: string; columnLabel: string; value: string; code: string; message: string }[];
};

export type MockTenant = {
  id: string;
  name: string;
  stateCode: string;
  business?: Record<string, string>;
  company?: Record<string, string | undefined>;
  licences: Record<string, Licence>;
  pharmacist?: { pharmacistName: string; pharmacistRegNo: string; pharmacistCouncilState: string };
  branches: { id: string; headOffice: boolean; details: Record<string, string | undefined> }[];
  books?: { financialYearStart: string; financialYearEnd: string; booksStartDate: string; label: string };
  settings: Record<string, string>;
  progress: Record<string, "DONE" | "SKIPPED">;
  invitations?: MockInvitation[];
  devices?: MockDevice[];
  practice?: MockPracticeSession[];
  /** Set-up help (AUT-14): the call request, the support access grants and the sign-up partner code. */
  help?: MockHelp;
  printerProfiles?: MockPrinterProfile[];
  counters?: MockCounter[];
  /** The tenant's own roles (PLT-07). */
  customRoles?: { code: string; label: string; description?: string; version: number; archived?: boolean }[];
  /** role_override: the tenant's own permission list per role, with its version. */
  rolePermissions?: Record<string, { codes: string[]; version: number }>;
  live: boolean;
  goLiveDate?: string;
};

/** Set-up help state (AUT-14). `seeded` remembers which `meno.mock.help` switches were already applied. */
export type MockHelpCall = { id: string; status: "REQUESTED" | "SCHEDULED" | "CANCELLED"; helperName?: string; scheduledAt?: string; preferredDate: string; window: string; phone: string; language?: string; note?: string; requestedAt: string; version: number };
export type MockHelpGrant = {
  id: string; scope: "VIEW" | "ASSIST"; grantedToKind: "SUPPORT" | "PARTNER"; partnerCode?: string; status: "ACTIVE" | "REVOKED"; durationHours: number; note?: string;
  grantedAt: string; grantedByName: string; expiresAt: string; revokedAt?: string; revokedByName?: string; version: number;
};
export type MockHelpEvent = { id: string; grantId: string; occurredAt: string; actorName: string; action: string; entityType?: string; entityId?: string; summary: string };
export type MockHelp = { call: MockHelpCall[]; grants: MockHelpGrant[]; events: MockHelpEvent[]; partnerCode?: string; seeded: string[] };

/** One practice session (AUT-12); `done` = completed tour step codes with when. Only the lifecycle is mocked, as in the API. */
export type MockPracticeSession = { id: string; startedAt: string; startedByName: string; endedAt?: string; done: Record<string, string> };

export type MockDevice = { id: string; branchId: string; name: string; active: boolean; counterId?: string; lastSyncAt?: string; registeredAt: string; version: number };
export type MockPrinterProfile = { id: string; branchId: string; name: string; paperSize: string; copies: number; autoCut: boolean; active: boolean; createdAt: string; version: number };
export type MockCounter = { id: string; branchId: string; name: string; printerProfileId?: string; hasCashDrawer: boolean; visibleLineColumns?: string[]; active: boolean; createdAt: string; version: number };

export type MockInvitation = {
  id: string;
  fullName: string;
  email?: string;
  mobile?: string;
  roleCode: string;
  branchIds: string[];
  status: "PENDING" | "ACCEPTED" | "REVOKED";
  sentAt: string;
  expiresAt: string;
  sendCount: number;
};

export type MockUser = {
  id: string;
  tenantId: string;
  email: string;
  password: string;
  fullName: string;
  mobile: string;
  roles: string[];
  /** user_branch; absent for every-branch roles (owner). */
  branchIds?: string[];
  disabled?: boolean;
  version?: number;
  createdAt?: string;
  emailVerified: boolean;
  mobileVerified: boolean;
};

type State = {
  users: MockUser[];
  tenants: Record<string, MockTenant>;
  /** Stands in for the HttpOnly meno_refresh cookie. */
  sessionUserId: string | null;
  idempotency: Record<string, string>;
  usedInvites: string[];
  importJobs: MockTemplateImportJob[];
};

const KEY = "meno.mock-db.v1";

function empty(): State {
  return { users: [], tenants: {}, sessionUserId: null, idempotency: {}, usedInvites: [], importJobs: [] };
}

function load(): State {
  try {
    const raw = sessionStorage.getItem(KEY);
    return raw ? (JSON.parse(raw) as State) : empty();
  } catch {
    return empty();
  }
}

let state: State | null = null;

export const db = {
  get(): State {
    state ??= load();
    return state;
  },
  save() {
    try {
      sessionStorage.setItem(KEY, JSON.stringify(db.get()));
    } catch {
      /* storage full or blocked: the mock keeps working in memory */
    }
  },
  reset() {
    state = empty();
    db.save();
  },
};

/** Persist small mock API records across a full page reload, as the browser session would persist API data. */
export const mockStorage = {
  get<T>(key: string, fallback: T): T {
    try {
      const raw = sessionStorage.getItem(`meno.mock-state.${key}`);
      return raw === null ? fallback : (JSON.parse(raw) as T);
    } catch {
      return fallback;
    }
  },
  set<T>(key: string, value: T) {
    try {
      sessionStorage.setItem(`meno.mock-state.${key}`, JSON.stringify(value));
    } catch {
      // Storage can be disabled or full; in-memory handlers still work for the current page.
    }
  },
};

/** A mock list or map that handlers change in place, kept across a full page reload: read once, written back when the page goes away. */
export function kept<T extends object>(key: string, initial: T): T {
  const value = mockStorage.get(key, initial);
  if (typeof window !== "undefined") window.addEventListener("pagehide", () => mockStorage.set(key, value));
  return value;
}

export const newId = () => crypto.randomUUID();
