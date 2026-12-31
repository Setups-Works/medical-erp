"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { FraudRule } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, Checkbox, Field, Input } from "@marunthagam/ui";
import { fraudRuleForm } from "@marunthagam/validation";
import { usePermissions } from "@/hooks/usePermissions";
import { problemMessage } from "@/lib/problem";
import { useFraudRules, useSaveFraudRule } from "../queries";

/** Each rule: on or off, its threshold, the days it looks back and (for bills after hours) the business hours. Starting thresholds are the builder's; change them to suit the business. */
export function RulesPanel() {
  const rules = useFraudRules();
  if (rules.isError) return <Callout tone="critical">{problemMessage(rules.error, "Couldn’t load the rules.")}</Callout>;
  return (
    <div className="flex flex-col gap-3" data-testid="fraud-rules">
      <Callout tone="info">A rule raises an alert when one person reaches its threshold within the look-back days. The starting thresholds are only a guide: set what is unusual for your business.</Callout>
      {(rules.data ?? []).map((r) => <RuleCard key={`${r.code}-${r.version ?? "new"}`} rule={r} />)}
    </div>
  );
}

function RuleCard({ rule }: { rule: FraudRule }) {
  const canManage = usePermissions().has("reporting.fraud.manage");
  const save = useSaveFraudRule();
  const [enabled, setEnabled] = useState(rule.enabled ?? true);
  const [threshold, setThreshold] = useState(rule.threshold ?? "");
  const [windowDays, setWindowDays] = useState(String(rule.windowDays ?? 7));
  const [openHour, setOpenHour] = useState(String(rule.openHour ?? ""));
  const [closeHour, setCloseHour] = useState(String(rule.closeHour ?? ""));
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const usesHours = rule.usesHours ?? false;
  const submit = () => {
    const found: Record<string, string> = {};
    const check = fraudRuleForm.safeParse({ enabled, threshold, windowDays, openHour, closeHour, usesHours });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    save.mutate({ code: rule.code ?? "", version: rule.version ?? undefined, body: { enabled, threshold: threshold.trim(), windowDays: Number(windowDays), ...(usesHours ? { openHour: Number(openHour), closeHour: Number(closeHour) } : {}) } }, {
      onSuccess: () => toast.success("Rule saved."),
      onError: (e) => setError(problemMessage(e, "Couldn’t save the rule.")),
    });
  };
  return (
    <Card className="flex flex-col gap-3 p-4" data-testid={`fraud-rule-${rule.code}`}>
      <div className="flex flex-wrap items-center gap-2">
        <h2 className="text-[14px] font-medium text-ink">{rule.label}</h2>
        <Badge tint={enabled ? "green" : "slate"}>{enabled ? "On" : "Off"}</Badge>
        {!rule.saved && <span className="text-[12px] text-ink-3">starting values</span>}
      </div>
      <p className="text-[13px] text-ink-2">{rule.description}</p>
      {error && <Callout tone="critical">{error}</Callout>}
      <label className="flex items-center gap-2 text-[13.5px] text-ink-2"><Checkbox checked={enabled} onChange={(e) => setEnabled(e.target.checked)} disabled={!canManage} data-testid={`fraud-enabled-${rule.code}`} />Check this rule</label>
      <div className="grid gap-3 sm:grid-cols-4 sm:items-end">
        <Field label={rule.unit === "AMOUNT" ? "Alert at (amount)" : "Alert at (times)"} error={errors.threshold}><Input inputMode="decimal" value={threshold} onChange={(e) => setThreshold(e.target.value)} disabled={!canManage} data-testid={`fraud-threshold-${rule.code}`} /></Field>
        <Field label="Look back (days)" error={errors.windowDays}><Input inputMode="numeric" value={windowDays} onChange={(e) => setWindowDays(e.target.value)} disabled={!canManage} /></Field>
        {usesHours && <Field label="Opens at (hour)" error={errors.openHour}><Input inputMode="numeric" value={openHour} onChange={(e) => setOpenHour(e.target.value)} disabled={!canManage} /></Field>}
        {usesHours && <Field label="Closes at (hour)"><Input inputMode="numeric" value={closeHour} onChange={(e) => setCloseHour(e.target.value)} disabled={!canManage} /></Field>}
      </div>
      {canManage && <div><Button size="sm" onClick={submit} loading={save.isPending} data-testid={`fraud-save-${rule.code}`}>Save rule</Button></div>}
    </Card>
  );
}
