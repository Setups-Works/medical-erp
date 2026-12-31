"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PlanRequest } from "@marunthagam/api-client";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- plan catalogue (LIC-01)

export const usePlans = (enabled: boolean) => useQuery({ queryKey: keys.platform.plans, queryFn: () => platformApi.get("/api/v1/platform/plans"), enabled });

export function useSavePlan() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, body }: { id?: string; version: number; body: PlanRequest }) =>
      id ? platformApi.put("/api/v1/platform/plans/{id}", { params: { id }, body, ifMatch: version }) : platformApi.post("/api/v1/platform/plans", { body }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.platform.plans }),
  });
}
