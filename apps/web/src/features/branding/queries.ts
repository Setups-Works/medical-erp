"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const useBranding = () => useQuery({ queryKey: keys.branding, queryFn: () => api.get("/api/v1/branding"), staleTime: 5 * 60_000, retry: false });

export function useSaveBranding() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { logo?: string; accent?: string; customDomain?: string; emailFooter?: string; whatsappFooter?: string }) => api.put("/api/v1/branding", { body }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.branding }),
  });
}
