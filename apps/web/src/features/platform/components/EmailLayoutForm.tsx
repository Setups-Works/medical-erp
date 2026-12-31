"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { useForm } from "react-hook-form";
import type { EmailLayout } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Textarea } from "@marunthagam/ui";
import { emailLayout, type EmailLayoutForm as Values, type EmailLayoutValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useSaveEmailLayout } from "../emailTemplateQueries";

/** The lines under every email. A business's own footer, where it has one, is shown above them. */
export function EmailLayoutForm({ layout, onDone }: { layout: EmailLayout; onDone: () => void }) {
  const save = useSaveEmailLayout();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<Values, unknown, EmailLayoutValues>({
    resolver: zodResolver(emailLayout),
    defaultValues: { footerText: layout.footerText ?? "", supportEmail: layout.supportEmail ?? "" },
  });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (values) => {
    setFormError(null);
    try {
      await save.mutateAsync({ version: layout.version ?? 0, values });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError));
    }
  });
  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="email-layout-form">
      <Field label="Footer" error={errors.footerText?.message} required>
        <Textarea rows={4} data-testid="email-layout-footer" {...form.register("footerText")} />
      </Field>
      <Field label="Help email" hint="Shown as “Need help?” under every email, also the ones businesses send to their customers." error={errors.supportEmail?.message} optional>
        <Input type="email" autoComplete="off" data-testid="email-layout-support" {...form.register("supportEmail")} />
      </Field>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="flex gap-2">
        <Button type="submit" disabled={isSubmitting} data-testid="email-layout-save">Save</Button>
        <Button type="button" variant="ghost" onClick={onDone}>Cancel</Button>
      </div>
    </form>
  );
}
