"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { ApiKey, ApiKeyList, ApiKeySecret } from "@marunthagam/api-client";
import { Badge, Button, Callout, Checkbox, DatePicker, Field, Input, Textarea } from "@marunthagam/ui";
import { addressList, apiKeyForm, type ApiKeyForm as Values } from "@marunthagam/validation";
import { toast } from "sonner";
import { applyApiError } from "@/lib/problem";
import { useChangeApiKey, useCreateApiKey } from "../queries";

const FIELD_OF = { DEVELOPER_KEY_NAME_TAKEN: "name", DEVELOPER_SCOPE_UNKNOWN: "scopes", DEVELOPER_SCOPE_NOT_YOURS: "scopes", DEVELOPER_RATE_INVALID: "requestsPerMinute", DEVELOPER_EXPIRY_PAST: "expiresOn", DEVELOPER_ADDRESS_INVALID: "allowedIps" } as const;

/** Makes a key, or changes one when `apiKey` is given. */
export function ApiKeyForm({ list, apiKey, onMade, onSaved, onCancel }: { list: ApiKeyList; apiKey?: ApiKey; onMade?: (made: ApiKeySecret) => void; onSaved?: () => void; onCancel: () => void }) {
  const create = useCreateApiKey();
  const change = useChangeApiKey();
  const [error, setError] = useState<string | null>(null);
  const form = useForm<Values>({
    resolver: zodResolver(apiKeyForm(list.maxRequestsPerMinute ?? 1)),
    defaultValues: {
      name: apiKey?.name ?? "",
      scopes: apiKey?.scopes ?? [],
      requestsPerMinute: String(apiKey?.requestsPerMinute ?? list.defaultRequestsPerMinute ?? ""),
      allowedIps: (apiKey?.allowedIps ?? []).join("\n"),
      expiresOn: apiKey ? (apiKey.expiresOn ?? "") : (list.defaultExpiresOn ?? ""),
    },
  });
  const { errors, isSubmitting } = form.formState;

  const submit = form.handleSubmit(async (v) => {
    setError(null);
    const body = { name: v.name, scopes: v.scopes, requestsPerMinute: Number(v.requestsPerMinute), allowedIps: addressList(v.allowedIps), expiresOn: v.expiresOn || undefined };
    try {
      if (apiKey) {
        await change.mutateAsync({ id: apiKey.id ?? "", version: apiKey.version ?? 0, body });
        toast.success("API key changed.");
        onSaved?.();
      } else {
        onMade?.(await create.mutateAsync(body));
      }
    } catch (e) {
      setError(applyApiError(e, form.setError, FIELD_OF));
    }
  });

  return (
    <form className="flex flex-col gap-4" noValidate onSubmit={submit} data-testid="api-key-form">
      {error && <Callout tone="critical">{error}</Callout>}
      <Field label="Name" hint="The program that will use it, for example Web shop." error={errors.name?.message} required>
        <Input autoComplete="off" autoFocus maxLength={80} {...form.register("name")} />
      </Field>
      <Controller
        control={form.control}
        name="scopes"
        render={({ field }) => (
          <fieldset className="flex flex-col gap-2" aria-describedby={errors.scopes ? "api-key-scopes-error" : undefined}>
            <legend className="mb-1 text-[13px] font-medium text-ink">What it may do</legend>
            {(list.scopes ?? []).map((s) => {
              const on = field.value.includes(s.code ?? "");
              const locked = !s.mayGrant && !on;
              return (
                <label key={s.code} className={`flex gap-2.5 rounded-tile p-2.5 shadow-[inset_0_0_0_1px_var(--line-2)] ${locked ? "opacity-60" : "cursor-pointer hover:bg-hover"}`}>
                  <Checkbox className="mt-0.5" checked={on} disabled={locked} onChange={(e) => field.onChange(e.target.checked ? [...field.value, s.code] : field.value.filter((c) => c !== s.code))} />
                  <span className="flex min-w-0 flex-col gap-0.5">
                    <span className="flex flex-wrap items-center gap-1.5 text-[13.5px] text-ink">
                      <span>{s.label}</span>
                      {s.writes && <Badge tint="amber">Changes data</Badge>}
                      {s.personalData && <Badge tint="violet">Personal data</Badge>}
                    </span>
                    <span className="text-[12.5px] text-ink-3">{s.description}</span>
                    {locked && <span className="text-[12.5px] text-ink-3">You don&rsquo;t have the permission for this yourself.</span>}
                  </span>
                </label>
              );
            })}
            {errors.scopes && <p id="api-key-scopes-error" role="alert" className="text-[12.5px] text-danger">{errors.scopes.message}</p>}
          </fieldset>
        )}
      />
      <Field label="Calls a minute" hint={`Up to ${list.maxRequestsPerMinute}. More calls are refused until the minute is over.`} error={errors.requestsPerMinute?.message} required>
        <Input inputMode="numeric" autoComplete="off" className="max-w-32" {...form.register("requestsPerMinute")} />
      </Field>
      <Controller
        control={form.control}
        name="expiresOn"
        render={({ field }) => (
          <div className="flex flex-col gap-2">
            <Field label="Last day it works" error={errors.expiresOn?.message}>
              <DatePicker value={field.value} onChange={field.onChange} disabled={field.value === ""} />
            </Field>
            <label className="flex items-center gap-2 text-[13px] text-ink-2">
              <Checkbox checked={field.value === ""} onChange={(e) => field.onChange(e.target.checked ? "" : (list.defaultExpiresOn ?? ""))} />
              <span>Never expires</span>
            </label>
          </div>
        )}
      />
      <Field label="Only from these addresses" hint="IP addresses or ranges, one per line. Leave empty to allow any address." error={errors.allowedIps?.message}>
        <Textarea rows={3} spellCheck={false} {...form.register("allowedIps")} />
      </Field>
      <div className="flex justify-end gap-2">
        <Button type="button" variant="ghost" onClick={onCancel}>Cancel</Button>
        <Button type="submit" loading={isSubmitting}>{apiKey ? "Save" : "Make the key"}</Button>
      </div>
    </form>
  );
}
