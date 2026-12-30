"use client";

import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import type { CardTerminal } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Select } from "@marunthagam/ui";
import { cardTerminalForm, type CardTerminalFormValues } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useSaveCardTerminal } from "../cardTerminalQueries";

/** Add a card machine or change one. The branch is fixed once it is saved, because bills point at it there. */
export function CardTerminalForm({ terminal, branches, onDone }: { terminal?: CardTerminal; branches: { value: string; label: string }[]; onDone: () => void }) {
  const save = useSaveCardTerminal();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<CardTerminalFormValues>({
    resolver: zodResolver(cardTerminalForm),
    defaultValues: {
      branchId: terminal?.branchId ?? (branches.length === 1 ? branches[0]!.value : ""),
      name: terminal?.name ?? "",
      provider: terminal?.provider ?? "",
      terminalCode: terminal?.terminalCode ?? "",
      active: terminal?.active ?? true,
    },
  });
  const { errors, isSubmitting } = form.formState;
  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await save.mutateAsync({ id: terminal?.id, version: terminal?.version ?? 0, body: { ...v, provider: v.provider || undefined, terminalCode: v.terminalCode || undefined } });
      onDone();
    } catch (e) {
      setFormError(applyApiError(e, form.setError));
    }
  });

  return (
    <form onSubmit={onSubmit} noValidate autoComplete="off" className="flex flex-col gap-3" data-testid="terminal-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      {terminal ? (
        <p className="text-[13px] text-ink-3">At {terminal.branchName}</p>
      ) : (
        <Field label="Branch" error={errors.branchId?.message} required>
          <Controller control={form.control} name="branchId" render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={branches} placeholder="Choose a branch" />} />
        </Field>
      )}
      <Field label="Name" error={errors.name?.message} hint="What your staff call it, for example Front desk." required>
        <Input autoFocus maxLength={40} data-testid="terminal-name" {...form.register("name")} />
      </Field>
      <Field label="Bank or provider" error={errors.provider?.message} optional>
        <Input maxLength={60} data-testid="terminal-provider" {...form.register("provider")} />
      </Field>
      <Field label="Machine ID (TID)" error={errors.terminalCode?.message} hint="Printed on the machine and on its slips." optional>
        <Input maxLength={12} className="font-mono uppercase" data-testid="terminal-code" {...form.register("terminalCode")} />
      </Field>
      <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
        <Checkbox className="mt-0.5" {...form.register("active")} />
        <span>In use at the counter</span>
      </label>
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>Cancel</Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="terminal-save">Save</Button>
      </div>
    </form>
  );
}
