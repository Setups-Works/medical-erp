"use client";

import { useState } from "react";
import { Button, Callout, EmptyState, PageHeader, Skeleton } from "@marunthagam/ui";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useCounters, useDeviceOptions, useDevices } from "../queries";
import { DeviceRegisterForm } from "./DeviceRegisterForm";
import { DeviceRow } from "./DeviceRow";
import { QuarantineCard } from "./QuarantineCard";
import { SessionsCard } from "./SessionsCard";
import { ThisComputerCard } from "./ThisComputerCard";

/** /admin/devices (PLT-11, DSK-05): the registered counter PCs, and where the signed-in person is signed in. */
export function DevicesScreen() {
  const permissions = usePermissions();
  const canView = permissions.has("sync.device.view");
  const canManage = permissions.has("sync.device.manage");
  const devices = useDevices();
  const options = useDeviceOptions();
  const counters = useCounters();
  const [adding, setAdding] = useState(false);
  const items = devices.data?.items ?? [];
  const reload = () => void Promise.all([devices.refetch(), counters.refetch()]);

  return (
    <div className="flex flex-col gap-4">
      <PageHeader
        title="Device management"
        description="Computers registered to bill for your branches. Retiring one stops it and erases its local data."
        actions={canManage && options.data && !adding ? <Button onClick={() => setAdding(true)} data-testid="device-add">Register a device</Button> : undefined}
      />
      {!canView && !permissions.isPending ? (
        <Callout tone="critical">You don&rsquo;t have permission to see the registered devices.</Callout>
      ) : devices.isPending ? (
        <Skeleton className="h-40" aria-busy="true" />
      ) : devices.isError ? (
        <Callout tone="critical">{problemMessage(devices.error, "Couldn't load the devices.")}</Callout>
      ) : (
        <>
          {adding && options.data && <DeviceRegisterForm options={options.data} onDone={() => setAdding(false)} onCancel={() => setAdding(false)} />}
          {items.length === 0 ? (
            <EmptyState title="No devices registered yet." />
          ) : (
            <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="device-list">
              {items.map((d) => <DeviceRow key={`${d.id}-${d.version}`} device={d} counters={counters.data?.items ?? []} canManage={canManage} onReload={reload} />)}
            </ul>
          )}
          <ThisComputerCard devices={items} />
          <QuarantineCard canView={canView} canManage={canManage} />
        </>
      )}
      <SessionsCard />
    </div>
  );
}
