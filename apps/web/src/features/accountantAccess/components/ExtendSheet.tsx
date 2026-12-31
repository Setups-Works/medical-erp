"use client";

import { useState } from "react";
import { toast } from "sonner";
import type { AccountantAccess } from "@marunthagam/api-client";
import { Button, Callout, DatePicker, Field } from "@marunthagam/ui";
import { accountantExtendForm } from "@marunthagam/validation";
import { FormSheet } from "@/components/FormSheet";
import { problemMessage } from "@/lib/problem";
import { useAccountantOptions, useExtendAccountant } from "../queries";
import { plusDays } from "../utils";

/** Change the last day of access (shorter or longer, within the limit). */
export function ExtendSheet({ access, onClose }: { access: AccountantAccess; onClose: () => void }) {
  const options = useAccountantOptions();
  const extend = useExtendAccountant();
  const [endsOn, setEnds] = useState(access.endsOn ?? plusDays(30));
  const [error, setError] = useState<string | null>(null);
  const submit = () => {
    const check = accountantExtendForm.safeParse({ endsOn });
    if (!check.success) return setError(check.error.issues[0]?.message ?? "Choose the last day.");
    setError(null);
    extend.mutate({ id: access.id ?? "", version: access.version ?? 0, endsOn }, { onSuccess: () => { toast.success("Last day changed."); onClose(); }, onError: (e) => setError(problemMessage(e, "Couldn’t change the last day.")) });
  };
  return (
    <FormSheet open title={`Last day for ${access.fullName}`} onClose={onClose}>
      <div className="flex flex-col gap-4" data-testid="accountant-extend-form">
        {error && <Callout tone="critical" data-testid="accountant-extend-error">{error}</Callout>}
        <Field label="Last day of access" required hint={`At most ${options.data?.maxDays ?? 366} days from today.`}><DatePicker value={endsOn} onChange={setEnds} min={plusDays(0)} max={plusDays(options.data?.maxDays ?? 366)} /></Field>
        <div className="flex justify-end"><Button onClick={submit} loading={extend.isPending} data-testid="accountant-extend-save">Save</Button></div>
      </div>
    </FormSheet>
  );
}
