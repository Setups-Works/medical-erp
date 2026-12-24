"use client";

import { useState } from "react";
import { PageHeader, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePlatformStaff } from "../session";
import { ChangesPanel } from "./ChangesPanel";
import { ControlsPanel } from "./ControlsPanel";
import { FindingsPanel } from "./FindingsPanel";
import { HallOfFamePanel } from "./HallOfFamePanel";
import { StatusNoticesPanel } from "./StatusNoticesPanel";
import { IncidentsPanel } from "./IncidentsPanel";
import { MonitoringPanel } from "./MonitoringPanel";
import { ReviewsPanel } from "./ReviewsPanel";
import { SecurityOverviewPanel } from "./SecurityOverviewPanel";

type Tab = "overview" | "findings" | "incidents" | "monitoring" | "reviews" | "controls" | "hall" | "status" | "changes";

/**
 * /platform/security (PLT-44, SEC-07; shows the SEC-08, SEC-10 and SEC-14 controls): VAPT and scan findings, the
 * incident register with the CERT-In clock, security monitoring (detection rules and alerts), ASVS L2 review per
 * release, certification status and the pipeline / edge controls. Marunthagam staff only; seeing needs platform.security.view,
 * changing needs platform.security.manage (the API checks every call). Rules researched in R-24 await sign-off.
 */
export function SecurityScreen() {
  const staff = usePlatformStaff();
  const canManage = staff?.permissions?.includes("platform.security.manage") ?? false;
  const [tab, setTab] = useState<Tab>("overview");

  return (
    <div className="flex flex-col gap-4" data-testid="security">
      <PageHeader
        eyebrow="Platform"
        title="Security assurance"
        description="Findings from VAPT and scans, incidents and the CERT-In clock, alerts from the detection rules, the ASVS review per release, certification status and the pipeline controls."
        className="mb-0"
      />
      <Tabs value={tab} onValueChange={(v) => setTab(v as Tab)}>
        <TabsList aria-label="Security assurance">
          <TabsTrigger value="overview">Overview</TabsTrigger>
          <TabsTrigger value="findings">Findings</TabsTrigger>
          <TabsTrigger value="incidents">Incidents</TabsTrigger>
          <TabsTrigger value="monitoring">Monitoring</TabsTrigger>
          <TabsTrigger value="reviews">Release reviews</TabsTrigger>
          <TabsTrigger value="controls">Controls</TabsTrigger>
          <TabsTrigger value="hall">Hall of fame</TabsTrigger>
          <TabsTrigger value="status">Status page</TabsTrigger>
          <TabsTrigger value="changes">Recent changes</TabsTrigger>
        </TabsList>
        <TabsContent value="overview">
          <SecurityOverviewPanel canManage={canManage} />
        </TabsContent>
        <TabsContent value="findings">
          <FindingsPanel canManage={canManage} />
        </TabsContent>
        <TabsContent value="incidents">
          <IncidentsPanel canManage={canManage} />
        </TabsContent>
        <TabsContent value="monitoring">
          <MonitoringPanel canManage={canManage} />
        </TabsContent>
        <TabsContent value="reviews">
          <ReviewsPanel canManage={canManage} />
        </TabsContent>
        <TabsContent value="controls">
          <ControlsPanel canManage={canManage} />
        </TabsContent>
        <TabsContent value="hall">
          <HallOfFamePanel canManage={canManage} />
        </TabsContent>
        <TabsContent value="status">
          <StatusNoticesPanel canManage={canManage} />
        </TabsContent>
        <TabsContent value="changes">
          <ChangesPanel />
        </TabsContent>
      </Tabs>
    </div>
  );
}
