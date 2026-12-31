"use client";

import { useState } from "react";
import type { SubscriptionPlanChoice } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, PageHeader, Skeleton, formatDateLong } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { planSummary } from "@/features/onboarding/utils";
import { usePlanCatalogue, useStartTrial } from "../queries";
import { editionLabel, meterInfo, meterPercent } from "../utils";
import { LicenseActivation } from "./LicenseActivation";

const LEVEL = {
  OK: { text: "Fine", tint: "green" },
  WARN: { text: "Nearly full", tint: "amber" },
  REACHED: { text: "Limit reached", tint: "red" },
} as const;

/**
 * Subscription (/admin/subscription, PLT-14): the business's plan and trial, what it has used against each limit, the plans
 * on offer (switch while on a trial) and the license key. The owner needs subscription.plan.view; changing a plan needs
 * subscription.plan.manage. Every rule is the API's: this screen shows its answer and its reasons.
 */
export function SubscriptionScreen() {
  const permissions = usePermissions();
  const mayView = permissions.has("subscription.plan.view");
  const catalogue = usePlanCatalogue(mayView);
  const choose = useStartTrial();
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);

  const header = <PageHeader eyebrow="Administration" title="Subscription" description="Your plan, what you have used and the plans on offer." />;

  if (permissions.isPending || (mayView && catalogue.isPending)) {
    return (
      <div>
        {header}
        <div className="flex flex-col gap-3" aria-busy="true">
          <Skeleton className="h-28" />
          <Skeleton className="h-40" />
        </div>
      </div>
    );
  }
  if (!mayView) {
    return (
      <div>
        {header}
        <Callout tone="warning">Only the business owner can see the subscription. Ask the owner, or contact Marunthagam support.</Callout>
      </div>
    );
  }
  if (catalogue.isError) {
    return (
      <div>
        {header}
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void catalogue.refetch()}>Try again</Button>}>
          {problemMessage(catalogue.error, "Couldn't load your subscription.")}
        </Callout>
      </div>
    );
  }

  const data = catalogue.data;
  const current = data?.current ?? undefined;
  const plans = data?.plans ?? [];
  const days = data?.trial?.days ?? 0;

  const switchTo = async (p: SubscriptionPlanChoice) => {
    setError(null);
    setBusyId(p.id ?? null);
    try {
      await choose.mutateAsync({ planId: p.id ?? "", version: current?.version });
    } catch (e) {
      setError(problemMessage(e, "Couldn't change the plan."));
    } finally {
      setBusyId(null);
    }
  };

  return (
    <div className="flex flex-col gap-6">
      {header}

      <Card>
        <section className="flex flex-col gap-3" aria-labelledby="sub-plan-title" data-testid="sub-current">
          <h2 id="sub-plan-title" className="text-[15px] font-medium text-ink">Your plan</h2>
          {current ? (
            <>
              <div className="flex flex-wrap items-center gap-2">
                <span className="text-[17px] font-medium text-ink">{current.planName}</span>
                <Badge tint={current.ended ? "red" : current.trial ? "amber" : "green"}>{current.ended ? "Ended" : current.trial ? "Trial" : "Active"}</Badge>
                <span className="text-[13px] text-ink-3">{editionLabel(current.edition)}</span>
              </div>
              <p className="text-[13.5px] text-ink-2" data-testid="sub-dates">
                {current.startsOn ? formatDateLong(current.startsOn) : ""} to {current.endsOn ? formatDateLong(current.endsOn) : ""}
                {current.ended ? "" : ` · ${current.daysLeft} ${current.daysLeft === 1 ? "day" : "days"} left`}
              </p>
              {current.ended && <Callout tone="warning">Your plan has ended. Nothing is blocked yet; contact Marunthagam or enter a new license key below.</Callout>}
              {(current.features ?? []).length > 0 && <p className="text-[12.5px] text-ink-3">Includes: {(current.features ?? []).join(", ")}</p>}
            </>
          ) : (
            <p className="text-[13.5px] text-ink-2">{data?.trial?.enabled ? `No plan yet. Choose one below to start a ${days}-day free trial.` : "No plan yet. Enter a license key below or contact Marunthagam."}</p>
          )}
        </section>
      </Card>

      <Card>
        <section className="flex flex-col gap-4" aria-labelledby="sub-usage-title">
          <h2 id="sub-usage-title" className="text-[15px] font-medium text-ink">What you have used</h2>
          <ul className="flex flex-col gap-4">
            {(data?.meters ?? []).map((m) => {
              const info = meterInfo(m.key);
              const level = LEVEL[(m.level ?? "OK") as keyof typeof LEVEL] ?? LEVEL.OK;
              return (
                <li key={m.key} data-testid={`meter-${m.key}`} data-level={m.level}>
                  <div className="flex flex-wrap items-baseline justify-between gap-2">
                    <span className="text-[13.5px] text-ink">{info.label}</span>
                    <span className="flex items-center gap-2 text-[13px] text-ink-2">
                      {m.used} of {m.limit == null ? "no limit" : m.limit}
                      {m.limit != null && <Badge tint={level.tint}>{level.text}</Badge>}
                    </span>
                  </div>
                  <div className="mt-1.5 h-1.5 overflow-hidden rounded-full bg-hover" role="progressbar" aria-label={info.label} aria-valuemin={0} aria-valuemax={m.limit ?? undefined} aria-valuenow={m.used}>
                    <div className={m.level === "REACHED" ? "h-full bg-critical" : m.level === "WARN" ? "h-full bg-warning" : "h-full bg-ink-3"} style={{ width: `${meterPercent(m.used, m.limit)}%` }} />
                  </div>
                  <p className="mt-1 text-[12px] text-ink-3">{info.stops}</p>
                </li>
              );
            })}
          </ul>
        </section>
      </Card>

      <Card>
        <section className="flex flex-col gap-3" aria-labelledby="sub-plans-title">
          <h2 id="sub-plans-title" className="text-[15px] font-medium text-ink">Plans</h2>
          {error && <Callout tone="critical">{error}</Callout>}
          {!data?.canManage && <Callout tone="info">Only the owner can change the plan.</Callout>}
          <ul className="flex flex-col divide-y divide-line">
            {plans.map((p) => (
              <li key={p.id} className="flex flex-wrap items-center justify-between gap-3 py-3" data-testid={`plan-${p.code}`}>
                <div className="min-w-0">
                  <p className="text-[13.5px] font-medium text-ink">
                    {p.name} <span className="font-normal text-ink-3">· {editionLabel(p.edition)}</span> {p.current && <Badge tint="green">Current</Badge>}
                  </p>
                  <p className="text-[12.5px] text-ink-3">{planSummary(p)}{p.listPrice ? ` · ${p.currency} ${p.listPrice} for ${p.durationMonths} months` : ""}</p>
                  {p.reason && !p.current && <p className="text-[12.5px] text-ink-3">{p.reason}</p>}
                </div>
                {!p.current && (
                  <Button variant="outline" size="sm" disabled={!p.selectable || !data?.canManage} loading={busyId === p.id} onClick={() => void switchTo(p)}>
                    {current ? "Switch to this plan" : `Start ${days}-day trial`}
                  </Button>
                )}
              </li>
            ))}
          </ul>
          {current?.trial && <p className="text-[12.5px] text-ink-3">Switching during a trial keeps your trial end date.</p>}
        </section>
      </Card>

      <Card>
        <section className="flex flex-col gap-3" aria-labelledby="sub-license-title">
          <h2 id="sub-license-title" className="text-[15px] font-medium text-ink">License key</h2>
          <LicenseActivation />
        </section>
      </Card>
    </div>
  );
}
