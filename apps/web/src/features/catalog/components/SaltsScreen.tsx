"use client";

import { useState } from "react";
import { Callout, Checkbox, PageHeader } from "@meno/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { CompositionList } from "./CompositionList";
import { SaltList } from "./SaltList";

/**
 * Generic / salt master (/masters/salts, CAT-15): the salts, and the compositions (salt + strength + unit sets) built from
 * them, each stored once. Reading needs catalog.item.view; adding, renaming and making inactive need
 * catalog.item.manage. The API checks every call. Medicines will point at a composition once the Add medicine page
 * carries the field (CAT-01 / CAT-25); until then the medicine's composition stays text.
 */
export function SaltsScreen() {
  const permissions = usePermissions();
  const [showInactive, setShowInactive] = useState(false);
  const denied = !permissions.isPending && !permissions.isError && !permissions.has("catalog.item.view");
  const header = <PageHeader eyebrow="Masters" title="Generic / salt master" description="Active ingredients and the strengths they come in. The same composition is never stored twice." className="mb-0" />;

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have access to the salt master. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  const canManage = permissions.has("catalog.item.manage");

  return (
    <div className="flex flex-col gap-4">
      {header}
      <label className="flex min-h-8 w-fit cursor-pointer items-center gap-2 text-[13px] text-ink-2 pointer-coarse:min-h-10">
        <Checkbox checked={showInactive} onChange={(e) => setShowInactive(e.target.checked)} />
        Show inactive
      </label>
      <div className="grid gap-4 lg:grid-cols-2">
        <SaltList canManage={canManage} showInactive={showInactive} />
        <CompositionList canManage={canManage} showInactive={showInactive} />
      </div>
    </div>
  );
}
