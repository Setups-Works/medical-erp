"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The six headline tiles of the Inventory dashboard (DSH-04). Needs inventory.dashboard.view; the API checks it. */
export const useInventoryDashboard = () =>
  useQuery({ queryKey: keys.inventory.dashboard, queryFn: () => api.get("/api/v1/dashboard/inventory") });
