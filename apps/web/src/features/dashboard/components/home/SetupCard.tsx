"use client";

import Link from "next/link";
import { Card, Icon, Progress, Skeleton } from "@marunthagam/ui";
import { landingPath } from "@/features/auth/utils";
import { useChecklist } from "@/features/onboarding/queries";
import { progress } from "@/features/onboarding/utils";

/** Set-up progress until go-live. Hidden once live, and for people who can't see onboarding. */
export function SetupCard() {
  const checklist = useChecklist();
  if (checklist.isPending) return <Skeleton className="h-[148px] rounded-card" />;
  if (checklist.isError || !checklist.data || checklist.data.live) return null;
  const { done, total } = progress(checklist.data);
  return (
    <Card className="flex flex-col gap-3" data-testid="dashboard-setup">
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-[13.5px] font-medium text-ink">Finish setting up</h2>
        <span className="font-mono text-[12.5px] text-ink-3 tabular-nums">
          {done}/{total}
        </span>
      </div>
      <Progress value={done} max={Math.max(total, 1)} label="Required set-up steps done" />
      <p className="text-[13.5px] text-ink-3">Billing opens after go-live. Pick up where you left off.</p>
      <div>
        <Link href={landingPath(checklist.data)} className="inline-flex h-[34px] items-center gap-1.5 rounded-ctl bg-raised px-3.5 text-[13px] font-medium text-ink-2 shadow-[inset_0_0_0_1px_var(--line-2)] hover:bg-hover hover:text-ink">
          Continue set-up
          <Icon name="arrow-right" />
        </Link>
      </div>
    </Card>
  );
}
