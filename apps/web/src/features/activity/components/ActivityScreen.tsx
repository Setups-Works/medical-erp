"use client";

import { useMemo, useState } from "react";
import type { ActivityItem } from "@marunthagam/api-client";
import { Badge, Button, Callout, DatePicker, EmptyState, Field, FilterBar, PageHeader, Pagination, Select, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { ANY, actionTint, dayRange, formatDateTime } from "@/features/reports/utils";
import { ACTIVITY_PAGE_SIZE, useActivity, useActivityOptions, type ActivityFilter } from "../queries";

type Picked = { userId: string; module: string; branchId: string; fromDay: string; toDay: string };

const NO_FILTERS: Picked = { userId: ANY, module: ANY, branchId: ANY, fromDay: "", toDay: "" };

/**
 * Activity timeline (/activity, DSH-07): what people in the business did recently, newest first, one line each.
 * Filters: period, person, area of the product and branch. It shows summaries only; the before / after values stay in the
 * Audit report. Needs audit.activity.view (the API checks every call). An entry about
 * the whole business, or from before branches were recorded, has no branch.
 */
export function ActivityScreen() {
  const permissions = usePermissions();
  const ready = !permissions.isPending && !permissions.isError;
  const canView = permissions.has("audit.activity.view");
  const [picked, setPicked] = useState<Picked>(NO_FILTERS);
  const [page, setPage] = useState(0);

  const filter = useMemo<ActivityFilter>(
    () => ({
      userId: picked.userId === ANY ? undefined : picked.userId,
      module: picked.module === ANY ? undefined : (picked.module as ActivityFilter["module"]),
      branchId: picked.branchId === ANY ? undefined : picked.branchId,
      ...dayRange(picked.fromDay, picked.toDay),
    }),
    [picked],
  );
  const options = useActivityOptions(canView);
  const activity = useActivity(filter, page, canView);
  const items = activity.data?.items ?? [];
  const filtered = JSON.stringify(picked) !== JSON.stringify(NO_FILTERS);

  const pick = (patch: Partial<Picked>) => {
    setPicked((p) => ({ ...p, ...patch }));
    setPage(0);
  };

  if (ready && !canView) {
    return (
      <div className="flex flex-col gap-4" data-testid="activity-denied">
        <PageHeader eyebrow="Dashboard" title="Activity timeline" className="mb-0" />
        <Callout tone="warning">You don&rsquo;t have access to the activity timeline. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  const people = [{ value: ANY, label: "Everyone" }, ...(options.data?.people ?? []).map((p) => ({ value: p.id ?? "", label: p.name ?? "" }))];
  const areas = [{ value: ANY, label: "Every area" }, ...(options.data?.modules ?? []).map((m) => ({ value: m.code ?? "", label: m.label ?? "" }))];

  const branches = [{ value: ANY, label: "Every branch" }, ...(options.data?.branches ?? []).map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))];

  return (
    <div className="flex flex-col gap-4" data-testid="activity">
      <PageHeader
        eyebrow="Dashboard"
        title="Activity timeline"
        description="Recent work by the people in your business, newest first."
        className="mb-0"
      />
      <FilterBar onClear={() => { setPicked(NO_FILTERS); setPage(0); }} canClear={filtered} data-testid="activity-filters">
        <Field label="From">
          <DatePicker value={picked.fromDay} max={picked.toDay || undefined} onChange={(v) => pick({ fromDay: v })} placeholder="Any day" />
        </Field>
        <Field label="To">
          <DatePicker value={picked.toDay} min={picked.fromDay || undefined} onChange={(v) => pick({ toDay: v })} placeholder="Today" />
        </Field>
        <Field label="Person">
          <Select value={picked.userId} onValueChange={(v) => pick({ userId: v })} options={people} />
        </Field>
        <Field label="Area">
          <Select value={picked.module} onValueChange={(v) => pick({ module: v })} options={areas} />
        </Field>
        {branches.length > 2 && (
          <Field label="Branch">
            <Select value={picked.branchId} onValueChange={(v) => pick({ branchId: v })} options={branches} />
          </Field>
        )}
      </FilterBar>
      {picked.branchId !== ANY && <p className="text-[12.5px] text-ink-3">Work that is not tied to one branch, and work from before branches were recorded, isn&rsquo;t listed here.</p>}

      {activity.isError ? (
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void activity.refetch()} data-testid="activity-retry">Try again</Button>}>
          {problemMessage(activity.error, "Couldn’t load the activity timeline.")}
        </Callout>
      ) : activity.isPending ? (
        <Skeleton className="h-40" />
      ) : items.length === 0 ? (
        <EmptyState title={filtered ? "No activity matches these filters." : "No activity yet. What your team does will show here."} />
      ) : (
        <ol className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="activity-list">
          {items.map((a) => (
            <li key={a.id} data-testid="activity-row">
              <Row item={a} />
            </li>
          ))}
        </ol>
      )}
      <Pagination page={page} size={ACTIVITY_PAGE_SIZE} totalItems={activity.data?.totalItems ?? 0} totalPages={activity.data?.totalPages ?? 0} onPageChange={setPage} busy={activity.isFetching} previousLabel="Newer" nextLabel="Older" noun="activities" />
    </div>
  );
}

function Row({ item }: { item: ActivityItem }) {
  return (
    <div className="flex flex-wrap items-start gap-x-4 gap-y-1 px-4 py-3">
      <div className="flex min-w-0 flex-1 basis-64 flex-col gap-1">
        <p className="text-[13.5px] text-ink">{item.summary}</p>
        <p className="text-[12px] text-ink-3">
          <span className="font-mono">{formatDateTime(item.at)}</span> · {item.userName ?? "System"} · {item.moduleLabel}{item.branchName ? ` · ${item.branchName}` : ""}
        </p>
      </div>
      <Badge tint={actionTint(item.action)}>{item.actionLabel}</Badge>
    </div>
  );
}
