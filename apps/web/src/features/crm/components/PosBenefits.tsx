"use client";

import { useQuery } from "@tanstack/react-query";
import { Button } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { pointsDiscount } from "../benefits";

export type AppliedBenefit = { pct: string; memberPct: string; points?: { id: string; offered: number; minimum: number; value: string; before: string } };

/** The chosen customer's membership and points at the counter (CRM-08, PTY-08). Both go on as the bill discount. */
export function PosBenefits({ partyId, discount, total, applied, onApply }: { partyId: string; discount: string; total: string | undefined; applied: AppliedBenefit | null; onApply: (benefit: AppliedBenefit) => void }) {
  const allowed = usePermissions().has("crm.loyalty.view");
  const { data } = useQuery({ queryKey: keys.customerBenefits(partyId), queryFn: () => api.get("/api/v1/crm/customers/{partyId}/benefits", { params: { partyId } }), enabled: allowed && Boolean(partyId) });
  if (!partyId || !data) return null;
  const memberPct = data.discountPercent && Number(data.discountPercent) > 0 ? data.discountPercent : "";
  const balance = data.points ?? 0;
  const offer = data.loyaltyEnabled && total && !applied?.points && balance >= (data.minRedeemPoints ?? 0) ? pointsDiscount(balance, data.pointValue, total, discount) : null;
  if (!data.planName && !data.loyaltyEnabled) return null;
  return (
    <div className="flex flex-col gap-1.5 text-[12.5px] text-ink-3" data-testid="pos-benefits">
      {data.planName && (
        <p>
          Member: <span className="text-ink">{data.planName}</span>
          {data.freeDelivery ? " · free delivery, don't charge it" : ""}
        </p>
      )}
      {memberPct && discount !== memberPct && !applied?.points && (
        <Button type="button" size="sm" variant="outline" onClick={() => onApply({ pct: memberPct, memberPct })}>
          Give {memberPct}% member discount
        </Button>
      )}
      {data.loyaltyEnabled && <p>{balance} loyalty points{applied?.points ? " · used on this bill" : ""}</p>}
      {offer && offer.points >= (data.minRedeemPoints ?? 0) && (
        <Button
          type="button"
          size="sm"
          variant="outline"
          onClick={() => onApply({ pct: offer.pct, memberPct: discount, points: { id: crypto.randomUUID(), offered: offer.points, minimum: data.minRedeemPoints ?? 0, value: data.pointValue ?? "0", before: total! } })}
        >
          Use {offer.points} points
        </Button>
      )}
    </div>
  );
}
