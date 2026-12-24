"use client";

import { useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Button, Callout, ChoiceCards, Field } from "@marunthagam/ui";
import { choosePlanForm, type ChoosePlanForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { usePlanCatalogue, useStartTrial } from "@/features/subscription/queries";
import { useChecklist, useSkipStep } from "../queries";
import { useGoNext } from "../useGoNext";
import { nextRoute, planSummary } from "../utils";
import { StepFrame } from "./StepFrame";

/**
 * /onboarding/plan (PLT-14, step 12): pick a plan and start the free trial. Plans the business can't take stay visible and
 * disabled with the reason (wrong edition, over a limit, already on a paid plan). While on a trial the plan can be switched;
 * the trial dates stay. Choosing records the step as done. A license key is the other way in (/onboarding/license).
 */
export function PlanStep() {
  const catalogue = usePlanCatalogue();
  const checklist = useChecklist();
  const start = useStartTrial();
  const skip = useSkipStep();
  const goNext = useGoNext("PLAN");
  const router = useRouter();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<ChoosePlanForm>({ resolver: zodResolver(choosePlanForm), defaultValues: { planId: "" } });
  const data = catalogue.data;
  const current = data?.current ?? undefined;
  const plans = data?.plans ?? [];
  const selected = form.watch("planId") || current?.planId || "";
  const picked = plans.find((p) => p.id === selected);
  const step = checklist.data?.steps?.find((s) => s.code === "PLAN");
  const canSkip = step?.status === "TODO" && !checklist.data?.live;
  const paid = !!current && !current.trial;
  const days = data?.trial?.days ?? 0;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await start.mutateAsync({ planId: v.planId, version: current?.version });
      await goNext();
    } catch (e) {
      setFormError(problemMessage(e, "Couldn't save your plan."));
    }
  });

  return (
    <StepFrame
      code="PLAN"
      loading={catalogue.isPending}
      loadError={catalogue.error}
      onRetry={() => void catalogue.refetch()}
      formId="plan-form"
      saving={start.isPending}
      formError={formError}
      saveLabel={current && !paid && selected === current.planId ? "Keep this plan" : data?.trial?.enabled === false && !current ? "Choose plan" : `Start ${days}-day trial`}
      extraActions={
        <>
          <Link href="/onboarding/license/" className="inline-flex h-8 items-center rounded-ctl border border-line px-3 text-[13px] text-ink-2 hover:bg-hover hover:text-ink pointer-coarse:h-10">
            I have a license key
          </Link>
          {(canSkip || (step?.status === "TODO" && !!current)) && (
            <Button variant="outline" loading={skip.isPending} onClick={() => skip.mutate("PLAN", { onSuccess: (cl) => router.push(nextRoute(cl, "PLAN")) })}>
              Skip for now
            </Button>
          )}
        </>
      }
    >
      {current && (
        <Callout tone={current.ended ? "warning" : "info"} className="mb-4" data-testid="plan-current">
          {current.trial ? "Your free trial of" : "Your plan is"} <strong>{current.planName}</strong>
          {current.trial ? (current.ended ? " has ended." : ` has ${current.daysLeft} ${current.daysLeft === 1 ? "day" : "days"} left (until ${current.endsOn}).`) : `, valid until ${current.endsOn}.`}
        </Callout>
      )}
      {data && (
        <p className="mb-4 text-[13px] text-ink-2" data-testid="plan-usage">
          You use {data.usage?.users ?? 0} active {data.usage?.users === 1 ? "user" : "users"} and {data.usage?.branches ?? 0} {data.usage?.branches === 1 ? "branch" : "branches"} today.
        </p>
      )}
      {!data?.canManage && data && <Callout tone="info" className="mb-4">Only the owner can choose the plan. You can see the options here.</Callout>}
      {data?.trial?.enabled === false && !current && <Callout tone="info" className="mb-4">Free trials are not on offer right now. Enter a license key or contact Marunthagam.</Callout>}
      <form id="plan-form" onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
        <Field label="Choose a plan" error={form.formState.errors.planId?.message}>
          <Controller
            control={form.control}
            name="planId"
            render={({ field }) => (
              <ChoiceCards
                ref={field.ref}
                value={selected}
                onValueChange={field.onChange}
                columns={2}
                aria-label="Plans"
                options={plans.map((p) => ({
                  value: p.id ?? "",
                  label: `${p.name ?? ""}${p.current ? " (current)" : ""}`,
                  description: `${planSummary(p)}${p.listPrice ? ` · ${p.currency} ${p.listPrice} for ${p.durationMonths} months` : ""}${p.reason ? ` — ${p.reason}` : ""}`,
                  disabled: !p.selectable && !p.current,
                }))}
              />
            )}
          />
        </Field>
        {picked && !picked.current && picked.selectable && (
          <p className="text-[13px] text-ink-2" data-testid="plan-trial-note">
            {current ? `Switching keeps your trial end date (${current.endsOn}).` : `Starts a ${days}-day free trial today. Nothing is charged.`}
          </p>
        )}
        {plans.length === 0 && <Callout tone="info">No plans are on sale for your business yet. Contact Marunthagam.</Callout>}
      </form>
    </StepFrame>
  );
}
