"use client";

import type { OnboardingPipelineOverview } from "@marunthagam/api-client";
import { Card, Progress, Segmented, formatCount } from "@marunthagam/ui";

/** Of the businesses that signed up in the period, how many got to each point. */
export function OnboardingFunnelCard({ funnel, onDaysChange }: { funnel: OnboardingPipelineOverview["funnel"]; onDaysChange: (days: number) => void }) {
  const steps = funnel?.steps ?? [];
  const signedUp = steps[0]?.businesses ?? 0;
  return (
    <Card className="flex flex-col gap-3" data-testid="onboarding-funnel">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-[15px] font-medium text-ink">From sign-up to first bills</h2>
        <Segmented aria-label="Signed up in the last" value={String(funnel?.days ?? "")} onValueChange={(v) => onDaysChange(Number(v))} options={(funnel?.windows ?? []).map((d) => ({ value: String(d), label: `${d} days` }))} />
      </div>
      {signedUp === 0 ? (
        <p className="text-[13px] text-ink-3">Nobody signed up in this period.</p>
      ) : (
        <ol className="flex flex-col gap-3">
          {steps.map((s) => (
            <li key={s.code} className="flex flex-col gap-1.5" data-testid={`funnel-${s.code}`}>
              <p className="flex justify-between gap-3 text-[13px]">
                <span className="text-ink-2">{s.label}</span>
                <span className="font-mono tabular-nums text-ink">{`${formatCount(s.businesses ?? 0)} · ${s.percent ?? 0}%`}</span>
              </p>
              <Progress value={s.businesses ?? 0} max={signedUp} label={s.label ?? ""} />
            </li>
          ))}
        </ol>
      )}
    </Card>
  );
}
