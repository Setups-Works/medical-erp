"use client";

import { useState } from "react";
import { Callout, PageHeader, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePlatformStaff } from "../session";
import { ApprovalsPanel } from "./ApprovalsPanel";
import { BreakGlassPanel } from "./BreakGlassPanel";
import { ChangesPanel } from "./ChangesPanel";
import { ElevationPanel } from "./ElevationPanel";
import { KeysPanel } from "./KeysPanel";
import { PrivilegedOverviewPanel } from "./PrivilegedOverviewPanel";
import { PrivilegedSettingsPanel } from "./PrivilegedSettingsPanel";

type Tab = "overview" | "elevation" | "approvals" | "keys" | "break-glass" | "settings" | "changes";

/**
 * /platform/privileged-access (SEC-06): hardware keys, just-in-time elevation with approval and expiry, the two-person
 * rule for destructive actions and the break-glass account. Marunthagam staff only. Seeing needs platform.privileged.view;
 * asking, approving and managing are separate rights (the API checks every call). A staff member who has no key yet
 * while keys are required sees only the Keys tab.
 */
export function PrivilegedAccessScreen() {
  const staff = usePlatformStaff();
  const can = (p: string) => staff?.permissions?.includes(p) ?? false;
  const canView = can("platform.privileged.view");
  const [tab, setTab] = useState<Tab>(canView ? "overview" : "keys");

  return (
    <div className="flex flex-col gap-4" data-testid="privileged">
      <PageHeader
        eyebrow="Platform"
        title="Privileged access"
        description="Hardware keys for staff, elevation that is approved and ends by itself, a second person for destructive actions, and the emergency account."
        className="mb-0"
      />
      {!canView && <Callout tone="info">Register a hardware key to finish signing in. The rest of this page opens once you have one.</Callout>}
      <Tabs value={tab} onValueChange={(v) => setTab(v as Tab)}>
        <TabsList aria-label="Privileged access">
          {canView && <TabsTrigger value="overview">Overview</TabsTrigger>}
          {canView && <TabsTrigger value="elevation">Elevation</TabsTrigger>}
          {canView && <TabsTrigger value="approvals">Two-person</TabsTrigger>}
          <TabsTrigger value="keys">Keys</TabsTrigger>
          {canView && <TabsTrigger value="break-glass">Break-glass</TabsTrigger>}
          {canView && <TabsTrigger value="settings">Settings</TabsTrigger>}
          {canView && <TabsTrigger value="changes">Recent changes</TabsTrigger>}
        </TabsList>
        {canView && (
          <>
            <TabsContent value="overview">
              <PrivilegedOverviewPanel />
            </TabsContent>
            <TabsContent value="elevation">
              <ElevationPanel />
            </TabsContent>
            <TabsContent value="approvals">
              <ApprovalsPanel />
            </TabsContent>
            <TabsContent value="break-glass">
              <BreakGlassPanel />
            </TabsContent>
            <TabsContent value="settings">
              <PrivilegedSettingsPanel canManage={can("platform.privileged.manage")} />
            </TabsContent>
            <TabsContent value="changes">
              <ChangesPanel />
            </TabsContent>
          </>
        )}
        <TabsContent value="keys">
          <KeysPanel canView={canView} />
        </TabsContent>
      </Tabs>
    </div>
  );
}
