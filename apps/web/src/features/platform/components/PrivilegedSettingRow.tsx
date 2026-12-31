"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import type { PrivilegedSetting } from "@marunthagam/api-client";
import { Badge, Button, Callout, Field, Input } from "@marunthagam/ui";
import { privilegedSettingEdit, type PrivilegedSettingEdit, type PrivilegedSettingEditForm } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useUpdatePrivilegedSetting } from "../privilegedQueries";
import { SETTING_HELP } from "../privilegedLabels";

/** One switch (on / off) or one limit (a number with its unit). The unit and the label come from the API. */
export function PrivilegedSettingRow({ setting: s, canManage }: { setting: PrivilegedSetting; canManage: boolean }) {
  const update = useUpdatePrivilegedSetting();
  const [editing, setEditing] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const isFlag = s.unit === "on/off";
  const code = s.code ?? "";
  const form = useForm<PrivilegedSettingEditForm, unknown, PrivilegedSettingEdit>({ resolver: zodResolver(privilegedSettingEdit), defaultValues: { value: s.value ?? 0 } });
  const { errors, isSubmitting } = form.formState;
  const save = (value: number) =>
    update.mutateAsync({ code, version: s.version ?? 0, value }).then(
      () => setEditing(false),
      (e) => setFormError(applyApiError(e, form.setError, { PRIVILEGED_SETTING_RANGE: "value" })),
    );
  const onSubmit = form.handleSubmit((v) => {
    setFormError(null);
    return save(v.value);
  });
  return (
    <div className="flex flex-col gap-2 px-4 py-3" data-testid={`pset-${code}`}>
      <div className="flex flex-wrap items-start gap-x-4 gap-y-2">
        <div className="min-w-0 flex-1 basis-64">
          <p className="flex flex-wrap items-center gap-2 text-[13.5px] text-ink">
            <span className="font-medium">{s.label}</span>
            {isFlag ? <Badge tint={s.value === 1 ? "green" : "slate"}>{s.value === 1 ? "On" : "Off"}</Badge> : <span className="font-mono text-ink-2">{s.value} {s.unit}</span>}
          </p>
          {SETTING_HELP[code] && <p className="mt-0.5 text-[12.5px] text-ink-3">{SETTING_HELP[code]}</p>}
        </div>
        {canManage && isFlag && (
          <Button variant="outline" size="sm" disabled={update.isPending} onClick={() => void save(s.value === 1 ? 0 : 1)} data-testid={`pset-toggle-${code}`}>
            {s.value === 1 ? "Switch off" : "Switch on"}
          </Button>
        )}
        {canManage && !isFlag && !editing && (
          <Button variant="outline" size="sm" onClick={() => setEditing(true)} data-testid={`pset-edit-${code}`}>
            Change
          </Button>
        )}
      </div>
      {editing && (
        <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 sm:max-w-xs">
          <Field label={`Value (${s.unit})`} error={errors.value?.message} required>
            <Input inputMode="numeric" data-testid={`pset-input-${code}`} {...form.register("value")} />
          </Field>
          <div className="flex gap-2">
            <Button type="submit" size="sm" disabled={isSubmitting} data-testid={`pset-save-${code}`}>
              Save
            </Button>
            <Button type="button" variant="ghost" size="sm" onClick={() => setEditing(false)}>
              Cancel
            </Button>
          </div>
        </form>
      )}
      {(formError || update.error) && !editing && <Callout tone="critical">{formError ?? problemMessage(update.error, "Couldn't save.")}</Callout>}
      {formError && editing && <Callout tone="critical">{formError}</Callout>}
    </div>
  );
}
