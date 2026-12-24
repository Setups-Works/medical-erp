"use client";

import type { ReactNode } from "react";
import { Callout, Skeleton, formatMoney } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";

/** Shows its children only to a person who may see the books; the API checks every call as well. */
export function BooksGate({ children }: { children: ReactNode }) {
  const permissions = usePermissions();
  if (permissions.isPending) return <Skeleton className="h-40" />;
  if (!permissions.isError && !permissions.has("accounting.books.view")) {
    return <Callout tone="warning">You don&rsquo;t have permission to see the books. Ask the business owner if you need it.</Callout>;
  }
  return <>{children}</>;
}

/** An amount with its side: "1,008.00 Cr"; nil is just "0.00". */
export const showBalance = (b: { amount?: string; side?: string | null } | undefined) => (b?.side ? `${formatMoney(b.amount ?? "0")} ${b.side === "DR" ? "Dr" : "Cr"}` : formatMoney(b?.amount ?? "0"));
