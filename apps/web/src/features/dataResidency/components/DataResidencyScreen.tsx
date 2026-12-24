"use client";

import { Badge, Callout, Card, DataTable, ReportPage, Skeleton, formatCount, type TableColumn } from "@marunthagam/ui";
import type { DataLocation, RetentionRule } from "@marunthagam/api-client";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useDataResidency } from "../queries";
import { ExitPanel } from "./ExitPanel";

const VERDICT: Record<string, { label: string; tint: "green" | "amber" | "red" }> = {
  IN_INDIA: { label: "In India", tint: "green" },
  OUTSIDE_INDIA: { label: "Outside India", tint: "red" },
  NOT_SET: { label: "Not set", tint: "amber" },
};

/**
 * Data and residency (/admin/data; PLT-37): where the business's database, backups and files are kept against the Indian regions the operator configured, the records the law makes it keep and for how long,
 * and the way to leave: a full export, a cooling-off period, then erasure with a deletion certificate. Needs data.exit.view; asking to leave, exporting and erasing need data.exit.manage.
 */
export function DataResidencyScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("data.exit.view");
  const status = useDataResidency(canView);
  const header = { eyebrow: "Administration", title: "Data & residency", description: "Where your data lives, what the law makes you keep, and how to leave." };
  if (!permissions.isPending && !canView) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see this page. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  const d = status.data;
  const where: TableColumn<DataLocation>[] = [
    { key: "label", header: "What", cell: (l) => l.label },
    { key: "region", header: "Region", cell: (l) => l.region ?? "Not set" },
    { key: "verdict", header: "", cell: (l) => <Badge tint={VERDICT[l.verdict ?? "NOT_SET"]?.tint ?? "amber"}>{VERDICT[l.verdict ?? "NOT_SET"]?.label ?? "Not set"}</Badge> },
  ];
  const rules: TableColumn<RetentionRule>[] = [
    { key: "label", header: "Records", cell: (r) => r.label },
    { key: "years", header: "Kept for", numeric: true, cell: (r) => `${formatCount(r.years ?? 0)} ${r.years === 1 ? "year" : "years"}` },
    { key: "basis", header: "Why", cell: (r) => r.legalBasis },
  ];
  return (
    <ReportPage {...header}>
      {status.isError ? <Callout tone="critical">{problemMessage(status.error, "Couldn’t load this page.")}</Callout> : !d ? <Skeleton className="h-64" /> : (
        <div className="flex flex-col gap-6" data-testid="dr-page">
          <section className="flex flex-col gap-3" aria-labelledby="dr-where">
            <h2 id="dr-where" className="text-[13px] font-medium text-ink">Where your data lives</h2>
            {d.residencyOk ? <Callout tone="success" data-testid="dr-ok">Your database, backups and files are all kept in India{d.provider ? ` (${d.provider})` : ""}.</Callout>
              : <Callout tone="warning" data-testid="dr-not-ok">At least one place below is not confirmed to be in India. The operator sets these regions; ask them if this looks wrong.</Callout>}
            <DataTable label="Where data is kept" rows={d.locations ?? []} getKey={(l) => l.key ?? ""} columns={where} emptyTitle="No locations." data-testid="dr-locations" />
          </section>
          <section className="flex flex-col gap-3" aria-labelledby="dr-kept">
            <h2 id="dr-kept" className="text-[13px] font-medium text-ink">Records the law makes you keep</h2>
            <p className="text-[13px] text-ink-3">These are never deleted when you leave. They are kept only for the period shown, counted from the newest record, and then deleted.</p>
            <DataTable label="Records kept by law" rows={d.rules ?? []} getKey={(r) => r.code ?? ""} columns={rules} emptyTitle="No retention rules." data-testid="dr-rules" />
          </section>
          <Card className="p-4"><ExitPanel status={d} /></Card>
        </div>
      )}
    </ReportPage>
  );
}
