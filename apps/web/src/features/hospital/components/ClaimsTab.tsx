"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { HospitalClaim } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, EmptyState, Field, Input, formatMoney, Skeleton } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useChangeClaim, useClaims } from "../queries";

const LABEL: Record<string, string> = { SUBMITTED: "Mark submitted", APPROVED: "Mark approved", REJECTED: "Mark rejected", SETTLED: "Mark settled" };

/** Claims on payers: what was claimed, approved and received (INT-13). */
export function ClaimsTab() {
  const claims = useClaims(true);
  if (claims.isError) return <Callout tone="critical">{problemMessage(claims.error, "Couldn’t load claims.")}</Callout>;
  if (!claims.data) return <Skeleton className="h-32" />;
  const items = claims.data.items ?? [];
  if (items.length === 0) return <EmptyState title="No claims yet. Start a claim from a discharged admission that has a payer." />;
  return <div className="flex flex-col gap-3">{items.map((c) => <Claim key={`${c.id}-${c.version}`} claim={c} />)}</div>;
}

function Claim({ claim }: { claim: HospitalClaim }) {
  const change = useChangeClaim();
  const [claimRef, setClaimRef] = useState(claim.claimRef ?? "");
  const [amount, setAmount] = useState("");
  const [error, setError] = useState<string | null>(null);
  const next = claim.next ?? [];
  const needsAmount = next.includes("APPROVED") || next.includes("SETTLED");
  const move = (status: string) => {
    setError(null);
    const needs = status === "APPROVED" || status === "SETTLED";
    if (needs && !/^\d{1,12}(\.\d{1,2})?$/.test(amount.trim())) return setError("Enter the amount.");
    change.mutate({ id: claim.id ?? "", version: claim.version ?? 0, body: { status, claimRef: claimRef.trim() || undefined, approved: status === "APPROVED" ? Number(amount) : undefined, settled: status === "SETTLED" ? Number(amount) : undefined } },
      { onSuccess: () => toast.success("Claim updated."), onError: (e) => setError(problemMessage(e, "Couldn’t update the claim.")) });
  };
  return (
    <Card className="flex flex-col gap-2 p-4" data-testid={`claim-${claim.ipNo}`}>
      <div className="flex flex-wrap items-center justify-between gap-2 text-[13px] text-ink-2"><span><span className="font-medium text-ink">{claim.ipNo}</span> · {claim.payerName}</span><Badge>{claim.status}</Badge></div>
      <p className="text-[13px] text-ink-2">Claimed {formatMoney(claim.claimed ?? "0")}{claim.approved ? <> · approved {formatMoney(claim.approved)}</> : null}{claim.settled ? <> · received {formatMoney(claim.settled)}</> : null}</p>
      {error && <Callout tone="critical">{error}</Callout>}
      {next.length > 0 && (
        <div className="flex flex-wrap items-end gap-2">
          <Field label="Claim reference"><Input value={claimRef} maxLength={60} onChange={(e) => setClaimRef(e.target.value)} /></Field>
          {needsAmount && <Field label="Amount"><Input inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} data-testid="claim-amount" /></Field>}
          {next.map((status) => <Button key={status} variant="outline" size="sm" loading={change.isPending} onClick={() => move(status)}>{LABEL[status] ?? status}</Button>)}
        </div>
      )}
    </Card>
  );
}
