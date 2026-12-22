"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- customer-wise sales (RPT-02, ANX-03)

export const CUSTOMER_SALES_PAGE_SIZE = 25;
export type CustomerSalesFilter = { from?: string; to?: string; q?: string; status?: string };

export const useCustomerSales = (filter: CustomerSalesFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.customerSales.list(filter, page), queryFn: () => api.get("/api/v1/reports/sales/customers", { query: { ...filter, page, size: CUSTOMER_SALES_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
