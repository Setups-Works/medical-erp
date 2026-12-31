"use client";

import { Callout, PageHeader } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";

export function PlanningPage({ title, description, view, manage, children }: { title: string; description: string; view: string; manage: string; children: (canManage: boolean) => React.ReactNode }) {
  const permissions = usePermissions();
  return (
    <div className="flex flex-col gap-4">
      <PageHeader eyebrow="Wholesale" title={title} description={description} />
      {permissions.isPending ? null : permissions.has(view) ? children(permissions.has(manage)) : <Callout tone="warning">You don&rsquo;t have permission to see this. Ask the business owner if you need it.</Callout>}
    </div>
  );
}
