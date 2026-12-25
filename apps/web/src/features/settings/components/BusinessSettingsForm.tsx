"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { toast } from "sonner";
import { isApiError, type SettingItem, type SettingsPage } from "@marunthagam/api-client";
import { Button, Callout, Card, Checkbox, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { settingFieldName, settingsForm } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useSaveSettings } from "../queries";
import { SETTINGS_CONFLICT_MESSAGE, changedSettings, settingFieldNames, settingsOf, settingsToForm } from "../utils";

type Values = Record<string, string>;

/** One setting from its definition: the type decides the control, the API supplies label, help, limits and options. */
function SettingControl({ item, form, readOnly }: { item: SettingItem; form: ReturnType<typeof useForm<Values>>; readOnly: boolean }) {
  const name = settingFieldName(item.key ?? "");
  const error = form.formState.errors[name]?.message;
  if (item.type === "BOOLEAN") {
    return (
      <div className="flex flex-col gap-1">
        <Controller
          control={form.control}
          name={name}
          render={({ field }) => (
            <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
              <Checkbox ref={field.ref} className="mt-0.5" checked={field.value === "true"} disabled={readOnly} onChange={(e) => field.onChange(e.target.checked ? "true" : "false")} data-testid={`setting-${item.key}`} />
              <span>
                {item.label}
                {item.help && <span className="block text-[12.5px] text-ink-3">{item.help}</span>}
              </span>
            </label>
          )}
        />
        {error && <p className="text-[12.5px] text-critical">{error}</p>}
      </div>
    );
  }
  if (item.type === "LIST") {
    const options = (item.options ?? []).map((o) => ({ value: o.code ?? "", label: o.label ?? "" }));
    return (
      <Field label={item.label ?? ""} hint={item.help} error={error}>
        <Controller control={form.control} name={name} render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={field.onChange} options={options} disabled={readOnly} />} />
      </Field>
    );
  }
  if (item.type === "TEXT") {
    const long = (item.max ?? 0) > 100;
    return (
      <Field label={item.label ?? ""} hint={item.help} error={error}>
        {long ? (
          <Textarea rows={3} maxLength={item.max ?? undefined} disabled={readOnly} data-testid={`setting-${item.key}`} {...form.register(name)} />
        ) : (
          <Input maxLength={item.max ?? undefined} disabled={readOnly} data-testid={`setting-${item.key}`} {...form.register(name)} />
        )}
      </Field>
    );
  }
  return (
    <Field label={item.label ?? ""} hint={item.help} error={error}>
      <Input type="number" inputMode="numeric" min={item.min ?? undefined} max={item.max ?? undefined} step={1} disabled={readOnly} className="max-w-40 font-mono" data-testid={`setting-${item.key}`} {...form.register(name)} />
    </Field>
  );
}

/**
 * Business settings (PLT-13): the groups, labels, help, limits and options all come from GET /api/v1/settings. Save
 * sends only the keys that changed with the page version as If-Match. Mounted with `key={page.version}` by the screen,
 * so a fresh version starts the form from the server's values again.
 */
export function BusinessSettingsForm({ page, canManage, onReload }: { page: SettingsPage; canManage: boolean; onReload: () => void }) {
  const save = useSaveSettings();
  const [formError, setFormError] = useState<string | null>(null);
  const [conflict, setConflict] = useState(false);
  const defs = settingsOf(page.groups);
  const form = useForm<Values>({ resolver: zodResolver(settingsForm(defs)), defaultValues: settingsToForm(page.groups) });
  const { isDirty, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (values) => {
    setFormError(null);
    setConflict(false);
    const changes = changedSettings(page.groups, values);
    if (Object.keys(changes).length === 0) return;
    try {
      const next = await save.mutateAsync({ values: changes, version: page.version ?? 0 });
      form.reset(settingsToForm(next.groups));
      toast.success("Settings saved.");
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setConflict(true);
        return;
      }
      const key = isApiError(e) && typeof e.problem.field === "string" ? e.problem.field : null;
      const field = key ? settingFieldNames(page.groups)[key] : undefined;
      if (field) {
        form.setError(field, { type: "server", message: problemMessage(e) });
        setFormError("Some details need a fix. Check the highlighted fields.");
        return;
      }
      setFormError(applyApiError(e, form.setError));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="business-settings-form">
      {!canManage && <Callout tone="info">You can see these settings but not change them. Ask the business owner if something needs to change.</Callout>}
      {conflict && (
        <Callout tone="warning" action={<Button size="sm" variant="outline" onClick={onReload} data-testid="settings-reload">Reload</Button>}>
          {SETTINGS_CONFLICT_MESSAGE}
        </Callout>
      )}
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        {(page.groups ?? []).map((g) => (
          <Card key={g.code} className="flex flex-col gap-4" data-testid={`settings-group-${g.code}`} role="group" aria-labelledby={`settings-group-${g.code}-title`}>
            <h3 id={`settings-group-${g.code}-title`} className="text-[14px] font-medium text-ink">
              {g.label}
            </h3>
            {(g.settings ?? []).map((s) => (
              <SettingControl key={s.key} item={s} form={form} readOnly={!canManage} />
            ))}
          </Card>
        ))}
      </div>
      {canManage && (
        <div className="flex items-center justify-end gap-1">
          <Button variant="ghost" size="sm" disabled={!isDirty} onClick={() => form.reset()}>
            Discard changes
          </Button>
          <Button type="submit" size="sm" loading={isSubmitting} disabled={!isDirty} data-testid="save-settings">
            Save settings
          </Button>
        </div>
      )}
    </form>
  );
}
