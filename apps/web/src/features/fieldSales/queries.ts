"use client";

import { useEffect, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isApiError, type FieldCustomerSheet, type FieldVisit } from "@marunthagam/api-client";
import { useOnline } from "@/hooks/useOnline";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { useSessionUser } from "@/lib/session";
import { dropVisit, keepVisit, readDay, saveDay, waitingVisits, type FieldPriceChange, type SavedDay, type WaitingVisit } from "./device";
import { isUnreachable } from "./utils";

// ---------------------------------------------------------------- field sales (MOB-02)

export const FIELD_PAGE_SIZE = 20;
/** Everything here also runs without a connection: TanStack would otherwise pause it. */
const ALWAYS = { networkMode: "always", retry: false } as const;
const DOWNLOADS_AT_ONCE = 4;
const SEND_AGAIN_MS = 15_000;

/** `saved`: from the phone, because the API couldn't be reached. */
type Read<T> = { data: T; saved: boolean };

async function liveOrSaved<T>(signedIn: string | undefined, live: () => Promise<T>, saved: (d: SavedDay) => T | undefined): Promise<Read<T>> {
  let error: unknown = new Error("offline");
  if (signedIn && navigator.onLine) {
    try {
      return { data: await live(), saved: false };
    } catch (e) {
      if (!isUnreachable(e)) throw e;
      error = e;
    }
  }
  const day = await readDay(signedIn).catch(() => null);
  const copy = day ? saved(day) : undefined;
  if (copy === undefined) throw error;
  return { data: copy, saved: true };
}

/**
 * The connection is part of the key, so coming back online reads everything again. The last answer stays on the screen meanwhile:
 * a connection that comes and goes must never close an order being typed.
 */
function useWho() {
  return { user: useSessionUser()?.id, online: useOnline() };
}

export function useFieldMe(enabled = true) {
  const { user, online } = useWho();
  return useQuery({ queryKey: keys.fieldSales.me(user, online), queryFn: () => liveOrSaved(user, () => api.get("/api/v1/field-sales/me"), (s) => s.me), enabled, placeholderData: keepPreviousData, ...ALWAYS });
}

export function useFieldDay(enabled = true) {
  const { user, online } = useWho();
  return useQuery({ queryKey: keys.fieldSales.day(user, online), queryFn: () => liveOrSaved(user, () => api.get("/api/v1/field-sales/day"), (s) => s.day), enabled, placeholderData: keepPreviousData, ...ALWAYS });
}

const loadSheet = (customerId: string, branchId?: string) => api.get("/api/v1/field-sales/customers/{customerId}", { params: { customerId }, query: { branchId } });

export function useFieldSheet(customerId: string, branchId: string | undefined, enabled: boolean) {
  const { user, online } = useWho();
  return useQuery({
    queryKey: keys.fieldSales.sheet(user, online, customerId, branchId),
    queryFn: () => liveOrSaved(user, () => loadSheet(customerId, branchId), (s) => s.sheets[customerId]),
    enabled,
    // Never another customer's credit or another branch's prices.
    placeholderData: (last, query) => (query?.queryKey[4] === customerId && query.queryKey[5] === branchId ? last : undefined),
    ...ALWAYS,
  });
}

export function useSavedDay() {
  const { user } = useWho();
  return useQuery({ queryKey: keys.fieldSales.saved(user), queryFn: () => readDay(user), ...ALWAYS });
}

export const useFieldItems = (customerId: string, branchId: string | undefined, q: string | undefined, enabled: boolean) =>
  useQuery({
    queryKey: keys.fieldSales.items(customerId, branchId, q ?? ""),
    queryFn: () => api.get("/api/v1/field-sales/customers/{customerId}/items", { params: { customerId }, query: { branchId, q: q ?? "" } }),
    enabled: enabled && Boolean(q),
    staleTime: 0,
    ...ALWAYS,
  });

export const useFieldQuote = (customerId: string, branchId: string | undefined, lines: { itemId: string; qty: string }[], enabled: boolean) =>
  useQuery({
    queryKey: keys.fieldSales.quote(customerId, branchId, lines),
    queryFn: () => api.post("/api/v1/field-sales/customers/{customerId}/quote", { params: { customerId }, body: { branchId, lines } }),
    enabled: enabled && lines.length > 0,
    placeholderData: lines.length ? keepPreviousData : undefined,
    staleTime: 0,
    ...ALWAYS,
  });

/** Puts the day on the phone: every customer's sheet, a few at a time. Nothing is replaced unless all of it arrived. */
export function useSaveDay() {
  const { user } = useWho();
  const qc = useQueryClient();
  const [progress, setProgress] = useState<{ done: number; of: number } | null>(null);
  const save = useMutation({
    ...ALWAYS,
    mutationFn: async (branchId: string | undefined) => {
      const [me, day, names] = await Promise.all([api.get("/api/v1/field-sales/me"), api.get("/api/v1/field-sales/day"), api.get("/api/v1/field-sales/item-names")]);
      const ids = (day.customers ?? []).map((c) => c.id ?? "");
      const sheets: Record<string, FieldCustomerSheet> = {};
      setProgress({ done: 0, of: ids.length });
      const queue = [...ids];
      await Promise.all(
        Array.from({ length: DOWNLOADS_AT_ONCE }, async () => {
          for (let id = queue.shift(); id; id = queue.shift()) {
            sheets[id] = await loadSheet(id, branchId);
            setProgress({ done: Object.keys(sheets).length, of: ids.length });
          }
        }),
      );
      await saveDay({ userId: user ?? "", savedAt: new Date().toISOString(), me, day, sheets, names: names.items ?? [] });
      return ids.length;
    },
    onSettled: () => {
      setProgress(null);
      void qc.invalidateQueries({ queryKey: keys.fieldSales.savedAll });
    },
  });
  return { save, progress };
}

const post = (v: WaitingVisit) => api.post("/api/v1/field-sales/visits", { body: v.request });

/** Saves a visit: sent when the API can be reached, else kept on the phone. Rejects when the API refuses it. */
export function useRecordVisit() {
  const { user } = useWho();
  const qc = useQueryClient();
  return useMutation({
    ...ALWAYS,
    mutationFn: async (v: WaitingVisit): Promise<{ visit?: FieldVisit }> => {
      if (user && navigator.onLine) {
        try {
          return { visit: await post(v) };
        } catch (e) {
          if (!isUnreachable(e)) throw e;
        }
      }
      // The answer may only have been lost on the way: the id makes sending it again safe.
      await keepVisit({ ...v, request: { ...v.request, takenOffline: true } });
      return {};
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.fieldSales.all }),
  });
}

/** Signed out, the visits are those of whoever saved the day on this phone. */
export function useWaitingVisits() {
  const { user } = useWho();
  return useQuery({
    queryKey: keys.fieldSales.waiting(user),
    queryFn: async () => {
      const who = user ?? (await readDay())?.userId;
      return who ? waitingVisits(who) : [];
    },
    ...ALWAYS,
  });
}

const changesOf = (e: unknown) => (isApiError(e) && Array.isArray(e.problem?.changes) ? (e.problem.changes as FieldPriceChange[]) : undefined);
let sending: Promise<{ sent: number; refused: number }> | null = null;

/** Oldest first. Stops when the API can't be reached; a refused visit is marked and the next one goes on. One run at a time. */
function sendWaiting(user: string) {
  sending ??= (async () => {
    const result = { sent: 0, refused: 0 };
    for (const v of await waitingVisits(user)) {
      if (v.problem) continue;
      try {
        await post(v);
      } catch (e) {
        // A failing server may fail for this visit only, so the others still get their turn.
        if (isApiError(e) && e.status >= 500) continue;
        if (isUnreachable(e)) break;
        await keepVisit({ ...v, problem: { code: isApiError(e) ? (e.code ?? "") : "", message: problemMessage(e, "The office's system didn't accept this visit."), changes: changesOf(e) } });
        result.refused++;
        continue;
      }
      await dropVisit(v.request.id);
      result.sent++;
    }
    return result;
  })().finally(() => {
    sending = null;
  });
  return sending;
}

export function useSendWaiting() {
  const { user } = useWho();
  const qc = useQueryClient();
  return useMutation({ ...ALWAYS, mutationFn: () => (user ? sendWaiting(user) : Promise.resolve({ sent: 0, refused: 0 })), onSettled: (r) => (r?.sent || r?.refused ? qc.invalidateQueries({ queryKey: keys.fieldSales.all }) : undefined) });
}

/** Sends what waits as soon as there is a connection and someone is signed in, and keeps trying: "online" can come before the network works. */
export function useSendWhenOnline(onDone: (r: { sent: number; refused: number }) => void) {
  const { user, online } = useWho();
  const { mutate } = useSendWaiting();
  useEffect(() => {
    if (!user || !online) return;
    const go = () => mutate(undefined, { onSuccess: onDone });
    go();
    const timer = setInterval(go, SEND_AGAIN_MS);
    return () => clearInterval(timer);
    // Once per connection, not per render.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [user, online]);
}

export function useChangeWaiting() {
  const qc = useQueryClient();
  return useMutation({ ...ALWAYS, mutationFn: ({ id, visit }: { id: string; visit?: WaitingVisit }) => (visit ? keepVisit(visit) : dropVisit(id)), onSettled: () => qc.invalidateQueries({ queryKey: keys.fieldSales.waitingAll }) });
}

export type VisitFilter = { team: boolean; salesmanId?: string; from?: string; to?: string };

export const useFieldVisits = (filter: VisitFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.fieldSales.visits(filter, page), queryFn: () => api.get("/api/v1/field-sales/visits", { query: { ...filter, page, size: FIELD_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });

export const useFieldVisit = (id: string | null) =>
  useQuery({ queryKey: keys.fieldSales.visit(id ?? ""), queryFn: () => api.get("/api/v1/field-sales/visits/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

export function useWithdrawFieldOrder() {
  const qc = useQueryClient();
  return useMutation({ mutationFn: ({ id, reason }: { id: string; reason: string }) => api.post("/api/v1/field-sales/visits/{id}/withdraw", { params: { id }, body: { reason } }), onSettled: () => qc.invalidateQueries({ queryKey: keys.fieldSales.all }) });
}

export const useFieldTeam = (date: string) => useQuery({ queryKey: keys.fieldSales.team(date), queryFn: () => api.get("/api/v1/field-sales/team", { query: { date } }), placeholderData: keepPreviousData });

export const useSalesmanLogins = (enabled: boolean) => useQuery({ queryKey: keys.fieldSales.logins, queryFn: () => api.get("/api/v1/field-sales/logins"), enabled });

export function useSetSalesmanLogin() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ salesmanId, userId }: { salesmanId: string; userId?: string }) => api.put("/api/v1/field-sales/logins/{salesmanId}", { params: { salesmanId }, body: { userId } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.fieldSales.all }),
  });
}
