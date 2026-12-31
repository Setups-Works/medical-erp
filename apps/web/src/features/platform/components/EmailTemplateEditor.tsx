"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useMemo, useRef, useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import type { EmailTemplate } from "@marunthagam/api-client";
import { Button, Callout, ConfirmDialog, Field, Icon, Input, PageHeader, Textarea } from "@marunthagam/ui";
import { emailTemplateDraft, type EmailTemplateDraftValues as Values } from "@marunthagam/validation";
import { useDebouncedValue } from "@/hooks/useDebouncedValue";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useEmailPreview, useResetEmailTemplate, useSaveEmailTemplate } from "../emailTemplateQueries";
import { EmailPreview } from "./EmailPreview";
import { EmailTestForm } from "./EmailTestForm";

type TextField = "subject" | "heading" | "body" | "buttonLabel";
type Props = { template: EmailTemplate; layoutVersion: number; sendingEnabled: boolean; onBack: () => void };

/** One email: its words on the left, the finished email with sample values on the right, updated while typing. */
export function EmailTemplateEditor({ template, layoutVersion, sendingEnabled, onBack }: Props) {
  const code = template.code ?? "";
  const hasButton = template.hasButton ?? false;
  const variables = useMemo(
    () => (template.variables ?? []).map((v) => ({ name: v.name ?? "", label: v.label ?? "", required: v.required ?? false })),
    [template.variables],
  );
  const schema = useMemo(() => emailTemplateDraft({ hasButton, variables }), [hasButton, variables]);
  const save = useSaveEmailTemplate();
  const reset = useResetEmailTemplate();
  const [formError, setFormError] = useState<string | null>(null);
  const [asking, setAsking] = useState<"leave" | "reset" | null>(null);
  const lastField = useRef<TextField>("body");

  const form = useForm<Values>({
    resolver: zodResolver(schema),
    mode: "onChange",
    defaultValues: { subject: template.subject ?? "", heading: template.heading ?? "", body: template.body ?? "", buttonLabel: template.buttonLabel ?? "" },
  });
  const { errors, isDirty, isSubmitting } = form.formState;
  const typed = useDebouncedValue(useWatch({ control: form.control }) as Values);
  const draft = useMemo(() => {
    const parsed = schema.safeParse(typed);
    return parsed.success ? parsed.data : null;
  }, [schema, typed]);
  const preview = useEmailPreview(code, draft, layoutVersion);

  const field = (name: TextField) => ({ ...form.register(name), onFocus: () => { lastField.current = name; } });

  /** Puts {{name}} where the cursor was in the field used last. */
  const insert = (name: string) => {
    const target = lastField.current;
    const el = document.querySelector<HTMLInputElement | HTMLTextAreaElement>(`[data-email-editor] [name="${target}"]`);
    const text = form.getValues(target);
    const from = el?.selectionStart ?? text.length;
    const token = `{{${name}}}`;
    form.setValue(target, text.slice(0, from) + token + text.slice(el?.selectionEnd ?? from), { shouldDirty: true, shouldValidate: true });
    requestAnimationFrame(() => {
      el?.focus();
      el?.setSelectionRange(from + token.length, from + token.length);
    });
  };

  const onSubmit = form.handleSubmit(async (values) => {
    setFormError(null);
    try {
      await save.mutateAsync({ code, version: template.version ?? 0, values });
    } catch (e) {
      setFormError(applyApiError(e, form.setError, { EMAIL_TEMPLATE_VARIABLE_REQUIRED: "body" }));
    }
  });

  const onReset = async () => {
    setFormError(null);
    try {
      await reset.mutateAsync({ code, version: template.version ?? 0 });
    } catch (e) {
      setFormError(problemMessage(e));
    }
    setAsking(null);
  };

  return (
    <div className="flex flex-col gap-4" data-testid="email-template-editor">
      <div className="-ml-2.5">
        <Button variant="ghost" size="sm" onClick={() => (isDirty ? setAsking("leave") : onBack())} data-testid="email-template-back">
          <Icon name="arrow-left" />
          Email templates
        </Button>
      </div>
      <PageHeader
        eyebrow="Platform"
        title={template.label}
        description={template.description}
        className="mb-0"
        actions={template.customised ? <Button variant="outline" onClick={() => setAsking("reset")} data-testid="email-template-reset">Use the original</Button> : undefined}
      />
      <div className="grid items-start gap-5 lg:grid-cols-2">
        <div className="flex min-w-0 flex-col gap-5">
          <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-email-editor>
            <Field label="Subject" error={errors.subject?.message} required>
              <Input autoComplete="off" data-testid="email-subject" {...field("subject")} />
            </Field>
            <Field label="Heading" error={errors.heading?.message} required>
              <Input autoComplete="off" data-testid="email-heading" {...field("heading")} />
            </Field>
            <Field label="Message" error={errors.body?.message} required>
              <Textarea rows={14} data-testid="email-body" {...field("body")} />
            </Field>
            {hasButton && (
              <Field label="Button" hint="Where the button leads is set by Marunthagam." error={errors.buttonLabel?.message} required>
                <Input autoComplete="off" data-testid="email-button" {...field("buttonLabel")} />
              </Field>
            )}
            {variables.length > 0 && (
              <div className="flex flex-col gap-1.5">
                <p className="text-[12.5px] text-ink-3">Values filled in for each email. Press one to add it where you were typing.</p>
                <div className="flex flex-wrap gap-1.5">
                  {variables.map((v) => (
                    <Button key={v.name} type="button" variant="outline" size="sm" onClick={() => insert(v.name)} data-testid={`email-var-${v.name}`}>
                      {v.label}
                      {v.required && <span className="text-ink-3">(must stay)</span>}
                    </Button>
                  ))}
                </div>
              </div>
            )}
            <details className="text-[12.5px] text-ink-3">
              <summary className="cursor-pointer text-ink-2">How to format the message</summary>
              <ul className="mt-1.5 flex list-disc flex-col gap-1 pl-5">
                <li>Leave an empty line to start a new paragraph.</li>
                <li>Put two stars on each side of words to make them **bold**.</li>
                <li>Start lines with “- ” for a list.</li>
                <li>Write “Amount | 500” for a row of details. A row with nothing to show is left out.</li>
                <li>Start a line with “&gt; ” to put it in a box.</li>
              </ul>
            </details>
            {formError && <Callout tone="critical">{formError}</Callout>}
            <div>
              <Button type="submit" disabled={isSubmitting || !isDirty} data-testid="email-template-save">Save</Button>
            </div>
          </form>
          <EmailTestForm code={code} draft={draft} enabled={sendingEnabled} />
        </div>
        <EmailPreview preview={preview.data} stale={draft === null} error={preview.isError ? problemMessage(preview.error, "Couldn't show the preview.") : null} />
      </div>
      <ConfirmDialog
        open={asking === "leave"}
        onOpenChange={() => setAsking(null)}
        title="Leave without saving?"
        description="Your changes to this email will be lost."
        confirmLabel="Leave"
        cancelLabel="Keep editing"
        tone="destructive"
        onConfirm={onBack}
      />
      <ConfirmDialog
        open={asking === "reset"}
        onOpenChange={() => setAsking(null)}
        title="Use the original wording?"
        description="Your own wording of this email is removed. This can't be undone."
        confirmLabel="Use the original"
        tone="destructive"
        pending={reset.isPending}
        onConfirm={() => void onReset()}
      />
    </div>
  );
}
