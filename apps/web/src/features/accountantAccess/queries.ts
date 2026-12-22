"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Accountant (CA) access (PLT-27)

export const ACCOUNTANT_PAGE_SIZE = 25;

export const useAccountantOptions = (enabled = true) => useQuery({ queryKey: keys.accountantAccess.options, queryFn: () => api.get("/api/v1/accountant-access/options"), staleTime: 60_000, enabled });
export const useAccountantList = (page: number, enabled = true) =>
  useQuery({ queryKey: keys.accountantAccess.list(page), queryFn: () => api.get("/api/v1/accountant-access", { query: { page, size: ACCOUNTANT_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
export const useAccountantViews = (id: string, page: number) =>
  useQuery({ queryKey: keys.accountantAccess.views(id, page), queryFn: () => api.get("/api/v1/accountant-access/{id}/views", { params: { id }, query: { page, size: ACCOUNTANT_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled: Boolean(id) });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.accountantAccess.all }); } });
}

/** The id is made once per form, so a double click or a retry invites once. */
export const useInviteAccountant = () => useWrite((body: { id: string; fullName: string; email: string; endsOn: string; note?: string }) => api.post("/api/v1/accountant-access", { body }));
export const useExtendAccountant = () => useWrite(({ id, version, endsOn }: { id: string; version: number; endsOn: string }) => api.put("/api/v1/accountant-access/{id}", { params: { id }, body: { endsOn }, ifMatch: version }));
export const useRevokeAccountant = () => useWrite(({ id, version }: { id: string; version: number }) => api.post("/api/v1/accountant-access/{id}/revoke", { params: { id }, ifMatch: version }));
export const useResendAccountant = () => useWrite((id: string) => api.post("/api/v1/accountant-access/{id}/resend", { params: { id } }));
