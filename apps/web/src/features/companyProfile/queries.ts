"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { CompanyProfileRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- company profile (tenancy /api/v1/company-profile)

/** The business's own details and its main firm, with the version the next save must send. */
export const useCompanyProfile = (enabled = true) => useQuery({ queryKey: keys.companyProfile.detail, queryFn: () => api.get("/api/v1/company-profile"), enabled });

/** Choices for business type, branch count, catalogue size, current software and language. */
export const useCompanyProfileOptions = (enabled = true) => useQuery({ queryKey: keys.companyProfile.options, queryFn: () => api.get("/api/v1/company-profile/options"), staleTime: 60_000, enabled });

export function useSaveCompanyProfile() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, version }: { body: CompanyProfileRequest; version: number }) => api.put("/api/v1/company-profile", { body, ifMatch: version }),
    // The firm list shows the main firm's name, so it refreshes too; the language is what everyone starts with.
    onSuccess: () => Promise.all([qc.invalidateQueries({ queryKey: keys.companyProfile.all }), qc.invalidateQueries({ queryKey: keys.firms.all }), qc.invalidateQueries({ queryKey: keys.myLanguage }), qc.invalidateQueries({ queryKey: keys.myEdition }), qc.invalidateQueries({ queryKey: keys.homeDashboard })]),
  });
}
