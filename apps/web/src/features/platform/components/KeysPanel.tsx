"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import { Button, Callout, Field, Input } from "@marunthagam/ui";
import { securityKeyLabel, type SecurityKeyLabelForm, type SecurityKeyLabelValues } from "@marunthagam/validation";
import { formatDateTime } from "@/features/reports/utils";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useAllKeys, useMyKeys, usePrivilegedOptions, useRegisterKey, useRemoveKey } from "../privilegedQueries";
import { usePlatformStaff } from "../session";
import { webauthnSupported } from "../webauthn";
import { ListState } from "./SecurityPart";

/** Hardware keys (FIDO2 / WebAuthn): your own, and everyone's for staff who may manage them. */
export function KeysPanel({ canView }: { canView: boolean }) {
  const staff = usePlatformStaff();
  const canManage = staff?.permissions?.includes("platform.privileged.manage") ?? false;
  const options = usePrivilegedOptions();
  const mine = useMyKeys();
  const all = useAllKeys();
  const register = useRegisterKey();
  const remove = useRemoveKey();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<SecurityKeyLabelForm, unknown, SecurityKeyLabelValues>({ resolver: zodResolver(securityKeyLabel), defaultValues: { label: "" } });
  const { errors, isSubmitting } = form.formState;
  const configured = options.data?.webauthnConfigured ?? true;
  const supported = webauthnSupported();
  const myItems = mine.data?.items ?? [];
  const allItems = all.data?.items ?? [];

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await register.mutateAsync(v.label);
      form.reset({ label: "" });
    } catch (e) {
      setFormError(e instanceof DOMException ? "The key was not used. Touch it when it blinks, or try another key." : applyApiError(e, form.setError, { PRIVILEGED_KEY_REJECTED: "label" }));
    }
  });

  return (
    <div className="flex flex-col gap-6 pt-3">
      <section className="flex flex-col gap-3" aria-labelledby="mykeys-h">
        <h2 id="mykeys-h" className="text-[15px] font-medium text-ink">
          Your keys
        </h2>
        <p className="max-w-2xl text-[12.5px] text-ink-3">A security key (a USB or NFC key) proves it is you at sign-in. Register at least two, so losing one doesn&apos;t lock you out. Up to 5.</p>
        {!configured && <Callout tone="info">Hardware keys are not set up on this server yet (MENO_WEBAUTHN_RP_ID and MENO_WEBAUTHN_ORIGINS).</Callout>}
        {configured && !supported && <Callout tone="info">This browser can&apos;t use security keys. Use a current Chrome, Edge, Firefox or Safari over https.</Callout>}
        <ListState query={mine} isEmpty={myItems.length === 0} emptyTitle="You have no keys yet.">
          <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="my-key-list">
            {myItems.map((k) => (
              <li key={k.id} className="flex flex-wrap items-center gap-3 px-4 py-3" data-testid="my-key-row">
                <div className="min-w-0 flex-1 basis-48">
                  <p className="text-[13.5px] font-medium text-ink">{k.label}</p>
                  <p className="text-[12px] text-ink-3">
                    Added <span className="font-mono">{formatDateTime(k.createdAt)}</span>
                    {k.lastUsedAt ? ` · last used ${formatDateTime(k.lastUsedAt)}` : " · not used yet"}
                  </p>
                </div>
                <Button variant="ghost" size="sm" disabled={remove.isPending} onClick={() => remove.mutate(k.id ?? "")} data-testid={`key-remove-${k.id}`}>
                  Remove
                </Button>
              </li>
            ))}
          </ul>
        </ListState>
        {remove.error && <Callout tone="critical">{problemMessage(remove.error, "Couldn't remove the key.")}</Callout>}
        {configured && supported && (
          <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3 sm:max-w-md" data-testid="key-form">
            <Field label="Name for the new key" hint="For example: Desk key." error={errors.label?.message} required>
              <Input autoComplete="off" data-testid="key-label" {...form.register("label")} />
            </Field>
            {formError && <Callout tone="critical">{formError}</Callout>}
            <div>
              <Button type="submit" disabled={isSubmitting} data-testid="key-add">
                Add a key
              </Button>
            </div>
          </form>
        )}
      </section>
      {canView && (
        <section className="flex flex-col gap-3" aria-labelledby="allkeys-h">
          <h2 id="allkeys-h" className="text-[15px] font-medium text-ink">
            Everyone&apos;s keys
          </h2>
          <ListState query={all} isEmpty={allItems.length === 0} emptyTitle="Nobody has a key yet.">
            <ul className="flex flex-col divide-y divide-line rounded-card shadow-[inset_0_0_0_1px_var(--line)]" data-testid="all-key-list">
              {allItems.map((k) => (
                <li key={k.id} className="flex flex-wrap items-center gap-3 px-4 py-3" data-testid="all-key-row">
                  <p className="min-w-0 flex-1 basis-48 text-[13.5px] text-ink">
                    <span className="font-medium">{k.staffName}</span> · {k.label}
                  </p>
                  {canManage && k.userId !== staff?.id && (
                    <Button variant="ghost" size="sm" disabled={remove.isPending} onClick={() => remove.mutate(k.id ?? "")} data-testid={`all-key-remove-${k.id}`}>
                      Remove
                    </Button>
                  )}
                </li>
              ))}
            </ul>
          </ListState>
        </section>
      )}
    </div>
  );
}
