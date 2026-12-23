"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The public trust centre (SEC-18): no sign-in. */
export const useTrustCentre = () => useQuery({ queryKey: keys.trustCentre, queryFn: () => api.get("/api/v1/public/trust-centre") });
