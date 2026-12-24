"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { fileNameFromDisposition } from "@/features/catalog/utils";
import { triggerBlobDownload } from "@/features/admin/imports/queries";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- e-way bills (sales /api/v1/eway-bills, WHS-07)

export const EWAY_PAGE_SIZE = 25;
export type EwayFilter = { status?: string; q?: string; from?: string; to?: string };
export type PartBBody = { transportMode: string; vehicleType?: string; vehicleNo?: string; transporterGstin?: string; transporterName?: string; transDocNo?: string; transDocDate?: string; distanceKm: number };

export const useEwayList = (filter: EwayFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.ewayBills.list(filter, page), queryFn: () => api.get("/api/v1/eway-bills", { query: { ...filter, page, size: EWAY_PAGE_SIZE } }), enabled, placeholderData: keepPreviousData });

/** Modes, vehicle types, the limit and the field limits. Rarely changes. */
export const useEwayOptions = (enabled = true) => useQuery({ queryKey: keys.ewayBills.options, queryFn: () => api.get("/api/v1/eway-bills/options"), staleTime: 5 * 60_000, enabled });

/** What an invoice still needs, and its dispatch details to prefill the transport form. Never cached: it is read right before preparing. */
export const useEwayReadiness = (invoiceId: string | null) =>
  useQuery({ queryKey: keys.ewayBills.readiness(invoiceId ?? ""), queryFn: () => api.get("/api/v1/eway-bills/readiness", { query: { invoiceId: invoiceId ?? "" } }), enabled: Boolean(invoiceId), staleTime: 0, retry: false });

function useAfterChange() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: keys.ewayBills.all });
}

export function usePrepareEway() {
  const done = useAfterChange();
  return useMutation({ mutationFn: ({ invoiceId, partB }: { invoiceId: string; partB: PartBBody }) => api.post("/api/v1/eway-bills", { body: { invoiceId, partB } }), onSettled: done });
}

/** Every change sends the version the person saw and reloads, even after a refusal: somebody else may have changed the bill. */
export function useUpdateEwayPartB() {
  const done = useAfterChange();
  return useMutation({ mutationFn: ({ id, version, partB }: { id: string; version: number; partB: PartBBody }) => api.put("/api/v1/eway-bills/{id}", { params: { id }, body: partB, ifMatch: version }), onSettled: done });
}

export function useRecordEway() {
  const done = useAfterChange();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: { ewbNo: string; generatedOn: string; validUntil: string } }) =>
      api.post("/api/v1/eway-bills/{id}/generated", { params: { id }, body: { ...body, ewbNo: body.ewbNo.replace(/\s/g, "") }, ifMatch: version }),
    onSettled: done,
  });
}

/** The GST provider connection, for people who may see it; used to offer "Send to GST provider" (INT-01). */
export const useGspConnection = (enabled: boolean) => useQuery({ queryKey: keys.gsp, queryFn: () => api.get("/api/v1/gst-provider"), enabled, retry: false });

export function useSendEway() {
  const done = useAfterChange();
  return useMutation({
    mutationFn: async (id: string) => {
      const bill = await api.get("/api/v1/eway-bills/{id}", { params: { id } });
      return api.post("/api/v1/gst-provider/eway-bills/{id}", { params: { id }, ifMatch: bill.version });
    },
    onSettled: done,
  });
}

export function useCancelEway() {
  const done = useAfterChange();
  return useMutation({ mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/eway-bills/{id}/cancel", { params: { id }, body: { reason }, ifMatch: version }), onSettled: done });
}

/** Saves the portal's bulk-upload file for the ticked bills. A file for the person to upload: Marunthagam files nothing. */
export function useExportEway() {
  return useMutation({
    mutationFn: async (ids: string[]) => {
      const res = await api.download("/api/v1/eway-bills/export", { query: { ids: ids.join(",") }, accept: "application/json, application/problem+json;q=0.9" });
      const name = fileNameFromDisposition(res.contentDisposition, "eway-bills.json");
      triggerBlobDownload(res.blob, name);
      return name;
    },
  });
}
