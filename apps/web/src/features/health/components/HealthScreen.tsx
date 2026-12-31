"use client";

import { Badge, Button, Callout, Icon, PageHeader, Skeleton, formatInstantInZone } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useTenantHealth } from "../queries";
import { STATUS, headline, statusOf } from "../utils";
import { HealthCard } from "./HealthCard";

const ZONE = "Asia/Kolkata";

/**
 * Tenant health (/admin/health, PLT-40): device sync lag, failed jobs, the e-invoice and e-way queues, the licence and the
 * backups, each with what to do about it. Needs tenancy.health.view. Read only: every number is the API's, and a fix is a
 * link to the page that owns it (shown only to a person who may open that page).
 */
export function HealthScreen() {
  const permissions = usePermissions();
  const mayView = permissions.has("tenancy.health.view");
  const health = useTenantHealth(mayView);
  const header = (
    <PageHeader
      eyebrow="Administration"
      title="Tenant health"
      description="Device sync, failed jobs, e-invoice and e-way queues, your licence and the backups, with what to do about each."
      actions={
        mayView ? (
          <Button variant="outline" size="sm" onClick={() => void health.refetch()} loading={health.isFetching && !health.isPending} data-testid="health-refresh">
            <Icon name="refresh" className="size-3.5" />
            Refresh
          </Button>
        ) : undefined
      }
    />
  );

  if (permissions.isPending || (mayView && health.isPending)) {
    return (
      <div>
        {header}
        <div className="grid gap-3 md:grid-cols-2" aria-busy="true">
          <Skeleton className="h-40" />
          <Skeleton className="h-40" />
          <Skeleton className="h-40" />
          <Skeleton className="h-40" />
        </div>
      </div>
    );
  }
  if (!mayView) {
    return (
      <div>
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see the health of the business. Ask the owner.</Callout>
      </div>
    );
  }
  if (health.isError) {
    return (
      <div>
        {header}
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void health.refetch()}>Try again</Button>}>
          {problemMessage(health.error, "Couldn’t load the health of the business.")}
        </Callout>
      </div>
    );
  }

  const report = health.data;
  const checks = report?.checks ?? [];
  const overall = statusOf(report?.overall);
  const problems = checks.filter((c) => c.status === "WARNING" || c.status === "CRITICAL").length;
  return (
    <div className="flex flex-col gap-4">
      {header}
      <div className="flex flex-wrap items-center gap-3" data-testid="health-overall" data-status={overall}>
        <Badge tint={STATUS[overall].tint}>{STATUS[overall].label}</Badge>
        <p className="text-[14px] text-ink-2">{headline(overall, problems)}</p>
        {report?.checkedAt && <p className="text-[12.5px] text-ink-4">Checked {formatInstantInZone(report.checkedAt, ZONE)}</p>}
      </div>
      <div className="grid gap-3 md:grid-cols-2">
        {checks.map((c) => <HealthCard key={c.code} check={c} />)}
      </div>
    </div>
  );
}
