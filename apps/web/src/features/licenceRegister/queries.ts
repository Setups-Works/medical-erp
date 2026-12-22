"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- drug licence management (CMP-05, PTY-04)

export const LICENCE_PAGE_SIZE = 25;
export type PartyLicenceFilter = { status?: string; q?: string };

export const useOwnLicences = (status: string, enabled = true) => useQuery({ queryKey: keys.licenceRegister.own(status), queryFn: () => api.get("/api/v1/licence-register/own", { query: { status: status || undefined } }), enabled });
export const usePartyLicences = (filter: PartyLicenceFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.licenceRegister.parties(filter, page), queryFn: () => api.get("/api/v1/licence-register/parties", { query: { ...filter, page, size: LICENCE_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
