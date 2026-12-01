"use client";

import { cn } from "../cn";
import { Button } from "../components/button";
import { Callout, PageHeader } from "../components/display";

type FormPageProps = {
  eyebrow?: React.ReactNode;
  title: React.ReactNode;
  description?: React.ReactNode;
  /** Form-level error from the API (field errors sit next to their fields). */
  error?: React.ReactNode;
  /** <Card> sections holding <Field>s. */
  children: React.ReactNode;
  onSubmit: (e: React.FormEvent<HTMLFormElement>) => void;
  submitLabel?: string;
  cancelLabel?: string;
  onCancel?: () => void;
  saving?: boolean;
  /** Disable Save until something changed. */
  canSubmit?: boolean;
  className?: string;
  "data-testid"?: string;
};

/**
 * Full-page form: header, the sections, and a Save / Cancel bar pinned to the bottom so it is always reachable, on a
 * 375 px phone too. Ctrl/Cmd + Enter saves from anywhere in the form; Esc cancels. Validation lives in the screen
 * (React Hook Form + the Zod schema from packages/validation).
 */
export function FormPage({ eyebrow, title, description, error, children, onSubmit, submitLabel = "Save", cancelLabel = "Cancel", onCancel, saving, canSubmit = true, className, "data-testid": testId }: FormPageProps) {
  return (
    <form
      noValidate
      onSubmit={onSubmit}
      onKeyDown={(e) => {
        if (e.key === "Enter" && (e.metaKey || e.ctrlKey)) {
          e.preventDefault();
          e.currentTarget.requestSubmit();
        } else if (e.key === "Escape" && onCancel && !e.defaultPrevented) {
          onCancel();
        }
      }}
      className={cn("flex flex-col gap-5", className)}
      data-testid={testId}
    >
      <PageHeader eyebrow={eyebrow} title={title} description={description} className="mb-0" />
      {error && <Callout tone="critical">{error}</Callout>}
      {children}
      <div className="sticky bottom-0 z-10 -mx-1 flex flex-col-reverse gap-2 border-t border-line bg-paper px-1 py-3 sm:flex-row sm:justify-end">
        {onCancel && (
          <Button variant="outline" onClick={onCancel} disabled={saving}>
            {cancelLabel}
          </Button>
        )}
        <Button type="submit" loading={saving} disabled={!canSubmit}>
          {submitLabel}
        </Button>
      </div>
    </form>
  );
}
