"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Badge, Button, Callout, Field, Input, Select, Skeleton, formatMoney } from "@marunthagam/ui";
import { accountNameForm, ledgerOpeningForm, type AccountNameForm, type LedgerOpeningForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useAddGroup, useAddGroupLedger, useChart, useRenameAccount, useSetOpening } from "../booksQueries";

export type Target =
  | { do: "rename"; kind: "ledger" | "group"; id: string; name: string }
  | { do: "add-group" | "add-ledger"; id: string; name: string; nature: string }
  | { do: "opening"; id: string; name: string; amount: string; side: "DR" | "CR" | "" };

const TITLES = { rename: "Rename", "add-group": "Add a sub-group", "add-ledger": "Add a ledger", opening: "Opening balance" };

/** The chart of accounts created for the business (ACX-11, ACX-15): names can be changed, system records never removed. */
export function ChartSection({ title = "Chart of accounts" }: { title?: string }) {
  const permissions = usePermissions();
  const canView = permissions.has("accounting.books.view");
  const canRename = permissions.has("accounting.ledger.manage");
  const canOpen = permissions.has("accounting.opening.manage");
  const chart = useChart(canView);
  const [target, setTarget] = useState<Target | null>(null);

  if (!canView) return null;
  const groups = chart.data?.groups ?? [];
  const ledgers = chart.data?.ledgers ?? [];
  const known = new Set(groups.map((g) => g.id));
  const others = ledgers.filter((l) => !l.groupId || !known.has(l.groupId));

  const action = (label: string, t: Target) => (
    <Button type="button" variant="outline" size="sm" onClick={() => setTarget(t)} aria-label={`${label} ${t.name}`}>
      {label}
    </Button>
  );
  const rows = (list: typeof ledgers) => (
    <ul className="flex flex-col divide-y divide-line">
      {list.map((l) => (
        <li key={l.id} className="flex flex-wrap items-center gap-x-3 gap-y-1 py-1.5 pl-6 pr-3" data-testid="chart-ledger">
          <span className="min-w-0 flex-1 basis-40 truncate text-[13px] text-ink">{l.name}</span>
          {l.openingSide && (
            <span className="text-[12.5px] tabular-nums text-ink-3">{`Opening ${formatMoney(l.openingAmount ?? "0")} ${l.openingSide === "DR" ? "Dr" : "Cr"}`}</span>
          )}
          {canOpen && action("Opening balance of", { do: "opening", id: l.id ?? "", name: l.name ?? "", amount: l.openingSide ? (l.openingAmount ?? "0") : "0", side: (l.openingSide as "DR" | "CR" | undefined) ?? "" })}
          {canRename && action("Rename", { do: "rename", kind: "ledger", id: l.id ?? "", name: l.name ?? "" })}
        </li>
      ))}
    </ul>
  );

  return (
    <section aria-labelledby="chart-title" className="flex flex-col gap-2">
      <h2 id="chart-title" className="text-[14px] font-medium text-ink">
        {title}
      </h2>
      {chart.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void chart.refetch()}>Try again</Button>}>
          {problemMessage(chart.error, "Couldn't load the chart of accounts.")}
        </Callout>
      ) : chart.isPending ? (
        <Skeleton className="h-40" />
      ) : (
        <>
          <p className="text-[12.5px] text-ink-3">{`${groups.length} groups and ${ledgers.length} ledgers are ready. Open a group to see or rename what is in it. Ask your accountant to check the list.`}</p>
          <div className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="chart">
            {groups.map((g) => {
              const inside = ledgers.filter((l) => l.groupId === g.id);
              const parent = groups.find((p) => p.id === g.parentId)?.name;
              return (
                <details key={g.id} data-testid="chart-group">
                  <summary className="flex cursor-pointer flex-wrap items-center gap-2 px-4 py-2.5 text-[13.5px] text-ink">
                    <span className="font-medium">{g.name}</span>
                    {parent && <span className="text-[12px] text-ink-3">under {parent}</span>}
                    <Badge tint="slate">{inside.length + (g.partyLedgers ?? 0)}</Badge>
                  </summary>
                  <div className="flex flex-col gap-1 px-4 pb-3">
                    {canRename && (
                      <span className="flex flex-wrap gap-2">
                        {action("Rename", { do: "rename", kind: "group", id: g.id ?? "", name: g.name ?? "" })}
                        {action("Add a ledger to", { do: "add-ledger", id: g.id ?? "", name: g.name ?? "", nature: g.nature ?? "" })}
                        {action("Add a sub-group to", { do: "add-group", id: g.id ?? "", name: g.name ?? "", nature: g.nature ?? "" })}
                      </span>
                    )}
                    {inside.length > 0 && rows(inside)}
                    {!!g.partyLedgers && <p className="pl-6 text-[12.5px] text-ink-3">{`${g.partyLedgers} party ledger${g.partyLedgers === 1 ? "" : "s"}, named as on the supplier or customer.`}</p>}
                    {inside.length === 0 && !g.partyLedgers && <p className="pl-6 text-[12.5px] text-ink-3">No ledgers yet.</p>}
                  </div>
                </details>
              );
            })}
            {others.length > 0 && (
              <details data-testid="chart-group">
                <summary className="cursor-pointer px-4 py-2.5 text-[13.5px] font-medium text-ink">Other ledgers</summary>
                <div className="px-4 pb-3">{rows(others)}</div>
              </details>
            )}
          </div>
        </>
      )}
      <FormSheet open={target !== null} title={target ? TITLES[target.do] : ""} onClose={() => setTarget(null)}>
        {target?.do === "opening" && <OpeningForm target={target} onDone={() => setTarget(null)} />}
        {target && target.do !== "opening" && <NameForm target={target} onDone={() => setTarget(null)} />}
      </FormSheet>
    </section>
  );
}

export function NameForm({ target, onDone }: { target: Exclude<Target, { do: "opening" }>; onDone: () => void }) {
  const rename = useRenameAccount();
  const addGroup = useAddGroup();
  const addLedger = useAddGroupLedger();
  const save = target.do === "rename" ? rename : target.do === "add-group" ? addGroup : addLedger;
  const form = useForm<AccountNameForm>({ resolver: zodResolver(accountNameForm), defaultValues: { name: target.do === "rename" ? target.name : "" } });
  const onSubmit = form.handleSubmit(async ({ name }) => {
    try {
      if (target.do === "rename") await rename.mutateAsync({ kind: target.kind, id: target.id, name });
      else if (target.do === "add-group") await addGroup.mutateAsync({ parentId: target.id, name });
      else await addLedger.mutateAsync({ groupId: target.id, kind: target.nature, name });
      onDone();
    } catch {
      /* shown from save.error */
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
      {save.error && <Callout tone="critical">{problemMessage(save.error, "Couldn't save the name.")}</Callout>}
      {target.do !== "rename" && <p className="text-[13px] text-ink-2">Under {target.name}.</p>}
      <Field label="Name" error={form.formState.errors.name?.message} required>
        <Input {...form.register("name")} maxLength={120} autoFocus />
      </Field>
      <Button type="submit" className="self-start" loading={save.isPending}>
        Save
      </Button>
    </form>
  );
}

function OpeningForm({ target, onDone }: { target: Extract<Target, { do: "opening" }>; onDone: () => void }) {
  const save = useSetOpening();
  const form = useForm<LedgerOpeningForm>({ resolver: zodResolver(ledgerOpeningForm), defaultValues: { amount: target.amount, side: target.side } });
  const onSubmit = form.handleSubmit(async ({ amount, side }) => {
    try {
      await save.mutateAsync({ id: target.id, amount, side: side || undefined });
      onDone();
    } catch {
      /* shown from save.error */
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
      {save.error && <Callout tone="critical">{problemMessage(save.error, "Couldn't save the opening balance.")}</Callout>}
      <p className="text-[13px] text-ink-2">{target.name}: what it held on the books start date. Enter 0 to clear it.</p>
      <Field label="Amount" error={form.formState.errors.amount?.message} required>
        <Input {...form.register("amount")} inputMode="decimal" autoFocus />
      </Field>
      <Field label="Dr or Cr" error={form.formState.errors.side?.message}>
        <Controller
          control={form.control}
          name="side"
          render={({ field }) => <Select value={field.value} onValueChange={field.onChange} placeholder="Choose" options={[{ value: "DR", label: "Dr (debit)" }, { value: "CR", label: "Cr (credit)" }]} />}
        />
      </Field>
      <Button type="submit" className="self-start" loading={save.isPending}>
        Save
      </Button>
    </form>
  );
}
