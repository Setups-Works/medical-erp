"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { triggerBlobDownload } from "@/features/admin/imports/queries";

// ---------------------------------------------------------------- supplier bills received by email (PUR-21)

export const INBOX_PAGE_SIZE = 25;
export type InboxStatus = "NEEDS_REVIEW" | "DRAFTED" | "DISMISSED";

export const useInbox = () => useQuery({ queryKey: keys.purchase.inbox, queryFn: () => api.get("/api/v1/purchase-inbox") });

export const useInboxBills = (status: InboxStatus | undefined, page: number) =>
  useQuery({
    queryKey: keys.purchase.inboxBills(status, page),
    queryFn: () => api.get("/api/v1/purchase-inbox/bills", { query: { status, page, size: INBOX_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });

export const useInboxBill = (id: string) =>
  useQuery({ queryKey: keys.purchase.inboxBill(id), queryFn: () => api.get("/api/v1/purchase-inbox/bills/{id}", { params: { id } }), enabled: id !== "" });

export function useSaveInbox() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { branchId: string; newAddress: boolean }) => api.put("/api/v1/purchase-inbox", { body }),
    onSuccess: (saved) => qc.setQueryData(keys.purchase.inbox, saved),
  });
}

/** `version` goes as If-Match, so two people can't both act on one bill. */
export function useReviewInboxBill() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: { supplierId: string; invoiceNo?: string; invoiceDate?: string } }) =>
      api.post("/api/v1/purchase-inbox/bills/{id}/review", { params: { id }, body, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.purchase.inbox }),
  });
}

export function useDismissInboxBill() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/purchase-inbox/bills/{id}/dismiss", { params: { id }, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.purchase.inbox }),
  });
}

export const downloadInboxFile = async (id: string) => (await api.download("/api/v1/purchase-inbox/bills/{id}/file", { params: { id } })).blob;

export const useDownloadInboxFile = () =>
  useMutation({ mutationFn: async ({ id, name }: { id: string; name: string }) => triggerBlobDownload(await downloadInboxFile(id), name) });
