"use client";

import { useState } from "react";
import type { SubStockist, SubStockistSettlement } from "@marunthagam/api-client";
import { Badge, Button, DataList, formatDate, formatMoney, type DataColumn } from "@marunthagam/ui";
import { useCancelSettlement, useSubSettlements } from "../queries";
import { CancelDialog } from "./CancelDialog";
import { LoadError } from "./LoadError";
import { SettleDialog } from "./SettleDialog";

const period = (s: SubStockistSettlement) => `${formatDate(s.from)} – ${formatDate(s.to)}`;
const cancelled = (s: SubStockistSettlement) => s.status === "CANCELLED";

const COLUMNS: DataColumn<SubStockistSettlement>[] = [
  { id: "period", header: "Period", track: "minmax(0,1.6fr)", cell: (s) => <span className="tabular-nums text-ink">{period(s)}</span> },
  { id: "sales", header: "Their sales", track: "minmax(0,1fr)", cell: (s) => <span className="tabular-nums text-ink-2">{formatMoney(s.secondaryValue)}</span> },
  { id: "commission", header: "Commission", track: "minmax(0,1fr)", cell: (s) => <span className="tabular-nums text-ink">{formatMoney(s.commissionAmount)}</span> },
  { id: "claims", header: "Claims credited", track: "minmax(0,1fr)", cell: (s) => <span className="tabular-nums text-ink-2">{formatMoney(s.claimsCredited)}</span> },
  { id: "credit", header: "Credit note", track: "minmax(0,1fr)", cell: (s) => <span className="font-mono text-[13px] text-ink-2">{s.creditNoteNo ?? "—"}</span> },
  { id: "status", header: "Status", track: "100px", cell: (s) => <Badge tint={cancelled(s) ? "slate" : "green"}>{cancelled(s) ? "Cancelled" : "Settled"}</Badge> },
];

/** Settled periods. Choose one to cancel it. */
export function SettlementsTab({ subStockist, canManage }: { subStockist: SubStockist; canManage: boolean }) {
  const id = subStockist.id ?? "";
  const settlements = useSubSettlements(id);
  const cancel = useCancelSettlement(id);
  const [adding, setAdding] = useState(false);
  const [target, setTarget] = useState<SubStockistSettlement | null>(null);
  if (settlements.isError) return <LoadError error={settlements.error} what="the settlements" onRetry={() => void settlements.refetch()} />;
  return (
    <div className="flex flex-col gap-3">
      {canManage && (
        <Button className="self-start" onClick={() => setAdding(true)} data-testid="substockist-settle">
          Settle a period
        </Button>
      )}
      <DataList
        items={settlements.data ?? []}
        getKey={(s) => s.id ?? ""}
        columns={COLUMNS}
        stacked={(s) => (
          <>
            <span className="text-[13.5px] tabular-nums text-ink">{period(s)}</span>
            <span className="text-[12px] tabular-nums text-ink-3">
              Commission {formatMoney(s.commissionAmount)} · Claims {formatMoney(s.claimsCredited)}
              {cancelled(s) ? " · Cancelled" : ""}
            </span>
          </>
        )}
        onSelect={canManage ? (s) => !cancelled(s) && setTarget(s) : undefined}
        loading={settlements.isPending}
        emptyTitle="Nothing settled yet."
        data-testid="substockist-settlements"
      />
      {adding && <SettleDialog subStockist={subStockist} onClose={() => setAdding(false)} />}
      {target && (
        <CancelDialog
          title={`Cancel the settlement of ${period(target)}?`}
          pending={cancel.isPending}
          onClose={() => setTarget(null)}
          onConfirm={(reason) => cancel.mutateAsync({ settlementId: target.id ?? "", version: target.version ?? 0, reason })}
        />
      )}
    </div>
  );
}
