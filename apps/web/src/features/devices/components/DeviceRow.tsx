"use client";

import { useState } from "react";
import type { Device } from "@meno/api-client";
import { Badge, Button, formatDate, Icon, Input } from "@meno/ui";
import { DEVICE_NAME_MAX, deviceName } from "@meno/validation";
import { problemMessage } from "@/lib/problem";
import { useChangeDevice } from "../queries";

/** One registered device: rename, retire (asks once more inline) or bring back. */
export function DeviceRow({ device: d, canManage = true }: { device: Device; canManage?: boolean }) {
  const change = useChangeDevice();
  const [renaming, setRenaming] = useState(false);
  const [confirmRetire, setConfirmRetire] = useState(false);
  const [name, setName] = useState(d.name ?? "");
  const [nameError, setNameError] = useState<string | null>(null);
  const base = { id: d.id ?? "", version: d.version ?? 0 };

  function saveName() {
    const parsed = deviceName.safeParse(name);
    if (!parsed.success) return setNameError(parsed.error.issues[0]?.message ?? "Check the name.");
    setNameError(null);
    change.mutate({ ...base, name: parsed.data, active: Boolean(d.active) }, { onSuccess: () => setRenaming(false) });
  }

  return (
    <li className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:items-center sm:gap-3" data-testid="device-row">
      <Icon name="monitor" className="hidden text-ink-3 sm:block" />
      <div className="min-w-0 flex-1">
        {renaming ? (
          <div className="flex flex-col gap-1">
            <Input
              aria-label={`New name for ${d.name}`}
              value={name}
              maxLength={DEVICE_NAME_MAX}
              autoFocus
              onChange={(e) => setName(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") saveName();
                if (e.key === "Escape") {
                  e.stopPropagation();
                  setRenaming(false);
                }
              }}
            />
            {nameError && <p className="text-[12.5px] text-critical">{nameError}</p>}
          </div>
        ) : (
          <p className="flex flex-wrap items-center gap-2 text-[14px] font-medium text-ink">
            {d.name}
            <Badge tint={d.active ? "green" : "slate"}>{d.active ? "Active" : "Retired"}</Badge>
          </p>
        )}
        <p className="truncate text-[12.5px] text-ink-3">
          {d.branchName} · Registered {formatDate(d.registeredAt)}
          {d.lastSyncAt ? ` · Last sync ${formatDate(d.lastSyncAt)}` : " · Not synced yet"}
        </p>
        {change.isError && <p className="text-[12.5px] text-critical">{problemMessage(change.error, "Couldn't update the device.")}</p>}
      </div>
      {canManage && (
        <div className="flex items-center gap-1">
          {renaming ? (
            <>
              <Button variant="ghost" size="sm" onClick={() => setRenaming(false)}>
                Cancel
              </Button>
              <Button variant="outline" size="sm" loading={change.isPending} onClick={saveName}>
                Save name
              </Button>
            </>
          ) : confirmRetire ? (
            <>
              <Button variant="ghost" size="sm" onClick={() => setConfirmRetire(false)}>
                Keep
              </Button>
              <Button variant="outline" size="sm" loading={change.isPending} onClick={() => change.mutate({ ...base, name: d.name ?? "", active: false }, { onSuccess: () => setConfirmRetire(false) })} aria-label={`Confirm retiring ${d.name}`}>
                Retire
              </Button>
            </>
          ) : d.active ? (
            <>
              <Button variant="ghost" size="sm" onClick={() => { setName(d.name ?? ""); setRenaming(true); }} aria-label={`Rename ${d.name}`}>
                Rename
              </Button>
              <Button variant="ghost" size="sm" onClick={() => setConfirmRetire(true)} aria-label={`Retire ${d.name}`}>
                Retire
              </Button>
            </>
          ) : (
            <Button variant="ghost" size="sm" loading={change.isPending} onClick={() => change.mutate({ ...base, name: d.name ?? "", active: true })} aria-label={`Bring back ${d.name}`}>
              Bring back
            </Button>
          )}
        </div>
      )}
    </li>
  );
}
