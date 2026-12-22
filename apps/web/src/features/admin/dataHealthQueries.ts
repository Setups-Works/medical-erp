"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** Runs only when asked (ADM-14 "user-run"): call refetch(). */
export const useDataHealth = () => useQuery({ queryKey: keys.dataHealth, queryFn: () => api.get("/api/v1/data-health"), enabled: false, retry: false });
