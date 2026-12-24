"use client";

import { useState } from "react";
import Link from "next/link";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { DeliveryOrder, DeliveryRider } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Checkbox, Field, Input, PageHeader, Select, Skeleton, Textarea, formatMoney } from "@marunthagam/ui";
import { deliveryOrderForm, deliveryRiderForm, type DeliveryOrderValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useAddRider, useCreateOrder, useDeliveryBoard, useDeliveryQuote, useMoveOrder, useRiderActive, useSettle } from "../queries";
import { LinkShare } from "./LinkShare";

const STATUS: Record<string, string> = { NEW: "New", ASSIGNED: "Assigned", OUT: "Out for delivery", DELIVERED: "Delivered", FAILED: "Not delivered", CANCELLED: "Cancelled" };

/** /delivery (POS-18, DLV-01): home delivery orders, riders and the cash they hold. */
export function DeliveryScreen() {
  const permissions = usePermissions();
  const [picked, setPicked] = useState("");
  const first = useDeliveryBoard("");
  const branches = first.data?.branches ?? [];
  const branchId = picked || (branches[0]?.id ?? "");
  const board = useDeliveryBoard(branchId);
  const manage = permissions.has("sales.delivery.manage");
  const riders = board.data?.riders ?? [];
  const orders = board.data?.orders ?? [];

  if (!permissions.isPending && !permissions.has("sales.delivery.view")) return <Callout tone="critical">You don&rsquo;t have permission to see home deliveries.</Callout>;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title="Home delivery" description="Take orders, send riders and collect the cash." actions={permissions.has("sales.fleet.view") && <Link className="text-[13px] underline underline-offset-2" href="/delivery/fleet/">Fleet and riders</Link>} />
      {(first.isError || board.isError) && <Callout tone="critical">{problemMessage(first.error ?? board.error, "Couldn't load the deliveries.")}</Callout>}
      {first.isPending && <Skeleton className="h-32" />}
      {first.data && branches.length === 0 && <Callout tone="info">Add a branch before taking delivery orders.</Callout>}
      {branches.length > 1 && (
        <Field label="Branch">
          <Select value={branchId} onValueChange={setPicked} options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />
        </Field>
      )}
      {branchId && (
        <>
          {manage && <OrderForm key={branchId} branchId={branchId} />}
          <Card className="flex flex-col gap-2 p-4">
            <h2 className="text-[14px] font-medium text-ink">Orders</h2>
            {board.isPending && <Skeleton className="h-16" />}
            {board.data && orders.length === 0 && <p className="text-[12.5px] text-ink-3">No delivery orders yet.</p>}
            <ul className="flex flex-col divide-y divide-line">
              {orders.map((o) => (
                <OrderRow key={o.id} order={o} riders={riders} manage={manage} />
              ))}
            </ul>
          </Card>
          <Riders branchId={branchId} riders={riders} manage={manage} canSettle={permissions.has("sales.delivery.settle")} />
        </>
      )}
    </div>
  );
}

const EMPTY: DeliveryOrderValues = { billNo: "", customerName: "", phone: "", address: "", amount: "", cashOnDelivery: true, pincode: "" };

function OrderForm({ branchId }: { branchId: string }) {
  const create = useCreateOrder();
  const form = useForm<DeliveryOrderValues>({ resolver: zodResolver(deliveryOrderForm), defaultValues: EMPTY });
  const errors = form.formState.errors;
  const [error, setError] = useState<string | null>(null);
  const [pincode, amount] = form.watch(["pincode", "amount"]);
  const quote = useDeliveryQuote(branchId, pincode.trim(), amount.trim()).data;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await create.mutateAsync({ ...v, branchId, billNo: v.billNo || undefined, amount: v.amount || undefined, pincode: v.pincode || undefined });
      form.reset(EMPTY);
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <Card className="p-4">
      <form onSubmit={submit} noValidate className="flex flex-col gap-3" data-testid="delivery-form">
        <h2 className="text-[14px] font-medium text-ink">New order</h2>
        {error && <Callout tone="critical">{error}</Callout>}
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Customer name" error={errors.customerName?.message}>
            <Input maxLength={200} {...form.register("customerName")} />
          </Field>
          <Field label="Mobile number" error={errors.phone?.message}>
            <Input inputMode="numeric" maxLength={10} {...form.register("phone")} />
          </Field>
          <Field label="Bill number" hint="Takes the amount from the posted bill." error={errors.billNo?.message}>
            <Input maxLength={40} {...form.register("billNo")} />
          </Field>
          <Field label="Amount" hint="If there is no bill yet." error={errors.amount?.message}>
            <Input inputMode="decimal" {...form.register("amount")} />
          </Field>
        </div>
        <Field label="Address" error={errors.address?.message}>
          <Textarea rows={2} maxLength={500} {...form.register("address")} />
        </Field>
        <div className="grid items-end gap-3 sm:grid-cols-2">
          <Field label="PIN code" error={errors.pincode?.message}>
            <Input inputMode="numeric" maxLength={6} {...form.register("pincode")} />
          </Field>
          {quote && <p className="pb-2 text-[13px] text-ink-2" role="status">{!quote.zoneName ? "No delivery area has this PIN code." : Number(quote.charge) > 0 ? `${quote.zoneName}: put a delivery charge of ${formatMoney(quote.charge)} on the bill.` : `${quote.zoneName}: free delivery.`}</p>}
        </div>
        <label className="flex items-center gap-2 text-[13px] text-ink">
          <Controller control={form.control} name="cashOnDelivery" render={({ field }) => <Checkbox checked={field.value} onChange={(e) => field.onChange(e.target.checked)} />} />
          Cash on delivery
        </label>
        <div>
          <Button type="submit" size="sm" loading={create.isPending}>
            Take order
          </Button>
        </div>
      </form>
    </Card>
  );
}

function OrderRow({ order, riders, manage }: { order: DeliveryOrder; riders: DeliveryRider[]; manage: boolean }) {
  const move = useMoveOrder();
  const id = order.id ?? "";
  const status = order.status ?? "";
  const go = (to: string, riderId?: string) => move.mutate({ id, status: to, riderId });
  const assignable = status === "NEW" || status === "ASSIGNED" || status === "FAILED";
  return (
    <li className="flex flex-col gap-2 py-3" data-testid="delivery-row">
      <div className="flex flex-wrap items-center gap-2">
        <span className="min-w-0 flex-1 basis-48 text-[13.5px] text-ink">{`#${order.number} ${order.customerName} · ${formatMoney(order.amount)}${order.cashOnDelivery ? " cash" : ""}`}</span>
        <Badge tint={status === "FAILED" ? "red" : status === "DELIVERED" ? "green" : undefined}>{STATUS[status] ?? status}</Badge>
      </div>
      <p className="text-[12.5px] text-ink-3">{[order.phone, order.address, order.billNo, order.riderName && `Rider: ${order.riderName}`, order.zoneName && `${order.zoneName}, delivery charge ${formatMoney(order.deliveryCharge)}`].filter(Boolean).join(" · ")}</p>
      {move.isError && <Callout tone="critical">{problemMessage(move.error, "Couldn't update the order.")}</Callout>}
      {manage && (
        <div className="flex flex-wrap items-center gap-2">
          {assignable && (
            <div className="w-48">
              <Select
                aria-label={`Rider for order ${order.number}`}
                value={status === "ASSIGNED" ? (order.riderId ?? "") : ""}
                onValueChange={(riderId) => go("ASSIGNED", riderId)}
                placeholder="Assign a rider"
                options={riders.filter((r) => r.active).map((r) => ({ value: r.id ?? "", label: `${r.name ?? ""}${r.onShift === false ? " (off shift)" : ""}` }))}
              />
            </div>
          )}
          {status === "ASSIGNED" && (
            <Button size="sm" onClick={() => go("OUT")}>
              Out for delivery
            </Button>
          )}
          {status === "OUT" && (
            <>
              <Button size="sm" onClick={() => go("DELIVERED")}>
                Delivered
              </Button>
              <Button size="sm" variant="outline" onClick={() => go("FAILED")}>
                Not delivered
              </Button>
            </>
          )}
          {assignable && (
            <Button size="sm" variant="ghost" onClick={() => go("CANCELLED")}>
              Cancel order
            </Button>
          )}
          {status !== "DELIVERED" && status !== "CANCELLED" && <LinkShare kind="order" id={id} label="Tracking link" message="Follow your order here:" />}
        </div>
      )}
    </li>
  );
}

function Riders({ branchId, riders, manage, canSettle }: { branchId: string; riders: DeliveryRider[]; manage: boolean; canSettle: boolean }) {
  const add = useAddRider();
  const toggle = useRiderActive();
  const settle = useSettle();
  // One key per figure shown, so a second press never settles twice.
  const [keys, setKeys] = useState<Record<string, string>>({});
  const form = useForm<{ name: string; phone: string }>({ resolver: zodResolver(deliveryRiderForm), defaultValues: { name: "", phone: "" } });
  const errors = form.formState.errors;
  const submit = form.handleSubmit((v) => add.mutate({ ...v, branchId }, { onSuccess: () => form.reset() }));
  const take = (r: DeliveryRider) => {
    const slot = `${r.id}:${r.cashHeld}`;
    const key = keys[slot] ?? crypto.randomUUID();
    setKeys({ ...keys, [slot]: key });
    settle.mutate({ riderId: r.id ?? "", amount: r.cashHeld ?? "0", key });
  };
  const failed = add.error ?? toggle.error ?? settle.error;
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="delivery-riders">
      <h2 className="text-[14px] font-medium text-ink">Riders</h2>
      {failed ? <Callout tone="critical">{problemMessage(failed, "Couldn't update the riders.")}</Callout> : null}
      {riders.length === 0 && <p className="text-[12.5px] text-ink-3">No riders yet.</p>}
      <ul className="flex flex-col divide-y divide-line">
        {riders.map((r) => (
          <li key={r.id} className="flex flex-wrap items-center gap-2 py-2">
            <span className="min-w-0 flex-1 basis-40 text-[13.5px] text-ink">{`${r.name} · ${r.phone}${r.active ? "" : " · off"}`}</span>
            <span className="text-[12.5px] text-ink-3">{`Holds ${formatMoney(r.cashHeld)}`}</span>
            {canSettle && Number(r.cashHeld) > 0 && (
              <Button size="sm" loading={settle.isPending} onClick={() => take(r)} aria-label={`Take cash from ${r.name}`}>
                Take cash
              </Button>
            )}
            {manage && (
              <Button size="sm" variant="ghost" onClick={() => toggle.mutate({ id: r.id ?? "", active: !r.active })}>
                {r.active ? "Switch off" : "Switch on"}
              </Button>
            )}
            {manage && r.active && <LinkShare kind="rider" id={r.id ?? ""} label="Location link" message="Share your location during deliveries here. Earlier links no longer work:" />}
          </li>
        ))}
      </ul>
      {manage && (
        <form onSubmit={submit} noValidate className="flex flex-col gap-2 sm:flex-row sm:items-start">
          <Field label="Rider name" error={errors.name?.message}>
            <Input maxLength={100} {...form.register("name")} />
          </Field>
          <Field label="Rider mobile" error={errors.phone?.message}>
            <Input inputMode="numeric" maxLength={10} {...form.register("phone")} />
          </Field>
          <Button type="submit" size="sm" variant="outline" loading={add.isPending} className="sm:mt-6">
            Add rider
          </Button>
        </form>
      )}
    </Card>
  );
}
