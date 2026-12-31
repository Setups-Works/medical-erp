"use client";

import { useState } from "react";
import { Button, Callout, Card, Input, formatInstantInZone } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useQuarantinedBills, useResolveOfflineBill } from "../offlineQueries";

const ZONE = "Asia/Kolkata";

/** Offline bills that were not posted: post one after checking it, or set it aside saying why. */
export function QuarantineCard({ canView, canManage }: { canView: boolean; canManage: boolean }) {
  const bills = useQuarantinedBills(canView);
  const resolve = useResolveOfflineBill();
  const [why, setWhy] = useState<Record<string, string>>({});
  const items = bills.data?.items ?? [];
  if (bills.isError) return <Callout tone="critical">{problemMessage(bills.error, "Couldn't load the offline bills.")}</Callout>;
  if (items.length === 0) return null;
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="quarantine">
      <h2 className="text-[14px] font-medium text-ink">Offline bills and returns held back</h2>
      <p className="text-[13px] text-ink-2">These were not posted: no stock or money has moved. Check each one.</p>
      <ul className="flex flex-col divide-y divide-line">
        {items.map((b) => (
          <li key={b.id} className="flex flex-col gap-2 py-2" data-testid="quarantine-row">
            <p className="text-[13.5px] text-ink">{b.reasonText || b.reasonCode}</p>
            <p className="text-[12.5px] text-ink-3">{b.kind === "RETURN" ? "Sales return taken" : "Billed"} {formatInstantInZone(b.issuedAt, ZONE)}</p>
            {canManage && (
              <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
                {b.retryable && (
                  <Button variant="outline" size="sm" onClick={() => resolve.mutate({ id: b.id ?? "" })}>
                    {b.kind === "RETURN" ? "Post this return" : "Post this bill"}
                  </Button>
                )}
                <Input aria-label="Why it is set aside" placeholder="Why it is set aside" maxLength={300} value={why[b.id ?? ""] ?? ""} onChange={(e) => setWhy({ ...why, [b.id ?? ""]: e.target.value })} />
                <Button variant="ghost" size="sm" disabled={!why[b.id ?? ""]?.trim()} onClick={() => resolve.mutate({ id: b.id ?? "", resolution: why[b.id ?? ""] })}>
                  Set aside
                </Button>
              </div>
            )}
          </li>
        ))}
      </ul>
      {resolve.isError && <Callout tone="critical">{problemMessage(resolve.error, "Couldn't do that.")}</Callout>}
    </Card>
  );
}
