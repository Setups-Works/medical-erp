"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import type { SecuritySetting } from "@marunthagam/api-client";
import { Button, Callout, Input } from "@marunthagam/ui";
import { settingEdit, type SettingEdit, type SettingEditForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useUpdateSetting } from "../securityQueries";

/** A number the rules lean on (CERT-In hours, log retention days, VAPT interval): shown, and changed in place. */
export function SettingRow({ setting: s, canManage }: { setting: SecuritySetting; canManage: boolean }) {
  const update = useUpdateSetting();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<SettingEditForm, unknown, SettingEdit>({ resolver: zodResolver(settingEdit), defaultValues: { value: s.value ?? 1 } });
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await update.mutateAsync({ code: s.code ?? "", version: s.version ?? 0, value: v.value });
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { SECURITY_SETTING_RANGE: "value", SECURITY_RETENTION_BELOW_REQUIRED: "value" }));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-wrap items-start gap-x-4 gap-y-2 px-4 py-3" data-testid={`setting-${s.code}`}>
      <p className="min-w-0 flex-1 basis-64 text-[13.5px] text-ink">
        {s.label}
        {formError && <span className="mt-1 block text-[12.5px] text-critical">{formError}</span>}
        {form.formState.errors.value?.message && <span className="mt-1 block text-[12.5px] text-critical">{form.formState.errors.value.message}</span>}
      </p>
      <div className="flex items-center gap-2">
        <Input className="w-24" inputMode="numeric" aria-label={`${s.label} (${s.unit})`} disabled={!canManage} data-testid={`setting-input-${s.code}`} {...form.register("value")} />
        <span className="text-[12.5px] text-ink-3">{s.unit}</span>
        {canManage && (
          <Button type="submit" variant="outline" size="sm" disabled={form.formState.isSubmitting} data-testid={`setting-save-${s.code}`}>
            Save
          </Button>
        )}
      </div>
    </form>
  );
}
