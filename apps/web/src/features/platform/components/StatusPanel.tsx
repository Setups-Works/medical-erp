"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { PlatformBusiness } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, Field, Textarea } from "@marunthagam/ui";
import { statusReasonForm, type StatusReasonValues } from "@marunthagam/validation";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useSetBusinessStatus } from "../businessQueries";

/** Suspend or resume a business. A reason is required; a suspended business is refused at sign-in and on every call. */
export function StatusPanel({ business, onChanged }: { business: PlatformBusiness; onChanged: (b: PlatformBusiness) => void }) {
  const suspended = business.status === "SUSPENDED";
  const action = suspended ? "resume" : "suspend";
  const setStatus = useSetBusinessStatus(business.id ?? "");
  const [confirm, setConfirm] = useState<StatusReasonValues | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<StatusReasonValues>({ resolver: zodResolver(statusReasonForm), defaultValues: { reason: "" } });

  const run = async () => {
    if (!confirm) return;
    setFormError(null);
    try {
      onChanged(await setStatus.mutateAsync({ action, reason: confirm.reason }));
      form.reset();
      setConfirm(null);
    } catch (e) {
      setConfirm(null);
      setFormError(applyApiError(e, form.setError, { PLATFORM_CUSTOMER_REASON_INVALID: "reason" }) ?? problemMessage(e, "Couldn't change the status."));
    }
  };

  return (
    <form onSubmit={form.handleSubmit((v) => setConfirm(v))} noValidate className="flex flex-col gap-3" data-testid="status-panel">
      {suspended && (
        <Callout tone="warning">
          Suspended{business.suspensionReason ? `: ${business.suspensionReason}` : ""}. Nobody in this business can sign in or use Marunthagam until you resume it. Nothing is deleted.
        </Callout>
      )}
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label={suspended ? "Reason to resume" : "Reason to suspend"} hint="Kept in the staff change log." error={form.formState.errors.reason?.message}>
        <Textarea rows={2} maxLength={300} data-testid="status-reason" {...form.register("reason")} />
      </Field>
      <div className="flex justify-end">
        <Button type="submit" size="sm" variant={suspended ? "default" : "destructive"} data-testid="status-submit">
          {suspended ? "Resume business" : "Suspend business"}
        </Button>
      </div>
      <ConfirmDialog
        open={confirm !== null}
        onOpenChange={(o) => !o && setConfirm(null)}
        title={suspended ? `Resume ${business.name}?` : `Suspend ${business.name}?`}
        description={suspended ? "Its people can sign in and work again at once." : "Its people are refused at sign-in and on every call at once. You can resume it any time."}
        confirmLabel={suspended ? "Resume" : "Suspend"}
        tone={suspended ? "default" : "destructive"}
        pending={setStatus.isPending}
        onConfirm={() => void run()}
      />
    </form>
  );
}
