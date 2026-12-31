"use client";

import { Card } from "@marunthagam/ui";
import { useItemProfile } from "../addQueries";

/** The price and buying defaults saved with a medicine; nothing is shown when none were set. */
export function ItemDefaultsCard({ id }: { id: string }) {
  const profile = useItemProfile(id);
  const d = profile.data?.defaults;
  const pct = (v: string | null | undefined) => (v ? `${v}%` : null);
  const facts = d
    ? ([
        ["Purchase discount", pct(d.purchaseDiscountPct)],
        ["Usual sale discount", pct(d.saleDiscountPct)],
        ["Maximum discount", pct(d.maxDiscountPct)],
        ["Minimum mark-up", pct(d.minMarkupPct)],
        ["Maximum mark-up", pct(d.maxMarkupPct)],
        ["Commission", pct(d.commissionPct)],
        ["Lead time", d.leadTimeDays == null ? null : `${d.leadTimeDays} days`],
        ["Receives into", d.defaultInWarehouse?.name ?? null],
        ["Issues from", d.defaultOutWarehouse?.name ?? null],
        ["Preferred suppliers", (d.preferredSuppliers ?? []).map((s, i) => `${i + 1}. ${s.name}`).join(", ") || null],
      ] as const).filter(([, value]) => value)
    : [];
  if (facts.length === 0) return null;
  return (
    <Card className="flex flex-col gap-3" data-testid="item-defaults">
      <h2 className="text-[13.5px] font-medium text-ink">Price and buying defaults</h2>
      <dl className="grid gap-x-6 gap-y-3 sm:grid-cols-2 lg:grid-cols-3">
        {facts.map(([label, value]) => (
          <div key={label} className="min-w-0">
            <dt className="text-[12px] text-ink-3">{label}</dt>
            <dd className="mt-0.5 break-words text-[13.5px] text-ink">{value}</dd>
          </div>
        ))}
      </dl>
    </Card>
  );
}
