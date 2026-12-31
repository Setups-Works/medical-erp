"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Badge, Button, Callout, Card, DatePicker, Field, Input, Select, formatDate, formatMoney } from "@marunthagam/ui";
import { commissionForm, type CommissionValues } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { applyApiError, problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";

const OTHER = "OTHER";

/** RPT-21: post a period's commission to the books, or cancel it with a reversal. */
export function CommissionVouchers() {
  const permissions = usePermissions();
  const qc = useQueryClient();
  const mayPost = permissions.has("accounting.commission.post");
  const [error, setError] = useState<string | null>(null);
  const [voucherId, setVoucherId] = useState(() => crypto.randomUUID());
  const data = useQuery({ queryKey: keys.commissionVouchers, queryFn: () => api.get("/api/v1/accounting/commission-vouchers") });
  const refresh = () => qc.invalidateQueries({ queryKey: keys.commissionVouchers });
  const post = useMutation({
    mutationFn: (v: CommissionValues) => {
      const salesman = v.payeeType === "SALESMAN";
      const side = salesman ? "SALES" : v.side;
      // Sales figures of a listed payee come from the server; purchase figures are typed.
      const computed = salesman || (Boolean(v.agentId) && side === "SALES");
      return api.post("/api/v1/accounting/commission-vouchers", {
        body: { id: voucherId, payeeType: v.payeeType, salesmanId: salesman ? v.salesmanId : undefined, agentId: salesman ? undefined : v.agentId || undefined, agentName: salesman || v.agentId ? undefined : v.agentName, from: v.from, to: v.to, baseAmount: computed ? undefined : v.baseAmount, percent: computed ? undefined : v.percent, side },
      });
    },
    onSettled: refresh,
  });
  const cancel = useMutation({
    mutationFn: (id: string) => api.post("/api/v1/accounting/commission-vouchers/{id}/cancel", { params: { id }, body: { reason: "Cancelled from the register" } }),
    onSettled: refresh,
  });
  const form = useForm<CommissionValues>({ resolver: zodResolver(commissionForm), defaultValues: { payeeType: "SALESMAN", side: "SALES", salesmanId: "", agentId: "", agentName: "", from: "", to: "", baseAmount: "", percent: "" } });
  const errors = form.formState.errors;
  const type = form.watch("payeeType");
  const agentId = form.watch("agentId");
  const purchase = form.watch("side") === "PURCHASE";
  const payees = (kind: "SALESMAN" | "AGENT") => (data.data?.payees ?? []).filter((p) => p.payeeType === kind).map((p) => ({ value: p.id ?? "", label: p.percent ? `${p.name} (${p.percent}%)` : (p.name ?? "") }));
  const submit = form.handleSubmit(async (v) => {
    setError(null);
    try {
      await post.mutateAsync(v);
      setVoucherId(crypto.randomUUID());
      form.reset();
    } catch (e) {
      setError(applyApiError(e, form.setError));
    }
  });

  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="commission-vouchers">
      <h2 className="text-[14px] font-medium text-ink">Commission vouchers</h2>
      {data.isError && <Callout tone="critical">{problemMessage(data.error, "Couldn't load the vouchers.")}</Callout>}
      {cancel.isError && <Callout tone="critical">{problemMessage(cancel.error, "Couldn't cancel the voucher.")}</Callout>}
      {mayPost && (
        <form onSubmit={submit} noValidate className="grid gap-3 sm:grid-cols-3">
          {error && <Callout tone="critical">{error}</Callout>}
          <Field label="Paid to">
            <Controller control={form.control} name="payeeType" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={[{ value: "SALESMAN", label: "Salesman" }, { value: "AGENT", label: "Agent" }]} />} />
          </Field>
          {type === "SALESMAN" ? (
            <Field label="Salesman" error={errors.salesmanId?.message}>
              <Controller control={form.control} name="salesmanId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose" options={payees("SALESMAN")} />} />
            </Field>
          ) : (
            <>
              <Field label="Agent">
                <Controller control={form.control} name="agentId" render={({ field }) => <Select value={field.value || OTHER} onValueChange={(v) => field.onChange(v === OTHER ? "" : v)} options={[{ value: OTHER, label: "Not on the list" }, ...payees("AGENT")]} />} />
              </Field>
              <Field label="Commission on">
                <Controller control={form.control} name="side" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={[{ value: "SALES", label: "Sales" }, { value: "PURCHASE", label: "Purchases" }]} />} />
              </Field>
              {!agentId && (
                <Field label="Agent name" error={errors.agentName?.message}>
                  <Input maxLength={100} {...form.register("agentName")} />
                </Field>
              )}
              {(!agentId || purchase) && (
                <>
                  <Field label={purchase ? "Purchase amount" : "Sales amount"} error={errors.baseAmount?.message}>
                    <Input inputMode="decimal" {...form.register("baseAmount")} />
                  </Field>
                  <Field label="Commission %" error={errors.percent?.message}>
                    <Input inputMode="decimal" {...form.register("percent")} />
                  </Field>
                </>
              )}
            </>
          )}
          <Field label="Period from" error={errors.from?.message}>
            <Controller control={form.control} name="from" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} />} />
          </Field>
          <Field label="Period to" error={errors.to?.message}>
            <Controller control={form.control} name="to" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} />} />
          </Field>
          <div className="self-end">
            <Button type="submit" size="sm" loading={post.isPending}>
              Post voucher
            </Button>
          </div>
        </form>
      )}
      {data.data && (data.data.items ?? []).length === 0 && <p className="text-[12.5px] text-ink-3">No commission voucher has been posted.</p>}
      <ul className="flex flex-col divide-y divide-line">
        {(data.data?.items ?? []).map((v) => (
          <li key={v.id} className="flex flex-wrap items-center gap-2 py-2 text-[12.5px]">
            <span className="min-w-0 flex-1 text-ink">
              #{v.number} · {v.payeeName}{v.side === "PURCHASE" && " (purchases)"} · {v.from && formatDate(v.from)} to {v.to && formatDate(v.to)}
            </span>
            <span className="text-ink-3">
              {formatMoney(v.commission ?? "0")} less TDS {formatMoney(v.tdsAmount ?? "0")}
            </span>
            {v.status === "CANCELLED" ? <Badge tint="red">Cancelled</Badge> : mayPost && (
              <Button size="sm" variant="ghost" onClick={() => cancel.mutate(v.id ?? "")}>
                Cancel
              </Button>
            )}
          </li>
        ))}
      </ul>
    </Card>
  );
}
