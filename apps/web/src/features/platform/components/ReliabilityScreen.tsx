"use client";

import { Callout, PageHeader, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { usePlatformStaff } from "../session";
import { useReliability } from "../reliabilityQueries";
import { BackupsPanel } from "./BackupsPanel";
import { BudgetsPanel } from "./BudgetsPanel";
import { DrillsPanel } from "./DrillsPanel";
import { ReliabilityOverviewPanel } from "./ReliabilityOverviewPanel";
import { ReliabilitySettingsPanel } from "./ReliabilitySettingsPanel";

/**
 * /platform/reliability (PLT-41, PLT-43, SEC-15): is the service recoverable and fast? Recovery against the tier's RPO and RTO, the newest backup and its locked, encrypted copy in a second region, the timed restore drill and
 * the performance budgets CI enforces. Marunthagam staff only. Seeing needs platform.reliability.view; recording and changing need platform.reliability.manage (the API checks every call).
 */
export function ReliabilityScreen() {
  const staff = usePlatformStaff();
  const canView = staff?.permissions?.includes("platform.reliability.view") ?? false;
  const query = useReliability(canView);
  const d = query.data;
  return (
    <div className="flex flex-col gap-4" data-testid="reliability">
      <PageHeader eyebrow="Platform" title="Reliability" description="Can the service be brought back, how fast, and is it fast enough: recovery targets, backups and their copies, restore drills and performance budgets." className="mb-0" />
      {!canView ? <Callout tone="warning">You don&rsquo;t have permission to see this page.</Callout>
        : query.isError ? <Callout tone="critical">{problemMessage(query.error, "Couldn’t load this page.")}</Callout>
        : !d ? <Skeleton className="h-64" /> : (
          <Tabs defaultValue="overview">
            <TabsList aria-label="Reliability">
              <TabsTrigger value="overview" data-testid="rel-tab-overview">Overview</TabsTrigger>
              <TabsTrigger value="backups" data-testid="rel-tab-backups">Backups and copies</TabsTrigger>
              <TabsTrigger value="drills" data-testid="rel-tab-drills">Restore drills</TabsTrigger>
              <TabsTrigger value="budgets" data-testid="rel-tab-budgets">Performance budgets</TabsTrigger>
              <TabsTrigger value="settings" data-testid="rel-tab-settings">Settings</TabsTrigger>
            </TabsList>
            <TabsContent value="overview"><ReliabilityOverviewPanel data={d} /></TabsContent>
            <TabsContent value="backups"><BackupsPanel data={d} /></TabsContent>
            <TabsContent value="drills"><DrillsPanel data={d} /></TabsContent>
            <TabsContent value="budgets"><BudgetsPanel data={d} /></TabsContent>
            <TabsContent value="settings"><ReliabilitySettingsPanel data={d} /></TabsContent>
          </Tabs>
        )}
    </div>
  );
}
