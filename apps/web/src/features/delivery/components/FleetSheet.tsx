"use client";

import { useState, type ReactNode } from "react";
import type { FieldValues, UseFormReturn } from "react-hook-form";
import { Button, Callout, Checkbox, Sheet } from "@marunthagam/ui";
import { toast } from "sonner";
import { applyApiError } from "@/lib/problem";

/** The frame every fleet form shares: sheet, error, "In use" and the buttons. */
export function FleetSheet<T extends FieldValues & { active: boolean }>({ title, form, isNew, save, errorFields, onClose, children }: { title: string; form: UseFormReturn<T>; isNew: boolean; save: (values: T) => Promise<unknown>; errorFields: Record<string, string>; onClose: () => void; children: ReactNode }) {
  const [error, setError] = useState<string | null>(null);
  const submit = form.handleSubmit(async (values) => {
    setError(null);
    try {
      await save(values);
      toast.success("Saved.");
      onClose();
    } catch (e) {
      setError(applyApiError(e, form.setError, errorFields as Parameters<typeof applyApiError<T>>[2]));
    }
  });
  return (
    <Sheet open onOpenChange={(o) => !o && onClose()} title={title}>
      <form className="flex flex-col gap-4" noValidate onSubmit={submit} data-testid="fleet-form">
        {error && <Callout tone="critical">{error}</Callout>}
        {children}
        {!isNew && (
          <label className="flex items-center gap-2 text-[13px] text-ink-2">
            <Checkbox {...form.register("active" as Parameters<typeof form.register>[0])} />
            <span>In use</span>
          </label>
        )}
        <div className="flex justify-end gap-2">
          <Button type="button" variant="ghost" onClick={onClose}>Cancel</Button>
          <Button type="submit" loading={form.formState.isSubmitting}>Save</Button>
        </div>
      </form>
    </Sheet>
  );
}
