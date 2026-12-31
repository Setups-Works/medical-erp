"use client";

import { useState } from "react";
import type { Device } from "@marunthagam/api-client";
import { Button, Callout, Card, Select } from "@marunthagam/ui";
import { deviceBridge } from "@/lib/desktopDevice";
import { useLinkThisDevice, useThisDevice } from "../sessionQueries";

/** Desktop app only: say which registered device this computer is, so it can be locked out and wiped from here. */
export function ThisComputerCard({ devices }: { devices: Device[] }) {
  const current = useThisDevice();
  const link = useLinkThisDevice();
  const [chosen, setChosen] = useState("");
  if (!deviceBridge()) return null;
  const active = devices.filter((d) => d.active);
  const choose = () => {
    const d = active.find((x) => x.id === chosen);
    if (d) link.mutate({ id: d.id ?? "", name: d.name ?? "" });
  };
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid="this-computer">
      <h2 className="text-[14px] font-medium text-ink">This computer</h2>
      <p className="text-[13px] text-ink-2" data-testid="this-computer-state">{current.data ? `Linked to ${current.data.name}. If it is retired here, its local data is erased.` : "Not linked to a registered device yet."}</p>
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center">
        <div className="w-full sm:w-64">
          <Select aria-label="Device for this computer" value={chosen} onValueChange={setChosen} placeholder="Choose a device" options={active.map((d) => ({ value: d.id ?? "", label: `${d.name} (${d.branchName})` }))} />
        </div>
        <Button variant="outline" disabled={!chosen} loading={link.isPending} onClick={choose}>
          Link this computer
        </Button>
      </div>
      {link.data === false && <Callout tone="critical">The operating system keystore is not available, so nothing was saved.</Callout>}
    </Card>
  );
}
