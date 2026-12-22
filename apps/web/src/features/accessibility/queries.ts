"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The public accessibility statement (PLT-42): no sign-in. */
export const useAccessibilityStatement = () =>
  useQuery({ queryKey: keys.accessibility.statement, queryFn: () => api.get("/api/v1/public/accessibility") });
