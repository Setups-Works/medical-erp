"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { BillingProfileValues, LicenseInvoiceValues } from "@marunthagam/validation";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- license invoices (LIC-11)

export const useBillingProfile = () => useQuery({ queryKey: keys.platform.billingProfile, queryFn: () => platformApi.get("/api/v1/platform/billing-profile") });

export const useLicenseInvoices = (id: string) => useQuery({ queryKey: keys.platform.licenseInvoices(id), queryFn: () => platformApi.get("/api/v1/platform/licenses/{id}/invoices", { params: { id } }) });

export function useSaveBillingProfile() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (v: BillingProfileValues) => platformApi.put("/api/v1/platform/billing-profile", { body: { ...v, effectiveFrom: v.effectiveFrom || undefined, gstRate: v.gstRate } }),
    onSettled: () => Promise.all([qc.invalidateQueries({ queryKey: keys.platform.billingProfile }), qc.invalidateQueries({ queryKey: keys.platform.licenseAll })]),
  });
}

export function useRaiseInvoice(licenseId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ v, key }: { v: LicenseInvoiceValues; key: string }) =>
      platformApi.post("/api/v1/platform/licenses/{id}/invoices", {
        params: { id: licenseId },
        body: { amount: v.amount, buyerAddress: v.buyerAddress, buyerGstin: v.buyerGstin || undefined, buyerStateCode: v.buyerStateCode || undefined, sendEmail: v.sendEmail },
        idempotencyKey: key,
      }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.platform.licenseInvoices(licenseId) }),
  });
}

export function useRecordPayment() {
  return useMutation({
    mutationFn: ({ invoiceId, key, ...body }: { invoiceId: string; paidOn: string; amount: string; reference: string; key: string }) =>
      platformApi.post("/api/v1/platform/license-invoices/{invoiceId}/payments", { params: { invoiceId }, body, idempotencyKey: key }),
  });
}

export function useCreditNote(licenseId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ invoiceId, reason, key }: { invoiceId: string; reason: string; key: string }) =>
      platformApi.post("/api/v1/platform/license-invoices/{invoiceId}/credit-note", { params: { invoiceId }, body: { reason }, idempotencyKey: key }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.platform.licenseInvoices(licenseId) }),
  });
}
