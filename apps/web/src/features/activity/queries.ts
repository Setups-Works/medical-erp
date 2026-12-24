"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import type { Paths } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const ACTIVITY_PAGE_SIZE = 25;

export type ActivityFilter = Omit<NonNullable<Paths["/api/v1/activity"]["get"]["parameters"]["query"]>, "page" | "size">;

/** The people and areas the filters offer (audit.activity.view). Rarely changes, so kept five minutes. */
export const useActivityOptions = (enabled: boolean) =>
  useQuery({ queryKey: keys.activity.options, queryFn: () => api.get("/api/v1/activity/options"), staleTime: 5 * 60_000, enabled });

/** Recent activity, newest first. The previous page stays on screen while the next loads. */
export const useActivity = (filter: ActivityFilter, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.activity.list(filter, page),
    queryFn: () => api.get("/api/v1/activity", { query: { ...filter, page, size: ACTIVITY_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
