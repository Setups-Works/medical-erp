"use client";

import { useState } from "react";
import type { PlatformFlag } from "@marunthagam/api-client";
import { Badge, Button } from "@marunthagam/ui";
import { FlagForm } from "./FlagForm";
import { FlagOverrides } from "./FlagOverrides";

/** One flag: its state at a glance; opens to change it and to manage per-business settings. */
export function FlagRow({ flag, canManage }: { flag: PlatformFlag; canManage: boolean }) {
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState(false);
  const overrides = flag.overrides ?? 0;

  return (
    <div className="flex flex-col gap-3 px-4 py-3">
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span className="font-medium">{flag.name}</span>
            <Badge tint={flag.enabled ? "green" : "slate"}>{flag.enabled ? "On for everyone" : "Off for everyone"}</Badge>
            {flag.earlyAccessEnabled && <Badge tint="violet">Early access</Badge>}
            {overrides > 0 && <Badge tint="blue">{overrides === 1 ? "1 business" : `${overrides} businesses`} set separately</Badge>}
          </p>
          <p className="mt-0.5 font-mono text-[12px] text-ink-3">{flag.code}</p>
          {flag.description && <p className="mt-0.5 text-[12.5px] text-ink-3">{flag.description}</p>}
        </div>
        <Button variant="ghost" size="sm" onClick={() => setOpen(!open)} aria-expanded={open} data-testid={`flag-open-${flag.code}`}>
          {open ? "Close" : "Open"}
        </Button>
      </div>
      {open && (
        <div className="flex flex-col gap-4">
          {editing ? (
            <FlagForm mode="edit" flag={flag} onDone={() => setEditing(false)} onCancel={() => setEditing(false)} />
          ) : (
            canManage && (
              <div>
                <Button variant="outline" size="sm" onClick={() => setEditing(true)} data-testid={`flag-edit-${flag.code}`}>
                  Change flag
                </Button>
              </div>
            )
          )}
          <FlagOverrides code={flag.code ?? ""} canManage={canManage} />
        </div>
      )}
    </div>
  );
}
