"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { MembershipPlan } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Checkbox, DataTable, DatePicker, Field, Input, PageHeader, Select, formatDate, formatMoney } from "@marunthagam/ui";
import { membershipPlanForm, type MembershipPlanValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { indiaToday } from "@/features/platform/utils";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { CustomerPick, type PickedCustomer } from "./CustomerPick";

/** /crm/memberships (CRM-08): paid plans and the customers on them. */
export function MembershipsScreen() {
  const manage = usePermissions().has("crm.membership.manage");
  const qc = useQueryClient();
  const book = useQuery({ queryKey: keys.memberships, queryFn: () => api.get("/api/v1/crm/memberships") });
  const cancel = useMutation({
    mutationFn: (id: string) => api.post("/api/v1/crm/memberships/{id}/cancel", { params: { id } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.memberships }),
  });
  const plans = book.data?.plans ?? [];
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="CRM" title="Memberships" description="The counter offers the member discount. The fee is recorded here only: enter the receipt in the cash book." />
      {book.isError && <Callout tone="critical">{problemMessage(book.error, "Couldn't load the memberships.")}</Callout>}
      {cancel.isError && <Callout tone="critical">{problemMessage(cancel.error, "Couldn't cancel the membership.")}</Callout>}
      {manage && <PlanForm />}
      <DataTable
        label="Plans"
        rows={plans}
        getKey={(r) => r.id ?? ""}
        loading={book.isPending}
        emptyTitle="No plans yet."
        columns={[
          { key: "name", header: "Plan", cell: (r) => r.name },
          { key: "fee", header: "Fee", numeric: true, cell: (r) => formatMoney(r.fee ?? "0") },
          { key: "days", header: "Days", numeric: true, cell: (r) => r.validityDays },
          { key: "benefits", header: "Benefits", cell: (r) => [`${r.discountPercent}% off`, r.freeDelivery ? "free delivery" : ""].filter(Boolean).join(", ") },
        ]}
      />
      {manage && plans.length > 0 && <JoinForm plans={plans} />}
      <DataTable
        label="Members"
        rows={book.data?.members ?? []}
        getKey={(r) => r.id ?? ""}
        loading={book.isPending}
        emptyTitle="No members yet."
        columns={[
          { key: "customer", header: "Customer", cell: (r) => r.customer },
          { key: "plan", header: "Plan", cell: (r) => r.planName },
          { key: "from", header: "From", cell: (r) => (r.startsOn ? formatDate(r.startsOn) : "") },
          { key: "to", header: "To", cell: (r) => (r.endsOn ? formatDate(r.endsOn) : "") },
          {
            key: "state",
            header: "",
            cell: (r) =>
              r.status === "CANCELLED" ? (
                <Badge tint="red">Cancelled</Badge>
              ) : (r.endsOn ?? "") < indiaToday() ? (
                <Badge>Ended</Badge>
              ) : manage ? (
                <Button size="sm" variant="ghost" onClick={() => cancel.mutate(r.id ?? "")}>
                  Cancel
                </Button>
              ) : (
                <Badge tint="green">Active</Badge>
              ),
          },
        ]}
      />
    </div>
  );
}

function PlanForm() {
  const qc = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const [planId, setPlanId] = useState(() => crypto.randomUUID());
  const form = useForm<MembershipPlanValues>({ resolver: zodResolver(membershipPlanForm), defaultValues: { name: "", fee: "", validityDays: "365", discountPercent: "0", freeDelivery: false } });
  const save = useMutation({
    mutationFn: (v: MembershipPlanValues) => api.post("/api/v1/crm/memberships/plans", { body: { ...v, id: planId, validityDays: Number(v.validityDays), active: true, version: -1 } satisfies Omit<MembershipPlan, "id"> & { id: string } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.memberships }),
  });
  const errors = form.formState.errors;
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await save.mutateAsync(v);
      setPlanId(crypto.randomUUID());
      form.reset();
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });
  return (
    <Card className="p-4">
      <form noValidate onSubmit={submit} className="grid gap-3 sm:grid-cols-4" data-testid="plan-form">
        {error && <Callout tone="critical">{error}</Callout>}
        <Field label="Plan name" error={errors.name?.message}>
          <Input maxLength={100} {...form.register("name")} />
        </Field>
        <Field label="Fee" error={errors.fee?.message}>
          <Input inputMode="decimal" {...form.register("fee")} />
        </Field>
        <Field label="Valid for (days)" error={errors.validityDays?.message}>
          <Input inputMode="numeric" {...form.register("validityDays")} />
        </Field>
        <Field label="Discount %" error={errors.discountPercent?.message}>
          <Input inputMode="decimal" {...form.register("discountPercent")} />
        </Field>
        <label className="flex items-center gap-2 text-[13.5px] text-ink">
          <Checkbox {...form.register("freeDelivery")} />
          Free delivery
        </label>
        <div>
          <Button type="submit" size="sm" loading={save.isPending}>
            Add plan
          </Button>
        </div>
      </form>
    </Card>
  );
}

function JoinForm({ plans }: { plans: MembershipPlan[] }) {
  const qc = useQueryClient();
  const [customer, setCustomer] = useState<PickedCustomer | null>(null);
  const [planId, setPlanId] = useState("");
  const [startsOn, setStartsOn] = useState(() => indiaToday());
  const [memberId, setMemberId] = useState(() => crypto.randomUUID());
  const join = useMutation({
    mutationFn: () => api.post("/api/v1/crm/memberships", { body: { id: memberId, partyId: customer?.id ?? "", planId, startsOn } }),
    onSuccess: () => {
      setMemberId(crypto.randomUUID());
      setCustomer(null);
      return qc.invalidateQueries({ queryKey: keys.memberships });
    },
  });
  return (
    <Card className="flex flex-col gap-3 p-4">
      <h2 className="text-[14px] font-medium text-ink">Add a member</h2>
      {join.isError && <Callout tone="critical">{problemMessage(join.error, "Couldn't add the member.")}</Callout>}
      <CustomerPick picked={customer} onPick={setCustomer} />
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="Plan">
          <Select value={planId} onValueChange={setPlanId} placeholder="Choose" options={plans.filter((p) => p.active).map((p) => ({ value: p.id ?? "", label: p.name ?? "" }))} />
        </Field>
        <Field label="Starts on">
          <DatePicker value={startsOn} onChange={setStartsOn} />
        </Field>
        <div className="self-end">
          <Button type="button" size="sm" loading={join.isPending} disabled={!customer || !planId || !startsOn} onClick={() => join.mutate()}>
            Add member
          </Button>
        </div>
      </div>
    </Card>
  );
}
