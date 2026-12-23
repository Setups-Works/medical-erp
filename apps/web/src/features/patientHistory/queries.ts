"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- patient prescription history (CMP-08)

export const PATIENT_HISTORY_PAGE_SIZE = 20;

/** Reading is a logged action: nothing is requested until a purpose is chosen, and the answer is never kept once the page closes (gcTime 0). */
export const usePatientHistory = (customerId: string, purpose: string, page: number) =>
  useQuery({
    queryKey: keys.patientHistory.one(customerId, purpose, page),
    queryFn: () => api.get("/api/v1/customers/{customerId}/prescription-history", { params: { customerId }, query: { purpose, page, size: PATIENT_HISTORY_PAGE_SIZE } }),
    enabled: Boolean(customerId && purpose),
    placeholderData: keepPreviousData,
    gcTime: 0,
    staleTime: 0,
    refetchOnWindowFocus: false,
  });
