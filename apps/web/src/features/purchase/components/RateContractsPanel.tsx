"use client";

import { useRef, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Button, Callout, Card, DatePicker, Field, Input, Skeleton, formatDate, isoDateInZone } from "@marunthagam/ui";
import { rateContractForm, type RateContractForm } from "@marunthagam/validation";
import { searchTerm } from "@/features/catalog/utils";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useAddRateContract, useMedicineSearch, useRateContracts, useRemoveRateContract } from "../entryQueries";
import { SearchPicker } from "./SearchPicker";

const blank = (s: string) => (s.trim() === "" ? undefined : s.trim());
// A contract starts today unless the person says otherwise.
const empty = (): RateContractForm => ({ itemId: "", itemName: "", agreedRate: "", discountPct: "", schemeBuy: "", schemeFree: "", creditDays: "", validFrom: isoDateInZone("Asia/Kolkata"), validTo: "" });

/** What this supplier agreed per medicine and between which dates (PTY-14). Purchase entry flags lines that break it. */
export function RateContractsPanel({ supplierId }: { supplierId: string }) {
  const permissions = usePermissions();
  const list = useRateContracts(supplierId);
  const add = useAddRateContract(supplierId);
  const remove = useRemoveRateContract(supplierId);
  const [open, setOpen] = useState(false);
  const [text, setText] = useState("");
  const q = searchTerm(useDebouncedValue(text));
  const medicines = useMedicineSearch(q);
  const picker = useRef<HTMLInputElement | null>(null);
  const form = useForm<RateContractForm>({ resolver: zodResolver(rateContractForm), defaultValues: empty() });
  const { errors } = form.formState;
  const canManage = permissions.has("purchase.ratecontract.manage");
  if (!permissions.has("purchase.ratecontract.view")) return null;

  const onSubmit = form.handleSubmit(async (v) => {
    try {
      await add.mutateAsync({ itemId: v.itemId, agreedRate: blank(v.agreedRate), discountPct: blank(v.discountPct), schemeBuy: blank(v.schemeBuy), schemeFree: blank(v.schemeFree), creditDays: v.creditDays === "" ? undefined : Number(v.creditDays), validFrom: v.validFrom, validTo: blank(v.validTo) });
      form.reset(empty());
      setOpen(false);
    } catch {
      /* shown from add.error */
    }
  });

  return (
    <Card className="flex flex-col gap-3" data-testid="rate-contracts">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[14px] font-medium text-ink">Rate contracts with this supplier</h2>
        {canManage && !open && <Button type="button" variant="outline" size="sm" onClick={() => setOpen(true)} data-testid="contract-add">Add a contract</Button>}
      </div>
      {(remove.isError || list.isError) && <Callout tone="critical">{problemMessage(remove.error ?? list.error, "Couldn't complete that.")}</Callout>}
      {list.isPending ? <Skeleton className="h-10" /> : (list.data ?? []).length === 0 ? (
        <p className="text-[13px] text-ink-3">No contract. Lines are not compared with any terms.</p>
      ) : (
        <ul className="flex flex-col divide-y divide-line">
          {(list.data ?? []).map((c) => (
            <li key={c.id} className="flex flex-wrap items-center justify-between gap-2 py-2" data-testid="contract-row">
              <span className="min-w-0 text-[13px] text-ink">
                <span className="font-medium">{c.itemName}</span>
                {` · ${[c.agreedRate && `rate ${c.agreedRate}`, c.discountPct && c.discountPct !== "0" && `${c.discountPct}% off`, c.schemeBuy && `${c.schemeBuy} + ${c.schemeFree} free`, c.creditDays != null && `${c.creditDays} days credit`].filter(Boolean).join(", ")} · ${formatDate(c.validFrom ?? "")}${c.validTo ? ` to ${formatDate(c.validTo)}` : " onwards"}`}
              </span>
              {canManage && <Button type="button" variant="ghost" size="sm" loading={remove.isPending} onClick={() => remove.mutate({ id: c.id ?? "", version: c.version ?? 0 })}>Remove</Button>}
            </li>
          ))}
        </ul>
      )}
      {open && (
        <div className="flex flex-col gap-3 border-t border-line pt-3">
          {add.isError && <Callout tone="critical"><span data-testid="contract-error">{problemMessage(add.error, "Couldn't save the contract.")}</span></Callout>}
          {form.watch("itemId") ? (
            <p className="text-[13.5px] font-medium text-ink">{form.watch("itemName")} <Button type="button" variant="ghost" size="sm" onClick={() => form.setValue("itemId", "")}>Change</Button></p>
          ) : (
            <SearchPicker label="Medicine" placeholder="Search a medicine" testId="contract-medicine" text={text} onTextChange={setText} hits={q ? medicines.data?.items?.map((i) => ({ id: i.id ?? "", title: i.name ?? "", code: i.code, detail: i.manufacturerName })) : undefined} searching={medicines.isFetching} active={Boolean(q)} error={null} emptyText="No active medicine matches." emptyAdd="medicine" fieldError={errors.itemId?.message} inputRef={picker}
              onPick={(id) => { form.setValue("itemId", id, { shouldValidate: true }); form.setValue("itemName", medicines.data?.items?.find((i) => i.id === id)?.name ?? ""); setText(""); }} />
          )}
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            <Field label="Agreed rate (PTR)" optional error={errors.agreedRate?.message}><Input inputMode="decimal" {...form.register("agreedRate")} /></Field>
            <Field label="Discount %" optional error={errors.discountPct?.message}><Input inputMode="decimal" {...form.register("discountPct")} /></Field>
            <Field label="Scheme: buy" optional error={errors.schemeBuy?.message}><Input inputMode="decimal" {...form.register("schemeBuy")} /></Field>
            <Field label="Scheme: free" optional error={errors.schemeFree?.message}><Input inputMode="decimal" {...form.register("schemeFree")} /></Field>
            <Field label="Credit days" optional error={errors.creditDays?.message}><Input inputMode="numeric" {...form.register("creditDays")} /></Field>
            <Field label="Valid from" error={errors.validFrom?.message}><Controller control={form.control} name="validFrom" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} />} /></Field>
            <Field label="Valid to" optional error={errors.validTo?.message}><Controller control={form.control} name="validTo" render={({ field }) => <DatePicker value={field.value} onChange={field.onChange} />} /></Field>
          </div>
          <div className="flex gap-2">
            <Button type="button" loading={add.isPending} onClick={() => void onSubmit()} data-testid="contract-save">Save contract</Button>
            <Button type="button" variant="outline" onClick={() => { form.reset(empty()); setOpen(false); }}>Cancel</Button>
          </div>
        </div>
      )}
    </Card>
  );
}
