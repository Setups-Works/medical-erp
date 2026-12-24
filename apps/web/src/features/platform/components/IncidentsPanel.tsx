"use client";

import { useState } from "react";
import { Button, Field, Select } from "@marunthagam/ui";
import { useIncidents, useSecurityOptions, useSecurityOverview } from "../securityQueries";
import { IncidentForm } from "./IncidentForm";
import { IncidentRow } from "./IncidentRow";
import { INCIDENT_STATUS, ListState, toOptions } from "./SecurityPart";

/** The incident register with the CERT-In clock (report within the configured hours of noticing it, R-24). */
export function IncidentsPanel({ canManage }: { canManage: boolean }) {
  const options = useSecurityOptions();
  const overview = useSecurityOverview();
  const [creating, setCreating] = useState(false);
  const [status, setStatus] = useState("ANY");
  const incidents = useIncidents(status === "ANY" ? "" : status);
  const items = incidents.data?.items ?? [];
  const hours = overview.data?.settings?.find((s) => s.code === "certin_report_hours")?.value;

  return (
    <div className="flex flex-col gap-3 pt-3">
      <div className="flex items-center justify-between gap-3">
        <p className="text-[12.5px] text-ink-3">
          An incident CERT-In must hear about carries a deadline{hours ? ` of ${hours} hours` : ""} from the moment it was noticed (CERT-In directions of 28-04-2022, researched, awaiting sign-off). It can&rsquo;t be resolved before the report is recorded.
        </p>
        {canManage && !creating && (
          <Button variant="outline" onClick={() => setCreating(true)} data-testid="incident-new">
            Open an incident
          </Button>
        )}
      </div>
      {creating && <IncidentForm options={options.data} certinHours={hours} onDone={() => setCreating(false)} onCancel={() => setCreating(false)} />}
      <div className="sm:max-w-[220px]">
        <Field label="Status">
          <Select value={status} onValueChange={setStatus} options={[{ value: "ANY", label: "Any" }, ...toOptions(INCIDENT_STATUS)]} />
        </Field>
      </div>
      <ListState query={incidents} isEmpty={items.length === 0} emptyTitle="No incidents recorded.">
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="incident-list">
          {items.map((i) => (
            <li key={`${i.id}-${i.version}`} data-testid="incident-row">
              <IncidentRow incident={i} canManage={canManage} />
            </li>
          ))}
        </ul>
      </ListState>
    </div>
  );
}
