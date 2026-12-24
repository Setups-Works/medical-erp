"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { toast } from "sonner";
import type { PortalOrder } from "@marunthagam/api-client";
import { Badge, Button, Callout, DataTable, Dialog, DialogContent, Field, Input, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { withdrawOrderForm, type WithdrawOrderValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { usePortalOrder, useSessionEnd, useWithdrawPortalOrder } from "../queries";
import { portalOrderStatus } from "../utils";

export function PortalOrderDialog({ id, distributor, onClose }: { id: string | null; distributor: string; onClose: () => void }) {
  return (
    <Dialog open={id !== null} onOpenChange={(o) => !o && onClose()}>
      {id && <OrderView key={id} id={id} distributor={distributor} onClose={onClose} />}
    </Dialog>
  );
}

function OrderView({ id, distributor, onClose }: { id: string; distributor: string; onClose: () => void }) {
  const order = usePortalOrder(id);
  const [withdrawing, setWithdrawing] = useState(false);
  useSessionEnd(order.error);
  const o = order.data;
  const status = portalOrderStatus(o?.status);
  return (
    <DialogContent
      title={o ? `Order ${o.orderNo}` : "Order"}
      description={o ? [o.orderDate && formatDate(o.orderDate), o.expectedDate && `needed by ${formatDate(o.expectedDate)}`].filter(Boolean).join(", ") : undefined}
      footer={
        <>
          {o?.canWithdraw && !withdrawing && (
            <Button variant="outline" onClick={() => setWithdrawing(true)} data-testid="portal-withdraw">
              Withdraw order
            </Button>
          )}
          <Button variant="outline" onClick={onClose}>
            Close
          </Button>
        </>
      }
    >
      {order.isError ? (
        <Callout tone="critical">{problemMessage(order.error, "Couldn't load the order.")}</Callout>
      ) : !o ? (
        <Skeleton className="h-40" />
      ) : (
        <div className="flex flex-col gap-4" data-testid="portal-order">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink-2">
            <Badge tint={status.tint}>{status.label}</Badge>
            {o.reason && <span>{o.reason}</span>}
          </p>
          {withdrawing && <WithdrawForm order={o} distributor={distributor} onDone={() => setWithdrawing(false)} />}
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
          {o.notes && <p className="text-[13px] text-ink-3">{`Notes: ${o.notes}`}</p>}
          <p className="text-right text-[14px] font-medium text-ink">
            Total before GST <span className="ml-2 font-mono tabular-nums">{o.total ? formatMoney(o.total) : ""}</span>
          </p>
        </div>
      )}
    </DialogContent>
  );
}

function WithdrawForm({ order, distributor, onDone }: { order: PortalOrder; distributor: string; onDone: () => void }) {
  const withdraw = useWithdrawPortalOrder();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<WithdrawOrderValues>({ resolver: zodResolver(withdrawOrderForm), defaultValues: { reason: "" } });
  const submit = form.handleSubmit(async ({ reason }) => {
    setError(null);
    try {
      await withdraw.mutateAsync({ id: order.id ?? "", reason });
      toast.success("Order withdrawn.");
      onDone();
    } catch (e) {
      setError(applyApiError(e, form.setError, {}));
    }
  });
  return (
    <form noValidate onSubmit={(e) => void submit(e)} className="flex flex-col gap-3">
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="Why are you taking it back?" hint={`${distributor} sees this.`} error={form.formState.errors.reason?.message} required>
        <Input autoFocus {...form.register("reason")} data-testid="portal-withdraw-reason" />
      </Field>
      <div className="flex gap-2">
        <Button type="submit" size="sm" variant="destructive" loading={withdraw.isPending} data-testid="portal-withdraw-confirm">
          Withdraw
        </Button>
        <Button type="button" size="sm" variant="ghost" onClick={onDone} disabled={withdraw.isPending}>
          Keep it
        </Button>
      </div>
    </form>
  );
}
