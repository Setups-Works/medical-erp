"use client";

import { useMemo, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { HelpSupportGrantView, HelpView } from "@marunthagam/api-client";
import { Badge, Button, Callout, Card, ChoiceCards, ConfirmDialog, Field, Icon, Input, Textarea } from "@marunthagam/ui";
import { HELP_ACCESS_NOTE_MAX, supportAccessForm, type SupportAccessFormInput, type SupportAccessFormValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { NOT_USABLE_YET, SCOPE_CHOICES, durationWords, earlierGrants, endedText, formatInstantInZone, recipientLabel, scopeLabel, secondsUntil, timeLeftWords } from "../help";
import { useGrantSupportAccess, useRevokeSupportAccess } from "../queries";

const CODE_FIELDS = { TENANCY_SUPPORT_ACCESS_HOURS_INVALID: "hours", TENANCY_SUPPORT_ACCESS_NO_PARTNER: "grantedToKind" } as const;

/**
 * Card 2: let Marunthagam support (or the sign-up partner) help for a limited time. Scope and recipient are chosen by the owner
 * (view only is only the first suggestion), the confirm names scope, duration and the end time, and the access can be
 * stopped at any moment. The page says plainly that no support tool uses the access yet.
 */
export function HelpAccessCard({ help, canManage, now }: { help: HelpView; canManage: boolean; now: number }) {
  const active = help.activeGrant;
  const zone = help.limits?.timeZone ?? "Asia/Kolkata";
  const earlier = earlierGrants(help.grants, active?.id);
  return (
    <Card className="flex flex-col gap-4" data-testid="help-access">
      <div>
        <h2 className="text-[15px] font-medium text-ink">Let Marunthagam support help you</h2>
        <p className="mt-1 text-[13.5px] text-ink-2">Give support a limited amount of time to help with set-up. You choose what they may do and for how long.</p>
      </div>
      <Callout tone="warning" title="Not usable yet">
        <span data-testid="help-not-usable">{NOT_USABLE_YET}</span>
      </Callout>
      {help.partner?.code && <PartnerBlock help={help} />}
      {active ? <ActiveGrant grant={active} zone={zone} now={now} canManage={canManage} /> : canManage ? <GrantForm help={help} now={now} /> : <p className="text-[13.5px] text-ink-3">Only the owner can give support access.</p>}
      {earlier.length > 0 && (
        <section aria-labelledby="help-history-title" className="flex flex-col gap-2">
          <h3 id="help-history-title" className="text-[13.5px] font-medium text-ink">
            Earlier access
          </h3>
          <ul className="flex flex-col divide-y divide-line rounded-tile shadow-[inset_0_0_0_1px_var(--line)]" data-testid="help-history">
            {earlier.map((g) => (
              <li key={g.id} className="flex flex-col gap-0.5 px-4 py-3 text-[13px]" data-testid="help-history-row">
                <p className="flex flex-wrap items-center gap-2 font-medium text-ink">
                  {scopeLabel(g.scope)} for {recipientLabel(g.grantedToKind, g.partnerCode)}
                  <Badge tint="slate">{g.status === "REVOKED" ? "Stopped" : "Ran out"}</Badge>
                </p>
                <p className="text-ink-3">
                  Given on {formatInstantInZone(g.grantedAt, zone)} for {durationWords(g.durationHours ?? 0)}
                </p>
                <p className="text-ink-3">{endedText(g, zone)}</p>
              </li>
            ))}
          </ul>
        </section>
      )}
    </Card>
  );
}

function PartnerBlock({ help }: { help: HelpView }) {
  const partner = help.partner!;
  return (
    <section className="flex flex-col gap-1 rounded-tile px-4 py-3 shadow-[inset_0_0_0_1px_var(--line)]" aria-labelledby="help-partner-title" data-testid="help-partner">
      <h3 id="help-partner-title" className="text-[13.5px] font-medium text-ink">
        Your implementation partner
      </h3>
      <p className="text-[13px] text-ink-2">
        Partner code from sign-up: <span className="font-mono text-ink" data-testid="help-partner-code">{partner.code}</span>
      </p>
      <p className="text-[13px] text-ink-3" data-testid="help-partner-status">
        {partner.linked ? "Linked: your partner has access right now." : "Not linked: your partner has no access. Choose “Your partner” below to give it, with the same limits as Marunthagam support."}
      </p>
      <p className="text-[12.5px] text-ink-3">Marunthagam keeps no list of partners yet. The code is all we hold, and nothing is shared until you confirm it here.</p>
    </section>
  );
}

function ActiveGrant({ grant, zone, now, canManage }: { grant: HelpSupportGrantView; zone: string; now: number; canManage: boolean }) {
  const revoke = useRevokeSupportAccess();
  const [confirm, setConfirm] = useState(false);
  const left = secondsUntil(grant.expiresAt, now);
  return (
    <div className="flex flex-col gap-3" data-testid="help-active">
      <Callout tone="success" title={`${recipientLabel(grant.grantedToKind, grant.partnerCode)} has access`}>
        <span data-testid="help-active-text">
          {scopeLabel(grant.scope)}. {timeLeftNote(left)}
        </span>
      </Callout>
      <dl className="grid gap-x-6 gap-y-2 text-[13.5px] sm:grid-cols-[10rem_1fr]">
        <dt className="text-ink-3">What they may do</dt>
        <dd className="text-ink" data-testid="help-active-scope">
          {scopeLabel(grant.scope)}
        </dd>
        <dt className="text-ink-3">Given by</dt>
        <dd className="text-ink">
          {grant.grantedByName ?? "You"} on {formatInstantInZone(grant.grantedAt, zone)}
        </dd>
        <dt className="text-ink-3">Ends</dt>
        <dd className="text-ink" data-testid="help-active-expiry">
          {formatInstantInZone(grant.expiresAt, zone)}
        </dd>
        <dt className="text-ink-3">Time left</dt>
        <dd className="text-ink" data-testid="help-active-left">
          {timeLeftWords(left)}
        </dd>
        {grant.note && (
          <>
            <dt className="text-ink-3">Your note</dt>
            <dd className="min-w-0 break-words text-ink">{grant.note}</dd>
          </>
        )}
      </dl>
      {revoke.isError && <Callout tone="critical">{problemMessage(revoke.error, "Couldn't stop the access.")}</Callout>}
      {canManage && (
        <div>
          <Button variant="outline" onClick={() => setConfirm(true)} data-testid="help-revoke">
            <Icon name="lock" />
            Stop access now
          </Button>
        </div>
      )}
      <ConfirmDialog
        open={confirm}
        onOpenChange={setConfirm}
        title="Stop access now?"
        description="Access ends straight away. This can't be undone: to give access again you start a new one."
        confirmLabel="Stop access"
        cancelLabel="Keep it"
        tone="destructive"
        pending={revoke.isPending}
        onConfirm={() => revoke.mutate({ id: grant.id ?? "", version: grant.version ?? 0 }, { onSettled: () => setConfirm(false) })}
      />
    </div>
  );
}

const timeLeftNote = (seconds: number) => (seconds > 0 ? `${timeLeftWords(seconds)}.` : "Time is up.");

function GrantForm({ help, now }: { help: HelpView; now: number }) {
  const limits = help.limits;
  const zone = limits?.timeZone ?? "Asia/Kolkata";
  const minHours = limits?.minHours ?? 1;
  const maxHours = limits?.maxHours ?? 1;
  const partnerCode = help.partner?.code;
  const schema = useMemo(() => supportAccessForm({ minHours, maxHours }), [minHours, maxHours]);
  const grant = useGrantSupportAccess();
  const [formError, setFormError] = useState<string | null>(null);
  const [pending, setPending] = useState<SupportAccessFormValues | null>(null);
  // View only is pre-selected as the safer first suggestion; the owner can pick either and nothing is sent until confirmed.
  const form = useForm<SupportAccessFormInput, unknown, SupportAccessFormValues>({
    resolver: zodResolver(schema),
    defaultValues: { scope: "VIEW", grantedToKind: "SUPPORT", hours: String(limits?.defaultHours ?? minHours), note: "" },
  });
  const errors = form.formState.errors;
  const hours = Number(form.watch("hours"));
  const noteLength = form.watch("note")?.length ?? 0;

  const confirmGrant = () => {
    if (!pending) return;
    setFormError(null);
    grant.mutate(
      { scope: pending.scope, grantedToKind: pending.grantedToKind, hours: pending.hours, note: pending.note || undefined },
      {
        onError: (e) => setFormError(applyApiError(e, form.setError, CODE_FIELDS)),
        onSettled: () => setPending(null),
      },
    );
  };

  return (
    <>
      <form onSubmit={form.handleSubmit((v) => setPending(v))} noValidate className="flex flex-col gap-4" data-testid="help-grant-form">
        {formError && <Callout tone="critical">{formError}</Callout>}
        <Field label="What may they do?" error={errors.scope?.message} required>
          <Controller control={form.control} name="scope" render={({ field }) => <ChoiceCards ref={field.ref} value={field.value} onValueChange={field.onChange} columns={2} aria-label="What support may do" options={[...SCOPE_CHOICES]} />} />
        </Field>
        {partnerCode && (
          <Field label="Who is it for?" error={errors.grantedToKind?.message} required>
            <Controller
              control={form.control}
              name="grantedToKind"
              render={({ field }) => (
                <ChoiceCards
                  ref={field.ref}
                  value={field.value}
                  onValueChange={field.onChange}
                  columns={2}
                  aria-label="Who the access is for"
                  options={[
                    { value: "SUPPORT", label: "Marunthagam support", description: "The Marunthagam team." },
                    { value: "PARTNER", label: "Your partner", description: `The partner with code ${partnerCode}.` },
                  ]}
                />
              )}
            />
          </Field>
        )}
        <div className="grid gap-4 sm:grid-cols-[12rem_1fr]">
          <Field label="For how many hours?" error={errors.hours?.message} hint={Number.isInteger(hours) && hours >= 1 ? durationWords(hours) : `${minHours} to ${maxHours} hours.`} required>
            <Input type="number" inputMode="numeric" min={minHours} max={maxHours} step={1} {...form.register("hours")} />
          </Field>
          <Field label="Why do you want help?" error={errors.note?.message} hint={`${noteLength} of ${HELP_ACCESS_NOTE_MAX} characters. Please do not write passwords.`} optional>
            <Textarea rows={2} maxLength={HELP_ACCESS_NOTE_MAX + 50} {...form.register("note")} />
          </Field>
        </div>
        <div>
          <Button type="submit" data-testid="help-grant-submit">
            Give access
          </Button>
        </div>
      </form>
      <ConfirmDialog
        open={pending !== null}
        onOpenChange={(open) => !open && setPending(null)}
        title="Give support access?"
        description={
          pending ? (
            <span data-testid="help-confirm-text">
              {recipientLabel(pending.grantedToKind, partnerCode)} will be allowed to <strong>{pending.scope === "ASSIST" ? "look and help change things (Assist)" : "look only (View only)"}</strong> for{" "}
              <strong>{durationWords(pending.hours)}</strong>, until about <strong>{formatInstantInZone(new Date(now + pending.hours * 3_600_000).toISOString(), zone)}</strong>. You can stop this any time. {NOT_USABLE_YET}
            </span>
          ) : null
        }
        confirmLabel="Give access"
        pending={grant.isPending}
        onConfirm={confirmGrant}
      />
    </>
  );
}
