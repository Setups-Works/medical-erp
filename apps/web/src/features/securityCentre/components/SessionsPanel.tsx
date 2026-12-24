"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { SecurityDevice, SecurityCentre, SecuritySession } from "@marunthagam/api-client";
import { Button, ConfirmDialog, DataTable, formatDate, type TableColumn } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";
import { useEndSession } from "../queries";

const stamp = (t?: string) => (t ? `${formatDate(t.slice(0, 10))} ${t.slice(11, 16)} UTC` : "");

/** Live sessions (with Sign out for people who manage security) and the devices people have signed in from recently. */
export function SessionsPanel({ centre }: { centre: SecurityCentre }) {
  const end = useEndSession();
  const [ending, setEnding] = useState<SecuritySession | null>(null);
  const sessions: TableColumn<SecuritySession>[] = [
    { key: "who", header: "Person", cell: (s) => s.userName },
    { key: "device", header: "Device", cell: (s) => <span className="break-all text-[12.5px]">{s.device || "Unknown device"}</span> },
    { key: "ip", header: "From", cell: (s) => <span className="font-mono text-[12.5px]">{s.ip}</span> },
    { key: "since", header: "Signed in", cell: (s) => stamp(s.startedAt) },
    { key: "act", header: "", cell: (s) => (s.canEnd ? <Button size="sm" variant="ghost" onClick={() => setEnding(s)} data-testid="session-end">Sign out</Button> : null) },
  ];
  const devices: TableColumn<SecurityDevice>[] = [
    { key: "who", header: "Person", cell: (d) => d.userName },
    { key: "device", header: "Device", cell: (d) => <span className="break-all text-[12.5px]">{d.device}</span> },
    { key: "first", header: "First seen", cell: (d) => stamp(d.firstSeen) },
    { key: "last", header: "Last seen", cell: (d) => stamp(d.lastSeen) },
  ];
  return (
    <div className="flex flex-col gap-3" data-testid="security-sessions">
      <h2 className="text-[13px] font-medium text-ink">Signed in now</h2>
      <DataTable label="Live sessions" rows={centre.sessions ?? []} getKey={(s) => s.id ?? ""} columns={sessions} emptyTitle="Nobody is signed in." data-testid="session-table" />
      <h2 className="text-[13px] font-medium text-ink">Devices people use</h2>
      <DataTable label="Devices" rows={centre.devices ?? []} getKey={(d) => `${d.userName}-${d.device}`} columns={devices} emptyTitle="No device seen yet." data-testid="device-table" />
      <ConfirmDialog open={ending !== null} onOpenChange={(o) => !o && setEnding(null)} title="Sign this session out?" description={`${ending?.userName ?? "The person"} will have to sign in again on that device.`} confirmLabel="Sign out" tone="destructive" pending={end.isPending}
        onConfirm={() => ending && end.mutate(ending.id ?? "", { onSuccess: () => { toast.success("Session signed out."); setEnding(null); }, onError: (e) => toast.error(problemMessage(e, "Couldn’t sign the session out.")) })} />
    </div>
  );
}
