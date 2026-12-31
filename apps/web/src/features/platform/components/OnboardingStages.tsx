"use client";

import type { OnboardingPipelineOverview } from "@marunthagam/api-client";
import { Card, cn, formatCount } from "@marunthagam/ui";

type Stage = NonNullable<OnboardingPipelineOverview["stages"]>[number];

/** Businesses per step, in order. Choosing a step filters the list below; choosing it again shows them all. */
export function OnboardingStages({ stages, selected, onSelect }: { stages: Stage[]; selected: string; onSelect: (stage: string) => void }) {
  return (
    <Card className="flex flex-col gap-3">
      <h2 className="text-[15px] font-medium text-ink">Where they are now</h2>
      <ul className="grid gap-x-4 sm:grid-cols-2" data-testid="onboarding-stages">
        {stages.map((s) => {
          const on = selected === s.code;
          return (
            <li key={s.code}>
              <button
                type="button"
                aria-pressed={on}
                onClick={() => onSelect(on ? "" : (s.code ?? ""))}
                className={cn("flex min-h-9 w-full items-center justify-between gap-3 rounded-ctl px-2 py-1.5 text-left text-[13px] text-ink-2 hover:bg-hover", on && "bg-hover font-medium text-ink")}
                data-testid={`stage-${s.code}`}
              >
                <span className="min-w-0 break-words">{s.label}</span>
                <span className="shrink-0 font-mono tabular-nums text-ink">
                  {formatCount(s.businesses ?? 0)}
                  {(s.stuck ?? 0) > 0 && <span className="font-sans text-[12px] text-warning">{` · ${formatCount(s.stuck ?? 0)} stuck`}</span>}
                </span>
              </button>
            </li>
          );
        })}
      </ul>
    </Card>
  );
}
