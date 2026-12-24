"use client";

import { useState } from "react";
import { Callout, PageHeader, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { MASTER_KINDS } from "../masters";
import { DocumentMasterList } from "./DocumentMasterList";

/** Agents have their own page (/masters/agents, PTY-28). */
const TABS = MASTER_KINDS.filter((k) => k.kind !== "agents");

/**
 * Salesman management (/masters/salesmen, DOC-04): salesmen and agents with their commission, and the other masters
 * documents pick from (transporters, terms and conditions, narrations, payment modes) as tabs. Needs sales.master.view to
 * open and sales.master.manage to add or change; the API checks every call. Commission agents are on /masters/agents.
 */
export function SalesmenScreen() {
  const permissions = usePermissions();
  const [tab, setTab] = useState<string>(TABS[0]!.kind);
  const header = <PageHeader eyebrow="Masters" title="Salesman management" description="Salesmen and agents with their commission, plus the transporters, terms, narrations and payment modes your documents pick from." className="mb-0" />;

  if (permissions.isPending) return <div className="flex flex-col gap-4">{header}<Skeleton className="h-48" /></div>;
  if (!permissions.isError && !permissions.has("sales.master.view")) {
    return (
      <div className="flex flex-col gap-4" data-testid="masters-denied">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see these lists. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  const canManage = permissions.has("sales.master.manage");

  return (
    <div className="flex flex-col gap-4" data-testid="salesmen-screen">
      {header}
      <Tabs value={tab} onValueChange={setTab}>
        <TabsList aria-label="Masters">
          {TABS.map((k) => (
            <TabsTrigger key={k.kind} value={k.kind} data-testid={`tab-${k.kind}`}>
              {k.tab}
            </TabsTrigger>
          ))}
        </TabsList>
        {TABS.map((k) => (
          <TabsContent key={k.kind} value={k.kind}>
            <DocumentMasterList kind={k.kind} canManage={canManage} />
          </TabsContent>
        ))}
      </Tabs>
    </div>
  );
}
