"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { Webhook, WebhookList, WebhookSecret } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input } from "@marunthagam/ui";
import { webhookForm, type WebhookForm as Values } from "@marunthagam/validation";
import { toast } from "sonner";
import { applyApiError } from "@/lib/problem";
import { useChangeWebhook, useCreateWebhook } from "../queries";

const FIELD_OF = { DEVELOPER_WEBHOOK_NAME_TAKEN: "name", DEVELOPER_WEBHOOK_URL_INVALID: "url", DEVELOPER_EVENT_UNKNOWN: "events" } as const;

/** Adds a webhook, or changes one when `webhook` is given. */
export function WebhookForm({ list, webhook, onMade, onSaved, onCancel }: { list: WebhookList; webhook?: Webhook; onMade?: (made: WebhookSecret) => void; onSaved?: () => void; onCancel: () => void }) {
  const create = useCreateWebhook();
  const change = useChangeWebhook();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<Values>({
    resolver: zodResolver(webhookForm),
    defaultValues: { name: webhook?.name ?? "", url: webhook?.url ?? "", events: webhook?.events ?? [], enabled: webhook?.enabled ?? true },
  });
  const { errors, isSubmitting } = form.formState;

  const submit = form.handleSubmit(async (body) => {
    setError(null);
    try {
      if (webhook) {
        await change.mutateAsync({ id: webhook.id ?? "", version: webhook.version ?? 0, body });
        toast.success("Webhook changed.");
        onSaved?.();
      } else {
        onMade?.(await create.mutateAsync(body));
      }
    } catch (e) {
      setError(applyApiError(e, form.setError, FIELD_OF));
    }
  });

  return (
    <form className="flex flex-col gap-4" noValidate onSubmit={submit} data-testid="webhook-form">
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="Name" hint="The program that gets the messages, for example Web shop." error={errors.name?.message} required>
        <Input autoComplete="off" autoFocus maxLength={80} {...form.register("name")} />
      </Field>
      <Field label="Address" hint="The https address the program gave you." error={errors.url?.message} required>
        <Input type="url" inputMode="url" autoComplete="off" spellCheck={false} maxLength={500} {...form.register("url")} />
      </Field>
      <Controller
        control={form.control}
        name="events"
        render={({ field }) => (
          <fieldset className="flex flex-col gap-2" aria-describedby={errors.events ? "webhook-events-error" : undefined}>
            <legend className="mb-1 text-[13px] font-medium text-ink">Send a message when</legend>
            {(list.events ?? []).map((e) => (
              <label key={e.code} className="flex cursor-pointer gap-2.5 rounded-tile p-2.5 shadow-[inset_0_0_0_1px_var(--line-2)] hover:bg-hover">
                <Checkbox className="mt-0.5" checked={field.value.includes(e.code ?? "")} onChange={(x) => field.onChange(x.target.checked ? [...field.value, e.code] : field.value.filter((c) => c !== e.code))} />
                <span className="flex min-w-0 flex-col gap-0.5">
                  <span className="text-[13.5px] text-ink">{e.label}</span>
                  <span className="text-[12.5px] text-ink-3">{e.description}</span>
                </span>
              </label>
            ))}
            {errors.events && <p id="webhook-events-error" role="alert" className="text-[12.5px] text-danger">{errors.events.message}</p>}
          </fieldset>
        )}
      />
      {webhook && (
        <label className="flex items-center gap-2 text-[13px] text-ink-2">
          <Checkbox {...form.register("enabled")} />
          <span>Switched on</span>
        </label>
      )}
      <div className="flex justify-end gap-2">
        <Button type="button" variant="ghost" onClick={onCancel}>Cancel</Button>
        <Button type="submit" loading={isSubmitting}>{webhook ? "Save" : "Add the webhook"}</Button>
      </div>
    </form>
  );
}
