"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import type { DeviceOptions } from "@marunthagam/api-client";
import { Button, Callout, Field, Input, Select } from "@marunthagam/ui";
import { DEVICE_NAME_MAX, deviceRegistration, type DeviceRegistration, type DeviceRegistrationForm } from "@marunthagam/validation";
import { applyApiError } from "@/lib/problem";
import { useRegisterDevice } from "../queries";

/** Business errors that belong to one field (DeviceController error codes). */
const CODE_FIELDS = { SYNC_DEVICE_BRANCH_INVALID: "branchId", SYNC_DEVICE_NAME_TAKEN: "name" } as const;

/** Registers this computer (or any counter) against a branch. */
export function DeviceRegisterForm({ options, onDone, onCancel }: { options: DeviceOptions; onDone: () => void; onCancel?: () => void }) {
  const register = useRegisterDevice();
  const [formError, setFormError] = useState<string | null>(null);
  const branches = options.branches ?? [];
  const form = useForm<DeviceRegistrationForm, unknown, DeviceRegistration>({
    resolver: zodResolver(deviceRegistration),
    // One branch → the only sensible choice.
    defaultValues: { branchId: branches.length === 1 ? (branches[0]?.id ?? "") : "", name: "" },
  });
  const { errors, isSubmitting } = form.formState;

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await register.mutateAsync({ branchId: v.branchId, name: v.name });
    } catch (e) {
      setFormError(applyApiError(e, form.setError, CODE_FIELDS));
      return;
    }
    onDone();
  });

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="device-form">
      <h2 className="text-[14px] font-medium text-ink">Register a device</h2>
      {formError && <Callout tone="critical">{formError}</Callout>}
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Branch" error={errors.branchId?.message} required>
          <Controller
            control={form.control}
            name="branchId"
            render={({ field }) => (
              <Select ref={field.ref} value={field.value} onValueChange={field.onChange} placeholder="Choose a branch" options={branches.map((b) => ({ value: b.id ?? "", label: b.name ?? "" }))} />
            )}
          />
        </Field>
        <Field label="Device name" error={errors.name?.message} hint="For example Counter 1." required>
          <Input autoComplete="off" maxLength={DEVICE_NAME_MAX} {...form.register("name")} />
        </Field>
      </div>
      <div className="flex items-center justify-end gap-2">
        {onCancel && (
          <Button type="button" variant="ghost" onClick={onCancel}>
            Cancel
          </Button>
        )}
        <Button type="submit" loading={isSubmitting} data-testid="device-save">
          Register device
        </Button>
      </div>
    </form>
  );
}
