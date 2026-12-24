"use client";

import { useState } from "react";
import { isApiError, type AlertRule } from "@marunthagam/api-client";
import { Button, Checkbox, Field, Input } from "@marunthagam/ui";
import { alertThreshold } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";
import { useSaveAlertRule } from "../queries";
import { thresholdField } from "../utils";

/** One alert rule: on / off and, where it has a unit, how many days or hours. Read only without notification.rule.manage. */
export function AlertRuleRow({ rule, canManage }: { rule: AlertRule; canManage: boolean }) {
  const save = useSaveAlertRule();
  const [enabled, setEnabled] = useState(Boolean(rule.enabled));
  const [threshold, setThreshold] = useState(thresholdField(rule));
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);
  const code = rule.code ?? "";
  const unit = rule.thresholdUnit?.toLowerCase();
  const changed = enabled !== Boolean(rule.enabled) || threshold !== thresholdField(rule);

  function submit(e: React.FormEvent) {
    e.preventDefault();
    setSaved(false);
    const parsed = alertThreshold(rule).safeParse(threshold);
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message ?? "Check the number.");
      return;
    }
    setError(null);
    save.mutate(
      { code, enabled, threshold: parsed.data, version: rule.version ?? 0 },
      {
        onSuccess: () => setSaved(true),
        onError: (err) => setError(isApiError(err) && err.status === 409 ? "Someone else changed this just now. Check the values and save again." : problemMessage(err, "Couldn't save this rule.")),
      },
    );
  }

  return (
    <form onSubmit={submit} className="flex flex-wrap items-end gap-x-4 gap-y-2 px-4 py-3" data-testid={`rule-${code}`} noValidate>
      <label className="flex min-w-0 flex-1 basis-60 items-start gap-3">
        <Checkbox className="mt-0.5" checked={enabled} disabled={!canManage} onChange={(e) => setEnabled(e.target.checked)} aria-label={`${rule.label} alerts on`} data-testid={`rule-${code}-enabled`} />
        <span className="flex flex-col">
          <span className="text-[13.5px] font-medium text-ink">{rule.label}</span>
          <span className="text-[12.5px] text-ink-3">{rule.description}</span>
        </span>
      </label>
      {unit && (
        <div className="w-36">
          <Field label={`Alert ${unit} before`} error={error ?? undefined}>
            <Input inputMode="numeric" value={threshold} disabled={!canManage || !enabled} onChange={(e) => setThreshold(e.target.value)} data-testid={`rule-${code}-threshold`} />
          </Field>
        </div>
      )}
      {!unit && error && <p className="text-[12.5px] text-critical" role="alert">{error}</p>}
      {canManage && (
        <div className="flex items-center gap-2">
          <Button type="submit" size="sm" variant="outline" disabled={!changed || save.isPending} data-testid={`rule-${code}-save`}>
            {save.isPending ? "Saving…" : "Save"}
          </Button>
          {saved && !changed && <span className="text-[12.5px] text-ink-3" role="status">Saved</span>}
        </div>
      )}
    </form>
  );
}
