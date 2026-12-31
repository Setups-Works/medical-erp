"use client";

import { useState } from "react";
import { toast } from "sonner";
import { Button, Callout, DatePicker, Field, Input } from "@marunthagam/ui";
import { ACCOUNTANT_NAME_MAX, ACCOUNTANT_NOTE_MAX, accountantInviteForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useAccountantOptions, useInviteAccountant } from "../queries";
import { plusDays } from "../utils";

/** Invite an outside accountant (PLT-27): name, email, last day of access and a note. The id is made once per form. */
export function InviteSheet({ onClose }: { onClose: () => void }) {
  const options = useAccountantOptions();
  const invite = useInviteAccountant();
  const [id] = useState(() => crypto.randomUUID());
  const [fullName, setName] = useState("");
  const [email, setEmail] = useState("");
  const [endsOn, setEnds] = useState("");
  const [note, setNote] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);
  const days = options.data?.defaultDays ?? 90;
  const last = endsOn || plusDays(days);
  const submit = () => {
    const found: Record<string, string> = {};
    const check = accountantInviteForm.safeParse({ fullName, email, endsOn: last, note });
    if (!check.success) check.error.issues.forEach((i) => { found[String(i.path[0])] = found[String(i.path[0])] ?? i.message; });
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    setError(null);
    invite.mutate({ id, fullName: fullName.trim(), email: email.trim(), endsOn: last, note: note.trim() || undefined }, {
      onSuccess: () => { toast.success("Invitation sent."); onClose(); },
      onError: (e) => setError(problemMessage(e, "Couldn’t send the invitation. Try again.")),
    });
  };
  return (
    <FormSheet open title="Invite an accountant" onClose={onClose}>
      <div className="flex flex-col gap-4" data-testid="accountant-form">
        {error && <Callout tone="critical" data-testid="accountant-error">{error}</Callout>}
        {options.data && !options.data.emailReady && <Callout tone="warning">Email is not set up for this system, so the invitation can&rsquo;t be delivered yet.</Callout>}
        <Field label="Name" error={errors.fullName} required><Input value={fullName} onChange={(e) => setName(e.target.value)} maxLength={ACCOUNTANT_NAME_MAX} autoFocus data-testid="accountant-name" /></Field>
        <Field label="Email" error={errors.email} hint="The invitation link goes here." required><Input type="email" value={email} onChange={(e) => setEmail(e.target.value)} data-testid="accountant-email" /></Field>
        <Field label="Last day of access" error={errors.endsOn} hint={`At most ${options.data?.maxDays ?? 366} days from today. You can extend it later.`} required><DatePicker value={last} onChange={setEnds} min={plusDays(0)} max={plusDays(options.data?.maxDays ?? 366)} /></Field>
        <Field label="Note" optional error={errors.note}><Input value={note} onChange={(e) => setNote(e.target.value)} maxLength={ACCOUNTANT_NOTE_MAX} placeholder="For example: year-end audit" /></Field>
        <div className="flex justify-end"><Button onClick={submit} loading={invite.isPending} data-testid="accountant-save">Send invitation</Button></div>
      </div>
    </FormSheet>
  );
}
