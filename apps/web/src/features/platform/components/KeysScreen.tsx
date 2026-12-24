"use client";

import { useQuery } from "@tanstack/react-query";
import { Badge, Callout, Card, PageHeader, Skeleton, formatInstantInZone } from "@marunthagam/ui";
import { platformApi } from "@/lib/platformApi";
import { problemMessage } from "@/lib/problem";
import { keys } from "@/lib/query/keys";
import { usePlatformStaff } from "../session";

const ZONE = "Asia/Kolkata";

/** /platform/keys (SEC-03, SEC-04): key versions, rotation dates and which secrets are set. */
export function KeysScreen() {
  const staff = usePlatformStaff();
  const canView = staff?.permissions?.includes("platform.security.view") ?? false;
  const inventory = useQuery({ queryKey: keys.platform.keyInventory, queryFn: () => platformApi.get("/api/v1/platform/keys"), enabled: canView });
  if (staff && !canView) return <Callout tone="critical">You don&rsquo;t have permission to see keys and secrets.</Callout>;
  const data = inventory.data;
  return (
    <div className="flex flex-col gap-4">
      <PageHeader title="Keys & secrets" description="Key versions, rotation dates and which secrets are set. Values are never shown." />
      {inventory.isError && <Callout tone="critical">{problemMessage(inventory.error, "Couldn't load the inventory.")}</Callout>}
      {inventory.isLoading && <Skeleton className="h-40" />}
      {data && (
        <>
          <Card className="flex flex-col gap-2 p-4" data-testid="key-rings">
            <h2 className="text-[14px] font-medium text-ink">Key versions</h2>
            <ul className="flex flex-col divide-y divide-line">
              {(data.rings ?? []).map((r) => (
                <li key={r.name} className="flex flex-wrap items-center gap-2 py-2">
                  <span className="min-w-0 flex-1 text-[13px] text-ink">{r.name}</span>
                  {(r.keyIds ?? []).length === 0 && <Badge tint="red">No key set</Badge>}
                  {(r.keyIds ?? []).map((id) => (
                    <Badge key={id} tint={id === r.activeKeyId ? "green" : undefined}>
                      {id === r.activeKeyId ? `${id} (in use)` : id}
                    </Badge>
                  ))}
                </li>
              ))}
            </ul>
          </Card>
          <Card className="flex flex-col gap-2 p-4" data-testid="tenant-keys">
            <h2 className="text-[14px] font-medium text-ink">Per-business keys</h2>
            <p className="text-[12.5px] text-ink-3">
              {data.tenantKeys?.enabled ? "On." : "Off: records are wrapped by the master key only."} {data.tenantKeys?.businesses ?? 0} businesses have a key, {data.tenantKeys?.destroyed ?? 0} destroyed. Destroying on exit is {data.tenantKeys?.shredOnExit ? "on" : "off"}.
            </p>
          </Card>
          <Card className="flex flex-col gap-2 p-4">
            <h2 className="text-[14px] font-medium text-ink">Rotation schedule</h2>
            <p className="text-[12.5px] text-ink-3">Every {data.rotationDays} days. A business rotates from its data protection settings.</p>
            {(data.rotations ?? []).length === 0 && <p className="text-[12.5px] text-ink-3">No rotation has been run yet.</p>}
            <ul className="flex flex-col divide-y divide-line">
              {(data.rotations ?? []).map((r) => (
                <li key={r.vault} className="flex flex-wrap items-center gap-2 py-2">
                  <span className="min-w-0 flex-1 text-[13px] text-ink">{r.vault}</span>
                  <span className="text-[12.5px] text-ink-3">
                    Last {r.lastAt ? formatInstantInZone(r.lastAt, ZONE) : "never"} · {r.businesses} businesses
                  </span>
                  <Badge tint={r.overdue ? "red" : "green"}>{r.overdue ? "Overdue" : "On time"}</Badge>
                </li>
              ))}
            </ul>
          </Card>
          <Card className="flex flex-col gap-2 p-4" data-testid="secret-inventory">
            <h2 className="text-[14px] font-medium text-ink">Secret inventory</h2>
            <ul className="flex flex-col divide-y divide-line">
              {(data.secrets ?? []).map((s) => (
                <li key={s.variable} className="flex flex-wrap items-center gap-2 py-2">
                  <span className="min-w-0 flex-1 text-[13px] text-ink">{s.name}</span>
                  <span className="break-all text-[12px] text-ink-3">{s.variable}</span>
                  <Badge tint={s.configured ? "green" : undefined}>{s.configured ? "Set" : "Not set"}</Badge>
                </li>
              ))}
            </ul>
          </Card>
        </>
      )}
    </div>
  );
}
