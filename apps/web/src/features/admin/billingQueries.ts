"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** MENO's invoices to this business (ADM-10). */
export const useTenantBills = () => useQuery({ queryKey: keys.tenantBills, queryFn: () => api.get("/api/v1/subscription/invoices") });
