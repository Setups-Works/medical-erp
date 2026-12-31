"use client";

import { useState } from "react";
import type { OnboardingBusiness, OnboardingHelper } from "@marunthagam/api-client";
import { Badge, Button, Callout, Field, Select, formatDate } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { daysHereText, progressText, trialText } from "../onboardingLabels";
import { useAssignHelper } from "../onboardingQueries";
import { OnboardingNudgePanel } from "./OnboardingNudgePanel";

const NOBODY = "NOBODY";

/** Help one business: who looks after it, and reminders to its owner. */
export function OnboardingBusinessPanel({ business, helpers }: { business: OnboardingBusiness; helpers: OnboardingHelper[] }) {
  // The API's answer replaces the list row, so the next change carries the right version.
  const [b, setB] = useState(business);
  const [helper, setHelper] = useState(business.helperId ?? NOBODY);
  const assign = useAssignHelper(b.id ?? "");
  const save = () => assign.mutate({ helperId: helper === NOBODY ? null : helper, version: b.version ?? 0 }, { onSuccess: setB });

  return (
    <div className="flex flex-col gap-6" data-testid="onboarding-business">
      <dl className="grid grid-cols-2 gap-x-4 gap-y-1 text-[13px]">
        <dt className="text-ink-3">Step</dt>
        <dd className="flex flex-wrap items-center gap-2 text-ink">
          {b.stageLabel}
          {b.stuck && <Badge tint="amber">Stuck</Badge>}
        </dd>
        <dt className="text-ink-3">Progress</dt>
        <dd className="text-ink">{`${progressText(b)} · ${daysHereText(b.daysInStage)}`}</dd>
        <dt className="text-ink-3">Plan</dt>
        <dd className="text-ink">{[b.planName ?? "No plan yet", trialText(b.trialDaysLeft)].filter(Boolean).join(" · ")}</dd>
        <dt className="text-ink-3">Signed up</dt>
        <dd className="text-ink">{formatDate(b.createdAt ?? "")}</dd>
      </dl>
      <section className="flex flex-col gap-3" aria-labelledby="helper-heading">
        <h3 id="helper-heading" className="text-[13.5px] font-medium text-ink">
          Helper
        </h3>
        <div className="flex flex-wrap items-end gap-2">
          <Field label="Who helps this business" className="min-w-0 flex-1 basis-48">
            <Select value={helper} onValueChange={setHelper} options={[{ value: NOBODY, label: "Nobody yet" }, ...helpers.map((h) => ({ value: h.id ?? "", label: h.name ?? "" }))]} data-testid="helper-select" />
          </Field>
          <Button variant="outline" onClick={save} disabled={assign.isPending || helper === (b.helperId ?? NOBODY)} data-testid="helper-save">
            Save helper
          </Button>
        </div>
        {assign.isError && <Callout tone="critical">{problemMessage(assign.error)}</Callout>}
        {assign.isSuccess && <p role="status" className="text-[13px] text-ink-3">Helper saved.</p>}
      </section>
      <section className="flex flex-col gap-3" aria-labelledby="nudge-heading">
        <h3 id="nudge-heading" className="text-[13.5px] font-medium text-ink">
          Remind the owner
        </h3>
        <OnboardingNudgePanel tenantId={b.id ?? ""} />
      </section>
    </div>
  );
}
