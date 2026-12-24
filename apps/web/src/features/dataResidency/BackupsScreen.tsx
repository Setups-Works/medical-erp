"use client";

import { useQuery } from "@tanstack/react-query";
import { Badge, Callout, Card, PageHeader, Skeleton, formatInstantInZone } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { api } from "@/lib/api";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { FullExportCard } from "./FullExportCard";

const ZONE = "Asia/Kolkata";

/** /admin/backups (ADM-08): when backups last ran, and the business's own copy of its data. */
export function BackupsScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("data.exit.manage");
  const backups = useQuery({ queryKey: keys.backups, queryFn: () => api.get("/api/v1/data-residency/backups"), enabled: allowed });

  if (!permissions.isPending && !allowed) return <Callout tone="critical">You don&rsquo;t have permission to see backups.</Callout>;
  const recent = backups.data?.recent ?? [];
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title="Backup management" description="Marunthagam's backups of the service, and your own copy of your data." />
      {backups.isError && <Callout tone="critical">{problemMessage(backups.error, "Couldn't load the backup status.")}</Callout>}
      {backups.isLoading && <Skeleton className="h-24" />}
      {backups.data && (
        <Card className="flex flex-col gap-2 p-4" data-testid="backup-status">
          <h2 className="text-[14px] font-medium text-ink">Backup status</h2>
          <p className="text-[13px] text-ink">{backups.data.lastSuccessAt ? `Last successful backup: ${formatInstantInZone(backups.data.lastSuccessAt, ZONE)}` : "No successful backup has been reported yet."}</p>
          <ul className="flex flex-col divide-y divide-line">
            {recent.map((r) => (
              <li key={r.finishedAt} className="flex flex-wrap items-center gap-2 py-2">
                <span className="min-w-0 flex-1 text-[12.5px] text-ink-3">{formatInstantInZone(r.finishedAt, ZONE)}</span>
                <Badge tint={r.succeeded ? "green" : "red"}>{r.succeeded ? "Succeeded" : "Failed"}</Badge>
                {r.copiedOffsite && <Badge>Copied off site</Badge>}
              </li>
            ))}
          </ul>
        </Card>
      )}
      <FullExportCard />
    </div>
  );
}
