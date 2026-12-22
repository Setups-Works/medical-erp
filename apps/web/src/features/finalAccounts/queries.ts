"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- final accounts (ACX-07)

/** The statements for a period; an empty date lets the server choose (the financial year to today). */
export const useFinalAccounts = (from: string, to: string, enabled = true) =>
  useQuery({ queryKey: keys.finalAccounts.one(from, to), queryFn: () => api.get("/api/v1/accounting/final-accounts", { query: { from: from || undefined, to: to || undefined } }), placeholderData: keepPreviousData, enabled });
