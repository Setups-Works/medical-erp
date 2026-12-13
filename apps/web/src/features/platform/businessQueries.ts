"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";

export const BUSINESS_PAGE_SIZE = 25;

// ---------------------------------------------------------------- platform dashboard and businesses (PLT-15, DSH-09)

export const usePlatformDashboard = (enabled: boolean) =>
  useQuery({ queryKey: keys.platform.dashboard, queryFn: () => platformApi.get("/api/v1/platform/dashboard"), enabled });

export const useBusinesses = (q: string, status: string, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.platform.businesses(q, status, page),
    queryFn: () => platformApi.get("/api/v1/platform/customers", { query: { q: q || undefined, status: status || undefined, page, size: BUSINESS_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
