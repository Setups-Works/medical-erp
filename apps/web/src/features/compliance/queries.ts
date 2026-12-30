"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isApiError, type BannedDrugLiftRequest, type BannedDrugRequest, type DoctorRequest, type NewCeilingPriceRequest, type PharmacistRequest, type PrescriptionBillingView, type PrescriptionCaptureRequest, type PrescriptionDetail, type PrescriptionOptions, type PrescriptionPage, type PrescriptionPolicy, type PrescriptionSummary } from "@marunthagam/api-client";
import type { PrescriptionCapture } from "@marunthagam/validation";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { fileNameFromDisposition } from "@/features/catalog/utils";
import { triggerBlobDownload } from "@/features/admin/imports/queries";
import { BANNED_PAGE_SIZE } from "./bannedDrugs";
import { ALERT_PAGE_SIZE } from "./restrictedAlerts";

export const DOCTOR_PAGE_SIZE = 50;

export type DoctorFilter = { q?: string; active?: boolean };

export function useDoctors(filter: DoctorFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.compliance.doctors(filter, page),
    queryFn: () => api.get("/api/v1/doctors", { query: { ...filter, page, size: DOCTOR_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** The states for the council and the address; they change rarely. */
export const useDoctorOptions = (enabled: boolean) =>
  useQuery({ queryKey: keys.compliance.doctorOptions, queryFn: () => api.get("/api/v1/doctors/options"), staleTime: 60 * 60_000, enabled });

export function useSaveDoctor() {
  const client = useQueryClient();
  const reload = () => client.invalidateQueries({ queryKey: keys.compliance.all });
  return useMutation({
    mutationFn: ({ id, version, body }: { id?: string; version?: number; body: DoctorRequest }) =>
      id ? api.put("/api/v1/doctors/{id}", { params: { id }, body, ifMatch: version ?? 0 }) : api.post("/api/v1/doctors", { body }),
    onSuccess: reload,
    // Someone else saved first: reload so the list shows what they wrote.
    onError: (e) => (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? reload() : undefined),
  });
}

// ---------------------------------------------------------------- pharmacists (CMP-04)

export const PHARMACIST_PAGE_SIZE = 25;

export type PharmacistFilter = { q?: string; status: string; branchId?: string };

/** `status` is ACTIVE, INACTIVE or ALL; the summary counts in the answer cover the searched, branch-filtered list. */
export function usePharmacists(filter: PharmacistFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.compliance.pharmacists(filter, page),
    queryFn: () => api.get("/api/v1/pharmacists", { query: { ...filter, page, size: PHARMACIST_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** The states, the branches and the limits for the form; they change rarely. */
export const usePharmacistOptions = (enabled: boolean) =>
  useQuery({ queryKey: keys.compliance.pharmacistOptions, queryFn: () => api.get("/api/v1/pharmacists/options"), staleTime: 60 * 60_000, enabled });

export function useSavePharmacist() {
  const client = useQueryClient();
  const reload = () => client.invalidateQueries({ queryKey: keys.compliance.all });
  return useMutation({
    mutationFn: ({ id, version, body }: { id?: string; version?: number; body: PharmacistRequest }) =>
      id ? api.put("/api/v1/pharmacists/{id}", { params: { id }, body, ifMatch: version ?? 0 }) : api.post("/api/v1/pharmacists", { body }),
    onSuccess: reload,
    // Someone else saved first: reload so the list shows what they wrote.
    onError: (e) => (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? reload() : undefined),
  });
}

// ---------------------------------------------------------------- banned and recalled drugs (CAT-12)

export type BannedFilter = { q?: string; kind?: string; status: string };

/** `status` is ACTIVE, LIFTED or ALL; the summary counts in the answer cover the whole list whatever the filter. */
export function useBannedDrugs(filter: BannedFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.compliance.banned(filter, page),
    queryFn: () => api.get("/api/v1/compliance/banned-drugs", { query: { ...filter, page, size: BANNED_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** The kinds, the limits and the mode (ADVISORY until billing and purchase check the list). */
export const useBannedDrugOptions = (enabled: boolean) =>
  useQuery({ queryKey: keys.compliance.bannedOptions, queryFn: () => api.get("/api/v1/compliance/banned-drugs/options"), staleTime: 60 * 60_000, enabled });

/** One Idempotency-Key per open form, so a retry after a dropped connection never records the notice twice. */
export function useRecordBannedDrug() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ body, key }: { body: BannedDrugRequest; key: string }) => api.post("/api/v1/compliance/banned-drugs", { body, idempotencyKey: key }),
    onSuccess: () => client.invalidateQueries({ queryKey: keys.compliance.all }),
  });
}

/** Medicines with the same salts as a notice on the official list. A 404 is an older server without the list. */
export const useBannedMatches = (enabled: boolean) =>
  useQuery({
    queryKey: keys.compliance.bannedMatches,
    queryFn: () => api.get("/api/v1/compliance/banned-drugs/matches"),
    enabled,
  });

export function useDismissBannedMatch() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (body: { noticeId: string; itemId: string; note: string }) => api.post("/api/v1/compliance/banned-drugs/matches/dismiss", { body }),
    onSuccess: () => client.invalidateQueries({ queryKey: keys.compliance.bannedMatches }),
  });
}

export function useLiftBannedDrug() {
  const client = useQueryClient();
  const reload = () => client.invalidateQueries({ queryKey: keys.compliance.all });
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: BannedDrugLiftRequest }) =>
      api.post("/api/v1/compliance/banned-drugs/{id}/lift", { params: { id }, body, ifMatch: version }),
    onSuccess: reload,
    // Someone else changed or lifted it first: reload so the list shows what they did.
    onError: (e) => (isApiError(e) && (e.code === "COMMON_VERSION_CONFLICT" || e.code === "COMPLIANCE_BANNED_ALREADY_LIFTED") ? reload() : undefined),
  });
}

// ---------------------------------------------------------------- NPPA ceiling prices (CMP-12)

export const CEILING_PAGE_SIZE = 25;
export const MRP_PAGE_SIZE = 25;

export type CeilingFilter = { q?: string; active?: boolean };
export type MrpStatus = "OVER" | "WITHIN" | "NO_RATE";

export function useCeilingPrices(filter: CeilingFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.compliance.ceilings(filter, page),
    queryFn: () => api.get("/api/v1/compliance/ceiling-prices", { query: { ...filter, page, size: CEILING_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** The limits the form shows (from configuration); they change rarely. */
export const useCeilingOptions = (enabled: boolean) =>
  useQuery({ queryKey: keys.compliance.ceilingOptions, queryFn: () => api.get("/api/v1/compliance/ceiling-prices/options"), staleTime: 60 * 60_000, enabled });

/** The MRP check results: batches in stock whose medicine has a ceiling in force today. Advisory only. */
export function useMrpCheck(status: MrpStatus | undefined, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.compliance.mrpCheck(status ?? "ALL", page),
    queryFn: () => api.get("/api/v1/compliance/ceiling-prices/mrp-check", { query: { status, page, size: MRP_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** `idempotencyKey`: one per open form, so a retried submit never records the entry twice. */
export function useCreateCeilingPrice() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: NewCeilingPriceRequest; idempotencyKey: string }) =>
      api.post("/api/v1/compliance/ceiling-prices", { body, idempotencyKey }),
    onSuccess: () => client.invalidateQueries({ queryKey: [...keys.compliance.all, "ceiling"] }),
  });
}

export function useEndCeilingPrice() {
  const client = useQueryClient();
  const reload = () => client.invalidateQueries({ queryKey: [...keys.compliance.all, "ceiling"] });
  return useMutation({
    mutationFn: ({ id, version, validTo }: { id: string; version: number; validTo: string }) =>
      api.post("/api/v1/compliance/ceiling-prices/{id}/end", { params: { id }, body: { validTo }, ifMatch: version }),
    onSuccess: reload,
    // Someone else ended or changed it first: reload so the list shows what they did.
    onError: (e) => (isApiError(e) && (e.code === "COMMON_VERSION_CONFLICT" || e.code === "COMPLIANCE_CEILING_ALREADY_ENDED") ? reload() : undefined),
  });
}


export type { PrescriptionSummary, PrescriptionPage, PrescriptionOptions, PrescriptionDetail };
export type PrescriptionFilter = { purpose: string; q?: string; schedule?: string; from?: string; to?: string };
export const PRESCRIPTION_PAGE_SIZE = 25;

export function usePrescriptionOptions() {
  return useQuery({ queryKey: keys.prescriptions.options, queryFn: () => api.get("/api/v1/prescriptions/options"), staleTime: 5 * 60_000 });
}
export function usePrescriptions(filter: PrescriptionFilter, page: number) {
  return useQuery({
    queryKey: keys.prescriptions.list(filter, page),
    queryFn: () => api.get("/api/v1/prescriptions", { query: { ...filter, page, size: PRESCRIPTION_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled: Boolean(filter.purpose) && (!filter.q || filter.q.length >= 2),
  });
}
export function usePrescription(id: string, purpose: string) {
  return useQuery({
    queryKey: keys.prescriptions.detail(id, purpose),
    queryFn: () => api.get("/api/v1/prescriptions/{id}", { params: { id }, query: { purpose } }),
    enabled: Boolean(id && purpose),
  });
}
/** The form keeps quantities as text; the API takes numbers (4 decimals at most, so no precision is lost). */
function toCaptureRequest({ lines, patientAddress, ...rest }: PrescriptionCapture): PrescriptionCaptureRequest {
  return {
    ...rest,
    patientAddress: patientAddress?.trim() || undefined,
    lines: lines?.length ? lines.map((l) => ({ ...l, quantity: Number(l.quantity) })) : undefined,
  } as PrescriptionCaptureRequest;
}

export function useCreatePrescription() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (body: PrescriptionCapture) => api.post("/api/v1/prescriptions", { body: toCaptureRequest(body) }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.prescriptions.all }),
  });
}
/** One prescription as counter billing needs it (no patient identity). Each read is logged by the API, so it is not refetched on focus. */
export function usePrescriptionBilling(id: string, enabled = true) {
  return useQuery({
    queryKey: keys.prescriptions.billing(id),
    queryFn: () => api.get("/api/v1/prescriptions/{id}/billing", { params: { id } }),
    enabled: Boolean(id) && enabled,
    retry: false,
    refetchOnWindowFocus: false,
  });
}

/**
 * Does this sale's bill need a prescription, and does this one satisfy it (POS-06, the prescription gate)? Read-only; asked
 * once the sale's medicines are known.
 */
export function usePrescriptionGate(args: { branchId: string; itemIds: string[]; prescriptionId?: string; invoiceId?: string }, enabled = true) {
  return useQuery({
    queryKey: keys.compliance.rxGate(args.branchId, args.itemIds, args.prescriptionId ?? "", args.invoiceId ?? ""),
    queryFn: () => api.post("/api/v1/compliance/prescription-gate/check", { body: args }),
    enabled: enabled && args.itemIds.length > 0,
    retry: false,
  });
}

/** Takes the prescription off a sale it was linked to by mistake; the old link comes back in `removedLinks`. */
export function useUnlinkPrescriptionInvoice(id: string) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ reason, version }: { reason: string; version: number }) =>
      api.post("/api/v1/prescriptions/{id}/invoice-unlink", { params: { id }, body: { reason }, ifMatch: version }),
    onSuccess: (view: PrescriptionBillingView) => client.setQueryData(keys.prescriptions.billing(id), view),
    onSettled: () => {
      void client.invalidateQueries({ queryKey: keys.prescriptions.billing(id) });
      void client.invalidateQueries({ queryKey: ["prescriptions", "list"] });
      void client.invalidateQueries({ queryKey: ["prescriptions", "detail", id] });
    },
  });
}

/** Links the prescription to a posted sale; sends the version it was read at (If-Match). The answer replaces the cached billing view. */
export function useLinkPrescriptionInvoice(id: string) {
  const client = useQueryClient();
  const reload = () => client.invalidateQueries({ queryKey: keys.prescriptions.billing(id) });
  return useMutation({
    mutationFn: ({ invoiceId, version }: { invoiceId: string; version: number }) =>
      api.post("/api/v1/prescriptions/{id}/invoice-link", { params: { id }, body: { invoiceId }, ifMatch: version }),
    onSuccess: (view: PrescriptionBillingView) => {
      client.setQueryData(keys.prescriptions.billing(id), view);
      void client.invalidateQueries({ queryKey: ["prescriptions", "list"] });
      void client.invalidateQueries({ queryKey: ["prescriptions", "detail", id] });
    },
    // Someone else changed or linked it first: show what is there now.
    onError: (e) => (isApiError(e) && (e.code === "COMMON_VERSION_CONFLICT" || e.code === "COMPLIANCE_PRESCRIPTION_ALREADY_LINKED") ? reload() : undefined),
  });
}

export function useUploadPrescriptionAttachment() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, file }: { id: string; file: File }) => {
      const formData = new FormData(); formData.set("file", file);
      return api.post("/api/v1/prescriptions/{id}/attachments", { params: { id }, formData });
    },
    onSuccess: (_data, { id }) => queryClient.invalidateQueries({ queryKey: ["prescriptions", "detail", id] }),
  });
}
export function usePrescriptionPolicy() {
  return useQuery({ queryKey: keys.prescriptions.policy, queryFn: () => api.get("/api/v1/prescriptions/policy") });
}
export function useSetPrescriptionLegalHold() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (legalHold: boolean) => api.put("/api/v1/prescriptions/policy/legal-hold", { body: { legalHold } }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.prescriptions.all }),
  });
}

export async function downloadPrescriptionAttachment(id: string, attachmentId: string, purpose: string): Promise<{ blob: Blob; filename: string }> {
  const result = await api.download("/api/v1/prescriptions/{id}/attachments/{attachmentId}/content", {
    params: { id, attachmentId }, query: { purpose },
  });
  const filename = /filename="?([^";]+)"?/i.exec(result.contentDisposition ?? "")?.[1]?.trim() || "prescription-file";
  return { blob: result.blob, filename };
}

// ---------------------------------------------------------------- Schedule H / H1 register (CMP-01, RPT-09)

export type RegisterEntryRow = NonNullable<NonNullable<ReturnType<typeof useRegisterEntries>["data"]>["items"]>[number];
export type RegisterFilter = { purpose: string; schedule: string; from?: string; to?: string; branchId?: string; q?: string };

/** The schedules, branches, access purposes and limits of the register page; they change rarely. */
export const useRegisterOptions = (enabled: boolean) =>
  useQuery({ queryKey: keys.compliance.registerOptions, queryFn: () => api.get("/api/v1/compliance/registers/options"), staleTime: 5 * 60_000, enabled });

/** Opening a page of the register decrypts patient names, so the API logs every read: only ask when the filter is valid. */
export function useRegisterEntries(filter: RegisterFilter, page: number, size: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.compliance.registerEntries(filter, page, size),
    queryFn: () => api.get("/api/v1/compliance/registers/entries", { query: { ...filter, page, size } }),
    placeholderData: keepPreviousData,
    enabled,
    // A logged read is not refetched on focus or reconnect: each fetch is one more access event.
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    staleTime: 60_000,
  });
}

/** Asks for the file first, JSON second, so a refusal (too many entries, bad filter) still arrives as a readable Problem. */
const REGISTER_CSV_ACCEPT = "text/csv, application/json;q=0.9, application/problem+json;q=0.9";

/** Downloads the filtered register as a CSV file (one row per drug). The API logs the download and caps the rows. */
export function useRegisterCsv() {
  return useMutation({
    mutationFn: async (filter: RegisterFilter) => {
      const res = await api.download("/api/v1/compliance/registers/entries/export", { query: { ...filter }, accept: REGISTER_CSV_ACCEPT });
      const name = fileNameFromDisposition(res.contentDisposition, "schedule-register.csv");
      triggerBlobDownload(res.blob, name);
      return name;
    },
  });
}
// ---------------------------------------------------------------- restricted medicine alerts (CMP-09)

export type AlertFilter = { q?: string; schedule?: string; onlyBanned?: boolean };

/** Read only. The summary in the answer counts every restricted medicine whatever the filter. */
export function useRestrictedAlerts(filter: AlertFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.compliance.alerts(filter, page),
    queryFn: () => api.get("/api/v1/compliance/restricted-alerts", { query: { ...filter, page, size: ALERT_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    // The rules come from Drug classification, saved on another page: always read them fresh when this page opens.
    staleTime: 0,
    refetchOnMount: "always",
    enabled,
  });
}

/** The schedules with whether the pharmacy recorded their rules, the limits and the mode (ADVISORY). */
export const useRestrictedAlertOptions = (enabled: boolean) =>
  useQuery({ queryKey: keys.compliance.alertOptions, queryFn: () => api.get("/api/v1/compliance/restricted-alerts/options"), staleTime: 0, refetchOnMount: "always", enabled });
