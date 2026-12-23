"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- customer and product intelligence (ANX-04, ANX-10)

export const INTELLIGENCE_PAGE_SIZE = 25;
export type FlagFilter = { branchId?: string; flag?: string; q?: string };
export type RefillFilter = { branchId?: string; state?: string; q?: string };

const base = "/api/v1/reports/intelligence";

export const useFlaggedCustomers = (filter: FlagFilter, page: number) =>
  useQuery({ queryKey: keys.intelligence.list("customers", filter, page), queryFn: () => api.get(`${base}/customers`, { query: { ...filter, page, size: INTELLIGENCE_PAGE_SIZE } }), placeholderData: keepPreviousData });

export const useExpectedRefills = (filter: RefillFilter, page: number) =>
  useQuery({ queryKey: keys.intelligence.list("refills", filter, page), queryFn: () => api.get(`${base}/refills`, { query: { ...filter, page, size: INTELLIGENCE_PAGE_SIZE } }), placeholderData: keepPreviousData });

export const useFlaggedMedicines = (filter: FlagFilter, page: number) =>
  useQuery({ queryKey: keys.intelligence.list("medicines", filter, page), queryFn: () => api.get(`${base}/medicines`, { query: { ...filter, page, size: INTELLIGENCE_PAGE_SIZE } }), placeholderData: keepPreviousData });

export const useFlaggedCustomer = (id: string, branchId?: string) =>
  useQuery({ queryKey: keys.intelligence.one("customer", id, branchId), queryFn: () => api.get(`${base}/customers/{id}`, { params: { id }, query: { branchId } }), enabled: Boolean(id) });

export const useFlaggedMedicine = (id: string, branchId?: string) =>
  useQuery({ queryKey: keys.intelligence.one("medicine", id, branchId), queryFn: () => api.get(`${base}/medicines/{id}`, { params: { id }, query: { branchId } }), enabled: Boolean(id) });
