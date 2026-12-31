"use client";

import { useEffect, useState } from "react";
import type { OnboardingBusiness } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, Field, FilterBar, PageHeader, Pagination, SearchInput, Select, Skeleton, formatDate } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { problemMessage } from "@/lib/problem";
import { daysHereText, progressText, trialText } from "../onboardingLabels";
import { PIPELINE_PAGE_SIZE, useOnboardingBusinesses, useOnboardingOverview } from "../onboardingQueries";
import { usePlatformStaff } from "../session";
import { HelpCallsPanel } from "./HelpCallsPanel";
import { OnboardingBusinessPanel } from "./OnboardingBusinessPanel";
import { OnboardingFunnelCard } from "./OnboardingFunnelCard";
import { OnboardingStages } from "./OnboardingStages";

const ANY = "ANY";
const NOBODY = "NOBODY";
const STUCK = "STUCK";

/**
 * /platform/onboarding (PLT-28): where each business stands between sign-up and its first bills, how long it has not
 * moved, its trial days, who helps it, and reminders to its owner. Marunthagam staff only; the API checks every call.
 */
export function OnboardingPipelineScreen() {
  const staff = usePlatformStaff();
  const allowed = staff?.permissions?.includes("platform.customer.view") ?? false;
  const canManage = staff?.permissions?.includes("platform.onboarding.manage") ?? false;
  const [days, setDays] = useState<number | undefined>(undefined);
  const [search, setSearch] = useState("");
  const q = useDebouncedValue(search).trim();
  const [stage, setStage] = useState("");
  const [helper, setHelper] = useState(ANY);
  const [pace, setPace] = useState(ANY);
  const [page, setPage] = useState(0);
  const [open, setOpen] = useState<OnboardingBusiness | null>(null);
  useEffect(() => setPage(0), [q, stage, helper, pace]);

  const overview = useOnboardingOverview(days, allowed);
  const businesses = useOnboardingBusinesses(
    { q: q || undefined, stage: stage || undefined, helperId: helper === ANY || helper === NOBODY ? undefined : helper, unassigned: helper === NOBODY || undefined, stuck: pace === STUCK || undefined },
    page,
    allowed,
  );
  const header = <PageHeader eyebrow="Platform" title="Onboarding pipeline" description="Where each business is between signing up and its first bills, and who needs a hand." className="mb-0" />;

  if (!allowed) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see the businesses.</Callout>
      </div>
    );
  }

  const o = overview.data;
  const helpers = o?.helpers ?? [];
  const list = businesses.data?.items ?? [];
  const filtered = Boolean(search || stage || helper !== ANY || pace !== ANY);
  const clear = () => {
    setSearch("");
    setStage("");
    setHelper(ANY);
    setPace(ANY);
  };

  return (
    <div className="flex flex-col gap-4" data-testid="onboarding-pipeline">
      {header}
      {overview.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void overview.refetch()}>Try again</Button>}>
          {problemMessage(overview.error, "Couldn't load the pipeline.")}
        </Callout>
      ) : !o ? (
        <Skeleton className="h-48" />
      ) : (
        <div className="grid gap-4 lg:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]">
          <OnboardingFunnelCard funnel={o.funnel} onDaysChange={setDays} />
          <OnboardingStages stages={o.stages ?? []} selected={stage} onSelect={setStage} />
        </div>
      )}
      <HelpCallsPanel helpers={helpers} canManage={canManage} />
      <FilterBar onClear={clear} canClear={filtered}>
        <Field label="Search">
          <SearchInput value={search} onChange={setSearch} placeholder="Business name or code" label="Search businesses" className="w-full sm:w-full md:w-full" data-testid="pipeline-search" />
        </Field>
        <Field label="Helper">
          <Select value={helper} onValueChange={setHelper} options={[{ value: ANY, label: "Anyone" }, { value: NOBODY, label: "Nobody yet" }, ...helpers.map((h) => ({ value: h.id ?? "", label: h.name ?? "" }))]} />
        </Field>
        <Field label="Progress">
          <Select value={pace} onValueChange={setPace} options={[{ value: ANY, label: "All" }, { value: STUCK, label: o ? `Stuck ${o.stuckDays} days or more` : "Stuck" }]} />
        </Field>
      </FilterBar>
      <FormSheet open={open !== null} title={open?.name ?? "Business"} onClose={() => setOpen(null)}>
        {open !== null && <OnboardingBusinessPanel business={open} helpers={helpers} />}
      </FormSheet>
      {businesses.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void businesses.refetch()}>Try again</Button>}>
          {problemMessage(businesses.error, "Couldn't load the businesses.")}
        </Callout>
      ) : businesses.isPending ? (
        <Skeleton className="h-40" />
      ) : list.length === 0 ? (
        <EmptyState title={filtered ? "No business matches." : "No business is in set-up."} />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="pipeline-list">
          {list.map((b) => (
            <PipelineRow key={b.id} business={b} onOpen={canManage ? () => setOpen(b) : undefined} />
          ))}
        </ul>
      )}
      <Pagination page={page} size={PIPELINE_PAGE_SIZE} totalItems={businesses.data?.totalItems ?? 0} totalPages={businesses.data?.totalPages ?? 0} onPageChange={setPage} busy={businesses.isFetching} noun="businesses" />
    </div>
  );
}

function PipelineRow({ business: b, onOpen }: { business: OnboardingBusiness; onOpen?: () => void }) {
  const trial = trialText(b.trialDaysLeft);
  return (
    <li className="flex flex-wrap items-center gap-x-4 gap-y-2 px-4 py-3" data-testid="pipeline-row">
      <div className="min-w-0 flex-1 basis-56">
        <p className="flex flex-wrap items-center gap-2">
          <span className="break-words text-[13.5px] font-medium text-ink">{b.name}</span>
          {b.stuck && <Badge tint="amber">Stuck</Badge>}
        </p>
        <p className="font-mono text-[12px] text-ink-3">{b.code}</p>
      </div>
      <div className="basis-44">
        <p className="text-[13px] text-ink">{b.stageLabel}</p>
        <p className="text-[12.5px] tabular-nums text-ink-3">{`${daysHereText(b.daysInStage)} · ${progressText(b)}`}</p>
      </div>
      <div className="basis-44 text-[12.5px] tabular-nums text-ink-3">
        <p>{trial ?? b.planName ?? "No plan yet"}</p>
        <p>{`Last active ${formatDate(b.lastActivityAt ?? "")}`}</p>
      </div>
      <p className="basis-32 text-[12.5px] text-ink-3">{b.helperName ?? "No helper"}</p>
      {onOpen && (
        <Button variant="outline" size="sm" onClick={onOpen} aria-label={`Help ${b.name}`} data-testid="pipeline-open">
          Help
        </Button>
      )}
    </li>
  );
}
