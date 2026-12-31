"use client";

import { useState } from "react";
import { Button, Field, Select } from "@marunthagam/ui";
import { usePlatformStaff } from "../session";
import { REQUEST_FILTER } from "../privilegedLabels";
import { useElevations, usePrivilegedOptions } from "../privilegedQueries";
import { ElevationRequestForm } from "./ElevationRequestForm";
import { ElevationRow } from "./ElevationRow";
import { ListState } from "./SecurityPart";

/** Just-in-time elevation: ask for a gated right for a few minutes, someone else approves, it ends by itself. */
export function ElevationPanel() {
  const staff = usePlatformStaff();
  const can = (p: string) => staff?.permissions?.includes(p) ?? false;
  const options = usePrivilegedOptions();
  const [status, setStatus] = useState("PENDING");
  const [asking, setAsking] = useState(false);
  const list = useElevations(status === "ANY" ? "" : status);
  const items = list.data?.items ?? [];
  const setting = (code: string, fallback: number) => options.data?.settings?.find((s) => s.code === code)?.value ?? fallback;
  const mine = options.data?.actions?.filter((a) => can(a.permissionCode ?? "")) ?? [];

  return (
    <div className="flex flex-col gap-3 pt-3">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="max-w-2xl text-[12.5px] text-ink-3">
          Gated actions ({(options.data?.actions ?? []).map((a) => a.label).join(", ")}) can need an approved elevation when it is switched on under Settings. Someone else approves; it ends by itself.
          {!options.data?.elevationEnforced && " Elevation is not enforced yet: requests are recorded but nothing is blocked."}
        </p>
        {can("platform.privileged.request") && !asking && (
          <Button variant="outline" onClick={() => setAsking(true)} data-testid="elevation-new">
            Ask for elevation
          </Button>
        )}
      </div>
      {asking && <ElevationRequestForm actions={mine} defaultMinutes={setting("elevation_default_minutes", 60)} maxMinutes={setting("elevation_max_minutes", 480)} onDone={() => setAsking(false)} onCancel={() => setAsking(false)} />}
      <div className="sm:max-w-[220px]">
        <Field label="Show">
          <Select value={status} onValueChange={setStatus} options={REQUEST_FILTER} data-testid="elevation-filter" />
        </Field>
      </div>
      <ListState query={list} isEmpty={items.length === 0} emptyTitle="No requests here.">
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="elevation-list">
          {items.map((e) => (
            <li key={`${e.id}-${e.version}`} data-testid="elevation-row">
              <ElevationRow item={e} me={staff?.id ?? ""} canApprove={can("platform.privileged.approve")} canRequest={can("platform.privileged.request")} />
            </li>
          ))}
        </ul>
      </ListState>
    </div>
  );
}
