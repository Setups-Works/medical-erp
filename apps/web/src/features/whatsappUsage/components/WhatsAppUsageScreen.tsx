"use client";

import { useState } from "react";
import { Callout, ReportPage, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { MessagesPanel } from "./MessagesPanel";
import { RatesPanel } from "./RatesPanel";
import { TemplatesPanel } from "./TemplatesPanel";
import { UsagePanel } from "./UsagePanel";

/**
 * WhatsApp usage and cost (/admin/integrations/whatsapp/usage, NTF-08): a month's messages and cost by Meta category, branch and template, the monthly cap with its alert, the templates and their approval status,
 * the per-message rates the cost uses, and the message log. Needs notification.whatsapp.view; changing templates, rates and the cap needs .manage.
 */
export function WhatsAppUsageScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("notification.whatsapp.view");
  const [month, setMonth] = useState("");
  const header = { eyebrow: "Administration", title: "WhatsApp usage", description: "Messages, cost, templates and the monthly cap." };
  if (!permissions.isPending && !canView) {
    return <ReportPage {...header}><Callout tone="warning">You don&rsquo;t have permission to see WhatsApp usage. Ask the business owner if you need it.</Callout></ReportPage>;
  }
  return (
    <ReportPage {...header}>
      <Tabs defaultValue="usage">
        <TabsList>
          <TabsTrigger value="usage" data-testid="wa-tab-usage">Usage</TabsTrigger>
          <TabsTrigger value="templates" data-testid="wa-tab-templates">Templates</TabsTrigger>
          <TabsTrigger value="rates" data-testid="wa-tab-rates">Rates</TabsTrigger>
          <TabsTrigger value="messages" data-testid="wa-tab-messages">Messages</TabsTrigger>
        </TabsList>
        <TabsContent value="usage"><UsagePanel month={month} onMonth={setMonth} /></TabsContent>
        <TabsContent value="templates"><TemplatesPanel /></TabsContent>
        <TabsContent value="rates"><RatesPanel /></TabsContent>
        <TabsContent value="messages"><MessagesPanel month={month} /></TabsContent>
      </Tabs>
    </ReportPage>
  );
}
