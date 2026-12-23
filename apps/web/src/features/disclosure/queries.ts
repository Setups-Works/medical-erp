"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The public responsible-disclosure policy and hall of fame (SEC-16): no sign-in. */
export const useDisclosurePolicy = () => useQuery({ queryKey: keys.disclosure.policy, queryFn: () => api.get("/api/v1/public/security-disclosure") });
