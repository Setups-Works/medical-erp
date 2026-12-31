"use client";

import { FullExportCard } from "@/features/dataResidency/FullExportCard";
import { useState } from "react";
import { Callout, ReportPage, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { ClassesPanel } from "./ClassesPanel";
import { JobsPanel } from "./JobsPanel";
import { NewExportPanel } from "./NewExportPanel";
import { SchedulesPanel } from "./SchedulesPanel";

/**
 * Export centre (/admin/exports; RPT-11, ADM-07, SEC-11): ask for an export of a report, a master or everything you may see, in CSV, Excel or PDF; see every export as a job (restricted data waits for approval, files
 * are watermarked and kept for a few days); email a report on a schedule; and see which fields are classed as restricted. Needs reporting.export.view; asking needs .run; scheduling needs .schedule.
 */
export function ExportCentreScreen() {
  const permissions = usePermissions();
  const canRun = permissions.has("reporting.export.run");
  const [tab, setTab] = useState<string | null>(null);
  const header = { eyebrow: "Administration", title: "Export centre", description: "Download reports and master data, or have a report emailed on a schedule." };
  if (!permissions.isPending && !permissions.has("reporting.export.view")) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to use the export centre. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  const current = tab ?? (canRun ? "new" : "jobs");
  return (
    <ReportPage {...header}>
      <FullExportCard />
      <Tabs value={current} onValueChange={setTab}>
        <TabsList>
          {canRun && <TabsTrigger value="new" data-testid="export-tab-new">New export</TabsTrigger>}
          <TabsTrigger value="jobs" data-testid="export-tab-jobs">Exports</TabsTrigger>
          <TabsTrigger value="schedules" data-testid="export-tab-schedules">Scheduled emails</TabsTrigger>
          <TabsTrigger value="classes" data-testid="export-tab-classes">Data classes</TabsTrigger>
        </TabsList>
        {canRun && <TabsContent value="new"><NewExportPanel onAsked={() => setTab("jobs")} /></TabsContent>}
        <TabsContent value="jobs"><JobsPanel /></TabsContent>
        <TabsContent value="schedules"><SchedulesPanel /></TabsContent>
        <TabsContent value="classes"><ClassesPanel /></TabsContent>
      </Tabs>
    </ReportPage>
  );
}
