"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Button, Callout, ChoiceCards, Field } from "@meno/ui";
import { dataPathForm, type DataPathForm } from "@meno/validation";
import { problemMessage } from "@/lib/problem";
import { useImportTypes } from "@/features/imports/queries";
import { useBusiness, useChecklist, useChooseDataPath, useOnboardingOptions, useSkipStep } from "../queries";
import { useGoNext } from "../useGoNext";
import { nextRoute } from "../utils";
import { DataImportRow } from "./DataImportRow";
import { OpeningCheckCard } from "./OpeningCheckCard";
import { StepFrame } from "./StepFrame";

/** The order a pharmacy should bring things in (ONBOARDING.md step 10): masters, then stock, then outstanding bills, then balances. Unknown types come last. */
const ORDER = ["items", "suppliers", "customers", "opening_stock", "opening_bills", "opening_balances", "ledger_openings"];
const rank = (code: string | undefined) => (ORDER.includes(code ?? "") ? ORDER.indexOf(code ?? "") : ORDER.length);

const DESCRIPTIONS: Record<string, string> = {
  START_FRESH: "Add medicines as you buy them, with the medicine database search. Nothing to import.",
  TEMPLATES: "Fill the templates below in Excel or CSV and check them before anything is saved.",
  MIGRATE: "Export your data from the old software to Excel or CSV, then bring it in with the same templates.",
};

/**
 * /onboarding/data (AUT-10, PLT-16): choose how the data comes in, then work through the import types in order. Each import
 * is a job in the Import centre: upload, dry run, review, approve. Choosing a path records the step as done.
 */
export function DataStep() {
  const options = useOnboardingOptions();
  const business = useBusiness();
  const types = useImportTypes();
  const checklist = useChecklist();
  const choose = useChooseDataPath();
  const skip = useSkipStep();
  const goNext = useGoNext("DATA");
  const router = useRouter();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<DataPathForm>({ resolver: zodResolver(dataPathForm), defaultValues: { path: "" } });
  const path = form.watch("path");
  const paths = options.data?.lists?.onboarding_data_path ?? [];
  const software = options.data?.lists?.current_software?.find((o) => o.code === business.data?.currentSoftware)?.label;
  const step = checklist.data?.steps?.find((s) => s.code === "DATA");
  const canSkip = step?.status === "TODO" && !checklist.data?.live;
  const list = [...(types.data ?? [])].sort((a, b) => rank(a.type) - rank(b.type));

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await choose.mutateAsync(v.path);
      await goNext();
    } catch (e) {
      setFormError(problemMessage(e, "Couldn't save your choice."));
    }
  });

  return (
    <StepFrame
      code="DATA"
      loading={options.isPending || business.isPending}
      loadError={options.error ?? business.error}
      onRetry={() => void Promise.all([options.refetch(), business.refetch()])}
      formId="data-form"
      saving={choose.isPending}
      formError={formError}
      extraActions={
        canSkip && (
          <Button variant="outline" loading={skip.isPending} onClick={() => skip.mutate("DATA", { onSuccess: (cl) => router.push(nextRoute(cl, "DATA")) })}>
            Skip for now
          </Button>
        )
      }
    >
      <form id="data-form" onSubmit={onSubmit} noValidate className="flex flex-col gap-5">
        <Field label="How do you want to bring in your data?" error={form.formState.errors.path?.message}>
          <Controller
            control={form.control}
            name="path"
            render={({ field }) => (
              <ChoiceCards ref={field.ref} value={field.value} onValueChange={field.onChange} columns={3} aria-label="How to bring in your data" options={paths.map((p) => ({ value: p.code ?? "", label: p.label ?? "", description: DESCRIPTIONS[p.code ?? ""] }))} />
            )}
          />
        </Field>
        {path === "MIGRATE" && (
          <Callout tone="info">
            {software && software !== "Paper / none" ? `You told us you use ${software}. ` : ""}Export your data to Excel or CSV from it. If Settings has "Import files from other pharmacy software" on, the Import page can read the column names your software uses; if not, use our templates below.
          </Callout>
        )}
        {(path === "TEMPLATES" || path === "MIGRATE") && (
          <section className="flex flex-col gap-2" aria-labelledby="data-types-title">
            <h2 id="data-types-title" className="text-[14px] font-medium text-ink">
              Bring things in this order
            </h2>
            {types.isError ? (
              <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void types.refetch()}>Try again</Button>}>
                {problemMessage(types.error, "Couldn't load the import types.")}
              </Callout>
            ) : (
              <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="data-types">
                {list.map((t) => (
                  <DataImportRow key={t.type} type={t} />
                ))}
              </ul>
            )}
            <OpeningCheckCard />
            <p className="text-[12.5px] text-ink-3">Every file is checked first and nothing is saved until you review and approve it. Debit and credit of the opening balances are compared below once you have brought some in.</p>
          </section>
        )}
      </form>
    </StepFrame>
  );
}
