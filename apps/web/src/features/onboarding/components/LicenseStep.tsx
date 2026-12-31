"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { Callout, Card, Icon, PageHeader } from "@marunthagam/ui";
import { LicenseActivation } from "@/features/subscription/components/LicenseActivation";
import { useChecklist } from "../queries";
import { nextRoute, previousRoute } from "../utils";

/** The license page is the "enter a key" half of the Plan step (ONBOARDING.md step 12), so its place in the flow is PLAN's. */
const FLOW_STEP = "PLAN";

/**
 * /onboarding/license (LIC-03, optional): the owner enters the license key they bought. Back and "Skip for now" move
 * along the onboarding steps exactly as the other optional steps do; nothing here changes the flow rules.
 */
export function LicenseStep() {
  const checklist = useChecklist();
  const router = useRouter();
  const steps = checklist.data?.steps ?? [];
  const index = steps.findIndex((s) => s.code === FLOW_STEP);
  const next = nextRoute(checklist.data, FLOW_STEP);

  return (
    <div className="flex flex-col">
      <PageHeader
        eyebrow={index >= 0 ? `Step ${index + 1} of ${steps.length} · Optional` : "Optional"}
        title="License activation"
        description="Enter the license key you received."
      />
      {checklist.data?.live && <Callout tone="info" className="mb-4">Set-up is finished. You can still activate a license key here.</Callout>}
      <Card>
        <LicenseActivation onContinue={() => router.push(next)} continueLabel="Next step" />
      </Card>
      <div className="sticky bottom-0 -mx-4 mt-6 flex flex-wrap items-center gap-2 border-t border-line bg-paper px-4 py-3 sm:mx-0 sm:rounded-card sm:border sm:px-4">
        <Link href={previousRoute(checklist.data, FLOW_STEP)} className="inline-flex h-8 items-center gap-1.5 rounded-ctl px-3 text-[13px] text-ink-2 hover:bg-hover hover:text-ink pointer-coarse:h-10">
          <Icon name="arrow-left" />
          Back
        </Link>
        <Link href={next} data-testid="license-skip" className="ml-auto inline-flex h-8 items-center gap-1.5 rounded-ctl border border-line px-3 text-[13px] text-ink-2 hover:bg-hover hover:text-ink pointer-coarse:h-10">
          Skip for now
        </Link>
      </div>
    </div>
  );
}
