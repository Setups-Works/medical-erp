"use client";

import { toast } from "sonner";
import { problemMessage } from "@/lib/problem";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PartyTaxRequest } from "@marunthagam/api-client";
import { triggerBlobDownload } from "@/features/admin/imports/queries";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** Income-tax and MSME details (PTY-22, PTY-23). The ETag is the party's version. */
export const useTax = (partyId: string) => useQuery({ queryKey: keys.party.tax(partyId), queryFn: () => api.get("/api/v1/parties/{id}/tax", { params: { id: partyId } }) });

export function useSetTax(partyId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, version }: { body: PartyTaxRequest; version: number }) => api.put("/api/v1/parties/{id}/tax", { params: { id: partyId }, body, ifMatch: version }),
    // The party's own page shows its version and GSTIN too.
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.all }),
  });
}

/** Payment reminders (PTY-21). `version` is the rule's version; leave it out while there is none. */
export const useReminders = (partyId: string) => useQuery({ queryKey: keys.party.reminders(partyId), queryFn: () => api.get("/api/v1/parties/{id}/reminders", { params: { id: partyId } }) });

export function useSetWhatsappConsent(partyId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (agreed: boolean) => api.put("/api/v1/parties/{id}/whatsapp-consent", { params: { id: partyId }, body: { agreed } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.reminders(partyId) }),
  });
}

/** For forms that only know the customer's id once it is saved. */
export function useRecordWhatsappConsent() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ partyId, agreed }: { partyId: string; agreed: boolean }) => api.put("/api/v1/parties/{id}/whatsapp-consent", { params: { id: partyId }, body: { agreed } }),
    onSuccess: (_, { partyId }) => qc.invalidateQueries({ queryKey: keys.party.reminders(partyId) }),
    // The customer is already saved by now, so this only warns.
    onError: (e) => toast.warning(problemMessage(e, "The customer is saved, but the WhatsApp consent was not. Tick it on the customer's page.")),
  });
}

export function useSetReminders(partyId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ version, ...body }: { daysBefore: number[]; viaInApp: boolean; viaSms: boolean; viaEmail: boolean; viaWhatsapp: boolean; whatsappOptIn: boolean; overdueEveryDays?: number; version?: number }) =>
      api.put("/api/v1/parties/{id}/reminders", { params: { id: partyId }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.reminders(partyId) }),
  });
}

export function useClearReminders(partyId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (version: number) => api.delete("/api/v1/parties/{id}/reminders", { params: { id: partyId }, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.reminders(partyId) }),
  });
}

/** The MSME payables report; a 422 means the tenant setting is off, which the card treats as "hidden". */
export const useMsmePayables = (enabled: boolean) =>
  useQuery({ queryKey: keys.party.msmePayables, queryFn: () => api.get("/api/v1/reports/msme-payables", {}), enabled, retry: false });

/** The Udyam certificate (PTY-23). */
export function useUdyamCertificate(partyId: string) {
  const qc = useQueryClient();
  const done = () => qc.invalidateQueries({ queryKey: keys.party.tax(partyId) });
  return {
    upload: useMutation({
      mutationFn: (file: File) => {
        const formData = new FormData();
        formData.append("file", file);
        return api.put("/api/v1/parties/{id}/udyam-certificate", { params: { id: partyId }, formData });
      },
      onSuccess: done,
    }),
    remove: useMutation({ mutationFn: () => api.delete("/api/v1/parties/{id}/udyam-certificate", { params: { id: partyId } }), onSuccess: done }),
    download: useMutation({
      mutationFn: async () => {
        const res = await api.download("/api/v1/parties/{id}/udyam-certificate", { params: { id: partyId } });
        const extension = res.blob.type === "application/pdf" ? "pdf" : res.blob.type === "image/png" ? "png" : "jpg";
        triggerBlobDownload(res.blob, `udyam-certificate.${extension}`);
      },
    }),
  };
}
