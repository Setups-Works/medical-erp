"use client";

import { useQueryClient } from "@tanstack/react-query";
import { Callout, Card, Skeleton } from "@marunthagam/ui";
import { keys } from "@/lib/query/keys";
import { problemMessage } from "@/lib/problem";
import { useDiscountLimits } from "../queries";
import { DiscountLimitRow } from "./DiscountLimitRow";

/** Discount limit per role (PLT-13). The lowest of the role, medicine and customer limits applies at billing. */
export function DiscountLimitsSection({ canManage }: { canManage: boolean }) {
  const qc = useQueryClient();
  const limits = useDiscountLimits();
  const reload = () => qc.invalidateQueries({ queryKey: keys.roles.discountLimits });

  return (
    <Card className="flex flex-col gap-3" data-testid="discount-limits">
      <p className="text-[13px] text-ink-3">
        The most discount a role may give before it needs approval. Leave it empty for no limit on that role. The lowest of the role, medicine and customer limits applies.
      </p>
      {limits.isPending ? (
        <Skeleton className="h-24" />
      ) : limits.isError ? (
        <Callout tone="critical">{problemMessage(limits.error, "Couldn't load the discount limits.")}</Callout>
      ) : (
        <ul className="divide-y divide-line">
          {(limits.data ?? []).map((r) => (
            // A new version (after a save or a reload) starts the row from the server's value again.
            <DiscountLimitRow key={`${r.roleCode}:${r.version}:${r.maxDiscountPct ?? ""}`} row={r} canManage={canManage} onReload={reload} />
          ))}
        </ul>
      )}
    </Card>
  );
}
