"use client";

import Link from "next/link";
import { Badge, Button, Callout, Card, EmptyState, PageHeader, Skeleton, formatInstantInZone } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useDataHealth } from "../dataHealthQueries";

const ZONE = "Asia/Kolkata";

/** /admin/data-health (ADM-14): run the integrity checks and open the screen that fixes each finding. */
export function DataHealthScreen() {
  const permissions = usePermissions();
  const allowed = permissions.has("audit.datahealth.view");
  const report = useDataHealth();

  if (!permissions.isPending && !allowed) return <Callout tone="critical">You don&rsquo;t have permission to run the data health checks.</Callout>;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title="Data health"
        description="Check stock, vouchers, medicines and parties for problems. Nothing is changed."
        actions={
          <Button onClick={() => void report.refetch()} loading={report.isFetching} data-testid="health-run">
            {report.data ? "Run again" : "Run checks"}
          </Button>
        }
      />
      {report.isError && <Callout tone="critical">{problemMessage(report.error, "Couldn't run the checks.")}</Callout>}
      {report.isFetching && !report.data ? (
        <Skeleton className="h-40" aria-busy="true" />
      ) : !report.data ? (
        !report.isError && <EmptyState title="Run the checks to see what needs fixing." />
      ) : (
        <>
          <p className="text-[12.5px] text-ink-3">Checked {formatInstantInZone(report.data.checkedAt, ZONE)}</p>
          {(report.data.checks ?? []).map((c) => (
            <Card key={c.code} className="flex flex-col gap-2 p-4" data-testid={`health-${c.code}`}>
              <div className="flex items-center justify-between gap-2">
                <h2 className="text-[14px] font-medium text-ink">{c.title}</h2>
                <Badge tint={c.total ? "red" : "green"}>{c.total ? `${c.total} to fix` : "No problems"}</Badge>
              </div>
              {(c.findings ?? []).length > 0 && (
                <ul className="flex flex-col divide-y divide-line">
                  {(c.findings ?? []).map((f, i) => (
                    <li key={`${f.label}-${i}`} className="flex flex-col gap-1 py-2 sm:flex-row sm:items-center sm:gap-3">
                      <div className="min-w-0 flex-1">
                        <p className="truncate text-[13.5px] text-ink">{f.label}</p>
                        <p className="text-[12.5px] text-ink-3">{f.detail}</p>
                      </div>
                      <Link href={f.href ?? "#"} className="text-[13px] text-ink underline underline-offset-2" aria-label={`Fix ${f.label}`}>
                        Fix
                      </Link>
                    </li>
                  ))}
                </ul>
              )}
              {(c.total ?? 0) > (c.findings ?? []).length && <p className="text-[12.5px] text-ink-3">Showing the first {(c.findings ?? []).length}.</p>}
            </Card>
          ))}
        </>
      )}
    </div>
  );
}
