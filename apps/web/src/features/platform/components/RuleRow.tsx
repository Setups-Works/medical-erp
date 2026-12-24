"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import type { SecurityRule } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, Field, Input } from "@marunthagam/ui";
import { ruleEdit, type RuleEdit, type RuleEditForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useUpdateRule } from "../securityQueries";
import { SeverityBadge } from "./SecurityPart";

/** One detection rule: switch it on or off, change how many events inside how many minutes make an alert. */
export function RuleRow({ rule: r, canManage }: { rule: SecurityRule; canManage: boolean }) {
  const update = useUpdateRule();
  const [editing, setEditing] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<RuleEditForm, unknown, RuleEdit>({ resolver: zodResolver(ruleEdit), defaultValues: { enabled: r.enabled ?? true, threshold: r.threshold ?? 1, windowMinutes: r.windowMinutes ?? 10 } });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await update.mutateAsync({ code: r.code ?? "", version: r.version ?? 0, body: v });
      setEditing(false);
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { SECURITY_RULE_RANGE: "threshold" }));
    }
  });
  return (
    <div className="flex flex-col gap-3 px-4 py-3">
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span className="font-medium">{r.label}</span>
            <SeverityBadge code={r.severity} />
            <Badge tint={r.enabled ? "green" : "slate"}>{r.enabled ? "On" : "Off"}</Badge>
          </p>
          <p className="mt-0.5 text-[12.5px] text-ink-3">{r.description}</p>
          <p className="mt-0.5 text-[12px] text-ink-3">
            Alerts at {r.threshold} {r.measure === "DISTINCT_IP" ? "different networks" : "events"} per {(r.groupBy ?? "").toLowerCase()} within {r.windowMinutes} minutes
          </p>
        </div>
        {canManage && !editing && (
          <Button variant="outline" size="sm" onClick={() => setEditing(true)} data-testid={`rule-edit-${r.code}`}>
            Change
          </Button>
        )}
      </div>
      {editing && (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 sm:max-w-xl" data-testid="rule-form">
          <label className="flex cursor-pointer items-center gap-2 text-[13.5px] text-ink">
            <Checkbox data-testid="rule-enabled" {...form.register("enabled")} />
            Rule is on
          </label>
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Limit" error={errors.threshold?.message} required>
              <Input inputMode="numeric" data-testid="rule-threshold" {...form.register("threshold")} />
            </Field>
            <Field label="Window (minutes)" error={errors.windowMinutes?.message} required>
              <Input inputMode="numeric" data-testid="rule-window" {...form.register("windowMinutes")} />
            </Field>
          </div>
          {formError && <Callout tone="critical">{formError}</Callout>}
          <div className="flex gap-2">
            <Button type="submit" size="sm" disabled={isSubmitting} data-testid="rule-save">
              Save rule
            </Button>
            <Button type="button" variant="ghost" size="sm" onClick={() => setEditing(false)}>
              Cancel
            </Button>
          </div>
        </form>
      )}
    </div>
  );
}
