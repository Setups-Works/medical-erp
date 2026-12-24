"use client";

import { Callout, PageHeader, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { DocumentMasterList } from "./DocumentMasterList";

/**
 * Transporters (/masters/transporters, PTY-26): the transporters GRN, delivery and e-way bill pick from. The same list
 * as the Transporters tab on Salesman management (one API, one list). Needs sales.master.view to open and
 * sales.master.manage to add or change; the API checks every call. A supplier's or customer's default transporter, mode
 * and vehicle type are set on that party's details page. Not built: using the defaults on GRN, delivery and e-way bill,
 * e-way bill generation.
 */
export function TransportersScreen() {
  const permissions = usePermissions();
  const header = <PageHeader eyebrow="Masters" title="Transporters" description="The transporters you send goods with or receive goods from. Goods receipts, deliveries and e-way bills pick from this list." className="mb-0" />;

  if (permissions.isPending) return <div className="flex flex-col gap-4">{header}<Skeleton className="h-48" /></div>;
  if (!permissions.isError && !permissions.has("sales.master.view")) {
    return (
      <div className="flex flex-col gap-4" data-testid="transporters-denied">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see the transporters. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  return (
    <div className="flex flex-col gap-4" data-testid="transporters-screen">
      {header}
      <DocumentMasterList kind="transporters" canManage={permissions.has("sales.master.manage")} />
    </div>
  );
}
