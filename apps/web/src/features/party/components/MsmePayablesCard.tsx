"use client";

import { Badge, Card, formatDate, formatMoney } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { useMsmePayables } from "../taxQueries";

/**
 * Open bills to micro and small suppliers against the legal payment limit (PTY-23). Hidden while the tenant setting is
 * off (the API answers 422) and for people who can't see outstanding.
 */
export function MsmePayablesCard() {
  const allowed = usePermissions().has("party.outstanding.view");
  const report = useMsmePayables(allowed);
  const r = report.data;
  if (!allowed || report.isPending || report.isError || !r || (r.bills ?? []).length === 0) return null;
  const late = (r.bills ?? []).filter((b) => b.overdue);
  return (
    <Card className="flex flex-col gap-2" data-testid="msme-payables">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-[13.5px] font-medium text-ink">Payments due to micro and small suppliers</p>
        <span className="text-[12.5px] text-ink-3" data-testid="msme-summary">{late.length === 0 ? "Nothing is late" : `${late.length} late · ${formatMoney(r.overdueTotal)}`}</span>
      </div>
      <ul className="flex flex-col divide-y divide-line text-[13px]">
        {(r.bills ?? []).slice(0, 8).map((b) => (
          <li key={b.docId} className="flex flex-wrap items-center justify-between gap-2 py-1.5" data-testid="msme-row">
            <span>{`${b.supplierName} · ${b.docNo} · pay by ${formatDate(b.legalDueDate)}`}</span>
            <span className="flex items-center gap-2">
              {b.overdue ? <Badge tint="red">{`${b.daysOverdue} days late`}</Badge> : <Badge tint="slate">On time</Badge>}
              <span className="font-mono tabular-nums">{formatMoney(b.openAmount)}</span>
            </span>
          </li>
        ))}
      </ul>
      {(r.notes ?? []).map((n) => <p key={n} className="text-[12px] text-ink-3">{n}</p>)}
    </Card>
  );
}
