"use client";

import { Callout, ReportPage, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCentralControl } from "../queries";
import { OverridesPanel } from "./OverridesPanel";
import { PolicyPanel } from "./PolicyPanel";
import { PushLogPanel } from "./PushLogPanel";
import { PushPanel } from "./PushPanel";

/**
 * Head-office control for chains (/admin/central-control; PLT-29): what head office manages for the whole business and pushes to its outlets, the push log per outlet, which fields an outlet may override for itself,
 * and the overrides outlets have set. Needs central.control.view; pushing, the override rules and clearing need central.control.manage.
 */
export function CentralControlScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("central.control.view");
  const status = useCentralControl(canView);
  const header = { eyebrow: "Administration", title: "Head-office control", description: "Manage items, prices, offers, users and settings once and push them to your outlets." };
  if (!permissions.isPending && !canView) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see this page. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  const d = status.data;
  return (
    <ReportPage {...header}>
      {status.isError ? <Callout tone="critical">{problemMessage(status.error, "Couldn’t load this page.")}</Callout> : !d ? <Skeleton className="h-64" /> : (
        <Tabs defaultValue="push">
          <TabsList>
            <TabsTrigger value="push" data-testid="cc-tab-push">Push to outlets</TabsTrigger>
            <TabsTrigger value="log" data-testid="cc-tab-log">Push log</TabsTrigger>
            <TabsTrigger value="rules" data-testid="cc-tab-rules">Override rules</TabsTrigger>
            <TabsTrigger value="overrides" data-testid="cc-tab-overrides">Outlet overrides</TabsTrigger>
          </TabsList>
          <TabsContent value="push"><PushPanel status={d} /></TabsContent>
          <TabsContent value="log"><PushLogPanel status={d} /></TabsContent>
          <TabsContent value="rules"><PolicyPanel status={d} /></TabsContent>
          <TabsContent value="overrides"><OverridesPanel status={d} /></TabsContent>
        </Tabs>
      )}
    </ReportPage>
  );
}
