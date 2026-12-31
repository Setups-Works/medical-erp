"use client";

import { useState } from "react";
import { Callout, PageHeader, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { CEILING_ADVISORY_NOTE, CEILING_SOURCE_NOTE } from "../utils";
import { CeilingEntriesTab } from "./CeilingEntriesTab";
import { MrpCheckTab } from "./MrpCheckTab";

const VIEW = "compliance.ceiling.view";
const MANAGE = "compliance.ceiling.manage";
type Tab = "prices" | "mrp";

/**
 * Ceiling prices (/compliance/ceiling-prices, CMP-12): the NPPA / DPCO ceiling prices the pharmacy has recorded, and the
 * MRP check results of the batches in stock. RULES NOT CONFIRMED (R-21): Marunthagam ships no price and does not update them,
 * and the check is advisory (statutory honesty, rule 15). Needs compliance.ceiling.view; adding and ending entries needs
 * compliance.ceiling.manage. Not a sidebar row: it is reached by its address.
 */
export function CeilingPricesScreen() {
  const permissions = usePermissions();
  const [tab, setTab] = useState<Tab>("prices");
  const denied = !permissions.isPending && !permissions.isError && !permissions.has(VIEW);

  const header = <PageHeader eyebrow="GST & Compliance" title="Ceiling prices" description="NPPA / DPCO ceiling price list and MRP check results." className="mb-0" />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see ceiling prices. Ask the business owner if you need it.</Callout>
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      {header}
      <div className="flex flex-col gap-2" data-testid="ceiling-notes">
        <Callout tone="info">{CEILING_SOURCE_NOTE}</Callout>
        <Callout tone="warning">{CEILING_ADVISORY_NOTE}</Callout>
      </div>
      <Tabs value={tab} onValueChange={(v) => setTab(v as Tab)}>
        <TabsList aria-label="Ceiling prices">
          <TabsTrigger value="prices">Ceiling prices</TabsTrigger>
          <TabsTrigger value="mrp">MRP check</TabsTrigger>
        </TabsList>
        <TabsContent value="prices">
          <CeilingEntriesTab canManage={permissions.has(MANAGE)} />
        </TabsContent>
        <TabsContent value="mrp">
          <MrpCheckTab />
        </TabsContent>
      </Tabs>
    </div>
  );
}
