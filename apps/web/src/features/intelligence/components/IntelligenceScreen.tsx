"use client";

import { Callout, ReportPage, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { CustomersTab } from "./CustomersTab";
import { MedicinesTab } from "./MedicinesTab";
import { RefillsTab } from "./RefillsTab";

/**
 * Customer and product intelligence (/reports/intelligence, ANX-04, ANX-10). Every flag, date and count is the server's; the screen only words them. What a person buys is health data, so the refill
 * list and a customer's bills need the customer and invoice permissions as well.
 */
export function IntelligenceScreen() {
  const permissions = usePermissions();
  const header = { eyebrow: "Reports", title: "Customer and product intelligence", description: "Who may be leaving, whose medicine is due again, and what isn’t selling." };
  if (!permissions.has("reporting.intelligence.view")) {
    return <ReportPage {...header}>{permissions.isPending ? null : <Callout tone="warning">You don&rsquo;t have permission to see this report. Ask the business owner if you need it.</Callout>}</ReportPage>;
  }
  const invoices = permissions.has("sales.invoice.view");
  const people = invoices && permissions.has("party.customer.view");
  return (
    <ReportPage {...header}>
      <Tabs defaultValue="customers" className="flex flex-col gap-4">
        <TabsList aria-label="Intelligence">
          <TabsTrigger value="customers">Customers</TabsTrigger>
          {people && <TabsTrigger value="refills">Refills</TabsTrigger>}
          <TabsTrigger value="medicines">Medicines</TabsTrigger>
        </TabsList>
        <TabsContent value="customers"><CustomersTab mayOpen={people} /></TabsContent>
        {people && <TabsContent value="refills"><RefillsTab /></TabsContent>}
        <TabsContent value="medicines"><MedicinesTab mayOpen={invoices} /></TabsContent>
      </Tabs>
    </ReportPage>
  );
}
