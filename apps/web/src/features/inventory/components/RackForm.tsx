"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type Rack } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Select, Textarea } from "@marunthagam/ui";
import { RACK_NOTE_MAX, newRackForm, rackForm, type RackForm as RackFormInput, type RackValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useCreateRack, useUpdateRack } from "../queries";
import { emptyRackForm, noteOrUndefined, rackToForm, type BranchChoice } from "../utils";

const API_FIELDS = { CATALOG_RACK_CODE_TAKEN: "code", CATALOG_BRANCH_NOT_FOUND: "branchId" } as const;

/**
 * Add or edit one rack: branch (on add only, a rack never moves), code (upper-cased), name, an optional note and, when
 * editing, active. A taken code is the API's answer, shown under the field. Esc closes the form.
 */
export function RackForm({ rack, branches, branchesNote, onDone }: { rack?: Rack; branches: readonly BranchChoice[]; branchesNote?: string; onDone: () => void }) {
  const create = useCreateRack();
  const update = useUpdateRack();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<RackFormInput, unknown, RackValues>({
    resolver: zodResolver(rack ? rackForm : newRackForm),
    defaultValues: rack ? rackToForm(rack) : { ...emptyRackForm, branchId: branches.length === 1 ? (branches[0]?.id ?? "") : "" },
  });
  const { errors, isSubmitting } = form.formState;
  const noteLength = form.watch("note").length;

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape" && !e.defaultPrevented) onDone();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onDone]);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      if (rack) await update.mutateAsync({ id: rack.id ?? "", body: { code: v.code, name: v.name, note: noteOrUndefined(v.note), active: v.active }, version: rack.version ?? 0 });
      else await create.mutateAsync({ branchId: v.branchId, code: v.code, name: v.name, note: noteOrUndefined(v.note) });
      onDone();
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError("Someone else changed this rack. The list has been refreshed; close this form and open the rack again.");
        return;
      }
      setFormError(applyApiError(e, form.setError, API_FIELDS));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3" data-testid="rack-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      {rack ? (
        <p className="text-[13.5px] text-ink-2">
          Branch: <span className="font-medium text-ink">{rack.branchName}</span> <span className="text-ink-3">(a rack stays in its branch)</span>
        </p>
      ) : (
        <Field label="Branch" error={errors.branchId?.message} hint={branchesNote} required>
          <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={branches.map((b) => ({ value: b.id, label: b.name }))} placeholder="Choose the branch" />} />
        </Field>
      )}
      <div className="grid gap-3 md:grid-cols-2">
        <Field label="Code" error={errors.code?.message} hint="1 to 20 letters, digits, hyphens or slashes, for example A-01." required>
          <Input autoComplete="off" autoFocus={Boolean(rack) || branches.length === 1} maxLength={20} className="font-mono uppercase" {...form.register("code")} />
        </Field>
        <Field label="Name" error={errors.name?.message} required>
          <Input autoComplete="off" maxLength={80} {...form.register("name")} />
        </Field>
      </div>
      <Field label="Note" error={errors.note?.message} hint={`${noteLength} of ${RACK_NOTE_MAX}`} optional>
        <Textarea rows={3} maxLength={RACK_NOTE_MAX} {...form.register("note")} />
      </Field>
      {rack && (
        <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
          <Checkbox className="mt-0.5" {...form.register("active")} />
          <span>Active</span>
        </label>
      )}
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting}>
          Save
        </Button>
      </div>
    </form>
  );
}
