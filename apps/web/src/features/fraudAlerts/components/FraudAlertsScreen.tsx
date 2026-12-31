"use client";

import { Callout, ReportPage, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { AlertsPanel } from "./AlertsPanel";
import { RulesPanel } from "./RulesPanel";

/**
 * Fraud alerts (/reports/fraud-alerts, SEC-05): what one person did that is unusual (cancelled bills, reprints, discounts, returns without a bill, write-offs, price changes during a shift, bills after hours, FEFO
 * overrides, cash shortfalls), each rule with its own threshold, and every alert worked as a case with notes. An alert is a lead to look into, not an accusation. Needs reporting.fraud.view; working cases and changing
 * rules need .manage.
 */
export function FraudAlertsScreen() {
  const permissions = usePermissions();
  const header = { eyebrow: "Reports", title: "Fraud alerts", description: "Unusual activity by one person, to look into." };
  if (!permissions.isPending && !permissions.has("reporting.fraud.view")) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see fraud alerts. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  return (
    <ReportPage {...header}>
      <Tabs defaultValue="alerts">
        <TabsList>
          <TabsTrigger value="alerts" data-testid="fraud-tab-alerts">Alerts</TabsTrigger>
          <TabsTrigger value="rules" data-testid="fraud-tab-rules">Rules</TabsTrigger>
        </TabsList>
        <TabsContent value="alerts"><AlertsPanel /></TabsContent>
        <TabsContent value="rules"><RulesPanel /></TabsContent>
      </Tabs>
    </ReportPage>
  );
}
