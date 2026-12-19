"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Badge, Button, Callout, Field, Input, Skeleton } from "@meno/ui";
import { accountNameForm, type AccountNameForm } from "@meno/validation";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useChart, useRenameAccount } from "../booksQueries";

type Target = { kind: "ledger" | "group"; id: string; name: string };

/** The chart of accounts created for the business (ACX-11, ACX-15): names can be changed, system records never removed. */
export function ChartSection() {
  const permissions = usePermissions();
  const canView = permissions.has("accounting.books.view");
  const canRename = permissions.has("accounting.ledger.manage");
  const chart = useChart(canView);
  const [target, setTarget] = useState<Target | null>(null);

  if (!canView) return null;
  const groups = chart.data?.groups ?? [];
  const ledgers = chart.data?.ledgers ?? [];
  const known = new Set(groups.map((g) => g.id));
  const others = ledgers.filter((l) => !l.groupId || !known.has(l.groupId));

  const rename = (t: Target) =>
    canRename && (
      <Button type="button" variant="outline" size="sm" onClick={() => setTarget(t)} aria-label={`Rename ${t.name}`}>
        Rename
      </Button>
    );
  const rows = (list: typeof ledgers) => (
    <ul className="flex flex-col divide-y divide-line">
      {list.map((l) => (
        <li key={l.id} className="flex items-center gap-3 py-1.5 pl-6 pr-3" data-testid="chart-ledger">
          <span className="min-w-0 flex-1 truncate text-[13px] text-ink">{l.name}</span>
          {!l.party && rename({ kind: "ledger", id: l.id ?? "", name: l.name ?? "" })}
        </li>
      ))}
    </ul>
  );

  return (
    <section aria-labelledby="chart-title" className="flex flex-col gap-2">
      <h2 id="chart-title" className="text-[14px] font-medium text-ink">
        Chart of accounts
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
                    <Badge tint="slate">{inside.length}</Badge>
                  </summary>
                  <div className="flex flex-col gap-1 px-4 pb-3">
                    <span className="self-start">{rename({ kind: "group", id: g.id ?? "", name: g.name ?? "" })}</span>
                    {inside.length ? rows(inside) : <p className="pl-6 text-[12.5px] text-ink-3">No ledgers yet.</p>}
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
      <FormSheet open={target !== null} title="Rename" onClose={() => setTarget(null)}>
        {target && <RenameForm target={target} onDone={() => setTarget(null)} />}
      </FormSheet>
    </section>
  );
}

function RenameForm({ target, onDone }: { target: Target; onDone: () => void }) {
  const save = useRenameAccount();
  const form = useForm<AccountNameForm>({ resolver: zodResolver(accountNameForm), defaultValues: { name: target.name } });
  const onSubmit = form.handleSubmit(async ({ name }) => {
    try {
      await save.mutateAsync({ kind: target.kind, id: target.id, name });
      onDone();
    } catch {
      /* shown from save.error */
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
      {save.error && <Callout tone="critical">{problemMessage(save.error, "Couldn't save the name.")}</Callout>}
      <Field label="Name" error={form.formState.errors.name?.message} required>
        <Input {...form.register("name")} maxLength={120} autoFocus />
      </Field>
      <Button type="submit" className="self-start" loading={save.isPending}>
        Save name
      </Button>
    </form>
  );
}
