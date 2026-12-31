"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { BooksRequest, BranchRequest, BusinessRequest, CompanyRequest, HelpCallRequestBody, HelpSupportAccessBody, LicencesRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

const k = keys.onboarding;

export function useChecklist() {
  return useQuery({ queryKey: k.checklist, queryFn: () => api.get("/api/v1/onboarding") });
}

/** Option lists, setting definitions, states, FY start month: rarely change, cached for the session. */
export function useOnboardingOptions() {
  return useQuery({ queryKey: k.options, queryFn: () => api.get("/api/v1/onboarding/options"), staleTime: 30 * 60_000 });
}

export const useBusiness = () => useQuery({ queryKey: k.step("business"), queryFn: () => api.get("/api/v1/onboarding/business") });
export const useCompany = () => useQuery({ queryKey: k.step("company"), queryFn: async () => (await api.get("/api/v1/onboarding/company")) ?? null });
export const useLicences = () => useQuery({ queryKey: k.step("licences"), queryFn: () => api.get("/api/v1/onboarding/licences") });
export const useBranches = () => useQuery({ queryKey: k.step("branches"), queryFn: () => api.get("/api/v1/onboarding/branches") });
export const useBooks = () => useQuery({ queryKey: k.step("books"), queryFn: async () => (await api.get("/api/v1/onboarding/books")) ?? null });
export const useConfiguration = () => useQuery({ queryKey: k.step("configuration"), queryFn: () => api.get("/api/v1/onboarding/configuration") });
export const useReadiness = () => useQuery({ queryKey: k.readiness, queryFn: () => api.get("/api/v1/onboarding/go-live") });

/** Every step write changes the checklist and the go-live checks; the saved step's cache gets the API's answer. */
function useStepMutation<TBody, TResult>(step: string, fn: (body: TBody) => Promise<TResult>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: async (data) => {
      qc.setQueryData(k.step(step), data);
      // The business type decides the edition, and so the menus and the landing page.
      await Promise.all([k.checklist, k.readiness, keys.myEdition, keys.homeDashboard].map((queryKey) => qc.invalidateQueries({ queryKey })));
    },
  });
}

export const useSaveBusiness = () => useStepMutation("business", (body: BusinessRequest) => api.put("/api/v1/onboarding/business", { body }));
export const useSaveCompany = () => useStepMutation("company", (body: CompanyRequest) => api.put("/api/v1/onboarding/company", { body }));
export const useSaveLicences = () => useStepMutation("licences", (body: LicencesRequest) => api.put("/api/v1/onboarding/licences", { body }));
export const useSaveBooks = () => useStepMutation("books", (body: BooksRequest) => api.put("/api/v1/onboarding/books", { body }));
export const useSaveConfiguration = () =>
  useStepMutation("configuration", (settings: Record<string, string>) => api.put("/api/v1/onboarding/configuration", { body: { settings } }));

export function useSaveBranch() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body }: { id?: string; body: BranchRequest }) =>
      id ? api.put("/api/v1/onboarding/branches/{id}", { params: { id }, body }) : api.post("/api/v1/onboarding/branches", { body }),
    onSuccess: () =>
      Promise.all([qc.invalidateQueries({ queryKey: k.step("branches") }), qc.invalidateQueries({ queryKey: k.checklist }), qc.invalidateQueries({ queryKey: k.readiness })]),
  });
}

export function useSkipStep() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (step: string) => api.post("/api/v1/onboarding/steps/{step}/skip", { params: { step } }),
    onSuccess: (checklist) => {
      qc.setQueryData(k.checklist, checklist);
      return qc.invalidateQueries({ queryKey: k.readiness });
    },
  });
}

export function useGoLive() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (goLiveDate: string) => api.post("/api/v1/onboarding/go-live", { body: { goLiveDate } }),
    onSuccess: (readiness) => {
      qc.setQueryData(k.readiness, readiness);
      return qc.invalidateQueries({ queryKey: k.checklist });
    },
  });
}

/** GSTIN Fetch (PTY-15): a user-triggered lookup, so a mutation rather than a cached query. */
export function useGstinLookup() {
  return useMutation({ mutationFn: (gstin: string) => api.get("/api/v1/gstin-verifications/{gstin}", { params: { gstin } }) });
}

// ---------------------------------------------------------------- team step (identity /api/v1/team, AUT-09)
// Shared with /admin/users, so they live in features/users.
export { useInvitationAction, useInvitations, useInviteStaff, useTeamOptions } from "@/features/users/queries";

/** The data step: record how the data comes in (start fresh, files, or current software). Imports run in the Import centre. */
export function useChooseDataPath() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (path: string) => api.post("/api/v1/onboarding/data", { body: { path } }),
    onSuccess: (checklist) => {
      qc.setQueryData(k.checklist, checklist);
      return qc.invalidateQueries({ queryKey: k.readiness });
    },
  });
}

// ---------------------------------------------------------------- set-up help (AUT-14)

/** The open call request, the grant in force, the grant history, the newest support activity, the partner code and the limits. */
export const useHelp = (enabled = true) => useQuery({ queryKey: k.help, queryFn: () => api.get("/api/v1/onboarding/help"), enabled, staleTime: 0 });

/** More of "what support did", newest first, `size` rows from the start (the page shows the first rows itself). */
export const useSupportEvents = (size: number, enabled: boolean) =>
  useQuery({ queryKey: k.helpEvents(size), queryFn: () => api.get("/api/v1/onboarding/help/support-events", { query: { page: 0, size } }), enabled });

/** Every command answers with the whole state; after a failure (usually a 409: it changed meanwhile) the state is read again. */
function useHelpCommand<TArg>(run: (arg: TArg) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: run,
    onSuccess: (data) => qc.setQueryData(k.help, data),
    onSettled: () => qc.invalidateQueries({ queryKey: k.help }),
  });
}

export const useRequestCall = () => useHelpCommand((body: HelpCallRequestBody) => api.post("/api/v1/onboarding/help/call-requests", { body }));
export const useCancelCall = () =>
  useHelpCommand(({ id, version }: { id: string; version: number }) => api.post("/api/v1/onboarding/help/call-requests/{id}/cancel", { params: { id }, ifMatch: version }));
export const useGrantSupportAccess = () => useHelpCommand((body: HelpSupportAccessBody) => api.post("/api/v1/onboarding/help/support-access", { body }));
export const useRevokeSupportAccess = () =>
  useHelpCommand(({ id, version }: { id: string; version: number }) => api.post("/api/v1/onboarding/help/support-access/{id}/revoke", { params: { id }, ifMatch: version }));
