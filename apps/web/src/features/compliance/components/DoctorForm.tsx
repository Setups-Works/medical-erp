"use client";

import { zodResolver } from "@hookform/resolvers/zod";
import { useState } from "react";
import { Controller, useForm } from "react-hook-form";
import { isApiError, type Doctor } from "@marunthagam/api-client";
import { Button, Callout, Checkbox, Field, Input, Select, SuggestInput } from "@marunthagam/ui";
import { doctorForm, type DoctorForm as DoctorFormInput, type DoctorValues } from "@marunthagam/validation";
import { PinLookup } from "@/features/reference/components/PinLookup";
import { citySuggestions, usePincode } from "@/features/reference/queries";
import { applyApiError, problemMessage } from "@/lib/problem";
import { useSaveDoctor } from "../queries";
import { doctorToForm, formToDoctorRequest } from "../utils";

const NONE = "none";

/**
 * Add or edit one doctor. Only the name is required; registration number and state council go together; a PIN fills the
 * district and state still empty and suggests the city. Whether the registration is free is the API's answer.
 */
export function DoctorForm({ doctor, states, onDone }: { doctor?: Doctor; states: { value: string; label: string }[]; onDone: () => void }) {
  const save = useSaveDoctor();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<DoctorFormInput, unknown, DoctorValues>({ resolver: zodResolver(doctorForm), defaultValues: doctorToForm(doctor) });
  const { errors, isSubmitting } = form.formState;
  const pin = form.watch("pincode");
  const cities = citySuggestions(usePincode(pin).data);

  const onSubmit = form.handleSubmit(async (v) => {
    setFormError(null);
    try {
      await save.mutateAsync({ id: doctor?.id, version: doctor?.version, body: formToDoctorRequest(v) });
      onDone();
    } catch (e) {
      if (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT") {
        setFormError("Someone else changed this doctor. The list has been refreshed; close this form and try again.");
        return;
      }
      // Business rules name their field on the problem (COMPLIANCE_*); Bean Validation answers with errors[].
      const field = isApiError(e) ? e.problem.field : undefined;
      if (typeof field === "string") {
        form.setError(field as keyof DoctorFormInput, { type: "server", message: problemMessage(e) });
        return;
      }
      setFormError(applyApiError(e, form.setError));
    }
  });

  // A Radix item can't have an empty value, so "not given" is a stand-in that the form stores as "".
  const stateSelect = (name: "councilState" | "stateCode") => (
    <Controller control={form.control} name={name} render={({ field }) => <Select ref={field.ref} value={field.value} onValueChange={(v) => field.onChange(v === NONE ? "" : v)} options={[{ value: NONE, label: "Not given" }, ...states]} placeholder="Choose the state" />} />
  );

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4" data-testid="doctor-form">
      {formError && <Callout tone="critical">{formError}</Callout>}
      <Field label="Name" error={errors.name?.message} required>
        <Input autoComplete="off" autoFocus data-testid="doctor-name" {...form.register("name")} />
      </Field>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Qualification" error={errors.qualification?.message} optional>
          <Input autoComplete="off" {...form.register("qualification")} />
        </Field>
        <Field label="Specialisation" error={errors.specialisation?.message} optional>
          <Input autoComplete="off" {...form.register("specialisation")} />
        </Field>
        <Field label="Registration number" error={errors.regNo?.message} optional>
          <Input autoComplete="off" className="font-mono" data-testid="doctor-reg-no" {...form.register("regNo")} />
        </Field>
        <Field label="State medical council" error={errors.councilState?.message} hint="The state that issued the number." optional>
          {stateSelect("councilState")}
        </Field>
        <Field label="Clinic or hospital" error={errors.clinic?.message} optional>
          <Input autoComplete="off" {...form.register("clinic")} />
        </Field>
        <Field label="Mobile" error={errors.phone?.message} optional>
          <Input inputMode="numeric" maxLength={10} autoComplete="off" className="font-mono" data-testid="doctor-phone" {...form.register("phone")} />
        </Field>
      </div>

      <fieldset className="flex flex-col gap-4 border-t border-line pt-4">
        <legend className="sr-only">Address</legend>
        <p className="text-[12.5px] text-ink-3">Address (optional). Once started it needs line 1, PIN, state and city.</p>
        <Field label="Address line 1" error={errors.line1?.message}>
          <Input autoComplete="off" {...form.register("line1")} />
        </Field>
        <Field label="Address line 2" error={errors.line2?.message}>
          <Input autoComplete="off" {...form.register("line2")} />
        </Field>
        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="PIN code" error={errors.pincode?.message}>
            <Input inputMode="numeric" maxLength={6} className="font-mono" data-testid="doctor-pin" {...form.register("pincode")} />
          </Field>
          <Field label="City" error={errors.city?.message} hint={cities.length ? "Pick a post office or type the city." : undefined}>
            <Controller control={form.control} name="city" render={({ field }) => <SuggestInput ref={field.ref} name={field.name} value={field.value ?? ""} onChange={field.onChange} onBlur={field.onBlur} suggestions={cities} />} />
          </Field>
          <Field label="District" error={errors.district?.message}>
            <Input data-testid="doctor-district" {...form.register("district")} />
          </Field>
          <Field label="State" error={errors.stateCode?.message}>
            {stateSelect("stateCode")}
          </Field>
        </div>
        <PinLookup
          pin={pin}
          stateCode={form.watch("stateCode")}
          states={states}
          onFound={(p) => {
            // Fill only what is still empty: never overwrite what the person entered.
            if (!form.getValues("district") && p.district) form.setValue("district", p.district, { shouldDirty: true });
            if (!form.getValues("stateCode") && p.stateCode) form.setValue("stateCode", p.stateCode, { shouldDirty: true });
          }}
        />
      </fieldset>

      {doctor && (
        <label className="flex min-h-8 cursor-pointer items-start gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
          <Checkbox className="mt-0.5" data-testid="doctor-active" {...form.register("active")} />
          <span>Active</span>
        </label>
      )}
      <div className="flex items-center justify-end gap-1">
        <Button variant="ghost" size="sm" onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" size="sm" loading={isSubmitting} data-testid="doctor-save">
          Save
        </Button>
      </div>
    </form>
  );
}
