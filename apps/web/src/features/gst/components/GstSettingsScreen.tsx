"use client";

import { useState } from "react";
import { Callout, PageHeader, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { HsnRatesTab } from "./HsnRatesTab";
import { NotBuiltBlock } from "./NotBuiltBlock";
import { RegistrationsTab } from "./RegistrationsTab";
import { TaxRatesTab } from "./TaxRatesTab";

type Tab = "registrations" | "rates" | "hsn";

/**
 * GST configuration (/gst/settings, GST-09; serves the "Tax settings" row too): the business's GST registrations (read
 * only), its tax rates and the rate for each HSN code. Marunthagam ships no rate: the accountant records them. Needs
 * taxation.settings.manage (owner, accountant); the API checks every call, including the reads.
 */
export function GstSettingsScreen() {
  const permissions = usePermissions();
  const [tab, setTab] = useState<Tab>("registrations");
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("taxation.settings.manage");

  const header = (
    <PageHeader
      eyebrow="GST & Compliance"
      title="GST configuration"
      description="Registrations, tax rates and the rate for each HSN code. Save the rates your accountant confirms: common medicine rates are ready to pick."
      className="mb-0"
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to change GST settings. Ask the business owner or your accountant if you need it.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      {header}
      <Tabs value={tab} onValueChange={(v) => setTab(v as Tab)}>
        <TabsList aria-label="GST configuration">
          <TabsTrigger value="registrations">Registrations</TabsTrigger>
          <TabsTrigger value="rates">Tax rates</TabsTrigger>
          <TabsTrigger value="hsn">HSN rates</TabsTrigger>
        </TabsList>
        <TabsContent value="registrations">
          <RegistrationsTab />
        </TabsContent>
        <TabsContent value="rates">
          <TaxRatesTab />
        </TabsContent>
        <TabsContent value="hsn">
          <HsnRatesTab onOpenTaxRates={() => setTab("rates")} />
        </TabsContent>
      </Tabs>
      <NotBuiltBlock />
    </div>
  );
}
