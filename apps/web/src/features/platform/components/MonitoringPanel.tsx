"use client";

import { useState } from "react";
import { Field, Select } from "@marunthagam/ui";
import { useDetectionRules, useSecurityAlerts } from "../securityQueries";
import { AlertRow } from "./AlertRow";
import { RuleRow } from "./RuleRow";
import { ALERT_STATUS, ListState, toOptions } from "./SecurityPart";

/** Security monitoring (SEC-07): alerts raised by the detection rules, and the rules themselves. */
export function MonitoringPanel({ canManage }: { canManage: boolean }) {
  const [status, setStatus] = useState("OPEN");
  const alerts = useSecurityAlerts(status === "ANY" ? "" : status);
  const rules = useDetectionRules();
  const alertItems = alerts.data?.items ?? [];
  const ruleItems = rules.data?.items ?? [];

  return (
    <div className="flex flex-col gap-6 pt-3">
      <section className="flex flex-col gap-3" aria-labelledby="alerts-h">
        <h2 id="alerts-h" className="text-[15px] font-medium text-ink">
          Alerts
        </h2>
        <p className="text-[12.5px] text-ink-3">The rules below are checked every five minutes against failed sign-ins, reused sessions, tokens on the wrong side and the audit log. One alert per rule and subject per window.</p>
        <div className="sm:max-w-[220px]">
          <Field label="Status">
            <Select value={status} onValueChange={setStatus} options={[{ value: "ANY", label: "Any" }, ...toOptions(ALERT_STATUS)]} />
          </Field>
        </div>
        <ListState query={alerts} isEmpty={alertItems.length === 0} emptyTitle="No alerts here.">
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="alert-list">
            {alertItems.map((a) => (
              <li key={`${a.id}-${a.version}`} data-testid="alert-row">
                <AlertRow alert={a} canManage={canManage} />
              </li>
            ))}
          </ul>
        </ListState>
      </section>
      <section className="flex flex-col gap-3" aria-labelledby="rules-h">
        <h2 id="rules-h" className="text-[15px] font-medium text-ink">
          Detection rules
        </h2>
        <ListState query={rules} isEmpty={ruleItems.length === 0} emptyTitle="No detection rules.">
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="rule-list">
            {ruleItems.map((r) => (
              <li key={`${r.code}-${r.version}`} data-testid={`rule-${r.code}`}>
                <RuleRow rule={r} canManage={canManage} />
              </li>
            ))}
          </ul>
        </ListState>
      </section>
    </div>
  );
}
