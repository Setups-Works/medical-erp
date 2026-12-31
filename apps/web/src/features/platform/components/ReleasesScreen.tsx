"use client";

import { useState } from "react";
import { PageHeader, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePlatformStaff } from "../session";
import { BusinessesPanel } from "./BusinessesPanel";
import { ChangesPanel } from "./ChangesPanel";
import { DesktopReleasesPanel } from "./DesktopReleasesPanel";
import { FlagsPanel } from "./FlagsPanel";

type Tab = "flags" | "businesses" | "desktop" | "changes";

/**
 * /platform/releases (PLT-39): feature flags (on for everyone, for the early-access channel, or per business),
 * which release channel each business is on, the staged desktop rollout, and the change log. Marunthagam staff only; seeing
 * needs platform.release.view, changing needs platform.release.manage (the API checks every call). Not built:
 * automatic halt on crash rate (needs crash reports from the desktop app).
 */
export function ReleasesScreen() {
  const staff = usePlatformStaff();
  const canManage = staff?.permissions?.includes("platform.release.manage") ?? false;
  const [tab, setTab] = useState<Tab>("flags");

  return (
    <div className="flex flex-col gap-4" data-testid="releases">
      <PageHeader
        eyebrow="Platform"
        title="Feature flags & releases"
        description="Switch features on for everyone, for early access, or for one business; choose each business's release channel; roll the desktop app out in stages."
        className="mb-0"
      />
      <Tabs value={tab} onValueChange={(v) => setTab(v as Tab)}>
        <TabsList aria-label="Releases">
          <TabsTrigger value="flags">Feature flags</TabsTrigger>
          <TabsTrigger value="businesses">Businesses</TabsTrigger>
          <TabsTrigger value="desktop">Desktop releases</TabsTrigger>
          <TabsTrigger value="changes">Recent changes</TabsTrigger>
        </TabsList>
        <TabsContent value="flags">
          <FlagsPanel canManage={canManage} />
        </TabsContent>
        <TabsContent value="businesses">
          <BusinessesPanel canManage={canManage} />
        </TabsContent>
        <TabsContent value="desktop">
          <DesktopReleasesPanel canManage={canManage} />
        </TabsContent>
        <TabsContent value="changes">
          <ChangesPanel />
        </TabsContent>
      </Tabs>
    </div>
  );
}
