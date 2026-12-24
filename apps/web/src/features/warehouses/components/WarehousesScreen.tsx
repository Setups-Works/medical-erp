"use client";

import { useRouter } from "next/navigation";
import { useState } from "react";
import type { Warehouse } from "@marunthagam/api-client";
import { Badge, Button, Callout, EmptyState, PageHeader, Segmented, Skeleton } from "@marunthagam/ui";
import { FormSheet } from "@/components/FormSheet";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useWarehouses } from "../queries";
import { LocationStockSection } from "./LocationStockSection";
import { WarehouseForm } from "./WarehouseForm";

type Status = "ACTIVE" | "INACTIVE" | "ALL";
const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
];

/**
 * Warehouse management (/inventory/warehouses, MKT-06): the godowns and cold rooms of each branch, added, renamed and
 * made inactive here; a medicine's default in / out warehouse (CAT-27) picks from them. Below the list, stock by
 * location and moves between a branch's warehouses (location-level stock). Needs tenancy.warehouse.view to look and .manage to change; the API
 * checks every call.
 */
export function WarehousesScreen() {
  const router = useRouter();
  const permissions = usePermissions();
  const [status, setStatus] = useState<Status>("ACTIVE");
  const [drawer, setDrawer] = useState<{ warehouse?: Warehouse } | null>(null);
  const canView = permissions.has("tenancy.warehouse.view");
  const canManage = permissions.has("tenancy.warehouse.manage");
  const warehouses = useWarehouses({ active: status === "ALL" ? undefined : status === "ACTIVE" }, canView);
  const denied = !permissions.isPending && !permissions.isError && !canView;

  const header = (
    <PageHeader
      title="Warehouse management"
      description="Godowns and cold rooms of each branch."
      className="mb-0"
      actions={
        <>
          {permissions.has("tenancy.warehousesetting.manage") && (
            <Button variant="outline" onClick={() => router.push("/admin/warehouses/")} data-testid="warehouse-settings-link">
              Warehouse settings
            </Button>
          )}
          {canManage && <Button onClick={() => setDrawer({})} data-testid="add-warehouse">Add warehouse</Button>}
        </>
      }
    />
  );

  if (denied) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="warning">You don&rsquo;t have permission to see warehouses. Ask the business owner if you need it.</Callout>
      </div>
    );
  }
  if (warehouses.isError) {
    return (
      <div className="flex flex-col gap-4">
        {header}
        <Callout tone="critical" action={<Button variant="outline" size="sm" onClick={() => void warehouses.refetch()}>Try again</Button>}>
          {problemMessage(warehouses.error, "Couldn't load the warehouses.")}
        </Callout>
      </div>
    );
  }

  const rows = warehouses.data ?? [];
  return (
    <div className="flex flex-col gap-4">
      {header}
      <div>
        <Segmented aria-label="Status" value={status} onValueChange={(v) => setStatus(v as Status)} options={STATUS_OPTIONS} />
      </div>
      {warehouses.isPending ? (
        <Skeleton className="h-24 rounded-card" />
      ) : rows.length === 0 ? (
        <EmptyState title={canManage ? "No warehouses yet. Add the godowns and cold rooms where you keep stock." : "No warehouses yet."} className="rounded-card shadow-[inset_0_0_0_1px_var(--line)]" />
      ) : (
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="warehouse-list">
          {rows.map((w) => (
            <li key={w.id} className="flex min-h-12 flex-wrap items-center gap-x-3 gap-y-1 px-4 py-2">
              <span className={w.active ? "text-[13.5px] text-ink" : "text-[13.5px] text-ink-3"}>{w.name}</span>
              <span className="font-mono text-[12.5px] text-ink-3">{w.code}</span>
              <span className="text-[12.5px] text-ink-3">{w.branchName}</span>
              {w.coldRoom && <Badge tint="blue">Cold room</Badge>}
              {!w.active && <Badge tint="slate">Inactive</Badge>}
              {canManage && (
                <Button variant="ghost" size="sm" className="ml-auto" onClick={() => setDrawer({ warehouse: w })} aria-label={`Edit ${w.name}`}>
                  Edit
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
      <LocationStockSection />
      <FormSheet open={drawer !== null} title={drawer?.warehouse ? "Edit warehouse" : "Add warehouse"} onClose={() => setDrawer(null)}>
        {drawer && <WarehouseForm warehouse={drawer.warehouse} onDone={() => setDrawer(null)} />}
      </FormSheet>
    </div>
  );
}
