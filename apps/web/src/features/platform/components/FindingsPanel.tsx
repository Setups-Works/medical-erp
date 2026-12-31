"use client";

import { useState } from "react";
import { Button, Field, Input, Select } from "@marunthagam/ui";
import { useFindings, useSecurityOptions } from "../securityQueries";
import { FindingForm } from "./FindingForm";
import { FindingRow } from "./FindingRow";
import { FINDING_STATUS, ListState } from "./SecurityPart";

const ANY = "ANY";

/** The register of VAPT and scan findings: open ones first, by deadline, filtered by status, source, severity or words. */
export function FindingsPanel({ canManage }: { canManage: boolean }) {
  const options = useSecurityOptions();
  const [creating, setCreating] = useState(false);
  const [status, setStatus] = useState(ANY);
  const [source, setSource] = useState(ANY);
  const [severity, setSeverity] = useState(ANY);
  const [q, setQ] = useState("");
  const findings = useFindings({ status: status === ANY ? "" : status, source: source === ANY ? "" : source, severity: severity === ANY ? "" : severity, q });
  const items = findings.data?.items ?? [];
  const any = (label: string) => ({ value: ANY, label });

  return (
    <div className="flex flex-col gap-3 pt-3">
      <div className="flex items-center justify-between gap-3">
        <p className="text-[12.5px] text-ink-3">Every finding from the annual VAPT and from the scans gets a fix-by date from its severity (critical 7 days, high 30; set by the API). Close it as fixed, or accept the risk with a reason.</p>
        {canManage && !creating && (
          <Button variant="outline" onClick={() => setCreating(true)} data-testid="finding-new">
            Record a finding
          </Button>
        )}
      </div>
      {creating && <FindingForm options={options.data} onDone={() => setCreating(false)} onCancel={() => setCreating(false)} />}
      <div className="grid gap-3 sm:grid-cols-4">
        <Field label="Status">
          <Select value={status} onValueChange={setStatus} options={[any("Any"), ...Object.entries(FINDING_STATUS).map(([value, v]) => ({ value, label: v.label }))]} />
        </Field>
        <Field label="Source">
          <Select value={source} onValueChange={setSource} options={[any("Any"), ...(options.data?.sources ?? []).map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))]} />
        </Field>
        <Field label="Severity">
          <Select value={severity} onValueChange={setSeverity} options={[any("Any"), ...(options.data?.severities ?? []).map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))]} />
        </Field>
        <Field label="Search">
          <Input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Title or reference" autoComplete="off" data-testid="finding-search" />
        </Field>
      </div>
      <ListState query={findings} isEmpty={items.length === 0} emptyTitle="No findings match.">
        <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="finding-list">
          {items.map((f) => (
            <li key={`${f.id}-${f.version}`} data-testid="finding-row">
              <FindingRow finding={f} options={options.data} canManage={canManage} />
            </li>
          ))}
        </ul>
      </ListState>
    </div>
  );
}
