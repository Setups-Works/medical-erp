"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { toast } from "sonner";
import { Badge, Button, Callout, DataTable, Dialog, DialogContent, Field, Input, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { withdrawOrderForm, type WithdrawOrderValues } from "@marunthagam/validation";
import { formatDateTime } from "@/features/reports/utils";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useFieldVisit, useWithdrawFieldOrder } from "../queries";
import { fieldOrderStatus } from "../utils";

export function VisitDialog({ id, onClose }: { id: string | null; onClose: () => void }) {
  return (
    <Dialog open={id !== null} onOpenChange={(o) => !o && onClose()}>
      {id && <VisitView key={id} id={id} onClose={onClose} />}
    </Dialog>
  );
}

function VisitView({ id, onClose }: { id: string; onClose: () => void }) {
  const visit = useFieldVisit(id);
  const [withdrawing, setWithdrawing] = useState(false);
  const v = visit.data;
  const o = v?.order;
  const status = fieldOrderStatus(o?.status);
  return (
    <DialogContent
      title={v?.customerName ?? "Visit"}
      description={v ? [v.salesmanName, v.visitedAt && formatDateTime(v.visitedAt), v.takenOffline && "taken without a connection"].filter(Boolean).join(" · ") : undefined}
      footer={
        <>
          {v?.canWithdraw && !withdrawing && (
            <Button variant="outline" onClick={() => setWithdrawing(true)} data-testid="field-withdraw">
              Withdraw order
            </Button>
          )}
          <Button variant="outline" onClick={onClose}>
            Close
          </Button>
        </>
      }
    >
      {visit.isError ? (
        <Callout tone="critical">{problemMessage(visit.error, "Couldn't load the visit.")}</Callout>
      ) : !v ? (
        <Skeleton className="h-32" />
      ) : (
        <div className="flex flex-col gap-4" data-testid="field-visit-detail">
          {o ? (
            <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink-2">
              <span className="font-mono">{o.orderNo}</span>
              <Badge tint={status.tint}>{status.label}</Badge>
              {o.expectedDate && <span>{`needed by ${formatDate(o.expectedDate)}`}</span>}
              {o.reason && <span>{o.reason}</span>}
            </p>
          ) : (
            <p className="text-[14px] text-ink">{v.outcomeLabel}</p>
          )}
          {withdrawing && <WithdrawForm id={id} onDone={() => setWithdrawing(false)} />}
          {o && (
            <>
              <DataTable
                label="Medicines"
                rows={o.lines ?? []}
                getKey={(l) => `${l.code}-${l.name}`}
                emptyTitle="No medicines."
                columns={[
                  { key: "name", header: "Medicine", cell: (l) => l.name },
                  { key: "qty", header: "Qty", numeric: true, cell: (l) => l.qty },
                  { key: "free", header: "Free", numeric: true, cell: (l) => l.freeQty },
                  { key: "amount", header: "Amount", numeric: true, cell: (l) => (l.amount ? formatMoney(l.amount) : "") },
                ]}
              />
              <p className="text-right text-[14px] font-medium text-ink">
                Total before GST <span className="ml-2 font-mono tabular-nums">{o.total ? formatMoney(o.total) : ""}</span>
              </p>
            </>
          )}
          {v.notes && <p className="text-[13px] text-ink-3">{`Notes: ${v.notes}`}</p>}
        </div>
      )}
    </DialogContent>
  );
}

function WithdrawForm({ id, onDone }: { id: string; onDone: () => void }) {
  const withdraw = useWithdrawFieldOrder();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<WithdrawOrderValues>({ resolver: zodResolver(withdrawOrderForm), defaultValues: { reason: "" } });
  const submit = form.handleSubmit(async ({ reason }) => {
    setError(null);
    try {
      await withdraw.mutateAsync({ id, reason });
      toast.success("Order withdrawn.");
      onDone();
    } catch (e) {
      setError(applyApiError(e, form.setError, {}));
    }
  });
  return (
    <form noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-3">
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="Why are you taking it back?" error={form.formState.errors.reason?.message} required>
        <Input autoFocus {...form.register("reason")} data-testid="field-withdraw-reason" />
      </Field>
      <div className="flex gap-2">
        <Button type="submit" size="sm" variant="destructive" loading={withdraw.isPending} data-testid="field-withdraw-confirm">
          Withdraw
        </Button>
        <Button type="button" size="sm" variant="ghost" onClick={onDone} disabled={withdraw.isPending}>
          Keep it
        </Button>
      </div>
    </form>
  );
}
