"use client";

import { useState } from "react";
import { Callout, PageHeader, Skeleton, Tabs, TabsContent, TabsList, TabsTrigger } from "@marunthagam/ui";
import { DocumentMasterList } from "@/features/sales/components/DocumentMasterList";
import { usePermissions } from "@/hooks/usePermissions";
import { CommissionReport } from "./CommissionReport";

/**
 * Agents (/masters/agents, PTY-28): the commission agent master, and what each agent or salesman earns. An agent and the
 * commission % are set on the customer's page. Needs sales.master.view to open, sales.master.manage to add or change and
 * reporting.commission.view for the report; the API checks every call.
 */
export function AgentsScreen() {
  const permissions = usePermissions();
  const [tab, setTab] = useState("agents");
  const header = <PageHeader eyebrow="Masters" title="Agents" description="Commission agents and what they earn. Set a customer's agent on the customer's page." className="mb-0" />;

  if (permissions.isPending) return <div className="flex flex-col gap-4">{header}<Skeleton className="h-48" /></div>;
  if (!permissions.isError && !permissions.has("sales.master.view")) {
    return (
      <div className="flex flex-col gap-4" data-testid="agents-denied">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see the agents. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  const list = <DocumentMasterList kind="agents" canManage={permissions.has("sales.master.manage")} />;

  return (
    <div className="flex flex-col gap-4" data-testid="agents-screen">
      {header}
      {permissions.has("reporting.commission.view") ? (
        <Tabs value={tab} onValueChange={setTab}>
          <TabsList aria-label="Agents">
            <TabsTrigger value="agents" data-testid="tab-agents">
              Agents
            </TabsTrigger>
            <TabsTrigger value="report" data-testid="tab-commission">
              Commission report
            </TabsTrigger>
          </TabsList>
          <TabsContent value="agents">{list}</TabsContent>
          <TabsContent value="report">
            <CommissionReport />
          </TabsContent>
        </Tabs>
      ) : (
        list
      )}
    </div>
  );
}
