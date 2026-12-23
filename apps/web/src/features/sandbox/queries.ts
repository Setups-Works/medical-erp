"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const useSandbox = () => useQuery({ queryKey: keys.sandbox, queryFn: () => api.get("/api/v1/sandbox"), staleTime: 5 * 60_000, retry: false });

export function useCreateSandbox() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { email: string; mobile: string; password: string; acceptedTermsVersion: string }) => api.post("/api/v1/sandbox", { body }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.sandbox }),
  });
}
