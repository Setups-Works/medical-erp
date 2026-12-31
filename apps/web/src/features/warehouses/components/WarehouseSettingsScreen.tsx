"use client";

import { useRouter } from "next/navigation";
import { Button, Callout, EmptyState, PageHeader, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useWarehouseSettings, useWarehouses } from "../queries";
import { WarehouseSettingRow } from "./WarehouseSettingRow";

/**
 * Warehouse settings (/admin/warehouses, MKT-06): each branch's default receiving and issuing warehouse, picked from the
 * branch's active warehouses (added on Warehouse management). Needs tenancy.warehousesetting.manage to look and to
 * change; the API checks every call. A medicine's own default warehouse (CAT-27) wins over the branch's.
 */
export function WarehouseSettingsScreen() {
  const router = useRouter();
  const permissions = usePermissions();
  const can = permissions.has("tenancy.warehousesetting.manage");
  const denied = !permissions.isPending && !permissions.isError && !can;
  const settings = useWarehouseSettings(can);
  const warehouses = useWarehouses({ active: true }, can && permissions.has("tenancy.warehouse.view"));

  const header = (
    <PageHeader
      eyebrow="Administration"
      title="Warehouse settings"
      description="Where each branch receives stock into and issues stock from."
      className="mb-0"
      actions={
        permissions.has("tenancy.warehouse.view") && (
          <Button variant="outline" onClick={() => router.push("/inventory/warehouses/")}>
            Warehouse management
          </Button>
        )
      }
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have access to warehouse settings. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (settings.isError || warehouses.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void Promise.all([settings.refetch(), warehouses.refetch()])}>Try again</Button>}>
          {problemMessage(settings.error ?? warehouses.error, "Couldn't load the warehouse settings.")}
        </Callout>
      </div>
    );
  }

  const rows = settings.data ?? [];
  return (
    <div className="flex flex-col gap-4">
      {header}
      {settings.isPending || warehouses.isPending ? (
        <Skeleton className="h-40 rounded-card" />
      ) : rows.length === 0 ? (
        <EmptyState title="No branches yet. Add a branch first." className="rounded-card shadow-[inset_0_0_0_1px_var(--line)]" />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="warehouse-setting-list">
          {rows.map((s) => (
            <li key={s.branchId} className="px-4 py-4">
              <WarehouseSettingRow setting={s} warehouses={(warehouses.data ?? []).filter((w) => w.branchId === s.branchId)} canChange={can} />
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
