"use client";

import { useState } from "react";
import type { Plan } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, PageHeader, Skeleton, formatDate, formatMoney } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { usePlans } from "../planQueries";
import { usePlatformStaff } from "../session";
import { EDITIONS, PlanForm } from "./PlanForm";

const limits = (p: Plan) =>
  [
    [p.maxUsers, "users"],
    [p.maxBranches, "branches"],
    [p.maxDevices, "devices"],
    [p.maxInvoicesPerMonth, "bills a month"],
  ]
    .map(([n, what]) => `${n ?? "Unlimited"} ${what}`)
    .join(" · ");

/** /platform/plans (LIC-01): plans as data. Marunthagam staff only; the API checks platform.plan.manage on every call. */
export function PlansScreen() {
  const staff = usePlatformStaff();
  const allowed = staff?.permissions?.includes("platform.plan.manage") ?? false;
  const plans = usePlans(allowed);
  const [editing, setEditing] = useState<Plan | "new" | null>(null);
  const list = plans.data?.items ?? [];
  const header = (
    <PageHeader
      eyebrow="Platform"
      title="Plan catalogue"
      description="What Marunthagam sells: edition, limits, features, duration and list price."
      className="mb-0"
      actions={allowed ? <Button onClick={() => setEditing("new")} data-testid="plan-add">Add plan</Button> : undefined}
    />
  );

  if (!allowed) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see the plan catalogue.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4" data-testid="plans">
      {header}
      <FormSheet open={editing !== null} title={editing === "new" ? "Add plan" : "Edit plan"} onClose={() => setEditing(null)}>
        {editing !== null && <PlanForm plan={editing === "new" ? undefined : editing} onDone={() => setEditing(null)} />}
      </FormSheet>
      {plans.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void plans.refetch()}>Try again</Button>}>
          {problemMessage(plans.error, "Couldn't load the plans.")}
        </Callout>
      ) : plans.isPending ? (
        <Skeleton className="h-40" />
      ) : list.length === 0 ? (
        <EmptyState title="No plans yet." />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]">
          {list.map((p) => (
            <li key={p.id} className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3" data-testid="plan-row">
              <span className="min-w-0 flex-1 basis-52">
                <span className="block break-words font-medium text-ink">
                  {p.name} <span className="font-mono text-[12px] text-ink-3">{p.code}</span>
                </span>
                <span className="block text-[12.5px] text-ink-3">{`${EDITIONS.find((e) => e.value === p.edition)?.label ?? p.edition} · ${limits(p)}`}</span>
                <span className="block text-[12.5px] text-ink-3">
                  {`${p.durationMonths} months · ${p.graceDays} grace days · from ${formatDate(p.validFrom ?? "")}`}
                  {p.validTo ? ` to ${formatDate(p.validTo)}` : ""}
                </span>
              </span>
              <span className="font-mono tabular-nums text-ink">{formatMoney(p.listPrice)}</span>
              {!p.active && <Badge tint="amber">Switched off</Badge>}
              <Button variant="outline" size="sm" onClick={() => setEditing(p)} aria-label={`Edit ${p.name}`}>
                Edit
              </Button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
