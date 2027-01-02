import useSWR from "swr";
import { api, fetcher } from "@/lib/client";
import type { QaDetail, QaResult, QaRow, QaState, QaStatus } from "@/lib/qa";
import type { Tint } from "@/lib/types";

/** What a check shows: its last result, or "again" when its bug card is Done and someone should test it once more. */
export type CheckState = QaStatus | "again" | "none";
export const STATE: Record<CheckState, { label: string; tint: Tint }> = {
  ok: { label: "OK", tint: "green" },
  bug: { label: "Bug", tint: "red" },
  blocked: { label: "Blocked", tint: "amber" },
  skipped: { label: "Skipped", tint: "slate" },
  again: { label: "Fixed, test again", tint: "violet" },
  none: { label: "Not tested", tint: "slate" },
};
export const stateOf = (r?: QaResult): CheckState => (!r ? "none" : r.status === "bug" && r.task?.column === "done" ? "again" : r.status);

export type Counts = Record<CheckState, number> & { total: number; tested: number };
export function count(rows: QaRow[], states: Map<string, QaState>): Counts {
  const c: Counts = { ok: 0, bug: 0, blocked: 0, skipped: 0, again: 0, none: 0, total: 0, tested: 0 };
  for (const r of rows) {
    c.total += r.cases.length;
    for (const x of states.get(r.key)?.results ?? []) c[stateOf(x)]++;
  }
  c.tested = c.ok + c.bug + c.blocked + c.skipped + c.again;
  c.none = c.total - c.tested;
  return c;
}

export const useCatalogue = () => useSWR<QaRow[]>("/api/test-catalogue", fetcher, { revalidateOnFocus: false, revalidateIfStale: false });
export const useQaStates = () => useSWR<QaState[]>("/api/qa", fetcher, { refreshInterval: 60_000 });
export const useQaTarget = (key: string) => useSWR<QaDetail>(`/api/qa/target?key=${encodeURIComponent(key)}`, fetcher, { revalidateOnFocus: false });
export const postQa = (json: unknown) => api<{ task?: { id: string; boardId: string } | null }>("/api/qa", { method: "POST", json });

export type QaAccounts = { api: string } & Partial<Record<"A" | "B", { email: string; password: string; business: string }>>;
export const useQaAccounts = () => useSWR<QaAccounts>("/api/qa/account", fetcher, { revalidateOnFocus: false });

/** Where this tester's copy of Marunthagam runs. Kept in the browser: each person may test a different one. */
export type Site = { web: string; api: string };
const SITE = "hub-qa-site";
export const DEFAULT_SITE: Site = { web: "", api: "https://meno-api-staging.azurewebsites.net" };
export function loadSite(): Site {
  try {
    return { ...DEFAULT_SITE, ...(JSON.parse(localStorage.getItem(SITE) ?? "{}") as Partial<Site>) };
  } catch {
    return DEFAULT_SITE;
  }
}
export function saveSite(s: Site) {
  try {
    localStorage.setItem(SITE, JSON.stringify(s));
  } catch {
    /* storage unavailable */
  }
}
