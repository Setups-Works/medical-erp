"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { PlatformChoice } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { releaseCreate, type ReleaseCreate, type ReleaseCreateForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateRelease } from "../queries";

/** List a desktop version on a channel. It starts as a draft. */
export function ReleaseForm({ channels, onDone, onCancel }: { channels: PlatformChoice[]; onDone: () => void; onCancel: () => void }) {
  const create = useCreateRelease();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<ReleaseCreateForm, unknown, ReleaseCreate>({
    resolver: zodResolver(releaseCreate),
    defaultValues: { appVersion: "", channel: "STABLE", notes: "" },
  });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await create.mutateAsync(v);
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { PLATFORM_RELEASE_VERSION_INVALID: "appVersion", PLATFORM_RELEASE_EXISTS: "appVersion", PLATFORM_CHANNEL_UNKNOWN: "channel" }));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 rounded-card p-4 shadow-[inset_0_0_0_1px_var(--line)]" data-testid="release-form">
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Version" hint="For example 1.4.0 or 1.4.0-beta.1." error={errors.appVersion?.message} required>
          <Input autoComplete="off" spellCheck={false} data-testid="release-version" {...form.register("appVersion")} />
        </Field>
        <Field label="Channel" error={errors.channel?.message} required>
          <Controller control={form.control} name="channel" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={channels.map((c) => ({ value: c.code ?? "", label: c.label ?? "" }))} />} />
        </Field>
      </div>
      <Field label="Release notes" error={errors.notes?.message} optional>
        <Textarea rows={2} {...form.register("notes")} />
      </Field>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex gap-2">
        <Button type="submit" disabled={isSubmitting} data-testid="release-save">
          List version
        </Button>
        <Button type="button" variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </form>
  );
}
