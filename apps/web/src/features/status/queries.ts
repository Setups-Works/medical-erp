"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The public service status (ADM-16): no sign-in. Refreshes every minute so the banner and the page stay current. */
export const useServiceStatus = () =>
  useQuery({ queryKey: keys.serviceStatus, queryFn: () => api.get("/api/v1/public/status"), refetchInterval: 60_000, staleTime: 30_000 });
